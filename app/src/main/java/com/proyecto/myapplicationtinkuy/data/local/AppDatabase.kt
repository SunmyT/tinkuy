package com.proyecto.myapplicationtinkuy.data.local

import android.content.Context
import com.proyecto.myapplicationtinkuy.data.local.dao.ProposalDao
import com.proyecto.myapplicationtinkuy.data.local.entity.ProposalEntity
import com.proyecto.myapplicationtinkuy.data.local.migration.createProposalsTable
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateCartAndQuotesToV12
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateProductSyncToV13
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderSyncToV13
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
        BuyerProfileEntity::class, FavoriteEntity::class, DismissedProposalEntity::class, ProposalEntity::class
    ],
    version = 16,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    // Entrega las operaciones de Room que leen y guardan productos.
    abstract fun productDao(): ProductDao
    // Entrega las operaciones de Room para las categorías del catálogo.
    abstract fun categoryDao(): CategoryDao
    // Entrega las operaciones de Room que guardan pedidos y sus eventos.
    abstract fun orderDao(): OrderDao
    // Entrega las operaciones de Room que guardan el carrito y sus líneas.
    abstract fun cartDao(): CartDao
    // Entrega las consultas y escrituras de las solicitudes de cotización en Room.
    abstract fun quoteDao(): QuoteDao
    // Entrega las consultas y escrituras de propuestas en Room.
    abstract fun proposalDao(): ProposalDao
    // Entrega las consultas y escrituras de perfiles y favoritos.
    abstract fun buyerDao(): BuyerDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            // Crea las tablas de pedidos y sus líneas con el esquema inicial.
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
            // Incorpora carritos, solicitudes y perfiles del comprador.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateCartToV3(db)
                createQuotesTable(db)
                createBuyerTables(db)
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            // Convierte los identificadores antiguos de pedidos a UUID.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrdersToV4(db)
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            // Actualiza los nombres de los estados de pedidos existentes.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrderStatusesToV5(db)
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            // Convierte los importes de los pedidos a céntimos y guarda el nombre del producto.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrderMoneyToV6(db)
            }
        }

        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            // Separa el origen del pedido de sus datos de comprador y productor.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrderOriginToV7(db)
            }
        }

        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            // Agrega eventos y estado de sincronización a los pedidos existentes.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateOrderEventsToV8(db)
            }
        }

        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            // Agrega las categorías y adapta la tabla de productos al nuevo catálogo.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateCatalogToV9(db)
            }
        }

        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            // Actualiza el esquema de productos para conservar los precios en céntimos.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateProductContractToV10(db)
            }
        }

        internal val MIGRATION_10_11 = object : Migration(10, 11) {
            // Migra los datos locales de perfiles del comprador.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateBuyerProfiles(db)
            }
        }

        internal val MIGRATION_11_12 = object : Migration(11, 12) {
            // Integra el esquema de propuestas, cotizaciones y carritos.
            override fun migrate(db: SupportSQLiteDatabase) {
                createProposalsTable(db)
                migrateCartAndQuotesToV12(db)
            }
        }

        internal val MIGRATION_4_12 = object : Migration(4, 12) {
            // Reconoce los dos esquemas antiguos de la versión 4 y los adapta sin perder sus pedidos.
            override fun migrate(db: SupportSQLiteDatabase) {
                val orders = columnTypes(db, "orders")
                val lines = columnTypes(db, "order_items")
                val proposals = columnTypes(db, "proposals")
                val orderId = orders["id"]
                val itemOrderId = lines["order_id"]
                check(orders.keys == setOf("id", "owner_id", "request_id", "created_epoch_day", "status", "shipping") &&
                    lines.keys == setOf("order_id", "position", "product_id", "quantity", "unit_price")) {
                    "Esquema de pedidos v4 desconocido"
                }
                val hasProposals = proposals["id"] == "TEXT" && proposals.keys == setOf(
                    "id", "request_id", "buyer_id", "producer_id", "unit_price_cents", "total_cents",
                    "estimated_days", "valid_until", "status", "created_at", "updated_at", "sync_status", "last_sync_error"
                )
                when {
                    orderId == "INTEGER" && itemOrderId == "INTEGER" && hasProposals ->
                        MIGRATION_3_4.migrate(db)
                    orderId == "TEXT" && itemOrderId == "TEXT" && proposals.isEmpty() -> Unit
                    else -> error("Esquema de Tinkuy v4 desconocido")
                }
                listOf(
                    MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
                    MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12
                ).forEach { it.migrate(db) }
            }
        }

        // Lee los nombres y tipos de las columnas para comprobar la estructura de una tabla.
        private fun columnTypes(db: SupportSQLiteDatabase, table: String): Map<String, String> =
            db.query("PRAGMA table_info($table)").use { rows ->
                buildMap { while (rows.moveToNext()) put(rows.getString(1), rows.getString(2)) }
            }

        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            // Agrega los datos de sincronización de pedidos y productos e inicializa las fechas del carrito.
            override fun migrate(db: SupportSQLiteDatabase) {
                migrateProductSyncToV13(db)
                migrateOrderSyncToV13(db)
                db.execSQL("UPDATE cart_items SET updated_at = CAST(strftime('%s', 'now') AS INTEGER) * 1000 WHERE updated_at = 0")
            }
        }

        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            // Reserva espacio para guardar errores de confirmación del carrito y de sus líneas.
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE carts ADD COLUMN checkout_error TEXT")
                db.execSQL("ALTER TABLE cart_items ADD COLUMN checkout_rejection TEXT")
            }
        }

        internal val MIGRATION_14_15 = object : Migration(14, 15) {
            // Agrega el campo de condiciones y detalles que escribe el productor en la propuesta.
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE proposals ADD COLUMN details TEXT")
            }
        }

        internal val MIGRATION_15_16 = object : Migration(15, 16) {
            // Agrega el precio original a las propuestas y líneas de pedido para conservar el descuento histórico.
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE proposals ADD COLUMN original_unit_price_cents INTEGER")
                db.execSQL("ALTER TABLE order_items ADD COLUMN original_unit_price_cents INTEGER")
            }
        }

        // Abre la única instancia de Room y registra las migraciones hasta la versión 16.
        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    if (com.proyecto.myapplicationtinkuy.BuildConfig.FIREBASE_EMULATORS) "tinkuy-emulator.db" else "tinkuy.db"
                ).addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                    MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                    MIGRATION_11_12, MIGRATION_4_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16
                ).build().also { instance = it }
            }
    }
}
