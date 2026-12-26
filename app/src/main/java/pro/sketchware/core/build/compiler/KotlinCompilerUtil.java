package pro.sketchware.core.build.compiler;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import pro.sketchware.core.build.ProjectBuilder;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.project.SketchwarePaths;

public class KotlinCompilerUtil {

    /**
     * Returns whether there are any .kt files in
     *
     * <p>> .sketchware/mysc/xxx/app/src/main/java, > .sketchware/mysc/xxx/gen, >
     * .sketchware/data/xxx/files/java
     *
     * <p>or not.
     */
    public static boolean areAnyKtFilesPresent(ProjectBuilder bui) {
        return areAnyKtFilesPresent(bui.projectFilePaths);
    }

    public static boolean areAnyKtFilesPresent(ProjectFilePaths projectFilePaths) {
        return getFilesToCompile(projectFilePaths).stream()
                .anyMatch(it -> it.getName().endsWith(".kt"));
    }

    /**
     * Returns a list of `.java` & `.kt` files from the specified dirs.
     *
     * <p>The name might be a little misleading, but only `.kt` files are actually compiled by
     * kotlinc, `.java` files are used for classpath. (for Java-Kotlin interoperability)
     */
    static List<File> getFilesToCompile(ProjectFilePaths workspace) {
        String scId = workspace.sc_id;
        List<File> mFilesToCompile = new ArrayList<>();

        // .sketchware/mysc/xxx/app/src/main/java
        mFilesToCompile.addAll(getSourceFiles(new File(workspace.javaFilesPath)));

        // .sketchware/mysc/xxx/gen
        mFilesToCompile.addAll(getSourceFiles(new File(workspace.rJavaDirectoryPath)));

        // .sketchware/data/xxx/files/java
        mFilesToCompile.addAll(getSourceFiles(new File(SketchwarePaths.getProjectJavaPath(scId))));

        return mFilesToCompile;
    }

    public static List<File> getKotlinInputs(ProjectFilePaths workspace) {
        List<File> files = getFilesToCompile(workspace);
        files.removeIf(file -> !file.getName().endsWith(".kt"));
        if (!files.isEmpty()) files.addAll(getCompilerPlugins(workspace));
        return files;
    }

    /**
     * Returns a list of available kotlin compiler plugins (.jar) found in
     * `/.sketchware/data/xxx/files/kt_plugins` dir.
     */
    static List<File> getCompilerPlugins(ProjectFilePaths workspace) {
        String scId = workspace.sc_id;

        File pluginDir = new File(SketchwarePaths.getProjectKotlinCompilerPluginsPath(scId));
        if (!pluginDir.exists()) {
            return Collections.emptyList();
        }

        File[] children = pluginDir.listFiles(c -> c.getName().endsWith(".jar"));
        if (children == null) {
            return Collections.emptyList();
        }

        return new ArrayList<>(Arrays.asList(children));
    }

    private static List<File> getSourceFiles(File dir) {
        List<File> files = new ArrayList<>();

        File[] children = dir.listFiles();
        if (children == null) return files;

        for (File child : children) {
            if (child.isDirectory()) {
                files.addAll(getSourceFiles(child));
            } else {
                if (child.getName().endsWith(".kt") || child.getName().endsWith(".java")) {
                    files.add(child);
                }
            }
        }

        return files;
    }
}
