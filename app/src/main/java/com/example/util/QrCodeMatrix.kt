package com.example.util

import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

object QrCodeMatrix {
    /**
     * Encodes [content] as a real, scannable QR code (ISO 18004) and returns its modules
     * (true = dark), without the quiet zone. Callers draw a white margin around it.
     */
    fun generateMatrix(content: String): Array<BooleanArray> {
        val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
        val qr = Encoder.encode(content, ErrorCorrectionLevel.M, hints)
        val m = qr.matrix
        return Array(m.height) { r -> BooleanArray(m.width) { c -> m.get(c, r).toInt() == 1 } }
    }
}

/**
 * Builds a UPI deep link (NPCI "upi://pay" spec) that any UPI app (GPay, PhonePe, Paytm, BHIM)
 * opens with the payee and the exact amount pre-filled.
 */
object UpiPayment {
    private val VPA_REGEX = Regex("^[A-Za-z0-9.\\-_]{2,256}@[A-Za-z][A-Za-z0-9]{1,64}$")

    fun isValidVpa(vpa: String): Boolean = VPA_REGEX.matches(vpa.trim())

    fun buildUri(
        vpa: String,
        payeeName: String,
        amountPaise: Long,
        note: String,
        transactionRef: String? = null
    ): String {
        val amount = java.math.BigDecimal.valueOf(amountPaise).movePointLeft(2).setScale(2).toPlainString()
        val params = buildList {
            add("pa" to vpa.trim())
            add("pn" to payeeName.trim().take(50))
            add("am" to amount)
            add("cu" to "INR")
            add("tn" to note.take(80))
            if (!transactionRef.isNullOrBlank()) add("tr" to transactionRef.take(35))
        }
        return "upi://pay?" + params.joinToString("&") { (k, v) -> "$k=${encode(v)}" }
    }

    private fun encode(v: String): String =
        java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
}
