package fr.monbudgetcourses.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

/** Fichier lu à distance avec son identifiant de version (sha GitHub). */
class RemoteFile(val text: String, val sha: String)

/** Stockage distant utilisé par la synchronisation (GitHub en production, mémoire dans les tests). */
interface SyncRemote {
    /** Vérifie l'accès ; lève [SyncException] avec un message clair sinon. */
    suspend fun checkAccess()
    suspend fun readData(): RemoteFile?
    /** Écrit le fichier ; retourne false si une autre version a été écrite entre-temps (conflit). */
    suspend fun writeData(text: String, previousSha: String?): Boolean
    suspend fun listImages(): Set<String>
    suspend fun uploadImage(name: String, bytes: ByteArray)
    suspend fun downloadImage(name: String): ByteArray?
}

class SyncException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class GitHubConfig(
    val owner: String,
    val repo: String,
    /** Vide = branche par défaut du dépôt. */
    val branch: String = "",
    /** Dossier du dépôt contenant sync.json et les photos. */
    val folder: String = DEFAULT_FOLDER,
    val token: String,
    val apiBase: String = "https://api.github.com",
) {
    val dataPath: String get() = "${folder.trim('/')}/sync.json"
    val imagesPath: String get() = "${folder.trim('/')}/tickets"

    companion object {
        const val DEFAULT_FOLDER = "mon-budget-courses"

        /** Accepte "proprietaire/depot" ou une URL https://github.com/proprietaire/depot(.git). */
        fun parseRepository(input: String): Pair<String, String>? {
            val s = input.trim().removeSuffix("/").removeSuffix(".git")
                .removePrefix("https://").removePrefix("http://").removePrefix("www.").removePrefix("github.com/")
            val parts = s.split('/').filter { it.isNotBlank() }
            if (parts.size != 2) return null
            val ok = Regex("[A-Za-z0-9_.-]+")
            return if (parts.all { ok.matches(it) }) parts[0] to parts[1] else null
        }
    }
}

/**
 * Accès au dépôt via l'API REST GitHub (contenus). Le jeton n'est envoyé qu'à l'API GitHub, en HTTPS.
 * Le dépôt doit être privé : les données de dépenses ne doivent jamais être publiques.
 */
class GitHubRemote(private val config: GitHubConfig) : SyncRemote {
    private val json = Json { ignoreUnknownKeys = true }
    private var defaultBranch: String? = null

    private val repoUrl get() = "${config.apiBase.trimEnd('/')}/repos/${enc(config.owner)}/${enc(config.repo)}"
    private val branch: String? get() = config.branch.trim().ifEmpty { null }

    override suspend fun checkAccess() {
        val r = request("GET", repoUrl)
        when (r.code) {
            200 -> Unit
            401 -> throw SyncException("Jeton GitHub invalide ou expiré.")
            403 -> throw SyncException("Accès refusé par GitHub : vérifie les permissions du jeton.")
            404 -> throw SyncException("Dépôt ${config.owner}/${config.repo} introuvable, ou jeton sans accès à ce dépôt.")
            else -> throw httpError(r)
        }
        val obj = json.parseToJsonElement(r.body).jsonObject
        if (obj["private"]?.jsonPrimitive?.booleanOrNull != true) {
            throw SyncException("Ce dépôt est public : tes dépenses y seraient visibles par tout le monde. Utilise un dépôt privé.")
        }
        val canPush = obj["permissions"]?.jsonObject?.get("push")?.jsonPrimitive?.booleanOrNull
        if (canPush == false) throw SyncException("Le jeton peut lire ce dépôt mais pas y écrire (permission « Contents : Read and write » requise).")
        defaultBranch = obj["default_branch"]?.jsonPrimitive?.contentOrNull
    }

    override suspend fun readData(): RemoteFile? {
        val r = request("GET", contentsUrl(config.dataPath))
        if (r.code == 404) return null
        if (r.code != 200) throw httpError(r)
        val obj = json.parseToJsonElement(r.body).jsonObject
        val sha = obj["sha"]!!.jsonPrimitive.content
        val encoded = obj["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val text = if (encoded.isNotBlank()) {
            String(Base64.getMimeDecoder().decode(encoded), Charsets.UTF_8)
        } else {
            // Fichier de plus de 1 Mo : l'API ne renvoie pas le contenu, on le lit en brut.
            val raw = request("GET", contentsUrl(config.dataPath), accept = "application/vnd.github.raw")
            if (raw.code != 200) throw httpError(raw)
            raw.body
        }
        return RemoteFile(text, sha)
    }

    override suspend fun writeData(text: String, previousSha: String?): Boolean {
        val body = buildJsonObject {
            put("message", "Synchronisation Mon Budget Courses")
            put("content", Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)))
            previousSha?.let { put("sha", it) }
            branch?.let { put("branch", it) }
        }
        val r = request("PUT", "$repoUrl/contents/${encPath(config.dataPath)}", body = body.toString())
        return when (r.code) {
            200, 201 -> true
            409, 422 -> false // version modifiée entre-temps par un autre appareil
            else -> throw httpError(r)
        }
    }

    override suspend fun listImages(): Set<String> {
        val ref = branch ?: defaultBranch ?: "HEAD"
        val r = request("GET", "$repoUrl/git/trees/${enc(ref)}?recursive=1")
        if (r.code == 404 || r.code == 409) return emptySet() // dépôt vide
        if (r.code != 200) throw httpError(r)
        val prefix = config.imagesPath + "/"
        val tree = json.parseToJsonElement(r.body).jsonObject["tree"]?.jsonArray ?: JsonArray(emptyList())
        return tree.mapNotNull { e: JsonElement ->
            val path = e.jsonObject["path"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (path.startsWith(prefix) && path.indexOf('/', prefix.length) < 0) path.removePrefix(prefix) else null
        }.toSet()
    }

    override suspend fun uploadImage(name: String, bytes: ByteArray) {
        val body = buildJsonObject {
            put("message", "Photo de ticket")
            put("content", Base64.getEncoder().encodeToString(bytes))
            branch?.let { put("branch", it) }
        }
        val r = request("PUT", "$repoUrl/contents/${encPath(config.imagesPath + "/" + name)}", body = body.toString())
        if (r.code !in listOf(200, 201, 422)) throw httpError(r) // 422 : déjà envoyée par un autre appareil
    }

    override suspend fun downloadImage(name: String): ByteArray? {
        val r = requestBytes(contentsUrl(config.imagesPath + "/" + name))
        return r
    }

    // ------------------------------------------------------------------ HTTP

    private class Response(val code: Int, val body: String)

    private fun contentsUrl(path: String): String =
        "$repoUrl/contents/${encPath(path)}" + (branch?.let { "?ref=${enc(it)}" } ?: "")

    private fun open(url: String, method: String, accept: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("Accept", accept)
        c.setRequestProperty("Authorization", "Bearer ${config.token}")
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        c.setRequestProperty("User-Agent", "MonBudgetCourses-Android")
        return c
    }

    private fun request(method: String, url: String, body: String? = null, accept: String = "application/vnd.github+json"): Response {
        val c = open(url, method, accept)
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            return Response(code, text)
        } catch (e: IOException) {
            throw SyncException("Impossible de joindre GitHub : vérifie la connexion Internet.", e)
        } finally {
            c.disconnect()
        }
    }

    private fun requestBytes(url: String): ByteArray? {
        val c = open(url, "GET", "application/vnd.github.raw")
        try {
            val code = c.responseCode
            if (code == 404) return null
            if (code != 200) throw httpError(Response(code, c.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()))
            return c.inputStream.use { it.readBytes() }
        } catch (e: IOException) {
            throw SyncException("Impossible de joindre GitHub : vérifie la connexion Internet.", e)
        } finally {
            c.disconnect()
        }
    }

    private fun httpError(r: Response): SyncException {
        val message = runCatching { json.parseToJsonElement(r.body).jsonObject["message"]?.jsonPrimitive?.contentOrNull }.getOrNull()
        return when (r.code) {
            401 -> SyncException("Jeton GitHub invalide ou expiré.")
            403 -> SyncException("Accès refusé par GitHub (permissions du jeton ou limite de requêtes atteinte).")
            else -> SyncException("Erreur GitHub ${r.code}" + (message?.let { " : $it" } ?: ""))
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun encPath(path: String) = path.split('/').joinToString("/") { enc(it) }

    @Suppress("unused")
    private fun JsonObject.flag(name: String) = this[name]?.jsonPrimitive?.boolean
}
