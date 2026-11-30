package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** v3: per-store cloud sync flag. Existing stores stay local until the owner moves them to the cloud. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tenants ADD COLUMN cloudEnabled INTEGER NOT NULL DEFAULT 0")
    }
}

/** v2: store UPI ID for checkout payment QR. Keeps all existing data. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tenants ADD COLUMN upiId TEXT NOT NULL DEFAULT ''")
    }
}

@Database(
    entities = [
        SubscriptionPlanEntity::class,
        TenantEntity::class,
        UserEntity::class,
        TenantMembershipEntity::class,
        CategoryEntity::class,
        ProductEntity::class,
        CustomerEntity::class,
        CustomerCreditTransactionEntity::class,
        BillEntity::class,
        BillItemEntity::class,
        BillPaymentEntity::class,
        StockMovementEntity::class,
        AuditLogEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class KiranaDatabase : RoomDatabase() {
    abstract fun kiranaDao(): KiranaDao

    companion object {
        @Volatile
        private var INSTANCE: KiranaDatabase? = null

        fun getInstance(context: Context): KiranaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KiranaDatabase::class.java,
                    "kiranahub_pos.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
