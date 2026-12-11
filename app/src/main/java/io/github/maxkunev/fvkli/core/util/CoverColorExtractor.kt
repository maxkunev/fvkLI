package io.github.maxkunev.fvkli.core.util

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import android.graphics.Color as AndroidColor

data class CoverGlowPalette(
    val color: Color,
    val isNeutralWhite: Boolean,
    val meshColors: List<Color>
) {
    companion object {
        val NeutralWhite = CoverGlowPalette(
            color = Color(0xFF5A6270),
            isNeutralWhite = true,
            meshColors = listOf(
                Color(0xFF474E5B),
                Color(0xFF0C0F14),
                Color(0xFF282E38),
                Color(0xFF727B8C)
            )
        )
    }
}

object CoverColorExtractor {

    private const val MAX_CACHE_ENTRIES = 64
    private const val TARGET_SIZE = 48
    private const val HUE_BUCKETS = 24

    private val cache: MutableMap<String, CoverGlowPalette> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CoverGlowPalette>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CoverGlowPalette>?): Boolean {
                return size > MAX_CACHE_ENTRIES
            }
        }
    )

    suspend fun extract(coverFile: File?): CoverGlowPalette {
        if (coverFile == null || !coverFile.exists()) return CoverGlowPalette.NeutralWhite

        val key = "${coverFile.absolutePath}:${coverFile.lastModified()}:${coverFile.length()}"
        cache[key]?.let { return it }

        val computed = withContext(Dispatchers.IO) {
            computeFromFile(coverFile)
        }
        cache[key] = computed
        return computed
    }
    fun getCached(coverFile: File?): CoverGlowPalette? {
        if (coverFile == null || !coverFile.exists()) return CoverGlowPalette.NeutralWhite
        val key = "${coverFile.absolutePath}:${coverFile.lastModified()}:${coverFile.length()}"
        return cache[key]
    }
    private fun computeFromFile(file: File): CoverGlowPalette {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val srcW = bounds.outWidth
            val srcH = bounds.outHeight
            if (srcW <= 0 || srcH <= 0) return CoverGlowPalette.NeutralWhite

            var sampleSize = 1
            while ((srcW / (sampleSize * 2)) >= TARGET_SIZE && (srcH / (sampleSize * 2)) >= TARGET_SIZE) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
            }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, opts)
                ?: return CoverGlowPalette.NeutralWhite

            try {
                val w = bitmap.width
                val h = bitmap.height
                val step = maxOf(1, minOf(w, h) / TARGET_SIZE)
                val hsv = FloatArray(3)

                val bucketCount = IntArray(HUE_BUCKETS)
                val bucketWeights = FloatArray(HUE_BUCKETS)
                val bucketSin = FloatArray(HUE_BUCKETS)
                val bucketCos = FloatArray(HUE_BUCKETS)
                val bucketSat = FloatArray(HUE_BUCKETS)
                val bucketVal = FloatArray(HUE_BUCKETS)

                var totalSamples = 0
                var colorfulSamples = 0
                var totalValueSum = 0f

                var y = 0
                while (y < h) {
                    var x = 0
                    while (x < w) {
                        val pixel = bitmap.getPixel(x, y)
                        AndroidColor.colorToHSV(pixel, hsv)
                        totalSamples++

                        val hue = hsv[0]
                        val sat = hsv[1]
                        val value = hsv[2]
                        totalValueSum += value

                        if (sat >= 0.18f && value >= 0.14f && !(value > 0.94f && sat < 0.24f)) {
                            colorfulSamples++
                            val bucket = ((hue / 360f) * HUE_BUCKETS).toInt().coerceIn(0, HUE_BUCKETS - 1)
                            val weight = sat * sat * (0.35f + 0.65f * value)
                            val rad = hue * (PI / 180.0)
                            bucketCount[bucket]++
                            bucketWeights[bucket] += weight
                            bucketSin[bucket] += (sin(rad) * weight).toFloat()
                            bucketCos[bucket] += (cos(rad) * weight).toFloat()
                            bucketSat[bucket] += sat * weight
                            bucketVal[bucket] += value * weight
                        }
                        x += step
                    }
                    y += step
                }

                if (totalSamples == 0 || colorfulSamples < totalSamples * 0.03f) {
                    return CoverGlowPalette.NeutralWhite
                }


                val avgCoverVal = (totalValueSum / totalSamples).coerceIn(0f, 1f)
                val mood = ((avgCoverVal - 0.07f) / 0.56f).coerceIn(0f, 1f)

                val smoothedScores = FloatArray(HUE_BUCKETS) { i ->
                    val prev = (i - 1 + HUE_BUCKETS) % HUE_BUCKETS
                    val next = (i + 1) % HUE_BUCKETS
                    bucketWeights[i] + 0.35f * (bucketWeights[prev] + bucketWeights[next])
                }

                val rankedBuckets = (0 until HUE_BUCKETS)
                    .filter { bucketWeights[it] > 0.001f }
                    .sortedByDescending { smoothedScores[it] }

                val selectedBuckets = mutableListOf<Int>()
                val minSecondaryPixels = maxOf(2, (totalSamples * 0.015f).toInt())

                for (bucket in rankedBuckets) {
                    if (selectedBuckets.size >= 3) break
                    val farEnough = selectedBuckets.all { chosen ->
                        val diff = abs(chosen - bucket)
                        min(diff, HUE_BUCKETS - diff) >= 3
                    }
                    if (!farEnough) continue

                    if (selectedBuckets.isEmpty() || bucketCount[bucket] >= minSecondaryPixels) {
                        selectedBuckets.add(bucket)
                    }
                }

                if (selectedBuckets.isEmpty()) {
                    return CoverGlowPalette.NeutralWhite
                }

                fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

                fun bucketStats(bucket: Int): Triple<Float, Float, Float> {
                    val wSum = bucketWeights[bucket].coerceAtLeast(1e-5f)
                    var avgHue = (atan2(
                        bucketSin[bucket].toDouble(),
                        bucketCos[bucket].toDouble()
                    ) * 180.0 / PI).toFloat()
                    if (avgHue < 0f) avgHue += 360f
                    return Triple(avgHue, bucketSat[bucket] / wSum, bucketVal[bucket] / wSum)
                }

                fun hsvColor(h: Float, s: Float, v: Float): Color {
                    val wrappedH = ((h % 360f) + 360f) % 360f
                    return Color(
                        AndroidColor.HSVToColor(
                            floatArrayOf(wrappedH, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
                        )
                    )
                }

                val (h0, s0, v0) = bucketStats(selectedBuckets[0])
                val satCap = lerp(0.68f, 0.80f, mood)
                val primarySat = s0.coerceIn(0.32f, satCap)
                val primaryVal = lerp(0.24f, 0.52f, mood).coerceAtMost((v0 * 0.82f + 0.14f).coerceAtLeast(0.24f))
                val primary = hsvColor(h0, primarySat, primaryVal)

                val deepHue = if (selectedBuckets.size >= 2) {
                    bucketStats(selectedBuckets[1]).first
                } else {
                    h0 - 20f
                }
                val deep = hsvColor(deepHue, (primarySat * 0.92f).coerceIn(0.26f, 0.72f), lerp(0.06f, 0.14f, mood))

                val secondary = if (selectedBuckets.size >= 2) {
                    val (h1, s1, v1) = bucketStats(selectedBuckets[1])
                    val secVal = lerp(0.17f, 0.40f, mood).coerceAtMost((v1 * 0.78f + 0.12f).coerceAtLeast(0.17f))
                    hsvColor(h1, s1.coerceIn(0.28f, satCap * 0.92f), secVal)
                } else {
                    hsvColor(h0 + 30f, (primarySat * 0.86f).coerceIn(0.28f, 0.72f), lerp(0.18f, 0.38f, mood))
                }

                val highlight = if (selectedBuckets.size >= 3) {
                    val (h2, s2, v2) = bucketStats(selectedBuckets[2])
                    val hiVal = lerp(0.34f, 0.64f, mood).coerceAtMost((v2 * 0.88f + 0.16f).coerceAtLeast(0.34f))
                    hsvColor(h2, s2.coerceIn(0.28f, satCap * 0.88f), hiVal)
                } else {
                    hsvColor(h0 - 18f, (primarySat * 0.74f).coerceIn(0.24f, 0.66f), lerp(0.35f, 0.62f, mood))
                }

                CoverGlowPalette(
                    color = primary,
                    isNeutralWhite = false,
                    meshColors = listOf(primary, deep, secondary, highlight)
                )
            } finally {
                bitmap.recycle()
            }
        }.getOrDefault(CoverGlowPalette.NeutralWhite)
    }
}