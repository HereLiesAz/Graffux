//! The wgpu stamp engine: the same contract as `StampEngine.h` (core/nativebridge), running the
//! WGSL ports of stamp.comp / stamp_masked.comp / color_smudge.comp.
//!
//! Layout and semantics copied from GlesStampEngine.cpp, the simpler of the two C++ engines:
//! the layer is one packed premultiplied RGBA8 word per pixel in a storage buffer (byte order
//! R,G,B,A, identical to an Android ARGB_8888 bitmap's memory), dab lists are uploaded verbatim,
//! each stamp call dispatches only over the dabs' bounding region, and readback copies back only
//! the rectangle dirtied since the last readback.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::Duration;

use bytemuck::{Pod, Zeroable};
use wgpu::util::DeviceExt;

use crate::diag;
use crate::extent::{Extent, DEFAULT_GROWTH_STEP};
use crate::gpu_wait::{
    map_read_with, map_read_within, wait_bounded, watched, ReadFailure, ReadbackWatch, SystemClock,
};
use crate::resident::{Rect, ResidentSet, Tag, DEFAULT_BUDGET_BYTES};
use crate::timing::{GpuTimer, PassKind};

#[path = "multipass.rs"]
mod multipass;
pub use multipass::{
    MultipassConfig, MultipassStats, DISPLAY_WGSL, DRAFT_MASKED_WGSL, DRAFT_STAMP_WGSL,
};
#[path = "direct.rs"]
pub mod direct;
#[path = "impasto.rs"]
mod impasto;
pub use impasto::{height_region, HeightDab, IMPASTO_WGSL};
#[path = "docstore.rs"]
mod docstore;
#[path = "retouch.rs"]
mod retouch;
#[path = "selection.rs"]
mod selection;
pub use retouch::{Retouch, RETOUCH_BLUR, RETOUCH_CLONE, RETOUCH_SHARPEN, RETOUCH_WGSL};
#[path = "undo.rs"]
mod undo;
pub use selection::SELECTION_WGSL;
#[path = "pcache.rs"]
pub mod pcache;
#[path = "wet.rs"]
mod wet;
pub use wet::{MaterialDab, WET_FLAG_HEIGHT, WET_FLAG_WETNESS, WET_MEDIA_FLOATS, WET_WGSL};

/// Default stamp workgroup edge (16x16 = 256 invocations). Overridable per GPU family through
/// [`EngineOptions::stamp_tile`], which reaches the WGSL as the `STAMP_TILE` override constant.
pub const DEFAULT_STAMP_TILE: u32 = 16;
const SMUDGE_TILE: u32 = 8;

/// Per-device tuning applied at creation (Kotlin `GpuTuning` via the C ABI / JNI).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct EngineOptions {
    /// Stamp workgroup edge: 8 or 16. Anything else, or a size the adapter cannot run, uses the
    /// largest of the two it can.
    pub stamp_tile: u32,
    /// Request `TIMESTAMP_QUERY` (when the adapter has it) and time every pass.
    pub timestamps: bool,
}

impl Default for EngineOptions {
    fn default() -> Self {
        EngineOptions {
            stamp_tile: DEFAULT_STAMP_TILE,
            timestamps: true,
        }
    }
}

/// One dab, binary-identical to `graffux::GpuDab` (16 floats / 64 bytes).
#[repr(C)]
#[derive(Clone, Copy, Debug, Pod, Zeroable, PartialEq)]
pub struct GpuDab {
    pub x: f32,
    pub y: f32,
    pub radius: f32,
    pub alpha: f32,
    pub angle_deg: f32,
    pub color_r: f32,
    pub color_g: f32,
    pub color_b: f32,
    pub color_a: f32,
    pub flow: f32,
    pub resolved: f32,
    /// Masked shader: tip height/width. Round shader: per-dab hardness for resolved dabs.
    pub tip_ratio: f32,
    pub contact_depth: f32,
    pub reservoir_load: f32,
    pub deposition_rate: f32,
    pub substrate_response: f32,
}

impl GpuDab {
    /// A legacy (stroke-colour) dab with the C++ struct's defaults.
    pub fn legacy(x: f32, y: f32, radius: f32, alpha: f32, angle_deg: f32) -> Self {
        GpuDab {
            x,
            y,
            radius,
            alpha,
            angle_deg,
            color_r: 0.0,
            color_g: 0.0,
            color_b: 0.0,
            color_a: 0.0,
            flow: 0.0,
            resolved: 0.0,
            tip_ratio: 1.0,
            contact_depth: 1.0,
            reservoir_load: 1.0,
            deposition_rate: 1.0,
            substrate_response: 0.0,
        }
    }
}

/// Binary-identical to `graffux::GpuSecondaryDab` (8 floats / 32 bytes).
#[repr(C)]
#[derive(Clone, Copy, Debug, Pod, Zeroable, PartialEq)]
pub struct GpuSecondaryDab {
    pub x: f32,
    pub y: f32,
    pub radius: f32,
    pub tip_ratio: f32,
    pub alpha: f32,
    pub angle_deg: f32,
    pub flow_multiplier: f32,
    pub keep_inside: f32,
}

/// Binary-identical to `graffux::ColorSmudgeDab` (11 floats / 44 bytes).
#[repr(C)]
#[derive(Clone, Copy, Debug, Pod, Zeroable, PartialEq)]
pub struct ColorSmudgeDab {
    pub x: f32,
    pub y: f32,
    pub smudge_rate: f32,
    pub color_rate: f32,
    pub opacity: f32,
    pub smudge_radius: f32,
    pub color_rate_multiplier: f32,
    pub distance_delta_px: f32,
    pub base_color_rate: f32,
    pub charge_decay_rate: f32,
    pub pickup_rate: f32,
}

/// `graffux::SubstrateStampParams`.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct SubstrateParams {
    pub enabled: bool,
    pub has_paint_height: bool,
    pub base_height: f32,
    pub height_scale: f32,
    pub texture_scale: f32,
    pub texture_offset_x: f32,
    pub texture_offset_y: f32,
}

impl Default for SubstrateParams {
    fn default() -> Self {
        SubstrateParams {
            enabled: false,
            has_paint_height: false,
            base_height: 0.0,
            height_scale: 0.0,
            texture_scale: 1.0,
            texture_offset_x: 0.0,
            texture_offset_y: 0.0,
        }
    }
}

/// Everything `StampEngine::stampMaskedDabs` takes beyond the dabs and colour.
#[derive(Clone, Copy, Debug)]
pub struct MaskedParams<'a> {
    pub mask: &'a [u8],
    pub mask_width: u32,
    pub mask_height: u32,
    pub grain: Option<(&'a [u8], u32, u32)>,
    pub grain_canvas_locked: bool,
    pub grain_scale: f32,
    pub grain_phase_x: f32,
    pub grain_phase_y: f32,
    pub secondary_dabs: &'a [GpuSecondaryDab],
    pub secondary_mask: Option<(&'a [u8], u32, u32)>,
    pub substrate: SubstrateParams,
}

/// A tile that fills the silhouette of the next masked stamp ([`Engine::set_stamp_pattern`]):
/// the "texture-fill" brush (bark, foliage, roof tiles). Straight (non-premultiplied) RGBA8.
///
/// Each covered pixel takes its colour from the tile instead of the stroke colour, and its alpha
/// is the tip coverage times the tile's alpha, so the tile shows only inside the stroke's shape.
#[derive(Clone, Debug, PartialEq)]
pub struct PatternParams {
    pub rgba: Vec<u8>,
    pub width: u32,
    pub height: u32,
    /// Canvas pixels per tile texel (clamped to 0.05 or more).
    pub scale: f32,
    /// Offset into the tile, in texels.
    pub phase_x: f32,
    pub phase_y: f32,
    /// True: the tile is fixed to the layer, so it runs on unbroken across dabs and strokes (bark
    /// under a long stroke). False: it is fixed to each dab and turns with it (one leaf per dab).
    pub canvas_locked: bool,
    /// 0 = the tile's own colours, 1 = the tile multiplied by the stroke colour.
    pub tint: f32,
}

/// Which wgpu backend(s) to try. Ids are shared with the C ABI / JNI.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum BackendChoice {
    /// Vulkan/Metal/DX12 first, then OpenGL (ES). `WGPU_BACKEND` overrides it.
    Auto = 0,
    Vulkan = 1,
    Gl = 2,
}

impl BackendChoice {
    pub fn from_id(id: i32) -> Self {
        match id {
            1 => BackendChoice::Vulkan,
            2 => BackendChoice::Gl,
            _ => BackendChoice::Auto,
        }
    }
}

/// `graffux::ColorSmudgeBenchmarkInfo`. wgpu has one smudge pipeline (8x8 tiles), so the
/// "benchmark" reports that choice with zero timings.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub struct BenchmarkInfo {
    pub vendor_id: u32,
    pub device_id: u32,
    pub selected_tile_size: u32,
    pub nanos8: u64,
    pub nanos16: u64,
}

#[repr(C)]
#[derive(Clone, Copy, Pod, Zeroable, Default)]
struct StampUniform {
    dab_count: u32,
    hardness: f32,
    color_r: f32,
    color_g: f32,
    color_b: f32,
    base_alpha: f32,
    origin_x: i32,
    origin_y: i32,
    build_up: f32,
    has_substrate: f32,
    has_paint_height: f32,
    substrate_base_height: f32,
    substrate_height_scale: f32,
    substrate_texture_scale: f32,
    substrate_offset_x: f32,
    substrate_offset_y: f32,
    stroke_max: f32,
    layer_width: i32,
    layer_height: i32,
    /// How a dab composites onto the layer (round shader): [`STAMP_OVER`], [`STAMP_ERASE`] or
    /// [`STAMP_ATOP`].
    mode: u32,
}

/// Round dabs paint over the layer (SRC_OVER).
pub const STAMP_OVER: u32 = 0;
/// Round dabs erase the layer (DST_OUT by the dab's alpha: the eraser).
pub const STAMP_ERASE: u32 = 1;
/// Round dabs paint only where the layer has alpha (SRC_ATOP: alpha lock).
pub const STAMP_ATOP: u32 = 2;
/// Round dabs darken the layer (Android's premultiplied DARKEN: Burn).
pub const STAMP_DARKEN: u32 = 3;
/// Round dabs lighten the layer (Android's premultiplied LIGHTEN: Dodge).
pub const STAMP_LIGHTEN: u32 = 4;

#[repr(C)]
#[derive(Clone, Copy, Pod, Zeroable, Default)]
struct MaskedUniform {
    dab_count: u32,
    hardness: f32,
    color_r: f32,
    color_g: f32,
    color_b: f32,
    base_alpha: f32,
    origin_x: i32,
    origin_y: i32,
    grain_canvas_locked: f32,
    grain_scale: f32,
    grain_phase_x: f32,
    grain_phase_y: f32,
    has_secondary: f32,
    has_substrate: f32,
    has_paint_height: f32,
    substrate_base_height: f32,
    substrate_height_scale: f32,
    substrate_texture_scale: f32,
    substrate_offset_x: f32,
    substrate_offset_y: f32,
    layer_width: i32,
    layer_height: i32,
    /// [`Engine::set_stamp_mode`]: how this batch composites (erase, alpha lock, ...).
    mode: u32,
    _pad1: u32,
    /// [`PatternParams`]: 1.0 when a tile is bound, else every pattern field below is zero.
    has_pattern: f32,
    pattern_canvas_locked: f32,
    pattern_scale: f32,
    pattern_phase_x: f32,
    pattern_phase_y: f32,
    pattern_tint: f32,
    _pad2: u32,
    _pad3: u32,
}

#[repr(C)]
#[derive(Clone, Copy, Pod, Zeroable, Default)]
struct SmudgeUniform {
    phase: i32,
    center_x: i32,
    center_y: i32,
    radius: i32,
    sample_radius: i32,
    smear_alpha: i32,
    origin_x: i32,
    origin_y: i32,
    soft: f32,
    smudge_rate: f32,
    color_rate: f32,
    opacity: f32,
    paint_r: f32,
    paint_g: f32,
    paint_b: f32,
    paint_a: f32,
    dilution: f32,
    has_sample_merged: f32,
    reservoir_enabled: f32,
    base_color_rate: f32,
    charge_decay_rate: f32,
    pickup_rate: f32,
    color_rate_multiplier: f32,
    distance_delta_px: f32,
    layer_width: i32,
    layer_height: i32,
    wet_flags: u32,
    wet_n: u32,
    wet_tile: i32,
    wet_cols: i32,
    _pad0: u32,
    _pad1: u32,
}

/// Per-dab constants of the masked shaders (`DabXform` in stamp_masked.wgsl and
/// draft_masked.wgsl), computed once per dab here instead of once per dab per pixel there: the
/// tip's rotation `(cos, sin)` of `-angle`, the secondary tip's in `rot.zw`, and a conservative
/// layer-space box `(min_x, min_y, max_x, max_y)` around the rotated tip, which the shader tests
/// before any other per-dab work. A pixel outside the box cannot be inside the tip, so the box
/// only skips work; it never changes a pixel. Two vec4s: no padding on any backend.
#[repr(C)]
#[derive(Clone, Copy, Debug, Pod, Zeroable, PartialEq)]
pub struct DabXform {
    pub rot: [f32; 4],
    pub bounds: [f32; 4],
}

const _: () = assert!(std::mem::size_of::<DabXform>() == 32);

/// `(cos, sin)` of `radians(-angle_deg)`, as the shaders computed it per pixel.
fn tip_rotation(angle_deg: f32) -> (f32, f32) {
    let a = -angle_deg * (std::f32::consts::PI / 180.0);
    (a.cos(), a.sin())
}

/// [`DabXform`]s for `dabs`; `secondary` is either empty or one per dab.
pub fn dab_xforms(dabs: &[GpuDab], secondary: &[GpuSecondaryDab]) -> Vec<DabXform> {
    dabs.iter()
        .enumerate()
        .map(|(i, d)| {
            let (c, s) = tip_rotation(d.angle_deg);
            let (sc, ss) = secondary
                .get(i)
                .map_or((1.0, 0.0), |sd| tip_rotation(sd.angle_deg));
            let half_w = d.radius.max(0.5);
            let half_h = half_w * d.tip_ratio.clamp(0.05, 1.0);
            // The rotated rectangle's axis-aligned extent, plus a pixel of slack for rounding.
            let ex = c.abs() * half_w + s.abs() * half_h + 1.0;
            let ey = s.abs() * half_w + c.abs() * half_h + 1.0;
            DabXform {
                rot: [c, s, sc, ss],
                bounds: [d.x - ex, d.y - ey, d.x + ex, d.y + ey],
            }
        })
        .collect()
}

const _: () = assert!(std::mem::size_of::<GpuDab>() == 64);
const _: () = assert!(std::mem::size_of::<GpuSecondaryDab>() == 32);
const _: () = assert!(std::mem::size_of::<ColorSmudgeDab>() == 44);
const _: () = assert!(std::mem::size_of::<StampUniform>() % 16 == 0);
const _: () = assert!(std::mem::size_of::<MaskedUniform>() % 16 == 0);
const _: () = assert!(std::mem::size_of::<SmudgeUniform>() % 16 == 0);

/// GlesStampEngine.cpp's dabRegion(): the dabs' bounding box, clamped to the layer, +1 on the far
/// edge.
fn dab_region(dabs: &[GpuDab], width: i32, height: i32) -> Rect {
    let r0 = dabs[0].radius.max(0.5);
    let (mut min_x, mut max_x) = (dabs[0].x - r0, dabs[0].x + r0);
    let (mut min_y, mut max_y) = (dabs[0].y - r0, dabs[0].y + r0);
    for d in dabs {
        let r = d.radius.max(0.5);
        min_x = min_x.min(d.x - r);
        max_x = max_x.max(d.x + r);
        min_y = min_y.min(d.y - r);
        max_y = max_y.max(d.y + r);
    }
    // `as i32` saturates (NaN -> 0) exactly where C++'s static_cast would be UB; finite inputs agree.
    let origin_x = 0.max(min_x.floor() as i32);
    let origin_y = 0.max(min_y.floor() as i32);
    let end_x = width.min((max_x.ceil() as i32).saturating_add(1));
    let end_y = height.min((max_y.ceil() as i32).saturating_add(1));
    Rect {
        x: origin_x,
        y: origin_y,
        w: 0.max(end_x - origin_x),
        h: 0.max(end_y - origin_y),
    }
}

/// The dabs' bounding box, unclamped (world space), +1 on the far edge like [`dab_region`].
fn dab_region_world(dabs: &[GpuDab]) -> Rect {
    let r0 = dabs[0].radius.max(0.5);
    let (mut min_x, mut max_x) = (dabs[0].x - r0, dabs[0].x + r0);
    let (mut min_y, mut max_y) = (dabs[0].y - r0, dabs[0].y + r0);
    for d in dabs {
        let r = d.radius.max(0.5);
        min_x = min_x.min(d.x - r);
        max_x = max_x.max(d.x + r);
        min_y = min_y.min(d.y - r);
        max_y = max_y.max(d.y + r);
    }
    let (x0, y0) = (min_x.floor() as i32, min_y.floor() as i32);
    let x1 = (max_x.ceil() as i32).saturating_add(1);
    let y1 = (max_y.ceil() as i32).saturating_add(1);
    Rect::new(
        x0,
        y0,
        x1.saturating_sub(x0).max(0),
        y1.saturating_sub(y0).max(0),
    )
}

fn argb_to_rgba_f(argb: u32) -> [f32; 4] {
    [
        ((argb >> 16) & 0xFF) as f32 / 255.0,
        ((argb >> 8) & 0xFF) as f32 / 255.0,
        (argb & 0xFF) as f32 / 255.0,
        ((argb >> 24) & 0xFF) as f32 / 255.0,
    ]
}

struct Tex {
    texture: wgpu::Texture,
    view: wgpu::TextureView,
    width: u32,
    height: u32,
    hash: u64,
    /// The caller's content id for these pixels ([`Engine::ensure_tex_id`]); 0 = none.
    content_id: u64,
}

fn tv(t: &Tex) -> wgpu::BindingResource<'_> {
    wgpu::BindingResource::TextureView(&t.view)
}

fn fnv1a(bytes: &[u8]) -> u64 {
    let mut h: u64 = 1469598103934665603;
    for b in bytes {
        h ^= *b as u64;
        h = h.wrapping_mul(1099511628211);
    }
    h
}

struct GrowBuffer {
    buffer: wgpu::Buffer,
    capacity: u64,
    usage: wgpu::BufferUsages,
    label: &'static str,
}

impl GrowBuffer {
    fn new(
        device: &wgpu::Device,
        label: &'static str,
        usage: wgpu::BufferUsages,
        capacity: u64,
    ) -> Self {
        let buffer = device.create_buffer(&wgpu::BufferDescriptor {
            label: Some(label),
            size: capacity,
            usage,
            mapped_at_creation: false,
        });
        GrowBuffer {
            buffer,
            capacity,
            usage,
            label,
        }
    }

    fn ensure(&mut self, device: &wgpu::Device, bytes: u64) {
        if bytes <= self.capacity {
            return;
        }
        let capacity = bytes.max(self.capacity * 2);
        *self = GrowBuffer::new(device, self.label, self.usage, capacity);
    }
}

/// A live engine: one device, one layer. Not thread-safe by contract (same as `StampEngine`);
/// callers serialize every call on one instance.
pub struct Engine {
    device: wgpu::Device,
    queue: wgpu::Queue,
    adapter_info: wgpu::AdapterInfo,
    error: Arc<AtomicBool>,
    /// Bounds and state of the readback waits: the long first-use allowance, the steady-state timeout, and whether
    /// the last wait stalled ([`gpu_wait::ReadbackWatch`]). A stall fails the rest of the stroke, not the engine
    /// for good: the next stroke's `clear`/`upload`/`begin_stroke` probes the device again.
    readback_watch: std::cell::RefCell<ReadbackWatch>,
    /// Tests: the next readback behaves as if the GPU never answered (see [`Engine::simulate_readback_stall`]).
    simulated_stall: bool,
    /// Set by the device-lost callback: the driver dropped the device (reset, background
    /// reclaim). Every later call fails; the caller recreates the engine from its CPU copies.
    lost: Arc<AtomicBool>,
    width: i32,
    height: i32,
    /// World position of local pixel (0, 0): `(0, 0)` until the layer grows up or left
    /// ([`Engine::grow_to_cover`]).
    origin: (i32, i32),
    /// The layer every dispatch binds: `scratch`, or the active resident layer's buffer.
    layer: wgpu::Buffer,
    /// The anonymous layer that `upload()`/`clear()` (the `StampEngine.h` contract) paint into.
    scratch: wgpu::Buffer,
    /// Key of the resident layer `layer` currently is, if any.
    active_key: Option<u64>,
    /// Bind session of the active resident layer (see [`Engine::bind_layer`]).
    session: u64,
    next_session: u64,
    residents: ResidentSet<wgpu::Buffer>,
    /// Everything written since the current stroke started, unlike `dirty` never reset by a
    /// readback: what `stroke_rect` reports.
    stroke_written: Rect,
    /// The selection mask and stroke shadow (selection.rs), created on first use.
    selection: Option<selection::SelectionGpu>,
    /// Document mode (docstore.rs): resident layers are canonical, never evicted.
    doc_mode: bool,
    /// Undo shadows (undo.rs): every bind keeps the layer as it was, for [`Engine::doc_snapshot_stroke`].
    /// On in document mode, and on its own via [`Engine::undo_open`] for a cache-mode engine.
    undo_shadows: bool,
    /// The document store's generation counter.
    doc_gen: u64,
    /// Undo snapshots (undo.rs): pre-stroke rectangles of document layers.
    snapshots: undo::Snapshots,
    /// The round shader's composite ([`Engine::set_stamp_mode`]).
    stamp_mode: u32,
    /// The retouch pipeline (retouch.rs), created on first use.
    retouch: Option<retouch::RetouchGpu>,
    /// Color Smudge reads and writes the wet simulation's wetness ([`Engine::set_smudge_wetness`]).
    smudge_wet: bool,
    /// Bound in place of the wet buffers (fields, ctl, coverage) when Color Smudge runs dry: one
    /// buffer each, since one buffer can't be both read-only and writable in a bind group.
    smudge_wet_placeholder: [wgpu::Buffer; 3],
    staging: wgpu::Buffer,
    stroke_state: Option<wgpu::Buffer>,
    stroke_state_dirty: bool,
    /// Impasto height and its pipelines (impasto.rs), created on first use.
    impasto: Option<impasto::ImpastoGpu>,
    /// Impasto v2's wet material simulation (wet.rs), created by `wet_begin`.
    wet: Option<wet::WetGpu>,
    placeholder_state: wgpu::Buffer,
    dab_buffer: GrowBuffer,
    secondary_buffer: GrowBuffer,
    /// The masked shader's per-dab [`DabXform`]s.
    xform_buffer: GrowBuffer,
    /// Content ids for the next masked stamp's (tip mask, grain, secondary mask), 0 = unnamed
    /// ([`Engine::set_masked_content_ids`]); consumed by that call.
    masked_ids: [u64; 3],
    /// The tile for the next masked stamp ([`Engine::set_stamp_pattern`]); consumed by that call.
    pending_pattern: Option<PatternParams>,
    /// The tile bound at binding 12 (1x1 white until a pattern stamp uploads one).
    pattern_tex: Tex,
    /// Multipass: the last owned copy of each masked image by content id, so a repeated id is
    /// neither copied nor hashed again (multipass.rs R8).
    mp_r8_cache: [Option<multipass::R8>; 3],
    carrier: GrowBuffer,
    smudge_uniforms: GrowBuffer,
    stamp_uniform: wgpu::Buffer,
    masked_uniform: wgpu::Buffer,
    uniform_align: u64,
    /// Shared with queued multipass work, which binds the texture that was current when it was
    /// submitted; an upload then allocates a new texture instead of writing a captured one.
    substrate_tex: Arc<Tex>,
    paint_height_tex: Arc<Tex>,
    mask_tex: Tex,
    grain_tex: Tex,
    secondary_mask_tex: Tex,
    sample_source_tex: Tex,
    linear_clamp: wgpu::Sampler,
    nearest_repeat: wgpu::Sampler,
    stamp_layout: wgpu::BindGroupLayout,
    masked_layout: wgpu::BindGroupLayout,
    smudge_layout: wgpu::BindGroupLayout,
    stamp_pipeline: wgpu::ComputePipeline,
    masked_pipeline: wgpu::ComputePipeline,
    smudge_pipeline: wgpu::ComputePipeline,
    /// Stamp workgroup edge this engine's pipelines were built with (8 or 16).
    stamp_tile: u32,
    /// Timestamp queries; `None` when the adapter has no `TIMESTAMP_QUERY`.
    timer: Option<GpuTimer>,
    /// Adapter supports `SHADER_F16`. Reported only.
    shader_f16: bool,
    dirty: Rect,
    /// Multipass rendering (experimental, off by default). `None` until first enabled; when it is
    /// `None` or disabled, every call takes exactly the pre-multipass path.
    mp: Option<Box<multipass::Multipass>>,
    /// The instance and adapter the device came from: direct display makes its surface on them.
    /// The persisted pipeline cache (pcache.rs), when the backend supports one.
    pcache: Option<pcache::DiskCache>,
    instance: Option<wgpu::Instance>,
    adapter: Option<wgpu::Adapter>,
    /// Direct display (direct.rs); `None` = not attached, the readback display only.
    direct: Option<Box<direct::Direct>>,
    /// The window `direct` is attached to (identity only, never dereferenced here).
    direct_window: Option<usize>,
}

fn storage_entry(binding: u32, read_only: bool) -> wgpu::BindGroupLayoutEntry {
    wgpu::BindGroupLayoutEntry {
        binding,
        visibility: wgpu::ShaderStages::COMPUTE,
        ty: wgpu::BindingType::Buffer {
            ty: wgpu::BufferBindingType::Storage { read_only },
            has_dynamic_offset: false,
            min_binding_size: None,
        },
        count: None,
    }
}

fn uniform_entry(binding: u32, dynamic: bool) -> wgpu::BindGroupLayoutEntry {
    wgpu::BindGroupLayoutEntry {
        binding,
        visibility: wgpu::ShaderStages::COMPUTE,
        ty: wgpu::BindingType::Buffer {
            ty: wgpu::BufferBindingType::Uniform,
            has_dynamic_offset: dynamic,
            min_binding_size: None,
        },
        count: None,
    }
}

fn texture_entry(binding: u32, filterable: bool) -> wgpu::BindGroupLayoutEntry {
    wgpu::BindGroupLayoutEntry {
        binding,
        visibility: wgpu::ShaderStages::COMPUTE,
        ty: wgpu::BindingType::Texture {
            sample_type: wgpu::TextureSampleType::Float { filterable },
            view_dimension: wgpu::TextureViewDimension::D2,
            multisampled: false,
        },
        count: None,
    }
}

fn sampler_entry(binding: u32) -> wgpu::BindGroupLayoutEntry {
    wgpu::BindGroupLayoutEntry {
        binding,
        visibility: wgpu::ShaderStages::COMPUTE,
        ty: wgpu::BindingType::Sampler(wgpu::SamplerBindingType::Filtering),
        count: None,
    }
}

fn make_pipeline(
    device: &wgpu::Device,
    label: &str,
    source: &str,
    layout: &wgpu::BindGroupLayout,
    constants: &[(&str, f64)],
    cache: Option<&wgpu::PipelineCache>,
) -> wgpu::ComputePipeline {
    let module = device.create_shader_module(wgpu::ShaderModuleDescriptor {
        label: Some(label),
        source: wgpu::ShaderSource::Wgsl(source.into()),
    });
    let pipeline_layout = device.create_pipeline_layout(&wgpu::PipelineLayoutDescriptor {
        label: Some(label),
        bind_group_layouts: &[Some(layout)],
        immediate_size: 0,
    });
    device.create_compute_pipeline(&wgpu::ComputePipelineDescriptor {
        label: Some(label),
        layout: Some(&pipeline_layout),
        module: &module,
        entry_point: Some("main"),
        compilation_options: wgpu::PipelineCompilationOptions {
            constants,
            ..Default::default()
        },
        cache,
    })
}

pub const STAMP_WGSL: &str = include_str!("shaders/stamp.wgsl");
pub const STAMP_MASKED_WGSL: &str = include_str!("shaders/stamp_masked.wgsl");
pub const COLOR_SMUDGE_WGSL: &str = include_str!("shaders/color_smudge.wgsl");

/// Why one creation attempt ended (the detail is in the [`diag::Report`]).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum InitFailure {
    /// No adapter with compute support was exposed.
    NoAdapter,
    /// An adapter was found but unusable (limits, device refused, bad size).
    Other,
}

impl Engine {
    /// `StampEngine::init`. `None` when there is no usable adapter (no GPU, no compute support,
    /// the layer does not fit the device's limits, or device creation failed): the desktop
    /// canvas then uses its CPU path; Android has no CPU renderer and cannot draw.
    pub fn new(width: i32, height: i32, backend: BackendChoice) -> Option<Engine> {
        Self::new_with_options(width, height, backend, EngineOptions::default())
    }

    /// [`Engine::new`] with per-device tuning.
    pub fn new_with_options(
        width: i32,
        height: i32,
        backend: BackendChoice,
        options: EngineOptions,
    ) -> Option<Engine> {
        if width <= 0 || height <= 0 {
            return None;
        }
        let requested = match backend {
            BackendChoice::Auto => wgpu::Backends::PRIMARY | wgpu::Backends::GL,
            BackendChoice::Vulkan => wgpu::Backends::VULKAN,
            BackendChoice::Gl => wgpu::Backends::GL,
        };
        let backends = if backend == BackendChoice::Auto {
            wgpu::Backends::from_env().unwrap_or(requested)
        } else {
            requested
        };
        Self::with_backends_and_options(width, height, backends, options)
    }

    /// [`Engine::new`] restricted to an explicit backend set (tests pin Vulkan vs GL with this).
    pub fn with_backends(width: i32, height: i32, backends: wgpu::Backends) -> Option<Engine> {
        Self::with_backends_and_options(width, height, backends, EngineOptions::default())
    }

    /// [`Engine::with_backends`] with per-device tuning. `None` leaves the reason in
    /// [`crate::diag::last_report`].
    pub fn with_backends_and_options(
        width: i32,
        height: i32,
        backends: wgpu::Backends,
        options: EngineOptions,
    ) -> Option<Engine> {
        let mut report = diag::Report::default();
        diag::begin(&mut report);
        report.note(format!(
            "requested backends={backends:?} layer={width}x{height} stamp_tile={} timestamps={}",
            options.stamp_tile, options.timestamps
        ));
        let mut result = Self::try_create(width, height, backends, options, false, &mut report);
        // Only when the strict pass found no adapter at all: wgpu-hal hides a Vulkan driver whose
        // conformance version reads 0 (vulkan/adapter.rs, "Adapter is not Vulkan compliant, hiding
        // adapter") unless ALLOW_UNDERLYING_NONCOMPLIANT_ADAPTER is set. Devices that already
        // start never take this path, so none changes behaviour.
        if matches!(result, Err(InitFailure::NoAdapter))
            && backends.contains(wgpu::Backends::VULKAN)
        {
            report.note("retrying with ALLOW_UNDERLYING_NONCOMPLIANT_ADAPTER (non-conformant Vulkan drivers allowed)");
            result = Self::try_create(width, height, backends, options, true, &mut report);
        }
        diag::end();
        let engine = match result {
            Ok(e) => {
                report.note(format!("ok: {}", e.adapter_description()));
                Some(e)
            }
            Err(f) => {
                report.note(format!("FAILED: {f:?}"));
                None
            }
        };
        report.publish();
        engine
    }

    fn try_create(
        width: i32,
        height: i32,
        backends: wgpu::Backends,
        options: EngineOptions,
        allow_noncompliant: bool,
        report: &mut diag::Report,
    ) -> Result<Engine, InitFailure> {
        if width <= 0 || height <= 0 {
            report.note("layer size must be positive");
            return Err(InitFailure::Other);
        }
        let mut instance_desc = wgpu::InstanceDescriptor::new_without_display_handle();
        instance_desc.backends = backends;
        if allow_noncompliant {
            instance_desc.flags |= wgpu::InstanceFlags::ALLOW_UNDERLYING_NONCOMPLIANT_ADAPTER;
        }
        let instance = wgpu::Instance::new(instance_desc);
        // Prefer a non-GL adapter when several are available (Auto); fall back to anything.
        let adapters = pollster::block_on(instance.enumerate_adapters(backends));
        if adapters.is_empty() {
            report.note("enumerate_adapters returned no adapters");
        }
        let mut best: Option<wgpu::Adapter> = None;
        for (index, adapter) in adapters.into_iter().enumerate() {
            let caps = adapter.get_downlevel_capabilities();
            let compute = caps.flags.contains(wgpu::DownlevelFlags::COMPUTE_SHADERS);
            let i = adapter.get_info();
            report.note(diag::adapter_line(
                index,
                &format!("{:?}", i.backend),
                &i.name,
                &format!("{:?}", i.device_type),
                &i.driver,
                &i.driver_info,
                compute,
            ));
            if !compute {
                continue;
            }
            let rank = |a: &wgpu::Adapter| -> i32 {
                let info = a.get_info();
                let backend_rank = if info.backend == wgpu::Backend::Gl {
                    0
                } else {
                    2
                };
                let type_rank = match info.device_type {
                    wgpu::DeviceType::DiscreteGpu | wgpu::DeviceType::IntegratedGpu => 1,
                    _ => 0,
                };
                backend_rank * 2 + type_rank
            };
            if best.as_ref().map_or(true, |b| rank(&adapter) > rank(b)) {
                best = Some(adapter);
            }
        }
        let Some(adapter) = best else {
            return Err(InitFailure::NoAdapter);
        };
        let limits = adapter.limits();
        let layer_bytes = width as u64 * height as u64 * 4;
        let state_bytes = layer_bytes * 2;
        let fits = |tile: u32| {
            limits.max_compute_invocations_per_workgroup >= tile * tile
                && limits.max_compute_workgroup_size_x >= tile
                && limits.max_compute_workgroup_size_y >= tile
        };
        let wanted = if options.stamp_tile == 8 {
            8
        } else {
            DEFAULT_STAMP_TILE
        };
        let stamp_tile = if fits(wanted) { wanted } else { 8 };
        report.note(diag::limits_line(
            state_bytes,
            limits.max_storage_buffer_binding_size as u64,
            limits.max_buffer_size,
            limits.max_storage_buffers_per_shader_stage,
            limits.max_compute_invocations_per_workgroup,
            limits.max_compute_workgroup_size_x,
            limits.max_compute_workgroup_size_y,
            stamp_tile,
        ));
        if state_bytes > limits.max_storage_buffer_binding_size as u64
            || state_bytes > limits.max_buffer_size
        {
            report.note("layer does not fit the adapter's storage buffer limits");
            return Err(InitFailure::Other);
        }
        if !fits(stamp_tile) || limits.max_storage_buffers_per_shader_stage < 3 {
            report.note("adapter limits below the stamp shader's needs");
            return Err(InitFailure::Other);
        }
        // Timestamps only when the adapter offers them; fp16 (SHADER_F16) is reported, never
        // requested -- there is no f16 shader path yet (Kotlin GpuTierTable keeps it off).
        let timing_features = if options.timestamps {
            adapter.features()
                & (wgpu::Features::TIMESTAMP_QUERY
                    | wgpu::Features::TIMESTAMP_QUERY_INSIDE_ENCODERS)
        } else {
            wgpu::Features::empty()
        };
        let shader_f16 = adapter.features().contains(wgpu::Features::SHADER_F16);
        let cache_feature = pcache::feature(&adapter);
        let required_features = timing_features | cache_feature;
        let (device, queue) = match pollster::block_on(adapter.request_device(
            &wgpu::DeviceDescriptor {
                label: Some("graffux-wgpu"),
                required_features,
                required_limits: limits.clone(),
                ..Default::default()
            },
        )) {
            Ok(dq) => dq,
            Err(e) => {
                report.note(format!(
                    "request_device failed: {e} (required_features={required_features:?}, limits = the adapter's own)"
                ));
                return Err(InitFailure::Other);
            }
        };
        let error = Arc::new(AtomicBool::new(false));
        let disk_cache = pcache::DiskCache::open(&adapter, &device);
        {
            let error = error.clone();
            device.on_uncaptured_error(Arc::new(move |e: wgpu::Error| {
                log::error!("graffux-wgpu: {e}");
                eprintln!("graffux-wgpu: {e}");
                error.store(true, Ordering::SeqCst);
            }));
        }
        let mut engine = Self::build(
            device,
            queue,
            adapter.get_info(),
            error,
            width,
            height,
            &limits,
            stamp_tile,
            disk_cache.as_ref().map(|c| &c.cache),
        );
        engine.shader_f16 = shader_f16;
        engine.pcache = disk_cache;
        engine.save_pipeline_cache();
        engine.instance = Some(instance);
        engine.adapter = Some(adapter);
        Ok(engine)
    }

    fn build(
        device: wgpu::Device,
        queue: wgpu::Queue,
        adapter_info: wgpu::AdapterInfo,
        error: Arc<AtomicBool>,
        width: i32,
        height: i32,
        limits: &wgpu::Limits,
        stamp_tile: u32,
        cache: Option<&wgpu::PipelineCache>,
    ) -> Engine {
        let lost = Arc::new(AtomicBool::new(false));
        {
            let (lost, error) = (lost.clone(), error.clone());
            device.set_device_lost_callback(move |reason, message| {
                log::error!("graffux-wgpu: device lost ({reason:?}): {message}");
                lost.store(true, Ordering::SeqCst);
                error.store(true, Ordering::SeqCst);
            });
        }
        let layer_bytes = width as u64 * height as u64 * 4;
        // Buffers are zero-initialized by wgpu, so a fresh layer is already transparent.
        let layer = device.create_buffer(&wgpu::BufferDescriptor {
            label: Some("layer"),
            size: layer_bytes,
            usage: wgpu::BufferUsages::STORAGE
                | wgpu::BufferUsages::COPY_DST
                | wgpu::BufferUsages::COPY_SRC,
            mapped_at_creation: false,
        });
        let staging = device.create_buffer(&wgpu::BufferDescriptor {
            label: Some("readback"),
            size: layer_bytes,
            usage: wgpu::BufferUsages::MAP_READ | wgpu::BufferUsages::COPY_DST,
            mapped_at_creation: false,
        });
        let placeholder_state = device.create_buffer(&wgpu::BufferDescriptor {
            label: Some("stroke-state placeholder"),
            size: 16,
            usage: wgpu::BufferUsages::STORAGE,
            mapped_at_creation: false,
        });
        let smudge_wet_placeholder = std::array::from_fn(|_| {
            device.create_buffer(&wgpu::BufferDescriptor {
                label: Some("smudge wetness placeholder"),
                size: 16,
                usage: wgpu::BufferUsages::STORAGE,
                mapped_at_creation: false,
            })
        });
        let storage_dst = wgpu::BufferUsages::STORAGE | wgpu::BufferUsages::COPY_DST;
        let uniform_dst = wgpu::BufferUsages::UNIFORM | wgpu::BufferUsages::COPY_DST;
        let dab_buffer = GrowBuffer::new(&device, "dabs", storage_dst, 64 * 64);
        let secondary_buffer = GrowBuffer::new(&device, "secondary dabs", storage_dst, 32 * 64);
        let xform_buffer = GrowBuffer::new(&device, "dab xforms", storage_dst, 32 * 64);
        let carrier = GrowBuffer::new(&device, "smudge carrier", storage_dst, 16 * 1024);
        let uniform_align = (limits.min_uniform_buffer_offset_alignment as u64).max(256);
        let smudge_uniforms =
            GrowBuffer::new(&device, "smudge params", uniform_dst, uniform_align * 64);
        let stamp_uniform = device.create_buffer(&wgpu::BufferDescriptor {
            label: Some("stamp params"),
            size: std::mem::size_of::<StampUniform>() as u64,
            usage: uniform_dst,
            mapped_at_creation: false,
        });
        let masked_uniform = device.create_buffer(&wgpu::BufferDescriptor {
            label: Some("masked params"),
            size: std::mem::size_of::<MaskedUniform>() as u64,
            usage: uniform_dst,
            mapped_at_creation: false,
        });

        let r8 = wgpu::TextureFormat::R8Unorm;
        let pattern_tex = Self::make_tex(
            &device,
            &queue,
            "pattern",
            1,
            1,
            wgpu::TextureFormat::Rgba8Unorm,
            &[255, 255, 255, 255],
        );
        let substrate_tex = Self::make_tex(&device, &queue, "substrate", 1, 1, r8, &[0]);
        let paint_height_tex = Self::make_tex(
            &device,
            &queue,
            "paint height",
            1,
            1,
            wgpu::TextureFormat::R32Float,
            &[0, 0, 0, 0],
        );
        let mask_tex = Self::make_tex(&device, &queue, "tip mask", 1, 1, r8, &[255]);
        let grain_tex = Self::make_tex(&device, &queue, "grain", 1, 1, r8, &[255]);
        let secondary_mask_tex =
            Self::make_tex(&device, &queue, "secondary mask", 1, 1, r8, &[255]);
        let sample_source_tex = Self::make_tex(
            &device,
            &queue,
            "sample source",
            1,
            1,
            wgpu::TextureFormat::Rgba8Unorm,
            &[0, 0, 0, 0],
        );

        let linear_clamp = device.create_sampler(&wgpu::SamplerDescriptor {
            label: Some("linear clamp"),
            address_mode_u: wgpu::AddressMode::ClampToEdge,
            address_mode_v: wgpu::AddressMode::ClampToEdge,
            mag_filter: wgpu::FilterMode::Linear,
            min_filter: wgpu::FilterMode::Linear,
            ..Default::default()
        });
        let nearest_repeat = device.create_sampler(&wgpu::SamplerDescriptor {
            label: Some("nearest repeat"),
            address_mode_u: wgpu::AddressMode::Repeat,
            address_mode_v: wgpu::AddressMode::Repeat,
            mag_filter: wgpu::FilterMode::Nearest,
            min_filter: wgpu::FilterMode::Nearest,
            ..Default::default()
        });

        let stamp_layout = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("stamp"),
            entries: &[
                storage_entry(0, true),
                storage_entry(1, false),
                texture_entry(2, true),
                texture_entry(3, false),
                storage_entry(4, false),
                uniform_entry(5, false),
            ],
        });
        let masked_layout = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("stamp masked"),
            entries: &[
                storage_entry(0, true),
                storage_entry(1, false),
                texture_entry(2, true),
                texture_entry(3, true),
                texture_entry(4, true),
                storage_entry(5, true),
                texture_entry(6, true),
                texture_entry(7, false),
                uniform_entry(8, false),
                sampler_entry(9),
                sampler_entry(10),
                storage_entry(11, true),
                texture_entry(12, false),
            ],
        });
        let smudge_layout = device.create_bind_group_layout(&wgpu::BindGroupLayoutDescriptor {
            label: Some("color smudge"),
            entries: &[
                storage_entry(0, false),
                storage_entry(1, false),
                texture_entry(2, true),
                uniform_entry(3, true),
                storage_entry(4, false),
                storage_entry(5, false),
                storage_entry(6, true),
            ],
        });
        let tile_constant = [("STAMP_TILE", stamp_tile as f64)];
        let stamp_pipeline = make_pipeline(
            &device,
            "stamp",
            STAMP_WGSL,
            &stamp_layout,
            &tile_constant,
            cache,
        );
        let masked_pipeline = make_pipeline(
            &device,
            "stamp masked",
            STAMP_MASKED_WGSL,
            &masked_layout,
            &tile_constant,
            cache,
        );
        let smudge_pipeline = make_pipeline(
            &device,
            "color smudge",
            COLOR_SMUDGE_WGSL,
            &smudge_layout,
            &[],
            cache,
        );
        let timer = GpuTimer::new(&device, &queue);

        Engine {
            device,
            queue,
            adapter_info,
            error,
            readback_watch: std::cell::RefCell::new(ReadbackWatch::new()),
            simulated_stall: false,
            lost,
            width,
            height,
            origin: (0, 0),
            layer: layer.clone(),
            scratch: layer,
            active_key: None,
            session: 0,
            next_session: 1,
            residents: ResidentSet::new(DEFAULT_BUDGET_BYTES),
            stroke_written: Rect::default(),
            selection: None,
            doc_mode: false,
            undo_shadows: false,
            doc_gen: 0,
            snapshots: Default::default(),
            stamp_mode: STAMP_OVER,
            retouch: None,
            smudge_wet: false,
            smudge_wet_placeholder,
            staging,
            stroke_state: None,
            stroke_state_dirty: true,
            impasto: None,
            wet: None,
            placeholder_state,
            dab_buffer,
            secondary_buffer,
            xform_buffer,
            masked_ids: [0; 3],
            pending_pattern: None,
            pattern_tex,
            mp_r8_cache: Default::default(),
            carrier,
            smudge_uniforms,
            stamp_uniform,
            masked_uniform,
            uniform_align,
            substrate_tex: Arc::new(substrate_tex),
            paint_height_tex: Arc::new(paint_height_tex),
            mask_tex,
            grain_tex,
            secondary_mask_tex,
            sample_source_tex,
            linear_clamp,
            nearest_repeat,
            stamp_layout,
            masked_layout,
            smudge_layout,
            stamp_pipeline,
            masked_pipeline,
            smudge_pipeline,
            stamp_tile,
            timer,
            shader_f16: false,
            dirty: Rect {
                x: 0,
                y: 0,
                w: width,
                h: height,
            },
            mp: None,
            pcache: None,
            instance: None,
            adapter: None,
            direct: None,
            direct_window: None,
        }
    }

    fn make_tex(
        device: &wgpu::Device,
        queue: &wgpu::Queue,
        label: &str,
        width: u32,
        height: u32,
        format: wgpu::TextureFormat,
        data: &[u8],
    ) -> Tex {
        let texture = device.create_texture_with_data(
            queue,
            &wgpu::TextureDescriptor {
                label: Some(label),
                size: wgpu::Extent3d {
                    width,
                    height,
                    depth_or_array_layers: 1,
                },
                mip_level_count: 1,
                sample_count: 1,
                dimension: wgpu::TextureDimension::D2,
                format,
                usage: wgpu::TextureUsages::TEXTURE_BINDING | wgpu::TextureUsages::COPY_DST,
                view_formats: &[],
            },
            wgpu::util::TextureDataOrder::LayerMajor,
            data,
        );
        let view = texture.create_view(&Default::default());
        Tex {
            texture,
            view,
            width,
            height,
            hash: fnv1a(data),
            content_id: 0,
        }
    }

    /// GlesStampEngine::ensureTexture: re-upload only when size or content changed.
    fn ensure_tex(
        device: &wgpu::Device,
        queue: &wgpu::Queue,
        tex: &mut Tex,
        label: &str,
        width: u32,
        height: u32,
        format: wgpu::TextureFormat,
        data: &[u8],
    ) {
        Self::ensure_tex_id(device, queue, tex, label, width, height, format, data, 0)
    }

    /// [`Engine::ensure_tex`] for pixels the caller names with `id` (non-zero: the same id always
    /// means the same bytes; [`Engine::set_masked_content_ids`]). A texture already holding `id` at
    /// this size is current, so the bytes are neither hashed nor uploaded: a stroke's tip mask and
    /// grain cost their hash once per stroke instead of once per batch. With `id` 0 the content
    /// hash decides, as before.
    #[allow(clippy::too_many_arguments)]
    fn ensure_tex_id(
        device: &wgpu::Device,
        queue: &wgpu::Queue,
        tex: &mut Tex,
        label: &str,
        width: u32,
        height: u32,
        format: wgpu::TextureFormat,
        data: &[u8],
        id: u64,
    ) {
        if id != 0 && tex.content_id == id && tex.width == width && tex.height == height {
            return;
        }
        let hash = fnv1a(data);
        if tex.width == width && tex.height == height && tex.hash == hash {
            tex.content_id = id;
            return;
        }
        if tex.width != width || tex.height != height {
            *tex = Self::make_tex(device, queue, label, width, height, format, data);
            tex.content_id = id;
            return;
        }
        let bpp = format.block_copy_size(None).unwrap_or(1);
        queue.write_texture(
            wgpu::TexelCopyTextureInfo {
                texture: &tex.texture,
                mip_level: 0,
                origin: wgpu::Origin3d::ZERO,
                aspect: wgpu::TextureAspect::All,
            },
            data,
            wgpu::TexelCopyBufferLayout {
                offset: 0,
                bytes_per_row: Some(width * bpp),
                rows_per_image: Some(height),
            },
            wgpu::Extent3d {
                width,
                height,
                depth_or_array_layers: 1,
            },
        );
        tex.hash = hash;
        tex.content_id = id;
    }

    /// [`Engine::ensure_tex`] for a texture queued multipass work may still bind: written in place
    /// only while nothing else holds it (always the case with multipass off), otherwise replaced.
    #[allow(clippy::too_many_arguments)]
    fn ensure_shared_tex(
        device: &wgpu::Device,
        queue: &wgpu::Queue,
        tex: &mut Arc<Tex>,
        label: &str,
        width: u32,
        height: u32,
        format: wgpu::TextureFormat,
        data: &[u8],
    ) {
        match Arc::get_mut(tex) {
            Some(t) => Self::ensure_tex(device, queue, t, label, width, height, format, data),
            None => {
                if tex.width == width && tex.height == height && tex.hash == fnv1a(data) {
                    return;
                }
                *tex = Arc::new(Self::make_tex(
                    device, queue, label, width, height, format, data,
                ));
            }
        }
    }

    pub fn width(&self) -> i32 {
        self.width
    }

    pub fn height(&self) -> i32 {
        self.height
    }

    /// "Vulkan: llvmpipe (LLVM ...)" -- which backend and adapter this engine landed on.
    pub fn adapter_description(&self) -> String {
        format!(
            "{:?}: {} ({})",
            self.adapter_info.backend, self.adapter_info.name, self.adapter_info.driver_info
        )
    }

    pub fn backend(&self) -> wgpu::Backend {
        self.adapter_info.backend
    }

    /// Stamp workgroup edge the pipelines were built with (8 or 16).
    pub fn stamp_tile(&self) -> u32 {
        self.stamp_tile
    }

    /// Whether passes are timed on the GPU (`TIMESTAMP_QUERY`); readback additionally needs
    /// `TIMESTAMP_QUERY_INSIDE_ENCODERS`.
    pub fn gpu_timestamps(&self) -> (bool, bool) {
        match &self.timer {
            Some(t) => (true, t.inside_encoders),
            None => (false, false),
        }
    }

    /// `key=value` lines describing the adapter for telemetry (Kotlin `GpuInfo.parse`).
    /// wgpu does not expose the Vulkan API version, so `api` is empty here.
    pub fn gpu_info(&self) -> String {
        let i = &self.adapter_info;
        let (ts, ts_copy) = self.gpu_timestamps();
        format!(
            "engine=wgpu\nbackend={:?}\nrenderer={}\nvendor_id={}\ndevice_id={}\ndriver={}\n\
             driver_info={}\napi=\ntimestamps={}\ntimestamps_copy={}\nshader_f16={}\n\
             stamp_tile={}",
            i.backend,
            i.name.replace('\n', " "),
            i.vendor,
            i.device,
            i.driver.replace('\n', " "),
            i.driver_info.replace('\n', " "),
            ts as u8,
            ts_copy as u8,
            self.shader_f16 as u8,
            self.stamp_tile,
        )
    }

    /// Every GPU pass timing since the last call, `(kind, nanoseconds)`. Empty without
    /// timestamp support. Waits for the GPU once when timings are pending.
    pub fn take_pass_timings(&mut self) -> Vec<(PassKind, u64)> {
        match self.timer.as_mut() {
            Some(t) => t.take(&self.device, &self.queue),
            None => Vec::new(),
        }
    }

    fn reserve_timing(&mut self, kind: PassKind) -> Option<u32> {
        let timer = self.timer.as_mut()?;
        Some(timer.reserve(&self.device, &self.queue, kind))
    }

    fn pass_descriptor(&self, timed: Option<u32>) -> wgpu::ComputePassDescriptor<'_> {
        wgpu::ComputePassDescriptor {
            label: None,
            timestamp_writes: match (timed, self.timer.as_ref()) {
                (Some(begin), Some(t)) => Some(t.pass_writes(begin)),
                _ => None,
            },
        }
    }

    fn ok(&self) -> bool {
        !self.error.load(Ordering::SeqCst) && !self.readback_watch.borrow().is_stalled()
    }

    /// Shortens or lengthens how long a readback waits for the GPU, first use included (tests; the defaults are
    /// [`gpu_wait::READBACK_TIMEOUT`] and [`gpu_wait::FIRST_READBACK_TIMEOUT`]).
    pub fn set_readback_timeout(&mut self, timeout: Duration) {
        self.readback_watch.get_mut().set_timeouts(timeout, timeout);
    }

    /// NOTE: in production this is mostly unreachable as a recovery. The Kotlin `GpuStampEngine` marks the engine
    /// unhealthy on a failed readback and drops it at `destroy()`, so a stalled engine rarely sees a second stroke; it
    /// matters for callers that keep an engine across strokes (direct display, tests, the desktop build).
    ///
    /// A new stroke starts: if an earlier wait stalled, give the engine a fresh chance when the device drains
    /// within a short probe (it was slow, not hung). A hung device stays failed and the caller recreates it.
    pub(crate) fn recover_from_stall(&mut self) {
        let device = self.device.clone();
        self.readback_watch
            .get_mut()
            .recover(|probe| crate::gpu_wait::wait_bounded(&device, probe));
    }

    /// Whether the device was lost (see `lost`). Polls first so a pending loss is reported.
    pub fn device_lost(&self) -> bool {
        let _ = self.device.poll(wgpu::PollType::Poll);
        self.lost.load(Ordering::SeqCst)
    }

    /// Destroys the device as a driver reset would: the device-lost path, for tests.
    pub fn simulate_device_loss(&self) {
        self.device.destroy();
    }

    fn mark_fully_dirty(&mut self) {
        self.dirty = Rect {
            x: 0,
            y: 0,
            w: self.width,
            h: self.height,
        };
    }

    /// World position of local pixel (0, 0). `(0, 0)` for an engine that never grew.
    pub fn origin(&self) -> (i32, i32) {
        self.origin
    }

    /// The world-space rectangle this layer has storage for (spec/infinite-workspace.md).
    pub fn extent(&self) -> Extent {
        Extent {
            x: self.origin.0,
            y: self.origin.1,
            w: self.width,
            h: self.height,
        }
    }

    /// Whether every subsystem that holds storage sized to the current extent is idle, so the
    /// layer can be reallocated: no resident or document layers, selection, impasto, wet, retouch,
    /// multipass, direct display, layer-sized paint height, or undo snapshots. Growth refuses
    /// otherwise and the engine keeps clamping as it always did.
    fn can_grow(&self) -> bool {
        let paint_height_is_placeholder =
            self.paint_height_tex.width == 1 && self.paint_height_tex.height == 1;
        !self.doc_mode
            && self.active_key.is_none()
            && self.residents.is_empty()
            && self.selection.is_none()
            && self.impasto.is_none()
            && self.wet.is_none()
            && self.retouch.is_none()
            && self.mp.is_none()
            && self.direct.is_none()
            && paint_height_is_placeholder
            && self.doc_snapshot_stats().0 == 0
    }

    /// Grows the layer to cover `world` (world-space rectangle), keeping every existing pixel at
    /// its world position and leaving the new area transparent. True when the layer covers `world`
    /// afterwards (already did, or grew); false, with nothing changed, when it cannot: an empty
    /// request, a busy subsystem ([`Engine::can_grow`]), a device limit, or a lost device. Safe
    /// between dabs of one stroke: stroke-max state and the dirty rectangles move with the pixels.
    pub fn grow_to_cover(&mut self, world: Rect) -> bool {
        if world.is_empty() {
            return false;
        }
        if self.extent().contains(world) {
            return true;
        }
        if !self.can_grow() || !self.ok() {
            return false;
        }
        let limits = self.device.limits();
        let cap = i32::try_from(limits.max_texture_dimension_2d).unwrap_or(i32::MAX);
        let Some(next) = self
            .extent()
            .grown_to_cover(world, DEFAULT_GROWTH_STEP, cap)
        else {
            return false;
        };
        // The stroke state is 8 bytes a pixel, the largest layer-sized binding.
        let state_bytes = next.w as u64 * next.h as u64 * 8;
        if state_bytes > limits.max_storage_buffer_binding_size as u64
            || state_bytes > limits.max_buffer_size
        {
            return false;
        }
        self.mp_drain();
        self.reallocate(next);
        true
    }

    /// Moves the layer into a bigger buffer for `next` (which contains the current extent).
    fn reallocate(&mut self, next: Extent) {
        let old = self.extent();
        let (dx, dy) = ((old.x - next.x) as u64, (old.y - next.y) as u64);
        let px = next.w as u64 * next.h as u64;
        let make = |label: &'static str, bytes: u64, usage: wgpu::BufferUsages| {
            self.device.create_buffer(&wgpu::BufferDescriptor {
                label: Some(label),
                size: bytes,
                usage,
                mapped_at_creation: false,
            })
        };
        let storage = wgpu::BufferUsages::STORAGE | wgpu::BufferUsages::COPY_DST;
        let copy_src = wgpu::BufferUsages::COPY_SRC;
        let new_layer = make("layer", px * 4, storage | copy_src);
        let new_state = self
            .stroke_state
            .is_some()
            .then(|| make("stroke state", px * 8, storage | copy_src));
        let staging = make(
            "readback",
            px * 4,
            wgpu::BufferUsages::MAP_READ | wgpu::BufferUsages::COPY_DST,
        );
        let mut encoder = self.device.create_command_encoder(&Default::default());
        let copy_rows = |encoder: &mut wgpu::CommandEncoder,
                         from: &wgpu::Buffer,
                         to: &wgpu::Buffer,
                         bytes_per_px: u64| {
            for row in 0..old.h as u64 {
                let src = row * old.w as u64 * bytes_per_px;
                let dst = ((dy + row) * next.w as u64 + dx) * bytes_per_px;
                encoder.copy_buffer_to_buffer(from, src, to, dst, old.w as u64 * bytes_per_px);
            }
        };
        copy_rows(&mut encoder, &self.layer, &new_layer, 4);
        if let (Some(from), Some(to)) = (&self.stroke_state, &new_state) {
            copy_rows(&mut encoder, from, to, 8);
        }
        self.queue.submit([encoder.finish()]);
        let shift = |r: Rect| {
            if r.is_empty() {
                r
            } else {
                Rect::new(r.x + dx as i32, r.y + dy as i32, r.w, r.h)
            }
        };
        self.stroke_written = shift(self.stroke_written);
        self.layer = new_layer.clone();
        self.scratch = new_layer;
        self.stroke_state = new_state;
        self.staging = staging;
        self.width = next.w;
        self.height = next.h;
        self.origin = (next.x, next.y);
        // The host's copy does not have the new strips yet: the whole layer is stale.
        self.mark_fully_dirty();
    }

    /// Grows the layer to cover `dabs` (world coordinates), then shifts them into local space so
    /// the stamp calls take them unchanged. True when the dabs now lie wholly on the layer; false
    /// when growth was refused, in which case `dabs` are left in world space and the caller paints
    /// the old way (or skips the stroke): the engine never clamps silently here.
    pub fn localize_dabs(&mut self, dabs: &mut [GpuDab]) -> bool {
        if dabs.is_empty() {
            return true;
        }
        if !self.grow_to_cover(dab_region_world(dabs)) {
            return false;
        }
        let (ox, oy) = (self.origin.0 as f32, self.origin.1 as f32);
        for d in dabs.iter_mut() {
            d.x -= ox;
            d.y -= oy;
        }
        true
    }

    fn layer_bytes(&self) -> u64 {
        self.width as u64 * self.height as u64 * 4
    }

    /// `StampEngine::clear`: transparent layer, new stroke.
    pub fn clear(&mut self) -> bool {
        self.recover_from_stall();
        self.mp_session_ending();
        self.detach();
        let mut encoder = self.device.create_command_encoder(&Default::default());
        encoder.clear_buffer(&self.layer, 0, None);
        self.queue.submit([encoder.finish()]);
        self.mark_fully_dirty();
        self.stroke_state_dirty = true;
        self.stroke_written = Rect::default();
        self.mp_session_started();
        self.ok()
    }

    /// Starts a new stroke on the layer as it is: stroke-max state begins again from these
    /// pixels, as after [`Engine::upload`], without replacing them. Queued multipass work lands
    /// first. Lets one engine replay many recorded strokes back to back.
    pub fn begin_stroke(&mut self) -> bool {
        self.recover_from_stall();
        self.mp_drain();
        self.mp_session_ending();
        self.stroke_state_dirty = true;
        self.stroke_written = Rect::default();
        self.mp_session_started();
        self.ok()
    }

    /// `StampEngine::upload`: premultiplied RGBA8, row-major, exactly width*height*4 bytes (more
    /// is allowed and ignored). Seeds a new stroke.
    pub fn upload(&mut self, rgba: &[u8]) -> bool {
        let bytes = self.layer_bytes() as usize;
        if rgba.len() < bytes {
            return false;
        }
        self.recover_from_stall();
        self.mp_session_ending();
        self.detach();
        self.queue.write_buffer(&self.layer, 0, &rgba[..bytes]);
        self.mark_fully_dirty();
        self.stroke_state_dirty = true;
        self.stroke_written = Rect::default();
        self.mp_session_started();
        self.ok()
    }

    /// Replaces rows `y..y+rows` of the layer with the same rows of `rgba` (a full
    /// width*height*4 image). Not in `StampEngine.h`: the desktop canvas re-renders a stroke from
    /// its pre-stroke base every frame and only needs to restore the rows the previous frame
    /// touched. Unlike [`Engine::upload`] it does not start a new stroke.
    pub fn upload_rows(&mut self, rgba: &[u8], y: i32, rows: i32) -> bool {
        if rgba.len() < self.layer_bytes() as usize {
            return false;
        }
        let y0 = y.clamp(0, self.height);
        let y1 = (y.saturating_add(rows)).clamp(0, self.height);
        if y1 <= y0 {
            return self.ok();
        }
        // Multipass: queued work paints over these rows, so it must land first.
        self.mp_drain();
        let row_bytes = self.width as usize * 4;
        let (start, end) = (y0 as usize * row_bytes, y1 as usize * row_bytes);
        self.queue
            .write_buffer(&self.layer, start as u64, &rgba[start..end]);
        self.note_write(Rect::new(0, y0, self.width, y1 - y0));
        self.mp_synced(Rect::new(0, y0, self.width, y1 - y0));
        self.ok()
    }

    /// `StampEngine::uploadSubstrateHeight`: an R8 tooth tile, wrapped (REPEAT) by the shaders.
    pub fn upload_substrate_height(&mut self, height_r8: &[u8], width: i32, height: i32) -> bool {
        if width <= 0 || height <= 0 || height_r8.len() < (width * height) as usize {
            return false;
        }
        let data = &height_r8[..(width * height) as usize];
        Self::ensure_shared_tex(
            &self.device,
            &self.queue,
            &mut self.substrate_tex,
            "substrate",
            width as u32,
            height as u32,
            wgpu::TextureFormat::R8Unorm,
            data,
        );
        self.ok()
    }

    /// `StampEngine::uploadPaintHeight`: one float per layer pixel; must match the layer size.
    pub fn upload_paint_height(&mut self, heights: &[f32], width: i32, height: i32) -> bool {
        if width != self.width || height != self.height || heights.len() < (width * height) as usize
        {
            return false;
        }
        let data: &[u8] = bytemuck::cast_slice(&heights[..(width * height) as usize]);
        Self::ensure_shared_tex(
            &self.device,
            &self.queue,
            &mut self.paint_height_tex,
            "paint height",
            width as u32,
            height as u32,
            wgpu::TextureFormat::R32Float,
            data,
        );
        self.ok()
    }

    fn ensure_stroke_state(&mut self, encoder: &mut wgpu::CommandEncoder) {
        if self.stroke_state.is_none() {
            self.stroke_state = Some(self.device.create_buffer(&wgpu::BufferDescriptor {
                label: Some("stroke state"),
                size: self.layer_bytes() * 2,
                usage: wgpu::BufferUsages::STORAGE
                    | wgpu::BufferUsages::COPY_DST
                    | wgpu::BufferUsages::COPY_SRC,
                mapped_at_creation: false,
            }));
            self.stroke_state_dirty = true;
        }
        if self.stroke_state_dirty {
            if let Some(buffer) = &self.stroke_state {
                encoder.clear_buffer(buffer, 0, None);
            }
            self.stroke_state_dirty = false;
        }
    }

    /// Sets how the round shader's dabs composite until changed ([`STAMP_OVER`] by default):
    /// every other mode bypasses multipass, whose draft shader only paints over. False for an
    /// unknown mode.
    pub fn set_stamp_mode(&mut self, mode: u32) -> bool {
        if mode > STAMP_LIGHTEN {
            return false;
        }
        if mode != self.stamp_mode {
            self.mp_drain();
            self.stamp_mode = mode;
        }
        true
    }

    /// `StampEngine::stampDabs`. `build_up` = sequential SRC_OVER in submission order; otherwise
    /// each pixel's strongest dab wins, across this call only or -- with `stroke_max` -- across
    /// every call since the last upload()/clear().
    pub fn stamp_dabs(
        &mut self,
        dabs: &[GpuDab],
        color_argb: u32,
        hardness: f32,
        build_up: bool,
        substrate: SubstrateParams,
        stroke_max: bool,
    ) -> bool {
        if dabs.is_empty() {
            return false;
        }
        if self.mp_on() && self.stamp_mode == STAMP_OVER {
            return self
                .mp_submit_stamp(dabs, color_argb, hardness, build_up, substrate, stroke_max);
        }
        let use_stroke_max = stroke_max && !build_up;
        let mut encoder = self.device.create_command_encoder(&Default::default());
        if use_stroke_max {
            self.ensure_stroke_state(&mut encoder);
        }
        let dab_bytes: &[u8] = bytemuck::cast_slice(dabs);
        self.dab_buffer.ensure(&self.device, dab_bytes.len() as u64);
        self.queue
            .write_buffer(&self.dab_buffer.buffer, 0, dab_bytes);

        let r = dab_region(dabs, self.width, self.height);
        if !r.is_empty() {
            let [cr, cg, cb, ca] = argb_to_rgba_f(color_argb);
            let pc = StampUniform {
                dab_count: dabs.len() as u32,
                hardness,
                color_r: cr,
                color_g: cg,
                color_b: cb,
                base_alpha: ca,
                origin_x: r.x,
                origin_y: r.y,
                build_up: if build_up { 1.0 } else { 0.0 },
                has_substrate: if substrate.enabled { 1.0 } else { 0.0 },
                has_paint_height: if substrate.has_paint_height { 1.0 } else { 0.0 },
                substrate_base_height: substrate.base_height.clamp(0.0, 1.0),
                substrate_height_scale: substrate.height_scale.clamp(0.0, 1.0),
                substrate_texture_scale: substrate.texture_scale.max(0.05),
                substrate_offset_x: substrate.texture_offset_x,
                substrate_offset_y: substrate.texture_offset_y,
                stroke_max: if use_stroke_max { 1.0 } else { 0.0 },
                layer_width: self.width,
                layer_height: self.height,
                mode: self.stamp_mode,
            };
            self.queue
                .write_buffer(&self.stamp_uniform, 0, bytemuck::bytes_of(&pc));
            let state = if use_stroke_max {
                self.stroke_state.as_ref().unwrap()
            } else {
                &self.placeholder_state
            };
            let bind = self.device.create_bind_group(&wgpu::BindGroupDescriptor {
                label: Some("stamp"),
                layout: &self.stamp_layout,
                entries: &[
                    wgpu::BindGroupEntry {
                        binding: 0,
                        resource: self.dab_buffer.buffer.as_entire_binding(),
                    },
                    wgpu::BindGroupEntry {
                        binding: 1,
                        resource: self.layer.as_entire_binding(),
                    },
                    wgpu::BindGroupEntry {
                        binding: 2,
                        resource: wgpu::BindingResource::TextureView(&self.substrate_tex.view),
                    },
                    wgpu::BindGroupEntry {
                        binding: 3,
                        resource: wgpu::BindingResource::TextureView(&self.paint_height_tex.view),
                    },
                    wgpu::BindGroupEntry {
                        binding: 4,
                        resource: state.as_entire_binding(),
                    },
                    wgpu::BindGroupEntry {
                        binding: 5,
                        resource: self.stamp_uniform.as_entire_binding(),
                    },
                ],
            });
            let timed = self.reserve_timing(PassKind::Stamp);
            {
                let mut pass = encoder.begin_compute_pass(&self.pass_descriptor(timed));
                pass.set_pipeline(&self.stamp_pipeline);
                pass.set_bind_group(0, &bind, &[]);
                pass.dispatch_workgroups(
                    (r.w as u32).div_ceil(self.stamp_tile),
                    (r.h as u32).div_ceil(self.stamp_tile),
                    1,
                );
            }
        }
        self.queue.submit([encoder.finish()]);
        let footprint = self.dispatch_footprint(r);
        self.note_write(footprint);
        // A non-OVER composite (erase, alpha lock, ...) bypasses multipass and writes the layer
        // directly, but with multipass on, readback and direct display show `display`, not the
        // layer: without this the erase stayed invisible until the stroke's commit.
        self.mp_synced(footprint);
        self.ok()
    }

    /// `StampEngine::stampMaskedDabs`: shaped tips, grain, dual-brush secondary tip, substrate.
    pub fn stamp_masked_dabs(
        &mut self,
        dabs: &[GpuDab],
        color_argb: u32,
        hardness: f32,
        p: &MaskedParams,
    ) -> bool {
        // Ids name this call's images only: taken now, so a failed call cannot leak them to the next.
        let ids = std::mem::take(&mut self.masked_ids);
        let pattern = self.pending_pattern.take().filter(|t| {
            t.width > 0
                && t.height > 0
                && t.rgba.len() as u64 >= (t.width as u64) * (t.height as u64) * 4
        });
        if dabs.is_empty() || p.mask_width == 0 || p.mask_height == 0 {
            return false;
        }
        let mask_len = (p.mask_width as u64) * (p.mask_height as u64);
        if (p.mask.len() as u64) < mask_len {
            return false;
        }
        if !p.secondary_dabs.is_empty() && p.secondary_dabs.len() != dabs.len() {
            return false;
        }
        // A pattern stamp takes the direct path, like erase and alpha lock: multipass has no tile. What
        // is already queued lands first, so submission order holds (set_stamp_mode does the same).
        if pattern.is_some() {
            self.mp_drain();
        }
        if self.mp_on() && self.stamp_mode == STAMP_OVER && pattern.is_none() {
            return self.mp_submit_masked(dabs, color_argb, hardness, p, ids);
        }
        let r8 = wgpu::TextureFormat::R8Unorm;
        let mask = &p.mask[..mask_len as usize];
        Self::ensure_tex_id(
            &self.device,
            &self.queue,
            &mut self.mask_tex,
            "tip mask",
            p.mask_width,
            p.mask_height,
            r8,
            mask,
            ids[0],
        );
        let grain = p
            .grain
            .filter(|(g, w, h)| *w > 0 && *h > 0 && g.len() >= (*w * *h) as usize);
        let white = [255u8];
        let (grain_data, gw, gh) = match grain {
            Some((g, w, h)) => (&g[..(w * h) as usize], w, h),
            None => (&white[..], 1, 1),
        };
        Self::ensure_tex_id(
            &self.device,
            &self.queue,
            &mut self.grain_tex,
            "grain",
            gw,
            gh,
            r8,
            grain_data,
            if grain.is_some() { ids[1] } else { 0 },
        );
        if let Some(t) = pattern.as_ref() {
            let n = (t.width as usize) * (t.height as usize) * 4;
            Self::ensure_tex(
                &self.device,
                &self.queue,
                &mut self.pattern_tex,
                "pattern",
                t.width,
                t.height,
                wgpu::TextureFormat::Rgba8Unorm,
                &t.rgba[..n],
            );
        }
        let secondary = if p.secondary_dabs.is_empty() {
            None
        } else {
            p.secondary_mask
                .filter(|(m, w, h)| *w > 0 && *h > 0 && m.len() >= (*w * *h) as usize)
        };
        let (smask, sw, sh) = match secondary {
            Some((m, w, h)) => (&m[..(w * h) as usize], w, h),
            None => (&white[..], 1, 1),
        };
        Self::ensure_tex_id(
            &self.device,
            &self.queue,
            &mut self.secondary_mask_tex,
            "secondary mask",
            sw,
            sh,
            r8,
            smask,
            if secondary.is_some() { ids[2] } else { 0 },
        );

        let dab_bytes: &[u8] = bytemuck::cast_slice(dabs);
        self.dab_buffer.ensure(&self.device, dab_bytes.len() as u64);
        self.queue
            .write_buffer(&self.dab_buffer.buffer, 0, dab_bytes);
        let dummy = [GpuSecondaryDab::zeroed()];
        let secondary_dabs: &[GpuSecondaryDab] = if secondary.is_some() {
            p.secondary_dabs
        } else {
            &dummy
        };
        let secondary_bytes: &[u8] = bytemuck::cast_slice(secondary_dabs);
        self.secondary_buffer
            .ensure(&self.device, secondary_bytes.len() as u64);
        self.queue
            .write_buffer(&self.secondary_buffer.buffer, 0, secondary_bytes);
        let xforms = dab_xforms(
            dabs,
            if secondary.is_some() {
                p.secondary_dabs
            } else {
                &[]
            },
        );
        let xform_bytes: &[u8] = bytemuck::cast_slice(&xforms);
        self.xform_buffer
            .ensure(&self.device, xform_bytes.len() as u64);
        self.queue
            .write_buffer(&self.xform_buffer.buffer, 0, xform_bytes);

        let r = dab_region(dabs, self.width, self.height);
        let mut encoder = self.device.create_command_encoder(&Default::default());
        if !r.is_empty() {
            let [cr, cg, cb, ca] = argb_to_rgba_f(color_argb);
            let s = p.substrate;
            let pc = MaskedUniform {
                dab_count: dabs.len() as u32,
                hardness,
                color_r: cr,
                color_g: cg,
                color_b: cb,
                base_alpha: ca,
                origin_x: r.x,
                origin_y: r.y,
                grain_canvas_locked: if p.grain_canvas_locked { 1.0 } else { 0.0 },
                grain_scale: if grain.is_some() { p.grain_scale } else { 1.0 },
                grain_phase_x: if grain.is_some() {
                    p.grain_phase_x
                } else {
                    0.0
                },
                grain_phase_y: if grain.is_some() {
                    p.grain_phase_y
                } else {
                    0.0
                },
                has_secondary: if secondary.is_some() { 1.0 } else { 0.0 },
                has_substrate: if s.enabled { 1.0 } else { 0.0 },
                has_paint_height: if s.has_paint_height { 1.0 } else { 0.0 },
                substrate_base_height: s.base_height.clamp(0.0, 1.0),
                substrate_height_scale: s.height_scale.clamp(0.0, 1.0),
                substrate_texture_scale: s.texture_scale.max(0.05),
                substrate_offset_x: s.texture_offset_x,
                substrate_offset_y: s.texture_offset_y,
                layer_width: self.width,
                layer_height: self.height,
                mode: self.stamp_mode,
                _pad1: 0,
                has_pattern: if pattern.is_some() { 1.0 } else { 0.0 },
                pattern_canvas_locked: pattern
                    .as_ref()
                    .map_or(0.0, |t| t.canvas_locked as u32 as f32),
                pattern_scale: pattern.as_ref().map_or(1.0, |t| t.scale.max(0.05)),
                pattern_phase_x: pattern.as_ref().map_or(0.0, |t| t.phase_x),
                pattern_phase_y: pattern.as_ref().map_or(0.0, |t| t.phase_y),
                pattern_tint: pattern.as_ref().map_or(0.0, |t| t.tint.clamp(0.0, 1.0)),
                _pad2: 0,
                _pad3: 0,
            };
            self.queue
                .write_buffer(&self.masked_uniform, 0, bytemuck::bytes_of(&pc));
            let bind = self.device.create_bind_group(&wgpu::BindGroupDescriptor {
                label: Some("stamp masked"),
                layout: &self.masked_layout,
                entries: &[
                    wgpu::BindGroupEntry {
                        binding: 0,
                        resource: self.dab_buffer.buffer.as_entire_binding(),
                    },
                    wgpu::BindGroupEntry {
                        binding: 1,
                        resource: self.layer.as_entire_binding(),
                    },
                    wgpu::BindGroupEntry {
                        binding: 2,
                        resource: tv(&self.mask_tex),
                    },
                    wgpu::BindGroupEntry {
                        binding: 3,
                        resource: tv(&self.grain_tex),
                    },
                    wgpu::BindGroupEntry {
                        binding: 4,
                        resource: tv(&self.secondary_mask_tex),
                    },
                    wgpu::BindGroupEntry {
                        binding: 5,
                        resource: self.secondary_buffer.buffer.as_entire_binding(),
                    },
                    wgpu::BindGroupEntry {
                        binding: 6,
                        resource: tv(&self.substrate_tex),
                    },
                    wgpu::BindGroupEntry {
                        binding: 7,
                        resource: tv(&self.paint_height_tex),
                    },
                    wgpu::BindGroupEntry {
                        binding: 8,
                        resource: self.masked_uniform.as_entire_binding(),
                    },
                    wgpu::BindGroupEntry {
                        binding: 9,
                        resource: wgpu::BindingResource::Sampler(&self.linear_clamp),
                    },
                    wgpu::BindGroupEntry {
                        binding: 10,
                        resource: wgpu::BindingResource::Sampler(&self.nearest_repeat),
                    },
                    wgpu::BindGroupEntry {
                        binding: 11,
                        resource: self.xform_buffer.buffer.as_entire_binding(),
                    },
                    wgpu::BindGroupEntry {
                        binding: 12,
                        resource: tv(&self.pattern_tex),
                    },
                ],
            });
            let timed = self.reserve_timing(PassKind::Stamp);
            {
                let mut pass = encoder.begin_compute_pass(&self.pass_descriptor(timed));
                pass.set_pipeline(&self.masked_pipeline);
                pass.set_bind_group(0, &bind, &[]);
                pass.dispatch_workgroups(
                    (r.w as u32).div_ceil(self.stamp_tile),
                    (r.h as u32).div_ceil(self.stamp_tile),
                    1,
                );
            }
        }
        self.queue.submit([encoder.finish()]);
        let footprint = self.dispatch_footprint(r);
        self.note_write(footprint);
        // A non-OVER composite (erase, alpha lock, ...) bypasses multipass and writes the layer
        // directly, but with multipass on, readback and direct display show `display`, not the
        // layer: without this the erase stayed invisible until the stroke's commit.
        self.mp_synced(footprint);
        self.ok()
    }

    /// The persisted pipeline cache to compile into (pcache.rs), if any.
    pub(super) fn pipeline_cache(&self) -> Option<&wgpu::PipelineCache> {
        self.pcache.as_ref().map(|c| &c.cache)
    }

    /// Writes newly compiled pipelines to the disk cache (after creating pipelines).
    pub(super) fn save_pipeline_cache(&mut self) {
        if let Some(c) = self.pcache.as_mut() {
            c.save();
        }
    }

    /// Names the images of the next [`Engine::stamp_masked_dabs`] call: `(tip mask, grain,
    /// secondary mask)` content ids, 0 = unnamed (hashed, as always). A non-zero id is the
    /// caller's promise that it always names the same bytes, so when the engine already holds that
    /// id it skips hashing and uploading the image. Applies to the next masked call only.
    pub fn set_masked_content_ids(&mut self, mask: u64, grain: u64, secondary: u64) {
        self.masked_ids = [mask, grain, secondary];
    }

    /// Fills the silhouette of the next [`Engine::stamp_masked_dabs`] call with `pattern` (the
    /// texture-fill brush); `None` clears it. Applies to that call only, like
    /// [`Engine::set_masked_content_ids`]. An unusable tile (empty, or fewer than w x h x 4 bytes)
    /// is dropped and the stamp paints its stroke colour.
    pub fn set_stamp_pattern(&mut self, pattern: Option<PatternParams>) {
        self.pending_pattern = pattern;
    }

    /// `StampEngine::colorSmudge`: the ordered Color Smudge plan (Smear / Dulling, optional pigment
    /// mixing, finite reservoir pickup, Sample Merged). Needs at least two dabs, like the C++
    /// engines: the first dab only seeds the carrier.
    #[allow(clippy::too_many_arguments)]
    pub fn color_smudge(
        &mut self,
        dabs: &[ColorSmudgeDab],
        mode: i32,
        radius_px: f32,
        feathering: f32,
        smear_alpha: bool,
        paint_color_argb: u32,
        dilution: f32,
        sample_source: Option<(&[u8], i32, i32)>,
    ) -> bool {
        if dabs.len() < 2 {
            return false;
        }
        // Multipass: Color Smudge reads the layer it writes, so everything queued lands first and
        // the smudge runs at full quality right away (it has no draft yet; see multipass.rs).
        self.mp_drain();
        // A supplied but unusable Sample-Merged source (empty, short, or not the layer's size) fails
        // the call; silently smudging from the active layer instead would paint the wrong colours.
        if let Some((s, w, h)) = sample_source {
            let need = (w as i64)
                .checked_mul(h as i64)
                .and_then(|n| n.checked_mul(4));
            let ok = w > 0
                && h > 0
                && w == self.width
                && h == self.height
                && need.is_some_and(|n| s.len() as i64 >= n);
            if !ok {
                return false;
            }
        }
        let has_sample_merged = sample_source.is_some();
        if let Some((src, w, h)) = sample_source {
            Self::ensure_tex(
                &self.device,
                &self.queue,
                &mut self.sample_source_tex,
                "sample source",
                w as u32,
                h as u32,
                wgpu::TextureFormat::Rgba8Unorm,
                &src[..(w * h * 4) as usize],
            );
        }

        let base_mode = mode & 1; // 0 = Smear, 1 = Dulling
        let pigment_mixing = mode >= 2;
        let reservoir_enabled = dabs[0].pickup_rate > 0.0;
        let radius = 1.max(radius_px as i32);
        let diameter = radius * 2 + 1;
        let carrier_bytes = ((diameter as u64 * diameter as u64) + 64) * 16;
        self.carrier.ensure(&self.device, carrier_bytes);

        let soft = 0.25 + feathering.clamp(0.0, 1.0) * 0.7;
        let [paint_r, paint_g, paint_b, paint_a] = argb_to_rgba_f(paint_color_argb);
        let brush_groups = (diameter as u32).div_ceil(SMUDGE_TILE);
        let (width, height) = (self.width, self.height);
        // Persistent wetness ([`Engine::set_smudge_wetness`]): the wet simulation's field and tiles.
        let wet = self.smudge_wet.then(|| self.wet_smudge_binding()).flatten();
        let (wet_flags, wet_n, wet_tile, wet_cols) = wet.as_ref().map_or((0, 0, 1, 1), |w| {
            (
                1 | (u32::from(w.use_coverage) << 1) | (u32::from(base_mode == 1) << 2),
                w.n,
                w.tile,
                w.cols,
            )
        });
        let make = |phase: i32, d: &ColorSmudgeDab| SmudgeUniform {
            phase,
            center_x: d.x as i32,
            center_y: d.y as i32,
            radius,
            sample_radius: 1.max((radius_px * d.smudge_radius).round() as i32),
            smear_alpha: smear_alpha as i32,
            origin_x: 0,
            origin_y: 0,
            soft,
            smudge_rate: d.smudge_rate.clamp(0.0, 1.0),
            color_rate: d.color_rate.clamp(0.0, 1.0),
            opacity: d.opacity.clamp(0.0, 1.0),
            paint_r,
            paint_g,
            paint_b,
            paint_a,
            dilution: dilution.clamp(0.0, 1.0),
            has_sample_merged: (if has_sample_merged { 1.0 } else { 0.0 })
                + (if pigment_mixing { 2.0 } else { 0.0 }),
            reservoir_enabled: if reservoir_enabled { 1.0 } else { 0.0 },
            base_color_rate: d.base_color_rate,
            charge_decay_rate: d.charge_decay_rate.max(0.0),
            pickup_rate: d.pickup_rate.clamp(0.0, 1.0),
            color_rate_multiplier: d.color_rate_multiplier.max(0.0),
            distance_delta_px: d.distance_delta_px.max(0.0),
            layer_width: width,
            layer_height: height,
            wet_flags,
            wet_n,
            wet_tile,
            wet_cols,
            _pad0: 0,
            _pad1: 0,
        };

        // Same ordered plan as GlesStampEngine::runColorSmudgePlan.
        let mut plan: Vec<(SmudgeUniform, u32)> = Vec::new();
        if reservoir_enabled {
            plan.push((make(4, &dabs[0]), 1));
        }
        if base_mode == 0 {
            plan.push((make(0, &dabs[0]), brush_groups));
            for d in &dabs[1..] {
                if reservoir_enabled {
                    plan.push((make(5, d), 1));
                    plan.push((make(7, d), 1));
                }
                if wet.is_some() {
                    plan.push((make(8, d), 1));
                }
                plan.push((make(1, d), brush_groups));
                if reservoir_enabled {
                    plan.push((make(6, d), 1));
                }
            }
        } else {
            for d in &dabs[1..] {
                if reservoir_enabled {
                    plan.push((make(5, d), 1));
                }
                if wet.is_some() {
                    plan.push((make(8, d), 1));
                }
                plan.push((make(2, d), 1));
                plan.push((make(3, d), brush_groups));
                if reservoir_enabled {
                    plan.push((make(6, d), 1));
                }
            }
        }

        let stride = self.uniform_align;
        let mut staged = vec![0u8; plan.len() * stride as usize];
        for (i, (pc, _)) in plan.iter().enumerate() {
            let at = i * stride as usize;
            staged[at..at + std::mem::size_of::<SmudgeUniform>()]
                .copy_from_slice(bytemuck::bytes_of(pc));
        }
        self.smudge_uniforms
            .ensure(&self.device, staged.len() as u64);
        self.queue
            .write_buffer(&self.smudge_uniforms.buffer, 0, &staged);

        let bind = self.device.create_bind_group(&wgpu::BindGroupDescriptor {
            label: Some("color smudge"),
            layout: &self.smudge_layout,
            entries: &[
                wgpu::BindGroupEntry {
                    binding: 0,
                    resource: self.layer.as_entire_binding(),
                },
                wgpu::BindGroupEntry {
                    binding: 1,
                    resource: self.carrier.buffer.as_entire_binding(),
                },
                wgpu::BindGroupEntry {
                    binding: 2,
                    resource: wgpu::BindingResource::TextureView(&self.sample_source_tex.view),
                },
                wgpu::BindGroupEntry {
                    binding: 3,
                    resource: wgpu::BindingResource::Buffer(wgpu::BufferBinding {
                        buffer: &self.smudge_uniforms.buffer,
                        offset: 0,
                        size: wgpu::BufferSize::new(std::mem::size_of::<SmudgeUniform>() as u64),
                    }),
                },
                wgpu::BindGroupEntry {
                    binding: 4,
                    resource: wet
                        .as_ref()
                        .map_or(&self.smudge_wet_placeholder[0], |w| &w.fields)
                        .as_entire_binding(),
                },
                wgpu::BindGroupEntry {
                    binding: 5,
                    resource: wet
                        .as_ref()
                        .map_or(&self.smudge_wet_placeholder[1], |w| &w.ctl)
                        .as_entire_binding(),
                },
                wgpu::BindGroupEntry {
                    binding: 6,
                    resource: wet
                        .as_ref()
                        .map_or(&self.smudge_wet_placeholder[2], |w| &w.coverage)
                        .as_entire_binding(),
                },
            ],
        });
        let timed = self.reserve_timing(PassKind::Smudge);
        let mut encoder = self.device.create_command_encoder(&Default::default());
        {
            // One dispatch per phase; wgpu synchronizes storage writes between dispatches.
            let mut pass = encoder.begin_compute_pass(&self.pass_descriptor(timed));
            pass.set_pipeline(&self.smudge_pipeline);
            for (i, (_, groups)) in plan.iter().enumerate() {
                pass.set_bind_group(0, &bind, &[(i as u64 * stride) as u32]);
                pass.dispatch_workgroups(*groups, *groups, 1);
            }
        }
        self.queue.submit([encoder.finish()]);
        self.note_write(Rect::new(0, 0, self.width, self.height));
        if self.mp_on() {
            let reach = radius + 2;
            let (mut x0, mut y0, mut x1, mut y1) = (i32::MAX, i32::MAX, i32::MIN, i32::MIN);
            for d in dabs {
                x0 = x0.min(d.x as i32 - reach);
                y0 = y0.min(d.y as i32 - reach);
                x1 = x1.max(d.x as i32 + reach + 1);
                y1 = y1.max(d.y as i32 + reach + 1);
            }
            self.mp_synced(Rect::new(x0, y0, x1 - x0, y1 - y0));
        }
        self.ok()
    }

    pub fn color_smudge_benchmark_info(&self) -> BenchmarkInfo {
        BenchmarkInfo {
            vendor_id: self.adapter_info.vendor,
            device_id: self.adapter_info.device,
            selected_tile_size: SMUDGE_TILE,
            nanos8: 0,
            nanos16: 0,
        }
    }

    /// `StampEngine::readback`: copies the rectangle dirtied since the previous readback into
    /// `out` (width*height*4 bytes, premultiplied RGBA8) and leaves every other byte untouched,
    /// exactly like the C++ engines -- callers keep one buffer per stroke and it stays current.
    pub fn readback(&mut self, out: &mut [u8]) -> bool {
        self.readback_rect(out).is_some()
    }

    /// [`Engine::readback`] that also reports the rectangle it wrote, `(x, y, w, h)` (all zero
    /// when nothing was dirty). Only that rectangle crosses from the GPU: a narrow rectangle is
    /// copied row by row into a compact staging area rather than as whole layer rows, so a frame
    /// of dabs costs its own extent, not the layer's width. `None` on failure.
    pub fn readback_rect(&mut self, out: &mut [u8]) -> Option<(i32, i32, i32, i32)> {
        if out.len() < self.layer_bytes() as usize {
            return None;
        }
        if self.mp_on() {
            return self.mp_readback_rect(out);
        }
        let r = self.dirty.clamp(self.width, self.height);
        if r.is_empty() {
            self.dirty = Rect::default();
            return self.ok().then_some((0, 0, 0, 0));
        }
        let stride = self.width as usize * 4;
        let src = self.layer.clone();
        if !self.read_region_into(
            &src,
            r,
            out,
            stride,
            (r.y as usize * stride) + r.x as usize * 4,
        ) {
            return None;
        }
        self.dirty = Rect::default();
        self.ok().then_some((r.x, r.y, r.w, r.h))
    }

    /// The rectangle a [`Engine::readback`] would copy now, `(x, y, w, h)`; zeros when clean.
    pub fn dirty_rect(&self) -> (i32, i32, i32, i32) {
        // With multipass on, `dirty` is the displayed image's changed rectangle; same meaning.
        let r = self.dirty.clamp(self.width, self.height);
        (r.x, r.y, r.w, r.h)
    }

    /// Reads an explicit rectangle of the layer into `out`, tightly packed (`w*4` bytes per row),
    /// regardless of the dirty rectangle, which it leaves alone. False when the rectangle is not
    /// inside the layer or `out` is too small.
    pub fn read_region(&mut self, x: i32, y: i32, w: i32, h: i32, out: &mut [u8]) -> bool {
        let r = Rect::new(x, y, w, h);
        if r.is_empty() || r.clamp(self.width, self.height) != r || out.len() < (w * h * 4) as usize
        {
            return false;
        }
        // Reads the layer itself, so queued multipass work must land first.
        self.mp_drain();
        let src = self.layer.clone();
        self.read_region_into(&src, r, out, w as usize * 4, 0) && self.ok()
    }

    /// Copies `r` (inside the layer) to `out`, row `i` landing at `base + i*out_stride`.
    fn read_region_into(
        &mut self,
        src: &wgpu::Buffer,
        r: Rect,
        out: &mut [u8],
        out_stride: usize,
        base: usize,
    ) -> bool {
        let row_bytes = self.width as u64 * 4;
        let rect_row = r.w as u64 * 4;
        let timed = if self.timer.as_ref().is_some_and(|t| t.inside_encoders) {
            self.reserve_timing(PassKind::Readback)
        } else {
            None
        };
        let mut encoder = self.device.create_command_encoder(&Default::default());
        if let (Some(begin), Some(timer)) = (timed, self.timer.as_ref()) {
            encoder.write_timestamp(timer.query_set(), begin);
        }
        // Whole rows are one copy; a rectangle narrower than half the layer is copied per row
        // into a compact block so the transfer (and the mapping) is only as wide as the dabs.
        let full_rows = r.w as u64 * 2 >= self.width as u64;
        let (src_stride, length) = if full_rows {
            encoder.copy_buffer_to_buffer(
                src,
                r.y as u64 * row_bytes,
                &self.staging,
                0,
                r.h as u64 * row_bytes,
            );
            (row_bytes, r.h as u64 * row_bytes)
        } else {
            for row in 0..r.h as u64 {
                encoder.copy_buffer_to_buffer(
                    src,
                    (r.y as u64 + row) * row_bytes + r.x as u64 * 4,
                    &self.staging,
                    row * rect_row,
                    rect_row,
                );
            }
            (rect_row, r.h as u64 * rect_row)
        };
        if let (Some(begin), Some(timer)) = (timed, self.timer.as_ref()) {
            encoder.write_timestamp(timer.query_set(), begin + 1);
        }
        self.queue.submit([encoder.finish()]);
        let copy_out = |mapped: &[u8]| {
            let col = if full_rows { r.x as usize * 4 } else { 0 };
            let copy = rect_row as usize;
            for row in 0..r.h as usize {
                let src = row * src_stride as usize + col;
                let dst = base + row * out_stride;
                out[dst..dst + copy].copy_from_slice(&mapped[src..src + copy]);
            }
        };
        let stalled = std::mem::take(&mut self.simulated_stall);
        let device = &self.device;
        let staging = &self.staging;
        self.watched_wait(true, |budget| {
            if stalled {
                map_read_with(
                    device,
                    staging,
                    0..length,
                    |_| Err(wgpu::PollError::Timeout),
                    copy_out,
                )
            } else {
                map_read_within(
                    device,
                    staging,
                    0..length,
                    budget,
                    |d| {
                        d.poll(wgpu::PollType::Wait {
                            submission_index: None,
                            timeout: Some(budget),
                        })
                    },
                    copy_out,
                )
            }
        })
    }

    /// Makes the next readback behave as if the GPU never finished (for tests: a software rasteriser runs the work
    /// inside `submit`, so a real stall cannot be staged). That readback times out and fails the engine.
    pub fn simulate_readback_stall(&mut self) {
        self.simulated_stall = true;
    }

    /// Waits for the submitted work with the readback bound (the multipass frame timers, which cover real compute). A
    /// GPU that does not finish in time stalls the engine for this stroke, as a timed-out readback does.
    pub(crate) fn wait_gpu(&self) {
        self.gpu_wait_flagged(true);
    }

    /// [`Engine::wait_gpu`] with the caller saying whether the wait covers dispatched work (a chunk-less final pass
    /// submits nothing).
    pub(crate) fn wait_gpu_if(&self, real_work: bool) {
        self.gpu_wait_flagged(real_work);
    }

    /// [`Engine::wait_gpu`] for a wait on an EMPTY submission (the submit-overhead probe): it says nothing about the
    /// cold pipeline compile still to come, so it must not end the first-use allowance.
    pub(crate) fn wait_gpu_trivial(&self) {
        self.gpu_wait_flagged(false);
    }

    fn gpu_wait_flagged(&self, real_work: bool) {
        self.watched_wait(real_work, |budget| {
            if wait_bounded(&self.device, budget) {
                Ok(())
            } else {
                Err(ReadFailure::TimedOut)
            }
        });
    }

    /// Every bounded wait of this engine goes through here (see [`gpu_wait::watched`]): the watch's current budget
    /// in, the outcome (slow, timed out, ok) recorded, and a timeout stalls the rest of this stroke only.
    /// `real_work`: the wait covers dispatched work. Ends the first-use allowance: the real readbacks (engine, wet,
    /// direct offscreen), the multipass draft / refine / compose timer waits (they follow real dispatches), and the
    /// final-pass wait when a chunk was submitted. Does not: the empty-submission overhead probe and a chunk-less
    /// final pass.
    pub(crate) fn watched_wait(
        &self,
        real_work: bool,
        run: impl FnOnce(Duration) -> Result<(), ReadFailure>,
    ) -> bool {
        watched(&self.readback_watch, &SystemClock::start(), real_work, run)
    }

    /// Whole-layer readback regardless of the dirty rectangle (tests, desktop display refresh).
    pub fn read_all(&mut self) -> Option<Vec<u8>> {
        let mut out = vec![0u8; self.layer_bytes() as usize];
        if self.mp_on() {
            // The layer itself, after everything queued has landed.
            let (w, h) = (self.width, self.height);
            return self.read_region(0, 0, w, h, &mut out).then_some(out);
        }
        self.mark_fully_dirty();
        if self.readback(&mut out) {
            Some(out)
        } else {
            None
        }
    }

    // ---- Resident layers (see resident.rs) -------------------------------------------------

    /// Every dispatch/upload that changes the active layer goes through here: grows the readback
    /// rectangle and, for a resident layer, taints it for this bind session.
    fn note_write(&mut self, r: Rect) {
        self.dirty = self.dirty.union(r);
        self.stroke_written = self.stroke_written.union(r);
        if let Some(key) = self.active_key {
            let session = self.session;
            let (width, height) = (self.width, self.height);
            if let Some(e) = self.residents.get_mut(key) {
                if e.tag != Tag::Invalid {
                    e.tag = Tag::Tainted(session);
                }
                e.touched = e.touched.union(r).clamp(width, height);
            }
        }
    }

    /// Every pixel a stamp dispatch over `r` can store: whole 16x16 workgroups from `r`'s origin,
    /// clamped to the layer. The shaders bound-check against the layer, not `r`, and a masked tip's
    /// rotated rectangle reaches past the radius-sized `r` into that padding, so tracking only `r`
    /// would let a rectangle readback (or a resident refresh) miss real writes.
    fn dispatch_footprint(&self, r: Rect) -> Rect {
        if r.is_empty() {
            return r;
        }
        let tile = self.stamp_tile as i32;
        let w = (r.w + tile - 1) / tile * tile;
        let h = (r.h + tile - 1) / tile * tile;
        Rect::new(r.x, r.y, w, h).clamp(self.width, self.height)
    }

    /// Back to the anonymous scratch layer (`upload()`/`clear()`); resident layers stay put.
    fn detach(&mut self) {
        if self.active_key.take().is_some() {
            self.layer = self.scratch.clone();
        }
    }

    fn activate(&mut self, key: u64) -> u64 {
        let session = self.next_session;
        self.next_session += 1;
        self.residents.touch(key);
        let e = self
            .residents
            .get_mut(key)
            .expect("activate: key is resident");
        e.session = session;
        e.touched = Rect::default();
        self.layer = e.buffer.clone();
        self.active_key = Some(key);
        self.session = session;
        // A new stroke: fresh strokeMax state, and the caller's readback buffer already holds the
        // layer (it is the CPU layer the generation names), so nothing is dirty yet.
        self.stroke_state_dirty = true;
        self.stroke_written = Rect::default();
        self.dirty = Rect::default();
        session
    }

    /// Starts a stroke on the resident copy of layer `key`, if the engine holds it at content
    /// generation `generation`. Returns the bind session (> 0) on a hit; 0 on a miss, in which case
    /// the caller uploads with [`Engine::upload_layer`]. Nothing is uploaded or read back: the
    /// first dab of the stroke costs only its own dispatch and rectangle.
    pub fn bind_layer(&mut self, key: u64, generation: u64) -> u64 {
        match self.residents.get(key) {
            Some(e) if e.tag == Tag::Valid(generation) => {
                self.mp_session_ending();
                let session = self.activate(key);
                self.mp_session_started();
                if self.doc_take_shadow(key, session) {
                    session
                } else {
                    0
                }
            }
            _ => 0,
        }
    }

    /// Uploads `rgba` (a full layer image) as layer `key` at `generation`, making it resident
    /// (evicting least-recently-used layers over the budget) and starting a stroke on it, like
    /// [`Engine::bind_layer`]. The caller's readback buffer must already hold these pixels: the
    /// dirty rectangle starts empty. Returns the bind session, 0 on failure.
    pub fn upload_layer(&mut self, key: u64, generation: u64, rgba: &[u8]) -> u64 {
        let bytes = self.layer_bytes();
        if rgba.len() < bytes as usize {
            return 0;
        }
        self.mp_session_ending();
        if self.residents.get(key).is_none() {
            let buffer = self.device.create_buffer(&wgpu::BufferDescriptor {
                label: Some("resident layer"),
                size: bytes,
                usage: wgpu::BufferUsages::STORAGE
                    | wgpu::BufferUsages::COPY_DST
                    | wgpu::BufferUsages::COPY_SRC,
                mapped_at_creation: false,
            });
            // The previous active layer's stroke is over once another layer is uploaded, so only
            // the new key is protected from eviction.
            let evicted = self
                .residents
                .insert(key, buffer, bytes, Tag::Invalid, None);
            if self
                .active_key
                .is_some_and(|k| self.residents.get(k).is_none())
            {
                self.detach();
            }
            drop(evicted);
        }
        let buffer = self.residents.get(key).expect("inserted").buffer.clone();
        self.queue.write_buffer(&buffer, 0, &rgba[..bytes as usize]);
        self.residents.get_mut(key).expect("inserted").tag = Tag::Valid(generation);
        if !self.ok() {
            self.residents.remove(key);
            self.detach();
            self.mp_session_started();
            return 0;
        }
        let session = self.activate(key);
        self.mp_session_started();
        if self.doc_take_shadow(key, session) {
            session
        } else {
            0
        }
    }

    /// The stroke that bound `key` in session `session` is committed and the GPU copy *is* the
    /// committed layer (the desktop canvas commits its GPU frame): retags it as `generation`
    /// without any upload. False (and nothing changes) if the layer was rebound, invalidated or
    /// evicted since -- the next bind then misses and uploads, which is always correct.
    pub fn commit_layer(&mut self, key: u64, session: u64, generation: u64) -> bool {
        // The GPU copy is about to become the committed layer: queued work must land first.
        if self.active_key == Some(key) {
            self.mp_drain();
        }
        match self.residents.get_mut(key) {
            Some(e) if e.session == session && session != 0 && e.tag != Tag::Invalid => {
                e.tag = Tag::Valid(generation);
                e.touched = Rect::default();
                true
            }
            _ => false,
        }
    }

    /// The stroke that bound `key` in session `session` was committed by the CPU (Android's
    /// authoritative commit), whose pixels are `rgba` (a full layer image). Re-uploads only what can
    /// differ -- the rows the stroke painted on the GPU plus `extra` (what the CPU commit changed
    /// relative to the layer the stroke started from) -- and retags the copy as `generation`.
    /// Everything outside that union already equals both. False (nothing changes) under the same
    /// conditions as [`Engine::commit_layer`].
    pub fn refresh_layer(
        &mut self,
        key: u64,
        session: u64,
        generation: u64,
        rgba: &[u8],
        extra: (i32, i32, i32, i32),
    ) -> bool {
        if rgba.len() < self.layer_bytes() as usize {
            return false;
        }
        // Multipass: the CPU commit supersedes queued refinement of this stroke. It is dropped, not
        // drained (nothing waits for it), and its footprint joins the re-uploaded rectangle.
        let accepted = self
            .residents
            .get(key)
            .is_some_and(|e| e.session == session && session != 0 && e.tag != Tag::Invalid);
        let dropped = if accepted && self.active_key == Some(key) {
            self.mp_discard_pending()
        } else {
            Rect::default()
        };
        let (width, height) = (self.width, self.height);
        let Some(e) = self.residents.get_mut(key) else {
            return false;
        };
        e.touched = e.touched.union(dropped).clamp(width, height);
        if e.session != session || session == 0 || e.tag == Tag::Invalid {
            return false;
        }
        let r = e
            .touched
            .union(Rect::new(extra.0, extra.1, extra.2, extra.3))
            .clamp(width, height);
        let buffer = e.buffer.clone();
        if !r.is_empty() {
            let row_bytes = width as usize * 4;
            if r.w * 2 >= width {
                let (start, end) = (r.y as usize * row_bytes, (r.y + r.h) as usize * row_bytes);
                self.queue
                    .write_buffer(&buffer, start as u64, &rgba[start..end]);
            } else {
                for row in r.y..r.y + r.h {
                    let start = row as usize * row_bytes + r.x as usize * 4;
                    let end = start + r.w as usize * 4;
                    self.queue
                        .write_buffer(&buffer, start as u64, &rgba[start..end]);
                }
            }
        }
        let e = self.residents.get_mut(key).expect("checked above");
        e.tag = Tag::Valid(generation);
        e.touched = Rect::default();
        self.ok()
    }

    /// The CPU layer `key` changed outside the engine: forget the resident copy (or, if it is the
    /// active layer, mark it so no bind can match it). True if the engine held it.
    pub fn invalidate_layer(&mut self, key: u64) -> bool {
        // Document mode: a layer is canonical, not a cache; only doc_layer_drop removes it.
        if self.doc_mode {
            return false;
        }
        if self.active_key == Some(key) {
            self.mp_discard_pending();
            if let Some(e) = self.residents.get_mut(key) {
                e.tag = Tag::Invalid;
                return true;
            }
            return false;
        }
        self.residents.remove(key).is_some()
    }

    /// Forgets every resident layer (memory pressure, document switch).
    pub fn invalidate_all_layers(&mut self) {
        // Document mode: a layer is canonical, not a cache; only doc_layer_drop removes it.
        if self.doc_mode {
            return;
        }
        if self.active_key.is_some() {
            self.mp_discard_pending();
        }
        let evicted = self.residents.invalidate_all(self.active_key);
        drop(evicted);
    }

    /// Sets the resident-layer memory budget in bytes and evicts down to it (the active layer is
    /// kept even if it alone exceeds the budget).
    pub fn set_resident_budget(&mut self, bytes: u64) {
        // Document mode: layers are canonical; memory policy belongs to the caller.
        if self.doc_mode {
            return;
        }
        let evicted = self.residents.set_budget(bytes, self.active_key);
        drop(evicted);
    }

    /// `(resident layer count, bytes they hold)`.
    pub fn resident_stats(&self) -> (usize, u64) {
        (self.residents.len(), self.residents.total_bytes())
    }

    /// The generation `key` is resident at, if its copy is currently valid (tests, diagnostics).
    pub fn resident_generation(&self, key: u64) -> Option<u64> {
        match self.residents.get(key)?.tag {
            Tag::Valid(g) => Some(g),
            _ => None,
        }
    }
}
