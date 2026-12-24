package com.arc.app.core.image

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import okio.Path.Companion.toOkioPath

/**
 * One loader for the process. Coil decodes to the size on screen, so a 40 dp avatar costs about
 * 60 KB on a 3x screen whatever the size of the upload, and 16 MB holds more than 250 of them.
 */
internal fun arcImageLoader(context: PlatformContext): ImageLoader =
    ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizeBytes(MEMORY_CACHE_BYTES).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("avatars").toOkioPath())
                .maxSizeBytes(DISK_CACHE_BYTES)
                .build()
        }
        .build()

private const val MEMORY_CACHE_BYTES = 16L * 1024 * 1024
private const val DISK_CACHE_BYTES = 32L * 1024 * 1024
