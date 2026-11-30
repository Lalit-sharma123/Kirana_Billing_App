package com.example.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.local.BillWithDetails
import com.example.data.local.TenantEntity
import com.example.domain.PricingCalculator
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfReceiptGenerator {

    fun generateReceiptPdf(
        context: Context,
        tenant: TenantEntity,
        details: BillWithDetails
    ): Uri {
        val pageWidth = 420
        val estimatedHeight = 460 + (details.items.size * 34) + (details.payments.size * 22)
        val pageHeight = maxOf(620, estimatedHeight)

        val document = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = document.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        val titlePaint = Paint().apply {
            color = Color.parseColor("#0B7A4B")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val boldPaint = Paint().apply {
            color = Color.parseColor("#111C16")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val regularPaint = Paint().apply {
            color = Color.parseColor("#334139")
            textSize = 10.5f
            typeface = Typeface.DEFAULT
        }
        val centerPaint = Paint(regularPaint).apply { textAlign = Paint.Align.CENTER }
        val rightPaint = Paint(regularPaint).apply { textAlign = Paint.Align.RIGHT }
        val rightBoldPaint = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val linePaint = Paint().apply {
            color = Color.parseColor("#CAD4CE")
            strokeWidth = 1f
        }

        var y = 32f
        val left = 24f
        val right = pageWidth - 24f
        val center = pageWidth / 2f

        canvas.drawText(tenant.name.uppercase(), center, y, titlePaint)
        y += 16f
        canvas.drawText("${tenant.address}, ${tenant.city} - ${tenant.pinCode}", center, y, centerPaint)
        y += 14f
        canvas.drawText("Ph: ${tenant.phone}" + if (tenant.gstin.isNotBlank()) "  |  GSTIN: ${tenant.gstin}" else "", center, y, centerPaint)
        y += 14f
        canvas.drawLine(left, y, right, y, linePaint)
        y += 18f

        val dateFmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        canvas.drawText("Bill No: ${details.bill.billNumber}", left, y, boldPaint)
        canvas.drawText(dateFmt.format(Date(details.bill.createdAt)), right, y, rightPaint)
        y += 15f
        canvas.drawText("Customer: ${details.bill.customerNameSnapshot}", left, y, regularPaint)
        canvas.drawText("Status: ${details.bill.status.label}", right, y, rightPaint)
        y += 12f
        canvas.drawLine(left, y, right, y, linePaint)
        y += 16f

        canvas.drawText("ITEM", left, y, boldPaint)
        canvas.drawText("QTY", left + 195f, y, boldPaint)
        canvas.drawText("RATE", left + 265f, y, boldPaint)
        canvas.drawText("TOTAL", right, y, rightBoldPaint)
        y += 8f
        canvas.drawLine(left, y, right, y, linePaint)
        y += 16f

        for (item in details.items) {
            val nameText = if (item.productNameSnapshot.length > 26) {
                item.productNameSnapshot.take(25) + "…"
            } else {
                item.productNameSnapshot
            }
            val qtyText = PricingCalculator.formatQuantity(item.quantity, item.quantityUnit)
            val rateText = PricingCalculator.formatInr(item.ratePricePaise)
            val totalText = PricingCalculator.formatInr(item.lineTotalPaise)

            canvas.drawText(nameText, left, y, regularPaint)
            canvas.drawText(qtyText, left + 195f, y, regularPaint)
            canvas.drawText(rateText, left + 265f, y, regularPaint)
            canvas.drawText(totalText, right, y, rightPaint)
            y += 18f
        }

        y += 4f
        canvas.drawLine(left, y, right, y, linePaint)
        y += 16f

        canvas.drawText("Subtotal", left, y, regularPaint)
        canvas.drawText(PricingCalculator.formatInr(details.bill.subtotalPaise), right, y, rightPaint)
        y += 15f

        val totalDisc = details.bill.itemDiscountPaise + details.bill.billDiscountPaise
        if (totalDisc > 0L) {
            canvas.drawText("Discount", left, y, regularPaint)
            canvas.drawText("-${PricingCalculator.formatInr(totalDisc)}", right, y, rightPaint)
            y += 15f
        }

        if (details.bill.taxPaise > 0L) {
            canvas.drawText("GST / Tax", left, y, regularPaint)
            canvas.drawText(PricingCalculator.formatInr(details.bill.taxPaise), right, y, rightPaint)
            y += 15f
        }

        canvas.drawText("GRAND TOTAL", left, y, boldPaint.apply { textSize = 13f })
        canvas.drawText(PricingCalculator.formatInr(details.bill.grandTotalPaise), right, y, rightBoldPaint.apply { textSize = 13f })
        boldPaint.textSize = 11f
        rightBoldPaint.textSize = 11f
        y += 16f
        canvas.drawLine(left, y, right, y, linePaint)
        y += 16f

        canvas.drawText("Payments:", left, y, boldPaint)
        y += 14f
        for (p in details.payments) {
            canvas.drawText("• ${p.method.label}", left + 8f, y, regularPaint)
            canvas.drawText(PricingCalculator.formatInr(p.amountPaise), right, y, rightPaint)
            y += 14f
        }
        if (details.bill.changeDuePaise > 0L) {
            canvas.drawText("Change Returned", left + 8f, y, regularPaint)
            canvas.drawText(PricingCalculator.formatInr(details.bill.changeDuePaise), right, y, rightPaint)
            y += 16f
        }

        // Draw deterministic QR verification code
        val qrSize = 84f
        val matrix = QrCodeMatrix.generateMatrix(details.bill.receiptToken)
        val cell = qrSize / matrix.size
        val qrLeft = center - (qrSize / 2f)
        val qrTop = y + 8f
        val qrPaint = Paint().apply { color = Color.BLACK }
        for (r in matrix.indices) {
            for (c in matrix[r].indices) {
                if (matrix[r][c]) {
                    canvas.drawRect(
                        qrLeft + c * cell,
                        qrTop + r * cell,
                        qrLeft + (c + 1) * cell,
                        qrTop + (r + 1) * cell,
                        qrPaint
                    )
                }
            }
        }
        y = qrTop + qrSize + 16f
        canvas.drawText("Token: ${details.bill.receiptToken.take(12)}...", center, y, centerPaint)
        y += 16f
        canvas.drawText(tenant.receiptFooter, center, y, centerPaint)

        document.finishPage(page)

        val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val file = File(dir, "Receipt_${details.bill.billNumber}.pdf")
        FileOutputStream(file).use { out ->
            document.writeTo(out)
        }
        document.close()

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun buildPlainTextReceipt(tenant: TenantEntity, details: BillWithDetails): String {
        val sb = StringBuilder()
        sb.appendLine("*${tenant.name}*")
        sb.appendLine("${tenant.address}, ${tenant.city}")
        sb.appendLine("Bill: ${details.bill.billNumber} | Status: ${details.bill.status.label}")
        sb.appendLine("Customer: ${details.bill.customerNameSnapshot}")
        sb.appendLine("------------------------")
        for (item in details.items) {
            val qty = PricingCalculator.formatQuantity(item.quantity, item.quantityUnit)
            sb.appendLine("${item.productNameSnapshot} ($qty) — ${PricingCalculator.formatInr(item.lineTotalPaise)}")
        }
        sb.appendLine("------------------------")
        sb.appendLine("*Grand Total: ${PricingCalculator.formatInr(details.bill.grandTotalPaise)}*")
        sb.appendLine("Payment: ${details.payments.joinToString { "${it.method.label} ${PricingCalculator.formatInr(it.amountPaise)}" }}")
        sb.appendLine("Verify Token: ${details.bill.receiptToken}")
        sb.appendLine(tenant.receiptFooter)
        return sb.toString()
    }
}
