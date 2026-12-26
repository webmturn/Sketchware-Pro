package pro.sketchware.core.project;

import android.util.Log;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ProjectLibraryBean;
import pro.sketchware.core.settings.ApplicationSettings;
import pro.sketchware.util.io.EncryptedFileUtil;

public class ProjectFileManager {
    private final ProjectLoadState loadState = new ProjectLoadState();

    public boolean canSave() {
        return loadState.canSave();
    }

    public IOException getLoadFailure() {
        return loadState.getFailure();
    }

    public ArrayList<String> xmlNames;

    public ArrayList<String> javaNames;

    public ArrayList<ProjectFileBean> activities;

    public ArrayList<ProjectFileBean> customViews;

    public String projectId;

    public EncryptedFileUtil fileUtil;

    public Gson gson;

    public ProjectFileManager(String projectId) {
        this.projectId = projectId;
        fileUtil = new EncryptedFileUtil();
        xmlNames = new ArrayList<>();
        javaNames = new ArrayList<>();
        gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
        initializeDefaults();
        refreshNameLists();
    }

    public ProjectFileBean getActivityByJavaName(String javaName) {
        for (ProjectFileBean projectFileBean : activities) {
            if (projectFileBean.getJavaName().equals(javaName)) return projectFileBean;
        }
        return null;
    }

    public void deleteBackup() {
        fileUtil.deleteFileByPath(
                SketchwarePaths.getBackupPath(projectId) + File.separator + "file");
    }

    public final void initializeDefaults() {
        activities = new ArrayList<>();
        customViews = new ArrayList<>();
        addFile(0, "main");
    }

    private byte[] encryptStringForStorage(String content, String filePath) throws IOException {
        try {
            return fileUtil.encryptString(
                    content,
                    ApplicationSettings.isSettingEnabled(
                            ApplicationSettings.SETTING_PROJECT_DATA_ENCRYPTION));
        } catch (GeneralSecurityException e) {
            throw new IOException("Failed to encrypt project file metadata: " + filePath, e);
        }
    }

    private boolean loadIfPresent(ProjectMetadataFile file) {
        return ProjectMetadataFile.loadIfPresent(file, fileUtil, loadState, this::parseFileData);
    }

    public void addFile(int fileType, String fileName) {
        ProjectFileBean projectFileBean = new ProjectFileBean(fileType, fileName);
        if (fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
            activities.add(projectFileBean);
        } else {
            customViews.add(projectFileBean);
        }
    }

    public void syncWithLibrary(LibraryManager libraryManager) {
        ProjectLibraryBean projectLibraryBean = libraryManager.getCompat();
        if (projectLibraryBean != null && projectLibraryBean.useYn.equals("Y")) return;
        for (ProjectFileBean projectFileBean : activities) {
            if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
                removeFile(
                        ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, projectFileBean.getDrawerName());
                projectFileBean.setActivityOptions(ProjectFileBean.OPTION_ACTIVITY_TOOLBAR);
            }
            if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_FAB))
                projectFileBean.setActivityOptions(ProjectFileBean.OPTION_ACTIVITY_TOOLBAR);
        }
        refreshNameLists();
    }

    public void addProjectFile(ProjectFileBean fileBean) {
        if (fileBean.fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
            activities.add(fileBean);
        } else {
            customViews.add(fileBean);
        }
    }

    public void parseFileData(BufferedReader reader) throws IOException {
        loadState.read(
                () -> {
                    ArrayList<ProjectFileBean> parsedActivities = new ArrayList<>();
                    ArrayList<ProjectFileBean> parsedCustomViews = new ArrayList<>();
                    parsedActivities.add(
                            new ProjectFileBean(
                                    ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main"));
                    StringBuilder contentBuffer = new StringBuilder();
                    String sectionName = "";
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.isEmpty()) continue;
                        if (line.charAt(0) == '@') {
                            if (!sectionName.isEmpty()) {
                                parseFileSection(
                                        sectionName,
                                        contentBuffer.toString(),
                                        parsedActivities,
                                        parsedCustomViews);
                                contentBuffer = new StringBuilder();
                            }
                            sectionName = line.substring(1);
                            if (sectionName.trim().isEmpty())
                                throw new IOException("Empty project section header");
                        } else {
                            if (sectionName.isEmpty() && !line.matches("[ \\t]*"))
                                throw new IOException("Project data before a section header");
                            contentBuffer.append(line);
                            contentBuffer.append("\n");
                        }
                    }
                    if (!sectionName.isEmpty())
                        parseFileSection(
                                sectionName,
                                contentBuffer.toString(),
                                parsedActivities,
                                parsedCustomViews);
                    activities = parsedActivities;
                    customViews = parsedCustomViews;
                    refreshNameLists();
                });
    }

    private void parseFileSection(
            String sectionName,
            String content,
            ArrayList<ProjectFileBean> targetActivities,
            ArrayList<ProjectFileBean> targetCustomViews)
            throws IOException {
        if (!sectionName.equals("activity") && !sectionName.equals("customview"))
            throw new IOException("Unknown project file section: " + sectionName);
        if (sectionName.equals("activity")) {
            if (content.isEmpty()) return;
            String remaining = content;
            while (true) {
                int newlineIdx = remaining.indexOf("\n");
                if (newlineIdx < 0) break;
                String jsonLine = remaining.substring(0, newlineIdx);
                if (!jsonLine.trim().startsWith("{"))
                    throw new IOException("Expected a project file JSON object");
                ProjectFileBean parsedBean = gson.fromJson(jsonLine, ProjectFileBean.class);
                parsedBean.setOptionsByTheme();
                if (parsedBean.fileName.equals("main")) {
                    ProjectFileBean existingMain = null;
                    for (ProjectFileBean activityFile : targetActivities) {
                        if (activityFile.fileName.equals("main")) {
                            existingMain = activityFile;
                            break;
                        }
                    }
                    if (existingMain != null) {
                        existingMain.copy(parsedBean);
                    } else {
                        targetActivities.add(0, parsedBean);
                    }
                } else {
                    targetActivities.add(parsedBean);
                }
                if (newlineIdx >= remaining.length() - 1) break;
                remaining = remaining.substring(newlineIdx + 1);
            }
        } else if (sectionName.equals("customview")) {
            if (content.isEmpty()) return;
            targetCustomViews.clear();
            String remaining = content;
            while (true) {
                int newlineIdx = remaining.indexOf("\n");
                if (newlineIdx < 0) break;
                String jsonLine = remaining.substring(0, newlineIdx);
                if (!jsonLine.trim().startsWith("{"))
                    throw new IOException("Expected a project file JSON object");
                ProjectFileBean parsedBean = gson.fromJson(jsonLine, ProjectFileBean.class);
                parsedBean.setOptionsByTheme();
                targetCustomViews.add(parsedBean);
                if (newlineIdx >= remaining.length() - 1) break;
                remaining = remaining.substring(newlineIdx + 1);
            }
        }
    }

    public void parseFileSection(String sectionName, String content) {
        try {
            parseFileSection(sectionName, content, activities, customViews);
        } catch (IOException e) {
            loadState.failed(e);
            Log.w("ProjectFileManager", "Invalid section: " + sectionName, e);
            return;
        }
    }

    public final void serializeFiles(StringBuilder buffer) {
        buffer.append("@activity\n");
        if (activities != null)
            for (ProjectFileBean projectFileBean : activities)
                buffer.append(gson.toJson(projectFileBean, ProjectFileBean.class)).append("\n");
        buffer.append("@customview\n");
        if (customViews != null)
            for (ProjectFileBean projectFileBean : customViews)
                buffer.append(gson.toJson(projectFileBean, ProjectFileBean.class)).append("\n");
    }

    public void setActivities(ArrayList<ProjectFileBean> activities) {
        this.activities = activities;
    }

    public ProjectFileBean getFileByXmlName(String xmlName) {
        for (ProjectFileBean projectFileBean : activities) {
            if (projectFileBean.getXmlName().equals(xmlName)) return projectFileBean;
        }
        if (customViews != null)
            for (ProjectFileBean projectFileBean : customViews) {
                if (projectFileBean.getXmlName().equals(xmlName)) return projectFileBean;
            }
        return null;
    }

    public ArrayList<ProjectFileBean> getActivities() {
        if (activities == null) activities = new ArrayList<>();
        return activities;
    }

    public void removeFile(int fileType, String fileName) {
        if (fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
            for (ProjectFileBean projectFileBean : activities) {
                if (projectFileBean.fileType == fileType
                        && projectFileBean.fileName.equals(fileName)) {
                    activities.remove(projectFileBean);
                    break;
                }
            }
        } else {
            for (ProjectFileBean projectFileBean : customViews) {
                if (projectFileBean.fileType == fileType
                        && projectFileBean.fileName.equals(fileName)) {
                    customViews.remove(projectFileBean);
                    break;
                }
            }
        }
    }

    public void setCustomViews(ArrayList<ProjectFileBean> customViews) {
        this.customViews = customViews;
    }

    public ArrayList<ProjectFileBean> getCustomViews() {
        if (customViews == null) customViews = new ArrayList<>();
        return customViews;
    }

    public boolean hasJavaName(String javaName) {
        return javaNames.contains(javaName);
    }

    public ArrayList<String> getJavaNames() {
        return javaNames;
    }

    public boolean hasXmlName(String xmlName) {
        return xmlNames.contains(xmlName);
    }

    public ArrayList<String> getXmlNames() {
        return xmlNames;
    }

    public final boolean writeToFile(String filePath) {
        if (!canSave() || !ProjectDataManager.canSaveLoadedProject(projectId)) return false;
        StringBuilder contentBuffer = new StringBuilder();
        serializeFiles(contentBuffer);
        try {
            boolean saved =
                    fileUtil.writeBytes(
                            filePath, encryptStringForStorage(contentBuffer.toString(), filePath));
            if (!saved)
                Log.e(
                        "ProjectFileManager",
                        "Failed to write file data for project " + projectId + " to " + filePath);
            return saved;
        } catch (IOException | RuntimeException e) {
            Log.e(
                    "ProjectFileManager",
                    "Failed to write file data for project " + projectId + " to " + filePath,
                    e);
        }
        return false;
    }

    public boolean hasBackup() {
        return ProjectMetadataFile.changedBackup(fileUtil, projectId, "file") != null;
    }

    public void loadFromBackup() {
        loadIfPresent(ProjectMetadataFile.backup(fileUtil, projectId, "file"));
    }

    public boolean loadChangedBackup() {
        return loadIfPresent(ProjectMetadataFile.changedBackup(fileUtil, projectId, "file"));
    }

    public void loadFromData() {
        loadIfPresent(ProjectMetadataFile.data(fileUtil, projectId, "file"));
    }

    public void refreshNameLists() {
        xmlNames.clear();
        javaNames.clear();
        for (ProjectFileBean projectFileBean : activities) {
            if (projectFileBean.fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
                if (projectFileBean.fileName.equals("main")) {
                    xmlNames.add(0, projectFileBean.getXmlName());
                    javaNames.add(0, projectFileBean.getJavaName());
                    continue;
                }
                xmlNames.add(projectFileBean.getXmlName());
                javaNames.add(projectFileBean.getJavaName());
            }
        }
        if (customViews != null)
            for (ProjectFileBean projectFileBean : customViews) {
                int fileType = projectFileBean.fileType;
                if (fileType == ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW
                        || fileType == ProjectFileBean.PROJECT_FILE_TYPE_DRAWER)
                    xmlNames.add(projectFileBean.getXmlName());
            }
    }

    public void resetAll() {
        projectId = "";
        xmlNames = new ArrayList<>();
        javaNames = new ArrayList<>();
        initializeDefaults();
    }

    public boolean saveToBackup() {
        return writeToFile(SketchwarePaths.getBackupPath(projectId) + File.separator + "file");
    }

    public boolean saveToData() {
        boolean saved =
                writeToFile(SketchwarePaths.getDataPath(projectId) + File.separator + "file");
        if (saved) deleteBackup();
        return saved;
    }
}
