package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.widget.CompoundButton;
import androidx.fragment.app.Fragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Set;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.EditorFragmentFactory;
import pro.sketchware.core.project.ProguardHandler;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.project.StringfogHandler;

@RunWith(AndroidJUnit4.class)
public class CodeShrinkingSettingsTest {
    @Test
    public void openingAnotherProjectDoesNotChangeTheFirstProjectsRules() throws Exception {
        try (var first = new ProjectEditorPersistenceTest.Fixture();
                var second = new ProjectEditorPersistenceTest.Fixture()) {
            var firstHandler = new ProguardHandler(first.id);
            var secondHandler = new ProguardHandler(second.id);
            assertEquals(
                    SketchwarePaths.getProjectProguardRulesPath(first.id),
                    firstHandler.getCustomProguardRules());
            assertEquals(
                    SketchwarePaths.getProjectProguardRulesPath(second.id),
                    secondHandler.getCustomProguardRules());
        }
    }

    @Test
    public void emptyShrinkingSettingsCanBeReadAndUpdated() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            var config = Paths.get(SketchwarePaths.getProjectProguardConfigPath(project.id));
            var handler = new ProguardHandler(project.id);
            for (String content : new String[] {"", "null"}) {
                Files.write(config, content.getBytes(StandardCharsets.UTF_8));
                assertFalse(handler.isShrinkingEnabled());
                assertFalse(handler.isDebugFilesEnabled());
                assertFalse(handler.isR8Enabled());

                handler.setProguardEnabled(true);
                handler.setDebugEnabled(true);
                handler.setR8Enabled(true);
                assertTrue(handler.isShrinkingEnabled());
                assertTrue(handler.isDebugFilesEnabled());
                assertTrue(handler.isR8Enabled());
            }
        }
    }

    @Test
    public void changingOneFlagKeepsOtherValuesAndRefusesBrokenSettings() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            var config = Paths.get(SketchwarePaths.getProjectProguardConfigPath(project.id));
            var handler = new ProguardHandler(project.id);
            Files.write(config, "{\"debug\":null,\"r8\":true}".getBytes(StandardCharsets.UTF_8));
            assertTrue(handler.setProguardEnabled(true));
            assertTrue(handler.isDebugFilesEnabled());
            assertTrue(handler.isR8Enabled());

            String broken = "{\"enabled\":";
            Files.write(config, broken.getBytes(StandardCharsets.UTF_8));
            assertFalse(handler.setR8Enabled(false));
            assertEquals(broken, new String(Files.readAllBytes(config), StandardCharsets.UTF_8));
        }
    }

    @Test
    public void fullModeLibrariesFollowTheCurrentShrinkingSettings() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            var handler = new ProguardHandler(project.id);
            var libraries =
                    Paths.get(SketchwarePaths.getProjectProguardFullModeConfigPath(project.id));
            Files.write(libraries, "[\"one\",\"one\",\"two\"]".getBytes(StandardCharsets.UTF_8));
            assertTrue(handler.getFullModeLibraries().isEmpty());

            handler.setProguardEnabled(true);
            assertEquals(Set.of("one", "two"), handler.getFullModeLibraries());
            Files.write(libraries, "null".getBytes(StandardCharsets.UTF_8));
            assertTrue(handler.getFullModeLibraries().isEmpty());
        }
    }

    @Test
    public void failedEngineChangeRestoresTheCheckedProguardButton() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            var handler = new ProguardHandler(project.id);
            assertTrue(handler.setProguardEnabled(true));
            var config = SketchwarePaths.getProjectProguardConfigPath(project.id);
            Files.createDirectory(Paths.get(config + ".tmp"));

            var instrumentation = InstrumentationRegistry.getInstrumentation();
            var intent =
                    new Intent(instrumentation.getTargetContext(), ManageProguardActivity.class);
            intent.putExtra("sc_id", project.id);
            try (ActivityScenario<ManageProguardActivity> scenario =
                    ActivityScenario.launch(intent)) {
                scenario.onActivity(
                        activity -> {
                            MaterialButton r8 = activity.findViewById(R.id.engine_r8);
                            assertTrue(r8.isEnabled());
                            r8.performClick();
                        });
                instrumentation.waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            MaterialButton r8 = activity.findViewById(R.id.engine_r8);
                            MaterialButton proguard = activity.findViewById(R.id.engine_proguard);
                            MaterialButtonToggleGroup group =
                                    activity.findViewById(R.id.shrinker_choice);
                            assertEquals(R.id.engine_proguard, group.getCheckedButtonId());
                            assertTrue(proguard.isChecked());
                            assertFalse(r8.isChecked());
                            assertTrue(activity.findViewById(R.id.sw_pg_debug).isEnabled());
                        });
                assertFalse(handler.isR8Enabled());
            }
        }
    }

    @Test
    public void existingShrinkingAndStringFogSettingsCanBeChangedIndependently() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            var shrinking = Paths.get(SketchwarePaths.getProjectProguardConfigPath(project.id));
            var stringfog = Paths.get(SketchwarePaths.getProjectStringfogConfigPath(project.id));
            String originalShrinking = "{\"enabled\":\"false\",\"r8\":\"true\",\"debug\":\"true\"}";
            Files.write(shrinking, originalShrinking.getBytes(StandardCharsets.UTF_8));
            Files.write(stringfog, "{\"enabled\":\"true\"}".getBytes(StandardCharsets.UTF_8));
            var stringFog = new StringfogHandler(project.id);

            Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            var intent = new Intent(context, ManageProguardActivity.class);
            intent.putExtra("sc_id", project.id);

            try (ActivityScenario<ManageProguardActivity> scenario =
                    ActivityScenario.launch(intent)) {
                scenario.onActivity(
                        activity -> {
                            CompoundButton shrinker = activity.findViewById(R.id.sw_pg_enabled);
                            CompoundButton fog = activity.findViewById(R.id.sw_stringfog);
                            MaterialButtonToggleGroup engine =
                                    activity.findViewById(R.id.shrinker_choice);
                            assertFalse(shrinker.isChecked());
                            assertEquals(R.id.engine_r8, engine.getCheckedButtonId());
                            assertTrue(fog.isChecked());
                            assertTrue(fog.isEnabled());
                            activity.findViewById(R.id.stringfog_row).performClick();
                            assertFalse(fog.isChecked());
                        });
                assertEquals(
                        originalShrinking,
                        new String(Files.readAllBytes(shrinking), StandardCharsets.UTF_8));
                assertFalse(stringFog.isStringfogEnabled());

                scenario.onActivity(
                        activity -> {
                            activity.findViewById(R.id.sw_pg_enabled).performClick();
                            activity.findViewById(R.id.engine_proguard).performClick();
                        });
                var handler = new ProguardHandler(project.id);
                assertTrue(handler.isShrinkingEnabled());
                assertFalse(handler.isR8Enabled());
                assertTrue(handler.isDebugFilesEnabled());
                assertFalse(stringFog.isStringfogEnabled());

                scenario.recreate();
                scenario.onActivity(
                        activity -> {
                            CompoundButton shrinker = activity.findViewById(R.id.sw_pg_enabled);
                            CompoundButton fog = activity.findViewById(R.id.sw_stringfog);
                            MaterialButtonToggleGroup engine =
                                    activity.findViewById(R.id.shrinker_choice);
                            assertTrue(shrinker.isChecked());
                            assertEquals(R.id.engine_proguard, engine.getCheckedButtonId());
                            assertFalse(fog.isChecked());
                        });
            }
        }
    }

    @Test
    public void oldStringFogSheetResolvesToAnEmptyFragment() {
        Fragment restored =
                new EditorFragmentFactory()
                        .instantiate(
                                getClass().getClassLoader(),
                                "pro.sketchware.activities.design.ManageStringFogFragment");
        assertEquals(Fragment.class, restored.getClass());
    }
}
