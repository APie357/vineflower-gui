package dev.andrewd1.vfgui.ui;

import dev.andrewd1.vfgui.mapping.MappingLoader;
import dev.andrewd1.vfgui.mapping.Mappings;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.UIManager;
import java.awt.Component;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;

/** Lets the user pick which namespace the archive is in and which one to map to. */
final class NamespaceDialog {
    private NamespaceDialog() {}

    /** @return {from, to}, or null if cancelled. */
    static String[] choose(Component parent, String archiveName, MappingLoader.MappingSet set, Mappings.Suggestion s) {
        List<String> ns = set.namespaces();
        JComboBox<String> from = combo(ns, s);
        JComboBox<String> to = combo(ns, s);
        from.setSelectedItem(s.from());
        to.setSelectedItem(s.to());

        JPanel p = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0; c.gridy = 0; c.gridwidth = 2;
        p.add(new JLabel("<html><b>" + esc(set.displayName()) + "</b> — " + esc(set.formatName()) + ", "
                + set.classCount() + " classes</html>"), c);
        c.gridy = 1;
        JLabel hint = new JLabel(s.confident()
                ? "<html>The archive's names look like the <b>" + esc(s.from()) + "</b> namespace.</html>"
                : "<html>None of " + esc(archiveName) + "'s class names were found in these mappings.<br>"
                + "They may be for a different version, or apply to classes this archive only references.</html>");
        if (!s.confident()) hint.setForeground(UIManager.getColor("Component.warning.focusedBorderColor"));
        p.add(hint, c);
        c.gridwidth = 1; c.gridy = 2;
        p.add(new JLabel("Archive names are in:"), c);
        c.gridx = 1;
        p.add(from, c);
        c.gridx = 0; c.gridy = 3;
        p.add(new JLabel("Rename to:"), c);
        c.gridx = 1;
        p.add(to, c);
        p.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        while (true) {
            int r = JOptionPane.showConfirmDialog(parent, p, "Apply Mappings", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (r != JOptionPane.OK_OPTION) return null;
            String f = (String) from.getSelectedItem();
            String t = (String) to.getSelectedItem();
            if (f != null && t != null && !f.equals(t)) return new String[]{f, t};
            JOptionPane.showMessageDialog(parent, "Choose two different namespaces.", "Apply Mappings", JOptionPane.WARNING_MESSAGE);
        }
    }

    private static JComboBox<String> combo(List<String> ns, Mappings.Suggestion s) {
        JComboBox<String> box = new JComboBox<>(ns.toArray(String[]::new));
        box.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel, boolean focus) {
                super.getListCellRendererComponent(list, value, index, sel, focus);
                int n = s.matches().getOrDefault((String) value, 0);
                setText(value + (n > 0 ? "  (" + n + " matching classes)" : ""));
                return this;
            }
        });
        return box;
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;");
    }
}
