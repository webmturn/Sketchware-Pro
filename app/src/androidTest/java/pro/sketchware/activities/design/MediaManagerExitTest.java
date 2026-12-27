package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static pro.sketchware.activities.design.ProjectEditorPersistenceTest.waitUntil;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.view.inspector.WindowInspector;
import android.widget.Button;
import android.widget.ImageView;
import androidx.appcompat.widget.Toolbar;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager.widget.ViewPager;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.manage.font.ManageFontActivity;
import pro.sketchware.activities.editor.manage.image.ManageImageActivity;
import pro.sketchware.activities.editor.manage.sound.ManageSoundActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.UIHelper;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class MediaManagerExitTest {
    @Test
    public void unchangedListsCanCloseWithAnUnwritableBackup() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            Files.createDirectory(project.backup.toPath().resolve("resource"));
            var before = project.snapshot();
            try (var fonts = open(ManageFontActivity.class, project.id)) {
                fonts.onActivity(
                        activity -> {
                            activity.projectFontsFragment.setSelectingMode(true);
                            activity.getOnBackPressedDispatcher().onBackPressed();
                            assertFalse(activity.isFinishing());
                            assertFalse(activity.projectFontsFragment.isSelecting);
                            activity.getOnBackPressedDispatcher().onBackPressed();
                            assertTrue(activity.isFinishing());
                        });
                assertClosed(fonts, Activity.RESULT_OK);
            }
            try (var images = open(ManageImageActivity.class, project.id)) {
                images.onActivity(
                        activity -> activity.getOnBackPressedDispatcher().onBackPressed());
                assertClosed(images, Activity.RESULT_OK);
            }
            try (var sounds = open(ManageSoundActivity.class, project.id)) {
                sounds.onActivity(
                        activity -> {
                            activity.getOnBackPressedDispatcher().onBackPressed();
                            assertTrue(activity.isFinishing());
                        });
                assertClosed(sounds, Activity.RESULT_OK);
            }
            project.assertUnchanged(before);
        }
    }

    @Test
    public void projectActionsStayOnTheProjectTabAfterRecreation() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            checkProjectTab(
                    project.id, ManageFontActivity.class, R.id.toolbar, R.id.menu_font_delete);
            checkProjectTab(
                    project.id, ManageSoundActivity.class, R.id.toolbar, R.id.menu_sound_delete);
            checkProjectTab(
                    project.id, ManageImageActivity.class, R.id.topAppBar, R.id.menu_image_delete);
        }
    }

    private static <T extends Activity> void checkProjectTab(
            String projectId, Class<T> type, int toolbarId, int deleteId) throws Exception {
        try (var screen = open(type, projectId)) {
            screen.onActivity(
                    activity ->
                            activity.<ViewPager>findViewById(R.id.view_pager)
                                    .setCurrentItem(1, false));
            screen.recreate();
            screen.onActivity(
                    activity -> {
                        ViewPager pager = activity.findViewById(R.id.view_pager);
                        assertEquals(1, pager.getCurrentItem());
                        Toolbar toolbar = activity.findViewById(toolbarId);
                        assertNull(type.getSimpleName(), toolbar.getMenu().findItem(deleteId));
                        pager.setCurrentItem(0, false);
                    });
            waitUntil(
                    () -> {
                        boolean[] ready = {false};
                        screen.onActivity(
                                activity -> {
                                    Toolbar toolbar = activity.findViewById(toolbarId);
                                    var delete = toolbar.getMenu().findItem(deleteId);
                                    ready[0] =
                                            delete != null
                                                    && delete.isVisible()
                                                    && activity.findViewById(R.id.fab).isShown();
                                });
                        return ready[0];
                    });
            screen.onActivity(Activity::finish);
            waitUntil(() -> screen.getState() == Lifecycle.State.DESTROYED);
        }
    }

    @Test
    public void failedFontSaveKeepsTheDraftUntilRetry() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var resources = ProjectDataManager.getResourceManager(project.id);
            var backup = Paths.get(SketchwarePaths.getTempFontsPath(project.id));
            assertFalse(Files.exists(backup));
            var blocked = Files.createDirectory(project.backup.toPath().resolve("resource"));
            var source = project.data.toPath().resolve("sample.ttf");
            var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            try (var font = context.getAssets().open("fonts/jetbrainsmono-regular.ttf")) {
                Files.copy(font, source);
            }
            var pending =
                    new ProjectResourceBean(
                            ProjectResourceBean.PROJECT_RES_TYPE_FILE, "sample", source.toString());
            try (var fonts = open(ManageFontActivity.class, project.id)) {
                fonts.onActivity(
                        activity -> {
                            activity.projectFontsFragment.handleResourceImport(
                                    new ArrayList<>(List.of(pending)));
                            activity.getOnBackPressedDispatcher().onBackPressed();
                        });
                choose(android.R.id.button2);
                assertTrue(resources.fonts.isEmpty());
                fonts.recreate();
                fonts.onActivity(
                        activity -> {
                            var draft = activity.projectFontsFragment.getProjectResourceBeans();
                            assertTrue(draft.get(0).isNew);
                            assertEquals(source.toString(), draft.get(0).resFullName);
                            activity.getOnBackPressedDispatcher().onBackPressed();
                        });
                awaitFailure();
                Files.delete(blocked);
                choose(android.R.id.button1);
                assertClosed(fonts, Activity.RESULT_OK);
                assertEquals("sample.ttf", resources.getFontBean("sample").resFullName);
                assertTrue(Files.isRegularFile(source));
            } finally {
                Files.deleteIfExists(backup);
            }
        }
    }

    @Test
    public void flippedThumbnailMatchesTheSavedImage() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var resources = ProjectDataManager.getResourceManager(project.id);
            var backup = Paths.get(SketchwarePaths.getTempImagesPath(project.id));
            assertFalse(Files.exists(backup));
            var source = project.data.toPath().resolve("halves.png");
            var bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.RED);
            Paint paint = new Paint();
            paint.setColor(Color.BLUE);
            new Canvas(bitmap).drawRect(64, 0, 128, 128, paint);
            try (var output = Files.newOutputStream(source)) {
                assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
            }
            try (var screen = open(ManageImageActivity.class, project.id)) {
                screen.onActivity(
                        activity ->
                                activity.getProjectImagesFragment()
                                        .importImages(
                                                new ArrayList<>(
                                                        List.of(
                                                                ProjectResourceBean.fromStorage(
                                                                        "halves",
                                                                        source.toString())))));
                awaitLeftColor(screen, Color.RED);
                screen.onActivity(
                        activity -> {
                            var fragment = activity.getProjectImagesFragment();
                            fragment.getImages().get(0).flipHorizontal = -1;
                            RecyclerView list =
                                    fragment.requireView().findViewById(R.id.image_list);
                            list.getAdapter().notifyItemChanged(0);
                        });
                awaitLeftColor(screen, Color.BLUE);
                screen.onActivity(
                        activity -> activity.getOnBackPressedDispatcher().onBackPressed());
                assertClosed(screen, Activity.RESULT_OK);
                var saved = BitmapFactory.decodeFile(resources.getImageDirPath() + "/halves.png");
                assertEquals(Color.BLUE, saved.getPixel(32, 64));
            } finally {
                Files.deleteIfExists(backup);
            }
        }
    }

    private static void awaitLeftColor(ActivityScenario<ManageImageActivity> screen, int color)
            throws Exception {
        waitUntil(
                () -> {
                    boolean[] ready = {false};
                    screen.onActivity(
                            activity -> {
                                var fragment = activity.getProjectImagesFragment();
                                RecyclerView list =
                                        fragment.requireView().findViewById(R.id.image_list);
                                var row = list.findViewHolderForAdapterPosition(0);
                                if (row == null) return;
                                ImageView preview = row.itemView.findViewById(R.id.img);
                                if (preview.getDrawable() instanceof BitmapDrawable drawable) {
                                    Bitmap image = drawable.getBitmap();
                                    ready[0] =
                                            image.getPixel(
                                                            image.getWidth() / 4,
                                                            image.getHeight() / 2)
                                                    == color;
                                }
                            });
                    return ready[0];
                });
    }

    @Test
    public void abandoningAnImageEditDoesNotChangeTheProject() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var resources = ProjectDataManager.getResourceManager(project.id);
            var image =
                    new ProjectResourceBean(
                            ProjectResourceBean.PROJECT_RES_TYPE_FILE, "missing", "missing.png");
            resources.images.add(image);
            var before = project.snapshot();
            try (var images = open(ManageImageActivity.class, project.id)) {
                images.onActivity(
                        activity -> {
                            var draft = activity.getProjectImagesFragment().getImages().get(0);
                            draft.rotate = 90;
                            draft.isEdited = true;
                            activity.getOnBackPressedDispatcher().onBackPressed();
                        });
                choose(android.R.id.button3);
                assertClosed(images, Activity.RESULT_CANCELED);
            }
            assertFalse(image.isEdited);
            assertEquals(0, image.rotate);
            project.assertUnchanged(before);
        }
    }

    @Test
    public void throttledSoundClickDoesNotChangeThePreviousSelection() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var sounds = ProjectDataManager.getResourceManager(project.id).sounds;
            for (String name : List.of("first", "second")) {
                sounds.add(
                        new ProjectResourceBean(
                                ProjectResourceBean.PROJECT_RES_TYPE_FILE, name, name + ".wav"));
            }
            try (var screen = open(ManageSoundActivity.class, project.id)) {
                screen.onActivity(activity -> activity.projectSounds.setSelecting(true));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                screen.onActivity(
                        activity -> {
                            var fragment = activity.projectSounds;
                            RecyclerView rows =
                                    fragment.requireView().findViewById(R.id.sound_list);
                            var first = rows.findViewHolderForAdapterPosition(0).itemView;
                            var second = rows.findViewHolderForAdapterPosition(1).itemView;
                            long previous = UIHelper.lastClickTime;
                            try {
                                UIHelper.lastClickTime = 0;
                                first.performClick();
                                assertTrue(fragment.sounds.get(0).isSelected);
                                UIHelper.lastClickTime = 0;
                                first.performClick();
                                UIHelper.lastClickTime = SystemClock.elapsedRealtime();
                                second.performClick();
                                assertFalse(fragment.sounds.get(0).isSelected);
                                assertFalse(fragment.sounds.get(1).isSelected);
                                UIHelper.lastClickTime = 0;
                                second.performClick();
                                assertTrue(fragment.sounds.get(1).isSelected);
                            } finally {
                                UIHelper.lastClickTime = previous;
                            }
                        });
            }
        }
    }

    @Test
    public void failedSoundImportCanBeAbandoned() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var before = project.snapshot();
            var missing = project.data.toPath().resolve("missing.wav");
            var sound =
                    new ProjectResourceBean(
                            ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                            "missing",
                            missing.toString());
            try (var sounds = open(ManageSoundActivity.class, project.id)) {
                sounds.onActivity(
                        activity -> {
                            activity.projectSounds.handleImportedResources(
                                    new ArrayList<>(List.of(sound)));
                            activity.getOnBackPressedDispatcher().onBackPressed();
                        });
                choose(android.R.id.button3);
                assertClosed(sounds, Activity.RESULT_CANCELED);
            }
            assertTrue(ProjectDataManager.getResourceManager(project.id).sounds.isEmpty());
            project.assertUnchanged(before);
        }
    }

    private static <T extends Activity> ActivityScenario<T> open(Class<T> type, String projectId) {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        return ActivityScenario.launchActivityForResult(
                new Intent(context, type).putExtra("sc_id", projectId));
    }

    private static void assertClosed(ActivityScenario<?> screen, int expectedResult)
            throws Exception {
        waitUntil(() -> screen.getState() == Lifecycle.State.DESTROYED);
        assertEquals(expectedResult, screen.getResult().getResultCode());
    }

    private static void choose(int buttonId) throws Exception {
        var retry = awaitFailure();
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(
                () -> assertTrue(retry.getRootView().findViewById(buttonId).performClick()));
        instrumentation.waitForIdleSync();
    }

    private static Button awaitFailure() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        Button[] result = {null};
        waitUntil(
                () -> {
                    instrumentation.runOnMainSync(
                            () -> {
                                for (var root : WindowInspector.getGlobalWindowViews()) {
                                    Button button = root.findViewById(android.R.id.button1);
                                    if (button != null
                                            && button.isShown()
                                            && button.getResources()
                                                    .getString(R.string.store_retry)
                                                    .contentEquals(button.getText())) {
                                        result[0] = button;
                                    }
                                }
                            });
                    return result[0] != null;
                });
        return result[0];
    }
}
