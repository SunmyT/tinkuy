package com.proyecto.myapplicationtinkuy.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.BuyerDao
import com.proyecto.myapplicationtinkuy.data.local.dao.CartDao
import com.proyecto.myapplicationtinkuy.data.local.dao.CategoryDao
import com.proyecto.myapplicationtinkuy.data.local.dao.OrderDao
import com.proyecto.myapplicationtinkuy.data.local.dao.ProductDao
import com.proyecto.myapplicationtinkuy.data.local.dao.QuoteDao
import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CartEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CartItemEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.DismissedProposalEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.FavoriteEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CategoryEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEventEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderItemEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.createQuotesTable
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateCartToV3
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateBuyerProfiles
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateCatalogToV9
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderEventsToV8
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateProductContractToV10
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderMoneyToV6
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderOriginToV7
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderStatusesToV5
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrdersToV4

@Database(
    entities = [
        ProductEntity::class, OrderEntity::class, OrderItemEntity::class, OrderEventEntity::class, CategoryEntity::class,
        CartEntity::class, CartItemEntity::class, QuoteEntity::class,
        BuyerProfileEntity::class, FavoriteEntity::class, DismissedProposalEntity::class
    ],
    version = 11,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun categoryDao(): CategoryDao
    abstract fun orderDao(): OrderDao
    abstract fun cartDao(): CartDao
    abstract fun quoteDao(): QuoteDao
    abstract fun buyerDao(): BuyerDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS orders (
                        id INTEGER NOT NULL PRIMARY KEY,
                        owner_id TEXT NOT NULL,
                        request_id TEXT NOT NULL,
                        created_epoch_day INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        shipping INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_orders_owner_id_request_id ON orders (owner_id, request_id)")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS order_items (
                        order_id INTEGER NOT NULL,
                        position INTEGER NOT NULL,
                        product_id TEXT NOT NULL,
                        quantity INTEGER NOT NULL,
                        unit_price INTEGER NOT NULL,
                        PRIMARY KEY(order_id, position),
                        FOREIGN KEY(order_id) REFERENCES orders(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateCartToV3(db)
                createQuotesTable(db)
                createBuyerTables(db)
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrdersToV4(db)
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrderStatusesToV5(db)
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrderMoneyToV6(db)
            }
        }

        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrderOriginToV7(db)
            }
        }

        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrderEventsToV8(db)
            }
        }

        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateCatalogToV9(db)
            }
        }

        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateProductContractToV10(db)
            }
        }

        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateBuyerProfiles(db)
            }
        }

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "tinkuy.db"
                ).addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                    MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11
                ).build().also { instance = it }
            }
    }
}
