package pro.sketchware.core.library;

import static org.junit.Assert.*;

import android.os.Bundle;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.core.codegen.GradleFileGenerator;
import pro.sketchware.core.codegen.GradleLocalLibraries;
import pro.sketchware.core.library.BuiltInLibraries.BuiltInLibrary;
import pro.sketchware.core.project.BuildConfig;
import pro.sketchware.core.project.SketchwarePaths;

/** Checks the actual build dependency selection against persisted, disposable project settings. */
@RunWith(AndroidJUnit4.class)
public class BuiltInLibraryExclusionTest {
    private File projectDirectory, configFile;
    private String projectId;
    private byte[] expectedBytes;
    private long expectedModified;
    private final BuiltInLibrary[] originalCatalog =
            BuiltInLibraries.KNOWN_BUILT_IN_LIBRARIES.clone();

    @Before
    public void prepare() throws Exception {
        projectId = "__builtin_exclusion_" + UUID.randomUUID();
        projectDirectory = new File(SketchwarePaths.getDataPath(projectId));
        assertFalse("Never overwrite an existing project", projectDirectory.exists());
        assertTrue(projectDirectory.mkdir());
        configFile = ExcludeBuiltInLibrariesConfig.getConfigPath(projectId);
    }

    @After
    public void cleanup() throws Exception {
        try {
            if (projectDirectory != null && projectDirectory.exists()) {
                assertEquals(projectId, projectDirectory.getName());
                assertFalse(Files.isSymbolicLink(projectDirectory.toPath()));
                assertEquals(
                        projectDirectory.getCanonicalFile(),
                        configFile.getCanonicalFile().getParentFile());
                Files.deleteIfExists(configFile.toPath());
                Files.deleteIfExists(
                        Paths.get(SketchwarePaths.getProjectLocalLibraryPath(projectId)));
                Files.delete(projectDirectory.toPath());
            }
        } finally {
            System.arraycopy(
                    originalCatalog,
                    0,
                    BuiltInLibraries.KNOWN_BUILT_IN_LIBRARIES,
                    0,
                    originalCatalog.length);
        }
    }

    @Test
    public void disabledExclusionIncludesTheExplicitlyRequestedLibrary() throws Exception {
        configure(false, BuiltInLibraries.GSON);
        BuiltInLibraryManager manager = resolve(BuiltInLibraries.GSON);
        assertTrue(
                "Disabling exclusions must restore the requested built-in library",
                manager.containsLibrary(BuiltInLibraries.GSON));
        assertConfigUnchanged();
    }

    @Test
    public void disabledExclusionPreservesTheNormalTransitiveDependencyList() throws Exception {
        List<String> normal = names(resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT));
        assertTrue(normal.contains(BuiltInLibraries.ANDROIDX_APPCOMPAT));
        assertTrue(
                "Fixture must include the transitive library",
                normal.contains(BuiltInLibraries.ANDROIDX_CORE));
        configure(false, BuiltInLibraries.ANDROIDX_APPCOMPAT, BuiltInLibraries.ANDROIDX_CORE);
        assertEquals(
                "A disabled saved list must not alter build dependency selection",
                normal,
                names(resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT)));
        assertConfigUnchanged();
    }

    @Test
    public void enabledExclusionOmitsTheRootButRetainsItsDependencies() throws Exception {
        configure(true, BuiltInLibraries.ANDROIDX_APPCOMPAT);
        BuiltInLibraryManager manager = resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT);
        assertFalse(manager.containsLibrary(BuiltInLibraries.ANDROIDX_APPCOMPAT));
        assertTrue(
                "Excluding a library must still expand its required dependencies",
                manager.containsLibrary(BuiltInLibraries.ANDROIDX_CORE));
        assertConfigUnchanged();
    }

    @Test
    public void enabledExclusionOmitsATransitiveLibraryButRetainsItsChildren() throws Exception {
        configure(true, BuiltInLibraries.ANDROIDX_CORE);
        BuiltInLibraryManager manager = resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT);
        assertTrue(manager.containsLibrary(BuiltInLibraries.ANDROIDX_APPCOMPAT));
        assertFalse(manager.containsLibrary(BuiltInLibraries.ANDROIDX_CORE));
        String[] children =
                BuiltInLibraryUtils.getKnownDependencies(BuiltInLibraries.ANDROIDX_CORE);
        assertTrue("Fixture must exercise an excluded library with children", children.length > 0);
        for (String child : children) assertTrue(child, manager.containsLibrary(child));
        assertConfigUnchanged();
    }

    @Test
    public void missingConfigurationDoesNotExcludeOrCreateAConfigFile() {
        assertFalse(configFile.exists());
        BuiltInLibraryManager manager = resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT);
        assertTrue(manager.containsLibrary(BuiltInLibraries.ANDROIDX_APPCOMPAT));
        assertTrue(manager.containsLibrary(BuiltInLibraries.ANDROIDX_CORE));
        assertFalse(
                "Dependency selection must not create an optional config file",
                configFile.exists());
    }

    @Test
    public void subsequentBuildsHonorFlagChangesWhileRetainingTheSavedList() throws Exception {
        for (boolean enabled : new boolean[] {true, false, true}) {
            configure(enabled, BuiltInLibraries.GSON);
            BuiltInLibraryManager manager = resolve(BuiltInLibraries.GSON);
            assertEquals(
                    "Each build must honor the current exclusion flag",
                    !enabled,
                    manager.containsLibrary(BuiltInLibraries.GSON));
            var config = ExcludeBuiltInLibrariesConfig.readConfig(projectId);
            assertNotNull(config);
            assertEquals(Boolean.valueOf(enabled), config.first);
            assertEquals(1, config.second.size());
            assertEquals(BuiltInLibraries.GSON, config.second.get(0).getName());
            assertConfigUnchanged();
        }
    }

    @Test
    public void gradleExportHonorsFlagChangesWhileRetainingTheSavedList() throws Exception {
        BuildConfig metadata = new BuildConfig();
        metadata.sc_id = projectId;
        metadata.packageName = "test.gradle.exclusions";
        metadata.versionCode = "1";
        metadata.versionName = "1.0";
        metadata.isGsonUsed = true;

        String defaultGradle =
                GradleFileGenerator.getBuildGradleString(34, 26, "34", metadata, false);
        assertTrue(defaultGradle.contains("implementation 'com.google.code.gson:gson:"));
        assertFalse(configFile.exists());

        configure(true, BuiltInLibraries.GSON);
        String enabledGradle =
                GradleFileGenerator.getBuildGradleString(34, 26, "34", metadata, false);
        assertFalse(enabledGradle.contains("implementation 'com.google.code.gson:gson:"));
        assertConfigUnchanged();

        configure(false, BuiltInLibraries.GSON);
        assertEquals(
                defaultGradle,
                GradleFileGenerator.getBuildGradleString(34, 26, "34", metadata, false));
        assertConfigUnchanged();

        configure(true, BuiltInLibraries.GSON);
        assertEquals(
                enabledGradle,
                GradleFileGenerator.getBuildGradleString(34, 26, "34", metadata, false));
        assertConfigUnchanged();
    }

    @Test
    public void gradleExportKeepsAppCompatAndMaterialIndependent() throws Exception {
        configure(true, BuiltInLibraries.ANDROIDX_APPCOMPAT, BuiltInLibraries.ANDROIDX_CORE);
        String gradle = gradleWithAppCompat();
        assertFalse(gradle.contains("implementation 'androidx.appcompat:appcompat:"));
        assertTrue(gradle.contains("implementation 'com.google.android.material:material:"));
        assertTrue(gradle.contains("exclude group: 'androidx.core', module: 'core'"));

        configure(true, BuiltInLibraries.MATERIAL);
        gradle = gradleWithAppCompat();
        assertTrue(gradle.contains("implementation 'androidx.appcompat:appcompat:"));
        assertFalse(gradle.contains("implementation 'com.google.android.material:material:"));
    }

    @Test
    public void gradleExportHonorsWidgetExclusionsAndMavenReplacements() throws Exception {
        configure(
                true, BuiltInLibraries.WAVE_SIDE_BAR, BuiltInLibraries.ANDROIDX_SWIPEREFRESHLAYOUT);
        var metadata = appCompatProject();
        metadata.constVarComponent.isWaveSideBarUsed = true;
        metadata.constVarComponent.isSwipeRefreshLayoutUsed = true;
        var manager = new BuiltInLibraryManager(projectId);
        ExtLibSelected.addUsedDependencies(metadata.constVarComponent, manager);
        Path sidebar = projectDirectory.toPath().resolve(BuiltInLibraries.WAVE_SIDE_BAR + ".aar");
        try {
            GradleLocalLibraries.copyBuiltInAars(
                    InstrumentationRegistry.getInstrumentation().getTargetContext().getAssets(),
                    manager,
                    projectDirectory.toPath());
            assertFalse(Files.exists(sidebar));
        } finally {
            Files.deleteIfExists(sidebar);
        }

        String gradle = GradleFileGenerator.getBuildGradleString(34, 26, "34", metadata, false);
        assertFalse(gradle.contains("implementation 'androidx.swiperefreshlayout:"));
        assertTrue(gradle.contains("exclude group: 'androidx.swiperefreshlayout'"));

        String replacement = "androidx.swiperefreshlayout:swiperefreshlayout:1.1.0";
        Files.write(
                Paths.get(SketchwarePaths.getProjectLocalLibraryPath(projectId)),
                ("[{\"dependency\":\"" + replacement + "\"}]").getBytes(StandardCharsets.UTF_8));
        gradle = GradleFileGenerator.getBuildGradleString(34, 26, "34", metadata, false);
        assertTrue(gradle.contains("implementation '" + replacement + "'"));
        assertFalse(gradle.contains("exclude group: 'androidx.swiperefreshlayout'"));
        assertConfigUnchanged();

        configure(false, BuiltInLibraries.ANDROIDX_SWIPEREFRESHLAYOUT);
        gradle = GradleFileGenerator.getBuildGradleString(34, 26, "34", metadata, false);
        assertTrue(gradle.contains("implementation '" + replacement + "'"));
        assertFalse(gradle.contains("androidx.swiperefreshlayout:swiperefreshlayout:1.0.0"));
    }

    @Test
    public void gradleExportPacksOnlyLibrariesWithoutMavenCoordinates() throws Exception {
        String libraryName = "gradle-test-" + UUID.randomUUID();
        Path library = SketchwarePaths.getLocalLibsFallbackDir().toPath().resolve(libraryName);
        Path output =
                Files.createTempDirectory(
                        InstrumentationRegistry.getInstrumentation()
                                .getTargetContext()
                                .getCacheDir()
                                .toPath(),
                        "gradle-local-libs-");
        Files.createDirectories(library.getParent());
        Files.createDirectory(library);
        Path jar = library.resolve("classes.jar");
        Path namespace = library.resolve("config");
        Path aar = output.resolve("local-library-1.aar");
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
                zip.finish();
            }
            Files.write(namespace, "test.export.library".getBytes(StandardCharsets.UTF_8));
            var catalog =
                    String.format(
                            """
                            [{"name":"%s"},{"dependency":"androidx.core:core:1.16.0"},
                             {"name":"%s-missing","dependency":"test.sample:remote:1.0"}]
                    """,
                            libraryName, libraryName);
            Files.write(
                    Paths.get(SketchwarePaths.getProjectLocalLibraryPath(projectId)),
                    catalog.getBytes(StandardCharsets.UTF_8));
            configure(true, BuiltInLibraries.ANDROIDX_CORE);

            // Export initializes the on-device libraries before generating build.gradle.
            assertEquals(1, new ManageLocalLibrary(projectId).list.size());
            String gradle = gradleWithAppCompat();
            assertTrue(gradle.contains("'*.aar'"));
            assertTrue(gradle.contains("implementation 'androidx.core:core:1.16.0'"));
            assertTrue(gradle.contains("implementation 'test.sample:remote:1.0'"));
            assertFalse(gradle.contains("exclude group: 'androidx.core', module: 'core'"));
            GradleLocalLibraries.copyAars(projectId, output);
            assertFalse(Files.exists(output.resolve("local-library-2.aar")));
            try (ZipFile zip = new ZipFile(aar.toFile())) {
                assertNotNull(zip.getEntry("classes.jar"));
                try (var manifest =
                        new BufferedReader(
                                new InputStreamReader(
                                        zip.getInputStream(zip.getEntry("AndroidManifest.xml")),
                                        StandardCharsets.UTF_8))) {
                    assertTrue(manifest.readLine().contains("package=\"test.export.library\""));
                }
            }
        } finally {
            Files.deleteIfExists(aar);
            Files.delete(output);
            Files.deleteIfExists(jar);
            Files.deleteIfExists(namespace);
            Files.deleteIfExists(library.resolve("packages.txt"));
            Files.delete(library);
        }
    }

    @Test
    public void gradleExportMovesTheBundledFutureInterfaceToMaven() throws Exception {
        String name = "gradle-test-" + UUID.randomUUID();
        Path library = SketchwarePaths.getLocalLibsFallbackDir().toPath().resolve(name);
        Path jars = library.resolve("libs");
        Path jar = jars.resolve("futures.jar");
        Path classes = library.resolve("classes.jar");
        Path catalog = Paths.get(SketchwarePaths.getProjectLocalLibraryPath(projectId));
        Path output = projectDirectory.toPath().resolve("export-libs");
        Path aar = output.resolve("local-library-1.aar");
        String future = "com/google/common/util/concurrent/ListenableFuture.class";
        String provider = "implementation 'com.google.guava:listenablefuture:1.0'";
        Files.createDirectories(jars);
        try {
            Files.write(
                    catalog, ("[{\"name\":\"" + name + "\"}]").getBytes(StandardCharsets.UTF_8));
            assertFalse(gradleWithAppCompat().contains(provider));
            try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
                zip.putNextEntry(new ZipEntry(future));
                zip.closeEntry();
                zip.putNextEntry(new ZipEntry("example/Task.class"));
                zip.write(42);
                zip.closeEntry();
            }
            byte[] original = Files.readAllBytes(jar);
            Files.write(classes, original);
            String gradle = gradleWithAppCompat();
            assertTrue(gradle.contains(provider));
            assertTrue(gradle.contains("replacedBy('com.google.guava:guava')"));
            GradleLocalLibraries.copyAars(projectId, output);
            try (var archive = new ZipFile(aar.toFile())) {
                for (String entry : List.of("classes.jar", "libs/futures.jar")) {
                    try (var filtered =
                            new ZipInputStream(archive.getInputStream(archive.getEntry(entry)))) {
                        assertEquals("example/Task.class", filtered.getNextEntry().getName());
                        assertEquals(42, filtered.read());
                        assertNull(filtered.getNextEntry());
                    }
                }
            }
            assertArrayEquals(original, Files.readAllBytes(jar));
            assertArrayEquals(original, Files.readAllBytes(classes));
            Files.write(
                    catalog,
                    ("[{\"name\":\"" + name + "\",\"dependency\":\"test.export:futures:1.0\"}]")
                            .getBytes(StandardCharsets.UTF_8));
            assertFalse(gradleWithAppCompat().contains(provider));
        } finally {
            Files.deleteIfExists(aar);
            Files.deleteIfExists(output);
            Files.deleteIfExists(classes);
            Files.deleteIfExists(jar);
            Files.delete(jars);
            Files.delete(library);
        }
    }

    @Test
    public void gradleExportFindsMavenCoordinateEvenWhenPrimaryDirectoryExists() throws Exception {
        String libraryName = "gradle-test-" + UUID.randomUUID();
        Path primary = SketchwarePaths.getLocalLibsDir().toPath().resolve(libraryName);
        Path fallback = SketchwarePaths.getLocalLibsFallbackDir().toPath().resolve(libraryName);
        Path primaryCoordinate = primary.resolve("maven-coordinate");
        Path fallbackCoordinate = fallback.resolve("maven-coordinate");
        Path output = projectDirectory.toPath().resolve("export-libs");
        Files.createDirectories(primary.getParent());
        Files.createDirectories(fallback.getParent());
        Files.createDirectory(primary);
        try {
            Files.createDirectory(fallback);
            Files.write(
                    fallbackCoordinate, "test.export:sample:1.0".getBytes(StandardCharsets.UTF_8));
            Files.write(
                    Paths.get(SketchwarePaths.getProjectLocalLibraryPath(projectId)),
                    String.format("[{\"name\":\"%s\"}]", libraryName)
                            .getBytes(StandardCharsets.UTF_8));

            assertTrue(gradleWithAppCompat().contains("implementation 'test.export:sample:1.0'"));
            GradleLocalLibraries.copyAars(projectId, output);
            assertFalse(Files.exists(output));

            Files.write(
                    primaryCoordinate, "test.export:sample:2.0".getBytes(StandardCharsets.UTF_8));
            String gradle = gradleWithAppCompat();
            assertTrue(gradle.contains("implementation 'test.export:sample:2.0'"));
            assertFalse(gradle.contains("implementation 'test.export:sample:1.0'"));
        } finally {
            Files.deleteIfExists(primaryCoordinate);
            Files.deleteIfExists(fallbackCoordinate);
            Files.deleteIfExists(fallback);
            Files.delete(primary);
        }
    }

    private String gradleWithAppCompat() {
        return GradleFileGenerator.getBuildGradleString(34, 26, "34", appCompatProject(), false);
    }

    private BuildConfig appCompatProject() {
        BuildConfig metadata = new BuildConfig();
        metadata.sc_id = projectId;
        metadata.packageName = "test.gradle.exclusions";
        metadata.versionCode = "1";
        metadata.versionName = "1.0";
        metadata.isAppCompatEnabled = true;
        return metadata;
    }

    @Test
    public void mutuallyExcludedRealLibrariesDoNotCauseUnboundedRecursion() throws Exception {
        assertTrue(
                List.of(BuiltInLibraryUtils.getKnownDependencies(BuiltInLibraries.ANDROIDX_CORE))
                        .contains(BuiltInLibraries.ANDROIDX_CORE_KTX));
        assertTrue(
                List.of(
                                BuiltInLibraryUtils.getKnownDependencies(
                                        BuiltInLibraries.ANDROIDX_CORE_KTX))
                        .contains(BuiltInLibraries.ANDROIDX_CORE));
        List<String> expected = names(resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT));
        expected.removeAll(
                List.of(BuiltInLibraries.ANDROIDX_CORE, BuiltInLibraries.ANDROIDX_CORE_KTX));
        configure(true, BuiltInLibraries.ANDROIDX_CORE, BuiltInLibraries.ANDROIDX_CORE_KTX);
        BuiltInLibraryManager manager;
        try {
            manager = resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT);
        } catch (StackOverflowError expectedBeforeFix) {
            status("excluded_dependency_cycle_overflow", "captured");
            fail(
                    "The real core/core-ktx exclusion cycle must terminate without overflowing the build thread");
            return;
        }
        assertEquals(
                "Only the selected libraries should be removed; dependency order must remain stable",
                expected,
                names(manager));
        assertConfigUnchanged();
    }

    @Test
    public void sharedExcludedDependencyIsExpandedOnlyOnce() throws Exception {
        List<String> expected = names(resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT));
        expected.remove(BuiltInLibraries.ANDROIDX_CORE);
        CountingLibrary core = observe(BuiltInLibraries.ANDROIDX_CORE);
        configure(true, BuiltInLibraries.ANDROIDX_CORE);
        BuiltInLibraryManager manager = resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT);
        status("excluded_core_expansions", Integer.toString(core.expansions));
        assertEquals(expected, names(manager));
        assertEquals(
                "An excluded common dependency must not be expanded for every incoming path",
                1,
                core.expansions);
        assertConfigUnchanged();
    }

    @Test
    public void requestingAnExcludedRootAgainDoesNotExpandItsDependenciesAgain() throws Exception {
        CountingLibrary root = observe(BuiltInLibraries.ANDROIDX_APPCOMPAT);
        configure(true, BuiltInLibraries.ANDROIDX_APPCOMPAT);
        BuiltInLibraryManager manager = resolve(BuiltInLibraries.ANDROIDX_APPCOMPAT);
        List<String> firstResult = names(manager);
        manager.addLibrary(BuiltInLibraries.ANDROIDX_APPCOMPAT);
        status("excluded_root_expansions", Integer.toString(root.expansions));
        assertEquals(firstResult, names(manager));
        assertFalse(manager.containsLibrary(BuiltInLibraries.ANDROIDX_APPCOMPAT));
        assertEquals(
                "Repeated roots must preserve the result without repeating the excluded subtree",
                1,
                root.expansions);
        assertConfigUnchanged();
    }

    private CountingLibrary observe(String name) {
        for (int i = 0; i < BuiltInLibraries.KNOWN_BUILT_IN_LIBRARIES.length; i++) {
            BuiltInLibrary original = BuiltInLibraries.KNOWN_BUILT_IN_LIBRARIES[i];
            if (name.equals(original.getName())) {
                CountingLibrary counted = new CountingLibrary(original);
                BuiltInLibraries.KNOWN_BUILT_IN_LIBRARIES[i] = counted;
                return counted;
            }
        }
        throw new AssertionError("The real catalog entry is missing: " + name);
    }

    private static final class CountingLibrary extends BuiltInLibrary {
        int expansions;

        CountingLibrary(BuiltInLibrary source) {
            super(
                    source.getName(),
                    source.getDependencyNames(),
                    source.getPackageName().orElse(null));
        }

        @Override
        public List<String> getDependencyNames() {
            expansions++;
            return super.getDependencyNames();
        }
    }

    private static void status(String name, String value) {
        Bundle status = new Bundle();
        status.putString(name, value);
        InstrumentationRegistry.getInstrumentation().sendStatus(0, status);
    }

    private void configure(boolean enabled, String... names) throws Exception {
        ArrayList<BuiltInLibrary> selection = new ArrayList<>();
        for (String name : names) selection.add(BuiltInLibrary.ofName(name).orElseThrow());
        ExcludeBuiltInLibrariesConfig.saveConfig(projectId, enabled, selection);
        Files.setLastModifiedTime(configFile.toPath(), FileTime.fromMillis(1_000_000_000_000L));
        expectedBytes = Files.readAllBytes(configFile.toPath());
        expectedModified = configFile.lastModified();
    }

    private BuiltInLibraryManager resolve(String root) {
        BuiltInLibraryManager manager = new BuiltInLibraryManager(projectId);
        manager.addLibrary(root);
        return manager;
    }

    private static List<String> names(BuiltInLibraryManager manager) {
        ArrayList<String> names = new ArrayList<>();
        for (pro.sketchware.core.library.BuiltInLibrary library : manager.getLibraries())
            names.add(library.getName());
        return names;
    }

    private void assertConfigUnchanged() throws Exception {
        assertArrayEquals(expectedBytes, Files.readAllBytes(configFile.toPath()));
        assertEquals(
                "Selecting build inputs must not rewrite exclusion settings",
                expectedModified,
                configFile.lastModified());
    }
}
