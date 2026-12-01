package pro.sketchware.core.codegen;

import com.google.gson.Gson;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;

public final class GradleLocalLibraries {
    private static final List<String> AAR_ENTRIES =
            List.of(
                    "AndroidManifest.xml",
                    "classes.jar",
                    "R.txt",
                    "public.txt",
                    "res",
                    "assets",
                    "jni",
                    "libs",
                    "proguard.txt",
                    "lint.jar",
                    "prefab",
                    "META-INF");

    private GradleLocalLibraries() {}

    static Set<String> mavenDependencies(String projectId) {
        Set<String> coordinates = new LinkedHashSet<>();
        for (Library library : readLibraries(projectId)) {
            if (library.coordinate() != null) {
                coordinates.add(library.coordinate());
            }
        }
        return coordinates;
    }

    public static void copyAars(String projectId, Path output) throws IOException {
        int index = 0;
        for (Library library : readLibraries(projectId)) {
            if (library.coordinate() != null) {
                continue;
            }
            if (library.directory() == null) {
                throw new IOException(
                        "Local library is missing or has an invalid name: " + library.name());
            }
            index++;
            Path target = output.resolve("local-library-" + index + ".aar");
            try {
                writeAar(library.directory().toPath(), target, "export.locallibrary.lib" + index);
            } catch (IOException e) {
                throw new IOException("Could not export local library " + library.name(), e);
            }
        }
    }

    private static List<Library> readLibraries(String projectId) {
        String json = FileUtil.readFile(SketchwarePaths.getProjectLocalLibraryPath(projectId));
        var records = new Gson().fromJson(json, Helper.TYPE_MAP_LIST);
        if (records == null) {
            return List.of();
        }
        List<Library> libraries = new ArrayList<>();
        for (Map<String, Object> record : records) {
            if (record == null) {
                continue;
            }
            String name = record.get("name") instanceof String value ? value : null;
            String coordinate = mavenCoordinate(record.get("dependency"));
            File directory = null;
            if (coordinate == null && isLibraryName(name)) {
                File primary = libraryDirectory(SketchwarePaths.getLocalLibsDir(), name);
                File fallback = libraryDirectory(SketchwarePaths.getLocalLibsFallbackDir(), name);
                coordinate = readCoordinate(primary);
                if (coordinate == null) {
                    coordinate = readCoordinate(fallback);
                }
                directory = primary != null ? primary : fallback;
            }
            if (name != null || coordinate != null) {
                libraries.add(new Library(name, directory, coordinate));
            }
        }
        return libraries;
    }

    private static boolean isLibraryName(String name) {
        return name != null
                && !name.isEmpty()
                && !name.equals(".")
                && !name.equals("..")
                && name.indexOf('/') < 0
                && name.indexOf('\\') < 0
                && name.indexOf(':') < 0
                && name.indexOf(0) < 0;
    }

    private static File libraryDirectory(File root, String name) {
        var directory = new File(root, name);
        return Files.isDirectory(directory.toPath(), LinkOption.NOFOLLOW_LINKS) ? directory : null;
    }

    private static String readCoordinate(File directory) {
        if (directory == null) return null;
        var file = new File(directory, "maven-coordinate");
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        return mavenCoordinate(FileUtil.readFile(file.getAbsolutePath()).trim());
    }

    private static String mavenCoordinate(Object value) {
        if (value instanceof String coordinate
                && coordinate.matches("[^:'\\\\\\s]+:[^:'\\\\\\s]+:[^:'\\\\\\s]+")) {
            return coordinate;
        }
        return null;
    }

    private static void writeAar(Path source, Path target, String defaultPackage)
            throws IOException {
        Path manifest = source.resolve("AndroidManifest.xml");
        boolean hasManifest = Files.isRegularFile(manifest, LinkOption.NOFOLLOW_LINKS);
        if (!hasManifest
                && !Files.isRegularFile(source.resolve("classes.jar"), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Library contains neither AndroidManifest.xml nor classes.jar");
        }

        Files.createDirectories(target.getParent());
        Path pending = Files.createTempFile(target.getParent(), ".local-library-", ".tmp");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(pending))) {
                if (!hasManifest) {
                    String packageName =
                            FileUtil.readFile(source.resolve("config").toString()).trim();
                    if (!packageName.matches(
                            "[A-Za-z_][A-Za-z_0-9]*(\\.[A-Za-z_][A-Za-z_0-9]*)+")) {
                        packageName = defaultPackage;
                    }
                    zip.putNextEntry(new ZipEntry("AndroidManifest.xml"));
                    zip.write(
                            ("<manifest package=\"" + packageName + "\"/>")
                                    .getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
                for (String entry : AAR_ENTRIES) {
                    Path path = source.resolve(entry);
                    if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                        try (var files = Files.walk(path)) {
                            var entries =
                                    files.filter(
                                                    p ->
                                                            Files.isRegularFile(
                                                                    p, LinkOption.NOFOLLOW_LINKS))
                                            .iterator();
                            while (entries.hasNext()) {
                                zipFile(zip, source, entries.next());
                            }
                        }
                    } else if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                        zipFile(zip, source, path);
                    }
                }
            }
            Files.move(pending, target);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    private static void zipFile(ZipOutputStream zip, Path root, Path file) throws IOException {
        String name = root.relativize(file).toString().replace(File.separatorChar, '/');
        zip.putNextEntry(new ZipEntry(name));
        Files.copy(file, zip);
        zip.closeEntry();
    }

    private record Library(String name, File directory, String coordinate) {}
}
