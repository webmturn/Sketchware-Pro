package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager.widget.ViewPager;
import com.google.android.material.navigationrail.NavigationRailView;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.design.fragments.EventListFragment;
import pro.sketchware.activities.editor.event.AddEventActivity;
import pro.sketchware.beans.ComponentBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.util.UIHelper;

@RunWith(AndroidJUnit4.class)
public class LayoutEventOwnerTest {
    @Test
    public void drawerUsesItsOwnActivityForEventsAndComponents() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            try (var editor = project.launch()) {
                ProjectEditorPersistenceTest.waitForEditor(editor);
                editor.onActivity(activity -> checkTabs(activity, project.id));
            }
        }
    }

    private static void checkTabs(DesignActivity activity, String id) {
        var files = ProjectDataManager.getFileManager(id);
        var data = ProjectDataManager.getProjectDataManager(id);
        var page = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "detail");
        page.options |= ProjectFileBean.OPTION_ACTIVITY_DRAWER;
        var drawer =
                new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, page.getDrawerName());
        var row = new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, "row");
        files.addProjectFile(page);
        files.addProjectFile(drawer);
        files.addProjectFile(row);
        var label = data.getViewBean("main.xml", "status");
        data.addView(drawer.getXmlName(), label.clone());
        data.addView(row.getXmlName(), label.clone());
        data.addEvent(
                page.getJavaName(),
                EventBean.EVENT_TYPE_DRAWER_VIEW,
                label.type,
                label.id,
                "onClick");
        data.addComponent(page.getJavaName(), ComponentBean.COMPONENT_TYPE_INTENT, "detailIntent");

        activity.selectProjectFile(drawer);
        ViewPager pager = activity.findViewById(R.id.viewpager);
        TextView title = activity.findViewById(R.id.file_name);
        View events = activity.findViewById(R.id.layout_property_group).findViewWithTag(2);
        assertEquals(View.VISIBLE, events.getVisibility());
        assertTrue(events.performClick());

        pager.setCurrentItem(1, false);
        assertEquals(page.getJavaName(), title.getText().toString());
        ((NavigationRailView) activity.findViewById(R.id.palette)).setSelectedItemId(R.id.drawer);
        RecyclerView list = activity.findViewById(R.id.event_list);
        assertEquals(1, list.getAdapter().getItemCount());
        assertEquals(page.getJavaName(), addEventTarget(activity).getJavaName());

        pager.setCurrentItem(2, false);
        RecyclerView components = activity.findViewById(R.id.component_list);
        assertEquals(1, components.getAdapter().getItemCount());
        pager.setCurrentItem(0, false);
        assertEquals(drawer.getXmlName(), title.getText().toString());

        activity.selectProjectFile(row);
        assertEquals(View.GONE, events.getVisibility());
        assertEquals(View.GONE, activity.findViewById(R.id.view_event).getVisibility());
        pager.setCurrentItem(1, false);
        assertEquals(page.getJavaName(), title.getText().toString());
        assertEquals(1, list.getAdapter().getItemCount());
    }

    private static ProjectFileBean addEventTarget(DesignActivity activity) {
        var monitor =
                new Instrumentation.ActivityMonitor() {
                    ProjectFileBean target;

                    @Override
                    public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                        assertEquals(
                                AddEventActivity.class.getName(),
                                intent.getComponent().getClassName());
                        target = intent.getParcelableExtra("project_file");
                        return new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null);
                    }
                };
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        long lastClick = UIHelper.lastClickTime;
        instrumentation.addMonitor(monitor);
        try {
            UIHelper.lastClickTime = 0;
            for (var fragment : activity.getSupportFragmentManager().getFragments()) {
                if (fragment instanceof EventListFragment events) {
                    assertTrue(events.requireView().findViewById(R.id.fab).performClick());
                    return monitor.target;
                }
            }
            throw new AssertionError("Missing event tab");
        } finally {
            instrumentation.removeMonitor(monitor);
            UIHelper.lastClickTime = lastClick;
        }
    }
}
