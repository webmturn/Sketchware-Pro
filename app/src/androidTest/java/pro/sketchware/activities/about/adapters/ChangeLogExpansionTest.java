package pro.sketchware.activities.about.adapters;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.about.models.AboutResponseModel.ChangeLogs;
import pro.sketchware.activities.base.PermissionResultTestActivity;

@RunWith(AndroidJUnit4.class)
public class ChangeLogExpansionTest {
    @Test(timeout = 15000)
    public void expandingAndCollapsingReflowsNeighboringRows() {
        try (var scenario = ActivityScenario.launch(PermissionResultTestActivity.class)) {
            var list = new AtomicReference<RecyclerView>();
            scenario.onActivity(
                    activity -> {
                        activity.getWindow()
                                .addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        RecyclerView recycler = new RecyclerView(activity);
                        recycler.setLayoutManager(new LinearLayoutManager(activity));
                        recycler.setAdapter(
                                new ChangeLogAdapter(
                                        new ArrayList<>(
                                                List.of(new ChangeLogs(), new ChangeLogs()))));
                        activity.setContentView(recycler);
                        list.set(recycler);
                    });
            assertRows(scenario, list.get(), View.GONE);
            scenario.onActivity(
                    activity -> {
                        View row = list.get().findViewHolderForAdapterPosition(0).itemView;
                        LinearLayout card = row.findViewById(R.id.log_background);
                        assertNull(card.getLayoutTransition());
                        assertTrue(card.performClick());
                    });
            assertRows(scenario, list.get(), View.VISIBLE);
            scenario.onActivity(
                    activity ->
                            assertTrue(
                                    list.get()
                                            .findViewHolderForAdapterPosition(0)
                                            .itemView
                                            .findViewById(R.id.log_background)
                                            .performClick()));
            assertRows(scenario, list.get(), View.GONE);
        }
    }

    private static void assertRows(
            ActivityScenario<PermissionResultTestActivity> scenario,
            RecyclerView list,
            int visibility) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        long deadline = SystemClock.uptimeMillis() + 5000;
        while (true) {
            boolean[] ready = {false};
            scenario.onActivity(
                    activity -> {
                        var first = list.findViewHolderForAdapterPosition(0);
                        var second = list.findViewHolderForAdapterPosition(1);
                        if (first != null
                                && second != null
                                && !list.isAnimating()
                                && first.itemView
                                                .findViewById(R.id.view_additional_info)
                                                .getVisibility()
                                        == visibility) {
                            assertTrue(first.itemView.getBottom() <= second.itemView.getTop());
                            ready[0] = true;
                        }
                    });
            if (ready[0]) return;
            assertTrue("Changelog rows did not settle", SystemClock.uptimeMillis() < deadline);
            SystemClock.sleep(20);
        }
    }
}
