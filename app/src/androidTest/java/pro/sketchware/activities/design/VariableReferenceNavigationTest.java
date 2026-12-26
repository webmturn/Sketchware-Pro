package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static pro.sketchware.activities.design.ProjectEditorPersistenceTest.waitUntil;

import android.app.Instrumentation.ActivityMonitor;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inspector.WindowInspector;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.LogicEditorActivity;
import pro.sketchware.activities.editor.logic.ExtraMenuBean;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.block.view.BlockView;
import pro.sketchware.core.block.view.FieldBlockView;
import pro.sketchware.core.project.BlockVariable;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectSettings;

@RunWith(AndroidJUnit4.class)
public class VariableReferenceNavigationTest {
    @Test
    public void renamingMapUpdatesTheOpenCanvasAndSurvivesSavingIt() throws Exception {
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            ProjectDataManager.reloadProjectFromData(fixture.id);
            var data = ProjectDataManager.getProjectDataManager(fixture.id);
            var page = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
            String file = page.getJavaName();
            String event = "onCreate_initializeLogic";
            data.addVariable(file, ExtraMenuBean.VARIABLE_TYPE_MAP, "cache");
            data.putBlocks(
                    file,
                    event,
                    stack("11", "mapPut", "put %m.varMap key %s value %s", "cache", "id", "cache"));
            var instrumentation = InstrumentationRegistry.getInstrumentation();
            Intent intent =
                    new Intent(instrumentation.getTargetContext(), LogicEditorActivity.class)
                            .putExtra("sc_id", fixture.id)
                            .putExtra("id", "onCreate")
                            .putExtra("event", "initializeLogic")
                            .putExtra("project_file", page);
            try (var editor = ActivityScenario.<LogicEditorActivity>launch(intent)) {
                waitForBlocks(editor);
                editor.onActivity(
                        activity -> {
                            var toast = activity.blockPane.findBlockByString("99");
                            activity.setFieldValue(
                                    (FieldBlockView) toast.childViews.get(0), "cache");
                            var variable = new BlockVariable("cache", false, null);
                            assertEquals(1, activity.findVariableReferences(variable).size());
                            var first = addDetachedMapBlock(activity, 21);
                            var second = addDetachedMapBlock(activity, 22);
                            activity.renameVariable(variable, "entries");
                            assertEquals(
                                    List.of("entries", "id", "cache"),
                                    activity.blockPane
                                            .findBlockByString("11")
                                            .getBean()
                                            .parameters);
                            assertEquals(List.of("cache"), toast.getBean().parameters);
                            assertEquals("entries", first.getBean().parameters.get(0));
                            assertEquals("entries", second.getBean().parameters.get(0));
                            activity.saveBlocks();
                            assertEquals(
                                    List.of("entries"),
                                    data.getVariableNamesByType(
                                            file, ExtraMenuBean.VARIABLE_TYPE_MAP));
                            assertEquals(
                                    List.of("entries", "id", "cache"),
                                    data.getBlocks(file, event).get(0).parameters);
                        });
            }
        }
    }

    private static BlockView addDetachedMapBlock(LogicEditorActivity editor, int id) {
        var block = new BlockView(editor, id, "clear %m.varMap", " ", "mapClear");
        editor.blockPane.addBlockNoLayout(block);
        ((FieldBlockView) block.childViews.get(0)).setArgValue("cache");
        return block;
    }

    @Test
    public void savingAfterReturningFromAnotherEventKeepsTheNewName() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            ProjectDataManager.reloadProjectFromData(fixture.id);
            var data = ProjectDataManager.getProjectDataManager(fixture.id);
            var page = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
            String file = page.getJavaName();
            data.addVariable(file, ExtraMenuBean.VARIABLE_TYPE_MAP, "cache");
            data.putBlocks(
                    file,
                    "onCreate_initializeLogic",
                    stack("11", "mapClear", "clear %m.varMap", "cache"));
            data.putBlocks(
                    file, "onResume_onResume", stack("21", "mapClear", "clear %m.varMap", "cache"));
            Intent intent =
                    new Intent(instrumentation.getTargetContext(), LogicEditorActivity.class)
                            .putExtra("sc_id", fixture.id)
                            .putExtra("id", "onCreate")
                            .putExtra("event", "initializeLogic")
                            .putExtra("project_file", page);

            try (var editor = ActivityScenario.<LogicEditorActivity>launch(intent)) {
                waitForBlocks(editor);
                var monitor =
                        instrumentation.addMonitor(
                                LogicEditorActivity.class.getName(), null, false);
                LogicEditorActivity destination = null;
                try {
                    var resume =
                            new EventBean(EventBean.EVENT_TYPE_ACTIVITY, 0, "onResume", "onResume");
                    editor.onActivity(activity -> activity.navigateToEvent(resume, "21"));
                    destination = nextEditor(monitor);
                    LogicEditorActivity opened = destination;
                    instrumentation.runOnMainSync(
                            () ->
                                    opened.renameVariable(
                                            new BlockVariable("cache", false, null), "entries"));
                } finally {
                    if (destination != null) instrumentation.runOnMainSync(destination::finish);
                    instrumentation.removeMonitor(monitor);
                    instrumentation.waitForIdleSync();
                }
                editor.onActivity(
                        activity -> {
                            assertEquals(
                                    List.of("entries"),
                                    activity.blockPane.findBlockById(11).getBean().parameters);
                            activity.saveBlocks();
                            assertEquals(
                                    List.of("entries"),
                                    data.getBlocks(file, "onCreate_initializeLogic")
                                            .get(0)
                                            .parameters);
                            assertEquals(
                                    List.of("entries"),
                                    data.getBlocks(file, "onResume_onResume").get(0).parameters);
                        });
            }
        }
    }

    @Test
    public void returningThroughTwoEventsKeepsTheLatestBlocksAndRefreshesReferences()
            throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            ProjectDataManager.reloadProjectFromData(fixture.id);
            var data = ProjectDataManager.getProjectDataManager(fixture.id);
            var page = ProjectDataManager.getFileManager(fixture.id).getFileByXmlName("main.xml");
            String file = page.getJavaName();
            var create =
                    new EventBean(EventBean.EVENT_TYPE_ACTIVITY, -1, "onCreate", "initializeLogic");
            var resume = new EventBean(EventBean.EVENT_TYPE_ACTIVITY, 0, "onResume", "onResume");
            data.addVariable(file, ExtraMenuBean.VARIABLE_TYPE_NUMBER, "counter");
            data.addEventBean(file, resume);
            data.putBlocks(
                    file,
                    create.getEventKey(),
                    stack("11", "addSourceDirectly", "add source %s.inputOnly", "counter++;"));
            data.putBlocks(
                    file,
                    resume.getEventKey(),
                    stack("21", "addSourceDirectly", "add source %s.inputOnly", "counter--;"));

            var intent =
                    LogicEditorActivity.eventIntent(
                            instrumentation.getTargetContext(), fixture.id, page, create);
            try (var editor = ActivityScenario.<LogicEditorActivity>launch(intent)) {
                waitForBlocks(editor);
                editor.onActivity(a -> addDetachedMapBlock(a, 110));
                openSearch(editor, false);
                clickRow("counter");
                var middle = openReference("counter--;");
                try {
                    instrumentation.runOnMainSync(() -> openSearch(middle, false));
                    clickRow("counter");
                    var latest = openReference("counter++;");
                    try {
                        editSource(latest, 11, "counter += 20;");
                    } finally {
                        instrumentation.runOnMainSync(latest::finish);
                    }
                    waitForText("counter += 20;");
                    clickView(R.id.reference_close);
                    waitUntil(middle::hasWindowFocus);
                    editSource(middle, 21, "int other = 7;");
                } finally {
                    instrumentation.runOnMainSync(middle::finish);
                }

                waitForText("counter += 20;");
                assertEquals(1, activeNodes(R.id.reference_result_row).size());
                clickView(R.id.reference_close);
                waitForBlocks(editor);
                editor.onActivity(
                        a -> {
                            assertNotNull(a.blockPane.findBlockById(110));
                            a.saveBlocks();
                            assertEquals(
                                    List.of("counter += 20;"),
                                    data.getBlocks(file, create.getEventKey()).get(0).parameters);
                        });
            }
        }
    }

    private static LogicEditorActivity openReference(String label) throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var monitor = instrumentation.addMonitor(LogicEditorActivity.class.getName(), null, false);
        try {
            clickRow(label);
            return nextEditor(monitor);
        } finally {
            instrumentation.removeMonitor(monitor);
        }
    }

    private static LogicEditorActivity nextEditor(ActivityMonitor monitor) throws Exception {
        var editor = (LogicEditorActivity) monitor.waitForActivityWithTimeout(8000);
        assertNotNull(editor);
        waitForBlocks(editor);
        waitUntil(editor::hasWindowFocus);
        return editor;
    }

    private static void editSource(LogicEditorActivity editor, int id, String source) {
        InstrumentationRegistry.getInstrumentation()
                .runOnMainSync(
                        () -> {
                            var block = editor.blockPane.findBlockById(id);
                            assertNotNull(editor.getEventKey() + " #" + id, block);
                            editor.setFieldValue((FieldBlockView) block.childViews.get(0), source);
                            editor.saveBlocks();
                        });
    }

    private static void waitForBlocks(ActivityScenario<LogicEditorActivity> editor)
            throws Exception {
        LogicEditorActivity[] original = {null};
        editor.onActivity(activity -> original[0] = activity);
        waitForBlocks(original[0]);
    }

    private static void waitForBlocks(LogicEditorActivity editor) throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        waitUntil(
                () -> {
                    boolean[] ready = {false};
                    instrumentation.runOnMainSync(
                            () ->
                                    ready[0] =
                                            editor.blockPane != null
                                                    && editor.blockPane.getVisibility()
                                                            == View.VISIBLE);
                    return ready[0];
                });
    }

    @Test
    public void viewPickerDistinguishesTheDrawerFromThePage() throws Exception {
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            new ProjectSettings(fixture.id)
                    .setValue(ProjectSettings.SETTING_ENABLE_VIEWBINDING, "true");
            ProjectDataManager.reloadProjectFromData(fixture.id);
            var data = ProjectDataManager.getProjectDataManager(fixture.id);
            var page = ProjectDataManager.getFileManager(fixture.id).getFileByXmlName("main.xml");
            page.options |= ProjectFileBean.OPTION_ACTIVITY_DRAWER;
            var label = data.getViewBean(page.getXmlName(), "status");
            data.addView(page.getDrawerXmlName(), label.clone());
            var click = new EventBean(EventBean.EVENT_TYPE_VIEW, label.type, label.id, "onClick");
            data.addEventBean(page.getJavaName(), click);
            data.putBlocks(
                    page.getJavaName(),
                    click.getEventKey(),
                    stack("11", "setText", "%m.textview setText %s", "status", "unchanged"));
            var instrumentation = InstrumentationRegistry.getInstrumentation();
            var intent =
                    LogicEditorActivity.eventIntent(
                            instrumentation.getTargetContext(), fixture.id, page, click);
            try (var editor = ActivityScenario.<LogicEditorActivity>launch(intent)) {
                waitForBlocks(editor);
                editor.onActivity(
                        activity -> {
                            var block = activity.blockPane.findBlockByString("11");
                            activity.showViewSelector((FieldBlockView) block.childViews.get(0));
                        });
                waitUntil(
                        () -> {
                            var root = instrumentation.getUiAutomation().getRootInActiveWindow();
                            if (root == null) return false;
                            for (var choice :
                                    root.findAccessibilityNodeInfosByText(
                                            "binding.drawer.status")) {
                                if (choice.isCheckable())
                                    return choice.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                            }
                            return false;
                        });
                clickView(android.R.id.button1);
                instrumentation.waitForIdleSync();
                editor.onActivity(LogicEditorActivity::saveBlocks);
                assertEquals(
                        List.of("binding.drawer.status", "unchanged"),
                        data.getBlocks(page.getJavaName(), click.getEventKey()).get(0).parameters);
            }
        }
    }

    @Test
    public void drawerClickReferenceSavesSeparatelyFromPageClick() throws Exception {
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            ProjectDataManager.reloadProjectFromData(fixture.id);
            var data = ProjectDataManager.getProjectDataManager(fixture.id);
            var page = ProjectDataManager.getFileManager(fixture.id).getFileByXmlName("main.xml");
            page.options |= ProjectFileBean.OPTION_ACTIVITY_DRAWER;
            var label = data.getViewBean(page.getXmlName(), "status");
            data.addView(page.getDrawerXmlName(), label.clone());
            String file = page.getJavaName();
            data.addVariable(file, ExtraMenuBean.VARIABLE_TYPE_NUMBER, "counter");
            var main = new EventBean(EventBean.EVENT_TYPE_VIEW, label.type, label.id, "onClick");
            var drawer =
                    new EventBean(
                            EventBean.EVENT_TYPE_DRAWER_VIEW, label.type, label.id, "onClick");
            data.addEventBean(file, main);
            data.addEventBean(file, drawer);
            data.putBlocks(
                    file,
                    main.getEventKey(),
                    stack("11", "addSourceDirectly", "add source %s.inputOnly", "counter++;"));
            data.putBlocks(
                    file,
                    drawer.getEventKey(),
                    stack("21", "addSourceDirectly", "add source %s.inputOnly", "counter--;"));
            var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            var intent = LogicEditorActivity.eventIntent(context, fixture.id, page, main);
            try (var editor = ActivityScenario.<LogicEditorActivity>launch(intent)) {
                waitForBlocks(editor);
                openSearch(editor, false);
                clickRow("counter");
                followReference(
                        "counter--;",
                        label.id,
                        "onClick",
                        "21",
                        activity -> {
                            assertEquals(drawer.getEventKey(), activity.getEventKey());
                            var toast = activity.blockPane.findBlockByString("99");
                            activity.setFieldValue(
                                    (FieldBlockView) toast.childViews.get(0), "drawer");
                            activity.saveBlocks();
                        });
                editor.onActivity(LogicEditorActivity::saveBlocks);
                assertEquals(
                        List.of("other"),
                        data.getBlocks(file, main.getEventKey()).get(1).parameters);
                assertEquals(
                        List.of("drawer"),
                        data.getBlocks(file, drawer.getEventKey()).get(1).parameters);
            }
            var drawerFile =
                    new ProjectFileBean(
                            ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, page.getDrawerName());
            var fromProperties =
                    LogicEditorActivity.eventIntent(context, fixture.id, drawerFile, drawer);
            try (var editor = ActivityScenario.<LogicEditorActivity>launch(fromProperties)) {
                waitForBlocks(editor);
                editor.recreate();
                waitForBlocks(editor);
                editor.onActivity(
                        activity -> {
                            assertEquals(file, activity.projectFile.getJavaName());
                            assertEquals(drawer.getEventKey(), activity.getEventKey());
                            assertEquals(
                                    List.of("drawer"),
                                    activity.blockPane
                                            .findBlockByString("99")
                                            .getBean()
                                            .parameters);
                        });
            }
        }
    }

    @Test
    public void returningFromAReferenceRefreshesTheOpenVariablePalette() throws Exception {
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            ProjectDataManager.reloadProjectFromData(fixture.id);
            var data = ProjectDataManager.getProjectDataManager(fixture.id);
            var page = ProjectDataManager.getFileManager(fixture.id).getFileByXmlName("main.xml");
            String file = page.getJavaName();
            data.addVariable(file, ExtraMenuBean.VARIABLE_TYPE_NUMBER, "counter");
            data.addVariable(file, ExtraMenuBean.VARIABLE_TYPE_NUMBER, "spare");
            data.putBlocks(
                    file,
                    "onCreate_initializeLogic",
                    stack("11", "addSourceDirectly", "add source %s.inputOnly", "counter++;"));
            var resume = new EventBean(EventBean.EVENT_TYPE_ACTIVITY, 0, "onResume", "onResume");
            var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            var intent = LogicEditorActivity.eventIntent(context, fixture.id, page, resume);
            try (var editor = ActivityScenario.<LogicEditorActivity>launch(intent)) {
                waitForBlocks(editor);
                openSearch(editor, false);
                editor.onActivity(a -> assertNotNull(a.paletteBlock.findViewWithTag("spare")));
                clickRow("counter");
                followReference(
                        "counter++;",
                        "onCreate",
                        "initializeLogic",
                        "11",
                        activity -> {
                            activity.removeVariable("spare");
                            activity.addVariable(ExtraMenuBean.VARIABLE_TYPE_NUMBER, "total");
                        });
                clickView(R.id.reference_close);
                waitUntil(() -> activeNodes(R.id.reference_title).isEmpty());
                editor.onActivity(
                        activity -> {
                            assertNull(activity.paletteBlock.findViewWithTag("spare"));
                            assertNotNull(activity.paletteBlock.findViewWithTag("total"));
                        });
            }
        }
    }

    @Test
    public void overflowOpensTheEmptyListPickerWithoutAFilterOrReferenceCount() throws Exception {
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            ProjectDataManager.reloadProjectFromData(fixture.id);
            var page = ProjectDataManager.getFileManager(fixture.id).getFileByXmlName("main.xml");
            var event =
                    new EventBean(EventBean.EVENT_TYPE_ACTIVITY, -1, "onCreate", "initializeLogic");
            var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            var intent = LogicEditorActivity.eventIntent(context, fixture.id, page, event);
            try (var editor = ActivityScenario.<LogicEditorActivity>launch(intent)) {
                waitForBlocks(editor);
                editor.onActivity(
                        activity -> {
                            activity.togglePaletteVisibility(true);
                            activity.paletteSelector.performClickPalette(1);
                            View actions = activity.findViewById(R.id.actions_container);
                            View menu = actions.findViewById(R.id.palette_overflow);
                            var params = actions.getLayoutParams();
                            params.width =
                                    menu.getLayoutParams().width
                                            + actions.getPaddingLeft()
                                            + actions.getPaddingRight();
                            actions.setLayoutParams(params);
                        });
                clickView(R.id.palette_overflow);
                clickRow(editorString(editor, R.string.logic_editor_panel_button_find_refs_list));
                waitForText(editorString(editor, R.string.logic_editor_message_no_lists));
                waitForView(R.id.reference_close);
                assertTrue(activeNodes(R.id.reference_search).isEmpty());
                assertTrue(activeNodes(R.id.reference_count).isEmpty());
            }
        }
    }

    @Test
    public void referencesOpenInitializationAndMoreBlocksIncludingDirectSource() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        try (var fixture = new ProjectEditorPersistenceTest.Fixture()) {
            fixture.seed(false, false);
            ProjectDataManager.reloadProjectFromData(fixture.id);
            var data = ProjectDataManager.getProjectDataManager(fixture.id);
            var page = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main");
            String file = page.getJavaName();
            String declaration = "ArrayList<String> rows = new ArrayList<>()";
            String timer = "static long deadline";
            data.addListVariable(file, 4, declaration);
            data.addVariable(file, ExtraMenuBean.VARIABLE_TYPE_CUSTOM_DECLARATION, timer);
            for (int i = 0; i < 40; i++) {
                data.addVariable(file, ExtraMenuBean.VARIABLE_TYPE_NUMBER, "unused_" + i);
            }
            data.addMoreBlock(file, "refresh_data", "refresh_data");
            data.addMoreBlock(file, "start_countdown", "start_countdown");
            data.putBlocks(
                    file,
                    "onCreate_initializeLogic",
                    stack("11", "clearList", "clear %m.list", "rows"));
            data.putBlocks(
                    file,
                    "refresh_data_moreBlock",
                    stack("21", "deleteList", "delete %d from %m.list", "1", "rows"));
            var countdown =
                    stack(
                            "31",
                            "addSourceDirectly",
                            "add source directly %s.inputOnly",
                            "test.f01.editor.MainActivity.deadline = 1000;");
            var branch = new BlockBean("30", "if %b", "c", "if");
            branch.parameters.add("true");
            branch.subStack1 = 31;
            branch.collapsed = true;
            countdown.add(0, branch);
            data.putBlocks(file, "start_countdown_moreBlock", countdown);

            var current =
                    stack("43", "addSourceDirectly", "add source %s.inputOnly", "deadline++;");
            var inner = new BlockBean("41", "if %b", "e", "ifElse");
            inner.parameters.add("true");
            inner.subStack1 = 42;
            inner.subStack2 = 43;
            inner.collapsed = true;
            inner.collapsed2 = true;
            var sibling = new BlockBean("42", "toast %s", " ", "doToast");
            sibling.parameters.add("unrelated branch");
            var outer = new BlockBean("40", "if %b", "c", "if");
            outer.parameters.add("true");
            outer.subStack1 = 41;
            outer.collapsed = true;
            current.addAll(0, List.of(outer, inner, sibling));
            data.putBlocks(file, "onResume_onResume", current);
            Intent intent =
                    new Intent(instrumentation.getTargetContext(), LogicEditorActivity.class)
                            .putExtra("sc_id", fixture.id)
                            .putExtra("id", "onResume")
                            .putExtra("event", "onResume")
                            .putExtra("project_file", page);
            try (var editor = ActivityScenario.<LogicEditorActivity>launch(intent)) {
                editor.onActivity(
                        activity ->
                                activity.getWindow()
                                        .addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
                waitForBlocks(editor);
                openSearch(editor, true);
                clickRow("rows");
                followReference(
                        editorString(editor, R.string.block_clear_list_head) + " rows",
                        "onCreate",
                        "initializeLogic",
                        "11");
                followReference(
                        editorString(editor, R.string.block_delete_list_head)
                                + " 1 "
                                + editorString(editor, R.string.block_delete_list_body_1)
                                + " rows",
                        "refresh_data",
                        "moreBlock",
                        "21");
                clickView(R.id.reference_back);
                waitForView(R.id.reference_search);
                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                waitUntil(() -> activeNodes(R.id.reference_title).isEmpty());

                openSearch(editor, false);
                waitForView(R.id.reference_search);
                waitUntil(() -> activeNodes(R.id.reference_query).isEmpty());
                performAction(
                        R.id.reference_list, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null);
                clickView(R.id.reference_search);
                setFilter("nothing_matches");
                waitForText(editorString(editor, R.string.search_canvas_no_results));
                clickView(R.id.reference_clear_query);
                waitForView(R.id.reference_row_title);
                waitUntil(() -> activeNodes(R.id.reference_clear_query).isEmpty());
                setFilter("unused_39");
                clickRow("unused_39");
                waitForText(editorString(editor, R.string.logic_editor_message_no_refs_found));
                if (Build.VERSION.SDK_INT >= 30) {
                    waitForKeyboardToHide();
                    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                } else {
                    clickView(R.id.reference_back);
                }
                waitForView(R.id.reference_query);
                waitForText("unused_39");
                setFilter("dead");
                clickRow("deadline");
                waitForText(
                        String.format(
                                editorString(editor, R.string.logic_editor_reference_current_event),
                                editorString(editor, R.string.event_onresume)));
                followReference(
                        "…ainActivity.deadline = 1000;", "start_countdown", "moreBlock", "31");
                editor.onActivity(
                        activity ->
                                assertEquals(
                                        View.GONE,
                                        activity.blockPane
                                                .findBlockByString("43")
                                                .getVisibility()));
                clickRow("deadline++;");
                waitUntil(() -> activeNodes(R.id.reference_title).isEmpty());
                editor.onActivity(
                        activity -> {
                            var pane = activity.blockPane;
                            assertEquals(
                                    View.VISIBLE, pane.findBlockByString("43").getVisibility());
                            assertTrue(pane.findBlockByString("41").collapsed);
                            assertEquals(View.GONE, pane.findBlockByString("42").getVisibility());
                        });
            }
        }
    }

    private static String editorString(ActivityScenario<LogicEditorActivity> editor, int resId) {
        String[] text = new String[1];
        editor.onActivity(activity -> text[0] = activity.getString(resId));
        return text[0];
    }

    private static void followReference(String label, String target, String event, String blockId)
            throws Exception {
        followReference(label, target, event, blockId, null);
    }

    private static void followReference(
            String label,
            String target,
            String event,
            String blockId,
            Consumer<LogicEditorActivity> edit)
            throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        LogicEditorActivity opened = openReference(label);
        try {
            assertEquals(target, opened.getIntent().getStringExtra("id"));
            assertEquals(event, opened.getIntent().getStringExtra("event"));
            assertEquals(blockId, opened.getIntent().getStringExtra("scroll_to_block_id"));
            waitUntil(
                    () -> {
                        boolean[] located = {false};
                        instrumentation.runOnMainSync(
                                () -> {
                                    var block = opened.blockPane.findBlockByString(blockId);
                                    var other = opened.blockPane.findBlockByString("99");
                                    located[0] =
                                            block != null
                                                    && other != null
                                                    && block.getVisibility() == View.VISIBLE
                                                    && block.getAlpha() == 1f
                                                    && other.getAlpha() == 0.25f;
                                });
                        return located[0];
                    });
            if (edit != null) instrumentation.runOnMainSync(() -> edit.accept(opened));
        } finally {
            instrumentation.runOnMainSync(opened::finish);
            instrumentation.waitForIdleSync();
        }
        waitUntil(
                () ->
                        activeNodes(R.id.reference_result_row).stream()
                                .anyMatch(
                                        row ->
                                                row.isSelected()
                                                        && !row.findAccessibilityNodeInfosByText(
                                                                        label)
                                                                .isEmpty()));
        var locale =
                instrumentation
                        .getTargetContext()
                        .getResources()
                        .getConfiguration()
                        .getLocales()
                        .get(0);
        String oneResult = NumberFormat.getIntegerInstance(locale).format(1);
        waitUntil(
                () ->
                        activeNodes(R.id.reference_group_count).stream()
                                .anyMatch(
                                        node ->
                                                node.isVisibleToUser()
                                                        && node.getText() != null
                                                        && oneResult.contentEquals(
                                                                node.getText())));
    }

    private static void openSearch(ActivityScenario<LogicEditorActivity> editor, boolean isList) {
        editor.onActivity(activity -> openSearch(activity, isList));
    }

    private static void openSearch(LogicEditorActivity activity, boolean isList) {
        activity.togglePaletteVisibility(true);
        activity.paletteSelector.performClickPalette(isList ? 1 : 0);
        View search =
                activity.findViewById(R.id.actions_container)
                        .findViewWithTag(isList ? "listFindRefs" : "variableFindRefs");
        assertNotNull(search);
        search.performClick();
    }

    private static void clickRow(String text) throws Exception {
        waitUntil(
                () -> {
                    var automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
                    var root = automation.getRootInActiveWindow();
                    if (root == null) return false;
                    for (var node : root.findAccessibilityNodeInfosByText(text)) {
                        if (node.getText() == null || !text.contentEquals(node.getText())) continue;
                        String id = node.getViewIdResourceName();
                        if (id == null
                                || (!id.endsWith(":id/title")
                                        && !id.endsWith(":id/reference_row_title")
                                        && !id.endsWith(":id/reference_row_detail"))) {
                            continue;
                        }
                        for (var target = node; target != null; target = target.getParent()) {
                            if (target.isClickable()
                                    && target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                                return true;
                        }
                    }
                    return false;
                });
    }

    private static void waitForText(String text) throws Exception {
        waitUntil(
                () -> {
                    var root =
                            InstrumentationRegistry.getInstrumentation()
                                    .getUiAutomation()
                                    .getRootInActiveWindow();
                    return root != null && !root.findAccessibilityNodeInfosByText(text).isEmpty();
                });
    }

    private static void clickView(int id) throws Exception {
        performAction(id, AccessibilityNodeInfo.ACTION_CLICK, null);
    }

    private static void setFilter(String text) throws Exception {
        var args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        performAction(R.id.reference_query, AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private static void performAction(int id, int action, Bundle args) throws Exception {
        waitUntil(
                () -> {
                    for (var node : activeNodes(id)) {
                        if (node.performAction(action, args)) return true;
                    }
                    return false;
                });
    }

    private static void waitForView(int id) throws Exception {
        waitUntil(() -> !activeNodes(id).isEmpty());
    }

    private static void waitForKeyboardToHide() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        waitUntil(
                () -> {
                    boolean[] hidden = {false};
                    instrumentation.runOnMainSync(
                            () -> {
                                for (View window : WindowInspector.getGlobalWindowViews()) {
                                    View title = window.findViewById(R.id.reference_title);
                                    if (title == null || !title.isShown()) continue;
                                    var insets = ViewCompat.getRootWindowInsets(title);
                                    hidden[0] =
                                            insets != null
                                                    && !insets.isVisible(
                                                            WindowInsetsCompat.Type.ime());
                                    break;
                                }
                            });
                    return hidden[0];
                });
    }

    private static List<AccessibilityNodeInfo> activeNodes(int id) {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        String name = instrumentation.getTargetContext().getResources().getResourceName(id);
        var root = instrumentation.getUiAutomation().getRootInActiveWindow();
        return root == null ? List.of() : root.findAccessibilityNodeInfosByViewId(name);
    }

    private static ArrayList<BlockBean> stack(
            String id, String opcode, String spec, String... parameters) {
        var block = new BlockBean(id, spec, " ", opcode);
        block.parameters.addAll(List.of(parameters));
        block.nextBlock = 99;
        var next = new BlockBean("99", "toast %s", " ", "doToast");
        next.parameters.add("other");
        return new ArrayList<>(List.of(block, next));
    }
}
