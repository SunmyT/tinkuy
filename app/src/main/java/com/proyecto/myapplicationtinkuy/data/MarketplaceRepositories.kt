package com.proyecto.myapplicationtinkuy.data

import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.BuyerRepository
import com.proyecto.myapplicationtinkuy.data.repository.CartRepository
import com.proyecto.myapplicationtinkuy.data.repository.OrderCreator
import com.proyecto.myapplicationtinkuy.data.repository.OrderRepository
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepository
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepositoryImpl
import com.proyecto.myapplicationtinkuy.data.repository.ProposalRepository
import com.proyecto.myapplicationtinkuy.data.repository.QuoteRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomBuyerRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomCartRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomOrderCreator
import com.proyecto.myapplicationtinkuy.data.repository.RoomOrderRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomProposalRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomQuoteRepository
import com.proyecto.myapplicationtinkuy.data.repository.SampleProposalSeeder
internal class MarketplaceRepositories(database: AppDatabase) {
    val products: ProductRepository = ProductRepositoryImpl(database.productDao())
    val orders: OrderRepository = RoomOrderRepository(database)
    val cart: CartRepository = RoomCartRepository(database)
    val quotes: QuoteRepository = RoomQuoteRepository(database.quoteDao())
    val buyer: BuyerRepository = RoomBuyerRepository(database.buyerDao())
    val proposals: ProposalRepository = RoomProposalRepository(database.proposalDao())
    val orderCreator: OrderCreator = RoomOrderCreator(orders, database.quoteDao())
    val sampleProposals = SampleProposalSeeder(database.quoteDao(), database.proposalDao())
}