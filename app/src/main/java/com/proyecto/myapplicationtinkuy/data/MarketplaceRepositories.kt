package com.proyecto.myapplicationtinkuy.data

import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.BuyerRepository
import com.proyecto.myapplicationtinkuy.data.repository.CartRepository
import com.proyecto.myapplicationtinkuy.data.repository.OrderRepository
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepository
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepositoryImpl
import com.proyecto.myapplicationtinkuy.data.repository.QuoteRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomBuyerRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomCartRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomOrderRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomQuoteRepository

internal class MarketplaceRepositories(database: AppDatabase, buyerRepository: BuyerRepository = RoomBuyerRepository(database.buyerDao())) {
    val products: ProductRepository = ProductRepositoryImpl(database.productDao(), database.categoryDao())
    val orders: OrderRepository = RoomOrderRepository(database)
    val cart: CartRepository = RoomCartRepository(database)
    val quotes: QuoteRepository = RoomQuoteRepository(database.quoteDao())
    val buyer: BuyerRepository = buyerRepository
}
