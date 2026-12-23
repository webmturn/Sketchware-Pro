package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.command.ManageXMLCommandActivity;
import pro.sketchware.activities.editor.command.adapters.XMLCommandAdapter;
import pro.sketchware.core.project.ProjectSettings;

@RunWith(AndroidJUnit4.class)
public class XmlCommandListTest {
    private static ActivityScenario<ManageXMLCommandActivity> open(
            ProjectEditorPersistenceTest.Fixture project) throws Exception {
        project.seed(false, false);
        new ProjectSettings(project.id)
                .setValue(
                        ProjectSettings.SETTING_NEW_XML_COMMAND,
                        ProjectSettings.SETTING_GENERIC_VALUE_TRUE);
        String commands =
                """
                [{"input":">main.xml","reference":"first"}]
                """;
        Files.write(
                project.data.toPath().resolve("command"),
                commands.getBytes(StandardCharsets.UTF_8));
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        return ActivityScenario.launch(
                new Intent(context, ManageXMLCommandActivity.class).putExtra("sc_id", project.id));
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    public void addingACommandInsertsOneRowAndKeepsThePreviousSnapshot() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture();
                var scenario = open(project)) {
            var inserted = new CountDownLatch(1);
            scenario.onActivity(
                    activity -> {
                        RecyclerView list = activity.findViewById(R.id.list);
                        var adapter = (XMLCommandAdapter) list.getAdapter();
                        var previous = adapter.getCurrentList();
                        adapter.registerAdapterDataObserver(
                                new RecyclerView.AdapterDataObserver() {
                                    @Override
                                    public void onItemRangeInserted(
                                            int positionStart, int itemCount) {
                                        if (positionStart == 1 && itemCount == 1)
                                            inserted.countDown();
                                    }
                                });
                        activity.findViewById(R.id.fab).performClick();
                        for (View window : WindowInspector.getGlobalWindowViews()) {
                            EditText name = window.findViewById(R.id.xml_name);
                            if (name == null) continue;
                            name.setText("styles.xml");
                            ((EditText) window.findViewById(R.id.reference)).setText("second");
                            ((EditText) window.findViewById(R.id.command)).setText("add");
                            window.findViewById(R.id.positive).performClick();
                            assertEquals(1, previous.size());
                            return;
                        }
                        throw new AssertionError("XML command editor did not open");
                    });
            assertTrue(inserted.await(5, TimeUnit.SECONDS));
            scenario.recreate();
            scenario.onActivity(
                    activity -> {
                        RecyclerView list = activity.findViewById(R.id.list);
                        var commands = ((XMLCommandAdapter) list.getAdapter()).getCurrentList();
                        assertEquals(2, commands.size());
                        assertEquals("first", commands.get(0).get("reference"));
                        assertEquals("second", commands.get(1).get("reference"));
                    });
        }
    }

    @Test
    public void removedCommandDoesNotDispatchAnotherClick() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture();
                var scenario = open(project)) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            scenario.onActivity(
                    activity -> {
                        RecyclerView list = activity.findViewById(R.id.list);
                        var adapter = (XMLCommandAdapter) list.getAdapter();
                        var holder = list.findViewHolderForAdapterPosition(0);
                        assertNotNull(holder);
                        var clicks = new AtomicInteger();
                        adapter.setOnItemClickListener(item -> clicks.incrementAndGet());
                        holder.itemView.performClick();
                        adapter.submitList(null);
                        assertEquals(RecyclerView.NO_POSITION, holder.getBindingAdapterPosition());
                        holder.itemView.performClick();
                        assertEquals(1, clicks.get());
                    });
        }
    }
}
