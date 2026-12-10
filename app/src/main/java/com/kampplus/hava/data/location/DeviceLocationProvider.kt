package com.kampplus.hava.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.kampplus.hava.core.result.AeroError
import com.kampplus.hava.core.result.AeroResult
import com.kampplus.hava.core.time.Clock
import com.kampplus.hava.domain.model.CityIdFactory
import com.kampplus.hava.domain.model.CityLocation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Cihazın yaklaşık konumunu şehir bilgisine çevirir. */
interface LocationProvider {
    fun hasPermission(): Boolean
    suspend fun currentCity(): AeroResult<CityLocation>
}

/**
 * Play Services gerektirmeyen, yalnızca platform LocationManager + Geocoder kullanan uygulama.
 * Gizlilik: Yalnızca yaklaşık konum (COARSE) izni istenir ve koordinatlar ~1 km hassasiyete yuvarlanır.
 */
class AndroidLocationProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock
) : LocationProvider {

    override fun hasPermission(): Boolean =
        isGranted(Manifest.permission.ACCESS_COARSE_LOCATION) || isGranted(Manifest.permission.ACCESS_FINE_LOCATION)

    override suspend fun currentCity(): AeroResult<CityLocation> {
        if (!hasPermission()) return AeroResult.Failure(AeroError.LocationUnavailable)
        val manager = context.getSystemService(LocationManager::class.java)
            ?: return AeroResult.Failure(AeroError.LocationUnavailable)
        if (!LocationManagerCompat.isLocationEnabled(manager)) {
            return AeroResult.Failure(AeroError.LocationUnavailable)
        }

        val location = findLocation(manager) ?: return AeroResult.Failure(AeroError.LocationUnavailable)
        val lat = roundCoarse(location.latitude)
        val lon = roundCoarse(location.longitude)
        val address = reverseGeocode(lat, lon)

        val name = address?.locality?.takeIf { it.isNotBlank() }
            ?: address?.subAdminArea?.takeIf { it.isNotBlank() }
            ?: address?.adminArea?.takeIf { it.isNotBlank() }
            ?: FALLBACK_NAME
        return AeroResult.Success(
            CityLocation(
                id = CityIdFactory.create(name, lat, lon),
                name = name,
                admin1 = address?.adminArea.orEmpty(),
                country = address?.countryName.orEmpty(),
                latitude = lat,
                longitude = lon
            )
        )
    }

    private fun isGranted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun roundCoarse(value: Double) = (value * 100.0).roundToInt() / 100.0

    private fun candidateProviders(manager: LocationManager): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        add(LocationManager.GPS_PROVIDER)
    }.filter { provider ->
        provider in manager.allProviders && runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission") // hasPermission() ile kontrol edildi
    private suspend fun findLocation(manager: LocationManager): Location? {
        val providers = candidateProviders(manager)
        val lastKnown = providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }
        lastKnown.filter { clock.nowMs() - it.time < FRESH_LOCATION_MS }
            .maxByOrNull { it.time }
            ?.let { return it }

        for (provider in providers) {
            val fresh = withTimeoutOrNull(REQUEST_TIMEOUT_MS) { requestCurrentLocation(manager, provider) }
            if (fresh != null) return fresh
        }
        // Son çare: eski de olsa bilinen son konum
        return lastKnown.maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestCurrentLocation(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager,
                    provider,
                    signal,
                    ContextCompat.getMainExecutor(context)
                ) { location -> if (continuation.isActive) continuation.resume(location) }
            } catch (e: SecurityException) {
                // Ör. API < 31'de yalnızca COARSE izniyle GPS sağlayıcısı kullanılamaz.
                if (continuation.isActive) continuation.resume(null)
            } catch (e: IllegalArgumentException) {
                if (continuation.isActive) continuation.resume(null)
            }
        }

    private suspend fun reverseGeocode(lat: Double, lon: Double): Address? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.forLanguageTag("tr-TR"))
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(GEOCODER_TIMEOUT_MS) {
                    suspendCancellableCoroutine { continuation ->
                        geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (continuation.isActive) continuation.resume(addresses.firstOrNull())
                            }

                            override fun onError(errorMessage: String?) {
                                if (continuation.isActive) continuation.resume(null)
                            }
                        })
                    }
                }
            } else {
                withContext(Dispatchers.IO) {
                    withTimeoutOrNull(GEOCODER_TIMEOUT_MS) {
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            null // Ters coğrafi kodlama başarısızsa genel bir isimle devam edilir.
        }
    }

    private companion object {
        const val FRESH_LOCATION_MS = 10 * 60 * 1_000L
        const val REQUEST_TIMEOUT_MS = 10_000L
        const val GEOCODER_TIMEOUT_MS = 5_000L
        const val FALLBACK_NAME = "Konumum"
    }
}
