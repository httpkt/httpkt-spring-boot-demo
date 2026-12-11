package io.github.httpkt.demo.client

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig
import io.github.httpkt.dsl.HttpKt
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies that Spring Boot's `jul-to-slf4j` bridge (`SLF4JBridgeHandler`) routes
 * `httpkt`'s `System.Logger` into Logback and preserves SLF4J MDC fields (`traceId`)
 * on the calling thread.
 */
@SpringBootTest
class MdcLoggingTest {

    @Test
    fun `MDC traceId is preserved on httpkt DEBUG log events in Logback`() {
        wireMock.stubFor(
            get(urlEqualTo("/api/v1/products/SKU-MDC"))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(
                            """
                            {
                              "id": "SKU-MDC",
                              "name": "Tracing Cable",
                              "category": "hardware",
                              "priceNok": 199.00,
                              "inStock": true
                            }
                            """.trimIndent(),
                        ),
                ),
        )

        val logger = LoggerFactory.getLogger("io.github.httpkt.dsl") as Logger
        val previousLevel = logger.level
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        logger.level = Level.DEBUG
        logger.addAppender(appender)

        try {
            MDC.put("traceId", "trace-demo-9876")
            val client = ProductCatalogClient(HttpKt("http://localhost:${wireMock.port()}/api/v1"))
            client.findById("SKU-MDC")
        } finally {
            MDC.remove("traceId")
            logger.detachAppender(appender)
            logger.level = previousLevel
        }

        val matching = appender.list.filter { it.formattedMessage.contains("/api/v1/products/SKU-MDC") }
        assertTrue(matching.isNotEmpty(), "Expected a DEBUG log event from io.github.httpkt.dsl")
        assertEquals("trace-demo-9876", matching.first().mdcPropertyMap["traceId"])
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
