package pro.sketchware.core.project;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import pro.sketchware.util.FileUtil;

/** Keeps the project's Activity and Service registrations in sync with its source files. */
public final class JavaSourceFiles {
    private final List<Path> manifests;

    public JavaSourceFiles(String projectId) {
        this(
                Paths.get(SketchwarePaths.getProjectJavaManifestPath(projectId)),
                Paths.get(SketchwarePaths.getProjectServiceManifestPath(projectId)));
    }

    JavaSourceFiles(Path activities, Path services) {
        manifests = List.of(activities, services);
    }

    public void rename(Path source, String name, boolean renameReferences) throws IOException {
        if (name.isEmpty()
                || name.equals(".")
                || name.equals("..")
                || name.contains("/")
                || name.contains("\\")) {
            throw new IOException("Invalid file name");
        }
        String original = source.getFileName().toString();
        if (original.equals(name)) return;
        Path target = source.resolveSibling(name);
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                && !(original.equalsIgnoreCase(name) && Files.isSameFile(source, target))) {
            throw new FileAlreadyExistsException(name);
        }

        String oldName = FileUtil.getFileNameNoExtension(original);
        String newName = FileUtil.getFileNameNoExtension(name);
        boolean sourceName = hasSourceExtension(name);
        if (!isSourceFile(source) || oldName.isEmpty() || (sourceName && oldName.equals(newName))) {
            move(source, target);
            return;
        }

        if (newName.isEmpty()) throw new IOException("Missing class name");

        String text = JavaSourceImporter.read(source);
        var parsed = new JavaSourceImporter.ParsedSource(text, original.endsWith(".kt"));
        boolean renameClass = sourceName && renameReferences;
        String updated = renameClass ? parsed.renameClass(oldName, newName) : text;
        updateManifests(
                parsed.qualify(oldName),
                renameClass ? parsed.qualify(newName) : null,
                () -> moveAndRewrite(source, target, updated.equals(text) ? null : updated));
    }

    private static boolean isSourceFile(Path path) {
        return hasSourceExtension(path.getFileName().toString())
                && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
    }

    private static boolean hasSourceExtension(String name) {
        return name.endsWith(".java") || name.endsWith(".kt");
    }

    private static void moveAndRewrite(Path source, Path target, String updated)
            throws IOException {
        move(source, target);
        if (updated == null) return;
        try {
            JavaSourceImporter.write(target, updated);
        } catch (IOException | RuntimeException failure) {
            try {
                move(target, source);
            } catch (IOException | RuntimeException rollback) {
                failure.addSuppressed(rollback);
            }
            throw failure;
        }
    }

    private static void move(Path source, Path target) throws IOException {
        if (source.getFileName().toString().equalsIgnoreCase(target.getFileName().toString())) {
            // Renaming through a temporary path also works on case-insensitive storage.
            if (!FileUtil.renameFile(source.toString(), target.toString())) {
                throw new IOException("Cannot rename " + source);
            }
        } else {
            Files.move(source, target);
        }
    }

    public void delete(Path source) throws IOException {
        if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
            try (var children = Files.newDirectoryStream(source)) {
                for (Path child : children) delete(child);
            }
            Files.delete(source);
            return;
        }
        String file = source.getFileName().toString();
        if (!isSourceFile(source)) {
            Files.delete(source);
            return;
        }
        var parsed =
                new JavaSourceImporter.ParsedSource(
                        JavaSourceImporter.read(source), file.endsWith(".kt"));
        String name = parsed.qualify(FileUtil.getFileNameNoExtension(file));
        updateManifests(name, null, () -> Files.delete(source));
    }

    @FunctionalInterface
    private interface FileChange {
        void apply() throws IOException;
    }

    private record Original(Path file, String text) {}

    private void updateManifests(String oldName, String newName, FileChange change)
            throws IOException {
        var originals = new ArrayList<Original>();
        var gson = new Gson();
        try {
            for (Path file : manifests) {
                if (Files.notExists(file)) continue;
                String text = JavaSourceImporter.read(file);
                if (text.trim().isEmpty()) continue;
                String[] entries;
                try {
                    entries = gson.fromJson(text, String[].class);
                } catch (JsonParseException error) {
                    throw new IOException("Invalid manifest list: " + file, error);
                }
                if (entries == null) throw new IOException("Invalid manifest list: " + file);
                var names = new ArrayList<>(Arrays.asList(entries));
                int index = names.indexOf(oldName);
                if (index < 0) continue;
                names.removeIf(oldName::equals);
                if (newName != null && !names.contains(newName)) names.add(index, newName);
                JavaSourceImporter.write(file, gson.toJson(names));
                originals.add(new Original(file, text));
            }
            change.apply();
        } catch (IOException | RuntimeException failure) {
            for (Original original : originals) {
                try {
                    JavaSourceImporter.write(original.file(), original.text());
                } catch (IOException | RuntimeException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
    }
}
