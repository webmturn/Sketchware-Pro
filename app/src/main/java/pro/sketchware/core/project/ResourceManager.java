package pro.sketchware.core.project;

import android.util.Log;
import com.bumptech.glide.load.Key;
import com.bumptech.glide.signature.ObjectKey;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.settings.ApplicationSettings;
import pro.sketchware.util.io.EncryptedFileUtil;

public class ResourceManager {
    private final ProjectLoadState loadState = new ProjectLoadState();

    public boolean canSave() {
        return loadState.canSave();
    }

    public IOException getLoadFailure() {
        return loadState.getFailure();
    }

    private static Key cacheSignature;

    public ArrayList<ProjectResourceBean> images;

    public ArrayList<ProjectResourceBean> sounds;

    public ArrayList<ProjectResourceBean> fonts;

    public String imageDirPath = "";

    public String soundDirPath = "";

    public String fontDirPath = "";

    public EncryptedFileUtil fileUtil;

    public String projectId;

    public Gson gson;

    private final Map<Path, Path> backups = new LinkedHashMap<>();

    public ResourceManager(String projectId) {
        this(
                projectId,
                SketchwarePaths.getImagesPath() + File.separator + projectId,
                SketchwarePaths.getSoundsPath() + File.separator + projectId,
                SketchwarePaths.getFontsResourcePath() + File.separator + projectId);
    }

    public ResourceManager(
            String projectId, String imageDirPath, String soundDirPath, String fontDirPath) {
        this.imageDirPath = imageDirPath;
        this.soundDirPath = soundDirPath;
        this.fontDirPath = fontDirPath;
        this.projectId = projectId;
        refreshCacheSignature();
        fileUtil = new EncryptedFileUtil(false);
        images = new ArrayList<>();
        sounds = new ArrayList<>();
        fonts = new ArrayList<>();
        gson = (new GsonBuilder()).excludeFieldsWithoutExposeAnnotation().create();
    }

    public static Key getCacheSignature() {
        if (cacheSignature == null) refreshCacheSignature();
        return cacheSignature;
    }

    public static void refreshCacheSignature() {
        cacheSignature = new ObjectKey(String.valueOf(System.currentTimeMillis()));
    }

    public static boolean isResourceFileName(String name) {
        return name != null
                && !name.isEmpty()
                && !name.equals(".")
                && !name.equals("..")
                && new File(name).getName().equals(name);
    }

    public void cleanupAllResources() {
        if (!canSave() || !ProjectDataManager.canSaveLoadedProject(projectId)) return;
        cleanupUnused(imageDirPath, images);
        cleanupUnused(soundDirPath, sounds);
        cleanupUnused(fontDirPath, fonts);
    }

    private static void cleanupUnused(String directory, List<ProjectResourceBean> resources) {
        File[] files = new File(directory).listFiles();
        if (files == null || files.length == 0) return;
        var names = new HashSet<String>();
        for (ProjectResourceBean resource : resources) {
            names.add(resource.resFullName);
        }
        for (File file : files) {
            if (file.isFile() && !names.contains(file.getName()) && !file.delete()) {
                Log.w("ResourceManager", "Could not delete unused resource " + file);
            }
        }
    }

    private byte[] encryptStringForStorage(String content, String filePath) throws IOException {
        try {
            return fileUtil.encryptString(
                    content,
                    ApplicationSettings.isSettingEnabled(
                            ApplicationSettings.SETTING_PROJECT_DATA_ENCRYPTION));
        } catch (GeneralSecurityException e) {
            throw new IOException("Failed to encrypt resource data file: " + filePath, e);
        }
    }

    private boolean loadIfPresent(ProjectMetadataFile file) {
        return ProjectMetadataFile.loadIfPresent(
                file, fileUtil, loadState, this::parseResourceData);
    }

    public void parseResourceData(BufferedReader reader) throws IOException {
        loadState.read(
                () -> {
                    ArrayList<ProjectResourceBean> parsedImages = new ArrayList<>();
                    ArrayList<ProjectResourceBean> parsedSounds = new ArrayList<>();
                    ArrayList<ProjectResourceBean> parsedFonts = new ArrayList<>();
                    parseResourceData(reader, parsedImages, parsedSounds, parsedFonts);
                    images = parsedImages;
                    sounds = parsedSounds;
                    fonts = parsedFonts;
                });
    }

    private void parseResourceData(
            BufferedReader reader,
            ArrayList<ProjectResourceBean> targetImages,
            ArrayList<ProjectResourceBean> targetSounds,
            ArrayList<ProjectResourceBean> targetFonts)
            throws IOException {
        StringBuilder contentBuffer = new StringBuilder();
        String sectionName = "";
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.length() <= 0) continue;
            if (line.charAt(0) == '@') {
                if (sectionName.length() > 0) {
                    parseResourceSection(
                            sectionName,
                            contentBuffer.toString(),
                            targetImages,
                            targetSounds,
                            targetFonts);
                    contentBuffer = new StringBuilder();
                }
                sectionName = line.substring(1);
                if (sectionName.trim().isEmpty())
                    throw new IOException("Empty project section header");
                continue;
            }
            if (sectionName.isEmpty() && !line.matches("[ \\t]*"))
                throw new IOException("Project data before a section header");
            contentBuffer.append(line);
            contentBuffer.append("\n");
        }
        if (sectionName.length() > 0)
            parseResourceSection(
                    sectionName, contentBuffer.toString(), targetImages, targetSounds, targetFonts);
    }

    public void copyImagesToDir(String destDir) throws IOException {
        copyResources(images, imageDirPath, destDir);
    }

    public void copyFontsToDir(String destDir) throws IOException {
        copyResources(fonts, fontDirPath, destDir);
    }

    public void copySoundsToDir(String destDir) throws IOException {
        copyResources(sounds, soundDirPath, destDir);
    }

    private void copyResources(
            List<ProjectResourceBean> resources, String source, String destination)
            throws IOException {
        IOException failure = getLoadFailure();
        if (failure != null) throw failure;
        if (resources.isEmpty()) return;
        Files.createDirectories(new File(destination).toPath());
        for (ProjectResourceBean resource : resources) {
            String name = resource.resFullName;
            if (!isResourceFileName(name))
                throw new IOException("Invalid resource filename: " + name);
            fileUtil.copyFile(
                    new File(source, name).getPath(),
                    new File(destination, name.toLowerCase(Locale.ROOT)).getPath());
        }
    }

    public void parseResourceSection(String sectionName, String sectionContent) {
        try {
            parseResourceSection(sectionName, sectionContent, images, sounds, fonts);
        } catch (IOException e) {
            loadState.failed(e);
            Log.w("ResourceManager", "Invalid section: " + sectionName, e);
            return;
        }
    }

    private void parseResourceSection(
            String sectionName,
            String sectionContent,
            ArrayList<ProjectResourceBean> targetImages,
            ArrayList<ProjectResourceBean> targetSounds,
            ArrayList<ProjectResourceBean> targetFonts)
            throws IOException {
        if (!sectionName.equals("images")
                && !sectionName.equals("sounds")
                && !sectionName.equals("fonts"))
            throw new IOException("Unknown resource section: " + sectionName);
        if (sectionContent.trim().length() <= 0) return;
        try (BufferedReader reader = new BufferedReader(new StringReader(sectionContent))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                if (line.trim().charAt(0) != '{')
                    throw new IOException("Expected a resource JSON object");
                ProjectResourceBean parsedResource = gson.fromJson(line, ProjectResourceBean.class);
                if (parsedResource == null || !isResourceFileName(parsedResource.resFullName)) {
                    throw new IOException("Invalid resource filename");
                }
                if (sectionName.equals("images")) {
                    targetImages.add(parsedResource);
                } else if (sectionName.equals("sounds")) {
                    targetSounds.add(parsedResource);
                } else if (sectionName.equals("fonts")) {
                    targetFonts.add(parsedResource);
                }
            }
        } catch (IOException | RuntimeException e) {
            throw new IOException("Invalid resource section '" + sectionName + "'", e);
        }
    }

    public final void serializeResources(StringBuilder buffer) {
        buffer.append("@images\n");
        for (ProjectResourceBean projectResourceBean : images) {
            buffer.append(gson.toJson(projectResourceBean, ProjectResourceBean.class));
            buffer.append("\n");
        }
        buffer.append("@sounds\n");
        for (ProjectResourceBean projectResourceBean : sounds) {
            buffer.append(gson.toJson(projectResourceBean, ProjectResourceBean.class));
            buffer.append("\n");
        }
        buffer.append("@fonts\n");
        for (ProjectResourceBean projectResourceBean : fonts) {
            buffer.append(gson.toJson(projectResourceBean, ProjectResourceBean.class));
            buffer.append("\n");
        }
    }

    public String getFontPath(String name) {
        ArrayList<ProjectResourceBean> fontsList = fonts;
        if (fontsList != null && fontsList.size() > 0)
            for (ProjectResourceBean projectResourceBean : fonts) {
                if (projectResourceBean.resName.equals(name))
                    return fontDirPath + File.separator + projectResourceBean.resFullName;
            }
        return "";
    }

    public ProjectResourceBean getFontBean(String name) {
        for (ProjectResourceBean projectResourceBean : fonts) {
            if (projectResourceBean.resName.equals(name)) return projectResourceBean;
        }
        return null;
    }

    public String getImagePath(String name) {
        ArrayList<ProjectResourceBean> imagesList = images;
        if (imagesList != null && imagesList.size() > 0)
            for (ProjectResourceBean projectResourceBean : images) {
                if (projectResourceBean.resName.equals(name))
                    return imageDirPath + File.separator + projectResourceBean.resFullName;
            }
        return "";
    }

    public ProjectResourceBean getImageBean(String name) {
        for (ProjectResourceBean projectResourceBean : images) {
            if (projectResourceBean.resName.equals(name)) return projectResourceBean;
        }
        return null;
    }

    public int getImageResType(String name) {
        ArrayList<ProjectResourceBean> imagesList = images;
        if (imagesList != null && imagesList.size() > 0)
            for (ProjectResourceBean projectResourceBean : images) {
                if (projectResourceBean.resName.equals(name)) return projectResourceBean.resType;
            }
        return -1;
    }

    public String getSoundPath(String name) {
        ArrayList<ProjectResourceBean> soundsList = sounds;
        if (soundsList != null && soundsList.size() > 0)
            for (ProjectResourceBean projectResourceBean : sounds) {
                if (projectResourceBean.resName.equals(name))
                    return soundDirPath + File.separator + projectResourceBean.resFullName;
            }
        return "";
    }

    public void deleteBackup() {
        String backupPath = SketchwarePaths.getBackupPath(projectId) + File.separator + "resource";
        fileUtil.deleteFileByPath(backupPath);
    }

    public ProjectResourceBean getSoundBean(String name) {
        for (ProjectResourceBean projectResourceBean : sounds) {
            if (projectResourceBean.resName.equals(name)) return projectResourceBean;
        }
        return null;
    }

    public String getFontDirPath() {
        return fontDirPath;
    }

    public ArrayList<String> getFontNames() {
        ArrayList<String> fontNames = new ArrayList<>();
        for (ProjectResourceBean bean : fonts) fontNames.add(bean.resName);
        return fontNames;
    }

    public boolean hasFont(String name) {
        for (ProjectResourceBean bean : fonts) {
            if (bean.resName.equals(name)) return true;
        }
        return false;
    }

    public String getImageDirPath() {
        return imageDirPath;
    }

    public boolean hasImage(String name) {
        for (ProjectResourceBean bean : images) {
            if (bean.resName.equals(name)) return true;
        }
        return false;
    }

    public ArrayList<String> getImageNames() {
        ArrayList<String> imageNames = new ArrayList<>();
        for (ProjectResourceBean bean : images) imageNames.add(bean.resName);
        return imageNames;
    }

    public boolean hasSound(String name) {
        for (ProjectResourceBean bean : sounds) {
            if (bean.resName.equals(name)) return true;
        }
        return false;
    }

    public String getSoundDirPath() {
        return soundDirPath;
    }

    public ArrayList<String> getSoundNames() {
        ArrayList<String> soundNames = new ArrayList<>();
        for (ProjectResourceBean bean : sounds) soundNames.add(bean.resName);
        return soundNames;
    }

    public boolean hasBackup() {
        return ProjectMetadataFile.changedBackup(fileUtil, projectId, "resource") != null;
    }

    public void loadFromBackup() {
        loadIfPresent(ProjectMetadataFile.backup(fileUtil, projectId, "resource"));
    }

    public boolean loadChangedBackup() {
        return loadIfPresent(ProjectMetadataFile.changedBackup(fileUtil, projectId, "resource"));
    }

    public void loadFromData() {
        loadIfPresent(ProjectMetadataFile.data(fileUtil, projectId, "resource"));
    }

    public void resetAll() {
        backups.clear();
        projectId = "";
        imageDirPath = "";
        soundDirPath = "";
        fontDirPath = "";
        images = new ArrayList<>();
        sounds = new ArrayList<>();
        fonts = new ArrayList<>();
    }

    public boolean backupImages() {
        return backup(imageDirPath, SketchwarePaths.getTempImagesPath(projectId));
    }

    public boolean backupSounds() {
        return backup(soundDirPath, SketchwarePaths.getTempSoundsPath(projectId));
    }

    public boolean backupFonts() {
        return backup(fontDirPath, SketchwarePaths.getTempFontsPath(projectId));
    }

    private boolean backup(String directory, String tempPath) {
        if (projectId.isEmpty()
                || !canSave()
                || !ProjectDataManager.canSaveLoadedProject(projectId)) {
            return false;
        }
        Path source = Paths.get(directory);
        Path temp = Paths.get(tempPath);
        if (backups.containsKey(source)) return Files.isDirectory(temp);
        try {
            if (Files.isDirectory(temp)) fileUtil.deleteDirectory(temp.toFile());
            Files.createDirectories(temp.getParent());
            Files.createDirectory(temp);
            try {
                if (!Files.notExists(source))
                    fileUtil.copyDirectory(source.toFile(), temp.toFile());
                backups.put(source, temp);
                return true;
            } finally {
                if (!backups.containsKey(source)) fileUtil.deleteDirectory(temp.toFile());
            }
        } catch (IOException e) {
            Log.w("ResourceManager", "Failed to back up " + source, e);
            return false;
        }
    }

    public boolean ensureBackedUp() {
        return backupImages() && backupSounds() && backupFonts();
    }

    public boolean hasLazyBackup() {
        return !backups.isEmpty();
    }

    public void deleteTempDirs() {
        for (Path temp : backups.values()) fileUtil.deleteDirectory(temp.toFile());
        backups.clear();
    }

    public void restoreBackups() throws IOException {
        // Keep the edited directories until every original has been put back.
        var edits = new LinkedHashMap<Path, Path>();
        try {
            for (var entry : backups.entrySet()) {
                Path directory = entry.getKey();
                Path original = entry.getValue();
                if (!Files.isDirectory(original))
                    throw new IOException("Missing backup: " + original);
                Path edited = directory.resolveSibling(".discard-" + UUID.randomUUID());
                if (!Files.notExists(directory)) Files.move(directory, edited);
                edits.put(directory, edited);
                Files.move(original, directory);
            }
        } catch (IOException | RuntimeException failure) {
            for (var edit : edits.entrySet()) {
                Path directory = edit.getKey();
                Path original = backups.get(directory);
                try {
                    if (Files.notExists(original)) Files.move(directory, original);
                    if (Files.exists(edit.getValue())) Files.move(edit.getValue(), directory);
                } catch (IOException | RuntimeException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
        backups.clear();
        for (Path edited : edits.values()) fileUtil.deleteDirectory(edited.toFile());
    }

    public boolean saveToData() {
        if (!canSave() || !ProjectDataManager.canSaveLoadedProject(projectId)) return false;
        String resourcePath = SketchwarePaths.getDataPath(projectId) + File.separator + "resource";
        StringBuilder contentBuffer = new StringBuilder();
        serializeResources(contentBuffer);
        try {
            boolean saved =
                    fileUtil.writeBytes(
                            resourcePath,
                            encryptStringForStorage(contentBuffer.toString(), resourcePath));
            if (!saved)
                Log.w(
                        "ResourceManager",
                        "Failed to write resource data for project "
                                + projectId
                                + " to "
                                + resourcePath);
            if (saved) deleteBackup();
            return saved;
        } catch (IOException | RuntimeException e) {
            Log.w(
                    "ResourceManager",
                    "Failed to save resource data for project " + projectId + " to " + resourcePath,
                    e);
        }
        return false;
    }

    public boolean saveToBackup() {
        if (!canSave() || !ProjectDataManager.canSaveLoadedProject(projectId)) return false;
        String backupPath = SketchwarePaths.getBackupPath(projectId) + File.separator + "resource";
        StringBuilder contentBuffer = new StringBuilder();
        serializeResources(contentBuffer);
        try {
            boolean saved =
                    fileUtil.writeBytes(
                            backupPath,
                            encryptStringForStorage(contentBuffer.toString(), backupPath));
            if (!saved)
                Log.w(
                        "ResourceManager",
                        "Failed to write resource backup for project "
                                + projectId
                                + " to "
                                + backupPath);
            return saved;
        } catch (IOException | RuntimeException e) {
            Log.w(
                    "ResourceManager",
                    "Failed to save resource backup for project " + projectId + " to " + backupPath,
                    e);
        }
        return false;
    }
}
