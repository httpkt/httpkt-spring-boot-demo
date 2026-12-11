package io.github.httpkt.demo.service

import io.github.httpkt.demo.client.OrderServiceClient
import io.github.httpkt.demo.client.ProductCatalogClient
import io.github.httpkt.demo.domain.CreateOrderRequest
import io.github.httpkt.demo.domain.Order
import io.github.httpkt.demo.domain.OrderSummary
import io.github.httpkt.demo.domain.Product
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.math.BigDecimal

@Service
class ShopService(
    private val products: ProductCatalogClient,
    private val orders: OrderServiceClient,
) {
    fun searchProducts(category: String?, inStockOnly: Boolean?): List<Product> =
        products.search(category, inStockOnly)

    fun getOrderSummary(orderId: String): OrderSummary {
        val order = orders.findById(orderId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Order $orderId not found")
        val product = products.findById(order.productId)
        val total = product?.priceNok?.multiply(BigDecimal.valueOf(order.quantity.toLong()))
        return OrderSummary(
            orderId = order.id,
            customerId = order.customerId,
            status = order.status,
            quantity = order.quantity,
            createdAt = order.createdAt,
            product = product,
            totalNok = total,
        )
    }

    fun placeOrder(request: CreateOrderRequest, idempotencyKey: String): Order {
        val product = products.findById(request.productId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Product ${request.productId} not found")
        if (!product.inStock) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Product ${request.productId} is out of stock")
        }
        return orders.create(request, idempotencyKey)
    }

    fun cancelOrder(orderId: String) {
        orders.cancel(orderId)
    }
}
