package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.textfield.TextInputLayout;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.LogicEditorActivity;
import pro.sketchware.activities.editor.logic.ExtraMenuBean;
import pro.sketchware.activities.editor.logic.LogicClickListener;
import pro.sketchware.activities.export.GetKeyStoreCredentialsDialog;
import pro.sketchware.activities.settings.AppSettings;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.project.ProjectDataManager;

@RunWith(AndroidJUnit4.class)
public class ValidationDialogTest {
    @Test
    public void signingModeCanBeCorrectedWithoutReopeningTheForm() {
        var callbacks = new AtomicInteger();
        try (var scenario = ActivityScenario.launch(AppSettings.class)) {
            scenario.onActivity(
                    activity -> {
                        var dialog =
                                new GetKeyStoreCredentialsDialog(
                                        activity, 0, "Signing", "Select signing mode");
                        dialog.setListener(credentials -> callbacks.incrementAndGet());
                        dialog.show();
                        dialogWith(R.id.act_signing_mode)
                                .findViewById(android.R.id.button1)
                                .performClick();
                    });
            scenario.onActivity(
                    activity -> {
                        var root = dialogWith(R.id.act_signing_mode);
                        assertNotNull(root);
                        assertEquals(0, callbacks.get());
                        TextInputLayout modeLayout = root.findViewById(R.id.til_signing_mode);
                        assertEquals(
                                activity.getString(R.string.keystore_error_select_mode),
                                modeLayout.getError().toString());
                        AutoCompleteTextView mode = root.findViewById(R.id.act_signing_mode);
                        mode.getOnItemClickListener().onItemClick(null, mode, 2, 2);
                        assertNull(modeLayout.getError());
                        root.findViewById(android.R.id.button1).performClick();
                        assertEquals(1, callbacks.get());
                    });
            scenario.onActivity(activity -> assertNull(dialogWith(R.id.act_signing_mode)));
        }
    }

    @Test
    public void variableAndListFormsCanBeCorrectedAndSaved() throws Exception {
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            ProjectDataManager.reloadProjectFromData(fixture.id);
            var page = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
            var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            var intent =
                    new Intent(context, LogicEditorActivity.class)
                            .putExtra("sc_id", fixture.id)
                            .putExtra("id", "onCreate")
                            .putExtra("event", "initializeLogic")
                            .putExtra("project_file", page);
            try (var editor = ActivityScenario.<LogicEditorActivity>launch(intent)) {
                checkMissingType(editor, "variableAddNew", "reviewVariable");
                checkMissingType(editor, "listAddCustom", "reviewList");
                editor.onActivity(
                        activity -> {
                            var data = ProjectDataManager.getProjectDataManager(fixture.id);
                            String javaName = page.getJavaName();
                            assertTrue(
                                    data.getVariableNamesByType(
                                                    javaName,
                                                    ExtraMenuBean.VARIABLE_TYPE_CUSTOM_DECLARATION)
                                            .contains("String reviewVariable"));
                            assertTrue(
                                    data.getListNamesByType(javaName, 4)
                                            .contains("String reviewList = new ArrayList<>()"));
                        });
            }
        }
    }

    private static void checkMissingType(
            ActivityScenario<LogicEditorActivity> editor, String action, String name) {
        editor.onActivity(
                activity -> {
                    var button = new View(activity);
                    button.setTag(action);
                    new LogicClickListener(activity).onClick(button);
                    View root = dialogWith(R.id.typeLayout);
                    assertNotNull(root);
                    ((EditText) root.findViewById(R.id.name)).setText(name);
                    root.findViewById(android.R.id.button1).performClick();
                });
        editor.onActivity(
                activity -> {
                    View root = dialogWith(R.id.typeLayout);
                    assertNotNull(root);
                    assertEquals(
                            name, ((EditText) root.findViewById(R.id.name)).getText().toString());
                    assertNotNull(
                            ((TextInputLayout) root.findViewById(R.id.typeLayout)).getError());
                    ((EditText) root.findViewById(R.id.type)).setText("String");
                    root.findViewById(android.R.id.button1).performClick();
                });
        editor.onActivity(activity -> assertNull(dialogWith(R.id.typeLayout)));
    }

    private static View dialogWith(int id) {
        for (View root : WindowInspector.getGlobalWindowViews()) {
            if (root.isShown()
                    && root.findViewById(android.R.id.button1) != null
                    && root.findViewById(id) != null) {
                return root;
            }
        }
        return null;
    }
}
