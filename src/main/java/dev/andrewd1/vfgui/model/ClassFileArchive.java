package dev.andrewd1.vfgui.model;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A loose .class file opened directly. Sibling nested-class files ({@code Outer$*.class}) in the same
 * directory are included so inner classes decompile correctly.
 */
public final class ClassFileArchive extends Archive {
    private final Map<String, File> files = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();
    private final String packagePrefix;

    public ClassFileArchive(File file) throws IOException {
        super(file);
        String internal = ClassFiles.parse(Files.readAllBytes(file.toPath())).className();
        int slash = internal.lastIndexOf('/');
        this.packagePrefix = slash < 0 ? "" : internal.substring(0, slash + 1);

        String base = file.getName().substring(0, file.getName().length() - ".class".length());
        add(file);
        File dir = file.getAbsoluteFile().getParentFile();
        File[] siblings = dir == null ? null : dir.listFiles((d, n) -> n.startsWith(base + "$") && n.endsWith(".class"));
        if (siblings != null) {
            for (File s : siblings) add(s);
        }
    }

    private void add(File f) throws IOException {
        // Present entries under their package path so the tree shows the right package.
        String path = packagePrefix + f.getName();
        files.put(path, f);
        names.put(path, ClassFiles.parse(Files.readAllBytes(f.toPath())).className());
    }

    @Override
    protected List<String> listEntries() {
        List<String> out = new ArrayList<>(files.keySet());
        out.sort(null);
        return out;
    }

    @Override
    protected String classNameForPath(String path) {
        return names.get(path);
    }

    @Override
    public byte[] read(String path) throws IOException {
        File f = files.get(path);
        if (f == null) throw new IOException("No such entry: " + path);
        return Files.readAllBytes(f.toPath());
    }

    @Override
    public void close() {}
}
