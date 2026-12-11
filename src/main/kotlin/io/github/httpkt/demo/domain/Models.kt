package io.github.httpkt.demo.domain

import java.math.BigDecimal
import java.time.Instant

data class Product(
    val id: String,
    val name: String,
    val category: String,
    val priceNok: BigDecimal,
    val inStock: Boolean,
)

data class CreateOrderRequest(
    val customerId: String,
    val productId: String,
    val quantity: Int,
)

data class Order(
    val id: String,
    val customerId: String,
    val productId: String,
    val quantity: Int,
    val status: String,
    val createdAt: Instant,
)

data class OrderSummary(
    val orderId: String,
    val customerId: String,
    val status: String,
    val quantity: Int,
    val createdAt: Instant,
    val product: Product?,
    val totalNok: BigDecimal?,
)

data class UpstreamError(
    val code: String,
    val message: String,
)
