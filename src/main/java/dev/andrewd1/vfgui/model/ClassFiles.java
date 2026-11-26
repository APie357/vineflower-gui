package dev.andrewd1.vfgui.model;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Minimal class-file reader: class name and string constants from the constant pool, no decompilation. */
public final class ClassFiles {
    private ClassFiles() {}

    public record Info(String className, int majorVersion, List<String> stringConstants,
                       String superName, List<String> interfaces, List<String> classRefs) {}

    public static Info parse(byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readInt() != 0xCAFEBABE) throw new IOException("Not a class file");
            in.readUnsignedShort(); // minor
            int major = in.readUnsignedShort();
            int count = in.readUnsignedShort();
            String[] utf8 = new String[count];
            int[] classRef = new int[count];
            List<Integer> stringRefs = new ArrayList<>();
            for (int i = 1; i < count; i++) {
                int tag = in.readUnsignedByte();
                switch (tag) {
                    case 1 -> utf8[i] = in.readUTF();
                    case 7 -> classRef[i] = in.readUnsignedShort();
                    case 8 -> stringRefs.add(in.readUnsignedShort());
                    case 16, 19, 20 -> in.skipNBytes(2);
                    case 15 -> in.skipNBytes(3);
                    case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipNBytes(4);
                    case 5, 6 -> {
                        in.skipNBytes(8);
                        i++; // takes two slots
                    }
                    default -> throw new IOException("Bad constant pool tag " + tag + " at " + i);
                }
            }
            in.readUnsignedShort(); // access flags
            int thisClass = in.readUnsignedShort();
            String name = utf8[classRef[thisClass]];
            int superClass = in.readUnsignedShort();
            String superName = superClass == 0 ? null : utf8[classRef[superClass]];
            int ifaceCount = in.readUnsignedShort();
            List<String> interfaces = new ArrayList<>(ifaceCount);
            for (int i = 0; i < ifaceCount; i++) interfaces.add(utf8[classRef[in.readUnsignedShort()]]);
            List<String> strings = new ArrayList<>(stringRefs.size());
            for (int ref : stringRefs) {
                if (ref > 0 && ref < count && utf8[ref] != null) strings.add(utf8[ref]);
            }
            List<String> refs = new ArrayList<>();
            for (int i = 1; i < count; i++) {
                if (classRef[i] > 0 && utf8[classRef[i]] != null && !utf8[classRef[i]].startsWith("[")) refs.add(utf8[classRef[i]]);
            }
            return new Info(name, major, strings, superName, interfaces, refs);
        }
    }

    /** "Java 21" style label for a class-file major version. */
    public static String javaVersion(int major) {
        if (major >= 49) return "Java " + (major - 44);
        return switch (major) {
            case 48 -> "Java 1.4";
            case 47 -> "Java 1.3";
            case 46 -> "Java 1.2";
            default -> "Java 1.1";
        };
    }
}
