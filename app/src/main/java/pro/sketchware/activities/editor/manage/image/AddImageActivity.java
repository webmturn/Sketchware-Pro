package pro.sketchware.activities.editor.manage.image;

import android.content.Intent;
import android.os.Bundle;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.activities.editor.manage.CollectionDialogs;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.ImageCollectionManager;

public class AddImageActivity extends BaseDialogActivity {
    private ImagePicker picker;
    private String projectId;
    private ProjectResourceBean editTarget;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        var intent = getIntent();
        projectId = intent.getStringExtra("sc_id");
        editTarget = intent.getParcelableExtra("edit_target");
        picker = new ImagePicker(this, ImagePicker.Mode.PROJECT, editTarget);
        dialogOkButton.setOnClickListener(view -> save());
    }

    private void save() {
        var images = picker.selectedImages();
        if (images == null) return;
        Intent result = new Intent().putExtra("sc_id", projectId);
        if (editTarget != null) {
            var image = images.get(0);
            image.isEdited = true;
            image.isNew = editTarget.isNew;
            result.putExtra("image", image);
        } else {
            result.putParcelableArrayListExtra("images", images);
        }
        if (!picker.addToCollection()) {
            finishWithResult(result);
            return;
        }
        CollectionDialogs.saveResourceChange(
                this,
                () -> ImageCollectionManager.getInstance().addResources(projectId, images, true),
                () -> finishWithResult(result));
    }

    private void finishWithResult(Intent result) {
        setResult(RESULT_OK, result);
        finish();
    }
}
