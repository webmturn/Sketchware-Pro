package pro.sketchware.core.build.compiler;

import java.io.File;
import pro.sketchware.R;
import pro.sketchware.core.build.BuildProgressReceiver;
import pro.sketchware.core.build.BuildStage;
import pro.sketchware.core.build.ProjectBuilder;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.library.BuiltInLibraries;
import pro.sketchware.core.library.BuiltInLibraryManager;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;

public class KotlinCompilerBridge {
    public static CompilationSources compileKotlinCodeIfPossible(
            BuildProgressReceiver receiver, ProjectBuilder builder) throws Throwable {
        var sources = new CompilationSources();
        var compiler = new KotlinCompiler(builder);
        compiler.compile(
                sources,
                () -> {
                    if (receiver == null) return;
                    var message = Helper.getResString(R.string.build_progress_kotlin_is_compiling);
                    receiver.onProgress(message, BuildStage.COMPILE_KOTLIN);
                });
        return sources;
    }

    public static void maybeAddKotlinBuiltInLibraryDependenciesIfPossible(
            ProjectBuilder builder, BuiltInLibraryManager builtInLibraryManager) {
        if (KotlinCompilerUtil.areAnyKtFilesPresent(builder)) {
            builtInLibraryManager.addLibrary(BuiltInLibraries.JETBRAINS_KOTLIN_STDLIB);
        }
    }

    public static void maybeAddKotlinFilesToClasspath(
            StringBuilder classpath, ProjectFilePaths workspace) {
        if (FileUtil.isExistFile(workspace.compiledClassesPath)) {
            classpath.append(workspace.compiledClassesPath);
            classpath.append(":");
        }
    }

    public static String getKotlinHome(ProjectFilePaths workspace) {
        return workspace.binDirectoryPath + File.separator + "kotlin_home";
    }
}
