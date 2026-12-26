package pro.sketchware.core.library;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import pro.sketchware.core.library.BuiltInLibraries.CompileArchive;

public class CompileArchiveTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @Test
    public void oldOrTruncatedJarIsReplacedWithoutDeletingSiblingArchives() throws IOException {
        File zip = files.newFile("android.jar.zip");
        File jar = files.newFile("android.jar");
        File sibling = files.newFile("libs.zip");
        writeZip(zip, "android.jar");
        var archive = new CompileArchive(zip, files.getRoot(), jar);

        assertFalse(archive.isReady());
        archive.extract();
        assertTrue(archive.isReady());
        Files.write(jar.toPath(), new byte[] {0});
        assertFalse(archive.isReady());
        archive.extract();
        assertArrayEquals(new byte[] {1, 2}, Files.readAllBytes(jar.toPath()));
        assertTrue(sibling.isFile());
        Files.delete(jar.toPath());
        assertFalse(archive.isReady());
    }

    @Test
    public void entryWriteFailureInvalidatesPreviousSuccessAndAllowsRetry() throws IOException {
        File zip = files.newFile("libs.zip");
        File directory = files.newFolder("libs");
        File jar = new File(directory, "activity/classes.jar");
        var archive = new CompileArchive(zip, directory, jar);
        writeZip(zip, "activity/classes.jar");
        archive.extract();
        assertTrue(archive.isReady());

        writeZip(zip, "activity/classes.jar", "blocked", "blocked/file");
        assertThrows(IOException.class, archive::extract);
        assertTrue(jar.isFile());
        assertFalse(archive.isReady());

        writeZip(zip, "activity/classes.jar");
        archive.extract();
        assertTrue(archive.isReady());
        assertFalse(new File(directory, "blocked").exists());
    }

    @Test
    public void invalidZipOrMissingRequiredOutputCannotMarkCacheReady() throws IOException {
        File zip = files.newFile("testkey.zip");
        File keys = new File(files.getRoot(), "testkey");
        var archive = new CompileArchive(zip, keys, new File(keys, "testkey.pk8"));
        assertThrows(IOException.class, archive::extract);
        writeZip(zip);
        assertThrows(IOException.class, archive::extract);
        writeZip(zip, "other");
        assertThrows(IOException.class, archive::extract);
        assertFalse(archive.isReady());
    }

    private static void writeZip(File file, String... names) throws IOException {
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            for (String name : names) {
                out.putNextEntry(new ZipEntry(name));
                out.write(new byte[] {1, 2});
                out.closeEntry();
            }
        }
    }
}
