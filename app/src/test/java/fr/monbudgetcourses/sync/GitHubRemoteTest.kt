package fr.monbudgetcourses.sync

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64

/** Faux serveur reproduisant le comportement de l'API « contents » de GitHub. */
class FakeGitHub(var isPrivate: Boolean = true) {
    val files = LinkedHashMap<String, ByteArray>()
    var requests = 0
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val url get() = "http://127.0.0.1:${server.address.port}"

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }

    init {
        server.createContext("/") { ex -> handle(ex) }
        server.start()
    }

    fun stop() = server.stop(0)

    private fun send(ex: HttpExchange, code: Int, body: ByteArray) {
        ex.sendResponseHeaders(code, if (body.isEmpty()) -1 else body.size.toLong())
        if (body.isNotEmpty()) ex.responseBody.use { it.write(body) }
        ex.close()
    }

    private fun send(ex: HttpExchange, code: Int, json: JsonObject) = send(ex, code, json.toString().toByteArray())

    private fun handle(ex: HttpExchange) {
        requests++
        if (ex.requestHeaders.getFirst("Authorization") != "Bearer secret") {
            return send(ex, 401, buildJsonObject { put("message", "Bad credentials") })
        }
        val path = ex.requestURI.rawPath
        val contents = "/repos/moi/courses/contents/"
        when {
            path == "/repos/moi/courses" -> send(ex, 200, buildJsonObject {
                put("private", isPrivate); put("default_branch", "main")
                put("permissions", buildJsonObject { put("push", true) })
            })
            path.startsWith("/repos/moi/courses/git/trees/") -> {
                if (files.isEmpty()) return send(ex, 409, buildJsonObject { put("message", "Git Repository is empty.") })
                send(ex, 200, buildJsonObject { put("tree", buildJsonArray { files.keys.forEach { add(buildJsonObject { put("path", it) }) } }) })
            }
            path.startsWith(contents) -> {
                val file = URLDecoder.decode(path.removePrefix(contents), "UTF-8")
                val current = files[file]
                when (ex.requestMethod) {
                    "GET" -> when {
                        current == null -> send(ex, 404, buildJsonObject { put("message", "Not Found") })
                        ex.requestHeaders.getFirst("Accept") == "application/vnd.github.raw" -> send(ex, 200, current)
                        else -> send(ex, 200, buildJsonObject {
                            put("sha", sha(current))
                            // GitHub coupe le base64 en lignes de 60 caractères.
                            put("content", Base64.getEncoder().encodeToString(current).chunked(60).joinToString("\n"))
                        })
                    }
                    "PUT" -> {
                        val body = Json.parseToJsonElement(ex.requestBody.readBytes().toString(Charsets.UTF_8)).jsonObject
                        val givenSha = body["sha"]?.jsonPrimitive?.contentOrNull
                        when {
                            current != null && givenSha == null -> send(ex, 422, buildJsonObject { put("message", "sha wasn't supplied") })
                            current != null && givenSha != sha(current) -> send(ex, 409, buildJsonObject { put("message", "does not match") })
                            current == null && givenSha != null -> send(ex, 404, buildJsonObject { put("message", "Not Found") })
                            else -> {
                                files[file] = Base64.getDecoder().decode(body["content"]!!.jsonPrimitive.content)
                                send(ex, if (current == null) 201 else 200, buildJsonObject { put("content", buildJsonObject { put("sha", sha(files[file]!!)) }) })
                            }
                        }
                    }
                    else -> send(ex, 405, ByteArray(0))
                }
            }
            else -> send(ex, 404, buildJsonObject { put("message", "Not Found") })
        }
    }
}

class GitHubRemoteTest {
    private lateinit var gh: FakeGitHub
    private fun remote(token: String = "secret") =
        GitHubRemote(GitHubConfig(owner = "moi", repo = "courses", token = token, apiBase = gh.url))

    @Before fun start() { gh = FakeGitHub() }
    @After fun stop() { gh.stop() }

    @Test fun `lecture ecriture et conflit de version`() = runBlocking {
        val r = remote()
        r.checkAccess()
        assertNull(r.readData())
        assertTrue(r.writeData("{\"v\":1}", null))
        val first = r.readData()!!
        assertEquals("{\"v\":1}", first.text)
        assertTrue(r.writeData("{\"v\":2}", first.sha))
        // Un autre appareil a écrit entre-temps : l'ancienne version est refusée.
        assertFalse(r.writeData("{\"v\":3}", first.sha))
        assertFalse(r.writeData("{\"v\":3}", null))
        assertEquals("{\"v\":2}", r.readData()!!.text)
        assertEquals(setOf("mon-budget-courses/sync.json"), gh.files.keys)
    }

    @Test fun `texte accentue et volumineux preserve`() = runBlocking {
        val r = remote()
        val text = "Épicerie, crème fraîche, 12,50 € — " + "x".repeat(5000)
        r.writeData(text, null)
        assertEquals(text, r.readData()!!.text)
    }

    @Test fun `photos envoyees listees et telechargees`() = runBlocking {
        val r = remote()
        r.checkAccess()
        assertTrue(r.listImages().isEmpty())
        val bytes = ByteArray(3000) { (it % 251).toByte() }
        r.uploadImage("ticket_1.jpg", bytes)
        r.uploadImage("ticket_1.jpg", bytes) // déjà présente : ignorée sans erreur
        assertEquals(setOf("ticket_1.jpg"), r.listImages())
        assertArrayEquals(bytes, r.downloadImage("ticket_1.jpg"))
        assertNull(r.downloadImage("absente.jpg"))
    }

    @Test fun `depot public refuse et jeton invalide signale`() = runBlocking {
        gh.isPrivate = false
        try { remote().checkAccess(); fail() } catch (e: SyncException) { assertTrue(e.message!!.contains("public")) }
        gh.isPrivate = true
        try { remote("mauvais").checkAccess(); fail() } catch (e: SyncException) { assertTrue(e.message!!.contains("Jeton")) }
    }

    @Test fun `format du depot accepte plusieurs ecritures`() {
        assertEquals("moi" to "courses", GitHubConfig.parseRepository("moi/courses"))
        assertEquals("KnocklLe" to "mes-courses", GitHubConfig.parseRepository("https://github.com/KnocklLe/mes-courses.git"))
        assertNull(GitHubConfig.parseRepository("pas un depot"))
    }
}
