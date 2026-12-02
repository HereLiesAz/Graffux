package com.hereliesaz.graffitixr.feature.editor

/** How loud an [EditorNotice] is. Maps one-to-one onto the rail popup's NOTICE / WARNING kinds. */
enum class NoticeKind { NOTICE, WARNING }

/** One message for the user, emitted on [EditorViewModel.notices] and shown by the host. */
data class EditorNotice(
    val kind: NoticeKind,
    val text: String,
    /** A file the notice is about (an export in Downloads), which the notice offers to open. */
    val openUri: android.net.Uri? = null,
    val mimeType: String? = null,
    /** A fix the notice offers as a second button ("Unlock"), which also dismisses it. Wins over [openUri]. */
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

/** Why a touch cannot paint on the active layer: the paint surface stays unmounted and the user is told. */
enum class PaintGateReason { NO_LAYER, LOCKED, HIDDEN, SPATIAL, MODEL }

/** Null when [layer] takes flat paint; otherwise the reason it does not. Locked is named before hidden. */
fun paintGateReason(layer: com.hereliesaz.graffitixr.common.model.Layer?): PaintGateReason? = when {
    layer == null -> PaintGateReason.NO_LAYER
    layer.isImageLocked -> PaintGateReason.LOCKED
    !layer.isVisible -> PaintGateReason.HIDDEN
    layer.spatial != null -> PaintGateReason.SPATIAL
    layer.model != null -> PaintGateReason.MODEL
    else -> null
}

/** Quiet period for repeating the same paint-gate notice. */
const val PAINT_GATE_NOTICE_GAP_MS = 4_000L

/** [PAINT_GATE_NOTICE_GAP_MS] in nanoseconds, the unit `System.nanoTime()` is compared in. */
const val PAINT_GATE_NOTICE_GAP_NANOS = PAINT_GATE_NOTICE_GAP_MS * 1_000_000L
