package com.example

import com.example.domain.PricingCalculator
import com.example.domain.UnitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal

class PricingCalculatorTest {

    @Test
    fun `loose weight 500g at 140 per kg equals 70 rupees`() {
        val res = PricingCalculator.calculateLine(
            quantity = BigDecimal("500"),
            quantityUnit = UnitType.GRAM,
            ratePricePaise = 14000L, // ₹140.00
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.KILOGRAM
        )
        assertEquals(7000L, res.grossPaise)
        assertEquals(7000L, res.netTotalPaise)
    }

    @Test
    fun `loose weight 2_5 kg rice at 60 per kg equals 150 rupees`() {
        val res = PricingCalculator.calculateLine(
            quantity = BigDecimal("2.5"),
            quantityUnit = UnitType.KILOGRAM,
            ratePricePaise = 6000L, // ₹60.00
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.KILOGRAM
        )
        assertEquals(15000L, res.grossPaise)
        assertEquals(15000L, res.netTotalPaise)
    }

    @Test
    fun `loose volume 250ml oil at 170 per liter equals 42_50 rupees`() {
        val res = PricingCalculator.calculateLine(
            quantity = BigDecimal("250"),
            quantityUnit = UnitType.MILLILITER,
            ratePricePaise = 17000L, // ₹170.00
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.LITER
        )
        assertEquals(4250L, res.grossPaise)
        assertEquals(4250L, res.netTotalPaise)
    }

    @Test
    fun `line discount and gst tax apply cleanly in paise`() {
        val res = PricingCalculator.calculateLine(
            quantity = BigDecimal("2"),
            quantityUnit = UnitType.PIECE,
            ratePricePaise = 10000L,
            rateQuantity = BigDecimal.ONE,
            rateUnit = UnitType.PIECE,
            discountPaise = 2000L,
            taxRatePercent = BigDecimal("18")
        )
        assertEquals(20000L, res.grossPaise)
        assertEquals(2000L, res.discountPaise)
        assertEquals(18000L, res.taxablePaise)
        assertEquals(3240L, res.taxPaise)
        assertEquals(21240L, res.netTotalPaise)
    }

    @Test
    fun `incompatible unit conversion throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            PricingCalculator.convertQuantity(BigDecimal("100"), UnitType.GRAM, UnitType.LITER)
        }
    }

    @Test
    fun `negative quantity throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            PricingCalculator.calculateLine(
                quantity = BigDecimal("-1"),
                quantityUnit = UnitType.PIECE,
                ratePricePaise = 1000L,
                rateQuantity = BigDecimal.ONE,
                rateUnit = UnitType.PIECE
            )
        }
    }
}
