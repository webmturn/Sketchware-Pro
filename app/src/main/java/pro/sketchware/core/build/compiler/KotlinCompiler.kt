package pro.sketchware.core.build.compiler

import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services
import pro.sketchware.core.build.BuildSettings
import pro.sketchware.core.build.ProjectBuilder
import pro.sketchware.util.LogUtil
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/**
 * Partly adapted from:
 * [https://github.com/tyron12233/CodeAssist/blob/main/build-logic/src/main/java/com/tyron/builder/compiler/incremental/kotlin/IncrementalKotlinCompiler.java]
 *
 * A huge thank you to [tyron][https://github.com/tyron12233] for porting `kotlinc` to Android.
 */
class KotlinCompiler(
    private val builder: ProjectBuilder
) {
    private val workspace = builder.projectFilePaths

    @JvmOverloads
    @Throws(Throwable::class)
    fun compile(sources: CompilationSources = CompilationSources(), onStart: Runnable? = null) {
        val filesToCompile = sources.forKotlin(workspace)
        if (filesToCompile.none { it.name.endsWith(".kt") }) return

        onStart?.run()
        val timeMillis = System.currentTimeMillis()

        val mKotlinHome = File(KotlinCompilerBridge.getKotlinHome(workspace)).apply { mkdirs() }
        // Output in the same place as ecj, makes everything easier
        val mClassOutput = File(workspace.compiledClassesPath).apply { mkdirs() }

        val arguments = mutableListOf("-cp", builder.getClasspath())
        filesToCompile.mapTo(arguments) { it.absolutePath }

        val compiler = K2JVMCompiler()
        val collector = DiagnosticCollector()
        val plugins = getCompilerPlugins(workspace).map(File::getAbsolutePath).toTypedArray()

        val args = K2JVMCompilerArguments().apply {
            compileJava = false
            includeRuntime = false
            noJdk = true
            noReflect = true
            noStdlib = true

            kotlinHome = mKotlinHome.absolutePath
            destination = mClassOutput.absolutePath
            pluginClasspaths = plugins
        }

        LogUtil.d(TAG, "Running kotlinc with these arguments: $arguments")

        compiler.parseArguments(arguments.toTypedArray(), args)
        compiler.exec(collector, Services.EMPTY, args)

        LogUtil.d(TAG, "kotlinc MessageCollector: $collector")
        removeKotlinModuleFiles(mClassOutput)

        if (collector.hasErrors()) {
            LogUtil.e(TAG, "Failed to compile Kotlin files")
            throw Exception(collector.getDiagnostics(areWarningsEnabled()))
        } else {
            LogUtil.d(
                TAG,
                "Compiling Kotlin files took ${System.currentTimeMillis() - timeMillis} ms"
            )
        }
    }

    private fun areWarningsEnabled(): Boolean {
        return builder.buildSettings.getValue(
            BuildSettings.SETTING_NO_WARNINGS,
            BuildSettings.SETTING_GENERIC_VALUE_TRUE
        ) != BuildSettings.SETTING_GENERIC_VALUE_TRUE
    }

    companion object {
        const val TAG = "KotlinCompiler"
    }
}

// The classes directory is shared. Keep service descriptors and other plugin output.
internal fun removeKotlinModuleFiles(output: File) {
    val metadata = output.resolve("META-INF").toPath()
    if (!Files.isDirectory(metadata, NOFOLLOW_LINKS)) return
    Files.newDirectoryStream(metadata, "*.kotlin_module").use { modules ->
        for (file in modules) {
            if (Files.isRegularFile(file, NOFOLLOW_LINKS)) Files.deleteIfExists(file)
        }
    }
}
