package pro.sketchware.activities.design;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.nio.file.Files;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.util.io.EncryptedFileUtil;

@RunWith(AndroidJUnit4.class)
public class ProjectBackupReadTest {
    @Test
    public void failedFirstLibraryReadDoesNotBlockTheNextProject() throws Exception {
        try (var first = new ProjectEditorPersistenceTest.Fixture();
                var second = new ProjectEditorPersistenceTest.Fixture()) {
            first.seed(false, false);
            second.seed(false, false);
            Files.write(first.backup.toPath().resolve("library"), new byte[] {'?'});
            var previous = first.snapshot();
            ProjectDataManager.clearAll();
            assertFalse(ProjectDataManager.getLibraryManager(first.id).canSave());
            assertTrue(ProjectDataManager.getLibraryManager(second.id).canSave());
            first.assertUnchanged(previous);
        }
    }

    @Test
    public void failedLibraryReloadProtectsTheOpenDraft() throws Exception {
        try (var first = new ProjectEditorPersistenceTest.Fixture();
                var second = new ProjectEditorPersistenceTest.Fixture()) {
            first.seed(false, false);
            ProjectDataManager.clearAll();
            var libraries = ProjectDataManager.getLibraryManager(first.id);
            libraries.getCompat().configurations.put("theme", "Dark");
            Files.write(first.backup.toPath().resolve("library"), new byte[] {'?'});
            libraries.loadFromBackup();
            assertFalse(libraries.canSave());
            assertThrows(
                    IllegalStateException.class,
                    () -> ProjectDataManager.getLibraryManager(second.id));
            assertSame(libraries, ProjectDataManager.getLibraryManager(first.id));
            assertEquals("Dark", libraries.getCompat().configurations.get("theme"));
        }
    }

    @Test
    public void recoveryReadsTheCurrentBackupOnceAndIgnoresEmptyOrIdenticalCopies()
            throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.clearAll();
            ProjectDataManager.reloadProjectFromData(project.id);
            var data = ProjectDataManager.getProjectDataManager(project.id);
            var backup = project.backup.toPath().resolve("logic");
            Files.createFile(backup);
            assertFalse(ProjectDataManager.hasProjectBackup(project.id));
            Files.write(backup, Files.readAllBytes(project.data.toPath().resolve("logic")));
            assertFalse(ProjectDataManager.hasProjectBackup(project.id));

            var io =
                    new EncryptedFileUtil() {
                        int reads;

                        @Override
                        public byte[] readFileBytes(String path) {
                            if (path.equals(backup.toString())) reads++;
                            return super.readFileBytes(path);
                        }
                    };
            data.fileUtil = io;
            Files.write(backup, io.encryptString("@MainActivity.java_var\n2:restored\n", true));
            assertTrue(ProjectDataManager.loadProjectBackup(project.id));
            assertEquals(1, io.reads);
            assertTrue(data.hasVariable("MainActivity.java", 2, "restored"));

            Files.write(backup, io.encryptString("@MainActivity.java_var\n2:updated\n", true));
            assertTrue(ProjectDataManager.loadProjectBackup(project.id));
            assertEquals(2, io.reads);
            assertTrue(data.hasVariable("MainActivity.java", 2, "updated"));
        }
    }

    @Test
    public void freshEditorReloadsCanonicalDataAfterOpeningABackup() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            var io = new EncryptedFileUtil();
            Files.write(
                    project.backup.toPath().resolve("logic"),
                    io.encryptString("@MainActivity.java_var\n2:recovered\n", true));
            ProjectDataManager.clearAll();
            assertTrue(ProjectDataManager.loadProjectBackup(project.id));
            var data = ProjectDataManager.getProjectDataManager(project.id);
            assertTrue(data.hasVariable("MainActivity.java", 2, "recovered"));

            ProjectDataManager.reloadProjectFromData(project.id);
            assertTrue(data.hasVariable("MainActivity.java", 2, "initial"));
            assertFalse(data.hasVariable("MainActivity.java", 2, "recovered"));
        }
    }

    @Test
    public void unreadableNonemptyBackupBlocksSavingUntilRecoverySucceeds() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.clearAll();
            ProjectDataManager.reloadProjectFromData(project.id);
            var data = ProjectDataManager.getProjectDataManager(project.id);
            var backup = project.backup.toPath().resolve("logic");
            var files = data.fileUtil;
            byte[] contents = files.encryptString("@MainActivity.java_var\n2:recovered\n", true);
            Files.write(backup, contents);
            data.fileUtil =
                    new EncryptedFileUtil() {
                        @Override
                        public byte[] readFileBytes(String path) {
                            return path.equals(backup.toString())
                                    ? null
                                    : super.readFileBytes(path);
                        }
                    };
            assertTrue(ProjectDataManager.hasProjectBackup(project.id));
            assertFalse(ProjectDataManager.loadProjectBackup(project.id));
            assertFalse(data.canSave());
            assertFalse(data.saveAllBackup());
            assertArrayEquals(contents, Files.readAllBytes(backup));

            data.fileUtil = files;
            assertTrue(ProjectDataManager.loadProjectBackup(project.id));
            assertTrue(data.hasVariable("MainActivity.java", 2, "recovered"));
        }
    }

    @Test
    public void invalidBackupCannotFallThroughToHealthyProjectData() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            var io = new EncryptedFileUtil();
            Files.write(
                    project.backup.toPath().resolve("logic"),
                    io.encryptString("@MainActivity.java_var\ninvalid:broken\n", true));
            ProjectDataManager.clearAll();
            assertFalse(ProjectDataManager.getProjectDataManager(project.id).canSave());
        }
    }
}
