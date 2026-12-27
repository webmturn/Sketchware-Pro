@file:JvmName("KotlinCompilerUtil")

package pro.sketchware.core.build.compiler

import android.os.Build
import android.system.ErrnoException
import android.system.Os
import pro.sketchware.core.build.ProjectBuilder
import pro.sketchware.core.build.ProjectFilePaths
import pro.sketchware.core.project.SketchwarePaths
import java.io.File
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.TimeUnit.SECONDS

fun areAnyKtFilesPresent(builder: ProjectBuilder): Boolean =
    areAnyKtFilesPresent(builder.projectFilePaths)

fun areAnyKtFilesPresent(workspace: ProjectFilePaths): Boolean =
    kotlinSources(workspace).any()

fun getKotlinInputs(workspace: ProjectFilePaths): List<File> {
    val inputs = kotlinSources(workspace).toMutableList()
    if (inputs.isNotEmpty()) inputs.addAll(getCompilerPlugins(workspace))
    return inputs
}

private fun sourceRoots(workspace: ProjectFilePaths) = listOf(
    workspace.javaFilesPath,
    workspace.rJavaDirectoryPath,
    SketchwarePaths.getProjectJavaPath(workspace.sc_id)
)

private fun kotlinSources(workspace: ProjectFilePaths) =
    sourceRoots(workspace).asSequence().flatMap { sourcesIn(File(it), includeJava = false) }

class CompilationSources {
    private val byRoot = mutableMapOf<String, SourceTree>()

    private fun filesIn(root: String): List<File> {
        val cached = byRoot[root]
        if (cached != null && cached.isCurrent()) return cached.files
        val tree = SourceTree(File(root))
        byRoot[root] = tree
        return tree.files
    }

    // kotlinc also needs Java sources to resolve references.
    internal fun forKotlin(workspace: ProjectFilePaths): List<File> = buildList {
        for (root in sourceRoots(workspace)) {
            filesIn(root).filterTo(this) { it.name.endsWith(".kt") || it.name.endsWith(".java") }
        }
    }

    fun javaFilesIn(root: String): List<File> = filesIn(root).filter { it.isJavaSource() }

    private class SourceTree(root: File) {
        private val directories = mutableListOf<DirectoryListing>()
        val files = sourcesIn(root, includeJava = true) { dir ->
            val listing = DirectoryListing(dir)
            directories.add(listing)
            listing.names
        }.toList()

        fun isCurrent() = directories.isNotEmpty() && directories.all { it.isCurrent() }
    }

    private class DirectoryListing(private val dir: File) {
        private val changedAt = changeTime()
        private val recent = changedAt == null || changedAt >= System.currentTimeMillis() - SECONDS.toMillis(1)
        val names = dir.list()

        fun isCurrent(): Boolean {
            if (names == null) return false
            if (changedAt != null && changedAt != changeTime()) return false
            // Several edits can share a timestamp on emulated storage.
            return !recent || names.contentEquals(dir.list())
        }

        private fun changeTime(): Long? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return null
            return try {
                val time = Os.stat(dir.path).st_ctim
                SECONDS.toMillis(time.tv_sec) + NANOSECONDS.toMillis(time.tv_nsec)
            } catch (_: ErrnoException) {
                null
            }
        }
    }
}

private fun File.isJavaSource() = name.endsWith(".java", ignoreCase = true)

private fun sourcesIn(
    root: File,
    includeJava: Boolean,
    listNames: (File) -> Array<String>? = File::list
): Sequence<File> = sequence {
    val pending = ArrayDeque<File>()
    pending.addLast(root)
    while (pending.isNotEmpty()) {
        val file = pending.removeLast()
        val matches = file.name.endsWith(".kt") || (includeJava && file.isJavaSource())
        if (matches && file.isFile) {
            yield(file)
        } else if (file.isDirectory) {
            val children = listNames(file) ?: continue
            // Push in reverse so the compiler sees the original directory order.
            for (i in children.indices.reversed()) pending.addLast(File(file, children[i]))
        }
    }
}

internal fun getCompilerPlugins(workspace: ProjectFilePaths): List<File> {
    val dir = File(SketchwarePaths.getProjectKotlinCompilerPluginsPath(workspace.sc_id))
    return dir.listFiles { file -> file.name.endsWith(".jar") && file.isFile }?.toList().orEmpty()
}
