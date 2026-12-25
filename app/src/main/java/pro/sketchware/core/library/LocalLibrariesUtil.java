package pro.sketchware.core.library;

import static pro.sketchware.util.FileUtil.deleteFile;
import static pro.sketchware.util.FileUtil.isExistFile;
import static pro.sketchware.util.FileUtil.listDirAsFile;
import static pro.sketchware.util.FileUtil.readFile;
import static pro.sketchware.util.FileUtil.writeFile;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import kotlin.io.path.PathsKt;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.GsonUtils;
import pro.sketchware.util.Helper;

public class LocalLibrariesUtil {
    public static final String DOWNLOAD_TEMP_PREFIX = ".sketchware-download-";
    private static final String MAVEN_COORDINATE_FILE_NAME = "maven-coordinate";

    private static String getLocalLibsPath() {
        return SketchwarePaths.getLocalLibsDir().getAbsolutePath() + "/";
    }

    private static String getFallbackLocalLibsPath() {
        return SketchwarePaths.getLocalLibsFallbackDir().getAbsolutePath() + "/";
    }

    public static List<LocalLibrary> getAllLocalLibraries() {
        ArrayList<File> localLibraryFiles = new ArrayList<>();
        // Check primary shared storage path
        listDirAsFile(getLocalLibsPath(), localLibraryFiles);
        // Also check app-specific fallback path
        ArrayList<File> fallbackFiles = new ArrayList<>();
        listDirAsFile(getFallbackLocalLibsPath(), fallbackFiles);
        for (File legacyFile : fallbackFiles) {
            boolean alreadyExists = false;
            for (File newFile : localLibraryFiles) {
                if (newFile.getName().equals(legacyFile.getName())) {
                    alreadyExists = true;
                    break;
                }
            }
            if (!alreadyExists) {
                localLibraryFiles.add(legacyFile);
            }
        }
        localLibraryFiles.sort(new LocalLibrariesComparator());

        List<LocalLibrary> allLibraries = new LinkedList<>();
        for (File libraryFile : localLibraryFiles) {
            if (libraryFile.isDirectory()
                    && !libraryFile.getName().startsWith(DOWNLOAD_TEMP_PREFIX)) {
                allLibraries.add(LocalLibrary.fromFile(libraryFile));
            }
        }

        // Collect all sub-dependency folder names from root libraries
        Set<String> subDepNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (LocalLibrary lib : allLibraries) {
            if (lib.isRootLibrary()) {
                subDepNames.addAll(lib.getSubDependencyNames());
            }
        }

        // Show root libraries and standalone libraries (not a sub-dep of any root library)
        List<LocalLibrary> filtered = new LinkedList<>();
        for (LocalLibrary lib : allLibraries) {
            if (lib.isRootLibrary() || !subDepNames.contains(lib.getName())) {
                filtered.add(lib);
            }
        }

        return filtered;
    }

    public static ArrayList<HashMap<String, Object>> getLocalLibraries(String scId) {
        try {
            return readLocalLibraryConfig(scId);
        } catch (JsonSyntaxException e) {
            return new ArrayList<>();
        }
    }

    public static ArrayList<HashMap<String, Object>> readLocalLibraryConfig(String scId) {
        File file = getLocalLibFile(scId);
        if (!file.isFile()) return new ArrayList<>();
        return parseLocalLibraries(readFile(file.getAbsolutePath()));
    }

    private static ArrayList<HashMap<String, Object>> parseLocalLibraries(String content) {
        var libraries = GsonUtils.getGson().fromJson(content, Helper.TYPE_MAP_LIST);
        if (libraries == null) return new ArrayList<>();
        libraries.removeIf(Objects::isNull);
        return libraries;
    }

    public static File getLocalLibFile(String scId) {
        return new File(SketchwarePaths.getProjectLocalLibraryPath(scId));
    }

    public static void rewriteLocalLibFile(String scId, String newContent) {
        writeFile(getLocalLibFile(scId).getAbsolutePath(), newContent);
    }

    /**
     * Deletes selected libraries with smart sub-dependency handling: sub-deps shared by other root
     * libraries are kept and reported.
     *
     * @return names of sub-deps that were kept because they are shared
     */
    public static List<String> deleteSelectedLocalLibraries(
            String scId,
            List<LocalLibrary> localLibraries,
            ArrayList<HashMap<String, Object>> projectUsedLibs) {
        // Build a reference map: subDepName -> list of root lib names that reference it
        Map<String, List<String>> refMap = buildSubDepReferenceMap(localLibraries);

        List<String> retained = new ArrayList<>();
        localLibraries.removeIf(
                library -> {
                    if (!library.isSelected()) return false;

                    // Attempt to delete sub-deps of this root library
                    if (library.isRootLibrary()) {
                        for (String subDep : library.getSubDependencyNames()) {
                            List<String> refs =
                                    refMap.getOrDefault(subDep, Collections.emptyList());
                            // Only delete if exclusively used by this library
                            if (refs.size() <= 1) {
                                deleteFile(getLocalLibsPath().concat(subDep));
                                deleteFile(getFallbackLocalLibsPath().concat(subDep));
                                removeFromProjectLibs(projectUsedLibs, subDep);
                            } else {
                                retained.add(subDep);
                            }
                        }
                    }

                    // Delete the library itself
                    deleteFile(getLocalLibsPath().concat(library.getName()));
                    deleteFile(getFallbackLocalLibsPath().concat(library.getName()));
                    removeFromProjectLibs(projectUsedLibs, library.getName());
                    return true;
                });

        if (projectUsedLibs != null) {
            rewriteLocalLibFile(scId, new Gson().toJson(projectUsedLibs));
        }
        return retained;
    }

    private static void removeFromProjectLibs(
            ArrayList<HashMap<String, Object>> projectUsedLibs, String name) {
        if (projectUsedLibs == null) return;
        projectUsedLibs.removeIf(map -> name.equals(String.valueOf(map.get("name"))));
    }

    /**
     * Builds a map from sub-dependency folder name to the list of root library names that include
     * it in their dependency-tree.json.
     */
    public static Map<String, List<String>> buildSubDepReferenceMap(List<LocalLibrary> libraries) {
        Map<String, List<String>> refMap = new HashMap<>();
        for (LocalLibrary lib : libraries) {
            if (!lib.isRootLibrary()) continue;
            for (String subDep : lib.getSubDependencyNames()) {
                refMap.computeIfAbsent(subDep, k -> new ArrayList<>()).add(lib.getName());
            }
        }
        return refMap;
    }

    public static final class EnabledRootDependencyState {
        private final Map<String, List<String>> rootLibrariesBySubDependency;
        private final Map<String, List<String>> subDependenciesByRootLibrary;

        public EnabledRootDependencyState(
                Map<String, List<String>> rootLibrariesBySubDependency,
                Map<String, List<String>> subDependenciesByRootLibrary) {
            this.rootLibrariesBySubDependency = rootLibrariesBySubDependency;
            this.subDependenciesByRootLibrary = subDependenciesByRootLibrary;
        }

        public Map<String, List<String>> getRootLibrariesBySubDependency() {
            return rootLibrariesBySubDependency;
        }

        public Map<String, List<String>> getSubDependenciesByRootLibrary() {
            return subDependenciesByRootLibrary;
        }
    }

    public static Map<String, List<String>> buildEnabledRootDependencyMap(
            ArrayList<HashMap<String, Object>> projectUsedLibs) {
        return buildEnabledRootDependencyState(projectUsedLibs).getRootLibrariesBySubDependency();
    }

    public static EnabledRootDependencyState buildEnabledRootDependencyState(
            ArrayList<HashMap<String, Object>> projectUsedLibs) {
        if (projectUsedLibs == null || projectUsedLibs.isEmpty()) {
            return new EnabledRootDependencyState(Collections.emptyMap(), Collections.emptyMap());
        }

        Map<String, List<String>> refMap = new HashMap<>();
        Map<String, List<String>> subDepsByRootLibrary = new HashMap<>();
        Set<String> enabledLibraryNames = new HashSet<>();
        for (HashMap<String, Object> libraryMap : projectUsedLibs) {
            Object nameValue = libraryMap.get("name");
            if (nameValue == null) {
                continue;
            }

            String name = String.valueOf(nameValue);
            if (!name.isEmpty()) {
                enabledLibraryNames.add(name);
            }
        }

        for (String libraryName : enabledLibraryNames) {
            File libraryDir = findLocalLibraryDirectory(libraryName);
            if (libraryDir == null) {
                continue;
            }

            LocalLibrary library = LocalLibrary.fromFile(libraryDir);
            if (!library.isRootLibrary()) {
                continue;
            }

            List<String> subDeps = new ArrayList<>(library.getSubDependencyNames());
            subDepsByRootLibrary.put(library.getName(), subDeps);
            for (String subDep : subDeps) {
                refMap.computeIfAbsent(subDep, k -> new ArrayList<>()).add(library.getName());
            }
        }

        return new EnabledRootDependencyState(refMap, subDepsByRootLibrary);
    }

    public static Set<File> getOrphanLibraries() throws IOException {
        // getAllLocalLibraries hides transitive dependencies but includes standalone libraries.
        Set<File> candidates = new LinkedHashSet<>();
        for (LocalLibrary library : getAllLocalLibraries()) {
            if (!library.dependencyTreeReadable) {
                throw new IOException("Unreadable dependency tree in " + library.directory);
            }
            if (!library.isRootLibrary()) candidates.add(library.directory);
        }
        if (candidates.isEmpty()) return candidates;

        File data = new File(SketchwarePaths.getAbsolutePathOf(SketchwarePaths.DATA_PATH));
        if (Files.notExists(data.toPath())) return candidates;
        File[] projects = data.listFiles(File::isDirectory);
        if (projects == null) throw new IOException("Cannot list " + data);
        Set<String> used = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (File project : projects) {
            File config = getLocalLibFile(project.getName());
            if (Files.notExists(config.toPath())) continue;
            // The regular editor reader treats an I/O error as an empty configuration.
            String content =
                    new String(Files.readAllBytes(config.toPath()), StandardCharsets.UTF_8);
            try {
                for (var entry : parseLocalLibraries(content)) {
                    if (entry.get("name") instanceof String name) used.add(name);
                }
            } catch (JsonSyntaxException e) {
                throw new IOException("Invalid library configuration: " + config, e);
            }
        }
        candidates.removeIf(library -> used.contains(library.getName()));
        return candidates;
    }

    public static void deleteOrphanLibraries(Set<File> confirmed) throws IOException {
        // Recheck the exact directories. A project or the storage location may have changed.
        if (!getOrphanLibraries().containsAll(confirmed)) {
            throw new IOException("Library usage changed during cleanup");
        }
        for (File directory : confirmed) {
            PathsKt.deleteRecursively(directory.toPath());
        }
    }

    /**
     * Returns sub-dependency folder names for a root library that are not already enabled in the
     * project's local lib file.
     */
    public static List<String> getMissingSubDeps(
            LocalLibrary rootLib, ArrayList<HashMap<String, Object>> projectUsedLibs) {
        if (!rootLib.isRootLibrary()) return Collections.emptyList();
        Set<String> enabled = new HashSet<>();
        for (HashMap<String, Object> map : projectUsedLibs) {
            enabled.add(String.valueOf(map.get("name")));
        }
        List<String> missing = new ArrayList<>();
        for (String subDep : rootLib.getSubDependencyNames()) {
            if (!enabled.contains(subDep)) missing.add(subDep);
        }
        return missing;
    }

    public static HashMap<String, Object> createLibraryMap(String name, String dependency) {
        File libraryDir = getLocalLibraryDirectory(name);
        String basePath = libraryDir.getAbsolutePath();
        String configPath = basePath + "/config";
        String resPath = basePath + "/res";
        String jarPath = basePath + "/classes.jar";
        String dexPath = basePath + "/classes.dex";
        String manifestPath = basePath + "/AndroidManifest.xml";
        String pgRulesPath = basePath + "/proguard.txt";
        String assetsPath = basePath + "/assets";

        HashMap<String, Object> localLibrary = new HashMap<>();
        localLibrary.put("name", name);
        String resolvedDependency = resolveDependencyNotation(basePath, dependency);
        if (resolvedDependency != null) {
            localLibrary.put("dependency", resolvedDependency);
        }
        ArrayList<String> importPackages = LocalLibraryImportPackageIndex.readPackages(libraryDir);
        if (importPackages.isEmpty() && new File(libraryDir, "classes.jar").isFile()) {
            importPackages = LocalLibraryImportPackageIndex.rebuildPackages(libraryDir);
        }
        if (!importPackages.isEmpty()) {
            localLibrary.put("importPackages", importPackages);
        }
        if (isExistFile(configPath)) {
            localLibrary.put("packageName", readFile(configPath));
        }
        if (isExistFile(resPath)) {
            localLibrary.put("resPath", resPath);
        }
        if (isExistFile(jarPath)) {
            localLibrary.put("jarPath", jarPath);
        }
        if (isExistFile(dexPath)) {
            localLibrary.put("dexPath", dexPath);
        }
        if (isExistFile(manifestPath)) {
            localLibrary.put("manifestPath", manifestPath);
        }
        if (isExistFile(pgRulesPath)) {
            localLibrary.put("pgRulesPath", pgRulesPath);
        }
        if (isExistFile(assetsPath)) {
            localLibrary.put("assetsPath", assetsPath);
        }
        return localLibrary;
    }

    private static String resolveDependencyNotation(String basePath, String dependency) {
        if (mavenCoordinate(dependency) != null) return dependency;

        String coordinatePath = basePath + "/" + MAVEN_COORDINATE_FILE_NAME;
        return isExistFile(coordinatePath)
                ? mavenCoordinate(readFile(coordinatePath).trim())
                : null;
    }

    public static String mavenCoordinate(Object value) {
        if (value instanceof String coordinate
                && coordinate.matches("[^:'\\\\\\s]+:[^:'\\\\\\s]+:[^:'\\\\\\s]+")) {
            return coordinate;
        }
        return null;
    }

    public static File getLocalLibraryDirectory(String name) {
        File libraryDir = findLocalLibraryDirectory(name);
        if (libraryDir != null) {
            return libraryDir;
        }
        return new File(getLocalLibsPath() + name);
    }

    private static File findLocalLibraryDirectory(String name) {
        File newPath = new File(getLocalLibsPath() + name);
        if (newPath.exists()) {
            return newPath;
        }
        File fallbackPath = new File(getFallbackLocalLibsPath() + name);
        if (fallbackPath.exists()) {
            return fallbackPath;
        }
        return null;
    }
}
