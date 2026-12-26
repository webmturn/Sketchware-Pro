package pro.sketchware.activities.design;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.*;

import android.content.Intent;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.ListView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import com.google.gson.JsonParser;
import java.io.File;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.manifest.AndroidManifestInjection;
import pro.sketchware.core.codegen.AndroidManifestInjector;
import pro.sketchware.util.DefinitionFiles;
import pro.sketchware.util.xml.XmlBuilder;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class ManifestInjectionTest {
    @Test
    public void deleteSkipsNullEntriesAndKeepsOtherActivitiesAndApplicationTheme()
            throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            File attributes =
                    AndroidManifestInjector.getPathAndroidManifestAttributeInjection(project.id);
            File components =
                    AndroidManifestInjector.getPathAndroidManifestActivitiesComponents(project.id);
            String entries =
                    "[null,{\"name\":\"First\",\"value\":\"a\"},{\"name\":\"Second\",\"value\":\"b\",\"extra\":true},null]";
            DefinitionFiles.writeText(attributes, entries);
            DefinitionFiles.writeText(components, entries);
            Intent intent =
                    new Intent(
                                    getInstrumentation().getTargetContext(),
                                    AndroidManifestInjection.class)
                            .putExtra("sc_id", project.id)
                            .putExtra("file_name", "First.java");
            try (ActivityScenario<AndroidManifestInjection> scenario =
                    ActivityScenario.launch(intent)) {
                scenario.recreate();
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    // Block the components file's AtomicFile write, then retry the same row.
                    File pending = new File(components.getPath() + ".new");
                    assertTrue(pending.mkdir());
                    // AtomicFile can discard an empty .new directory when reading the old file.
                    File blocker = new File(pending, "keep");
                    assertTrue(blocker.createNewFile());
                    var before = JsonParser.parseString(DefinitionFiles.read(attributes));
                    deleteFirst(scenario);
                    assertEquals(before, JsonParser.parseString(DefinitionFiles.read(attributes)));
                    assertEquals(
                            JsonParser.parseString(entries),
                            JsonParser.parseString(DefinitionFiles.read(components)));
                    assertTrue(blocker.delete());
                    assertTrue(pending.delete());
                }
                deleteFirst(scenario);
                scenario.onActivity(
                        activity -> {
                            ListView list = activity.findViewById(R.id.activities_list_view);
                            assertEquals(1, list.getCount());
                            assertEquals("Second", list.getItemAtPosition(0));
                        });
            }
            var expected = JsonParser.parseString(entries).getAsJsonArray();
            expected.remove(1);
            assertEquals(expected, JsonParser.parseString(DefinitionFiles.read(components)));
            var remaining =
                    JsonParser.parseString(DefinitionFiles.read(attributes)).getAsJsonArray();
            assertEquals(
                    "_application_attrs",
                    remaining.remove(3).getAsJsonObject().get("name").getAsString());
            assertEquals(expected, remaining);
            var application = new XmlBuilder("application");
            AndroidManifestInjector.injectApplicationAttributes(application, project.id);
            assertTrue(application.toCode().contains("@style/AppTheme"));
        }
    }

    private static void deleteFirst(ActivityScenario<AndroidManifestInjection> scenario) {
        scenario.onActivity(
                activity -> {
                    ListView list = activity.findViewById(R.id.activities_list_view);
                    assertEquals(2, list.getCount());
                    View row = list.getAdapter().getView(0, null, list);
                    assertTrue(row.findViewById(R.id.cus_attr_layout).performLongClick());
                });
        getInstrumentation()
                .runOnMainSync(
                        () -> {
                            for (View root : WindowInspector.getGlobalWindowViews()) {
                                View confirm = root.findViewById(android.R.id.button1);
                                if (confirm != null && confirm.isShown()) {
                                    confirm.performClick();
                                    return;
                                }
                            }
                            fail("Missing delete confirmation");
                        });
        getInstrumentation().waitForIdleSync();
    }
}
