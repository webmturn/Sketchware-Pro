package pro.sketchware.core.project;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;

public class ViewReferencesTest {
    private final ProjectDataStore data = new ProjectDataStore("test");
    private final ProjectFileBean page =
            new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
    private final ProjectFileBean drawer =
            new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, page.getDrawerName());
    private final String file = page.getJavaName();

    @Test
    public void eventWithoutAnActivityCannotOverwriteTheProject() {
        data.addEvent(drawer.getJavaName(), EventBean.EVENT_TYPE_VIEW, 3, "button1", "onClick");
        assertFalse(data.canSave());
        data.eventMap.clear();
        data.putBlocks("", "button1_onClick", new ArrayList<>(List.of(setText("label"))));
        assertFalse(data.canSave());
    }

    @Test
    public void deletingDrawerViewClearsLinkedBlocksAndUndoReconnectsThem() {
        var title = new ViewBean("old_title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW);
        data.addView(drawer.getXmlName(), title);
        var screen = setText("binding.oldTitle");
        var linked = setText("@2");
        var field = new BlockBean("2", "binding.drawer.oldTitle", "v", "TextView", "getVar");
        var legacy = setText("_drawer_old_title");
        screen.id = "3";
        legacy.id = "4";
        var body = new ArrayList<>(List.of(linked, field, screen, legacy));
        data.putBlocks(file, "button1_onClick", body);
        var history = new RemovedViewLogic();
        data.removeViews(drawer, List.of(title), history);
        assertEquals(List.of(linked, screen, legacy), body);
        assertEquals("", linked.parameters.get(0));
        assertEquals("", legacy.parameters.get(0));
        assertEquals("binding.oldTitle", screen.parameters.get(0));
        history.restore(data);
        assertEquals("@2", linked.parameters.get(0));
        assertEquals("binding.drawer.oldTitle", body.get(1).spec);
        assertEquals("_drawer_old_title", legacy.parameters.get(0));
    }

    @Test
    public void renamingThenDeletingAViewHandlesBothPickerAndPaletteNames() {
        var title = new ViewBean("old_title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW);
        data.addView(page.getXmlName(), title);
        var picker = setText("oldTitle");
        var field = new BlockBean("2", "binding.oldTitle", "v", "TextView", "getVar");
        var body = new ArrayList<>(List.of(picker, field));
        data.putBlocks(file, "drawer:button1_onClick", body);
        title.preId = title.id;
        title.id = "new_title";
        data.renameViewReferences(page, title);
        assertEquals(List.of("newTitle", "oldTitle"), picker.parameters);
        assertEquals("binding.newTitle", field.spec);
        data.removeView(page, title);
        assertEquals(List.of(picker), body);
        assertEquals(List.of("", "oldTitle"), picker.parameters);
    }

    @Test
    public void rowEditsOnlyAffectListsUsingThatLayout() {
        var row = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "drawer_row");
        var label = new ViewBean("title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW);
        data.addView(row.getXmlName(), label);
        var screen = setText("title");
        var nested = setText("title");
        addList(page, "screen_row", screen);
        var list = addList(drawer, row.fileName, nested);
        label.preId = label.id;
        label.id = "row_title";
        data.renameViewReferences(row, label);
        assertEquals("row_title", nested.parameters.get(0));
        assertEquals("title", screen.parameters.get(0));
        data.removeView(row, label);
        assertEquals("", nested.parameters.get(0));
        list.customView = "none";
        var history = new RemovedViewLogic();
        data.clearRowBinding(drawer, list, row.fileName, history);
        assertEquals(List.of(screen), data.getBlocks(file, "list_onBindCustomView"));
        assertEquals("title", screen.parameters.get(0));
        assertEquals(1, data.getEvents(file).size());
        assertTrue(data.getBlocks(file, "drawer:list_onBindCustomView").isEmpty());
        history.restore(data);
        assertEquals(2, data.getEvents(file).size());
        assertEquals(1, data.getBlocks(file, "drawer:list_onBindCustomView").size());
    }

    @Test
    public void undoAfterSavingTheCanvasRestoresTheListFieldWithoutReusingAnotherBlock() {
        var list = addList(drawer, "old_row", setText("title"));
        var adapter =
                new BlockBean("1", "%m.listview data %m.listMap", " ", "listSetCustomViewData");
        adapter.parameters.addAll(List.of("@12", "rows"));
        var field = new BlockBean("12", "_drawer_list", "v", "ListView", "getVar");
        String key = "onCreate_initializeLogic";
        data.putBlocks(file, key, new ArrayList<>(List.of(adapter, field)));
        list.customView = "none";
        var history = new RemovedViewLogic();
        data.clearRowBinding(drawer, list, "old_row", history);
        assertEquals(List.of(adapter), data.getBlocks(file, key));
        assertEquals("", adapter.parameters.get(0));

        var refresh = new BlockBean("11", "%m.listview refresh", " ", "listRefresh");
        refresh.parameters.add("@12");
        var saved = new ArrayList<>(List.of(adapter.clone(), refresh, field.clone()));
        saved.get(0).nextBlock = 11;
        data.putBlocks(file, key, saved);
        list.customView = "old_row";
        history.restore(data);
        assertEquals(4, saved.size());
        assertEquals("@12", refresh.parameters.get(0));
        var restored = saved.get(3);
        assertEquals("getVar", restored.opCode);
        assertEquals("_drawer_list", restored.spec);
        assertFalse(restored.id.equals(field.id));
        assertEquals("@" + restored.id, saved.get(0).parameters.get(0));
    }

    @Test
    public void deletedListTracksRenamesInItsSavedRowHandler() {
        var row = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "item_row");
        var label = new ViewBean("title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW);
        data.addView(row.getXmlName(), label);
        var list = addList(drawer, row.fileName, setText("title"));
        var history = ViewHistoryManager.getInstance("test");
        try {
            var removed = new RemovedViewLogic();
            var views = new ArrayList<>(List.of(list));
            data.removeViews(drawer, views, removed);
            history.recordRemove(drawer.getXmlName(), views, removed);
            label.preId = label.id;
            label.id = "item_title";
            data.renameViewReferences(row, label);
            var undo = history.undo(drawer.getXmlName());
            data.addView(drawer.getXmlName(), undo.getRemovedData().get(0));
            undo.getRemovedLogic().restore(data);
            assertEquals(
                    List.of("item_title", "title"),
                    data.getBlocks(file, "drawer:list_onBindCustomView").get(0).parameters);
        } finally {
            ViewHistoryManager.clearInstance();
        }
    }

    @Test
    public void deletingAnInactiveRowDiscardsOnlyHistoryThatWouldRestoreIt() {
        var files = new ProjectFileManager("test");
        files.addFile(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "current_row");
        files.addFile(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "former_row");
        var step = new ViewHistoryManager("test");
        var list = addList(page, "former_row", setText("title"));
        var previous = list.clone();
        list.customView = "current_row";
        var removed = new RemovedViewLogic();
        data.clearRowBinding(page, list, previous.customView, removed);
        step.recordUpdate(page.getXmlName(), previous, list, removed);
        step.recordAdd(drawer.getXmlName(), list);
        assertTrue(step.canUndo(page.getXmlName()));
        step.discardInvalidRows(files);
        assertFalse(step.canUndo(page.getXmlName()));
        assertTrue(step.canUndo(drawer.getXmlName()));
    }

    @Test
    public void disablingDrawerLeavesPageFieldsAlone() {
        data.addView(
                drawer.getXmlName(), new ViewBean("title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW));
        var screen = setText("title");
        var nested = setText("_drawer_title");
        data.putBlocks(file, "onCreate_initializeLogic", new ArrayList<>(List.of(screen, nested)));
        data.removeDrawer(page);
        assertEquals("title", screen.parameters.get(0));
        assertEquals("", nested.parameters.get(0));
        assertTrue(data.getViews(drawer.getXmlName()).isEmpty());
    }

    private ViewBean addList(ProjectFileBean layout, String row, BlockBean body) {
        var list = new ViewBean("list", ViewBean.VIEW_TYPE_WIDGET_LISTVIEW);
        list.customView = row;
        data.addView(layout.getXmlName(), list);
        int type = layout == drawer ? EventBean.EVENT_TYPE_DRAWER_VIEW : EventBean.EVENT_TYPE_VIEW;
        var bind = new EventBean(type, list.type, list.id, "onBindCustomView");
        data.addEventBean(file, bind);
        data.putBlocks(file, bind.getEventKey(), new ArrayList<>(List.of(body)));
        return list;
    }

    private static BlockBean setText(String target) {
        var block = new BlockBean("1", "%m.textview setText %s", " ", "setText");
        block.parameters.addAll(List.of(target, target));
        return block;
    }
}
