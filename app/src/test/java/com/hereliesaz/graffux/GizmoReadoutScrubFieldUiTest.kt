package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.hereliesaz.graffitixr.common.model.RotationAxis
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.design.theme.DarkColorScheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Move and Transform readouts are ScrubFields (spec/3d-plane-layers.md): each axis's number calls its own setter,
 * an edge-on Move axis has no field, and Transform adds the scale field. Dragging and typing are the library's.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi", application = Application::class)
class GizmoReadoutScrubFieldUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val moves = mutableListOf<Pair<RotationAxis, Float>>()
    private val turns = mutableListOf<Pair<RotationAxis, Float>>()
    private val scales = mutableListOf<Float>()

    private fun show(panel: GizmoPanel) {
        rule.setContent {
            MaterialTheme(colorScheme = DarkColorScheme) {
                GizmoPanelUi(
                    panel = panel,
                    actions = GizmoPanelActions(
                        onWorldFrame = {},
                        onEachInPlace = {},
                        onMoveSet = { axis, v -> moves += axis to v },
                        onTurnSet = { axis, v -> turns += axis to v },
                        onScaleSet = { scales += it },
                    ),
                )
            }
        }
    }

    private fun panel(tool: Tool, edgeOn: List<RotationAxis> = emptyList(), scale: Int? = null) = GizmoPanel(
        tool = tool, hud = null, idle = listOf(24, -5, 7), edgeOn = edgeOn,
        worldFrame = false, eachInPlace = false, severalLayers = false, scalePercent = scale,
    )

    @Test
    fun `under Move each axis is a field that sets its own axis`() {
        show(panel(Tool.MOVE))
        rule.onNodeWithContentDescription("Move Y, scene pixels")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        assertEquals(listOf(RotationAxis.Y to 40f), moves)
    }

    @Test
    fun `an edge-on axis has no field and the others stay`() {
        show(panel(Tool.MOVE, edgeOn = listOf(RotationAxis.Z)))
        rule.onNodeWithTag("rotationGizmo.scrub.X").assertExists()
        rule.onNodeWithTag("rotationGizmo.scrub.Z").assertDoesNotExist()
    }

    @Test
    fun `under Transform the fields turn and the scale field sets a factor`() {
        show(panel(Tool.TRANSFORM, scale = 120))
        rule.onNodeWithContentDescription("Rotate X, degrees")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(90f) }
        rule.onNodeWithContentDescription("Scale, percent")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(150f) }
        assertEquals(listOf(RotationAxis.X to 90f), turns)
        assertEquals(listOf(1.5f), scales)
    }

    @Test
    fun `no scale field under Move`() {
        show(panel(Tool.MOVE, scale = 120))
        rule.onNodeWithTag("rotationGizmo.scrub.scale").assertDoesNotExist()
    }
}
