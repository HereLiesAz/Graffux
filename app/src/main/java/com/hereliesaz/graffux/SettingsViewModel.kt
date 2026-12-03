package com.hereliesaz.graffux

import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hereliesaz.graffitixr.common.DispatcherProvider
import com.hereliesaz.graffitixr.common.model.DEFAULT_CANVAS_BACKGROUND
import com.hereliesaz.graffitixr.common.model.DEFAULT_GESTURE_MAPPING
import com.hereliesaz.graffitixr.common.model.GestureAction
import com.hereliesaz.graffitixr.common.model.GestureSlot
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.data.prediction.PredictionReportRepository
import com.hereliesaz.graffitixr.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Backs the Graffux [SettingsScreen] with the design-relevant slice of [SettingsRepository] —
 * handedness (which side the rails dock to), measurement units (used by the rulers), whether
 * the brush size slider is locked to a constant on-screen footprint, the two performance dials and
 * the gesture map. Each flow is
 * cached as a [StateFlow] for the UI; writes are persisted off the main thread.
 */
@Suppress("TooManyFunctions")
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val dispatchers: DispatcherProvider,
    // TEMPORARY: stroke-prediction ranking issues. Nullable so tests needn't supply it.
    private val predictionReports: PredictionReportRepository? = null,
) : ViewModel() {

    val predictionReportsConnected: StateFlow<Boolean> =
        predictionReports?.isConnected ?: MutableStateFlow(false)

    /** Result message of the last connect attempt, for the Settings row; null = none yet. */
    private val _predictionReportsStatus = MutableStateFlow<String?>(null)
    val predictionReportsStatus: StateFlow<String?> = _predictionReportsStatus

    fun connectPredictionReports(token: String) = viewModelScope.launch {
        val reports = predictionReports ?: return@launch
        _predictionReportsStatus.value = reports.connect(token).fold(
            onSuccess = { "Connected. Rankings are filed every 25 Brush strokes." },
            onFailure = { it.message ?: "Couldn't connect" },
        )
    }

    /** Sends finished stroke-data files now instead of at the next launch. */
    fun uploadStrokeData(context: android.content.Context) = viewModelScope.launch {
        _predictionReportsStatus.value = "Uploading stroke data..."
        val sent = runCatching { StrokeDataUploader(context.applicationContext).uploadPending() }
        _predictionReportsStatus.value = sent.fold(
            onSuccess = { "Uploaded $it stroke-data file(s)." },
            onFailure = { "Stroke data upload failed: ${it.message}" },
        )
        // Success or partial failure, the set of files still waiting may have changed.
        pendingStrokeData.refresh(context)
    }

    /** Finished stroke-data files not yet uploaded, for the Settings row. */
    val pendingStrokeData = PendingStrokeDataCount(dispatchers)

    fun disconnectPredictionReports() {
        predictionReports?.disconnect()
        _predictionReportsStatus.value = null
    }

    val isRightHanded: StateFlow<Boolean> =
        settings.isRightHanded.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val isImperialUnits: StateFlow<Boolean> =
        settings.isImperialUnits.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    // No language flow, and no AppCompatDelegate.setApplicationLocales collector. `:core:design`
    // shipped no translations of its own — the `values-*` directories it carried were GraffitiXR's,
    // down to its `app_name`, and they are gone. Applying a locale that has no
    // resources behind it changes nothing except which language Android *thinks* the UI is in, which
    // is worse than not offering the switch. `SettingsRepository.language` still exists for
    // GraffitiXR, which consumes these same core modules and does have the translations.

    fun setRightHanded(isRight: Boolean) = viewModelScope.launch(dispatchers.io) {
        settings.setRightHanded(isRight)
    }

    /** Where a tablet or desktop shows the design properties (see [PropertiesPlacement]); null = default. */
    val propertiesPlacement: StateFlow<String?> =
        settings.propertiesPlacement.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setPropertiesPlacement(placement: String) = viewModelScope.launch(dispatchers.io) {
        settings.setPropertiesPlacement(placement)
    }

    fun setImperialUnits(imperial: Boolean) = viewModelScope.launch(dispatchers.io) {
        settings.setImperialUnits(imperial)
    }

    /**
     * The rail designer's layout (spec/rail-designer.md): the stored one, starting from the default for the instant
     * the store takes to answer ([railReady] says when it has). An edit shows at once (before the write lands), so two
     * quick taps build on each other instead of the second starting from the layout the first replaced. A write that
     * fails puts the stored layout back and raises [railSaveFailed], so the screen never shows what restart will lose.
     */
    private val _railLayout = MutableStateFlow(RailLayout.DEFAULT)
    val railLayout: StateFlow<RailLayout> = _railLayout

    private val _railReady = MutableStateFlow(false)

    /** True once the store has answered. Until then [railLayout] is only the default and the designer is disabled. */
    val railReady: StateFlow<Boolean> = _railReady

    private val _railSaveFailed = MutableStateFlow(false)

    /** True after an edit could not be stored (and was taken back); cleared by the next edit. */
    val railSaveFailed: StateFlow<Boolean> = _railSaveFailed

    private val _railLoadFailed = MutableStateFlow(false)

    /**
     * True once the store could not be read after every attempt ([RAIL_READ_ATTEMPTS]): the designer stays off (so a
     * default is never stored over the real layout) and says so, instead of claiming to still be loading.
     */
    val railLoadFailed: StateFlow<Boolean> = _railLoadFailed

    /** Guards the four fields below and every write to [_railLayout] that depends on them. */
    private val railLock = Any()

    /** The layout the store last reported: what a failed write goes back to. */
    private var railStored: RailLayout? = null

    /** The last layout this view-model wrote: once there is one, it is the only thing the screen follows. */
    private var railLastWritten: RailLayout? = null

    /** The number of the latest edit; a failed write only reverts the screen if it is still this one. */
    private var railEditCount = 0

    /** One queued write and the edit it belongs to. */
    private class RailWrite(val edit: Int, val run: suspend () -> Boolean)

    /** Writes in the order they were made, one at a time (launches on the IO pool alone are unordered). */
    private val railWrites = kotlinx.coroutines.channels.Channel<RailWrite>(
        kotlinx.coroutines.channels.Channel.UNLIMITED,
    )

    init {
        viewModelScope.launch {
            var attempt = 0
            while (true) {
                var answered = false
                // The read ends without a word on an I/O error; an answer that came before the end is enough.
                settings.railLayout.collect {
                    answered = true
                    synchronized(railLock) {
                        railStored = it
                        // Never let an emission older than the user's latest edit take the screen back: once there
                        // is an edit, the screen shows the edits, not the store.
                        if (railLastWritten == null) _railLayout.value = it
                    }
                    _railLoadFailed.value = false
                    _railReady.value = true
                }
                attempt++
                if (answered || attempt >= RAIL_READ_ATTEMPTS) break
                delay(RAIL_READ_RETRY_MS * attempt)
            }
            if (!_railReady.value) _railLoadFailed.value = true
        }
        viewModelScope.launch(dispatchers.io) {
            for (write in railWrites) {
                val stored = runCatching { write.run() }.getOrDefault(false)
                if (!stored) {
                    // Per write: a newer edit is built on this one's layout and may still land, so only the latest
                    // edit's failure puts the stored layout back and says so.
                    synchronized(railLock) {
                        if (write.edit == railEditCount) {
                            railLastWritten = null
                            railStored?.let { _railLayout.value = it }
                            _railSaveFailed.value = true
                        }
                    }
                }
            }
        }
    }

    private fun writeRail(next: RailLayout, write: suspend () -> Boolean) {
        if (!_railReady.value) return
        synchronized(railLock) {
            _railSaveFailed.value = false
            _railLayout.value = next
            railLastWritten = next
            railWrites.trySend(RailWrite(++railEditCount, write))
        }
    }

    /**
     * Shows [layout] at once and stores it, after every earlier edit. Ignored until the store has answered (the
     * designer is disabled then): an edit made on the default shown while loading must not overwrite the layout the
     * user saved.
     */
    fun setRailLayout(layout: RailLayout) {
        val next = layout.normalized()
        writeRail(next) { settings.setRailLayout(next) }
    }

    /** Back to the layout the editor ships with. */
    fun resetRailLayout() = writeRail(RailLayout.DEFAULT) { settings.resetRailLayout() }

    /** The default page colour (ARGB) a project without its own starts with. */
    val defaultBackground: StateFlow<Int> = settings.backgroundColor.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_CANVAS_BACKGROUND.toArgb(),
    )

    fun setDefaultBackground(argb: Int) = viewModelScope.launch(dispatchers.io) {
        settings.setBackgroundColor(argb)
    }

    val surfaceOutlineAssist: StateFlow<Boolean> =
        settings.surfaceOutlineAssist.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setSurfaceOutlineAssist(enabled: Boolean) = viewModelScope.launch(dispatchers.io) {
        settings.setSurfaceOutlineAssist(enabled)
    }

    val brushSizeFixedOnScreen: StateFlow<Boolean> =
        settings.brushSizeFixedOnScreen.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setBrushSizeFixedOnScreen(fixed: Boolean) = viewModelScope.launch(dispatchers.io) {
        settings.setBrushSizeFixedOnScreen(fixed)
    }

    /**
     * Performance settings. Both trade fidelity for power and memory, which is a judgement only the
     * person holding the device can make — hence exposed rather than tuned to a fixed guess.
     */
    val inputSampleRateHz: StateFlow<Int> =
        settings.inputSampleRateHz.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 60)

    val canvasRenderScale: StateFlow<Float> =
        settings.canvasRenderScale.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1f)

    fun setInputSampleRateHz(hz: Int) = viewModelScope.launch(dispatchers.io) {
        settings.setInputSampleRateHz(hz)
    }

    fun setCanvasRenderScale(scale: Float) = viewModelScope.launch(dispatchers.io) {
        settings.setCanvasRenderScale(scale)
    }

    /** Which action each customizable multi-finger gesture triggers — see [GestureSlot]. */
    val gestureMapping: StateFlow<Map<GestureSlot, GestureAction>> =
        settings.gestureMapping.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_GESTURE_MAPPING)

    fun setGestureAction(slot: GestureSlot, action: GestureAction) = viewModelScope.launch(dispatchers.io) {
        settings.setGestureAction(slot, action)
    }

    private companion object {
        /** Tries at reading the rail layout before the designer says it could not be read. */
        const val RAIL_READ_ATTEMPTS = 3

        /** Wait before retry n is n times this. */
        const val RAIL_READ_RETRY_MS = 500L
    }
}
