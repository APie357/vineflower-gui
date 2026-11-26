package dev.andrewd1.vfgui;

import dev.andrewd1.vfgui.decompile.DecompilerOptions;
import dev.andrewd1.vfgui.decompile.DecompilerService;
import dev.andrewd1.vfgui.decompile.ExportService;
import dev.andrewd1.vfgui.model.Archive;
import dev.andrewd1.vfgui.model.ClassFiles;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class DecompilerServiceTest {
    @TempDir
    static Path tmp;
    static File jar;

    @BeforeAll
    static void buildJar() throws IOException {
        Path src = tmp.resolve("src/demo");
        Files.createDirectories(src);
        Files.writeString(src.resolve("Point.java"), """
                package demo;
                public record Point(int x, int y) {
                    public int sum() { return x + y; }
                }
                """);
        Files.writeString(src.resolve("Outer.java"), """
                package demo;
                public class Outer {
                    private final String greeting = "hello-constant";
                    public class Inner {
                        public String shout() { return greeting.toUpperCase(); }
                    }
                    public Point origin() { return new Point(0, 0); }
                }
                """);
        Path classes = tmp.resolve("classes");
        Files.createDirectories(classes);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        int rc = javac.run(null, null, null, "--release", "21", "-d", classes.toString(),
                src.resolve("Point.java").toString(), src.resolve("Outer.java").toString());
        assertEquals(0, rc);

        jar = tmp.resolve("demo.jar").toFile();
        try (OutputStream fos = Files.newOutputStream(jar.toPath()); ZipOutputStream zip = new ZipOutputStream(fos)) {
            zip.putNextEntry(new ZipEntry("META-INF/MANIFEST.MF"));
            zip.write("Manifest-Version: 1.0\n".getBytes());
            zip.closeEntry();
            try (Stream<Path> files = Files.walk(classes)) {
                for (Path p : files.filter(Files::isRegularFile).sorted().toList()) {
                    zip.putNextEntry(new ZipEntry(classes.relativize(p).toString().replace(File.separatorChar, '/')));
                    zip.write(Files.readAllBytes(p));
                    zip.closeEntry();
                }
            }
        }
    }

    @Test
    void decompilesRecordAndInnerClass() throws Exception {
        DecompilerService service = new DecompilerService(new DecompilerOptions());
        try (Archive archive = Archive.open(jar)) {
            assertEquals(List.of("demo/Outer.class", "demo/Point.class"), archive.outerClassPaths());

            String point = service.decompile(archive, "demo/Point.class").get();
            assertTrue(point.contains("record Point"), point);

            String outer = service.decompileNow(archive, "demo/Outer.class");
            assertTrue(outer.contains("class Inner"), outer);
            assertTrue(outer.contains("toUpperCase"), outer);
        }
    }

    @Test
    void decompileAllAndExport() throws Exception {
        DecompilerService service = new DecompilerService(new DecompilerOptions());
        try (Archive archive = Archive.open(jar)) {
            Map<String, String> all = service.decompileAll(archive, null, null);
            assertEquals(2, all.size());

            File out = tmp.resolve("out.zip").toFile();
            assertTrue(new ExportService(service).export(archive, out, null, null));
            try (ZipFile z = new ZipFile(out)) {
                assertNotNull(z.getEntry("demo/Outer.java"));
                assertNotNull(z.getEntry("demo/Point.java"));
                assertNotNull(z.getEntry("META-INF/MANIFEST.MF"));
                assertNull(z.getEntry("demo/Outer$Inner.java"));
            }
        }
    }

    @Test
    void readsStringConstants() throws Exception {
        try (Archive archive = Archive.open(jar)) {
            ClassFiles.Info info = ClassFiles.parse(archive.read("demo/Outer.class"));
            assertEquals("demo/Outer", info.className());
            assertTrue(info.stringConstants().contains("hello-constant"));
        }
    }
}
