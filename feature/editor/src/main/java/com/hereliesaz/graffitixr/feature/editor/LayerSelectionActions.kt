package com.hereliesaz.graffitixr.feature.editor

/**
 * The layers rail's multi-select verbs (spec/3d-plane-layers.md, section 3) for the app module.
 *
 * `EditorIntent` is internal and `EditorViewModel` has no public wrapper for these three intents yet, so the APP lane
 * reaches the reducer through the module's existing intent seam from this one file, without touching the view model.
 * When the VM lane adds `onToggleLayerSelect`, `onSelectLayerRange` and `onClearLayerSelection` members, these
 * extensions are deleted and the call sites resolve to the members unchanged.
 */
fun EditorViewModel.onToggleLayerSelect(id: String) = dispatchForTest(EditorIntent.ToggleLayerSelect(id))

/** Selects every layer from [fromId] to [toId] in stack order; [fromId] stays the first selected. */
fun EditorViewModel.onSelectLayerRange(fromId: String, toId: String) =
    dispatchForTest(EditorIntent.SelectLayerRange(fromId, toId))

/** Back to the active layer alone. */
fun EditorViewModel.onClearLayerSelection() = dispatchForTest(EditorIntent.ClearLayerSelection)
