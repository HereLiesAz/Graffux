@file:Suppress("MaxLineLength", "CyclomaticComplexMethod")

package com.hereliesaz.graffux

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ModeBackLayersTest], [BackOrderUiTest] (behaviour, with the real screens) and [UpdatePromptTest] pin the pieces; this
 * is only the check that the pieces are plugged in, since MainActivity itself is not composed in tests. It fails if MainActivity, Settings or the launch
 * update prompt stop composing them: Back from the editor's modes, the Settings round trip, the privacy policy row, and
 * the update prompt's switch and snooze. Each rule has a mutation test that breaks that one piece of the real source.
 */
class BackWiringTest {
    private fun source(name: String): String =
        listOf(File("src/main/java/com/hereliesaz/graffux/$name"), File("app/src/main/java/com/hereliesaz/graffux/$name"))
            .first { it.exists() }.readText()
            .replace(Regex("(?ms)^\\s*/\\*.*?\\*/"), "")
            .replace(Regex("(?m)(?<!:)//.*$"), "")

    private fun mainProblems(main: String): List<String> = buildList {
        if (!main.contains("modeBackLayersAbove(modeBackState, modeBackActions) + listOf(")) add("modes above the chrome are Back layers")
        if (!main.contains(") + modeBackLayersBelow(modeBackState, modeBackActions)")) add("modes below the chrome are Back layers")
        if (!main.contains("warpSession = uiState.transformMode != TransformMode.FREEFORM && uiState.warpHandles.isNotEmpty()")) add("a warp session is a mode")
        if (!main.contains("loading = uiState.isLoading,")) add("a running operation is a mode")
        if (!main.contains("uiHidden = uiState.hideUiForCapture,")) add("hidden UI is a mode")
        if (!main.contains("animationOpen = uiState.isAnimationMode,")) add("Animation Assist is a mode")
        if (!main.contains("restoreUi = { vm.toggleHideUi() }")) add("Back restores the UI")
        if (!main.contains("closeAnimation = { vm.onToggleAnimationMode() }")) add("Back closes Animation Assist")
        if (!main.contains("onConfirm = { confirmStopOperation = false; vm.cancelLongOperations() }")) add("Back asks, then stops the operation")
        if (!main.contains("confirmLeaveWarp = false; vm.onApplyWarp()")) add("the warp prompt can apply")
        if (!main.contains("confirmLeaveWarp = false; vm.onCancelWarp()")) add("the warp prompt can discard")
        if (Regex("""showSettings = false; show(DocDialog|BgDialog|RailDesigner) = true""").findAll(main).count() != 3) add("Canvas size, Background and Rail designer open from Settings")
        if (!main.contains("settingsNav = settingsNav.settle(settingsPageOpen)")) add("each of those pages returns to Settings")
        if (!main.contains("val settingsPageOpen = showDocDialog || showBgDialog || showRailDesigner")) add("a Settings page is any of the three")
        if (!main.contains("scrollState = settingsScroll")) add("Settings keeps its scroll position across the round trip")
        if (!main.contains(").copy(newSheet = showNewSheet).top")) add("the New sheet owns Back")
        if (!main.contains("EditorBackHandler(backLayers, backTop)")) add("the list answers Back through the one owner")
        if (!main.contains("LocalBackOwner provides backTop")) add("the screens are told who owns Back")
        if (!main.contains("val backTop = backOwnersFor(")) add("MainActivity computes the owner through backOwnersFor")
        if (!main.contains("modes = modeBackState,")) add("a running operation or hidden UI owns Back")
        if (!main.contains("gate = projectGate,")) add("the project gate (front door or dialog) owns Back")
        if (!main.contains("railDesigner = showRailDesigner,") || !main.contains("settings = showSettings,")) add("the Rail designer and Settings own Back")
        if (!main.contains("backEnabled = backTop == BackOwner.PROJECT_GATE")) add("the project dialog answers Back only as the owner")
        if (!Regex("""FrontDoor\(\s*busy = [^\n]*\n\s*alerts = alerts,""").containsMatchIn(main)) add("a failed create is shown on the front door (its message host)")
        if (!main.contains("toolboxBackLayer(openToolboxes)")) add("Back folds an open toolbox")
    }

    @Test fun `the real MainActivity wires Back and the Settings round trip`() {
        assertEquals(emptyList<String>(), mainProblems(source("MainActivity.kt")))
    }

    @Test fun `without its message host a failed create is invisible under the opaque door`() {
        val main = source("MainActivity.kt")
        assertTrue(mainProblems(main.replace("                    alerts = alerts,\n", "")).isNotEmpty())
    }

    @Test fun `without the mode layers the app closes from them`() {
        val main = source("MainActivity.kt")
        assertTrue(mainProblems(main.replace("modeBackLayersAbove(modeBackState, modeBackActions) + listOf(", "listOf(")).isNotEmpty())
        assertTrue(mainProblems(main.replace(") + modeBackLayersBelow(modeBackState, modeBackActions)", ")")).isNotEmpty())
    }

    @Test fun `without the return a Settings sub-page lands on the editor`() {
        val main = source("MainActivity.kt")
        assertTrue(mainProblems(main.replace("settingsNav = settingsNav.settle(settingsPageOpen)", "")).isNotEmpty())
        assertTrue(mainProblems(main.replace("showSettings = false; showDocDialog = true", "showDocDialog = true")).isNotEmpty())
    }

    @Test fun `without the warp prompt Back is dropped`() {
        val main = source("MainActivity.kt")
        assertTrue(mainProblems(main.replace("confirmLeaveWarp = false; vm.onApplyWarp()", "confirmLeaveWarp = false")).isNotEmpty())
    }

    private fun policyProblems(settings: String, update: String): List<String> = buildList {
        if (!settings.contains("PrivacyPolicyRow()")) add("Settings shows the privacy policy")
        if (!settings.contains("R.raw.notice_libraries")) add("the notices list the libraries")
        if (!update.contains("PrivacyConsent.shouldCheckForUpdateOnLaunch(")) add("the launch check honours the switch and the snooze")
        if (!update.contains("PrivacyConsent.snoozeUpdatePrompt(")) add("Later snoozes")
    }

    @Test fun `the real Settings and update prompt are wired`() {
        assertEquals(emptyList<String>(), policyProblems(source("SettingsScreen.kt"), source("AppUpdateUi.kt")))
    }

    @Test fun `without the pieces the policy is unreachable and the check cannot be stopped`() {
        val settings = source("SettingsScreen.kt")
        val update = source("AppUpdateUi.kt")
        assertTrue(policyProblems(settings.replace("PrivacyPolicyRow()", ""), update).isNotEmpty())
        assertTrue(policyProblems(settings, update.replace("PrivacyConsent.shouldCheckForUpdateOnLaunch(", "true || (")).isNotEmpty())
        assertTrue(policyProblems(settings, update.replace("PrivacyConsent.snoozeUpdatePrompt(", "unused(")).isNotEmpty())
    }

    /** EditorUi's two docked panels (Transform, Extensions) must each register through dockedPanelSurface. */
    private fun editorUiProblems(editorUi: String): List<String> = buildList {
        val uses = Regex("""\.dockedPanelSurface\(\w+Trigger\)""").findAll(editorUi).count()
        if (uses != 2) add("both docked panels register as press-away surfaces (found $uses)")
        if (!Regex("""\.padding\(horizontal = (?:16\.dp|Gx\.Space\.s16)\)\s*\.dockedPanelSurface\(transformTrigger\)""").containsMatchIn(editorUi)) add("the Transform panel registers")
        if (!Regex("""\.padding\(horizontal = (?:16\.dp|Gx\.Space\.s16)\)\s*\.dockedPanelSurface\(extensionsTrigger\)""").containsMatchIn(editorUi)) add("the Extensions panel registers")
    }

    private fun editorUi(): String =
        listOf(
            File("../feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/EditorUi.kt"),
            File("feature/editor/src/main/java/com/hereliesaz/graffitixr/feature/editor/EditorUi.kt"),
        ).first { it.exists() }.readText()
            .replace(Regex("(?ms)^\\s*/\\*.*?\\*/"), "")
            .replace(Regex("(?m)(?<!:)//.*$"), "")

    @Test fun `the real EditorUi registers both docked panels (SurfaceBackUiTest pins what registering does)`() {
        assertEquals(emptyList<String>(), editorUiProblems(editorUi()))
    }

    @Test fun `without the registration a docked panel is not a surface`() {
        val ui = editorUi()
        assertTrue(editorUiProblems(ui.replace(".dockedPanelSurface(transformTrigger) { actions.onDismissPanel() }", "")).isNotEmpty())
        assertTrue(editorUiProblems(ui.replace(".dockedPanelSurface(extensionsTrigger) { actions.onDismissPanel() }", "")).isNotEmpty())
    }
}
