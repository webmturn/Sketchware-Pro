package pro.sketchware.activities.design;

import static org.junit.Assert.*;

import android.content.Context;
import android.os.StrictMode;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import mod.agus.jcoderz.dex.Dex;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import pro.sketchware.core.build.BuildSettings;
import pro.sketchware.core.build.ProjectBuilder;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.build.compiler.KotlinCompilerBridge;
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
    public void changingOnlyKotlinReplacesTheDex() throws Throwable {
        new BuildSettings(project.id)
                .setValue(BuildSettings.SETTING_DEXER, BuildSettings.SETTING_DEXER_D8);
        Path file =
                Files.createDirectories(Path.of(SketchwarePaths.getProjectJavaPath(project.id)))
                        .resolve("Message.kt");
        Files.write(file, "fun message() = \"before_edit\"".getBytes(StandardCharsets.UTF_8));
        build(false);
        assertTrue(dexContains("before_edit"));
        assertTrue(builder().prepareIncrementalBuild());
        Files.write(file, "fun message() = \"after_edit\"".getBytes(StandardCharsets.UTF_8));
        build(false);
        assertTrue(dexContains("after_edit"));
        assertFalse(dexContains("before_edit"));
        Files.delete(file);
        build(false);
        assertFalse(dexContains("after_edit"));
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
        var builder = builder();
        assertEquals(incremental, builder.prepareIncrementalBuild());
        if (incremental) paths.cleanRJavaOnly();
        else paths.cleanBuildCache();
        paths.prepareBuildDirectories();
        Path r =
                Files.createDirectories(Path.of(paths.rJavaDirectoryPath, "app")).resolve("R.java");
        Files.write(r, "package app; public class R {}".getBytes(StandardCharsets.UTF_8));
        KotlinCompilerBridge.compileKotlinCodeIfPossible((message, stage) -> {}, builder);
        builder.compileJavaCode();
        builder.runStringfog();
        builder.createDexFilesFromClasses();
    }

    private boolean dexContains(String value) throws IOException {
        return new Dex(dex.toFile()).strings().contains(value);
    }
}
