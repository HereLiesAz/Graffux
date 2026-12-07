package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.common.model.SelectionShape
import com.hereliesaz.graffitixr.common.model.Tool
import kotlin.math.roundToInt

/**
 * Which existing editor setter a hero slider drives. Each maps onto exactly one `EditorViewModel`
 * call the Tool Options window, the size picker or the brush HUD already makes; the carousel adds
 * no state of its own.
 */
internal enum class HeroSetter {
    /** `vm.setBrushSize` — every brush, Ink utensil and effect tool paints at this size. */
    BRUSH_SIZE,

    /** `vm.setBrushFlow` — a stamp brush's per-dab build-up. */
    BRUSH_FLOW,

    /** `vm.setBrushOpacity` — the whole-stroke ceiling an Ink utensil folds into its colour. */
    BRUSH_OPACITY,

    /** `vm.setBrushFeathering` — edge softness; brushes and the pixel effect tools both read it. */
    BRUSH_SOFTNESS,

    /** `vm.setColorSmudgeRate` — Smudge's strength. */
    SMUDGE_STRENGTH,

    /** `vm.setColorSmudgeColorRate` — Smudge's Load (how much fresh colour it carries). */
    SMUDGE_LOAD,

    /** `vm.setColorSmudgeOpacity` — Smudge's own opacity. */
    SMUDGE_OPACITY,

    /** `vm.setStabilizerLevel`. */
    STABILIZER,

    /** `vm.onSetMagicWandTolerance` — the Automatic selection shape's threshold. */
    WAND_TOLERANCE,

    /** `vm.setColorSmudgeChargeDecayRate` — how fast Smudge's load runs out with distance. */
    SMUDGE_CHARGE_DECAY,

    /** `vm.setColorSmudgeDilution`. */
    SMUDGE_DILUTION,

    /** `vm.setColorSmudgePickupRate`. */
    SMUDGE_PICKUP,

    /** `vm.setColorSmudgeRadius` — Dulling mode's sample radius. */
    SMUDGE_RADIUS,

    /** `vm.onSetSelectionFeather` — the current selection's feather, in px. */
    SELECTION_FEATHER,
}

/** How a slider's value reads next to its label. */
internal enum class HeroUnit { PERCENT, PX, RAW, MULTIPLIER, DECIMAL }

/** One inline slider on the hero card. [value] is the editor's current value, read, never copied. */
internal data class HeroAdjustment(
    val id: String,
    val label: String,
    val range: ClosedFloatingPointRange<Float>,
    val value: Float,
    val setter: HeroSetter,
    val unit: HeroUnit = HeroUnit.PERCENT,
)

/** The slice of editor state the hero sliders read — the same fields Tool Options shows. */
internal data class HeroAdjustmentState(
    val brushSize: Float,
    val brushFlow: Float,
    val brushOpacity: Float,
    val brushFeathering: Float,
    val smudgeRate: Float,
    val stabilizerLevel: Int,
    val magicWandTolerance: Int,
    /** Smudge's Load and opacity (`ColorSmudgeEngine.Settings.colorRate` / `.opacity`); expanded card only. */
    val smudgeColorRate: Float = 1f,
    val smudgeOpacity: Float = 1f,
    /** What only the old Tool Options window used to show; the expanded card reads them now. */
    val more: HeroMoreState = HeroMoreState(),
)

/** Brush-size range the edge slider and the Size slider map onto — EditorReducer's clamp on SetBrushSize. */
internal const val MIN_BRUSH_SIZE = 1f
internal const val MAX_BRUSH_SIZE = 200f
internal const val STABILIZER_MAX = 100f
internal const val WAND_MAX = 255f

/** At most this many sliders ride on the card; the rest are behind "More". */
internal const val MAX_HERO_ADJUSTMENTS = 3

/**
 * The hero card's inline sliders for [entry], most-used first. Fixed per kind:
 *
 * - Stamp brushes (built-in, Brush Studio, installed): Size, Flow, Softness. Not opacity: the model
 *   documents `brushOpacity` as ignored by stamp brushes, which use flow instead.
 * - Ink utensils: Size, Opacity — the only two that apply to them.
 * - Smudge: Strength, Size, Softness. The other effect tools have no strength setting of their own;
 *   they paint at the brush's Size and Softness, so those are theirs.
 * - Options: the stabilizer stops get the stabilizer level, the smudge modes Smudge's strength, the
 *   Automatic selection shape its threshold; every other option, none.
 * - Installed filters, tools and LUTs: none (see [heroHasMore]).
 */
internal fun heroAdjustments(entry: CarouselEntry, s: HeroAdjustmentState): List<HeroAdjustment> =
    heroAdjustmentsUncapped(entry, s).take(MAX_HERO_ADJUSTMENTS)

private fun heroAdjustmentsUncapped(entry: CarouselEntry, s: HeroAdjustmentState): List<HeroAdjustment> {
    val size = HeroAdjustment(
        "size", "Size", MIN_BRUSH_SIZE..MAX_BRUSH_SIZE, s.brushSize, HeroSetter.BRUSH_SIZE, HeroUnit.PX,
    )
    val softness = HeroAdjustment("softness", "Softness", 0f..1f, s.brushFeathering, HeroSetter.BRUSH_SOFTNESS)
    val strength = HeroAdjustment("strength", "Strength", 0f..1f, s.smudgeRate, HeroSetter.SMUDGE_STRENGTH)
    return when (val action = entry.action) {
        is CarouselAction.BuiltInBrush, is CarouselAction.CustomBrush, is CarouselAction.ExtensionBrush -> listOf(
            size,
            HeroAdjustment("flow", "Flow", 0f..1f, s.brushFlow, HeroSetter.BRUSH_FLOW),
            softness,
        )
        is CarouselAction.InkUtensilPick -> listOf(
            size,
            HeroAdjustment("opacity", "Opacity", 0f..1f, s.brushOpacity, HeroSetter.BRUSH_OPACITY),
        )
        is CarouselAction.PickTool ->
            if (action.tool == Tool.SMUDGE) listOf(strength, size, softness) else listOf(size, softness)
        is CarouselAction.StabilizerLevel, is CarouselAction.Stabilizer -> listOf(
            HeroAdjustment(
                "stabilizer", "Stabilize", 0f..STABILIZER_MAX, s.stabilizerLevel.toFloat(),
                HeroSetter.STABILIZER, HeroUnit.RAW,
            ),
        )
        is CarouselAction.RailControl -> emptyList()
        is CarouselAction.SmudgeMode -> listOf(strength)
        is CarouselAction.SelectShape -> if (action.shape == SelectionShape.AUTOMATIC) {
            listOf(
                HeroAdjustment(
                    "threshold", "Threshold", 0f..WAND_MAX, s.magicWandTolerance.toFloat(),
                    HeroSetter.WAND_TOLERANCE, HeroUnit.RAW,
                ),
            )
        } else {
            emptyList()
        }
        is CarouselAction.ExtensionContribution,
        is CarouselAction.ExtensionLut,
        is CarouselAction.GroupCommand, is CarouselAction.ShapeMode,
        -> emptyList()
    }
}

/**
 * Whether the hero card offers "More": its card grown to every setting of that item
 * ([heroSections]). Installed filters and tools already open their own params panel when tapped,
 * and a LUT has none, so they don't.
 */
internal fun heroHasMore(entry: CarouselEntry): Boolean = when (entry.action) {
    is CarouselAction.ExtensionContribution, is CarouselAction.ExtensionLut,
    is CarouselAction.GroupCommand, is CarouselAction.ShapeMode, is CarouselAction.RailControl -> false
    is CarouselAction.PickTool -> entry.action.tool != Tool.SELECT
    else -> true
}

private const val PERCENT = 100

/** The slider's caption: its label and value, e.g. "Flow 80%" or "Size 42 px". */
internal fun heroAdjustmentText(a: HeroAdjustment): String = when (a.unit) {
    // Rounded, as the setter rounds: truncating showed 0.53 (53.000004 in floats, 52.99999 in others) as 52%.
    HeroUnit.PERCENT -> "${a.label} ${(a.value * PERCENT).roundToInt()}%"
    HeroUnit.PX -> "${a.label} ${a.value.roundToInt()} px"
    HeroUnit.RAW -> "${a.label} ${a.value.roundToInt()}"
    HeroUnit.MULTIPLIER -> "${a.label} ${"%.2f".format(a.value)}×"
    HeroUnit.DECIMAL -> "${a.label} ${"%.2f".format(a.value)}"
}

/**
 * The value a setter should receive: [raw] clamped to the slider's range, and whole-numbered for
 * the integer settings (stabilizer level, wand threshold).
 */
internal fun heroSetterValue(a: HeroAdjustment, raw: Float): Float {
    val v = raw.coerceIn(a.range)
    return if (a.unit == HeroUnit.RAW) kotlin.math.round(v) else v
}
