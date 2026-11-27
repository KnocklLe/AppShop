package fr.monbudgetcourses.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Version publiée sur GitHub (Releases du dépôt de l'application). */
data class AppRelease(
    val version: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val sizeBytes: Long,
    /** Empreinte SHA-256 publiée par GitHub pour le fichier, si disponible. */
    val sha256: String?,
    val pageUrl: String,
)

class UpdateException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Logique pure (testée) : comparaison de versions, lecture de la réponse GitHub, choix du fichier. */
object ReleaseParser {
    private val json = Json { ignoreUnknownKeys = true }

    /** Texte lisible à partir des notes Markdown de GitHub (titres, gras, code, puces). */
    fun plainNotes(markdown: String): String = markdown.replace("\r", "").lines()
        .joinToString("\n") { line ->
            line.trimEnd()
                .replace(Regex("""^#{1,6}\s*"""), "")
                .replace(Regex("""^\s*[-*]\s+"""), "• ")
                .replace("**", "").replace("__", "").replace("`", "")
        }
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()

    /** "v1.10.0" > "1.9.3" ; les suffixes non numériques sont ignorés. */
    fun isNewer(remote: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V").split('.', '-', '+')
            .map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val a = parts(remote)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /**
     * Lit la réponse de /releases/latest. Choisit le fichier APK adapté au processeur de l'appareil :
     * un fichier dont le nom contient l'architecture principale (ex. « x86_64 ») s'il existe, sinon
     * l'APK standard (téléphones ARM).
     */
    fun parse(body: String, supportedAbis: List<String>): AppRelease? {
        val obj = json.parseToJsonElement(body).jsonObject
        val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val assets = obj["assets"]?.jsonArray.orEmpty().map { it.jsonObject }
            .filter { it["name"]?.jsonPrimitive?.contentOrNull.orEmpty().endsWith(".apk", ignoreCase = true) }
        if (assets.isEmpty()) return null
        fun name(a: kotlinx.serialization.json.JsonObject) = a["name"]!!.jsonPrimitive.content
        val abiSpecific = listOf("x86_64", "x86", "arm64-v8a", "armeabi-v7a")
        val chosen = supportedAbis.firstNotNullOfOrNull { abi -> assets.firstOrNull { name(it).contains(abi, ignoreCase = true) } }
            ?: assets.firstOrNull { a -> abiSpecific.none { name(a).contains(it, ignoreCase = true) } }
            ?: assets.first()
        val digest = chosen["digest"]?.jsonPrimitive?.contentOrNull
        return AppRelease(
            version = tag.removePrefix("v").removePrefix("V"),
            notes = plainNotes(obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()),
            apkName = name(chosen),
            apkUrl = chosen["browser_download_url"]!!.jsonPrimitive.content,
            sizeBytes = chosen["size"]?.jsonPrimitive?.longOrNull ?: -1,
            sha256 = digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase(),
            pageUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        )
    }
}

/**
 * Recherche, téléchargement et installation des mises à jour publiées dans les Releases GitHub.
 * Rien n'est installé sans l'accord de l'utilisateur : Android affiche toujours sa propre
 * confirmation, et refuse une mise à jour qui ne serait pas signée avec la même clé.
 */
class AppUpdater(
    private val context: Context,
    private val repository: String,
    private val currentVersion: String,
    private val apiBase: String = "https://api.github.com",
) {
    private val dir get() = File(context.cacheDir, "updates").apply { mkdirs() }

    /** Dernière version publiée, ou null s'il n'y en a aucune. */
    suspend fun latest(): AppRelease? = withContext(Dispatchers.IO) {
        val c = open("${apiBase.trimEnd('/')}/repos/$repository/releases/latest")
        try {
            when (val code = c.responseCode) {
                200 -> ReleaseParser.parse(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }, Build.SUPPORTED_ABIS.toList())
                404 -> null
                403, 429 -> throw UpdateException("GitHub limite temporairement les vérifications : réessaie dans une heure.")
                else -> throw UpdateException("Erreur GitHub $code lors de la recherche de mise à jour.")
            }
        } catch (e: IOException) {
            throw UpdateException("Impossible de joindre GitHub : vérifie la connexion Internet.", e)
        } finally {
            c.disconnect()
        }
    }

    fun isNewer(release: AppRelease) = ReleaseParser.isNewer(release.version, currentVersion)

    /** Télécharge l'APK puis vérifie taille, empreinte SHA-256, nom du paquet et numéro de version. */
    suspend fun download(release: AppRelease, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "mise-a-jour-${release.version}.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        val c = open(release.apkUrl, accept = "application/octet-stream")
        try {
            if (c.responseCode != 200) throw UpdateException("Téléchargement impossible (erreur ${c.responseCode}).")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: release.sizeBytes
            var read = 0L
            c.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); digest.update(buf, 0, n)
                        read += n
                        if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (release.sizeBytes > 0 && read != release.sizeBytes) throw UpdateException("Téléchargement incomplet : réessaie.")
        } catch (e: IOException) {
            target.delete()
            throw UpdateException("Téléchargement interrompu : vérifie la connexion Internet.", e)
        } finally {
            c.disconnect()
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (release.sha256 != null && sha != release.sha256) {
            target.delete(); throw UpdateException("Le fichier téléchargé est corrompu (empreinte invalide).")
        }
        verifyPackage(target)
        target
    }

    private fun verifyPackage(apk: File) {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val info = pm.getPackageArchiveInfo(apk.path, 0) ?: run { apk.delete(); throw UpdateException("Le fichier téléchargé n'est pas une application valide.") }
        if (info.packageName != context.packageName) { apk.delete(); throw UpdateException("Le fichier téléchargé n'est pas Mon Budget Courses.") }
        @Suppress("DEPRECATION")
        val installed = pm.getPackageInfo(context.packageName, 0)
        val newCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val oldCode = if (Build.VERSION.SDK_INT >= 28) installed.longVersionCode else installed.versionCode.toLong()
        if (newCode <= oldCode) { apk.delete(); throw UpdateException("Cette version n'est pas plus récente que celle installée.") }
    }

    /** Android exige d'autoriser l'application à installer des mises à jour (une seule fois). */
    fun canInstall(): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** Ouvre l'installateur d'Android sur l'APK téléchargé (confirmation par l'utilisateur). */
    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun open(url: String, accept: String = "application/vnd.github+json"): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "MonBudgetCourses-Android")
        }

    @Suppress("unused")
    private fun PackageManager.unused() = Unit
}
