package pro.sketchware.activities.editor.manage.image;

import android.os.Bundle;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.activities.editor.manage.CollectionDialogs;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.ImageCollectionManager;
import pro.sketchware.util.SketchToast;

public class AddImageCollectionActivity extends BaseDialogActivity {
    private ImagePicker picker;
    private ProjectResourceBean editTarget;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        var intent = getIntent();
        editTarget = intent.getParcelableExtra("edit_target");
        picker = new ImagePicker(this, ImagePicker.Mode.COLLECTION, editTarget);
        dialogOkButton.setOnClickListener(view -> save());
    }

    private void save() {
        var images = picker.selectedImages();
        if (images == null) return;
        String projectId = getIntent().getStringExtra("sc_id");
        var image = images.get(0);
        if (editTarget != null) {
            CollectionDialogs.renameResource(
                    this, ImageCollectionManager.getInstance(), editTarget, image.resName);
            return;
        }
        CollectionDialogs.saveResourceChange(
                this,
                () -> ImageCollectionManager.getInstance().addResource(projectId, image),
                () -> {
                    SketchToast.toast(
                                    this,
                                    R.string.design_manager_message_add_complete,
                                    SketchToast.TOAST_NORMAL)
                            .show();
                    finish();
                });
    }
}
