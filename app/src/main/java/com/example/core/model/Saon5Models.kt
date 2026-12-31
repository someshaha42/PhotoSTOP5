package com.example.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class LayerType {
    VIDEO, PHOTO, TEXT, PNG, VECTOR, AUDIO, DRAWING
}

@Serializable
data class TransformState(
    val positionX: Float = 0f,
    val positionY: Float = 0f,
    val positionZ: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeg: Float = 0f,
    val rotationXDeg: Float = 0f,
    val rotationYDeg: Float = 0f,
    val anchorX: Float = 0.5f,
    val anchorY: Float = 0.5f,
    val opacity: Float = 1f,
    val flipX: Boolean = false,
    val flipY: Boolean = false
)

@Serializable
data class MaskStrokePoint(val x: Float, val y: Float)

@Serializable
data class MaskStroke(
    val points: List<MaskStrokePoint>,
    val brushSize: Float = 68f,
    val opacity: Float = 1.0f,
    val hardness: Float = 0.53f,
    val smoothing: Float = 0f,
    val isRestore: Boolean = false
)

@Serializable
data class EraserMaskData(
    val enabled: Boolean = false,
    val inverted: Boolean = false,
    val strokes: List<MaskStroke> = emptyList(),
    val colorEraseArgb: Long? = null,
    val colorEraseTolerance: Float = 0.22f
)

@Serializable
enum class LayerMaskShape(val label: String) {
    NONE("None"),
    SPLIT("Split"),
    MIRROR("Mirror"),
    ROUND_SQUARE("Rectangle"),
    CIRCLE("Circle");

    val supportsBorder: Boolean
        get() = this == ROUND_SQUARE || this == CIRCLE
    val supportsAutoFit: Boolean
        get() = this == ROUND_SQUARE || this == CIRCLE
}

@Serializable
data class LayerMaskItem(
    val shape: LayerMaskShape = LayerMaskShape.NONE,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val widthFrac: Float = 0.56f,
    val heightFrac: Float = 0.56f,
    val rotationDeg: Float = 0f,
    val cornerRadiusFrac: Float = 0.14f,
    val circleSquashX: Float = 1.0f,
    val circleSquashY: Float = 1.0f,
    val feather: Float = 0f,
    val inverted: Boolean = false,
    val borderWidth: Float = 0f,
    val borderColorArgb: Long = 0xFFFFFFFFL
)

@Serializable
data class LayerMaskData(
    val shape: LayerMaskShape = LayerMaskShape.NONE,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val widthFrac: Float = 0.56f,
    val heightFrac: Float = 0.56f,
    val rotationDeg: Float = 0f,
    val cornerRadiusFrac: Float = 0.14f,
    val circleSquashX: Float = 1.0f,
    val circleSquashY: Float = 1.0f,
    val feather: Float = 0f,
    val inverted: Boolean = false,
    val borderWidth: Float = 0f,
    val borderColorArgb: Long = 0xFFFFFFFFL,
    val autoFittedShapes: Set<LayerMaskShape> = emptySet(),
    val stackedMasks: List<LayerMaskItem> = emptyList(),
    val hasPendingMask: Boolean = false
) {
    fun toMaskItem(): LayerMaskItem = LayerMaskItem(
        shape = shape,
        centerX = centerX,
        centerY = centerY,
        widthFrac = widthFrac,
        heightFrac = heightFrac,
        rotationDeg = rotationDeg,
        cornerRadiusFrac = cornerRadiusFrac,
        circleSquashX = circleSquashX,
        circleSquashY = circleSquashY,
        feather = feather,
        inverted = inverted,
        borderWidth = borderWidth,
        borderColorArgb = borderColorArgb
    )

    fun withActiveItem(item: LayerMaskItem, pending: Boolean = hasPendingMask): LayerMaskData = copy(
        shape = item.shape,
        centerX = item.centerX,
        centerY = item.centerY,
        widthFrac = item.widthFrac,
        heightFrac = item.heightFrac,
        rotationDeg = item.rotationDeg,
        cornerRadiusFrac = item.cornerRadiusFrac,
        circleSquashX = item.circleSquashX,
        circleSquashY = item.circleSquashY,
        feather = item.feather,
        inverted = item.inverted,
        borderWidth = item.borderWidth,
        borderColorArgb = item.borderColorArgb,
        hasPendingMask = pending
    )

    fun committedMasks(): List<LayerMaskItem> {
        val validStack = stackedMasks.filter { it.shape != LayerMaskShape.NONE }
        if (validStack.isNotEmpty()) return validStack
        if (!hasPendingMask && shape != LayerMaskShape.NONE) {
            return listOf(toMaskItem())
        }
        return emptyList()
    }

    fun canAdjustActiveMask(): Boolean = shape != LayerMaskShape.NONE

    fun withCommittedSynced(): LayerMaskData {
        val committed = committedMasks()
        if (hasPendingMask || shape == LayerMaskShape.NONE) {
            return copy(stackedMasks = committed)
        }
        val activeItem = toMaskItem()
        val idx = committed.indexOfFirst { it.shape == shape }
        val updated = if (idx >= 0) {
            committed.toMutableList().apply { set(idx, activeItem) }
        } else {
            committed + activeItem
        }
        return copy(stackedMasks = updated)
    }

    fun onOpenMaskPanel(): LayerMaskData {
        val committed = committedMasks()
        val last = committed.lastOrNull() ?: defaultItemFor(LayerMaskShape.NONE)
        return copy(
            stackedMasks = committed,
            hasPendingMask = false
        ).withActiveItem(last, pending = false)
    }

    fun commitPending(): LayerMaskData {
        val synced = withCommittedSynced()
        val committed = synced.committedMasks()
        val nextStack = if (synced.hasPendingMask && synced.shape != LayerMaskShape.NONE && committed.none { it.shape == synced.shape }) {
            committed + synced.toMaskItem()
        } else {
            committed
        }
        val focus = nextStack.lastOrNull() ?: defaultItemFor(LayerMaskShape.NONE)
        return synced.copy(
            stackedMasks = nextStack,
            hasPendingMask = false
        ).withActiveItem(focus, pending = false)
    }

    fun effectiveMasks(): List<LayerMaskData> {
        val synced = withCommittedSynced()
        val committed = synced.committedMasks()
        val combined = if (synced.hasPendingMask && synced.shape != LayerMaskShape.NONE && committed.none { it.shape == synced.shape }) {
            committed + synced.toMaskItem()
        } else {
            committed
        }
        return combined.map { item ->
            LayerMaskData(
                shape = item.shape,
                centerX = item.centerX,
                centerY = item.centerY,
                widthFrac = item.widthFrac,
                heightFrac = item.heightFrac,
                rotationDeg = item.rotationDeg,
                cornerRadiusFrac = item.cornerRadiusFrac,
                circleSquashX = item.circleSquashX,
                circleSquashY = item.circleSquashY,
                feather = item.feather,
                inverted = item.inverted,
                borderWidth = item.borderWidth,
                borderColorArgb = item.borderColorArgb
            )
        }
    }

    fun hasActiveMasks(): Boolean = effectiveMasks().isNotEmpty()

    fun isShapeCommitted(target: LayerMaskShape): Boolean =
        target != LayerMaskShape.NONE && committedMasks().any { it.shape == target }

    fun isShapeApplied(target: LayerMaskShape): Boolean =
        target != LayerMaskShape.NONE && (
            isShapeCommitted(target) || (hasPendingMask && shape == target)
        )

    fun appliedMaskCount(): Int = effectiveMasks().size

    companion object {
        fun defaultItemFor(shape: LayerMaskShape): LayerMaskItem = when (shape) {
            LayerMaskShape.SPLIT -> LayerMaskItem(
                shape = LayerMaskShape.SPLIT,
                centerX = 0.5f,
                centerY = 0.5f,
                rotationDeg = 0f,
                feather = 0f,
                inverted = false
            )
            LayerMaskShape.MIRROR -> LayerMaskItem(
                shape = LayerMaskShape.MIRROR,
                centerX = 0.5f,
                centerY = 0.5f,
                heightFrac = 0.42f,
                rotationDeg = 0f,
                feather = 0f,
                inverted = false
            )
            LayerMaskShape.CIRCLE -> LayerMaskItem(
                shape = LayerMaskShape.CIRCLE,
                centerX = 0.5f,
                centerY = 0.5f,
                widthFrac = 0.56f,
                heightFrac = 0.56f,
                circleSquashX = 1.0f,
                circleSquashY = 1.0f,
                rotationDeg = 0f,
                feather = 0f,
                inverted = false
            )
            LayerMaskShape.ROUND_SQUARE -> LayerMaskItem(
                shape = LayerMaskShape.ROUND_SQUARE,
                centerX = 0.5f,
                centerY = 0.5f,
                widthFrac = 0.56f,
                heightFrac = 0.56f,
                rotationDeg = 0f,
                cornerRadiusFrac = 0.14f,
                feather = 0f,
                inverted = false
            )
            LayerMaskShape.NONE -> LayerMaskItem(shape = LayerMaskShape.NONE)
        }
    }
}

@Serializable
enum class ShadowToolTab(val label: String) {
    STROKE("Stroke"),
    BORDER("Border"),
    SHADOW("Shadow")
}

@Serializable
enum class EffectPlacement(val label: String) {
    INSIDE("INSIDE"),
    CENTER("CENTER"),
    OUTSIDE("OUTSIDE")
}

@Serializable
enum class StrokeCornerStyle(val label: String) {
    MITER("Miter"),
    ROUND("Round"),
    BEVEL("Bevel")
}

@Serializable
data class StrokeEffectData(
    val enabled: Boolean = false,
    val placement: EffectPlacement = EffectPlacement.CENTER,
    val colorArgb: Long = 0xFF000000,
    val size: Float = 4.0f,
    val cornerStyle: StrokeCornerStyle = StrokeCornerStyle.MITER
)

@Serializable
data class BorderEffectData(
    val enabled: Boolean = false,
    val placement: EffectPlacement = EffectPlacement.CENTER,
    val colorArgb: Long = 0xFF000000,
    val size: Float = 6.0f
)

@Serializable
data class ShadowEffectData(
    val enabled: Boolean = false,
    val placement: EffectPlacement = EffectPlacement.OUTSIDE,
    val colorArgb: Long = 0xFF000000,
    val size: Float = 4.0f,
    val alpha: Float = 1.0f,
    val offsetX: Float = 3.0f,
    val offsetY: Float = 3.0f
)

@Serializable
data class LayerShadowBundle(
    val stroke: StrokeEffectData = StrokeEffectData(),
    val border: BorderEffectData = BorderEffectData(),
    val shadow: ShadowEffectData = ShadowEffectData()
)

@Serializable
enum class DrawingToolTab(val label: String) {
    BRUSH("Brush"),
    ERASER("Eraser"),
    FILL("Fill"),
    SETTINGS("Settings")
}

@Serializable
enum class DrawingEraseMode(val label: String) {
    PIXELS("Pixels"),
    WHOLE_STROKES("Whole strokes")
}

@Serializable
enum class DrawingPressureMode(val label: String) {
    OFF("Off"),
    STYLUS("Stylus"),
    SPEED("Speed")
}

@Serializable
enum class DrawingBrushType(val isDragShape: Boolean = false) {
    SOLID,
    DASHED,
    FREEHAND_ARROW,
    NEON_GLOW,
    MARKER,
    CRAYON,
    LINE_ARROW(true),
    DOUBLE_ARROW(true),
    CROSS_X(true),
    RECT_FILLED(true),
    OVAL_FILLED(true),
    RECT_OUTLINE(true),
    OVAL_OUTLINE(true),
    MOSAIC,
    BLUR,
    DIP_PEN;

    val isImageEffectBrush: Boolean
        get() = this == BLUR || this == MOSAIC
}

@Serializable
data class DrawingPoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 1f,
    val timestampMs: Long = 0L
)

@Serializable
data class DrawingStroke(
    val id: String,
    val points: List<DrawingPoint>,
    val colorArgb: Long = 0xFFFF1A1AL,
    val sizePx: Float = 28f,
    val opacity: Float = 1f,
    val hardness: Float = 1f,
    val smoothing: Float = 0f,
    val pressureMode: DrawingPressureMode = DrawingPressureMode.OFF,
    val brushType: DrawingBrushType = DrawingBrushType.SOLID,
    val spacing: Float = 0f,
    val flow: Float = 1f,
    val grain: Float = 0f,
    val isEraser: Boolean = false,
    val isMaskCut: Boolean = false,
    val rotationDeg: Float = 0f
)

@Serializable
enum class DrawingRulerType(val label: String) {
    OFF("OFF"),
    STRAIGHT("Straight"),
    CIRCULAR("Circular"),
    ELLIPTICAL("Elliptical"),
    RADIAL("Radial")
}

@Serializable
data class DrawingRulerState(
    val type: DrawingRulerType = DrawingRulerType.OFF,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val angleDeg: Float = 0f,
    val radiusNorm: Float = 0.22f,
    val ellipseRadiusX: Float = 0.17f,
    val ellipseRadiusY: Float = 0.30f,
    val radialRayCount: Int = 24
)

@Serializable
data class DrawingLayerData(
    val strokes: List<DrawingStroke> = emptyList(),
    val fillColorArgb: Long? = null
)

data class DrawingEditorState(
    val activeTab: DrawingToolTab = DrawingToolTab.BRUSH,
    val brushColorArgb: Long = 0xFFFF1A1AL,
    val brushSize: Float = 28f,
    val brushOpacity: Float = 1f,
    val brushHardness: Float = 1f,
    val brushSmoothing: Float = 0f,
    val savedNormalHardness: Float = 1f,
    val savedNormalSmoothing: Float = 0f,
    val pressureMode: DrawingPressureMode = DrawingPressureMode.OFF,
    val brushType: DrawingBrushType = DrawingBrushType.SOLID,
    val spacing: Float = 0f,
    val flow: Float = 1f,
    val grain: Float = 0f,
    val stabilizerConstant: Int = 0,
    val stabilizerFastStrokes: Int = 0,
    val ruler: DrawingRulerState = DrawingRulerState(),
    val eraserSize: Float = 64f,
    val eraseMode: DrawingEraseMode = DrawingEraseMode.PIXELS,
    val eraserHardness: Float = 1f,
    val eraserSmoothing: Float = 0f,
    val isMaskBrushActive: Boolean = false,
    val maskBrushOn: Boolean = true,
    val maskHardness: Float = 1f,
    val maskSmoothing: Float = 0f,
    val isMaskEyedropperActive: Boolean = false,
    val maskTargetLayerId: String? = null,
    val draftLayerEraserMask: EraserMaskData = EraserMaskData(),
    val isEyedropperActive: Boolean = false,
    val showScalePanel: Boolean = false,
    val showBrushLibrary: Boolean = false,
    val showAdvancedSettings: Boolean = false,
    val activeDrawingLayerId: String? = null,
    val draftData: DrawingLayerData = DrawingLayerData(),
    val undoStack: List<DrawingLayerData> = emptyList(),
    val redoStack: List<DrawingLayerData> = emptyList(),
    val maskStrokes: List<DrawingStroke> = emptyList(),
    val selectedStrokeId: String? = null
)
