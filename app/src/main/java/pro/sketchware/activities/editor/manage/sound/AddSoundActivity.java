package pro.sketchware.activities.editor.manage.sound;

import android.app.Activity;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Optional;
import java.util.Timer;
import java.util.TimerTask;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.exception.CompileException;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.SoundCollectionManager;
import pro.sketchware.core.validation.ResourceNameValidator;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.SketchwareUtil;

public class AddSoundActivity extends BaseDialogActivity implements View.OnClickListener {
    private ActivityResultLauncher<Intent> soundPickerLauncher;

    private CheckBox addToCollection;
    private TextInputEditText soundName;
    private TextView nowPlayingFilename;
    private TextView nowPlayingProgress;
    private TextView nowPlayingTotalDuration;
    private ImageView albumCover;
    private ImageView playPause;
    private MediaPlayer nowPlayingPlayer;
    private TimerTask nowPlayingProgressUpdater;
    private SeekBar nowPlayingProgressBar;
    private ResourceNameValidator soundNameValidator;
    private String sc_id;
    private String soundsDirectory;
    private MaterialCardView nowPlayingContainer;
    private LinearLayout guide;
    private MaterialCardView selectFile;
    private Timer timer = new Timer();
    private Uri soundUri = null;
    private boolean isSoundPlayable = false;
    private boolean editingSound = false;

    @Override
    public void finish() {
        if (timer != null) {
            timer.cancel();
        }
        if (nowPlayingPlayer != null) {
            if (nowPlayingPlayer.isPlaying()) {
                nowPlayingPlayer.stop();
            }
            nowPlayingPlayer.release();
            nowPlayingPlayer = null;
        }
        super.finish();
    }

    private void pickSound() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("audio/*");
        soundPickerLauncher.launch(
                Intent.createChooser(intent, Helper.getResString(R.string.common_word_choose)));
    }

    private void playOrPause() {
        if (nowPlayingPlayer.isPlaying()) {
            pauseNowPlaying();
        } else {
            nowPlayingPlayer.start();
            startNowPlayingProgressUpdater();
            playPause.setImageResource(R.drawable.ic_mtrl_circle_pause);
        }
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();

        if (id == R.id.common_dialog_cancel_button) {
            finish();
        } else if (id == R.id.common_dialog_ok_button) {
            saveSound();
        } else if (id == R.id.play) {
            playOrPause();
        } else if (id == R.id.select_file) {
            selectFile.setEnabled(false);
            pickSound();
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        soundPickerLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (selectFile != null) {
                                selectFile.setEnabled(true);
                                Uri intentData;
                                if (result.getResultCode() == Activity.RESULT_OK
                                        && result.getData() != null
                                        && (intentData = result.getData().getData()) != null) {
                                    playSound(intentData);
                                }
                            }
                        });
        setContentView(R.layout.manage_sound_add);
        setDialogTitle(Helper.getResString(R.string.design_manager_sound_title_add_sound));
        setOkButtonText(Helper.getResString(R.string.common_word_save));
        setCancelButtonText(Helper.getResString(R.string.common_word_cancel));

        Intent intent = getIntent();
        ArrayList<String> existingSoundNames = intent.getStringArrayListExtra("sound_names");
        sc_id = intent.getStringExtra("sc_id");
        soundsDirectory = intent.getStringExtra("dir_path");
        if ((soundsDirectory == null || soundsDirectory.isEmpty())
                && sc_id != null
                && !sc_id.isEmpty()) {
            soundsDirectory = ProjectDataManager.getResourceManager(sc_id).getSoundDirPath();
        }
        int requestCode = intent.getIntExtra("request_code", -1);
        nowPlayingFilename = findViewById(R.id.file_name);
        nowPlayingProgress = findViewById(R.id.current_time);
        nowPlayingTotalDuration = findViewById(R.id.file_length);
        nowPlayingContainer = findViewById(R.id.layout_control);
        guide = findViewById(R.id.layout_guide);
        addToCollection = findViewById(R.id.chk_collection);
        selectFile = findViewById(R.id.select_file);
        playPause = findViewById(R.id.play);
        albumCover = findViewById(R.id.img_album);
        nowPlayingProgressBar = findViewById(R.id.seek);
        nowPlayingContainer.setVisibility(View.GONE);
        TextInputLayout soundInputLayout = findViewById(R.id.ti_input);
        soundName = findViewById(R.id.ed_input);
        soundNameValidator =
                new ResourceNameValidator(
                        this,
                        soundInputLayout,
                        BlockConstants.RESERVED_KEYWORDS,
                        existingSoundNames);
        playPause.setEnabled(false);
        playPause.setOnClickListener(this);
        nowPlayingProgressBar.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(
                            SeekBar seekBar, int progress, boolean fromUser) {}

                    @Override
                    public void onStartTrackingTouch(SeekBar seekBar) {
                        if (nowPlayingPlayer != null
                                && nowPlayingPlayer.isPlaying()
                                && timer != null) {
                            timer.cancel();
                        }
                    }

                    @Override
                    public void onStopTrackingTouch(SeekBar seekBar) {
                        if (nowPlayingPlayer != null) {
                            nowPlayingPlayer.seekTo(seekBar.getProgress() * 100);
                            if (nowPlayingPlayer.isPlaying()) {
                                startNowPlayingProgressUpdater();
                            }
                        } else {
                            seekBar.setProgress(0);
                        }
                    }
                });
        selectFile.setOnClickListener(this);
        dialogOkButton.setOnClickListener(this);
        dialogCancelButton.setOnClickListener(this);
        if (requestCode == 270) {
            setDialogTitle(Helper.getResString(R.string.design_manager_sound_title_edit_sound));
            ProjectResourceBean projectResourceBean = intent.getParcelableExtra("project_resource");
            soundNameValidator =
                    new ResourceNameValidator(
                            this,
                            soundInputLayout,
                            BlockConstants.RESERVED_KEYWORDS,
                            new ArrayList<>());
            soundName.setText(projectResourceBean.resName);
            soundName.setEnabled(false);
            addToCollection.setEnabled(false);
            String soundPath;
            if (projectResourceBean.isNew) {
                soundPath = projectResourceBean.resFullName;
            } else {
                soundPath = getSoundFilePath(projectResourceBean);
            }
            editingSound = true;
            playSound(Uri.fromFile(new File(soundPath)));
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        pauseNowPlaying();
    }

    private void saveSound() {
        if (isSoundValid(soundNameValidator)) {
            String soundName = Helper.getText(this.soundName);

            SketchwareUtil.copySafDocumentToTempFile(
                    soundUri,
                    this,
                    FileUtil.getFileExtension(getFilenameOfPickedFile(soundUri)),
                    tempFile -> {
                        String soundFilePath = tempFile.getAbsolutePath();
                        ProjectResourceBean projectResourceBean =
                                new ProjectResourceBean(
                                        ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                                        soundName,
                                        soundFilePath);
                        projectResourceBean.savedPos = 1;
                        projectResourceBean.isNew = true;
                        if (addToCollection.isChecked()) {
                            try {
                                SoundCollectionManager.getInstance()
                                        .addResource(sc_id, projectResourceBean);
                            } catch (Exception e) {
                                // The bytecode is lying. Checked exceptions suck.
                                //noinspection ConstantConditions
                                if (e instanceof CompileException) {
                                    String message = e.getMessage();

                                    switch (message) {
                                        case "duplicate_name":
                                            SketchToast.warning(
                                                            this,
                                                            Helper.getResString(
                                                                    R.string
                                                                            .collection_duplicated_name),
                                                            1)
                                                    .show();
                                            break;

                                        case "file_no_exist":
                                            SketchToast.warning(
                                                            this,
                                                            Helper.getResString(
                                                                    R.string
                                                                            .collection_no_exist_file),
                                                            1)
                                                    .show();
                                            break;

                                        case "fail_to_copy":
                                            SketchToast.warning(
                                                            this,
                                                            Helper.getResString(
                                                                    R.string
                                                                            .collection_failed_to_copy),
                                                            1)
                                                    .show();
                                            break;

                                        default:
                                    }
                                } else {
                                    throw new RuntimeException(e);
                                }
                            }
                        } else {
                            Intent intent = new Intent();
                            intent.putExtra("project_resource", projectResourceBean);
                            setResult(Activity.RESULT_OK, intent);
                            finish();
                        }
                    },
                    e -> {
                        SketchwareUtil.toastError(
                                String.format(
                                        Helper.getResString(R.string.error_load_sound),
                                        e.getMessage()));
                        LogUtil.e("AddSoundActivity", "Failed to load sound", e);
                    });
        }
    }

    private void pauseNowPlaying() {
        if (nowPlayingPlayer != null && nowPlayingPlayer.isPlaying()) {
            timer.cancel();
            nowPlayingPlayer.pause();
            playPause.setImageResource(R.drawable.ic_mtrl_circle_play);
        }
    }

    private void startNowPlayingProgressUpdater() {
        timer = new Timer();
        nowPlayingProgressUpdater =
                new TimerTask() {
                    @Override
                    public void run() {
                        runOnUiThread(
                                () -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    if (nowPlayingPlayer == null) {
                                        timer.cancel();
                                    } else {
                                        int currentPosition =
                                                nowPlayingPlayer.getCurrentPosition() / 1000;
                                        nowPlayingProgress.setText(
                                                String.format(
                                                        "%d:%02d",
                                                        currentPosition / 60,
                                                        currentPosition % 60));
                                        nowPlayingProgressBar.setProgress(
                                                nowPlayingPlayer.getCurrentPosition() / 100);
                                    }
                                });
                    }
                };
        timer.schedule(nowPlayingProgressUpdater, 100L, 100L);
    }

    private String getSoundFilePath(ProjectResourceBean projectResourceBean) {
        String fullName = projectResourceBean.resFullName;
        int dotIdx = fullName.lastIndexOf(".");
        String substring = dotIdx >= 0 ? fullName.substring(dotIdx) : "";
        return soundsDirectory + File.separator + projectResourceBean.resName + substring;
    }

    private void playSound(Uri uri) {
        soundUri = uri;
        try {
            if (nowPlayingPlayer != null) {
                if (nowPlayingProgressUpdater != null) {
                    nowPlayingProgressUpdater.cancel();
                }
                if (nowPlayingPlayer.isPlaying()) {
                    nowPlayingPlayer.stop();
                }
            }
            nowPlayingPlayer = new MediaPlayer();
            nowPlayingPlayer.setAudioAttributes(
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build());
            nowPlayingPlayer.setOnPreparedListener(
                    mp -> {
                        playPause.setImageResource(R.drawable.ic_mtrl_circle_pause);
                        playPause.setEnabled(true);
                        nowPlayingProgressBar.setMax(mp.getDuration() / 100);
                        nowPlayingProgressBar.setProgress(0);

                        int duration = mp.getDuration() / 1000;
                        nowPlayingTotalDuration.setText(
                                String.format("%d:%02d", duration / 60, duration % 60));

                        nowPlayingFilename.setText(
                                editingSound
                                        ? soundUri.getLastPathSegment()
                                        : getFilenameOfPickedFile(soundUri));

                        mp.start();
                        startNowPlayingProgressUpdater();
                    });
            nowPlayingPlayer.setOnCompletionListener(
                    mp -> {
                        timer.cancel();
                        playPause.setImageResource(R.drawable.ic_mtrl_circle_play);
                        nowPlayingProgressBar.setProgress(0);
                        nowPlayingProgress.setText("0:00");
                    });
            nowPlayingPlayer.setDataSource(this, uri);
            nowPlayingPlayer.prepare();
            isSoundPlayable = true;
            setAlbumCover();
            nowPlayingContainer.setVisibility(View.VISIBLE);
            guide.setVisibility(View.GONE);
            if (soundName.getText() == null || soundName.getText().length() <= 0) {
                soundName.setText(
                        FileUtil.getFileNameNoExtension(getFilenameOfPickedFile(soundUri)));
            }
        } catch (Exception e) {
            isSoundPlayable = false;
            nowPlayingContainer.setVisibility(View.GONE);
            guide.setVisibility(View.VISIBLE);
            Log.e("AddSoundActivity", e.getMessage(), e);
        }
    }

    private void setAlbumCover() throws IOException {
        MediaMetadataRetriever mediaMetadataRetriever = new MediaMetadataRetriever();
        try {
            if (editingSound) {
                mediaMetadataRetriever.setDataSource(soundUri.getPath());
            } else {
                try (var pfd = getContentResolver().openFileDescriptor(soundUri, "r")) {
                    if (pfd != null) {
                        mediaMetadataRetriever.setDataSource(pfd.getFileDescriptor());
                    }
                }
            }
            if (mediaMetadataRetriever.getEmbeddedPicture() != null) {
                Glide.with(this)
                        .load(mediaMetadataRetriever.getEmbeddedPicture())
                        .centerCrop()
                        .into(albumCover);
            } else {
                Glide.with(this)
                        .load(R.drawable.default_album_art_200dp)
                        .centerCrop()
                        .into(albumCover);
            }
        } catch (IllegalArgumentException e) {
            Glide.with(this).load(R.drawable.default_album_art_200dp).centerCrop().into(albumCover);
        } finally {
            mediaMetadataRetriever.release();
        }
    }

    private boolean isSoundValid(ResourceNameValidator wb) {
        if (!wb.isValid()) {
            return false;
        }
        if (isSoundPlayable && soundUri != null) {
            return true;
        }
        selectFile.startAnimation(AnimationUtils.loadAnimation(this, R.anim.ani_1));
        return false;
    }

    private String getFilenameOfPickedFile(Uri input) {
        Optional<String> displayName = SketchwareUtil.getSafDocumentDisplayName(input);

        //noinspection SimplifyOptionalCallChains
        if (!displayName.isPresent()) return Helper.getResString(R.string.sound_unknown_filename);
        String name = displayName.get();

        if (name.contains(".")) {
            // Seems like that display name is a filename
            return name;
        } else {
            Optional<String> optionalFilenameExtension =
                    SketchwareUtil.doSingleStringContentQuery(
                            input, MediaStore.MediaColumns.MIME_TYPE);
            String filenameExtension;
            if (optionalFilenameExtension.isPresent()) {
                String[] mimeParts = optionalFilenameExtension.get().split("/");
                filenameExtension = mimeParts.length > 1 ? mimeParts[1] : "";
            } else {
                // Failed to find out filename extension :/
                filenameExtension = "";
            }

            return name + '.' + filenameExtension;
        }
    }
}
