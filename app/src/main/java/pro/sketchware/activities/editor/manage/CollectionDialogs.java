package pro.sketchware.activities.editor.manage;

import android.app.Activity;
import android.content.Context;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.exception.CompileException;
import pro.sketchware.core.project.ResourceCollectionManager;
import pro.sketchware.core.validation.UniqueNameValidator;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UIHelper;
import pro.sketchware.util.ViewUtil;

public final class CollectionDialogs {
    private CollectionDialogs() {}

    @FunctionalInterface
    public interface SaveAction {
        void save(String name) throws CompileException;
    }

    public static void showSave(
            Context context,
            @StringRes int title,
            @StringRes int guide,
            ArrayList<String> names,
            SaveAction action) {
        var view = ViewUtil.inflateLayout(context, R.layout.property_popup_save_to_favorite);
        ((TextView) view.findViewById(R.id.tv_favorites_guide)).setText(guide);
        EditText input = view.findViewById(R.id.ed_input);
        input.setPrivateImeOptions("defaultInputmode=english;");
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        var validator = new UniqueNameValidator(context, view.findViewById(R.id.ti_input), names);
        var dialog =
                new MaterialAlertDialogBuilder(context)
                        .setTitle(title)
                        .setIcon(R.drawable.ic_bookmark_red_48dp)
                        .setView(view)
                        .setPositiveButton(R.string.common_word_save, null)
                        .setNegativeButton(R.string.common_word_cancel, null)
                        .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        ignored -> {
                            String name = Helper.getText(input);
                            if (name.isEmpty() || !validator.isValid()) return;
                            try {
                                action.save(name);
                                UIHelper.hideKeyboard(context, input);
                                dialog.dismiss();
                            } catch (CompileException error) {
                                SketchToast.warning(
                                                context,
                                                error.getDisplayMessage(context),
                                                Toast.LENGTH_LONG)
                                        .show();
                            }
                        });
    }

    public static void saveResourceChange(
            BaseDialogActivity activity, BackgroundTasks.ThrowingRunnable save, Runnable onSaved) {
        activity.dialogOkButton.setEnabled(false);
        activity.showLoadingDialog();
        BackgroundTasks.runSerial(
                TaskHost.of(activity),
                "Save resource collection",
                save,
                () -> {
                    activity.dismissLoadingDialog();
                    onSaved.run();
                },
                error -> {
                    activity.dismissLoadingDialog();
                    activity.dialogOkButton.setEnabled(true);
                    String message =
                            error instanceof CompileException failure
                                    ? failure.getDisplayMessage(activity)
                                    : activity.getString(R.string.common_message_save_failed);
                    SketchToast.warning(activity, message, Toast.LENGTH_LONG).show();
                });
    }

    public static void renameResource(
            BaseDialogActivity activity,
            ResourceCollectionManager collection,
            ProjectResourceBean resource,
            String name) {
        saveResourceChange(
                activity,
                () -> {
                    if (!collection.renameResource(resource, name, true)) {
                        throw new CompileException("save_failed");
                    }
                },
                () -> finishRename(activity));
    }

    static void finishRename(Activity activity, boolean saved) {
        if (!saved) {
            SketchToast.warning(activity, R.string.common_message_save_failed, Toast.LENGTH_LONG)
                    .show();
            return;
        }
        activity.setResult(Activity.RESULT_OK);
        finishRename(activity);
    }

    private static void finishRename(Activity activity) {
        SketchToast.toast(
                        activity, R.string.design_manager_message_edit_complete, Toast.LENGTH_SHORT)
                .show();
        activity.finish();
    }

    public static String resourceErrorMessage(Throwable error) {
        if (error instanceof FileAlreadyExistsException existing) {
            return Helper.getResString(
                    R.string.moreblock_import_file_exists, new File(existing.getFile()).getName());
        }
        if (error instanceof NoSuchFileException missing) {
            return Helper.getResString(
                    R.string.moreblock_import_file_missing, new File(missing.getFile()).getName());
        }
        if (error instanceof InvalidPathException invalid) {
            return Helper.getResString(
                    R.string.moreblock_import_invalid_filename,
                    new File(invalid.getInput()).getName());
        }
        return Helper.getResString(
                error instanceof IOException
                        ? R.string.moreblock_import_resource_failed
                        : R.string.common_error_an_error_occurred);
    }
}
