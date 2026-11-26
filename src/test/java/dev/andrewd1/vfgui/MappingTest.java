package dev.andrewd1.vfgui;

import dev.andrewd1.vfgui.decompile.DecompilerOptions;
import dev.andrewd1.vfgui.decompile.DecompilerService;
import dev.andrewd1.vfgui.mapping.MappingLoader;
import dev.andrewd1.vfgui.mapping.Mappings;
import dev.andrewd1.vfgui.mapping.RemappedArchive;
import dev.andrewd1.vfgui.model.Archive;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class MappingTest {
    @TempDir
    static Path tmp;
    static File jar;

    @BeforeAll
    static void buildObfuscatedJar() throws IOException {
        Path src = tmp.resolve("src/obf");
        Files.createDirectories(src);
        Files.writeString(src.resolve("a.java"), """
                package obf;
                public class a {
                    public int b;
                    public int c(int d) { return d + b; }
                    public static String g(String h, long i, int j) { return h + i + j; }
                    public class n { public int o() { return b; } }
                }
                """);
        Files.writeString(src.resolve("k.java"), """
                package obf;
                public interface k { void l(); }
                """);
        Files.writeString(src.resolve("e.java"), """
                package obf;
                public class e extends a implements k {
                    public int f() { return c(1); }
                    public void l() {}
                    public Runnable m() { return this::l; }
                }
                """);
        Path classes = tmp.resolve("classes");
        Files.createDirectories(classes);
        // -g:none: no debug info, like real obfuscated code, so names must come from the mappings.
        int rc = ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "21", "-g:none",
                "-d", classes.toString(), src.resolve("a.java").toString(), src.resolve("k.java").toString(), src.resolve("e.java").toString());
        assertEquals(0, rc);
        jar = tmp.resolve("obf.jar").toFile();
        try (OutputStream fos = Files.newOutputStream(jar.toPath()); ZipOutputStream zip = new ZipOutputStream(fos)) {
            try (Stream<Path> files = Files.walk(classes)) {
                for (Path p : files.filter(Files::isRegularFile).sorted().toList()) {
                    zip.putNextEntry(new ZipEntry(classes.relativize(p).toString().replace(File.separatorChar, '/')));
                    zip.write(Files.readAllBytes(p));
                    zip.closeEntry();
                }
            }
        }
    }

    private static Path write(String name, String content) throws IOException {
        Path p = tmp.resolve(name);
        Files.writeString(p, content);
        return p;
    }

    /** Loads mappings, auto-detects direction, remaps and decompiles one class. */
    private static String decompile(Path mappingFile, String mappedClassPath, String expectFrom, String expectTo) throws Exception {
        try (Archive base = Archive.open(jar)) {
            MappingLoader.MappingSet set = MappingLoader.load(mappingFile);
            Mappings.Suggestion s = Mappings.suggest(set, base);
            assertEquals(expectFrom, s.from(), "from namespace");
            assertEquals(expectTo, s.to(), "to namespace");
            assertTrue(s.confident());
            RemappedArchive remapped = new RemappedArchive(base, new Mappings(set, s.from(), s.to()));
            assertTrue(remapped.isClass(mappedClassPath), () -> "missing " + mappedClassPath + " in " + remapped.entries());
            return new DecompilerService(new DecompilerOptions()).decompileNow(remapped, mappedClassPath);
        }
    }

    static final String TINY = """
            tiny\t2\t0\tofficial\tintermediary\tnamed
            c\tobf/a\tclass_1\tcom/example/Animal
            \tc\tAn animal.
            \tf\tI\tb\tfield_1\tlegs
            \tm\t(I)I\tc\tmethod_1\twalk
            \t\tc\tWalks.
            \t\tp\t1\t\t\tsteps
            \t\t\tc\tHow many steps.
            \tm\t(Ljava/lang/String;JI)Ljava/lang/String;\tg\tmethod_2\tformat
            \t\tp\t0\t\t\ttext
            \t\tp\t1\t\t\tcount
            \t\tp\t3\t\t\textra
            c\tobf/e\tclass_2\tcom/example/Dog
            \tm\t()I\tf\tmethod_3\trun
            c\tobf/k\tclass_3\tcom/example/Pet
            \tm\t()V\tl\tmethod_4\tplay
            """;

    @Test
    void tinyV2ClassesMembersParamsAndJavadoc() throws Exception {
        Path f = write("m.tiny", TINY);
        String animal = decompile(f, "com/example/Animal.class", "official", "named");
        assertTrue(animal.contains("package com.example;"), animal);
        assertTrue(animal.contains("public class Animal"), animal);
        assertTrue(animal.contains("public int legs;"), animal);
        assertTrue(animal.contains("walk(int steps)"), animal);
        assertTrue(animal.contains("format(String text, long count, int extra)"), animal);
        assertTrue(animal.contains("An animal."), animal);
        assertTrue(animal.contains("@param steps How many steps."), animal);
        assertTrue(animal.contains("class n"), animal); // unmapped inner class keeps its name under the mapped outer

        String dog = decompile(f, "com/example/Dog.class", "official", "named");
        assertTrue(dog.contains("class Dog extends Animal implements Pet"), dog);
        assertTrue(dog.contains("this.walk(1)"), dog);          // inherited method referenced through the subclass
        assertTrue(dog.contains("public void play()"), dog);    // implementation of a mapped interface method
        assertTrue(dog.contains("this::play"), dog);            // method reference (invokedynamic handle)
    }

    @Test
    void proguardIsAppliedInReverse() throws Exception {
        Path f = write("mapping.txt", """
                com.example.Animal -> obf.a:
                    int legs -> b
                    int walk(int) -> c
                com.example.Dog -> obf.e:
                    int run() -> f
                com.example.Pet -> obf.k:
                    void play() -> l
                """);
        // ProGuard files map original -> obfuscated, so deobfuscating means target -> source.
        String dog = decompile(f, "com/example/Dog.class", "target", "source");
        assertTrue(dog.contains("class Dog extends Animal implements Pet"), dog);
        assertTrue(dog.contains("public int run()"), dog);
        assertTrue(dog.contains("this.walk(1)"), dog);
    }

    @Test
    void enigma() throws Exception {
        Path f = write("a.mapping", """
                CLASS obf/a com/example/Animal
                \tFIELD b legs I
                \tMETHOD c walk (I)I
                \t\tARG 1 steps
                CLASS obf/e com/example/Dog
                \tMETHOD f run ()I
                CLASS obf/k com/example/Pet
                \tMETHOD l play ()V
                """);
        String animal = decompile(f, "com/example/Animal.class", "source", "target");
        assertTrue(animal.contains("walk(int steps)"), animal);
        assertTrue(animal.contains("legs"), animal);
    }

    @Test
    void parchmentAddsParamsAndDocsWithoutRenaming() throws Exception {
        Path f = write("parchment.json", """
                {"version":"1.1.0","classes":[{"name":"obf/a","javadoc":["Docs for a."],
                  "methods":[{"name":"c","descriptor":"(I)I","javadoc":["Does c."],
                    "parameters":[{"index":1,"name":"amount","javadoc":"The amount."}]}]}]}
                """);
        String a = decompile(f, "obf/a.class", "source", "parchment");
        assertTrue(a.contains("c(int amount)"), a);
        assertTrue(a.contains("Docs for a."), a);
        assertTrue(a.contains("@param amount The amount."), a);
    }

    @Test
    void mappingsInsideZip() throws Exception {
        Path zip = tmp.resolve("yarn.jar");
        try (OutputStream fos = Files.newOutputStream(zip); ZipOutputStream z = new ZipOutputStream(fos)) {
            z.putNextEntry(new ZipEntry("META-INF/MANIFEST.MF"));
            z.write("Manifest-Version: 1.0\n".getBytes());
            z.closeEntry();
            z.putNextEntry(new ZipEntry("mappings/mappings.tiny"));
            z.write(TINY.getBytes());
            z.closeEntry();
        }
        MappingLoader.MappingSet set = MappingLoader.load(zip);
        assertEquals("yarn.jar!/mappings/mappings.tiny", set.displayName());
        assertEquals(3, set.classCount());
    }
}
