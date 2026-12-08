package com.hereliesaz.graffitixr.common.model

/**
 * Which edge of the screen a designer rail sits on (spec/rail-designer.md). [HAND] is the edge the tool rail has
 * always taken: the side away from the drawing hand (the start edge when right-handed, the end edge when
 * left-handed), so the default layout needs no handedness of its own and still follows the Settings switch.
 * [LEFT] and [RIGHT] are the screen's own left and right, whatever the hand.
 */
enum class RailEdge(val key: String) {
    HAND("hand"),
    LEFT("left"),
    RIGHT("right"),
    TOP("top"),
    BOTTOM("bottom"),
    ;

    /** True for the two edges a vertical rail stands on. */
    val vertical: Boolean get() = this != TOP && this != BOTTOM

    /**
     * Whether a vertical rail on this edge is on the layout's start edge (true) or end edge (false); null for the
     * top and bottom edges. [rightHanded] resolves [HAND]; [ltr] resolves [LEFT] and [RIGHT] against the layout
     * direction, so "left" is the screen's left in a right-to-left layout too.
     */
    fun onStartSide(rightHanded: Boolean, ltr: Boolean = true): Boolean? = when (this) {
        HAND -> rightHanded
        LEFT -> ltr
        RIGHT -> !ltr
        TOP, BOTTOM -> null
    }

    companion object {
        fun ofKey(key: String): RailEdge? = entries.firstOrNull { it.key == key }
    }
}

/** Where along its edge a rail sits: the start (top of a vertical edge, start of a horizontal one), middle or end. */
enum class RailAlign(val key: String) {
    START("start"),
    CENTER("center"),
    END("end"),
    ;

    companion object {
        fun ofKey(key: String): RailAlign? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The controls a rail can hold, by stable id: the brush-size chip and every tool the menu holds. The
 * ids are what is stored, so they never change meaning; a retired id is dropped when read, never an error.
 */
object RailControls {
    const val BRUSH_SIZE = "brush.size"
    const val FILL = "tool.fill"
    const val TEXT = "tool.text"
    const val VECTOR = "grp.vector"
    const val SELECTION = "grp.select"
    const val TRANSFORM = "grp.transform"

    /** The Retouch group: opens the sheet on the Effects page. */
    const val RETOUCH = "grp.effects"

    /** The axis / 3D slot: on a flat layer it reads "3D" and makes the layer 3D; on a 3D one it steps the axis. */
    const val AXIS = "view.axis"

    /** The "#" grid toggle: the canvas's reference grid, or the 3D group's wire mesh (with its draw-depth drag). */
    const val GRID = "view.grid"

    /** Fit the canvas (a moved 2D view) or the View pad (a project with a 3D group). */
    const val VIEW = "view.fit"

    /** The drawing guides: opens the Guides panel (spec/drawing-guides.md). Applies on any layer, flat or 3D. */
    const val GUIDES = "tool.guides"

    /** Symmetry: each tap steps the mode (off, vertical, horizontal, quadrant, radial). Applies on any layer. */
    const val SYMMETRY = "tool.symmetry"

    /** Loft: opens the guided surface (outline, then rings) with its Cancel / Done bar. 3D-capable, empty projects. */
    const val LOFT = "tool.loft"

    /** Render: lighting, ground shadow and toon bands in the 3D view. A no-op on a flat document. */
    const val RENDER = "tool.render"

    /** Depth of field: a blurred backdrop in the 3D view. A no-op on a flat document. */
    const val DOF = "tool.dof"

    /** Focal length: the 3D camera's lens in millimetres. Needs a 3D group. */
    const val FOCAL = "tool.focal"

    /** Gradient fill: the paint bucket ramps the region from the brush colour to the second colour. */
    const val GRADIENT = "tool.gradient"

    /** Curve copy: copy the curves just drawn on one plane and paste them onto another. Needs a 3D group. */
    const val CURVE_COPY = "tool.curvecopy"

    /** Every control, in the order the menu lists the ones no rail holds. */
    val ALL: List<String> =
        listOf(
            BRUSH_SIZE, FILL, TEXT, VECTOR, SELECTION, TRANSFORM, RETOUCH, AXIS, GRID, VIEW,
            GUIDES, SYMMETRY, LOFT, RENDER, DOF, FOCAL, GRADIENT, CURVE_COPY,
        )

    fun isKnown(id: String): Boolean = id in ALL
}

/** One rail: its [id] (unique in the layout), its edge and place along it, and its controls in order. */
data class Rail(
    val id: String,
    val edge: RailEdge,
    val align: RailAlign,
    val controls: List<String>,
)

/**
 * The user's rail layout: how many rails there are (0..[MAX_RAILS]), where each sits and which controls it holds,
 * in order. A control no rail holds lives in the menu, so nothing the layout does can take a control
 * away: [unassigned] is derived, never stored. Pure and serialisable ([encode] / [decode], versioned); every edit
 * returns a new, [normalized] layout.
 *
 * [DEFAULT] is two rails on the hand-away side at the top: [TOOLS_ID] holding the brush size, and under it
 * [TOOLS_3D_ID], the 3D tools (the axis slot at its head, the grid, Guides, Symmetry, Loft, Render, Depth of
 * field, Focal length and Fit / View). A layout the user has stored is never rewritten to match, so it keeps
 * exactly the rails it was saved with;
 * every other tool is in the menu.
 */
@Suppress("TooManyFunctions")
data class RailLayout(val rails: List<Rail>) {

    /** The layout with unknown controls dropped, a control kept on its first rail only, rails capped and ids unique. */
    fun normalized(): RailLayout {
        val seenControls = HashSet<String>()
        val seenIds = HashSet<String>()
        val kept = rails.filter { seenIds.add(it.id) }.take(MAX_RAILS).map { rail ->
            rail.copy(controls = rail.controls.filter { RailControls.isKnown(it) && seenControls.add(it) })
        }
        return RailLayout(kept)
    }

    fun railOf(control: String): Rail? = rails.firstOrNull { control in it.controls }

    /** Every control no rail holds, in [RailControls.ALL] order: the menu's tools. */
    val unassigned: List<String> get() {
        val placed = rails.flatMapTo(HashSet()) { it.controls }
        return RailControls.ALL.filter { it !in placed }
    }

    /** True when this is the layout the editor ships with. */
    val isDefault: Boolean get() = this == DEFAULT

    /** Adds an empty rail on the first edge that has none (bottom, top, right, left), or does nothing at the cap. */
    fun addRail(): RailLayout {
        if (rails.size >= MAX_RAILS) return this
        val used = rails.map { it.edge }.toSet()
        val edge = listOf(RailEdge.BOTTOM, RailEdge.TOP, RailEdge.RIGHT, RailEdge.LEFT).firstOrNull { it !in used }
            ?: RailEdge.BOTTOM
        val align = if (edge.vertical) RailAlign.START else RailAlign.CENTER
        val id = (1..MAX_RAILS + 1).map { "r$it" }.first { candidate -> rails.none { it.id == candidate } }
        return RailLayout(rails + Rail(id, edge, align, emptyList())).normalized()
    }

    /** Removes the rail; its controls fall back to the menu. */
    fun removeRail(id: String): RailLayout = RailLayout(rails.filterNot { it.id == id })

    fun withEdge(id: String, edge: RailEdge): RailLayout = map(id) { it.copy(edge = edge) }

    fun withAlign(id: String, align: RailAlign): RailLayout = map(id) { it.copy(align = align) }

    /**
     * Puts [control] on rail [railId] at [index] (the end by default), taking it off whichever rail held it. An
     * unknown control or rail does nothing.
     */
    fun place(control: String, railId: String, index: Int? = null): RailLayout {
        if (!RailControls.isKnown(control) || rails.none { it.id == railId }) return this
        val without = rails.map { it.copy(controls = it.controls - control) }
        return RailLayout(
            without.map { rail ->
                if (rail.id != railId) {
                    rail
                } else {
                    val at = (index ?: rail.controls.size).coerceIn(0, rail.controls.size)
                    rail.copy(controls = rail.controls.take(at) + control + rail.controls.drop(at))
                }
            },
        ).normalized()
    }

    /** Takes [control] off its rail: it is in the menu again. */
    fun unplace(control: String): RailLayout = RailLayout(rails.map { it.copy(controls = it.controls - control) })

    /** Moves [control] [delta] places along its rail (negative: toward the start), stopping at either end. */
    @Suppress("ReturnCount")
    fun nudge(control: String, delta: Int): RailLayout {
        val rail = railOf(control) ?: return this
        val from = rail.controls.indexOf(control)
        val to = (from + delta).coerceIn(0, rail.controls.size - 1)
        if (to == from) return this
        val list = rail.controls.toMutableList().apply { removeAt(from); add(to, control) }
        return map(rail.id) { it.copy(controls = list) }
    }

    private fun map(id: String, change: (Rail) -> Rail): RailLayout =
        RailLayout(rails.map { if (it.id == id) change(it) else it })

    /**
     * The text the settings store keeps: a version line, then one tab-separated line per rail (id, edge, align,
     * comma-separated controls). No rails at all is a valid layout (everything in the drop-down), a header alone.
     */
    fun encode(): String = (listOf(HEADER) + normalized().rails.map { rail ->
        listOf(rail.id, rail.edge.key, rail.align.key, rail.controls.joinToString(",")).joinToString(FIELD)
    }).joinToString(RECORD)

    companion object {
        const val MAX_RAILS = 4

        /** The first line of [encode]'s text: the format's version. A later version is read as the default. */
        const val HEADER = "graffux.rails.v1"

        private const val RECORD = "\n"
        private const val FIELD = "\t"
        private const val FIELD_COUNT = 4
        private const val CONTROLS_FIELD = 3
        private val ID = Regex("[a-z][a-z0-9]{0,15}")

        /** The rail holding the brush size: the one every install has always had. */
        const val TOOLS_ID = "tools"

        /** The 3D tools' own rail, stacked under [TOOLS_ID] (spec/rail-designer.md, "The 3D tools rail"). */
        const val TOOLS_3D_ID = "tools3d"

        /**
         * The controls [TOOLS_3D_ID] holds by default, in order. Each draws only where it applies (3D layer, 3D group).
         */
        val TOOLS_3D_CONTROLS: List<String> =
            listOf(
                RailControls.AXIS, RailControls.GRID, RailControls.GUIDES, RailControls.SYMMETRY, RailControls.LOFT,
                RailControls.RENDER, RailControls.DOF, RailControls.FOCAL, RailControls.VIEW,
                RailControls.CURVE_COPY,
            )

        /**
         * What the editor ships with: the brush size on the hand-away rail, the 3D tools on a rail of their own
         * beneath it (it draws nothing until a control on it applies), every other tool in the menu.
         */
        val DEFAULT = RailLayout(
            listOf(
                Rail(TOOLS_ID, RailEdge.HAND, RailAlign.START, listOf(RailControls.BRUSH_SIZE)),
                Rail(TOOLS_3D_ID, RailEdge.HAND, RailAlign.START, TOOLS_3D_CONTROLS),
            ),
        )

        /**
         * Reads [encode]'s text. Null or blank (nothing stored), an unreadable line, an unknown edge or place, an
         * unknown version or a bad or repeated rail id gives [DEFAULT], never an exception; a control id this build
         * does not know is dropped (its tool is in the drop-down), the rest kept.
         */
        @Suppress("ReturnCount")
        fun decode(raw: String?): RailLayout {
            if (raw.isNullOrBlank()) return DEFAULT
            val lines = raw.split(RECORD)
            if (lines.first() != HEADER) return DEFAULT
            val rails = lines.drop(1).filter { it.isNotEmpty() }.map { line ->
                val parts = line.split(FIELD)
                if (parts.size != FIELD_COUNT || !ID.matches(parts[0])) return DEFAULT
                val edge = RailEdge.ofKey(parts[1]) ?: return DEFAULT
                val align = RailAlign.ofKey(parts[2]) ?: return DEFAULT
                Rail(parts[0], edge, align, parts[CONTROLS_FIELD].split(",").filter { it.isNotEmpty() })
            }
            if (rails.size > MAX_RAILS || rails.map { it.id }.toSet().size != rails.size) return DEFAULT
            return RailLayout(rails).normalized()
        }
    }
}
