package dev.andrewd1.vfgui.mapping;

import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.model.ClassFiles;
import net.fabricmc.mappingio.adapter.MappingSourceNsSwitch;
import net.fabricmc.mappingio.tree.MappingTree;
import net.fabricmc.mappingio.tree.MemoryMappingTree;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A mapping set applied in one direction: names in {@code from} are renamed to names in {@code to}. */
public final class Mappings {
    /** Preferred target namespaces when a file has more than two. */
    private static final List<String> PREFERRED_TARGETS = List.of(
            "named", "mojmap", "mojang", "yarn", "parchment", "mcp", "deobf", "deobfuscated", "source", "srg");

    private final MappingLoader.MappingSet set;
    private final MappingTree tree; // source namespace == from
    private final String from;
    private final String to;
    private final int toId;
    private final boolean hasComments;
    private final boolean hasArgs;

    public Mappings(MappingLoader.MappingSet set, String from, String to) throws IOException {
        if (from.equals(to)) throw new IllegalArgumentException("Source and target namespace are the same");
        this.set = set;
        this.from = from;
        this.to = to;
        MemoryMappingTree raw = set.tree();
        if (raw.getSrcNamespace().equals(from)) {
            this.tree = raw;
        } else {
            MemoryMappingTree switched = new MemoryMappingTree();
            raw.accept(new MappingSourceNsSwitch(switched, from));
            this.tree = switched;
        }
        this.toId = tree.getNamespaceId(to);
        if (toId < 0) throw new IllegalArgumentException("Unknown namespace " + to);

        boolean comments = false;
        boolean args = false;
        for (MappingTree.ClassMapping c : tree.getClasses()) {
            if (c.getComment() != null) comments = true;
            for (MappingTree.MethodMapping m : c.getMethods()) {
                if (m.getComment() != null) comments = true;
                if (!m.getArgs().isEmpty() || !m.getVars().isEmpty()) args = true;
            }
            for (MappingTree.FieldMapping f : c.getFields()) {
                if (f.getComment() != null) comments = true;
            }
            if (comments && args) break;
        }
        this.hasComments = comments;
        this.hasArgs = args;
    }

    public MappingLoader.MappingSet set() {
        return set;
    }

    public String from() {
        return from;
    }

    public String to() {
        return to;
    }

    public int toId() {
        return toId;
    }

    public MappingTree tree() {
        return tree;
    }

    public boolean hasComments() {
        return hasComments;
    }

    public boolean hasArgs() {
        return hasArgs;
    }

    /** Stable identity for caching: source file plus direction. */
    public String id() {
        return set.source().toAbsolutePath() + "|" + from + ">" + to;
    }

    public String describe() {
        return set.displayName() + " (" + from + " → " + to + ")";
    }

    String mapClass(String name) {
        MappingTree.ClassMapping c = tree.getClass(name);
        return c == null ? null : blankToNull(c.getDstName(toId));
    }

    MappingTree.MethodMapping method(String owner, String name, String desc) {
        MappingTree.ClassMapping c = tree.getClass(owner);
        return c == null ? null : c.getMethod(name, desc);
    }

    MappingTree.FieldMapping field(String owner, String name, String desc) {
        MappingTree.ClassMapping c = tree.getClass(owner);
        return c == null ? null : c.getField(name, desc);
    }

    static String blankToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    // ---- direction suggestion ------------------------------------------------------------------

    /** A suggested direction plus how many archive class names matched each namespace. */
    public record Suggestion(String from, String to, Map<String, Integer> matches) {
        public boolean confident() {
            return matches.getOrDefault(from, 0) > 0;
        }
    }

    /**
     * Picks the namespace the archive is currently in by counting how many class names the archive
     * defines or references in each namespace; the target is the other namespace (or a well-known one).
     */
    public static Suggestion suggest(MappingLoader.MappingSet set, Archive archive) {
        Set<String> names = archiveClassNames(archive, 3000);
        List<String> ns = set.namespaces();
        MemoryMappingTree t = set.tree();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String n : ns) counts.put(n, 0);
        for (MappingTree.ClassMapping c : t.getClasses()) {
            String src = c.getSrcName();
            for (int id = -1; id < t.getDstNamespaces().size(); id++) {
                String name = id < 0 ? src : c.getDstName(id);
                if (name == null) name = src;
                if (names.contains(name)) counts.merge(ns.get(id + 1), 1, Integer::sum);
            }
        }
        String from = ns.getFirst();
        for (String n : ns) {
            if (counts.get(n) > counts.get(from)) from = n;
        }
        String to = null;
        if (ns.size() == 2) {
            to = ns.get(0).equals(from) ? ns.get(1) : ns.get(0);
        } else {
            for (String p : PREFERRED_TARGETS) {
                for (String n : ns) {
                    if (to == null && !n.equals(from) && n.equalsIgnoreCase(p)) to = n;
                }
            }
            if (to == null) {
                for (int i = ns.size() - 1; i >= 0 && to == null; i--) {
                    if (!ns.get(i).equals(from)) to = ns.get(i);
                }
            }
        }
        return new Suggestion(from, to, counts);
    }

    /** Class names the archive defines plus those its classes reference (a sample, for speed). */
    private static Set<String> archiveClassNames(Archive archive, int maxClassesToScan) {
        Set<String> out = new HashSet<>();
        int scanned = 0;
        for (String p : archive.entries()) {
            String cn = archive.classOfPath(p);
            if (cn == null) continue;
            out.add(cn);
            if (scanned++ < maxClassesToScan) {
                try {
                    ClassFiles.Info info = ClassFiles.parse(archive.read(p));
                    out.addAll(info.classRefs());
                } catch (Exception ignored) {
                }
            }
        }
        return out;
    }
}
