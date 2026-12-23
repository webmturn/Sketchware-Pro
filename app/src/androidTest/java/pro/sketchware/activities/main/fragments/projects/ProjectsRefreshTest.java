package pro.sketchware.activities.main.fragments.projects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.inspector.WindowInspector;
import androidx.appcompat.widget.SearchView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.manage.library.ProjectComparator;
import pro.sketchware.activities.main.activities.MainActivity;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.SketchwarePaths;

@RunWith(AndroidJUnit4.class)
public class ProjectsRefreshTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final SharedPreferences prefs =
            context.getSharedPreferences("project", Context.MODE_PRIVATE);

    @Test(timeout = 20000)
    public void createAndRenameRespectSortOrderAndPin() throws Exception {
        String prefix = "Order " + UUID.randomUUID();
        var restore = prefs.edit().remove("sortBy");
        restore.putString("pinnedProject", prefs.getString("pinnedProject", null));
        if (prefs.contains("sortBy")) restore.putInt("sortBy", prefs.getInt("sortBy", 0));
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            awaitProjects(scenario);
            int byName = ProjectComparator.SORT_BY_NAME | ProjectComparator.SORT_ORDER_ASCENDING;
            prefs.edit().putString("pinnedProject", "10").putInt("sortBy", byName).apply();
            scenario.onActivity(
                    activity -> {
                        ProjectsFragment fragment = projects(activity);
                        search(fragment, prefix);
                        fragment.onProjectSaved(project("10", prefix + " Pinned"), true);
                        fragment.onProjectSaved(project("11", prefix + " B"), true);
                        fragment.onProjectSaved(project("12", prefix + " A"), true);
                        assertRows(fragment, "10", "12", "11");

                        fragment.onProjectSaved(project("12", prefix + " Z"), false);
                        assertRows(fragment, "10", "11", "12");
                    });
        } finally {
            restore.apply();
        }
    }

    @Test(timeout = 20000)
    @SdkSuppress(minSdkVersion = 29)
    public void deleteRemovesRowAndPinBeforeRescan() throws Exception {
        String name = "Delete " + UUID.randomUUID();
        String id = ProjectListManager.getNextProjectId();
        var folder = Paths.get(SketchwarePaths.getProjectListPath(id));
        assertFalse(Files.exists(folder));
        assertFalse(Files.exists(Paths.get(SketchwarePaths.getBackupPath(id))));
        for (String prefix : List.of("D01_", "D02_", "D03_", "D04_")) {
            var stored = context.getSharedPreferences(prefix + id, Context.MODE_PRIVATE);
            assertTrue(prefix + id, stored.getAll().isEmpty());
        }
        String originalPin = prefs.getString("pinnedProject", null);
        var release = new CountDownLatch(1);
        var removed = new CountDownLatch(1);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            prefs.edit().putString("pinnedProject", id).apply();
            ProjectListManager.saveProject(id, project(id, name));
            scenario.onActivity(
                    activity -> {
                        var fragment = projects(activity);
                        search(fragment, name);
                        fragment.refreshProjectsList();
                    });
            awaitProjects(scenario);
            scenario.onActivity(
                    activity -> {
                        var fragment = projects(activity);
                        assertRows(fragment, id);
                        // Delay the disk scan to observe the row immediately after deletion.
                        executor(fragment).submit(() -> release.await(10, TimeUnit.SECONDS));
                        RecyclerView list = fragment.requireView().findViewById(R.id.myprojects);
                        var adapter = list.getAdapter();
                        adapter.registerAdapterDataObserver(
                                new RecyclerView.AdapterDataObserver() {
                                    @Override
                                    public void onChanged() {
                                        if (adapter.getItemCount() == 0) removed.countDown();
                                    }
                                });
                        list.findViewHolderForAdapterPosition(0).itemView.performLongClick();
                        dialogButton(R.id.project_delete).performClick();
                        dialogButton(android.R.id.button1).performClick();
                    });
            assertTrue(removed.await(5, TimeUnit.SECONDS));
            assertEquals(id, ProjectListManager.getNextProjectId());
            assertEquals("-1", prefs.getString("pinnedProject", "-1"));
            release.countDown();
            awaitProjects(scenario);
        } finally {
            release.countDown();
            prefs.edit().putString("pinnedProject", originalPin).apply();
            Files.deleteIfExists(folder.resolve("project"));
            Files.deleteIfExists(folder);
        }
    }

    private static View dialogButton(int id) {
        var windows = WindowInspector.getGlobalWindowViews();
        for (int i = windows.size() - 1; i >= 0; i--) {
            View button = windows.get(i).findViewById(id);
            if (button != null) return button;
        }
        throw new AssertionError("Missing action " + id);
    }

    private static void assertRows(ProjectsFragment fragment, String... ids) {
        RecyclerView list = fragment.requireView().findViewById(R.id.myprojects);
        var adapter = (ProjectsAdapter) list.getAdapter();
        assertEquals(ids.length, adapter.getItemCount());
        for (int i = 0; i < ids.length; i++) {
            var holder = adapter.onCreateViewHolder(list, 0);
            adapter.onBindViewHolder(holder, i);
            assertEquals(ids[i], holder.binding.tvPublished.getText().toString());
        }
    }

    private static ExecutorService executor(ProjectsFragment fragment) {
        return field(fragment, "executorService", ExecutorService.class);
    }

    private static void awaitProjects(ActivityScenario<MainActivity> scenario) throws Exception {
        var idle = new CountDownLatch(1);
        scenario.onActivity(activity -> executor(projects(activity)).execute(idle::countDown));
        assertTrue(idle.await(10, TimeUnit.SECONDS));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private static void search(ProjectsFragment fragment, String text) {
        field(fragment, "projectsSearchView", SearchView.class).setQuery(text, false);
    }

    private static HashMap<String, Object> project(String id, String name) {
        var metadata = new HashMap<String, Object>();
        metadata.put("sc_id", id);
        metadata.put("my_ws_name", name);
        metadata.put("my_app_name", name);
        metadata.put("sc_ver_code", "1");
        metadata.put("sc_ver_name", "1.0");
        metadata.put("sketchware_ver", 61);
        return metadata;
    }

    @Test(timeout = 20000)
    public void refreshKeepsTheActiveSearch() throws Exception {
        String name = "Refresh test " + UUID.randomUUID();
        String id = ProjectListManager.getNextProjectId();
        var projectDirectory = Paths.get(SketchwarePaths.getProjectListPath(id));
        assertFalse(Files.exists(projectDirectory));

        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        ProjectsFragment fragment = projects(activity);
                        search(fragment, name);
                        assertRows(fragment);
                    });

            ProjectListManager.saveProject(id, project(id, name));
            assertNotNull(ProjectListManager.getProjectById(id));

            scenario.onActivity(
                    activity -> {
                        ProjectsFragment fragment = projects(activity);
                        fragment.refreshProjectsList();
                        fragment.refreshProjectsList();
                    });
            awaitProjects(scenario);

            scenario.onActivity(
                    activity -> {
                        ProjectsFragment fragment = projects(activity);
                        assertRows(fragment, id);
                        search(fragment, "Missing " + name);
                        assertRows(fragment);
                    });
        } finally {
            Files.deleteIfExists(projectDirectory.resolve("project"));
            Files.deleteIfExists(projectDirectory);
        }
    }

    private static ProjectsFragment projects(MainActivity activity) {
        return (ProjectsFragment)
                activity.getSupportFragmentManager().findFragmentByTag("projects_fragment");
    }

    private static <T> T field(ProjectsFragment fragment, String name, Class<T> type) {
        try {
            var field = ProjectsFragment.class.getDeclaredField(name);
            field.setAccessible(true);
            return type.cast(field.get(fragment));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
