# Dark Sandbox

APK'ları telefona kurmadan bu uygulamanın içinde çalıştıran sanal alan.

## Özellikler
- Uygulama başına tarih: gerçek / seçilen tarihten akan / sabit
- Uygulama başına engelleme: konum, kamera, mikrofon, rehber, takvim, SMS, arama kaydı, telefon bilgisi

Kullanım: uygulamayı ekle, simgesine uzun bas, **Sandbox kuralları**.

## Sınırlar
- **Güvenlik duvarı değildir.** Sanal uygulamalar ana uygulamanın kimliğini paylaşır. Güvenilmeyen APK çalıştırmayın.
- İzin süzgeci Java tarafındaki izin sorgularını, konum çağrılarını ve bazı veri sağlayıcılarını kapsar.
  Native kod ve Google Play Services üzerinden erişim süzgeci aşabilir. Kamera ve mikrofon için kesin engel:
  izni Android ayarlarından Dark Sandbox'a da vermeyin.
- Sabit tarih yalnızca duvar saatini değiştirir. Sunucu saati ve doğrudan sistem çağrıları etkilenmez.
  Tarih çok uzaksa HTTPS bağlantıları hata verebilir.
- Yalnızca ARM cihazlar (arm64-v8a, armeabi-v7a). En düşük Android 5.0. Her sürümde çalışma garantisi yoktur.

## APK indirme
`main` dalına her gönderimde GitHub Actions APK derler ve **Releases** bölümüne koyar.
Telefonların çoğu için `arm64-v8a`, emin değilseniz `universal` dosyasını seçin.
Hata ayıklama imzası her derlemede değişir; güncellemeden önce eski sürümü kaldırmanız gerekir (veriler silinir).

## Köken ve lisans
[ALEX5402/NewBlackbox](https://github.com/ALEX5402/NewBlackbox) (commit `89b5983`) temel alınmıştır. Lisans: [LICENSE](LICENSE).

Yapılan temizlik: kayıtları (logcat) harici sunucuya yükleyen kod, `inject.so` yükleyen kod ve Telegram iş akışı kaldırıldı.
Hazır ikili dosyalar (`libdobby.a`, `app/libs/*.aar`, `assets/*.jar`) üst projeden olduğu gibi alınmıştır ve incelenmemiştir.
