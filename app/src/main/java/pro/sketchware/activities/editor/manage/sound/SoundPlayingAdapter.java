package pro.sketchware.activities.editor.manage.sound;

import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.RecyclerView;
import java.io.IOException;
import java.nio.file.Path;
import pro.sketchware.R;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.util.AudioMetadata;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.SketchwareUtil;

public abstract class SoundPlayingAdapter<VH extends SoundPlayingAdapter.ViewHolder>
        extends RecyclerView.Adapter<VH> {
    protected final SoundPlayer soundPlayer;
    private RecyclerView recyclerView;

    public SoundPlayingAdapter(FragmentActivity activity) {
        super();
        soundPlayer = new SoundPlayer(activity, this);
    }

    protected abstract ProjectResourceBean getData(int position);

    protected abstract Path getAudio(int position);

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

    public abstract static class ViewHolder extends RecyclerView.ViewHolder {
        public ViewHolder(@NonNull View itemView) {
            super(itemView);
        }

        protected abstract TextView getCurrentPosition();

        protected abstract ProgressBar getPlaybackProgress();
    }

    public static class SoundlessViewHolder extends ViewHolder {
        public SoundlessViewHolder(@NonNull View itemView) {
            super(itemView);
        }

        @Override
        protected TextView getCurrentPosition() {
            return null;
        }

        @Override
        protected ProgressBar getPlaybackProgress() {
            return null;
        }
    }

    public static class SoundPlayer {
        private static final int PROGRESS_UPDATE_MS = 100;

        private final SoundPlayingAdapter<?> adapter;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Runnable progressUpdate = this::updateProgress;
        private MediaPlayer mediaPlayer;
        private int nowPlayingPosition = -1;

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
            mediaPlayer.setOnCompletionListener(
                    player -> {
                        if (player == mediaPlayer) stopPlayback();
                    });
            Path audio = adapter.getAudio(position);
            try {
                mediaPlayer.setDataSource(audio.toString());
                mediaPlayer.prepare();
                mediaPlayer.start();
                scheduleProgress();
                adapter.onPlaybackChanged(position);
            } catch (IOException e) {
                stopPlayback();
                LogUtil.e("SoundPlayer", "Failed to play Sound " + audio, e);
                SketchwareUtil.toastError(
                        String.format(Helper.getResString(R.string.error_play_sound), e));
            }
        }

        public void stopPlayback() {
            handler.removeCallbacks(progressUpdate);
            int previousPosition = nowPlayingPosition;
            nowPlayingPosition = -1;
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
            handler.postDelayed(progressUpdate, PROGRESS_UPDATE_MS);
        }

        private void updateProgress() {
            if (!isPlaying()) return;
            ViewHolder holder = adapter.getViewHolder(nowPlayingPosition);
            if (holder == null || holder.getCurrentPosition() == null) return;
            int milliseconds = mediaPlayer.getCurrentPosition();
            int seconds = milliseconds / 1000;
            holder.getCurrentPosition()
                    .setText(String.format("%d:%02d", seconds / 60, seconds % 60));
            holder.getPlaybackProgress().setProgress(milliseconds / 100);
            handler.postDelayed(progressUpdate, PROGRESS_UPDATE_MS);
        }
    }
}
