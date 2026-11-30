package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

enum class UnitDimension {
    COUNT,
    WEIGHT,
    VOLUME,
    LENGTH
}

enum class UnitType(
    val shortLabel: String,
    val displayName: String,
    val dimension: UnitDimension,
    val baseMultiplier: BigDecimal
) {
    PIECE("pc", "Piece", UnitDimension.COUNT, BigDecimal.ONE),
    PACKET("pkt", "Packet", UnitDimension.COUNT, BigDecimal.ONE),
    BOX("box", "Box", UnitDimension.COUNT, BigDecimal.ONE),
    DOZEN("doz", "Dozen", UnitDimension.COUNT, BigDecimal("12")),
    GRAM("g", "Gram", UnitDimension.WEIGHT, BigDecimal.ONE),
    KILOGRAM("kg", "Kilogram", UnitDimension.WEIGHT, BigDecimal("1000")),
    MILLILITER("ml", "Milliliter", UnitDimension.VOLUME, BigDecimal.ONE),
    LITER("L", "Liter", UnitDimension.VOLUME, BigDecimal("1000")),
    METER("m", "Meter", UnitDimension.LENGTH, BigDecimal.ONE);

    fun compatibleUnits(): List<UnitType> = when (dimension) {
        UnitDimension.WEIGHT -> listOf(GRAM, KILOGRAM)
        UnitDimension.VOLUME -> listOf(MILLILITER, LITER)
        UnitDimension.COUNT -> if (this == DOZEN || this == PIECE) listOf(PIECE, DOZEN) else listOf(this)
        UnitDimension.LENGTH -> listOf(METER)
    }
}

data class LineCalculationResult(
    val grossPaise: Long,
    val discountPaise: Long,
    val taxablePaise: Long,
    val taxPaise: Long,
    val netTotalPaise: Long
)

object PricingCalculator {
    private val HUNDRED = BigDecimal("100")

    fun convertQuantity(
        quantity: BigDecimal,
        fromUnit: UnitType,
        toUnit: UnitType
    ): BigDecimal {
        require(quantity >= BigDecimal.ZERO) { "Quantity cannot be negative" }
        if (fromUnit == toUnit) return quantity
        require(fromUnit.dimension == toUnit.dimension) {
            "Incompatible unit conversion: ${fromUnit.name} to ${toUnit.name}"
        }
        if (fromUnit.dimension == UnitDimension.COUNT &&
            fromUnit != UnitType.PIECE && fromUnit != UnitType.DOZEN &&
            toUnit != UnitType.PIECE && toUnit != UnitType.DOZEN
        ) {
            throw IllegalArgumentException("Cannot convert ${fromUnit.name} to ${toUnit.name}")
        }
        val inBase = quantity.multiply(fromUnit.baseMultiplier)
        return inBase.divide(toUnit.baseMultiplier, 6, RoundingMode.HALF_UP)
    }

    /**
     * Computes line pricing with exact BigDecimal arithmetic:
     * Example: Toor Dal at ₹140 (14000 paise) per 1 kg, customer buys 500 g ->
     * convertedQty = 500 g -> 0.5 kg; ratio = 0.5 / 1 = 0.5; gross = 14000 * 0.5 = 7000 paise (₹70.00).
     */
    fun calculateLine(
        quantity: BigDecimal,
        quantityUnit: UnitType,
        ratePricePaise: Long,
        rateQuantity: BigDecimal,
        rateUnit: UnitType,
        discountPaise: Long = 0L,
        taxRatePercent: BigDecimal = BigDecimal.ZERO
    ): LineCalculationResult {
        require(quantity >= BigDecimal.ZERO) { "Quantity cannot be negative" }
        require(ratePricePaise >= 0L) { "Price cannot be negative" }
        require(rateQuantity > BigDecimal.ZERO) { "Rate quantity must be positive" }
        require(discountPaise >= 0L) { "Discount cannot be negative" }

        val qtyInRateUnit = convertQuantity(quantity, quantityUnit, rateUnit)
        val unitRatio = qtyInRateUnit.divide(rateQuantity, 8, RoundingMode.HALF_UP)
        val gross = BigDecimal.valueOf(ratePricePaise)
            .multiply(unitRatio)
            .setScale(0, RoundingMode.HALF_UP)
            .toLong()

        val appliedDiscount = minOf(discountPaise, gross)
        val taxable = (gross - appliedDiscount).coerceAtLeast(0L)
        val tax = if (taxRatePercent > BigDecimal.ZERO) {
            BigDecimal.valueOf(taxable)
                .multiply(taxRatePercent)
                .divide(HUNDRED, 0, RoundingMode.HALF_UP)
                .toLong()
        } else {
            0L
        }
        val net = taxable + tax
        return LineCalculationResult(
            grossPaise = gross,
            discountPaise = appliedDiscount,
            taxablePaise = taxable,
            taxPaise = tax,
            netTotalPaise = net
        )
    }

    fun rupeesStringToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        val bd = cleaned.toBigDecimalOrNull() ?: return null
        if (bd < BigDecimal.ZERO) return null
        return bd.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).toLong()
    }

    fun paiseToRupeesString(paise: Long): String {
        val bd = BigDecimal.valueOf(paise).divide(HUNDRED, 2, RoundingMode.HALF_UP)
        return bd.toPlainString()
    }

    fun formatInr(paise: Long): String {
        val rupees = BigDecimal.valueOf(paise).divide(HUNDRED, 2, RoundingMode.HALF_UP)
        val formatter = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
        return formatter.format(rupees)
    }

    fun formatQuantity(qty: BigDecimal, unit: UnitType): String {
        val stripped = qty.stripTrailingZeros()
        val numText = if (stripped.scale() <= 0) stripped.toBigInteger().toString() else stripped.toPlainString()
        return "$numText ${unit.shortLabel}"
    }
}
