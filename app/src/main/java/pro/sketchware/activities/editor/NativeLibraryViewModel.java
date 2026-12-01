package pro.sketchware.activities.editor;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import kotlin.io.path.PathsKt;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.AssetImporter;
import pro.sketchware.util.LogUtil;

/** Retains native library operations without retaining an Activity or its views. */
public final class NativeLibraryViewModel extends ViewModel {
    enum Operation {
        IMPORT,
        DELETE_FILE,
        DELETE_FOLDER
    }

    record State(Operation operation, boolean running, List<String> failedFiles) {}

    private final MutableLiveData<State> state = new MutableLiveData<>();

    LiveData<State> state() {
        return state;
    }

    void importFiles(TaskHost host, List<? extends File> files, File destination) {
        if (files.isEmpty()) return;
        List<File> sources = List.copyOf(files);
        run(
                host,
                Operation.IMPORT,
                () -> {
                    ArrayList<String> failures = new ArrayList<>();
                    for (File source : sources) {
                        try {
                            AssetImporter.importEntry(source, destination);
                        } catch (Exception e) {
                            LogUtil.e(
                                    "NativeLibraryImport",
                                    "Failed to import " + source.getName(),
                                    e);
                            failures.add(source.getName());
                        }
                    }
                    return List.copyOf(failures);
                });
    }

    void delete(TaskHost host, File file, boolean folder) {
        run(
                host,
                folder ? Operation.DELETE_FOLDER : Operation.DELETE_FILE,
                () -> {
                    try {
                        PathsKt.deleteRecursively(file.toPath());
                        return List.of();
                    } catch (Exception error) {
                        LogUtil.e(
                                "NativeLibraryDelete", "Failed to delete " + file.getName(), error);
                        return List.of(file.getName());
                    }
                });
    }

    private void run(TaskHost host, Operation operation, Supplier<List<String>> work) {
        State current = state.getValue();
        if (current != null && current.running()) return;
        state.setValue(new State(operation, true, List.of()));
        BackgroundTasks.runSerial(
                host,
                "NativeLibrary",
                () -> {
                    // Post through the model so a recreated Activity can receive completion.
                    state.postValue(new State(operation, false, work.get()));
                },
                null,
                null);
    }

    void clearCompleted() {
        State current = state.getValue();
        if (current != null && !current.running()) state.setValue(null);
    }
}
