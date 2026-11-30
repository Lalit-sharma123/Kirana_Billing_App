package com.example

import com.example.domain.Permission
import com.example.domain.PricingCalculator
import com.example.domain.RbacPolicy
import com.example.domain.UnitType
import com.example.domain.UserRole
import com.example.util.QrCodeMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class RbacAndQrUnitTest {

    @Test
    fun `rbac enforces strict role boundaries`() {
        assertTrue(RbacPolicy.hasPermission(UserRole.OWNER, Permission.MANAGE_SUBSCRIPTION))
        assertTrue(RbacPolicy.hasPermission(UserRole.OWNER, Permission.VOID_OR_REFUND_BILL))

        assertTrue(RbacPolicy.hasPermission(UserRole.MANAGER, Permission.VOID_OR_REFUND_BILL))
        assertFalse(RbacPolicy.hasPermission(UserRole.MANAGER, Permission.MANAGE_SUBSCRIPTION))

        assertTrue(RbacPolicy.hasPermission(UserRole.CASHIER, Permission.CREATE_BILL))
        assertFalse(RbacPolicy.hasPermission(UserRole.CASHIER, Permission.VOID_OR_REFUND_BILL))
        assertFalse(RbacPolicy.hasPermission(UserRole.CASHIER, Permission.VIEW_PURCHASE_COSTS))

        assertTrue(RbacPolicy.hasPermission(UserRole.INVENTORY_MANAGER, Permission.ADJUST_INVENTORY))
        assertFalse(RbacPolicy.hasPermission(UserRole.INVENTORY_MANAGER, Permission.CREATE_BILL))
    }

    @Test
    fun `qr matrix is deterministic and finder-patterned`() {
        val m1 = QrCodeMatrix.generateMatrix("KH-TOKEN-12345")
        val m2 = QrCodeMatrix.generateMatrix("KH-TOKEN-12345")
        val m3 = QrCodeMatrix.generateMatrix("KH-TOKEN-99999")

        assertEquals(21, m1.size)
        assertTrue(m1.contentDeepEquals(m2))
        assertFalse(m1.contentDeepEquals(m3))
        // Top-left finder corner must be dark
        assertTrue(m1[0][0])
        assertTrue(m1[6][6])
    }

    @Test
    fun `currency and quantity formatting produce expected labels`() {
        assertEquals("500 g", PricingCalculator.formatQuantity(BigDecimal("500.00"), UnitType.GRAM))
        assertEquals("2.5 kg", PricingCalculator.formatQuantity(BigDecimal("2.50"), UnitType.KILOGRAM))
        assertEquals(14000L, PricingCalculator.rupeesStringToPaise("140.00"))
        assertEquals("140.00", PricingCalculator.paiseToRupeesString(14000L))
    }
}
