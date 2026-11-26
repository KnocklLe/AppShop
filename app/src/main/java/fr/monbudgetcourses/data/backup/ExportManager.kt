package fr.monbudgetcourses.data.backup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import fr.monbudgetcourses.core.money.Money
import fr.monbudgetcourses.core.money.Quantity
import fr.monbudgetcourses.core.time.DateFormats
import fr.monbudgetcourses.core.time.Periods
import fr.monbudgetcourses.core.time.TimeRange
import fr.monbudgetcourses.data.db.AppDatabase
import fr.monbudgetcourses.data.db.CategoryEntity
import fr.monbudgetcourses.data.db.ExpenseSource
import fr.monbudgetcourses.data.db.ExpenseWithItems
import fr.monbudgetcourses.data.repo.ReceiptImageStore
import fr.monbudgetcourses.data.repo.toSpendEntry
import fr.monbudgetcourses.data.settings.SettingsRepository
import fr.monbudgetcourses.domain.analytics.StatsCalculator
import fr.monbudgetcourses.domain.budget.BudgetCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

fun ExpenseSource.label(): String = when (this) {
    ExpenseSource.QUICK -> "Achat rapide"
    ExpenseSource.LIST -> "Liste de courses"
    ExpenseSource.RECEIPT -> "Ticket scanné"
}

/** Exports CSV (compatible Excel, séparateur « ; »), rapport PDF et archive des tickets. */
class ExportManager(
    private val context: Context,
    private val db: AppDatabase,
    private val images: ReceiptImageStore,
    private val settings: SettingsRepository,
) {
    private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    private suspend fun load(range: TimeRange?): Pair<List<ExpenseWithItems>, Map<Long, CategoryEntity>> {
        val all = db.expenseDao().getAllWithItems()
        val list = if (range == null) all else all.filter { it.expense.dateMillis in range }
        return list.sortedBy { it.expense.dateMillis } to db.categoryDao().getAll().associateBy { it.id }
    }

    /** Une ligne par dépense. */
    suspend fun exportExpensesCsv(uri: Uri, range: TimeRange?): Int = withContext(Dispatchers.IO) {
        val (list, cats) = load(range)
        write(uri) { out ->
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) // BOM UTF-8 pour Excel
            val sb = StringBuilder()
            sb.appendLine(row("Date", "Heure", "Magasin", "Catégorie", "Origine", "Montant (€)", "Réductions (€)", "Nb articles", "Commentaire"))
            list.forEach { e ->
                val dt = Periods.toLocalDateTime(e.expense.dateMillis)
                val cat = e.expense.categoryId?.let { cats[it]?.name }
                    ?: if (e.items.isNotEmpty()) "Plusieurs" else "Non classé"
                sb.appendLine(
                    row(
                        dateFmt.format(dt), timeFmt.format(dt), e.expense.storeName.orEmpty(), cat, e.expense.source.label(),
                        Money.toInput(e.expense.amountCents), Money.toInput(e.expense.discountCents),
                        e.items.count { !it.isDiscount }.toString(), e.expense.note.orEmpty(),
                    )
                )
            }
            out.write(sb.toString().toByteArray(Charsets.UTF_8))
        }
        list.size
    }

    /** Une ligne par article (tickets et listes). */
    suspend fun exportItemsCsv(uri: Uri, range: TimeRange?): Int = withContext(Dispatchers.IO) {
        val (list, cats) = load(range)
        var count = 0
        write(uri) { out ->
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            val sb = StringBuilder()
            sb.appendLine(row("Date", "Magasin", "Produit", "Catégorie", "Quantité", "Prix unitaire (€)", "Total (€)", "Remise", "Origine"))
            list.forEach { e ->
                val d = dateFmt.format(Periods.toLocalDate(e.expense.dateMillis))
                e.items.sortedBy { it.position }.forEach { i ->
                    count++
                    sb.appendLine(
                        row(
                            d, e.expense.storeName.orEmpty(), i.name, i.categoryId?.let { cats[it]?.name } ?: "Non classé",
                            Quantity.format(i.quantityMilli), Money.toInput(i.unitPriceCents), Money.toInput(i.totalCents),
                            if (i.isDiscount) "oui" else "non", e.expense.source.label(),
                        )
                    )
                }
            }
            out.write(sb.toString().toByteArray(Charsets.UTF_8))
        }
        count
    }

    /** Archive .zip : photos des tickets + récapitulatif CSV. */
    suspend fun exportReceiptsZip(uri: Uri): Int = withContext(Dispatchers.IO) {
        val (list, _) = load(null)
        val receipts = list.filter { it.receipt != null }
        write(uri) { raw ->
            ZipOutputStream(raw.buffered()).use { zip ->
                val sb = StringBuilder()
                sb.appendLine(row("Date", "Magasin", "Adresse", "Total TTC (€)", "Payé (€)", "Photo", "Articles"))
                receipts.forEach { e ->
                    val r = e.receipt!!
                    val dt = Periods.toLocalDateTime(e.expense.dateMillis)
                    val photo = r.imageFile?.takeIf { images.exists(it) }?.let { name ->
                        val entry = "photos/${DateTimeFormatter.ofPattern("yyyy-MM-dd").format(dt)}_${e.expense.id}.jpg"
                        zip.putNextEntry(ZipEntry(entry))
                        images.file(name).inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        entry
                    }.orEmpty()
                    sb.appendLine(
                        row(
                            dateFmt.format(dt), e.expense.storeName.orEmpty(), r.storeAddress.orEmpty(),
                            r.totalTtcCents?.let { Money.toInput(it) }.orEmpty(), Money.toInput(e.expense.amountCents), photo,
                            e.items.joinToString(" | ") { "${it.name} (${Money.toInput(it.totalCents)})" },
                        )
                    )
                }
                zip.putNextEntry(ZipEntry("tickets.csv"))
                zip.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                zip.write(sb.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        receipts.size
    }

    /** Rapport PDF A4 : synthèse, budget, catégories, magasins et détail des dépenses. */
    suspend fun exportPdf(uri: Uri, range: TimeRange, title: String): Int = withContext(Dispatchers.IO) {
        val (list, cats) = load(range)
        val s = settings.current()
        val stats = StatsCalculator.compute(list.map { it.toSpendEntry() }, range)
        val doc = PdfDocument()
        val pageW = 595
        val pageH = 842
        val margin = 40f
        var pageNo = 0
        lateinit var page: PdfDocument.Page
        var y = 0f

        val green = 0xFF14532D.toInt()
        val grey = 0xFF5F6B63.toInt()
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; color = green }
        val h2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; typeface = Typeface.DEFAULT_BOLD; color = green }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = 0xFF1B231E.toInt() }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; color = grey }
        val bold = Paint(body).apply { typeface = Typeface.DEFAULT_BOLD }
        val line = Paint().apply { color = 0xFFD5DED8.toInt(); strokeWidth = 0.7f }
        val bar = Paint().apply { color = 0xFF22C55E.toInt() }
        val barBg = Paint().apply { color = 0xFFE6F2EA.toInt() }

        fun newPage() {
            if (pageNo > 0) doc.finishPage(page)
            pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create())
            y = margin
            page.canvas.drawText("Mon Budget Courses", margin, pageH - 20f, small)
            page.canvas.drawText("Page $pageNo", pageW - margin - small.measureText("Page $pageNo"), pageH - 20f, small)
        }
        fun ensure(space: Float) { if (y + space > pageH - 50) newPage() }
        fun right(text: String, x: Float, p: Paint) = page.canvas.drawText(text, x - p.measureText(text), y, p)
        fun clip(text: String, max: Float, p: Paint): String {
            if (p.measureText(text) <= max) return text
            var t = text
            while (t.isNotEmpty() && p.measureText("$t…") > max) t = t.dropLast(1)
            return "$t…"
        }

        newPage()
        page.canvas.drawText(title, margin, y + 14, titlePaint); y += 34
        val from = Periods.toLocalDate(range.start)
        val to = Periods.toLocalDate(range.endExclusive - 1)
        page.canvas.drawText("Période du ${DateFormats.long(from)} au ${DateFormats.long(to)}", margin, y, small); y += 24

        // Synthèse
        page.canvas.drawText("Synthèse", margin, y, h2); y += 18
        listOf(
            "Total des dépenses" to Money.format(stats.totalCents),
            "Passages en magasin" to stats.visits.toString(),
            "Montant moyen par achat" to Money.format(stats.averageCents),
            "Réductions obtenues" to Money.format(stats.discountCents),
        ).forEach { (k, v) -> page.canvas.drawText(k, margin, y, body); right(v, pageW - margin, bold); y += 15 }
        s.monthlyBudgetCents?.let { b ->
            val months = stats.byMonth.size.coerceAtLeast(1)
            val budget = b * months
            val st = BudgetCalculator.status(budget, stats.totalCents)
            page.canvas.drawText("Budget de la période ($months mois)", margin, y, body); right(Money.format(budget), pageW - margin, bold); y += 15
            page.canvas.drawText("Reste / dépassement", margin, y, body); right(Money.format(st.remainingCents ?: 0), pageW - margin, bold); y += 15
        }
        y += 10

        // Catégories
        ensure(60f)
        page.canvas.drawText("Dépenses par catégorie", margin, y, h2); y += 16
        stats.byCategory.forEach { c ->
            ensure(18f)
            val name = c.categoryId?.let { cats[it]?.name } ?: "Non classé"
            page.canvas.drawText(name, margin, y, body)
            val bx = margin + 170
            val bw = 220f
            page.canvas.drawRect(bx, y - 8, bx + bw, y, barBg)
            page.canvas.drawRect(bx, y - 8, bx + bw * c.share.coerceIn(0f, 1f), y, bar)
            right("${(c.share * 100).toInt()} %", bx + bw + 40, small)
            right(Money.format(c.totalCents), pageW - margin, bold)
            y += 16
        }
        y += 10

        // Magasins
        ensure(60f)
        page.canvas.drawText("Dépenses par magasin", margin, y, h2); y += 16
        stats.byStore.take(12).forEach { st ->
            ensure(16f)
            page.canvas.drawText(clip(st.name ?: "Magasin non renseigné", 250f, body), margin, y, body)
            right("${st.visits} passage${if (st.visits > 1) "s" else ""}", margin + 380, small)
            right(Money.format(st.totalCents), pageW - margin, bold)
            y += 15
        }
        y += 12

        // Détail
        ensure(60f)
        page.canvas.drawText("Détail des dépenses", margin, y, h2); y += 16
        list.forEach { e ->
            ensure(16f)
            val d = Periods.toLocalDate(e.expense.dateMillis)
            page.canvas.drawText(DateFormats.short(d), margin, y, body)
            page.canvas.drawText(clip(e.expense.storeName ?: "—", 190f, body), margin + 70, y, body)
            page.canvas.drawText(e.expense.source.label(), margin + 270, y, small)
            right(Money.format(e.expense.amountCents), pageW - margin, bold)
            y += 5
            page.canvas.drawLine(margin, y, pageW - margin, y, line)
            y += 11
        }
        if (list.isEmpty()) { page.canvas.drawText("Aucune dépense sur cette période.", margin, y, small) }
        doc.finishPage(page)
        write(uri) { doc.writeTo(it) }
        doc.close()
        list.size
    }

    private fun write(uri: Uri, block: (OutputStream) -> Unit) {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("Impossible d'écrire le fichier")
        out.use(block)
    }

    private fun row(vararg cells: String): String = cells.joinToString(";") { c ->
        val v = c.replace("\r", " ").replace("\n", " ")
        if (v.contains(';') || v.contains('"')) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }

    @Suppress("unused")
    private fun thumbnail(name: String): Bitmap? = BitmapFactory.decodeFile(images.file(name).path)
}
