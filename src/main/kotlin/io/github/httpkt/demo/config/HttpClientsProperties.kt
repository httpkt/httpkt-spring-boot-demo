package io.github.httpkt.demo.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "clients")
data class HttpClientsProperties(
    val products: ServiceClientProperties,
    val orders: ServiceClientProperties,
) {
    data class ServiceClientProperties(
        val baseUrl: String,
        val token: String,
        val connectTimeout: Duration = Duration.ofSeconds(5),
        val requestTimeout: Duration = Duration.ofSeconds(10),
    )
}
