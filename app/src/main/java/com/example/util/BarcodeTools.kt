package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.local.ProductEntity
import com.example.domain.PricingCalculator
import com.google.zxing.BarcodeFormat
import com.google.zxing.common.BitMatrix
import com.google.zxing.oned.Code128Writer
import com.google.zxing.oned.EAN13Writer
import java.io.File
import java.security.SecureRandom

/**
 * In-store barcodes for products that don't come with one (loose dal, home-made snacks, repacked items).
 * Uses EAN-13 with the GS1 "20" prefix, which is reserved for restricted in-store use,
 * so a generated code never clashes with a manufacturer barcode.
 */
object BarcodeTools {
    private val random = SecureRandom()

    /** Standard EAN-13 check digit for the first 12 digits. */
    fun ean13CheckDigit(first12: String): Int {
        require(first12.length == 12 && first12.all { it.isDigit() }) { "Need 12 digits" }
        val sum = first12.mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum()
        return (10 - sum % 10) % 10
    }

    fun isValidEan13(code: String): Boolean =
        code.length == 13 && code.all { it.isDigit() } && ean13CheckDigit(code.take(12)) == code.last() - '0'

    /** A new random in-store EAN-13 ("20" + 10 random digits + check digit). */
    fun newInStoreEan13(): String {
        val body = "20" + (1..10).joinToString("") { random.nextInt(10).toString() }
        return body + ean13CheckDigit(body)
    }

    /**
     * Bar pattern for drawing. EAN-13 for valid 13-digit codes, Code 128 for anything else
     * (so existing alphanumeric codes can still be printed).
     */
    fun encode(code: String, width: Int = 0): BitMatrix =
        if (isValidEan13(code)) EAN13Writer().encode(code, BarcodeFormat.EAN_13, width, 1)
        else Code128Writer().encode(code, BarcodeFormat.CODE_128, width, 1)

    /** Dark/light flags for each bar module in a single row. */
    fun modules(code: String): BooleanArray {
        val m = encode(code)
        return BooleanArray(m.width) { x -> m.get(x, 0) }
    }

    /**
     * Writes an A4 PDF of labels (3 x 8 per page) and opens the share/print sheet.
     * Each label: store name, product name, price per unit, barcode and digits.
     */
    fun shareLabelSheet(context: Context, storeName: String, labels: List<Pair<ProductEntity, Int>>) {
        val items = labels.flatMap { (p, copies) -> List(copies.coerceIn(1, 240)) { p } }
            .filter { !it.barcode.isNullOrBlank() }
        require(items.isNotEmpty()) { "No products with a barcode to print" }

        val pageW = 595
        val pageH = 842
        val cols = 3
        val rows = 8
        val margin = 18f
        val cellW = (pageW - margin * 2) / cols
        val cellH = (pageH - margin * 2) / rows

        val small = Paint().apply { textSize = 7f; color = Color.DKGRAY; isAntiAlias = true }
        val name = Paint().apply { textSize = 9f; color = Color.BLACK; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
        val price = Paint().apply { textSize = 10f; color = Color.BLACK; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true; textAlign = Paint.Align.RIGHT }
        val digits = Paint().apply { textSize = 8f; color = Color.BLACK; typeface = Typeface.MONOSPACE; isAntiAlias = true; textAlign = Paint.Align.CENTER }
        val bar = Paint().apply { color = Color.BLACK }
        val border = Paint().apply { color = Color.LTGRAY; style = Paint.Style.STROKE; strokeWidth = 0.5f }

        val doc = PdfDocument()
        items.chunked(cols * rows).forEachIndexed { pageIndex, pageItems ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageIndex + 1).create())
            val c = page.canvas
            pageItems.forEachIndexed { i, p ->
                val left = margin + (i % cols) * cellW
                val top = margin + (i / cols) * cellH
                c.drawRect(left + 2, top + 2, left + cellW - 2, top + cellH - 2, border)
                val pad = 8f
                c.drawText(storeName.take(30), left + pad, top + 12f, small)
                c.drawText(p.name.take(26), left + pad, top + 24f, name)
                c.drawText(
                    "${PricingCalculator.formatInr(p.sellingPricePaise)}/${PricingCalculator.formatQuantity(p.rateQuantity, p.rateUnit)}",
                    left + cellW - pad, top + 12f, price
                )
                val code = p.barcode!!
                val mods = modules(code)
                val barAreaW = cellW - pad * 2
                val moduleW = barAreaW / mods.size
                val barTop = top + 30f
                val barBottom = top + cellH - 18f
                mods.forEachIndexed { x, dark ->
                    if (dark) c.drawRect(left + pad + x * moduleW, barTop, left + pad + (x + 1) * moduleW, barBottom, bar)
                }
                c.drawText(code, left + cellW / 2, top + cellH - 8f, digits)
            }
            doc.finishPage(page)
        }

        val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val file = File(dir, "barcode_labels_${System.currentTimeMillis()}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Print or share barcode labels"))
    }
}
