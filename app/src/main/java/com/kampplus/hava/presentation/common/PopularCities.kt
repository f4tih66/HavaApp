package com.kampplus.hava.presentation.common

import com.kampplus.hava.domain.model.CityIdFactory
import com.kampplus.hava.domain.model.CityLocation

/** İlk açılışta hızlı seçim için popüler şehirler (Open-Meteo geocoding koordinatları). */
object PopularCities {
    private fun city(name: String, lat: Double, lon: Double) = CityLocation(
        id = CityIdFactory.create(name, lat, lon),
        name = name,
        admin1 = name,
        country = "Türkiye",
        latitude = lat,
        longitude = lon
    )

    val list: List<CityLocation> = listOf(
        city("İstanbul", 41.01384, 28.94966),
        city("Ankara", 39.91987, 32.85427),
        city("İzmir", 38.41273, 27.13838),
        city("Antalya", 36.90812, 30.69556),
        city("Bursa", 40.19559, 29.06013),
        city("Trabzon", 41.0015, 39.7178)
    )
}
