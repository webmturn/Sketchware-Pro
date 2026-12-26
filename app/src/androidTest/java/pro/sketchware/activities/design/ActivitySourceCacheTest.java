package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.StrictMode;
import androidx.test.platform.app.InstrumentationRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import pro.sketchware.beans.ComponentBean;
import pro.sketchware.beans.ProjectLibraryBean;
import pro.sketchware.core.build.IncrementalBuildCache;
import pro.sketchware.core.build.ProjectBuilder;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.build.ProjectFilePaths.ExportType;
import pro.sketchware.core.library.BuiltInLibraryManager;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.SketchwarePaths;

public class ActivitySourceCacheTest {
    @Test
    public void switchingBuildTypeDoesNotReuseAdMobTestSettings() throws Exception {
        try (var project = new CustomBlockBackupTest.OwnedProject()) {
            project.fixture.seed(false, false);
            String id = project.id();
            ProjectDataManager.reloadProjectFromData(id);
            var ads = ProjectDataManager.getLibraryManager(id).getAdmob();
            ads.useYn = ProjectLibraryBean.LIB_USE_Y;
            ads.reserved2 = "Interstitial : project-ad-unit";
            ProjectDataManager.getProjectDataManager(id)
                    .addComponent(
                            "MainActivity.java",
                            ComponentBean.COMPONENT_TYPE_INTERSTITIAL_AD,
                            "ad");

            for (var type :
                    new ExportType[] {
                        ExportType.DEBUG_APP,
                        ExportType.SIGN_APP,
                        ExportType.DEBUG_APP,
                        ExportType.AAB
                    }) {
                String source = generateMainActivity(id, type);
                assertNotNull(source);
                boolean debug = type == ExportType.DEBUG_APP;
                assertEquals(type.name(), debug, source.contains("setTestDeviceIds("));
                assertEquals(type.name(), !debug, source.contains("project-ad-unit"));
            }
        }
    }

    @Test
    public void removingHandwrittenActivityRestoresTheLatestBlocks() throws Exception {
        try (var project = new CustomBlockBackupTest.OwnedProject()) {
            project.fixture.seed(false, false);
            String id = project.id();
            ProjectDataManager.reloadProjectFromData(id);
            assertFalse(generateMainActivity(id, ExportType.DEBUG_APP).contains("after_override"));

            Path java = Path.of(SketchwarePaths.getProjectJavaPath(id));
            Files.createDirectories(java);
            Path custom = Files.createFile(java.resolve("MainActivity.java"));
            ProjectDataManager.getProjectDataManager(id)
                    .addVariable("MainActivity.java", 2, "after_override");
            assertNull(generateMainActivity(id, ExportType.DEBUG_APP));

            Files.delete(custom);
            assertTrue(generateMainActivity(id, ExportType.DEBUG_APP).contains("after_override"));
        }
    }

    @Test
    public void incrementalBuildNeedsMatchingClasspathAndCompiledClasses() throws Exception {
        var policy = StrictMode.getVmPolicy();
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            var paths = new ProjectFilePaths(context, project.id);
            var builder = new ProjectBuilder(context, paths);
            var classes = Files.createDirectories(Path.of(paths.compiledClassesPath, "my", "app"));
            var cache = new IncrementalBuildCache(paths.binDirectoryPath);
            cache.storeClasspath(builder.getClasspath());
            cache.save();
            assertFalse(builder.prepareIncrementalBuild());
            Files.createFile(classes.resolve("MainActivity.class"));
            assertTrue(builder.prepareIncrementalBuild());
            cache.storeClasspath("previous-dependencies");
            cache.save();
            assertFalse(builder.prepareIncrementalBuild());
        } finally {
            StrictMode.setVmPolicy(policy);
        }
    }

    private static String generateMainActivity(String id, ExportType type) {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var paths = new ProjectFilePaths(context, id);
        var files = ProjectDataManager.getFileManager(id);
        var data = ProjectDataManager.getProjectDataManager(id);
        var libraries = ProjectDataManager.getLibraryManager(id);
        paths.initializeMetadata(libraries, files, data, type);
        for (var bean :
                paths.generateSourceCodeBeans(
                        files, data, libraries, new BuiltInLibraryManager(id))) {
            if (bean.srcFileName.equals("MainActivity.java")) return bean.source;
        }
        return null;
    }
}
