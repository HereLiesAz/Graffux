package com.hereliesaz.graffitixr.common.azphalt

import kotlin.math.hypot
import kotlin.random.Random

private const val AIRBRUSH_SEED_SALT = 0x4149524252534831L // "AIRBRSH1"

/**
 * Most held dabs one input-sample gap may deposit. A held pen followed by a huge uptime jump (a
 * stalled stream, a clock step) would otherwise emit one dab per interval across the whole gap.
 * Past the cap the backlog is dropped and the cadence restarts at the sample. Shared by the
 * incremental generator so live and replay stay identical.
 */
internal const val MAX_HELD_DABS_PER_GAP = 512

/**
 * Krita-style airbrush/build-up primitive: while the stylus or finger is held roughly still,
 * paint keeps depositing over time rather than only while the pointer moves. [BrushStamps]'
 * dab-placement loops (`dabs`/`dynamicDabs`) are arc-length driven and never revisit the same
 * position twice, so a held-still pointer alone produces at most one dab there. This primitive
 * produces the *additional* dabs a held pointer should generate; a caller concatenates them with
 * the normal movement-driven dabs from `dynamicDabs`.
 *
 * Deliberately out of scope here, and documented rather than silently skipped: perpendicular/
 * longitudinal scatter, distance-based rotation, and masked/dual-tip resolution are not applied
 * to held dabs — each would need either a synthetic "distance travelled" value or its own design
 * decision about what "distance" even means while the brush is stationary. Held dabs use plain
 * size/opacity jitter, sensor dynamics, and colour-source resolution only.
 */
object AirbrushEngine {

    /**
     * @param dabsPerSecond deposit cadence while held; a non-positive value disables airbrush
     *   entirely (returns an empty list, matching a brush with no airbrush behavior configured).
     * @param stillnessRadiusPx a sample counts as "held" if it stays within this radius of the
     *   current run's anchor position; movement past that radius starts a new anchor and resets
     *   the deposit cadence from there.
     */
    fun heldDabs(
        samples: List<BrushSample>,
        diameterPx: Float,
        brush: AzphaltBrush,
        dabsPerSecond: Float,
        stillnessRadiusPx: Float,
        seed: Long,
    ): List<Dab> {
        val real = samples.filterNot { it.predicted }
        val diameter = diameterPx.coerceAtLeast(0f)
        if (dabsPerSecond <= 0f || diameter <= 0f || real.size < 2) return emptyList()

        // Double ms: Float stops resolving whole milliseconds past 2^24 ms (4.7 h of uptime).
        val intervalMs = (1000.0 / dabsPerSecond).coerceAtLeast(1.0)
        val baseRadius = diameter / 2f
        val rng = Random(seed xor AIRBRUSH_SEED_SALT)
        val startTime = real.first().uptimeMillis
        val out = ArrayList<Dab>()

        var anchor = real.first()
        var nextEmitTime = anchor.uptimeMillis.toDouble() + intervalMs
        var index = 0

        for (i in 1 until real.size) {
            val sample = real[i]
            val dist = hypot(sample.x - anchor.x, sample.y - anchor.y)
            if (dist > stillnessRadiusPx) {
                // Movement broke the held run; the new sample becomes the next anchor and the
                // deposit cadence restarts from here.
                anchor = sample
                nextEmitTime = anchor.uptimeMillis.toDouble() + intervalMs
                continue
            }
            var emittedInGap = 0
            while (nextEmitTime < sample.uptimeMillis.toDouble()) {
                if (emittedInGap++ >= MAX_HELD_DABS_PER_GAP) {
                    nextEmitTime = sample.uptimeMillis.toDouble() + intervalMs
                    break
                }
                val heldSample = anchor.copy(uptimeMillis = nextEmitTime.toLong(), predicted = false)
                val dynamic = BrushSensorEngine.resolve(heldSample, brush.dynamics, startTime, seed, index)
                val sizeR = rng.nextFloat()
                val opacR = rng.nextFloat()
                val radius = baseRadius * dynamic.sizeMultiplier * (1f - brush.sizeJitter * sizeR)
                val alpha = (
                    brush.opacity * dynamic.opacityMultiplier * (1f - brush.opacityJitter * opacR)
                    ).coerceIn(0f, 1f)
                out.add(
                    Dab(
                        x = anchor.x,
                        y = anchor.y,
                        radius = radius.coerceAtLeast(0f),
                        alpha = alpha,
                        angleDeg = brush.angle + dynamic.rotationOffsetDeg,
                        tipRatio = brush.tipRatio,
                        // Dab.hardness defaults to 1 (a hard disc). Held dabs must carry the
                        // brush's own falloff, exactly as movement dabs do (BrushStamps), or a pause
                        // stamps a flat, hard-edged disc on top of a soft stroke.
                        hardness = (brush.hardness * dynamic.hardnessMultiplier).coerceIn(0f, 1f),
                        flowMultiplier = dynamic.flowMultiplier,
                        hueShiftDeg = dynamic.hueShiftDeg,
                        saturationMultiplier = dynamic.saturationMultiplier,
                        valueMultiplier = dynamic.valueMultiplier,
                        colorMix = (dynamic.mixValue ?: brush.colorMix).coerceIn(0f, 1f),
                        sourceRandom = rng.nextFloat(),
                    )
                )
                index++
                nextEmitTime += intervalMs
            }
        }
        return out
    }
}
