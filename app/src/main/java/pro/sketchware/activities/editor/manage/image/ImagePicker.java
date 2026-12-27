package pro.sketchware.activities.editor.manage.image;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.view.animation.AnimationUtils;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import java.io.IOException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.ImageCollectionManager;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.validation.ResourceNameValidator;
import pro.sketchware.databinding.ManageImageAddBinding;
import pro.sketchware.graphics.BitmapUtil;
import pro.sketchware.graphics.SvgConverter;
import pro.sketchware.graphics.SvgUtils;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.io.UriPathResolver;

final class ImagePicker {
    private static final int PREVIEW_SIZE_PX = 1024;
    private static final int QUARTER_TURN = 90;

    private static final String STATE_KEY = "image_picker";

    enum Mode {
        PROJECT,
        COLLECTION
    }

    private final BaseDialogActivity activity;
    private final ManageImageAddBinding views;
    private final ResourceNameValidator name;
    private final ImageThumbnails thumbnails;
    private final ActivityResultLauncher<Intent> launcher;
    private final boolean allowMultiple;
    private List<ProjectResourceBean> selection = List.of();
    private ArrayList<Uri> pending;
    private String previewPath;
    private Bitmap source;

    ImagePicker(BaseDialogActivity activity, Mode mode, ProjectResourceBean editTarget) {
        boolean project = mode == Mode.PROJECT;
        allowMultiple = project && editTarget == null;
        this.activity = activity;
        thumbnails = new ImageThumbnails(activity);
        views = ManageImageAddBinding.inflate(activity.getLayoutInflater());
        activity.setContentView(views.getRoot());
        activity.setDialogTitle(activity.getString(R.string.design_manager_image_title_add_image));
        activity.setOkButtonText(activity.getString(R.string.common_word_save));
        activity.dialogCancelButton.setOnClickListener(v -> activity.finish());
        views.tvAddPhoto.setText(R.string.design_manager_image_title_add_image);
        views.edInput.getEditText().setPrivateImeOptions("defaultInputmode=english;");
        views.edInput.setHint(
                activity.getString(R.string.design_manager_image_hint_enter_image_name));
        ArrayList<ProjectResourceBean> images =
                activity.getIntent().getParcelableArrayListExtra("images");
        name =
                new ResourceNameValidator(
                        activity,
                        views.edInput.getTextInputLayout(),
                        BlockConstants.RESERVED_KEYWORDS,
                        ResourceNameValidator.namesInUse(images, mode == Mode.COLLECTION),
                        editTarget == null ? null : editTarget.resName);
        launcher =
                activity.registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            views.imgSelected.setEnabled(true);
                            if (result.getResultCode() == Activity.RESULT_OK
                                    && result.getData() != null) {
                                pickResult(result.getData());
                            }
                        });
        views.imgSelected.setOnClickListener(v -> pick());
        views.imgHorizontal.setOnClickListener(v -> flip(true));
        views.imgVertical.setOnClickListener(v -> flip(false));
        views.imgRotate.setOnClickListener(
                v -> {
                    var image = selection.get(0);
                    image.rotate = (image.rotate + QUARTER_TURN) % 360;
                    render();
                });

        configureEditor(project, editTarget);
        restoreSelection(project, editTarget);
    }

    private void configureEditor(boolean project, ProjectResourceBean editTarget) {
        if (project) views.chkCollection.setText(R.string.design_manager_title_add_to_collection);
        else views.chkCollection.setVisibility(View.GONE);
        if (editTarget != null) {
            activity.setDialogTitle(
                    activity.getString(
                            project
                                    ? R.string.design_manager_image_title_edit_image
                                    : R.string.design_manager_image_title_edit_image_name));
            views.edInput.getEditText().setText(editTarget.resName);
            views.edInput.getEditText().setEnabled(!project);
            views.imgSelected.setClickable(project);
            views.chkCollection.setEnabled(false);
        }
    }

    private void restoreSelection(boolean project, ProjectResourceBean editTarget) {
        var registry = activity.getSavedStateRegistry();
        registry.registerSavedStateProvider(STATE_KEY, this::saveState);
        Bundle state = registry.consumeRestoredStateForKey(STATE_KEY);
        if (state != null) {
            pending = state.getParcelableArrayList("pending");
            selection = state.getParcelableArrayList("images");
            previewPath = state.getString("preview_path");
        }
        if (pending != null) {
            loadSelection(pending);
        } else if (!selection.isEmpty()) {
            loadPreview();
        } else if (editTarget != null) {
            selection = List.of(editTarget);
            previewPath =
                    project
                            ? projectPath(editTarget)
                            : ImageCollectionManager.getInstance()
                                    .getResourceFile(editTarget)
                                    .getPath();
            loadPreview();
        }
    }

    private String projectPath(ProjectResourceBean image) {
        var intent = activity.getIntent();
        String directory = intent.getStringExtra("dir_path");
        String projectId = intent.getStringExtra("sc_id");
        if ((directory == null || directory.isEmpty())
                && projectId != null
                && !projectId.isEmpty()) {
            directory = ProjectDataManager.getResourceManager(projectId).getImageDirPath();
        }
        return image.imageSourcePath(directory);
    }

    private Bundle saveState() {
        var state = new Bundle();
        state.putParcelableArrayList("images", new ArrayList<>(selection));
        state.putString("preview_path", previewPath);
        state.putParcelableArrayList("pending", pending);
        return state;
    }

    boolean addToCollection() {
        return views.chkCollection.isChecked();
    }

    private void pick() {
        var request = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        request.setType("image/*");
        if (allowMultiple) request.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            views.imgSelected.setEnabled(false);
            launcher.launch(
                    Intent.createChooser(request, activity.getString(R.string.common_word_choose)));
        } catch (ActivityNotFoundException e) {
            views.imgSelected.setEnabled(true);
            SketchToast.warning(
                            activity,
                            activity.getString(R.string.common_error_activity_not_found),
                            SketchToast.TOAST_NORMAL)
                    .show();
        }
    }

    private void pickResult(Intent data) {
        var clips = data.getClipData();
        var uris = new ArrayList<Uri>();
        if (clips == null || clips.getItemCount() == 0) {
            uris.add(data.getData());
        } else if (allowMultiple) {
            for (int i = 0; i < clips.getItemCount(); i++) uris.add(clips.getItemAt(i).getUri());
        } else {
            uris.add(clips.getItemAt(0).getUri());
        }
        loadSelection(uris);
    }

    private void loadSelection(ArrayList<Uri> uris) {
        pending = uris;
        setLoading(true);
        BackgroundTasks.callIoIfAlive(
                TaskHost.of(activity),
                "Read selected images",
                () -> readImages(uris),
                picked -> {
                    pending = null;
                    selection = picked.images;
                    previewPath = selection.get(0).resFullName;
                    show(picked.preview);
                },
                error -> {
                    pending = null;
                    showInvalidFile();
                    if (!selection.isEmpty() && source == null) loadPreview();
                    else setLoading(false);
                });
    }

    private PickedImages readImages(List<Uri> uris) throws IOException {
        if (uris.isEmpty()) throw new IOException("No images selected");
        var images = new ArrayList<ProjectResourceBean>(uris.size());
        Bitmap preview = null;
        for (Uri uri : uris) {
            String path = uri == null ? null : UriPathResolver.resolve(activity, uri);
            if (path == null) throw new IOException("Missing image");
            var image = ProjectResourceBean.fromStorage("", path);
            if (image.isSvg()) {
                SvgConverter.vectorXml(Paths.get(path));
            } else if (path.endsWith(".xml")) {
                throw new IOException("Expected an image, got XML");
            } else if (images.isEmpty()) {
                preview = decodePreview(path);
            } else {
                // Validate the rest of the batch without retaining full-sized bitmaps.
                Bitmap sample = BitmapUtil.decodeSampledBitmap(path, 1, 1);
                if (sample == null) throw new IOException("Cannot decode " + path);
                sample.recycle();
            }
            images.add(image);
        }
        return new PickedImages(images, preview);
    }

    private record PickedImages(List<ProjectResourceBean> images, Bitmap preview) {}

    private void loadPreview() {
        if (ProjectResourceBean.isVectorImage(previewPath)) {
            show(null);
            return;
        }
        setLoading(true);
        var path = previewPath;
        BackgroundTasks.callIoIfAlive(
                TaskHost.of(activity),
                "Preview image",
                () -> decodePreview(path),
                bitmap -> {
                    // A picker result can arrive while the previous preview is being restored.
                    if (pending == null && path.equals(previewPath)) show(bitmap);
                },
                error -> {
                    if (pending != null || !path.equals(previewPath)) return;
                    if (views.imgSelected.isClickable()) {
                        selection = List.of();
                        previewPath = null;
                    }
                    setLoading(false);
                    showInvalidFile();
                });
    }

    private static Bitmap decodePreview(String path) throws IOException {
        Bitmap bitmap = BitmapUtil.decodeUprightBitmap(path, PREVIEW_SIZE_PX);
        if (bitmap == null) throw new IOException("Cannot decode " + path);
        return bitmap;
    }

    private void setLoading(boolean loading) {
        activity.dialogOkButton.setEnabled(!loading);
        views.imgSelected.setEnabled(!loading);
        if (loading) activity.showLoadingDialog();
        else activity.dismissLoadingDialog();
    }

    private void showInvalidFile() {
        SketchToast.warning(
                        activity,
                        activity.getString(R.string.error_invalid_file),
                        SketchToast.TOAST_NORMAL)
                .show();
    }

    private void show(Bitmap bitmap) {
        setLoading(false);
        source = bitmap;
        var input = views.edInput.getEditText();
        if (input.length() == 0) {
            var first = selection.get(0);
            String base = FileUtil.getFileNameNoExtension(first.resFullName);
            input.setText(first.isNinePatch() ? FileUtil.getFileNameNoExtension(base) : base);
        }
        views.tvAddPhoto.setVisibility(View.GONE);
        views.tvDesc.setVisibility(View.INVISIBLE);
        boolean multiple = selection.size() > 1;
        name.setNumberedCount(multiple ? selection.size() : 0);
        views.layoutImgInform.setVisibility(multiple ? View.VISIBLE : View.GONE);
        if (multiple) {
            views.tvImgcnt.setVisibility(View.VISIBLE);
            views.tvImgcnt.setText(
                    activity.getString(R.string.images_additional_count, selection.size() - 1));
        }
        boolean editable = !multiple && bitmap != null && views.imgSelected.isClickable();
        views.layoutImgModify.setVisibility(editable ? View.VISIBLE : View.GONE);
        if (bitmap == null) {
            thumbnails.load(views.imgSelected, previewPath);
        } else {
            SvgUtils.cancelLoad(views.imgSelected);
            render();
        }
    }

    private void flip(boolean horizontal) {
        var image = selection.get(0);
        // Flips are stored in image coordinates, but the buttons follow the screen.
        boolean axesSwapped = image.rotate % 180 != 0;
        if (horizontal != axesSwapped) image.flipHorizontal *= -1;
        else image.flipVertical *= -1;
        render();
    }

    private void render() {
        var image = selection.get(0);
        views.imgSelected.setImageBitmap(
                BitmapUtil.scaleAndRotateBitmap(
                        source, image.rotate, image.flipHorizontal, image.flipVertical));
    }

    ArrayList<ProjectResourceBean> selectedImages() {
        if (!name.isValid()) return null;
        if (selection.isEmpty()) {
            views.tvDesc.startAnimation(AnimationUtils.loadAnimation(activity, R.anim.ani_1));
            return null;
        }
        String base = name.getText();
        var result = new ArrayList<ProjectResourceBean>();
        for (int i = 0; i < selection.size(); i++) {
            var image = selection.get(i).clone();
            image.resName = selection.size() == 1 ? base : base + "_" + (i + 1);
            result.add(image);
        }
        return result;
    }
}
