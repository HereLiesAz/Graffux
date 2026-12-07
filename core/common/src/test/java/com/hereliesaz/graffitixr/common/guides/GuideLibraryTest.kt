package com.hereliesaz.graffitixr.common.guides

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The saved guide sets: [GuideLibrary]. */
class GuideLibraryTest {
    private fun g(id: String, x: Float = 1f) = DrawingGuide(id, GuideKind.AXIS_LINE.key, x = x, angle = 90f)

    @Test
    fun `saving adds a named set, trims and bounds the name, and refuses an empty set or a taken id`() {
        var lib = GuideLibrary().saved("s1", "  Tree  ", listOf(g("a"), g("b")))
        assertEquals(listOf("Tree"), lib.sets.map { it.name })
        assertEquals(2, lib.sets[0].guides.size)
        lib = lib.saved("s2", "", listOf(g("a")))
        assertEquals(GuideLibrary.DEFAULT_NAME, lib.sets[1].name)
        lib = lib.saved("s3", "x".repeat(99), listOf(g("a")))
        assertEquals(GuideLibrary.MAX_NAME, lib.sets[2].name.length)
        assertSame(lib, lib.saved("s4", "none", emptyList()))
        assertSame(lib, lib.saved("s1", "again", listOf(g("a"))))
    }

    @Test
    fun `a full library keeps what it has`() {
        var lib = GuideLibrary()
        for (i in 0 until GuideLibrary.MAX_SETS) lib = lib.saved("s$i", "n$i", listOf(g("a")))
        assertEquals(GuideLibrary.MAX_SETS, lib.sets.size)
        assertSame(lib, lib.saved("extra", "extra", listOf(g("a"))))
    }

    @Test
    fun `removing and renaming act on their set only`() {
        val lib = GuideLibrary().saved("s1", "A", listOf(g("a"))).saved("s2", "B", listOf(g("a")))
        assertEquals(listOf("s2"), lib.removed("s1").sets.map { it.id })
        assertEquals(lib, lib.removed("nope"))
        assertEquals(listOf("A", "Renamed"), lib.renamed("s2", " Renamed ").sets.map { it.name })
        assertEquals(lib, lib.renamed("nope", "x"))
    }

    @Test
    fun `reusing adds fresh copies, visible, and never repeats an id`() {
        val lib = GuideLibrary().saved("s1", "A", listOf(g("a"), g("b").copy(visible = false)))
        val existing = listOf(g("a", x = 9f))
        var n = 0
        // The first fresh id collides with an existing one and is skipped.
        val ids = listOf("a", "n1", "n2")
        val out = lib.reused("s1", existing, newId = { ids[n++] })
        assertEquals(3, out.size)
        assertEquals(listOf("a", "n1", "n2"), out.map { it.id })
        assertTrue(out.drop(1).all { it.visible })
        assertEquals(9f, out[0].x, 0f)
    }

    @Test
    fun `reusing stops at the project's guide cap and does nothing for an unknown set`() {
        val lib = GuideLibrary().saved("s1", "A", listOf(g("a"), g("b"), g("c")))
        val nearlyFull = (0 until DrawingGuide.MAX_GUIDES - 1).map { g("e$it") }
        var n = 0
        val out = lib.reused("s1", nearlyFull, newId = { "n${n++}" })
        assertEquals(DrawingGuide.MAX_GUIDES, out.size)
        assertSame(nearlyFull, lib.reused("nope", nearlyFull, newId = { "x" }))
    }

    @Test
    fun `a library survives encode and decode, kinds this build does not know included`() {
        val unknown = DrawingGuide("u", "from-the-future", x = 3f)
        val lib = GuideLibrary().saved("s1", "A", listOf(g("a"), unknown))
        val back = GuideLibrary.decode(lib.encode())
        assertEquals(lib, back)
        assertEquals("from-the-future", back.sets[0].guides[1].kind)
    }

    @Test
    fun `damaged or empty text reads as an empty library, and a read set is cleaned`() {
        assertEquals(GuideLibrary(), GuideLibrary.decode(null))
        assertEquals(GuideLibrary(), GuideLibrary.decode(""))
        assertEquals(GuideLibrary(), GuideLibrary.decode("{not json"))
        assertEquals(GuideLibrary(), GuideLibrary.decode("[1,2]"))
        val raw = """{"sets":[{"id":"s","name":"  ","guides":[{"id":"a","kind":"axis"}]},""" +
            """{"id":"s","name":"dup","guides":[{"id":"a","kind":"axis"}]},""" +
            """{"id":"e","name":"empty","guides":[]}],"future":1}"""
        val lib = GuideLibrary.decode(raw)
        assertEquals(1, lib.sets.size)
        assertEquals(GuideLibrary.DEFAULT_NAME, lib.sets[0].name)
        assertFalse(lib.sets.any { it.id == "e" })
    }
}
