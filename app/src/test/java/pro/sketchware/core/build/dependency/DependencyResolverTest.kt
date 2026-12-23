package pro.sketchware.core.build.dependency

import org.cosmic.ide.dependency.resolver.api.Artifact
import org.cosmic.ide.dependency.resolver.api.Repository
import org.cosmic.ide.dependency.resolver.eventReciever
import org.cosmic.ide.dependency.resolver.pomCache
import org.cosmic.ide.dependency.resolver.repositories
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

class DependencyResolverTest {
    @get:Rule val temp = TemporaryFolder()
    private val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val oldRepositories = repositories.toList()
    private val oldReceiver = eventReciever
    private val result = mutableListOf<String>()
    private val cache get() = temp.root.resolve("root-v1/dependency-tree.json")

    @Before
    fun setup() {
        repositories.clear()
        repositories.add(object : Repository {
            override fun getName() = "test"
            override fun getURL() = "http://127.0.0.1:${server.localPort}"
            override fun checkExists(artifact: Artifact) = artifact.groupId != "missing"
        })
        cachedLibrary(temp.root, "root")
    }

    @After
    fun tearDown() {
        server.close()
        repositories.clear()
        repositories.addAll(oldRepositories)
        eventReciever = oldReceiver
        pomCache.keys.removeAll { it.startsWith("test.deps:") }
    }

    @Test
    fun interruptedDownloadCannotBecomeACacheHit() {
        resolve("partial")
        assertEquals(listOf("failed"), result)
        assertFalse(temp.root.resolve("partial-v1").exists())
        assertFalse(cache.exists())
    }

    @Test
    fun unavailableChildStopsResolutionBeforeDexing() {
        resolve("unavailable")
        assertEquals(listOf("failed"), result)
        assertFalse(temp.root.resolve("unavailable-v1/classes.jar").exists())
        assertFalse(cache.exists())
    }

    @Test
    fun missingRepositoryDoesNotSilentlyDropRequiredChild() {
        resolve("unavailable", group = "missing")
        assertEquals(listOf("failed"), result)
        assertFalse(cache.exists())
    }

    @Test
    fun invalidPackagingStopsTheWholeDownload() {
        resolve("unsupported", packaging = "war")
        assertEquals(listOf("invalid packaging"), result)
        assertFalse(cache.exists())
    }

    @Test
    fun optionalDependencyCanStillBeSkipped() {
        resolve("optional", optional = true)
        assertEquals(listOf("root-v1"), result)
        assertTrue(cache.isFile)
    }

    @Test
    fun includesRootAndCachedDependencyFromFallbackDirectory() {
        cachedLibrary(temp.root.resolve("fallback"), "cached")
        resolve("cached")
        assertEquals(listOf("root-v1", "cached-v1"), result)
        assertTrue(cache.isFile)
    }

    @Test
    fun incompletePrimaryCannotBeMaskedByTheFallback() {
        cachedLibrary(temp.root.resolve("fallback"), "cached")
        val old = temp.root.resolve("cached-v1/classes.jar")
        old.parentFile.mkdirs()
        old.writeText("truncated")
        resolve("cached")
        assertEquals(listOf("failed"), result)
        assertEquals("truncated", old.readText())
        assertFalse(cache.exists())
    }

    @Test
    fun invalidAarDoesNotPublishAnIncompleteDirectory() {
        resolve("broken", packaging = "aar")
        assertEquals(listOf("unzip", "failed"), result)
        assertFalse(temp.root.resolve("broken-v1").exists())
        assertFalse(cache.exists())
    }

    @Test
    fun repairingAnAarKeepsThePackageOverrideAndRequiresNewDex() {
        val emptyJar = temp.root.resolve("root-v1/classes.jar")
        emptyJar.copyTo(temp.root.resolve("core-lambda-stubs.jar"))
        emptyJar.copyTo(temp.root.resolve("android.jar"))
        val dir = temp.newFolder("repair-v1")
        val config = dir.resolve("config")
        config.writeText("custom.package")
        dir.resolve("classes.dex").writeText("old dex")
        resolve("repair", packaging = "aar")
        assertEquals(listOf("unzip", "dexing", "dex failed"), result)
        assertEquals("custom.package", config.readText())
        assertFalse(dir.resolve("classes.dex").exists())
        assertFalse(cache.exists())
    }

    private fun zip(name: String, content: ByteArray) = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use {
            it.putNextEntry(ZipEntry(name))
            it.write(content)
        }
    }.toByteArray()

    private fun cachedLibrary(root: File, name: String) {
        val dir = root.resolve("$name-v1")
        dir.mkdirs()
        ZipOutputStream(dir.resolve("classes.jar").outputStream()).close()
        dir.resolve("classes.dex").writeText("cached")
    }

    private fun resolve(
        child: String, group: String = "test.deps",
        packaging: String = "jar", optional: Boolean = false
    ) {
        val deps = """
            <dependencies><dependency>
                <groupId>$group</groupId><artifactId>$child</artifactId>
                <version>1</version><optional>$optional</optional>
            </dependency></dependencies>
        """.trimIndent()
        serveRepository { path ->
            when {
                path.endsWith(".pom") -> {
                    val root = path.endsWith("/root-1.pom")
                    """
                        <project>
                            <groupId>test.deps</groupId><artifactId>${if (root) "root" else child}</artifactId>
                            <version>1</version><packaging>${if (root) "jar" else packaging}</packaging>
                            ${if (root) deps else ""}
                        </project>
                    """.trimIndent().toByteArray()
                }
                path.endsWith("/partial-1.jar") -> byteArrayOf(1, 2, 3)
                path.endsWith("/broken-1.aar") -> zip("classes.jar", byteArrayOf())
                path.endsWith("/repair-1.aar") -> zip("classes.jar", zip("Broken.class", byteArrayOf(1)))
                else -> byteArrayOf()
            }
        }
        val resolver = DependencyResolver(
            "test.deps", "root", "1", false, null,
            temp.root, temp.root.resolve("fallback"), temp.root
        )
        resolver.resolveDependency(object : DependencyResolver.DependencyResolverCallback() {
            override fun onDownloadError(artifact: Artifact, error: Throwable) { result.add("failed") }
            override fun invalidPackaging(artifact: Artifact) { result.add("invalid packaging") }
            override fun unzipping(artifact: Artifact) { result.add("unzip") }
            override fun dexing(artifact: Artifact) { result.add("dexing") }
            override fun dexingFailed(artifact: Artifact, e: Exception) { result.add("dex failed") }
            override fun onTaskCompleted(artifacts: List<String>) { result.addAll(artifacts) }
        })
    }

    private fun serveRepository(response: (String) -> ByteArray) {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val client = try {
                    server.accept()
                } catch (e: SocketException) {
                    if (server.isClosed) break else throw e
                }
                client.use {
                    val request = it.getInputStream().bufferedReader()
                    val path = request.readLine().substringAfter(' ').substringBefore(' ')
                    while (!request.readLine().isNullOrEmpty()) Unit
                    val output = it.getOutputStream()
                    val body = response(path)
                    val status = if (body.isEmpty()) "404 Not Found" else "200 OK"
                    val length = if (path.endsWith("/partial-1.jar")) 100 else body.size
                    output.write("HTTP/1.1 $status\r\nContent-Length: $length\r\nConnection: close\r\n\r\n".toByteArray())
                    output.write(body)
                }
            }
        }
    }
}
