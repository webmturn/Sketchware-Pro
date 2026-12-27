package pro.sketchware.activities.editor.manage.sound;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import java.io.File;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.activities.editor.manage.CollectionDialogs;
import pro.sketchware.activities.editor.manage.MediaImport;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.exception.CompileException;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.SoundCollectionManager;
import pro.sketchware.core.validation.ResourceNameValidator;
import pro.sketchware.databinding.ManageSoundAddBinding;

public class AddSoundActivity extends BaseDialogActivity {
    private ManageSoundAddBinding binding;
    private ResourceNameValidator nameValidator;
    private SoundPreview preview;
    private String projectId;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        binding = ManageSoundAddBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        setDialogTitle(getString(R.string.design_manager_sound_title_add_sound));
        setOkButtonText(getString(R.string.common_word_save));
        setCancelButtonText(getString(R.string.common_word_cancel));

        Intent intent = getIntent();
        projectId = intent.getStringExtra("sc_id");
        ProjectResourceBean sound = intent.getParcelableExtra("project_resource");
        nameValidator =
                new ResourceNameValidator(
                        this,
                        binding.tiInput,
                        BlockConstants.RESERVED_KEYWORDS,
                        intent.getStringArrayListExtra("sound_names"),
                        sound == null ? null : sound.resName);
        preview =
                new SoundPreview(
                        this,
                        binding,
                        R.drawable.ic_mtrl_circle_play,
                        R.drawable.ic_mtrl_circle_pause,
                        "%d:%02d");
        dialogCancelButton.setOnClickListener(view -> finish());
        dialogOkButton.setOnClickListener(view -> saveSound());

        if (sound != null) {
            setDialogTitle(getString(R.string.design_manager_sound_title_edit_sound));
            binding.edInput.setText(sound.resName);
            binding.edInput.setEnabled(false);
            binding.chkCollection.setEnabled(false);
            String directory = intent.getStringExtra("dir_path");
            if (!sound.isNew
                    && (directory == null || directory.isEmpty())
                    && projectId != null
                    && !projectId.isEmpty()) {
                directory = ProjectDataManager.getResourceManager(projectId).getSoundDirPath();
            }
            File file =
                    sound.isNew
                            ? new File(sound.resFullName)
                            : new File(directory, sound.resFullName);
            preview.load(Uri.fromFile(file));
        }
    }

    private void saveSound() {
        if (!nameValidator.isValid()) return;
        String name = nameValidator.getText();
        boolean addToCollection = binding.chkCollection.isChecked();
        preview.copySelection(
                name,
                sound -> {
                    if (addToCollection) {
                        CollectionDialogs.saveResourceChange(
                                this, () -> saveToCollection(sound), () -> finishWithSound(sound));
                    } else {
                        finishWithSound(sound);
                    }
                });
    }

    private void saveToCollection(ProjectResourceBean sound) throws CompileException {
        try {
            SoundCollectionManager.getInstance().addResource(projectId, sound);
        } catch (CompileException | RuntimeException error) {
            MediaImport.discardPickerCopy(sound);
            throw error;
        }
    }

    private void finishWithSound(ProjectResourceBean sound) {
        setResult(RESULT_OK, new Intent().putExtra("project_resource", sound));
        finish();
    }
}
