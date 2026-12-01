package pro.sketchware.activities.editor.manage.sound;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.media.MediaPlayer;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.activities.settings.AppSettings;
import pro.sketchware.beans.ProjectResourceBean;

@RunWith(AndroidJUnit4.class)
public class SoundPlayingAdapterTest {
    @Test
    public void switchingFromPausedSoundAndDetachingReleaseThePlayers() throws Exception {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Path audio = Files.createTempFile(context.getCacheDir().toPath(), "sound-preview-", ".wav");
        try {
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
