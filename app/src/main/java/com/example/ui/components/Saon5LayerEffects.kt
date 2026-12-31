package com.example.ui.components

import android.graphics.BlurMaskFilter
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.example.core.model.EffectPlacement
import com.example.core.model.EraserMaskData
import com.example.core.model.LayerMaskData
import com.example.core.model.LayerShadowBundle
import com.example.core.model.MaskStroke
import com.example.core.model.StrokeCornerStyle
import com.example.features.editor.LayerEraserMaskRenderer
import com.example.features.editor.LayerMaskRenderer

/**
 * Applies saon5's Shadow / Border / Stroke effects, shape Mask, and Mask-brush erase cutouts
 * directly around any Compose layer node.
 */
fun Modifier.saon5LayerEffects(
    mask: LayerMaskData,
    shadowEffects: LayerShadowBundle,
    eraserMask: EraserMaskData,
    activeEraseStroke: MaskStroke? = null
): Modifier {
    val hasAnyEffect = shadowEffects.shadow.enabled ||
        shadowEffects.border.enabled ||
        shadowEffects.stroke.enabled ||
        mask.hasActiveMasks() ||
        LayerEraserMaskRenderer.hasBrushStrokes(eraserMask, activeEraseStroke)
    if (!hasAnyEffect) return this

    return this.drawWithContent {
        val pxUnit = 0.45f * density
        val sh = shadowEffects.shadow
        val bd = shadowEffects.border
        val st = shadowEffects.stroke

        // 1. Outside / Center Shadow drawn behind layer content
        if (sh.enabled && sh.alpha > 0.005f && sh.placement != EffectPlacement.INSIDE) {
            drawIntoCanvas { canvas ->
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    val baseColor = sh.colorArgb.toInt()
                    val a = (sh.alpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
                    color = AndroidColor.argb(
                        a,
                        AndroidColor.red(baseColor),
                        AndroidColor.green(baseColor),
                        AndroidColor.blue(baseColor)
                    )
                    style = AndroidPaint.Style.FILL
                    val blurPx = (sh.size * 0.55f * density).coerceAtLeast(0f)
                    if (blurPx > 0.5f) {
                        runCatching {
                            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                        }
                    }
                }
                val dx = if (sh.placement == EffectPlacement.OUTSIDE) sh.offsetX * pxUnit else sh.offsetX * pxUnit * 0.35f
                val dy = if (sh.placement == EffectPlacement.OUTSIDE) sh.offsetY * pxUnit else sh.offsetY * pxUnit * 0.35f
                val expand = if (sh.placement == EffectPlacement.CENTER) sh.size * 0.12f * density else 0f
                canvas.nativeCanvas.drawRect(
                    -expand + dx,
                    -expand + dy,
                    size.width + expand + dx,
                    size.height + expand + dy,
                    paint
                )
            }
        }

        // 2. Main layer content (shape mask + mask brush erase cutouts)
        val hasShapeMask = mask.hasActiveMasks()
        val hasBrushErase = LayerEraserMaskRenderer.hasBrushStrokes(eraserMask, activeEraseStroke)
        if (hasShapeMask || hasBrushErase) {
            drawIntoCanvas { canvas ->
                val drawInner: () -> Unit = {
                    if (hasBrushErase) {
                        LayerEraserMaskRenderer.drawErasedContent(
                            canvas = canvas.nativeCanvas,
                            width = size.width,
                            height = size.height,
                            eraserMask = eraserMask,
                            activeStroke = activeEraseStroke,
                            density = density,
                            drawLayerContent = { drawContent() }
                        )
                    } else {
                        drawContent()
                    }
                }
                if (hasShapeMask) {
                    LayerMaskRenderer.drawMaskedContent(
                        canvas = canvas.nativeCanvas,
                        width = size.width,
                        height = size.height,
                        mask = mask,
                        density = density,
                        drawLayerContent = drawInner
                    )
                } else {
                    drawInner()
                }
            }
        } else {
            drawContent()
        }

        // 3. Inside Shadow clipped inside layer bounds
        if (sh.enabled && sh.alpha > 0.005f && sh.placement == EffectPlacement.INSIDE) {
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                nc.clipRect(0f, 0f, size.width, size.height)
                val spread = (sh.size * 0.35f * density).coerceAtLeast(4f)
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    val baseColor = sh.colorArgb.toInt()
                    val a = (sh.alpha.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
                    color = AndroidColor.argb(
                        a,
                        AndroidColor.red(baseColor),
                        AndroidColor.green(baseColor),
                        AndroidColor.blue(baseColor)
                    )
                    style = AndroidPaint.Style.STROKE
                    strokeWidth = spread
                    val blurPx = (sh.size * 0.3f * density).coerceAtLeast(0f)
                    if (blurPx > 0.5f) {
                        runCatching {
                            maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                        }
                    }
                }
                val dx = sh.offsetX * pxUnit
                val dy = sh.offsetY * pxUnit
                nc.drawRect(
                    -spread * 0.5f + dx,
                    -spread * 0.5f + dy,
                    size.width + spread * 0.5f + dx,
                    size.height + spread * 0.5f + dy,
                    paint
                )
                nc.restore()
            }
        }

        // 4. Border effect
        if (bd.enabled && bd.size > 0.05f) {
            drawIntoCanvas { canvas ->
                val strokePx = bd.size * pxUnit
                val half = strokePx / 2f
                val inset = when (bd.placement) {
                    EffectPlacement.INSIDE -> half
                    EffectPlacement.CENTER -> 0f
                    EffectPlacement.OUTSIDE -> -half
                }
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = bd.colorArgb.toInt()
                    style = AndroidPaint.Style.STROKE
                    strokeWidth = strokePx
                    strokeJoin = AndroidPaint.Join.MITER
                }
                canvas.nativeCanvas.drawRect(
                    inset,
                    inset,
                    size.width - inset,
                    size.height - inset,
                    paint
                )
            }
        }

        // 5. Stroke effect with corner join (Miter / Round / Bevel)
        if (st.enabled && st.size > 0.05f) {
            drawIntoCanvas { canvas ->
                val strokePx = st.size * pxUnit
                val half = strokePx / 2f
                val inset = when (st.placement) {
                    EffectPlacement.INSIDE -> half
                    EffectPlacement.CENTER -> 0f
                    EffectPlacement.OUTSIDE -> -half
                }
                val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = st.colorArgb.toInt()
                    style = AndroidPaint.Style.STROKE
                    strokeWidth = strokePx
                    strokeJoin = when (st.cornerStyle) {
                        StrokeCornerStyle.MITER -> AndroidPaint.Join.MITER
                        StrokeCornerStyle.ROUND -> AndroidPaint.Join.ROUND
                        StrokeCornerStyle.BEVEL -> AndroidPaint.Join.BEVEL
                    }
                    strokeCap = when (st.cornerStyle) {
                        StrokeCornerStyle.ROUND -> AndroidPaint.Cap.ROUND
                        else -> AndroidPaint.Cap.SQUARE
                    }
                }
                canvas.nativeCanvas.drawRect(
                    inset,
                    inset,
                    size.width - inset,
                    size.height - inset,
                    paint
                )
            }
        }
    }
}
