package com.example

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.di.TalatioAppContainer
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TalatioApplication : Application(), ImageLoaderFactory {
    lateinit var container: TalatioAppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(this)
        }
        container = TalatioAppContainer(this)
        appScope.launch {
            container.repository.initialize()
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient { container.publicOkHttpClient }
            .dispatcher(Dispatchers.IO)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("talatio_image_cache"))
                    .maxSizeBytes(com.example.domain.model.TalatioConstants.DEFAULT_LOGO_CACHE_BUDGET_MB * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .build()
    }
}
