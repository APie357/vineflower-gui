package dev.andrewd1.vfgui.mapping;

import dev.andrewd1.vfgui.model.Archive;
import net.fabricmc.fernflower.api.IFabricJavadocProvider;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;

import java.io.IOException;
import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An archive seen through mappings: class entries are renamed and their bytecode is remapped on read
 * (class, member, parameter and local names), so the tree, decompiler, search and export all work on
 * the mapped names without any special casing.
 */
public final class RemappedArchive extends Archive {
    private final Archive base;
    private final Mappings mappings;
    private final ArchiveRemapper remapper;
    private final List<String> entries = new ArrayList<>();
    private final Map<String, String> toBase = new HashMap<>();
    private final Map<String, String> fromBase = new HashMap<>();
    private final Map<String, String> classNames = new HashMap<>();
    private final Map<String, SoftReference<byte[]>> cache = new ConcurrentHashMap<>();
    private final MappingJavadocProvider javadoc;
    private final int renamedClasses;

    public RemappedArchive(Archive base, Mappings mappings) {
        super(base.file());
        this.base = base;
        this.mappings = mappings;
        this.remapper = new ArchiveRemapper(mappings, base);
        int renamed = 0;
        for (String p : base.entries()) {
            String cn = base.classOfPath(p);
            String mapped = p;
            String mappedName = null;
            if (cn != null) {
                mappedName = remapper.map(cn);
                if (!mappedName.equals(cn)) {
                    String suffix = cn + ".class";
                    if (p.endsWith(suffix)) mapped = p.substring(0, p.length() - suffix.length()) + mappedName + ".class";
                }
            }
            if (toBase.containsKey(mapped)) {
                // Two classes mapped to the same name: keep the second under its original name.
                mapped = p;
                mappedName = cn;
            }
            if (!mapped.equals(p)) renamed++;
            entries.add(mapped);
            toBase.put(mapped, p);
            fromBase.put(p, mapped);
            if (mappedName != null) classNames.put(mapped, mappedName);
        }
        this.renamedClasses = renamed;
        this.javadoc = mappings.hasComments() ? new MappingJavadocProvider(mappings, remapper) : null;
    }

    public Archive base() {
        return base;
    }

    public Mappings mappings() {
        return mappings;
    }

    public int renamedClasses() {
        return renamedClasses;
    }

    /** Entry path in this archive for a path in the base archive. */
    public String mappedPath(String basePath) {
        return fromBase.get(basePath);
    }

    /** Entry path in the base archive for a path in this archive. */
    public String basePath(String mappedPath) {
        return toBase.get(mappedPath);
    }

    @Override
    public String name() {
        return base.name() + " [" + mappings.set().displayName() + "]";
    }

    @Override
    public String id() {
        return base.id() + "#" + mappings.id();
    }

    @Override
    protected List<String> listEntries() {
        return entries;
    }

    @Override
    protected String classNameForPath(String path) {
        return classNames.get(path);
    }

    @Override
    public byte[] read(String path) throws IOException {
        String bp = toBase.get(path);
        if (bp == null) throw new IOException("No such entry: " + path);
        if (!classNames.containsKey(path)) return base.read(bp);
        SoftReference<byte[]> ref = cache.get(path);
        byte[] hit = ref == null ? null : ref.get();
        if (hit != null) return hit;
        byte[] out = remap(base.read(bp));
        cache.put(path, new SoftReference<>(out));
        return out;
    }

    private byte[] remap(byte[] in) throws IOException {
        try {
            ClassReader reader = new ClassReader(in);
            ClassWriter writer = new ClassWriter(0);
            ClassVisitor cv = new ClassRemapper(writer, remapper);
            if (mappings.hasArgs()) cv = new ParamNameApplier(cv, remapper, mappings.toId());
            reader.accept(cv, 0);
            return writer.toByteArray();
        } catch (RuntimeException e) {
            throw new IOException("Could not remap class: " + e, e);
        }
    }

    @Override
    public Map<String, Object> decompilerProperties() {
        return javadoc == null ? Map.of() : Map.of(IFabricJavadocProvider.PROPERTY_NAME, javadoc);
    }

    @Override
    public void close() throws IOException {
        base.close();
    }
}
