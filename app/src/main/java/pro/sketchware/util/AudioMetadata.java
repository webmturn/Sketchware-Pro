package pro.sketchware.util;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class AudioMetadata {
    public static final int PROGRESS_UPDATE_MS = 100;
    public static final AudioAttributes MEDIA_PLAYER_AUDIO_ATTRIBUTES =
            new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();

    private static final ExecutorService metadataExecutor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final int durationInMs;
    private final byte[] embeddedPicture;

    private AudioMetadata(int durationInMs, byte[] embeddedPicture) {
        this.durationInMs = durationInMs;
        this.embeddedPicture = embeddedPicture;
    }

    private static AudioMetadata read(Consumer<MediaMetadataRetriever> source) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            source.accept(retriever);
            String duration =
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            int durationInMs = duration == null ? 0 : Integer.parseInt(duration);
            return new AudioMetadata(durationInMs, retriever.getEmbeddedPicture());
        } catch (RuntimeException e) {
            // MediaMetadataRetriever also throws plain RuntimeException for corrupt audio.
            LogUtil.e("AudioMetadata", "Cannot read audio metadata", e);
            return new AudioMetadata(0, null);
        } finally {
            try {
                retriever.release();
            } catch (IOException e) {
                LogUtil.e("AudioMetadata", "Failed to release media metadata retriever", e);
            }
        }
    }

    public static void fromPathAsync(Path audio, Consumer<AudioMetadata> callback) {
        readAsync(retriever -> retriever.setDataSource(audio.toString()), callback);
    }

    public static void fromUriAsync(Context context, Uri audio, Consumer<AudioMetadata> callback) {
        readAsync(retriever -> retriever.setDataSource(context, audio), callback);
    }

    private static void readAsync(
            Consumer<MediaMetadataRetriever> source, Consumer<AudioMetadata> callback) {
        metadataExecutor.execute(
                () -> {
                    AudioMetadata metadata = read(source);
                    mainHandler.post(() -> callback.accept(metadata));
                });
    }

    public int getDurationInMs() {
        return durationInMs;
    }

    public boolean hasEmbeddedPicture() {
        return embeddedPicture != null;
    }

    public byte[] getEmbeddedPicture() {
        return embeddedPicture;
    }

    public static String formatTime(int milliseconds) {
        return formatTime(milliseconds, "%d:%02d");
    }

    public static String formatTime(int milliseconds, String pattern) {
        long seconds = TimeUnit.MILLISECONDS.toSeconds(milliseconds);
        return String.format(Locale.US, pattern, seconds / 60, seconds % 60);
    }
}
