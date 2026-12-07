package com.hereliesaz.graffitixr.common.azphalt

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random

private const val RAD_TO_DEG = 57.29578f

/**
 * Canonical, renderer-independent input sample for the brush engine.
 *
 * This is deliberately shaped after Krita's paint-information/sensor split rather than Android's
 * MotionEvent API: device input is normalized once at the edge of the editor, then every brush
 * parameter consumes the same immutable sample. That keeps live painting, commit/replay, imported
 * brushes and future native/GPU paths deterministic and prevents pressure/tilt/speed logic from
 * leaking into individual renderers.
 *
 * [distancePx], [speedPxPerMs] and [drawingAngleDeg] are derived values. Use [BrushSampleBuilder]
 * when consuming a live point stream so they are computed consistently.
 */
@Serializable
data class BrushSample(
    val x: Float,
    val y: Float,
    val uptimeMillis: Long = 0L,
    /** Interpreted/filtered pressure used by legacy dynamics and the mechanics intent layer. */
    val pressure: Float = 1f,
    /** Android stylus tilt in radians: 0 = perpendicular, PI/2 = flat. */
    val tiltRadians: Float = 0f,
    /** Android stylus orientation/azimuth in radians, normally -PI..PI. */
    val orientationRadians: Float = 0f,
    /** Cumulative travelled distance from the start of this stroke. */
    val distancePx: Float = 0f,
    /** Instantaneous segment speed in pixels per millisecond. */
    val speedPxPerMs: Float = 0f,
    /** Heading of the most recent non-zero segment in degrees. */
    val drawingAngleDeg: Float = 0f,
    /** Presentation-only predicted samples must never be committed into authoritative history. */
    val predicted: Boolean = false,
    /** Diameter of the reported contact ellipse's major axis, in pixels. */
    val touchMajorPx: Float = 0f,
    /** Appended fields keep historical positional BrushSample(...) callers source-compatible. */
    val touchMinorPx: Float = 0f,
    /** Original device-reported pressure before profile-specific interpretation/filtering. */
    val reportedPressure: Float? = null,
    /** Device/profile provenance and confidence for the expressive telemetry above. */
    val telemetry: BrushTelemetryMetadata = BrushTelemetryMetadata(),
)

/** Incrementally derives distance, speed, drawing angle and device-aware expressive telemetry. */
class BrushSampleBuilder {
    private var previous: BrushSample? = null
    private var smoothedSpeed: Float? = null
    private var smoothedPressure: Float? = null
    private val telemetryInterpreter = BrushTelemetryInterpreter()

    /**
     * Non-finite readings (a driver glitch, a divide-by-zero upstream) are replaced before they can
     * enter the running filters: one NaN pressure or position would otherwise poison the smoothed
     * state, every later sample's distance/speed, and the stroke's dirty region. A bad position
     * holds the last good one; a bad pressure reads as full pressure (the "no sensor" default); a bad
     * tilt, orientation or contact size reads as zero.
     */
    fun add(
        x: Float,
        y: Float,
        uptimeMillis: Long,
        pressure: Float = 1f,
        tiltRadians: Float = 0f,
        orientationRadians: Float = 0f,
        predicted: Boolean = false,
        touchMajorPx: Float = 0f,
        touchMinorPx: Float = 0f,
        tool: BrushInputTool = BrushInputTool.UNKNOWN,
        pressureAvailable: Boolean = true,
        tiltAvailable: Boolean = false,
        orientationAvailable: Boolean = false,
    ): BrushSample = addFinite(
        x = if (x.isFinite()) x else previous?.x ?: 0f,
        y = if (y.isFinite()) y else previous?.y ?: 0f,
        uptimeMillis = uptimeMillis,
        pressure = if (pressure.isFinite()) pressure else 1f,
        tiltRadians = if (tiltRadians.isFinite()) tiltRadians else 0f,
        orientationRadians = if (orientationRadians.isFinite()) orientationRadians else 0f,
        predicted = predicted,
        touchMajorPx = if (touchMajorPx.isFinite()) touchMajorPx else 0f,
        touchMinorPx = if (touchMinorPx.isFinite()) touchMinorPx else 0f,
        tool = tool,
        pressureAvailable = pressureAvailable,
        tiltAvailable = tiltAvailable,
        orientationAvailable = orientationAvailable,
    )

    private fun addFinite(
        x: Float,
        y: Float,
        uptimeMillis: Long,
        pressure: Float,
        tiltRadians: Float = 0f,
        orientationRadians: Float = 0f,
        predicted: Boolean = false,
        touchMajorPx: Float = 0f,
        touchMinorPx: Float = 0f,
        tool: BrushInputTool = BrushInputTool.UNKNOWN,
        pressureAvailable: Boolean = true,
        tiltAvailable: Boolean = false,
        orientationAvailable: Boolean = false,
    ): BrushSample {
        val prev = previous
        val dx = if (prev == null) 0f else x - prev.x
        val dy = if (prev == null) 0f else y - prev.y
        val segment = if (prev == null) 0f else hypot(dx, dy)
        val dt = if (prev == null) 0L else (uptimeMillis - prev.uptimeMillis).coerceAtLeast(1L)
        val angle = if (segment > 0f) atan2(dy, dx) * RAD_TO_DEG else prev?.drawingAngleDeg ?: 0f

        val clampedTilt = tiltRadians.coerceIn(0f, (PI / 2.0).toFloat())
        val clampedOrientation = orientationRadians.coerceIn((-PI).toFloat(), PI.toFloat())
        val interpretation = telemetryInterpreter.interpret(
            RawBrushTelemetry(
                tool = tool,
                reportedPressure = pressure,
                pressureAvailable = pressureAvailable,
                tiltRadians = clampedTilt,
                tiltAvailable = tiltAvailable,
                orientationRadians = clampedOrientation,
                orientationAvailable = orientationAvailable,
                touchMajorPx = touchMajorPx,
                touchMinorPx = touchMinorPx,
            ),
            commit = !predicted,
        )
        val profile = interpretation.metadata.profile

        // Different input families need different filtering. A high-quality stylus retains more
        // high-frequency pressure detail; basic styluses are filtered more conservatively; finger
        // contact is deliberately smoother because touch area/pressure is substantially noisier.
        val speed = if (prev == null) {
            0f
        } else {
            val rawSpeed = segment / dt.toFloat()
            val alpha = speedSmoothingAlpha(profile)
            val filtered = smoothedSpeed?.let { it + (rawSpeed - it) * alpha } ?: rawSpeed
            if (!predicted) smoothedSpeed = filtered
            filtered
        }
        val pressureAlpha = pressureSmoothingAlpha(profile)
        val filteredPressure = smoothedPressure?.let {
            it + (interpretation.effectivePressure - it) * pressureAlpha
        } ?: interpretation.effectivePressure
        if (!predicted) smoothedPressure = filteredPressure

        val sample = BrushSample(
            x = x,
            y = y,
            uptimeMillis = uptimeMillis,
            pressure = filteredPressure,
            tiltRadians = clampedTilt,
            orientationRadians = clampedOrientation,
            distancePx = (prev?.distancePx ?: 0f) + segment,
            speedPxPerMs = speed,
            drawingAngleDeg = angle,
            predicted = predicted,
            touchMajorPx = touchMajorPx.coerceAtLeast(0f),
            touchMinorPx = touchMinorPx.coerceAtLeast(0f),
            reportedPressure = pressure.coerceIn(0f, 1f),
            telemetry = interpretation.metadata,
        )
        // A predicted sample is disposable presentation state. Do not let it become the basis for
        // the next real sample's speed/distance/filter/classifier state.
        if (!predicted) previous = sample
        return sample
    }

    fun reset() {
        previous = null
        smoothedSpeed = null
        smoothedPressure = null
        telemetryInterpreter.reset()
    }
}

/** Input signals exposed to a brush. Mirrors the useful subset of Krita's sensor vocabulary. */
@Serializable
enum class BrushSensor {
    @SerialName("pressure") PRESSURE,
    @SerialName("speed") SPEED,
    @SerialName("tilt") TILT,
    @SerialName("orientation") ORIENTATION,
    @SerialName("distance") DISTANCE,
    @SerialName("time") TIME,
    @SerialName("drawingAngle") DRAWING_ANGLE,
    @SerialName("randomDab") RANDOM_DAB,
    @SerialName("randomStroke") RANDOM_STROKE,
}

/** Brush parameters a sensor may drive. Additive targets are documented below. */
@Serializable
enum class BrushParameter {
    @SerialName("size") SIZE,
    @SerialName("opacity") OPACITY,
    @SerialName("flow") FLOW,
    @SerialName("spacing") SPACING,
    @SerialName("scatter") SCATTER,
    @SerialName("rotation") ROTATION,
    @SerialName("hue") HUE,
    @SerialName("saturation") SATURATION,
    @SerialName("value") VALUE,
    @SerialName("mix") MIX,
    @SerialName("smudgeRate") SMUDGE_RATE,
    @SerialName("colorRate") COLOR_RATE,
    @SerialName("smudgeRadius") SMUDGE_RADIUS,
    @SerialName("hardness") HARDNESS,
    @SerialName("tipRatio") TIP_RATIO,
}

@Serializable
data class BrushCurvePoint(val x: Float, val y: Float)

/**
 * Piecewise-linear response curve. Brush Studio can later render this as a tiny editable graph;
 * keeping it as data rather than a hard-coded pressure formula is the important part.
 */
@Serializable
data class BrushResponseCurve(
    val points: List<BrushCurvePoint> = listOf(BrushCurvePoint(0f, 0f), BrushCurvePoint(1f, 1f)),
) {
    fun sanitized(): BrushResponseCurve {
        val cleaned = points
            .asSequence()
            .filter { it.x.isFinite() && it.y.isFinite() }
            .map { BrushCurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
            .sortedBy { it.x }
            .toMutableList()
        if (cleaned.isEmpty()) return LINEAR
        if (cleaned.first().x > 0f) cleaned.add(0, BrushCurvePoint(0f, cleaned.first().y))
        if (cleaned.last().x < 1f) cleaned.add(BrushCurvePoint(1f, cleaned.last().y))
        return BrushResponseCurve(cleaned)
    }

    fun evaluate(input: Float): Float = sanitized().evaluateSanitized(input)

    /** [evaluate] for a curve that is already [sanitized], without re-sorting it per call. */
    internal fun evaluateSanitized(input: Float): Float {
        val p = points
        // NaN input reads as 0, not as the curve's last (full-output) point.
        val x = if (input.isNaN()) 0f else input.coerceIn(0f, 1f)
        if (x <= p.first().x) return p.first().y
        if (x >= p.last().x) return p.last().y
        for (i in 0 until p.lastIndex) {
            val a = p[i]
            val b = p[i + 1]
            if (x <= b.x) {
                val width = b.x - a.x
                if (width <= 1e-6f) return b.y
                val t = (x - a.x) / width
                return a.y + (b.y - a.y) * t
            }
        }
        return p.last().y
    }

    companion object {
        val LINEAR = BrushResponseCurve()
    }
}

/**
 * One sensor-to-parameter route.
 *
 * The raw sensor value is normalized from [inputMin]..[inputMax], transformed by [curve], then
 * remapped to [outputMin]..[outputMax]. Multiplicative parameters (size/opacity/flow/spacing/
 * scatter/saturation/value) multiply all bindings targeting them. Rotation and hue are additive.
 */
@Serializable
data class BrushSensorBinding(
    val sensor: BrushSensor,
    val parameter: BrushParameter,
    val inputMin: Float = 0f,
    val inputMax: Float = 1f,
    val outputMin: Float = 0f,
    val outputMax: Float = 1f,
    val curve: BrushResponseCurve = BrushResponseCurve(),
    val invert: Boolean = false,
) {
    fun sanitized(): BrushSensorBinding {
        val lo = if (inputMin.isFinite()) inputMin else 0f
        val hiRaw = if (inputMax.isFinite()) inputMax else 1f
        val hi = if (hiRaw == lo) lo + 1f else hiRaw
        return copy(
            inputMin = lo,
            inputMax = hi,
            outputMin = if (outputMin.isFinite()) outputMin else 0f,
            outputMax = if (outputMax.isFinite()) outputMax else 1f,
            curve = curve.sanitized(),
        )
    }

    fun map(raw: Float): Float {
        val b = sanitized()
        val normalized = (raw - b.inputMin) / (b.inputMax - b.inputMin)
        // A NaN sensor reading (e.g. NaN pressure) is no input, not full input.
        var t = if (normalized.isNaN()) 0f else normalized.coerceIn(0f, 1f)
        if (b.invert) t = 1f - t
        val curved = b.curve.evaluateSanitized(t)
        return b.outputMin + (b.outputMax - b.outputMin) * curved
    }
}

/** Resolved per-dab modifiers. Defaults are identities, so brushes without bindings are unchanged. */
data class ResolvedBrushDynamics(
    val sizeMultiplier: Float = 1f,
    val opacityMultiplier: Float = 1f,
    val flowMultiplier: Float = 1f,
    val spacingMultiplier: Float = 1f,
    val scatterMultiplier: Float = 1f,
    val rotationOffsetDeg: Float = 0f,
    val hueShiftDeg: Float = 0f,
    val saturationMultiplier: Float = 1f,
    val valueMultiplier: Float = 1f,
    /** Absolute gradient coordinate supplied by the last MIX route; null means use brush.colorMix. */
    val mixValue: Float? = null,
    val smudgeRateMultiplier: Float = 1f,
    val colorRateMultiplier: Float = 1f,
    val smudgeRadiusMultiplier: Float = 1f,
    val hardnessMultiplier: Float = 1f,
    val tipRatioMultiplier: Float = 1f,
)

/** Pure deterministic sensor resolver; no Android classes and no renderer dependencies. */
object BrushSensorEngine {
    fun resolve(
        sample: BrushSample,
        bindings: List<BrushSensorBinding>,
        strokeStartUptimeMillis: Long,
        strokeSeed: Long,
        dabIndex: Int,
    ): ResolvedBrushDynamics {
        if (bindings.isEmpty()) return ResolvedBrushDynamics()

        var size = 1f
        var opacity = 1f
        var flow = 1f
        var spacing = 1f
        var scatter = 1f
        var rotation = 0f
        var hue = 0f
        var saturation = 1f
        var value = 1f
        var mix: Float? = null
        var smudgeRate = 1f
        var colorRate = 1f
        var smudgeRadius = 1f
        var hardness = 1f
        var tipRatio = 1f

        for (binding in bindings) {
            val raw = sensorValue(sample, binding.sensor, strokeStartUptimeMillis, strokeSeed, dabIndex)
            val mapped = binding.map(raw)
            when (binding.parameter) {
                BrushParameter.SIZE -> size *= mapped
                BrushParameter.OPACITY -> opacity *= mapped
                BrushParameter.FLOW -> flow *= mapped
                BrushParameter.SPACING -> spacing *= mapped
                BrushParameter.SCATTER -> scatter *= mapped
                BrushParameter.ROTATION -> rotation += mapped
                BrushParameter.HUE -> hue += mapped
                BrushParameter.SATURATION -> saturation *= mapped
                BrushParameter.VALUE -> value *= mapped
                BrushParameter.MIX -> mix = mapped
                BrushParameter.SMUDGE_RATE -> smudgeRate *= mapped
                BrushParameter.COLOR_RATE -> colorRate *= mapped
                BrushParameter.SMUDGE_RADIUS -> smudgeRadius *= mapped
                BrushParameter.HARDNESS -> hardness *= mapped
                BrushParameter.TIP_RATIO -> tipRatio *= mapped
            }
        }

        return ResolvedBrushDynamics(
            sizeMultiplier = size.coerceAtLeast(0f),
            opacityMultiplier = opacity.coerceAtLeast(0f),
            flowMultiplier = flow.coerceAtLeast(0f),
            spacingMultiplier = spacing.coerceAtLeast(0.01f),
            scatterMultiplier = scatter.coerceAtLeast(0f),
            rotationOffsetDeg = rotation,
            hueShiftDeg = hue,
            saturationMultiplier = saturation.coerceAtLeast(0f),
            valueMultiplier = value.coerceAtLeast(0f),
            mixValue = mix?.coerceIn(0f, 1f),
            smudgeRateMultiplier = smudgeRate.coerceAtLeast(0f),
            colorRateMultiplier = colorRate.coerceAtLeast(0f),
            smudgeRadiusMultiplier = smudgeRadius.coerceAtLeast(0.01f),
            hardnessMultiplier = hardness.coerceAtLeast(0f),
            tipRatioMultiplier = tipRatio.coerceAtLeast(0f),
        )
    }

    private fun sensorValue(
        sample: BrushSample,
        sensor: BrushSensor,
        strokeStartUptimeMillis: Long,
        strokeSeed: Long,
        dabIndex: Int,
    ): Float = when (sensor) {
        BrushSensor.PRESSURE -> sample.pressure
        BrushSensor.SPEED -> sample.speedPxPerMs
        BrushSensor.TILT -> sample.tiltRadians
        BrushSensor.ORIENTATION -> sample.orientationRadians
        BrushSensor.DISTANCE -> sample.distancePx
        BrushSensor.TIME -> (sample.uptimeMillis - strokeStartUptimeMillis).coerceAtLeast(0L).toFloat()
        BrushSensor.DRAWING_ANGLE -> sample.drawingAngleDeg
        BrushSensor.RANDOM_DAB -> Random(mixSeed(strokeSeed, dabIndex.toLong())).nextFloat()
        BrushSensor.RANDOM_STROKE -> Random(mixSeed(strokeSeed, 0x51A7E5L)).nextFloat()
    }

    private fun mixSeed(seed: Long, salt: Long): Long {
        var z = seed xor (salt + -7046029254386353131L)
        z = (z xor (z ushr 30)) * -4658895280553007687L
        z = (z xor (z ushr 27)) * -7723592293110705685L
        return z xor (z ushr 31)
    }
}
