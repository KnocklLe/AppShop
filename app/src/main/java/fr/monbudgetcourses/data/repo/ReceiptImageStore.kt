package fr.monbudgetcourses.data.repo

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Photos de tickets : stockées dans le répertoire privé de l'application (inaccessible aux
 * autres applications, exclu de la sauvegarde cloud automatique, chiffré par Android).
 */
class ReceiptImageStore(val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "receipts"))

    init {
        dir.mkdirs()
    }

    fun file(name: String): File = File(dir, name)

    fun exists(name: String?): Boolean = name != null && file(name).exists()

    fun save(bitmap: Bitmap, quality: Int = 88): String {
        val name = "ticket_${UUID.randomUUID()}.jpg"
        file(name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }
        return name
    }

    fun saveStream(name: String, input: InputStream) {
        file(safeName(name)).outputStream().use { input.copyTo(it) }
    }

    fun delete(name: String) {
        file(safeName(name)).delete()
    }

    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    fun allFiles(): List<File> = dir.listFiles()?.filter { it.isFile }.orEmpty()

    /** Empêche toute écriture hors du dossier (noms issus d'une sauvegarde importée). */
    fun safeName(name: String): String = File(name).name
}
