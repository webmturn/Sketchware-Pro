package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static pro.sketchware.activities.design.ProjectEditorPersistenceTest.waitUntil;

import android.animation.ValueAnimator;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.LogicEditorActivity;
import pro.sketchware.activities.editor.logic.ExtraMenuBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.core.block.view.BlockView;
import pro.sketchware.core.project.ProjectDataManager;

@RunWith(AndroidJUnit4.class)
public class LogicPaletteTest {
    private ProjectEditorPersistenceTest.Fixture fixture;
    private ActivityScenario<LogicEditorActivity> editor;

    @Before
    public void openPalette() throws Exception {
        fixture = new ProjectEditorPersistenceTest.Fixture();
        fixture.seed(false, false);
        ProjectDataManager.reloadProjectFromData(fixture.id);
        var page = ProjectDataManager.getFileManager(fixture.id).getFileByXmlName("main.xml");
        var event = new EventBean(EventBean.EVENT_TYPE_ACTIVITY, -1, "onCreate", "initializeLogic");
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        editor =
                ActivityScenario.launch(
                        LogicEditorActivity.eventIntent(context, fixture.id, page, event));
        await(
                activity ->
                        activity.blockPane.getVisibility() == View.VISIBLE
                                && activity.paletteSelector.getAdapter().getItemCount() > 0);
        editor.onActivity(activity -> activity.togglePaletteVisibility(true));
        await(
                activity ->
                        activity.findViewById(R.id.actions_container).isShown()
                                && paletteFullyOpen(activity));
    }

    private static boolean paletteFullyOpen(LogicEditorActivity activity) {
        View palette = activity.findViewById(R.id.layout_palette);
        return palette.getTranslationX() == 0 && palette.getTranslationY() == 0;
    }

    @After
    public void closeEditor() throws Exception {
        try {
            if (editor != null) editor.close();
        } finally {
            if (fixture != null) fixture.close();
        }
    }

    @Test
    public void scrollingHidesOnlyTheActionsAndLeavesRoomForTheLastBlock() throws Exception {
        editor.onActivity(
                activity -> {
                    var pane = activity.blockPane;
                    pane.dragBlock.setY(pane.getHeight());
                    pane.updatePaneSize();
                    int bottom = (int) pane.dragBlock.getY() + pane.dragBlock.getHeightSum();
                    int controls = activity.findViewById(R.id.palette_controls).getHeight();
                    assertTrue(controls > 0);
                    assertTrue(pane.getLayoutParams().height - bottom >= controls);
                    activity.findViewById(R.id.editor).scrollBy(0, controls);
                });
        await(
                activity ->
                        activity.findViewById(R.id.actions_container).getVisibility()
                                == View.INVISIBLE);
        editor.onActivity(
                activity -> assertTrue(activity.findViewById(R.id.fab_toggle_palette).isShown()));
        await(
                activity -> {
                    View actions = activity.findViewById(R.id.actions_container);
                    return actions.isShown() && actions.getAlpha() == 1f;
                });
    }

    @Test
    public void closingPaletteBringsShortCanvasBackIntoView() throws Exception {
        await(
                activity -> {
                    View canvas = activity.findViewById(R.id.editor);
                    return canvas.getWidth() < activity.blockPane.getWidth()
                            || canvas.getHeight() < activity.blockPane.getHeight();
                });
        editor.onActivity(
                activity -> {
                    scrollToCanvasEdge(activity);
                    activity.togglePaletteVisibility(false);
                });
        await(
                activity -> {
                    View canvas = activity.findViewById(R.id.editor);
                    View page = activity.findViewById(R.id.layout);
                    return canvas.getWidth() == page.getWidth()
                            && canvas.getBottom() == page.getHeight();
                });
        editor.onActivity(
                activity -> {
                    View canvas = activity.findViewById(R.id.editor);
                    assertEquals(0, canvas.getScrollX());
                    assertEquals(0, canvas.getScrollY());
                });
    }

    @Test
    public void focusingTheLastBlockStopsAtTheCanvasEdge() throws Exception {
        editor.onActivity(
                a -> {
                    var pane = a.blockPane;
                    var last =
                            a.dropBlockOnPane(
                                    new BlockView(a, 12, "", " ", "doToast"), 0, 0, false);
                    last.setY(pane.getHeight());
                    pane.updatePaneSize();
                });
        await(
                a ->
                        !a.blockPane.isLayoutRequested()
                                && a.blockPane.findBlockById(12).getHeight() > 0);
        editor.onActivity(a -> a.focusBlockReference(a.blockPane.findBlockById(12)));
        await(a -> a.findViewById(R.id.editor).getScrollY() > 0);
        editor.onActivity(
                a -> {
                    View canvas = a.findViewById(R.id.editor);
                    assertTrue(canvas.getScrollY() <= a.blockPane.getHeight() - canvas.getHeight());
                });
    }

    private static void scrollToCanvasEdge(LogicEditorActivity activity) {
        View canvas = activity.findViewById(R.id.editor);
        var pane = activity.blockPane;
        canvas.scrollTo(
                Math.max(0, pane.getWidth() - canvas.getWidth()),
                Math.max(0, pane.getHeight() - canvas.getHeight()));
        assertTrue(canvas.getScrollX() > 0 || canvas.getScrollY() > 0);
    }

    @Test
    public void longPressKeepsActionsHiddenAcrossCategoriesAndPaletteToggles() throws Exception {
        editor.onActivity(
                activity -> {
                    View toggle = activity.findViewById(R.id.fab_toggle_palette);
                    View actions = activity.findViewById(R.id.actions_container);
                    assertTrue(toggle.performLongClick());
                    assertFalse(actions.isShown());
                    activity.paletteSelector.performClickPalette(1);
                    assertFalse(actions.isShown());
                    toggle.performClick();
                });
        await(
                activity -> {
                    View palette = activity.findViewById(R.id.layout_palette);
                    View area = activity.findViewById(R.id.area_palette);
                    return palette.getTranslationY() == area.getHeight()
                            || palette.getTranslationX() == area.getWidth();
                });
        editor.onActivity(
                activity -> {
                    View toggle = activity.findViewById(R.id.fab_toggle_palette);
                    assertTrue(toggle.performLongClick());
                    assertFalse(toggle.isHapticFeedbackEnabled());
                    toggle.performClick();
                });
        await(LogicPaletteTest::paletteFullyOpen);
        editor.onActivity(
                activity -> {
                    View actions = activity.findViewById(R.id.actions_container);
                    assertFalse(actions.isShown());
                    assertTrue(activity.findViewById(R.id.fab_toggle_palette).performLongClick());
                    assertTrue(actions.isShown());
                });
    }

    @Test
    public void refiningSearchStopsBothFlingsAtTheFirstResult() throws Exception {
        editor.onActivity(
                activity -> {
                    var data = ProjectDataManager.getProjectDataManager(fixture.id);
                    for (int i = 0; i < 32; i++) {
                        data.addVariable(
                                activity.projectFile.getJavaName(),
                                ExtraMenuBean.VARIABLE_TYPE_NUMBER,
                                "scrollProbe" + (i == 0 ? "W".repeat(160) : i));
                    }
                    submit(activity, "scrollPro");
                });
        await(
                activity ->
                        activity.paletteBlock.findViewById(R.id.scroll).canScrollVertically(1)
                                && activity.paletteBlock
                                        .findViewById(R.id.scroll_horizontal)
                                        .canScrollHorizontally(1)
                                && activity.paletteBlock.findViewWithTag("getVar") != null);
        CountDownLatch drawn = new CountDownLatch(1);
        editor.onActivity(
                activity -> {
                    ScrollView rows = activity.paletteBlock.findViewById(R.id.scroll);
                    HorizontalScrollView columns =
                            activity.paletteBlock.findViewById(R.id.scroll_horizontal);
                    rows.scrollTo(0, 120);
                    columns.scrollTo(120, 0);
                    assertTrue(rows.getScrollY() > 0);
                    assertTrue(columns.getScrollX() > 0);
                    rows.fling(4000);
                    columns.fling(4000);
                    submit(activity, "scrollProbe");
                    View results = activity.paletteBlock;
                    results.postOnAnimation(() -> results.postOnAnimation(drawn::countDown));
                });
        assertTrue(drawn.await(3, TimeUnit.SECONDS));
        editor.onActivity(
                activity -> {
                    assertEquals(0, activity.paletteBlock.findViewById(R.id.scroll).getScrollY());
                    assertEquals(
                            0,
                            activity.paletteBlock
                                    .findViewById(R.id.scroll_horizontal)
                                    .getScrollX());
                    submit(activity, "%b");
                    assertNull(activity.paletteBlock.findViewWithTag("if"));
                });
    }

    private static void submit(LogicEditorActivity activity, String query) {
        EditText search = activity.findViewById(R.id.search_header);
        search.setText(query);
        search.onEditorAction(EditorInfo.IME_ACTION_SEARCH);
    }

    @Test
    public void narrowLandscapeKeepsTheBlockListAndControlsOnScreen() throws Exception {
        editor.onActivity(
                activity -> {
                    activity.paletteSelector.performClickPalette(3);
                    float density = activity.getResources().getDisplayMetrics().density;
                    View page = activity.findViewById(R.id.layout);
                    var size = page.getLayoutParams();
                    size.width = Math.round(280 * density);
                    size.height = Math.round(240 * density);
                    page.setLayoutParams(size);
                });
        await(
                activity -> {
                    View page = activity.findViewById(R.id.layout);
                    return page.getWidth() == page.getLayoutParams().width;
                });
        editor.onActivity(
                activity ->
                        activity.layoutEditorForOrientation(Configuration.ORIENTATION_LANDSCAPE));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        editor.onActivity(
                activity -> {
                    View page = activity.findViewById(R.id.layout);
                    View toolbar = activity.findViewById(R.id.toolbar);
                    View panel = activity.findViewById(R.id.layout_palette);
                    View area = activity.findViewById(R.id.area_palette);
                    View rows = activity.findViewById(R.id.scroll);
                    View canvas = activity.findViewById(R.id.editor);
                    assertTrue(rows.getWidth() >= page.getWidth() / 2);
                    assertTrue(rows.getHeight() > 0);
                    assertTrue(panel.getTop() >= toolbar.getBottom());
                    assertEquals(page.getHeight(), panel.getBottom());
                    assertEquals(canvas.getBottom(), panel.getTop() + area.getTop());
                    var size = page.getLayoutParams();
                    size.height =
                            Math.round(154 * activity.getResources().getDisplayMetrics().density);
                    page.setLayoutParams(size);
                });
        await(
                activity -> {
                    View page = activity.findViewById(R.id.layout);
                    return page.getHeight() == page.getLayoutParams().height
                            && !page.isLayoutRequested();
                });
        editor.onActivity(
                activity -> {
                    View search = activity.findViewById(R.id.search_header);
                    Rect visible = new Rect();
                    assertTrue(search.getGlobalVisibleRect(visible));
                    assertTrue(visible.height() >= search.getMinimumHeight());
                    activity.togglePaletteVisibility(false);
                });
        await(
                activity ->
                        activity.findViewById(R.id.layout_palette).getTranslationY()
                                == activity.findViewById(R.id.area_palette).getHeight());
        editor.onActivity(
                activity -> {
                    View fab = activity.findViewById(R.id.fab_toggle_palette);
                    Rect visible = new Rect();
                    assertTrue(fab.getGlobalVisibleRect(visible));
                    assertEquals(fab.getHeight(), visible.height());
                });
    }

    @Test
    public void paletteMovesWithTheKeyboardAndReturnsToItsOriginalPosition() throws Exception {
        var heights = new ArrayList<Integer>();
        editor.onActivity(
                activity -> {
                    View layout = activity.findViewById(R.id.layout);
                    heights.add(layout.getHeight());
                    layout.addOnLayoutChangeListener(
                            (v, l, t, r, b, oldL, oldT, oldR, oldB) -> heights.add(v.getHeight()));
                    EditText search = activity.findViewById(R.id.search_header);
                    assertTrue(search.requestFocus());
                    activity.getSystemService(InputMethodManager.class).showSoftInput(search, 0);
                });
        await(
                activity -> {
                    View layout = activity.findViewById(R.id.layout);
                    var insets = ViewCompat.getRootWindowInsets(layout);
                    if (insets == null || !insets.isVisible(WindowInsetsCompat.Type.ime()))
                        return false;
                    int keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
                    int navigation =
                            insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
                    return layout.getHeight() == heights.get(0) - keyboard + navigation;
                });
        editor.onActivity(
                activity -> {
                    int open = activity.findViewById(R.id.layout).getHeight();
                    if (ValueAnimator.areAnimatorsEnabled()) {
                        assertTrue(
                                heights.toString(),
                                heights.stream().anyMatch(h -> h > open && h < heights.get(0)));
                    }
                    scrollToCanvasEdge(activity);
                    submit(activity, "a");
                });
        await(activity -> activity.findViewById(R.id.layout).getHeight() == heights.get(0));
        editor.onActivity(
                activity -> {
                    View canvas = activity.findViewById(R.id.editor);
                    int bottom = Math.max(0, activity.blockPane.getHeight() - canvas.getHeight());
                    assertEquals(bottom, canvas.getScrollY());
                });
    }

    @Test
    public void submittingOneCharacterKeepsResultsUntilACategoryIsSelected() throws Exception {
        editor.onActivity(
                activity -> {
                    EditText search = activity.findViewById(R.id.search_header);
                    assertTrue(search.requestFocus());
                    search.setText(activity.getString(R.string.block_true_head).substring(0, 1));
                    search.onEditorAction(EditorInfo.IME_ACTION_SEARCH);
                    assertFalse(search.hasFocus());
                });
        await(activity -> activity.paletteBlock.findViewWithTag("true") != null);
        editor.onActivity(
                activity -> {
                    EditText search = activity.findViewById(R.id.search_header);
                    assertEquals(1, search.length());
                    activity.paletteSelector.performClickPalette(0);
                    assertEquals(0, search.length());
                });
    }

    @Test
    public void recreatingTheEditorKeepsSearchAndTheCategoryBehindIt() throws Exception {
        editor.onActivity(
                a -> {
                    a.paletteSelector.performClickPalette(4);
                    submit(a, a.getString(R.string.block_true_head).substring(0, 1));
                });
        await(a -> a.paletteBlock.findViewWithTag("true") != null);
        editor.recreate();
        await(a -> paletteFullyOpen(a) && a.paletteBlock.findViewWithTag("true") != null);
        editor.onActivity(
                a -> {
                    EditText search = a.findViewById(R.id.search_header);
                    assertTrue(search.getGlobalVisibleRect(new Rect()));
                    assertEquals(
                            a.getString(R.string.block_true_head).substring(0, 1),
                            search.getText().toString());
                    search.getText().clear();
                    assertTrue(a.paletteBlock.findViewWithTag("mathPi") != null);
                });
    }

    private void await(Predicate<LogicEditorActivity> ready) throws Exception {
        boolean[] result = {false};
        waitUntil(
                () -> {
                    editor.onActivity(activity -> result[0] = ready.test(activity));
                    return result[0];
                });
    }
}
