package dev.andrewd1.vfgui.decompile;

import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.model.ClassPaths;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** "Save All Sources": decompiles a whole archive into a zip of .java files plus the original resources. */
public final class ExportService {
    private final DecompilerService service;

    public ExportService(DecompilerService service) {
        this.service = service;
    }

    /** @return false if cancelled (the partial output file is deleted). */
    public boolean export(Archive archive, File target, DecompilerService.Progress progress, BooleanSupplier cancelled) throws IOException {
        Map<String, String> sources = service.decompileAll(archive, progress, cancelled);
        if (cancelled != null && cancelled.getAsBoolean()) return false;

        File tmp = new File(target.getAbsolutePath() + ".part");
        try (OutputStream fos = Files.newOutputStream(tmp.toPath());
             ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(fos))) {
            Set<String> written = new HashSet<>();
            for (Map.Entry<String, String> e : sources.entrySet()) {
                String javaPath = e.getKey().substring(0, e.getKey().length() - ".class".length()) + ".java";
                put(zip, written, javaPath, e.getValue().getBytes(StandardCharsets.UTF_8));
            }
            for (String path : archive.entries()) {
                if (archive.isClass(path)) continue;
                put(zip, written, path, archive.read(path));
            }
        } catch (IOException | RuntimeException ex) {
            Files.deleteIfExists(tmp.toPath());
            throw ex;
        }
        Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return true;
    }

    private static void put(ZipOutputStream zip, Set<String> written, String path, byte[] data) throws IOException {
        if (!written.add(path)) return;
        zip.putNextEntry(new ZipEntry(path));
        zip.write(data);
        zip.closeEntry();
    }

    /** Suggested output name: foo.jar -> foo-sources.zip */
    public static String suggestedName(Archive archive) {
        String n = archive.file().getName();
        int dot = n.lastIndexOf('.');
        String base = dot > 0 ? n.substring(0, dot) : n;
        if (archive.entries().size() == 1) {
            return ClassPaths.fileName(archive.entries().getFirst()).replace(".class", "") + "-sources.zip";
        }
        return base + "-sources.zip";
    }
}
