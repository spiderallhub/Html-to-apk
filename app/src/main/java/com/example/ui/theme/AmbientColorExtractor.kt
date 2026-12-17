package com.example.ui.theme

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

data class AmbientPalette(
    val primary: Color = DefaultAmbientPrimary,
    val secondary: Color = DefaultAmbientSecondary,
)

/**
 * Extracts rich deep artwork tones (Apple Music Now Playing style) while keeping contrast
 * high enough for crisp white lyrics and controls.
 */
object AmbientColorExtractor {
    suspend fun extract(bitmap: Bitmap): AmbientPalette = withContext(Dispatchers.Default) {
        val scaled = Bitmap.createScaledBitmap(bitmap, 18, 18, true)
        val pixels = IntArray(18 * 18)
        scaled.getPixels(pixels, 0, 18, 0, 0, 18, 18)
        if (scaled !== bitmap) {
            scaled.recycle()
        }

        val buckets = HashMap<Int, Int>(64)
        val hsl = FloatArray(3)
        var bestPrimaryArgb: Int? = null
        var bestPrimaryScore = -1f
        var bestSecondaryArgb: Int? = null
        var bestSecondaryScore = -1f

        for (pixel in pixels) {
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 180) continue
            ColorUtils.colorToHSL(pixel, hsl)
            val sat = hsl[1]
            val light = hsl[2]
            if (light < 0.12f || light > 0.88f) continue

            val qHue = ((hsl[0] / 15f).toInt().coerceIn(0, 23))
            val qSat = ((sat * 4f).toInt().coerceIn(0, 3))
            val key = (qHue shl 4) or qSat
            val count = (buckets[key] ?: 0) + 1
            buckets[key] = count

            val score = count * (0.4f + sat * 1.4f) * (1f - kotlin.math.abs(light - 0.5f))
            if (score > bestPrimaryScore) {
                bestPrimaryScore = score
                bestPrimaryArgb = pixel
            }
        }

        val primaryColor = bestPrimaryArgb?.let {
            val extracted = clampAmbientColor(it, 0.18f, 0.34f)
            androidx.compose.ui.graphics.lerp(extracted, DefaultAmbientPrimary, 0.25f)
        } ?: DefaultAmbientPrimary

        val primaryHsl = FloatArray(3)
        ColorUtils.colorToHSL(primaryColor.toArgb(), primaryHsl)
        for (pixel in pixels) {
            val alpha = (pixel ushr 24) and 0xFF
            if (alpha < 180) continue
            ColorUtils.colorToHSL(pixel, hsl)
            if (hsl[2] < 0.12f || hsl[2] > 0.88f) continue
            val hueDist = kotlin.math.abs(hsl[0] - primaryHsl[0]).let { minOf(it, 360f - it) }
            if (hueDist < 32f) continue
            val score = (0.3f + hsl[1] * 1.5f) * (hueDist / 180f)
            if (score > bestSecondaryScore) {
                bestSecondaryScore = score
                bestSecondaryArgb = pixel
            }
        }

        val secondaryColor = bestSecondaryArgb?.let {
            val extracted = clampAmbientColor(it, 0.10f, 0.24f)
            androidx.compose.ui.graphics.lerp(extracted, DefaultAmbientSecondary, 0.30f)
        } ?: DefaultAmbientSecondary

        AmbientPalette(primary = primaryColor, secondary = secondaryColor)
    }

    private fun clampAmbientColor(argb: Int, minLightness: Float, maxLightness: Float): Color {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(argb, hsl)
        hsl[1] = max(hsl[1], 0.42f).coerceAtMost(0.88f)
        hsl[2] = hsl[2].coerceIn(minLightness, maxLightness)
        return Color(ColorUtils.HSLToColor(hsl))
    }
}
