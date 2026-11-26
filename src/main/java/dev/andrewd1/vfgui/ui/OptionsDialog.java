package dev.andrewd1.vfgui.ui;

import dev.andrewd1.vfgui.decompile.DecompilerOptions;
import org.jetbrains.java.decompiler.api.DecompilerOption;
import org.jetbrains.java.decompiler.main.extern.IFernflowerPreferences;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** Editor for Vineflower's options, generated from the option metadata Vineflower ships. */
final class OptionsDialog extends JDialog {
    private static final Set<String> HIDDEN = Set.of(IFernflowerPreferences.UNIT_TEST_MODE);

    private record Row(DecompilerOption option, JComponent panel, JComponent editor) {}

    private final List<Row> rows = new ArrayList<>();
    private final RowsPanel rowsPanel = new RowsPanel();
    private final JTextField filter = new JTextField();
    private DecompilerOptions result;

    private OptionsDialog(JFrame owner, DecompilerOptions current) {
        super(owner, "Decompiler Options", true);
        rowsPanel.setLayout(new BoxLayout(rowsPanel, BoxLayout.Y_AXIS));
        rowsPanel.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));

        String lastPlugin = "\0";
        for (DecompilerOption o : DecompilerOptions.available()) {
            if (HIDDEN.contains(o.id())) continue;
            if (!Objects.equals(lastPlugin, o.plugin())) {
                lastPlugin = o.plugin();
                JLabel header = new JLabel(o.plugin() == null ? "Vineflower" : "Plugin: " + o.plugin());
                header.setFont(header.getFont().deriveFont(Font.BOLD, header.getFont().getSize2D() + 1f));
                header.setBorder(BorderFactory.createEmptyBorder(rows.isEmpty() ? 0 : 12, 0, 4, 0));
                header.setAlignmentX(Component.LEFT_ALIGNMENT);
                rowsPanel.add(header);
            }
            rows.add(buildRow(o, current.get(o.id())));
            rowsPanel.add(rows.getLast().panel());
        }

        filter.putClientProperty("JTextField.placeholderText", "Filter options");
        filter.putClientProperty("JTextField.showClearButton", true);
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e) { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });

        JScrollPane scroll = new JScrollPane(rowsPanel);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        JButton reset = new JButton("Reset to Defaults");
        reset.addActionListener(e -> {
            for (Row r : rows) setEditorValue(r, DecompilerOptions.defaultValue(r.option().id()));
        });
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(e -> dispose());
        JButton ok = new JButton("OK");
        ok.addActionListener(e -> {
            result = collect(current);
            dispose();
        });

        JPanel buttons = new JPanel(new BorderLayout());
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        left.add(reset);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.add(cancel);
        right.add(ok);
        buttons.add(left, BorderLayout.WEST);
        buttons.add(right, BorderLayout.EAST);

        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        content.add(filter, BorderLayout.NORTH);
        content.add(scroll, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        setContentPane(content);
        getRootPane().setDefaultButton(ok);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
        getRootPane().getActionMap().put("cancel", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        setSize(720, 620);
        setLocationRelativeTo(owner);
    }

    /** Shows the dialog; returns the edited options, or null if cancelled. */
    static DecompilerOptions edit(JFrame owner, DecompilerOptions current) {
        OptionsDialog d = new OptionsDialog(owner, current);
        d.setVisible(true);
        return d.result;
    }

    private Row buildRow(DecompilerOption o, String value) {
        String tip = "<html><body style='width:360px'>" + esc(o.description()) + "<br><br><code>" + esc(o.id())
                + "</code> · default: <code>" + esc(String.valueOf(DecompilerOptions.defaultValue(o.id()))) + "</code></body></html>";
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        JComponent editor;
        if (o.type() == DecompilerOption.Type.BOOLEAN) {
            JCheckBox cb = new JCheckBox(o.name());
            cb.setToolTipText(tip);
            editor = cb;
            panel.add(cb, BorderLayout.WEST);
        } else {
            JLabel label = new JLabel(o.name() + ":");
            label.setToolTipText(tip);
            JTextField tf = new JTextField(o.type() == DecompilerOption.Type.INTEGER ? 8 : 22);
            tf.setToolTipText(tip);
            editor = tf;
            JPanel inner = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            inner.add(label);
            inner.add(tf);
            panel.add(inner, BorderLayout.WEST);
        }
        JLabel desc = new JLabel(shorten(o.description()));
        desc.setForeground(UIManager.getColor("Label.disabledForeground"));
        desc.setToolTipText(tip);
        panel.add(desc, BorderLayout.CENTER);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height));
        Row r = new Row(o, panel, editor);
        setEditorValue(r, value);
        return r;
    }

    private static String shorten(String s) {
        if (s == null) return "";
        int dot = s.indexOf(". ");
        String first = dot > 0 ? s.substring(0, dot + 1) : s;
        return first.length() > 90 ? first.substring(0, 88) + "…" : first;
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;");
    }

    private static void setEditorValue(Row r, String value) {
        if (r.editor() instanceof JCheckBox cb) {
            cb.setSelected("1".equals(value) || "true".equalsIgnoreCase(value));
        } else if (r.editor() instanceof JTextField tf) {
            tf.setText(value == null ? "" : value);
        }
    }

    private DecompilerOptions collect(DecompilerOptions base) {
        DecompilerOptions out = base.copy();
        for (Row r : rows) {
            String v;
            if (r.editor() instanceof JCheckBox cb) {
                v = cb.isSelected() ? "1" : "0";
            } else {
                v = ((JTextField) r.editor()).getText();
                if (r.option().type() == DecompilerOption.Type.INTEGER) {
                    v = v.strip();
                    try {
                        Integer.parseInt(v);
                    } catch (NumberFormatException e) {
                        v = DecompilerOptions.defaultValue(r.option().id());
                    }
                }
            }
            out.set(r.option().id(), v);
        }
        return out;
    }

    private void applyFilter() {
        String q = filter.getText().strip().toLowerCase(Locale.ROOT);
        for (Row r : rows) {
            DecompilerOption o = r.option();
            boolean show = q.isEmpty()
                    || o.name().toLowerCase(Locale.ROOT).contains(q)
                    || o.id().toLowerCase(Locale.ROOT).contains(q)
                    || (o.description() != null && o.description().toLowerCase(Locale.ROOT).contains(q));
            r.panel().setVisible(show);
        }
        rowsPanel.revalidate();
        rowsPanel.repaint();
    }

    /** Tracks the viewport width so long descriptions don't force horizontal scrolling. */
    private static final class RowsPanel extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
