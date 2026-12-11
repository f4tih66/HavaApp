# Hava Asistanım ⛅

Jetpack Compose ile yazılmış, Clean Architecture + MVVM yapısında bir Android hava durumu uygulaması.
Şehir arama, konumdan hava durumu, favori şehirler ve karşılaştırma, çevrimdışı önbellek ve
günlük hayata yönelik "kombin & şemsiye asistanı" içerir.

> *English summary:* An Android weather app built with Kotlin, Jetpack Compose, Hilt, Room and
> Retrofit following Clean Architecture + MVVM (UDF). Features city search, approximate-location
> weather, persistent favorites with temperature comparison, offline cache, light/dark theme and
> an outfit/umbrella assistant. Backed by 64 JVM tests and 2 instrumented tests.

## Ekran görüntüleri

| Karşılama | Ana ekran | Tahminler & detaylar | Favoriler | Koyu tema |
|:---:|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/welcome.png" width="160"/> | <img src="docs/screenshots/dashboard.png" width="160"/> | <img src="docs/screenshots/forecast.png" width="160"/> | <img src="docs/screenshots/favorites.png" width="160"/> | <img src="docs/screenshots/dark.png" width="160"/> |

## Özellikler

- **Şehir / ilçe arama:** Debounce'lu arama, son aranan şehirler (en fazla 5) ve popüler şehir kısayolları.
- **Konumumu kullan:** Yalnızca *yaklaşık* konum (`ACCESS_COARSE_LOCATION`) kullanılır ve hiçbir yere kaydedilmez.
  Google Play Services gerekmez. Konum, platformun `LocationManager` ve `Geocoder` servisleriyle alınır.
- **Ana ekran:**
  - Anlık sıcaklık, hissedilen, en yüksek ve en düşük değerler; gündüz/gece renkli başlık kartı.
  - 24 saatlik saatlik tahmin ve sıcaklık aralığı çubuklu 7 günlük tahmin.
  - Rüzgar, nem, yağış ihtimali, UV, hava kalitesi (AQI, PM2.5) ile gün doğumu ve batımı.
- **Kombin & şemsiye asistanı:** Sıcaklık, yağış, rüzgar ve UV'ye göre giyim önerisi ve 12 saatlik yağış özeti.
- **Aktivite skorları:** Koşu & yürüyüş, açık hava & sahil, araba yıkama ve çamaşır kurutma için 10 üzerinden uygunluk puanı ve açıklama.
- **Favoriler:**
  - Room'da kalıcı olarak saklanır.
  - Kaydırarak veya çöp kutusuyla silinir; silme "Geri al" ile geri alınabilir.
  - Aşağı çekince yenilenir; 15 dakikadan eski veriler kendiliğinden güncellenir.
  - Her şehir, o an görüntülenen şehre göre "X° daha sıcak/serin" diye karşılaştırılır.
- **Çevrimdışı mod:** Son başarılı yanıt Room'da önbelleğe alınır. Ağ yokken en fazla 24 saatlik veri, uyarı bandıyla gösterilir.
- **°C / °F** seçimi, açık ve koyu tema, edge-to-edge (Android 15) desteği, paylaşma.
- **Erişilebilirlik:** İçerik açıklamaları, başlık semantiği ve büyük yazı boyutunda taşmayan düzen.

## Mimari

```
app/src/main/java/com/kampplus/hava
├── core/          # AeroResult/AeroError, Clock, ağ yapılandırması, girdi temizleme
├── data/
│   ├── remote/    # Retrofit API'leri, DTO'lar, veri kaynakları (Open-Meteo)
│   ├── local/     # Room (favoriler + hava önbelleği, migration 1→2), DataStore tercihleri
│   ├── location/  # LocationManager + Geocoder ile yaklaşık konum
│   ├── mapper/    # DTO → domain dönüşümleri
│   └── repository/
├── domain/        # Modeller, repository arayüzleri, use case'ler
├── di/            # Hilt modülleri
└── presentation/  # Compose ekranları, ViewModel'ler, UI modelleri, tema, navigasyon
```

- **UDF:** Her ekranın tek bir `StateFlow` durumu vardır. Tek seferlik mesajlar (snackbar vb.) `Channel` ile iletilir.
- **Tek doğruluk kaynağı:** Favoriler Room'dan `Flow` olarak gözlemlenir. Seçili şehir ve birim DataStore'da tutulur.
- **Güvenlik:**
  - Yalnızca HTTPS (`network_security_config`) kullanılır ve sistem CA'larına güvenilir.
  - Arama girdileri temizlenir; yanıt boyutu sınırlanır.
  - Release derlemesinde R8 küçültme açıktır.

## Teknolojiler

Kotlin 2.0 · Jetpack Compose (Material 3) · Navigation Compose · Hilt (KSP) · Retrofit + OkHttp ·
kotlinx.serialization · Room · DataStore · Coroutines/Flow

**Testler:** JUnit4 · kotlinx-coroutines-test · Robolectric · Compose UI Test · Room MigrationTestHelper · Espresso

## Kurulum ve çalıştırma

1. Projeyi Android Studio ile açın.
2. **Gradle JDK olarak 17 veya 21 seçin (Gradle 8.13, AGP 8.11):** *Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK*.
   Bu Gradle sürümü Java 25 ile çalışmaz. Bazı Android Studio sürümlerinin gömülü JDK'sı 25'tir.
3. Bir emulator veya cihaz seçip **Run**'a basın (minSdk 26, targetSdk 36).

Release imzası için proje kökünde `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) gerekir; bu dosya git'e eklenmez. Dosya yoksa release paketi imzasız üretilir.

API anahtarı **gerekmez**. Uygulama, ücretsiz ve anahtarsız [Open-Meteo](https://open-meteo.com/) API'sini kullanır.

```bash
./gradlew :app:assembleDebug                  # Debug APK
./gradlew :app:testDebugUnitTest              # 64 JVM testi (birim + Robolectric + Compose UI)
./gradlew :app:connectedDebugAndroidTest      # Cihaz/emulator testleri (Room migration, navigasyon)
```

## Testler

| Kapsam | Örnekler |
|---|---|
| ViewModel | Arama, şehir seçimi, favori ekleme/çıkarma/geri alma, birim değişimi, konum izni, hata ve yenileme durumları |
| Veri katmanı | Gerçek Room ile favori kalıcılığı, eşzamanlı toggle, önbellek ve çevrimdışı geri dönüş, timeout |
| UI (Compose) | Karşılama ekranı, arama paneli, favori butonu, °C/°F, Favoriler listesi, alt navigasyon |
| Cihaz üzerinde | Room migration 1→2 (veri korunur), gerçek `MainActivity` ile navigasyon ve geri tuşu |

## Gizlilik

- Hesap, analitik veya reklam SDK'sı yoktur.
- Konum yalnızca "Konumumu kullan"a basıldığında ve yaklaşık olarak alınır. Koordinatlar yalnızca hava durumu
  sorgusu için Open-Meteo'ya gönderilir.
- Favoriler ve tercihler yalnızca cihazda saklanır (Android yedeklemesine dahildir).
- Tam metin: [Gizlilik Politikası](https://f4tih66.github.io/HavaApp/privacy/)

## Veri kaynağı ve lisans

Hava durumu, hava kalitesi ve konum arama verileri [Open-Meteo](https://open-meteo.com/) tarafından
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) lisansıyla sağlanır.
