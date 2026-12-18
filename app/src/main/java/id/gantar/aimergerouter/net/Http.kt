package id.gantar.aimergerouter.net

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Satu OkHttpClient untuk seluruh aplikasi.
 *
 * PENTING soal keamanan: tidak ada HttpLoggingInterceptor di sini, dan tidak boleh
 * ditambahkan. Header Authorization / x-api-key tidak pernah ditulis ke Logcat.
 */
object Http {

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            // timeout per-read: cukup panjang untuk streaming SSE, cukup pendek untuk failover cepat
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
