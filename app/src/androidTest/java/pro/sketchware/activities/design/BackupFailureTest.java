package pro.sketchware.activities.design;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.SystemClock;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.activities.base.PermissionResultTestActivity;
import pro.sketchware.activities.main.fragments.projects.BackupFactory;
import pro.sketchware.activities.main.fragments.projects.BackupRestoreManager;
import pro.sketchware.activities.main.fragments.projects.SingleCopyTask;
import pro.sketchware.core.library.LocalLibrariesUtil;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.settings.ApplicationSettings;

@RunWith(AndroidJUnit4.class)
public class BackupFailureTest {
    private static final Context CONTEXT =
            InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test(timeout = 30000)
    public void importedBackupDeletesItsCopyAfterRestoreAndKeepsTheOriginal() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject();
                var scenario = ActivityScenario.launch(PermissionResultTestActivity.class)) {
            source.fixture.seed(false, false);
            File original = backup(source.id());
            byte[] contents = Files.readAllBytes(original.toPath());
            String restoredId = ProjectListManager.getNextProjectId();
            assertNull(ProjectListManager.getProjectById(restoredId));
            Path copy = importCopy(original.getName(), contents);
            try {
                restoreImport(scenario, copy);
                awaitImport(() -> Files.notExists(copy.getParent()));
                assertNotNull(ProjectListManager.getProjectById(restoredId));
                assertArrayEquals(contents, Files.readAllBytes(original.toPath()));
            } finally {
                ProjectListManager.deleteProject(CONTEXT, restoredId);
                Files.deleteIfExists(copy);
                Files.deleteIfExists(copy.getParent());
            }
        }
    }

    @Test(timeout = 30000)
    public void unreadableImportedBackupDeletesItsCopy() throws Exception {
        try (var scenario = ActivityScenario.launch(PermissionResultTestActivity.class)) {
            Path copy = importCopy("broken.swb", new byte[] {1, 2, 3});
            try {
                restoreImport(scenario, copy);
                awaitImport(() -> Files.notExists(copy.getParent()));
            } finally {
                Files.deleteIfExists(copy);
                Files.deleteIfExists(copy.getParent());
            }
        }
    }

    @Test(timeout = 30000)
    @SdkSuppress(minSdkVersion = 29)
    public void cancellingTheImportedLibraryPromptDeletesItsCopy() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject();
                var scenario = ActivityScenario.launch(PermissionResultTestActivity.class)) {
            source.fixture.seed(false, false);
            File original =
                    archiveWithLibrary(scope.backups, "cancelled.swb", source.id(), "test", 1);
            byte[] contents = Files.readAllBytes(original.toPath());
            Path copy = importCopy(original.getName(), contents);
            try {
                restoreImport(scenario, copy);
                String prompt =
                        BackupRestoreManager.getRestoreIntegratedLocalLibrariesMessage(
                                false, 0, 1, "cancelled");
                awaitImport(
                        () -> {
                            boolean[] clicked = {false};
                            scenario.onActivity(
                                    activity -> {
                                        for (var root : WindowInspector.getGlobalWindowViews()) {
                                            TextView message =
                                                    root.findViewById(android.R.id.message);
                                            if (root.isShown()
                                                    && message != null
                                                    && prompt.contentEquals(message.getText())) {
                                                assertTrue(Files.isRegularFile(copy));
                                                clicked[0] =
                                                        root.findViewById(android.R.id.button3)
                                                                .performClick();
                                                break;
                                            }
                                        }
                                    });
                            return clicked[0];
                        });
                awaitImport(() -> Files.notExists(copy.getParent()));
                assertArrayEquals(contents, Files.readAllBytes(original.toPath()));
            } finally {
                Files.deleteIfExists(copy);
                Files.deleteIfExists(copy.getParent());
            }
        }
    }

    private static Path importCopy(String name, byte[] contents) throws IOException {
        Path directory =
                Files.createTempDirectory(
                        CONTEXT.getCacheDir().toPath(), SingleCopyTask.CACHE_DIRECTORY_PREFIX);
        return Files.write(directory.resolve(name), contents);
    }

    private static void restoreImport(
            ActivityScenario<PermissionResultTestActivity> scenario, Path copy) {
        scenario.onActivity(
                activity -> {
                    activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    new BackupRestoreManager(activity).restoreImportedBackup(copy.toFile());
                });
    }

    private static void awaitImport(BooleanSupplier complete) {
        long deadline = SystemClock.uptimeMillis() + 10000;
        while (!complete.getAsBoolean()) {
            assertTrue(
                    "Timed out waiting for the imported backup",
                    SystemClock.uptimeMillis() < deadline);
            SystemClock.sleep(20);
        }
    }

    @Test
    public void restoreKeepsMavenDependenciesWithoutALocalFolder() throws Exception {
        try (var scope = new CustomBlockBackupTest.Scope();
                var source = new CustomBlockBackupTest.OwnedProject();
                var destination = new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            LocalLibrariesUtil.rewriteLocalLibFile(
                    source.id(), "[{\"dependency\":\"androidx.core:core:1.16.0\"}]");
            BackupFactory restore = new BackupFactory(destination.id());
            restore.restore(backup(source.id()));

            assertTrue(restore.getError(), restore.isRestoreSuccess());
            var libraries = LocalLibrariesUtil.getLocalLibraries(destination.id());
            assertEquals(1, libraries.size());
            assertEquals("androidx.core:core:1.16.0", libraries.get(0).get("dependency"));
        }
    }

    @Test
    public void projectWithoutADataDirectoryStillRoundTrips() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject();
                CustomBlockBackupTest.OwnedProject destination =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            for (String name : List.of("logic", "view", "file", "resource", "library")) {
                Files.delete(new File(source.fixture.data, name).toPath());
            }
            assertTrue(source.fixture.data.delete());
            try {
                File archive = backup(source.id());
                String[] entries = backupEntries(scope.backups);
                try (ZipFile zip = new ZipFile(archive)) {
                    assertNotNull(zip.getEntry("data/.nomedia"));
                }
                BackupFactory restore = new BackupFactory(destination.id());
                restore.restore(archive);

                assertTrue(restore.getError(), restore.isRestoreSuccess());
                assertTrue(
                        new File(SketchwarePaths.getProjectListPath(destination.id()), "project")
                                .isFile());
                assertTrue(destination.fixture.data.isDirectory());
                assertEquals(0, destination.fixture.data.list().length);
                assertFalse(source.fixture.data.exists());
                assertArrayEquals(entries, backupEntries(scope.backups));
            } finally {
                Files.createDirectories(source.fixture.data.toPath());
            }
        }
    }

    @Test
    public void failedBackupClearsPreviousSuccessAndKeepsExistingArchive() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            BackupFactory backup = new BackupFactory(source.id());
            backup.backup(CONTEXT, "copy-failure");
            File original = backup.getOutFile();
            assertNotNull(backup.getError(), original);
            byte[] originalBytes = Files.readAllBytes(original.toPath());
            Files.delete(
                    new File(SketchwarePaths.getProjectListPath(source.id()), "project").toPath());
            var sourceBeforeFailure = source.fixture.snapshot();

            backup.backup(CONTEXT, "copy-failure");

            assertNull(backup.getOutFile());
            assertFalse(backup.getError().isEmpty());
            assertArrayEquals(originalBytes, Files.readAllBytes(original.toPath()));
            source.fixture.assertUnchanged(sourceBeforeFailure);
            try (Stream<java.nio.file.Path> paths = Files.walk(scope.backups.toPath())) {
                assertEquals(1, paths.filter(path -> path.toString().endsWith(".swb")).count());
            }
            try (Stream<java.nio.file.Path> paths = Files.walk(scope.backups.toPath())) {
                assertFalse(
                        paths.anyMatch(
                                path -> path.getFileName().toString().startsWith(".backup-")));
            }
        }
    }

    @Test
    public void backupsKeepProjectNamesAndUseDefaultForPathTemplates() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            BackupFactory backup = new BackupFactory(source.id());
            backup.backup(CONTEXT, "my_demo");
            File original = backup.getOutFile();
            assertNotNull(backup.getError(), original);
            assertEquals("my_demo", original.getParentFile().getName());
            assertEquals("my_demo.swb", original.getName());
            byte[] originalBytes = Files.readAllBytes(original.toPath());

            backup.backup(CONTEXT, "my_demo");
            File duplicate = backup.getOutFile();
            assertNotNull(backup.getError(), duplicate);
            assertEquals(original.getParentFile(), duplicate.getParentFile());
            assertEquals("my_demo_2.swb", duplicate.getName());
            assertArrayEquals(originalBytes, Files.readAllBytes(original.toPath()));

            // Keep even a regressed write inside the fixture's owned backup directory.
            scope.settings.put(
                    ApplicationSettings.SETTING_BACKUP_DIRECTORY,
                    new File(scope.backups, "nested").getAbsolutePath());
            scope.settings.put(
                    ApplicationSettings.SETTING_BACKUP_FILENAME, "../../outside/$projectName");
            backup.backup(CONTEXT, "my_demo");
            File fallback = backup.getOutFile();
            assertNotNull(backup.getError(), fallback);
            assertEquals(
                    new File(scope.backups, "nested/my_demo").getCanonicalFile(),
                    fallback.getParentFile().getCanonicalFile());
            assertTrue(fallback.getName().startsWith("my_demo v"));
            assertFalse(new File(scope.backups, "outside").exists());

            backup.backup(CONTEXT, "a/b");
            assertNull(backup.getOutFile());
            assertFalse(backup.getError().isEmpty());
            assertFalse(backup.getError().contains("\n"));
            assertFalse(new File(scope.backups, "nested/ab").exists());
        }
    }

    @Test
    public void longBackupNamesFallBackAndDuplicateSuffixesFit() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            BackupFactory backup = new BackupFactory(source.id());
            scope.settings.put(ApplicationSettings.SETTING_BACKUP_FILENAME, "界".repeat(100));
            backup.backup(CONTEXT, "my_demo");
            File fallback = backup.getOutFile();
            assertNotNull(backup.getError(), fallback);
            assertTrue(fallback.getName().startsWith("my_demo v"));

            String prefix = "a".repeat(248);
            String stem = prefix + "界";
            scope.settings.put(ApplicationSettings.SETTING_BACKUP_FILENAME, stem);
            backup.backup(CONTEXT, "my_demo");
            File first = backup.getOutFile();
            assertNotNull(backup.getError(), first);
            assertEquals(stem + ".swb", first.getName());

            backup.backup(CONTEXT, "my_demo");
            File duplicate = backup.getOutFile();
            assertNotNull(backup.getError(), duplicate);
            assertEquals(prefix + "_2.swb", duplicate.getName());
            assertTrue(first.isFile());
        }
    }

    @Test
    public void unsafeLibraryNamesAreRejectedWhenBackingUpAndRestoring() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject();
                CustomBlockBackupTest.OwnedProject destination =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            Files.write(
                    new File(source.fixture.data, "local_library").toPath(),
                    ("[{\"name\":\"../../" + scope.token + "\"}]")
                            .getBytes(StandardCharsets.UTF_8));
            BackupFactory backup = new BackupFactory(source.id());
            backup.setBackupLocalLibs(true);

            backup.backup(CONTEXT, "unsafe-library");

            assertNull(backup.getOutFile());
            assertTrue(backup.getError().contains("Invalid local library name"));
            assertArrayEquals(
                    new String[0], backupEntries(new File(scope.backups, "unsafe-library")));

            File archive = backup(source.id());
            BackupFactory restore = new BackupFactory(destination.id());
            restore.restore(archive);

            assertFalse(restore.isRestoreSuccess());
            assertTrue(restore.getError().contains("Invalid local library name"));
            assertFalse(
                    new File(SketchwarePaths.getProjectListPath(destination.id()), "project")
                            .exists());
            assertArrayEquals(new String[0], backupEntries(destination.fixture.data));
        }
    }

    @Test
    public void failedRestoreDoesNotLeaveSharedLibrariesForTheNextArchive() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject();
                CustomBlockBackupTest.OwnedProject destination =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            String name = "BackupRt." + scope.token;
            Path primary = SketchwarePaths.getLocalLibsDir().toPath().resolve(name);
            Path fallback = SketchwarePaths.getLocalLibsFallbackDir().toPath().resolve(name);
            assertFalse(Files.exists(primary));
            assertFalse(Files.exists(fallback));
            File first = archiveWithLibrary(scope.backups, "first.swb", source.id(), name, 1);
            File second = archiveWithLibrary(scope.backups, "second.swb", source.id(), name, 2);
            Path project = new File(SketchwarePaths.getProjectListPath(destination.id())).toPath();
            Files.createDirectories(project);
            Path blocker = Files.write(project.resolve("keep"), new byte[] {9});
            BackupFactory restore = new BackupFactory(destination.id());
            restore.setBackupLocalLibs(true);
            try {
                restore.restore(first);
                assertFalse(restore.isRestoreSuccess());
                assertTrue(
                        restore.getError(),
                        restore.getError().contains("Restore target is not empty"));
                assertFalse(Files.exists(primary));
                assertFalse(Files.exists(fallback));
                assertArrayEquals(new byte[] {9}, Files.readAllBytes(blocker));

                Files.delete(blocker);
                restore.restore(second);
                assertTrue(restore.getError(), restore.isRestoreSuccess());
                assertTrue(Files.isRegularFile(project.resolve("project")));
                Path library = Files.isDirectory(primary) ? primary : fallback;
                assertArrayEquals(
                        new byte[] {2}, Files.readAllBytes(library.resolve("classes.jar")));
            } finally {
                for (Path library : List.of(primary, fallback)) {
                    Files.deleteIfExists(library.resolve("classes.jar"));
                    Files.deleteIfExists(library);
                }
            }
        }
    }

    @Test
    public void failedRestoreDoesNotLeaveFilesForTheNextArchive() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject();
                CustomBlockBackupTest.OwnedProject nextSource =
                        new CustomBlockBackupTest.OwnedProject();
                CustomBlockBackupTest.OwnedProject destination =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            nextSource.fixture.seed(false, false);
            Files.write(
                    new File(source.fixture.data, "custom_blocks").toPath(),
                    "[]".getBytes(StandardCharsets.UTF_8));
            Files.write(
                    new File(SketchwarePaths.getFontsResourcePath(), source.id() + "/first.ttf")
                            .toPath(),
                    new byte[] {1});
            File sourceFolder = new File(SketchwarePaths.getSoundsPath(), source.id() + "/samples");
            assertTrue(sourceFolder.mkdir());
            Files.write(new File(sourceFolder, "sound.wav").toPath(), new byte[] {1, 2, 3});
            File existingEntry =
                    new File(SketchwarePaths.getSoundsPath(), destination.id() + "/samples");
            File destinationFonts =
                    new File(SketchwarePaths.getFontsResourcePath(), destination.id());
            Files.write(existingEntry.toPath(), new byte[] {9});
            File archive = backup(source.id());
            File nextArchive = backup(nextSource.id());
            String[] entries = backupEntries(scope.backups);
            byte[] archiveBytes = Files.readAllBytes(archive.toPath());
            BackupFactory restore = new BackupFactory(destination.id());
            try {
                Files.delete(destination.fixture.data.toPath());
                restore.restore(archive);

                assertFalse(restore.isRestoreSuccess());
                assertFalse(
                        new File(SketchwarePaths.getProjectListPath(destination.id()), "project")
                                .exists());
                assertFalse(destination.fixture.data.exists());
                assertTrue(destinationFonts.isDirectory());
                assertFalse(new File(destinationFonts, "first.ttf").exists());
                assertArrayEquals(new byte[] {9}, Files.readAllBytes(existingEntry.toPath()));
                assertArrayEquals(archiveBytes, Files.readAllBytes(archive.toPath()));
                assertArrayEquals(entries, backupEntries(scope.backups));

                Files.delete(existingEntry.toPath());
                restore.restore(nextArchive);

                assertTrue(restore.getError(), restore.isRestoreSuccess());
                assertFalse(new File(destination.fixture.data, "custom_blocks").exists());
                assertFalse(new File(destinationFonts, "first.ttf").exists());
                assertFalse(existingEntry.exists());
                ProjectDataManager.reloadProjectFromData(destination.id());
                assertTrue(ProjectDataManager.canSaveProject(destination.id()));
                assertArrayEquals(entries, backupEntries(scope.backups));
            } finally {
                Files.createDirectories(destination.fixture.data.toPath());
            }
        }
    }

    @Test
    public void failedDataCopyRemovesFilesAlreadyCopied() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject();
                CustomBlockBackupTest.OwnedProject destination =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            File archive = backup(source.id());
            String[] entries = backupEntries(scope.backups);
            BackupFactory restore =
                    new BackupFactory(destination.id()) {
                        @Override
                        protected void copyRestoreData(File source, File destination)
                                throws IOException {
                            File withMissingEntry =
                                    new File(source.getPath()) {
                                        @Override
                                        public String[] list() {
                                            return new String[] {"logic", "missing-during-copy"};
                                        }
                                    };
                            var failure =
                                    assertThrows(
                                            NoSuchFileException.class,
                                            () ->
                                                    super.copyRestoreData(
                                                            withMissingEntry, destination));
                            assertTrue(new File(destination, "logic").isFile());
                            throw failure;
                        }
                    };

            restore.restore(archive);

            assertFalse(restore.isRestoreSuccess());
            assertFalse(
                    new File(SketchwarePaths.getProjectListPath(destination.id()), "project")
                            .exists());
            assertArrayEquals(new String[0], backupEntries(destination.fixture.data));
            assertArrayEquals(entries, backupEntries(scope.backups));
        }
    }

    @Test
    public void nextProjectIdSkipsAnUnpublishedDataDirectory() throws Exception {
        String id = ProjectListManager.getNextProjectId();
        var data = new File(SketchwarePaths.getDataPath(id)).toPath();
        Files.createDirectories(data.getParent());
        Files.createDirectory(data);
        try {
            assertFalse(id.equals(ProjectListManager.getNextProjectId()));
        } finally {
            Files.delete(data);
        }
    }

    @Test
    public void restoreRefusesToOverwriteAnExistingProject() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject();
                CustomBlockBackupTest.OwnedProject destination =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            destination.fixture.seed(false, false);
            Files.write(
                    new File(destination.fixture.data, "logic").toPath(),
                    "existing project".getBytes(StandardCharsets.UTF_8));
            var original = destination.fixture.snapshot();
            File archive = backup(source.id());

            BackupFactory restore = new BackupFactory(destination.id());
            restore.restore(archive);

            assertFalse(restore.isRestoreSuccess());
            assertFalse(restore.getError().isEmpty());
            destination.fixture.assertUnchanged(original);
        }
    }

    @Test
    public void malformedArchiveLeavesNoRestoreDirectory() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject destination =
                        new CustomBlockBackupTest.OwnedProject()) {
            File archive = new File(scope.backups, "broken.swb");
            Files.write(archive.toPath(), new byte[] {1, 2, 3});
            String[] entries = backupEntries(scope.backups);
            var original = destination.fixture.snapshot();

            BackupFactory restore = new BackupFactory(destination.id());
            restore.restore(archive);

            assertFalse(restore.isRestoreSuccess());
            assertFalse(restore.getError().isEmpty());
            assertArrayEquals(entries, backupEntries(scope.backups));
            assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(archive.toPath()));
            destination.fixture.assertUnchanged(original);
        }
    }

    @Test
    public void missingProjectNameClearsPreviousSuccessAndReportsTheError() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            BackupFactory backup = new BackupFactory(source.id());
            backup.backup(CONTEXT, "runtime-failure");
            File archive = backup.getOutFile();
            assertNotNull(backup.getError(), archive);
            byte[] bytes = Files.readAllBytes(archive.toPath());
            String[] entries = backupEntries(scope.backups);

            backup.backup(CONTEXT, null);

            assertNull(backup.getOutFile());
            assertFalse(backup.getError().isEmpty());
            assertArrayEquals(bytes, Files.readAllBytes(archive.toPath()));
            assertArrayEquals(entries, backupEntries(scope.backups));
        }
    }

    @Test
    public void runtimeRestoreFailureCleansItsDirectoryAndReportsTheError() throws Exception {
        try (CustomBlockBackupTest.Scope scope = new CustomBlockBackupTest.Scope();
                CustomBlockBackupTest.OwnedProject source =
                        new CustomBlockBackupTest.OwnedProject();
                CustomBlockBackupTest.OwnedProject destination =
                        new CustomBlockBackupTest.OwnedProject()) {
            source.fixture.seed(false, false);
            File archive = backup(source.id());
            byte[] bytes = Files.readAllBytes(archive.toPath());
            String[] entries = backupEntries(scope.backups);
            var original = destination.fixture.snapshot();
            File denied =
                    new File(archive.getAbsolutePath()) {
                        @Override
                        public String getPath() {
                            throw new SecurityException("Archive read denied");
                        }
                    };

            BackupFactory restore = new BackupFactory(destination.id());
            restore.restore(denied);

            assertFalse(restore.isRestoreSuccess());
            assertTrue(restore.getError().contains("Archive read denied"));
            assertArrayEquals(entries, backupEntries(scope.backups));
            assertArrayEquals(bytes, Files.readAllBytes(archive.toPath()));
            destination.fixture.assertUnchanged(original);
        }
    }

    private static File archiveWithLibrary(
            File directory, String filename, String sourceId, String library, int contents)
            throws IOException {
        File archive = new File(directory, filename);
        try (var zip = new ZipOutputStream(Files.newOutputStream(archive.toPath()))) {
            zip.putNextEntry(new ZipEntry("project"));
            Files.copy(
                    new File(SketchwarePaths.getProjectListPath(sourceId), "project").toPath(),
                    zip);
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("data/.nomedia"));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("local_libs/" + library + "/classes.jar"));
            zip.write(contents);
            zip.closeEntry();
        }
        return archive;
    }

    private static String[] backupEntries(File directory) {
        String[] entries = directory.list();
        assertNotNull(entries);
        Arrays.sort(entries);
        return entries;
    }

    private static File backup(String id) {
        BackupFactory backup = new BackupFactory(id);
        backup.backup(CONTEXT, "restore-failure");
        assertNotNull(backup.getError(), backup.getOutFile());
        return backup.getOutFile();
    }
}
