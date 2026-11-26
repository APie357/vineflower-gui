package dev.andrewd1.vfgui.ui;

import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.model.ClassPaths;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/** Ctrl+Shift+T: jump to any class in the open archives by (part of) its name. */
final class GoToClassDialog extends JDialog {
    private static final int LIMIT = 500;

    private record ClassRef(Archive archive, String path, String simple, String pkg) {}

    private final List<ClassRef> all = new ArrayList<>();
    private final DefaultListModel<ClassRef> model = new DefaultListModel<>();
    private final JList<ClassRef> list = new JList<>(model);
    private final JTextField field = new JTextField();
    private final JLabel status = new JLabel(" ");
    private final BiConsumer<Archive, String> opener;
    private final boolean multipleArchives;

    GoToClassDialog(JFrame owner, List<Archive> archives, BiConsumer<Archive, String> opener) {
        super(owner, "Go to Class", true);
        this.opener = opener;
        this.multipleArchives = archives.size() > 1;
        for (Archive a : archives) {
            for (String p : a.outerClassPaths()) {
                String cn = a.classOfPath(p);
                int slash = cn.lastIndexOf('/');
                all.add(new ClassRef(a, p, cn.substring(slash + 1), slash < 0 ? "" : ClassPaths.dotted(cn.substring(0, slash))));
            }
        }
        all.sort(Comparator.comparing(ClassRef::simple, String.CASE_INSENSITIVE_ORDER).thenComparing(ClassRef::pkg));

        field.putClientProperty("JTextField.placeholderText", "Class name, e.g. HashMap, HM, java.util.Hash");
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(l, value, index, sel, focus);
                ClassRef r = (ClassRef) value;
                String extra = r.pkg().isEmpty() ? "(default package)" : r.pkg();
                if (multipleArchives) extra += " — " + r.archive().name();
                setText("<html><b>" + esc(r.simple()) + "</b> &nbsp;<span style='color:gray'>" + esc(extra) + "</span></html>");
                setIcon(Icons.CLASS);
                return this;
            }
        });

        JPanel content = new JPanel(new BorderLayout(0, 6));
        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        content.add(field, BorderLayout.NORTH);
        content.add(new JScrollPane(list), BorderLayout.CENTER);
        content.add(status, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(new Dimension(640, 460));
        setLocationRelativeTo(owner);

        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { refilter(); }
            @Override public void removeUpdate(DocumentEvent e) { refilter(); }
            @Override public void changedUpdate(DocumentEvent e) { refilter(); }
        });
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), () -> move(1));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), () -> move(-1));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN, 0), () -> move(10));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0), () -> move(-10));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), this::accept);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), this::dispose);
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) accept();
            }
        });
        refilter();
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;");
    }

    private void bind(KeyStroke ks, Runnable r) {
        String id = "goto-" + ks;
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(ks, id);
        getRootPane().getActionMap().put(id, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        });
    }

    private void move(int delta) {
        if (model.isEmpty()) return;
        int i = Math.max(0, Math.min(model.size() - 1, list.getSelectedIndex() + delta));
        list.setSelectedIndex(i);
        list.ensureIndexIsVisible(i);
    }

    private void accept() {
        ClassRef r = list.getSelectedValue();
        if (r == null) return;
        dispose();
        opener.accept(r.archive(), r.path());
    }

    private void refilter() {
        String q = field.getText().trim();
        model.clear();
        if (q.isEmpty()) {
            for (int i = 0; i < Math.min(LIMIT, all.size()); i++) model.addElement(all.get(i));
        } else {
            record Scored(ClassRef ref, int score) {}
            List<Scored> hits = new ArrayList<>();
            String lq = q.toLowerCase(Locale.ROOT);
            boolean qualified = q.contains(".");
            for (ClassRef r : all) {
                int s = score(r, q, lq, qualified);
                if (s >= 0) hits.add(new Scored(r, s));
            }
            hits.sort(Comparator.comparingInt(Scored::score));
            for (int i = 0; i < Math.min(LIMIT, hits.size()); i++) model.addElement(hits.get(i).ref());
        }
        if (!model.isEmpty()) list.setSelectedIndex(0);
        status.setText(model.size() >= LIMIT ? "Showing first " + LIMIT + " matches" : model.size() + " classes");
    }

    private static int score(ClassRef r, String q, String lq, boolean qualified) {
        if (qualified) {
            String fqn = (r.pkg().isEmpty() ? "" : r.pkg() + ".") + r.simple();
            String lf = fqn.toLowerCase(Locale.ROOT);
            if (lf.startsWith(lq)) return 0;
            return lf.contains(lq) ? 3 : -1;
        }
        String ls = r.simple().toLowerCase(Locale.ROOT);
        if (ls.equals(lq)) return 0;
        if (ls.startsWith(lq)) return 1;
        if (camelMatch(r.simple(), q)) return 2;
        if (ls.contains(lq)) return 3;
        return -1;
    }

    /**
     * Camel-case subsequence match: each upper-case query char must hit an upper-case char of the name, in order;
     * lower-case query chars match later characters case-insensitively. "HM", "HaMa" and "CtxS" (IContextSource) all match.
     */
    static boolean camelMatch(String name, String q) {
        if (q.isEmpty() || !Character.isUpperCase(q.charAt(0))) return false;
        int ni = 0;
        for (int qi = 0; qi < q.length(); qi++) {
            char c = q.charAt(qi);
            if (Character.isUpperCase(c)) {
                while (ni < name.length() && name.charAt(ni) != c) ni++;
            } else {
                while (ni < name.length() && Character.toLowerCase(name.charAt(ni)) != c) ni++;
            }
            if (ni >= name.length()) return false;
            ni++;
        }
        return true;
    }
}
