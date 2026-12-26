package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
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
import pro.sketchware.activities.editor.property.PropertyInputItem;
import pro.sketchware.activities.editor.property.ViewPropertyItems;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectSettings;

@RunWith(AndroidJUnit4.class)
public class ViewRenameTest {
    @Test
    public void undoAndRedoRenameChildrenEventsAndBoundBlocksTogether() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            var settings = new ProjectSettings(project.id);
            settings.setValue(ProjectSettings.SETTING_ENABLE_VIEWBINDING, "true");
            try (var scenario = project.launch()) {
                ProjectEditorPersistenceTest.waitForEditor(scenario);
                scenario.onActivity(activity -> checkHistory(activity, settings));
            }
        }
    }

    private static void checkHistory(DesignActivity activity, ProjectSettings settings) {
        var editor =
                activity.getSupportFragmentManager().getFragments().stream()
                        .filter(ViewEditorFragment.class::isInstance)
                        .map(ViewEditorFragment.class::cast)
                        .findFirst()
                        .orElseThrow();
        var data = ProjectDataManager.getProjectDataManager(settings.sc_id);
        var main = editor.getProjectFileBean();
        String file = main.getJavaName();
        var panel = new ViewBean("panel", ViewBean.VIEW_TYPE_LAYOUT_LINEAR);
        panel.parent = "root";
        data.addView(main.getXmlName(), panel);
        var title = data.getViewBean(main.getXmlName(), "status");
        title.parent = panel.id;
        title.parentType = panel.type;
        editor.refreshAllViews();

        var tap = new EventBean(EventBean.EVENT_TYPE_VIEW, panel.type, panel.id, "onClick");
        var drawer =
                new EventBean(EventBean.EVENT_TYPE_DRAWER_VIEW, panel.type, panel.id, "onClick");
        data.addEventBean(file, tap);
        data.addEventBean(file, drawer);
        var reference = new BlockBean("1", "binding.panel", "v", "LinearLayout", "getVar");
        var drawerReference =
                new BlockBean("1", "binding.drawer.panel", "v", "LinearLayout", "getVar");
        data.putBlocks(file, drawer.getEventKey(), new ArrayList<>(List.of(drawerReference)));
        data.putBlocks(file, tap.getEventKey(), new ArrayList<>(List.of(reference)));
        var items = new ViewPropertyItems(activity);
        items.setOrientation(LinearLayout.VERTICAL);
        items.setProjectFileBean(main);
        items.initializeProperties(settings.sc_id, panel);
        items.setOnPropertyValueChangedListener(editor::updateViewDisplay);
        ((PropertyInputItem) items.findViewWithTag("property_id")).setValue("new_panel");
        items.onPropertyChanged("property_id", "new_panel");
        assertEquals("new_panel", title.parent);
        assertEquals("binding.newPanel", reference.spec);
        assertEquals("panel", drawer.targetId);

        var menu = new PopupMenu(activity, editor.viewEditor).getMenu();
        assertTrue(editor.onMenuItemSelected(menu.add(0, R.id.menu_view_undo, 0, "Undo")));
        assertEquals("panel", panel.id);
        assertEquals("panel", title.parent);
        assertEquals("panel_onClick", tap.getEventKey());
        assertSame(reference, data.getBlocks(file, tap.getEventKey()).get(0));
        assertFalse(data.getBlockMap(file).containsKey("new_panel_onClick"));
        assertEquals("binding.panel", reference.spec);
        assertSame(drawerReference, data.getBlocks(file, drawer.getEventKey()).get(0));

        assertTrue(editor.onMenuItemSelected(menu.add(0, R.id.menu_view_redo, 0, "Redo")));
        assertEquals("new_panel", panel.id);
        assertEquals("new_panel", title.parent);
        assertEquals("new_panel_onClick", tap.getEventKey());
        assertSame(reference, data.getBlocks(file, tap.getEventKey()).get(0));
        assertFalse(data.getBlockMap(file).containsKey("panel_onClick"));
        assertEquals("binding.newPanel", reference.spec);
        assertEquals("panel", drawer.targetId);
        assertSame(drawerReference, data.getBlocks(file, drawer.getEventKey()).get(0));
        assertEquals("binding.drawer.panel", drawerReference.spec);
    }

    @Test
    public void activityAndListRowCanRenameTheSameIdIndependently() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            var settings = new ProjectSettings(project.id);
            settings.setValue(ProjectSettings.SETTING_ENABLE_VIEWBINDING, "true");
            try (var scenario = project.launch()) {
                ProjectEditorPersistenceTest.waitForEditor(scenario);
                scenario.onActivity(
                        activity -> {
                            var items = new ViewPropertyItems(activity);
                            items.setOrientation(LinearLayout.VERTICAL);
                            checkRenames(items, project.id);
                        });
            }
        }
    }

    private static void checkRenames(ViewPropertyItems items, String id) {
        var data = ProjectDataManager.getProjectDataManager(id);
        var main = ProjectDataManager.getFileManager(id).getFileByXmlName("main.xml");
        var row = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "row");
        var title = data.getViewBean(main.getXmlName(), "status");
        var rowTitle = title.clone();
        var list = new ViewBean("list", ViewBean.VIEW_TYPE_WIDGET_LISTVIEW);
        list.parent = "root";
        list.customView = row.fileName;
        data.addView(main.getXmlName(), list);
        data.addView(row.getXmlName(), rowTitle);

        String file = main.getJavaName();
        var tap = new EventBean(EventBean.EVENT_TYPE_VIEW, title.type, title.id, "onClick");
        data.addEventBean(file, tap);
        data.addEvent(file, EventBean.EVENT_TYPE_VIEW, list.type, list.id, "onBindCustomView");
        var setText = new BlockBean("1", "set %m.textview text %s", " ", "setText");
        setText.parameters.addAll(List.of("binding.status", "binding.status"));
        var rowReference = new BlockBean("2", "binding.status", "v", "TextView", "getVar");
        data.putBlocks(file, tap.getEventKey(), new ArrayList<>(List.of(setText)));
        data.putBlocks(file, "list_onBindCustomView", new ArrayList<>(List.of(rowReference)));

        items.setProjectFileBean(main);
        items.initializeProperties(id, title);
        var idField = (PropertyInputItem) items.findViewWithTag("property_id");
        idField.setValue("screen_title");
        items.applyPropertyValues(title);
        assertEquals("screen_title_onClick", tap.getEventKey());
        assertFalse(data.getBlockMap(file).containsKey("status_onClick"));
        assertSame(setText, data.getBlocks(file, tap.getEventKey()).get(0));
        assertEquals(List.of("binding.screenTitle", "binding.status"), setText.parameters);
        assertEquals("binding.status", rowReference.spec);

        items.setProjectFileBean(row);
        items.initializeProperties(id, rowTitle);
        ((PropertyInputItem) items.findViewWithTag("property_id")).setValue("row_title");
        items.applyPropertyValues(rowTitle);
        assertEquals("binding.rowTitle", rowReference.spec);
        assertEquals("binding.screenTitle", setText.parameters.get(0));

        // Recent properties can show the text field without an ID field.
        items.removeView(items.findViewWithTag("property_id"));
        rowTitle.preId = null;
        ((PropertyInputItem) items.findViewWithTag("property_text")).setValue("New text");
        items.applyPropertyValues(rowTitle);
        assertEquals("New text", rowTitle.text.text);
        assertEquals("row_title", rowTitle.id);
        assertEquals("binding.rowTitle", rowReference.spec);
    }
}
