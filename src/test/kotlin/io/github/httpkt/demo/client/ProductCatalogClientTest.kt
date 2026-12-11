package io.github.httpkt.demo.client

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.head
import com.github.tomakehurst.wiremock.client.WireMock.headRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig
import io.github.httpkt.dsl.Authorization
import io.github.httpkt.dsl.HttpKt
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure unit tests with WireMock — no Spring context needed.
 */
class ProductCatalogClientTest {

    private lateinit var client: ProductCatalogClient

    @BeforeEach
    fun setUp() {
        wireMock.resetAll()
        val http = HttpKt(
            baseUrl = "http://localhost:${wireMock.port()}/api/v1",
            authorization = Authorization.bearer("test-products-token"),
            defaultHeaders = mapOf("X-Client" to "httpkt-spring-boot-demo"),
        )
        client = ProductCatalogClient(http)
    }

    @Test
    fun `findById returns product on 200 and null on 404`() {
        wireMock.stubFor(
            get(urlEqualTo("/api/v1/products/SKU-100"))
                .withHeader("Authorization", equalTo("Bearer test-products-token"))
                .withHeader("X-Client", equalTo("httpkt-spring-boot-demo"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "SKU-100",
                              "name": "Mechanical Keyboard",
                              "category": "hardware",
                              "priceNok": 1499.00,
                              "inStock": true
                            }
                            """.trimIndent(),
                        ),
                ),
        )
        wireMock.stubFor(
            get(urlEqualTo("/api/v1/products/MISSING"))
                .willReturn(aResponse().withStatus(404)),
        )

        val found = client.findById("SKU-100")
        assertNotNull(found)
        assertEquals("Mechanical Keyboard", found.name)
        assertEquals(BigDecimal("1499.00"), found.priceNok)

        assertNull(client.findById("MISSING"))
    }

    @Test
    fun `search omits null query parameters`() {
        wireMock.stubFor(
            get(urlPathEqualTo("/api/v1/products"))
                .withQueryParam("category", equalTo("books"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            [
                              {
                                "id": "BK-1",
                                "name": "Kotlin in Action",
                                "category": "books",
                                "priceNok": 599.00,
                                "inStock": true
                              }
                            ]
                            """.trimIndent(),
                        ),
                ),
        )

        val results = client.search(category = "books", inStockOnly = null)

        assertEquals(1, results.size)
        assertEquals("BK-1", results.first().id)
        wireMock.verify(
            getRequestedFor(urlEqualTo("/api/v1/products?category=books")),
        )
    }

    @Test
    fun `exists and etag use HEAD without downloading a body`() {
        wireMock.stubFor(
            head(urlEqualTo("/api/v1/products/SKU-100"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("ETag", "\"v42\""),
                ),
        )
        wireMock.stubFor(
            head(urlEqualTo("/api/v1/products/SKU-404"))
                .willReturn(aResponse().withStatus(404)),
        )

        assertTrue(client.exists("SKU-100"))
        assertFalse(client.exists("SKU-404"))
        assertEquals("\"v42\"", client.etag("SKU-100"))
        wireMock.verify(2, headRequestedFor(urlEqualTo("/api/v1/products/SKU-100")))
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
