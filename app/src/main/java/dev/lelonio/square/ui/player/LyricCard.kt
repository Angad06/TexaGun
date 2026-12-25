package dev.lelonio.square.ui.player

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult

/**
 * Helpers for the lyric share-card studio under `sharecard/`.
 */
object LyricCard {

    /** Finds the hosting [android.app.Activity] from a Compose [Context], unwrapping wrappers. */
    fun findActivity(context: Context): android.app.Activity? {
        var current: Context? = context
        while (current is android.content.ContextWrapper) {
            if (current is android.app.Activity) return current
            current = current.baseContext
        }
        return null
    }

    /** Loads the artwork bitmap at high resolution for the share-card studio. */
    suspend fun loadArtwork(context: Context, url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(1080)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request) as? SuccessResult ?: return null
            result.drawable.toBitmap()
        }.getOrNull()
    }
}
