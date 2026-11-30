package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.local.BillWithDetails
import com.example.domain.PricingCalculator
import java.io.File

/** Writes bill data as CSV into the FileProvider cache folder and opens the share sheet. */
object CsvExporter {

    fun billsToCsv(bills: List<BillWithDetails>): String = buildString {
        appendLine("Bill No,Date,Customer,Phone,Cashier,Items,Subtotal,Discount,Tax,Total,Paid,Payment Status,Bill Status,Payment Methods")
        bills.forEach { d ->
            val b = d.bill
            val methods = d.payments.joinToString(" + ") { "${it.method.label} ${PricingCalculator.paiseToRupeesString(it.amountPaise)}" }
            appendLine(
                listOf(
                    b.billNumber,
                    Formatters.dateTime(b.createdAt),
                    b.customerNameSnapshot,
                    b.customerPhoneSnapshot,
                    b.cashierNameSnapshot,
                    d.items.size.toString(),
                    PricingCalculator.paiseToRupeesString(b.subtotalPaise),
                    PricingCalculator.paiseToRupeesString(b.itemDiscountPaise + b.billDiscountPaise),
                    PricingCalculator.paiseToRupeesString(b.taxPaise),
                    PricingCalculator.paiseToRupeesString(b.grandTotalPaise),
                    PricingCalculator.paiseToRupeesString(b.paidPaise),
                    b.paymentStatus.label,
                    b.status.label,
                    methods
                ).joinToString(",") { escape(it) }
            )
        }
    }

    /** RFC 4180 quoting, plus a leading apostrophe on values Excel would run as formulas. */
    private fun escape(raw: String): String {
        val safe = if (raw.isNotEmpty() && raw[0] in "=+-@" && raw.toBigDecimalOrNull() == null) "'$raw" else raw
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }

    fun share(context: Context, fileName: String, csv: String) {
        val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val file = File(dir, fileName)
        // BOM so Excel opens the ₹ symbol and Hindi names correctly
        file.writeText("﻿" + csv, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Export sales report"))
    }
}
