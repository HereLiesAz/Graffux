package com.hereliesaz.graffux

/**
 * LazyColumn key for a set-list row. Heading rows are not deduped (only group keys are), and two
 * sections can share a name (`INSTALLED` in brushes and effects), so a heading's key carries its
 * position; a repeated key throws on composition.
 */
internal fun carouselRowKey(index: Int, row: Any): String =
    if (row is CarouselTabGroup) row.key else "section.$index.$row"
