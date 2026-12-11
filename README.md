# httpkt-spring-boot-demo

A small Spring Boot 3 + Kotlin + Maven showcase demonstrating [`io.github.httpkt:httpkt-dsl`](https://github.com/httpkt/httpkt) (`1.2.0`) in a realistic Order & Product BFF application — with WireMock unit and Spring Boot integration tests.

**Key takeaway:** `httpkt-dsl` has **zero Spring dependencies** (only the JDK's `HttpClient` + Jackson), yet plugs straight into Spring Boot via plain `@Bean`s, `@ConfigurationProperties`, Spring's `ObjectMapper` and `ProblemDetail` error handling.

## What it showcases

| Feature | Where to look |
| --- | --- |
| Wiring `HttpKt` beans with Spring's `ObjectMapper` & timeouts | `src/main/kotlin/io/github/httpkt/demo/config/HttpClientsConfig.kt` |
| `GET` with path placeholders, `bodyAsOrNull()` (404 → `null`), `queryParam` null-skipping, `HEAD` & `header()` | `src/main/kotlin/io/github/httpkt/demo/client/ProductCatalogClient.kt` |
| `POST` JSON + custom headers, repeated `queryParam`, `DELETE` + `requireSuccess()` | `src/main/kotlin/io/github/httpkt/demo/client/OrderServiceClient.kt` |
| Translating `HttpStatusException` + `e.bodyAs<UpstreamError>()` to RFC 9457 `ProblemDetail` | `src/main/kotlin/io/github/httpkt/demo/api/ApiExceptionHandler.kt` |
| Fast WireMock unit tests (no Spring context) + `Authorization.cachedBearer` 401 refresh | `src/test/kotlin/io/github/httpkt/demo/client/` |
| `System.Logger` -> Logback bridge preserving SLF4J `MDC` (`traceId`) | `src/test/kotlin/io/github/httpkt/demo/client/MdcLoggingTest.kt` |
| Full `@SpringBootTest` + `MockMvc` + WireMock integration test | `src/test/kotlin/io/github/httpkt/demo/api/ShopApiIntegrationTest.kt` |

## Run the tests

```bash
mvn test
```

## Run the application

```bash
mvn spring-boot:run
```
