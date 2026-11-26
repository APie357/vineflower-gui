package dev.andrewd1.vfgui.mapping;

import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.format.MappingFormat;
import net.fabricmc.mappingio.tree.MemoryMappingTree;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads mapping files in any format mapping-io understands (Tiny v1/v2, Enigma file/dir, ProGuard/R8,
 * SRG/XSRG/CSRG/TSRG/TSRG2, JAM, Recaf Simple, JOBF, IntelliJ migration maps), plus Parchment JSON,
 * and mappings packed inside zip/jar files (Yarn/Intermediary jars, Parchment and MCP zips, Enigma zips).
 */
public final class MappingLoader {
    /** File-name suffixes tried, in order, when picking the mapping file inside an archive. */
    private static final List<String> PREFERRED = List.of(
            "mappings/mappings.tiny", "parchment.json", "config/joined.tsrg", "joined.tsrg", "joined.srg",
            ".tiny", ".tsrg", ".tsrg2", ".srg", ".csrg", ".xsrg", ".jam", ".jobf", ".json", ".txt", ".xml");

    private MappingLoader() {}

    /** A loaded mapping file, before a direction (from/to namespace) has been chosen. */
    public record MappingSet(Path source, String displayName, String formatName, MemoryMappingTree tree) {
        public List<String> namespaces() {
            List<String> ns = new ArrayList<>();
            ns.add(tree.getSrcNamespace());
            ns.addAll(tree.getDstNamespaces());
            return ns;
        }

        public int classCount() {
            return tree.getClasses().size();
        }
    }

    public static MappingSet load(Path path) throws IOException {
        return load(path, path.getFileName().toString());
    }

    private static MappingSet load(Path path, String displayName) throws IOException {
        if (Files.isRegularFile(path) && isZip(path)) {
            return loadFromZip(path, displayName);
        }
        if (Files.isRegularFile(path) && looksLikeJson(path)) {
            return new MappingSet(path, displayName, "Parchment JSON", ParchmentReader.read(path));
        }
        MappingFormat format = MappingReader.detectFormat(path);
        if (format == null) {
            throw new IOException("Unrecognized mapping format: " + path.getFileName());
        }
        MemoryMappingTree tree = new MemoryMappingTree();
        MappingReader.read(path, format, tree);
        if (tree.getSrcNamespace() == null) {
            throw new IOException("No mappings found in " + path.getFileName());
        }
        return new MappingSet(path, displayName, format.name, tree);
    }

    private static boolean isZip(Path path) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            byte[] b = in.readNBytes(4);
            return b.length == 4 && b[0] == 'P' && b[1] == 'K' && b[2] == 3 && b[3] == 4;
        }
    }

    private static boolean looksLikeJson(Path path) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            for (int c; (c = in.read()) != -1; ) {
                if (!Character.isWhitespace(c)) return c == '{';
            }
        }
        return false;
    }

    private static MappingSet loadFromZip(Path zipPath, String displayName) throws IOException {
        Path dir = Files.createTempDirectory("vfgui-mappings-");
        dir.toFile().deleteOnExit();
        try (ZipFile zip = new ZipFile(zipPath.toFile())) {
            List<ZipEntry> files = new ArrayList<>();
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (!e.isDirectory() && !e.getName().startsWith("META-INF/")) files.add(e);
            }
            // Many .mapping files means an Enigma mapping directory packed into a zip.
            long enigma = files.stream().filter(e -> e.getName().endsWith(".mapping")).count();
            if (enigma > 1 || (enigma == 1 && pick(files) == null)) {
                for (ZipEntry e : files) {
                    if (e.getName().endsWith(".mapping")) extract(zip, e, dir);
                }
                return load(dir, displayName);
            }
            ZipEntry chosen = pick(files);
            if (chosen == null) throw new IOException("No mapping file found inside " + zipPath.getFileName());
            Path out = extract(zip, chosen, dir);
            return load(out, displayName + "!/" + chosen.getName());
        }
    }

    private static ZipEntry pick(List<ZipEntry> files) {
        for (String suffix : PREFERRED) {
            ZipEntry best = files.stream()
                    .filter(e -> e.getName().toLowerCase(Locale.ROOT).endsWith(suffix))
                    .min(Comparator.comparingInt(e -> e.getName().length()))
                    .orElse(null);
            if (best != null) return best;
        }
        return null;
    }

    private static Path extract(ZipFile zip, ZipEntry e, Path dir) throws IOException {
        Path out = dir.resolve(e.getName()).normalize();
        if (!out.startsWith(dir)) throw new IOException("Bad zip entry: " + e.getName());
        Files.createDirectories(out.getParent());
        try (InputStream in = zip.getInputStream(e)) {
            Files.copy(in, out);
        }
        out.toFile().deleteOnExit();
        return out;
    }
}
