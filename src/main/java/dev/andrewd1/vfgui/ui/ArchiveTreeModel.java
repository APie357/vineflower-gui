package dev.andrewd1.vfgui.ui;

import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.model.ClassPaths;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreeNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Tree of open archives: archive → packages/directories → classes and resources. */
public final class ArchiveTreeModel extends DefaultTreeModel {
    public enum Kind { ARCHIVE, PACKAGE, CLASS, RESOURCE }

    /** User object of every tree node. {@code path} is the entry path for files, the directory prefix for packages. */
    public record Item(Kind kind, String label, Archive archive, String path) {
        @Override
        public String toString() {
            return label;
        }
    }

    public ArchiveTreeModel() {
        super(new DefaultMutableTreeNode("root"));
    }

    private DefaultMutableTreeNode rootNode() {
        return (DefaultMutableTreeNode) getRoot();
    }

    public DefaultMutableTreeNode addArchive(Archive archive) {
        DefaultMutableTreeNode node = buildArchiveNode(archive);
        insertNodeInto(node, rootNode(), rootNode().getChildCount());
        return node;
    }

    /** Replaces an archive's node in place (same position), e.g. after applying mappings. */
    public DefaultMutableTreeNode replaceArchive(Archive old, Archive replacement) {
        DefaultMutableTreeNode oldNode = archiveNode(old);
        int index = oldNode == null ? rootNode().getChildCount() : rootNode().getIndex(oldNode);
        if (oldNode != null) removeNodeFromParent(oldNode);
        DefaultMutableTreeNode node = buildArchiveNode(replacement);
        insertNodeInto(node, rootNode(), index);
        return node;
    }

    public void removeArchive(Archive archive) {
        DefaultMutableTreeNode n = archiveNode(archive);
        if (n != null) removeNodeFromParent(n);
    }

    public DefaultMutableTreeNode archiveNode(Archive archive) {
        for (int i = 0; i < rootNode().getChildCount(); i++) {
            DefaultMutableTreeNode c = (DefaultMutableTreeNode) rootNode().getChildAt(i);
            if (((Item) c.getUserObject()).archive() == archive) return c;
        }
        return null;
    }

    /** Finds the node showing an entry path (descending into compacted packages). */
    public DefaultMutableTreeNode find(Archive archive, String path) {
        DefaultMutableTreeNode a = archiveNode(archive);
        if (a == null) return null;
        Enumeration<TreeNode> e = a.depthFirstEnumeration();
        while (e.hasMoreElements()) {
            DefaultMutableTreeNode n = (DefaultMutableTreeNode) e.nextElement();
            Item it = (Item) n.getUserObject();
            if ((it.kind() == Kind.CLASS || it.kind() == Kind.RESOURCE) && it.path().equals(path)) return n;
        }
        return null;
    }

    // ---- building -------------------------------------------------------------------------------

    private static final class Dir {
        final String path;
        final Map<String, Dir> dirs = new LinkedHashMap<>();
        final List<String> files = new ArrayList<>();
        boolean hasClasses;

        Dir(String path) {
            this.path = path;
        }
    }

    public static DefaultMutableTreeNode buildArchiveNode(Archive archive) {
        Dir top = new Dir("");
        for (String p : archive.entries()) {
            boolean isClass = archive.isClass(p);
            if (isClass && ClassPaths.isInnerWithOuter(p, archive::isClass)) continue;
            String[] parts = p.split("/");
            Dir d = top;
            StringBuilder prefix = new StringBuilder();
            for (int i = 0; i < parts.length - 1; i++) {
                prefix.append(parts[i]).append('/');
                String dirPath = prefix.toString();
                d = d.dirs.computeIfAbsent(parts[i], k -> new Dir(dirPath));
                if (isClass) d.hasClasses = true;
            }
            d.files.add(p);
            if (isClass) top.hasClasses = true;
        }
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(new Item(Kind.ARCHIVE, archive.name(), archive, ""));
        fill(node, top, archive);
        return node;
    }

    private static void fill(DefaultMutableTreeNode parent, Dir dir, Archive archive) {
        List<Map.Entry<String, Dir>> subdirs = new ArrayList<>(dir.dirs.entrySet());
        subdirs.sort(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER));
        for (Map.Entry<String, Dir> e : subdirs) {
            // Compact chains of directories that hold nothing but a single sub-directory.
            StringBuilder label = new StringBuilder(e.getKey());
            Dir d = e.getValue();
            String sep = d.hasClasses ? "." : "/";
            while (d.files.isEmpty() && d.dirs.size() == 1) {
                Map.Entry<String, Dir> only = d.dirs.entrySet().iterator().next();
                label.append(sep).append(only.getKey());
                d = only.getValue();
            }
            DefaultMutableTreeNode child = new DefaultMutableTreeNode(new Item(Kind.PACKAGE, label.toString(), archive, d.path));
            parent.add(child);
            fill(child, d, archive);
        }
        List<String> files = new ArrayList<>(dir.files);
        files.sort(Comparator.comparing(ClassPaths::fileName, String.CASE_INSENSITIVE_ORDER));
        for (String f : files) {
            boolean isClass = archive.isClass(f);
            String name = ClassPaths.fileName(f);
            if (isClass) name = name.substring(0, name.length() - ".class".length());
            parent.add(new DefaultMutableTreeNode(new Item(isClass ? Kind.CLASS : Kind.RESOURCE, name, archive, f)));
        }
    }
}
