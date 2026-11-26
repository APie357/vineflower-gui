package dev.andrewd1.vfgui.mapping;

import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.model.ClassFiles;
import net.fabricmc.mappingio.tree.MappingTree;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.Remapper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * ASM remapper driven by {@link Mappings}. Member lookups walk the class hierarchy (superclasses and
 * interfaces found in the archive), so a call like {@code Sub.inheritedMethod()} still gets the name
 * mapped on the class that declares it.
 */
final class ArchiveRemapper extends Remapper {
    private static final String NONE = "\0";

    private final Mappings mappings;
    private final Archive archive; // in the "from" namespace
    private final Map<String, String> classCache = new ConcurrentHashMap<>();
    private final Map<String, String> memberCache = new ConcurrentHashMap<>();
    private final Map<String, List<String>> parents = new ConcurrentHashMap<>();
    private final Map<String, Optional<MappingTree.MethodMapping>> methodCache = new ConcurrentHashMap<>();

    ArchiveRemapper(Mappings mappings, Archive archive) {
        super(Opcodes.ASM9);
        this.mappings = mappings;
        this.archive = archive;
    }

    @Override
    public String map(String internalName) {
        String hit = classCache.get(internalName);
        if (hit != null) return hit;
        String mapped = mappings.mapClass(internalName);
        if (mapped == null) {
            // Unmapped nested class of a mapped outer class: keep the suffix, rename the outer part.
            int dollar = internalName.lastIndexOf('$');
            if (dollar > 0 && dollar < internalName.length() - 1) {
                String outer = internalName.substring(0, dollar);
                String mappedOuter = map(outer);
                if (!mappedOuter.equals(outer)) mapped = mappedOuter + internalName.substring(dollar);
            }
        }
        if (mapped == null) mapped = internalName;
        classCache.put(internalName, mapped);
        return mapped;
    }

    @Override
    public String mapMethodName(String owner, String name, String descriptor) {
        if (name.startsWith("<") || owner.startsWith("[")) return name;
        MappingTree.MethodMapping m = findMethod(owner, name, descriptor);
        String dst = m == null ? null : Mappings.blankToNull(m.getDstName(mappings.toId()));
        return dst == null ? name : dst;
    }

    @Override
    public String mapFieldName(String owner, String name, String descriptor) {
        String key = "F" + owner + '.' + name + ':' + descriptor;
        String hit = memberCache.get(key);
        if (hit == null) {
            hit = resolve(owner, cls -> {
                MappingTree.FieldMapping f = mappings.field(cls, name, descriptor);
                return f == null ? null : Mappings.blankToNull(f.getDstName(mappings.toId()));
            });
            if (hit == null) hit = NONE;
            memberCache.put(key, hit);
        }
        return hit == NONE ? name : hit;
    }

    @Override
    public String mapRecordComponentName(String owner, String name, String descriptor) {
        return mapFieldName(owner, name, descriptor);
    }

    @Override
    public String mapAnnotationAttributeName(String descriptor, String name) {
        if (descriptor == null || !descriptor.startsWith("L")) return name;
        String owner = Type.getType(descriptor).getInternalName();
        MappingTree.MethodMapping m = findMethod(owner, name, null);
        String dst = m == null ? null : Mappings.blankToNull(m.getDstName(mappings.toId()));
        return dst == null ? name : dst;
    }

    /** The mapping for a method, looked up on the owner and then up its hierarchy. */
    MappingTree.MethodMapping findMethod(String owner, String name, String descriptor) {
        String key = owner + '.' + name + (descriptor == null ? "" : descriptor);
        return methodCache.computeIfAbsent(key, k -> {
            MappingTree.MethodMapping[] found = new MappingTree.MethodMapping[1];
            resolve(owner, cls -> {
                found[0] = mappings.method(cls, name, descriptor);
                return found[0] != null ? "" : null;
            });
            return Optional.ofNullable(found[0]);
        }).orElse(null);
    }

    /** The mapping for a method declared directly on {@code owner}. */
    MappingTree.MethodMapping findMethodDirect(String owner, String name, String descriptor) {
        return mappings.method(owner, name, descriptor);
    }

    /** Breadth-first search from {@code owner} through superclasses and interfaces. */
    private String resolve(String owner, Function<String, String> lookup) {
        ArrayDeque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(owner);
        while (!queue.isEmpty()) {
            String cls = queue.poll();
            if (!seen.add(cls)) continue;
            String r = lookup.apply(cls);
            if (r != null) return r;
            queue.addAll(parentsOf(cls));
        }
        return null;
    }

    private List<String> parentsOf(String cls) {
        return parents.computeIfAbsent(cls, c -> {
            String path = archive.pathOfClass(c);
            if (path == null) return List.of();
            try {
                ClassFiles.Info info = ClassFiles.parse(archive.read(path));
                List<String> out = new ArrayList<>(info.interfaces().size() + 1);
                if (info.superName() != null) out.add(info.superName());
                out.addAll(info.interfaces());
                return out;
            } catch (Exception e) {
                return List.of();
            }
        });
    }
}
