package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static pro.sketchware.activities.design.ProjectEditorPersistenceTest.waitUntil;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.EditText;
import android.widget.TextView;
import androidx.appcompat.widget.Toolbar;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.LogicEditorActivity;
import pro.sketchware.activities.editor.logic.LogicTopMenu;
import pro.sketchware.activities.editor.view.ViewLogicEditor;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.core.block.view.BaseBlockView;
import pro.sketchware.core.block.view.BlockView;
import pro.sketchware.core.block.view.DefinitionBlockView;
import pro.sketchware.core.project.BlockHistoryManager;
import pro.sketchware.core.project.ProjectDataManager;

@RunWith(AndroidJUnit4.class)
public class LogicDragCancellationTest {
    private ProjectEditorPersistenceTest.Fixture project;
    private ActivityScenario<LogicEditorActivity> editor;
    private BlockView statement;
    private BlockView condition;
    private DefinitionBlockView collection;

    @Before
    public void openEditor() throws Exception {
        project = new ProjectEditorPersistenceTest.Fixture();
        project.seed(false, false);
        ProjectDataManager.reloadProjectFromData(project.id);
        var page = ProjectDataManager.getFileManager(project.id).getFileByXmlName("main.xml");
        var event = new EventBean(EventBean.EVENT_TYPE_ACTIVITY, -1, "onCreate", "initializeLogic");
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        editor =
                ActivityScenario.launch(
                        LogicEditorActivity.eventIntent(context, project.id, page, event));
        boolean[] ready = {false};
        waitUntil(
                () -> {
                    editor.onActivity(a -> ready[0] = a.blockPane.isShown());
                    return ready[0];
                });
        editor.onActivity(
                a -> {
                    statement =
                            a.dropBlockOnPane(new BlockView(a, 10, "", "c", "if"), 100, 300, false);
                    condition =
                            a.dropBlockOnPane(
                                    new BlockView(a, 11, "", "b", "true"), 150, 300, false);
                    statement.replaceParameter(
                            (BaseBlockView) statement.childViews.get(0), condition);
                    a.blockPane.getRoot().setNextBlock(statement);
                    a.blockPane.getRoot().layoutChain();
                });
    }

    @After
    public void closeEditor() throws Exception {
        try {
            if (editor != null) editor.close();
        } finally {
            if (project != null) project.close();
        }
    }

    @Test
    public void cancellingOverDeleteRestoresStatementAndConditionWithoutUndo() throws Exception {
        for (BlockView source : new BlockView[] {statement, condition}) {
            drag(source);
            editor.onActivity(
                    a -> {
                        moveTo(a, R.id.layout_delete);
                        LogicTopMenu menu = a.findViewById(R.id.top_menu);
                        assertTrue(menu.isDeleteActive);
                        dispatch(a, MotionEvent.ACTION_CANCEL, 0, 0);
                        assertFalse(menu.isDeleteActive);
                        assertRestored(a);
                    });
        }
    }

    @Test
    public void secondFingerOnPaletteButtonCancelsDelete() throws Exception {
        drag(statement);
        editor.onActivity(
                a -> {
                    int[] delete = moveTo(a, R.id.layout_delete);
                    int[] fab = center(a.findViewById(R.id.fab_toggle_palette));
                    assertTrue(a.<LogicTopMenu>findViewById(R.id.top_menu).isDeleteActive);

                    secondFinger(a, MotionEvent.ACTION_POINTER_DOWN, delete, fab);
                    secondFinger(a, MotionEvent.ACTION_POINTER_UP, delete, fab);
                    dispatch(a, MotionEvent.ACTION_UP, fab[0], fab[1]);
                    assertRestored(a);
                });
    }

    @Test
    public void touchingABlockWhileHoldingThePaletteButtonDoesNotStartADrag() {
        editor.onActivity(
                a -> {
                    int[] fab = center(a.findViewById(R.id.fab_toggle_palette));
                    int[] point = new int[2];
                    statement.getLocationOnScreen(point);
                    point[0] += 12;
                    point[1] += 12;
                    dispatch(a, MotionEvent.ACTION_DOWN, fab[0], fab[1]);
                    secondFinger(a, MotionEvent.ACTION_POINTER_DOWN, fab, point);
                });
        SystemClock.sleep(ViewConfiguration.getLongPressTimeout());
        editor.onActivity(
                a -> {
                    assertTrue(statement.isShown());
                    int[] button = center(a.findViewById(R.id.fab_toggle_palette));
                    int[] delete = center(a.findViewById(R.id.layout_delete));
                    secondFinger(a, MotionEvent.ACTION_MOVE, button, delete);
                    assertFalse(a.<LogicTopMenu>findViewById(R.id.top_menu).isDeleteActive);
                    secondFinger(a, MotionEvent.ACTION_POINTER_UP, button, delete);
                    dispatch(a, MotionEvent.ACTION_UP, button[0], button[1]);
                    assertEquals(2, a.blockPane.getBlocks().size());
                    assertSame(statement, condition.parentBlock);
                    assertFalse(
                            BlockHistoryManager.getInstance(a.scId).canUndo(a.buildHistoryKey()));
                });
    }

    @Test
    public void releasingOutsideDeleteIgnoresTheLastHover() throws Exception {
        drag(statement);
        editor.onActivity(
                a -> {
                    int[] point = moveTo(a, R.id.layout_delete);
                    assertTrue(a.<LogicTopMenu>findViewById(R.id.top_menu).isDeleteActive);
                    int outside = point[1] + a.findViewById(R.id.layout_delete).getHeight() / 2 + 5;
                    dispatch(a, MotionEvent.ACTION_UP, point[0], outside);
                    assertRestored(a);
                });
    }

    @Test
    public void backCancelsDeleteBeforeClosingCanvasSearch() throws Exception {
        editor.onActivity(
                a -> {
                    select(a, R.id.menu_logic_search);
                    assertTrue(a.findViewById(R.id.canvas_search_bar).isShown());
                });
        drag(statement);
        editor.onActivity(
                a -> {
                    int[] point = moveTo(a, R.id.layout_delete);
                    a.getOnBackPressedDispatcher().onBackPressed();
                    dispatch(a, MotionEvent.ACTION_UP, point[0], point[1]);
                    assertRestored(a);
                    assertTrue(a.findViewById(R.id.canvas_search_bar).isShown());
                    a.getOnBackPressedDispatcher().onBackPressed();
                    assertFalse(a.findViewById(R.id.canvas_search_bar).isShown());
                });
    }

    @Test
    public void redoingCollectionInsertionPreservesTheOriginalBranch() throws Exception {
        editor.onActivity(
                a -> {
                    var blocks = new ArrayList<BlockBean>();
                    blocks.add(new BlockBean("99000010", "", " ", "addSourceDirectly"));
                    collection =
                            new DefinitionBlockView(
                                    a, " ", "", "addSourceDirectly", "Example", blocks);
                    touch(a, collection, MotionEvent.ACTION_DOWN, 1, 1);
                });
        awaitDrag();
        editor.onActivity(
                a -> {
                    // Align the preview with the original statement, accounting for the finger
                    // offset.
                    int[] target = new int[2];
                    int[] preview = new int[2];
                    statement.getLocationOnScreen(target);
                    a.findViewById(R.id.img_dummy).getLocationOnScreen(preview);
                    int x = 1 + target[0] - preview[0];
                    int y = 1 + target[1] - preview[1];
                    touch(a, collection, MotionEvent.ACTION_MOVE, x, y);
                    touch(a, collection, MotionEvent.ACTION_UP, x, y);
                    assertEquals(3, a.blockPane.getBlocks().size());
                    select(a, R.id.menu_logic_undo);
                    assertEquals(2, a.blockPane.getBlocks().size());
                    assertSame(statement, a.blockPane.findBlockById(10));
                    select(a, R.id.menu_logic_redo);
                    a.saveBlocks();
                    var saved =
                            ProjectDataManager.getProjectDataManager(project.id)
                                    .getBlocks(a.projectFile.getJavaName(), a.getEventKey());
                    assertEquals(3, saved.size());
                    assertEquals(10, saved.get(0).nextBlock);
                    assertEquals("@11", saved.get(1).parameters.get(0));
                });
    }

    @Test
    public void savingDuringDragIncludesTheDetachedBranch() throws Exception {
        drag(statement);
        editor.onActivity(
                a -> {
                    a.saveBlocks();
                    var saved =
                            ProjectDataManager.getProjectDataManager(project.id)
                                    .getBlocks(a.projectFile.getJavaName(), a.getEventKey());
                    assertEquals(2, saved.size());
                    assertEquals("10", saved.get(0).id);
                    assertEquals("@11", saved.get(0).parameters.get(0));
                    assertRestored(a);
                });
    }

    @Test
    public void backCancelsDragBeforeLeavingTheEditor() throws Exception {
        drag(condition);
        editor.onActivity(
                a -> {
                    a.getOnBackPressedDispatcher().onBackPressed();
                    assertFalse(a.isFinishing());
                    dispatch(a, MotionEvent.ACTION_UP, 1, 1);
                    assertRestored(a);
                });
    }

    @Test
    public void undoingAnInsertionOrWrapperLeavesTheLooseStackFree() {
        editor.onActivity(
                a -> {
                    var loose =
                            a.dropBlockOnPane(
                                    new BlockView(a, 12, "", " ", "doToast"), 90, 650, false);
                    var history = BlockHistoryManager.getInstance(a.scId);
                    for (String opcode : new String[] {"addSourceDirectly", "if"}) {
                        boolean wrap = opcode.equals("if");
                        var added =
                                a.dropBlockOnPane(
                                        new BlockView(a, 13, "", wrap ? "c" : " ", opcode),
                                        90,
                                        550,
                                        false);
                        if (wrap) loose.positionInSubstack1(added);
                        else loose.positionAbove(added);
                        assertSame(added, loose.parentBlock);
                        history.recordAdd(
                                a.buildHistoryKey(), added.getBean(), 90, 550, null, null);
                        select(a, R.id.menu_logic_undo);
                        assertSame(loose, a.blockPane.findBlockById(12));
                        assertNull(loose.parentBlock);
                        assertNull(a.blockPane.findBlockById(13));
                    }
                });
    }

    @Test
    public void searchingInsideAFoldRevealsTheResultAndTracksDeletionAndUndo() throws Exception {
        editor.onActivity(
                a -> {
                    var child =
                            a.dropBlockOnPane(
                                    new BlockView(a, 12, "", " ", "doToast"), 100, 560, false);
                    statement.setSubstack1Block(child);
                    statement.setCollapsed(true);
                    a.blockPane.getRoot().layoutChain();
                    assertFalse(child.isShown());
                    select(a, R.id.menu_logic_search);
                    a.<EditText>findViewById(R.id.canvas_search_input).setText("doToast");
                });
        boolean[] visible = {false};
        waitUntil(
                () -> {
                    editor.onActivity(a -> visible[0] = a.blockPane.findBlockById(12).isShown());
                    return visible[0];
                });
        drag(statement);
        editor.onActivity(
                a -> {
                    TextView count = a.findViewById(R.id.canvas_search_count);
                    String one = a.getString(R.string.search_canvas_count, 1, 1);
                    assertEquals(one, count.getText().toString());
                    int[] point = moveTo(a, R.id.layout_delete);
                    dispatch(a, MotionEvent.ACTION_UP, point[0], point[1]);
                    assertEquals(
                            a.getString(R.string.search_canvas_no_results),
                            count.getText().toString());
                    select(a, R.id.menu_logic_undo);
                    assertEquals(one, count.getText().toString());
                });
    }

    @Test
    public void undoDeleteRestoresTheConditionAndItsConnection() throws Exception {
        drag(statement);
        editor.onActivity(
                a -> {
                    int[] point = moveTo(a, R.id.layout_delete);
                    dispatch(a, MotionEvent.ACTION_UP, point[0], point[1]);
                    assertTrue(a.blockPane.getBlocks().isEmpty());

                    select(a, R.id.menu_logic_undo);
                    assertEquals(10, a.blockPane.getRoot().nextBlock);
                    assertEquals("@11", a.blockPane.findBlockById(10).getBean().parameters.get(0));
                    assertEquals(2, a.blockPane.getBlocks().size());
                });
    }

    @Test
    public void duplicateUsesItsOwnConditionAndLeavesTheOriginalAttached() throws Exception {
        drag(statement);
        editor.onActivity(
                a -> {
                    int[] point = moveTo(a, R.id.layout_copy);
                    dispatch(a, MotionEvent.ACTION_UP, point[0], point[1]);
                    assertEquals(10, a.blockPane.getRoot().nextBlock);
                    assertSame(condition, statement.childViews.get(0));
                    var copy = a.blockPane.findBlockById(12);
                    assertEquals("@13", copy.getBean().parameters.get(0));
                    assertSame(a.blockPane.findBlockById(13), copy.childViews.get(0));
                });
    }

    private static void select(LogicEditorActivity a, int menuItem) {
        Toolbar toolbar = a.findViewById(R.id.toolbar);
        a.onOptionsItemSelected(toolbar.getMenu().findItem(menuItem));
    }

    private static int[] center(View target) {
        int[] xy = new int[2];
        target.getLocationOnScreen(xy);
        xy[0] += target.getWidth() / 2;
        xy[1] += target.getHeight() / 2;
        return xy;
    }

    private static int[] moveTo(LogicEditorActivity a, int targetId) {
        int[] point = center(a.findViewById(targetId));
        dispatch(a, MotionEvent.ACTION_MOVE, point[0], point[1]);
        return point;
    }

    private static void secondFinger(LogicEditorActivity a, int action, int[] first, int[] second) {
        if (action != MotionEvent.ACTION_MOVE)
            action |= 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        var fingers = new MotionEvent.PointerProperties[2];
        var points = new MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            fingers[i] = new MotionEvent.PointerProperties();
            fingers[i].id = i;
            fingers[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            int[] point = i == 0 ? first : second;
            points[i] = new MotionEvent.PointerCoords();
            points[i].x = point[0];
            points[i].y = point[1];
        }
        long now = SystemClock.uptimeMillis();
        MotionEvent event =
                MotionEvent.obtain(
                        now,
                        now,
                        action,
                        2,
                        fingers,
                        points,
                        0,
                        0,
                        1,
                        1,
                        0,
                        0,
                        InputDevice.SOURCE_TOUCHSCREEN,
                        0);
        try {
            a.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    private static void dispatch(LogicEditorActivity a, int action, int x, int y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        try {
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            a.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    private void drag(BlockView source) throws Exception {
        boolean[] ready = {false};
        waitUntil(
                () -> {
                    editor.onActivity(a -> ready[0] = source.isShown() && source.getWidth() > 0);
                    return ready[0];
                });
        editor.onActivity(
                a -> {
                    int[] pos = new int[2];
                    source.getLocationOnScreen(pos);
                    int inset = Math.round(4 * a.getResources().getDisplayMetrics().density);
                    dispatch(a, MotionEvent.ACTION_DOWN, pos[0] + inset, pos[1] + inset);
                });
        awaitDrag();
        editor.onActivity(
                a -> {
                    assertEquals(View.GONE, source.getVisibility());
                    assertNull(source.parentBlock);
                });
    }

    private void awaitDrag() throws Exception {
        boolean[] ready = {false};
        waitUntil(
                () -> {
                    editor.onActivity(
                            a -> {
                                ViewLogicEditor canvas = a.findViewById(R.id.editor);
                                View topMenu = a.findViewById(R.id.top_menu);
                                ready[0] =
                                        !canvas.getScrollEnabled()
                                                && topMenu.getTranslationY() == 0;
                            });
                    return ready[0];
                });
    }

    private void assertRestored(LogicEditorActivity a) {
        assertTrue(a.<ViewLogicEditor>findViewById(R.id.editor).getScrollEnabled());
        assertEquals(View.GONE, a.findViewById(R.id.layout_dummy).getVisibility());
        assertTrue(a.blockPane.blockSnapPoints.isEmpty());
        assertEquals(View.VISIBLE, statement.getVisibility());
        assertEquals(View.VISIBLE, condition.getVisibility());
        assertEquals(10, a.blockPane.getRoot().nextBlock);
        assertSame(a.blockPane.getRoot(), statement.parentBlock);
        assertSame(condition, statement.childViews.get(0));
        assertSame(statement, condition.parentBlock);
        assertFalse(BlockHistoryManager.getInstance(a.scId).canUndo(a.buildHistoryKey()));
    }

    private static void touch(
            LogicEditorActivity editor, BlockView block, int action, int x, int y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        try {
            editor.onTouch(block, event);
        } finally {
            event.recycle();
        }
    }
}
