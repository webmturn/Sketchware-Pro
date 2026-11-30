package pro.sketchware.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;

import java.io.File;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FileUtilRenameTest {
    @Rule public TemporaryFolder directory = new TemporaryFolder();

    @Test
    public void changesTheStoredCaseAndKeepsTheContents() throws Exception {
        File source = directory.newFile("example.java");
        File target = new File(directory.getRoot(), "Example.java");
        byte[] contents = {1, 2, 3};
        Files.write(source.toPath(), contents);

        assertTrue(FileUtil.renameFile(source.getPath(), target.getPath()));

        assertArrayEquals(new String[] {"Example.java"}, directory.getRoot().list());
        assertArrayEquals(contents, Files.readAllBytes(target.toPath()));
    }

    @Test
    public void restoresSourceWhenCaseOnlyTargetIsADifferentFile() throws Exception {
        File source = directory.newFile("example.java");
        File target = new File(directory.getRoot(), "Example.java");
        assumeFalse("Filesystem aliases the two names", target.exists());
        byte[] sourceContents = {1};
        byte[] targetContents = {2};
        Files.write(source.toPath(), sourceContents);
        Files.write(target.toPath(), targetContents);

        assertFalse(FileUtil.renameFile(source.getPath(), target.getPath()));

        assertArrayEquals(sourceContents, Files.readAllBytes(source.toPath()));
        assertArrayEquals(targetContents, Files.readAllBytes(target.toPath()));
        assertEquals(2, directory.getRoot().list().length);
    }
}
