package pro.sketchware.activities.editor.manage.view;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.StringRes;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.util.Helper;

@RunWith(AndroidJUnit4.class)
public class AddViewDrawerTest {
    private static Intent layoutIntent(Class<? extends Activity> screen, String... names) {
        return new Intent(InstrumentationRegistry.getInstrumentation().getTargetContext(), screen)
                .putStringArrayListExtra("screen_names", new ArrayList<>(List.of(names)));
    }

    private static Intent editPage(String name, String... existing) {
        return layoutIntent(AddViewActivity.class, existing)
                .putExtra("request_code", AddViewActivity.REQUEST_CODE_EDIT)
                .putExtra(
                        "project_file",
                        new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, name));
    }

    @Test(timeout = 30000)
    public void drawerDisplayNameIsReservedForPagesAndCustomViews() {
        String drawer = ProjectFileBean.getDrawerName("main");
        try (ActivityScenario<AddViewActivity> page =
                ActivityScenario.launch(layoutIntent(AddViewActivity.class, drawer))) {
            page.onActivity(
                    activity -> {
                        EditText name = activity.findViewById(R.id.ed_name);
                        TextInputLayout field = activity.findViewById(R.id.ti_name);
                        name.setText("drawer__main");
                        assertNotNull(field.getError());
                        name.setText("drawer_main_item");
                        assertNull(field.getError());
                        name.setText("drawer_main");
                        activity.findViewById(R.id.btn_save).performClick();
                        assertNotNull(field.getError());
                        assertFalse(activity.isFinishing());
                    });
        }
        try (ActivityScenario<AddCustomViewActivity> custom =
                ActivityScenario.launch(layoutIntent(AddCustomViewActivity.class, drawer))) {
            custom.onActivity(
                    activity -> {
                        EditText name = activity.findViewById(R.id.ed_input);
                        TextInputLayout field = activity.findViewById(R.id.ti_input);
                        name.setText("drawer_main_");
                        assertNotNull(field.getError());
                        name.setText("drawer_main");
                        activity.findViewById(R.id.common_dialog_ok_button).performClick();
                        assertNotNull(field.getError());
                        assertFalse(activity.isFinishing());
                        name.setText("drawer_main_item");
                        assertNull(field.getError());
                    });
        }
    }

    @Test(timeout = 30000)
    public void enablingDrawerChecksExistingLayoutsWhenCreatingOrEditingPage() {
        try (ActivityScenario<AddViewActivity> create =
                ActivityScenario.launch(layoutIntent(AddViewActivity.class, "drawer_profile"))) {
            create.onActivity(
                    activity ->
                            ((EditText) activity.findViewById(R.id.ed_name)).setText("profile"));
            assertDrawerConflict(create);
        }
        try (ActivityScenario<AddViewActivity> edit =
                ActivityScenario.launch(editPage("profile", "drawer__profile_"))) {
            assertDrawerConflict(edit);
        }
    }

    private static void assertDrawerConflict(ActivityScenario<AddViewActivity> scenario) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(
                activity -> {
                    TextInputLayout name = activity.findViewById(R.id.ti_name);
                    CheckBox drawer = option(activity, R.string.editor_preview_drawer);
                    drawer.performClick();
                    activity.findViewById(R.id.btn_save).performClick();
                    assertFalse(activity.isFinishing());
                    assertNotNull(name.getError());
                    assertTrue(name.getError().toString().contains("drawer_profile"));
                    drawer.performClick();
                    assertNull(name.getError());
                });
    }

    @Test(timeout = 30000)
    @SdkSuppress(minSdkVersion = 29)
    public void cancellingDrawerRemovalKeepsTheActivityEditorOpen() {
        var page = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
        page.options |= ProjectFileBean.OPTION_ACTIVITY_DRAWER;
        var intent = editPage(page.fileName).putExtra("project_file", page);
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        try (ActivityScenario<AddViewActivity> scenario =
                ActivityScenario.launchActivityForResult(intent)) {
            try {
                instrumentation.waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            option(activity, R.string.editor_preview_drawer).performClick();
                            activity.findViewById(R.id.btn_save).performClick();
                            assertFalse(activity.isFinishing());
                        });
                instrumentation.waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            for (View root : WindowInspector.getGlobalWindowViews()) {
                                View cancel = root.findViewById(android.R.id.button2);
                                if (cancel != null && cancel.isShown()) {
                                    cancel.performClick();
                                    return;
                                }
                            }
                            throw new AssertionError("Missing drawer removal confirmation");
                        });
                instrumentation.waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            assertFalse(activity.isFinishing());
                            var drawer = option(activity, R.string.editor_preview_drawer);
                            assertFalse(drawer.isChecked());
                            drawer.performClick();
                            activity.findViewById(R.id.btn_save).performClick();
                        });
            } finally {
                finishEditor(scenario);
            }
            Intent data = scenario.getResult().getResultData();
            assertNotNull(data);
            data.setExtrasClassLoader(ProjectFileBean.class.getClassLoader());
            ProjectFileBean result = data.getParcelableExtra("project_file");
            assertNotNull(result);
            assertTrue(result.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER));
        }
    }

    private static void finishEditor(ActivityScenario<AddViewActivity> scenario) {
        if (scenario.getState() == Lifecycle.State.RESUMED) {
            scenario.onActivity(Activity::finish);
        }
        long deadline = SystemClock.uptimeMillis() + 5000;
        while (scenario.getState() != Lifecycle.State.DESTROYED
                && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(25);
        }
        assertEquals(Lifecycle.State.DESTROYED, scenario.getState());
    }

    @Test(timeout = 30000)
    public void drawerCanBeEnabledAndSavedWithoutAToolbar() {
        Intent intent = editPage("main");
        try (ActivityScenario<AddViewActivity> scenario =
                ActivityScenario.launchActivityForResult(intent)) {
            scenario.onActivity(
                    activity ->
                            activity.getWindow()
                                    .addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            try {
                scenario.onActivity(
                        activity -> {
                            option(activity, R.string.editor_preview_toolbar).performClick();
                            option(activity, R.string.editor_preview_drawer).performClick();
                        });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            assertFalse(
                                    option(activity, R.string.editor_preview_toolbar).isChecked());
                            assertTrue(
                                    option(activity, R.string.editor_preview_drawer).isChecked());
                            option(activity, R.string.editor_preview_toolbar).performClick();
                            option(activity, R.string.editor_preview_toolbar).performClick();
                        });
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            assertFalse(
                                    option(activity, R.string.editor_preview_toolbar).isChecked());
                            assertTrue(
                                    option(activity, R.string.editor_preview_drawer).isChecked());
                            activity.findViewById(R.id.btn_save).performClick();
                        });
            } finally {
                finishEditor(scenario);
            }

            var result = scenario.getResult();
            assertEquals(Activity.RESULT_OK, result.getResultCode());
            Intent data = result.getResultData();
            assertNotNull(data);
            data.setExtrasClassLoader(ProjectFileBean.class.getClassLoader());
            ProjectFileBean file = data.getParcelableExtra("project_file");
            assertNotNull(file);
            assertEquals(ProjectFileBean.OPTION_ACTIVITY_DRAWER, file.options);
        }
    }

    private static CheckBox option(AddViewActivity activity, @StringRes int label) {
        RecyclerView features = activity.findViewById(R.id.feature_types);
        String title = Helper.getResString(label);
        for (int i = 0; i < features.getChildCount(); i++) {
            View row = features.getChildAt(i);
            TextView name = row.findViewById(R.id.tv_name);
            if (title.contentEquals(name.getText())) {
                return row.findViewById(R.id.checkbox);
            }
        }
        throw new AssertionError("Option is missing: " + title);
    }
}
