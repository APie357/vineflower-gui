package dev.andrewd1.vfgui.mapping;

import net.fabricmc.mappingio.MappedElementKind;
import net.fabricmc.mappingio.tree.MemoryMappingTree;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads Parchment JSON (parameter names and javadoc layered on unchanged class/member names).
 * Produces a tree with namespaces {@code source → parchment} whose class and member names are identical.
 */
final class ParchmentReader {
    static final String SRC = "source";
    static final String DST = "parchment";

    private ParchmentReader() {}

    static MemoryMappingTree read(Path path) throws IOException {
        Object root = new Json(Files.readString(path, StandardCharsets.UTF_8)).parse();
        if (!(root instanceof Map<?, ?> m) || !(m.get("classes") instanceof List<?>)) {
            throw new IOException("Not a Parchment file: " + path.getFileName());
        }
        MemoryMappingTree t = new MemoryMappingTree();
        if (t.visitHeader()) t.visitNamespaces(SRC, List.of(DST));
        if (t.visitContent()) {
            for (Object co : list(m.get("classes"))) {
                Map<?, ?> c = (Map<?, ?>) co;
                String name = str(c.get("name"));
                if (name == null || !t.visitClass(name)) continue;
                t.visitDstName(MappedElementKind.CLASS, 0, name);
                if (!t.visitElementContent(MappedElementKind.CLASS)) continue;
                comment(t, MappedElementKind.CLASS, c.get("javadoc"));
                for (Object fo : list(c.get("fields"))) {
                    Map<?, ?> f = (Map<?, ?>) fo;
                    String fn = str(f.get("name"));
                    if (fn == null || !t.visitField(fn, str(f.get("descriptor")))) continue;
                    t.visitDstName(MappedElementKind.FIELD, 0, fn);
                    if (t.visitElementContent(MappedElementKind.FIELD)) comment(t, MappedElementKind.FIELD, f.get("javadoc"));
                }
                for (Object mo : list(c.get("methods"))) {
                    Map<?, ?> me = (Map<?, ?>) mo;
                    String mn = str(me.get("name"));
                    if (mn == null || !t.visitMethod(mn, str(me.get("descriptor")))) continue;
                    t.visitDstName(MappedElementKind.METHOD, 0, mn);
                    if (!t.visitElementContent(MappedElementKind.METHOD)) continue;
                    comment(t, MappedElementKind.METHOD, me.get("javadoc"));
                    for (Object po : list(me.get("parameters"))) {
                        Map<?, ?> p = (Map<?, ?>) po;
                        if (!(p.get("index") instanceof Number idx)) continue;
                        if (!t.visitMethodArg(-1, idx.intValue(), null)) continue;
                        String pn = str(p.get("name"));
                        if (pn != null) t.visitDstName(MappedElementKind.METHOD_ARG, 0, pn);
                        if (t.visitElementContent(MappedElementKind.METHOD_ARG)) comment(t, MappedElementKind.METHOD_ARG, p.get("javadoc"));
                    }
                }
            }
        }
        t.visitEnd();
        return t;
    }

    private static void comment(MemoryMappingTree t, MappedElementKind kind, Object javadoc) throws IOException {
        String text = null;
        if (javadoc instanceof String s) text = s;
        else if (javadoc instanceof List<?> lines && !lines.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (Object l : lines) {
                if (!sb.isEmpty()) sb.append('\n');
                sb.append(l);
            }
            text = sb.toString();
        }
        if (text != null && !text.isBlank()) t.visitComment(kind, text);
    }

    private static List<?> list(Object o) {
        return o instanceof List<?> l ? l : List.of();
    }

    private static String str(Object o) {
        return o instanceof String s ? s : null;
    }

    /** Minimal JSON parser: objects, arrays, strings, numbers, booleans and null. */
    static final class Json {
        private final String s;
        private int i;

        Json(String s) {
            this.s = s;
        }

        Object parse() throws IOException {
            Object v = value();
            ws();
            if (i != s.length()) throw err("trailing data");
            return v;
        }

        private IOException err(String what) {
            return new IOException("Invalid JSON (" + what + ") at offset " + i);
        }

        private void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        private Object value() throws IOException {
            ws();
            if (i >= s.length()) throw err("unexpected end");
            char c = s.charAt(i);
            switch (c) {
                case '{' -> {
                    i++;
                    Map<String, Object> m = new LinkedHashMap<>();
                    ws();
                    if (peek('}')) return m;
                    do {
                        ws();
                        String k = string();
                        ws();
                        expect(':');
                        m.put(k, value());
                        ws();
                    } while (accept(','));
                    expect('}');
                    return m;
                }
                case '[' -> {
                    i++;
                    List<Object> l = new ArrayList<>();
                    ws();
                    if (peek(']')) return l;
                    do {
                        l.add(value());
                        ws();
                    } while (accept(','));
                    expect(']');
                    return l;
                }
                case '"' -> {
                    return string();
                }
                default -> {
                    if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
                    if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
                    if (s.startsWith("null", i)) { i += 4; return null; }
                    int start = i;
                    while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
                    if (start == i) throw err("unexpected '" + c + "'");
                    String num = s.substring(start, i);
                    try {
                        return num.contains(".") || num.contains("e") || num.contains("E") ? (Number) Double.parseDouble(num) : (Number) Long.parseLong(num);
                    } catch (NumberFormatException e) {
                        throw err("bad number");
                    }
                }
            }
        }

        private boolean peek(char c) {
            if (i < s.length() && s.charAt(i) == c) {
                i++;
                return true;
            }
            return false;
        }

        private boolean accept(char c) {
            ws();
            return peek(c);
        }

        private void expect(char c) throws IOException {
            ws();
            if (!peek(c)) throw err("expected '" + c + "'");
        }

        private String string() throws IOException {
            if (!peek('"')) throw err("expected string");
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (i >= s.length()) throw err("unterminated string");
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (i >= s.length()) throw err("bad escape");
                char e = s.charAt(i++);
                switch (e) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'r' -> sb.append('\r');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'u' -> {
                        if (i + 4 > s.length()) throw err("bad unicode escape");
                        sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                    }
                    default -> sb.append(e);
                }
            }
        }
    }
}
