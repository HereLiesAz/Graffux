@file:Suppress("MaxLineLength", "LongMethod", "LongParameterList", "CyclomaticComplexMethod")

package com.hereliesaz.graffitixr.feature.editor

import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import com.hereliesaz.graffitixr.common.azphalt.AzphaltBrush
import com.hereliesaz.graffitixr.common.azphalt.DEFAULT_PEN_ANGLE_DEG
import com.hereliesaz.graffitixr.common.azphalt.BrushContactPhase
import com.hereliesaz.graffitixr.common.azphalt.BrushDevicePresentationConfig
import com.hereliesaz.graffitixr.common.azphalt.BrushDevicePresentationModel
import com.hereliesaz.graffitixr.common.azphalt.BrushDevicePresentationState
import com.hereliesaz.graffitixr.common.azphalt.BrushInputTool
import com.hereliesaz.graffitixr.common.azphalt.BrushMorphology
import com.hereliesaz.graffitixr.common.azphalt.BrushSample
import com.hereliesaz.graffitixr.common.azphalt.BrushSampleBuilder
import com.hereliesaz.graffitixr.common.azphalt.BrushTipGeometryConfig
import com.hereliesaz.graffitixr.common.azphalt.BrushTipTopology
import com.hereliesaz.graffitixr.common.model.Tool
import com.hereliesaz.graffitixr.common.util.Pt
import com.hereliesaz.graffitixr.common.util.ShapeGuess
import com.hereliesaz.graffitixr.feature.editor.prediction.GestureSample
import com.hereliesaz.graffitixr.feature.editor.prediction.rememberPredictionSession

private const val NANOS_PER_SECOND = 1_000_000_000f

/** How long a stroke must rest at its end before the shape is guessed (spec/hold-to-shape.md). */
internal const val HOLD_TO_SHAPE_MS = 450L

/** Pen-time spacing of the replayed points; the replacement is a stroke like any other. */
private const val REPLAY_STEP_MS = 8L

@Composable
fun DrawingCanvas(
    activeTool: Tool,
    brushSize: Float,
    activeColor: Color,
    layerBitmapKey: Any?,
    gate: StrokeGate,
    modifier: Modifier = Modifier,
    onStrokeStart: (BrushSample, IntSize) -> Unit,
    onStrokePoint: (BrushSample) -> Unit,
    onStrokeEnd: () -> Unit,
    onStrokeCancel: () -> Unit,
    onFillTap: (Offset, IntSize) -> Unit,
    /**
     * A brush tap (no drag) is about to paint its dot at the position and uptime; true = it was a
     * view-reset double-tap, paint nothing.
     */
    onBrushTap: (Offset, Long) -> Boolean = { _, _ -> false },
    pickingCloneSource: Boolean = false,
    onPickCloneSource: (Offset) -> Unit = {},
    /**
     * Optional physical brush definition for the cursor. Existing callers remain compatible; null
     * falls back to the historical round/elliptical footprint. When supplied, hover uses the same
     * morphology, bristle population and device-pose model as the mechanics layer.
     */
    activeBrushPreview: AzphaltBrush? = null,
    /** TEMPORARY: a Brush stroke ended; gets the prediction ranking report and display Hz. */
    onPredictionRanked: (report: String, refreshRateHz: Float) -> Unit = { _, _ -> },
    /** TEMPORARY: this canvas's prediction tournament is being discarded. */
    onPredictionSessionEnd: (report: String, refreshRateHz: Float) -> Unit = { _, _ -> },
    /**
     * Measured touch-to-paint lag in ms (null = not measured yet). The prediction tail reaches this
     * far ahead of the pen so it covers the real gap; see PredictionTournament.predict.
     */
    predictionLeadMs: () -> Long? = { null },
    /** Every raw MotionEvent, before gesture handling (stroke-model training capture). */
    onRawMotionEvent: (MotionEvent) -> Unit = {},
    /** Hold at the end of a Brush or Eraser stroke to have it guessed and made (spec/hold-to-shape.md). */
    holdToShape: Boolean = true,
) {
    // Read through rememberUpdatedState: the gesture loop below is keyed on tool state only, so
    // closures captured at its start (EditorScreen's activePlane, remembered on camera/layer keys)
    // would otherwise keep serving the pre-pan/zoom camera.
    val latestOnStrokeStart by rememberUpdatedState(onStrokeStart)
    val latestOnStrokePoint by rememberUpdatedState(onStrokePoint)
    val latestOnStrokeEnd by rememberUpdatedState(onStrokeEnd)
    val latestOnStrokeCancel by rememberUpdatedState(onStrokeCancel)
    val latestOnFillTap by rememberUpdatedState(onFillTap)
    val latestOnBrushTap by rememberUpdatedState(onBrushTap)
    val latestOnPickCloneSource by rememberUpdatedState(onPickCloneSource)
    val liquifyPoints = remember { mutableStateListOf<Offset>() }
    var liquifyPending by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var brushCursorPosition by remember { mutableStateOf<Offset?>(null) }
    // The guessed shape while the stroke is held, drawn as a preview; empty when nothing is held.
    var holdPreview by remember { mutableStateOf<List<Offset>>(emptyList()) }

    val view = LocalView.current
    val holdSetting = remember(view) { HoldToShapeSettings.read(view.context) }
    val holdMs = holdSetting.holdMs
    // The Eraser is the Brush in reverse: same tip pose, hover cursor and input handling.
    val brushLike = activeTool == Tool.BRUSH || activeTool == Tool.ERASER
    // Pen-time tick of the active brush's stroke program (0 = none). A brush that sprays where it is
    // held starts its stroke on touchdown, not after the touch slop, and while the pen is held with
    // no events the canvas repeats the last position every tick, so the program keeps running on the
    // clock. Holding still changes nothing else: there is no long-press gesture on the canvas.
    val heldTickMs = activeBrushPreview?.program?.tickMs?.toLong() ?: 0L
    val deviceAttitudeState = rememberDeviceAttitude(view, enabled = brushLike)
    val latestDeviceAttitudeState = rememberUpdatedState(deviceAttitudeState.value)
    // The nib-angle dial's angle as seen on screen; EditorScreen turns it into the layer's.
    val nib = LocalNibAngle.current
    val brushSampleBuilder = remember { BrushSampleBuilder() }
    var latestTiltRadians by remember { mutableFloatStateOf(0f) }
    var latestOrientationRadians by remember { mutableFloatStateOf(0f) }
    var latestTouchMajorPx by remember { mutableFloatStateOf(0f) }
    var latestTouchMinorPx by remember { mutableFloatStateOf(0f) }
    var latestInputTool by remember { mutableStateOf(BrushInputTool.UNKNOWN) }
    var latestPressureAvailable by remember { mutableStateOf(true) }
    var latestTiltAvailable by remember { mutableStateOf(false) }
    var latestOrientationAvailable by remember { mutableStateOf(false) }

    // TEMPORARY: the prediction tournament, shared in construction with InkBrushCanvas; Settings >
    // Developer can pin one predictor to run alone (see PredictionTournament).
    val predictionSession = rememberPredictionSession(view)
    val refreshRate = predictionSession.refreshRate
    val nextFrameMs = predictionSession.nextFrameMs
    val androidXPredictor = predictionSession.androidX
    val predictionTournament = predictionSession.tournament
    val androidXRunning = predictionSession.androidXRunning
    // TEMPORARY: UI frame pacing while a Brush stroke is down, appended to the reports.
    val frameMeter = remember(refreshRate) { FrameIntervalMeter((NANOS_PER_SECOND / refreshRate).toLong()) }
    var brushStrokeDown by remember { mutableStateOf(false) }
    LaunchedEffect(brushStrokeDown) {
        if (!brushStrokeDown) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) frameMeter.add(now - last)
                last = now
            }
        }
    }
    fun fullReport() = predictionTournament.rankingReport() + "\n" + frameMeter.report()
    val latestOnPredictionSessionEnd = rememberUpdatedState(onPredictionSessionEnd)
    DisposableEffect(predictionTournament) {
        onDispose { latestOnPredictionSessionEnd.value(fullReport(), refreshRate) }
    }

    fun recordRealPoint(
        position: Offset,
        uptimeMillis: Long,
        pressure: Float,
        contactPhase: BrushContactPhase = BrushContactPhase.CONTACT,
    ): BrushSample {
        predictionTournament.record(GestureSample(position, uptimeMillis, pressure))
        // Predictions are ranked (TEMPORARY reports) but no longer drawn.
        predictionTournament.predict(uptimeMillis + nextFrameMs, predictionLeadMs())
        val sample = brushSampleBuilder.add(
            x = position.x,
            y = position.y,
            uptimeMillis = uptimeMillis,
            pressure = pressure,
            tiltRadians = latestTiltRadians,
            orientationRadians = latestOrientationRadians,
            touchMajorPx = latestTouchMajorPx,
            touchMinorPx = latestTouchMinorPx,
            tool = latestInputTool,
            pressureAvailable = latestPressureAvailable,
            tiltAvailable = latestTiltAvailable,
            orientationAvailable = latestOrientationAvailable,
        )
        return sample.copy(
            telemetry = sample.telemetry.copy(
                contactPhase = contactPhase,
                deviceAttitude = latestDeviceAttitudeState.value,
                penAngleDegrees = nib?.screenAngleDeg ?: DEFAULT_PEN_ANGLE_DEG,
            ),
        )
    }

    LaunchedEffect(layerBitmapKey) {
        liquifyPending = emptyList()
    }

    LaunchedEffect(activeTool) {
        liquifyPoints.clear()
        liquifyPending = emptyList()
        if (!brushLike) brushCursorPosition = null
    }

    DisposableEffect(gate) {
        onDispose { gate.strokeActive = false }
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { canvasSize = it }
            .motionEventSpy { event ->
                onRawMotionEvent(event)
                if (event.pointerCount > 0) {
                    val pointerIndex = event.actionIndex.coerceIn(0, event.pointerCount - 1)
                    val device = event.device
                    val source = event.source
                    fun hasAxis(axis: Int): Boolean =
                        runCatching { device?.getMotionRange(axis, source) != null }.getOrDefault(false)

                    latestInputTool = when (event.getToolType(pointerIndex)) {
                        MotionEvent.TOOL_TYPE_STYLUS,
                        MotionEvent.TOOL_TYPE_ERASER -> BrushInputTool.STYLUS
                        MotionEvent.TOOL_TYPE_FINGER -> BrushInputTool.FINGER
                        else -> BrushInputTool.UNKNOWN
                    }
                    latestPressureAvailable = hasAxis(MotionEvent.AXIS_PRESSURE)
                    latestTiltAvailable = hasAxis(MotionEvent.AXIS_TILT)
                    latestOrientationAvailable = hasAxis(MotionEvent.AXIS_ORIENTATION)
                    latestTiltRadians = event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex)
                    latestOrientationRadians = event.getAxisValue(MotionEvent.AXIS_ORIENTATION, pointerIndex)
                    latestTouchMajorPx = event.getTouchMajor(pointerIndex)
                    latestTouchMinorPx = event.getTouchMinor(pointerIndex)

                    if (brushLike) {
                        when (event.actionMasked) {
                            MotionEvent.ACTION_HOVER_ENTER,
                            MotionEvent.ACTION_HOVER_MOVE,
                            MotionEvent.ACTION_DOWN,
                            MotionEvent.ACTION_MOVE -> {
                                brushCursorPosition = Offset(
                                    event.getX(pointerIndex),
                                    event.getY(pointerIndex),
                                )
                            }
                            MotionEvent.ACTION_HOVER_EXIT -> brushCursorPosition = null
                        }
                    }
                }
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    // Unbuffered: every hardware sample as it lands, not one batch per frame.
                    if (activeTool != Tool.NONE) view.requestUnbufferedDispatch(event)
                    brushStrokeDown = activeTool == Tool.BRUSH
                    predictionTournament.reset()
                    brushSampleBuilder.reset()
                }
                if (event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL
                ) {
                    brushStrokeDown = false
                    // Session-long per-horizon ranking of every predictor (frames 1-4 ahead).
                    // `adb logcat -s StrokePrediction` to read it.
                    if (activeTool == Tool.BRUSH) {
                        // Score what was still waiting against where the pen lifted (CANCEL has no
                        // real lift point, so those are dropped rather than scored).
                        if (event.actionMasked == MotionEvent.ACTION_UP) {
                            val i = event.actionIndex.coerceIn(0, event.pointerCount - 1)
                            predictionTournament.endStroke(Offset(event.getX(i), event.getY(i)))
                        }
                        val report = fullReport()
                        android.util.Log.i("StrokePrediction", report)
                        onPredictionRanked(report, refreshRate)
                    }
                    if (latestInputTool == BrushInputTool.FINGER || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                        brushCursorPosition = null
                    }
                }
                // After the ACTION_DOWN reset above, so the new stroke's history starts with its down.
                if (activeTool == Tool.BRUSH && androidXRunning) androidXPredictor.recordMotionEvent(event)
            }
            // predictionTournament is a key because recordRealPoint captures it: it is rebuilt
            // whenever Settings changes the solo model or Ink profile, and without restarting here
            // the gesture loop kept feeding the discarded one while every report read the new,
            // empty one -- "f1: no data" on every horizon (#470-#476).
            .pointerInput(activeTool, nextFrameMs, pickingCloneSource, predictionTournament, heldTickMs, holdToShape, holdSetting) {
                gate.strokeActive = false
                if (activeTool == Tool.NONE) return@pointerInput
                val slop = viewConfiguration.touchSlop

                awaitEachGesture {
                    val down = awaitFirstDown()
                    brushSampleBuilder.reset()
                    var began = false
                    var cancelled = false
                    var last = down.position
                    var lastPressure = down.pressure
                    val sprays = heldTickMs > 0L && brushLike && !pickingCloneSource
                    val shapes = holdToShape && holdSetting.enabled && brushLike && !pickingCloneSource && !sprays
                    // Hold-to-shape: the stroke's points, where it last moved, when, and what the hold guessed.
                    val strokePts = ArrayList<Pt>()
                    strokePts.add(Pt(down.position.x, down.position.y))
                    var restAt = down.position
                    // Pointer time throughout, so a hold is measured on the same clock the events are stamped on.
                    var restSince = down.uptimeMillis
                    var lastEventAt = down.uptimeMillis
                    var held = false
                    var guessed: List<Pt>? = null
                    var pressureSum = down.pressure
                    var pressureCount = 1
                    fun hold() {
                        held = true
                        val guess = ShapeGuess.guess(strokePts)?.points
                        guessed = guess
                        if (guess != null) {
                            holdPreview = guess.map { Offset(it.x, it.y) }
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        }
                    }
                    if (sprays) {
                        began = true
                        gate.strokeActive = true
                        latestOnStrokeStart(
                            recordRealPoint(
                                down.position, down.uptimeMillis, down.pressure, BrushContactPhase.TOUCHDOWN,
                            ),
                            canvasSize,
                        )
                    }

                    while (true) {
                        val waiting = shapes && began && !held
                        val waitMs = when {
                            sprays -> heldTickMs
                            waiting -> (holdMs - (lastEventAt - restSince)).coerceAtLeast(1L)
                            else -> 0L
                        }
                        val event = if (waitMs > 0L) {
                            withTimeoutOrNull(waitMs) { awaitPointerEvent() }
                        } else {
                            awaitPointerEvent()
                        }

                        // The pen rested at the end of the stroke for the whole hold: guess it and show it.
                        if (event == null && waiting) hold()

                        if (event == null && sprays) {
                            // Held still: repeat the last position on the pen clock.
                            latestOnStrokePoint(recordRealPoint(last, android.os.SystemClock.uptimeMillis(), lastPressure))
                            continue
                        }
                        if (event == null) continue

                        if (event.changes.count { it.pressed } > 1) {
                            cancelled = true
                            holdPreview = emptyList()
                            if (began) {
                                gate.markCancelled()
                                if (activeTool == Tool.LIQUIFY) {
                                    liquifyPoints.clear()
                                }
                                latestOnStrokeCancel()
                            }
                            break
                        }

                        val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                        last = change.position
                        lastPressure = change.pressure
                        lastEventAt = change.uptimeMillis

                        if (shapes && began) {
                            if ((change.position - restAt).getDistance() > slop) {
                                // Moved on: whatever was guessed is dropped and the stroke goes on as drawn.
                                restAt = change.position
                                restSince = change.uptimeMillis
                                if (held) {
                                    held = false
                                    guessed = null
                                    holdPreview = emptyList()
                                }
                            } else if (!held && change.pressed && change.uptimeMillis - restSince >= holdMs) {
                                hold()
                                change.consume()
                                continue
                            } else if (held && change.pressed) {
                                // Resting within the slop: the pen's jitter is not part of the stroke.
                                change.consume()
                                continue
                            }
                        }

                        if (!change.pressed) {
                            val replacement = guessed.takeIf { shapes && began && held }
                            if (replacement != null) {
                                // Lifted on a held guess: the drawn stroke gives way to the shape, as one stroke.
                                holdPreview = emptyList()
                                latestOnStrokeCancel()
                                brushSampleBuilder.reset()
                                val pressure = pressureSum / pressureCount
                                var t = down.uptimeMillis
                                latestOnStrokeStart(
                                    recordRealPoint(
                                        Offset(replacement.first().x, replacement.first().y), t, pressure,
                                        BrushContactPhase.TOUCHDOWN,
                                    ),
                                    canvasSize,
                                )
                                for (i in 1 until replacement.size) {
                                    t += REPLAY_STEP_MS
                                    latestOnStrokePoint(
                                        recordRealPoint(
                                            Offset(replacement[i].x, replacement[i].y), t, pressure,
                                            if (i == replacement.lastIndex) BrushContactPhase.LIFT_OFF
                                            else BrushContactPhase.CONTACT,
                                        ),
                                    )
                                }
                                gate.strokeActive = false
                                latestOnStrokeEnd()
                                break
                            }
                            when {
                                pickingCloneSource -> latestOnPickCloneSource(change.position)
                                activeTool == Tool.FILL -> latestOnFillTap(change.position, canvasSize)
                                began -> {
                                    latestOnStrokePoint(
                                        recordRealPoint(
                                            change.position,
                                            change.uptimeMillis,
                                            change.pressure,
                                            BrushContactPhase.LIFT_OFF,
                                        )
                                    )
                                    if (activeTool == Tool.LIQUIFY && liquifyPoints.isNotEmpty()) {
                                        liquifyPending = liquifyPoints.toList()
                                        liquifyPoints.clear()
                                    }
                                    gate.strokeActive = false
                                    latestOnStrokeEnd()
                                }
                                latestOnBrushTap(change.position, change.uptimeMillis) -> Unit
                                else -> {
                                    gate.strokeActive = true
                                    latestOnStrokeStart(
                                        recordRealPoint(
                                            down.position,
                                            down.uptimeMillis,
                                            down.pressure,
                                            BrushContactPhase.TOUCHDOWN,
                                        ),
                                        canvasSize,
                                    )
                                    latestOnStrokePoint(
                                        recordRealPoint(
                                            change.position,
                                            change.uptimeMillis,
                                            change.pressure,
                                            BrushContactPhase.LIFT_OFF,
                                        )
                                    )
                                    gate.strokeActive = false
                                    latestOnStrokeEnd()
                                }
                            }
                            break
                        }

                        val moved = (change.position - down.position).getDistance() > slop
                        if (!began && moved && activeTool != Tool.FILL && !pickingCloneSource) {
                            began = true
                            gate.strokeActive = true
                            restAt = change.position
                            restSince = change.uptimeMillis
                            if (activeTool == Tool.LIQUIFY) {
                                liquifyPoints.clear()
                                liquifyPoints.add(down.position)
                                liquifyPending = emptyList()
                            }
                            latestOnStrokeStart(
                                recordRealPoint(
                                    down.position,
                                    down.uptimeMillis,
                                    down.pressure,
                                    BrushContactPhase.TOUCHDOWN,
                                ),
                                canvasSize,
                            )
                            change.historical.forEach { hist ->
                                if (activeTool == Tool.LIQUIFY) {
                                    liquifyPoints.add(hist.position)
                                }
                                latestOnStrokePoint(recordRealPoint(hist.position, hist.uptimeMillis, change.pressure))
                                strokePts.add(Pt(hist.position.x, hist.position.y))
                            }
                            if (activeTool == Tool.LIQUIFY) {
                                liquifyPoints.add(change.position)
                            }
                            latestOnStrokePoint(recordRealPoint(change.position, change.uptimeMillis, change.pressure))
                            strokePts.add(Pt(change.position.x, change.position.y))
                            pressureSum += change.pressure
                            pressureCount++
                            change.consume()
                        } else if (began) {
                            change.historical.forEach { hist ->
                                if (activeTool == Tool.LIQUIFY) {
                                    liquifyPoints.add(hist.position)
                                }
                                latestOnStrokePoint(recordRealPoint(hist.position, hist.uptimeMillis, change.pressure))
                                strokePts.add(Pt(hist.position.x, hist.position.y))
                            }
                            if (activeTool == Tool.LIQUIFY) {
                                liquifyPoints.add(change.position)
                            }
                            latestOnStrokePoint(recordRealPoint(change.position, change.uptimeMillis, change.pressure))
                            strokePts.add(Pt(change.position.x, change.position.y))
                            pressureSum += change.pressure
                            pressureCount++
                            change.consume()
                        }
                    }

                    holdPreview = emptyList()
                    if (cancelled) gate.strokeActive = false
                }
            }
    ) {
        val displayPath = when {
            activeTool == Tool.LIQUIFY && liquifyPoints.isNotEmpty() -> liquifyPoints
            activeTool == Tool.LIQUIFY && liquifyPending.isNotEmpty() -> liquifyPending
            else -> null
        }

        if (displayPath != null) {
            val path = Path().apply {
                moveTo(displayPath.first().x, displayPath.first().y)
                for (i in 1 until displayPath.size) lineTo(displayPath[i].x, displayPath[i].y)
            }
            drawPath(
                path = path,
                color = Color.Magenta.copy(alpha = 0.25f),
                style = Stroke(width = brushSize, cap = StrokeCap.Round, join = StrokeJoin.Round),
                blendMode = BlendMode.SrcOver
            )
        }


        if (holdPreview.size > 1) {
            val shape = Path().apply {
                moveTo(holdPreview.first().x, holdPreview.first().y)
                for (i in 1 until holdPreview.size) lineTo(holdPreview[i].x, holdPreview[i].y)
            }
            // The guess, as the stroke will be made: a wide soft body under a hairline, readable on any artwork.
            drawPath(
                path = shape,
                color = activeColor.copy(alpha = 0.35f),
                style = Stroke(width = brushSize, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(path = shape, color = Color.Black.copy(alpha = 0.72f), style = Stroke(width = 3f))
            drawPath(path = shape, color = Color.White.copy(alpha = 0.92f), style = Stroke(width = 1.25f))
        }

        if (brushLike) {
            brushCursorPosition?.let { cursor ->
                val contact = activeBrushPreview?.contact?.sanitized()
                val pose = BrushDevicePresentationModel.resolve(
                    attitude = latestDeviceAttitudeState.value,
                    previous = BrushDevicePresentationState(),
                    config = contact?.devicePresentation ?: BrushDevicePresentationConfig(),
                )
                val topology = BrushTipTopology.preview(
                    diameterPx = brushSize.coerceAtLeast(1f),
                    legacyTipRatio = activeBrushPreview?.tipRatio ?: 1f,
                    morphology = contact?.tufts?.morphology ?: BrushMorphology.CUSTOM,
                    pose = pose,
                    geometry = contact?.tipGeometry ?: BrushTipGeometryConfig(),
                )

                if (topology.hull.isNotEmpty()) {
                    val outline = Path().apply {
                        val first = topology.hull.first()
                        moveTo(cursor.x + first.first, cursor.y + first.second)
                        topology.hull.drop(1).forEach { point ->
                            lineTo(cursor.x + point.first, cursor.y + point.second)
                        }
                        close()
                    }
                    // Dark under-stroke plus bright hairline keeps the projected tip readable on
                    // both light and dark artwork without hiding the art beneath it.
                    drawPath(
                        path = outline,
                        color = Color.Black.copy(alpha = 0.72f),
                        style = Stroke(width = 3f),
                    )
                    drawPath(
                        path = outline,
                        color = Color.White.copy(alpha = 0.92f),
                        style = Stroke(width = 1.25f),
                    )
                }

                topology.cells.forEach { cell ->
                    val center = Offset(cursor.x + cell.xPx, cursor.y + cell.yPx)
                    val alpha = 0.12f + cell.contactWeight * 0.38f
                    drawCircle(
                        color = activeColor.copy(alpha = alpha.coerceIn(0.08f, 0.55f)),
                        radius = cell.radiusPx.coerceAtMost(2.5f),
                        center = center,
                    )
                }
            }
        }
    }
}
