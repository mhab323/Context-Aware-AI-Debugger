package com.aidebugger.sdk.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream

/**
 * Reads an image the user picked from the gallery, downscales it, and returns a
 * JPEG re-encoded as base64 (no `data:` prefix). Kept small so the report stays
 * comfortably under the backend's request-size limit.
 */
internal object ImageEncoder {

    private const val TAG = "AIDebugger"
    private const val MAX_DIMENSION = 1024
    private const val JPEG_QUALITY = 80

    fun encode(resolver: ContentResolver, uri: Uri): String? {
        return try {
            val bitmap = decodeDownscaled(resolver, uri) ?: return null
            val bytes = ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.toByteArray()
            }
            bitmap.recycle()
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (t: Throwable) {
            Log.w(TAG, "Could not encode picked image", t)
            null
        }
    }

    private fun decodeDownscaled(resolver: ContentResolver, uri: Uri): Bitmap? {
        // First pass: read only the bounds to compute a sample size.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        while (largest / sample > MAX_DIMENSION) sample *= 2

        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }
}
