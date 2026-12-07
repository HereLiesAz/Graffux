package com.hereliesaz.graffitixr.common.azphalt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AzphaltManifestTest {

    @Test
    fun `palette tools follow installed brush capabilities and ignore unknown tools`() {
        fun manifest(id: String, kind: String) = parseManifest(
            """{"azphalt":"0.1","id":"$id","name":"Brush pack","version":"1.0.0",
                "kind":"asset","license":"MIT","compat":">=0.1",
                "contributes":{"paletteTools":[{"id":"mix","name":"Wet paint mixer","kind":"$kind"}]},
                "files":{}}""",
        )
        val first = manifest("com.paint.first", PaletteToolContribution.WET_PAINT)
        val second = manifest("com.paint.second", PaletteToolContribution.WET_PAINT)
        val future = manifest("com.paint.future", "unsupported-mixer")
        assertTrue(availablePaletteTools(emptyList()).isEmpty())
        assertTrue(availablePaletteTools(listOf(first to false)).isEmpty())
        assertTrue(availablePaletteTools(listOf(future to true)).isEmpty())
        assertEquals(
            listOf("Wet paint mixer"),
            availablePaletteTools(listOf(first to true, second to true, future to true)).map { it.name },
        )
        assertTrue(availablePaletteTools(listOf(first to false, second to false)).isEmpty())
    }

    @Test
    fun `installed brush packs can declare a colour-picker tool without executable code`() {
        val manifest = parseManifest(
            """{"azphalt":"0.1","id":"com.paint.oil","name":"Oil","version":"1.0.0",
                "kind":"asset","license":"MIT","compat":">=0.1",
                "contributes":{"paletteTools":[
                    {"id":"wet-paint","name":"Wet paint mixer","kind":"wet-paint"}]},
                "assets":[{"type":"brush","path":"tip.png","params":{"painterly":1}}],
                "files":{}}""",
        )
        assertEquals(ExtensionKind.ASSET, manifest.kind)
        assertNull(manifest.entry)
        assertTrue(manifest.capabilities.isEmpty())
        assertEquals(PaletteToolContribution.WET_PAINT, manifest.contributes!!.paletteTools.single().kind)
        assertEquals("Wet paint mixer", manifest.contributes!!.paletteTools.single().name)
    }

    @Test
    fun `legacy add-ons declare no palette controls`() {
        val manifest = parseManifest(
            """{"azphalt":"0.1","id":"com.paint.plain","name":"Plain","version":"1.0.0",
                "kind":"asset","license":"MIT","compat":">=0.1","files":{}}""",
        )
        assertTrue(manifest.contributes?.paletteTools.orEmpty().isEmpty())
    }

    @Test
    fun `parses the invert example manifest`() {
        val m = parseManifest(
            """
            {
              "azphalt": "0.1",
              "id": "com.hereliesaz.invert",
              "name": "Invert",
              "version": "1.0.0",
              "kind": "code",
              "license": "MIT",
              "author": "Az",
              "description": "Invert layer colors, by adjustable strength.",
              "compat": ">=0.1",
              "entry": "code/main.js",
              "runtime": "js",
              "capabilities": ["bitmap", "params", "canvas"],
              "contributes": { "filters": [{ "id": "invert", "name": "Invert", "entry": "invert", "ui": "ui/panel.json" }] },
              "files": {}
            }
            """.trimIndent(),
        )
        assertEquals("com.hereliesaz.invert", m.id)
        assertEquals(ExtensionKind.CODE, m.kind)
        assertEquals(Runtime.JS, m.runtime)
        assertEquals(listOf(Capability.BITMAP, Capability.PARAMS, Capability.CANVAS), m.capabilities)
        assertEquals("invert", m.contributes?.filters?.single()?.id)
    }

    @Test
    fun `parses an asset manifest with lut assets`() {
        val m = parseManifest(
            """
            {
              "azphalt": "0.1", "id": "com.filmluts.teal", "name": "Teal LUT",
              "version": "1.0.0", "kind": "asset", "license": "CC-BY-4.0", "compat": ">=0.1",
              "assets": [{ "type": "lut", "path": "assets/teal.cube" }], "files": {}
            }
            """.trimIndent(),
        )
        assertEquals(ExtensionKind.ASSET, m.kind)
        assertEquals(AssetType.LUT, m.assets.single().type)
        assertEquals("assets/teal.cube", m.assets.single().path)
        assertNull(m.runtime)
        assertTrue(m.capabilities.isEmpty())
    }

    @Test
    fun `tolerates unknown future fields`() {
        val m = parseManifest(
            """
            { "azphalt":"0.2","id":"x.y","name":"N","version":"1.0.0","kind":"mixed",
              "license":"MIT","compat":">=0.2","files":{},"somethingNew":{"a":1},"pricing":42 }
            """.trimIndent(),
        )
        assertEquals(ExtensionKind.MIXED, m.kind)
    }

    @Test
    fun `parses shader and transition assets with params and ui`() {
        val m = parseManifest(
            """
            {
              "azphalt": "0.1", "id": "com.fx.pack", "name": "FX", "version": "1.0.0",
              "kind": "asset", "license": "MIT", "compat": ">=0.1",
              "assets": [
                { "type": "shader", "path": "assets/glow.fs", "params": { "format": "isf" }, "ui": "ui/glow.json" },
                { "type": "transition", "path": "assets/wipe.glsl", "params": { "format": "gl-transition" } }
              ],
              "files": {}
            }
            """.trimIndent(),
        )
        assertEquals(AssetType.SHADER, m.assets[0].type)
        assertEquals("ui/glow.json", m.assets[0].ui)
        assertEquals("isf", m.assets[0].params?.get("format")?.let { it.toString().trim('"') })
        assertEquals(AssetType.TRANSITION, m.assets[1].type)
        assertNull(m.assets[1].ui)
    }

    @Test
    fun `parses AI model assets with role and byteSize`() {
        val m = parseManifest(
            """
            {
              "azphalt": "0.1", "id": "com.ai.seg", "name": "Segmenter", "version": "1.0.0",
              "kind": "asset", "license": "MIT", "compat": ">=0.1",
              "targetApps": ["com.hereliesaz.graffitixr"],
              "assets": [
                { "type": "tflite", "path": "models/seg.tflite", "role": "segmentation", "byteSize": 4194304 },
                { "type": "lut", "path": "assets/grade.cube" }
              ],
              "files": {}
            }
            """.trimIndent(),
        )
        assertEquals(AssetType.TFLITE, m.assets[0].type)
        assertTrue(m.assets[0].type.isModel)
        assertEquals("segmentation", m.assets[0].role)
        assertEquals(4194304L, m.assets[0].byteSize)
        assertEquals(listOf("com.hereliesaz.graffitixr"), m.targetApps)
        assertFalse(m.assets[1].type.isModel)
    }

    @Test
    fun `parses the newer model asset types and flags them as models`() {
        val m = parseManifest(
            """
            {
              "azphalt": "0.1", "id": "com.ai.bundle", "name": "Bundles", "version": "1.0.0",
              "kind": "asset", "license": "MIT", "compat": ">=0.1",
              "assets": [
                { "type": "model",       "path": "models/generic.bin",  "role": "depth" },
                { "type": "task",        "path": "models/task/",        "role": "detection" },
                { "type": "vosk-bundle", "path": "models/vosk/",        "role": "asr" }
              ],
              "files": {}
            }
            """.trimIndent(),
        )
        assertEquals(AssetType.MODEL, m.assets[0].type)
        assertEquals(AssetType.TASK, m.assets[1].type)
        assertEquals(AssetType.VOSK_BUNDLE, m.assets[2].type)
        assertTrue(m.assets.all { it.type.isModel })
    }

    @Test
    fun `maturity defaults to general and reads mature`() {
        val bare = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"asset",
                "license":"MIT","compat":">=0.1","files":{} }""".trimIndent(),
        )
        assertEquals(Maturity.GENERAL, bare.maturity)
        val mature = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"asset",
                "license":"MIT","compat":">=0.1","maturity":"mature","files":{} }""".trimIndent(),
        )
        assertEquals(Maturity.MATURE, mature.maturity)
        // A malformed/newer maturity value degrades to the documented default rather than throwing.
        val weird = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"asset",
                "license":"MIT","compat":">=0.1","maturity":"nsfw-plus","files":{} }""".trimIndent(),
        )
        assertEquals(Maturity.GENERAL, weird.maturity)
        // Case and padding are not "newer values": the age gate must not fail open on them.
        val shouty = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"asset",
                "license":"MIT","compat":">=0.1","maturity":" Mature ","files":{} }""".trimIndent(),
        )
        assertEquals(Maturity.MATURE, shouty.maturity)
    }

    @Test
    fun `parses contentRights and physical scale on an asset`() {
        val m = parseManifest(
            """
            {
              "azphalt":"0.1","id":"com.paper.pack","name":"Papers","version":"1.0.0",
              "kind":"asset","license":"CC-BY-4.0","compat":">=0.1",
              "assets":[{
                "type":"pattern","path":"assets/kraft.png",
                "contentRights":{ "attribution":"Photos by Az","attributionRequired":true,"commercialUse":true },
                "physical":{ "width":210,"height":297,"unit":"mm","dpi":300,"tileWidth":50,"tileHeight":50 }
              }],
              "files":{}
            }
            """.trimIndent(),
        )
        val asset = m.assets.single()
        assertEquals("Photos by Az", asset.contentRights?.attribution)
        assertEquals(true, asset.contentRights?.attributionRequired)
        assertEquals(true, asset.contentRights?.commercialUse)
        assertEquals(210f, asset.physical?.width)
        assertEquals("mm", asset.physical?.unit)
        assertEquals(300f, asset.physical?.dpi)
        assertEquals(50f, asset.physical?.tileWidth)
    }

    @Test
    fun `assets without contentRights or physical leave them null`() {
        val m = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"asset",
                "license":"MIT","compat":">=0.1","assets":[{"type":"lut","path":"g.cube"}],"files":{} }""".trimIndent(),
        )
        assertNull(m.assets.single().contentRights)
        assertNull(m.assets.single().physical)
    }

    @Test
    fun `unrecognized asset type parses as UNKNOWN instead of throwing`() {
        // A type newer than this build knows about must not break the parse.
        val m = parseManifest(
            """
            {
              "azphalt": "0.1", "id": "com.x.y", "name": "N", "version": "1.0.0",
              "kind": "asset", "license": "MIT", "compat": ">=0.1",
              "assets": [{ "type": "quantum-brush", "path": "assets/q.bin" }],
              "files": {}
            }
            """.trimIndent(),
        )
        assertEquals(AssetType.UNKNOWN, m.assets[0].type)
    }

    @Test
    fun `parses the app and mcp kinds and tolerates an unknown one`() {
        val app = parseManifest(
            """
            { "azphalt":"0.1","id":"com.x.app","name":"App","version":"1.0.0","kind":"app",
              "license":"MIT","compat":">=0.1","app":{"platforms":{"android":{"packageId":"com.x"}}},"files":{} }
            """.trimIndent(),
        )
        assertEquals(ExtensionKind.APP, app.kind)
        assertTrue(app.app != null)
        val mcp = parseManifest(
            """
            { "azphalt":"0.1","id":"com.x.mcp","name":"MCP","version":"1.0.0","kind":"mcp",
              "license":"MIT","compat":">=0.1","mcp":{"remote":"https://x.example/sse"},"files":{} }
            """.trimIndent(),
        )
        assertEquals(ExtensionKind.MCP, mcp.kind)
        assertTrue(mcp.mcp != null)
        // A kind newer than this build maps to UNKNOWN instead of throwing (parses, then the installer
        // refuses it) — matching AssetType/Capability's forward-compat behaviour.
        val future = parseManifest(
            """
            { "azphalt":"0.1","id":"com.x.future","name":"Future","version":"1.0.0","kind":"theme",
              "license":"MIT","compat":">=0.1","files":{} }
            """.trimIndent(),
        )
        assertEquals(ExtensionKind.UNKNOWN, future.kind)
    }

    @Test
    fun `parses the time and audio capabilities and tolerates an unknown one`() {
        val m = parseManifest(
            """
            { "azphalt":"0.1","id":"com.x.code","name":"N","version":"1.0.0","kind":"code","license":"MIT",
              "compat":">=0.1","entry":"code/main.js","runtime":"js",
              "capabilities":["audio","time","telepathy"],"files":{} }
            """.trimIndent(),
        )
        // Named 0.1 capabilities resolve; a capability newer than this build maps to UNKNOWN, not a throw.
        assertEquals(listOf(Capability.AUDIO, Capability.TIME, Capability.UNKNOWN), m.capabilities)
    }

    @Test
    fun `parses template and overlay asset types and a preview`() {
        val m = parseManifest(
            """
            {
              "azphalt":"0.1","id":"com.x.tpl","name":"Templates","version":"1.0.0",
              "kind":"asset","license":"MIT","compat":">=0.1",
              "preview": { "image": "preview/card.png", "clip": "https://cdn.example/x.mp4" },
              "assets":[
                { "type":"template", "path":"assets/story.json" },
                { "type":"overlay",  "path":"assets/frame.png" }
              ],
              "files":{}
            }
            """.trimIndent(),
        )
        assertEquals(AssetType.TEMPLATE, m.assets[0].type)
        assertEquals(AssetType.OVERLAY, m.assets[1].type)
        assertEquals("preview/card.png", m.preview?.image)
        assertEquals("https://cdn.example/x.mp4", m.preview?.clip)
    }

    @Test
    fun `parses remote assets, standalone, tags and transition contributions`() {
        val m = parseManifest(
            """
            {
              "azphalt":"0.1","id":"com.x.mix","name":"Mix","version":"1.0.0","kind":"mixed",
              "license":"MIT","compat":">=0.1","entry":"code/main.js","runtime":"js",
              "contributes":{ "transitions":[{ "id":"wipe","name":"Wipe","entry":"wipe" }] },
              "assets":[
                { "type":"lut", "path":"assets/base.cube", "tags":["warm"] },
                { "type":"shader", "path":"assets/fx.glsl", "standalone":false },
                { "type":"tflite", "path":"", "remoteUrl":"https://cdn.example/m.tflite",
                  "checksum":"sha256-abc", "byteSize":16777216, "role":"depth" }
              ],
              "files":{}
            }
            """.trimIndent(),
        )
        // standalone defaults true; an explicit false is honoured (asset-only hosts skip it).
        assertTrue(m.assets[0].standalone)
        assertEquals(listOf("warm"), m.assets[0].tags)
        assertFalse(m.assets[1].standalone)
        // Remote (not-bundled) asset: empty path + remoteUrl + checksum.
        assertEquals("", m.assets[2].path)
        assertEquals("https://cdn.example/m.tflite", m.assets[2].remoteUrl)
        assertEquals("sha256-abc", m.assets[2].checksum)
        assertEquals("wipe", m.contributes?.transitions?.single()?.id)
    }

    @Test
    fun `parses lut strength and inputTransfer params`() {
        val m = parseManifest(
            """
            {
              "azphalt":"0.1","id":"com.x.lut","name":"Graded","version":"1.0.0","kind":"asset",
              "license":"MIT","compat":">=0.1",
              "assets":[{ "type":"lut","path":"assets/g.cube","params":{ "strength":0.5,"inputTransfer":"log-c" } }],
              "files":{}
            }
            """.trimIndent(),
        )
        val params = m.assets.single().params
        assertEquals("log-c", params?.get("inputTransfer")?.let { it.toString().trim('"') })
        assertTrue(m.assets.single().standalone)
    }

    @Test
    fun `compat is validated per the single-comparator 0_1 grammar`() {
        // Host implements 0.1; comparator defaults to >=.
        assertTrue(isCompatibleSpec(">=0.1"))
        assertTrue(isCompatibleSpec("0.1"))    // bare == ">="
        assertTrue(isCompatibleSpec("0.0"))    // >=0.0
        assertTrue(isCompatibleSpec("=0.1"))
        assertTrue(isCompatibleSpec("<=0.1"))
        assertTrue(isCompatibleSpec("<0.2"))   // host 0.1 is < 0.2
        assertFalse(isCompatibleSpec(">=0.2"))
        assertFalse(isCompatibleSpec(">=1.0"))
        assertFalse(isCompatibleSpec(">0.1"))  // host is not strictly greater than 0.1
        assertFalse(isCompatibleSpec("=0.2"))
        assertFalse(isCompatibleSpec("<0.1"))  // host is not < 0.1
        // Outside the 0.1 grammar → unparseable → fails closed (matches @azphalt/azp's compatSatisfies).
        assertFalse(isCompatibleSpec("^0.1"))
        assertFalse(isCompatibleSpec("~0.1"))
        assertFalse(isCompatibleSpec(">=0.1 || <0.3"))
        assertFalse(isCompatibleSpec("0.1.0-beta"))
        assertFalse(isCompatibleSpec("latest"))
        assertEquals("0.1", AZPHALT_SPEC_VERSION)
    }

    @Test
    fun `compatSatisfies mirrors the reference across host versions`() {
        assertTrue(compatSatisfies("1.2.3", ">=1.0"))
        assertTrue(compatSatisfies("1.0.0", ">=1"))       // omitted parts are 0
        assertFalse(compatSatisfies("0.9.9", ">=1.0"))
        assertTrue(compatSatisfies("2.0.0", ">1.9"))
        assertTrue(compatSatisfies("1.4.0", "<=1.4"))
        assertTrue(compatSatisfies("1.4.0", "=1.4"))
        assertFalse(compatSatisfies("1.4.1", "=1.4"))     // 1.4 ≡ 1.4.0 ≠ 1.4.1
        assertFalse(compatSatisfies("bogus", ">=0.1"))    // unparseable host → false
        assertFalse(compatSatisfies("1.0.0", "not-a-compat"))
    }

    @Test
    fun `parseCompat rejects grammar outside 0_1 and defaults the comparator`() {
        assertNull(parseCompat("^1.0"))
        assertNull(parseCompat("~1.0"))
        assertNull(parseCompat("1.x"))
        assertNull(parseCompat(">=1.0 <2.0"))
        assertEquals(CompatOp.GE, parseCompat("1.2.3")?.op)   // default comparator
        assertEquals(CompatOp.LT, parseCompat("<0.2")?.op)
        val c = parseCompat(">=0.1")
        assertEquals(0, c?.major); assertEquals(1, c?.minor); assertEquals(0, c?.patch)
    }

    @Test
    fun `an oversized compat numeral fails closed instead of throwing`() {
        // COMPAT_RE's digit groups are unbounded, so this matches the regex but overflows Int.
        val oversized = ">=99999999999999999999"
        assertNull("parseCompat must fail closed, not throw", parseCompat(oversized))
        assertFalse("compatSatisfies must fail closed, not throw", compatSatisfies("0.1", oversized))
        assertFalse("isCompatibleSpec must fail closed, not throw", isCompatibleSpec(oversized))
        // Also cover an oversized minor/patch component, not just major.
        assertNull(parseCompat(">=1.99999999999999999999.0"))
        assertNull(parseCompat(">=1.0.99999999999999999999"))
    }

    @Test
    fun `an unrecognized runtime value does not fail the whole manifest parse`() {
        val m = parseManifest(
            """
            { "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"code","license":"MIT",
              "compat":">=0.1","entry":"code/main.js","runtime":"lua",
              "files":{} }
            """.trimIndent(),
        )
        assertEquals(Runtime.UNKNOWN, m.runtime)
        assertEquals("x.y", m.id)
    }

    @Test
    fun `carries file digests for integrity`() {
        val m = parseManifest(
            """
            { "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"code","license":"MIT",
              "compat":">=0.1","entry":"code/main.js","runtime":"wasm",
              "files":{"code/main.js":"sha256-abc","ui/panel.json":"sha256-def"} }
            """.trimIndent(),
        )
        assertEquals("sha256-abc", m.files["code/main.js"])
        assertEquals(Runtime.WASM, m.runtime)
    }

    // ---- Extension packs (spec/pack.md) ----

    private val paintStarter = """
        {
          "azphalt": "0.1",
          "id": "com.example.azphalt.paint-starter",
          "name": "Paint Starter Pack",
          "version": "1.0.0",
          "kind": "pack",
          "license": "MIT",
          "compat": ">=0.1",
          "description": "The base set for my paint app.",
          "targetApps": ["com.example.myapp"],
          "pack": {
            "entries": [
              { "id": "com.foldlab.filmluts", "version": "1.0.0", "required": true,  "note": "core LUTs" },
              { "id": "com.brushery.inkbrushes",                   "required": true,  "note": "default brushes (latest)" },
              { "id": "com.hereliesaz.halftone",                   "required": false, "note": "optional paid add-on" }
            ]
          },
          "files": {}
        }
    """.trimIndent()

    @Test
    fun `parses a pack manifest with member entries`() {
        val m = parseManifest(paintStarter)
        assertEquals(ExtensionKind.PACK, m.kind)
        val entries = m.pack?.entries ?: error("no pack block")
        assertEquals(3, entries.size)
        assertEquals("com.foldlab.filmluts", entries[0].id)
        assertEquals("1.0.0", entries[0].version)      // pinned
        assertTrue(entries[0].required)
        assertNull(entries[1].version)                  // absent = resolve latest
        assertTrue(entries[1].required)
        assertFalse(entries[2].required)                // recommended, not base set
        assertEquals("optional paid add-on", entries[2].note)
    }

    @Test
    fun `a well-formed pack validates`() {
        assertNull(validatePackManifest(parseManifest(paintStarter)))
    }

    @Test
    fun `pack kind newer than this build parses as UNKNOWN not throw`() {
        val m = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"whatsit",
                "license":"MIT","compat":">=0.1","files":{} }""".trimIndent(),
        )
        assertEquals(ExtensionKind.UNKNOWN, m.kind)
    }

    @Test
    fun `validatePackManifest rejects a non-pack kind`() {
        val m = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"asset",
                "license":"MIT","compat":">=0.1","files":{} }""".trimIndent(),
        )
        assertTrue(validatePackManifest(m)!!.contains("not a pack"))
    }

    @Test
    fun `validatePackManifest requires a pack block`() {
        val m = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"pack",
                "license":"MIT","compat":">=0.1","files":{} }""".trimIndent(),
        )
        assertTrue(validatePackManifest(m)!!.contains("no `pack` block"))
    }

    @Test
    fun `validatePackManifest requires at least one entry`() {
        val m = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"pack",
                "license":"MIT","compat":">=0.1","pack":{"entries":[]},"files":{} }""".trimIndent(),
        )
        assertTrue(validatePackManifest(m)!!.contains("at least one entry"))
    }

    @Test
    fun `validatePackManifest refuses code, capabilities, or assets on a pack`() {
        val withCode = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"pack",
                "license":"MIT","compat":">=0.1","entry":"code/main.js","runtime":"js",
                "pack":{"entries":[{"id":"a.b"}]},"files":{} }""".trimIndent(),
        )
        assertTrue(validatePackManifest(withCode)!!.contains("must not declare code"))

        val withCaps = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"pack",
                "license":"MIT","compat":">=0.1","capabilities":["bitmap"],
                "pack":{"entries":[{"id":"a.b"}]},"files":{} }""".trimIndent(),
        )
        assertTrue(validatePackManifest(withCaps)!!.contains("must not declare capabilities"))
    }

    @Test
    fun `validatePackManifest refuses self-reference and duplicates`() {
        val selfRef = parseManifest(
            """{ "azphalt":"0.1","id":"a.b","name":"N","version":"1.0.0","kind":"pack",
                "license":"MIT","compat":">=0.1","pack":{"entries":[{"id":"a.b"}]},"files":{} }""".trimIndent(),
        )
        assertTrue(validatePackManifest(selfRef)!!.contains("must not reference itself"))

        val dup = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"pack",
                "license":"MIT","compat":">=0.1",
                "pack":{"entries":[{"id":"a.b","version":"1.0.0"},{"id":"a.b","version":"1.0.0"}]},
                "files":{} }""".trimIndent(),
        )
        assertTrue(validatePackManifest(dup)!!.contains("duplicate"))
    }

    @Test
    fun `validatePackManifest rejects a blank entry id`() {
        val m = parseManifest(
            """{ "azphalt":"0.1","id":"x.y","name":"N","version":"1.0.0","kind":"pack",
                "license":"MIT","compat":">=0.1","pack":{"entries":[{"id":"  "}]},"files":{} }""".trimIndent(),
        )
        assertTrue(validatePackManifest(m)!!.contains("blank id"))
    }

    @Test
    fun `parses AI model metadata fields (io, files, requirements, modelLicense)`() {
        val m = parseManifest(
            """
            {
              "azphalt": "0.1", "id": "com.ai.advanced", "name": "Advanced AI", "version": "1.0.0",
              "kind": "asset", "license": "MIT", "compat": ">=0.1",
              "assets": [
                {
                  "type": "tflite",
                  "path": "",
                  "role": "depth",
                  "io": {
                    "inputs": [{"name": "image", "shape": [1, 3, 256, 256], "dtype": "float32"}],
                    "quantization": {"type": "none"}
                  },
                  "files": [
                    {"name": "weights.bin", "remoteUrl": "https://x.com/w", "checksum": "sha256-w"}
                  ],
                  "requirements": {
                    "runtime": "tflite",
                    "accelerator": "cpu"
                  },
                  "modelLicense": {
                    "spdx": "CC-BY-NC-4.0",
                    "commercialUse": false
                  }
                }
              ],
              "files": {}
            }
            """.trimIndent(),
        )
        val asset = m.assets.single()
        
        val io = asset.io!!
        assertEquals("image", io.inputs?.first()?.name)
        assertEquals(listOf(1, 3, 256, 256), io.inputs?.first()?.shape)
        assertEquals("none", io.quantization?.type)
        
        val files = asset.files!!
        assertEquals("weights.bin", files.first().name)
        assertEquals("https://x.com/w", files.first().remoteUrl)
        
        val reqs = asset.requirements!!
        assertEquals("tflite", reqs.runtime)
        assertEquals("cpu", reqs.accelerator)
        
        val lic = asset.modelLicense!!
        assertEquals("CC-BY-NC-4.0", lic.spdx)
        assertEquals(false, lic.commercialUse)
    }
}
