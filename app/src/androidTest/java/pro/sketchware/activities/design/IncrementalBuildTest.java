package pro.sketchware.activities.design;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.StrictMode;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import mod.agus.jcoderz.dex.Dex;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import pro.sketchware.core.build.BuildSettings;
import pro.sketchware.core.build.IncrementalBuildCache;
import pro.sketchware.core.build.ProjectBuilder;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.build.compiler.CompilationSources;
import pro.sketchware.core.build.compiler.KotlinCompilerBridge;
import pro.sketchware.core.build.compiler.KotlinCompilerUtil;
import pro.sketchware.core.library.BuiltInLibraries;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.project.StringfogHandler;

public class IncrementalBuildTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final StrictMode.VmPolicy policy = StrictMode.getVmPolicy();
    private ProjectEditorPersistenceTest.Fixture project;
    private ProjectFilePaths paths;
    private Path source;
    private Path dex;

    @Before
    public void setUp() throws Exception {
        project = new ProjectEditorPersistenceTest.Fixture();
        project.seed(false, false);
        BuiltInLibraries.extractCompileAssets();
        paths = new ProjectFilePaths(context, project.id);
        paths.createBuildDirectories(context);
        source = Path.of(paths.javaFilesPath, "Example.java");
        Files.write(source, "class Example {}".getBytes(StandardCharsets.UTF_8));
        dex = Path.of(paths.binDirectoryPath, "dex", "classes.dex");
    }

    @After
    public void tearDown() throws Exception {
        StrictMode.setVmPolicy(policy);
        if (project != null) project.close();
    }

    @Test
    public void pluginsOnlyParticipateWhenKotlinSourcesExist() throws Throwable {
        Path plugins =
                Files.createDirectories(
                        Path.of(SketchwarePaths.getProjectKotlinCompilerPluginsPath(project.id)));
        Path plugin = Files.createFile(plugins.resolve("plugin.jar"));
        Files.createFile(plugins.resolve("notes.txt"));
        Files.createDirectory(plugins.resolve("folder.jar"));
        Path nested = Files.createDirectory(plugins.resolve("nested"));
        Files.createFile(nested.resolve("ignored.jar"));
        Path sources = Files.createDirectories(Path.of(paths.javaFilesPath, "folder.kt"));

        var builder = builder();
        assertFalse(KotlinCompilerUtil.areAnyKtFilesPresent(builder));
        assertTrue(KotlinCompilerUtil.getKotlinInputs(paths).isEmpty());
        KotlinCompilerBridge.compileKotlinCodeIfPossible(
                (message, stage) -> fail(message), builder);

        Path kotlin = Files.createFile(sources.resolve("Nested.kt"));
        assertTrue(KotlinCompilerUtil.areAnyKtFilesPresent(paths));
        assertEquals(
                List.of(kotlin.toFile(), plugin.toFile()),
                KotlinCompilerUtil.getKotlinInputs(paths));
    }

    @Test
    public void changingOnlyKotlinReplacesTheDex() throws Throwable {
        new BuildSettings(project.id)
                .setValue(BuildSettings.SETTING_DEXER, BuildSettings.SETTING_DEXER_D8);
        Path file =
                Files.createDirectories(Path.of(SketchwarePaths.getProjectJavaPath(project.id)))
                        .resolve("Message.kt");
        String declaration = "private fun message(example: Example, resources: app.R) = ";
        Files.write(file, (declaration + "\"before_edit\"").getBytes(StandardCharsets.UTF_8));
        build(false);
        assertTrue(dexContains("before_edit"));
        assertEquals(Set.of(source.toString()), cachedJavaSources());
        assertTrue(builder().prepareIncrementalBuild());
        Files.write(file, (declaration + "\"after_edit\"").getBytes(StandardCharsets.UTF_8));
        build(false);
        assertTrue(dexContains("after_edit"));
        assertFalse(dexContains("before_edit"));
        Files.delete(file);
        build(false);
        assertFalse(dexContains("after_edit"));
    }

    @Test
    public void fullBuildTracksJavaAddedAfterTheKotlinScan() throws Throwable {
        String directory = SketchwarePaths.getProjectJavaPath(project.id);
        Files.createDirectories(Path.of(directory));
        var builder = prepareBuild(false);
        var sources = KotlinCompilerBridge.compileKotlinCodeIfPossible(null, builder);
        Path added = writeJava(directory, "Late");
        finishBuild(builder, sources);
        assertTrue(dexContains("LLate;"));
        assertTrue(cachedJavaSources().contains(added.toString()));

        Files.delete(added);
        build(true);
        assertFalse(dexContains("LLate;"));
        assertFalse(Files.exists(Path.of(paths.compiledClassesPath, "Late.class")));
    }

    @Test
    public void incrementalBuildPicksUpJavaAddedAfterTheKotlinScan() throws Throwable {
        build(false);
        var builder = prepareBuild(true);
        var sources = KotlinCompilerBridge.compileKotlinCodeIfPossible(null, builder);
        Path added = writeJava(SketchwarePaths.getProjectJavaPath(project.id), "Helper");
        finishBuild(builder, sources);
        assertTrue(dexContains("LHelper;"));
        assertTrue(cachedJavaSources().contains(added.toString()));
    }

    @Test
    public void mixedCaseJavaExtensionSurvivesFullAndIncrementalBuilds() throws Throwable {
        Path dir = Files.createDirectories(Path.of(SketchwarePaths.getProjectJavaPath(project.id)));
        Path helper = dir.resolve("Helper.JAVA");
        Files.write(helper, "class Helper {}".getBytes(StandardCharsets.UTF_8));
        build(false);
        assertTrue(dexContains("LHelper;"));
        assertTrue(cachedJavaSources().contains(helper.toString()));

        Files.delete(helper);
        build(true);
        assertFalse(dexContains("LHelper;"));
    }

    @Test
    public void incrementalBuildTracksCustomJavaBroadcastsAndServices() throws Throwable {
        Path helper = writeJava(SketchwarePaths.getProjectJavaPath(project.id), "Helper");
        Path receiver = writeJava(SketchwarePaths.getProjectBroadcastPath(project.id), "Receiver");
        Path service = writeJava(SketchwarePaths.getProjectServicePath(project.id), "Worker");
        build(false);
        assertEquals(
                Set.of(
                        source.toString(),
                        helper.toString(),
                        receiver.toString(),
                        service.toString()),
                cachedJavaSources());

        Files.delete(receiver);
        build(true);
        assertFalse(dexContains("LReceiver;"));
        assertTrue(dexContains("LWorker;"));

        Files.delete(service);
        Path replacement = writeJava(SketchwarePaths.getProjectJavaPath(project.id), "Replacement");
        build(true);
        assertTrue(dexContains("LReplacement;"));
        assertFalse(dexContains("LWorker;"));
        assertEquals(
                Set.of(source.toString(), helper.toString(), replacement.toString()),
                cachedJavaSources());
    }

    private Path writeJava(String directory, String name) throws IOException {
        Path file = Files.createDirectories(Path.of(directory)).resolve(name + ".java");
        return Files.write(file, ("class " + name + " {}").getBytes(StandardCharsets.UTF_8));
    }

    private Set<String> cachedJavaSources() {
        var cache = new IncrementalBuildCache(paths.binDirectoryPath);
        cache.load();
        return cache.getAllCachedFilePaths();
    }

    @Test
    public void cancellationBetweenJavaAndDexInvalidatesThePreviousBuild() throws Throwable {
        build(false);
        Files.write(
                source,
                "class Example { String value = \"changed\"; }".getBytes(StandardCharsets.UTF_8));
        var interrupted = builder();
        assertTrue(interrupted.prepareIncrementalBuild());
        interrupted.compileJavaCode();
        assertFalse(dexContains("changed"));
        build(false);
        assertTrue(dexContains("changed"));
        build(true);
    }

    @Test
    public void missingGeneratedClassForcesRebuildEvenWhenRRemains() throws Throwable {
        build(false);
        Path example = Path.of(paths.compiledClassesPath, "Example.class");
        Files.delete(example);
        assertTrue(Files.isRegularFile(Path.of(paths.compiledClassesPath, "app", "R.class")));
        build(false);
        assertTrue(Files.isRegularFile(example));
    }

    @Test
    public void failedStringFogExtractionStopsTheBuildAndDisablingItRestoresPlainClasses()
            throws Throwable {
        build(false);
        var fog = new StringfogHandler(project.id);
        fog.setStringfogEnabled(true);
        var builder = builder();
        assertFalse(builder.prepareIncrementalBuild());
        paths.cleanBuildCache();
        paths.prepareBuildDirectories();
        Files.createFile(Path.of(paths.compiledClassesPath, "com"));
        assertThrows(IOException.class, builder::runStringfog);
        build(false);
        Path runtime =
                Path.of(
                        paths.compiledClassesPath,
                        "com/github/megatronking/stringfog/xor/StringFogImpl.class");
        assertTrue(Files.isRegularFile(runtime));
        String descriptor = "Lcom/github/megatronking/stringfog/xor/StringFogImpl;";
        assertTrue(dexContains(descriptor));
        fog.setStringfogEnabled(false);
        build(false);
        assertFalse(Files.exists(runtime));
        assertFalse(dexContains(descriptor));
        assertTrue(builder().prepareIncrementalBuild());
    }

    private ProjectBuilder builder() {
        var builder = new ProjectBuilder(context, paths);
        // Keep the classpath fixed even after the last Kotlin source is removed.
        builder.getBuiltInLibraryManager().addLibrary(BuiltInLibraries.JETBRAINS_KOTLIN_STDLIB);
        return builder;
    }

    private void build(boolean incremental) throws Throwable {
        var builder = prepareBuild(incremental);
        finishBuild(builder, KotlinCompilerBridge.compileKotlinCodeIfPossible(null, builder));
    }

    private ProjectBuilder prepareBuild(boolean incremental) throws IOException {
        var builder = builder();
        assertEquals(incremental, builder.prepareIncrementalBuild());
        if (incremental) paths.cleanRJavaOnly();
        else paths.cleanBuildCache();
        paths.prepareBuildDirectories();
        Path r =
                Files.createDirectories(Path.of(paths.rJavaDirectoryPath, "app")).resolve("R.java");
        Files.write(r, "package app; public class R {}".getBytes(StandardCharsets.UTF_8));
        return builder;
    }

    private void finishBuild(ProjectBuilder builder, CompilationSources sources) throws Throwable {
        builder.compileJavaCode(sources);
        builder.runStringfog();
        builder.createDexFilesFromClasses();
    }

    private boolean dexContains(String value) throws IOException {
        return new Dex(dex.toFile()).strings().contains(value);
    }
}
