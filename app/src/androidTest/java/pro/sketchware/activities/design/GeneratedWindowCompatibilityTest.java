package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.w3c.dom.Element;
import org.xml.sax.InputSource;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.codegen.ActivityCodeGenerator;
import pro.sketchware.core.codegen.AndroidManifestInjector;
import pro.sketchware.core.codegen.ManifestGenerator;
import pro.sketchware.core.library.BuiltInLibraryManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.project.ProjectSettings;

@RunWith(AndroidJUnit4.class)
public class GeneratedWindowCompatibilityTest {
    @Test
    public void newerTargetsInsetActivitiesAndKeepLegacyBackOnlyWhereUsed() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            var paths = new ProjectFilePaths(context, project.id);
            var settings = new ProjectSettings(project.id);
            var data = new ProjectDataStore(project.id);
            var main = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
            main.keyboardSetting = 1;
            var plain = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "plain");
            var drawer = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "drawer");
            drawer.setActivityOptions(ProjectFileBean.OPTION_ACTIVITY_DRAWER);
            var fragment =
                    new ProjectFileBean(
                            ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "test_fragment");
            data.addEvent(
                    main.getJavaName(),
                    EventBean.EVENT_TYPE_ACTIVITY,
                    -1,
                    "onBackPressed",
                    "onBackPressed");
            var activities = new ArrayList<>(List.of(main, plain, drawer));

            settings.setValue(ProjectSettings.SETTING_TARGET_SDK_VERSION, "34");
            assertFalse(source(paths, main, data).contains("setOnApplyWindowInsetsListener"));
            var oldManifest = manifest(paths, activities, data);
            assertEquals(
                    "stateVisible",
                    activity(oldManifest, ".MainActivity")
                            .getAttribute("android:windowSoftInputMode"));

            settings.setValue(ProjectSettings.SETTING_TARGET_SDK_VERSION, "35");
            String code = source(paths, main, data);
            assertTrue(code.contains("Build.VERSION.SDK_INT >= 35"));
            assertTrue(code.contains("WindowInsets.Type.systemBars()"));
            assertTrue(code.contains("WindowInsets.Type.ime()"));
            assertTrue(code.contains(".setInsets("));
            assertTrue(code.contains("android.graphics.Insets.NONE"));
            assertFalse(source(paths, fragment, data).contains("setOnApplyWindowInsetsListener"));
            var modernManifest = manifest(paths, activities, data);
            assertEquals(
                    "stateVisible|adjustResize",
                    activity(modernManifest, ".MainActivity")
                            .getAttribute("android:windowSoftInputMode"));
            assertEquals(
                    "adjustResize",
                    activity(modernManifest, ".PlainActivity")
                            .getAttribute("android:windowSoftInputMode"));
            assertFalse(
                    activity(modernManifest, ".MainActivity")
                            .hasAttribute("android:enableOnBackInvokedCallback"));

            settings.setValue(ProjectSettings.SETTING_TARGET_SDK_VERSION, "36");
            var android16Manifest = manifest(paths, activities, data);
            assertEquals(
                    "false",
                    activity(android16Manifest, ".MainActivity")
                            .getAttribute("android:enableOnBackInvokedCallback"));
            assertEquals(
                    "false",
                    activity(android16Manifest, ".DrawerActivity")
                            .getAttribute("android:enableOnBackInvokedCallback"));
            assertFalse(
                    activity(android16Manifest, ".PlainActivity")
                            .hasAttribute("android:enableOnBackInvokedCallback"));

            var overrides =
                    AndroidManifestInjector.getPathAndroidManifestAttributeInjection(project.id)
                            .toPath();
            Files.createDirectories(overrides.getParent());
            Files.write(
                    overrides,
                    """
                    [{"name":"MainActivity","value":"android:windowSoftInputMode='adjustNothing' android:enableOnBackInvokedCallback=\\"true\\""},
                     {"name":"_apply_for_all_activities","value":"android:windowSoftInputMode=\\"adjustPan\\" android:label=\\"Input &amp; output\\""}]
                    """
                            .getBytes(StandardCharsets.UTF_8));
            var overridden = manifest(paths, activities, data);
            assertEquals(
                    "adjustPan",
                    activity(overridden, ".PlainActivity")
                            .getAttribute("android:windowSoftInputMode"));
            assertEquals(
                    "adjustNothing",
                    activity(overridden, ".MainActivity")
                            .getAttribute("android:windowSoftInputMode"));
            assertEquals(
                    "Input & output",
                    activity(overridden, ".MainActivity").getAttribute("android:label"));
            assertEquals(
                    "true",
                    activity(overridden, ".MainActivity")
                            .getAttribute("android:enableOnBackInvokedCallback"));

            Files.write(
                    overrides,
                    """
                    [{"name":"MainActivity","value":"android:label=\\"Help for android:windowSoftInputMode\\""}]
                    """
                            .getBytes(StandardCharsets.UTF_8));
            assertEquals(
                    "stateVisible|adjustResize",
                    activity(manifest(paths, activities, data), ".MainActivity")
                            .getAttribute("android:windowSoftInputMode"));
        }
    }

    private static String source(
            ProjectFilePaths paths, ProjectFileBean file, ProjectDataStore data) {
        return new ActivityCodeGenerator(paths.buildConfig, file, data)
                .generateCode(false, paths.sc_id);
    }

    private static Element manifest(
            ProjectFilePaths paths, ArrayList<ProjectFileBean> activities, ProjectDataStore data)
            throws Exception {
        var generator =
                new ManifestGenerator(
                        paths.buildConfig,
                        activities,
                        new BuiltInLibraryManager(paths.sc_id),
                        data);
        generator.setProjectFilePaths(paths);
        return DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(new InputSource(new StringReader(generator.generateManifest())))
                .getDocumentElement();
    }

    private static Element activity(Element manifest, String name) {
        var activities = manifest.getElementsByTagName("activity");
        for (int i = 0; i < activities.getLength(); i++) {
            var entry = (Element) activities.item(i);
            if (name.equals(entry.getAttribute("android:name"))) return entry;
        }
        throw new AssertionError("Activity missing from manifest: " + name);
    }
}
