package com.example.util

import java.security.MessageDigest

object QrCodeMatrix {
    /**
     * Generates a deterministic 21x21 QR-style verification matrix with finder patterns
     * derived from the non-guessable receiptToken.
     */
    fun generateMatrix(token: String, size: Int = 21): Array<BooleanArray> {
        val matrix = Array(size) { BooleanArray(size) }

        fun drawFinder(rowOffset: Int, colOffset: Int) {
            for (r in 0..6) {
                for (c in 0..6) {
                    val isBorder = r == 0 || r == 6 || c == 0 || c == 6
                    val isCore = r in 2..4 && c in 2..4
                    matrix[rowOffset + r][colOffset + c] = isBorder || isCore
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        val hashBytes = MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.UTF_8))

        var bitIdx = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                val inTopLeft = r < 8 && c < 8
                val inTopRight = r < 8 && c >= size - 8
                val inBottomLeft = r >= size - 8 && c < 8
                if (!inTopLeft && !inTopRight && !inBottomLeft) {
                    val byteVal = hashBytes[(bitIdx / 8) % hashBytes.size].toInt()
                    val bit = (byteVal shr (bitIdx % 8)) and 1
                    matrix[r][c] = bit == 1
                    bitIdx++
                }
            }
        }
        return matrix
    }
}
