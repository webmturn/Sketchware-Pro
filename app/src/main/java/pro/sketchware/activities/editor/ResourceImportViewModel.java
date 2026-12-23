package pro.sketchware.activities.editor;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.AssetImporter;
import pro.sketchware.graphics.SvgUtils;
import pro.sketchware.util.LogUtil;

/** Retains a resource import without retaining an Activity or its views. */
public final class ResourceImportViewModel extends ViewModel {
    record ImportState(boolean running, List<String> failedFiles) {}

    private final MutableLiveData<ImportState> state = new MutableLiveData<>();

    LiveData<ImportState> state() {
        return state;
    }

    void start(TaskHost host, List<? extends File> files, File destination, SvgUtils svg) {
        ImportState current = state.getValue();
        if (files.isEmpty() || (current != null && current.running())) return;
        List<File> sources = List.copyOf(files);
        state.setValue(new ImportState(true, List.of()));
        BackgroundTasks.runSerial(
                host,
                "ResourceImport",
                () -> {
                    ArrayList<String> failures = new ArrayList<>();
                    Set<Path> converted = new HashSet<>();
                    AssetImporter.FileCopier copier =
                            svg == null
                                    ? AssetImporter::copyFile
                                    : (file, target) -> copyDrawable(file, target, svg, converted);
                    for (File source : sources) {
                        try {
                            AssetImporter.importEntry(source, destination, copier);
                        } catch (Exception e) {
                            LogUtil.e("ResourceImport", "Failed to import " + source.getName(), e);
                            failures.add(source.getName());
                        }
                    }
                    // Deliver completion even when the original Activity has been destroyed.
                    state.postValue(new ImportState(false, List.copyOf(failures)));
                },
                null,
                null);
    }

    static boolean isSvg(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".svg");
    }

    private static void copyDrawable(Path source, Path target, SvgUtils svg, Set<Path> converted)
            throws IOException {
        String name = target.getFileName().toString();
        int dot = name.indexOf('.');
        String stem = dot < 0 ? name : name.substring(0, dot);
        Path key = target.resolveSibling(stem);
        // An SVG and a bitmap with the same stem define the same Android resource.
        if (converted.contains(key)) throw new FileAlreadyExistsException(name);
        if (!isSvg(name)) {
            AssetImporter.copyFile(source, target);
            return;
        }
        if (!stem.matches("[a-z_][a-z0-9_]*") || dot != name.length() - 4) {
            throw new IOException("Invalid drawable name: " + name);
        }
        try (var matches = Files.newDirectoryStream(target.getParent(), stem + ".*")) {
            if (matches.iterator().hasNext()) throw new FileAlreadyExistsException(name);
        }
        Path pending = Files.createTempFile(target.getParent(), ".svg-import-", ".tmp");
        try {
            svg.convertToVector(source, pending);
            Files.move(pending, target.resolveSibling(stem + ".xml"));
            converted.add(key);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    void clearCompleted() {
        ImportState current = state.getValue();
        if (current != null && !current.running()) state.setValue(null);
    }
}
