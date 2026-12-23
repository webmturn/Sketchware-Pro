package pro.sketchware.core.project;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class JavaSourceFilesTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    private Path activities;
    private Path services;
    private Path source;
    private JavaSourceFiles files;

    private static Path write(Path path, String text) throws IOException {
        return Files.write(path, text.getBytes(StandardCharsets.UTF_8));
    }

    private static String read(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    @Before
    public void setUp() throws IOException {
        activities = folder.newFile("java").toPath();
        services = folder.getRoot().toPath().resolve("service");
        source = folder.newFolder("src").toPath().resolve("Foo.java");
        files = new JavaSourceFiles(activities, services);
    }

    @Test
    public void renameOnlyChangesWholeIdentifiersInCode() throws Exception {
        String header = "/* Foo */ package Foo.test;\r\n";
        String body = "public class Foo { Foo() {} Foo copy() { return new Foo(); }";
        String other = " String label = \"Foo\"; int FooCount, Foo$1, 前Foo; } // Foo\r\n";
        write(source, header + body + other);
        write(activities, "[\"Other\",\"Foo.test.Foo\",\"Last\"]");

        files.rename(source, "Bar.java", true);

        assertFalse(Files.exists(source));
        assertEquals(
                header + body.replace("Foo", "Bar") + other,
                read(source.resolveSibling("Bar.java")));
        assertEquals("[\"Other\",\"Foo.test.Bar\",\"Last\"]", read(activities));
        assertFalse(Files.exists(services));
    }

    @Test
    public void kotlinServiceKeepsItsPackageAndStringTemplates() throws Exception {
        Path kotlin = source.resolveSibling("Foo.kt");
        String header = "@file:Suppress(\"Foo\")\npackage demo.`when`\n";
        write(kotlin, header + "object `Foo` { val text = \"Foo $Foo$Foo${Foo.hashCode()}\" }");
        write(services, "[\"demo.when.Foo\",\"demo.when.Bar\"]");

        files.rename(kotlin, "Bar.kt", true);

        assertEquals(
                header + "object `Bar` { val text = \"Foo $Bar$Bar${Bar.hashCode()}\" }",
                read(source.resolveSibling("Bar.kt")));
        assertEquals("[\"demo.when.Bar\"]", read(services));
    }

    @Test
    public void renameWithoutReferencesUnregistersTheOldNameButKeepsTheText() throws Exception {
        String text = "package demo; class Foo {}";
        write(source, text);
        write(services, "[\"demo.Foo\",\"unrelated.Foo\"]");
        files.rename(source, "New.java", false);
        assertEquals(text, read(source.resolveSibling("New.java")));
        assertEquals("[\"unrelated.Foo\"]", read(services));
    }

    @Test
    public void changingOnlyTheExtensionKeepsTheRegistration() throws Exception {
        write(source, "package demo; class Foo {}");
        write(activities, "[\"demo.Foo\"]");
        files.rename(source, "Foo.kt", false);
        assertEquals("[\"demo.Foo\"]", read(activities));
    }

    @Test
    public void emptyClassNameCannotEraseIdentifiers() throws Exception {
        write(source, "class Foo {}");
        write(activities, "[\"Foo\"]");
        assertThrows(IOException.class, () -> files.rename(source, ".java", true));
        assertEquals("class Foo {}", read(source));
        assertEquals("[\"Foo\"]", read(activities));
    }

    @Test
    public void deleteFolderRemovesOnlyItsOwnActivitiesAndServices() throws Exception {
        write(source, "package demo; class Foo {}");
        write(source.resolveSibling("Bar.kt"), "package demo\nclass Bar");
        write(activities, "[\"demo.Foo\",\"other.Foo\"]");
        write(services, "[\"demo.Bar\",\"other.Bar\"]");
        files.delete(source.getParent());
        assertFalse(Files.exists(source.getParent()));
        assertEquals("[\"other.Foo\"]", read(activities));
        assertEquals("[\"other.Bar\"]", read(services));
    }

    @Test
    public void brokenPackageMustNotRemoveAnUnrelatedDefaultPackageEntry() throws Exception {
        write(source, "package demo\nclass Foo {}");
        write(activities, "[\"Foo\",\"demo.Foo\"]");

        assertThrows(IOException.class, () -> files.rename(source, "Bar.java", false));
        assertThrows(IOException.class, () -> files.delete(source));
        assertEquals("[\"Foo\",\"demo.Foo\"]", read(activities));
        assertTrue(Files.exists(source));
    }

    @Test
    public void renamingToANonSourceFileRemovesTheRegistration() throws Exception {
        String code = "package demo; class Foo {}";
        write(source, code);
        write(services, "[\"demo.Foo\"]");
        files.rename(source, "Foo.txt", false);
        assertEquals("[]", read(services));
        assertEquals(code, read(source.resolveSibling("Foo.txt")));
    }

    @Test
    public void unreadableSecondManifestRollsBackTheFirstAndPreservesSource() throws Exception {
        write(source, "class Foo {}");
        write(activities, "[ \"Foo\" ]\n");
        write(services, "[broken");
        assertThrows(IOException.class, () -> files.rename(source, "Bar.java", true));
        assertEquals("[ \"Foo\" ]\n", read(activities));
        assertEquals("[broken", read(services));
        assertEquals("class Foo {}", read(source));
        assertFalse(Files.exists(source.resolveSibling("Bar.java")));
    }

    @Test
    public void invalidUtf8CannotTruncateTheOriginalOrOverwriteAnExistingFile() throws Exception {
        byte[] bytes = {65, (byte) 0xff};
        Files.write(source, bytes);
        assertThrows(IOException.class, () -> files.rename(source, "Bar.java", true));
        assertArrayEquals(bytes, Files.readAllBytes(source));
        Path other = write(source.resolveSibling("Taken.java"), "class Taken {}");
        write(source, "class Foo {}");
        assertThrows(IOException.class, () -> files.rename(source, "Taken.java", true));
        assertThrows(IOException.class, () -> files.rename(source, "../Taken.java", false));
        assertEquals("class Taken {}", read(other));
        assertTrue(Files.exists(source));
    }
}
