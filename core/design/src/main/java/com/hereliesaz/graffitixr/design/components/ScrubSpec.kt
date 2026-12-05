package com.hereliesaz.graffitixr.design.components

/**
 * What a [ScrubField] can hold and how far a drag moves it: the values it takes ([range], clamped), the grid they snap
 * to ([step], 0 for continuous, from the range's start) and how much one dp of drag changes the value ([valuePerDp]).
 */
data class ScrubSpec(
    val range: ClosedFloatingPointRange<Float>,
    val step: Float = 1f,
    val valuePerDp: Float = 1f,
)
