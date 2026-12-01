package pro.sketchware.activities.main.fragments.projects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import androidx.appcompat.widget.SearchView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.main.activities.MainActivity;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.SketchwarePaths;

@RunWith(AndroidJUnit4.class)
public class ProjectsRefreshTest {
    @Test(timeout = 20000)
    public void refreshingDoesNotReplaceTheActiveSearchWithTheFullList() throws Exception {
        String name = "Refresh test " + UUID.randomUUID();
        String id = ProjectListManager.getNextProjectId();
        var projectDirectory = Paths.get(SketchwarePaths.getProjectListPath(id));
        assertFalse(Files.exists(projectDirectory));
        var executor = new AtomicReference<ExecutorService>();

        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(
                    activity -> {
                        ProjectsFragment fragment = projects(activity);
                        field(fragment, "projectsSearchView", SearchView.class)
                                .setQuery(name, false);
                        assertEquals(0, adapter(fragment).getItemCount());
                    });

            ProjectListManager.saveProject(
                    id,
                    new HashMap<>(
                            Map.of(
                                    "sc_id",
                                    id,
                                    "my_ws_name",
                                    name,
                                    "my_app_name",
                                    name,
                                    "sc_ver_code",
                                    "1",
                                    "sc_ver_name",
                                    "1.0",
                                    "sketchware_ver",
                                    61)));
            assertNotNull(ProjectListManager.getProjectById(id));

            scenario.onActivity(
                    activity -> {
                        ProjectsFragment fragment = projects(activity);
                        fragment.refreshProjectsList();
                        fragment.refreshProjectsList();
                        executor.set(field(fragment, "executorService", ExecutorService.class));
                    });
            executor.get().submit(() -> {}).get(10, TimeUnit.SECONDS);
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();

            scenario.onActivity(
                    activity -> {
                        ProjectsFragment fragment = projects(activity);
                        assertEquals(1, adapter(fragment).getItemCount());
                        field(fragment, "projectsSearchView", SearchView.class)
                                .setQuery("Missing " + name, false);
                        assertEquals(0, adapter(fragment).getItemCount());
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

    private static RecyclerView.Adapter<?> adapter(ProjectsFragment fragment) {
        RecyclerView list = fragment.requireView().findViewById(R.id.myprojects);
        return list.getAdapter();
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
