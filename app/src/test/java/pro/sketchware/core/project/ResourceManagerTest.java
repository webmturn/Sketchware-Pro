package pro.sketchware.core.project;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import pro.sketchware.beans.ProjectResourceBean;

public class ResourceManagerTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void cleanupKeepsOriginalNamesAndBuildCopiesUseLowerCase() throws IOException {
        var images = temp.newFolder("images").toPath();
        var sounds = temp.newFolder("sounds").toPath();
        var fonts = temp.newFolder("fonts").toPath();
        var resources =
                new ResourceManager("test", images.toString(), sounds.toString(), fonts.toString());
        resources.images.add(
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, "logo", "Logo.PNG"));
        resources.sounds.add(
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, "click", "Click.MP3"));
        resources.fonts.add(
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, "label", "Label.TTF"));
        Files.write(images.resolve("Logo.PNG"), new byte[] {1});
        Files.write(sounds.resolve("Click.MP3"), new byte[] {2});
        Files.write(fonts.resolve("Label.TTF"), new byte[] {3});
        var unused = Files.createFile(images.resolve("unused.png"));
        var subdir = Files.createDirectory(sounds.resolve("nested"));

        resources.cleanupAllResources();
        assertFalse(Files.exists(unused));
        assertTrue(Files.isDirectory(subdir));

        var output = temp.newFolder("build").toPath();
        resources.copyImagesToDir(output.toString());
        resources.copySoundsToDir(output.toString());
        resources.copyFontsToDir(output.toString());
        assertArrayEquals(new byte[] {1}, Files.readAllBytes(output.resolve("logo.png")));
        assertArrayEquals(new byte[] {2}, Files.readAllBytes(output.resolve("click.mp3")));
        assertArrayEquals(new byte[] {3}, Files.readAllBytes(output.resolve("label.ttf")));
    }

    @Test
    public void incompleteResourceEntryBlocksCleanup() throws IOException {
        String dir = temp.getRoot().toString();
        var resources = new ResourceManager("test", dir, dir, dir);
        var image = temp.newFile("logo.png");
        var input = new BufferedReader(new StringReader("@images\n{\"resName\":\"logo\"}\n"));
        assertThrows(IOException.class, () -> resources.parseResourceData(input));
        assertFalse(resources.canSave());
        resources.cleanupAllResources();
        assertTrue(image.exists());
    }

    @Test
    public void missingResourceStopsTheCopy() {
        String dir = temp.getRoot().toString();
        ResourceManager resources = new ResourceManager("test", dir, dir, dir);
        resources.fonts.add(
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, "missing", "missing.ttf"));
        assertThrows(IOException.class, () -> resources.copyFontsToDir(dir));
    }
}
