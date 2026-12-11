package io.github.httpkt.demo.config

import com.fasterxml.jackson.databind.ObjectMapper
import io.github.httpkt.dsl.Authorization
import io.github.httpkt.dsl.HttpKt
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * Wires plain `HttpKt` clients as Spring beans.
 *
 * `httpkt-dsl` has no Spring dependency at all — it simply reuses Spring Boot's
 * configured `ObjectMapper` and standard `@ConfigurationProperties`.
 */
@Configuration
class HttpClientsConfig {

    @Bean
    @Qualifier("productsHttp")
    fun productsHttp(
        properties: HttpClientsProperties,
        objectMapper: ObjectMapper,
    ): HttpKt = createClient(properties.products, objectMapper)

    @Bean
    @Qualifier("ordersHttp")
    fun ordersHttp(
        properties: HttpClientsProperties,
        objectMapper: ObjectMapper,
    ): HttpKt = createClient(properties.orders, objectMapper)

    private fun createClient(
        service: HttpClientsProperties.ServiceClientProperties,
        objectMapper: ObjectMapper,
    ): HttpKt = HttpKt(
        baseUrl = service.baseUrl,
        connectTimeout = service.connectTimeout,
        authorization = Authorization.bearer(service.token),
        objectMapper = objectMapper,
        defaultHeaders = mapOf("X-Client" to "httpkt-spring-boot-demo"),
        requestTimeout = service.requestTimeout,
    )
}
