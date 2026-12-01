package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.widget.PopupMenu;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.design.fragments.ViewEditorFragment;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.project.ProjectDataManager;

@RunWith(AndroidJUnit4.class)
public class ViewDeletionHistoryTest {
    @Test
    public void undoRestoresEventsAndReferencesAndRedoCapturesLaterEdits() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            try (var scenario = project.launch()) {
                ProjectEditorPersistenceTest.waitUntil(
                        () -> {
                            boolean[] ready = {false};
                            scenario.onActivity(
                                    activity -> {
                                        var editor = findViewEditor(activity);
                                        var data =
                                                ProjectDataManager.getProjectDataManager(
                                                        project.id);
                                        ready[0] =
                                                editor != null
                                                        && editor.viewEditor != null
                                                        && data.getViewBean("main.xml", "status")
                                                                != null;
                                    });
                            return ready[0];
                        });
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
