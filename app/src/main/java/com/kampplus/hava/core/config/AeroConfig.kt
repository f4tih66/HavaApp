package com.kampplus.hava.core.config

object AeroNetworkConfig {
    // Makul bağlantı, okuma, yazma ve toplam çağrı zaman aşımları
    const val CONNECT_TIMEOUT_SECONDS = 5L
    const val READ_TIMEOUT_SECONDS = 6L
    const val WRITE_TIMEOUT_SECONDS = 6L
    const val CALL_TIMEOUT_MS = 8_000L
    const val SEARCH_TIMEOUT_MS = 6_000L

    // Aşırı büyük (DoS / OOM) API yanıtlarını engellemek için 1 MB üst sınır
    const val MAX_RESPONSE_BODY_BYTES = 1_048_576L

    // Rate-limit / DoS önleme için Debounce, Önbellek TTL ve Retry sınırları
    const val SEARCH_DEBOUNCE_MS = 300L
    const val CACHE_TTL_MS = 5 * 60 * 1_000L // 5 Dakika TTL
    const val MAX_RETRY_ATTEMPTS = 2
    const val INITIAL_BACKOFF_MS = 400L

    // Arama sorgusu uzunluk sınırları
    const val MIN_SEARCH_QUERY_LENGTH = 2
    const val MAX_SEARCH_QUERY_LENGTH = 60
    const val GEOCODING_MAX_RESULTS = 10
    const val DEFAULT_LANGUAGE = "tr"
}

object AeroThresholdsConfig {
    const val TEMP_MIN_CLAMP_C = -60.0
    const val TEMP_MAX_CLAMP_C = 60.0
    const val FEELS_LIKE_MIN_CLAMP_C = -70.0
    const val FEELS_LIKE_MAX_CLAMP_C = 70.0

    const val FREEZING_TEMP_C = 0.0
    const val LAUNDRY_COLD_LIMIT_C = 2.0
    const val COLD_COAT_LIMIT_C = 7.0
    const val COOL_JACKET_LIMIT_C = 14.0
    const val MILD_SWEATSHIRT_LIMIT_C = 20.0
    const val WARM_CARDIGAN_LIMIT_C = 25.0
    const val EXTREME_HEAT_LIMIT_C = 33.0

    const val WMO_MIN_PRECIPITATION_CODE = 51
    const val WMO_HEAVY_RAIN_CODE = 61
    const val RAIN_PROB_LOW_PERCENT = 25
    const val RAIN_PROB_MEDIUM_PERCENT = 35
    const val RAIN_PROB_SIGNIFICANT_PERCENT = 45
    const val RAIN_PROB_HIGH_PERCENT = 60
    const val RAIN_PROB_SEVERE_PERCENT = 70

    const val WIND_STRONG_KMH = 30.0
    const val WIND_UMBRELLA_INVERT_KMH = 35.0
    const val WIND_GALE_KMH = 38.0
    const val HUMIDITY_MODERATE_PERCENT = 72
    const val HUMIDITY_HIGH_PERCENT = 85
    const val UV_MODERATE_THRESHOLD = 3.0
    const val UV_HIGH_THRESHOLD = 6.0
    const val UV_VERY_HIGH_THRESHOLD = 8.0
    const val AQI_MODERATE_LIMIT = 65
    const val AQI_SENSITIVE_LIMIT = 85
    const val AQI_UNHEALTHY_LIMIT = 100
    const val DUST_SIGNIFICANT_UG_M3 = 35.0

    const val WINDOW_HOURS_48 = 48
    const val WINDOW_DAYS_7 = 7
    const val SCORE_MIN = 0
    const val SCORE_MAX = 10
    const val COORDINATE_DEDUP_EPSILON_DEG = 0.06
}
