package com.hereliesaz.graffitixr.design.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.hereliesaz.graffitixr.design.R

/** LayerMenuStrings: see strings_chrome.xml. Fields with %s/%d are format patterns. */
data class LayerMenuStrings(
    val sectionLayer: String,
    val sectionArrange: String,
    val sectionProperties: String,
    val sectionStyles: String,
    val sectionLayout: String,
    val sectionComponent: String,
    val sectionRemove: String,
    val balance: String,
    val blendMode: String,
    val curves: String,
    val transform: String,
    /** Back to the flat plane: depth 0, no X/Y tilt. Only on a layer placed in 3D. */
    val resetPlane: String,
    /** A group's "Draw surface": the next stroke is its profile (spec/3d-space.md). */
    val drawSurface: String,
    /** A group's "Flatten surface": clears its profile. */
    val flattenSurface: String,
    /** A photo layer: depth model to relief surface. */
    val buildRelief: String,
    /** A group with a surface: draw its outline from the side / top (a full 3D model). */
    val drawSideView: String,
    val drawTopView: String,
    val redrawSideView: String,
    val redrawTopView: String,
    /** The surface guide grid toggle, on a layer on a surface or its group. */
    val surfaceGrid: String,
    val layerOptions: String,
    val rename: String,
    val moveUp: String,
    val moveDown: String,
    val ungroup: String,
    val groupWithAbove: String,
    val mergeDown: String,
    val alphaLock: String,
    val clipToBelow: String,
    val showOnEveryFrame: String,
    val linkToBelow: String,
    val copyAdjustments: String,
    val pasteAdjustments: String,
    val clear: String,
    val newColourStyle: String,
    val newTextStyle: String,
    val fill: String,
    val stroke: String,
    val text: String,
    val updateColourStyle: String,
    val updateTextStyle: String,
    val deleteStyle: String,
    val frameSize: String,
    val autoLayout: String,
    val layoutFree: String,
    val layoutRow: String,
    val layoutColumn: String,
    val fitToContents: String,
    val align: String,
    val alignStart: String,
    val alignEnd: String,
    val pinHorizontal: String,
    val pinVertical: String,
    val left: String,
    val right: String,
    val top: String,
    val bottom: String,
    val centre: String,
    val leftAndRight: String,
    val topAndBottom: String,
    val scale: String,
    val makeComponent: String,
    val detachInstance: String,
    val releaseComponent: String,
    val placeCopy: String,
    /** Default name for a new colour style, formatted with its ordinal. */
    val defaultColourStyleName: String,
    /** Default name for a new text style, formatted with its ordinal. */
    val defaultTextStyleName: String,
)

@Suppress("LongMethod")
@Composable
fun rememberLayerMenuStrings(): LayerMenuStrings = LayerMenuStrings(
    sectionLayer = stringResource(R.string.layer_menu_section_layer),
    sectionArrange = stringResource(R.string.layer_menu_section_arrange),
    sectionProperties = stringResource(R.string.layer_menu_section_properties),
    sectionStyles = stringResource(R.string.layer_menu_section_styles),
    sectionLayout = stringResource(R.string.layer_menu_section_layout),
    sectionComponent = stringResource(R.string.layer_menu_section_component),
    sectionRemove = stringResource(R.string.layer_menu_section_remove),
    balance = stringResource(R.string.layer_menu_balance),
    blendMode = stringResource(R.string.layer_menu_blend_mode),
    curves = stringResource(R.string.layer_menu_curves),
    transform = stringResource(R.string.layer_menu_transform),
    resetPlane = stringResource(R.string.layer_menu_reset_plane),
    drawSurface = stringResource(R.string.layer_menu_draw_surface),
    flattenSurface = stringResource(R.string.layer_menu_flatten_surface),
    buildRelief = stringResource(R.string.relief_rail),
    drawSideView = stringResource(R.string.surface_draw_side),
    drawTopView = stringResource(R.string.surface_draw_top),
    redrawSideView = stringResource(R.string.surface_redraw_side),
    redrawTopView = stringResource(R.string.surface_redraw_top),
    surfaceGrid = stringResource(R.string.layer_menu_surface_grid),
    layerOptions = stringResource(R.string.layer_menu_layer_options),
    rename = stringResource(R.string.layer_menu_rename),
    moveUp = stringResource(R.string.rail_move_up),
    moveDown = stringResource(R.string.rail_move_down),
    ungroup = stringResource(R.string.layer_menu_ungroup),
    groupWithAbove = stringResource(R.string.layer_menu_group_with_above),
    mergeDown = stringResource(R.string.layer_menu_merge_down),
    alphaLock = stringResource(R.string.layer_menu_alpha_lock),
    clipToBelow = stringResource(R.string.layer_menu_clip_to_below),
    showOnEveryFrame = stringResource(R.string.layer_menu_show_on_every_frame),
    linkToBelow = stringResource(R.string.layer_menu_link_to_below),
    copyAdjustments = stringResource(R.string.layer_menu_copy_adjustments),
    pasteAdjustments = stringResource(R.string.layer_menu_paste_adjustments),
    clear = stringResource(R.string.layer_menu_clear),
    newColourStyle = stringResource(R.string.layer_menu_new_colour_style),
    newTextStyle = stringResource(R.string.layer_menu_new_text_style),
    fill = stringResource(R.string.rail_fill),
    stroke = stringResource(R.string.layer_menu_stroke),
    text = stringResource(R.string.rail_text),
    updateColourStyle = stringResource(R.string.layer_menu_update_colour_style),
    updateTextStyle = stringResource(R.string.layer_menu_update_text_style),
    deleteStyle = stringResource(R.string.layer_menu_delete_style),
    frameSize = stringResource(R.string.layer_menu_frame_size),
    autoLayout = stringResource(R.string.layer_menu_auto_layout),
    layoutFree = stringResource(R.string.layer_menu_layout_free),
    layoutRow = stringResource(R.string.layer_menu_layout_row),
    layoutColumn = stringResource(R.string.layer_menu_layout_column),
    fitToContents = stringResource(R.string.layer_menu_fit_to_contents),
    align = stringResource(R.string.layer_menu_align),
    alignStart = stringResource(R.string.layer_menu_align_start),
    alignEnd = stringResource(R.string.layer_menu_align_end),
    pinHorizontal = stringResource(R.string.layer_menu_pin_horizontal),
    pinVertical = stringResource(R.string.layer_menu_pin_vertical),
    left = stringResource(R.string.layer_menu_left),
    right = stringResource(R.string.layer_menu_right),
    top = stringResource(R.string.layer_menu_top),
    bottom = stringResource(R.string.layer_menu_bottom),
    centre = stringResource(R.string.layer_menu_centre),
    leftAndRight = stringResource(R.string.layer_menu_left_and_right),
    topAndBottom = stringResource(R.string.layer_menu_top_and_bottom),
    scale = stringResource(R.string.layer_menu_scale),
    makeComponent = stringResource(R.string.layer_menu_make_component),
    detachInstance = stringResource(R.string.layer_menu_detach_instance),
    releaseComponent = stringResource(R.string.layer_menu_release_component),
    placeCopy = stringResource(R.string.layer_menu_place_copy),
    defaultColourStyleName = stringResource(R.string.layer_menu_default_colour_style),
    defaultTextStyleName = stringResource(R.string.layer_menu_default_text_style),
)

/** MainMenuStrings: see strings_chrome.xml. Fields with %s/%d are format patterns. */
data class MainMenuStrings(
    val view: String,
    val back: String,
    val open: String,
    val importFile: String,
    val addShape: String,
    val save: String,
    val exportPng: String,
    val exportScene: String,
    val posterPdf: String,
    val addOns: String,
    val installAddOn: String,
    val share: String,
    val flattenAll: String,
    val gestures: String,
    val settings: String,
    val about: String,
    val viewLayers: String,
    val viewSheet: String,
    val viewAnimation: String,
    val view3d: String,
    val viewReference: String,
    val viewFigma: String,
    val viewAddOns: String,
)

@Composable
fun rememberMainMenuStrings(): MainMenuStrings = MainMenuStrings(
    view = stringResource(R.string.main_menu_view),
    back = stringResource(R.string.main_menu_back),
    open = stringResource(R.string.main_menu_open),
    importFile = stringResource(R.string.main_menu_import_file),
    addShape = stringResource(R.string.main_menu_add_shape),
    save = stringResource(R.string.main_menu_save),
    exportPng = stringResource(R.string.main_menu_export_png),
    exportScene = stringResource(R.string.main_menu_export_scene),
    posterPdf = stringResource(R.string.main_menu_poster_pdf),
    addOns = stringResource(R.string.main_menu_add_ons),
    installAddOn = stringResource(R.string.main_menu_install_add_on),
    share = stringResource(R.string.main_menu_share),
    flattenAll = stringResource(R.string.main_menu_flatten_all),
    gestures = stringResource(R.string.main_menu_gestures),
    settings = stringResource(R.string.main_menu_settings),
    about = stringResource(R.string.main_menu_about),
    viewLayers = stringResource(R.string.main_menu_view_layers),
    viewSheet = stringResource(R.string.main_menu_view_sheet),
    viewAnimation = stringResource(R.string.main_menu_view_animation),
    view3d = stringResource(R.string.main_menu_view_3d),
    viewReference = stringResource(R.string.main_menu_view_reference),
    viewFigma = stringResource(R.string.main_menu_view_figma),
    viewAddOns = stringResource(R.string.main_menu_view_add_ons),
)

/** RailStrings: see strings_chrome.xml. Fields with %s/%d are format patterns. */
data class RailStrings(
    val colour: String,
    val fill: String,
    val text: String,
    val vector: String,
    val selection: String,
    val cropTransform: String,
    val frame: String,
    val eraser: String,
    val fit: String,
    val undo: String,
    val redo: String,
    val addLayer: String,
    val layerMenu: String,
    val moveUp: String,
    val moveDown: String,
    val deleteLayer: String,
    val brushChip: String,
    val setBrushSize: String,
    val brushMenu: String,
)

@Composable
fun rememberRailStrings(): RailStrings = RailStrings(
    colour = stringResource(R.string.rail_colour),
    fill = stringResource(R.string.rail_fill),
    text = stringResource(R.string.rail_text),
    vector = stringResource(R.string.rail_vector),
    selection = stringResource(R.string.rail_selection),
    cropTransform = stringResource(R.string.rail_crop_transform),
    frame = stringResource(R.string.rail_frame),
    eraser = stringResource(R.string.rail_eraser),
    fit = stringResource(R.string.rail_fit),
    undo = stringResource(R.string.rail_undo),
    redo = stringResource(R.string.rail_redo),
    addLayer = stringResource(R.string.rail_add_layer),
    layerMenu = stringResource(R.string.rail_layer_menu),
    moveUp = stringResource(R.string.rail_move_up),
    moveDown = stringResource(R.string.rail_move_down),
    deleteLayer = stringResource(R.string.rail_delete_layer),
    brushChip = stringResource(R.string.rail_brush_chip),
    setBrushSize = stringResource(R.string.rail_set_brush_size),
    brushMenu = stringResource(R.string.rail_brush_menu),
)

/** The wire-mesh button's menu items that set the draw distance without a drag: see strings_chrome.xml. */
data class DrawDepthStrings(val nearer: String, val farther: String, val reset: String, val snap: String)

@Composable
fun rememberDrawDepthStrings(): DrawDepthStrings = DrawDepthStrings(
    nearer = stringResource(R.string.rail_draw_depth_nearer),
    farther = stringResource(R.string.rail_draw_depth_farther),
    reset = stringResource(R.string.rail_draw_depth_reset),
    snap = stringResource(R.string.rail_snap_to_planes),
)

/** MessageStrings: see strings_chrome.xml. Fields with %s/%d are format patterns. */
data class MessageStrings(
    val ok: String,
    val open: String,
    val noAppOpens: String,
    val working: String,
    val cancel: String,
    val saveFailed: String,
    val couldntShare: String,
    val noAppAccepted: String,
    val times: String,
)

@Composable
fun rememberMessageStrings(): MessageStrings = MessageStrings(
    ok = stringResource(R.string.message_ok),
    open = stringResource(R.string.message_open),
    noAppOpens = stringResource(R.string.message_no_app_opens),
    working = stringResource(R.string.message_working),
    cancel = stringResource(R.string.cancel_button),
    saveFailed = stringResource(R.string.message_save_failed),
    couldntShare = stringResource(R.string.message_couldnt_share),
    noAppAccepted = stringResource(R.string.message_no_app_accepted),
    times = stringResource(R.string.message_times),
)

/** GestureHelpStrings: see strings_chrome.xml. Fields with %s/%d are format patterns. */
data class GestureHelpStrings(
    val title: String,
    val intro: String,
    val others: String,
    val sizeChip: String,
    val layerTap: String,
    val sliderReset: String,
    val edgeSwipe: String,
    val hiddenUi: String,
    val drawDistance: String,
    val settings: String,
)

@Composable
fun rememberGestureHelpStrings(): GestureHelpStrings = GestureHelpStrings(
    title = stringResource(R.string.gesture_help_title),
    intro = stringResource(R.string.gesture_help_intro),
    others = stringResource(R.string.gesture_help_others),
    sizeChip = stringResource(R.string.gesture_help_size_chip),
    layerTap = stringResource(R.string.gesture_help_layer_tap),
    sliderReset = stringResource(R.string.gesture_help_slider_reset),
    edgeSwipe = stringResource(R.string.gesture_help_edge_swipe),
    hiddenUi = stringResource(R.string.gesture_help_hidden_ui),
    drawDistance = stringResource(R.string.gesture_help_draw_distance),
    settings = stringResource(R.string.gesture_help_settings),
)

/** SurfaceStrings: the Draw-surface prompt chip and the 3D slot; see strings_chrome.xml. */
data class SurfaceStrings(
    val title: String,
    val body: String,
    val cancel: String,
    val skip: String,
    val ok: String,
    val done: String,
    val noLayer: String,
    val locked: String,
    val unavailable: String,
    val tooShort: String,
    val hasArt: String,
    val notReadable: String,
    val slotArmed: String,
    val slotArmedState: String,
    val slotArmedDescription: String,
    val titleSide: String,
    val bodySide: String,
    val titleTop: String,
    val bodyTop: String,
    val viewDone: String,
    /** "Front: %1$s. Side: %2$s. Top: %3$s." */
    val viewsStatus: String,
    val viewIsDone: String,
    val viewNotDrawn: String,
    val viewsHint: String,
    val drawSide: String,
    val drawTop: String,
    val redrawSide: String,
    val redrawTop: String,
)

@Composable
fun rememberSurfaceStrings(): SurfaceStrings = SurfaceStrings(
    title = stringResource(R.string.surface_prompt_title),
    body = stringResource(R.string.surface_prompt_body),
    cancel = stringResource(R.string.cancel_button),
    skip = stringResource(R.string.surface_prompt_flat_sheet),
    ok = stringResource(R.string.message_ok),
    done = stringResource(R.string.surface_done),
    noLayer = stringResource(R.string.surface_no_layer),
    locked = stringResource(R.string.surface_locked),
    unavailable = stringResource(R.string.surface_unavailable),
    tooShort = stringResource(R.string.surface_too_short),
    hasArt = stringResource(R.string.surface_has_art),
    notReadable = stringResource(R.string.surface_not_readable),
    slotArmed = stringResource(R.string.surface_slot_armed),
    slotArmedState = stringResource(R.string.surface_slot_armed_state),
    slotArmedDescription = stringResource(R.string.surface_slot_armed_description),
    titleSide = stringResource(R.string.surface_prompt_title_side),
    bodySide = stringResource(R.string.surface_prompt_body_side),
    titleTop = stringResource(R.string.surface_prompt_title_top),
    bodyTop = stringResource(R.string.surface_prompt_body_top),
    viewDone = stringResource(R.string.surface_view_done),
    viewsStatus = stringResource(R.string.surface_views_status),
    viewIsDone = stringResource(R.string.surface_view_is_done),
    viewNotDrawn = stringResource(R.string.surface_view_not_drawn),
    viewsHint = stringResource(R.string.surface_views_hint),
    drawSide = stringResource(R.string.surface_draw_side),
    drawTop = stringResource(R.string.surface_draw_top),
    redrawSide = stringResource(R.string.surface_redraw_side),
    redrawTop = stringResource(R.string.surface_redraw_top),
)

/** ReliefStrings: the "Build surface from image" chip and rail item; see strings_chrome.xml. */
data class ReliefStrings(
    val title: String,
    val checking: String,
    val estimating: String,
    val building: String,
    val readyTitle: String,
    val readyHint: String,
    val strength: String,
    val invert: String,
    val cancel: String,
    val rail: String,
)

@Composable
fun rememberReliefStrings(): ReliefStrings = ReliefStrings(
    title = stringResource(R.string.relief_title),
    checking = stringResource(R.string.relief_checking),
    estimating = stringResource(R.string.relief_estimating),
    building = stringResource(R.string.relief_building),
    readyTitle = stringResource(R.string.relief_ready_title),
    readyHint = stringResource(R.string.relief_ready_hint),
    strength = stringResource(R.string.relief_strength),
    invert = stringResource(R.string.relief_invert),
    cancel = stringResource(R.string.cancel_button),
    rail = stringResource(R.string.relief_rail),
)

/** ExportPreviewStrings: the export-frame preview in a 3D project; see strings_chrome.xml. */
data class ExportPreviewStrings(
    val message: String,
    val confirm: String,
    val cancel: String,
    val confirmDescription: String,
    val cancelDescription: String,
)

@Composable
fun rememberExportPreviewStrings(): ExportPreviewStrings = ExportPreviewStrings(
    message = stringResource(R.string.export_preview_message),
    confirm = stringResource(R.string.export_preview_confirm),
    cancel = stringResource(R.string.cancel_button),
    confirmDescription = stringResource(R.string.export_preview_confirm_description),
    cancelDescription = stringResource(R.string.export_preview_cancel_description),
)
