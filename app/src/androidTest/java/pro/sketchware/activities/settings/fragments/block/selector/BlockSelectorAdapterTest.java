package pro.sketchware.activities.settings.fragments.block.selector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.ContextThemeWrapper;
import android.view.View;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.settings.fragments.block.selector.details.BlockSelectorDetailsAdapter;

@RunWith(AndroidJUnit4.class)
public class BlockSelectorAdapterTest {
    private RecyclerView list;

    @Test
    public void detailsIgnoreStaleClicksAfterRemoval() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(
                () -> {
                    var items = new ArrayList<>(List.of("A", "B", "A"));
                    var clicks = new ArrayList<Integer>();
                    var adapter = new BlockSelectorDetailsAdapter(items, clicks::add);
                    showList(adapter);
                    list.findViewHolderForAdapterPosition(2).itemView.performClick();
                    View oldB = list.findViewHolderForAdapterPosition(1).itemView;

                    items.remove(0);
                    adapter.notifyDataSetChanged();
                    oldB.performClick();
                    layout();
                    View first = list.findViewHolderForAdapterPosition(0).itemView;
                    first.performClick();
                    assertEquals(List.of(2, 0), clicks);
                    assertEquals(2, adapter.getItemCount());
                    float[] radii = cornerRadii(first);
                    assertTrue("The new first row needs rounded top corners", radii[0] > radii[4]);
                });
    }

    @Test
    public void removingRowsUpdatesClickPositionsAndRoundedCorners() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var selectors = new ArrayList<Selector>();
        for (String name : List.of("A", "B", "C", "D", "E")) {
            selectors.add(new Selector(name, name, new ArrayList<>()));
        }

        var actions = new ArrayList<String>();
        var applied = new CountDownLatch(1);
        var adapter =
                new BlockSelectorAdapter(
                        (selector, index) -> actions.add("open " + selectors.get(index).getName()),
                        (selector, index) ->
                                actions.add("edit " + selectors.get(index).getName())) {
                    @Override
                    public void onCurrentListChanged(List<Row> previous, List<Row> current) {
                        if (!previous.isEmpty()) applied.countDown();
                    }
                };
        instrumentation.runOnMainSync(
                () -> {
                    adapter.submitSelectors(selectors);
                    showList(adapter);
                    selectors.remove(4);
                    selectors.remove(1);
                    adapter.submitSelectors(selectors);
                });
        assertTrue(applied.await(5, TimeUnit.SECONDS));
        instrumentation.runOnMainSync(
                () -> {
                    layout();
                    View middle = list.findViewHolderForAdapterPosition(1).itemView;
                    middle.performClick();
                    middle.performLongClick();
                    assertEquals(List.of("open C", "edit C"), actions);

                    View last = list.findViewHolderForAdapterPosition(2).itemView;
                    float[] radii = cornerRadii(last);
                    assertTrue("The last row needs rounded bottom corners", radii[4] > radii[0]);
                });
    }

    private static float[] cornerRadii(View row) {
        var ripple = (RippleDrawable) row.getBackground();
        return ((GradientDrawable) ripple.getDrawable(0)).getCornerRadii();
    }

    private void showList(RecyclerView.Adapter<?> adapter) {
        var context =
                new ContextThemeWrapper(
                        InstrumentationRegistry.getInstrumentation().getTargetContext(),
                        R.style.Theme_SketchwarePro);
        list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setItemAnimator(null);
        list.setAdapter(adapter);
        layout();
    }

    private void layout() {
        int spec = View.MeasureSpec.makeMeasureSpec(2048, View.MeasureSpec.EXACTLY);
        list.measure(spec, spec);
        list.layout(0, 0, 2048, 2048);
    }
}
