package dev.andrewd1.vfgui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import dev.andrewd1.vfgui.prefs.Settings;
import dev.andrewd1.vfgui.ui.MainFrame;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.io.File;
import java.util.Arrays;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        System.setProperty("flatlaf.uiScale.allowScaleDown", "true");
        System.setProperty("awt.useSystemAAFontSettings", "on");
        Settings settings = new Settings();
        SwingUtilities.invokeLater(() -> {
            if (settings.darkTheme()) FlatDarkLaf.setup();
            else FlatLightLaf.setup();
            UIManager.put("Tree.showDefaultIcons", true);
            UIManager.put("TabbedPane.tabHeight", 30);
            UIManager.put("ScrollBar.showButtons", false);
            MainFrame frame = new MainFrame(settings);
            frame.setVisible(true);
            frame.openFiles(Arrays.stream(args).map(File::new).toList());
        });
    }
}
