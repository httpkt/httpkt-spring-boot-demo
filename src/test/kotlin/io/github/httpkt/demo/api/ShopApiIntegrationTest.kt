package io.github.httpkt.demo.api

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.delete
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete as mvcDelete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get as mvcGet
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post as mvcPost
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

/**
 * Full Spring Boot integration test: MockMvc -> ShopController -> ShopService -> HttpKt clients -> WireMock.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ShopApiIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @BeforeEach
    fun resetStubs() {
        wireMock.resetAll()
    }

    @Test
    fun `GET order aggregates Order and Product from two upstream services`() {
        wireMock.stubFor(
            get(urlEqualTo("/orders-api/orders/ORD-42"))
                .withHeader("Authorization", equalTo("Bearer demo-orders-token"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "ORD-42",
                              "customerId": "cust-9",
                              "productId": "SKU-100",
                              "quantity": 3,
                              "status": "CONFIRMED",
                              "createdAt": "2026-12-11T12:00:00Z"
                            }
                            """.trimIndent(),
                        ),
                ),
        )
        wireMock.stubFor(
            get(urlEqualTo("/products-api/products/SKU-100"))
                .withHeader("Authorization", equalTo("Bearer demo-products-token"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "SKU-100",
                              "name": "USB-C Dock",
                              "category": "hardware",
                              "priceNok": 990.00,
                              "inStock": true
                            }
                            """.trimIndent(),
                        ),
                ),
        )

        mockMvc.perform(mvcGet("/api/orders/ORD-42"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.orderId").value("ORD-42"))
            .andExpect(jsonPath("$.product.name").value("USB-C Dock"))
            .andExpect(jsonPath("$.totalNok").value(2970.00))
    }

    @Test
    fun `POST order verifies stock and creates order upstream`() {
        wireMock.stubFor(
            get(urlEqualTo("/products-api/products/SKU-200"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "SKU-200",
                              "name": "Noise-Cancelling Headphones",
                              "category": "audio",
                              "priceNok": 3490.00,
                              "inStock": true
                            }
                            """.trimIndent(),
                        ),
                ),
        )
        wireMock.stubFor(
            post(urlEqualTo("/orders-api/orders"))
                .withHeader("Idempotency-Key", equalTo("key-abc"))
                .willReturn(
                    aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "ORD-501",
                              "customerId": "cust-7",
                              "productId": "SKU-200",
                              "quantity": 1,
                              "status": "CREATED",
                              "createdAt": "2026-12-11T12:30:00Z"
                            }
                            """.trimIndent(),
                        ),
                ),
        )

        mockMvc.perform(
            mvcPost("/api/orders")
                .header("Idempotency-Key", "key-abc")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"customerId":"cust-7","productId":"SKU-200","quantity":1}"""),
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.id").value("ORD-501"))
            .andExpect(jsonPath("$.status").value("CREATED"))
    }

    @Test
    fun `upstream 422 HttpStatusException is translated to RFC 9457 ProblemDetail`() {
        wireMock.stubFor(
            get(urlEqualTo("/products-api/products/SKU-200"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "SKU-200",
                              "name": "Headphones",
                              "category": "audio",
                              "priceNok": 3490.00,
                              "inStock": true
                            }
                            """.trimIndent(),
                        ),
                ),
        )
        wireMock.stubFor(
            post(urlEqualTo("/orders-api/orders"))
                .willReturn(
                    aResponse()
                        .withStatus(422)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""{"code":"LIMIT_EXCEEDED","message":"Quantity exceeds per-order limit"}"""),
                ),
        )

        mockMvc.perform(
            mvcPost("/api/orders")
                .header("Idempotency-Key", "key-limit")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"customerId":"cust-7","productId":"SKU-200","quantity":99}"""),
        )
            .andExpect(status().isUnprocessableEntity)
            .andExpect(jsonPath("$.title").value("Upstream service error"))
            .andExpect(jsonPath("$.detail").value("Quantity exceeds per-order limit"))
            .andExpect(jsonPath("$.upstreamCode").value("LIMIT_EXCEEDED"))
            .andExpect(jsonPath("$.upstreamStatus").value(422))
    }

    @Test
    fun `DELETE order cancels upstream order and returns 204`() {
        wireMock.stubFor(
            delete(urlEqualTo("/orders-api/orders/ORD-42"))
                .willReturn(aResponse().withStatus(204)),
        )

        mockMvc.perform(mvcDelete("/api/orders/ORD-42"))
            .andExpect(status().isNoContent)
    }

    companion object {
        private val wireMock = WireMockServer(wireMockConfig().dynamicPort())

        @BeforeAll
        @JvmStatic
        fun startServer() {
            wireMock.start()
        }

        @AfterAll
        @JvmStatic
        fun stopServer() {
            wireMock.stop()
        }

        @DynamicPropertySource
        @JvmStatic
        fun registerClientUrls(registry: DynamicPropertyRegistry) {
            registry.add("clients.products.base-url") { "http://localhost:${wireMock.port()}/products-api" }
            registry.add("clients.orders.base-url") { "http://localhost:${wireMock.port()}/orders-api" }
        }
    }
}
