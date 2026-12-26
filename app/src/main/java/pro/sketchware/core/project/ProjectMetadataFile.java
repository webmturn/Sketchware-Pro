package pro.sketchware.core.project;

import android.util.Log;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.function.Consumer;
import pro.sketchware.core.settings.ApplicationSettings;
import pro.sketchware.util.io.EncryptedFileUtil;

record ProjectMetadataFile(String path, byte[] backupBytes, boolean readFailed) {
    static ProjectMetadataFile data(EncryptedFileUtil files, String id, String name) {
        String path = SketchwarePaths.getDataPath(id) + File.separator + name;
        return files.exists(path) ? new ProjectMetadataFile(path, null, false) : null;
    }

    static ProjectMetadataFile backup(EncryptedFileUtil files, String id, String name) {
        String path = SketchwarePaths.getBackupPath(id) + File.separator + name;
        if (!files.exists(path)) return null;
        byte[] bytes = files.readFileBytes(path);
        // readFileBytes returns null for both empty files and I/O errors.
        boolean readFailed = bytes == null || bytes.length == 0;
        if (readFailed && new File(path).length() == 0) return null;
        return new ProjectMetadataFile(path, bytes, readFailed);
    }

    static ProjectMetadataFile changedBackup(EncryptedFileUtil files, String id, String name) {
        ProjectMetadataFile backup = backup(files, id, name);
        if (backup == null || backup.readFailed) return backup;
        String dataPath = SketchwarePaths.getDataPath(id) + File.separator + name;
        return Arrays.equals(backup.backupBytes, files.readFileBytes(dataPath)) ? null : backup;
    }

    // False means no file was selected. A failed parse must block saving, never trigger a fallback.
    static boolean loadIfPresent(
            ProjectMetadataFile file,
            EncryptedFileUtil files,
            ProjectLoadState state,
            Parser parser) {
        if (file == null) return false;
        try {
            state.read(
                    () -> {
                        try (BufferedReader reader = file.open(files)) {
                            parser.parse(reader);
                        }
                    });
        } catch (IOException e) {
            Log.e("ProjectMetadataFile", "Failed to load " + file.path, e);
        }
        return true;
    }

    static boolean write(EncryptedFileUtil files, String path, Consumer<StringBuilder> serialize) {
        StringBuilder content = new StringBuilder();
        serialize.accept(content);
        try {
            boolean encrypt =
                    ApplicationSettings.isSettingEnabled(
                            ApplicationSettings.SETTING_PROJECT_DATA_ENCRYPTION);
            byte[] bytes = files.encryptString(content.toString(), encrypt);
            if (files.writeBytes(path, bytes)) return true;
            Log.e("ProjectMetadataFile", "Failed to write " + path);
        } catch (GeneralSecurityException | RuntimeException e) {
            Log.e("ProjectMetadataFile", "Failed to write " + path, e);
        }
        return false;
    }

    private BufferedReader open(EncryptedFileUtil files) throws IOException {
        byte[] bytes = backupBytes;
        if (bytes == null && !readFailed) bytes = files.readFileBytes(path);
        if (readFailed || (bytes == null && new File(path).length() > 0)) {
            throw new IOException("Failed to read project metadata: " + path);
        }
        return new BufferedReader(new StringReader(files.decryptToString(bytes)));
    }

    interface Parser {
        void parse(BufferedReader reader) throws IOException;
    }
}
