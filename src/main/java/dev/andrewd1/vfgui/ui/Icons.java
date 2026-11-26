package dev.andrewd1.vfgui.ui;

import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Small vector icons drawn in code, so no image assets are needed. */
final class Icons {
    private Icons() {}

    static final Icon CLASS = new Badge('C', new Color(0x3F7FD9), true);
    static final Icon ARCHIVE = new Badge('J', new Color(0xB07A3C), false);
    static final Icon RESOURCE = new Badge('R', new Color(0x7A8A99), false);
    static final Icon PACKAGE = new Folder();

    static Icon folder() {
        Icon i = UIManager.getIcon("Tree.closedIcon");
        return i != null ? i : PACKAGE;
    }

    private record Badge(char letter, Color color, boolean round) implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(color);
            if (round) g2.fillOval(x + 1, y + 1, 14, 14);
            else g2.fillRoundRect(x + 1, y + 1, 14, 14, 4, 4);
            g2.setColor(Color.WHITE);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
            FontMetrics fm = g2.getFontMetrics();
            String s = String.valueOf(letter);
            g2.drawString(s, x + 8 - fm.stringWidth(s) / 2f, y + 8 + (fm.getAscent() - fm.getDescent()) / 2f);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 16;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    private static final class Folder implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(0xD9A93F));
            g2.fillRoundRect(x + 1, y + 4, 14, 10, 3, 3);
            g2.fillRoundRect(x + 1, y + 2, 6, 4, 2, 2);
            g2.setStroke(new BasicStroke(1f));
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 16;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }
}
