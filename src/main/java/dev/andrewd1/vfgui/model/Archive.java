package dev.andrewd1.vfgui.model;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * An opened input (jar, zip, single class file...) exposing its entries by path.
 * Paths use '/' separators and never denote directories.
 */
public abstract class Archive implements Closeable {
    private final File file;
    private List<String> entries;
    private Map<String, String> classIndex;   // internal class name -> entry path
    private Map<String, String> pathToClass;  // entry path -> internal class name

    protected Archive(File file) {
        this.file = file;
    }

    public File file() {
        return file;
    }

    public String name() {
        return file.getName();
    }

    /** Lists the file entries (no directories), in archive order. */
    protected abstract List<String> listEntries() throws IOException;

    public abstract byte[] read(String path) throws IOException;

    /** Prefix stripped from class entry paths to get the internal class name, or null if this is not a class path. */
    protected String classNameForPath(String path) {
        return ClassPaths.internalName(path, isJmod());
    }

    protected boolean isJmod() {
        return false;
    }

    public synchronized List<String> entries() {
        ensureIndexed();
        return entries;
    }

    /** Maps an internal class name (e.g. {@code com/foo/Bar$Inner}) to its entry path. Base versions win over multi-release copies. */
    public synchronized String pathOfClass(String internalName) {
        ensureIndexed();
        return classIndex.get(internalName);
    }

    /** The internal class name for an entry path, or null if the path is not a class. */
    public synchronized String classOfPath(String path) {
        ensureIndexed();
        return pathToClass.get(path);
    }

    public boolean isClass(String path) {
        return classOfPath(path) != null;
    }

    /** All class entry paths that are top-level (not inner classes with an existing outer). */
    public synchronized List<String> outerClassPaths() {
        ensureIndexed();
        List<String> out = new ArrayList<>();
        for (String p : entries) {
            if (pathToClass.containsKey(p) && !ClassPaths.isInnerWithOuter(p, this::containsPath)) {
                out.add(p);
            }
        }
        return out;
    }

    /** Paths of the given outer class plus all of its nested classes (siblings named {@code Outer$...}). */
    public synchronized List<String> classFamily(String outerPath) {
        ensureIndexed();
        List<String> out = new ArrayList<>();
        out.add(outerPath);
        String prefix = outerPath.substring(0, outerPath.length() - ".class".length()) + "$";
        for (String p : entries) {
            if (p.startsWith(prefix) && p.endsWith(".class") && p.indexOf('/', prefix.length()) < 0) {
                out.add(p);
            }
        }
        return out;
    }

    private boolean containsPath(String path) {
        return pathToClass.containsKey(path);
    }

    private void ensureIndexed() {
        if (entries != null) return;
        List<String> list;
        try {
            list = listEntries();
        } catch (IOException e) {
            list = List.of();
        }
        Map<String, String> index = new HashMap<>();
        Map<String, String> reverse = new HashMap<>();
        for (String p : list) {
            String cn = classNameForPath(p);
            if (cn == null) continue;
            reverse.put(p, cn);
            String existing = index.get(cn);
            // Prefer the non-multi-release copy.
            if (existing == null || (existing.startsWith("META-INF/versions/") && !p.startsWith("META-INF/versions/"))) {
                index.put(cn, p);
            }
        }
        this.entries = Collections.unmodifiableList(list);
        this.classIndex = index;
        this.pathToClass = reverse;
    }

    /** Extra properties passed to Vineflower when decompiling this archive (e.g. a javadoc provider). */
    public Map<String, Object> decompilerProperties() {
        return Map.of();
    }

    /** A stable id used for tab/cache keys. */
    public String id() {
        return file.getAbsolutePath();
    }

    @Override
    public String toString() {
        return name();
    }

    public static Archive open(File file) throws IOException {
        String n = file.getName().toLowerCase();
        if (n.endsWith(".class")) {
            return new ClassFileArchive(file);
        }
        return new ZipArchive(file);
    }
}
