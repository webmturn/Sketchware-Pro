package pro.sketchware.activities.editor.manage.sound;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.navigationrail.NavigationRailView;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.R;
import pro.sketchware.activities.editor.manage.ManageCollectionActivity;
import pro.sketchware.activities.settings.AppSettings;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.UIHelper;

@RunWith(AndroidJUnit4.class)
public class SoundPlayingAdapterTest {
    @Test
    public void switchingFromPausedSoundAndDetachingReleaseThePlayers() throws Exception {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Path audio = Files.createTempFile(context.getCacheDir().toPath(), "sound-preview-", ".wav");
        try {
            writeSilentWav(audio);

            Field playerField =
                    SoundPlayingAdapter.SoundPlayer.class.getDeclaredField("mediaPlayer");
            playerField.setAccessible(true);
            try (var scenario = ActivityScenario.launch(AppSettings.class)) {
                scenario.onActivity(
                        activity -> {
                            var list = new RecyclerView(activity);
                            var adapter = new SampleAdapter(activity, audio);
                            list.setAdapter(adapter);
                            var player = adapter.soundPlayer;
                            try {
                                player.onPlayPressed(0);
                                assertTrue(player.isPlaying());
                                MediaPlayer first = mediaPlayer(playerField, player);
                                player.onPlayPressed(0);
                                assertFalse(player.isPlaying());
                                player.onPlayPressed(1);
                                assertEquals(1, player.getNowPlayingPosition());
                                assertThrows(
                                        IllegalStateException.class, first::getCurrentPosition);
                                MediaPlayer second = mediaPlayer(playerField, player);
                                list.setAdapter(null);
                                assertEquals(-1, player.getNowPlayingPosition());
                                assertNull(mediaPlayer(playerField, player));
                                assertThrows(
                                        IllegalStateException.class, second::getCurrentPosition);
                            } finally {
                                list.setAdapter(null);
                                adapter.stopPlayback();
                            }
                        });
            }
        } finally {
            Files.deleteIfExists(audio);
        }
    }

    @Test
    public void collectionPlaysUntilDeleteModeStarts() throws Exception {
        var directory = Paths.get(SketchwarePaths.getCollectionPath(), "sound", "data");
        Files.createDirectories(directory);
        Path audio = Files.createTempFile(directory, "test-preview-", ".wav");
        try {
            writeSilentWav(audio);
            var sound =
                    new ProjectResourceBean(
                            ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                            "preview",
                            audio.getFileName().toString());
            Field sounds = ManageCollectionActivity.class.getDeclaredField("sounds");
            sounds.setAccessible(true);
            var instrumentation = InstrumentationRegistry.getInstrumentation();
            try (var scenario = ActivityScenario.launch(ManageCollectionActivity.class)) {
                scenario.onActivity(
                        activity -> {
                            try {
                                sounds.set(activity, new ArrayList<>(List.of(sound)));
                            } catch (IllegalAccessException e) {
                                throw new AssertionError(e);
                            }
                            NavigationRailView categories =
                                    activity.findViewById(R.id.category_list);
                            categories.setSelectedItemId(R.id.audio);
                        });
                instrumentation.waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            RecyclerView list = activity.findViewById(R.id.collection_list);
                            var adapter = (SoundPlayingAdapter<?>) list.getAdapter();
                            list.findViewHolderForAdapterPosition(0)
                                    .itemView
                                    .findViewById(R.id.img_play)
                                    .performClick();
                            assertTrue(adapter.soundPlayer.isPlaying());
                            Toolbar toolbar = activity.findViewById(R.id.toolbar);
                            toolbar.getMenu()
                                    .performIdentifierAction(R.id.menu_collection_delete, 0);
                            assertFalse(adapter.soundPlayer.isPlaying());
                        });
                instrumentation.waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            RecyclerView list = activity.findViewById(R.id.collection_list);
                            var adapter = (SoundPlayingAdapter<?>) list.getAdapter();
                            View play =
                                    list.findViewHolderForAdapterPosition(0)
                                            .itemView
                                            .findViewById(R.id.img_play);
                            assertFalse(play.isEnabled());
                            play.performClick();
                            assertFalse(adapter.soundPlayer.isPlaying());
                        });
            }
        } finally {
            Files.deleteIfExists(audio);
        }
    }

    @Test
    public void importCanReplaySwitchAndFinishDuringPlayback() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        Path audio = Files.createTempFile(context.getCacheDir().toPath(), "sound-import-", ".wav");
        try {
            writeSilentWav(audio);
            var sounds = new ArrayList<ProjectResourceBean>();
            for (String name : List.of(" tone ", "other")) {
                sounds.add(
                        new ProjectResourceBean(
                                ProjectResourceBean.PROJECT_RES_TYPE_FILE, name, audio.toString()));
            }
            Intent intent =
                    new Intent(context, ManageSoundImportActivity.class)
                            .putParcelableArrayListExtra(
                                    "project_sounds", new ArrayList<ProjectResourceBean>())
                            .putParcelableArrayListExtra("selected_collections", sounds);
            try (ActivityScenario<ManageSoundImportActivity> scenario =
                    ActivityScenario.launchActivityForResult(intent)) {
                instrumentation.waitForIdleSync();
                scenario.onActivity(
                        activity -> {
                            click(activity.findViewById(R.id.img_play));
                            assertTrue(importPlayer(activity).isPlaying());
                        });

                var completed = new AtomicBoolean();
                long deadline = SystemClock.elapsedRealtime() + 8000;
                while (!completed.get() && SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(100);
                    scenario.onActivity(
                            activity ->
                                    completed.set(
                                            importPlayer(activity).getNowPlayingPosition() == -1));
                }
                assertTrue("Preview did not finish", completed.get());
                scenario.onActivity(
                        activity -> {
                            var player = importPlayer(activity);
                            click(activity.findViewById(R.id.img_play));
                            assertTrue(player.isPlaying());
                            RecyclerView list = activity.findViewById(R.id.recycler_list);
                            click(
                                    list.findViewHolderForAdapterPosition(1)
                                            .itemView
                                            .findViewById(R.id.img));
                            assertFalse(player.isPlaying());
                            click(activity.findViewById(R.id.img_play));
                            assertEquals(1, player.getNowPlayingPosition());
                            assertTrue(player.isPlaying());
                            click(activity.findViewById(R.id.tv_sendbtn));
                        });
                var result = scenario.getResult();
                assertEquals(Activity.RESULT_OK, result.getResultCode());
                result.getResultData()
                        .setExtrasClassLoader(ProjectResourceBean.class.getClassLoader());
                ArrayList<ProjectResourceBean> imported =
                        result.getResultData().getParcelableArrayListExtra("results");
                assertEquals("tone", imported.get(0).resName);
                assertEquals(audio.toString(), imported.get(0).resFullName);
            }
        } finally {
            Files.deleteIfExists(audio);
        }
    }

    private static SoundPlayingAdapter.SoundPlayer importPlayer(Activity activity) {
        RecyclerView list = activity.findViewById(R.id.recycler_list);
        return ((SoundPlayingAdapter<?>) list.getAdapter()).soundPlayer;
    }

    private static void click(View view) {
        UIHelper.lastClickTime = 0;
        assertTrue(view.performClick());
    }

    private static void writeSilentWav(Path audio) throws IOException {
        int sampleRate = 8000;
        int bytesPerSample = Short.BYTES;
        int pcmSize = sampleRate * bytesPerSample * 4;
        ByteBuffer wav = ByteBuffer.allocate(44 + pcmSize).order(ByteOrder.LITTLE_ENDIAN);
        wav.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + pcmSize);
        wav.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
        wav.putShort((short) 1).putShort((short) 1);
        wav.putInt(sampleRate).putInt(sampleRate * bytesPerSample);
        wav.putShort((short) bytesPerSample).putShort((short) Short.SIZE);
        wav.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(pcmSize);
        Files.write(audio, wav.array());
    }

    private static MediaPlayer mediaPlayer(Field field, SoundPlayingAdapter.SoundPlayer player) {
        try {
            return (MediaPlayer) field.get(player);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    private static class SampleAdapter
            extends SoundPlayingAdapter<SoundPlayingAdapter.SoundlessViewHolder> {
        private final Path audio;
        private final List<ProjectResourceBean> rows;

        SampleAdapter(FragmentActivity activity, Path audio) {
            super(activity);
            this.audio = audio;
            rows =
                    List.of(
                            new ProjectResourceBean(
                                    ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                                    "first",
                                    audio.toString()),
                            new ProjectResourceBean(
                                    ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                                    "second",
                                    audio.toString()));
        }

        @Override
        protected Path getAudio(int position) {
            return audio;
        }

        @Override
        protected ProjectResourceBean getData(int position) {
            return rows.get(position);
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        @NonNull
        @Override
        public SoundlessViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new SoundlessViewHolder(new View(parent.getContext()));
        }

        @Override
        public void onBindViewHolder(@NonNull SoundlessViewHolder holder, int position) {}
    }
}
