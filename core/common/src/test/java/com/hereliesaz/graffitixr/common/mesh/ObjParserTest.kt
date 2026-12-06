package com.hereliesaz.graffitixr.common.mesh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * OBJ parsing. Real files come out of a dozen exporters, so most of these cover the spellings and
 * omissions that actually turn up rather than the happy path.
 */
class ObjParserTest {

    private val triangle = """
        v 0 0 0
        v 1 0 0
        v 0 1 0
        vt 0 0
        vt 1 0
        vt 0 1
        vn 0 0 1
        f 1/1/1 2/2/2 3/3/3
    """.trimIndent()

    private fun pos(mesh: Mesh, vertex: Int) = floatArrayOf(
        mesh.vertices[vertex * Mesh.FLOATS_PER_VERTEX],
        mesh.vertices[vertex * Mesh.FLOATS_PER_VERTEX + 1],
        mesh.vertices[vertex * Mesh.FLOATS_PER_VERTEX + 2],
    )

    private fun normal(mesh: Mesh, vertex: Int) = floatArrayOf(
        mesh.vertices[vertex * Mesh.FLOATS_PER_VERTEX + Mesh.NORMAL_OFFSET],
        mesh.vertices[vertex * Mesh.FLOATS_PER_VERTEX + Mesh.NORMAL_OFFSET + 1],
        mesh.vertices[vertex * Mesh.FLOATS_PER_VERTEX + Mesh.NORMAL_OFFSET + 2],
    )

    private fun uv(mesh: Mesh, vertex: Int) = floatArrayOf(
        mesh.vertices[vertex * Mesh.FLOATS_PER_VERTEX + Mesh.UV_OFFSET],
        mesh.vertices[vertex * Mesh.FLOATS_PER_VERTEX + Mesh.UV_OFFSET + 1],
    )

    @Test
    fun `parses a triangle with positions, uvs and normals`() {
        val mesh = ObjParser.parse(triangle)
        assertEquals(3, mesh.vertexCount)
        assertEquals(1, mesh.triangleCount)
        assertEquals(0f, pos(mesh, 0)[0], 0f)
        assertEquals(1f, pos(mesh, 1)[0], 0f)
        assertEquals(1f, normal(mesh, 0)[2], 0f)
    }

    @Test
    fun `V is flipped into GL texture convention`() {
        // OBJ's V axis points up; GL's points down. Getting this wrong renders every texture
        // upside down, and would put paint in the wrong place later.
        val mesh = ObjParser.parse(triangle)
        assertEquals(1f, uv(mesh, 0)[1], 1e-5f)   // vt 0 0 -> v = 1
        assertEquals(0f, uv(mesh, 2)[1], 1e-5f)   // vt 0 1 -> v = 0
    }

    @Test
    fun `handles every f corner spelling`() {
        // v, v/vt, v//vn, v/vt/vn all appear in the wild.
        listOf(
            "f 1 2 3",
            "f 1/1 2/2 3/3",
            "f 1//1 2//1 3//1",
            "f 1/1/1 2/2/1 3/3/1",
        ).forEach { face ->
            val mesh = ObjParser.parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\nvn 0 0 1\n$face")
            assertEquals("for '$face'", 1, mesh.triangleCount)
        }
    }

    @Test
    fun `negative indices count backwards from the end`() {
        val mesh = ObjParser.parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nf -3 -2 -1")
        assertEquals(1, mesh.triangleCount)
        assertEquals(0f, pos(mesh, 0)[0], 0f)
        assertEquals(1f, pos(mesh, 1)[0], 0f)
    }

    @Test
    fun `a quad is triangulated into two triangles`() {
        val quad = """
            v 0 0 0
            v 1 0 0
            v 1 1 0
            v 0 1 0
            f 1 2 3 4
        """.trimIndent()
        assertEquals(2, ObjParser.parse(quad).triangleCount)
    }

    @Test
    fun `an n-gon fans into n-2 triangles`() {
        val pentagon = (1..5).joinToString("\n") { "v $it 0 0" } + "\nf 1 2 3 4 5"
        assertEquals(3, ObjParser.parse(pentagon).triangleCount)
    }

    @Test
    fun `corners sharing a full triple are emitted once`() {
        // Two triangles over four positions sharing an edge: 4 unique corners, not 6.
        val quad = """
            v 0 0 0
            v 1 0 0
            v 1 1 0
            v 0 1 0
            vn 0 0 1
            f 1//1 2//1 3//1
            f 1//1 3//1 4//1
        """.trimIndent()
        val mesh = ObjParser.parse(quad)
        assertEquals(4, mesh.vertexCount)
        assertEquals(2, mesh.triangleCount)
        assertEquals(6, mesh.indices.size)
    }

    @Test
    fun `the same position with different uvs stays two vertices`() {
        // A seam: GL indexes one attribute set per vertex, so a split UV must split the vertex.
        val seam = """
            v 0 0 0
            v 1 0 0
            v 0 1 0
            vt 0 0
            vt 0.5 0.5
            f 1/1 2/1 3/1
            f 1/2 2/1 3/1
        """.trimIndent()
        assertEquals(4, ObjParser.parse(seam).vertexCount)
    }

    @Test
    fun `normals are generated when the file has none`() {
        // A model exported without normals must still shade, not render flat black.
        val mesh = ObjParser.parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3")
        val n = normal(mesh, 0)
        assertEquals(1f, sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]), 1e-4f)
        // This triangle lies in the XY plane wound counter-clockwise, so +Z.
        assertEquals(1f, n[2], 1e-4f)
    }

    @Test
    fun `generated normals are smoothed across shared vertices`() {
        // Two faces meeting at a fold: the shared vertices average, so the surface reads as curved
        // rather than faceted.
        val fold = """
            v 0 0 0
            v 1 0 0
            v 0 1 0
            v 1 1 1
            f 1 2 3
            f 2 4 3
        """.trimIndent()
        val mesh = ObjParser.parse(fold)
        val shared = normal(mesh, 1)
        assertEquals(1f, sqrt(shared[0] * shared[0] + shared[1] * shared[1] + shared[2] * shared[2]), 1e-4f)
        // Averaged, so it can't still be the first face's pure +Z.
        assertTrue("expected a blended normal, got ${shared.toList()}", abs(shared[2] - 1f) > 1e-3f)
    }

    @Test
    fun `missing uvs default to zero rather than failing`() {
        val mesh = ObjParser.parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3")
        assertEquals(0f, uv(mesh, 0)[0], 0f)
        assertEquals(0f, uv(mesh, 0)[1], 0f)
    }

    @Test
    fun `comments, blank lines and unknown directives are skipped`() {
        val messy = """
            # exported by something
            mtllib scene.mtl
            o Cube
            g mesh1
            s off
            usemtl Material

            v 0 0 0
            v 1 0 0
            v 0 1 0
            f 1 2 3   # trailing comment
        """.trimIndent()
        assertEquals(1, ObjParser.parse(messy).triangleCount)
    }

    @Test
    fun `a vertex with a trailing weight still parses`() {
        assertEquals(1, ObjParser.parse("v 0 0 0 1.0\nv 1 0 0 1.0\nv 0 1 0 1.0\nf 1 2 3").triangleCount)
    }

    @Test(expected = ObjParser.ObjParseException::class)
    fun `a file with no faces is rejected`() {
        ObjParser.parse("v 0 0 0\nv 1 0 0")
    }

    @Test(expected = ObjParser.ObjParseException::class)
    fun `a face referencing a missing vertex is rejected`() {
        ObjParser.parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 99")
    }

    @Test(expected = ObjParser.ObjParseException::class)
    fun `non-OBJ text is rejected rather than yielding an empty mesh`() {
        ObjParser.parse("this is not a model at all")
    }

    // ── Mesh measurements, which the camera frames against ───────────────────────────────────

    @Test
    fun `bounds, centre and radius describe the model`() {
        val box = """
            v -1 -2 -3
            v 1 2 3
            v 0 0 0
            f 1 2 3
        """.trimIndent()
        val mesh = ObjParser.parse(box)
        val b = mesh.bounds()!!
        assertEquals(-1f, b[0], 0f); assertEquals(-2f, b[1], 0f); assertEquals(-3f, b[2], 0f)
        assertEquals(1f, b[3], 0f); assertEquals(2f, b[4], 0f); assertEquals(3f, b[5], 0f)

        val c = mesh.center()
        assertEquals(0f, c[0], 1e-5f); assertEquals(0f, c[1], 1e-5f); assertEquals(0f, c[2], 1e-5f)

        // Longest edge is Z (6), so radius 3.
        assertEquals(3f, mesh.radius(), 1e-5f)
    }

    @Test
    fun `an empty mesh reports no bounds and a safe radius`() {
        val empty = Mesh(FloatArray(0), IntArray(0))
        assertNull(empty.bounds())
        assertEquals(1f, empty.radius(), 0f)
        assertNotNull(empty.center())
    }

    @Test
    fun `corners that used to collide under the old packed key stay distinct`() {
        // Regression: corner de-dup used to key on (vi+1)*0xFFFFFF + (ti+1)*0xFFFF + (ni+1), which
        // is not injective — gcd(0xFFFFFF, 0xFFFF) = 255, so (vi=257, ti=0) and (vi=0, ti=65793)
        // packed to the identical Long. A large enough mesh could silently snap a corner to an
        // unrelated vertex position elsewhere in the mesh: no exception, no log, just corrupted
        // geometry. 258 positions and 65794 UVs are the minimum needed for indices 257 and 65793
        // to be valid at all — this is the actual collision, not a scaled-down stand-in for it.
        val obj = buildString {
            repeat(258) { append("v 0 0 0\n") }
            repeat(65794) { append("vt 0 0\n") }
            append("f 258/1 1/1 1/1\n")   // corners (vi=257,ti=0) and (vi=0,ti=0)
            append("f 1/65794 1/1 1/1\n") // corners (vi=0,ti=65793) and (vi=0,ti=0) [dup of above]
        }

        val mesh = ObjParser.parse(obj)

        // Three distinct corners were referenced — (257,0), (0,0), (0,65793) — so three vertices
        // must be emitted. The old key collapsed the first and third into one, emitting two.
        assertEquals(3, mesh.vertexCount)
    }

    @Test
    fun `faces that skip the file's normals still get generated ones`() {
        val mesh = ObjParser.parse(
            """
            v 0 0 0
            v 1 0 0
            v 0 1 0
            vn 0 0 1
            vt 0 0
            f 1/1 2/1 3/1
            """.trimIndent(),
        )
        for (v in 0 until mesh.vertices.size / Mesh.FLOATS_PER_VERTEX) {
            val n = normal(mesh, v)
            assertEquals(1f, sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]), 1e-4f)
            assertEquals(1f, n[2], 1e-4f)
        }
    }

    @Test
    fun `a one-dimensional vt is accepted with v defaulting to 0`() {
        val mesh = ObjParser.parse(
            """
            v 0 0 0
            v 1 0 0
            v 0 1 0
            vt 0.5
            f 1/1 2/1 3/1
            """.trimIndent(),
        )
        assertEquals(0.5f, uv(mesh, 0)[0], 1e-6f)
        assertEquals(1f, uv(mesh, 0)[1], 1e-6f) // V flipped into GL convention: 1 - 0
    }

    @Test(expected = ObjParser.ObjParseException::class)
    fun `a non-finite vertex coordinate is rejected`() {
        ObjParser.parse("v nan 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3")
    }

    // Size limits: a model file is untrusted input (a picked file, a .fux, a co-op peer).

    @Test
    fun `a model with more vertices than the limit is refused`() {
        val obj = StringBuilder()
        repeat(ObjParser.MAX_VERTICES + 1) { obj.append("v 0 0 0\n") }
        obj.append("f 1 1 1\n")
        val e = runCatching { ObjParser.parse(obj.toString()) }.exceptionOrNull()
        assertTrue(e.toString(), e is ObjParser.ObjParseException)
    }

    @Test
    fun `positions uvs normals triangles and emitted vertices are each limited`() {
        val limits = ObjParser.Limits(maxVertices = 4, maxTriangles = 2)
        fun fails(obj: String) =
            runCatching { ObjParser.parse(obj, limits) }.exceptionOrNull() is ObjParser.ObjParseException
        val v = "v 0 0 0\nv 1 0 0\nv 0 1 0\n"
        assertTrue(fails(v + "v 1 1 0\nv 2 2 2\nf 1 2 3\n"))
        assertTrue(fails(v + "vt 0 0\n".repeat(5) + "f 1 2 3\n"))
        assertTrue(fails(v + "vn 0 0 1\n".repeat(5) + "f 1 2 3\n"))
        assertTrue(fails(v + "f 1 2 3\nf 1 2 3\nf 1 2 3\n"))
        // Distinct uv per corner: 3 positions x 3 uvs = 9 emitted vertices.
        assertTrue(fails(v + "vt 0 0\nvt 1 0\nvt 0 1\nf 1/1 2/2 3/3\nf 1/2 2/3 3/1\n"))
        // Exactly at the limits still parses.
        val ok = ObjParser.parse(v + "v 1 1 0\nf 1 2 3\nf 2 3 4\n", limits)
        assertEquals(2, ok.triangleCount)
    }

    // The bound must hold before anything is materialised: a line is measured, not split, first.

    private val tri = "v 0 0 0\nv 1 0 0\nv 0 1 0\n"

    private fun assertRefused(text: String, containing: String) {
        val e = runCatching { ObjParser.parse(text) }.exceptionOrNull()
        assertTrue(e.toString(), e is ObjParser.ObjParseException && e.message.orEmpty().contains(containing))
    }

    @Test(timeout = 30_000)
    fun `one enormous face line is refused without being split`() =
        assertRefused(tri + "f " + "1 ".repeat(500_000) + "\n", "line")

    @Test(timeout = 30_000)
    fun `one enormous position line is refused without being split`() =
        assertRefused("v " + "0 ".repeat(4_000_000) + "\n" + tri, "line")

    @Test(timeout = 30_000)
    fun `a body with no newline at all is refused`() = assertRefused("x".repeat(10_000_000), "line")

    @Test
    fun `a long comment is skipped, not refused`() {
        val comment = "# " + "x".repeat(1_000_000) + "\n"
        val mesh = ObjParser.parse(comment + tri + "f 1 2 3 # " + "y".repeat(100_000) + "\n")
        assertEquals(1, mesh.triangleCount)
    }

    @Test
    fun `a face with an absurd number of corners is refused`() =
        assertRefused(tri + "f " + "1 ".repeat(ObjParser.MAX_FACE_CORNERS + 1) + "\n", "corners")

    @Test(timeout = 120_000)
    fun `a flat-shaded model at the triangle cap still imports`() {
        // Every corner has its own position, so 400,000 triangles emit 1,200,000 vertices: three per triangle.
        val triangles = ObjParser.MAX_TRIANGLES
        val obj = StringBuilder(triangles * 40)
        for (t in 0 until triangles) {
            obj.append("v ").append(t).append(" 0 0\nv ").append(t).append(" 1 0\nv ").append(t).append(" 0 1\n")
        }
        for (t in 0 until triangles) {
            val a = 3 * t + 1
            obj.append("f ").append(a).append(' ').append(a + 1).append(' ').append(a + 2).append('\n')
        }
        val mesh = ObjParser.parse(obj.toString())
        assertEquals(triangles, mesh.triangleCount)
        assertEquals(3 * triangles, mesh.vertexCount)
    }

    @Test
    fun `the vertex cap is three times the triangle cap`() =
        assertEquals(3 * ObjParser.MAX_TRIANGLES, ObjParser.MAX_VERTICES)

    // Line endings: \n, \r\n and a bare \r (old Mac exporters) all end a line.

    private val triLines = listOf("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3")

    @Test
    fun `a file with bare carriage returns parses`() {
        assertEquals(1, ObjParser.parse(triLines.joinToString("\r", postfix = "\r")).triangleCount)
        assertEquals(1, ObjParser.parse(triLines.joinToString("\r")).triangleCount)
    }

    @Test
    fun `windows and mixed line endings still parse`() {
        assertEquals(1, ObjParser.parse(triLines.joinToString("\r\n", postfix = "\r\n")).triangleCount)
        assertEquals(1, ObjParser.parse("v 0 0 0\r\nv 1 0 0\rv 0 1 0\nf 1 2 3\r\n\r\n").triangleCount)
    }

    @Test
    fun `the line cap still applies when lines are carriage-return separated`() {
        assertRefused(triLines.take(3).joinToString("\r") + "\rf " + "1 ".repeat(100_000) + "\r", "line")
    }

    // The dedupe map: a position-only corner packs to (index + 1) shl 42, so a weak hash clusters them.

    @Test(timeout = 60_000)
    fun `sequential position-only keys do not cluster in the dedupe map`() {
        val n = ObjParser.MAX_VERTICES
        val map = LongIntMap()
        for (i in 0 until n) map[(i + 1).toLong() shl 42] = i
        for (i in 0 until n) assertEquals(i, map[(i + 1).toLong() shl 42])
        assertEquals(-1, map[(n + 5).toLong() shl 42])
        // About one to three slots per operation; clustering into runs of hundreds would be 100x this.
        assertTrue("probes ${map.probes} for ${2 * n} operations", map.probes < 6L * n)
    }

    @Test
    fun `corners with only a position still dedupe`() {
        val mesh = ObjParser.parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nv 1 1 0\nf 1 2 3\nf 2 4 3\nf 1 2 3\n")
        assertEquals(4, mesh.vertexCount)
        assertEquals(3, mesh.triangleCount)
    }

    // Memory: lists stop growing at their limit, instead of doubling past it.

    @Test
    fun `a list never grows past its limit and hands back an exact array without a copy`() {
        val floats = FloatList(maxCapacity = 3_000)
        repeat(3_000) { floats.add(it.toFloat()) }
        assertEquals(3_000, floats.capacity)
        assertTrue(floats.toArray() === floats.toArray())
        assertEquals(2_999f, floats[2_999], 0f)
        assertTrue(runCatching { floats.add(1f) }.isFailure)
        val ints = IntList(maxCapacity = 1_500)
        repeat(1_500) { ints.add(it) }
        assertEquals(1_500, ints.capacity)
        val partial = FloatList(maxCapacity = 1_000_000).apply { repeat(10) { add(1f) } }
        assertEquals(10, partial.toArray().size)
    }

    @Test
    fun `a model that fills its limits builds from lists that are exactly full`() {
        val limits = ObjParser.Limits(maxVertices = 6, maxTriangles = 2)
        val mesh = ObjParser.parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nv 1 1 0\nf 1 2 3\nf 2 4 3\n", limits)
        assertEquals(2, mesh.triangleCount)
        assertEquals(4, mesh.vertexCount)
    }

    @Test
    fun `generated normals survive a small-triangle model`() {
        // A 0.5 mm triangle: its cross product (~2.5e-7) is far below any absolute threshold.
        val mesh = ObjParser.parse("v 0 0 0\nv 0.0005 0 0\nv 0 0.0005 0\nf 1 2 3\n")
        val n = normal(mesh, 0)
        assertEquals(1f, n[2], 1e-4f)
        assertEquals(0f, n[1], 1e-4f)
    }
}
