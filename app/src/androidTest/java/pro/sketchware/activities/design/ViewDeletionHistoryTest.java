package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.widget.LinearLayout;
import android.widget.PopupMenu;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.design.fragments.ViewEditorFragment;
import pro.sketchware.activities.editor.property.PropertyCustomViewItem;
import pro.sketchware.activities.editor.property.PropertyInputItem;
import pro.sketchware.activities.editor.property.ViewPropertyItems;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.project.ProjectDataManager;

@RunWith(AndroidJUnit4.class)
public class ViewDeletionHistoryTest {
    @Test
    public void redoAddedButtonsRestoresTheirLatestClickHandlers() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            try (var scenario = project.launch()) {
                ProjectEditorPersistenceTest.waitForEditor(scenario);
                scenario.onActivity(activity -> checkAddedButtons(activity, project.id));
            }
        }
    }

    private static void checkAddedButtons(DesignActivity activity, String projectId) {
        var editor = findViewEditor(activity);
        assertNotNull(editor);
        var data = ProjectDataManager.getProjectDataManager(projectId);
        var main = editor.getProjectFileBean();
        main.setActivityOptions(main.getActivityOptions() | ProjectFileBean.OPTION_ACTIVITY_DRAWER);
        var drawer =
                new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, main.getDrawerName());
        ProjectDataManager.getFileManager(projectId).addProjectFile(drawer);
        String file = main.getJavaName();
        var menu = new PopupMenu(activity, editor.viewEditor).getMenu();
        var undo = menu.add(0, R.id.menu_view_undo, 0, "Undo");
        var redo = menu.add(0, R.id.menu_view_redo, 0, "Redo");

        for (var layout : List.of(main, drawer)) {
            if (layout == drawer) activity.selectProjectFile(drawer);
            String xml = layout.getXmlName();
            var button = new ViewBean("button1", ViewBean.VIEW_TYPE_WIDGET_BUTTON);
            button.parent = "root";
            data.addView(xml, button);
            editor.viewEditor.addView(button, true);
            int eventType =
                    layout == drawer ? EventBean.EVENT_TYPE_DRAWER_VIEW : EventBean.EVENT_TYPE_VIEW;
            var click = new EventBean(eventType, button.type, button.id, "onClick");
            data.addEventBean(file, click);
            String key = click.getEventKey();
            data.putBlocks(
                    file, key, new ArrayList<>(List.of(block("1", "toast %s", "toast", xml))));

            for (String text : List.of(xml, xml + " edited")) {
                data.getBlocks(file, key).get(0).parameters.set(0, text);
                assertTrue(editor.onMenuItemSelected(undo));
                assertNull(data.getViewBean(xml, button.id));
                assertTrue(data.getBlocks(file, key).isEmpty());
                assertTrue(editor.onMenuItemSelected(redo));
                assertNotNull(data.getViewBean(xml, button.id));
                assertTrue(
                        data.getEvents(file).stream().anyMatch(e -> key.equals(e.getEventKey())));
                assertEquals(text, data.getBlocks(file, key).get(0).parameters.get(0));
            }
        }
        assertEquals(2, data.getEvents(file).size());
        assertEquals(
                "main.xml edited",
                data.getBlocks(file, "button1_onClick").get(0).parameters.get(0));
    }

    @Test
    public void undoRestoresEventsAndReferencesAndRedoCapturesLaterEdits() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            try (var scenario = project.launch()) {
                ProjectEditorPersistenceTest.waitForEditor(scenario);
                scenario.onActivity(
                        activity -> {
                            var editor = findViewEditor(activity);
                            assertNotNull(editor);
                            var file =
                                    new ProjectFileBean(
                                            ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
                            var data = ProjectDataManager.getProjectDataManager(project.id);
                            String javaName = file.getJavaName();
                            var label = data.getViewBean(file.getXmlName(), "status");
                            var tap =
                                    new EventBean(
                                            EventBean.EVENT_TYPE_VIEW,
                                            label.type,
                                            label.id,
                                            "onClick");
                            data.addEventBean(javaName, tap);
                            data.putBlocks(
                                    javaName,
                                    tap.getEventKey(),
                                    new ArrayList<>(
                                            List.of(block("1", "toast %s", "toast", "before"))));
                            var reference =
                                    block(
                                            "2",
                                            "set %m.textview text %s",
                                            "setText",
                                            label.id,
                                            "initial");
                            data.putBlocks(
                                    javaName,
                                    "onCreate_initializeLogic",
                                    new ArrayList<>(List.of(reference)));

                            var menu = new PopupMenu(activity, editor.viewEditor).getMenu();
                            var undo = menu.add(0, R.id.menu_view_undo, 0, "Undo");
                            var redo = menu.add(0, R.id.menu_view_redo, 0, "Redo");
                            editor.viewEditor.deleteWidget(label);
                            assertNull(data.getViewBean(file.getXmlName(), label.id));
                            assertTrue(data.getEvents(javaName).isEmpty());
                            assertTrue(data.getBlocks(javaName, tap.getEventKey()).isEmpty());
                            assertEquals("", reference.parameters.get(0));
                            reference.parameters.set(1, "edited elsewhere");

                            assertTrue(editor.onMenuItemSelected(undo));
                            assertNotNull(data.getViewBean(file.getXmlName(), label.id));
                            assertEquals(
                                    tap.getEventKey(),
                                    data.getEvents(javaName).get(0).getEventKey());
                            var restored = data.getBlocks(javaName, tap.getEventKey()).get(0);
                            assertEquals("before", restored.parameters.get(0));
                            assertEquals(
                                    List.of(label.id, "edited elsewhere"), reference.parameters);

                            restored.parameters.set(0, "after undo");
                            assertTrue(editor.onMenuItemSelected(redo));
                            assertNull(data.getViewBean(file.getXmlName(), label.id));
                            assertTrue(data.getBlocks(javaName, tap.getEventKey()).isEmpty());
                            assertTrue(editor.onMenuItemSelected(undo));
                            assertEquals(
                                    "after undo",
                                    data.getBlocks(javaName, tap.getEventKey())
                                            .get(0)
                                            .parameters
                                            .get(0));
                        });
            }
        }
    }

    @Test
    public void switchingListRowsKeepsEachBindingAcrossUndoAndRedo() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            try (var scenario = project.launch()) {
                ProjectEditorPersistenceTest.waitForEditor(scenario);
                scenario.onActivity(activity -> checkRowHistory(activity, project.id));
            }
        }
    }

    private static void checkRowHistory(DesignActivity activity, String projectId) {
        var editor = findViewEditor(activity);
        assertNotNull(editor);
        var layout = editor.getProjectFileBean();
        var data = ProjectDataManager.getProjectDataManager(projectId);
        String file = layout.getJavaName();
        var firstRow =
                new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "first_row");
        var files = ProjectDataManager.getFileManager(projectId);
        files.addProjectFile(firstRow);
        files.addFile(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "second_row");
        files.refreshNameLists();
        var label = new ViewBean("title", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW);
        data.addView(firstRow.getXmlName(), label);
        var list = new ViewBean("list1", ViewBean.VIEW_TYPE_WIDGET_LISTVIEW);
        list.parent = "root";
        list.customView = "first_row";
        data.addView(layout.getXmlName(), list);
        editor.viewEditor.addView(list, false);
        var adapter =
                block("1", "%m.listview data %m.listMap", "listSetCustomViewData", list.id, "rows");
        data.putBlocks(file, "onCreate_initializeLogic", new ArrayList<>(List.of(adapter)));
        data.addEvent(file, EventBean.EVENT_TYPE_VIEW, list.type, list.id, "onBindCustomView");
        data.putBlocks(
                file,
                "list1_onBindCustomView",
                new ArrayList<>(
                        List.of(
                                block(
                                        "1",
                                        "%m.textview setText %s",
                                        "setText",
                                        "title",
                                        "first"))));

        var items = new ViewPropertyItems(activity);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setProjectFileBean(layout);
        items.initializeProperties(projectId, list);
        items.setOnPropertyValueChangedListener(editor::updateViewDisplay);
        var row = (PropertyCustomViewItem) items.findViewWithTag("property_custom_view_listview");
        ((PropertyInputItem) items.findViewWithTag("property_id")).setValue("list2");
        row.setValue("second_row");
        items.onPropertyChanged(row.getKey(), row.getValue());
        assertTrue(data.getEvents(file).isEmpty());
        data.addEvent(file, EventBean.EVENT_TYPE_VIEW, list.type, list.id, "onBindCustomView");
        data.putBlocks(
                file,
                "list2_onBindCustomView",
                new ArrayList<>(List.of(block("1", "toast %s", "toast", "second"))));

        var menu = new PopupMenu(activity, editor.viewEditor).getMenu();
        var undo = menu.add(0, R.id.menu_view_undo, 0, "Undo");
        var redo = menu.add(0, R.id.menu_view_redo, 0, "Redo");
        label.preId = label.id;
        label.id = "renamed";
        data.renameViewReferences(firstRow, label);
        assertTrue(editor.onMenuItemSelected(undo));
        assertEquals("first_row", list.customView);
        assertEquals(
                List.of("renamed", "first"),
                data.getBlocks(file, "list1_onBindCustomView").get(0).parameters);
        assertTrue(editor.onMenuItemSelected(redo));
        assertEquals("second_row", list.customView);
        assertEquals(
                "second", data.getBlocks(file, "list2_onBindCustomView").get(0).parameters.get(0));

        row.setValue("none");
        items.onPropertyChanged(row.getKey(), row.getValue());
        assertEquals("", adapter.parameters.get(0));
        assertTrue(editor.onMenuItemSelected(undo));
        assertEquals("list2", adapter.parameters.get(0));
        assertEquals(
                "second", data.getBlocks(file, "list2_onBindCustomView").get(0).parameters.get(0));
    }

    private static ViewEditorFragment findViewEditor(DesignActivity activity) {
        for (var fragment : activity.getSupportFragmentManager().getFragments()) {
            if (fragment instanceof ViewEditorFragment editor) return editor;
        }
        return null;
    }

    private static BlockBean block(String id, String spec, String opcode, String... parameters) {
        var block = new BlockBean(id, spec, " ", opcode);
        block.parameters.addAll(List.of(parameters));
        return block;
    }
}
