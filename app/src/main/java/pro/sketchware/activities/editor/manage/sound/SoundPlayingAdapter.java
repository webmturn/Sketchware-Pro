package pro.sketchware.activities.editor.manage.sound;

import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import java.io.IOException;
import java.nio.file.Path;
import pro.sketchware.R;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.databinding.ManageSoundListItemBinding;
import pro.sketchware.util.AudioMetadata;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.SketchwareUtil;

public abstract class SoundPlayingAdapter<VH extends SoundPlayingAdapter.ViewHolder>
        extends RecyclerView.Adapter<VH> {
    protected final SoundPlayer soundPlayer;
    private final FragmentActivity activity;
    private RecyclerView recyclerView;

    public SoundPlayingAdapter(FragmentActivity activity) {
        this.activity = activity;
        soundPlayer = new SoundPlayer(activity, this);
    }

    protected abstract ProjectResourceBean getData(int position);

    protected abstract Path getAudio(int position);

    protected void bindSound(
            ViewHolder holder, ManageSoundListItemBinding row, int position, boolean deleting) {
        ProjectResourceBean sound = getData(position);
        Path audio = getAudio(position);
        row.tvSoundName.setText(sound.resName);
        row.imgPlay.setEnabled(!deleting);
        row.imgAlbum.setVisibility(deleting ? View.GONE : View.VISIBLE);
        row.tvCurrenttime.setText(AudioMetadata.formatTime(sound.curSoundPosition));
        row.tvEndtime.setText(AudioMetadata.formatTime(sound.totalSoundDuration));
        row.progPlaytime.setMax(sound.totalSoundDuration);
        row.progPlaytime.setProgress(sound.curSoundPosition);
        holder.soundRow = row;

        if (deleting || (holder.boundSound == sound && audio.equals(holder.audio))) return;
        holder.boundSound = sound;
        holder.audio = audio;
        Glide.with(activity).clear(row.imgAlbum);
        row.imgAlbum.setImageResource(R.drawable.default_album_art_200dp);
        row.imgAlbum.setBackgroundResource(R.drawable.bg_outline_album);
        AudioMetadata.fromPathAsync(
                audio,
                metadata -> {
                    if (activity.isDestroyed()
                            || holder.boundSound != sound
                            || !audio.equals(holder.audio)) return;
                    sound.totalSoundDuration = Math.max(0, metadata.getDurationInMs());
                    row.tvEndtime.setText(AudioMetadata.formatTime(sound.totalSoundDuration));
                    row.progPlaytime.setMax(sound.totalSoundDuration);
                    if (metadata.hasEmbeddedPicture()) {
                        row.imgAlbum.setBackground(null);
                        Glide.with(activity).load(metadata.getEmbeddedPicture()).into(row.imgAlbum);
                    }
                });
    }

    protected boolean isPlaying(int position) {
        return soundPlayer.getNowPlayingPosition() == position && soundPlayer.isPlaying();
    }

    @Override
    public void onViewRecycled(@NonNull VH holder) {
        ViewHolder row = holder;
        row.boundSound = null;
        row.audio = null;
        row.soundRow = null;
    }

    protected void onPlaybackChanged(int position) {
        notifyItemChanged(position);
    }

    private ViewHolder getViewHolder(int position) {
        if (recyclerView == null) return null;
        return recyclerView.findViewHolderForAdapterPosition(position) instanceof ViewHolder holder
                ? holder
                : null;
    }

    public void stopPlayback() {
        soundPlayer.stopPlayback();
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        this.recyclerView = recyclerView;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        if (recyclerView == this.recyclerView) {
            this.recyclerView = null;
            soundPlayer.stopPlayback();
        }
    }

    @Override
    public void onViewAttachedToWindow(@NonNull VH holder) {
        if (holder.getBindingAdapterPosition() == soundPlayer.getNowPlayingPosition()
                && soundPlayer.isPlaying()) {
            soundPlayer.scheduleProgress();
        }
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        private ManageSoundListItemBinding soundRow;
        private ProjectResourceBean boundSound;
        private Path audio;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
        }
    }

    public static class SoundPlayer {
        private final SoundPlayingAdapter<?> adapter;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Runnable progressUpdate = this::updateProgress;
        private MediaPlayer mediaPlayer;
        private int nowPlayingPosition = RecyclerView.NO_POSITION;

        public SoundPlayer(FragmentActivity context, SoundPlayingAdapter<?> adapter) {
            this.adapter = adapter;
            context.getLifecycle()
                    .addObserver(
                            new DefaultLifecycleObserver() {
                                @Override
                                public void onPause(@NonNull LifecycleOwner owner) {
                                    stopPlayback();
                                }
                            });
        }

        public int getNowPlayingPosition() {
            return nowPlayingPosition;
        }

        public void onPlayPressed(int position) {
            if (position < 0 || position >= adapter.getItemCount()) return;
            if (nowPlayingPosition == position) {
                if (mediaPlayer.isPlaying()) {
                    handler.removeCallbacks(progressUpdate);
                    mediaPlayer.pause();
                    adapter.getData(position).curSoundPosition = mediaPlayer.getCurrentPosition();
                } else {
                    mediaPlayer.start();
                    scheduleProgress();
                }
                adapter.onPlaybackChanged(position);
                return;
            }

            stopPlayback();
            nowPlayingPosition = position;
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setAudioAttributes(AudioMetadata.MEDIA_PLAYER_AUDIO_ATTRIBUTES);
            mediaPlayer.setOnErrorListener(
                    (player, what, extra) -> {
                        if (player == mediaPlayer) stopPlayback();
                        return true;
                    });
            mediaPlayer.setOnCompletionListener(
                    player -> {
                        if (player == mediaPlayer) stopPlayback();
                    });
            Path audio = adapter.getAudio(position);
            try {
                mediaPlayer.setDataSource(audio.toString());
                mediaPlayer.prepare();
                mediaPlayer.start();
            } catch (IOException
                    | IllegalArgumentException
                    | IllegalStateException
                    | SecurityException e) {
                stopPlayback();
                LogUtil.e("SoundPlayer", "Failed to play Sound " + audio, e);
                SketchwareUtil.toastError(
                        String.format(Helper.getResString(R.string.error_play_sound), e));
                return;
            }
            scheduleProgress();
            adapter.onPlaybackChanged(position);
        }

        public void stopPlayback() {
            handler.removeCallbacks(progressUpdate);
            int previousPosition = nowPlayingPosition;
            nowPlayingPosition = RecyclerView.NO_POSITION;
            if (mediaPlayer != null) {
                mediaPlayer.release();
                mediaPlayer = null;
            }
            if (previousPosition >= 0 && previousPosition < adapter.getItemCount()) {
                adapter.getData(previousPosition).curSoundPosition = 0;
                adapter.onPlaybackChanged(previousPosition);
            }
        }

        public boolean isPlaying() {
            return mediaPlayer != null && mediaPlayer.isPlaying();
        }

        private void scheduleProgress() {
            handler.removeCallbacks(progressUpdate);
            handler.postDelayed(progressUpdate, AudioMetadata.PROGRESS_UPDATE_MS);
        }

        private void updateProgress() {
            if (!isPlaying()) return;
            ViewHolder holder = adapter.getViewHolder(nowPlayingPosition);
            if (holder == null || holder.soundRow == null) return;
            int milliseconds = mediaPlayer.getCurrentPosition();
            holder.soundRow.tvCurrenttime.setText(AudioMetadata.formatTime(milliseconds));
            holder.soundRow.progPlaytime.setProgress(milliseconds);
            handler.postDelayed(progressUpdate, AudioMetadata.PROGRESS_UPDATE_MS);
        }
    }
}
