package com.hereliesaz.graffitixr.common.azphalt

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** The azphalt package-format spec version GraffitiXR implements (spec/package-format.md: "0.1"). */
const val AZPHALT_SPEC_VERSION: String = "0.1"

/**
 * The azphalt `manifest.json` at the root of every `.azp` package — GraffitiXR is the standard's
 * first conforming host. Mirrors the normative spec (azphalt spec/extension-manifest.md): identity,
 * what the package contributes, and — for code — exactly which least-privilege capabilities it needs.
 * A host grants only what is declared; anything unlisted is unreachable.
 */
@Serializable
data class AzphaltManifest(
    val azphalt: String,
    val id: String,
    val name: String,
    val version: String,
    val kind: ExtensionKind,
    val license: String,
    val compat: String,
    val author: String? = null,
    val description: String? = null,
    val homepage: String? = null,
    /**
     * Developer content-maturity self-attestation (spec/extension-manifest.md § maturity): [Maturity.GENERAL]
     * (the default when absent) or [Maturity.MATURE] (18+). A store surfaces it and puts a `mature` listing
     * behind an age-confirmation gate before revealing its card.
     */
    val maturity: Maturity = Maturity.GENERAL,
    /** Apps this extension targets (spec/extension-manifest.md), by host app id. Empty = universal. */
    val targetApps: List<String> = emptyList(),
    val entry: String? = null,
    val runtime: Runtime? = null,
    val capabilities: List<Capability> = emptyList(),
    val contributes: Contributes? = null,
    val assets: List<AssetContribution> = emptyList(),
    /**
     * Static store-card preview (spec/extension-manifest.md § preview) — surfaced in registry search so
     * a host can render a browse grid without downloading or executing the package.
     */
    val preview: Preview? = null,
    /** Present only on a `kind: "app"` manifest (spec/companion-app.md). */
    val app: kotlinx.serialization.json.JsonObject? = null,
    /** Present only on a `kind: "mcp"` manifest (spec/mcp-server.md). */
    val mcp: kotlinx.serialization.json.JsonObject? = null,
    /** Present only on a `kind: "pack"` manifest (spec/pack.md): the member packages it references. */
    val pack: PackManifest? = null,
    /** Payload path → `sha256-…` digest. A host MUST verify every file before use. */
    val files: Map<String, String> = emptyMap(),
)

/**
 * The `pack` block on a `kind: "pack"` manifest (spec/pack.md). A pack **references** other packages by
 * id — it carries no payload — so a host resolves [entries] from a repository and installs each through
 * the normal path, honouring each member's own free/paid gate.
 */
@Serializable
data class PackManifest(
    val entries: List<PackEntry> = emptyList(),
)

/**
 * One member of a [PackManifest] (spec/pack.md § `pack` block fields).
 * - [id] (required): the member package's reverse-DNS id (may belong to a different author).
 * - [version] (optional): an exact pin; **absent = resolve the member's latest** at install time.
 * - [required]: `true` ⇒ part of the base set (installed by default); `false`/absent ⇒ recommended.
 * - [note]: a short human string shown beside the member.
 */
@Serializable
data class PackEntry(
    val id: String,
    val version: String? = null,
    val required: Boolean = false,
    val note: String? = null,
)

/**
 * Verifies a `kind: "pack"` manifest against spec/pack.md § Verification (the rules `@azphalt/azp`'s
 * `validatePackManifest` folds into `verifyAzp`). Returns null if valid, or a human message for the
 * first violation. Container-integrity and signature checks are applied separately, as for any package.
 */
fun validatePackManifest(m: AzphaltManifest): String? {
    if (m.kind != ExtensionKind.PACK) return "not a pack (kind=${m.kind.wire})"
    val pack = m.pack ?: return "pack manifest has no `pack` block"
    // Header-only: no code entry/runtime, capabilities, or assets. The `app`/`mcp` blocks are not
    // checked here.
    if (m.entry != null || m.runtime != null) return "a pack must not declare code (entry/runtime)"
    if (m.capabilities.isNotEmpty()) return "a pack must not declare capabilities"
    if (m.assets.isNotEmpty()) return "a pack must not declare assets"
    if (pack.entries.isEmpty()) return "pack.entries must have at least one entry"
    val seen = HashSet<String>()
    for (e in pack.entries) {
        if (e.id.isBlank()) return "a pack entry has a blank id"
        if (e.version != null && e.version.isBlank()) return "pack entry ${e.id} has a blank version"
        if (e.id == m.id) return "a pack must not reference itself (${e.id})"
        // No two entries may be the same id + version.
        if (!seen.add(e.id + "@" + (e.version ?: ""))) return "duplicate pack entry ${e.id}@${e.version ?: "*"}"
    }
    return null
}

/**
 * A package's `kind` (spec/extension-manifest.md § kind). `0.1` names six: `asset`/`code`/`mixed`
 * carry data and/or sandboxed code; `app` is a companion application and `mcp` an MCP server; `pack`
 * is a header-only curated set referencing other packages by id. `AzpInstaller` installs all six —
 * GraffitiXR runs extension code in a WASM sandbox rather than refusing non-asset kinds, so there is
 * no asset-only policy to enforce here. Like [AssetType]/[Capability], a kind newer than this build
 * deserializes to [UNKNOWN] rather than throwing: the manifest still parses, and [UNKNOWN] is the one
 * kind the installer refuses, with a clear message.
 */
@Serializable(with = ExtensionKind.Serializer::class)
enum class ExtensionKind(val wire: String) {
    ASSET("asset"),
    CODE("code"),
    MIXED("mixed"),
    APP("app"),
    MCP("mcp"),

    /** A curated set that references other packages by id (spec/pack.md). Header-only: no payload. */
    PACK("pack"),

    /** A kind this host build does not recognise; never installable. */
    UNKNOWN("");

    internal object Serializer : kotlinx.serialization.KSerializer<ExtensionKind> {
        override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
            "com.hereliesaz.graffitixr.common.azphalt.ExtensionKind",
            kotlinx.serialization.descriptors.PrimitiveKind.STRING,
        )

        override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: ExtensionKind) =
            encoder.encodeString(value.wire)

        override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): ExtensionKind {
            val raw = decoder.decodeString()
            return entries.firstOrNull { it.wire == raw } ?: UNKNOWN
        }
    }
}

/**
 * The store-card preview (spec/extension-manifest.md § preview): a still [image] and/or a short
 * [clip], each an in-package path or an `https:` URL. Both optional.
 */
@Serializable
data class Preview(
    val image: String? = null,
    val clip: String? = null,
)

/**
 * A package's content-maturity self-attestation (spec/extension-manifest.md § maturity). Like the other
 * manifest enums this maps a value newer than this build (or a malformed one) to its documented default,
 * [GENERAL] — the same fallback the spec assigns to an absent field — so an odd value never breaks the
 * parse. A store applies the age gate on [MATURE].
 */
@Serializable(with = Maturity.Serializer::class)
enum class Maturity(val wire: String) {
    GENERAL("general"),
    MATURE("mature");

    internal object Serializer : kotlinx.serialization.KSerializer<Maturity> {
        override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
            "com.hereliesaz.graffitixr.common.azphalt.Maturity",
            kotlinx.serialization.descriptors.PrimitiveKind.STRING,
        )

        override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: Maturity) =
            encoder.encodeString(value.wire)

        override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): Maturity {
            // Case/whitespace-insensitive: "Mature" must not fall through to GENERAL and fail the
            // age gate open. Genuinely unknown values still map to the documented default.
            val raw = decoder.decodeString().trim()
            return entries.firstOrNull { it.wire.equals(raw, ignoreCase = true) } ?: GENERAL
        }
    }
}

/**
 * A code extension's execution runtime (spec/extension-manifest.md § runtime). Like the other manifest
 * enums ([ExtensionKind], [Maturity], [Capability]), an unrecognised wire value deserializes to
 * [UNKNOWN] instead of throwing — a manifest naming a runtime newer than this build still parses (and
 * the extension stays visible, e.g. in `ExtensionRepository.scanInstalled()`'s per-extension
 * `runCatching`), rather than the whole manifest parse failing with a `SerializationException`. A host
 * simply cannot execute [UNKNOWN]; callers choosing a JS vs WASM execution path must treat it as
 * "unsupported", not silently fall through to either.
 */
@Serializable(with = Runtime.Serializer::class)
enum class Runtime(val wire: String) {
    JS("js"),
    WASM("wasm"),

    /** A runtime this host build does not recognise; never executable. */
    UNKNOWN("");

    internal object Serializer : kotlinx.serialization.KSerializer<Runtime> {
        override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
            "com.hereliesaz.graffitixr.common.azphalt.Runtime",
            kotlinx.serialization.descriptors.PrimitiveKind.STRING,
        )

        override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: Runtime) =
            encoder.encodeString(value.wire)

        override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): Runtime {
            val raw = decoder.decodeString()
            return entries.firstOrNull { it.wire == raw } ?: UNKNOWN
        }
    }
}

/**
 * The least-privilege capabilities a code extension declares (spec/extension-manifest.md § capabilities).
 * The spec frames this as an **extensible** list, so — like [AssetType] — an unrecognised capability
 * deserializes to [UNKNOWN] instead of throwing: a package requesting a capability newer than this build
 * still parses, and the host simply never grants what it doesn't understand (fail-safe: less privilege).
 */
@Serializable(with = Capability.Serializer::class)
enum class Capability(val wire: String) {
    CANVAS("canvas"),
    LAYERS("layers"),
    BITMAP("bitmap"),
    SELECTION("selection"),
    COLOR("color"),
    PARAMS("params"),
    ASSETS("assets"),
    TIME("time"),
    AUDIO("audio"),

    /** A capability this host build does not recognise; never granted. */
    UNKNOWN("");

    internal object Serializer : kotlinx.serialization.KSerializer<Capability> {
        override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
            "com.hereliesaz.graffitixr.common.azphalt.Capability",
            kotlinx.serialization.descriptors.PrimitiveKind.STRING,
        )

        override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: Capability) =
            encoder.encodeString(value.wire)

        override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): Capability {
            val raw = decoder.decodeString()
            return entries.firstOrNull { it.wire == raw } ?: UNKNOWN
        }
    }
}

@Serializable
data class Contributes(
    val filters: List<Contribution> = emptyList(),
    val tools: List<Contribution> = emptyList(),
    val commands: List<Contribution> = emptyList(),
    /** Two-input blends over a normalized progress, for temporal hosts (spec § contributes). */
    val transitions: List<Contribution> = emptyList(),
    /** Declarative, installed-only controls inserted in the host's colour picker. */
    val paletteTools: List<PaletteToolContribution> = emptyList(),
)

/**
 * A palette add-on capability. The host owns the control surface and invokes only recognised
 * kinds; an asset package gains no code execution permission through this declaration.
 * Unknown kinds are ignored, never interpreted as a default tool.
 */
@Serializable
data class PaletteToolContribution(
    val id: String,
    val name: String,
    val kind: String,
) {
    companion object {
        const val WET_PAINT = "wet-paint"
    }
}

/**
 * Resolve only palette capabilities provided by installed packages that actually contain a
 * compatible painterly brush. Identical kinds collapse to one control while respecting install
 * order; unknown declarations fail closed. Uninstalled packages must not be passed in.
 */
fun availablePaletteTools(installed: List<Pair<AzphaltManifest, Boolean>>): List<PaletteToolContribution> =
    installed.asSequence()
        .filter { (_, containsPainterlyBrush) -> containsPainterlyBrush }
        .flatMap { (manifest, _) -> manifest.contributes?.paletteTools.orEmpty().asSequence() }
        .filter { it.kind == PaletteToolContribution.WET_PAINT && it.id.isNotBlank() && it.name.isNotBlank() }
        .distinctBy { it.kind }
        .toList()

@Serializable
data class Contribution(
    val id: String,
    val name: String,
    val entry: String,
    /** In-package path to this contribution's own control panel (spec/ui-schema.md) — null means
     *  it takes no parameters and just runs. Not a manifest reference the way [entry] is verified
     *  against [AzphaltManifest.files]' digests up front; a host resolves and parses it (via
     *  [parseUiSchema]) only once the contribution is actually opened. */
    val ui: String? = null,
)

/**
 * Asset contribution types (spec 0.1: brush/lut/pattern/stamp/shader/transition). Deserialized through
 * a custom serializer that maps any value this build doesn't recognise to [UNKNOWN] instead of
 * throwing — so a package using a newer asset type (e.g. azphalt's normalized ML `model` assets, not
 * yet in the asset-host spec) still parses, and a host simply ignores the contributions it can't apply.
 */
@Serializable(with = AssetType.Serializer::class)
enum class AssetType(val wire: String) {
    // Traditional assets (spec/extension-manifest.md).
    BRUSH("brush"),
    LUT("lut"),
    PATTERN("pattern"),
    STAMP("stamp"),
    SHADER("shader"),
    TRANSITION("transition"),
    MESH("mesh"),
    MATERIAL("material"),
    HDRI("hdri"),
    MOTION("motion"),
    PALETTE("palette"),
    IMAGE("image"),
    VIDEO("video"),
    FONT("font"),
    AUDIO("audio"),
    VECTOR("vector"),
    TEMPLATE("template"),
    OVERLAY("overlay"),

    /** A ready-made 3D surface: front/side/top profile curves only (azphalt spec/package-format.md § Surface format). */
    SURFACE("surface"),

    // AI model assets. Paired with AssetContribution.role (e.g. "depth", "segmentation") so a host
    // routes the model graph to the right on-device engine. MODEL/TASK/VOSK_BUNDLE are multi-file
    // bundles like SHERPA_BUNDLE (spec/extension-manifest.md § "AI Models").
    TFLITE("tflite"),
    LITERT("litert"),
    ONNX("onnx"),
    SHERPA_BUNDLE("sherpa-bundle"),
    MODEL("model"),
    TASK("task"),
    VOSK_BUNDLE("vosk-bundle"),

    /** A type this host build does not recognise; the contribution is retained but not applied. */
    UNKNOWN("");

    /** True for the AI-model asset types (spec/extension-manifest.md "AI Models"). */
    val isModel: Boolean
        get() = this == TFLITE || this == LITERT || this == ONNX || this == SHERPA_BUNDLE ||
            this == MODEL || this == TASK || this == VOSK_BUNDLE;

    internal object Serializer : kotlinx.serialization.KSerializer<AssetType> {
        override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
            "com.hereliesaz.graffitixr.common.azphalt.AssetType",
            kotlinx.serialization.descriptors.PrimitiveKind.STRING,
        )

        override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: AssetType) =
            encoder.encodeString(value.wire)

        override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): AssetType {
            val raw = decoder.decodeString()
            return entries.firstOrNull { it.wire == raw } ?: UNKNOWN
        }
    }
}

@Serializable
data class AssetContribution(
    val type: AssetType,
    /**
     * Relative path into `/assets` inside the `.azp`. Per spec § assets it MAY be an **empty string**
     * for a *remote* asset — the key stays present (it's required), and [remoteUrl] + [checksum] carry
     * the not-bundled payload instead. A host treats an empty [path] as "not bundled".
     */
    val path: String,
    /**
     * Declarative parameters for the asset (spec 0.1). For [AssetType.LUT] this may carry `strength`
     * (dry/wet blend, `0..1`, default `1`) and `inputTransfer` (`srgb`|`linear`|`log-c`); for
     * [AssetType.SHADER] `format` (`isf`|`glsl`) + declared inputs; for [AssetType.TRANSITION]
     * `format: "gl-transition"`. Modelled as raw JSON so the host reads only what it understands.
     */
    val params: JsonObject? = null,
    /** Optional path to a native UI panel schema (spec/ui-schema.md), e.g. `"ui/grade.json"`. */
    val ui: String? = null,
    /**
     * Optional semantic role, chiefly for model assets — e.g. `type: "tflite", role: "depth"`. Lets a
     * host route a generic model graph to the correct engine (depth, segmentation, feature-descriptor…).
     */
    val role: String? = null,
    /** Optional payload size in bytes; helps a host allocate/report before downloading a large asset. */
    val byteSize: Long? = null,
    /**
     * Remote payload URL for a not-bundled asset (spec § assets, "VSCode header pattern"). Present when
     * [path] is empty. A host fetches it lazily and MUST verify the bytes against [checksum] before use.
     */
    val remoteUrl: String? = null,
    /** `sha256-<hex>` digest of a [remoteUrl] payload — the integrity gate for a not-bundled asset. */
    val checksum: String? = null,
    /**
     * In a `mixed` package, whether the asset is usable without the package's code (spec § Mixed-package
     * asset independence). Default `true`. An **asset-only host MUST select assets where this is not
     * false** and skip the rest; ignored for `asset`-kind packages (always standalone).
     */
    val standalone: Boolean = true,
    /** Optional marketplace-filter tags for this asset (e.g. `["sfx", "impact"]`). */
    val tags: List<String> = emptyList(),
    /**
     * Optional machine-checkable usage terms (spec § assets `contentRights`) a host surfaces on the
     * marketplace card and a registry can filter on — attribution string, whether it's required, and a
     * commercial-use summary flag.
     */
    val contentRights: ContentRights? = null,
    /**
     * Optional real-world scale metadata (spec § assets `physical`), chiefly for a printable/tiling
     * asset (a paper texture, a stamp) so a host can place it at its intended physical size and DPI.
     */
    val physical: PhysicalSize? = null,
    /** Self-describing IO descriptor for model assets (inputs, outputs, quantization). */
    val io: ModelIo? = null,
    /** Support for multi-file model bundles (e.g. sherpa-bundle, vosk-bundle). */
    val files: List<ModelFile>? = null,
    /** Hardware/runtime minimum requirements for the model. */
    val requirements: ModelRequirements? = null,
    /** Third-party model weights license (independent of the package's SPDX license). */
    val modelLicense: ModelLicense? = null,
)

/**
 * Machine-checkable usage terms for an asset (spec/extension-manifest.md § assets `contentRights`).
 * All optional: [attribution] is the exact credit string to display, [attributionRequired] whether the
 * license mandates showing it, and [commercialUse] a summary flag for "commercial-OK" filtering/badging.
 */
@Serializable
data class ContentRights(
    val attribution: String? = null,
    val attributionRequired: Boolean? = null,
    val commercialUse: Boolean? = null,
)

/**
 * Real-world scale metadata for an asset (spec/extension-manifest.md § assets `physical`). [unit] is
 * REQUIRED by the spec whenever any dimension is present (`mm`|`cm`|`in`); [dpi] aids print reproduction
 * and [tileWidth]/[tileHeight] give the tile size for an asset meant to repeat across sheets.
 */
@Serializable
data class PhysicalSize(
    val width: Float? = null,
    val height: Float? = null,
    val unit: String? = null,
    val dpi: Float? = null,
    val tileWidth: Float? = null,
    val tileHeight: Float? = null,
)

/** Shared lenient JSON — tolerates unknown/future manifest fields rather than failing to parse. */
val AzphaltJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/** Parse a manifest.json string, or throw with context. */
fun parseManifest(json: String): AzphaltManifest = AzphaltJson.decodeFromString(json)

/**
 * The `compat` comparator (azphalt spec/extension-manifest.md § compat).
 * `0.1` allows exactly one, optional, defaulting to `>=`.
 */
enum class CompatOp(val token: String) { GE(">="), LE("<="), GT(">"), LT("<"), EQ("=") }

/** A parsed `compat` (or bare host version): one [CompatOp] over a `MAJOR.MINOR.PATCH` triple. */
data class Compat(val op: CompatOp, val major: Int, val minor: Int, val patch: Int)

// One comparator (optional, two-char forms first), then MAJOR[.MINOR[.PATCH]]. No ranges, unions,
// hyphen ranges, ^/~, or prerelease tags — the deliberately small 0.1 subset.
private val COMPAT_RE = Regex("""^\s*(>=|<=|>|<|=)?\s*(\d+)(?:\.(\d+))?(?:\.(\d+))?\s*$""")

/**
 * Parse a `compat` string (or a bare `MAJOR[.MINOR[.PATCH]]` host version) into its comparator and
 * version, or `null` if it doesn't match the `0.1` grammar. Mirrors `@azphalt/azp`'s `parseCompat`,
 * so this host parses exactly what the reference implementation does — including rejecting `^`/`~`,
 * ranges, unions (`||`), and prerelease tags, which are **not** part of `0.1`.
 */
fun parseCompat(compat: String): Compat? {
    val m = COMPAT_RE.matchEntire(compat) ?: return null
    val op = when (m.groupValues[1]) {
        "<=" -> CompatOp.LE
        ">" -> CompatOp.GT
        "<" -> CompatOp.LT
        "=" -> CompatOp.EQ
        else -> CompatOp.GE // ">=" or absent (defaults to >=)
    }
    // COMPAT_RE's digit groups are unbounded, so a manifest can match with a numeral far larger than
    // Int can hold (e.g. ">=99999999999999999999"). toIntOrNull fails closed (null) on overflow instead
    // of throwing NumberFormatException, keeping compatSatisfies' documented "unparseable ⇒ false"
    // contract true for oversized version numbers too.
    val major = m.groupValues[2].toIntOrNull() ?: return null
    val minor = m.groupValues[3].ifEmpty { "0" }.toIntOrNull() ?: return null
    val patch = m.groupValues[4].ifEmpty { "0" }.toIntOrNull() ?: return null
    return Compat(op = op, major = major, minor = minor, patch = patch)
}

private fun compareVersions(a: Compat, b: Compat): Int {
    if (a.major != b.major) return a.major.compareTo(b.major)
    if (a.minor != b.minor) return a.minor.compareTo(b.minor)
    return a.patch.compareTo(b.patch)
}

/**
 * Does a host advertising azphalt-API version [hostVersion] satisfy a package's [compat]? Mirrors
 * `@azphalt/azp`'s `compatSatisfies`: `false` if either input is unparseable (fail closed), otherwise
 * the host version, by semver precedence, must satisfy the single comparator.
 */
fun compatSatisfies(hostVersion: String, compat: String): Boolean {
    val c = parseCompat(compat) ?: return false
    val h = parseCompat(hostVersion) ?: return false
    val d = compareVersions(h, c)
    return when (c.op) {
        CompatOp.GE -> d >= 0
        CompatOp.GT -> d > 0
        CompatOp.LE -> d <= 0
        CompatOp.LT -> d < 0
        CompatOp.EQ -> d == 0
    }
}

/**
 * Whether a package declaring [compat] is compatible with the spec version this host implements
 * ([AZPHALT_SPEC_VERSION]). The asset-host conformance suite requires validating `compat`.
 *
 * This applies the normative `0.1` grammar (`spec/extension-manifest.md § compat`) via
 * [compatSatisfies] rather than the earlier lenient lower-bound heuristic: a `compat` outside the
 * grammar (e.g. `^0.1`, `~0.1`, a union) no longer slips through as "compatible" — it fails closed,
 * exactly as the reference `compatSatisfies` does, so this host accepts precisely what other
 * conforming hosts accept.
 */
fun isCompatibleSpec(compat: String): Boolean = compatSatisfies(AZPHALT_SPEC_VERSION, compat)

/**
 * Self-describing preprocessing/IO block for a model asset (spec/extension-manifest.md § Model IO).
 */
@Serializable
data class ModelIo(
    val inputs: List<IoTensor>? = null,
    val outputs: List<IoTensor>? = null,
    val labels: kotlinx.serialization.json.JsonElement? = null,
    val quantization: Quantization? = null,
)

/** Tensor descriptor in a [ModelIo] block. */
@Serializable
data class IoTensor(
    val name: String? = null,
    val semantics: String? = null,
    val shape: List<Int>? = null,
    val dtype: String? = null,
    val layout: String? = null,
    val color: String? = null,
    val normalization: kotlinx.serialization.json.JsonElement? = null,
    val audio: kotlinx.serialization.json.JsonElement? = null,
    val decode: kotlinx.serialization.json.JsonElement? = null,
)

/** Quantization info in a [ModelIo] block. */
@Serializable
data class Quantization(
    val type: String,
    val scale: kotlinx.serialization.json.JsonElement? = null,
    val zeroPoint: kotlinx.serialization.json.JsonElement? = null,
)

/**
 * Member file of a multi-file model bundle (spec/extension-manifest.md § Multi-file model bundles).
 */
@Serializable
data class ModelFile(
    val name: String,
    val path: String? = null,
    val remoteUrl: String? = null,
    val checksum: String? = null,
    val byteSize: Long? = null,
    val supportsRange: Boolean? = null,
)

/**
 * Hardware/runtime requirements block (spec/extension-manifest.md § Model requirements).
 */
@Serializable
data class ModelRequirements(
    val runtime: String? = null,
    val formatVersion: String? = null,
    val quantization: String? = null,
    val accelerator: String? = null,
    val minRamMB: Int? = null,
)

/**
 * Third-party license for model weights (spec/extension-manifest.md § Model license).
 */
@Serializable
data class ModelLicense(
    val spdx: String? = null,
    val commercialUse: Boolean? = null,
    val attributionRequired: Boolean? = null,
    val attribution: String? = null,
    val url: String? = null,
    val sourceUrl: String? = null,
)
