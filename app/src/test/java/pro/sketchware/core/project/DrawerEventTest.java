package pro.sketchware.core.project;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;

public class DrawerEventTest {
    private static final String FILE = "MainActivity.java";
    private static final String SCREEN =
            """
            {"eventType":1,"targetId":"button1","eventName":"onClick"}
            """;
    private static final String DRAWER =
            """
            {"eventType":4,"targetId":"button1","eventName":"onClick"}
            """;
    private static final String OLD_BLOCKS =
            """
            @MainActivity.java_button1_onClick
            {"id":"1","opCode":"doToast","type":" ","spec":"toast %s","parameters":["old"]}
            """;

    @Test
    public void legacyDrawerOnlyMovesItsBlocksWithoutLeavingAnOrphan() throws IOException {
        var data = read("@MainActivity.java_events\n" + DRAWER + OLD_BLOCKS);
        var drawer = data.getEvents(FILE).get(0);
        assertEquals(List.of("old"), data.getBlocks(FILE, drawer.getEventKey()).get(0).parameters);
        assertFalse(data.getBlockMap(FILE).containsKey("button1_onClick"));
    }

    @Test
    public void legacySharedClickCanBeEditedAndClearedIndependently() throws IOException {
        var data = read(OLD_BLOCKS + "@MainActivity.java_events\n" + DRAWER + SCREEN);
        var drawer = data.getEvents(FILE).get(0);
        var screen = data.getEvents(FILE).get(1);
        assertEquals("button1_onClick", screen.getEventKey());
        assertNotEquals(screen.getEventKey(), drawer.getEventKey());
        var blocks = data.getBlocks(FILE, drawer.getEventKey());
        blocks.get(0).parameters.set(0, "drawer");
        assertEquals(List.of("old"), data.getBlocks(FILE, screen.getEventKey()).get(0).parameters);
        data = reload(data);
        assertEquals(
                List.of("drawer"), data.getBlocks(FILE, drawer.getEventKey()).get(0).parameters);

        data.getBlocks(FILE, drawer.getEventKey()).clear();
        data = reload(data);
        assertTrue(data.getBlocks(FILE, drawer.getEventKey()).isEmpty());
        assertEquals(List.of("old"), data.getBlocks(FILE, screen.getEventKey()).get(0).parameters);
    }

    @Test
    public void newEmptyDrawerClickDoesNotInheritTheScreenClick() throws IOException {
        var data = read("@MainActivity.java_events\n" + SCREEN + OLD_BLOCKS);
        var drawer = new EventBean(EventBean.EVENT_TYPE_DRAWER_VIEW, 0, "button1", "onClick");
        data.addEventBean(FILE, drawer);
        assertTrue(reload(data).getBlocks(FILE, drawer.getEventKey()).isEmpty());
    }

    @Test
    public void deletingEitherClickLeavesTheOtherIntact() throws IOException {
        for (int index : List.of(0, 1)) {
            var data = read("@MainActivity.java_events\n" + SCREEN + DRAWER + OLD_BLOCKS);
            var removed = data.getEvents(FILE).get(index);
            var kept = data.getEvents(FILE).get(1 - index);
            data.removeEvent(FILE, removed);
            assertEquals(List.of(kept), data.getEvents(FILE));
            assertFalse(data.getBlockMap(FILE).containsKey(removed.getEventKey()));
            assertEquals(
                    List.of("old"),
                    reload(data).getBlocks(FILE, kept.getEventKey()).get(0).parameters);
        }
    }

    @Test
    public void undoViewDeletionRestoresOnlyThatLayoutsClick() throws IOException {
        var page = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
        var drawer =
                new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, page.getDrawerName());
        for (var layout : List.of(page, drawer)) {
            var data = read("@MainActivity.java_events\n" + SCREEN + DRAWER + OLD_BLOCKS);
            var button = new ViewBean("button1", ViewBean.VIEW_TYPE_WIDGET_BUTTON);
            data.addView(layout.getXmlName(), button);
            var removed = data.getEvents(FILE).get(layout == page ? 0 : 1);
            var kept = data.getEvents(FILE).get(layout == page ? 1 : 0);
            var history = new RemovedViewLogic();
            data.removeViews(layout, List.of(button), history);
            assertEquals(List.of(kept), data.getEvents(FILE));
            assertFalse(data.getBlockMap(FILE).containsKey(removed.getEventKey()));
            data.getBlocks(FILE, kept.getEventKey()).get(0).parameters.set(0, "kept");
            history.restore(data);
            assertEquals(2, data.getEvents(FILE).size());
            assertEquals(
                    List.of("old"), data.getBlocks(FILE, removed.getEventKey()).get(0).parameters);
            assertEquals(
                    List.of("kept"), data.getBlocks(FILE, kept.getEventKey()).get(0).parameters);
        }
    }

    @Test
    public void legacyEmptySectionDoesNotEraseAnEarlierBlockChain() throws IOException {
        var data =
                read(
                        "@MainActivity.java_events\n"
                                + SCREEN
                                + OLD_BLOCKS
                                + "@MainActivity.java_button1_onClick\n");
        assertEquals(List.of("old"), data.getBlocks(FILE, "button1_onClick").get(0).parameters);
    }

    @Test
    public void disablingDrawerOnlyRemovesItsEventsAndBlocks() throws IOException {
        var data = read("@MainActivity.java_events\n" + SCREEN + DRAWER + OLD_BLOCKS);
        var screen = data.getEvents(FILE).get(0);
        data.syncWithFileManager(new ProjectFileManager("test"));
        assertEquals(List.of(screen), data.getEvents(FILE));
        assertEquals(Set.of(screen.getEventKey()), data.getBlockMap(FILE).keySet());
    }

    @Test
    public void reopeningDrawerCannotUndoEditsToTheDeletedLayout() {
        var data = new ProjectDataStore("test");
        var files = new ProjectFileManager("test");
        var page = files.getActivityByJavaName(FILE);
        String xml = page.getDrawerXmlName();
        var history = ViewHistoryManager.getInstance(data.projectId);
        try {
            var button = new ViewBean("button1", ViewBean.VIEW_TYPE_WIDGET_BUTTON);
            data.addView(xml, button);
            history.recordAdd(page.getXmlName(), button.clone());
            var old = button.clone();
            button.id = "changed";
            history.recordUpdate(xml, old, button, null);
            assertTrue(history.canUndo(xml));
            data.removeDrawer(page);
            assertFalse(history.canUndo(xml));
            assertFalse(history.canRedo(xml));
            assertTrue(history.canUndo(page.getXmlName()));
        } finally {
            ViewHistoryManager.clearInstance();
        }
    }

    @Test
    public void legacyDrawerMissingFromFileListKeepsItsViewsAndEvents() throws IOException {
        var files = new ProjectFileManager("test");
        var page = files.getActivityByJavaName(FILE);
        page.options |= ProjectFileBean.OPTION_ACTIVITY_DRAWER;
        var data = read("@MainActivity.java_events\n" + DRAWER + OLD_BLOCKS);
        String xml = page.getDrawerXmlName();
        data.addView(xml, new ViewBean("button1", ViewBean.VIEW_TYPE_WIDGET_BUTTON));
        files.refreshNameLists();
        files.refreshNameLists();
        data.syncWithFileManager(files);
        assertEquals(1, files.getCustomViews().size());
        assertEquals(
                ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, files.getFileByXmlName(xml).fileType);
        assertEquals(1, data.getViews(xml).size());
        assertEquals("drawer:button1_onClick", data.getEvents(FILE).get(0).getEventKey());
        assertEquals(1, data.getBlocks(FILE, "drawer:button1_onClick").size());
    }

    @Test
    public void removedRowDoesNotBindToAnActivityWithTheSameName() {
        var data = new ProjectDataStore("test");
        var files = new ProjectFileManager("test");
        var page = files.getActivityByJavaName(FILE);
        page.options |= ProjectFileBean.OPTION_ACTIVITY_DRAWER;
        files.addFile(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "row");
        files.addFile(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "other");
        files.refreshNameLists();
        var drawer = files.getFileByXmlName(page.getDrawerXmlName());
        var adapter =
                new BlockBean("1", "%m.listview data %m.listMap", " ", "listSetCustomViewData");
        adapter.parameters.addAll(List.of("binding.drawer.items", "rows"));
        data.putBlocks(FILE, "onCreate_initializeLogic", new ArrayList<>(List.of(adapter)));
        for (var layout : List.of(page, drawer)) {
            var list = new ViewBean("items", ViewBean.VIEW_TYPE_WIDGET_LISTVIEW);
            list.customView = layout == drawer ? "row" : "other";
            data.addView(layout.getXmlName(), list);
            var event =
                    new EventBean(
                            layout.getViewEventType(), list.type, list.id, "onBindCustomView");
            data.addEventBean(FILE, event);
            data.putBlocks(
                    FILE,
                    event.getEventKey(),
                    new ArrayList<>(List.of(new BlockBean("1", "toast", " ", "doToast"))));
        }
        files.removeFile(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "row");
        files.addFile(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "row");
        files.refreshNameLists();
        data.syncWithFileManager(files);
        assertEquals("", data.getViewBean(drawer.getXmlName(), "items").customView);
        assertEquals("other", data.getViewBean(page.getXmlName(), "items").customView);
        assertEquals(List.of("", "rows"), adapter.parameters);
        assertEquals(1, data.getEvents(FILE).size());
        assertEquals(
                Set.of("items_onBindCustomView", "onCreate_initializeLogic"),
                data.getBlockMap(FILE).keySet());
    }

    @Test
    public void importedPageIdWithDrawerPrefixDoesNotCollide() {
        assertNotEquals(
                EventBean.getEventKey(EventBean.EVENT_TYPE_VIEW, "_drawer_button1", "onClick"),
                EventBean.getEventKey(EventBean.EVENT_TYPE_DRAWER_VIEW, "button1", "onClick"));
    }

    private static ProjectDataStore reload(ProjectDataStore data) throws IOException {
        var logic = new StringBuilder();
        data.serializeLogicData(logic);
        return read(logic.toString());
    }

    private static ProjectDataStore read(String logic) throws IOException {
        var data = new ProjectDataStore("test");
        data.readLogicData(new BufferedReader(new StringReader(logic)));
        return data;
    }
}
