package com.kampplus.hava.core.network

import com.kampplus.hava.core.config.AeroNetworkConfig
import kotlinx.coroutines.delay
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import kotlin.random.Random

/**
 * Aşırı büyük (Zip bomb / Memory DoS) API yanıtlarını reddeden OkHttp Interceptor.
 */
class MaxPayloadSizeInterceptor @Inject constructor() : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // Sadece HTTPS şemasına izin ver
        if (!request.url.isHttps) {
            throw IOException("Cleartext HTTP calls are strictly forbidden.")
        }

        val response = chain.proceed(request)
        val body = response.body ?: return response
        val contentLength = body.contentLength()
        if (contentLength > AeroNetworkConfig.MAX_RESPONSE_BODY_BYTES) {
            response.close()
            throw IOException("API payload exceeds maximum allowed size.")
        }

        // Content-Length başlığı yoksa bile tampon (peekBody) ile boyutu sınırla
        val source = body.source()
        source.request(AeroNetworkConfig.MAX_RESPONSE_BODY_BYTES + 1)
        if (source.buffer.size > AeroNetworkConfig.MAX_RESPONSE_BODY_BYTES) {
            response.close()
            throw IOException("Streamed API payload exceeds maximum allowed size.")
        }
        return response
    }
}

/**
 * Rate-Limit (HTTP 429) ve Geçici Sunucu Hatalarında (503) Sınırlı Exponential Backoff + Jitter
 */
object ExponentialBackoffExecutor {
    suspend fun <T> executeWithRetry(
        maxRetries: Int = AeroNetworkConfig.MAX_RETRY_ATTEMPTS,
        initialDelayMs: Long = AeroNetworkConfig.INITIAL_BACKOFF_MS,
        block: suspend () -> T
    ): T {
        var attempt = 0
        var currentDelay = initialDelayMs
        while (true) {
            try {
                return block()
            } catch (e: retrofit2.HttpException) {
                val status = e.code()
                val shouldRetry = (status == 429 || status == 503 || status == 502) && attempt < maxRetries
                if (!shouldRetry) throw e
                attempt++
                val jitter = Random.nextLong(50L, 180L)
                delay(currentDelay + jitter)
                currentDelay *= 2
            }
        }
    }
}
