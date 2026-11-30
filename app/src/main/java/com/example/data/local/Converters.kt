package com.example.data.local

import androidx.room.TypeConverter
import com.example.domain.BillStatus
import com.example.domain.PaymentMethod
import com.example.domain.PaymentStatus
import com.example.domain.StockMovementReason
import com.example.domain.SubscriptionStatus
import com.example.domain.SyncStatus
import com.example.domain.UnitType
import com.example.domain.UserRole
import java.math.BigDecimal

class Converters {
    @TypeConverter
    fun fromBigDecimal(value: BigDecimal?): String? = value?.toPlainString()

    @TypeConverter
    fun toBigDecimal(value: String?): BigDecimal? = value?.let { BigDecimal(it) }

    @TypeConverter
    fun fromUnitType(value: UnitType): String = value.name

    @TypeConverter
    fun toUnitType(value: String): UnitType =
        UnitType.entries.firstOrNull { it.name == value } ?: UnitType.PIECE

    @TypeConverter
    fun fromUserRole(value: UserRole): String = value.name

    @TypeConverter
    fun toUserRole(value: String): UserRole =
        UserRole.entries.firstOrNull { it.name == value } ?: UserRole.CASHIER

    @TypeConverter
    fun fromPaymentMethod(value: PaymentMethod): String = value.name

    @TypeConverter
    fun toPaymentMethod(value: String): PaymentMethod =
        PaymentMethod.entries.firstOrNull { it.name == value } ?: PaymentMethod.CASH

    @TypeConverter
    fun fromPaymentStatus(value: PaymentStatus): String = value.name

    @TypeConverter
    fun toPaymentStatus(value: String): PaymentStatus =
        PaymentStatus.entries.firstOrNull { it.name == value } ?: PaymentStatus.PAID

    @TypeConverter
    fun fromBillStatus(value: BillStatus): String = value.name

    @TypeConverter
    fun toBillStatus(value: String): BillStatus =
        BillStatus.entries.firstOrNull { it.name == value } ?: BillStatus.COMPLETED

    @TypeConverter
    fun fromSyncStatus(value: SyncStatus): String = value.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus =
        SyncStatus.entries.firstOrNull { it.name == value } ?: SyncStatus.OFFLINE

    @TypeConverter
    fun fromStockMovementReason(value: StockMovementReason): String = value.name

    @TypeConverter
    fun toStockMovementReason(value: String): StockMovementReason =
        StockMovementReason.entries.firstOrNull { it.name == value } ?: StockMovementReason.CORRECTION

    @TypeConverter
    fun fromSubscriptionStatus(value: SubscriptionStatus): String = value.name

    @TypeConverter
    fun toSubscriptionStatus(value: String): SubscriptionStatus =
        SubscriptionStatus.entries.firstOrNull { it.name == value } ?: SubscriptionStatus.TRIAL
}
