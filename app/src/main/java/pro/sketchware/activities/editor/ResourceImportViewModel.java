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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
                    AssetImporter.FileCopier copier =
                            svg == null ? AssetImporter::copyFile : new DrawableImporter(svg);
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

    private static final class DrawableImporter implements AssetImporter.FileCopier {
        private final SvgUtils svg;
        private final Map<Path, Map<String, String>> folders = new HashMap<>();

        DrawableImporter(SvgUtils svg) {
            this.svg = svg;
        }

        private static String stem(String name) {
            int dot = name.indexOf('.');
            return dot < 0 ? name : name.substring(0, dot);
        }

        private Map<String, String> drawables(Path directory) throws IOException {
            Map<String, String> names = folders.get(directory);
            if (names != null) return names;
            names = new HashMap<>();
            try (var entries = Files.newDirectoryStream(directory)) {
                for (Path entry : entries) {
                    String name = entry.getFileName().toString();
                    // Older imports may already contain two files defining the same drawable.
                    names.merge(stem(name), name, (first, second) -> "");
                }
            }
            folders.put(directory, names);
            return names;
        }

        @Override
        public void copy(Path source, Path target) throws IOException {
            String name = target.getFileName().toString();
            String stem = stem(name);
            boolean convert = isSvg(name);
            Map<String, String> names = drawables(target.getParent());
            String existing = names.get(stem);
            if (existing != null && (convert || !name.equals(existing))) {
                throw new FileAlreadyExistsException(name);
            }
            if (convert) {
                if (!stem.matches("[a-z_][a-z0-9_]*") || name.length() != stem.length() + 4) {
                    throw new IOException("Invalid drawable name: " + name);
                }
                Path pending = Files.createTempFile(target.getParent(), ".svg-import-", ".tmp");
                try {
                    svg.convertToVector(source, pending);
                    Files.move(pending, target.resolveSibling(stem + ".xml"));
                } finally {
                    Files.deleteIfExists(pending);
                }
            } else {
                AssetImporter.copyFile(source, target);
            }
            // Keep the input name so a later XML in this batch cannot replace a converted SVG.
            names.put(stem, name);
        }
    }

    void clearCompleted() {
        ImportState current = state.getValue();
        if (current != null && !current.running()) state.setValue(null);
    }
}
