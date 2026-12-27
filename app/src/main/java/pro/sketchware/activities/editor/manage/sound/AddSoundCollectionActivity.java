package pro.sketchware.activities.editor.manage.sound;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.activities.editor.manage.CollectionDialogs;
import pro.sketchware.activities.editor.manage.MediaImport;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.exception.CompileException;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.SoundCollectionManager;
import pro.sketchware.core.validation.ResourceNameValidator;
import pro.sketchware.databinding.ManageSoundAddBinding;
import pro.sketchware.util.SketchwareUtil;

public class AddSoundCollectionActivity extends BaseDialogActivity {
    private ProjectResourceBean editTarget;
    private ResourceNameValidator nameValidator;
    private SoundPreview preview;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        var binding = ManageSoundAddBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        setDialogTitle(getString(R.string.design_manager_sound_title_add_sound));
        setOkButtonText(getString(R.string.common_word_save));
        setCancelButtonText(getString(R.string.common_word_cancel));
        binding.chkCollection.setVisibility(View.GONE);
        binding.tiInput.setHint(R.string.design_manager_sound_hint_enter_sound_name);

        Intent intent = getIntent();
        editTarget = intent.getParcelableExtra("edit_target");
        ArrayList<ProjectResourceBean> sounds = intent.getParcelableArrayListExtra("sounds");
        nameValidator =
                new ResourceNameValidator(
                        this,
                        binding.tiInput,
                        BlockConstants.RESERVED_KEYWORDS,
                        ResourceNameValidator.namesInUse(sounds),
                        editTarget == null ? null : editTarget.resName);
        preview =
                new SoundPreview(
                        this,
                        binding,
                        R.drawable.ic_play_circle_outline_black_36dp,
                        R.drawable.ic_pause_circle_outline_black_36dp,
                        "%02d : %02d");
        dialogCancelButton.setOnClickListener(view -> finish());
        dialogOkButton.setOnClickListener(view -> saveSound());

        if (editTarget != null) {
            setDialogTitle(getString(R.string.design_manager_sound_title_edit_sound_name));
            binding.edInput.setText(editTarget.resName);
            binding.selectFile.setEnabled(false);
            preview.load(
                    Uri.fromFile(SoundCollectionManager.getInstance().getResourceFile(editTarget)));
        }
    }

    private void saveSound() {
        if (!nameValidator.isValid()) return;
        String name = nameValidator.getText();
        if (editTarget != null) {
            CollectionDialogs.renameResource(
                    this, SoundCollectionManager.getInstance(), editTarget, name);
            return;
        }
        String projectId = getIntent().getStringExtra("sc_id");
        preview.copySelection(
                name,
                sound ->
                        CollectionDialogs.saveResourceChange(
                                this, () -> saveToCollection(projectId, sound), this::onAdded));
    }

    private void saveToCollection(String projectId, ProjectResourceBean sound)
            throws CompileException {
        try {
            SoundCollectionManager.getInstance().addResource(projectId, sound);
        } finally {
            MediaImport.discardPickerCopy(sound);
        }
    }

    private void onAdded() {
        SketchwareUtil.toast(getString(R.string.design_manager_message_add_complete));
        finish();
    }
}
