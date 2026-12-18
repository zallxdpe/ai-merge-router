package id.gantar.aimergerouter

import android.app.Application
import id.gantar.aimergerouter.data.ProviderRepository

class App : Application() {
    val repo: ProviderRepository by lazy { ProviderRepository.get(this) }

    override fun onCreate() {
        super.onCreate()
        // Muat preset + key + urutan provider lebih awal supaya tab pertama sudah siap.
        repo
    }
}
