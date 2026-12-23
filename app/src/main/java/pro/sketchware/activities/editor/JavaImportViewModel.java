package pro.sketchware.activities.editor;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import pro.sketchware.R;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.JavaSourceFiles;
import pro.sketchware.core.project.JavaSourceImporter;
import pro.sketchware.util.LogUtil;

/**
 * Retains file operations across configuration changes without retaining an Activity or its views.
 */
public final class JavaImportViewModel extends ViewModel {
    record FileState(boolean running, int message, List<String> failedFiles) {}

    private final MutableLiveData<FileState> state = new MutableLiveData<>();

    LiveData<FileState> state() {
        return state;
    }

    void start(TaskHost host, List<? extends File> files, File destination, String packageName) {
        run(
                host,
                List.copyOf(files),
                0,
                R.string.error_import_file,
                source -> JavaSourceImporter.importFile(source, destination, packageName));
    }

    void rename(
            TaskHost host, String projectId, File source, String name, boolean renameReferences) {
        run(
                host,
                List.of(source),
                R.string.toast_renamed_successfully,
                R.string.nativelib_error_rename_failed,
                file ->
                        new JavaSourceFiles(projectId)
                                .rename(file.toPath(), name, renameReferences));
    }

    void delete(TaskHost host, String projectId, File source) {
        run(
                host,
                List.of(source),
                R.string.toast_deleted_successfully,
                R.string.nativelib_error_delete_failed,
                file -> new JavaSourceFiles(projectId).delete(file.toPath()));
    }

    private interface FileAction {
        void apply(File file) throws IOException;
    }

    private void run(TaskHost host, List<File> sources, int success, int error, FileAction action) {
        FileState current = state.getValue();
        if (sources.isEmpty() || (current != null && current.running())) return;
        state.setValue(new FileState(true, 0, List.of()));
        BackgroundTasks.runSerial(
                host,
                "JavaSourceFiles",
                () -> {
                    var failures = new ArrayList<String>();
                    for (File source : sources) {
                        try {
                            action.apply(source);
                        } catch (IOException | RuntimeException e) {
                            LogUtil.e("JavaSourceFiles", "Failed to update " + source.getName(), e);
                            failures.add(source.getName());
                        }
                    }
                    // Rotation can destroy the original Activity before the operation finishes.
                    state.postValue(
                            new FileState(
                                    false,
                                    failures.isEmpty() ? success : error,
                                    List.copyOf(failures)));
                },
                null,
                null);
    }

    void clearCompleted() {
        FileState current = state.getValue();
        if (current != null && !current.running()) state.setValue(null);
    }
}
