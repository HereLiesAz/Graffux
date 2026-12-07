// WGSL port of the retired GLSL stamp_masked.comp (deleted; this WGSL is now the only implementation) -- identical math. The
// layer is a packed-RGBA8 storage buffer and the push constants are a uniform buffer, exactly as in
// the GLES port (see stamp.wgsl's header). GLSL's texture() in a compute shader samples level 0, so
// it maps to textureSampleLevel(..., 0.0) with the same filter/wrap state the C++ engines bind:
// tip + secondary masks LINEAR/CLAMP, grain NEAREST/REPEAT.

struct Dab {
    geometry: vec4<f32>, // x, y, radius, alpha
    paint0: vec4<f32>,   // angleDeg, colorR, colorG, colorB
    paint1: vec4<f32>,   // colorA, flow, resolved, tipRatio
    material: vec4<f32>, // contactDepth, reservoirLoad, depositionRate, substrateResponse
};

// Per-dab constants computed once on the CPU (engine.rs DabXform), not per dab per pixel here.
struct DabXform {
    rot: vec4<f32>,    // cos, sin of -angle (tip), then the same for the secondary tip
    bounds: vec4<f32>, // minX, minY, maxX, maxY: a box around the rotated tip, slack included
};

struct SecondaryDab {
    geometry: vec4<f32>, // x, y, radius, tipRatio
    paint: vec4<f32>,    // alpha, angleDeg, flowMultiplier, keepInside (>0.5 = DST_IN, else DST_OUT)
};

struct Params {
    dab_count: u32,
    hardness: f32, // unused -- the mask encodes the tip's falloff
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
    mode: u32, // Engine::set_stamp_mode: 0 over, 1 erase, 2 alpha lock (SRC_ATOP)
    _pad1: u32,
    has_pattern: f32,            // Engine::set_stamp_pattern: a tile fills the stroke's silhouette
    pattern_canvas_locked: f32,  // 1 = tile fixed to the layer, 0 = fixed to (and turning with) each dab
    pattern_scale: f32,          // canvas pixels per tile texel
    pattern_phase_x: f32,        // tile offset, texels
    pattern_phase_y: f32,
    pattern_tint: f32,           // 0 = tile colours, 1 = tile x stroke colour
    _pad2: u32,
    _pad3: u32,
};

@group(0) @binding(0) var<storage, read> dabs: array<Dab>;
@group(0) @binding(1) var<storage, read_write> layer_px: array<u32>;
@group(0) @binding(2) var tip_mask: texture_2d<f32>;
@group(0) @binding(3) var grain_tex: texture_2d<f32>;
@group(0) @binding(4) var secondary_mask: texture_2d<f32>;
@group(0) @binding(5) var<storage, read> secondary_dabs: array<SecondaryDab>;
@group(0) @binding(6) var substrate_tex: texture_2d<f32>;
@group(0) @binding(7) var paint_height_tex: texture_2d<f32>;
@group(0) @binding(8) var<uniform> pc: Params;
@group(0) @binding(9) var linear_clamp: sampler;
@group(0) @binding(10) var nearest_repeat: sampler;
@group(0) @binding(11) var<storage, read> xforms: array<DabXform>;
@group(0) @binding(12) var pattern_tex: texture_2d<f32>; // straight RGBA8; read only when has_pattern

fn layer_load(p: vec2<i32>) -> vec4<f32> {
    return unpack4x8unorm(layer_px[p.y * pc.layer_width + p.x]);
}

fn layer_store(p: vec2<i32>, c: vec4<f32>) {
    layer_px[p.y * pc.layer_width + p.x] = pack4x8unorm(c);
}

// The GLSL's ((c % s) + s) % s, with only non-negative operands. A remainder with a negative
// operand is undefined in GLSL, and naga's GL backend passes `%` straight through: on Mesa llvmpipe
// that put negative texture offsets on the wrong substrate texel (a 38-level diff against the
// GLES engine in tools/stamp-engine-diff). Same result as the original wherever it is defined.
fn wrap(c: i32, s: i32) -> i32 {
    if (c >= 0) { return c % s; }
    return s - 1 - ((-c - 1) % s);
}

fn substrate_deposition(d: Dab, canvas_point: vec2<f32>) -> f32 {
    if (pc.has_substrate <= 0.5) { return 1.0; }
    let size = vec2<i32>(textureDimensions(substrate_tex, 0));
    if (size.x <= 0 || size.y <= 0) { return 1.0; }
    let scale = max(pc.substrate_texture_scale, 0.05);
    var cell = vec2<i32>(floor(canvas_point / scale + vec2<f32>(pc.substrate_offset_x, pc.substrate_offset_y)));
    cell.x = wrap(cell.x, size.x);
    cell.y = wrap(cell.y, size.y);
    let tooth = textureLoad(substrate_tex, cell, 0).r;
    let substrate_height = clamp(
        clamp(pc.substrate_base_height, 0.0, 1.0) + tooth * clamp(pc.substrate_height_scale, 0.0, 1.0),
        0.0, 1.0);
    var local_paint_height = 0.0;
    if (pc.has_paint_height > 0.5) {
        let paint_size = vec2<i32>(textureDimensions(paint_height_tex, 0));
        let paint_pixel = vec2<i32>(floor(canvas_point));
        if (paint_pixel.x >= 0 && paint_pixel.y >= 0 && paint_pixel.x < paint_size.x && paint_pixel.y < paint_size.y) {
            local_paint_height = max(textureLoad(paint_height_tex, paint_pixel, 0).r, 0.0);
        }
    }
    let barrier = clamp(substrate_height - local_paint_height, 0.0, 1.0);
    let contact_depth = clamp(d.material.x, 0.0, 1.0);
    let response = clamp(d.material.w, 0.0, 1.0);
    let penetrates = select(0.0, 1.0, contact_depth >= barrier);
    let gate = clamp((1.0 - response) + penetrates * response, 0.0, 1.0);
    return clamp(d.material.y, 0.0, 1.0) * clamp(d.material.z, 0.0, 1.0) * gate;
}

// The tile's texel (straight RGBA) under a dab pixel. Nearest with wrap, so a tile repeats with no
// seam and a canvas-locked tile is the same texel for every dab that covers the pixel.
fn pattern_sample(canvas_point: vec2<f32>, dab_local: vec2<f32>) -> vec4<f32> {
    let size = vec2<i32>(textureDimensions(pattern_tex, 0));
    let scale = max(pc.pattern_scale, 0.05);
    let src = select(dab_local, canvas_point, pc.pattern_canvas_locked > 0.5);
    var cell = vec2<i32>(floor(src / scale + vec2<f32>(pc.pattern_phase_x, pc.pattern_phase_y)));
    cell.x = wrap(cell.x, size.x);
    cell.y = wrap(cell.y, size.y);
    return textureLoad(pattern_tex, cell, 0);
}

// Workgroup edge, set per GPU family by the host (EngineOptions::stamp_tile; 8 or 16). The math
// never reads it: each invocation is one pixel, so the tile size changes scheduling, not output.
override STAMP_TILE: u32 = 16u;

@compute @workgroup_size(STAMP_TILE, STAMP_TILE)
fn main(@builtin(global_invocation_id) gid: vec3<u32>) {
    let pixel = vec2<i32>(gid.xy) + vec2<i32>(pc.origin_x, pc.origin_y);
    if (pixel.x < 0 || pixel.y < 0 || pixel.x >= pc.layer_width || pixel.y >= pc.layer_height) { return; }

    var dst = layer_load(pixel);
    let p = vec2<f32>(pixel) + vec2<f32>(0.5);

    for (var i = 0u; i < pc.dab_count; i++) {
        // Cheapest test first: a pixel outside the dab's box cannot be inside its tip.
        let xf = xforms[i];
        if (p.x < xf.bounds.x || p.y < xf.bounds.y || p.x > xf.bounds.z || p.y > xf.bounds.w) { continue; }
        let d = dabs[i];
        let center = d.geometry.xy;
        let radius = max(d.geometry.z, 0.5);
        let dab_alpha = d.geometry.w;
        let tip_ratio = clamp(d.paint1.w, 0.05, 1.0);
        let half_w = radius;
        let half_h = radius * tip_ratio;

        let local = p - center;
        let ca = xf.rot.x;
        let sa = xf.rot.y;
        let rotated = vec2<f32>(local.x * ca - local.y * sa, local.x * sa + local.y * ca);
        if (abs(rotated.x) > half_w || abs(rotated.y) > half_h) { continue; }

        let uv = vec2<f32>(rotated.x / (2.0 * half_w) + 0.5, rotated.y / (2.0 * half_h) + 0.5);
        var coverage = textureSampleLevel(tip_mask, linear_clamp, uv, 0.0).r;
        if (coverage <= 0.0) { continue; }

        let grain_size = vec2<f32>(textureDimensions(grain_tex, 0));
        let grain_source = select(local, p, pc.grain_canvas_locked > 0.5);
        let grain_scale_safe = max(pc.grain_scale, 0.05);
        let grain_uv = vec2<f32>(
            (grain_source.x / grain_scale_safe + pc.grain_phase_x) / grain_size.x,
            (grain_source.y / grain_scale_safe + pc.grain_phase_y) / grain_size.y
        );
        coverage *= textureSampleLevel(grain_tex, nearest_repeat, grain_uv, 0.0).r;
        if (coverage <= 0.0) { continue; }

        if (pc.has_secondary > 0.5) {
            let sd = secondary_dabs[i];
            let s_center = sd.geometry.xy;
            let s_radius = max(sd.geometry.z, 0.5);
            let s_tip_ratio = clamp(sd.geometry.w, 0.05, 1.0);
            let s_alpha = sd.paint.x;
            let s_flow = max(sd.paint.z, 0.0);
            let s_keep_inside = sd.paint.w;

            let s_local = p - s_center;
            let sca = xf.rot.z;
            let ssa = xf.rot.w;
            let s_rotated = vec2<f32>(s_local.x * sca - s_local.y * ssa, s_local.x * ssa + s_local.y * sca);
            let s_half_w = s_radius;
            let s_half_h = s_radius * s_tip_ratio;

            var secondary_coverage = 0.0;
            if (abs(s_rotated.x) <= s_half_w && abs(s_rotated.y) <= s_half_h) {
                let s_uv = vec2<f32>(s_rotated.x / (2.0 * s_half_w) + 0.5, s_rotated.y / (2.0 * s_half_h) + 0.5);
                secondary_coverage = textureSampleLevel(secondary_mask, linear_clamp, s_uv, 0.0).r;
            }
            let secondary_factor = clamp(secondary_coverage * s_alpha * s_flow, 0.0, 1.0);
            coverage *= select(1.0 - secondary_factor, secondary_factor, s_keep_inside > 0.5);
            if (coverage <= 0.0) { continue; }
        }

        coverage *= substrate_deposition(d, p);
        if (coverage <= 0.0) { continue; }

        let has_resolved_paint = d.paint1.z >= 0.5;
        var src_rgb = select(vec3<f32>(pc.color_r, pc.color_g, pc.color_b), d.paint0.yzw, has_resolved_paint);
        let base_alpha = select(pc.base_alpha, d.paint1.x, has_resolved_paint);
        let dab_flow = select(1.0, max(d.paint1.y, 0.0), has_resolved_paint);
        // Texture fill: the tile's colour replaces (or, tinted, multiplies) the stroke's, and its
        // alpha cuts the silhouette. Off, `coverage` and `src_rgb` are untouched.
        if (pc.has_pattern > 0.5) {
            let tile = pattern_sample(p, rotated);
            src_rgb = mix(tile.rgb, tile.rgb * src_rgb, pc.pattern_tint);
            coverage *= tile.a;
        }
        let src_a = base_alpha * dab_alpha * dab_flow * coverage;
        if (src_a <= 0.0) { continue; }

        // Same composites as stamp.wgsl's round dabs, so a tipped brush erases (or paints under
        // alpha lock) exactly as its round counterpart does.
        if (pc.mode == 1u) {
            dst = dst * (1.0 - src_a);
        } else if (pc.mode == 2u) {
            dst = vec4<f32>(src_rgb * src_a * dst.a + dst.rgb * (1.0 - src_a), dst.a);
        } else {
            dst = vec4<f32>(src_rgb * src_a + dst.rgb * (1.0 - src_a), src_a + dst.a * (1.0 - src_a));
        }
        dst = round(dst * 255.0) / 255.0;
    }
    layer_store(pixel, dst);
}
