package com.proyecto.myapplicationtinkuy.data

import androidx.room.withTransaction
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.BuyerRepository
import com.proyecto.myapplicationtinkuy.data.repository.CartRepository
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.data.repository.OrderCreator
import com.proyecto.myapplicationtinkuy.data.repository.RoomOrderCreator
import com.proyecto.myapplicationtinkuy.data.repository.ProposalRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomProposalRepository
import com.proyecto.myapplicationtinkuy.data.repository.OrderRepository
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepository
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepositoryImpl
import com.proyecto.myapplicationtinkuy.data.repository.QuoteRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomBuyerRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomCartRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomOrderRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomQuoteRepository

internal class MarketplaceRepositories(
    private val database: AppDatabase,
    buyerRepository: BuyerRepository = RoomBuyerRepository(database.buyerDao()),
    private val schedule: (String) -> Unit = {},
    val replenishStock: (suspend (String, String, String, Int) -> Unit)? = null,
    val publicProducers: com.proyecto.myapplicationtinkuy.data.remote.PublicProducersRemote? = null,
    val reviews: com.proyecto.myapplicationtinkuy.data.remote.OrderReviewsRemote? = null,
    val soldUnits: () -> kotlinx.coroutines.flow.Flow<Map<String, Long>> = { kotlinx.coroutines.flow.flowOf(emptyMap()) }
) {
    val products: ProductRepository = ProductRepositoryImpl(database.productDao(), database.categoryDao(), schedule)
    private val roomOrders = RoomOrderRepository(database, schedule = schedule)
    val orders: OrderRepository = roomOrders
    val cart: CartRepository = RoomCartRepository(database, schedule, roomOrders)
    val quotes: QuoteRepository = RoomQuoteRepository(database.quoteDao(), database.productDao(), schedule)
    val buyer: BuyerRepository = buyerRepository
    val proposals: ProposalRepository = RoomProposalRepository(database.proposalDao(), onChange = schedule, requests = database.quoteDao(), database = database)
    val orderCreator: OrderCreator = RoomOrderCreator(orders, database.quoteDao())
    // Crea o recupera el pedido de la propuesta aceptada dentro de una transacción local.
    suspend fun acceptProposal(uid: String, id: String): String {
        val orderId = database.withTransaction {
            database.orderDao().findBySource(uid, OrderSourceType.PROPOSAL.name, id)?.order?.id
                ?: orderCreator.createFromProposal(uid, proposals.accept(uid, id))
        }
        schedule(uid)
        return orderId
    }

}
