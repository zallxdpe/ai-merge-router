# BUILD.md — Cara build AI Merge Router

## 1. Kebutuhan

| Alat | Versi yang dipakai |
|------|--------------------|
| JDK  | 17 (`/usr/lib/jvm/java-17-openjdk-amd64`) |
| Gradle | 8.7 (`/opt/gradle/gradle-8.7`) |
| Android SDK | build-tools 34.0.0, platform android-34 (`/opt/android-sdk`) |
| Android Gradle Plugin | 8.5.2 |
| Kotlin | 2.0.21 + Compose Compiler plugin |

Pastikan `local.properties` menunjuk ke SDK:

```properties
sdk.dir=/opt/android-sdk
```

(Atau buka proyek di Android Studio; Studio akan mengisi ini sendiri.)

## 2. Build lewat Android Studio

1. **File > Open**, pilih folder `ai-merge-router` (bukan folder `app/`).
2. Tunggu Gradle sync selesai.
3. Untuk APK debug: **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. Untuk APK rilis bertanda tangan: pilih varian `release` di panel Build Variants,
   lalu **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
5. APK muncul di `app/build/outputs/apk/`.

## 3. Build lewat command line (Gradle wrapper)

```bash
# APK debug
./gradlew assembleDebug

# APK release (bertanda tangan dengan keystore/release.keystore)
./gradlew assembleRelease

# Keduanya sekaligus
./gradlew assembleRelease assembleDebug
```

Hasil build:

```
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk
```

> **Penting:** jangan menambahkan task `clean` di belakang perintah build. Menjalankan
> `clean` bersama `assembleRelease` pernah menghapus output APK yang sudah jadi.
> Kalau memang perlu bersih-bersih, jalankan `./gradlew clean` terpisah dan build ulang
> sesudahnya.

## 4. Build di lingkungan headless (CI / sandbox)

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/gradle/gradle-8.7/bin:$PATH

nohup gradle assembleRelease assembleDebug > build.log 2>&1 &
tail -f build.log     # tunggu sampai muncul "BUILD SUCCESSFUL"
```

Catatan: langkah `minifyReleaseWithR8` paling berat dan butuh memori. Kalau proses
Gradle daemon mati di tengah R8, cukup jalankan ulang build (hasil task lain sudah
tersimpan di cache).

## 5. Penandatanganan (signing)

Konfigurasi release memakai kunci demo yang ikut di repo:

```kotlin
signingConfigs {
    create("release") {
        storeFile = file("../keystore/release.keystore")
        storePassword = "aimerge2026"
        keyAlias = "aimerge"
        keyPassword = "aimerge2026"
    }
}
```

Kunci ini sengaja disertakan supaya rebuild tetap kompatibel untuk upgrade. Ganti
dengan kunci milikmu sendiri sebelum publikasi ke Play Store.

Membuat keystore baru:

```bash
keytool -genkeypair -v -keystore keystore/release.keystore \
  -alias aimerge -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass aimerge2026 -keypass aimerge2026
```

## 6. Verifikasi APK

```bash
# Cek ABI / native lib yang ikut terpaket
unzip -l app/build/outputs/apk/release/app-release.apk | grep lib/

# Cek package, minSdk, targetSdk, native-code
/opt/android-sdk/build-tools/34.0.0/aapt2 dump badging \
  app/build/outputs/apk/release/app-release.apk
```

Output yang diharapkan berisi `sdkVersion:'24'`, `targetSdkVersion:'34'`, dan
`native-code: 'arm64-v8a' 'armeabi-v7a'` (kedua ABI, jadi satu APK jalan di semua).
