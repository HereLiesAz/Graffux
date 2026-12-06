package com.hereliesaz.graffux

import org.junit.Assert.assertEquals
import org.junit.Test

/** Regression: two `INSTALLED` headings (brush packs + effect filters) must not share a LazyColumn key. */
class CarouselRowKeyTest {
    @Test
    fun repeatedHeadingNamesGetDistinctKeys() {
        val rows: List<Any> = listOf("INSTALLED", "x", "INSTALLED")
        val keys = rows.mapIndexed { i, r -> carouselRowKey(i, r) }
        assertEquals(keys.size, keys.toSet().size)
    }
}
