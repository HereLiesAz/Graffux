@file:Suppress("MaxLineLength", "LongMethod", "LargeClass", "TooManyFunctions")

package com.hereliesaz.graffux

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.hereliesaz.graffitixr.common.azphalt.BuiltInBrushes
import com.hereliesaz.graffitixr.common.model.CarouselItemSettings
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.common.model.SelectionShape
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.DispatcherProvider
import com.hereliesaz.graffitixr.common.util.StabilizerAlgorithm
import com.hereliesaz.graffitixr.domain.repository.SettingsRepository
import com.hereliesaz.graffitixr.design.components.LocalOpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.LocalSurfaceAnchor
import com.hereliesaz.graffitixr.design.components.OpenSurfaceHost
import com.hereliesaz.graffitixr.design.components.OpenSurfaceKind
import com.hereliesaz.graffitixr.design.components.SurfaceAnchor
import com.hereliesaz.graffitixr.design.components.openSurface
import com.hereliesaz.graffitixr.design.components.trackSurfaceAnchor
import com.hereliesaz.graffitixr.feature.editor.ProjectGateDialog
import com.hereliesaz.graffitixr.feature.editor.ProjectGateState
import com.hereliesaz.graffitixr.feature.editor.util.ColorSmudgeEngine
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * System Back through the real screens, in the order spec/chrome-layout.md gives it. Each test composes the production
 * [EditorBackHandler] (MainActivity's one list handler) first and then the real screen, in the order MainActivity
 * composes them, and presses Back through the activity's dispatcher, so which handler answers is the real answer:
 *
 * - a running operation, then hidden UI, outrank everything, Settings, the Rail designer, an expanded hero card and
 *   the project dialog included (before [BackOwners] those four registered their handlers later than the list and so
 *   won, and Back never reached "Stop this?" or Restore UI);
 * - then the project dialog, the Rail designer, Settings, the expanded hero card, and last the list: surfaces, menus,
 *   windows, panels and the sheet, then Animation and Warp.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = Application::class)
class BackOrderUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val log = mutableListOf<String>()
    private val surfaceHost = OpenSurfaceHost()
    private val anchor = SurfaceAnchor()

    // What is up. Each is state the host reads in composition, as MainActivity's are.
    private var loading by mutableStateOf(false)
    private var uiHidden by mutableStateOf(false)
    private var menuOpen by mutableStateOf(false)
    private var animationOpen by mutableStateOf(false)
    private var settingsOpen by mutableStateOf(false)
    private var designerOpen by mutableStateOf(false)
    private var gateUp by mutableStateOf(false)
    private var gateCancellable by mutableStateOf(true)
    private var surfaceUp by mutableStateOf(false)
    private var newSheetUp by mutableStateOf(false)
    private var heroCarousel by mutableStateOf(false)
    private val expansion = HeroExpansion()

    private val actions = ModeBackActions(
        onLoading = { log += "stop?" },
        restoreUi = { log += "restore"; uiHidden = false },
        closeAnimation = { log += "animation"; animationOpen = false },
        askWarp = { log += "warp" },
    )

    private val settingsVm by lazy {
        val d: CoroutineDispatcher = UnconfinedTestDispatcher()
        val dispatchers = object : DispatcherProvider {
            override val main = d
            override val io = d
            override val default = d
            override val unconfined = d
        }
        SettingsViewModel(mockk<SettingsRepository>(relaxed = true), dispatchers)
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private val brush = BuiltInBrushes.presets[2]
    private val heroKey = "builtin.${brush.name}"
    private val stored = mutableStateMapOf(heroKey to CarouselItemSettings(size = 20f))

    @Composable
    private fun Hero() {
        val inputs = CarouselInputs(
            activeTool = Tool.BRUSH, activeBrushName = brush.name, builtInBrushes = BuiltInBrushes.presets,
            customBrushes = emptyList(), extensionBrushes = emptyList(), stabilizerLevel = 0,
            stabilizerAlgorithm = StabilizerAlgorithm.STREAMLINE, smudgeMode = ColorSmudgeEngine.Mode.DULLING,
            selectionShape = SelectionShape.ELLIPSE,
        )
        Box(Modifier.fillMaxSize().background(Color(0xFF8A8A8A))) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                BottomCarousel(
                    ui = CarouselUi(CarouselCategory.BRUSHES, sheetOpen = true),
                    onUiChange = {},
                    content = CarouselContent(
                        entries = carouselEntries(CarouselCategory.BRUSHES, inputs),
                        brushColor = Color.White,
                        secondaryColor = Color.Red,
                        extensionPreviews = emptyMap(),
                        heroState = HeroAdjustmentState(
                            brushSize = 50f, brushFlow = 1f, brushOpacity = 1f, brushFeathering = 0f,
                            smudgeRate = 0.5f, stabilizerLevel = 0, magicWandTolerance = 32,
                        ),
                        itemSettings = { e -> carouselSettingsKey(e)?.let { carouselItemSettingsFor(it, stored) } },
                        onAdjust = { _, _, _ -> },
                        onMore = {},
                    ),
                    onEntryClick = {},
                    onToggleFavorite = {},
                    expansion = expansion,
                )
            }
            ExpandedHeroLayer(expansion)
        }
    }

    /**
     * MainActivity's frame: the list handler first, then the screens that are up, each given the owner. [extra] is
     * list layers a test adds (a surface, a menu). The owners are computed exactly as MainActivity computes them.
     */
    private fun compose() {
        rule.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalOpenSurfaceHost provides surfaceHost, LocalSurfaceAnchor provides anchor) {
                    val modes = ModeBackState(loading = loading, uiHidden = uiHidden, animationOpen = animationOpen)
                    val top = backOwnersFor(
                        modes = modes,
                        gate = if (gateUp) ProjectGateState("Untitled 1", cancellable = gateCancellable) else null,
                        railDesigner = designerOpen,
                        settings = settingsOpen,
                        expandedHeroCard = heroCarousel && expansion.expandedKey != null,
                    ).copy(newSheet = newSheetUp).top
                    val layers = modeBackLayersAbove(modes, actions) + listOf(
                        BackLayer(menuOpen) { log += "menu"; menuOpen = false },
                    ) + surfaceBackLayer(surfaceHost) + modeBackLayersBelow(modes, actions)
                    EditorBackHandler(layers, top)
                    CompositionLocalProvider(LocalBackOwner provides top) {
                        Box(Modifier.fillMaxSize().trackSurfaceAnchor(anchor)) {
                            if (heroCarousel) Hero()
                            if (surfaceUp) {
                                Box(Modifier.size(100.dp).openSurface(OpenSurfaceKind.LightDismiss, { log += "surface"; surfaceUp = false }))
                            }
                            if (settingsOpen) {
                                SettingsScreen(
                                    vm = settingsVm, appVersion = "test", onClose = { log += "settings"; settingsOpen = false },
                                    onDocumentSize = {}, onBackground = {}, onRailDesigner = {},
                                )
                            }
                            if (designerOpen) {
                                RailDesigner(
                                    layout = RailLayout.DEFAULT, rightHanded = true, onChange = {}, onReset = {},
                                    onClose = { log += "designer"; designerOpen = false },
                                )
                            }
                            if (gateUp && gateCancellable) {
                                ProjectGateDialog(
                                    state = ProjectGateState("Untitled 1", cancellable = true), onLoad = {}, onSave = { _, _, _ -> },
                                    onCancel = { log += "gate"; gateUp = false },
                                    backEnabled = top == BackOwner.PROJECT_GATE,
                                )
                            }
                            if (gateUp && !gateCancellable) FrontDoor(busy = false, onDraw = {}, onPhoto = {})
                            if (newSheetUp) {
                                NewProjectSheet(
                                    recent = emptyList(),
                                    actions = NewProjectActions(
                                        onPreset = {}, onOpenRecent = {}, onMoreOptions = {},
                                        onDismiss = { log += "sheet"; newSheetUp = false },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun expandHero() {
        heroCarousel = true
        rule.waitForIdle()
        // Brush cards have no More: a swipe up on the hero grows it in place.
        rule.onNodeWithTag("carousel.card.HERO", useUnmergedTree = true).performTouchInput {
            swipeUp(startY = bottom - 10f, endY = top - 200f, durationMillis = 150)
        }
        rule.waitForIdle()
        assertEquals(1, rule.onAllNodesWithTag("carousel.expanded", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    // ---- Settings ----

    @Test fun `Settings open, Back closes Settings and not the menu under it`() {
        menuOpen = true
        settingsOpen = true
        compose()
        back()
        assertEquals(listOf("settings"), log)
        assertTrue("the menu is still open for the next Back", menuOpen)
        back()
        assertEquals(listOf("settings", "menu"), log)
    }

    @Test fun `a running operation is asked about before Settings closes`() {
        loading = true
        settingsOpen = true
        compose()
        back()
        assertEquals(listOf("stop?"), log)
        assertTrue("Settings stays up under the question", settingsOpen)
    }

    @Test fun `hidden UI is restored before Settings closes`() {
        uiHidden = true
        settingsOpen = true
        compose()
        back()
        assertEquals(listOf("restore"), log)
        back()
        assertEquals(listOf("restore", "settings"), log)
    }

    // ---- Rail designer ----

    @Test fun `the Rail designer closes on Back, ahead of Settings and the list`() {
        designerOpen = true
        menuOpen = true
        compose()
        back()
        assertEquals(listOf("designer"), log)
    }

    @Test fun `a running operation is asked about before the Rail designer closes`() {
        loading = true
        designerOpen = true
        compose()
        back()
        assertEquals(listOf("stop?"), log)
        assertTrue(designerOpen)
    }

    // ---- Expanded hero card ----

    @Test fun `an expanded hero card collapses on Back and the sheet stays`() {
        compose()
        expandHero()
        back()
        assertEquals("collapsed", 0, rule.onAllNodesWithTag("carousel.expanded", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue("the carousel itself is still up", rule.onAllNodesWithTag("carousel.card.HERO", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(log.isEmpty())
    }

    @Test fun `a running operation is asked about before the hero card collapses`() {
        compose()
        expandHero()
        loading = true
        rule.waitForIdle()
        back()
        assertEquals(listOf("stop?"), log)
        assertEquals("the card stays open under the question", 1, rule.onAllNodesWithTag("carousel.expanded", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    // ---- Project gate ----

    @Test fun `the cancellable project dialog cancels on Back`() {
        gateUp = true
        menuOpen = true
        compose()
        back()
        assertEquals(listOf("gate"), log)
    }

    @Test fun `a running operation is asked about before the project dialog cancels`() {
        loading = true
        gateUp = true
        compose()
        back()
        assertEquals(listOf("stop?"), log)
        assertTrue(gateUp)
    }

    @Test fun `at the first-run front door no handler is enabled, so Back leaves the app instead of being swallowed`() {
        gateUp = true
        gateCancellable = false
        menuOpen = false
        compose()
        // The door is a modal surface, which on its own holds the surface Back layer up and swallows Back.
        assertTrue("the modal does hold the surface layer", surfaceBackLayer(surfaceHost).open)
        assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
        back()
        assertTrue("Back reached the Activity and it finished", rule.activity.isFinishing)
        assertEquals(emptyList<String>(), log)
    }

    @Test fun `a running operation is still asked about over the front door`() {
        gateUp = true
        gateCancellable = false
        loading = true
        compose()
        back()
        assertEquals(listOf("stop?"), log)
    }

    // ---- New project sheet ----

    @Test fun `the New sheet over Settings closes alone on Back, then Settings closes`() {
        settingsOpen = true
        newSheetUp = true
        compose()
        back()
        assertEquals(listOf("sheet"), log)
        assertTrue("Settings is still up for the next Back", settingsOpen)
        back()
        assertEquals(listOf("sheet", "settings"), log)
    }

    @Test fun `the New sheet over the Rail designer and a menu closes first`() {
        designerOpen = true
        menuOpen = true
        newSheetUp = true
        compose()
        back()
        assertEquals(listOf("sheet"), log)
        assertTrue(designerOpen)
        assertTrue(menuOpen)
    }

    @Test fun `a running operation is still asked about over the New sheet`() {
        loading = true
        newSheetUp = true
        compose()
        back()
        assertEquals(listOf("stop?"), log)
        assertTrue("the sheet stays under the question", newSheetUp)
    }

    // ---- Surface open, mode layers ----

    @Test fun `an open surface that answers Back closes on Back, after a menu and before the layers under it`() {
        // MainActivity lists its menus above the surface layer, so a menu opened over a surface closes first.
        surfaceUp = true
        menuOpen = true
        animationOpen = true
        compose()
        back()
        assertEquals(listOf("menu"), log)
        back()
        assertEquals(listOf("menu", "surface"), log)
        back()
        assertEquals(listOf("menu", "surface", "animation"), log)
    }

    @Test fun `hidden UI is restored before an open surface closes`() {
        surfaceUp = true
        uiHidden = true
        compose()
        back()
        assertEquals(listOf("restore"), log)
        back()
        assertEquals(listOf("restore", "surface"), log)
    }

    @Test fun `the mode layers keep their order inside the list, with a menu between them`() {
        loading = true
        uiHidden = true
        menuOpen = true
        animationOpen = true
        compose()
        back()
        assertEquals(listOf("stop?"), log)
        loading = false
        rule.waitForIdle()
        back()
        assertEquals(listOf("stop?", "restore"), log)
        back()
        assertEquals("then the menu, then Animation", listOf("stop?", "restore", "menu"), log)
        back()
        assertEquals(listOf("stop?", "restore", "menu", "animation"), log)
        assertFalse("nothing open: Back is the Activity's", rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    @Test fun `with everything up Back unwinds in the documented order`() {
        loading = true
        uiHidden = true
        gateUp = true
        designerOpen = true
        settingsOpen = true
        menuOpen = true
        compose()
        back()
        loading = false
        rule.waitForIdle()
        repeat(5) { back() }
        assertEquals(listOf("stop?", "restore", "gate", "designer", "settings", "menu"), log)
    }

    // ---- The pure order ----

    @Test fun `BackOwners names one owner, in order`() {
        assertEquals(BackOwner.EDITOR, BackOwners().top)
        assertEquals(BackOwner.HERO_CARD, BackOwners(expandedHeroCard = true).top)
        assertEquals(BackOwner.SETTINGS, BackOwners(settings = true, expandedHeroCard = true).top)
        assertEquals(BackOwner.RAIL_DESIGNER, BackOwners(railDesigner = true, settings = true).top)
        assertEquals(BackOwner.PROJECT_GATE, BackOwners(cancellableProjectGate = true, railDesigner = true).top)
        assertEquals(BackOwner.NEW_SHEET, BackOwners(newSheet = true, railDesigner = true, settings = true).top)
        assertEquals(BackOwner.PROJECT_GATE, BackOwners(newSheet = true, cancellableProjectGate = true).top)
        assertEquals(BackOwner.FRONT_DOOR, BackOwners(frontDoor = true, settings = true).top)
        assertEquals(BackOwner.MODE, BackOwners(longOperationOrHiddenUi = true, cancellableProjectGate = true).top)
    }
}
