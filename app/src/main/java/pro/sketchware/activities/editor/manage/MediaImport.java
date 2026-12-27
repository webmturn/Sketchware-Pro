package pro.sketchware.activities.editor.manage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ResourceManager;

public enum MediaImport {
    FONT,
    SOUND;

    public ArrayList<ProjectResourceBean> save(String projectId, List<ProjectResourceBean> items)
            throws IOException {
        var resources = ProjectDataManager.getResourceManager(projectId);
        Path directory =
                Paths.get(this == FONT ? resources.getFontDirPath() : resources.getSoundDirPath());
        var saved = new ArrayList<ProjectResourceBean>(items.size());
        try (var files = new ResourceSaveFiles(directory.getParent())) {
            for (var item : items) {
                if (!item.isNew) {
                    saved.add(item);
                    continue;
                }
                Path source = Paths.get(item.resFullName);
                if (!Files.isRegularFile(source))
                    throw new IOException("Missing resource: " + item.resName);
                String fileName = projectFileName(item);
                Files.copy(source, files.stage(directory.resolve(fileName)));
                saved.add(
                        new ProjectResourceBean(
                                ProjectResourceBean.PROJECT_RES_TYPE_FILE, item.resName, fileName));
            }
            publish(files, resources, saved);
        }

        for (var item : items) discardPickerCopy(item);
        return saved;
    }

    // Only the document picker hands us a temporary copy. Collection files are shared.
    public static void discardPickerCopy(ProjectResourceBean item) {
        if (!item.isNew || item.savedPos != ProjectResourceBean.SAVED_POS_STORAGE) return;
        File source = new File(item.resFullName);
        if (new File(System.getProperty("java.io.tmpdir")).equals(source.getParentFile())
                && source.getName().startsWith("document")) {
            source.delete();
        }
    }

    private void publish(
            ResourceSaveFiles files,
            ResourceManager resources,
            ArrayList<ProjectResourceBean> saved)
            throws IOException {
        var store = ProjectDataManager.getProjectDataManager(resources.projectId);
        var changed = new HashMap<BlockBean, String>();
        Runnable update;
        Runnable restore;
        if (this == FONT) {
            if (!resources.backupFonts()) throw new IOException("Could not back up project fonts");
            var previous = resources.fonts;
            update =
                    () -> {
                        resources.fonts = saved;
                        store.syncFonts(resources, changed);
                    };
            restore = () -> resources.fonts = previous;
        } else {
            if (!resources.backupSounds())
                throw new IOException("Could not back up project sounds");
            var previous = resources.sounds;
            update =
                    () -> {
                        resources.sounds = saved;
                        store.syncSounds(resources, changed);
                    };
            restore = () -> resources.sounds = previous;
        }
        files.save(
                resources,
                store,
                update,
                () -> {
                    restore.run();
                    changed.forEach((block, value) -> block.parameters.set(1, value));
                });
    }

    private String projectFileName(ProjectResourceBean item) throws IOException {
        String name = item.resName;
        if (!ResourceManager.isResourceFileName(name)) {
            throw new IOException("Invalid resource name");
        }
        String source = new File(item.resFullName).getName();
        int dot = source.lastIndexOf('.');
        String extension = dot < 0 ? "" : source.substring(dot);
        return name + (this == SOUND ? extension.toLowerCase(Locale.ROOT) : extension);
    }
}
