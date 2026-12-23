package pro.sketchware.core.build.dependency

import com.android.tools.r8.CompilationFailedException
import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.OutputMode
import pro.sketchware.core.library.BuiltInLibraries
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.function.Supplier

internal class LocalLibraryDex(private val jar: File, private val minApi: Int) {
    private val directory = requireNotNull(jar.parentFile)
    private val marker = directory.resolve(MIN_API_FILE)
    private val recordedApi = if (marker.isFile) marker.readText().trim() else null
    private val resourceOnly = recordedApi == NO_CODE && marker.lastModified() >= jar.lastModified()

    // Keep the first DEX at the traditional path. Other projects may still be using it.
    private val output = when {
        !directory.resolve("classes.dex").isFile -> directory
        recordedApi == minApi.toString() -> directory
        else -> directory.resolve("$CACHE/$minApi")
    }
    val file = output.resolve("classes.dex")

    fun isReady() = resourceOnly ||
        (file.isFile && file.length() > 0 && file.lastModified() >= jar.lastModified())

    fun compile(libraries: List<Path>, classpath: List<Path>): File? {
        val pending = Files.createTempDirectory(directory.toPath(), ".dex-")
        try {
            try {
                runD8(pending, libraries, emptyList())
            } catch (e: CompilationFailedException) {
                // Some libraries need their dependencies on the classpath for desugaring.
                val others = classpath.filterNot { it == jar.toPath() || it in libraries }
                if (others.isEmpty()) throw e
                runD8(pending, libraries, others)
            }
            return publish(pending)
        } finally {
            pending.toFile().deleteRecursively()
        }
    }

    private fun runD8(destination: Path, libraries: List<Path>, classpath: List<Path>) {
        val command = D8Command.builder()
            .setIntermediate(true)
            .setMode(CompilationMode.RELEASE)
            .setMinApiLevel(minApi)
            .addProgramFiles(jar.toPath())
            .addLibraryFiles(libraries)
            .addClasspathFiles(classpath)
            .setOutput(destination, OutputMode.DexIndexed)
            .build()
        D8.run(command)
    }

    private fun publish(pending: Path): File? {
        val main = pending.resolve("classes.dex")
        if (!Files.isRegularFile(main)) {
            // D8 produces no DEX for resource-only AARs.
            marker.writeText(NO_CODE)
            return null
        }

        Files.createDirectories(output.toPath())
        for (old in output.listFiles().orEmpty()) {
            if (old.name.matches(EXTRA_DEX) && Files.notExists(pending.resolve(old.name))) {
                Files.delete(old.toPath())
            }
        }
        for (extra in pending.toFile().listFiles().orEmpty()) {
            if (extra.name.matches(EXTRA_DEX)) {
                Files.move(extra.toPath(), output.resolve(extra.name).toPath(), REPLACE_EXISTING)
            }
        }
        if (output == directory) marker.writeText(minApi.toString())
        Files.move(main, file.toPath(), REPLACE_EXISTING)
        return file
    }

    companion object {
        const val MIN_API_FILE = "dex-min-api"
        const val CACHE = ".sketchware-dex"
        private const val NO_CODE = "none"
        private val EXTRA_DEX = Regex("classes[0-9]+\\.dex")

        @JvmStatic
        @Throws(IOException::class)
        fun forBuild(dir: File, minApi: Int, androidJar: String, classpath: Supplier<String>): File? {
            val dex = dir.resolve("classes.dex")
            // Manually imported libraries may supply their own DEX without a source JAR.
            if (!dir.resolve(MIN_API_FILE).isFile && !dir.resolve("maven-coordinate").isFile) return dex
            val jar = dir.resolve("classes.jar")
            if (!jar.isFile) return dex
            val target = LocalLibraryDex(jar, minApi)
            if (target.resourceOnly) return null
            if (target.isReady()) return target.file

            val stubs = BuiltInLibraries.EXTRACTED_COMPILE_ASSETS_PATH.resolve("core-lambda-stubs.jar")
            val libraries = listOf(stubs.toPath(), Paths.get(androidJar))
            val jars = classpath.get().split(File.pathSeparator)
                .filter { it.endsWith(".jar") }
                .map { Paths.get(it) }
            try {
                return target.compile(libraries, jars)
            } catch (e: CompilationFailedException) {
                throw IOException("Failed to compile $jar for API $minApi", e)
            }
        }
    }
}
