package com.kampplus.hava.core.result

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Kullanıcıya teknik detay (stack trace, iç URL, sınıf adı) sızdırmayan deterministik hata ve sonuç modeli.
 */
sealed interface AeroResult<out T> {
    data class Success<T>(val data: T) : AeroResult<T>
    data class Failure(val error: AeroError) : AeroResult<Nothing>
}

sealed interface AeroError {
    val userTitle: String
    val userMessage: String
    val isRetryable: Boolean

    data object Timeout : AeroError {
        override val userTitle = "Zaman Aşımı"
        override val userMessage = "Hava durumu servisi zamanında yanıt vermedi. Lütfen tekrar deneyin."
        override val isRetryable = true
    }

    data object NetworkOffline : AeroError {
        override val userTitle = "Bağlantı Kurulamadı"
        override val userMessage = "İnternet bağlantınızı kontrol edip tekrar deneyin."
        override val isRetryable = true
    }

    data object RateLimited : AeroError {
        override val userTitle = "Çok Fazla İstek"
        override val userMessage = "Kısa sürede çok fazla sorgu yapıldı. Lütfen birkaç saniye bekleyin."
        override val isRetryable = true
    }

    data object InvalidInput : AeroError {
        override val userTitle = "Geçersiz Arama Kriteri"
        override val userMessage = "Lütfen yalnızca harflerden oluşan geçerli bir şehir veya ilçe adı girin."
        override val isRetryable = false
    }

    data class ClientError(val code: Int) : AeroError {
        override val userTitle = "İstek Hatası"
        override val userMessage = "Seçilen konum bilgisi doğrulanamadı."
        override val isRetryable = false
    }

    data class ServerError(val code: Int) : AeroError {
        override val userTitle = "Servis Geçici Olarak Yoğun"
        override val userMessage = "Hava durumu sunucusunda geçici bir yoğunluk var. Lütfen tekrar deneyin."
        override val isRetryable = true
    }

    data object MalformedData : AeroError {
        override val userTitle = "Veri Okuma Hatası"
        override val userMessage = "Hava durumu verisi doğrulanamadı. Lütfen daha sonra tekrar deneyin."
        override val isRetryable = true
    }

    data object LocationUnavailable : AeroError {
        override val userTitle = "Konum Alınamadı"
        override val userMessage = "Konum servisini açıp tekrar deneyin veya şehir arayın."
        override val isRetryable = true
    }

    data class StorageError(
        override val userMessage: String = "Favori işlemi tamamlanamadı."
    ) : AeroError {
        override val userTitle = "Kayıt Hatası"
        override val isRetryable = true
    }
}

suspend inline fun <T> runCatchingAero(crossinline block: suspend () -> T): AeroResult<T> {
    return try {
        AeroResult.Success(block())
    } catch (te: TimeoutCancellationException) {
        // withTimeout zaman aşımı bir CancellationException alt türüdür; gerçek iptal değil,
        // kullanıcıya gösterilmesi gereken bir zaman aşımıdır. Aksi halde ekran sonsuza dek "Yükleniyor"da kalır.
        AeroResult.Failure(AeroError.Timeout)
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: SocketTimeoutException) {
        AeroResult.Failure(AeroError.Timeout)
    } catch (e: HttpException) {
        when (val code = e.code()) {
            429 -> AeroResult.Failure(AeroError.RateLimited)
            in 400..499 -> AeroResult.Failure(AeroError.ClientError(code))
            else -> AeroResult.Failure(AeroError.ServerError(code))
        }
    } catch (e: SerializationException) {
        AeroResult.Failure(AeroError.MalformedData)
    } catch (e: IOException) {
        AeroResult.Failure(AeroError.NetworkOffline)
    } catch (e: Exception) {
        // e.message veya stackTrace asla kullanıcıya döndürülmez
        AeroResult.Failure(AeroError.MalformedData)
    }
}
