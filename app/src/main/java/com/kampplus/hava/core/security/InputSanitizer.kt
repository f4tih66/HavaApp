package com.kampplus.hava.core.security

import com.kampplus.hava.core.config.AeroNetworkConfig
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Girdi Doğrulama (Input Validation) ve Konum Gizliliği (Coordinate Truncation)
 * 1. Arama sorgusunda uzunluk sınırı (2..60) ve Unicode harf whitelist kontrolü yapar;
 *    URL parametre enjeksiyonu karakterlerini (&, =, ?, #, /, \, ;, %) reddeder.
 * 2. Koordinatların [-90..90] ve [-180..180] aralığında olduğunu doğrular ve
 *    konum gizliliği için virgülden sonra 2 basamağa (~1.1 km çözünürlük) yuvarlar.
 */
class InputSanitizer @Inject constructor() {

    private val trLocale = Locale.forLanguageTag("tr-TR")
    // Yalnızca Unicode harfler (\p{L}), boşluk, nokta, tire ve kesme işaretine izin veren katı whitelist
    private val allowedLocationQueryRegex = Regex("^[\\p{L}\\s.'\\-]+$")

    sealed interface QueryValidationResult {
        data class Valid(val sanitizedQuery: String) : QueryValidationResult
        data object TooShort : QueryValidationResult
        data object RejectedCharacters : QueryValidationResult
    }

    fun validateAndSanitizeSearchQuery(rawQuery: String): QueryValidationResult {
        // Kontrol karakterlerini temizle ve ardışık boşlukları tek boşluğa indir
        val collapsed = rawQuery
            .replace(Regex("[\\p{Cntrl}]"), "")
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(AeroNetworkConfig.MAX_SEARCH_QUERY_LENGTH)

        if (collapsed.length < AeroNetworkConfig.MIN_SEARCH_QUERY_LENGTH) {
            return QueryValidationResult.TooShort
        }

        if (!allowedLocationQueryRegex.matches(collapsed)) {
            return QueryValidationResult.RejectedCharacters
        }

        return QueryValidationResult.Valid(collapsed)
    }

    fun normalizeForComparison(text: String): String {
        return text.trim().lowercase(trLocale)
            .replace('ı', 'i')
            .replace('ğ', 'g')
            .replace('ü', 'u')
            .replace('ş', 's')
            .replace('ö', 'o')
            .replace('ç', 'c')
    }

    fun isValidCoordinate(latitude: Double, longitude: Double): Boolean {
        return !latitude.isNaN() && !longitude.isNaN() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0
    }

    // Konum gizliliği için koordinatı 2 ondalık basamağa (~1.1 km) yuvarlar (Coarse Privacy)
    fun obfuscateCoordinateToCoarse(coord: Double): Double {
        return (coord * 100.0).roundToInt() / 100.0
    }
}
