package pro.sketchware.activities.editor.manage;

import android.app.Activity;
import androidx.activity.OnBackPressedCallback;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.util.LogUtil;

public final class MediaSave extends ViewModel {
    private enum State {
        SAVING,
        SAVED,
        FAILED
    }

    private final MutableLiveData<State> state = new MutableLiveData<>();

    public static void bind(
            BaseAppCompatActivity activity,
            BooleanSupplier cancelSelection,
            Consumer<MediaSave> saveChanges) {
        var save = new ViewModelProvider(activity).get(MediaSave.class);
        activity.getOnBackPressedDispatcher()
                .addCallback(
                        activity,
                        new OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                if (save.state.getValue() == State.SAVING || activity.isFinishing())
                                    return;
                                if (!cancelSelection.getAsBoolean()) saveChanges.accept(save);
                            }
                        });
        save.state.observe(
                activity,
                state -> {
                    if (state == null) return;
                    if (state == State.SAVING) {
                        activity.showLoadingDialog();
                        return;
                    }
                    activity.dismissLoadingDialog();
                    if (state == State.SAVED) {
                        activity.setResult(Activity.RESULT_OK);
                        activity.finish();
                    } else {
                        save.state.setValue(null);
                        new MaterialAlertDialogBuilder(activity)
                                .setTitle(R.string.common_error_failed_to_save)
                                .setMessage(
                                        R.string
                                                .src_code_editor_unsaved_changes_dialog_warning_message)
                                .setPositiveButton(
                                        R.string.store_retry, (d, w) -> saveChanges.accept(save))
                                .setNegativeButton(R.string.common_word_cancel, null)
                                .setNeutralButton(
                                        R.string.common_word_exit, (d, w) -> activity.finish())
                                .show();
                    }
                });
    }

    private static boolean changed(
            List<ProjectResourceBean> draft, List<ProjectResourceBean> current) {
        if (draft.size() != current.size()) return true;
        for (int i = 0; i < draft.size(); i++) {
            var item = draft.get(i);
            var saved = current.get(i);
            if (item.isNew
                    || item.isEdited
                    || item.resType != saved.resType
                    || !Objects.equals(item.resName, saved.resName)
                    || !Objects.equals(item.resFullName, saved.resFullName)) return true;
        }
        return false;
    }

    public void start(
            BaseAppCompatActivity activity,
            List<ProjectResourceBean> draft,
            List<ProjectResourceBean> current,
            BackgroundTasks.ThrowingRunnable write) {
        if (!changed(draft, current)) {
            state.setValue(State.SAVED);
            return;
        }
        state.setValue(State.SAVING);
        BackgroundTasks.runSerial(
                TaskHost.of(activity),
                "MediaSave",
                () -> {
                    try {
                        write.run();
                        state.postValue(State.SAVED);
                    } catch (Exception failure) {
                        LogUtil.e("MediaSave", "Could not save project resources", failure);
                        state.postValue(State.FAILED);
                    }
                },
                null,
                null);
    }
}
