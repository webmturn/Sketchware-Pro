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
import com.google.android.material.button.MaterialButtonToggleGroup;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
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
