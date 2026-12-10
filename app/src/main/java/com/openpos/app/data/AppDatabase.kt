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
    version = 6,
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
                    .addMigrations(MIGRATION_5_6)
                    .fallbackToDestructiveMigration()
                    .build().also { INSTANCE = it }
            }
        }
    }
}
