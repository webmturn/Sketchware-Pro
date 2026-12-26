package pro.sketchware.core.project;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.exception.CompileException;

@RunWith(AndroidJUnit4.class)
public class ResourceCollectionManagerTest {
    @Rule
    public TemporaryFolder folder =
            new TemporaryFolder(
                    InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir());

    private Path list;
    private Path data;

    @Before
    public void setUp() throws IOException {
        list = folder.newFile("list").toPath();
        data = folder.newFolder("data").toPath();
    }

    @Test
    public void reusingAnOldSoundNameKeepsBothFilesIndependent() throws Exception {
        SoundCollectionManager sounds = sounds();
        Path source = folder.newFile("clip.mp3").toPath();
        sounds.addResource("", resource("clip", Files.write(source, new byte[] {1})));
        sounds.renameResource(sounds.getResourceByName("clip"), "original", true);
        sounds.addResource("", resource("clip", Files.write(source, new byte[] {2})));
        sounds.loadCollections();

        Path first = data.resolve(sounds.getResourceByName("original").resFullName);
        Path second = data.resolve(sounds.getResourceByName("clip").resFullName);
        assertArrayEquals(new byte[] {1}, Files.readAllBytes(first));
        assertArrayEquals(new byte[] {2}, Files.readAllBytes(second));
        sounds.removeResource("clip", true);
        assertArrayEquals(new byte[] {1}, Files.readAllBytes(first));
        assertFalse(Files.exists(second));
    }

    private ImageCollectionManager images() {
        return new ImageCollectionManager() {
            @Override
            protected String projectResourcePath() {
                return folder.getRoot().getAbsolutePath();
            }

            @Override
            public void initializePaths() {
                collectionFilePath = list.toString();
                dataDirPath = data.toString();
            }
        };
    }

    @Test
    public void projectVectorKeepsItsXmlExtensionThroughCollectionImport() throws Exception {
        Path source = folder.newFolder("source").toPath();
        byte[] vector = "<vector/>".getBytes(UTF_8);
        Files.write(source.resolve("icon.xml"), vector);
        var icon =
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, "icon", "icon.xml");
        icon.savedPos = ProjectResourceBean.SAVED_POS_SKETCHWARE_DATA;
        var images = images();
        images.addResource("source", icon);
        images.loadCollections();
        assertEquals("icon.xml", images.getResourceByName("icon").resFullName);
        Path project = folder.newFolder("project").toPath();
        var resources = new ResourceManager("test", project.toString(), "", "");
        assertTrue(images.importWidgetImages(Set.of("icon"), resources));
        var imported = resources.getImageBean("icon");
        assertEquals("icon.xml", imported.resFullName);
        assertArrayEquals(vector, Files.readAllBytes(project.resolve("icon.xml")));
    }

    @Test
    public void copiedNinePatchUsesTheNewNameAndDoesNotOverwriteProjectImages() throws Exception {
        Files.write(data.resolve("before.9.png"), new byte[] {1});
        Files.write(list, "{\"name\":\"after\",\"data\":\"before.9.png\"}\n".getBytes(UTF_8));
        ImageCollectionManager images = images();
        Path project = folder.newFolder("project").toPath();
        Path original = Files.write(project.resolve("before.9.png"), new byte[] {2});
        var resources = new ResourceManager("test", project.toString(), "", "");
        assertTrue(images.importWidgetImages(Set.of("after"), resources));
        var imported = resources.getImageBean("after");
        assertEquals("after.9.png", imported.resFullName);
        assertArrayEquals(new byte[] {2}, Files.readAllBytes(original));
        Path target = project.resolve("after.9.png");
        assertArrayEquals(new byte[] {1}, Files.readAllBytes(target));
        resources.images.clear();
        assertTrue(images.importWidgetImages(Set.of("after"), resources));
        assertEquals("after.9.png", resources.getImageBean("after").resFullName);
        resources.images.clear();
        Files.write(target, new byte[] {3});
        assertThrows(
                FileAlreadyExistsException.class,
                () -> images.importWidgetImages(Set.of("after"), resources));
        assertTrue(resources.images.isEmpty());
        assertArrayEquals(new byte[] {3}, Files.readAllBytes(target));
    }

    @Test
    public void aMissingWidgetImageRollsBackEarlierCopiesAndLeavesExistingFilesAlone()
            throws Exception {
        Files.write(data.resolve("first.png"), new byte[] {1});
        Path missing = Files.write(data.resolve("last.png"), new byte[] {2});
        Files.write(
                list,
                ("{\"name\":\"first\",\"data\":\"first.png\"}\n"
                                + "{\"name\":\"last\",\"data\":\"last.png\"}\n")
                        .getBytes(UTF_8));
        var images = images();
        Path project = folder.newFolder("project").toPath();
        var resources = new ResourceManager("test", project.toString(), "", "");
        var names = new LinkedHashSet<>(List.of("first", "last"));
        Files.delete(missing);
        assertThrows(IOException.class, () -> images.importWidgetImages(names, resources));
        assertFalse(Files.exists(project.resolve("first.png")));
        assertTrue(resources.images.isEmpty());

        Path existing = Files.write(project.resolve("first.png"), new byte[] {1});
        assertThrows(IOException.class, () -> images.importWidgetImages(names, resources));
        assertArrayEquals(new byte[] {1}, Files.readAllBytes(existing));
        assertTrue(resources.images.isEmpty());
    }

    @Test
    public void failedBatchCanBeRetriedWithoutReloadingImages() throws Exception {
        ImageCollectionManager images = images();
        Path first = folder.newFile("first.png").toPath();
        Path broken = folder.newFile("broken.png").toPath();
        Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        try (var stream = Files.newOutputStream(first)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally {
            bitmap.recycle();
        }
        var batch = new ArrayList<>(List.of(resource("first", first), resource("second", broken)));
        assertThrows(CompileException.class, () -> images.addResources("", batch, true));
        assertTrue(images.getResources().isEmpty());
        try (var files = Files.list(data)) {
            assertFalse(files.findAny().isPresent());
        }
        Files.write(broken, Files.readAllBytes(first));
        images.addResources("", batch, true);
        images.loadCollections();
        assertTrue(images.hasResource("first"));
        assertTrue(images.hasResource("second"));
    }

    @Test
    public void failedIndexWriteKeepsTheOldListAndSound() throws Exception {
        SoundCollectionManager sounds = sounds();
        Path source = folder.newFile("sound.mp3").toPath();
        sounds.addResource("", resource("original", Files.write(source, new byte[] {1})));
        byte[] before = Files.readAllBytes(list);
        Path original = data.resolve(sounds.getResourceByName("original").resFullName);
        folder.newFolder("list.tmp");
        sounds.removeResource("original", true);
        assertArrayEquals(before, Files.readAllBytes(list));
        assertArrayEquals(new byte[] {1}, Files.readAllBytes(original));
        assertTrue(sounds.hasResource("original"));
    }

    @Test
    public void failedIndexWriteDoesNotLeaveANewFontBehind() throws Exception {
        var fonts =
                new FontCollectionManager() {
                    @Override
                    public void initializePaths() {
                        collectionFilePath = list.toString();
                        dataDirPath = data.toString();
                    }
                };
        Path source = folder.newFile("font.ttf").toPath();
        fonts.addResource("", resource("existing", Files.write(source, new byte[] {1})));
        byte[] before = Files.readAllBytes(list);
        folder.newFolder("list.tmp");
        assertThrows(
                CompileException.class, () -> fonts.addResource("", resource("new_font", source)));
        assertArrayEquals(before, Files.readAllBytes(list));
        assertFalse(Files.exists(data.resolve("new_font.ttf")));
        assertFalse(fonts.hasResource("new_font"));
        assertTrue(fonts.hasResource("existing"));
    }

    @Test
    public void deletingOneOfTwoLegacyEntriesKeepsTheirSharedFile() throws Exception {
        Path clip = Files.write(data.resolve("sound.mp3"), new byte[] {1});
        String rows =
                """
                {"name":"first","data":"sound.mp3"}
                {"name":"second","data":"sound.mp3"}
                """;
        Files.write(list, rows.getBytes(UTF_8));
        SoundCollectionManager sounds = sounds();
        sounds.removeResource("first", true);
        sounds.loadCollections();
        assertFalse(sounds.hasResource("first"));
        assertTrue(sounds.hasResource("second"));
        assertArrayEquals(new byte[] {1}, Files.readAllBytes(clip));
    }

    private SoundCollectionManager sounds() {
        return new SoundCollectionManager() {
            @Override
            public void initializePaths() {
                collectionFilePath = list.toString();
                dataDirPath = data.toString();
            }
        };
    }

    private static ProjectResourceBean resource(String name, Path source) {
        var resource =
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, name, source.toString());
        resource.savedPos = 1;
        return resource;
    }
}
