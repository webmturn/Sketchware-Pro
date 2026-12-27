package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager.widget.ViewPager;
import com.google.android.material.navigationrail.NavigationRailView;
import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.design.fragments.EventListFragment;
import pro.sketchware.activities.editor.event.AddEventActivity;
import pro.sketchware.activities.editor.event.CollapsibleEventLayout;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.project.MoreBlockCollectionManager;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.util.UIHelper;
import pro.sketchware.widgets.CollapsibleButton;

@RunWith(AndroidJUnit4.class)
public class EventListInteractionTest {
    private ProjectEditorPersistenceTest.Fixture project;
    private ActivityScenario<DesignActivity> editor;
    private final long previousClickTime = UIHelper.lastClickTime;

    @Before
    public void openMoreBlocks() throws Exception {
        project = new ProjectEditorPersistenceTest.Fixture();
        project.seed(false, false);
        editor = project.launch();
        ProjectEditorPersistenceTest.waitForEditor(editor);
        editor.onActivity(
                activity -> {
                    var data = ProjectDataManager.getProjectDataManager(project.id);
                    data.addMoreBlock(ProjectFileBean.DEFAULT_JAVA_NAME, "first", "first");
                    data.addMoreBlock(
                            ProjectFileBean.DEFAULT_JAVA_NAME, "second", "second %s.value");
                    ((ViewPager) activity.findViewById(R.id.viewpager)).setCurrentItem(1, false);
                    ((NavigationRailView) activity.findViewById(R.id.palette))
                            .setSelectedItemId(R.id.moreblock);
                });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @After
    public void closeEditor() throws Exception {
        try {
            if (editor != null) editor.close();
        } finally {
            UIHelper.lastClickTime = previousClickTime;
            if (project != null) project.close();
        }
    }

    private void clickFilteredAction(int action) {
        editor.onActivity(
                activity ->
                        ((EditText) activity.findViewById(R.id.search_events)).setText("second"));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        editor.onActivity(
                activity -> {
                    RecyclerView list = activity.findViewById(R.id.event_list);
                    assertEquals(1, list.getAdapter().getItemCount());
                    View row = list.findViewHolderForAdapterPosition(0).itemView;
                    ViewGroup actions = row.findViewById(R.id.project_buttons);
                    for (int i = 0; i < actions.getChildCount(); i++) {
                        CollapsibleButton button = (CollapsibleButton) actions.getChildAt(i);
                        if (button.getButtonId() == action) {
                            UIHelper.lastClickTime = 0;
                            assertTrue(button.performClick());
                            return;
                        }
                    }
                    throw new AssertionError("Missing MoreBlock action " + action);
                });
    }

    @Test
    public void restoredFilterStaysVisibleAndCanBeCleared() throws Exception {
        editor.onActivity(
                activity -> {
                    ((NavigationRailView) activity.findViewById(R.id.palette))
                            .setSelectedItemId(R.id.activity);
                    var fragment = eventList(activity);
                    fragment.toggleSearchBar();
                    ((EditText) activity.findViewById(R.id.search_events))
                            .setText("No_Matching_Event");
                });
        editor.recreate();
        editor.onActivity(
                activity ->
                        ((ViewPager) activity.findViewById(R.id.viewpager))
                                .setCurrentItem(1, false));
        ProjectEditorPersistenceTest.waitUntil(
                () -> {
                    boolean[] ready = {false};
                    editor.onActivity(
                            activity ->
                                    ready[0] =
                                            ProjectFileBean.DEFAULT_JAVA_NAME.contentEquals(
                                                    ((TextView)
                                                                    activity.findViewById(
                                                                            R.id.file_name))
                                                            .getText()));
                    return ready[0];
                });
        editor.onActivity(
                activity -> {
                    ((NavigationRailView) activity.findViewById(R.id.palette))
                            .setSelectedItemId(R.id.activity);
                    EditText input = activity.findViewById(R.id.search_events);
                    RecyclerView events = activity.findViewById(R.id.event_list);
                    assertEquals("No_Matching_Event", input.getText().toString());
                    assertEquals(0, events.getAdapter().getItemCount());
                    assertEquals(
                            View.VISIBLE,
                            activity.findViewById(R.id.search_container).getVisibility());
                    eventList(activity).toggleSearchBar();
                    assertEquals(0, input.length());
                    assertEquals(1, events.getAdapter().getItemCount());
                });
    }

    private static EventListFragment eventList(DesignActivity activity) {
        for (var fragment : activity.getSupportFragmentManager().getFragments()) {
            if (fragment instanceof EventListFragment events) return events;
        }
        throw new AssertionError("Missing event tab");
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    public void defaultSortRestoresActivityOrderAfterSearching() {
        editor.onActivity(
                activity -> {
                    var data = ProjectDataManager.getProjectDataManager(project.id);
                    for (String name : new String[] {"onStop", "onPause"}) {
                        data.addEvent(
                                ProjectFileBean.DEFAULT_JAVA_NAME,
                                EventBean.EVENT_TYPE_ACTIVITY,
                                0,
                                name,
                                name);
                    }
                    eventList(activity).refreshEvents();
                    ((NavigationRailView) activity.findViewById(R.id.palette))
                            .setSelectedItemId(R.id.activity);
                });
        selectSort(R.string.logic_sort_alphabetical);
        assertSecondEvent("onPause");
        editor.onActivity(
                activity -> ((EditText) activity.findViewById(R.id.search_events)).setText("ON"));
        selectSort(R.string.logic_sort_default);
        editor.onActivity(
                activity -> ((EditText) activity.findViewById(R.id.search_events)).setText(""));
        assertSecondEvent("onStop");
    }

    private void assertSecondEvent(String expected) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        editor.onActivity(
                activity -> {
                    RecyclerView list = activity.findViewById(R.id.event_list);
                    var row = list.findViewHolderForAdapterPosition(1);
                    assertNotNull(row);
                    TextView name = row.itemView.findViewById(R.id.tv_target_id);
                    assertEquals(expected, name.getText().toString());
                });
    }

    @SdkSuppress(minSdkVersion = 29)
    private void selectSort(int label) {
        editor.onActivity(activity -> activity.findViewById(R.id.sort_menu).performClick());
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        editor.onActivity(
                activity -> {
                    for (View window : WindowInspector.getGlobalWindowViews()) {
                        var labels = new ArrayList<View>();
                        window.findViewsWithText(
                                labels, activity.getText(label), View.FIND_VIEWS_WITH_TEXT);
                        for (View view : labels) {
                            while (view.getParent() instanceof View parent) {
                                if (parent instanceof ListView menu) {
                                    int position = menu.getPositionForView(view);
                                    menu.performItemClick(
                                            view, position, menu.getItemIdAtPosition(position));
                                    return;
                                }
                                view = parent;
                            }
                        }
                    }
                    throw new AssertionError("Missing sort option " + activity.getText(label));
                });
    }

    @Test
    public void pendingViewEventSurvivesRecreationWithoutBeingAddedTwice() {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var page =
                ProjectDataManager.getFileManager(project.id)
                        .getActivityByJavaName(ProjectFileBean.DEFAULT_JAVA_NAME);
        // Existing editor intents identify the View tab by its position.
        var intent =
                new Intent(context, AddEventActivity.class)
                        .putExtra("sc_id", project.id)
                        .putExtra("project_file", page)
                        .putExtra("category_index", 1);
        try (var picker = ActivityScenario.<AddEventActivity>launch(intent)) {
            picker.onActivity(
                    activity -> {
                        TextView title = activity.findViewById(R.id.tv_category);
                        assertEquals(
                                activity.getString(R.string.common_word_view),
                                title.getText().toString());
                        RecyclerView list = activity.findViewById(R.id.event_list);
                        View row = list.findViewHolderForAdapterPosition(0).itemView;
                        assertTrue(row.findViewById(R.id.checkbox).performClick());
                        RecyclerView preview = activity.findViewById(R.id.events_preview);
                        assertEquals(1, preview.getAdapter().getItemCount());
                    });
            picker.recreate();
            picker.onActivity(
                    activity -> {
                        RecyclerView preview = activity.findViewById(R.id.events_preview);
                        assertEquals(1, preview.getAdapter().getItemCount());
                        RecyclerView list = activity.findViewById(R.id.event_list);
                        View row = list.findViewHolderForAdapterPosition(0).itemView;
                        CheckBox checkbox = row.findViewById(R.id.checkbox);
                        assertTrue(checkbox.isChecked());
                        UIHelper.lastClickTime = 0;
                        assertTrue(row.performClick());
                        assertEquals(0, preview.getAdapter().getItemCount());
                    });
        }
    }

    @Test
    public void deletingFilteredMoreBlockKeepsOtherRows() {
        clickFilteredAction(CollapsibleEventLayout.DELETE);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        editor.onActivity(
                activity -> {
                    RecyclerView list = activity.findViewById(R.id.event_list);
                    View row = list.findViewHolderForAdapterPosition(0).itemView;
                    UIHelper.lastClickTime = 0;
                    assertTrue(row.findViewById(R.id.confirm_yes).performClick());
                    assertEquals(0, list.getAdapter().getItemCount());
                    ((EditText) activity.findViewById(R.id.search_events)).setText("");
                    assertEquals(1, list.getAdapter().getItemCount());
                    var blocks =
                            ProjectDataManager.getProjectDataManager(project.id)
                                    .getMoreBlocks(ProjectFileBean.DEFAULT_JAVA_NAME);
                    assertEquals(1, blocks.size());
                    assertEquals("first", blocks.get(0).first);
                });
    }

    @Test
    public void previousRowIgnoresClicksAfterSearchEmptiesList() {
        editor.onActivity(
                activity -> {
                    RecyclerView list = activity.findViewById(R.id.event_list);
                    assertEquals(2, list.getAdapter().getItemCount());
                    var holder = list.findViewHolderForAdapterPosition(0);
                    assertNotNull(holder);
                    ((EditText) activity.findViewById(R.id.search_events)).setText("absent");
                    assertEquals(0, list.getAdapter().getItemCount());
                    assertEquals(RecyclerView.NO_POSITION, holder.getBindingAdapterPosition());
                    holder.itemView.findViewById(R.id.img_menu).performClick();
                    UIHelper.lastClickTime = 0;
                    holder.itemView.findViewById(R.id.confirm_yes).performClick();
                    holder.itemView.performClick();
                    assertEquals(
                            2,
                            ProjectDataManager.getProjectDataManager(project.id)
                                    .getMoreBlocks(ProjectFileBean.DEFAULT_JAVA_NAME)
                                    .size());
                });
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    public void addToCollectionUsesTheFilteredMoreBlock() throws Exception {
        Field instance = MoreBlockCollectionManager.class.getDeclaredField("instance");
        instance.setAccessible(true);
        Object previous = instance.get(null);
        MoreBlockCollectionManager favorites =
                new MoreBlockCollectionManager() {
                    @Override
                    public void initializePaths() {
                        collectionFilePath = new File(project.data, "favorites").getAbsolutePath();
                    }
                };
        instance.set(null, favorites);
        try {
            clickFilteredAction(CollapsibleEventLayout.ADD_TO_COLLECTION);
            editor.onActivity(
                    activity -> {
                        for (View window : WindowInspector.getGlobalWindowViews()) {
                            EditText name = window.findViewById(R.id.ed_input);
                            if (name != null
                                    && window.findViewById(R.id.tv_favorites_guide) != null) {
                                name.setText("saved");
                                assertTrue(
                                        window.findViewById(android.R.id.button1).performClick());
                                return;
                            }
                        }
                        throw new AssertionError("Missing collection dialog");
                    });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            assertEquals("second %s.value", favorites.getMoreBlockByName("saved").spec);
        } finally {
            instance.set(null, previous);
        }
    }
}
