@file:Suppress("MaxLineLength")

package com.hereliesaz.graffux

import com.hereliesaz.graffitixr.design.R as DesignR
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.hereliesaz.graffitixr.common.model.Layer
import com.hereliesaz.graffitixr.common.photo.PhotoSlider
import com.hereliesaz.graffitixr.common.photo.SliderFormat
import com.hereliesaz.graffitixr.design.theme.Gx
import com.hereliesaz.graffitixr.feature.editor.EditorViewModel

/**
 * The active layer's own opacity, brightness, contrast and saturation: the four knobs of the legacy docked
 * adjustments panel, as the menu's "Layer" photo page. They edit the plain layer itself (`Layer.opacity` and friends,
 * which still render and export); the Light and Colour pages edit adjustment layers instead, so these are the only
 * way to see or reset a plain layer's own values.
 */
internal data class LayerKnobs(val opacity: Float, val brightness: Float, val contrast: Float, val saturation: Float) {
    companion object {
        val Default = LayerKnobs(opacity = 1f, brightness = 0f, contrast = 1f, saturation = 1f)

        fun of(layer: Layer?): LayerKnobs =
            layer?.let { LayerKnobs(it.opacity, it.brightness, it.contrast, it.saturation) } ?: Default
    }
}

/**
 * The editor calls the Layer page makes: the reducer intents the legacy knob row used, as an interface tests can
 * fake.
 */
internal interface LayerKnobActions {
    /** A gesture begins (one undo step). */
    fun start()
    fun end()
    fun opacity(value: Float)
    fun brightness(value: Float)
    fun contrast(value: Float)
    fun saturation(value: Float)

    /** Every knob back to its resting value, as one undo step. */
    fun resetAll() {
        start()
        opacity(LayerKnobs.Default.opacity)
        brightness(LayerKnobs.Default.brightness)
        contrast(LayerKnobs.Default.contrast)
        saturation(LayerKnobs.Default.saturation)
        end()
    }
}

internal fun EditorViewModel.layerKnobActions(): LayerKnobActions = object : LayerKnobActions {
    override fun start() = onAdjustmentStart()
    override fun end() = onAdjustmentEnd()
    override fun opacity(value: Float) = onOpacityChanged(value)
    override fun brightness(value: Float) = onBrightnessChanged(value)
    override fun contrast(value: Float) = onContrastChanged(value)
    override fun saturation(value: Float) = onSaturationChanged(value)
}

/** What the Layer page reads and calls. */
internal class LayerKnobsContext(val knobs: LayerKnobs, val actions: LayerKnobActions)

/** The four knobs as slider rows (percent, as the legacy knobs showed them), in a column that scrolls. */
@Suppress("FunctionNaming")
@Composable
internal fun LayerKnobsBody(context: LayerKnobsContext, drag: PhotoDrag, modifier: Modifier = Modifier) {
    val rows = listOf(
        LayerKnobRow(
            "layer.opacity", stringResource(DesignR.string.adj_opacity), 0f, PERCENT, PERCENT,
            context.knobs.opacity, context.actions::opacity,
        ),
        LayerKnobRow(
            "layer.brightness", stringResource(DesignR.string.adj_brightness), -PERCENT, PERCENT, 0f,
            context.knobs.brightness, context.actions::brightness,
        ),
        LayerKnobRow(
            "layer.contrast", stringResource(DesignR.string.adj_contrast), 0f, 2 * PERCENT, PERCENT,
            context.knobs.contrast, context.actions::contrast,
        ),
        LayerKnobRow(
            "layer.saturation", stringResource(DesignR.string.adj_saturation), 0f, 2 * PERCENT, PERCENT,
            context.knobs.saturation, context.actions::saturation,
        ),
    )
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState(), enabled = !drag.active).padding(vertical = Gx.Space.s8),
    ) {
        rows.forEach { row ->
            PhotoSliderRow(
                slider = row.slider,
                value = row.percent,
                dragging = drag.sliderId == row.slider.id,
                hidden = drag.active && drag.sliderId != row.slider.id,
                onStart = {
                    drag.sliderId = row.slider.id
                    context.actions.start()
                },
                onChange = { row.set(it / PERCENT) },
                onEnd = {
                    drag.sliderId = null
                    context.actions.end()
                },
                onReset = {
                    context.actions.start()
                    row.set(row.slider.default / PERCENT)
                    context.actions.end()
                },
            )
        }
    }
}

private const val PERCENT = 100f

@Suppress("LongParameterList")
private class LayerKnobRow(
    id: String,
    label: String,
    min: Float,
    max: Float,
    default: Float,
    value: Float,
    val set: (Float) -> Unit,
) {
    val slider = PhotoSlider(id, label, min, max, default, SliderFormat.PLAIN)
    val percent = value * PERCENT
}
