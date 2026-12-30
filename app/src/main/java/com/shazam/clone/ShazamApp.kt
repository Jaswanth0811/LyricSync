package com.shazam.clone

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.shazam.clone.data.NetworkClient
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Configures a global Coil ImageLoader with:
 * - Proper `User-Agent` header so Wikimedia/Wikipedia (`upload.wikimedia.org` / `thumb.wikimedia.org`)
 *   serves artist & member photos instead of returning HTTP 403 Forbidden.
 * - Memory (25% heap) + Disk (64 MB) caches so preloaded portraits & gallery images render instantly.
 */
class ShazamApp : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader {
        val imageHttp = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", NetworkClient.USER_AGENT)
                    .header("Accept", "image/webp,image/avif,image/apng,image/*,*/*;q=0.8")
                    .build()
                chain.proceed(req)
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(imageHttp)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(180)
            .build()
    }
}
