package io.github.httpkt.demo.client

import io.github.httpkt.demo.domain.CreateOrderRequest
import io.github.httpkt.demo.domain.Order
import io.github.httpkt.dsl.HttpKt
import io.github.httpkt.dsl.bodyAs
import io.github.httpkt.dsl.bodyAsOrNull
import io.github.httpkt.dsl.requireSuccess
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component
import java.time.Duration

/**
 * Typed client for the external Order API using `httpkt-dsl`.
 */
@Component
class OrderServiceClient(
    @Qualifier("ordersHttp") private val http: HttpKt,
) {
    fun findById(orderId: String): Order? =
        http.get("/orders/{id}", orderId).bodyAsOrNull()

    fun listByCustomer(customerId: String, statuses: List<String> = emptyList()): List<Order> =
        http.get("/orders") {
            queryParam("customerId", customerId)
            queryParam("status", statuses) // repeated query parameter per list element
        }.bodyAs()

    fun create(request: CreateOrderRequest, idempotencyKey: String): Order =
        http.post("/orders") {
            header("Idempotency-Key", idempotencyKey)
            requestTimeout = Duration.ofSeconds(20)
            json(request)
        }.bodyAs()

    fun cancel(orderId: String) {
        http.delete("/orders/{id}", orderId).requireSuccess()
    }
}
