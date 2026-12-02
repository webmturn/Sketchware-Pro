package pro.sketchware.core.project;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.util.io.EncryptedFileUtil;

@RunWith(AndroidJUnit4.class)
public class ImageCollectionManagerTest {
    @Test
    public void damagedRowsDoNotHideImagesThatFollowThem() throws Exception {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Path directory =
                Files.createTempDirectory(context.getCacheDir().toPath(), "image-collection-");
        Path list = directory.resolve("list");
        Path image = directory.resolve("valid.png");
        try {
            Files.createFile(image);
            String rows =
                    """
                    null
                    {"data":"valid.png"}
                    {"name":"missing_data"}
                    {malformed
                    {"name":"valid","data":"valid.png"}
                    """;
            assertTrue(new EncryptedFileUtil().writeText(list.toString(), rows));
            ImageCollectionManager manager =
                    new ImageCollectionManager() {
                        @Override
                        public void initializePaths() {
                            collectionFilePath = list.toString();
                            dataDirPath = directory.toString();
                        }
                    };

            assertFalse(manager.hasResource(null));
            assertFalse(manager.hasResource(""));
            assertEquals(1, manager.getResources().size());
            assertEquals("valid.png", manager.getResourceByName("valid").resFullName);
            manager.clearCollections();
            assertTrue(manager.hasResource("valid"));
        } finally {
            Files.deleteIfExists(list);
            Files.deleteIfExists(image);
            Files.delete(directory);
        }
    }
}
