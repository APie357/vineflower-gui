package dev.andrewd1.vfgui.prefs;

import dev.andrewd1.vfgui.decompile.DecompilerOptions;

import java.awt.Rectangle;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Persistent user settings backed by {@link Preferences}. */
public final class Settings {
    private static final int MAX_RECENT = 10;
    private final Preferences root = Preferences.userRoot().node("dev/andrewd1/vfgui");
    private final Preferences options = root.node("decompiler-options");
    private final Preferences mappings = root.node("archive-mappings");

    /** Mappings remembered for an archive, re-applied when it is opened again. */
    public record RememberedMappings(File file, String from, String to) {}

    private static String key(File archive) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1")
                    .digest(archive.getAbsolutePath().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(h);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public void rememberMappings(File archive, File mappingFile, String from, String to) {
        mappings.put(key(archive), mappingFile.getAbsolutePath() + "\n" + from + "\n" + to);
    }

    public void forgetMappings(File archive) {
        mappings.remove(key(archive));
    }

    public RememberedMappings recallMappings(File archive) {
        String v = mappings.get(key(archive), null);
        if (v == null) return null;
        String[] parts = v.split("\n");
        return parts.length == 3 ? new RememberedMappings(new File(parts[0]), parts[1], parts[2]) : null;
    }

    public boolean darkTheme() {
        return root.getBoolean("darkTheme", false);
    }

    public void setDarkTheme(boolean dark) {
        root.putBoolean("darkTheme", dark);
    }

    public int fontSize() {
        return root.getInt("fontSize", 13);
    }

    public void setFontSize(int size) {
        root.putInt("fontSize", size);
    }

    public List<File> recentFiles() {
        List<File> out = new ArrayList<>();
        for (int i = 0; i < MAX_RECENT; i++) {
            String p = root.get("recent." + i, null);
            if (p != null) out.add(new File(p));
        }
        return out;
    }

    public void addRecentFile(File f) {
        List<File> list = recentFiles();
        File abs = f.getAbsoluteFile();
        list.remove(abs);
        list.addFirst(abs);
        saveRecent(list);
    }

    public void clearRecentFiles() {
        saveRecent(List.of());
    }

    private void saveRecent(List<File> list) {
        for (int i = 0; i < MAX_RECENT; i++) {
            if (i < list.size()) root.put("recent." + i, list.get(i).getPath());
            else root.remove("recent." + i);
        }
    }

    public File lastDirectory() {
        String p = root.get("lastDir", null);
        return p == null ? null : new File(p);
    }

    public void setLastDirectory(File dir) {
        if (dir != null) root.put("lastDir", dir.getAbsolutePath());
    }

    public File lastMappingDirectory() {
        String p = root.get("lastMappingDir", null);
        return p == null ? lastDirectory() : new File(p);
    }

    public void setLastMappingDirectory(File dir) {
        if (dir != null) root.put("lastMappingDir", dir.getAbsolutePath());
    }

    public Rectangle windowBounds() {
        String s = root.get("bounds", null);
        if (s == null) return null;
        String[] parts = s.split(",");
        if (parts.length != 4) return null;
        try {
            return new Rectangle(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public void setWindowBounds(Rectangle r) {
        root.put("bounds", r.x + "," + r.y + "," + r.width + "," + r.height);
    }

    public boolean windowMaximized() {
        return root.getBoolean("maximized", false);
    }

    public void setWindowMaximized(boolean m) {
        root.putBoolean("maximized", m);
    }

    public int dividerLocation() {
        return root.getInt("divider", 300);
    }

    public void setDividerLocation(int px) {
        root.putInt("divider", px);
    }

    public DecompilerOptions decompilerOptions() {
        Map<String, String> m = new LinkedHashMap<>();
        try {
            for (String k : options.keys()) m.put(k, options.get(k, null));
        } catch (BackingStoreException ignored) {
        }
        return new DecompilerOptions(m);
    }

    public void setDecompilerOptions(DecompilerOptions o) {
        try {
            options.clear();
        } catch (BackingStoreException ignored) {
        }
        o.overrides().forEach(options::put);
    }

    public void flush() {
        try {
            root.flush();
        } catch (BackingStoreException ignored) {
        }
    }
}
