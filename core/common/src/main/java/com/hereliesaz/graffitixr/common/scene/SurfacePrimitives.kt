package com.hereliesaz.graffitixr.common.scene

/**
 * Built-in ready-made shapes for the shape menu: cube, cone, sphere. Each is a [SurfacePayload] built through
 * [SurfacePayload.parse], so it passes the same validation as a pack's surface and inserts the same way.
 */
object SurfacePrimitives {
    /** The built-in shapes, in menu order. */
    enum class Kind(val label: String) { CUBE("Cube"), CONE("Cone"), SPHERE("Sphere") }

    private const val LO = 0.02f
    private const val HI = 0.98f
    private const val MID = 0.5f

    /** The [kind] as a surface payload. */
    fun of(kind: Kind): SurfacePayload {
        val parsed = when (kind) {
            Kind.CUBE -> SurfacePayload.parse(box())
            Kind.CONE -> SurfaceRevolve.lathe(kind.label, listOf(MID to LO, HI to HI), MID)
            Kind.SPHERE -> SurfaceRevolve.lathe(kind.label, semicircle(), MID)
        }
        return (parsed as SurfaceParse.Ok).payload
    }

    private fun box(): String {
        val square = listOf(LO to LO, HI to LO, HI to HI, LO to HI, LO to LO)
        return SurfaceRevolve.json(Kind.CUBE.label, square, square, square)
    }

    private fun semicircle(): List<Pair<Float, Float>> {
        val steps = 16
        return (0..steps).map {
            val a = Math.PI * it / steps
            (MID + 0.48f * kotlin.math.sin(a).toFloat()) to (MID - 0.48f * kotlin.math.cos(a).toFloat())
        }
    }
}
