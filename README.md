# KubiMikhmon Android

Starter aplikasi Android native untuk Mikhmon KUBINETWORK.

## Teknologi

- Kotlin
- Jetpack Compose
- Retrofit + OkHttp
- Jetpack DataStore
- API Mikhmon pada `https://app.kubi.web.id/mobile-api/`

## Fitur awal

- Login memakai token Mobile API.
- Token tersimpan di DataStore dan tidak disimpan sebagai password MikroTik.
- Dashboard RouterOS.
- Daftar tagihan PPPoE.
- Tombol buka struk elektronik melalui browser/Custom Tab.
- Kirim tagihan ke WhatsApp dengan link struk elektronik otomatis.
- Pencarian pelanggan dan filter status tagihan.
- Ringkasan jumlah total, belum bayar, dan lunas di dashboard.
- Bagikan tagihan, salin link struk, dan telepon pelanggan dari kartu tagihan.
- Pemilihan router setelah login jika akun memiliki beberapa router.
- Konfirmasi pembayaran PPPoE melalui Mobile API dengan pilihan metode pembayaran.
- Isolir dan pulihkan pelanggan PPPoE melalui Mobile API dengan dialog konfirmasi.
- Edit data pelanggan PPPoE dari Android.
- Tombol coba lagi langsung pada pesan error koneksi/API.
- Informasi status billing, koneksi online/offline, dan metode pembayaran terakhir.
- Filter tagihan berdasarkan status ditunda, cuti, dan belum diatur.
- Logout dan refresh data.

## Versi pengembangan 1.1.0

- Menambahkan nomor telepon pelanggan dari field `customer_phone` atau `phone`.
- Menormalkan nomor Indonesia `08...` menjadi `628...`.
- Membuka WhatsApp melalui `api.whatsapp.com` agar aplikasi utama tetap aman.
- Jika WhatsApp tidak tersedia, pengguna mendapat notifikasi yang jelas.

## Menjalankan

1. Buka folder `KubiMikhmonAndroid` dengan Android Studio.
2. Tunggu Gradle Sync selesai.
3. Jalankan pada emulator atau perangkat Android.
4. Pastikan `mobile-api/index.php` di hosting dapat diakses melalui HTTPS.

Jika alamat API berbeda, gunakan parameter build:

```bash
gradle :app:assembleDebug -PAPI_BASE_URL=https://contoh.domain/mobile-api/
```

Setiap push ke branch `main` juga menjalankan GitHub Actions dan menghasilkan artifact APK Debug bernama `KubiMikhmon-debug-apk`.
