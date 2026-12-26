package pro.sketchware.activities.design;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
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
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.export.ExportProjectActivity;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.ComponentBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.beans.ViewBeans;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.codegen.GradleFileGenerator;
import pro.sketchware.core.codegen.ManifestGenerator;
import pro.sketchware.core.library.BuiltInLibraries;
import pro.sketchware.core.library.BuiltInLibraryManager;
import pro.sketchware.core.library.ExcludeBuiltInLibrariesConfig;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.ProjectSettings;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.FileUtil;

@RunWith(AndroidJUnit4.class)
public class ProjectSourceExportTest {
    @Test
    public void messagingWithoutFirebaseSettingsStillGetsInternetAndDependencyVersion()
            throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var files = ProjectDataManager.getFileManager(project.id);
            var data = ProjectDataManager.getProjectDataManager(project.id);
            data.addComponent(
                    files.getActivities().get(0).getJavaName(),
                    ComponentBean.COMPONENT_TYPE_FIREBASE_CLOUD_MESSAGE,
                    "messaging");
            var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            var paths = new ProjectFilePaths(context, project.id);
            paths.initializeMetadata(
                    ProjectDataManager.getLibraryManager(project.id),
                    files,
                    data,
                    ProjectFilePaths.ExportType.ANDROID_STUDIO);
            var config = paths.buildConfig;
            assertFalse(config.isFirebaseEnabled);
            var generator =
                    new ManifestGenerator(
                            config, new ArrayList<>(), new BuiltInLibraryManager(project.id), data);
            generator.setProjectFilePaths(paths);
            assertTrue(generator.generateManifest().contains(Manifest.permission.INTERNET));

            String gradle = GradleFileGenerator.getBuildGradleString(36, 24, "33", config, false);
            assertTrue(gradle.contains("com.google.firebase:firebase-messaging'"));
            assertTrue(gradle.contains("platform('com.google.firebase:firebase-bom:"));

            var messaging =
                    BuiltInLibraries.BuiltInLibrary.ofName(BuiltInLibraries.FIREBASE_MESSAGING)
                            .orElseThrow();
            ExcludeBuiltInLibrariesConfig.saveConfig(project.id, true, List.of(messaging));
            gradle = GradleFileGenerator.getBuildGradleString(36, 24, "33", config, false);
            assertFalse(gradle.contains("firebase-messaging"));
            assertFalse(gradle.contains("firebase-bom"));
        }
    }

    @Test(timeout = 30000)
    public void exportedZipContainsTheManifestApplicationCustomIconAndWidgetLibraries()
            throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var files = ProjectDataManager.getFileManager(project.id);
            var data = ProjectDataManager.getProjectDataManager(project.id);
            var block = new BlockBean("1", "add source %s", " ", "addSourceDirectly");
            block.parameters.add("setTitle(\"saved-title\");");
            data.putBlocks(
                    "MainActivity.java",
                    "initializeLogic_initializeLogic",
                    new ArrayList<>(List.of(block)));
            assertTrue(data.saveLogicFile(new File(project.data, "logic").getPath()));
            block.parameters.set(0, "setTitle(\"draft-title\");");
            ProjectDataManager.getLibraryManager(project.id)
                    .getCompat()
                    .configurations
                    .put("material3", true);
            var player = new ViewBean("player", ViewBeans.VIEW_TYPE_WIDGET_YOUTUBEPLAYERVIEW);
            player.convert =
                    "com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView";
            var sidebar = new ViewBean("sidebar", ViewBeans.VIEW_TYPE_WIDGET_WAVESIDEBAR);
            sidebar.convert = "com.sayuti.lib.WaveSideBar";
            sidebar.inject = "app:sidebar_position=\"left\"";
            var refresh = new ViewBean("refresh", ViewBeans.VIEW_TYPE_LAYOUT_SWIPEREFRESHLAYOUT);
            refresh.convert = "androidx.swiperefreshlayout.widget.SwipeRefreshLayout";
            for (var view : List.of(player, sidebar, refresh)) {
                view.parent = "root";
                data.addView(files.getActivities().get(0).getXmlName(), view);
            }
            assertTrue(
                    data.saveViewFile(
                            new File(SketchwarePaths.getDataPath(project.id), "view").getPath()));
            new ProjectSettings(project.id)
                    .setValues(
                            Map.of(
                                    ProjectSettings.SETTING_MINIMUM_SDK_VERSION, "24",
                                    ProjectSettings.SETTING_TARGET_SDK_VERSION, "33"));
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
                        assertTrue(gradle.contains("minSdkVersion 24"));
                        assertTrue(gradle.contains("targetSdkVersion 33"));
                        assertTrue(
                                gradle.contains(
                                        "implementation 'androidx.recyclerview:recyclerview:"));
                        assertTrue(
                                gradle.contains(
                                        "implementation 'androidx.swiperefreshlayout:swiperefreshlayout:1.0.0'"));
                        assertFalse(gradle.contains("com.pierfrancescosoffritti"));
                    }
                    var playerAar = readAar(exported, BuiltInLibraries.ANDROID_YOUTUBE_PLAYER);
                    assertTrue(playerAar.containsKey("res/raw/ayp_youtube_player.html"));
                    var sidebarAar = readAar(exported, BuiltInLibraries.WAVE_SIDE_BAR);
                    assertTrue(
                            new String(
                                            sidebarAar.get("AndroidManifest.xml"),
                                            StandardCharsets.UTF_8)
                                    .contains("package=\"com.sayuti.lib\""));
                    assertTrue(
                            new String(sidebarAar.get("R.txt"), StandardCharsets.UTF_8)
                                    .contains("int styleable WaveSideBar_sidebar_position "));
                    assertTrue(
                            new String(
                                            sidebarAar.get("res/values/attrs.xml"),
                                            StandardCharsets.UTF_8)
                                    .contains("name=\"sidebar_position\""));
                    String java = "app/src/main/java/test/f01/editor/";
                    try (var input =
                            exported.getInputStream(
                                    exported.getEntry(java + "MainActivity.java"))) {
                        String source =
                                new String(
                                        FileUtil.readFromInputStream(input),
                                        StandardCharsets.UTF_8);
                        assertTrue(source, source.contains("saved-title"));
                        assertFalse(source.contains("draft-title"));
                    }
                    try (var input =
                            exported.getInputStream(
                                    exported.getEntry("app/src/main/res/values/styles.xml"))) {
                        String styles =
                                new String(
                                        FileUtil.readFromInputStream(input),
                                        StandardCharsets.UTF_8);
                        assertFalse(styles, styles.contains("Theme.Material3."));
                    }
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

    private static Map<String, byte[]> readAar(ZipFile exported, String name) throws IOException {
        var aar = exported.getEntry("app/libs/" + name + ".aar");
        assertNotNull(name, aar);
        var entries = new HashMap<String, byte[]>();
        try (var library = new ZipInputStream(exported.getInputStream(aar))) {
            for (var entry = library.getNextEntry();
                    entry != null;
                    entry = library.getNextEntry()) {
                entries.put(entry.getName(), FileUtil.readFromInputStream(library));
            }
        }
        assertNotNull(entries.get("AndroidManifest.xml"));
        assertTrue(entries.get("classes.jar").length > 0);
        return entries;
    }
}
