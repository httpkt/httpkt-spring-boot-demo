package io.github.httpkt.demo.client

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.delete
import com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.equalToJson
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig
import io.github.httpkt.demo.domain.CreateOrderRequest
import io.github.httpkt.demo.domain.UpstreamError
import io.github.httpkt.dsl.Authorization
import io.github.httpkt.dsl.HttpKt
import io.github.httpkt.dsl.HttpStatusException
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Pure unit tests with WireMock covering POST JSON, repeated query params,
 * DELETE + requireSuccess(), typed error deserialization, and 401 token refresh.
 */
class OrderServiceClientTest {

    private lateinit var client: OrderServiceClient

    @BeforeEach
    fun setUp() {
        wireMock.resetAll()
        val http = HttpKt(
            baseUrl = "http://localhost:${wireMock.port()}/api/v1",
            authorization = Authorization.bearer("test-orders-token"),
        )
        client = OrderServiceClient(http)
    }

    @Test
    fun `create sends JSON body and Idempotency-Key header`() {
        wireMock.stubFor(
            post(urlEqualTo("/api/v1/orders"))
                .withHeader("Content-Type", equalTo("application/json"))
                .withHeader("Idempotency-Key", equalTo("idem-123"))
                .withRequestBody(
                    equalToJson("""{"customerId":"cust-1","productId":"SKU-100","quantity":2}"""),
                )
                .willReturn(
                    aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "ORD-900",
                              "customerId": "cust-1",
                              "productId": "SKU-100",
                              "quantity": 2,
                              "status": "CONFIRMED",
                              "createdAt": "2026-12-11T10:15:30Z"
                            }
                            """.trimIndent(),
                        ),
                ),
        )

        val order = client.create(
            request = CreateOrderRequest(customerId = "cust-1", productId = "SKU-100", quantity = 2),
            idempotencyKey = "idem-123",
        )

        assertEquals("ORD-900", order.id)
        assertEquals("CONFIRMED", order.status)
        wireMock.verify(1, postRequestedFor(urlEqualTo("/api/v1/orders")))
    }

    @Test
    fun `listByCustomer expands list queryParam into repeated parameters`() {
        wireMock.stubFor(
            get(urlEqualTo("/api/v1/orders?customerId=cust-1&status=OPEN&status=CONFIRMED"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]"),
                ),
        )

        val orders = client.listByCustomer("cust-1", listOf("OPEN", "CONFIRMED"))

        assertEquals(emptyList(), orders)
        wireMock.verify(
            1,
            getRequestedFor(urlEqualTo("/api/v1/orders?customerId=cust-1&status=OPEN&status=CONFIRMED")),
        )
    }

    @Test
    fun `cancel succeeds on 204 and throws HttpStatusException with typed error body on 409`() {
        wireMock.stubFor(
            delete(urlEqualTo("/api/v1/orders/ORD-1"))
                .willReturn(aResponse().withStatus(204)),
        )
        wireMock.stubFor(
            delete(urlEqualTo("/api/v1/orders/ORD-SHIPPED"))
                .willReturn(
                    aResponse()
                        .withStatus(409)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""{"code":"ALREADY_SHIPPED","message":"Order has already shipped"}"""),
                ),
        )

        client.cancel("ORD-1")
        wireMock.verify(1, deleteRequestedFor(urlEqualTo("/api/v1/orders/ORD-1")))

        val ex = assertFailsWith<HttpStatusException> { client.cancel("ORD-SHIPPED") }
        assertEquals(409, ex.status)
        val upstream = ex.bodyAs<UpstreamError>()
        assertEquals("ALREADY_SHIPPED", upstream.code)
        assertEquals("Order has already shipped", upstream.message)
    }

    @Test
    fun `cachedBearer refreshes token once on 401 automatically`() {
        val tokenCounter = AtomicInteger(0)
        val refreshingHttp = HttpKt(
            baseUrl = "http://localhost:${wireMock.port()}/api/v1",
            authorization = Authorization.cachedBearer { "token-${tokenCounter.incrementAndGet()}" },
        )
        val refreshingClient = OrderServiceClient(refreshingHttp)

        wireMock.stubFor(
            get(urlEqualTo("/api/v1/orders/ORD-77"))
                .withHeader("Authorization", equalTo("Bearer token-1"))
                .willReturn(aResponse().withStatus(401)),
        )
        wireMock.stubFor(
            get(urlEqualTo("/api/v1/orders/ORD-77"))
                .withHeader("Authorization", equalTo("Bearer token-2"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "ORD-77",
                              "customerId": "cust-1",
                              "productId": "SKU-100",
                              "quantity": 1,
                              "status": "OPEN",
                              "createdAt": "2026-12-11T10:15:30Z"
                            }
                            """.trimIndent(),
                        ),
                ),
        )

        val order = refreshingClient.findById("ORD-77")

        assertEquals("ORD-77", order?.id)
        assertEquals(2, tokenCounter.get())
    }

    companion object {
        private val wireMock = WireMockServer(wireMockConfig().dynamicPort())

        @BeforeAll
        @JvmStatic
        fun startServer() = wireMock.start()

        @AfterAll
        @JvmStatic
        fun stopServer() = wireMock.stop()
    }
}
