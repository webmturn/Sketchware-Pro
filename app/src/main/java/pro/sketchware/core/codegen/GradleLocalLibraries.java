package pro.sketchware.core.codegen;

import android.content.res.AssetManager;
import com.google.gson.Gson;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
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
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import pro.sketchware.core.library.BuiltInLibraries;
import pro.sketchware.core.library.ExcludeBuiltInLibrariesConfig;
import pro.sketchware.core.project.BuildConfig;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;

public final class GradleLocalLibraries {
    private static final String LISTENABLE_FUTURE_CLASS =
            "com/google/common/util/concurrent/ListenableFuture.class";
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

    static ExportDependencies exportDependencies(String projectId) {
        Set<String> coordinates = new LinkedHashSet<>();
        boolean suppliesListenableFuture = false;
        for (Library library : readLibraries(projectId)) {
            if (library.coordinate() != null) {
                coordinates.add(library.coordinate());
            } else if (!suppliesListenableFuture && library.directory() != null) {
                suppliesListenableFuture = containsListenableFuture(library.directory().toPath());
            }
        }
        return new ExportDependencies(coordinates, suppliesListenableFuture);
    }

    static boolean bundlesYouTubePlayer(
            BuildConfig build, List<BuiltInLibraries.BuiltInLibrary> excludedLibraries) {
        return build.constVarComponent.isYoutubePlayerUsed
                && BuiltInLibraries.BuiltInLibrary.ofName(BuiltInLibraries.ANDROID_YOUTUBE_PLAYER)
                        .filter(library -> !excludedLibraries.contains(library))
                        .isPresent();
    }

    public static void copyYouTubePlayer(AssetManager assets, BuildConfig build, Path output)
            throws IOException {
        if (!bundlesYouTubePlayer(
                build, ExcludeBuiltInLibrariesConfig.getExcludedLibraries(build.sc_id))) {
            return;
        }
        // The version in libs.zip predates the player's move to Maven Central.
        String libraryName = BuiltInLibraries.ANDROID_YOUTUBE_PLAYER;
        String prefix = libraryName + "/";
        Files.createDirectories(output);
        Path pending = Files.createTempFile(output, ".youtube-player-", ".tmp");
        try {
            var missingEntries = new LinkedHashSet<>(List.of("AndroidManifest.xml", "classes.jar"));
            try (var source = new ZipInputStream(assets.open("libs/libs.zip"));
                    var target = new ZipOutputStream(Files.newOutputStream(pending))) {
                byte[] buffer = new byte[8192];
                for (ZipEntry entry; (entry = source.getNextEntry()) != null; ) {
                    if (entry.isDirectory() || !entry.getName().startsWith(prefix)) continue;
                    String name = entry.getName().substring(prefix.length());
                    copyZipEntry(source, target, name, buffer);
                    missingEntries.remove(name);
                }
            }
            if (!missingEntries.isEmpty()) {
                throw new IOException(
                        "Bundled YouTube player is missing " + String.join(", ", missingEntries));
            }
            Files.move(pending, output.resolve(libraryName + ".aar"));
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    private static boolean containsListenableFuture(Path directory) {
        if (jarContainsListenableFuture(directory.resolve("classes.jar"))) return true;
        Path libs = directory.resolve("libs");
        if (!Files.isDirectory(libs, LinkOption.NOFOLLOW_LINKS)) return false;
        try (var jars = Files.newDirectoryStream(libs, "*.jar")) {
            for (Path jar : jars) {
                if (jarContainsListenableFuture(jar)) return true;
            }
        } catch (IOException e) {
            LogUtil.w("GradleLocalLibraries", "Could not list embedded JARs in " + libs, e);
        }
        return false;
    }

    private static boolean jarContainsListenableFuture(Path path) {
        try (var jar = openLibraryJar(path)) {
            return jar != null && jar.getEntry(LISTENABLE_FUTURE_CLASS) != null;
        } catch (IOException e) {
            LogUtil.w("GradleLocalLibraries", "Could not close " + path, e);
            return false;
        }
    }

    private static ZipFile openLibraryJar(Path path) {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null;
        try {
            return new ZipFile(path.toFile());
        } catch (IOException e) {
            LogUtil.w("GradleLocalLibraries", "Could not inspect " + path, e);
            return null;
        }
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
        try (var jar = isAarCodeJar(name) ? openLibraryJar(file) : null) {
            if (jar != null && jar.getEntry(LISTENABLE_FUTURE_CLASS) != null) {
                writeJarWithoutListenableFuture(jar, zip);
            } else {
                Files.copy(file, zip);
            }
        }
        zip.closeEntry();
    }

    private static boolean isAarCodeJar(String name) {
        return name.equals("classes.jar")
                || (name.startsWith("libs/")
                        && name.endsWith(".jar")
                        && name.indexOf('/') == name.lastIndexOf('/'));
    }

    private static void writeJarWithoutListenableFuture(ZipFile jar, ZipOutputStream aar)
            throws IOException {
        // Closing the inner ZIP finishes the JAR while the outer AAR stays open.
        var aarEntry =
                new OutputStream() {
                    @Override
                    public void write(int value) throws IOException {
                        aar.write(value);
                    }

                    @Override
                    public void write(byte[] bytes, int offset, int length) throws IOException {
                        aar.write(bytes, offset, length);
                    }
                };
        try (var output = new ZipOutputStream(aarEntry)) {
            byte[] buffer = new byte[8192];
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.getName().equals(LISTENABLE_FUTURE_CLASS)) continue;
                try (var stream = jar.getInputStream(entry)) {
                    copyZipEntry(stream, output, entry.getName(), buffer);
                }
            }
        }
    }

    private static void copyZipEntry(
            InputStream source, ZipOutputStream target, String name, byte[] buffer)
            throws IOException {
        target.putNextEntry(new ZipEntry(name));
        for (int count; (count = source.read(buffer)) != -1; ) {
            target.write(buffer, 0, count);
        }
        target.closeEntry();
    }

    record ExportDependencies(Set<String> mavenCoordinates, boolean suppliesListenableFuture) {}

    private record Library(String name, File directory, String coordinate) {}
}
