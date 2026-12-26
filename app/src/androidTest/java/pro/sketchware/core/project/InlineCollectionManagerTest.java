package pro.sketchware.core.project;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.gson.Gson;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.CollectionBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.exception.CompileException;

@RunWith(AndroidJUnit4.class)
public class InlineCollectionManagerTest {
    @Rule
    public TemporaryFolder folder =
            new TemporaryFolder(
                    InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir());

    private Path list;

    @Before
    public void setUp() throws Exception {
        list = folder.newFile("list").toPath();
    }

    private byte[] blockWrites() throws Exception {
        var tmp = folder.newFolder("list.tmp").toPath();
        Files.createFile(tmp.resolve("keep"));
        return Files.readAllBytes(list);
    }

    private BlockCollectionManager blockManager() {
        return new BlockCollectionManager() {
            @Override
            public void initializePaths() {
                collectionFilePath = list.toString();
            }
        };
    }

    @Test
    public void unnamedLegacyBlockSurvivesSavingAnotherBlockAndCanBeRenamed() throws Exception {
        var legacy = new CollectionBean("", "{\"id\":\"7\"}\n");
        Files.write(list, new Gson().toJson(legacy).getBytes(StandardCharsets.UTF_8));
        var blocks = blockManager();
        var body = new ArrayList<>(List.of(new BlockBean("1", "text", "s", "getVar")));
        blocks.addBlock("second", body, true);
        blocks.loadCollections();
        assertEquals(List.of("", "second"), blocks.getBlockNames());
        assertTrue(blocks.renameBlock("", "restored", true));
        blocks.loadCollections();
        assertEquals("7", blocks.getBlockByName("restored").blocks.get(0).id);
        assertFalse(blocks.renameBlock("second", "", true));
        assertThrows(CompileException.class, () -> blocks.addBlock("", body, true));
    }

    @Test
    public void failedBlockChangesKeepTheSnapshotAndTheStoredList() throws Exception {
        var blocks = blockManager();
        var body = new ArrayList<>(List.of(new BlockBean("1", "text", "s", "getVar")));
        blocks.addBlock("first", body, true);
        blocks.addBlock("second", body, true);
        var snapshot = blocks.getBlocksSnapshot();
        var before = blockWrites();

        assertThrows(CompileException.class, () -> blocks.addBlock("third", body, true));
        assertFalse(blocks.renameBlock("first", "renamed", true));
        assertFalse(blocks.removeBlock("first", true));
        assertFalse(blocks.removeEntries(Set.of("first", "second"), true));
        assertTrue(blocks.isCurrent(snapshot));
        assertEquals(List.of("first", "second"), blocks.getBlockNames());
        assertArrayEquals(before, Files.readAllBytes(list));
    }

    @Test
    public void failedWidgetChangesKeepTheOriginalFavorite() throws Exception {
        var widgets =
                new WidgetCollectionManager() {
                    @Override
                    public void initializePaths() {
                        collectionFilePath = list.toString();
                    }
                };
        var views =
                new ArrayList<>(List.of(new ViewBean("title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW)));
        widgets.addWidget("title", views, true);
        var before = blockWrites();

        assertThrows(CompileException.class, () -> widgets.addWidget("other", views, true));
        assertFalse(widgets.renameWidget("title", "renamed", true));
        assertFalse(widgets.removeWidget("title", true));
        assertEquals(List.of("title"), widgets.getWidgetNames());
        assertArrayEquals(before, Files.readAllBytes(list));
        widgets.loadCollections();
        assertEquals("title", widgets.getWidgetByName("title").widgets.get(0).id);
    }

    @Test
    public void emptyMoreBlockKeepsItsSpecAfterRenameAndFailedWrites() throws Exception {
        var blocks =
                new MoreBlockCollectionManager() {
                    @Override
                    public void initializePaths() {
                        collectionFilePath = list.toString();
                    }
                };
        blocks.addMoreBlock("original", "set %s.value", new ArrayList<>(), true);
        assertTrue(blocks.renameMoreBlock("original", "renamed", true));
        blocks.loadCollections();
        var before = blockWrites();

        assertThrows(
                CompileException.class,
                () -> blocks.addMoreBlock("other", "other", new ArrayList<>(), true));
        assertFalse(blocks.renameMoreBlock("renamed", "other", true));
        assertFalse(blocks.removeMoreBlock("renamed", true));
        assertEquals(List.of("renamed"), blocks.getMoreBlockNames());
        assertEquals("set %s.value", blocks.getMoreBlockByName("renamed").spec);
        assertArrayEquals(before, Files.readAllBytes(list));
    }
}
