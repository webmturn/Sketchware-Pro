package pro.sketchware.activities.design;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipFile;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.export.ExportProjectActivity;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.ProjectSettings;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.FileUtil;

@RunWith(AndroidJUnit4.class)
public class ProjectSourceExportTest {
    @Test(timeout = 30000)
    public void exportedZipContainsTheManifestApplicationAndCustomIcon() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            new ProjectSettings(project.id)
                    .setValue(ProjectSettings.SETTING_TARGET_SDK_VERSION, "33");
            String name = "SourceExportTest-" + UUID.randomUUID();
            var metadata = ProjectListManager.getProjectById(project.id);
            metadata.put("my_ws_name", name);
            metadata.put("custom_icon", true);
            metadata.put("isIconAdaptive", false);
            ProjectListManager.saveProject(project.id, metadata);
            File icon = new File(new File(SketchwarePaths.getIconsPath(), project.id), "icon.png");
            Bitmap bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.MAGENTA);
            try (FileOutputStream output = new FileOutputStream(icon)) {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
            } finally {
                bitmap.recycle();
            }
            File zip = new File(SketchwarePaths.getSketchwarePath(), "export_src/" + name + ".zip");
            assertFalse(zip.exists());
            Files.createDirectories(zip.toPath().getParent());
            Files.write(zip.toPath(), new byte[] {1, 2, 3});
            Intent intent =
                    new Intent(
                                    InstrumentationRegistry.getInstrumentation().getTargetContext(),
                                    ExportProjectActivity.class)
                            .putExtra("sc_id", project.id);
            try (ActivityScenario<ExportProjectActivity> scenario =
                    ActivityScenario.launch(intent)) {
                scenario.onActivity(
                        activity ->
                                activity.findViewById(R.id.export_source_button).performClick());
                AtomicBoolean finished = new AtomicBoolean();
                long deadline = SystemClock.uptimeMillis() + 15000;
                while (!finished.get() && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity(
                            activity ->
                                    finished.set(
                                            activity.findViewById(R.id.export_source_output_stage)
                                                            .getVisibility()
                                                    == View.VISIBLE));
                    if (!finished.get()) SystemClock.sleep(50);
                }
                assertTrue("Android Studio export did not complete", finished.get());
                try (ZipFile exported = new ZipFile(zip)) {
                    var buildFile = exported.getEntry("app/build.gradle");
                    assertNotNull(buildFile);
                    try (var input = exported.getInputStream(buildFile)) {
                        String gradle =
                                new String(
                                        FileUtil.readFromInputStream(input),
                                        StandardCharsets.UTF_8);
                        assertTrue(gradle.contains("compileSdk 36"));
                        assertTrue(gradle.contains("targetSdkVersion 33"));
                    }
                    String java = "app/src/main/java/test/f01/editor/";
                    assertNotNull(exported.getEntry(java + "SketchApplication.java"));
                    assertNotNull(exported.getEntry(java + "DebugActivity.java"));
                    var manifest = exported.getEntry("app/src/main/AndroidManifest.xml");
                    assertNotNull(manifest);
                    try (var input = exported.getInputStream(manifest)) {
                        String xml =
                                new String(
                                        FileUtil.readFromInputStream(input),
                                        StandardCharsets.UTF_8);
                        assertTrue(
                                xml.contains("android:name=\"test.f01.editor.SketchApplication\""));
                    }
                    var launcher =
                            exported.getEntry("app/src/main/res/mipmap-xhdpi/ic_launcher.png");
                    assertNotNull(launcher);
                    try (var input = exported.getInputStream(launcher)) {
                        assertArrayEquals(
                                Files.readAllBytes(icon.toPath()),
                                FileUtil.readFromInputStream(input));
                    }
                }
            } finally {
                Files.deleteIfExists(zip.toPath());
            }
        }
    }
}
