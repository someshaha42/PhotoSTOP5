package com.example.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Supported height-field profiles for the shared CPU-only Raised Emboss engine.
 * Strictly limited to CONVEX, PILLOW, and SMOOTH.
 */
@Serializable
enum class EmbossModel(val label: String) {
    CONVEX("Convex"),
    PILLOW("Pillow"),
    SMOOTH("Smooth")
}

@Serializable
data class EmbossConfig(
    val model: EmbossModel = EmbossModel.CONVEX,
    val elevation: Float = 24f,
    val inflation: Float = 0.65f,
    val transitionWidthPx: Float = 24f,
    val edgeSmoothness: Float = 0.5f,
    val reliefStrength: Float = 0.65f,
    val lightX: Float = -0.5f,
    val lightY: Float = -0.5f,
    val lightZ: Float = 1f
) {
    fun validated(): EmbossConfig = copy(
        elevation = elevation.coerceIn(0f, 256f),
        inflation = inflation.coerceIn(0f, 1f),
        transitionWidthPx = transitionWidthPx.coerceAtLeast(1f),
        edgeSmoothness = edgeSmoothness.coerceIn(0f, 1f),
        reliefStrength = reliefStrength.coerceIn(0f, 1f)
    )
}

data class EmbossResult(
    val heightMap: FloatArray,
    val shadingOverlay: Bitmap,
    val width: Int,
    val height: Int
)

/**
 * Shared CPU-only Height-Field Raised Emboss Engine.
 * - Uses Kotlin + Android Bitmap APIs exclusively (zero GPU shaders / OpenGL / Vulkan / RenderScript).
 * - Never mutates the source Bitmap; generates highlight/shadow on a separate transparent ARGB_8888 overlay.
 * - Supports caching of the inside distance transform and height map so lighting/strength tweaks stay fast.
 */
object CpuEmbossEngine {

    private const val INF = 1.0e20f
    private const val SQRT2 = 1.41421356f
    private const val MAX_CACHE_ENTRIES = 6

    private data class DistanceCacheKey(
        val width: Int,
        val height: Int,
        val alphaHash: Long
    )

    private data class HeightCacheKey(
        val distanceKey: DistanceCacheKey,
        val model: EmbossModel,
        val elevationQ: Int,
        val inflationQ: Int,
        val transitionQ: Int,
        val smoothnessQ: Int
    )

    private val cacheLock = Any()
    private val distanceCache = object : LinkedHashMap<DistanceCacheKey, FloatArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<DistanceCacheKey, FloatArray>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val heightCache = object : LinkedHashMap<HeightCacheKey, FloatArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<HeightCacheKey, FloatArray>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    fun clearCache() {
        synchronized(cacheLock) {
            distanceCache.clear()
            heightCache.clear()
        }
    }

    private fun smoothStep(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    internal fun profile(
        tInput: Float,
        config: EmbossConfig
    ): Float {
        val t = tInput.coerceIn(0f, 1f)
        val softness = config.edgeSmoothness

        // Sharper profile when softness is low; smoother when high.
        val shaped = if (softness >= 0.999f) {
            smoothStep(t)
        } else {
            val exponent = 1.0f + (1.0f - softness) * 3.0f
            t.pow(exponent)
        }

        return when (config.model) {
            EmbossModel.CONVEX -> {
                // Smooth rise from boundary toward the interior.
                sin((shaped * PI.toFloat()) / 2f)
            }

            EmbossModel.PILLOW -> {
                // Rounded, fuller interior profile.
                val fullness = 0.5f + config.inflation * 1.5f
                1f - (1f - shaped).pow(fullness)
            }

            EmbossModel.SMOOTH -> {
                smoothStep(shaped)
            }
        }.coerceIn(0f, 1f)
    }

    private fun computeAlphaSignature(pixels: IntArray): Long {
        var h = 1125899906842597L
        val step = max(1, pixels.size / 4096)
        var i = 0
        while (i < pixels.size) {
            val a = pixels[i] ushr 24
            h = 31L * h + a
            i += step
        }
        h = 31L * h + pixels.size
        return h
    }

    /**
     * Approximate inside distance transform using 8-neighbour chamfer weights.
     * O(width * height), two passes.
     */
    private fun insideDistance(
        pixels: IntArray,
        width: Int,
        height: Int
    ): FloatArray {
        val size = width * height
        val dist = FloatArray(size) { INF }

        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val i = rowOff + x
                if ((pixels[i] ushr 24) == 0) continue

                val isBoundary =
                    x == 0 || y == 0 || x == width - 1 || y == height - 1 ||
                        (pixels[i - 1] ushr 24) == 0 ||
                        (pixels[i + 1] ushr 24) == 0 ||
                        (pixels[i - width] ushr 24) == 0 ||
                        (pixels[i + width] ushr 24) == 0

                if (isBoundary) dist[i] = 0.5f
            }
        }

        // Forward pass
        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val i = rowOff + x
                if ((pixels[i] ushr 24) == 0) continue

                var d = dist[i]
                if (x > 0) d = min(d, dist[i - 1] + 1f)
                if (y > 0) d = min(d, dist[i - width] + 1f)
                if (x > 0 && y > 0) d = min(d, dist[i - width - 1] + SQRT2)
                if (x < width - 1 && y > 0) d = min(d, dist[i - width + 1] + SQRT2)
                dist[i] = d
            }
        }

        // Backward pass
        for (y in height - 1 downTo 0) {
            val rowOff = y * width
            for (x in width - 1 downTo 0) {
                val i = rowOff + x
                if ((pixels[i] ushr 24) == 0) continue

                var d = dist[i]
                if (x < width - 1) d = min(d, dist[i + 1] + 1f)
                if (y < height - 1) d = min(d, dist[i + width] + 1f)
                if (x < width - 1 && y < height - 1) d = min(d, dist[i + width + 1] + SQRT2)
                if (x > 0 && y < height - 1) d = min(d, dist[i + width - 1] + SQRT2)
                dist[i] = d
            }
        }

        return dist
    }

    /**
     * Core CPU height-field renderer.
     * Never mutates [source]; returns a separate ARGB_8888 shading overlay and height map.
     */
    fun render(
        source: Bitmap,
        rawConfig: EmbossConfig
    ): EmbossResult {
        require(!source.isRecycled) { "Source bitmap is recycled." }

        val config = rawConfig.validated()
        val width = source.width
        val height = source.height
        require(width >= 3 && height >= 3) {
            "Emboss processing requires a bitmap at least 3x3."
        }

        val size = width * height
        val sourcePixels = IntArray(size)
        source.getPixels(sourcePixels, 0, width, 0, 0, width, height)

        val alphaHash = computeAlphaSignature(sourcePixels)
        val distKey = DistanceCacheKey(width, height, alphaHash)
        val distance = synchronized(cacheLock) { distanceCache[distKey] }
            ?: insideDistance(sourcePixels, width, height).also { computed ->
                synchronized(cacheLock) { distanceCache[distKey] = computed }
            }

        val heightKey = HeightCacheKey(
            distanceKey = distKey,
            model = config.model,
            elevationQ = (config.elevation * 10f).roundToInt(),
            inflationQ = (config.inflation * 100f).roundToInt(),
            transitionQ = (config.transitionWidthPx * 10f).roundToInt(),
            smoothnessQ = (config.edgeSmoothness * 100f).roundToInt()
        )
        val heightMap = synchronized(cacheLock) { heightCache[heightKey] }
            ?: FloatArray(size).also { map ->
                val transitionWidth = config.transitionWidthPx
                val amplitude = config.elevation * (0.25f + 0.75f * config.inflation)
                for (i in 0 until size) {
                    val alpha = sourcePixels[i] ushr 24
                    if (alpha == 0) continue
                    val t = (distance[i] / transitionWidth).coerceIn(0f, 1f)
                    map[i] = profile(t, config) * amplitude
                }
                synchronized(cacheLock) { heightCache[heightKey] = map }
            }

        val overlayPixels = IntArray(size)

        if (config.reliefStrength > 0.001f && config.elevation > 0.001f) {
            // Normalize the light vector.
            var lx = config.lightX
            var ly = config.lightY
            var lz = config.lightZ
            val lightLength = sqrt(lx * lx + ly * ly + lz * lz).coerceAtLeast(1e-6f)
            lx /= lightLength
            ly /= lightLength
            lz /= lightLength

            val gradientScale = 1.0f

            for (y in 0 until height) {
                val rowOff = y * width
                val upOff = max(0, y - 1) * width
                val downOff = min(height - 1, y + 1) * width
                for (x in 0 until width) {
                    val i = rowOff + x
                    val sourceAlpha = sourcePixels[i] ushr 24
                    if (sourceAlpha == 0) continue

                    val left = heightMap[rowOff + max(0, x - 1)]
                    val right = heightMap[rowOff + min(width - 1, x + 1)]
                    val up = heightMap[upOff + x]
                    val down = heightMap[downOff + x]

                    val dx = (right - left) * 0.5f * gradientScale
                    val dy = (down - up) * 0.5f * gradientScale

                    var nx = -dx
                    var ny = -dy
                    var nz = 1f

                    val normalLength = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
                    nx /= normalLength
                    ny /= normalLength
                    nz /= normalLength

                    val dot = (nx * lx + ny * ly + nz * lz).coerceIn(-1f, 1f)
                    val amount = (abs(dot) * config.reliefStrength).coerceIn(0f, 1f)
                    val overlayAlpha = (amount * sourceAlpha).roundToInt().coerceIn(0, 255)
                    val overlayRgb = if (dot >= 0f) 0x00FFFFFF else 0x00000000

                    overlayPixels[i] = (overlayAlpha shl 24) or overlayRgb
                }
            }
        }

        val overlay = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        overlay.setPixels(overlayPixels, 0, width, 0, 0, width, height)

        return EmbossResult(
            heightMap = heightMap,
            shadingOverlay = overlay,
            width = width,
            height = height
        )
    }

    /**
     * Generates a shading overlay scaled for preview or full-resolution export while preserving
     * identical height-profile mathematics. Never mutates [source].
     */
    fun renderOverlayScaled(
        source: Bitmap,
        rawConfig: EmbossConfig,
        maxProcessingDim: Int = 512
    ): Bitmap? {
        if (source.isRecycled || source.width < 3 || source.height < 3) return null
        val config = rawConfig.validated()
        if (config.reliefStrength <= 0.001f || config.elevation <= 0.001f) return null

        val maxSide = max(source.width, source.height)
        val safeCap = maxProcessingDim.coerceAtLeast(64)
        return if (maxSide <= safeCap) {
            render(source, config).shadingOverlay
        } else {
            val scale = safeCap.toFloat() / maxSide.toFloat()
            val pw = (source.width * scale).roundToInt().coerceAtLeast(3)
            val ph = (source.height * scale).roundToInt().coerceAtLeast(3)
            val proxy = Bitmap.createScaledBitmap(source, pw, ph, true)
            val scaledCfg = config.copy(
                elevation = (config.elevation * scale).coerceIn(0f, 256f),
                transitionWidthPx = (config.transitionWidthPx * scale).coerceAtLeast(1f)
            )
            val result = render(proxy, scaledCfg)
            if (proxy !== source) proxy.recycle()
            val fullOverlay = Bitmap.createScaledBitmap(result.shadingOverlay, source.width, source.height, true)
            if (fullOverlay !== result.shadingOverlay) result.shadingOverlay.recycle()
            fullOverlay
        }
    }

    /**
     * Non-destructive alpha composite: creates a NEW ARGB_8888 Bitmap with [overlay] composited
     * inside [source]'s alpha silhouette. Original [source] pixel memory remains untouched.
     */
    fun compositeEmbossOverlay(
        source: Bitmap,
        overlay: Bitmap
    ): Bitmap {
        require(source.width == overlay.width && source.height == overlay.height) {
            "Source and overlay dimensions must match."
        }

        val width = source.width
        val height = source.height
        val size = width * height

        val src = IntArray(size)
        val ov = IntArray(size)
        val out = IntArray(size)

        source.getPixels(src, 0, width, 0, 0, width, height)
        overlay.getPixels(ov, 0, width, 0, 0, width, height)

        for (i in 0 until size) {
            val s = src[i]
            val o = ov[i]

            val sa = (s ushr 24) and 0xFF
            val oa = (o ushr 24) and 0xFF

            if (sa == 0 || oa == 0) {
                out[i] = s
                continue
            }

            val a = oa / 255f

            val sr = (s ushr 16) and 0xFF
            val sg = (s ushr 8) and 0xFF
            val sb = s and 0xFF

            val or = (o ushr 16) and 0xFF
            val og = (o ushr 8) and 0xFF
            val ob = o and 0xFF

            val r = (sr * (1f - a) + or * a).roundToInt().coerceIn(0, 255)
            val g = (sg * (1f - a) + og * a).roundToInt().coerceIn(0, 255)
            val b = (sb * (1f - a) + ob * a).roundToInt().coerceIn(0, 255)

            // Preserve the source alpha.
            out[i] = (sa shl 24) or (r shl 16) or (g shl 8) or b
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, width, 0, 0, width, height)
        }
    }

    /**
     * Convenience helper that renders the shading overlay on CPU and draws it strictly over
     * [source] onto a new bitmap without mutating [source].
     */
    fun renderAndComposite(
        source: Bitmap,
        rawConfig: EmbossConfig,
        maxProcessingDim: Int = 512
    ): Bitmap {
        val overlay = renderOverlayScaled(source, rawConfig, maxProcessingDim)
            ?: return source.copy(Bitmap.Config.ARGB_8888, false)
        return try {
            if (overlay.width == source.width && overlay.height == source.height) {
                compositeEmbossOverlay(source, overlay)
            } else {
                val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(out)
                val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                c.drawBitmap(source, 0f, 0f, p)
                c.drawBitmap(overlay, null, Rect(0, 0, source.width, source.height), p)
                out
            }
        } finally {
            overlay.recycle()
        }
    }
}
