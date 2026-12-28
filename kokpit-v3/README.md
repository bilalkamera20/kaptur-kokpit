# Kaptur Kokpit V3 — sıfırdan oluşturulan uygulama

Bu dizin, ana depodaki mevcut uygulamadan bağımsız yeni Android projesidir. Önceki kaynak dosyalarından kod taşınmamıştır.

## İlk temel
- Kotlin + Jetpack Compose ile yatay/dikey uyumlu kokpit ana ekranı
- Üst panelde marka adı ve dijital hız alanı
- Altın/siyah tema, sol navigasyon ve medya kartları
- Ayarlarda kullanıcı adı, araç markası, Gemini API anahtarı, kadın/erkek ses tercihi ve M3U kaynağı
- Android Auto için Car App Library tabanlı başlangıç servis ekranı

## Derleme
`cd kokpit-v3 && gradle :app:assembleDebug`

## Kaynak
TV/Radyo listesi için varsayılan M3U:
`https://all.api.radio-browser.info/m3u/stations/search?countrycode=TR&order=votes&reverse=true&hidebroken=true&limit=950`

Bu ilk iskelet; gerçek hız sensörü, canlı oynatıcılar, Gemini konuşma/TTS, namaz vakti ve hava durumu servisleri ayrı modüller halinde eklenecektir.
