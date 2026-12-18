package com.kite.mnewapi.ui.motion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.kite.mnewapi.R
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

internal class LogoStrokeField(
    val radius: FloatArray,
    val angle: FloatArray,
) {
    fun texture(): Bitmap {
        val texture = Bitmap.createBitmap(radius.size, 1, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(radius.size) { index ->
            val red = (radius[index].coerceIn(0f, 1f) * 255f).toInt()
            val green = (angle[index].coerceIn(0f, 1f) * 255f).toInt()
            (0xFF shl 24) or (red shl 16) or (green shl 8)
        }
        texture.setPixels(pixels, 0, radius.size, 0, 0, radius.size, 1)
        return texture
    }

    companion object {
        private const val BUCKETS = 360

        fun load(context: Context): LogoStrokeField {
            val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.ink_logo)
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val sum = FloatArray(BUCKETS)
            val count = IntArray(BUCKETS)
            var y = 0
            while (y < height) {
                var x = 0
                while (x < width) {
                    if ((pixels[y * width + x] ushr 24) > 48) {
                        val dx = x / width.toFloat() - 0.5f
                        val dy = y / height.toFloat() - 0.5f
                        val bucket = (((atan2(dy, dx) + PI.toFloat()) / (2f * PI.toFloat())) * BUCKETS)
                            .toInt()
                            .mod(BUCKETS)
                        sum[bucket] += hypot(dx, dy)
                        count[bucket] += 1
                    }
                    x += 2
                }
                y += 2
            }
            bitmap.recycle()
            val radius = FloatArray(BUCKETS)
            val angle = FloatArray(BUCKETS)
            for (index in 0 until BUCKETS) {
                if (count[index] == 0) continue
                radius[index] = sum[index] / count[index]
                angle[index] = (index + 0.5f) / BUCKETS
            }
            for (index in 0 until BUCKETS) {
                if (count[index] > 0) continue
                var distance = 1
                var donor = -1
                while (distance < BUCKETS) {
                    val previous = (index - distance).mod(BUCKETS)
                    val next = (index + distance).mod(BUCKETS)
                    when {
                        count[previous] > 0 -> {
                            donor = previous
                            break
                        }
                        count[next] > 0 -> {
                            donor = next
                            break
                        }
                    }
                    distance++
                }
                if (donor >= 0) {
                    radius[index] = radius[donor]
                    angle[index] = angle[donor]
                }
            }
            return LogoStrokeField(radius, angle)
        }
    }
}
