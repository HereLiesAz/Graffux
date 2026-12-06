package com.hereliesaz.graffitixr.common.serialization

import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.unit.IntSize
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

object UriSerializer : KSerializer<Uri> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Uri", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Uri) {
        encoder.encodeString(value.toString())
    }

    override fun deserialize(decoder: Decoder): Uri {
        return Uri.parse(decoder.decodeString())
    }
}

object OffsetSerializer : KSerializer<Offset> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Offset", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Offset) {
        // Reading .x/.y on Offset.Unspecified throws in Compose, and NaN/Infinity components
        // would only round-trip to garbage; persist Zero so a save can never crash on them.
        val safe = if (value.isSpecified && value.x.isFinite() && value.y.isFinite()) value else Offset.Zero
        encoder.encodeString("${safe.x},${safe.y}")
    }

    override fun deserialize(decoder: Decoder): Offset {
        val string = decoder.decodeString()
        val parts = string.split(",")
        return if (parts.size == 2) {
            try {
                val x = parts[0].toFloat()
                val y = parts[1].toFloat()
                // "NaN"/"Infinity" parse as floats; serialize never writes them, so they are not valid input.
                if (x.isFinite() && y.isFinite()) Offset(x, y) else Offset.Zero
            } catch (e: NumberFormatException) {
                Offset.Zero
            }
        } else {
            Offset.Zero
        }
    }
}

/**
 * [IntSize] as "w,h".
 *
 * A saved selection carries the canvas it was drawn against — its polygons are screen-space and mean
 * nothing without it — so persisting one means persisting this.
 */
object IntSizeSerializer : KSerializer<IntSize> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("IntSize", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: IntSize) {
        encoder.encodeString("${value.width},${value.height}")
    }

    override fun deserialize(decoder: Decoder): IntSize {
        val parts = decoder.decodeString().split(",")
        return if (parts.size == 2) {
            try {
                IntSize(parts[0].toInt(), parts[1].toInt())
            } catch (e: NumberFormatException) {
                IntSize.Zero
            }
        } else {
            IntSize.Zero
        }
    }
}

object BlendModeSerializer : KSerializer<BlendMode> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("BlendMode", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: BlendMode) {
        val name = when (value) {
            BlendMode.Clear -> "Clear"
            BlendMode.Src -> "Src"
            BlendMode.Dst -> "Dst"
            BlendMode.SrcOver -> "SrcOver"
            BlendMode.DstOver -> "DstOver"
            BlendMode.SrcIn -> "SrcIn"
            BlendMode.DstIn -> "DstIn"
            BlendMode.SrcOut -> "SrcOut"
            BlendMode.DstOut -> "DstOut"
            BlendMode.SrcAtop -> "SrcAtop"
            BlendMode.DstAtop -> "DstAtop"
            BlendMode.Xor -> "Xor"
            BlendMode.Plus -> "Plus"
            BlendMode.Modulate -> "Modulate"
            BlendMode.Screen -> "Screen"
            BlendMode.Overlay -> "Overlay"
            BlendMode.Darken -> "Darken"
            BlendMode.Lighten -> "Lighten"
            BlendMode.ColorDodge -> "ColorDodge"
            BlendMode.ColorBurn -> "ColorBurn"
            BlendMode.Hardlight -> "Hardlight"
            BlendMode.Softlight -> "Softlight"
            BlendMode.Difference -> "Difference"
            BlendMode.Exclusion -> "Exclusion"
            BlendMode.Multiply -> "Multiply"
            BlendMode.Hue -> "Hue"
            BlendMode.Saturation -> "Saturation"
            BlendMode.Color -> "Color"
            BlendMode.Luminosity -> "Luminosity"
            else -> "SrcOver"
        }
        encoder.encodeString(name)
    }

    override fun deserialize(decoder: Decoder): BlendMode {
        return when (decoder.decodeString()) {
            "Clear" -> BlendMode.Clear
            "Src" -> BlendMode.Src
            "Dst" -> BlendMode.Dst
            "SrcOver" -> BlendMode.SrcOver
            "DstOver" -> BlendMode.DstOver
            "SrcIn" -> BlendMode.SrcIn
            "DstIn" -> BlendMode.DstIn
            "SrcOut" -> BlendMode.SrcOut
            "DstOut" -> BlendMode.DstOut
            "SrcAtop" -> BlendMode.SrcAtop
            "DstAtop" -> BlendMode.DstAtop
            "Xor" -> BlendMode.Xor
            "Plus" -> BlendMode.Plus
            "Modulate" -> BlendMode.Modulate
            "Screen" -> BlendMode.Screen
            "Overlay" -> BlendMode.Overlay
            "Darken" -> BlendMode.Darken
            "Lighten" -> BlendMode.Lighten
            "ColorDodge" -> BlendMode.ColorDodge
            "ColorBurn" -> BlendMode.ColorBurn
            "Hardlight", "HardLight" -> BlendMode.Hardlight
            "Softlight", "SoftLight" -> BlendMode.Softlight
            "Difference" -> BlendMode.Difference
            "Exclusion" -> BlendMode.Exclusion
            "Multiply" -> BlendMode.Multiply
            "Hue" -> BlendMode.Hue
            "Saturation" -> BlendMode.Saturation
            "Color" -> BlendMode.Color
            "Luminosity" -> BlendMode.Luminosity
            else -> BlendMode.SrcOver
        }
    }
}

/**
 * A plain [Float] model field that must never make a save throw. kotlinx.serialization's default
 * Json rejects NaN/Infinity, so one NaN from a degenerate gesture (a 0/0 pinch scale) would fail
 * every later save and autosave; like [OffsetSerializer], a non-finite value is persisted as the
 * field's neutral default instead. The wire format is an ordinary float.
 */
abstract class FiniteFloatSerializer(private val fallback: Float) : KSerializer<Float> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FiniteFloat$fallback", PrimitiveKind.FLOAT)

    override fun serialize(encoder: Encoder, value: Float) =
        encoder.encodeFloat(if (value.isFinite()) value else fallback)

    override fun deserialize(decoder: Decoder): Float =
        decoder.decodeFloat().let { if (it.isFinite()) it else fallback }
}

/** [FiniteFloatSerializer] for fields whose neutral value is 0 (rotation, brightness, sizes). */
object FiniteFloatOrZeroSerializer : FiniteFloatSerializer(0f)

/** [FiniteFloatSerializer] for fields whose neutral value is 1 (scale, opacity, multipliers). */
object FiniteFloatOrOneSerializer : FiniteFloatSerializer(1f)
