package pro.sketchware.activities.design;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static pro.sketchware.activities.design.ProjectEditorPersistenceTest.waitUntil;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import androidx.core.content.FileProvider;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.UUID;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.manage.font.AddFontActivity;
import pro.sketchware.activities.editor.manage.sound.AddSoundActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.SoundCollectionManager;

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
            scenario.onActivity(activity -> openPickedFile(activity, "loadFont", font));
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
            scenario.onActivity(activity -> openPickedFile(activity, "loadFont", firstFont));
            awaitFontCopy(scenario);
            scenario.onActivity(
                    activity -> {
                        EditText input = activity.findViewById(R.id.ed_input);
                        assertEquals("first_font", input.getText().toString());
                        openPickedFile(activity, "loadFont", missingFont);
                        assertFalse(activity.dialogOkButton.isEnabled());
                        assertEquals(
                                View.GONE,
                                activity.findViewById(R.id.font_preview_view).getVisibility());
                    });
            awaitFontCopy(scenario);
            scenario.onActivity(
                    activity -> {
                        activity.dialogOkButton.performClick();
                        assertFalse(
                                "The previous font must no longer be saved",
                                activity.isFinishing());
                        openPickedFile(activity, "loadFont", missingFont);
                        openPickedFile(activity, "loadFont", nextFont);
                    });
            awaitFontCopy(scenario);
            scenario.onActivity(activity -> activity.dialogOkButton.performClick());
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

    private static void awaitFontCopy(ActivityScenario<AddFontActivity> scenario) throws Exception {
        waitUntil(
                () -> {
                    boolean[] enabled = {false};
                    scenario.onActivity(
                            activity -> enabled[0] = activity.dialogOkButton.isEnabled());
                    return enabled[0];
                });
    }

    @Test(timeout = 30000)
    public void savingSoundToCollectionAlsoReturnsItToTheProject() throws Exception {
        File audio = directory.newFile("picked.wav");
        Files.write(audio.toPath(), silentWav());
        String name = "sound_test_" + UUID.randomUUID().toString().replace("-", "");
        var collection = SoundCollectionManager.getInstance();
        File projectCopy = null;
        Intent intent =
                new Intent(context, AddSoundActivity.class)
                        .putExtra("dir_path", directory.getRoot().getAbsolutePath())
                        .putStringArrayListExtra("sound_names", new ArrayList<>());
        try (var scenario = ActivityScenario.<AddSoundActivity>launchActivityForResult(intent)) {
            scenario.onActivity(activity -> openPickedFile(activity, "playSound", audio));
            waitUntil(
                    () -> {
                        boolean[] loaded = {false};
                        scenario.onActivity(
                                activity ->
                                        loaded[0] = activity.findViewById(R.id.play).isEnabled());
                        return loaded[0];
                    });
            scenario.onActivity(
                    activity -> {
                        ((EditText) activity.findViewById(R.id.ed_input)).setText(" " + name + " ");
                        ((CheckBox) activity.findViewById(R.id.chk_collection)).setChecked(true);
                        activity.dialogOkButton.performClick();
                    });
            var result = scenario.getResult();
            assertEquals(Activity.RESULT_OK, result.getResultCode());
            ProjectResourceBean sound = readResource(result.getResultData(), "project_resource");
            projectCopy = new File(sound.resFullName);
            assertEquals(name, sound.resName);
            assertTrue(projectCopy.isFile());
            assertTrue(collection.hasResource(name));
        } finally {
            instrumentation.runOnMainSync(
                    () -> {
                        if (collection.hasResource(name)) collection.removeResource(name, true);
                    });
            if (projectCopy != null) Files.deleteIfExists(projectCopy.toPath());
        }
    }

    private static ProjectResourceBean readResource(Intent result, String key) {
        assertNotNull(result);
        result.setExtrasClassLoader(ProjectResourceBean.class.getClassLoader());
        ProjectResourceBean resource = result.getParcelableExtra(key);
        assertNotNull(resource);
        return resource;
    }

    private void openPickedFile(Activity activity, String loaderName, File file) {
        var uri = FileProvider.getUriForFile(context, context.getPackageName() + ".provider", file);
        try {
            var loader = activity.getClass().getDeclaredMethod(loaderName, Uri.class);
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
