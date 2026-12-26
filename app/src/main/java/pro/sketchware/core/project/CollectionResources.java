package pro.sketchware.core.project;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.exception.CompileException;

public record CollectionResources(Set<String> images, Set<String> sounds, Set<String> fonts) {
    private CollectionResources() {
        this(new LinkedHashSet<>(), new LinkedHashSet<>(), new LinkedHashSet<>());
    }

    public static CollectionResources fromBlocks(List<BlockBean> blocks) {
        var resources = new CollectionResources();
        for (var block : blocks) {
            var types = block.getParamClassInfo();
            for (int i = 0; i < types.size() && i < block.parameters.size(); i++) {
                var type = types.get(i);
                String name = block.parameters.get(i);
                if (type == null || name == null || name.isEmpty() || name.startsWith("@"))
                    continue;
                switch (type.getClassName()) {
                    case "Image", "BackgroundImage" -> resources.addImage(name);
                    case "sound" -> resources.sounds.add(name);
                    case "font" -> {
                        if (!name.equals("default_font")) resources.fonts.add(name);
                    }
                }
            }
        }
        return resources;
    }

    public static CollectionResources fromWidgets(List<ViewBean> widgets) {
        var resources = new CollectionResources();
        for (var widget : widgets) {
            resources.addImage(widget.layout.backgroundResource);
            resources.addImage(widget.image.resName);
        }
        return resources;
    }

    private void addImage(String name) {
        if (name == null
                || name.isEmpty()
                || name.equals("NONE")
                || name.equals("default_image")
                || name.equals("app_icon")) return;
        images.add(name);
    }

    @FunctionalInterface
    interface SaveEntry {
        void save() throws CompileException;
    }

    boolean saveWith(ResourceManager project, SaveEntry entry) throws CompileException {
        var added = new LinkedHashMap<ResourceCollectionManager, List<ProjectResourceBean>>();
        try {
            if (!images.isEmpty()) {
                addMissing(
                        added,
                        project.projectId,
                        images,
                        ImageCollectionManager.getInstance(),
                        name -> ImageCollectionManager.projectImage(project, name));
            }
            if (!sounds.isEmpty()) {
                addMissing(
                        added,
                        project.projectId,
                        sounds,
                        SoundCollectionManager.getInstance(),
                        project::getSoundBean);
            }
            if (!fonts.isEmpty()) {
                addMissing(
                        added,
                        project.projectId,
                        fonts,
                        FontCollectionManager.getInstance(),
                        project::getFontBean);
            }
            entry.save();
            return !added.isEmpty();
        } catch (CompileException | RuntimeException failure) {
            for (var batch : added.entrySet()) {
                var manager = batch.getKey();
                synchronized (manager) {
                    for (var item : batch.getValue()) manager.removeResource(item.resName, false);
                    if (!manager.saveCollections()) {
                        failure.addSuppressed(new CompileException("save_failed"));
                    }
                }
            }
            throw failure;
        }
    }

    private static void addMissing(
            LinkedHashMap<ResourceCollectionManager, List<ProjectResourceBean>> added,
            String projectId,
            Set<String> names,
            ResourceCollectionManager manager,
            Function<String, ProjectResourceBean> lookup)
            throws CompileException {
        synchronized (manager) {
            var pending = new ArrayList<ProjectResourceBean>();
            var missing = new ArrayList<String>();
            for (var name : names) {
                var existing = manager.getResourceByName(name);
                if (existing != null) {
                    if (!ResourceManager.isResourceFileName(existing.resFullName)
                            || !new File(manager.dataDirPath, existing.resFullName).isFile()) {
                        missing.add(name);
                    } else if (manager instanceof ImageCollectionManager images) {
                        images.checkVector(projectId, lookup.apply(name), existing);
                    }
                    continue;
                }
                var resource = lookup.apply(name);
                if (resource == null) missing.add(name);
                else pending.add(resource);
            }
            if (!missing.isEmpty()) throw new CompileException("file_no_exist", missing);
            if (pending.isEmpty()) return;
            manager.addResources(projectId, pending, true);
            added.put(manager, pending);
        }
    }
}
