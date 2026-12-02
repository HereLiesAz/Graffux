package com.hereliesaz.graffux

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hereliesaz.graffitixr.common.DispatcherProvider
import com.hereliesaz.graffitixr.common.model.DEFAULT_GESTURE_MAPPING
import com.hereliesaz.graffitixr.common.model.GestureAction
import com.hereliesaz.graffitixr.common.model.GestureSlot
import com.hereliesaz.graffitixr.common.model.RailLayout
import com.hereliesaz.graffitixr.data.prediction.PredictionReportRepository
import com.hereliesaz.graffitixr.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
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
     * the store takes to answer. An edit shows at once (before the write lands), so two quick taps build on each
     * other instead of the second starting from the layout the first replaced.
     */
    private val _railLayout = MutableStateFlow(RailLayout.DEFAULT)
    val railLayout: StateFlow<RailLayout> = _railLayout

    /** True once the store has answered. Until then [railLayout] is only the default shown while loading. */
    @Volatile
    private var railLoaded = false

    /** Edits made and not yet persisted; while any, the store's emissions are older than what the user sees. */
    private val railPending = java.util.concurrent.atomic.AtomicInteger(0)

    /** The last layout this view-model wrote: once there is one, it is the only emission the screen follows. */
    @Volatile
    private var railLastWritten: RailLayout? = null

    /** Writes in the order they were made, one at a time (launches on the IO pool alone are unordered). */
    private val railWrites = kotlinx.coroutines.channels.Channel<suspend () -> Unit>(
        kotlinx.coroutines.channels.Channel.UNLIMITED,
    )

    init {
        viewModelScope.launch {
            settings.railLayout.collect {
                railLoaded = true
                // Never let an emission older than the user's latest edit take the screen back.
                val written = railLastWritten
                if (railPending.get() == 0 && (written == null || it == written)) {
                    _railLayout.value = it
                }
            }
        }
        viewModelScope.launch(dispatchers.io) {
            for (write in railWrites) {
                try {
                    write()
                } finally {
                    railPending.decrementAndGet()
                }
            }
        }
    }

    /**
     * Shows [layout] at once and stores it, after every earlier edit. Ignored until the store has answered: an edit
     * made on the default shown while loading must not overwrite the layout the user saved.
     */
    fun setRailLayout(layout: RailLayout) {
        if (!railLoaded) return
        val next = layout.normalized()
        _railLayout.value = next
        railLastWritten = next
        railPending.incrementAndGet()
        railWrites.trySend { settings.setRailLayout(next) }
    }

    /** Back to the layout the editor ships with. */
    fun resetRailLayout() {
        if (!railLoaded) return
        _railLayout.value = RailLayout.DEFAULT
        railLastWritten = RailLayout.DEFAULT
        railPending.incrementAndGet()
        railWrites.trySend { settings.resetRailLayout() }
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
}
