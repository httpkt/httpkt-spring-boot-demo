package io.github.httpkt.demo.api

import io.github.httpkt.demo.domain.CreateOrderRequest
import io.github.httpkt.demo.domain.Order
import io.github.httpkt.demo.domain.OrderSummary
import io.github.httpkt.demo.domain.Product
import io.github.httpkt.demo.service.ShopService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api")
class ShopController(
    private val shopService: ShopService,
) {
    @GetMapping("/products")
    fun searchProducts(
        @RequestParam(required = false) category: String?,
        @RequestParam(required = false) inStock: Boolean?,
    ): List<Product> = shopService.searchProducts(category, inStock)

    @GetMapping("/orders/{id}")
    fun getOrder(@PathVariable id: String): OrderSummary =
        shopService.getOrderSummary(id)

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    fun placeOrder(
        @RequestBody request: CreateOrderRequest,
        @RequestHeader("Idempotency-Key") idempotencyKey: String,
    ): Order = shopService.placeOrder(request, idempotencyKey)

    @DeleteMapping("/orders/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun cancelOrder(@PathVariable id: String) {
        shopService.cancelOrder(id)
    }
}
