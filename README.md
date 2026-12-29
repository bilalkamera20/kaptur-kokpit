# Kaptur Kokpit (Android & Android Auto)

Araç içi dokunmatik ekranlar, tabletler ve Android Auto için geliştirilmiş Türkçe akıllı kokpit uygulaması.

## Özellikler

- **Ana Kokpit Kartları:** TV, Radyo, Harita, IPTV, Medya, YouTube, YouTube Müzik (YM), Sesli Komut, Namaz Vakitleri, Hava Durumu ve Hız Göstergesi kartları.
  - Kartları düzenleme modunda **taşıma / yeniden sıralama**, **boyutlandırma** (Dar/Geniş, Kısa/Uzun) ve **aktif/pasif (gizle/göster)** yapabilme.
  - Ana ekranda **canlı ön izleme** (aktif TV yayını, canlı radyo spektrumu, namaz vakti geri sayımı, hava durumu, hız göstergesi).
- **TV & IPTV:** Varsayılan kaynak olarak `https://raw.githubusercontent.com/vavvmola/tv/refs/heads/main/mola.m3u` yüklüdür (8.900+ kanal, TR kategorileri en üstte). Ek M3U adresi veya yerel `.m3u` dosyası eklenebilir.
- **Radyo:** Canlı Türkçe FM radyolar + `mola.m3u` `TR Radyo` kanalları, dairesel **canlı spektrum analizörü** ve hız göstergesi.
- **Harita & Navigasyon:** 2D/3D eğimli Koyu, Açık ve Uydu görünümlü Leaflet harita, yer arama, **Ev / İş / Araba Park Yeri kaydetme**, rota ve **yol tarif kartı**, anlık hız, yol adı, mesafe ve G-kuvveti.
- **YouTube & YouTube Müzik (YM):** Kalıcı çerez desteği ile kullanıcı kendi Google/YouTube hesabıyla (Premium dahil) giriş yapabilir. Sesli arama ile ilk sonuç otomatik açılıp oynatılır.
- **Akıllı Sesli Asistan (Gemini API):**
  - Kullanıcı ayarlarda **kendi Gemini API anahtarını** girebilir.
  - **Bayan / Erkek doğal ses** seçimi (Gemini doğal TTS + Türkçe Android TTS yedekli).
  - **Sürekli dinleme:** Sadece tam uyandırma kelimesi (varsayılan: `hey kaptur`, özelleştirilebilir `hey togg` vb.) duyulduğunda tetiklenir; `"ka"` gibi yarım hecelerde devreye girmez.
  - **Sessiz yeniden başlatma:** Sürekli lıkır lıkır / bip sesi çıkarmadan dinler.
  - **Kişisel karşılama:** Ayarlarda adınızı girdiğinizde `"Merhaba Halil, nasılsınız?"` şeklinde karşılar.
- **Namaz Vakitleri & Ezan:** Diyanet hesabıyla (`method=13`) günlük vakitler, sıradaki vakte geri sayım ve vakit girdiğinde **otomatik ezan okuma** (özel ezan MP3 seçilebilir).
- **7 Dinamik Vektörel Kokpit Teması:**
  - **Bakır (Varsayılan)** — Kanatlı bakır K logosu, gün batımı şehir silueti, sportif araç vektörü, ses duyarlı ekolayzer, 0–240 km/s hız kadranı ve parlayan rota navigasyon kartı.
  - **Altın · Lüks Metal**, **Buz Mavisi · Hız Çizgisi**, **Kırmızı · Lastik İzi**, **Gümüş · Kapitone**, **Turuncu · Karbon Örgü**, **Mercan · Puantiye** — tüm mevcut temalar aynı dinamik vektörel yapıya yükseltildi.
- **Yatay & Dikey Birebir Ana Ekran:**
  - Üst çubuk: KAPTUR Kokpit logosu, 0–240 km/s çizgisel hız barı, canlı saat ve tarih.
  - Sol kenar çubuğu: Ana Menü, Radyo, TV, Navigasyon, Medya, Ayarlar, Mikrofon ve Güç (tam çıkış).
  - Orta alan: **Medya Gösterim Alanı** + **Navigasyon** dinamik vektör kartları (yatayda yan yana, dikeyde alt alta).
  - Alt kartlar: **TV, Radyo, YouTube, YouTube Müzik, IPTV Listeniz, Medya, Hava Durumu (nem dahil) ve Namaz Vakitleri (geri sayım + makam + tüm vakitler)** — yatayda `8×1`, dikeyde `4×2` düzen.
- **Ekran Yönü & Düzen:** Otomatik / Yatay / Dikey, Dinamik Vektör Kokpit (Varsayılan) / Yan Yana Bölünmüş / BMW Live M Kokpit / Üst-Alt / Sadece Kartlar / Tam Ekran Harita, boyut kaydırıcıları ve özel logo/imza.
- **Yolculukta Video İzleme:** Uygulama içi TV, IPTV, Medya ve YouTube oynatıcılarda hız/sürüş kaynaklı video engeli yoktur.
- **Android Auto Desteği:** `MediaBrowserServiceCompat` (Radyo/TV/Favoriler + sesli arama) ve `CarAppService` (`POI` kategorisi — Ev/Araba/Namaz/Radyo/TV/Sesli Komut).

## Android Auto Kurulumu

1. Telefonda **Android Auto** ayarlarına girin.
2. En alttaki **Sürüm** yazısına 10 kez dokunarak Geliştirici Modunu açın.
3. Sağ üst menü → **Geliştirici Ayarları** → **Bilinmeyen kaynaklar** seçeneğini işaretleyin.
4. APK'yı yükleyin ve araç ekranından **Kaptur Kokpit** uygulamasını açın.

## Derleme

```bash
gradle assembleRelease
```

APK çıktısı: `app/build/outputs/apk/release/app-release.apk`
