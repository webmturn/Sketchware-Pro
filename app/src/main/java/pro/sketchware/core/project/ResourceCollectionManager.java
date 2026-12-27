package pro.sketchware.core.project;

import java.io.File;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import pro.sketchware.beans.CollectionBean;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.exception.CompileException;

public abstract class ResourceCollectionManager extends BaseCollectionManager {
    private final Set<String> pendingDeletes = new HashSet<>();

    protected abstract String projectResourcePath();

    protected void initializePaths(String folder) {
        File directory = new File(SketchwarePaths.getCollectionPath(), folder);
        collectionFilePath = new File(directory, "list").getPath();
        dataDirPath = new File(directory, "data").getPath();
    }

    public synchronized ProjectResourceBean getResourceByName(String name) {
        if (name == null || name.isEmpty()) return null;
        if (collections == null) initialize();
        for (CollectionBean collection : collections) {
            if (name.equals(collection.name)) return toResource(collection);
        }
        return null;
    }

    public File getResourceFile(ProjectResourceBean stored) {
        return new File(dataDirPath, stored.resFullName);
    }

    public boolean hasResource(String name) {
        return getResourceByName(name) != null;
    }

    public synchronized ArrayList<ProjectResourceBean> getResources() {
        if (collections == null) initialize();
        var resources = new ArrayList<ProjectResourceBean>(collections.size());
        for (CollectionBean collection : collections) resources.add(toResource(collection));
        return resources;
    }

    private static ProjectResourceBean toResource(CollectionBean collection) {
        return new ProjectResourceBean(
                ProjectResourceBean.PROJECT_RES_TYPE_FILE, collection.name, collection.data);
    }

    // Android derives the resource ID from the project filename, not the collection's storage key.
    public static ProjectResourceBean forProject(ProjectResourceBean stored) {
        if (!ResourceManager.isResourceFileName(stored.resFullName)
                || !ResourceManager.isResourceFileName(stored.resName)) {
            throw new InvalidPathException(
                    String.valueOf(stored.resName), "Invalid resource file name");
        }
        return new ProjectResourceBean(stored.resType, stored.resName, stored.displayFileName());
    }

    public synchronized boolean renameResource(
            ProjectResourceBean resource, String newName, boolean save) {
        if (collections == null) initialize();
        if (!resource.resName.equals(newName) && hasResource(newName)) return false;
        for (CollectionBean collection : collections) {
            if (collection.name.equals(resource.resName)) {
                collection.name = newName;
                return !save || saveCollections();
            }
        }
        return false;
    }

    public void addResource(String project, ProjectResourceBean resource) throws CompileException {
        addResources(project, List.of(resource), true);
    }

    protected File sourceFile(String project, ProjectResourceBean resource) {
        return resource.savedPos == ProjectResourceBean.SAVED_POS_STORAGE
                ? new File(resource.resFullName)
                : new File(new File(projectResourcePath(), project), resource.resFullName);
    }

    public synchronized void addResources(
            String project, List<ProjectResourceBean> resources, boolean save)
            throws CompileException {
        if (collections == null) initialize();
        var names = new HashSet<String>();
        for (CollectionBean collection : collections) names.add(collection.name);
        var duplicates = new ArrayList<String>();
        var missing = new ArrayList<String>();
        var sources = new ArrayList<File>();
        for (ProjectResourceBean resource : resources) {
            if (!names.add(resource.resName)) duplicates.add(resource.resName);
            File source = sourceFile(project, resource);
            if (!source.exists()) missing.add(resource.resName);
            sources.add(source);
        }
        if (!duplicates.isEmpty()) throw new CompileException("duplicate_name", duplicates);
        if (!missing.isEmpty()) throw new CompileException("file_no_exist", missing);

        var added = new ArrayList<CollectionBean>();
        var failed = new ArrayList<String>();
        for (int i = 0; i < resources.size(); i++) {
            ProjectResourceBean resource = resources.get(i);
            try {
                File target = createFile(resource);
                added.add(new CollectionBean(resource.resName, target.getName()));
                copyResource(resource, sources.get(i), target);
            } catch (IOException | RuntimeException e) {
                failed.add(resource.resName);
            }
        }
        if (failed.isEmpty()) {
            collections.addAll(added);
            if (!save || saveCollections()) return;
        }
        for (CollectionBean entry : added) new File(dataDirPath, entry.data).delete();
        throw new CompileException("fail_to_copy", failed);
    }

    private File createFile(ProjectResourceBean resource) throws IOException {
        fileUtil.mkdirs(dataDirPath);
        String name = resource.resName;
        if (!ResourceManager.isResourceFileName(name))
            throw new IOException("Invalid resource name");
        String extension = extension(resource);
        File file = new File(dataDirPath, name + extension);
        // Renaming a collection entry leaves its original file in place.
        for (int suffix = 2; !file.createNewFile(); suffix++) {
            file = new File(dataDirPath, name + "_" + suffix + extension);
        }
        return file;
    }

    protected String extension(ProjectResourceBean resource) {
        return fileExtension(new File(resource.resFullName).getName());
    }

    private static String fileExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot);
    }

    protected void copyResource(ProjectResourceBean resource, File source, File target)
            throws IOException {
        fileUtil.copyFile(source.getPath(), target.getPath());
    }

    public synchronized void removeResource(String name, boolean save) {
        if (collections == null) initialize();
        var iterator = collections.iterator();
        while (iterator.hasNext()) {
            CollectionBean entry = iterator.next();
            if (entry.name.equals(name)) {
                pendingDeletes.add(entry.data);
                iterator.remove();
            }
        }
        if (save) saveCollections();
    }

    @Override
    public synchronized boolean saveCollections() {
        boolean saved = super.saveCollections();
        if (saved && !pendingDeletes.isEmpty()) {
            // Older lists can have several names pointing to the same file.
            for (CollectionBean entry : collections) pendingDeletes.remove(entry.data);
            for (String name : pendingDeletes) {
                if (ResourceManager.isResourceFileName(name)) new File(dataDirPath, name).delete();
            }
        }
        pendingDeletes.clear();
        return saved;
    }

    @Override
    public synchronized void clearCollections() {
        pendingDeletes.clear();
        super.clearCollections();
    }
}
