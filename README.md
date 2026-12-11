# httpkt-spring-boot-demo

A standalone Spring Boot 3 + Kotlin + Maven showcase demonstrating [`io.github.httpkt:httpkt-dsl`](https://github.com/httpkt/httpkt) (`1.2.0`) in a small Order & Product BFF application — with WireMock unit and integration tests.

**Why this exists:** `httpkt-dsl` has **zero Spring dependencies** — it wraps the JDK's built-in `java.net.http.HttpClient`, and its only runtime dependencies are Jackson and the Kotlin standard library. This repository shows how little code it takes to wire `HttpKt` clients as Spring beans, build clean typed HTTP clients, map errors to `ProblemDetail`, keep SLF4J MDC logging working, and test everything deterministically with WireMock.

> This demo focuses on **`httpkt-dsl`** (the receiver-lambda DSL). `httpkt` also publishes an independent function-based module, [`httpkt-functions`](https://github.com/httpkt/httpkt), if you prefer a function-call style.

---

## 1. Dependencies — where everything comes from

On top of standard Spring Boot 3 (`spring-boot-starter-web`, `jackson-module-kotlin`, `kotlin-reflect`), you only add **one** runtime dependency from Maven Central:

```xml
<dependency>
    <groupId>io.github.httpkt</groupId>
    <artifactId>httpkt-dsl</artifactId>
    <version>1.2.0</version>
</dependency>
```

| Capability | Provided by |
| --- | --- |
| HTTP transport | JDK's `java.net.http.HttpClient` (no OkHttp, Apache HC or WebClient) |
| JSON serialization | Spring Boot's own Jackson `ObjectMapper` passed into `HttpKt` |
| Auth, timeouts, DSL & error mapping | `io.github.httpkt:httpkt-dsl:1.2.0` |
| Logging & MDC (`traceId`) | `httpkt` logs via JDK `System.Logger` -> JUL -> Spring Boot's `org.slf4j:jul-to-slf4j` bridge (`SLF4JBridgeHandler`) -> Logback |
| HTTP stubbing in tests | `org.wiremock:wiremock-standalone` (test scope only) |

---

## 2. Wiring `HttpKt` as Spring `@Bean`s

Because `HttpKt` is a plain, thread-safe class, registering one client per upstream API takes a few lines in [`HttpClientsConfig.kt`](src/main/kotlin/io/github/httpkt/demo/config/HttpClientsConfig.kt) backed by [`HttpClientsProperties.kt`](src/main/kotlin/io/github/httpkt/demo/config/HttpClientsProperties.kt):

```kotlin
@Configuration
class HttpClientsConfig {

    @Bean
    @Qualifier("productsHttp")
    fun productsHttp(properties: HttpClientsProperties, objectMapper: ObjectMapper): HttpKt =
        createClient(properties.products, objectMapper)

    @Bean
    @Qualifier("ordersHttp")
    fun ordersHttp(properties: HttpClientsProperties, objectMapper: ObjectMapper): HttpKt =
        createClient(properties.orders, objectMapper)

    private fun createClient(
        service: HttpClientsProperties.ServiceClientProperties,
        objectMapper: ObjectMapper,
    ): HttpKt = HttpKt(
        baseUrl = service.baseUrl,
        connectTimeout = service.connectTimeout,
        authorization = Authorization.bearer(service.token),
        objectMapper = objectMapper, // reuses Spring Boot's configured ObjectMapper
        defaultHeaders = mapOf("X-Client" to "httpkt-spring-boot-demo"),
        requestTimeout = service.requestTimeout,
    )
}
```

Configuration lives in [`application.yml`](src/main/resources/application.yml):

```yaml
clients:
  products:
    base-url: http://localhost:8081/api/v1
    token: demo-products-token
    connect-timeout: 5s
    request-timeout: 10s
  orders:
    base-url: http://localhost:8082/api/v1
    token: demo-orders-token
    connect-timeout: 5s
    request-timeout: 15s

logging:
  level:
    io.github.httpkt.dsl: DEBUG
```

---

## 3. Typed clients with `httpkt-dsl`

Inject the `@Qualifier`-tagged `HttpKt` bean into small, readable client classes:

### Product Catalog ([`ProductCatalogClient.kt`](src/main/kotlin/io/github/httpkt/demo/client/ProductCatalogClient.kt))

```kotlin
@Component
class ProductCatalogClient(
    @Qualifier("productsHttp") private val http: HttpKt,
) {
    fun findById(productId: String): Product? =
        http.get("/products/{id}", productId).bodyAsOrNull()

    fun search(category: String? = null, inStockOnly: Boolean? = null): List<Product> =
        http.get("/products") {
            queryParam("category", category)    // null values are skipped automatically
            queryParam("inStock", inStockOnly)
        }.bodyAs()

    fun exists(productId: String): Boolean =
        http.head("/products/{id}", productId).statusCode() == 200

    fun etag(productId: String): String? =
        http.head("/products/{id}", productId).header("ETag")
}
```

### Order Service ([`OrderServiceClient.kt`](src/main/kotlin/io/github/httpkt/demo/client/OrderServiceClient.kt))

```kotlin
@Component
class OrderServiceClient(
    @Qualifier("ordersHttp") private val http: HttpKt,
) {
    fun findById(orderId: String): Order? =
        http.get("/orders/{id}", orderId).bodyAsOrNull()

    fun listByCustomer(customerId: String, statuses: List<String> = emptyList()): List<Order> =
        http.get("/orders") {
            queryParam("customerId", customerId)
            queryParam("status", statuses) // expands to repeated ?status=... parameters
        }.bodyAs()

    fun create(request: CreateOrderRequest, idempotencyKey: String): Order =
        http.post("/orders") {
            header("Idempotency-Key", idempotencyKey)
            requestTimeout = Duration.ofSeconds(20) // per-request override
            json(request)
        }.bodyAs()

    fun cancel(orderId: String) {
        http.delete("/orders/{id}", orderId).requireSuccess()
    }
}
```

---

## 4. Structured error handling (`ProblemDetail`)

Non-2xx responses from `bodyAs()`, `bodyAsOrNull()` (other than 404) and `requireSuccess()` throw `HttpStatusException`, whose message never leaks query strings, user info or response bodies. [`ApiExceptionHandler.kt`](src/main/kotlin/io/github/httpkt/demo/api/ApiExceptionHandler.kt) deserializes upstream JSON errors via `e.bodyAs<UpstreamError>()` and returns RFC 9457 `ProblemDetail`:

```kotlin
@ExceptionHandler(HttpStatusException::class)
fun handleUpstreamStatus(e: HttpStatusException): ProblemDetail {
    val status = if (e.status in 400..499) HttpStatus.resolve(e.status) ?: HttpStatus.BAD_GATEWAY
    else HttpStatus.BAD_GATEWAY
    val upstream = runCatching { e.bodyAs<UpstreamError>() }.getOrNull()
    return ProblemDetail.forStatusAndDetail(
        status,
        upstream?.message ?: e.message ?: "Upstream HTTP error ${e.status}",
    ).apply {
        title = "Upstream service error"
        setProperty("upstreamStatus", e.status)
        if (upstream != null) setProperty("upstreamCode", upstream.code)
    }
}
```

---

## 5. Logging & MDC in Spring Boot

`httpkt` uses the JDK's `System.Logger` (no SLF4J dependency). In Spring Boot, `spring-boot-starter-logging` includes `org.slf4j:jul-to-slf4j` and automatically installs `SLF4JBridgeHandler` at startup, so `io.github.httpkt.dsl` logs appear directly in Logback:

```text
DEBUG ... io.github.httpkt.dsl : GET http://localhost:58890/products-api/products/SKU-100 -> 200 in 2 ms
```

Because `httpkt` sends requests synchronously on the calling thread, SLF4J `MDC` fields (such as `traceId`) are preserved automatically — verified by [`MdcLoggingTest.kt`](src/test/kotlin/io/github/httpkt/demo/client/MdcLoggingTest.kt).

---

## 6. Testing with WireMock

The test suite demonstrates two complementary layers:

| Test class | Spring context? | What it verifies |
| --- | --- | --- |
| [`ProductCatalogClientTest.kt`](src/test/kotlin/io/github/httpkt/demo/client/ProductCatalogClientTest.kt) | No (fast unit tests) | `GET` 200/404 -> `null`, `queryParam` null-skipping, `HEAD` + `ETag`, `Authorization` & `defaultHeaders` |
| [`OrderServiceClientTest.kt`](src/test/kotlin/io/github/httpkt/demo/client/OrderServiceClientTest.kt) | No (fast unit tests) | `POST` JSON + `Idempotency-Key`, repeated `queryParam`, `DELETE` + `requireSuccess()`, `HttpStatusException.bodyAs<UpstreamError>()`, `Authorization.cachedBearer` 401 refresh |
| [`ShopApiIntegrationTest.kt`](src/test/kotlin/io/github/httpkt/demo/api/ShopApiIntegrationTest.kt) | Yes (`@SpringBootTest` + `MockMvc`) | Full BFF flow (`GET/POST/DELETE /api/orders`) wired to WireMock via `@DynamicPropertySource`, including `422` -> `ProblemDetail` |
| [`MdcLoggingTest.kt`](src/test/kotlin/io/github/httpkt/demo/client/MdcLoggingTest.kt) | Yes (`@SpringBootTest`) | `System.Logger` -> `jul-to-slf4j` -> Logback preserves SLF4J `MDC` (`traceId`) |

---

## 7. Run it yourself

Requires Java 21+ and Maven 3.9+.

```bash
# Run all 12 WireMock unit and Spring Boot integration tests
mvn test

# Start the Spring Boot application (port 8080)
mvn spring-boot:run
```

### Demo endpoints ([`ShopController.kt`](src/main/kotlin/io/github/httpkt/demo/api/ShopController.kt))

- `GET /api/products?category=hardware&inStock=true`
- `GET /api/orders/{id}` (aggregates Order + Product into `OrderSummary`)
- `POST /api/orders` (requires `Idempotency-Key` header, checks stock before creating order)
- `DELETE /api/orders/{id}`

## License

Apache License 2.0 — see [`LICENSE`](LICENSE).
