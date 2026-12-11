package io.github.httpkt.demo.client

import io.github.httpkt.demo.domain.Product
import io.github.httpkt.dsl.HttpKt
import io.github.httpkt.dsl.bodyAs
import io.github.httpkt.dsl.bodyAsOrNull
import io.github.httpkt.dsl.header
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component

/**
 * Typed client for the external Product Catalog API using `httpkt-dsl`.
 */
@Component
class ProductCatalogClient(
    @Qualifier("productsHttp") private val http: HttpKt,
) {
    /** Returns the product, or `null` on 404. Non-2xx other than 404 throws `HttpStatusException`. */
    fun findById(productId: String): Product? =
        http.get("/products/{id}", productId).bodyAsOrNull()

    /** Searches products; `null` query parameters are automatically omitted by `queryParam`. */
    fun search(category: String? = null, inStockOnly: Boolean? = null): List<Product> =
        http.get("/products") {
            queryParam("category", category)
            queryParam("inStock", inStockOnly)
        }.bodyAs()

    /** Lightweight existence check using `HEAD` (added in httpkt 1.2.0) — no response body downloaded. */
    fun exists(productId: String): Boolean =
        http.head("/products/{id}", productId).statusCode() == 200

    /** Reads a response header (e.g. `ETag`) without downloading the body. */
    fun etag(productId: String): String? =
        http.head("/products/{id}", productId).header("ETag")
}
