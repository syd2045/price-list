# Daftar Harga URL Wrapper

Wrapper Android native yang memuat **https://daftar-hargaa.pages.dev** langsung
dari URL (tanpa membundel aset web), dengan jembatan native untuk fitur yang
tidak didukung WebView.

- **Package / applicationId:** `com.price.wrap`
- **Nama aplikasi:** Daftar Harga
- **Versi:** 1.0.0 (versionCode 1)
- **minSdk:** 24 · **targetSdk / compileSdk:** 34
- **URL:** `https://daftar-hargaa.pages.dev`

## Struktur

```
app/src/main/
├── AndroidManifest.xml
├── java/com/price/wrap/
│   ├── MainActivity.java      # WebView memuat URL, progress bar, back handling
│   └── WebAppBridge.java      # Jembatan JS "AndroidDownloader"
├── assets/shell.js            # Shim: back, clipboard, unduhan blob, tile Update
└── res/                       # Icon dari REF, tema, FileProvider
keystore/release.keystore       # Keystore release (alias: pricewrap)
build.sh                       # Build APK release
apk_output/daftar-harga-url-release.apk
```

Proyek versi bundled (aset lokal di `assets/www`) disimpan di `PRICE-FIX/`.

## Fitur

- Web app Daftar Harga dimuat langsung dari URL.
- **Pencarian tabel** lewat tombol lup di header tabel; tombol **X** menutup
  dan mengosongkan pencarian (baris tabel difilter langsung).
- Tombol back Android mengikuti navigasi web app (dropdown/sheet/modal).
- Unduh PNG/PDF hasil export ke folder Downloads.
- Share PNG/PDF ke WhatsApp/aplikasi lain lewat share sheet Android.
- Clipboard fallback untuk halaman kalkulator.
- **Update Aplikasi** dari GitHub Release tag repo
  `syd2045/price-list`: cek versi terbaru, unduh asset APK, lalu buka installer.
- Jembatan native hanya aktif untuk halaman dari host `daftar-hargaa.pages.dev`.

`apk_output/` dan folder arsip `PRICE-FIX/` sudah masuk `.gitignore`.

## Build

```bash
bash build.sh          # build inkremental
bash build.sh clean    # build bersih dari nol
```

APK hasil build ada di `apk_output/daftar-harga-url-release.apk`.

## Signing

`build.sh` otomatis membuat `keystore/release.keystore` bila belum ada:

| Item       | Nilai             |
|------------|-------------------|
| Alias      | `pricewrap`       |
| Store pass | `pricewrap2026`   |
| Key pass   | `pricewrap2026`   |
| Validity   | 10.000 hari (RSA 2048) |

Konfigurasi signing ada di `app/build.gradle.kts`.

> **Penting:** jangan hapus `keystore/release.keystore`. Update aplikasi harus
> ditandatangani dengan kunci yang sama agar bisa dipasang menimpa versi lama.
