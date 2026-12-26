package pro.sketchware.graphics;

import android.graphics.Picture;
import android.graphics.drawable.PictureDrawable;
import android.widget.ImageView;
import com.bobur.androidsvg.SVG;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import pro.sketchware.core.project.ResourceManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.FileUtil;

public class VectorDrawableLoader {
    private static File[] drawableDirectories(String projectId) {
        var root = new File(SketchwarePaths.getProjectResourcePath(projectId));
        File[] dirs =
                root.listFiles(
                        dir ->
                                (dir.getName().equals("drawable")
                                                || dir.getName().startsWith("drawable-"))
                                        && Files.isDirectory(
                                                dir.toPath(), LinkOption.NOFOLLOW_LINKS));
        if (dirs == null) return new File[0];
        // Prefer the default drawable when the same name has several configurations.
        Arrays.sort(dirs);
        return dirs;
    }

    private static boolean isVector(File file) {
        return Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
                && FileUtil.readFile(file.getPath()).contains("<vector");
    }

    public ArrayList<String> getVectorDrawables(String projectId) {
        var files = new ArrayList<File>();
        for (File dir : drawableDirectories(projectId)) {
            File[] children = dir.listFiles((parent, name) -> name.endsWith(".xml"));
            if (children != null) files.addAll(Arrays.asList(children));
        }
        files.sort(Comparator.comparingLong(File::lastModified));
        var names = new LinkedHashSet<String>();
        for (File file : files) {
            if (isVector(file)) names.add(file.getName().substring(0, file.getName().length() - 4));
        }
        return new ArrayList<>(names);
    }

    public static File findVector(String projectId, String name) {
        if (!ResourceManager.isResourceFileName(name)) return null;
        for (File dir : drawableDirectories(projectId)) {
            var file = new File(dir, name + ".xml");
            if (isVector(file)) return file;
        }
        return null;
    }

    public String getVectorFullPath(String sc_id, String fileName) {
        File vector = findVector(sc_id, fileName);
        return vector == null ? "" : vector.getPath();
    }

    public void setImageVectorFromFile(ImageView imageView, String filePath) throws Exception {
        setImageVectorFromFile(imageView, filePath, null);
    }

    public void setImageVectorFromFile(ImageView imageView, String filePath, String projectId)
            throws Exception {
        VectorDrawableParser attrs =
                new VectorDrawableParser(
                        FileUtil.readFile(filePath), projectId, getColorsXmlPath(filePath));
        String svg = attrs.toSvg();

        SVG svgObj = SVG.getFromString(svg);
        Picture picture = svgObj.renderToPicture();
        imageView.setImageDrawable(new PictureDrawable(picture));
    }

    private String getColorsXmlPath(String vectorDrawablePath) {
        if (vectorDrawablePath == null || vectorDrawablePath.isEmpty()) return "";

        File directory = new File(vectorDrawablePath).getParentFile();
        while (directory != null) {
            if ("resource".equals(directory.getName())) {
                File colorsFile = new File(new File(directory, "values"), "colors.xml");
                return colorsFile.isFile() ? colorsFile.getAbsolutePath() : "";
            }
            directory = directory.getParentFile();
        }
        return "";
    }
}
