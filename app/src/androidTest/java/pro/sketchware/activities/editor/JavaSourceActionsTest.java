package pro.sketchware.activities.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Build;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.Q)
public class JavaSourceActionsTest {
    @Test
    public void renameAndDeleteServiceThroughTheFileMenu() throws Exception {
        try (var project = new JavaFileMenuTest.Fixture()) {
            File file = project.source("Foo.kt", "package demo\nclass Foo\n");
            project.select(file);
            project.open();
            project.run(activity -> JavaFileMenuTest.click(3)); // Register as Service
            project.open();
            project.run(activity -> JavaFileMenuTest.click(7)); // Rename
            project.run(
                    activity -> {
                        View dialog = dialog();
                        TextView warning = dialog.findViewById(android.R.id.message);
                        assertEquals(
                                activity.getString(R.string.java_rename_manifest_warning),
                                warning.getText().toString());
                        ((EditText) dialog.findViewById(R.id.inputText)).setText("Bar.kt");
                        ((CheckBox) dialog.findViewById(R.id.renameOccurrencesCheckBox))
                                .setChecked(true);
                        dialog.findViewById(android.R.id.button1).performClick();
                    });
            awaitChanges(project);
            File renamed = new File(project.javaDir, "Bar.kt");
            assertFalse(file.exists());
            assertEquals(
                    "package demo\nclass Bar\n",
                    new String(Files.readAllBytes(renamed.toPath()), StandardCharsets.UTF_8));
            project.run(
                    activity ->
                            assertEquals(
                                    List.of("demo.Bar"),
                                    project.config(activity).getServiceManifestList()));

            project.open();
            project.run(activity -> JavaFileMenuTest.click(8)); // Delete
            project.run(activity -> dialog().findViewById(android.R.id.button1).performClick());
            awaitChanges(project);
            assertFalse(renamed.exists());
            project.run(
                    activity ->
                            assertTrue(
                                    project.config(activity).getServiceManifestList().isEmpty()));
        }
    }

    private static View dialog() {
        for (View view : WindowInspector.getGlobalWindowViews()) {
            if (view.isShown() && view.findViewById(android.R.id.button1) != null) return view;
        }
        throw new AssertionError("Expected confirmation dialog");
    }

    private static void awaitChanges(JavaFileMenuTest.Fixture project) throws Exception {
        var done = new CountDownLatch(1);
        project.run(
                activity ->
                        BackgroundTasks.runSerial(
                                TaskHost.of(activity),
                                "WaitForSourceFiles",
                                done::countDown,
                                null,
                                null));
        assertTrue(done.await(10, TimeUnit.SECONDS));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }
}
