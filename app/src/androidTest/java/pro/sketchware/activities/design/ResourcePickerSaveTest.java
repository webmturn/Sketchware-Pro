package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static pro.sketchware.activities.design.ProjectEditorPersistenceTest.waitUntil;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.FileProvider;
import androidx.core.os.LocaleListCompat;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.activities.editor.manage.font.AddFontActivity;
import pro.sketchware.activities.editor.manage.font.AddFontCollectionActivity;
import pro.sketchware.activities.editor.manage.image.AddImageActivity;
import pro.sketchware.activities.editor.manage.sound.AddSoundActivity;
import pro.sketchware.activities.editor.manage.sound.AddSoundCollectionActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.exception.CompileException;
import pro.sketchware.core.project.FontCollectionManager;
import pro.sketchware.core.project.ImageCollectionManager;
import pro.sketchware.core.project.SoundCollectionManager;
import pro.sketchware.graphics.BitmapUtil;

@RunWith(AndroidJUnit4.class)
public class ResourcePickerSaveTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();

    @Rule public TemporaryFolder directory = new TemporaryFolder(context.getExternalCacheDir());

    @Test(timeout = 30000)
    public void importingAFontSuggestsItsBasename() throws Exception {
        File font = directory.newFile("JetBrainsMono-Regular.TTF");
        try (var asset = context.getAssets().open("fonts/jetbrainsmono-regular.ttf")) {
            Files.copy(asset, font.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        File projectCopy = null;
        Intent intent =
                new Intent(context, AddFontActivity.class)
                        .putStringArrayListExtra("font_names", new ArrayList<>());
        try (var scenario = ActivityScenario.<AddFontActivity>launchActivityForResult(intent)) {
            scenario.onActivity(activity -> openPickedFont(activity, font));
            waitUntil(
                    () -> {
                        String[] name = {null};
                        scenario.onActivity(
                                activity ->
                                        name[0] =
                                                ((EditText) activity.findViewById(R.id.ed_input))
                                                        .getText()
                                                        .toString());
                        return "jetbrainsmono_regular".equals(name[0]);
                    });
            scenario.onActivity(activity -> activity.dialogOkButton.performClick());
            waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
            var result = scenario.getResult();
            assertEquals(Activity.RESULT_OK, result.getResultCode());
            ProjectResourceBean resource = readResource(result.getResultData(), "resource_bean");
            projectCopy = new File(resource.resFullName);
            assertEquals("jetbrainsmono_regular", resource.resName);
        } finally {
            if (projectCopy != null) Files.deleteIfExists(projectCopy.toPath());
        }
    }

    @Test(timeout = 30000)
    public void fontCollectionSavesAndRenamesOffMain() throws Exception {
        File font = directory.newFile("example.ttf");
        try (var asset = context.getAssets().open("fonts/jetbrainsmono-regular.ttf")) {
            Files.copy(asset, font.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        var collection =
                new FontCollectionManager() {
                    volatile boolean wroteOnMain;

                    @Override
                    public void initializePaths() {
                        collectionFilePath = new File(directory.getRoot(), "list").getPath();
                        dataDirPath = new File(directory.getRoot(), "fonts").getPath();
                    }

                    @Override
                    public synchronized boolean saveCollections() {
                        wroteOnMain |= Looper.myLooper() == Looper.getMainLooper();
                        return super.saveCollections();
                    }
                };
        try (var ignored = useCollection(FontCollectionManager.class, collection)) {
            Intent add =
                    new Intent(context, AddFontActivity.class)
                            .putStringArrayListExtra("font_names", new ArrayList<>())
                            .putExtra("add_to_collection", true);
            try (var scenario = ActivityScenario.<AddFontActivity>launch(add)) {
                scenario.onActivity(activity -> openPickedFont(activity, font));
                awaitSaveEnabled(scenario);
                scenario.onActivity(activity -> activity.dialogOkButton.performClick());
                waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
            }
            var stored = collection.getResourceByName("example");
            assertNotNull(stored);
            Intent edit =
                    new Intent(context, AddFontCollectionActivity.class)
                            .putParcelableArrayListExtra("fonts", collection.getResources())
                            .putExtra("edit_target", stored);
            try (var scenario = ActivityScenario.<AddFontCollectionActivity>launch(edit)) {
                scenario.onActivity(
                        activity -> {
                            ((EditText) activity.findViewById(R.id.ed_input)).setText("renamed");
                            activity.dialogOkButton.performClick();
                        });
                waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
            }
            assertEquals(stored.resFullName, collection.getResourceByName("renamed").resFullName);
            assertFalse(collection.wroteOnMain);
        }
    }

    @Test(timeout = 30000)
    public void replacingAFontDiscardsThePreviousSelectionWhileCopying() throws Exception {
        File firstFont = directory.newFile("first_font.ttf");
        try (var asset = context.getAssets().open("fonts/jetbrainsmono-regular.ttf")) {
            Files.copy(asset, firstFont.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        File missingFont = new File(directory.getRoot(), "missing_font.ttf");
        File nextFont = new File(directory.getRoot(), "next_font.ttf");
        Files.copy(firstFont.toPath(), nextFont.toPath());
        File projectCopy = null;
        Intent intent =
                new Intent(context, AddFontActivity.class)
                        .putStringArrayListExtra("font_names", new ArrayList<>());
        try (var scenario = ActivityScenario.<AddFontActivity>launchActivityForResult(intent)) {
            scenario.onActivity(activity -> openPickedFont(activity, firstFont));
            awaitSaveEnabled(scenario);
            scenario.onActivity(
                    activity -> {
                        EditText input = activity.findViewById(R.id.ed_input);
                        assertEquals("first_font", input.getText().toString());
                        openPickedFont(activity, missingFont);
                        assertFalse(activity.dialogOkButton.isEnabled());
                        assertEquals(
                                View.GONE,
                                activity.findViewById(R.id.font_preview_view).getVisibility());
                    });
            awaitSaveEnabled(scenario);
            scenario.onActivity(
                    activity -> {
                        activity.dialogOkButton.performClick();
                        assertFalse(
                                "The previous font must no longer be saved",
                                activity.isFinishing());
                        openPickedFont(activity, missingFont);
                        openPickedFont(activity, nextFont);
                    });
            awaitSaveEnabled(scenario);
            scenario.onActivity(activity -> activity.dialogOkButton.performClick());
            waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
            var result = scenario.getResult();
            assertEquals(Activity.RESULT_OK, result.getResultCode());
            ProjectResourceBean resource = readResource(result.getResultData(), "resource_bean");
            projectCopy = new File(resource.resFullName);
            assertEquals("next_font", resource.resName);
            assertTrue(projectCopy.isFile());
        } finally {
            if (projectCopy != null) Files.deleteIfExists(projectCopy.toPath());
        }
    }

    private static <T> AutoCloseable useCollection(Class<T> manager, T temporary) throws Exception {
        var field = manager.getDeclaredField("instance");
        field.setAccessible(true);
        Object previous = field.get(null);
        field.set(null, temporary);
        return () -> field.set(null, previous);
    }

    private class TestSounds extends SoundCollectionManager {
        volatile File temporaryFile;
        volatile File rejectedFile;
        volatile boolean wroteOnMain;

        @Override
        public void initializePaths() {
            collectionFilePath = new File(directory.getRoot(), "list").getPath();
            dataDirPath = new File(directory.getRoot(), "sounds").getPath();
        }

        @Override
        public void addResource(String project, ProjectResourceBean resource)
                throws CompileException {
            try {
                super.addResource(project, resource);
            } catch (CompileException error) {
                rejectedFile = new File(resource.resFullName);
                throw error;
            }
        }

        @Override
        protected void copyResource(ProjectResourceBean resource, File source, File target)
                throws IOException {
            wroteOnMain |= Looper.myLooper() == Looper.getMainLooper();
            temporaryFile = source;
            super.copyResource(resource, source, target);
        }

        @Override
        public synchronized boolean saveCollections() {
            wroteOnMain |= Looper.myLooper() == Looper.getMainLooper();
            return super.saveCollections();
        }
    }

    @Test(timeout = 30000)
    public void savingSoundToCollectionAlsoReturnsItToTheProject() throws Exception {
        File audio = directory.newFile("picked.wav");
        Files.write(audio.toPath(), silentWav());
        String name = "sound_test";
        var collection = new TestSounds();
        File projectCopy = null;
        Intent intent =
                new Intent(context, AddSoundActivity.class)
                        .putExtra("dir_path", directory.getRoot().getAbsolutePath())
                        .putStringArrayListExtra("sound_names", new ArrayList<>());
        try (var ignored = useCollection(SoundCollectionManager.class, collection);
                var scenario = ActivityScenario.<AddSoundActivity>launchActivityForResult(intent)) {
            pickSound(scenario, audio);
            awaitSound(scenario, audio.getName());
            scenario.onActivity(
                    activity -> {
                        ((EditText) activity.findViewById(R.id.ed_input)).setText(" " + name + " ");
                        ((CheckBox) activity.findViewById(R.id.chk_collection)).setChecked(true);
                        activity.dialogOkButton.performClick();
                    });
            waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
            var result = scenario.getResult();
            assertEquals(Activity.RESULT_OK, result.getResultCode());
            ProjectResourceBean sound = readResource(result.getResultData(), "project_resource");
            projectCopy = new File(sound.resFullName);
            assertEquals(name, sound.resName);
            assertTrue(projectCopy.isFile());
            assertTrue(collection.hasResource(name));
            assertEquals(projectCopy, collection.temporaryFile);
            assertFalse(collection.wroteOnMain);
        } finally {
            if (projectCopy != null) Files.deleteIfExists(projectCopy.toPath());
        }
    }

    @Test(timeout = 30000)
    public void duplicateSoundCanBeRenamedAndSavedWithoutPickingAgain() throws Exception {
        File audio = directory.newFile("sample.wav");
        Files.write(audio.toPath(), silentWav());
        var collection = new TestSounds();
        collection.addResource(null, ProjectResourceBean.fromStorage("sample", audio.getPath()));
        var intent =
                new Intent(context, AddSoundActivity.class)
                        .putStringArrayListExtra("sound_names", new ArrayList<>());
        try (var ignored = useCollection(SoundCollectionManager.class, collection);
                var scenario = ActivityScenario.<AddSoundActivity>launchActivityForResult(intent)) {
            pickSound(scenario, audio);
            awaitSound(scenario, audio.getName());
            scenario.onActivity(
                    activity -> {
                        ((CheckBox) activity.findViewById(R.id.chk_collection)).setChecked(true);
                        activity.dialogOkButton.performClick();
                        assertFalse(activity.dialogOkButton.isEnabled());
                    });
            waitUntil(() -> collection.rejectedFile != null);
            awaitSaveEnabled(scenario);
            assertFalse(collection.rejectedFile.exists());
            assertEquals(1, collection.getResources().size());
            scenario.onActivity(
                    activity -> {
                        ((EditText) activity.findViewById(R.id.ed_input)).setText("retry");
                        activity.dialogOkButton.performClick();
                    });
            waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
            assertEquals(Activity.RESULT_OK, scenario.getResult().getResultCode());
            assertTrue(collection.hasResource("retry"));
            assertTrue(collection.temporaryFile.isFile());
            assertTrue(audio.isFile());
        } finally {
            if (collection.temporaryFile != null && !audio.equals(collection.temporaryFile)) {
                Files.deleteIfExists(collection.temporaryFile.toPath());
            }
        }
    }

    @Test(timeout = 30000)
    public void replacingASoundDoesNotKeepThePreviousSelection() throws Exception {
        File first = directory.newFile("first.wav");
        File next = directory.newFile("second.wav");
        File broken = directory.newFile("broken.wav");
        Files.write(first.toPath(), silentWav());
        Files.write(next.toPath(), silentWav());
        Intent intent =
                new Intent(context, AddSoundActivity.class)
                        .putStringArrayListExtra("sound_names", new ArrayList<>());
        try (var scenario = ActivityScenario.<AddSoundActivity>launch(intent)) {
            pickSound(scenario, first);
            awaitSound(scenario, first.getName());
            pickSound(scenario, broken);
            scenario.onActivity(
                    activity -> {
                        assertFalse(activity.findViewById(R.id.play).isEnabled());
                        activity.dialogOkButton.performClick();
                        assertTrue(activity.dialogOkButton.isEnabled());
                    });
            pickSound(scenario, next);
            awaitSound(scenario, next.getName());
            scenario.onActivity(
                    activity -> {
                        assertEquals(
                                "first",
                                ((EditText) activity.findViewById(R.id.ed_input))
                                        .getText()
                                        .toString());
                        assertEquals(250, ((SeekBar) activity.findViewById(R.id.seek)).getMax());
                    });
        }
    }

    @Test(timeout = 30000)
    public void collectionSoundCanBePickedAndRenamedWithoutReplacingItsFile() throws Exception {
        File audio = directory.newFile("picked.wav");
        Files.write(audio.toPath(), silentWav());
        String name = "test_sound";
        String renamed = name + "_new";
        var collection = new TestSounds();
        Intent intent =
                new Intent(context, AddSoundCollectionActivity.class)
                        .putParcelableArrayListExtra(
                                "sounds", new ArrayList<ProjectResourceBean>());
        try (var ignored = useCollection(SoundCollectionManager.class, collection)) {
            try (var scenario = ActivityScenario.<AddSoundCollectionActivity>launch(intent)) {
                pickSound(scenario, audio);
                awaitSound(scenario, audio.getName());
                scenario.onActivity(
                        activity -> {
                            ((EditText) activity.findViewById(R.id.ed_input)).setText(name);
                            activity.dialogOkButton.performClick();
                        });
                waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
            }
            var stored = collection.getResourceByName(name);
            assertNotNull(stored);
            File saved = collection.getResourceFile(stored);
            assertEquals(audio.length(), saved.length());
            intent.putExtra("edit_target", stored);
            try (var scenario = ActivityScenario.<AddSoundCollectionActivity>launch(intent)) {
                awaitSound(scenario, saved.getName());
                scenario.onActivity(
                        activity -> {
                            assertFalse(activity.findViewById(R.id.select_file).isEnabled());
                            ((EditText) activity.findViewById(R.id.ed_input)).setText(renamed);
                            activity.dialogOkButton.performClick();
                        });
                waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
            }
            assertFalse(collection.hasResource(name));
            assertEquals(saved, collection.getResourceFile(collection.getResourceByName(renamed)));
            assertFalse(collection.wroteOnMain);
            assertFalse(collection.temporaryFile.exists());
        }
    }

    @Test(timeout = 30000)
    public void sameNameDocumentsKeepTheirOwnPixelsAndNinePatchSuffix() throws Exception {
        File red = directory.newFile("101");
        File blue = directory.newFile("102");
        writePng(red, 0xffff0000);
        writePng(blue, 0xff0000ff);

        try (var scenario =
                ActivityScenario.<AddImageActivity>launchActivityForResult(imageIntent())) {
            String provider = context.getPackageName() + ".provider";
            pickImages(
                    scenario,
                    FileProvider.getUriForFile(context, provider, red, "badge.9.png"),
                    FileProvider.getUriForFile(context, provider, blue, "badge.9.png"));
            var images = savePickedImages(scenario);
            assertEquals(2, images.size());
            assertEquals("badge_1.9.png", images.get(0).displayFileName());
            assertEquals("badge_2.9.png", images.get(1).displayFileName());
            assertEquals(
                    0xffff0000, BitmapFactory.decodeFile(images.get(0).resFullName).getPixel(0, 0));
            assertEquals(
                    0xff0000ff, BitmapFactory.decodeFile(images.get(1).resFullName).getPixel(0, 0));
        }
    }

    private static void writePng(File file, int color) throws Exception {
        try (var output = Files.newOutputStream(file.toPath())) {
            var bitmap = Bitmap.createBitmap(32, 16, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(color);
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
        }
    }

    @Test(timeout = 30000)
    public void singleSvgCanBeAddedToProjectAndCollection() throws Exception {
        var svg = vector();
        var name = "badge";
        var collection =
                new ImageCollectionManager() {
                    @Override
                    public void initializePaths() {
                        collectionFilePath = new File(directory.getRoot(), "list").getPath();
                        dataDirPath = new File(directory.getRoot(), "images").getPath();
                    }
                };
        try (var ignored = useCollection(ImageCollectionManager.class, collection);
                var scenario =
                        ActivityScenario.<AddImageActivity>launchActivityForResult(imageIntent())) {
            pick(scenario, R.id.img_selected, "image/*", new Intent().setData(contentUri(svg)));
            awaitSaveEnabled(scenario);
            scenario.onActivity(
                    activity -> {
                        EditText input = activity.findViewById(R.id.easy_ed_input);
                        assertEquals("icon", input.getText().toString());
                        input.setText(name);
                        assertFalse(activity.findViewById(R.id.layout_img_modify).isShown());
                        ((CheckBox) activity.findViewById(R.id.chk_collection)).setChecked(true);
                    });
            var images = savePickedImages(scenario);
            assertTrue(images.get(0).isSvg());
            assertEquals(name, images.get(0).resName);
            var entry = collection.getResourceByName(name);
            assertNotNull(entry);
            assertTrue(entry.resFullName.endsWith(".xml"));
            String xml =
                    new String(
                            Files.readAllBytes(collection.getResourceFile(entry).toPath()),
                            StandardCharsets.UTF_8);
            assertTrue(xml.contains("android:pathData"));
        }
    }

    @Test(timeout = 30000)
    public void chineseImageCountUpdatesWhenTheBatchChanges() throws Exception {
        File sample = directory.newFile("sample.png");
        writePng(sample, 0xff224466);
        Uri uri = Uri.fromFile(sample);
        var original = AppCompatDelegate.getApplicationLocales();
        instrumentation.runOnMainSync(
                () ->
                        AppCompatDelegate.setApplicationLocales(
                                LocaleListCompat.forLanguageTags("zh-CN")));
        try (var scenario = ActivityScenario.<AddImageActivity>launch(imageIntent())) {
            assertImageCount(scenario, batch(uri, uri, uri), "+ 2 张");
            assertImageCount(scenario, batch(uri, uri), "+ 1 张");
        } finally {
            instrumentation.runOnMainSync(() -> AppCompatDelegate.setApplicationLocales(original));
        }
    }

    private void assertImageCount(
            ActivityScenario<AddImageActivity> scenario, Intent images, String expected)
            throws Exception {
        pick(scenario, R.id.img_selected, "image/*", images);
        awaitSaveEnabled(scenario);
        scenario.onActivity(
                activity -> {
                    TextView badge = activity.findViewById(R.id.tv_imgcnt);
                    assertTrue(badge.isShown());
                    assertEquals(expected, badge.getText().toString());
                });
    }

    @Test(timeout = 30000)
    public void badSecondImageLeavesThePreviousSelectionIntact() throws Exception {
        File good = directory.newFile("photo.png");
        writePng(good, 0xff224466);
        try (var scenario =
                ActivityScenario.<AddImageActivity>launchActivityForResult(imageIntent())) {
            pick(scenario, R.id.img_selected, "image/*", new Intent().setData(Uri.fromFile(good)));
            awaitImage(scenario, R.id.layout_img_modify);
            for (String invalid : new String[] {"bad.jpg", "bad.svg", "bad.xml"}) {
                var bad = directory.newFile(invalid);
                if (invalid.endsWith(".xml")) writePng(bad, 0xff0000ff);
                pick(
                        scenario,
                        R.id.img_selected,
                        "image/*",
                        batch(Uri.fromFile(good), Uri.fromFile(bad)));
                awaitSaveEnabled(scenario);
                scenario.onActivity(
                        activity -> assertFalse(activity.findViewById(R.id.tv_imgcnt).isShown()));
            }
            var images = savePickedImages(scenario);
            assertEquals(1, images.size());
            assertEquals(good.getPath(), images.get(0).resFullName);
        }
    }

    @Test(timeout = 30000)
    public void mixedBatchAcceptsSvgInEitherPosition() throws Exception {
        Uri svg = Uri.fromFile(vector());
        File png = directory.newFile("photo.png");
        writePng(png, 0xffcc9900);
        for (boolean svgFirst : new boolean[] {true, false}) {
            try (var scenario =
                    ActivityScenario.<AddImageActivity>launchActivityForResult(imageIntent())) {
                Uri photo = Uri.fromFile(png);
                pickImages(scenario, svgFirst ? svg : photo, svgFirst ? photo : svg);
                var images = savePickedImages(scenario);
                assertEquals(2, images.size());
                assertEquals(svgFirst, images.get(0).isSvg());
                assertEquals(!svgFirst, images.get(1).isSvg());
            }
        }
    }

    private File vector() throws Exception {
        var file = directory.newFile("icon.svg");
        Files.write(
                file.toPath(),
                """
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">
                    <path d="M0 0H24V24H0Z" fill="#2266aa"/>
                </svg>
                """
                        .getBytes(StandardCharsets.UTF_8));
        return file;
    }

    @Test(timeout = 30000)
    public void batchImportAppliesPhotoOrientationOnlyOnce() throws Exception {
        File photo = directory.newFile("landscape.jpg");
        try (var output = Files.newOutputStream(photo.toPath())) {
            Bitmap bitmap = Bitmap.createBitmap(32, 16, Bitmap.Config.ARGB_8888);
            assertTrue(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, output));
        }
        var exif = new ExifInterface(photo.getPath());
        exif.setAttribute(
                ExifInterface.TAG_ORIENTATION, String.valueOf(ExifInterface.ORIENTATION_ROTATE_90));
        exif.saveAttributes();
        File other = directory.newFile("second.jpg");
        Files.copy(photo.toPath(), other.toPath(), StandardCopyOption.REPLACE_EXISTING);
        try (var scenario =
                ActivityScenario.<AddImageActivity>launchActivityForResult(imageIntent())) {
            pickImages(scenario, Uri.fromFile(photo), Uri.fromFile(other));
            scenario.onActivity(
                    activity -> {
                        assertEquals(
                                "landscape",
                                ((EditText) activity.findViewById(R.id.easy_ed_input))
                                        .getText()
                                        .toString());
                    });
            var images = savePickedImages(scenario);
            assertEquals(2, images.size());
            assertEquals("landscape_1", images.get(0).resName);
            assertEquals("landscape_2", images.get(1).resName);
            for (var image : images) {
                File saved = directory.newFile(image.resName + ".png");
                BitmapUtil.processAndSaveBitmap(
                        image.resFullName,
                        saved.getPath(),
                        image.rotate,
                        image.flipHorizontal,
                        image.flipVertical);
                var upright = BitmapFactory.decodeFile(saved.getPath());
                assertEquals(16, upright.getWidth());
                assertEquals(32, upright.getHeight());
            }
        }
    }

    @Test(timeout = 30000)
    public void pickedImageKeepsItsNameAndEditsAfterRecreation() throws Exception {
        var png = directory.newFile("photo.png");
        writePng(png, 0xffcc9900);
        try (var scenario =
                ActivityScenario.<AddImageActivity>launchActivityForResult(imageIntent())) {
            pick(scenario, R.id.img_selected, "image/*", new Intent().setData(contentUri(png)));
            awaitImage(scenario, R.id.layout_img_modify);
            scenario.onActivity(
                    activity -> {
                        ((EditText) activity.findViewById(R.id.easy_ed_input)).setText("custom");
                        activity.findViewById(R.id.img_rotate).performClick();
                        activity.findViewById(R.id.img_horizontal).performClick();
                    });
            scenario.recreate();
            awaitImage(scenario, R.id.layout_img_modify);
            var image = savePickedImages(scenario).get(0);
            assertEquals("custom", image.resName);
            assertEquals(90, image.rotate);
            assertEquals(-1, image.flipVertical);
            assertEquals(0xffcc9900, BitmapFactory.decodeFile(image.resFullName).getPixel(0, 0));
        }
    }

    @Test(timeout = 30000)
    public void flippingAnEditedImageUsesTheRotatedAxesAndKeepsItsSource() throws Exception {
        var file = directory.newFile("saved.png");
        writePng(file, 0xff224466);
        var image =
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, "saved", file.getName());
        image.savedPos = ProjectResourceBean.SAVED_POS_SKETCHWARE_DATA;
        image.rotate = 90;
        Intent intent = imageIntent().putExtra("edit_target", image);
        try (var scenario = ActivityScenario.<AddImageActivity>launchActivityForResult(intent)) {
            awaitImage(scenario, R.id.layout_img_modify);
            scenario.onActivity(
                    activity -> {
                        activity.findViewById(R.id.img_horizontal).performClick();
                        activity.findViewById(R.id.img_rotate).performClick();
                        activity.dialogOkButton.performClick();
                    });
            waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
            var saved = readResource(scenario.getResult().getResultData(), "image");
            assertTrue(saved.isEdited);
            assertFalse(saved.isNew);
            assertEquals("saved.png", saved.resFullName);
            assertEquals(ProjectResourceBean.SAVED_POS_SKETCHWARE_DATA, saved.savedPos);
            assertEquals(180, saved.rotate);
            assertEquals(1, saved.flipHorizontal);
            assertEquals(-1, saved.flipVertical);
        }
    }

    private static void awaitImage(ActivityScenario<?> scenario, int visibleView) throws Exception {
        waitUntil(
                () -> {
                    boolean[] ready = {false};
                    scenario.onActivity(
                            activity -> ready[0] = activity.findViewById(visibleView).isShown());
                    return ready[0];
                });
    }

    private static void awaitSaveEnabled(ActivityScenario<? extends BaseDialogActivity> scenario)
            throws Exception {
        waitUntil(
                () -> {
                    boolean[] ready = {false};
                    scenario.onActivity(activity -> ready[0] = activity.dialogOkButton.isEnabled());
                    return ready[0];
                });
    }

    private Intent imageIntent() {
        return new Intent(context, AddImageActivity.class)
                .putExtra("dir_path", directory.getRoot().getPath())
                .putParcelableArrayListExtra("images", new ArrayList<ProjectResourceBean>());
    }

    private Uri contentUri(File file) {
        return FileProvider.getUriForFile(context, context.getPackageName() + ".provider", file);
    }

    private static Intent batch(Uri first, Uri... remaining) {
        var clips = ClipData.newRawUri("images", first);
        for (Uri image : remaining) clips.addItem(new ClipData.Item(image));
        var result = new Intent();
        result.setClipData(clips);
        return result;
    }

    private void pickImages(ActivityScenario<?> scenario, Uri first, Uri second) throws Exception {
        pick(scenario, R.id.img_selected, "image/*", batch(first, second));
        awaitImage(scenario, R.id.tv_imgcnt);
    }

    private static ArrayList<ProjectResourceBean> savePickedImages(
            ActivityScenario<AddImageActivity> scenario) throws Exception {
        scenario.onActivity(activity -> activity.dialogOkButton.performClick());
        waitUntil(() -> scenario.getState() == Lifecycle.State.DESTROYED);
        var result = scenario.getResult();
        assertEquals(Activity.RESULT_OK, result.getResultCode());
        Intent data = result.getResultData();
        data.setExtrasClassLoader(ProjectResourceBean.class.getClassLoader());
        return data.getParcelableArrayListExtra("images");
    }

    private void pickSound(ActivityScenario<?> scenario, File file) {
        pick(scenario, R.id.select_file, "audio/*", new Intent().setData(contentUri(file)));
    }

    private void pick(ActivityScenario<?> scenario, int viewId, String mimeType, Intent result) {
        var monitor =
                new Instrumentation.ActivityMonitor() {
                    @Override
                    public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                        Intent nested = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                        Intent request = nested == null ? intent : nested;
                        assertEquals(mimeType, request.getType());
                        if ("audio/*".equals(mimeType))
                            assertEquals(Intent.ACTION_GET_CONTENT, request.getAction());
                        else assertEquals(Intent.ACTION_PICK, request.getAction());
                        return new Instrumentation.ActivityResult(Activity.RESULT_OK, result);
                    }
                };
        instrumentation.addMonitor(monitor);
        try {
            scenario.onActivity(activity -> activity.findViewById(viewId).performClick());
            instrumentation.waitForIdleSync();
        } finally {
            instrumentation.removeMonitor(monitor);
        }
    }

    private void awaitSound(ActivityScenario<?> scenario, String fileName) throws Exception {
        waitUntil(
                () -> {
                    boolean[] loaded = {false};
                    scenario.onActivity(
                            activity ->
                                    loaded[0] =
                                            activity.findViewById(R.id.play).isEnabled()
                                                    && fileName.contentEquals(
                                                            ((TextView)
                                                                            activity.findViewById(
                                                                                    R.id.file_name))
                                                                    .getText()));
                    return loaded[0];
                });
    }

    private static ProjectResourceBean readResource(Intent result, String key) {
        assertNotNull(result);
        result.setExtrasClassLoader(ProjectResourceBean.class.getClassLoader());
        ProjectResourceBean resource = result.getParcelableExtra(key);
        assertNotNull(resource);
        return resource;
    }

    private void openPickedFont(AddFontActivity activity, File file) {
        var uri = contentUri(file);
        try {
            var loader = AddFontActivity.class.getDeclaredMethod("loadFont", Uri.class);
            loader.setAccessible(true);
            loader.invoke(activity, uri);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static byte[] silentWav() {
        int payloadSize = 4000;
        return ByteBuffer.allocate(44 + payloadSize)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".getBytes(StandardCharsets.US_ASCII))
                .putInt(36 + payloadSize)
                .put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII))
                .putInt(16)
                .putShort((short) 1)
                .putShort((short) 1)
                .putInt(8000)
                .putInt(16000)
                .putShort((short) 2)
                .putShort((short) 16)
                .put("data".getBytes(StandardCharsets.US_ASCII))
                .putInt(payloadSize)
                .array();
    }
}
