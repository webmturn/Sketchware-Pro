package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager.widget.ViewPager;
import com.google.android.material.navigationrail.NavigationRailView;
import java.io.File;
import java.lang.reflect.Field;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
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
    public void deletingFilteredMoreBlockKeepsOtherRows() {
        clickFilteredAction(1);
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
            clickFilteredAction(2);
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
