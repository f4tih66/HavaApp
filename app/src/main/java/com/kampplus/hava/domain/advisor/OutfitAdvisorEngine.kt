package com.kampplus.hava.domain.advisor

import com.kampplus.hava.core.config.AeroThresholdsConfig
import com.kampplus.hava.domain.model.OutfitAdviceDomainModel
import com.kampplus.hava.domain.model.WeatherDomainSnapshot
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Single Responsibility Principle (SRP) & Dependency Inversion (DIP):
 * Kombin, şemsiye/rüzgar ve UV/gece-gündüz tavsiyeleri skor hesaplayıcılardan tamamen ayrılmıştır.
 */
interface OutfitAdvisor {
    fun advise(snapshot: WeatherDomainSnapshot): OutfitAdviceDomainModel
}

class OutfitAdvisorEngine @Inject constructor() : OutfitAdvisor {
    override fun advise(snapshot: WeatherDomainSnapshot): OutfitAdviceDomainModel {
        val feels = snapshot.feelsLikeC
        val maxRain12h = snapshot.maxRainProbNext12h
        val wind = snapshot.windSpeedKmh
        val isRaining = snapshot.isActivelyRainingOrSnowing
        val uv = snapshot.effectiveUvIndex
        val dailyMaxUv = snapshot.next7Days.firstOrNull()?.uvIndexMax ?: uv

        val (topTitle, topSub) = when {
            feels < AeroThresholdsConfig.FREEZING_TEMP_C ->
                "Termal İçlik + Kalın Kaban" to "Dondurucu soğuk: bere ve eldiven şart"
            feels < AeroThresholdsConfig.COLD_COAT_LIMIT_C ->
                "Kalın Kaban + Kazak" to "Soğuk hava: boyunluk veya atkı ekle"
            feels < AeroThresholdsConfig.COOL_JACKET_LIMIT_C -> {
                val coat = if (isRaining || maxRain12h >= AeroThresholdsConfig.RAIN_PROB_SIGNIFICANT_PERCENT) {
                    "Su Geçirmez Mont"
                } else {
                    "Mont veya Trençkot"
                }
                coat to "Rüzgar ve serinliğe karşı koruyucu dış katman"
            }
            feels < AeroThresholdsConfig.MILD_SWEATSHIRT_LIMIT_C ->
                "Sweatshirt / İnce Ceket" to "Gölgede ve akşam saatlerinde serinlik var"
            feels < AeroThresholdsConfig.WARM_CARDIGAN_LIMIT_C ->
                "Tişört + İnce Hırka" to "Akşam serinliğine karşı katmanlı giyin"
            else ->
                "Ferah Pamuklu Tişört" to "Sıcak hava: açık renk ve nefes alan kumaş seç"
        }

        // Çelişki Koruması: Fırtına + Yağış birleşiminde şemsiye yerine kapüşonlu yağmurluk önerilir
        val (umbTitle, umbSub) = when {
            (isRaining || maxRain12h >= AeroThresholdsConfig.RAIN_PROB_SIGNIFICANT_PERCENT) &&
                wind >= AeroThresholdsConfig.WIND_UMBRELLA_INVERT_KMH ->
                "Kapüşonlu Yağmurluk Giy!" to "${wind.roundToInt()} km/s rüzgarda şemsiye ters dönebilir (%$maxRain12h yağış)"
            isRaining || maxRain12h >= AeroThresholdsConfig.RAIN_PROB_HIGH_PERCENT ->
                "Şemsiyeni Kesin Al!" to "Önümüzdeki 12 saatte %$maxRain12h yağış ihtimali"
            maxRain12h >= AeroThresholdsConfig.RAIN_PROB_MEDIUM_PERCENT ->
                "Çantana Katlanır Şemsiye At" to "Kısa süreli sağanak geçişi olabilir (%$maxRain12h)"
            wind >= AeroThresholdsConfig.WIND_STRONG_KMH ->
                "Rüzgarlık Kullan" to "Yağış yok ancak rüzgar ${wind.roundToInt()} km/s hızla sert esiyor"
            else ->
                "Şemsiyeye Gerek Yok" to "Önümüzdeki 12 saat yağış beklenmiyor"
        }

        // Çelişki Koruması: Gece veya yağmurda güneş gözlüğü önerilmez
        val (sunTitle, sunSub) = when {
            !snapshot.isDaylight ->
                "Gece Modu · UV 0.0" to "Yarın öğlen beklenen maks UV: ${"%.1f".format(Locale.US, dailyMaxUv)}"
            isRaining || snapshot.weatherCode >= AeroThresholdsConfig.WMO_HEAVY_RAIN_CODE ->
                "Bulutlu / Yağışlı Gökyüzü" to "Güneş gözlüğüne gerek yok (UV: ${"%.1f".format(Locale.US, uv)})"
            uv >= AeroThresholdsConfig.UV_VERY_HIGH_THRESHOLD ->
                "SPF 50+ Krem + Şapka Şart" to "UV Çok Yüksek (${"%.1f".format(Locale.US, uv)}) · 11:00-16:00 dikkat"
            uv >= AeroThresholdsConfig.UV_HIGH_THRESHOLD ->
                "SPF 30+ Güneş Kremi & Gözlük" to "UV Yüksek (${"%.1f".format(Locale.US, uv)}) · Cilt koruması önerilir"
            uv >= AeroThresholdsConfig.UV_MODERATE_THRESHOLD ->
                "Güneş Gözlüğü Yeterli" to "UV Orta (${"%.1f".format(Locale.US, uv)}) · Parlamaya karşı gözlük al"
            else ->
                "Düşük UV Seviyesi" to "UV Düşük (${"%.1f".format(Locale.US, uv)}) · Ekstra koruma gerekmez"
        }

        val firstRainHour = snapshot.next12Hours.firstOrNull {
            it.precipitationProbability >= AeroThresholdsConfig.RAIN_PROB_SIGNIFICANT_PERCENT ||
                it.weatherCode >= AeroThresholdsConfig.WMO_MIN_PRECIPITATION_CODE
        }

        val criticalHourNote = when {
            isRaining -> "⏰ Anlık Radar Uyarısı: Konumda şu an aktif yağış gözlemleniyor."
            firstRainHour != null -> {
                val hourText = firstRainHour.isoTime.takeIf { it.length >= 16 }?.substring(11, 16) ?: "yakında"
                "⏰ Kritik Saat Uyarısı: Saat $hourText itibarıyla yağış ihtimali %${firstRainHour.precipitationProbability} seviyesine çıkıyor!"
            }
            else -> "⏰ 12 Saatlik Radar: Önümüzdeki 12 saat boyunca ciddi bir yağış geçişi görünmüyor."
        }

        val headline = when {
            (isRaining || maxRain12h >= 50) && wind >= AeroThresholdsConfig.WIND_UMBRELLA_INVERT_KMH ->
                "Dikkat! Yağış (%$maxRain12h) ve sert rüzgar (${wind.roundToInt()} km/s) bir arada. Şemsiye yerine kapüşonlu mont giy."
            isRaining || maxRain12h >= 50 ->
                "Yağış uyarısı (%$maxRain12h)! Dışarı çıkarken $topTitle yanına mutlaka şemsiye ekle."
            else ->
                "Bugün dışarı çıkarken $topTitle tercih etmen en konforlu seçenek."
        }

        return OutfitAdviceDomainModel(
            headline = headline,
            criticalHourWarning = criticalHourNote,
            topGarmentTitle = topTitle,
            topGarmentSubtitle = topSub,
            umbrellaOrWindTitle = umbTitle,
            umbrellaOrWindSubtitle = umbSub,
            sunAndSkinTitle = sunTitle,
            sunAndSkinSubtitle = sunSub
        )
    }
}
