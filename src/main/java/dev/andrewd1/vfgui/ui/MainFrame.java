package dev.andrewd1.vfgui.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import dev.andrewd1.vfgui.decompile.DecompilerOptions;
import dev.andrewd1.vfgui.decompile.DecompilerService;
import dev.andrewd1.vfgui.decompile.ExportService;
import dev.andrewd1.vfgui.mapping.MappingLoader;
import dev.andrewd1.vfgui.mapping.Mappings;
import dev.andrewd1.vfgui.mapping.RemappedArchive;
import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.model.ClassFileArchive;
import dev.andrewd1.vfgui.model.ClassFiles;
import dev.andrewd1.vfgui.model.ClassPaths;
import dev.andrewd1.vfgui.prefs.Settings;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JToolBar;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GridBagLayout;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/** The main window: archive tree on the left, decompiled source tabs on the right. */
public final class MainFrame extends JFrame {
    private static final String APP = "Vineflower GUI";
    private static final int MENU = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
    private static final List<String> NESTED_ARCHIVES = List.of(".jar", ".zip", ".war", ".ear", ".jmod");

    private final Settings settings;
    private final DecompilerService service;
    private final ExportService exporter;
    private final List<Archive> archives = new ArrayList<>();

    private final ArchiveTreeModel treeModel = new ArchiveTreeModel();
    private final JTree tree = new JTree(treeModel);
    private final JTabbedPane tabs = new JTabbedPane();
    private final CardLayout centerCards = new CardLayout();
    private final JPanel center = new JPanel(centerCards);
    private final JSplitPane split;
    private final JLabel status = new JLabel(" ");
    private final JLabel classInfo = new JLabel(" ");
    private final JProgressBar busy = new JProgressBar();
    private final JMenu recentMenu = new JMenu("Open Recent");
    private final JCheckBoxMenuItem darkItem = new JCheckBoxMenuItem("Dark Theme");
    private final StringBuilder log = new StringBuilder();
    private SearchDialog searchDialog;
    private int openingCount;

    public MainFrame(Settings settings) {
        super(APP);
        this.settings = settings;
        this.service = new DecompilerService(settings.decompilerOptions());
        this.exporter = new ExportService(service);
        service.setMessageListener(this::onDecompilerMessage);

        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exit();
            }
        });

        // Tree
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.setCellRenderer(new TreeRenderer());
        tree.setToggleClickCount(0);
        tree.addTreeSelectionListener(e -> {
            ArchiveTreeModel.Item it = selectedItem();
            if (it != null && (it.kind() == ArchiveTreeModel.Kind.CLASS || it.kind() == ArchiveTreeModel.Kind.RESOURCE)) {
                openEntry(it.archive(), it.path());
            }
        });
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                TreePath p = tree.getPathForLocation(e.getX(), e.getY());
                if (p == null) return;
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    if (tree.isExpanded(p)) tree.collapsePath(p);
                    else tree.expandPath(p);
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                maybePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybePopup(e);
            }

            private void maybePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                TreePath p = tree.getPathForLocation(e.getX(), e.getY());
                if (p == null) return;
                tree.setSelectionPath(p);
                showTreePopup(e.getX(), e.getY());
            }
        });
        JScrollPane treeScroll = new JScrollPane(tree);
        treeScroll.setBorder(null);

        // Tabs
        tabs.putClientProperty("JTabbedPane.tabClosable", true);
        tabs.putClientProperty("JTabbedPane.tabCloseToolTipText", "Close (Ctrl+W)");
        tabs.putClientProperty("JTabbedPane.tabCloseCallback", (BiConsumer<JTabbedPane, Integer>) (tp, i) -> closeTab(i));
        tabs.putClientProperty("JTabbedPane.scrollButtonsPolicy", "asNeeded");
        tabs.putClientProperty("JTabbedPane.showTabSeparators", true);
        tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        tabs.addChangeListener(e -> onTabChanged());
        tabs.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isMiddleMouseButton(e)) {
                    int i = tabs.indexAtLocation(e.getX(), e.getY());
                    if (i >= 0) closeTab(i);
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                maybePopup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybePopup(e);
            }

            private void maybePopup(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int i = tabs.indexAtLocation(e.getX(), e.getY());
                if (i < 0) return;
                tabs.setSelectedIndex(i);
                JPopupMenu m = new JPopupMenu();
                m.add(item("Close", e2 -> closeTab(tabs.getSelectedIndex())));
                m.add(item("Close Others", e2 -> closeOtherTabs()));
                m.add(item("Close All", e2 -> closeAllTabs()));
                m.addSeparator();
                m.add(item("Show in Tree", e2 -> revealInTree(currentTab())));
                m.show(tabs, e.getX(), e.getY());
            }
        });

        center.add(buildWelcome(), "welcome");
        center.add(tabs, "tabs");
        centerCards.show(center, "welcome");

        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, treeScroll, center);
        split.setDividerLocation(settings.dividerLocation());
        split.setResizeWeight(0);
        split.setContinuousLayout(true);

        // Status bar
        JPanel statusBar = new JPanel(new BorderLayout(8, 0));
        statusBar.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        busy.setIndeterminate(true);
        busy.setVisible(false);
        busy.setPreferredSize(new java.awt.Dimension(120, 12));
        JPanel right = new JPanel(new BorderLayout(8, 0));
        right.add(classInfo, BorderLayout.CENTER);
        right.add(busy, BorderLayout.EAST);
        statusBar.add(status, BorderLayout.CENTER);
        statusBar.add(right, BorderLayout.EAST);
        status.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) showLog();
            }
        });

        JPanel root = new JPanel(new BorderLayout());
        root.add(buildToolBar(), BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        root.add(statusBar, BorderLayout.SOUTH);
        setContentPane(root);
        setJMenuBar(buildMenuBar());

        FileDrop.install(getRootPane(), this::openFiles);
        FileDrop.install(tree, this::openFiles);
        FileDrop.install(tabs, this::openFiles);

        Rectangle b = settings.windowBounds();
        if (b != null && isOnScreen(b)) setBounds(b);
        else {
            setSize(1280, 820);
            setLocationRelativeTo(null);
        }
        if (settings.windowMaximized()) setExtendedState(getExtendedState() | Frame.MAXIMIZED_BOTH);
        darkItem.setSelected(settings.darkTheme());
    }

    private static boolean isOnScreen(Rectangle r) {
        for (var gd : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            if (gd.getDefaultConfiguration().getBounds().intersects(r)) return true;
        }
        return false;
    }

    // ---- UI construction -----------------------------------------------------------------------

    private JComponent buildWelcome() {
        JPanel p = new JPanel(new GridBagLayout());
        JLabel l = new JLabel("<html><div style='text-align:center'>"
                + "<div style='font-size:20pt'>" + APP + "</div><br>"
                + "Drop a <b>.jar</b>, <b>.class</b>, <b>.zip</b>, <b>.war</b> or <b>.jmod</b> here<br>"
                + "or use <b>File → Open</b> (" + accelText(KeyEvent.VK_O, 0) + ")<br><br>"
                + "<span style='color:gray'>Decompiled with Vineflower</span></div></html>", SwingConstants.CENTER);
        l.setForeground(javax.swing.UIManager.getColor("Label.disabledForeground"));
        p.add(l);
        return p;
    }

    private static String accelText(int key, int extra) {
        return InputEvent.getModifiersExText(MENU | extra) + "+" + KeyEvent.getKeyText(key);
    }

    private JToolBar buildToolBar() {
        JToolBar tb = new JToolBar();
        tb.setFloatable(false);
        tb.add(toolButton("Open…", "Open a jar, zip or class file", e -> chooseAndOpen()));
        tb.addSeparator();
        tb.add(toolButton("Save Source", "Save the current tab's source", e -> saveCurrentSource()));
        tb.add(toolButton("Save All Sources", "Export the whole archive as a zip of .java files", e -> saveAllSources()));
        tb.addSeparator();
        tb.add(toolButton("Go to Class", "Jump to a class by name", e -> goToClass()));
        tb.add(toolButton("Search", "Search names, constants or decompiled source", e -> openSearch(null)));
        tb.addSeparator();
        tb.add(toolButton("Options", "Decompiler options", e -> editOptions()));
        return tb;
    }

    private static JButton toolButton(String text, String tip, java.awt.event.ActionListener l) {
        JButton b = new JButton(text);
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.addActionListener(l);
        return b;
    }

    private static JMenuItem item(String text, java.awt.event.ActionListener l) {
        JMenuItem i = new JMenuItem(text);
        i.addActionListener(l);
        return i;
    }

    private static JMenuItem item(String text, KeyStroke ks, java.awt.event.ActionListener l) {
        JMenuItem i = item(text, l);
        i.setAccelerator(ks);
        return i;
    }

    private static KeyStroke ks(int key, int mods) {
        return KeyStroke.getKeyStroke(key, mods);
    }

    private JMenuBar buildMenuBar() {
        JMenuBar bar = new JMenuBar();

        JMenu file = new JMenu("File");
        file.setMnemonic('F');
        file.add(item("Open…", ks(KeyEvent.VK_O, MENU), e -> chooseAndOpen()));
        file.add(recentMenu);
        rebuildRecentMenu();
        file.addSeparator();
        file.add(item("Close Tab", ks(KeyEvent.VK_W, MENU), e -> closeTab(tabs.getSelectedIndex())));
        file.add(item("Close All Tabs", ks(KeyEvent.VK_W, MENU | InputEvent.SHIFT_DOWN_MASK), e -> closeAllTabs()));
        file.add(item("Close Archive", e -> closeArchive(contextArchive())));
        file.addSeparator();
        file.add(item("Save Source…", ks(KeyEvent.VK_S, MENU), e -> saveCurrentSource()));
        file.add(item("Save All Sources…", ks(KeyEvent.VK_S, MENU | InputEvent.SHIFT_DOWN_MASK), e -> saveAllSources()));
        file.addSeparator();
        file.add(item("Exit", ks(KeyEvent.VK_Q, MENU), e -> exit()));
        bar.add(file);

        JMenu edit = new JMenu("Edit");
        edit.setMnemonic('E');
        edit.add(item("Copy", ks(KeyEvent.VK_C, MENU), e -> {
            SourceTab t = currentTab();
            if (t != null) t.textArea().copy();
        }));
        edit.add(item("Select All", ks(KeyEvent.VK_A, MENU), e -> {
            SourceTab t = currentTab();
            if (t != null) t.textArea().selectAll();
        }));
        edit.addSeparator();
        edit.add(item("Find…", ks(KeyEvent.VK_F, MENU), e -> {
            SourceTab t = currentTab();
            if (t != null) t.openFind();
        }));
        edit.add(item("Find Next", ks(KeyEvent.VK_F3, 0), e -> {
            SourceTab t = currentTab();
            if (t != null) t.findNext(true);
        }));
        edit.add(item("Find Previous", ks(KeyEvent.VK_F3, InputEvent.SHIFT_DOWN_MASK), e -> {
            SourceTab t = currentTab();
            if (t != null) t.findNext(false);
        }));
        bar.add(edit);

        JMenu nav = new JMenu("Navigate");
        nav.setMnemonic('N');
        nav.add(item("Go to Class…", ks(KeyEvent.VK_T, MENU | InputEvent.SHIFT_DOWN_MASK), e -> goToClass()));
        nav.add(item("Show in Tree", ks(KeyEvent.VK_L, MENU | InputEvent.SHIFT_DOWN_MASK), e -> revealInTree(currentTab())));
        nav.add(item("Go to Line…", ks(KeyEvent.VK_G, MENU), e -> goToLine()));
        nav.addSeparator();
        nav.add(item("Next Tab", ks(KeyEvent.VK_PAGE_DOWN, MENU), e -> cycleTab(1)));
        nav.add(item("Previous Tab", ks(KeyEvent.VK_PAGE_UP, MENU), e -> cycleTab(-1)));
        bar.add(nav);

        JMenu search = new JMenu("Search");
        search.setMnemonic('S');
        search.add(item("Search in Archives…", ks(KeyEvent.VK_F, MENU | InputEvent.SHIFT_DOWN_MASK), e -> openSearch(null)));
        search.add(item("Search String Constants…", e -> openSearch(SearchDialog.Mode.CONSTANTS)));
        search.add(item("Search Decompiled Source…", e -> openSearch(SearchDialog.Mode.SOURCE)));
        bar.add(search);

        JMenu mappingsMenu = new JMenu("Mappings");
        mappingsMenu.setMnemonic('M');
        mappingsMenu.add(item("Load Mappings…", ks(KeyEvent.VK_M, MENU | InputEvent.SHIFT_DOWN_MASK), e -> loadMappings()));
        mappingsMenu.add(item("Change Direction…", e -> changeMappingDirection()));
        mappingsMenu.add(item("Remove Mappings", e -> removeMappings(contextArchive())));
        mappingsMenu.addSeparator();
        mappingsMenu.add(item("Mapping Info…", e -> mappingInfo()));
        bar.add(mappingsMenu);

        JMenu view = new JMenu("View");
        view.setMnemonic('V');
        darkItem.addActionListener(e -> setDarkTheme(darkItem.isSelected()));
        view.add(darkItem);
        view.addSeparator();
        view.add(item("Zoom In", ks(KeyEvent.VK_EQUALS, MENU), e -> zoom(1)));
        view.add(item("Zoom Out", ks(KeyEvent.VK_MINUS, MENU), e -> zoom(-1)));
        view.add(item("Reset Zoom", ks(KeyEvent.VK_0, MENU), e -> zoom(0)));
        view.addSeparator();
        view.add(item("Expand All", e -> expandAll(true)));
        view.add(item("Collapse All", e -> expandAll(false)));
        bar.add(view);

        JMenu settingsMenu = new JMenu("Settings");
        settingsMenu.add(item("Decompiler Options…", ks(KeyEvent.VK_COMMA, MENU), e -> editOptions()));
        bar.add(settingsMenu);

        JMenu help = new JMenu("Help");
        help.add(item("Decompiler Log…", e -> showLog()));
        help.add(item("About", e -> about()));
        bar.add(help);
        return bar;
    }

    private void rebuildRecentMenu() {
        recentMenu.removeAll();
        List<File> recent = settings.recentFiles();
        for (File f : recent) {
            JMenuItem mi = new JMenuItem(f.getName());
            mi.setToolTipText(f.getPath());
            mi.addActionListener(e -> open(f));
            recentMenu.add(mi);
        }
        if (recent.isEmpty()) {
            JMenuItem none = new JMenuItem("(none)");
            none.setEnabled(false);
            recentMenu.add(none);
        } else {
            recentMenu.addSeparator();
            recentMenu.add(item("Clear Recent", e -> {
                settings.clearRecentFiles();
                rebuildRecentMenu();
            }));
        }
    }

    private void showTreePopup(int x, int y) {
        ArchiveTreeModel.Item it = selectedItem();
        if (it == null) return;
        JPopupMenu m = new JPopupMenu();
        if (it.kind() == ArchiveTreeModel.Kind.CLASS) {
            String cn = it.archive().classOfPath(it.path());
            m.add(item("Copy Qualified Name", e -> copyToClipboard(ClassPaths.dotted(cn))));
        }
        m.add(item("Copy Path", e -> copyToClipboard(it.path().isEmpty() ? it.archive().file().getPath() : it.path())));
        m.addSeparator();
        m.add(item("Save All Sources…", e -> saveAllSources()));
        m.add(item("Load Mappings…", e -> loadMappings()));
        if (it.archive() instanceof RemappedArchive r) {
            m.add(item("Change Mapping Direction…", e -> changeMappingDirection()));
            m.add(item("Remove Mappings", e -> removeMappings(r)));
        }
        m.add(item("Close Archive", e -> closeArchive(it.archive())));
        m.show(tree, x, y);
    }

    private static void copyToClipboard(String s) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(s), null);
    }

    // ---- opening -------------------------------------------------------------------------------

    public void openFiles(List<File> files) {
        for (File f : files) open(f);
    }

    private void chooseAndOpen() {
        JFileChooser fc = new JFileChooser(settings.lastDirectory());
        fc.setDialogTitle("Open");
        fc.setMultiSelectionEnabled(true);
        fc.setFileFilter(new FileNameExtensionFilter("Java archives and classes (jar, class, zip, war, ear, jmod)",
                "jar", "class", "zip", "war", "ear", "jmod"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        settings.setLastDirectory(fc.getCurrentDirectory());
        openFiles(List.of(fc.getSelectedFiles()));
    }

    public void open(File file) {
        open(file, file.getName(), true);
    }

    private void open(File file, String displayName, boolean remember) {
        File abs = file.getAbsoluteFile();
        for (Archive a : archives) {
            if (a.file().equals(abs)) {
                selectNode(treeModel.archiveNode(a));
                return;
            }
        }
        if (!abs.isFile()) {
            JOptionPane.showMessageDialog(this, "File not found:\n" + abs, APP, JOptionPane.ERROR_MESSAGE);
            return;
        }
        setBusy(true, "Opening " + displayName + "…");
        new SwingWorker<Archive, Void>() {
            @Override
            protected Archive doInBackground() throws Exception {
                Archive a = Archive.open(abs);
                a.entries(); // index off the EDT
                return a;
            }

            @Override
            protected void done() {
                setBusy(false, null);
                try {
                    Archive a = get();
                    archives.add(a);
                    DefaultMutableTreeNode node = treeModel.addArchive(a);
                    TreePath path = new TreePath(node.getPath());
                    tree.expandPath(path);
                    // Expand single-child chains so the first package is visible.
                    DefaultMutableTreeNode n = node;
                    while (n.getChildCount() == 1 && !n.getFirstChild().isLeaf()) {
                        n = (DefaultMutableTreeNode) n.getFirstChild();
                        tree.expandPath(new TreePath(n.getPath()));
                    }
                    tree.scrollPathToVisible(path);
                    if (remember) {
                        settings.addRecentFile(abs);
                        rebuildRecentMenu();
                    }
                    int classes = a.outerClassPaths().size();
                    status(a.name() + ": " + classes + " classes, " + a.entries().size() + " entries");
                    // A lone class file: show it right away.
                    if (a instanceof ClassFileArchive && classes == 1) {
                        openEntry(a, a.outerClassPaths().getFirst());
                        selectNode(treeModel.find(a, a.outerClassPaths().getFirst()));
                    }
                    Settings.RememberedMappings rm = remember ? settings.recallMappings(abs) : null;
                    if (rm != null && rm.file().exists()) {
                        applyMappings(a, rm.file(), rm.from(), rm.to(), false);
                    }
                } catch (Exception ex) {
                    Throwable t = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(MainFrame.this, "Could not open " + displayName + ":\n" + t.getMessage(),
                            APP, JOptionPane.ERROR_MESSAGE);
                    status("Failed to open " + displayName);
                }
                updateTitle();
            }
        }.execute();
    }

    private void setBusy(boolean on, String message) {
        openingCount += on ? 1 : -1;
        busy.setVisible(openingCount > 0);
        if (message != null) status(message);
    }

    /** Opens (or focuses) the tab for an entry. */
    private SourceTab openEntry(Archive archive, String path) {
        String key = SourceTab.key(archive, path);
        for (int i = 0; i < tabs.getTabCount(); i++) {
            if (tabs.getComponentAt(i) instanceof SourceTab t && t.key().equals(key)) {
                tabs.setSelectedIndex(i);
                return t;
            }
        }
        String lower = path.toLowerCase(Locale.ROOT);
        if (!archive.isClass(path) && NESTED_ARCHIVES.stream().anyMatch(lower::endsWith)) {
            openNested(archive, path);
            return null;
        }

        SourceTab tab = new SourceTab(archive, path);
        tab.applyTheme(settings.fontSize());
        FileDrop.install(tab.textArea(), this::openFiles);
        tabs.addTab(tab.title(), archive.isClass(path) ? Icons.CLASS : Icons.RESOURCE, tab, archive.name() + " — " + path);
        tabs.setSelectedComponent(tab);
        centerCards.show(center, "tabs");
        load(tab);
        return tab;
    }

    private void load(SourceTab tab) {
        if (tab.archive.isClass(tab.path)) {
            tab.showLoading();
            var future = service.decompile(tab.archive, tab.path);
            tab.setPending(future);
            if (!future.isDone()) setBusy(true, "Decompiling " + ClassPaths.dotted(tab.archive.classOfPath(tab.path)) + "…");
            boolean wasDone = future.isDone();
            future.whenComplete((src, err) -> SwingUtilities.invokeLater(() -> {
                if (!wasDone) setBusy(false, null);
                if (future.isCancelled()) return;
                if (err != null) {
                    tab.showError(err);
                    status("Decompilation failed for " + tab.path);
                } else {
                    tab.setContent(src, org.fife.ui.rsyntaxtextarea.SyntaxConstants.SYNTAX_STYLE_JAVA);
                    if (!wasDone) status("Decompiled " + ClassPaths.dotted(tab.archive.classOfPath(tab.path)));
                }
            }));
        } else {
            try {
                tab.showResource(tab.archive.read(tab.path));
            } catch (IOException ex) {
                tab.showError(ex);
            }
        }
    }

    private void openNested(Archive outer, String path) {
        try {
            Path dir = Files.createTempDirectory("vineflower-gui-");
            dir.toFile().deleteOnExit();
            Path f = dir.resolve(ClassPaths.fileName(path));
            Files.write(f, outer.read(path));
            f.toFile().deleteOnExit();
            open(f.toFile(), outer.name() + "!/" + path, false);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Could not extract " + path + ":\n" + ex.getMessage(), APP, JOptionPane.ERROR_MESSAGE);
        }
    }

    private void openAndReveal(Archive archive, String path, String query, boolean matchCase, int line) {
        if (!archives.contains(archive)) return;
        SourceTab t = openEntry(archive, path);
        if (t != null) {
            t.reveal(query, matchCase, line);
            revealInTree(t);
        }
    }

    // ---- tabs ----------------------------------------------------------------------------------

    private SourceTab currentTab() {
        return tabs.getSelectedComponent() instanceof SourceTab t ? t : null;
    }

    private void closeTab(int index) {
        if (index < 0 || index >= tabs.getTabCount()) return;
        if (tabs.getComponentAt(index) instanceof SourceTab t) t.cancelPending();
        tabs.removeTabAt(index);
        if (tabs.getTabCount() == 0) centerCards.show(center, "welcome");
    }

    private void closeOtherTabs() {
        Component keep = tabs.getSelectedComponent();
        for (int i = tabs.getTabCount() - 1; i >= 0; i--) {
            if (tabs.getComponentAt(i) != keep) closeTab(i);
        }
    }

    private void closeAllTabs() {
        for (int i = tabs.getTabCount() - 1; i >= 0; i--) closeTab(i);
    }

    private void cycleTab(int delta) {
        int n = tabs.getTabCount();
        if (n > 0) tabs.setSelectedIndex(((tabs.getSelectedIndex() + delta) % n + n) % n);
    }

    private void onTabChanged() {
        SourceTab t = currentTab();
        if (t == null) {
            classInfo.setText(" ");
        } else if (t.archive.isClass(t.path)) {
            try {
                int major = ClassFiles.parse(t.archive.read(t.path)).majorVersion();
                classInfo.setText(ClassFiles.javaVersion(major) + " (class v" + major + ")");
            } catch (Exception e) {
                classInfo.setText(" ");
            }
        } else {
            classInfo.setText(" ");
        }
        updateTitle();
    }

    private void updateTitle() {
        SourceTab t = currentTab();
        setTitle(t == null ? APP : t.title() + " — " + t.archive.name() + " — " + APP);
    }

    private void revealInTree(SourceTab t) {
        if (t == null) return;
        selectNode(treeModel.find(t.archive, t.path));
    }

    private void selectNode(DefaultMutableTreeNode node) {
        if (node == null) return;
        TreePath p = new TreePath(node.getPath());
        tree.setSelectionPath(p);
        tree.scrollPathToVisible(p);
    }

    private void goToLine() {
        SourceTab t = currentTab();
        if (t == null) return;
        String s = JOptionPane.showInputDialog(this, "Line number:", "Go to Line", JOptionPane.PLAIN_MESSAGE);
        if (s == null) return;
        try {
            t.reveal(null, false, Integer.parseInt(s.strip()));
        } catch (NumberFormatException ignored) {
        }
    }

    // ---- actions -------------------------------------------------------------------------------

    private ArchiveTreeModel.Item selectedItem() {
        TreePath p = tree.getSelectionPath();
        if (p == null) return null;
        return ((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject() instanceof ArchiveTreeModel.Item it ? it : null;
    }

    /** The archive the user is most likely acting on: tree selection, then current tab, then the only one open. */
    private Archive contextArchive() {
        ArchiveTreeModel.Item it = selectedItem();
        if (it != null) return it.archive();
        SourceTab t = currentTab();
        if (t != null) return t.archive;
        return archives.size() == 1 ? archives.getFirst() : null;
    }

    private void closeArchive(Archive a) {
        if (a == null) return;
        for (int i = tabs.getTabCount() - 1; i >= 0; i--) {
            if (tabs.getComponentAt(i) instanceof SourceTab t && t.archive == a) closeTab(i);
        }
        treeModel.removeArchive(a);
        archives.remove(a);
        service.forget(a);
        try {
            a.close();
        } catch (IOException ignored) {
        }
        status("Closed " + a.name());
        updateTitle();
    }

    // ---- mappings ------------------------------------------------------------------------------

    private Archive pickArchive(String title) {
        Archive a = contextArchive();
        if (a != null || archives.isEmpty()) return a;
        Object choice = JOptionPane.showInputDialog(this, "Archive:", title, JOptionPane.PLAIN_MESSAGE, null,
                archives.toArray(), archives.getFirst());
        return choice instanceof Archive chosen ? chosen : null;
    }

    private void loadMappings() {
        Archive target = pickArchive("Load Mappings");
        if (target == null) {
            if (archives.isEmpty()) JOptionPane.showMessageDialog(this, "Open a jar or class file first.", APP, JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        JFileChooser fc = new JFileChooser(settings.lastMappingDirectory());
        fc.setDialogTitle("Load Mappings for " + baseOf(target).name());
        fc.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        fc.addChoosableFileFilter(new FileNameExtensionFilter(
                "Mapping files (Tiny, Enigma, ProGuard/R8, SRG, TSRG, CSRG, XSRG, JAM, JOBF, Recaf, IntelliJ, Parchment, zip/jar)",
                "tiny", "tinyv2", "mapping", "mappings", "txt", "srg", "tsrg", "tsrg2", "csrg", "xsrg", "jam", "jobf",
                "xml", "json", "zip", "jar"));
        fc.setAcceptAllFileFilterUsed(true);
        fc.setFileFilter(fc.getChoosableFileFilters()[fc.getChoosableFileFilters().length - 1]);
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        settings.setLastMappingDirectory(fc.getCurrentDirectory());
        applyMappings(target, fc.getSelectedFile(), null, null, true);
    }

    private static Archive baseOf(Archive a) {
        return a instanceof RemappedArchive r ? r.base() : a;
    }

    /**
     * Loads a mapping file and applies it to {@code target} (replacing mappings already applied).
     * When {@code from}/{@code to} are null the direction is detected, asking the user if it is unclear.
     */
    private void applyMappings(Archive target, File file, String from, String to, boolean interactive) {
        Archive base = baseOf(target);
        setBusy(true, "Loading mappings " + file.getName() + "…");
        new SwingWorker<Object[], Void>() {
            @Override
            protected Object[] doInBackground() throws Exception {
                MappingLoader.MappingSet set = MappingLoader.load(file.toPath());
                Mappings.Suggestion s = Mappings.suggest(set, base);
                return new Object[]{set, s};
            }

            @Override
            protected void done() {
                setBusy(false, null);
                MappingLoader.MappingSet set;
                Mappings.Suggestion s;
                try {
                    Object[] r = get();
                    set = (MappingLoader.MappingSet) r[0];
                    s = (Mappings.Suggestion) r[1];
                } catch (Exception ex) {
                    mappingError(file, ex, interactive);
                    return;
                }
                String f = from;
                String t = to;
                if (f == null || t == null || !set.namespaces().contains(f) || !set.namespaces().contains(t)) {
                    f = s.from();
                    t = s.to();
                    boolean ask = set.namespaces().size() > 2 || !s.confident();
                    if (ask && interactive) {
                        String[] chosen = NamespaceDialog.choose(MainFrame.this, base.name(), set, s);
                        if (chosen == null) {
                            status("Mappings not applied");
                            return;
                        }
                        f = chosen[0];
                        t = chosen[1];
                    }
                }
                buildRemapped(target, base, set, f, t, interactive);
            }
        }.execute();
    }

    private void buildRemapped(Archive current, Archive base, MappingLoader.MappingSet set, String from, String to, boolean interactive) {
        setBusy(true, "Applying " + set.displayName() + "…");
        new SwingWorker<RemappedArchive, Void>() {
            @Override
            protected RemappedArchive doInBackground() throws Exception {
                RemappedArchive r = new RemappedArchive(base, new Mappings(set, from, to));
                r.entries();
                return r;
            }

            @Override
            protected void done() {
                setBusy(false, null);
                RemappedArchive r;
                try {
                    r = get();
                } catch (Exception ex) {
                    mappingError(set.source().toFile(), ex, interactive);
                    return;
                }
                if (!archives.contains(current)) return; // closed meanwhile
                replaceArchive(current, r);
                settings.rememberMappings(base.file(), set.source().toFile(), from, to);
                int classes = (int) base.entries().stream().filter(base::isClass).count();
                status("Applied " + r.mappings().describe() + ": renamed " + r.renamedClasses() + " of " + classes + " classes");
                if (interactive && r.renamedClasses() == 0 && !r.mappings().hasArgs()) {
                    JOptionPane.showMessageDialog(MainFrame.this,
                            "The mappings were applied, but no class in " + base.name() + " was renamed.\n"
                                    + "If members or referenced classes are not renamed either, try Mappings → Change Direction.",
                            APP, JOptionPane.INFORMATION_MESSAGE);
                }
            }
        }.execute();
    }

    private void mappingError(File file, Exception ex, boolean interactive) {
        Throwable t = ex.getCause() != null ? ex.getCause() : ex;
        status("Could not load mappings " + file.getName());
        String msg = "Could not load mappings from " + file.getName() + ":\n" + (t.getMessage() != null ? t.getMessage() : t.toString());
        if (interactive) JOptionPane.showMessageDialog(this, msg, APP, JOptionPane.ERROR_MESSAGE);
        else onDecompilerMessage("WARN: " + msg);
    }

    private void changeMappingDirection() {
        if (!(contextArchive() instanceof RemappedArchive r)) {
            JOptionPane.showMessageDialog(this, "Select an archive with mappings applied.", APP, JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        MappingLoader.MappingSet set = r.mappings().set();
        Mappings.Suggestion s = new Mappings.Suggestion(r.mappings().from(), r.mappings().to(), Mappings.suggest(set, r.base()).matches());
        String[] chosen = NamespaceDialog.choose(this, r.base().name(), set, s);
        if (chosen != null) buildRemapped(r, r.base(), set, chosen[0], chosen[1], true);
    }

    private void removeMappings(Archive a) {
        if (!(a instanceof RemappedArchive r)) return;
        replaceArchive(r, r.base());
        settings.forgetMappings(r.base().file());
        status("Removed mappings from " + r.base().name());
    }

    private void mappingInfo() {
        Archive a = contextArchive();
        if (!(a instanceof RemappedArchive r)) {
            JOptionPane.showMessageDialog(this, a == null ? "No archive selected." : a.name() + " has no mappings applied.",
                    "Mapping Info", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        Mappings m = r.mappings();
        MappingLoader.MappingSet set = m.set();
        JOptionPane.showMessageDialog(this, "<html><table>"
                        + row("Archive", r.base().file().getPath())
                        + row("Mappings", set.source().toString())
                        + row("Format", set.formatName())
                        + row("Namespaces", String.join(", ", set.namespaces()))
                        + row("Applied", m.from() + " → " + m.to())
                        + row("Classes in mappings", String.valueOf(set.classCount()))
                        + row("Classes renamed", String.valueOf(r.renamedClasses()))
                        + row("Parameter names", m.hasArgs() ? "yes" : "no")
                        + row("Comments → javadoc", m.hasComments() ? "yes" : "no")
                        + "</table></html>",
                "Mapping Info", JOptionPane.INFORMATION_MESSAGE);
    }

    private static String row(String k, String v) {
        return "<tr><td><b>" + k + "</b></td><td>" + v.replace("&", "&amp;").replace("<", "&lt;") + "</td></tr>";
    }

    /** Swaps an archive for another view of the same file, keeping its tree position and reopening its tabs. */
    private void replaceArchive(Archive old, Archive replacement) {
        List<String> openBasePaths = new ArrayList<>();
        String selectedBasePath = null;
        SourceTab current = currentTab();
        for (int i = tabs.getTabCount() - 1; i >= 0; i--) {
            if (tabs.getComponentAt(i) instanceof SourceTab t && t.archive == old) {
                String bp = old instanceof RemappedArchive r ? r.basePath(t.path) : t.path;
                openBasePaths.addFirst(bp);
                if (t == current) selectedBasePath = bp;
                closeTab(i);
            }
        }
        archives.set(archives.indexOf(old), replacement);
        service.forget(old);
        DefaultMutableTreeNode node = treeModel.replaceArchive(old, replacement);
        TreePath path = new TreePath(node.getPath());
        tree.expandPath(path);
        DefaultMutableTreeNode n = node;
        while (n.getChildCount() == 1 && !n.getFirstChild().isLeaf()) {
            n = (DefaultMutableTreeNode) n.getFirstChild();
            tree.expandPath(new TreePath(n.getPath()));
        }
        SourceTab select = null;
        for (String bp : openBasePaths) {
            String p = replacement instanceof RemappedArchive r ? r.mappedPath(bp) : bp;
            if (p == null) continue;
            SourceTab t = openEntry(replacement, p);
            if (bp.equals(selectedBasePath)) select = t;
        }
        if (select != null) {
            tabs.setSelectedComponent(select);
            revealInTree(select);
        } else {
            tree.setSelectionPath(path);
        }
        updateTitle();
    }

    private void saveCurrentSource() {
        SourceTab t = currentTab();
        if (t == null) return;
        JFileChooser fc = new JFileChooser(settings.lastDirectory());
        fc.setDialogTitle("Save Source");
        fc.setSelectedFile(new File(fc.getCurrentDirectory(), t.title()));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (!confirmOverwrite(f)) return;
        settings.setLastDirectory(fc.getCurrentDirectory());
        try {
            Files.writeString(f.toPath(), t.text(), StandardCharsets.UTF_8);
            status("Saved " + f);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Could not save:\n" + ex.getMessage(), APP, JOptionPane.ERROR_MESSAGE);
        }
    }

    private boolean confirmOverwrite(File f) {
        return !f.exists() || JOptionPane.showConfirmDialog(this, f.getName() + " already exists. Replace it?", APP,
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    private void saveAllSources() {
        Archive a = contextArchive();
        if (a == null) {
            if (archives.isEmpty()) return;
            Object choice = JOptionPane.showInputDialog(this, "Archive to export:", "Save All Sources",
                    JOptionPane.PLAIN_MESSAGE, null, archives.toArray(), archives.getFirst());
            if (!(choice instanceof Archive chosen)) return;
            a = chosen;
        }
        Archive archive = a;
        JFileChooser fc = new JFileChooser(settings.lastDirectory());
        fc.setDialogTitle("Save All Sources");
        fc.setFileFilter(new FileNameExtensionFilter("Zip archive", "zip"));
        fc.setSelectedFile(new File(fc.getCurrentDirectory(), ExportService.suggestedName(archive)));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File target = fc.getSelectedFile();
        if (!target.getName().contains(".")) target = new File(target.getPath() + ".zip");
        if (!confirmOverwrite(target)) return;
        settings.setLastDirectory(fc.getCurrentDirectory());

        File out = target;
        JDialog dlg = new JDialog(this, "Save All Sources", true);
        JProgressBar bar = new JProgressBar(0, 100);
        bar.setStringPainted(true);
        JLabel label = new JLabel("Decompiling " + archive.name() + "…");
        JButton cancel = new JButton("Cancel");
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        p.add(label, BorderLayout.NORTH);
        p.add(bar, BorderLayout.CENTER);
        JPanel south = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 0, 0));
        south.add(cancel);
        p.add(south, BorderLayout.SOUTH);
        dlg.setContentPane(p);
        dlg.setSize(420, 140);
        dlg.setLocationRelativeTo(this);
        dlg.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);

        SwingWorker<Boolean, Void> w = new SwingWorker<>() {
            @Override
            protected Boolean doInBackground() throws Exception {
                return exporter.export(archive, out, (done, total) -> SwingUtilities.invokeLater(() -> {
                    bar.setValue(total == 0 ? 100 : done * 100 / total);
                    bar.setString(done + " / " + total + " classes");
                }), this::isCancelled);
            }

            @Override
            protected void done() {
                dlg.dispose();
                if (isCancelled()) {
                    status("Export cancelled");
                    return;
                }
                try {
                    if (get()) status("Saved all sources to " + out);
                } catch (Exception ex) {
                    Throwable t = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(MainFrame.this, "Export failed:\n" + t, APP, JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        cancel.addActionListener(e -> {
            w.cancel(false);
            label.setText("Cancelling after the current batch…");
            cancel.setEnabled(false);
        });
        w.execute();
        dlg.setVisible(true);
    }

    private void goToClass() {
        if (archives.isEmpty()) return;
        new GoToClassDialog(this, List.copyOf(archives), (a, p) -> {
            openEntry(a, p);
            selectNode(treeModel.find(a, p));
        }).setVisible(true);
    }

    private void openSearch(SearchDialog.Mode mode) {
        if (archives.isEmpty()) return;
        if (searchDialog == null) {
            searchDialog = new SearchDialog(this, service, () -> List.copyOf(archives), this::openAndReveal);
        }
        if (mode != null) searchDialog.setMode(mode);
        SourceTab t = currentTab();
        searchDialog.showFor(contextArchive(), t == null ? null : t.selectedText());
    }

    private void editOptions() {
        DecompilerOptions current = service.options();
        DecompilerOptions edited = OptionsDialog.edit(this, current);
        if (edited == null || edited.equals(current)) return;
        settings.setDecompilerOptions(edited);
        service.setOptions(edited);
        for (int i = 0; i < tabs.getTabCount(); i++) {
            if (tabs.getComponentAt(i) instanceof SourceTab t && t.archive.isClass(t.path)) {
                t.cancelPending();
                load(t);
            }
        }
        status("Decompiler options updated");
    }

    private void setDarkTheme(boolean dark) {
        settings.setDarkTheme(dark);
        if (dark) FlatDarkLaf.setup();
        else FlatLightLaf.setup();
        FlatLaf.updateUI();
        for (int i = 0; i < tabs.getTabCount(); i++) {
            if (tabs.getComponentAt(i) instanceof SourceTab t) t.applyTheme(settings.fontSize());
        }
        if (searchDialog != null) SwingUtilities.updateComponentTreeUI(searchDialog);
        tree.setCellRenderer(new TreeRenderer());
    }

    private void zoom(int dir) {
        int size = dir == 0 ? 13 : Math.max(8, Math.min(40, settings.fontSize() + dir));
        settings.setFontSize(size);
        for (int i = 0; i < tabs.getTabCount(); i++) {
            if (tabs.getComponentAt(i) instanceof SourceTab t) t.applyTheme(size);
        }
    }

    private void expandAll(boolean expand) {
        if (expand) {
            for (int i = 0; i < tree.getRowCount(); i++) tree.expandRow(i);
        } else {
            for (int i = tree.getRowCount() - 1; i >= 0; i--) tree.collapseRow(i);
        }
    }

    private void onDecompilerMessage(String message) {
        SwingUtilities.invokeLater(() -> {
            if (log.length() > 2_000_000) log.delete(0, log.length() / 2);
            log.append(message).append('\n');
            String first = message.lines().findFirst().orElse("");
            status.setText(first.length() > 140 ? first.substring(0, 140) + "…" : first);
            status.setToolTipText("Double-click to open the decompiler log");
        });
    }

    private void showLog() {
        JDialog d = new JDialog(this, "Decompiler Log", false);
        JTextArea ta = new JTextArea(log.length() == 0 ? "No warnings or errors so far." : log.toString());
        ta.setEditable(false);
        ta.setFont(SourceTab.editorFont(12));
        d.setContentPane(new JScrollPane(ta));
        d.setSize(820, 480);
        d.setLocationRelativeTo(this);
        d.setVisible(true);
    }

    private void about() {
        java.util.Properties p = new java.util.Properties();
        try (var in = MainFrame.class.getResourceAsStream("/dev/andrewd1/vfgui/version.properties")) {
            if (in != null) p.load(in);
        } catch (IOException ignored) {
        }
        JOptionPane.showMessageDialog(this,
                "<html><b>" + APP + "</b> " + p.getProperty("version", "") + "<br>A JD-GUI style Java decompiler front-end.<br><br>"
                        + "Decompiler: Vineflower " + p.getProperty("vineflower", "") + "<br>"
                        + "Java runtime: " + System.getProperty("java.version") + "</html>",
                "About", JOptionPane.INFORMATION_MESSAGE);
    }

    private void status(String s) {
        status.setText(s);
        status.setToolTipText(null);
    }

    private void exit() {
        boolean max = (getExtendedState() & Frame.MAXIMIZED_BOTH) != 0;
        settings.setWindowMaximized(max);
        if (!max) settings.setWindowBounds(getBounds());
        settings.setDividerLocation(split.getDividerLocation());
        settings.flush();
        for (Archive a : archives) {
            try {
                a.close();
            } catch (IOException ignored) {
            }
        }
        dispose();
        System.exit(0);
    }

    /** Icons per node kind. */
    private static final class TreeRenderer extends DefaultTreeCellRenderer {
        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel, boolean expanded, boolean leaf, int row, boolean hasFocus) {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
            if (((DefaultMutableTreeNode) value).getUserObject() instanceof ArchiveTreeModel.Item it) {
                switch (it.kind()) {
                    case ARCHIVE -> {
                        setIcon(Icons.ARCHIVE);
                        setToolTipText(it.archive().file().getPath());
                    }
                    case PACKAGE -> setIcon(Icons.folder());
                    case CLASS -> setIcon(Icons.CLASS);
                    case RESOURCE -> setIcon(Icons.RESOURCE);
                }
                if (it.kind() == ArchiveTreeModel.Kind.ARCHIVE) setFont(getFont().deriveFont(Font.BOLD));
                else setFont(tree.getFont());
            }
            return this;
        }
    }
}
