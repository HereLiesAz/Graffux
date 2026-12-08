package com.hereliesaz.graffitixr.common.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RailLayoutTest {

    private val everything = RailControls.ALL.toSet()

    @Test
    fun `the default is the brush size rail with the 3D tools rail stacked under it`() {
        val d = RailLayout.DEFAULT
        assertEquals(listOf(RailLayout.TOOLS_ID, RailLayout.TOOLS_3D_ID), d.rails.map { it.id })
        val tools = d.rails[0]
        assertEquals(RailEdge.HAND, tools.edge)
        assertEquals(RailAlign.START, tools.align)
        assertEquals(listOf(RailControls.BRUSH_SIZE), tools.controls)
        // The 3D rail shares the tool rail's edge and place: rails sharing a place stack in layout order, so it is
        // under the brush size, never beside it.
        val threeD = d.rails[1]
        assertEquals(tools.edge, threeD.edge)
        assertEquals(tools.align, threeD.align)
        val expected = listOf(
            RailControls.AXIS, RailControls.GRID, RailControls.GUIDES, RailControls.SYMMETRY, RailControls.LOFT,
            RailControls.RENDER, RailControls.DOF, RailControls.FOCAL, RailControls.VIEW,
            RailControls.CURVE_COPY,
        )
        assertEquals(expected, threeD.controls)
        // Every other tool is in the drop-down, in the order it always listed them.
        assertEquals(
            listOf("tool.fill", "tool.text", "grp.vector", "grp.select", "grp.transform", "grp.effects",
                "tool.gradient"),
            d.unassigned,
        )
        assertTrue(d.isDefault)
    }

    @Test
    fun `a stored layout is never given the 3D rail`() {
        // What the editor saved before the 3D rail existed: one rail, the brush size. It reads back as itself.
        val old = RailLayout.decode("${RailLayout.HEADER}\ntools\thand\tstart\tbrush.size")
        assertEquals(listOf(RailLayout.TOOLS_ID), old.rails.map { it.id })
        assertFalse(old.isDefault)
        assertTrue(RailControls.AXIS in old.unassigned && RailControls.VIEW in old.unassigned)
    }

    @Test
    fun `the 3D rail's controls are never lost when it is removed`() {
        val removed = RailLayout.DEFAULT.removeRail(RailLayout.TOOLS_3D_ID)
        assertTrue(RailControls.AXIS in removed.unassigned && RailControls.VIEW in removed.unassigned)
    }

    @Test
    fun `nothing stored, blank or the default's own text all read as the default`() {
        assertEquals(RailLayout.DEFAULT, RailLayout.decode(null))
        assertEquals(RailLayout.DEFAULT, RailLayout.decode(""))
        assertEquals(RailLayout.DEFAULT, RailLayout.decode("  \n"))
        assertEquals(RailLayout.DEFAULT, RailLayout.decode(RailLayout.DEFAULT.encode()))
    }

    @Test
    fun `an edited layout round trips exactly, order and all`() {
        val layout = RailLayout.DEFAULT.addRail().addRail()
            .place(RailControls.FILL, "r1").place(RailControls.TEXT, "r1").place(RailControls.GRID, "r1", 0)
            .withEdge("r1", RailEdge.LEFT).withAlign("r1", RailAlign.END)
            .place(RailControls.VIEW, "r2").withEdge("tools", RailEdge.TOP)
        val back = RailLayout.decode(layout.encode())
        assertEquals(layout, back)
        assertEquals(listOf("view.grid", "tool.fill", "tool.text"), back.rails.first { it.id == "r1" }.controls)
    }

    @Test
    fun `no rails at all is a valid layout and is not mistaken for nothing stored`() {
        val none = RailLayout(emptyList())
        val back = RailLayout.decode(none.encode())
        assertEquals(0, back.rails.size)
        assertEquals(RailControls.ALL, back.unassigned)
    }

    @Test
    fun `corrupt text falls back to the default, never throws`() {
        val bad = listOf(
            "garbage",
            "graffux.rails.v2\ntools\thand\tstart\tbrush.size",
            "${RailLayout.HEADER}\ntools\thand\tstart",
            "${RailLayout.HEADER}\ntools\tdiagonal\tstart\tbrush.size",
            "${RailLayout.HEADER}\ntools\thand\tmiddle\tbrush.size",
            "${RailLayout.HEADER}\nTOOLS\thand\tstart\tbrush.size",
            "${RailLayout.HEADER}\n\thand\tstart\tbrush.size",
            "${RailLayout.HEADER}\na\thand\tstart\t\na\tleft\tstart\t",
            (1..5).joinToString("\n", prefix = "${RailLayout.HEADER}\n") { "r$it\tleft\tstart\t" },
            "\u0000\u0001￿",
        )
        for (raw in bad) assertEquals("`$raw`", RailLayout.DEFAULT, RailLayout.decode(raw))
    }

    @Test
    fun `an unknown control is dropped and the rest is kept, a repeat keeps its first place`() {
        val raw = "${RailLayout.HEADER}\ntools\thand\tstart\tbrush.size,tool.laser,tool.fill" +
            "\nr1\tleft\tend\ttool.fill,tool.text"
        val layout = RailLayout.decode(raw)
        assertEquals(listOf("brush.size", "tool.fill"), layout.rails[0].controls)
        assertEquals(listOf("tool.text"), layout.rails[1].controls)
    }

    @Test
    fun `the rail count is capped, and a rail needs a free slot to be added`() {
        var layout = RailLayout.DEFAULT
        repeat(10) { layout = layout.addRail() }
        assertEquals(RailLayout.MAX_RAILS, layout.rails.size)
        assertEquals(layout.rails.size, layout.rails.map { it.id }.toSet().size)
        assertSame(layout, layout.addRail())
        // Normalising a hand-built oversized layout trims it.
        val big = RailLayout((1..9).map { Rail("r$it", RailEdge.LEFT, RailAlign.START, emptyList()) })
        assertEquals(RailLayout.MAX_RAILS, big.normalized().rails.size)
    }

    @Test
    fun `new rails take the free edges bottom first and a freed id comes back, never a duplicate`() {
        val one = RailLayout.DEFAULT.addRail()
        assertEquals(RailEdge.BOTTOM, one.rails.last().edge)
        assertEquals(RailAlign.CENTER, one.rails.last().align)
        val two = one.addRail()
        assertEquals(RailEdge.TOP, two.rails.last().edge)
        // Remove the first and add again: the freed id is taken again, and no id is ever duplicated.
        val gap = two.removeRail("r1").addRail()
        assertEquals(setOf("tools", "tools3d", "r1", "r2"), gap.rails.map { it.id }.toSet())
    }

    @Test
    fun `a control sits on one rail only and moving it takes it off the old one`() {
        val layout = RailLayout.DEFAULT.addRail().place(RailControls.BRUSH_SIZE, "r1")
        assertEquals(emptyList<String>(), layout.rails.first { it.id == "tools" }.controls)
        assertEquals(listOf("brush.size"), layout.rails.first { it.id == "r1" }.controls)
        assertEquals("r1", layout.railOf(RailControls.BRUSH_SIZE)?.id)
        // An unknown control or rail changes nothing.
        assertSame(layout, layout.place("tool.laser", "r1"))
        assertSame(layout, layout.place(RailControls.FILL, "nope"))
    }

    @Test
    fun `removing a rail or a control never loses it, it is in the drop-down`() {
        val full = RailLayout.DEFAULT.addRail().place(RailControls.FILL, "r1").place(RailControls.AXIS, "r1")
        val removed = full.removeRail("r1")
        assertTrue(RailControls.FILL in removed.unassigned && RailControls.AXIS in removed.unassigned)
        val unplaced = full.unplace(RailControls.BRUSH_SIZE)
        assertTrue(RailControls.BRUSH_SIZE in unplaced.unassigned)
        // With no rails at all every control, the brush size included, is in the drop-down.
        assertEquals(RailControls.ALL, RailLayout(emptyList()).unassigned)
        // Placed plus unassigned is always every control, exactly once.
        for (l in listOf(full, removed, unplaced, RailLayout.DEFAULT, RailLayout(emptyList()))) {
            val all = l.rails.flatMap { it.controls } + l.unassigned
            assertEquals(everything, all.toSet())
            assertEquals(everything.size, all.size)
        }
    }

    @Test
    fun `nudge reorders within the rail and stops at the ends`() {
        val l = RailLayout.DEFAULT.place(RailControls.FILL, "tools").place(RailControls.TEXT, "tools")
        assertEquals(listOf("brush.size", "tool.fill", "tool.text"), l.rails[0].controls)
        assertEquals(listOf("brush.size", "tool.text", "tool.fill"), l.nudge(RailControls.TEXT, -1).rails[0].controls)
        val nudged = l.nudge(RailControls.BRUSH_SIZE, 1).rails[0].controls
        assertEquals(listOf("tool.fill", "brush.size", "tool.text"), nudged)
        assertSame(l, l.nudge(RailControls.BRUSH_SIZE, -1))
        assertSame(l, l.nudge(RailControls.TEXT, 1))
        assertSame(l, l.nudge(RailControls.CURVE_COPY, 1))
    }

    @Test
    fun `place inserts at an index and clamps it`() {
        val l = RailLayout.DEFAULT.place(RailControls.FILL, "tools", 0).place(RailControls.TEXT, "tools", 99)
        assertEquals(listOf("tool.fill", "brush.size", "tool.text"), l.rails[0].controls)
    }

    @Test
    fun `hand edge follows handedness and left and right follow the layout direction`() {
        assertEquals(true, RailEdge.HAND.onStartSide(rightHanded = true))
        assertEquals(false, RailEdge.HAND.onStartSide(rightHanded = false))
        assertEquals(true, RailEdge.LEFT.onStartSide(rightHanded = false, ltr = true))
        assertEquals(false, RailEdge.RIGHT.onStartSide(rightHanded = true, ltr = true))
        assertEquals(false, RailEdge.LEFT.onStartSide(rightHanded = true, ltr = false))
        assertNull(RailEdge.TOP.onStartSide(true))
        assertNull(RailEdge.BOTTOM.onStartSide(false))
        assertFalse(RailEdge.TOP.vertical)
        assertTrue(RailEdge.HAND.vertical && RailEdge.LEFT.vertical && RailEdge.RIGHT.vertical)
    }

    @Test
    fun `every control id and key is unique, tab free and stable`() {
        assertEquals(RailControls.ALL.size, RailControls.ALL.toSet().size)
        assertTrue(RailControls.ALL.none { '\t' in it || ',' in it || '\n' in it })
        assertEquals(RailEdge.entries.size, RailEdge.entries.map { it.key }.toSet().size)
        // The stored spellings are a contract.
        assertEquals(listOf("hand", "left", "right", "top", "bottom"), RailEdge.entries.map { it.key })
        assertEquals(listOf("start", "center", "end"), RailAlign.entries.map { it.key })
        assertEquals(
            listOf("brush.size", "tool.fill", "tool.text", "grp.vector", "grp.select", "grp.transform", "grp.effects",
                "view.axis", "view.grid", "view.fit", "tool.guides", "tool.symmetry", "tool.loft",
                "tool.render", "tool.dof", "tool.focal", "tool.gradient", "tool.curvecopy"),
            RailControls.ALL,
        )
    }
}
