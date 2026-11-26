package dev.andrewd1.vfgui.ui;

import dev.andrewd1.vfgui.decompile.DecompilerService;
import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.model.ClassFiles;
import dev.andrewd1.vfgui.model.ClassPaths;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Search class names, string constants or decompiled source across the open archives. */
final class SearchDialog extends JDialog {
    private static final int MAX_HITS = 5000;

    enum Mode {
        NAMES("Class & file names"), CONSTANTS("String constants"), SOURCE("Decompiled source");
        final String label;

        Mode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    interface Opener {
        void open(Archive archive, String path, String query, boolean matchCase, int line);
    }

    record Hit(Archive archive, String path, int line, String preview, String query, boolean matchCase) {}

    private final DecompilerService service;
    private final Supplier<List<Archive>> archives;
    private final Opener opener;

    private final JTextField query = new JTextField(30);
    private final JComboBox<Mode> mode = new JComboBox<>(Mode.values());
    private final JComboBox<Object> scope = new JComboBox<>();
    private final JCheckBox matchCase = new JCheckBox("Match case");
    private final JButton searchButton = new JButton("Search");
    private final JButton cancelButton = new JButton("Cancel");
    private final JProgressBar progress = new JProgressBar();
    private final JLabel status = new JLabel(" ");
    private final DefaultListModel<Hit> results = new DefaultListModel<>();
    private final JList<Hit> list = new JList<>(results);
    private Worker worker;

    SearchDialog(JFrame owner, DecompilerService service, Supplier<List<Archive>> archives, Opener opener) {
        super(owner, "Search in Archives", false);
        this.service = service;
        this.archives = archives;
        this.opener = opener;

        query.putClientProperty("JTextField.placeholderText", "Text to find");
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 3, 3, 3);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0; c.gridy = 0;
        form.add(new JLabel("Find:"), c);
        c.gridx = 1; c.fill = GridBagConstraints.HORIZONTAL; c.weightx = 1; c.gridwidth = 3;
        form.add(query, c);
        c.gridwidth = 1; c.weightx = 0; c.fill = GridBagConstraints.NONE;
        c.gridx = 0; c.gridy = 1;
        form.add(new JLabel("In:"), c);
        c.gridx = 1;
        form.add(mode, c);
        c.gridx = 2;
        form.add(scope, c);
        c.gridx = 3;
        form.add(matchCase, c);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.add(cancelButton);
        buttons.add(searchButton);
        cancelButton.setEnabled(false);
        c.gridx = 0; c.gridy = 2; c.gridwidth = 4; c.fill = GridBagConstraints.HORIZONTAL;
        form.add(buttons, c);

        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(l, value, index, sel, focus);
                Hit h = (Hit) value;
                String cn = h.archive().classOfPath(h.path());
                String loc = (cn != null ? ClassPaths.dotted(cn) : h.path()) + (h.line() > 0 ? ":" + h.line() : "");
                String prev = h.preview() == null ? "" : h.preview().strip();
                if (prev.length() > 160) prev = prev.substring(0, 160) + "…";
                setText(prev.isEmpty() ? loc : "<html>" + esc(loc) + " &nbsp;<span style='color:gray'>" + esc(prev) + "</span></html>");
                setIcon(h.path().endsWith(".class") ? Icons.CLASS : Icons.RESOURCE);
                return this;
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) openSelected();
            }
        });
        list.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
        list.getActionMap().put("open", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                openSelected();
            }
        });

        JPanel south = new JPanel(new BorderLayout(6, 0));
        south.add(status, BorderLayout.CENTER);
        south.add(progress, BorderLayout.EAST);
        progress.setVisible(false);

        JPanel content = new JPanel(new BorderLayout(0, 6));
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        content.add(form, BorderLayout.NORTH);
        content.add(new JScrollPane(list), BorderLayout.CENTER);
        content.add(south, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(760, 520);
        setLocationRelativeTo(owner);

        searchButton.addActionListener(e -> startSearch());
        query.addActionListener(e -> startSearch());
        cancelButton.addActionListener(e -> {
            if (worker != null) worker.cancel(false);
        });
        getRootPane().setDefaultButton(searchButton);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        getRootPane().getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                setVisible(false);
            }
        });
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;");
    }

    /** Re-populates the scope list and shows the dialog. */
    void showFor(Archive current, String initialText) {
        DefaultComboBoxModel<Object> m = new DefaultComboBoxModel<>();
        m.addElement("All open archives");
        for (Archive a : archives.get()) m.addElement(a);
        scope.setModel(m);
        if (current != null) scope.setSelectedItem(current);
        if (initialText != null && !initialText.isBlank() && !initialText.contains("\n")) query.setText(initialText.strip());
        setVisible(true);
        query.selectAll();
        query.requestFocusInWindow();
    }

    void setMode(Mode m) {
        mode.setSelectedItem(m);
    }

    private void openSelected() {
        Hit h = list.getSelectedValue();
        if (h != null) opener.open(h.archive(), h.path(), h.query(), h.matchCase(), h.line());
    }

    private void startSearch() {
        String q = query.getText();
        if (q.isEmpty()) return;
        if (worker != null) worker.cancel(false);
        results.clear();
        List<Archive> targets = scope.getSelectedItem() instanceof Archive a ? List.of(a) : archives.get();
        worker = new Worker(targets, q, (Mode) mode.getSelectedItem(), matchCase.isSelected());
        searchButton.setEnabled(false);
        cancelButton.setEnabled(true);
        progress.setVisible(true);
        progress.setIndeterminate(true);
        status.setText("Searching…");
        worker.execute();
    }

    private final class Worker extends SwingWorker<Integer, Hit> {
        private final List<Archive> targets;
        private final String q;
        private final Mode mode;
        private final boolean cs;
        private final Pattern pattern;
        private int count;

        Worker(List<Archive> targets, String q, Mode mode, boolean cs) {
            this.targets = targets;
            this.q = q;
            this.mode = mode;
            this.cs = cs;
            this.pattern = Pattern.compile(Pattern.quote(q), cs ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        }

        private boolean matches(String s) {
            return pattern.matcher(s).find();
        }

        private boolean hit(Hit h) {
            publish(h);
            return ++count >= MAX_HITS;
        }

        @Override
        protected Integer doInBackground() throws Exception {
            for (int ai = 0; ai < targets.size() && !isCancelled(); ai++) {
                Archive a = targets.get(ai);
                switch (mode) {
                    case NAMES -> {
                        String lq = q.toLowerCase(Locale.ROOT);
                        for (String p : a.entries()) {
                            if (isCancelled()) break;
                            if (a.isClass(p) && ClassPaths.isInnerWithOuter(p, a::isClass)) continue;
                            String name = a.isClass(p) ? ClassPaths.dotted(a.classOfPath(p)) : p;
                            boolean m = cs ? name.contains(q) || p.contains(q) : name.toLowerCase(Locale.ROOT).contains(lq) || p.toLowerCase(Locale.ROOT).contains(lq);
                            if (m && hit(new Hit(a, p, 0, "", null, cs))) return count;
                        }
                    }
                    case CONSTANTS -> {
                        List<String> entries = a.entries();
                        for (int i = 0; i < entries.size() && !isCancelled(); i++) {
                            String p = entries.get(i);
                            if (!a.isClass(p)) continue;
                            if (i % 200 == 0) setProgress(ai, targets.size(), i, entries.size());
                            List<String> consts;
                            try {
                                consts = ClassFiles.parse(a.read(p)).stringConstants();
                            } catch (Exception e) {
                                continue;
                            }
                            for (String s : consts) {
                                if (matches(s)) {
                                    if (hit(new Hit(a, outerOf(a, p), 0, "\"" + s + "\"", q, cs))) return count;
                                }
                            }
                        }
                    }
                    case SOURCE -> {
                        final int archiveIndex = ai;
                        Map<String, String> sources = service.decompileAll(a,
                                (done, total) -> setProgress(archiveIndex, targets.size(), done, total), this::isCancelled);
                        for (Map.Entry<String, String> e : sources.entrySet()) {
                            if (isCancelled()) break;
                            String[] lines = e.getValue().split("\n", -1);
                            for (int ln = 0; ln < lines.length; ln++) {
                                if (matches(lines[ln])) {
                                    if (hit(new Hit(a, e.getKey(), ln + 1, lines[ln], q, cs))) return count;
                                }
                            }
                        }
                    }
                }
            }
            return count;
        }

        private void setProgress(int archiveIndex, int archives, int done, int total) {
            double frac = (archiveIndex + (total == 0 ? 1.0 : (double) done / total)) / archives;
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (worker != Worker.this) return;
                progress.setIndeterminate(false);
                progress.setValue((int) (frac * 100));
                status.setText(mode == Mode.SOURCE ? "Decompiling " + done + " / " + total + " classes…" : "Scanning…");
            });
        }

        @Override
        protected void process(List<Hit> chunks) {
            if (worker != this) return;
            for (Hit h : chunks) results.addElement(h);
        }

        @Override
        protected void done() {
            if (worker != this) return;
            searchButton.setEnabled(true);
            cancelButton.setEnabled(false);
            progress.setVisible(false);
            String suffix = count >= MAX_HITS ? " (stopped at " + MAX_HITS + ")" : "";
            if (isCancelled()) {
                status.setText("Cancelled — " + count + " results");
            } else {
                try {
                    get();
                    status.setText(count + " results" + suffix);
                } catch (Exception ex) {
                    Throwable t = ex.getCause() != null ? ex.getCause() : ex;
                    status.setText("Search failed: " + t);
                }
            }
            if (!results.isEmpty() && list.getSelectedIndex() < 0) list.setSelectedIndex(0);
        }
    }

    private static String outerOf(Archive a, String path) {
        int slash = path.lastIndexOf('/');
        String file = path.substring(slash + 1);
        int dollar = file.indexOf('$');
        if (dollar > 0) {
            String outer = path.substring(0, slash + 1) + file.substring(0, dollar) + ".class";
            if (a.isClass(outer)) return outer;
        }
        return path;
    }
}
