package fr.monbudgetcourses.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.security.MessageDigest

class ReleaseParserTest {
    @Test fun `comparaison de versions`() {
        assertTrue(ReleaseParser.isNewer("v1.2.0", "1.1.0"))
        assertTrue(ReleaseParser.isNewer("1.10.0", "1.9.3"))
        assertTrue(ReleaseParser.isNewer("2", "1.9.9"))
        assertFalse(ReleaseParser.isNewer("v1.2.0", "1.2.0"))
        assertFalse(ReleaseParser.isNewer("1.1.9", "1.2.0"))
        assertFalse(ReleaseParser.isNewer("1.2", "1.2.0"))
    }

    private val body = """
        {"tag_name":"v1.3.0","html_url":"https://github.com/x/y/releases/tag/v1.3.0","body":"- Nouveau",
         "assets":[
           {"name":"notes.txt","browser_download_url":"https://e/notes.txt","size":10},
           {"name":"MonBudgetCourses-1.3.0.apk","browser_download_url":"https://e/arm.apk","size":100,"digest":"sha256:ABCD"},
           {"name":"MonBudgetCourses-1.3.0-x86_64.apk","browser_download_url":"https://e/x86.apk","size":200}
         ]}
    """.trimIndent()

    @Test fun `telephone ARM recoit l APK standard`() {
        val r = ReleaseParser.parse(body, listOf("arm64-v8a", "armeabi-v7a"))!!
        assertEquals("1.3.0", r.version)
        assertEquals("https://e/arm.apk", r.apkUrl)
        assertEquals("abcd", r.sha256)
        assertEquals("• Nouveau", r.notes)
    }

    @Test fun `notes markdown rendues lisibles`() {
        assertEquals("Nouveautés\n\n• Sync : ok", ReleaseParser.plainNotes("## Nouveautés\r\n\n- **Sync** : `ok`"))
    }

    @Test fun `appareil x86_64 recoit l APK dedie`() {
        assertEquals("https://e/x86.apk", ReleaseParser.parse(body, listOf("x86_64", "arm64-v8a"))!!.apkUrl)
    }

    @Test fun `release sans APK ignoree`() {
        assertNull(ReleaseParser.parse("""{"tag_name":"v2.0.0","assets":[]}""", listOf("arm64-v8a")))
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = android.app.Application::class)
class AppUpdaterTest {
    private lateinit var server: HttpServer
    private val apk = ByteArray(4096) { (it * 7).toByte() }
    private var latestJson = ""

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/repos/moi/app/releases/latest") { ex ->
            val b = latestJson.toByteArray()
            if (b.isEmpty()) { ex.sendResponseHeaders(404, -1); ex.close() } else { ex.sendResponseHeaders(200, b.size.toLong()); ex.responseBody.use { it.write(b) } }
        }
        server.createContext("/download/app.apk") { ex -> ex.sendResponseHeaders(200, apk.size.toLong()); ex.responseBody.use { it.write(apk) } }
        server.start()
    }

    @After fun stop() = server.stop(0)

    private val base get() = "http://127.0.0.1:${server.address.port}"
    private fun updater(current: String = "1.2.0") =
        AppUpdater(ApplicationProvider.getApplicationContext<Context>(), "moi/app", current, apiBase = base)

    private fun release(sha: String?, size: Long = apk.size.toLong()) =
        AppRelease("1.3.0", "", "app.apk", "$base/download/app.apk", size, sha, "")

    @Test fun `aucune release publiee`() = runBlocking {
        assertNull(updater().latest())
    }

    @Test fun `nouvelle version detectee`() = runBlocking {
        latestJson = """{"tag_name":"v1.3.0","assets":[{"name":"MonBudgetCourses-1.3.0.apk","browser_download_url":"$base/download/app.apk","size":${apk.size}}]}"""
        val u = updater()
        val r = u.latest()!!
        assertTrue(u.isNewer(r))
        assertFalse(updater("1.3.0").isNewer(r))
    }

    @Test fun `fichier corrompu ou incomplet refuse`() = runBlocking {
        try { updater().download(release("00".repeat(32))) {}; fail() } catch (e: UpdateException) { assertTrue(e.message!!.contains("corrompu")) }
        try { updater().download(release(null, size = 9999)) {}; fail() } catch (e: UpdateException) { assertTrue(e.message!!.contains("incomplet")) }
    }

    @Test fun `fichier qui n est pas une application refuse`() = runBlocking {
        var progress = 0f
        try { updater().download(release(sha(apk))) { progress = it }; fail() } catch (e: UpdateException) { assertTrue(e.message!!.contains("application valide")) }
        assertEquals(1f, progress)
    }
}
