// FILE: core/wgpu-engine/include/graffux_wgpu.h
// C ABI of the Rust wgpu stamp engine (core/wgpu-engine/src/capi.rs). Record layouts are
// binary-identical to StampEngine.h's GpuDab (64 B), GpuSecondaryDab (32 B) and ColorSmudgeDab
// (44 B), so C++ passes its vectors' data() straight through.
#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef struct GfxWgpuEngine GfxWgpuEngine;

typedef struct GfxWgpuSubstrate {
    int32_t enabled;
    int32_t hasPaintHeight;
    float baseHeight;
    float heightScale;
    float textureScale;
    float textureOffsetX;
    float textureOffsetY;
} GfxWgpuSubstrate;

// backend: 0 = auto (Vulkan/Metal/DX12 first, then GL; WGPU_BACKEND overrides), 1 = Vulkan, 2 = GL.
// Returns NULL when no adapter with compute support exists.
GfxWgpuEngine* gfx_wgpu_create(int32_t width, int32_t height, int32_t backend);
// gfx_wgpu_create with per-device tuning: stampTile 8 or 16 (anything else = 16; the WGSL
// STAMP_TILE override constant), timestamps = time passes when the adapter has TIMESTAMP_QUERY.
GfxWgpuEngine* gfx_wgpu_create_tuned(int32_t width, int32_t height, int32_t backend,
                                     int32_t stampTile, bool timestamps);
// NUL-terminated key=value lines (engine, backend, renderer, vendor_id, device_id, driver,
// driver_info, api, timestamps, timestamps_copy, shader_f16, stamp_tile); returns full length.
size_t gfx_wgpu_gpu_info(GfxWgpuEngine* e, char* out, size_t capacity);
// Drains GPU pass timings as {kind, nanoseconds} pairs (kind: 0 stamp, 1 readback, 2 composite,
// 3 smudge, 4 multipass); returns pairs written. 0 without timestamp support.
size_t gfx_wgpu_take_pass_timings(GfxWgpuEngine* e, uint64_t* out, size_t capacityPairs);
void gfx_wgpu_destroy(GfxWgpuEngine* e);
int32_t gfx_wgpu_width(GfxWgpuEngine* e);
int32_t gfx_wgpu_height(GfxWgpuEngine* e);
bool gfx_wgpu_clear(GfxWgpuEngine* e);
bool gfx_wgpu_upload(GfxWgpuEngine* e, const uint8_t* rgba, size_t len);
bool gfx_wgpu_upload_substrate_height(GfxWgpuEngine* e, const uint8_t* r8, int32_t width, int32_t height);
bool gfx_wgpu_upload_paint_height(GfxWgpuEngine* e, const float* heights, int32_t width, int32_t height);
bool gfx_wgpu_stamp_dabs(GfxWgpuEngine* e, const void* dabs, size_t count, uint32_t colorArgb,
                         float hardness, bool buildUp, const GfxWgpuSubstrate* substrate,
                         bool strokeMax);
bool gfx_wgpu_stamp_masked_dabs(GfxWgpuEngine* e, const void* dabs, size_t count, uint32_t colorArgb,
                                float hardness, const uint8_t* mask, int32_t maskWidth,
                                int32_t maskHeight, const uint8_t* grain, int32_t grainWidth,
                                int32_t grainHeight, bool grainCanvasLocked, float grainScale,
                                float grainPhaseX, float grainPhaseY, const void* secondaryDabs,
                                size_t secondaryCount, const uint8_t* secondaryMask,
                                int32_t secondaryWidth, int32_t secondaryHeight,
                                const GfxWgpuSubstrate* substrate);
// Texture fill: `rgba` (straight RGBA8, width*height*4 bytes) fills the silhouette of the NEXT
// gfx_wgpu_stamp_masked_dabs call only. Null or empty clears it. See spec/texture-fill-brush.md.
bool gfx_wgpu_set_stamp_pattern(GfxWgpuEngine* e, const uint8_t* rgba, int32_t width,
                                int32_t height, float scale, float phaseX, float phaseY,
                                bool canvasLocked, float tint);
bool gfx_wgpu_color_smudge(GfxWgpuEngine* e, const void* dabs, size_t count, int32_t mode,
                           float radiusPx, float feathering, bool smearAlpha,
                           uint32_t paintColorArgb, float dilution, const uint8_t* sampleSource,
                           int32_t sampleWidth, int32_t sampleHeight);
// ids = {vendorId, deviceId, selectedTileSize}, nanos = {nanos8, nanos16}.
void gfx_wgpu_benchmark_info(GfxWgpuEngine* e, uint32_t* ids, uint64_t* nanos);
bool gfx_wgpu_readback(GfxWgpuEngine* e, uint8_t* out, size_t capacity);
size_t gfx_wgpu_adapter_description(GfxWgpuEngine* e, char* out, size_t capacity);
// Why the last gfx_wgpu_create* failed (adapters seen, limits, device error, wgpu log); returns the full length.
size_t gfx_wgpu_last_init_report(char* out, size_t capacity);

// Dirty-rect readback: gfx_wgpu_readback plus the rectangle copied, rect = {x, y, w, h} (zeros when
// nothing was dirty). Only that rectangle crosses from the GPU.
bool gfx_wgpu_readback_rect(GfxWgpuEngine* e, uint8_t* out, size_t capacity, int32_t* rect);
// An explicit rectangle, tightly packed (w*4 bytes per row); leaves the dirty rectangle alone.
bool gfx_wgpu_read_region(GfxWgpuEngine* e, int32_t x, int32_t y, int32_t w, int32_t h,
                          uint8_t* out, size_t capacity);

// Resident layers (core/wgpu-engine/src/resident.rs). A layer stays on the GPU across strokes,
// keyed by the caller's layer key and tagged with a content generation the caller makes unique
// across layers. bind/upload start a stroke on it and return a bind session (0 = miss/failure).
// After the stroke commits, commit_layer (the GPU result is the committed layer) or refresh_layer
// (the CPU committed; re-upload the stroke's rows plus rect x,y,w,h from rgba) retag it. Anything
// that changes the CPU layer otherwise must invalidate it. clear()/upload() leave resident layers
// alone and paint an anonymous layer, exactly as before.
uint64_t gfx_wgpu_bind_layer(GfxWgpuEngine* e, uint64_t key, uint64_t generation);
uint64_t gfx_wgpu_upload_layer(GfxWgpuEngine* e, uint64_t key, uint64_t generation,
                               const uint8_t* rgba, size_t len);
bool gfx_wgpu_commit_layer(GfxWgpuEngine* e, uint64_t key, uint64_t session, uint64_t generation);
bool gfx_wgpu_refresh_layer(GfxWgpuEngine* e, uint64_t key, uint64_t session, uint64_t generation,
                            const uint8_t* rgba, size_t len, int32_t x, int32_t y, int32_t w,
                            int32_t h);
bool gfx_wgpu_invalidate_layer(GfxWgpuEngine* e, uint64_t key);
void gfx_wgpu_invalidate_all_layers(GfxWgpuEngine* e);
void gfx_wgpu_set_resident_budget(GfxWgpuEngine* e, uint64_t bytes);
// out = {resident layer count, bytes held}.
void gfx_wgpu_resident_stats(GfxWgpuEngine* e, uint64_t* out);

// Multipass rendering (experimental, off by default; core/wgpu-engine/src/multipass.rs). Each stamp
// call renders a cheap draft at once and its full-quality dab later, in the time left over; the
// layer (what commits and resident layers use) stays byte-identical to multipass off.
// params = {enabled, passes, edge_fraction, transition_ms, overtake_ms, draft_scale, refine_ballast,
// frame_ms, refine_fraction, max_chunk_px}; fewer values take defaults. Off is the pre-multipass path exactly.
bool gfx_wgpu_set_multipass(GfxWgpuEngine* e, const float* params, size_t n);
// Refinement for up to budget_ms (<= 0: the rest of the frame). 1 = more to do, 0 = idle, -1 = error.
int32_t gfx_wgpu_refine(GfxWgpuEngine* e, float budget_ms);
// Lands everything queued and finishes display eases (blocks).
bool gfx_wgpu_flush(GfxWgpuEngine* e);
// Up to n diagnostics doubles (MultipassStats::to_array); returns how many were written.
size_t gfx_wgpu_multipass_stats(GfxWgpuEngine* e, double* out, size_t n);

// Direct display (core/wgpu-engine/src/direct.rs; design doc §3). The live stroke is drawn from the
// engine's GPU buffers into a wgpu surface made from the overlay SurfaceView's ANativeWindow: the
// stroke's contribution over a stroke-start snapshot (the port of live_overlay.comp), from the
// layer or, with multipass on, the multipass display (draft, then the refinement ease). No
// readback. Read-only on the layer: committed results are byte-identical with it on or off.
// Capability bits: GFX_WGPU_DIRECT_* below.
#define GFX_WGPU_DIRECT_WINDOW 1u    // built with window support (Android)
#define GFX_WGPU_DIRECT_ADAPTER 2u   // the adapter can run the present pass
#define GFX_WGPU_DIRECT_ATTACHED 4u  // a target is attached
#define GFX_WGPU_DIRECT_STROKE 8u    // a stroke is showing
#define GFX_WGPU_DIRECT_SURFACE 16u  // the target is a real swapchain
uint32_t gfx_wgpu_direct_capabilities(GfxWgpuEngine* e);
// window: ANativeWindow*, held by the caller until detach/destroy. One engine per window at a
// time. False = unsupported (format, alpha mode, adapter): keep the readback display.
bool gfx_wgpu_direct_attach(GfxWgpuEngine* e, void* window, int32_t width, int32_t height);
void gfx_wgpu_direct_detach(GfxWgpuEngine* e);
// After the layer is seeded, before the first dab: snapshot it as the base, clear the surface.
bool gfx_wgpu_direct_begin_stroke(GfxWgpuEngine* e);
// matrix: 6 floats, surface pixel -> layer pixel (m0*x + m1*y + m2, m3*x + m4*y + m5), or NULL to
// reuse the last one. newBatch: a stamp call preceded this (false: re-present the multipass ease).
// Pending multipass drafts run first; refinement never does.
bool gfx_wgpu_direct_present(GfxWgpuEngine* e, const float* matrix, bool newBatch);
// Clears the surface.
bool gfx_wgpu_direct_end_stroke(GfxWgpuEngine* e);

#ifdef __cplusplus
}
#endif
