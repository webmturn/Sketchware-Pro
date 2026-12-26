package pro.sketchware.activities.editor;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;
import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.view.View;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import java.io.File;
import java.util.ArrayList;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.code.SrcCodeEditor;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.FileUtil;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class ResourceXmlMenuTest {
    @Test
    public void rowAndMenuBothOpenTheLayoutWithItsProject() throws Exception {
        String id = "__xml_menu_" + UUID.randomUUID();
        File root = new File(SketchwarePaths.getDataPath(id));
        File layout = new File(SketchwarePaths.getProjectResourcePath(id), "layout/test.xml");
        assertTrue(root.mkdirs());
        var launches = new ArrayList<Intent>();
        var monitor =
                new Instrumentation.ActivityMonitor() {
                    @Override
                    public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                        if (intent.getComponent() == null
                                || !SrcCodeEditor.class
                                        .getName()
                                        .equals(intent.getComponent().getClassName())) return null;
                        launches.add(intent);
                        return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
                    }
                };
        var instrumentation = getInstrumentation();
        instrumentation.addMonitor(monitor);
        try {
            assertTrue(layout.getParentFile().mkdirs());
            assertTrue(layout.createNewFile());
            Intent intent =
                    new Intent(instrumentation.getTargetContext(), ManageResourceActivity.class)
                            .putExtra("sc_id", id);
            try (ActivityScenario<ManageResourceActivity> scenario =
                    ActivityScenario.launch(intent)) {
                instrumentation.waitForIdleSync();
                scenario.onActivity(activity -> firstRow(activity).performClick());
                instrumentation.waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            View row = firstRow(activity);
                            row.performClick();
                            row.findViewById(R.id.more).performClick();
                        });
                instrumentation.waitForIdleSync();
                scenario.onActivity(activity -> JavaFileMenuTest.click(R.id.edit));
                assertEquals(2, launches.size());
                for (Intent launch : launches) {
                    assertEquals(layout.getPath(), launch.getStringExtra("content"));
                    assertEquals(id, launch.getStringExtra("sc_id"));
                }
            }
        } finally {
            instrumentation.removeMonitor(monitor);
            FileUtil.deleteFile(root.getPath());
        }
    }

    private static View firstRow(ManageResourceActivity activity) {
        RecyclerView list = activity.findViewById(R.id.filesListRecyclerView);
        return list.findViewHolderForAdapterPosition(0).itemView;
    }
}
