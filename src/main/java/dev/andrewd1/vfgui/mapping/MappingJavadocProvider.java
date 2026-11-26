package dev.andrewd1.vfgui.mapping;

import net.fabricmc.fernflower.api.IFabricJavadocProvider;
import net.fabricmc.mappingio.tree.MappingTree;
import org.jetbrains.java.decompiler.struct.StructClass;
import org.jetbrains.java.decompiler.struct.StructField;
import org.jetbrains.java.decompiler.struct.StructMethod;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Feeds comments from mapping files into Vineflower as javadoc. Vineflower sees remapped ("to")
 * names, so mappings are indexed by their target names.
 */
final class MappingJavadocProvider implements IFabricJavadocProvider {
    private record ClassDocs(MappingTree.ClassMapping cls, Map<String, MappingTree.MethodMapping> methods,
                             Map<String, MappingTree.FieldMapping> fields) {}

    private final Mappings mappings;
    private final ArchiveRemapper remapper;
    private volatile Map<String, MappingTree.ClassMapping> byTarget;
    private final Map<String, ClassDocs> docs = new ConcurrentHashMap<>();

    MappingJavadocProvider(Mappings mappings, ArchiveRemapper remapper) {
        this.mappings = mappings;
        this.remapper = remapper;
    }

    private ClassDocs docsFor(String targetName) {
        if (byTarget == null) {
            synchronized (this) {
                if (byTarget == null) {
                    Map<String, MappingTree.ClassMapping> m = new HashMap<>();
                    for (MappingTree.ClassMapping c : mappings.tree().getClasses()) m.put(remapper.map(c.getSrcName()), c);
                    byTarget = m;
                }
            }
        }
        MappingTree.ClassMapping c = byTarget.get(targetName);
        if (c == null) return null;
        return docs.computeIfAbsent(targetName, k -> {
            Map<String, MappingTree.MethodMapping> methods = new HashMap<>();
            for (MappingTree.MethodMapping m : c.getMethods()) {
                if (m.getSrcDesc() == null) continue;
                methods.put(remapper.mapMethodName(c.getSrcName(), m.getSrcName(), m.getSrcDesc()) + remapper.mapMethodDesc(m.getSrcDesc()), m);
            }
            Map<String, MappingTree.FieldMapping> fields = new HashMap<>();
            for (MappingTree.FieldMapping f : c.getFields()) {
                String desc = f.getSrcDesc() == null ? "" : remapper.mapDesc(f.getSrcDesc());
                fields.put(remapper.mapFieldName(c.getSrcName(), f.getSrcName(), f.getSrcDesc()) + ":" + desc, f);
            }
            return new ClassDocs(c, methods, fields);
        });
    }

    @Override
    public String getClassDoc(StructClass structClass) {
        ClassDocs d = docsFor(structClass.qualifiedName);
        return d == null ? null : clean(d.cls().getComment());
    }

    @Override
    public String getFieldDoc(StructClass structClass, StructField structField) {
        ClassDocs d = docsFor(structClass.qualifiedName);
        if (d == null) return null;
        MappingTree.FieldMapping f = d.fields().get(structField.getName() + ":" + structField.getDescriptor());
        if (f == null) f = d.fields().get(structField.getName() + ":");
        return f == null ? null : clean(f.getComment());
    }

    @Override
    public String getMethodDoc(StructClass structClass, StructMethod structMethod) {
        ClassDocs d = docsFor(structClass.qualifiedName);
        if (d == null) return null;
        MappingTree.MethodMapping m = d.methods().get(structMethod.getName() + structMethod.getDescriptor());
        if (m == null) return null;
        StringBuilder sb = new StringBuilder();
        if (m.getComment() != null) sb.append(m.getComment().strip());
        boolean first = true;
        for (MappingTree.MethodArgMapping a : m.getArgs()) {
            String name = Mappings.blankToNull(a.getDstName(mappings.toId()));
            if (a.getComment() == null || name == null) continue;
            if (first && !sb.isEmpty()) sb.append("\n");
            first = false;
            sb.append("\n@param ").append(name).append(' ').append(a.getComment().strip());
        }
        return sb.isEmpty() ? null : clean(sb.toString().strip());
    }

    /** Keeps a comment from closing the javadoc block early. */
    private static String clean(String s) {
        if (s == null || s.isBlank()) return null;
        return s.replace("*/", "*&#47;");
    }
}
