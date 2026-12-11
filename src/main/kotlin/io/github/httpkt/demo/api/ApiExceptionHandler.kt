package io.github.httpkt.demo.api

import io.github.httpkt.demo.domain.UpstreamError
import io.github.httpkt.dsl.HttpStatusException
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

/**
 * Translates `httpkt`'s `HttpStatusException` into RFC 9457 `ProblemDetail` responses,
 * showing how `e.bodyAs<UpstreamError>()` deserializes structured error bodies.
 */
@RestControllerAdvice
class ApiExceptionHandler {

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
            if (upstream != null) {
                setProperty("upstreamCode", upstream.code)
            }
        }
    }
}
