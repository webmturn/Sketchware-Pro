package pro.sketchware.core.project;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.exception.CompileException;
import pro.sketchware.graphics.BitmapUtil;
import pro.sketchware.graphics.SvgConverter;
import pro.sketchware.graphics.VectorDrawableLoader;

public class ImageCollectionManager extends ResourceCollectionManager {
    private static volatile ImageCollectionManager instance;

    public static ImageCollectionManager getInstance() {
        if (instance == null) {
            synchronized (ImageCollectionManager.class) {
                if (instance == null) {
                    instance = new ImageCollectionManager();
                }
            }
        }
        return instance;
    }

    @Override
    public void initializePaths() {
        initializePaths("image");
    }

    @Override
    protected String projectResourcePath() {
        return SketchwarePaths.getImagesPath();
    }

    static ProjectResourceBean projectImage(ResourceManager project, String name) {
        var image = project.getImageBean(name);
        if (image != null) return image;
        File vector = VectorDrawableLoader.findVector(project.projectId, name);
        if (vector == null) return null;
        image =
                new ProjectResourceBean(
                        ProjectResourceBean.PROJECT_RES_TYPE_FILE, name, vector.getPath());
        image.savedPos = ProjectResourceBean.SAVED_POS_STORAGE;
        return image;
    }

    void checkVector(String projectId, ProjectResourceBean image, ProjectResourceBean stored)
            throws CompileException {
        if (image == null
                || (!image.resFullName.endsWith(".xml") && !stored.resFullName.endsWith(".xml")))
            return;
        try {
            checkStoredImage(sourceFile(projectId, image), stored);
        } catch (FileAlreadyExistsException e) {
            throw new CompileException("duplicate_name", List.of(image.resName));
        } catch (IOException e) {
            throw new CompileException("fail_to_copy", List.of(image.resName));
        }
    }

    private void checkStoredImage(File local, ProjectResourceBean stored) throws IOException {
        if (!ResourceManager.isResourceFileName(stored.resFullName)
                || !sameImage(local.toPath(), new File(dataDirPath, stored.resFullName).toPath())) {
            throw new FileAlreadyExistsException(local.getPath());
        }
    }

    public void excludeProjectVectors(String projectId, Set<String> images) throws IOException {
        var iterator = images.iterator();
        while (iterator.hasNext()) {
            String name = iterator.next();
            File vector = VectorDrawableLoader.findVector(projectId, name);
            if (vector == null) continue;
            var stored = getResourceByName(name);
            if (stored != null) checkStoredImage(vector, stored);
            iterator.remove();
        }
    }

    @Override
    protected String extension(ProjectResourceBean resource) {
        if (ProjectResourceBean.isVectorImage(resource.resFullName)) return ".xml";
        return resource.isNinePatch() ? ".9.png" : ".png";
    }

    @Override
    protected void copyResource(ProjectResourceBean resource, File source, File target)
            throws IOException {
        if (resource.isSvg()) {
            SvgConverter.convertToVector(source.toPath(), target.toPath());
        } else if (resource.savedPos == ProjectResourceBean.SAVED_POS_STORAGE
                && !resource.resFullName.endsWith(".xml")) {
            BitmapUtil.processAndSaveBitmap(
                    source.getPath(),
                    target.getPath(),
                    resource.rotate,
                    resource.flipHorizontal,
                    resource.flipVertical);
        } else {
            super.copyResource(resource, source, target);
        }
    }

    public CollectionResourceFiles.Copy imageCopy(
            ResourceManager project, ProjectResourceBean stored) throws IOException {
        var image = forProject(stored);
        Path source = new File(dataDirPath, stored.resFullName).toPath();
        Path target = new File(project.getImageDirPath(), image.resFullName).toPath();
        if (image.resFullName.endsWith(".xml") && !Files.exists(target)) {
            // An orphaned SVG would be shown instead of the imported vector.
            String svg =
                    SketchwarePaths.getProjectConvertedVectorFilePath(
                            project.projectId, image.resName);
            if (new File(svg).exists()) throw new FileAlreadyExistsException(svg);
        }
        return new CollectionResourceFiles.Copy(source, target);
    }

    public boolean importWidgetImages(Set<String> names, ResourceManager project)
            throws IOException {
        var images = new ArrayList<ProjectResourceBean>();
        var copies = new ArrayList<CollectionResourceFiles.Copy>();
        var pending = new LinkedHashSet<>(names);
        pending.removeIf(name -> name == null || name.isEmpty() || project.hasImage(name));
        excludeProjectVectors(project.projectId, pending);
        for (String name : pending) {
            ProjectResourceBean stored = getResourceByName(name);
            if (stored == null) continue;
            var copy = imageCopy(project, stored);
            // Deleted images stay on disk until the project is saved.
            if (Files.exists(copy.target())) {
                if (!sameImage(copy.source(), copy.target()))
                    throw new FileAlreadyExistsException(copy.target().toString());
            } else {
                copies.add(copy);
            }
            images.add(forProject(stored));
        }
        if (images.isEmpty()) return false;
        if (!copies.isEmpty()) CollectionResourceFiles.copyAll(copies);
        project.images.addAll(images);
        return true;
    }

    private static boolean sameImage(Path source, Path target) throws IOException {
        if (!Files.isRegularFile(target) || Files.size(source) != Files.size(target)) return false;
        try (var input = Files.newInputStream(source);
                var existing = new DataInputStream(Files.newInputStream(target))) {
            byte[] a = new byte[8192];
            byte[] b = new byte[a.length];
            int count;
            while ((count = input.read(a)) != -1) {
                existing.readFully(b, 0, count);
                if (!Arrays.equals(a, b)) return false;
            }
            return existing.read() == -1;
        }
    }
}
