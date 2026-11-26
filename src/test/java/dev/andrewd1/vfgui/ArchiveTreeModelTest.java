package dev.andrewd1.vfgui;

import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.ui.ArchiveTreeModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.tree.DefaultMutableTreeNode;
import java.io.File;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ArchiveTreeModelTest {
    /** Minimal valid class file whose this_class is {@code name}. */
    static byte[] classBytes(String name) throws Exception {
        var bos = new java.io.ByteArrayOutputStream();
        var out = new java.io.DataOutputStream(bos);
        out.writeInt(0xCAFEBABE);
        out.writeShort(0);
        out.writeShort(61);
        out.writeShort(3);          // constant pool count
        out.writeByte(1);           // #1 Utf8
        out.writeUTF(name);
        out.writeByte(7);           // #2 Class -> #1
        out.writeShort(1);
        out.writeShort(0x21);
        out.writeShort(2);
        return bos.toByteArray();
    }

    @Test
    void compactsPackagesAndHidesInnerClasses(@TempDir Path tmp) throws Exception {
        File jar = tmp.resolve("t.jar").toFile();
        try (OutputStream fos = Files.newOutputStream(jar.toPath()); ZipOutputStream z = new ZipOutputStream(fos)) {
            for (String n : List.of("com/example/app/Main", "com/example/app/Main$1", "com/example/app/util/Helper", "Orphan$Thing")) {
                z.putNextEntry(new ZipEntry(n + ".class"));
                z.write(classBytes(n));
                z.closeEntry();
            }
            z.putNextEntry(new ZipEntry("META-INF/maven/x/pom.xml"));
            z.write("<project/>".getBytes());
            z.closeEntry();
        }
        try (Archive a = Archive.open(jar)) {
            DefaultMutableTreeNode root = ArchiveTreeModel.buildArchiveNode(a);
            List<String> top = labels(root);
            assertEquals(List.of("com.example.app", "META-INF/maven/x", "Orphan$Thing"), top);
            DefaultMutableTreeNode app = (DefaultMutableTreeNode) root.getChildAt(0);
            assertEquals(List.of("util", "Main"), labels(app));
        }
    }

    private static List<String> labels(DefaultMutableTreeNode n) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n.getChildCount(); i++) out.add(n.getChildAt(i).toString());
        return out;
    }
}
