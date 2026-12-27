package pro.sketchware.core.build.compiler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class CompilationSourcesTest {
    @get:Rule
    val files = TemporaryFolder()

    @Test
    fun unchangedDirectoriesReuseTheDiscoveredFiles() {
        val root = files.root.path
        files.newFile("Example.java")
        files.newFile("Other.kt")
        val sources = CompilationSources()
        val first = sources.javaFilesIn(root).single()

        assertSame(first, sources.javaFilesIn(root).single())
    }

    @Test
    fun nestedRenameIsVisibleEvenWithTheSameDirectoryTimestamp() {
        val root = files.root.path
        val dir = files.newFolder("nested.java")
        val first = dir.resolve("First.java").apply { createNewFile() }
        val timestamp = Files.getLastModifiedTime(dir.toPath())
        val sources = CompilationSources()
        assertEquals(listOf(first), sources.javaFilesIn(root))

        val renamed = Files.move(first.toPath(), dir.toPath().resolve("Second.java")).toFile()
        Files.setLastModifiedTime(dir.toPath(), timestamp)
        assertEquals(listOf(renamed), sources.javaFilesIn(root))
    }

    @Test
    fun sourceRootCanAppearOrDisappearBetweenCompilers() {
        val dir = files.root.resolve("java")
        val sources = CompilationSources()
        assertTrue(sources.javaFilesIn(dir.path).isEmpty())

        val source = files.newFolder("java").resolve("New.java")
        Files.createFile(source.toPath())
        assertEquals(listOf(source), sources.javaFilesIn(dir.path))

        Files.delete(source.toPath())
        Files.delete(dir.toPath())
        assertTrue(sources.javaFilesIn(dir.path).isEmpty())
    }

    @Test
    fun kotlinCleanupKeepsOtherCompilerOutputs() {
        val metadata = files.newFolder("META-INF")
        val module = metadata.resolve("main.kotlin_module").apply { writeText("module") }
        val service = files.newFolder("META-INF", "services").resolve("example.Plugin")
        service.writeText("example.Implementation")
        val manifest = metadata.resolve("MANIFEST.MF").apply { writeText("Manifest-Version: 1.0") }
        val directory = metadata.resolve("assets.kotlin_module").apply { mkdir() }

        removeKotlinModuleFiles(files.root)

        assertFalse(module.exists())
        assertEquals("example.Implementation", service.readText())
        assertEquals("Manifest-Version: 1.0", manifest.readText())
        assertTrue(directory.isDirectory)
    }
}
