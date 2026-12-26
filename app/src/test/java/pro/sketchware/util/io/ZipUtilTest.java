package pro.sketchware.util.io;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ZipUtilTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test
    public void directoriesAloneDoNotMakeAnExtractedPack() throws IOException {
        var archive = files.newFile("icons.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive.toPath()))) {
            zip.putNextEntry(new ZipEntry("svg/"));
            zip.closeEntry();
        }
        var output = files.newFolder("icons");
        assertThrows(IOException.class, () -> ZipUtil.extractZipFile(archive, output));
    }

    @Test
    public void replacesExistingArchiveWithCompleteZip() throws IOException {
        var source = files.newFolder("project").toPath();
        var buildFile = Files.createDirectory(source.resolve("app")).resolve("build.gradle");
        Files.write(buildFile, "new".getBytes(StandardCharsets.UTF_8));
        var archive = files.newFile("export.zip").toPath();
        Files.write(archive, "old".getBytes(StandardCharsets.UTF_8));

        ZipUtil.zipDirectory(source, archive);

        try (var zip = new ZipFile(archive.toFile());
                var entry = zip.getInputStream(zip.getEntry("app/build.gradle"))) {
            assertEquals("new", new String(entry.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    public void cannotPublishOverDirectoryAndRemovesTemporaryZip() throws IOException {
        var source = files.newFolder("project").toPath();
        Files.write(source.resolve("settings.gradle"), "new".getBytes(StandardCharsets.UTF_8));
        var archive = files.newFolder("output", "export.zip").toPath();
        var marker = archive.resolve("keep");
        Files.createFile(marker);

        assertThrows(IOException.class, () -> ZipUtil.zipDirectory(source, archive));

        assertTrue(Files.isRegularFile(marker));
        try (var remaining = Files.list(archive.getParent())) {
            assertEquals(List.of(archive), remaining.toList());
        }
    }

    @Test
    public void missingSourceLeavesPreviousArchiveIntact() throws IOException {
        var source = files.getRoot().toPath().resolve("missing");
        var archive = files.newFile("export.zip").toPath();
        byte[] original = {1, 2, 3};
        Files.write(archive, original);

        assertThrows(IOException.class, () -> ZipUtil.zipDirectory(source, archive));
        assertArrayEquals(original, Files.readAllBytes(archive));
    }
}
