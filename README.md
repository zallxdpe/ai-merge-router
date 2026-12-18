# AI Merge Router

Satu aplikasi Android untuk memakai **banyak provider AI gratis** dari satu tempat.
Isi API key di formulir aman, atur urutan provider, lalu aplikasi otomatis pindah
(failover) ke provider berikutnya kalau provider aktif kena limit, kehabisan kuota,
atau error.

- **Paket:** `id.gantar.aimergerouter`
- **Label:** AI Merge
- **minSdk 24** (Android 7.0 / Android Go) · **targetSdk 34**
- **Bahasa UI:** Indonesia
- **APK:** satu APK universal, jalan di **armeabi-v7a dan arm64-v8a** (tanpa native lib yang mengunci satu ABI saja)

## Fitur utama

- **89 preset provider gratis** dimuat otomatis (snapshot data `awesome-free-ai-apis`).
  Tinggal isi API key dan atur urutan; tidak perlu bikin konfigurasi dari nol.
- **100 slot key manual** di atas 89 preset, untuk provider apa pun yang
  OpenAI-compatible atau Anthropic-compatible.
- **Router failover otomatis** dengan backoff bertingkat dan cooldown persisten.
- **Formulir API key terenkripsi** (Android Keystore AES-256-GCM). Key tidak pernah
  ditampilkan, tidak pernah ditulis ke log, dan tidak pernah dikirim ke luar selain
  ke provider yang kamu pilih.
- Tab **Chat**, **Provider**, **Gambar**, dan **Info**.

## Isi cepat

1. Pasang APK (`dist/app-release.apk`).
2. Buka tab **Provider**, isi API key salah satu provider gratis di formulir aman.
3. Aktifkan provider dan atur urutannya (drag / tombol naik-turun).
4. Balik ke tab **Chat** dan kirim pesan. Kalau provider pertama gagal, router
   pindah sendiri ke provider berikutnya.

Panduan lengkap: [`docs/cara-pakai.md`](docs/cara-pakai.md).
Cara build dari source: [`BUILD.md`](BUILD.md).

## Susunan repo

```
app/                      kode aplikasi (Kotlin + Jetpack Compose)
  src/main/assets/providers.json   89 preset provider
  src/main/java/...                router, vault, UI
keystore/release.keystore kunci release contoh (demo, boleh diganti)
docs/cara-pakai.md        panduan pemakaian
dist/                     APK release (di zip source)
BUILD.md                  cara build
```

## Catatan ABI

Aplikasi ini **tidak memuat kode native buatan sendiri** (HTTP stack memakai OkHttp
yang murni Java/Kotlin). Satu-satunya `.so` di dalam APK adalah
`libandroidx.graphics.path.so` milik AndroidX, dan itu ikut terpaket untuk
**kedua ABI** (`armeabi-v7a` + `arm64-v8a`). Jadi tidak ada APK yang terkunci di satu
arsitektur saja, dan perangkat lama maupun baru sama-sama bisa memasangnya.
