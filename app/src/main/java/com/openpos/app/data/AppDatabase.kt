package com.openpos.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.openpos.app.data.dao.*
import com.openpos.app.data.entity.*

@Database(
    entities = [
        Category::class,
        Product::class,
        Sale::class,
        SaleItem::class,
        Expense::class,
        ExpenseCategory::class,
        StockMovement::class,
        Customer::class,
        HeldOrder::class,
        Refund::class,
        RefundItem::class,
        StaffUser::class,
        Quotation::class,
        Payable::class,
        AdvanceOrder::class
    ],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun productDao(): ProductDao
    abstract fun saleDao(): SaleDao
    abstract fun saleItemDao(): SaleItemDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun expenseCategoryDao(): ExpenseCategoryDao
    abstract fun stockMovementDao(): StockMovementDao
    abstract fun customerDao(): CustomerDao
    abstract fun heldOrderDao(): HeldOrderDao
    abstract fun refundDao(): RefundDao
    abstract fun refundItemDao(): RefundItemDao
    abstract fun staffUserDao(): StaffUserDao
    abstract fun quotationDao(): QuotationDao
    abstract fun payableDao(): PayableDao
    abstract fun advanceOrderDao(): AdvanceOrderDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        /**
         * v5 -> v6: quotations remember which saved customer they were made
         * for. A plain nullable column, so every existing quotation (and
         * all other data) is kept as-is instead of being wiped.
         */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE quotations ADD COLUMN customerId INTEGER")
            }
        }

        /**
         * v6 -> v7: a voided sale records when, why and by whom. Three
         * nullable columns, so every existing sale is kept as-is (none of
         * them was ever voided — nothing could set isVoided before v7).
         */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sales ADD COLUMN voidedAt INTEGER")
                db.execSQL("ALTER TABLE sales ADD COLUMN voidReason TEXT")
                db.execSQL("ALTER TABLE sales ADD COLUMN voidedBy TEXT")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "openpos.db"
                )
                    // Real migrations first, so a normal update keeps the
                    // shop's data. Only a database older than any migration
                    // listed here falls back to being recreated.
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigration()
                    .build().also { INSTANCE = it }
            }
        }
    }
}
