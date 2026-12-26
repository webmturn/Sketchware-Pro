package pro.sketchware.activities.design;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.activities.editor.manage.MediaImport;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.io.EncryptedFileUtil;

@RunWith(AndroidJUnit4.class)
public class MediaImportTest {
    @Test
    public void incompleteFontBackupStopsReplacementAndIsNotRestoredWithSounds() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var resources = ProjectDataManager.getResourceManager(project.id);
            var font =
                    Files.write(Paths.get(resources.getFontDirPath(), "old.ttf"), new byte[] {1});
            var replacement = Files.write(project.data.toPath().resolve("new.ttf"), new byte[] {2});
            var draft = List.of(imported("old", replacement));
            var temp = Paths.get(SketchwarePaths.getTempFontsPath(project.id));
            assertFalse(Files.exists(temp));
            var files = resources.fileUtil;
            try {
                assertTrue(resources.backupSounds());
                resources.fileUtil =
                        new EncryptedFileUtil() {
                            @Override
                            public void copyFile(String from, String to) throws IOException {
                                if (Paths.get(to).startsWith(temp))
                                    throw new IOException("font backup failed");
                                super.copyFile(from, to);
                            }
                        };
                assertThrows(IOException.class, () -> MediaImport.FONT.save(project.id, draft));
                assertFalse(Files.exists(temp));
                assertArrayEquals(new byte[] {1}, Files.readAllBytes(font));
                resources.restoreBackups();
                assertArrayEquals(new byte[] {1}, Files.readAllBytes(font));

                resources.fileUtil = files;
                MediaImport.FONT.save(project.id, draft);
                assertArrayEquals(new byte[] {2}, Files.readAllBytes(font));
                resources.restoreBackups();
                assertArrayEquals(new byte[] {1}, Files.readAllBytes(font));
            } finally {
                resources.fileUtil = files;
                resources.deleteTempDirs();
            }
        }
    }

    @Test
    public void missingSnapshotKeepsOtherEditsAndBackupsForRetry() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var resources = ProjectDataManager.getResourceManager(project.id);
            var sound =
                    Files.write(Paths.get(resources.getSoundDirPath(), "clip.wav"), new byte[] {1});
            var soundBackup = Paths.get(SketchwarePaths.getTempSoundsPath(project.id), "clip.wav");
            var fontsBackup = Paths.get(SketchwarePaths.getTempFontsPath(project.id));
            try {
                assertTrue(resources.backupSounds());
                assertTrue(resources.backupFonts());
                Files.write(sound, new byte[] {2});
                Files.delete(fontsBackup);
                assertThrows(IOException.class, resources::restoreBackups);
                assertArrayEquals(new byte[] {2}, Files.readAllBytes(sound));
                assertArrayEquals(new byte[] {1}, Files.readAllBytes(soundBackup));

                Files.createDirectory(fontsBackup);
                resources.restoreBackups();
                assertArrayEquals(new byte[] {1}, Files.readAllBytes(sound));
                assertFalse(resources.hasLazyBackup());
            } finally {
                resources.deleteTempDirs();
            }
        }
    }

    @Test
    public void failedLogicWriteRestoresFilesAndFontReferencesBeforeRetry() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(true, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var resources = ProjectDataManager.getResourceManager(project.id);
            var store = ProjectDataManager.getProjectDataManager(project.id);
            Path fontDir = Paths.get(resources.getFontDirPath());
            Path original = Files.write(fontDir.resolve("body.ttf"), new byte[] {1});
            Path replacement =
                    Files.write(project.data.toPath().resolve("new.ttf"), new byte[] {2});
            var oldList = resources.fonts;
            oldList.add(new ProjectResourceBean(1, "heading", "body.ttf"));
            var block = new BlockBean("1", "%m.textview %m.font", " ", "", "setTypeface");
            block.parameters.addAll(List.of("label", "heading"));
            store.putBlocks("MainActivity.java", "onCreate", new ArrayList<>(List.of(block)));
            var pending = imported("body", replacement);
            Path temp = Paths.get(SketchwarePaths.getTempFontsPath(project.id));
            assertFalse(Files.exists(temp));
            try {
                Path blocked = Files.createDirectory(project.backup.toPath().resolve("logic.tmp"));
                Path marker = Files.createFile(blocked.resolve("blocked"));
                var before = project.snapshot();
                assertThrows(
                        IOException.class,
                        () -> MediaImport.FONT.save(project.id, List.of(pending)));
                project.assertUnchanged(before);
                assertSame(oldList, resources.fonts);
                assertEquals("heading", block.parameters.get(1));

                Files.delete(marker);
                Files.delete(blocked);
                MediaImport.FONT.save(project.id, List.of(pending));
                assertEquals("default_font", block.parameters.get(1));
                assertTrue(project.read(project.backup, "logic").contains("default_font"));
                assertArrayEquals(new byte[] {2}, Files.readAllBytes(original));
            } finally {
                Files.deleteIfExists(temp.resolve("body.ttf"));
                Files.deleteIfExists(temp);
            }
        }
    }

    @Test
    public void failedFontImportPreservesTheCollectionAndCanBeRetried() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var resources = ProjectDataManager.getResourceManager(project.id);
            Path original =
                    Files.write(project.data.toPath().resolve("before.ttf"), new byte[] {1});
            Path target = Paths.get(resources.getFontDirPath(), "after.ttf");
            var pending = imported("after", original);
            Path backup = Paths.get(SketchwarePaths.getTempFontsPath(project.id));
            assertFalse(Files.exists(backup));
            try {
                Path blocked = Files.createDirectory(project.backup.toPath().resolve("resource"));
                assertThrows(
                        IOException.class,
                        () -> MediaImport.FONT.save(project.id, List.of(pending)));
                assertTrue(resources.fonts.isEmpty());
                assertFalse(Files.exists(target));
                assertTrue(pending.isNew);
                assertArrayEquals(new byte[] {1}, Files.readAllBytes(original));

                Files.delete(blocked);
                var saved = MediaImport.FONT.save(project.id, List.of(pending));
                assertFalse(saved.get(0).isNew);
                assertEquals("after.ttf", resources.getFontBean("after").resFullName);
                assertArrayEquals(new byte[] {1}, Files.readAllBytes(target));
                assertArrayEquals(new byte[] {1}, Files.readAllBytes(original));
            } finally {
                Files.deleteIfExists(backup);
            }
        }
    }

    @Test
    public void missingSoundDoesNotReplaceAnExistingFileOrPublishTheBatch() throws Exception {
        try (var project = new ProjectEditorPersistenceTest.Fixture()) {
            project.seed(false, false);
            ProjectDataManager.reloadProjectFromData(project.id);
            var resources = ProjectDataManager.getResourceManager(project.id);
            Path original = Files.write(project.data.toPath().resolve("clip.MP3"), new byte[] {1});
            Path target =
                    Files.write(Paths.get(resources.getSoundDirPath(), "clip.mp3"), new byte[] {2});
            var batch =
                    List.of(
                            imported("clip", original),
                            imported("missing", project.data.toPath().resolve("missing.mp3")));
            assertThrows(IOException.class, () -> MediaImport.SOUND.save(project.id, batch));
            assertTrue(resources.sounds.isEmpty());
            assertArrayEquals(new byte[] {2}, Files.readAllBytes(target));
            assertArrayEquals(new byte[] {1}, Files.readAllBytes(original));
        }
    }

    private static ProjectResourceBean imported(String name, Path file) {
        var item =
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, name, file.toString());
        item.isNew = true;
        return item;
    }
}
