package pro.sketchware.activities.editor.manage.sound;

import android.content.ActivityNotFoundException;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.webkit.MimeTypeMap;
import android.widget.SeekBar;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import com.bumptech.glide.Glide;
import java.io.IOException;
import java.util.function.Consumer;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.databinding.ManageSoundAddBinding;
import pro.sketchware.util.AudioMetadata;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.SketchwareUtil;

final class SoundPreview implements DefaultLifecycleObserver, SeekBar.OnSeekBarChangeListener {
    private final BaseDialogActivity activity;
    private final ManageSoundAddBinding binding;
    private final int playIcon;
    private final int pauseIcon;
    private final String timeFormat;
    private final Runnable progress = this::updateProgress;
    private MediaPlayer player;
    private Uri source;
    private String extension;

    SoundPreview(
            BaseDialogActivity activity,
            ManageSoundAddBinding binding,
            int playIcon,
            int pauseIcon,
            String timeFormat) {
        this.activity = activity;
        this.binding = binding;
        this.playIcon = playIcon;
        this.pauseIcon = pauseIcon;
        this.timeFormat = timeFormat;
        activity.getLifecycle().addObserver(this);
        var picker =
                activity.registerForActivityResult(
                        new ActivityResultContracts.GetContent(),
                        uri -> {
                            binding.selectFile.setEnabled(true);
                            if (uri != null) load(uri);
                        });
        binding.selectFile.setOnClickListener(
                view -> {
                    view.setEnabled(false);
                    try {
                        picker.launch("audio/*");
                    } catch (ActivityNotFoundException e) {
                        view.setEnabled(true);
                        SketchwareUtil.toastError(
                                activity.getString(R.string.common_error_activity_not_found));
                    }
                });
        binding.play.setEnabled(false);
        binding.play.setOnClickListener(
                view -> {
                    if (source == null) return;
                    if (player.isPlaying()) pause();
                    else play();
                });
        binding.seek.setOnSeekBarChangeListener(this);
    }

    void load(Uri uri) {
        release();
        binding.layoutControl.setVisibility(View.GONE);
        binding.layoutGuide.setVisibility(View.VISIBLE);
        MediaPlayer next = new MediaPlayer();
        player = next;
        next.setAudioAttributes(AudioMetadata.MEDIA_PLAYER_AUDIO_ATTRIBUTES);
        next.setOnErrorListener(
                (mp, what, extra) -> {
                    if (player == mp) showLoadFailure();
                    return true;
                });
        next.setOnCompletionListener(
                mp -> {
                    if (player != mp) return;
                    binding.seek.removeCallbacks(progress);
                    binding.play.setImageResource(playIcon);
                    displayPosition(0);
                });
        try {
            next.setDataSource(activity, uri);
            String name = fileName(uri);
            next.setOnPreparedListener(
                    mp -> {
                        if (player == mp) showSound(uri, name);
                    });
            next.prepareAsync();
        } catch (IOException
                | IllegalArgumentException
                | IllegalStateException
                | SecurityException e) {
            LogUtil.e("SoundPreview", "Cannot load sound", e);
            showLoadFailure();
        }
    }

    private void showLoadFailure() {
        release();
        binding.layoutControl.setVisibility(View.GONE);
        binding.layoutGuide.setVisibility(View.VISIBLE);
        SketchwareUtil.toastError(activity.getString(R.string.error_invalid_file));
    }

    private void showSound(Uri uri, String name) {
        source = uri;
        extension = FileUtil.getFileExtension(name);
        binding.fileName.setText(name);
        if (binding.edInput.length() == 0) {
            binding.edInput.setText(FileUtil.getFileNameNoExtension(name));
        }
        binding.play.setEnabled(true);
        binding.play.setImageResource(playIcon);
        int duration = player.getDuration();
        binding.seek.setMax(duration);
        displayPosition(0);
        binding.fileLength.setText(AudioMetadata.formatTime(duration, timeFormat));
        binding.layoutControl.setVisibility(View.VISIBLE);
        binding.layoutGuide.setVisibility(View.GONE);
        Glide.with(activity).clear(binding.imgAlbum);
        binding.imgAlbum.setImageResource(R.drawable.default_album_art_200dp);
        AudioMetadata.fromUriAsync(
                activity.getApplicationContext(),
                uri,
                metadata -> {
                    if (uri.equals(source) && metadata.hasEmbeddedPicture()) {
                        Glide.with(activity)
                                .load(metadata.getEmbeddedPicture())
                                .centerCrop()
                                .into(binding.imgAlbum);
                    }
                });
        if (activity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) play();
    }

    private String fileName(Uri uri) {
        if ("file".equals(uri.getScheme())) return uri.getLastPathSegment();
        String name =
                SketchwareUtil.getSafDocumentDisplayName(uri)
                        .orElseGet(() -> activity.getString(R.string.sound_unknown_filename));
        if (!FileUtil.getFileExtension(name).isEmpty()) return name;
        String type = activity.getContentResolver().getType(uri);
        String suffix = MimeTypeMap.getSingleton().getExtensionFromMimeType(type);
        return suffix == null ? name : name + "." + suffix;
    }

    void copySelection(String name, Consumer<ProjectResourceBean> onCopied) {
        if (source == null) {
            binding.selectFile.startAnimation(AnimationUtils.loadAnimation(activity, R.anim.ani_1));
            return;
        }
        setSaving(true);
        SketchwareUtil.copySafDocumentToTempFile(
                source,
                activity,
                extension,
                file -> {
                    setSaving(false);
                    onCopied.accept(ProjectResourceBean.fromStorage(name, file.getAbsolutePath()));
                },
                error -> {
                    setSaving(false);
                    SketchwareUtil.toastError(
                            activity.getString(R.string.error_load_sound, error.getMessage()));
                    LogUtil.e("SoundPreview", "Failed to copy sound", error);
                });
    }

    private void setSaving(boolean saving) {
        activity.dialogOkButton.setEnabled(!saving);
        binding.selectFile.setEnabled(!saving);
    }

    private void play() {
        player.start();
        binding.play.setImageResource(pauseIcon);
        updateProgress();
    }

    private void pause() {
        binding.seek.removeCallbacks(progress);
        if (source != null && player.isPlaying()) player.pause();
        binding.play.setImageResource(playIcon);
    }

    private void displayPosition(int milliseconds) {
        binding.seek.setProgress(milliseconds);
        binding.currentTime.setText(AudioMetadata.formatTime(milliseconds, timeFormat));
    }

    private void updateProgress() {
        if (player == null || !player.isPlaying()) return;
        displayPosition(player.getCurrentPosition());
        binding.seek.postDelayed(progress, AudioMetadata.PROGRESS_UPDATE_MS);
    }

    @Override
    public void onStartTrackingTouch(SeekBar bar) {
        bar.removeCallbacks(progress);
    }

    @Override
    public void onProgressChanged(SeekBar bar, int position, boolean fromUser) {
        if (fromUser) binding.currentTime.setText(AudioMetadata.formatTime(position, timeFormat));
    }

    @Override
    public void onStopTrackingTouch(SeekBar bar) {
        if (source == null) return;
        player.seekTo(bar.getProgress());
        if (player.isPlaying()) bar.postDelayed(progress, AudioMetadata.PROGRESS_UPDATE_MS);
    }

    @Override
    public void onPause(@NonNull LifecycleOwner owner) {
        pause();
    }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        release();
    }

    private void release() {
        binding.seek.removeCallbacks(progress);
        binding.play.setEnabled(false);
        source = null;
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
