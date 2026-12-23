package pro.sketchware.core.build.dependency

import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.OutputMode
import com.google.gson.Gson
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.cosmic.ide.dependency.resolver.api.Artifact
import org.cosmic.ide.dependency.resolver.api.EventReciever
import org.cosmic.ide.dependency.resolver.api.Repository
import org.cosmic.ide.dependency.resolver.eventReciever
import org.cosmic.ide.dependency.resolver.getArtifact
import org.cosmic.ide.dependency.resolver.repositories
import pro.sketchware.core.build.BuildSettings
import pro.sketchware.core.library.BuiltInLibraries
import pro.sketchware.core.library.LocalLibrariesUtil.DOWNLOAD_TEMP_PREFIX
import pro.sketchware.core.project.AssetImporter
import pro.sketchware.core.project.SketchwarePaths
import pro.sketchware.util.Helper
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.regex.Pattern
import java.util.zip.ZipFile
import kotlin.io.path.readText
import kotlin.io.path.writeText

class DependencyResolver internal constructor(
    private val groupId: String,
    private val artifactId: String,
    private val version: String,
    private val skipDependencies: Boolean,
    private val buildSettings: BuildSettings?,
    private val primary: File,
    private val fallback: File,
    private val compileAssets: File
) {
    companion object {
        private val DEFAULT_REPOS = """
          |[
          |    {"url": "https://repo.hortonworks.com/content/repositories/releases", "name": "HortanWorks"},
          |    {"url": "https://maven.atlassian.com/content/repositories/atlassian-public", "name": "Atlassian"},
          |    {"url": "https://jcenter.bintray.com", "name": "JCenter"},
          |    {"url": "https://oss.sonatype.org/content/repositories/releases", "name": "Sonatype"},
          |    {"url": "https://repo.spring.io/plugins-release", "name": "Spring Plugins"},
          |    {"url": "https://repo.spring.io/libs-milestone", "name": "Spring Milestone"},
          |    {"url": "https://repo.maven.apache.org/maven2", "name": "Apache Maven"}
          |]
        """.trimMargin()

        /** Specific androidx groupIds that are bundled in BuiltInLibraries.
         *  Non-built-in groups (media3, camera, compose, navigation, paging, etc.) are NOT listed. */
        private val BUILT_IN_ANDROIDX_GROUPS = setOf(
            "androidx.activity",
            "androidx.annotation",
            "androidx.appcompat",
            "androidx.arch.core",
            "androidx.asynclayoutinflater",
            "androidx.browser",
            "androidx.cardview",
            "androidx.collection",
            "androidx.concurrent",
            "androidx.constraintlayout",
            "androidx.coordinatorlayout",
            "androidx.core",
            "androidx.cursoradapter",
            "androidx.customview",
            "androidx.documentfile",
            "androidx.drawerlayout",
            "androidx.dynamicanimation",
            "androidx.emoji2",
            "androidx.exifinterface",
            "androidx.fragment",
            "androidx.graphics",
            "androidx.interpolator",
            "androidx.legacy",
            "androidx.lifecycle",
            "androidx.loader",
            "androidx.localbroadcastmanager",
            "androidx.media",
            "androidx.multidex",
            "androidx.recyclerview",
            "androidx.room",
            "androidx.savedstate",
            "androidx.slidingpanelayout",
            "androidx.sqlite",
            "androidx.startup",
            "androidx.swiperefreshlayout",
            "androidx.tracing",
            "androidx.transition",
            "androidx.vectordrawable",
            "androidx.versionedparcelable",
            "androidx.viewpager",
            "androidx.viewpager2",
            "androidx.work",
        )
    }

    private var downloadDirectory = primary

    private fun isStoragePermissionError(e: Throwable): Boolean {
        var current: Throwable? = e
        while (current != null) {
            val msg = current.message
            if (msg != null && (msg.contains("Operation not permitted") || msg.contains("EPERM"))) {
                return true
            }
            current = current.cause
        }
        return false
    }

    constructor(
        groupId: String, artifactId: String, version: String,
        skipDependencies: Boolean, buildSettings: BuildSettings?
    ) : this(
        groupId, artifactId, version, skipDependencies, buildSettings,
        SketchwarePaths.getLocalLibsDir(), SketchwarePaths.getLocalLibsFallbackDir(),
        BuiltInLibraries.EXTRACTED_COMPILE_ASSETS_PATH
    ) {
        val repositoriesJson = Paths.get(SketchwarePaths.getRepositoriesJsonPath())
        if (Files.notExists(repositoriesJson)) {
            Files.createDirectories(repositoriesJson.parent)
            repositoriesJson.writeText(DEFAULT_REPOS)
        }
        // Remove previously added custom repos to prevent infinite growth on repeated instantiation
        repositories.removeAll { repo ->
            repo !is org.cosmic.ide.dependency.resolver.repository.MavenCentral &&
            repo !is org.cosmic.ide.dependency.resolver.repository.GoogleMaven &&
            repo !is org.cosmic.ide.dependency.resolver.repository.Jitpack &&
            repo !is org.cosmic.ide.dependency.resolver.repository.SonatypeSnapshots
        }
        Gson().fromJson(repositoriesJson.readText(), Helper.TYPE_MAP_LIST).forEach {
            val url: String? = it["url"] as String?
            if (url != null) {
                repositories.add(object : Repository {
                    override fun getName(): String {
                        return it["name"] as String
                    }

                    override fun getURL(): String {
                        return if (url.endsWith("/")) {
                            url.substringBeforeLast("/")
                        } else {
                            url
                        }
                    }
                })
            }
        }
    }

    open class DependencyResolverCallback : EventReciever() {
        override fun artifactFound(artifact: Artifact) {}
        override fun onArtifactNotFound(artifact: Artifact) {}
        override fun onFetchingLatestVersion(artifact: Artifact) {}
        override fun onFetchedLatestVersion(artifact: Artifact, version: String) {}
        override fun onResolving(artifact: Artifact, dependency: Artifact) {}
        override fun onResolutionComplete(artifact: Artifact) {}
        override fun onSkippingResolution(artifact: Artifact) {}
        override fun onVersionNotFound(artifact: Artifact) {}
        override fun onDependenciesNotFound(artifact: Artifact) {}
        override fun onInvalidScope(artifact: Artifact, scope: String) {}
        override fun onInvalidPOM(artifact: Artifact) {}
        override fun onDownloadStart(artifact: Artifact) {}
        override fun onDownloadEnd(artifact: Artifact) {}
        override fun onDownloadError(artifact: Artifact, error: Throwable) {}
        open fun unzipping(artifact: Artifact) {}
        open fun dexing(artifact: Artifact) {}
        open fun onTaskCompleted(artifacts: List<String>) {}
        open fun dexingFailed(artifact: Artifact, e: Exception) {}
        open fun onResolutionTimeout(artifact: Artifact) {}
        open fun invalidPackaging(artifact: Artifact) {}
    }

    fun resolveDependency(callback: DependencyResolverCallback) = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        eventReciever = callback
        org.cosmic.ide.dependency.resolver.clearSessionCaches()
        val dependency = getArtifact(groupId, artifactId, version)
        if (dependency == null) {
            callback.onArtifactNotFound(Artifact(groupId, artifactId, version))
            return@runBlocking
        }

        val classpath = buildSettings?.getValue(BuildSettings.SETTING_CLASSPATH, "").orEmpty()
            .split(":").filter { it.isNotEmpty() }.map { Paths.get(it) }.toMutableList()
        val mainJar = prepareJar(dependency, callback) ?: return@runBlocking
        if (!dex(dependency, mainJar, classpath, callback)) return@runBlocking

        val mainName = dependency.libraryName
        if (skipDependencies) {
            callback.onSkippingResolution(dependency)
            callback.onTaskCompleted(listOf(mainName))
            return@runBlocking
        }

        val cacheFile = mainJar.resolveSibling("dependency-tree.json")
        val cachedDeps = loadDependencyTreeCache(cacheFile)
        val allDeps = cachedDeps ?: try {
            withTimeout(300_000L) {
                dependency.resolveDependencyTree(skipFilter = { dep ->
                    isBuiltInDependency(dep.groupId, dep.artifactId, dep.version)
                })
                dependency.getAllDependencies()
            }
        } catch (e: TimeoutCancellationException) {
            callback.onResolutionTimeout(dependency)
            callback.onTaskCompleted(listOf(mainName))
            return@runBlocking
        } catch (e: Exception) {
            callback.onDownloadError(dependency, e)
            return@runBlocking
        }

        // D8 may need the other dependencies on its classpath, so fetch every JAR first.
        val jars = linkedMapOf<Artifact, Path>()
        val builtInKeys = mutableSetOf<String>()
        for (dep in allDeps) {
            if (isBuiltInDependency(dep.groupId, dep.artifactId, dep.version)) {
                builtInKeys.add("${dep.groupId}:${dep.artifactId}:${dep.version}")
                callback.onSkippingResolution(dep)
                continue
            }
            val jar = prepareJar(dep, callback) ?: return@runBlocking
            jars[dep] = jar
            classpath.add(jar)
        }
        for ((dep, jar) in jars) {
            if (!dex(dep, jar, classpath, callback)) return@runBlocking
        }
        if (cachedDeps == null) {
            saveDependencyTreeCache(cacheFile, dependency, allDeps, builtInKeys)
        }
        callback.onTaskCompleted((listOf(mainName) + jars.keys.map { it.libraryName }).distinct())
    }

    private val Artifact.libraryName: String
        get() = "$artifactId-v$version"

    private fun prepareJar(artifact: Artifact, callback: DependencyResolverCallback): Path? {
        if (artifact.extension != "jar" && artifact.extension != "aar") {
            callback.invalidPackaging(artifact)
            return null
        }
        if (artifact.version.isEmpty()) {
            callback.onArtifactNotFound(artifact)
            return null
        }
        if ('/' in artifact.libraryName || '\\' in artifact.libraryName) {
            callback.onDownloadError(artifact, IOException("Invalid library directory name"))
            return null
        }
        // The project loader also prefers a primary directory over a same-named fallback.
        val main = primary.resolve(artifact.libraryName)
        val alternate = fallback.resolve(artifact.libraryName)
        val existing = when {
            main.exists() -> main
            alternate.exists() -> alternate
            else -> null
        }
        if (existing != null) {
            val jar = existing.resolve("classes.jar")
            if (jar.isFile && !existing.resolve("classes.aar").exists()) {
                try {
                    ZipFile(jar).close()
                    return jar.toPath()
                } catch (_: IOException) {
                    // Older versions could leave a truncated JAR after an interrupted download.
                }
            }
        }

        return try {
            val target = existing ?: downloadDirectory.resolve(artifact.libraryName)
            try {
                downloadJar(artifact, target, callback)
            } catch (e: IOException) {
                if (target != main || main.exists() || !isStoragePermissionError(e)) throw e
                downloadDirectory = fallback
                downloadJar(artifact, alternate, callback)
            }
        } catch (e: Exception) {
            callback.onDownloadError(artifact, e)
            null
        }
    }

    private fun downloadJar(artifact: Artifact, target: File, callback: DependencyResolverCallback): Path {
        val root = Files.createDirectories(target.parentFile.toPath())
        val repairing = target.exists()
        val pending = Files.createTempDirectory(root, DOWNLOAD_TEMP_PREFIX).toFile()
        try {
            val archive = pending.resolve("classes.${artifact.extension}")
            artifact.downloadTo(archive)
            if (artifact.extension == "aar") {
                callback.unzipping(artifact)
                unzip(archive.toPath())
                ZipFile(pending.resolve("classes.jar")).close()
                pending.resolve("config").writeText(findPackageName(pending.absolutePath, artifact.groupId))
                Files.delete(archive.toPath())
            }
            val jar = target.resolve("classes.jar").toPath()
            if (repairing) {
                // Repair an incomplete cache without replacing the user's package override.
                val entries = pending.listFiles() ?: throw IOException("Cannot read $pending")
                for (entry in entries) {
                    if (entry.name == "classes.jar") continue
                    if (entry.name == "config" && target.resolve("config").exists()) continue
                    AssetImporter.importEntry(entry, target)
                }
                Files.deleteIfExists(jar.resolveSibling("classes.dex"))
                Files.move(pending.resolve("classes.jar").toPath(), jar, REPLACE_EXISTING)
                Files.deleteIfExists(jar.resolveSibling("classes.aar"))
            } else {
                Files.move(pending.toPath(), target.toPath())
            }
            return jar
        } finally {
            pending.deleteRecursively()
        }
    }

    private fun dex(
        artifact: Artifact,
        jar: Path,
        classpath: List<Path>,
        callback: DependencyResolverCallback
    ): Boolean {
        val dex = jar.resolveSibling("classes.dex").toFile()
        if (!dex.isFile || dex.length() == 0L) {
            callback.dexing(artifact)
            val androidJar = compileAssets.resolve("android.jar").absolutePath
            val libraryJars = listOf(
                compileAssets.resolve("core-lambda-stubs.jar").toPath(),
                Paths.get(buildSettings?.getValue(BuildSettings.SETTING_ANDROID_JAR_PATH, androidJar) ?: androidJar)
            )
            try {
                compileJarWithFallback(jar, classpath.filterNot { it == jar }, libraryJars)
            } catch (e: OutOfMemoryError) {
                if (dex.isFile) dex.delete()
                callback.dexingFailed(artifact, RuntimeException("Out of memory during dexing: ${artifact.artifactId}", e))
                return false
            } catch (e: Exception) {
                if (dex.isFile) dex.delete()
                callback.dexingFailed(artifact, e)
                return false
            }
        }
        callback.onResolutionComplete(artifact)
        return true
    }

    private fun findPackageName(path: String, defaultValue: String): String {
        val manifest =
            File(path).walk().filter { it.isFile && it.name == "AndroidManifest.xml" }.firstOrNull()
        val content = manifest?.readText() ?: return defaultValue
        val p = Pattern.compile("<manifest.*package=\"(.*?)\"", Pattern.DOTALL)
        val m = p.matcher(content)
        if (m.find()) {
            return m.group(1)!!
        }

        return defaultValue
    }

    private fun unzip(path: Path) {
        val directory = path.parent.toRealPath()
        ZipFile(path.toFile()).use { zip ->
            if (zip.getEntry("classes.jar") == null) throw IOException("Missing classes.jar in AAR")
            zip.entries().asSequence().forEach { entry ->
                val entryDestination = directory.resolve(entry.name).toFile().canonicalFile.toPath()
                if (!entryDestination.startsWith(directory) || entryDestination == path) {
                    throw IOException("Invalid AAR entry: ${entry.name}")
                }
                if (entryDestination.parent == directory) {
                    when (entryDestination.fileName.toString()) {
                        "classes.dex", "maven-coordinate", "dependency-tree.json", "config" -> return@forEach
                    }
                }
                if (entry.isDirectory) {
                    Files.createDirectories(entryDestination)
                } else {
                    Files.createDirectories(entryDestination.parent)
                    zip.getInputStream(entry).use { input ->
                        Files.newOutputStream(entryDestination).use { output ->
                            input.copyTo(output)
                        }
                    }
                }
            }
        }
    }

    private fun saveDependencyTreeCache(
        cacheFile: Path,
        mainDep: Artifact,
        deps: Collection<Artifact>,
        builtInKeys: Set<String>
    ) {
        try {
            val entries = DependencyTreeCache.describe(mainDep, deps, builtInKeys)
            cacheFile.writeText(Gson().toJson(entries))
        } catch (_: Exception) {
            // Cache write failure is non-fatal
        }
    }

    private fun loadDependencyTreeCache(cacheFile: Path): List<Artifact>? {
        if (!Files.isRegularFile(cacheFile)) return null
        return try {
            val cached = Gson().fromJson(cacheFile.readText(), Helper.TYPE_MAP_LIST)
                ?: return null
            cached.map { entry ->
                val repoUrl = entry["repoUrl"] as? String
                val repoName = entry["repoName"] as? String
                Artifact(
                    groupId = entry["groupId"] as? String ?: return null,
                    artifactId = entry["artifactId"] as? String ?: return null,
                    version = entry["version"] as? String ?: return null
                ).apply {
                    extension = entry["extension"] as? String ?: "jar"
                    if (repoUrl != null && repoName != null) {
                        repository = object : Repository {
                            override fun getName() = repoName
                            override fun getURL() = repoUrl
                        }
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isBuiltInDependency(groupId: String, artifactId: String, version: String): Boolean {
        // Skip transitive deps that are already bundled as BuiltInLibraries.
        // This reduces unnecessary downloads, dex compilations, and DEX merge memory during build.
        // Even without skipping, DexMerger's KEEP_FIRST means the built-in wins unpredictably;
        // skipping makes that behavior deterministic.
        //
        // For libraries with breaking API changes between major versions (e.g. OkHttp 4→5),
        // we only skip if the built-in major version >= the required major version.
        // For all other groups the built-in versions are backward-compatible across minor versions.

        // Only skip specific androidx groups that are actually bundled in BuiltInLibraries.
        // Non-built-in androidx libs (media3, camera, compose, navigation, etc.) must NOT be skipped.
        if (groupId.startsWith("androidx.") && groupId in BUILT_IN_ANDROIDX_GROUPS) return true
        if (groupId == "com.google.firebase") return true
        if (groupId.startsWith("com.google.android.gms")) return true
        if (groupId.startsWith("com.google.android.datatransport")) return true
        if (groupId == "com.google.android.material") return true
        if (groupId == "com.google.android.play") return true
        if (groupId == "com.google.android.recaptcha") return true
        if (groupId == "com.google.android.ump") return true
        if (groupId.startsWith("org.jetbrains.kotlin")) return true  // Kotlin guarantees binary compat
        if (groupId == "org.jetbrains") return true
        if (groupId == "org.jspecify") return true
        if (groupId == "com.google.code.gson") return true
        if (groupId == "com.google.errorprone") return true
        if (groupId == "com.google.auto.value") return true
        if (groupId == "com.github.bumptech.glide") return true
        if (groupId == "com.airbnb.android" && artifactId == "lottie") return true
        if (groupId == "com.pierfrancescosoffritti.androidyoutubeplayer") return true
        if (groupId == "de.hdodenhof" && artifactId == "circleimageview") return true
        if (groupId == "com.andrognito" && artifactId == "patternlockview") return true
        if (groupId == "br.tiagohm.codeview") return true
        if (groupId == "affan.ahmad.otp") return true
        if (groupId == "com.sayuti") return true

        // Version-aware check for libraries with known breaking changes between major versions.
        // Skip only if the built-in major version >= required major version.
        if (groupId == "com.squareup.okhttp3") {
            // Built-in: okhttp-android-5.1.0 (major 5). OkHttp 4→5 removed some APIs.
            return parseMajorVersion(version) <= 5
        }
        if (groupId == "com.squareup.okio") {
            // Built-in: okio-jvm-3.15.0 (major 3). Okio 2→3 removed some APIs.
            return parseMajorVersion(version) <= 3
        }

        return false
    }

    /** Extracts the leading integer major version from a version string, e.g. "4.12.0" → 4. */
    private fun parseMajorVersion(version: String): Int =
        version.trimStart().split(".", "-").firstOrNull()?.toIntOrNull() ?: 0

    /**
     * Compiles a JAR to DEX using D8, trying without classpath first to minimize memory usage.
     * If the minimal-classpath attempt fails (e.g. desugaring needs type info from dependencies),
     * retries with full classpath. This reduces D8 memory from O(N) to O(1) for most libraries.
     */
    private fun compileJarWithFallback(jarFile: Path, jars: List<Path>, libraryJars: List<Path>) {
        Files.createDirectories(jarFile.parent)
        val minApi = buildSettings?.minSdkVersion ?: 26
        try {
            // Fast path: no classpath, minimal memory
            D8.run(
                D8Command.builder().setIntermediate(true).setMode(CompilationMode.RELEASE)
                    .setMinApiLevel(minApi)
                    .addProgramFiles(jarFile).addLibraryFiles(libraryJars)
                    .setOutput(jarFile.parent, OutputMode.DexIndexed).build()
            )
        } catch (_: Throwable) {
            // Fallback: full classpath for desugaring
            System.gc()
            D8.run(
                D8Command.builder().setIntermediate(true).setMode(CompilationMode.RELEASE)
                    .setMinApiLevel(minApi)
                    .addProgramFiles(jarFile).addLibraryFiles(libraryJars).addClasspathFiles(jars)
                    .setOutput(jarFile.parent, OutputMode.DexIndexed).build()
            )
        } finally {
            System.gc()
        }
    }
}
