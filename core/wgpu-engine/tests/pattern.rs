//! The texture-fill brush (`Engine::set_stamp_pattern`): a tile fills the silhouette of a masked
//! stamp. Checked against a CPU reference for the tile lookup, the silhouette, tint, the
//! canvas-locked vs per-dab anchoring, and that a pattern applies to one call only. Runs once per
//! backend with an adapter.

mod common;

use graffux_wgpu::wgpu::Backends;
use graffux_wgpu::{Engine, GpuDab, MaskedParams, PatternParams, SubstrateParams};

const W: i32 = 48;
const H: i32 = 32;
const N: usize = (W * H) as usize;

fn engines() -> Vec<(&'static str, Engine)> {
    let mut out = Vec::new();
    for (name, b) in [("vulkan", Backends::VULKAN), ("gl", Backends::GL)] {
        match Engine::with_backends(W, H, b) {
            Some(e) => out.push((name, e)),
            None => common::no_adapter(name),
        }
    }
    out
}

fn params<'a>(mask: &'a [u8], m: u32) -> MaskedParams<'a> {
    MaskedParams {
        mask,
        mask_width: m,
        mask_height: m,
        grain: None,
        grain_canvas_locked: false,
        grain_scale: 1.0,
        grain_phase_x: 0.0,
        grain_phase_y: 0.0,
        secondary_dabs: &[],
        secondary_mask: None,
        substrate: SubstrateParams::default(),
    }
}

fn dab(x: f32, y: f32) -> GpuDab {
    GpuDab::legacy(x, y, 8.0, 1.0, 0.0)
}

/// 2x2: red, green / blue, clear.
fn tile() -> Vec<u8> {
    vec![
        255, 0, 0, 255, 0, 255, 0, 255, //
        0, 0, 255, 255, 0, 0, 0, 0,
    ]
}

fn pattern(rgba: Vec<u8>, w: u32, h: u32, locked: bool, tint: f32) -> PatternParams {
    PatternParams {
        rgba,
        width: w,
        height: h,
        scale: 1.0,
        phase_x: 0.0,
        phase_y: 0.0,
        canvas_locked: locked,
        tint,
    }
}

fn clear(e: &mut Engine) {
    assert!(e.upload(&vec![0u8; N * 4]));
}

fn px(img: &[u8], x: i32, y: i32) -> [u8; 4] {
    let i = ((y * W + x) * 4) as usize;
    [img[i], img[i + 1], img[i + 2], img[i + 3]]
}

#[test]
fn canvas_locked_tile_matches_the_cpu_lookup_and_stays_inside_the_tip() {
    let mask = vec![255u8; 16 * 16];
    for (name, mut e) in engines() {
        clear(&mut e);
        e.set_stamp_pattern(Some(pattern(tile(), 2, 2, true, 0.0)));
        assert!(e.stamp_masked_dabs(&[dab(20.0, 16.0)], 0xFF808080, 0.0, &params(&mask, 16)));
        let out = e.read_all().unwrap();
        let t = tile();
        for y in 0..H {
            for x in 0..W {
                let inside =
                    (x as f32 + 0.5 - 20.0).abs() <= 8.0 && (y as f32 + 0.5 - 16.0).abs() <= 8.0;
                let want = if inside {
                    let c = ((y % 2) * 2 + (x % 2)) as usize * 4;
                    [t[c], t[c + 1], t[c + 2], t[c + 3]]
                } else {
                    [0, 0, 0, 0]
                };
                assert_eq!(px(&out, x, y), want, "[{name}] pixel ({x},{y})");
            }
        }
    }
}

#[test]
fn the_pattern_is_consumed_by_one_call() {
    let mask = vec![255u8; 16 * 16];
    for (name, mut e) in engines() {
        clear(&mut e);
        e.set_stamp_pattern(Some(pattern(tile(), 2, 2, true, 0.0)));
        assert!(e.stamp_masked_dabs(&[dab(12.0, 16.0)], 0xFF808080, 0.0, &params(&mask, 16)));
        assert!(e.stamp_masked_dabs(&[dab(36.0, 16.0)], 0xFF808080, 0.0, &params(&mask, 16)));
        let out = e.read_all().unwrap();
        assert_eq!(
            px(&out, 36, 16),
            [128, 128, 128, 255],
            "[{name}] second call is the plain stroke colour"
        );
        assert_ne!(
            px(&out, 12, 16),
            [128, 128, 128, 255],
            "[{name}] first call is patterned"
        );
    }
}

#[test]
fn tint_multiplies_the_stroke_colour_into_the_tile() {
    let mask = vec![255u8; 16 * 16];
    let white = vec![255u8; 4];
    for (name, mut e) in engines() {
        clear(&mut e);
        // White tile, tint 1: the stroke colour exactly. Tint 0: white.
        e.set_stamp_pattern(Some(pattern(white.clone(), 1, 1, true, 1.0)));
        assert!(e.stamp_masked_dabs(&[dab(12.0, 16.0)], 0xFF336699, 0.0, &params(&mask, 16)));
        e.set_stamp_pattern(Some(pattern(white.clone(), 1, 1, true, 0.0)));
        assert!(e.stamp_masked_dabs(&[dab(36.0, 16.0)], 0xFF336699, 0.0, &params(&mask, 16)));
        let out = e.read_all().unwrap();
        assert_eq!(px(&out, 12, 16), [0x33, 0x66, 0x99, 255], "[{name}] tint 1");
        assert_eq!(px(&out, 36, 16), [255, 255, 255, 255], "[{name}] tint 0");
    }
}

#[test]
fn the_tile_alpha_and_tip_coverage_multiply_so_the_tile_follows_the_silhouette() {
    // A soft round tip: the plain stroke's alpha is the silhouette.
    const M: u32 = 16;
    let mask: Vec<u8> = (0..M * M)
        .map(|i| {
            let (x, y) = ((i % M) as f32 - 7.5, (i / M) as f32 - 7.5);
            (255.0 * (1.0 - (x * x + y * y).sqrt() / 10.0).clamp(0.0, 1.0)) as u8
        })
        .collect();
    for (name, mut e) in engines() {
        clear(&mut e);
        assert!(e.stamp_masked_dabs(&[dab(20.0, 16.0)], 0xFFFFFFFF, 0.0, &params(&mask, M)));
        let plain = e.read_all().unwrap();
        assert!(
            (0..N).any(|i| plain[i * 4 + 3] > 20 && plain[i * 4 + 3] < 235),
            "[{name}] soft edge"
        );

        clear(&mut e);
        // Half-transparent white tile: alpha = coverage x 0.5.
        e.set_stamp_pattern(Some(pattern(vec![255, 255, 255, 128], 1, 1, true, 0.0)));
        assert!(e.stamp_masked_dabs(&[dab(20.0, 16.0)], 0xFFFFFFFF, 0.0, &params(&mask, M)));
        let tiled = e.read_all().unwrap();
        let mut worst = 0i32;
        for i in 0..N {
            let want = (plain[i * 4 + 3] as f32 * 128.0 / 255.0).round() as i32;
            worst = worst.max((tiled[i * 4 + 3] as i32 - want).abs());
        }
        assert!(worst <= 2, "[{name}] alpha off by {worst}");
    }
}

#[test]
fn locked_tiles_continue_across_dabs_and_unlocked_tiles_travel_with_each_dab() {
    let mask = vec![255u8; 16 * 16];
    // A tile wider than the shift so the two readings differ: 4 texels, one distinct colour each.
    let strip: Vec<u8> = (0..4u8).flat_map(|i| [60 * (i + 1), 0, 0, 255]).collect();
    for (name, mut e) in engines() {
        // Locked: two dabs 17 px apart (odd against a 4-texel period) paint the same pixel the same
        // colour as a single dab would, i.e. the tile belongs to the layer.
        clear(&mut e);
        e.set_stamp_pattern(Some(pattern(strip.clone(), 4, 1, true, 0.0)));
        assert!(e.stamp_masked_dabs(&[dab(14.0, 16.0)], 0xFF000000, 0.0, &params(&mask, 16)));
        let one = e.read_all().unwrap();
        clear(&mut e);
        e.set_stamp_pattern(Some(pattern(strip.clone(), 4, 1, true, 0.0)));
        assert!(e.stamp_masked_dabs(
            &[dab(14.0, 16.0), dab(31.0, 16.0)],
            0xFF000000,
            0.0,
            &params(&mask, 16)
        ));
        let two = e.read_all().unwrap();
        for x in 8..20 {
            assert_eq!(px(&one, x, 16), px(&two, x, 16), "[{name}] locked, x={x}");
        }
        assert_eq!(
            px(&two, 25, 16)[0],
            60 * ((25 % 4) as u8 + 1),
            "[{name}] locked tile index at x=25"
        );

        // Unlocked: the patch under each dab is the same, wherever the dab is.
        clear(&mut e);
        e.set_stamp_pattern(Some(pattern(strip.clone(), 4, 1, false, 0.0)));
        assert!(e.stamp_masked_dabs(
            &[dab(14.0, 16.0), dab(31.0, 16.0)],
            0xFF000000,
            0.0,
            &params(&mask, 16)
        ));
        let out = e.read_all().unwrap();
        for dx in -6..=6 {
            assert_eq!(
                px(&out, 14 + dx, 16),
                px(&out, 31 + dx, 16),
                "[{name}] unlocked patch differs at dx={dx}"
            );
        }
    }
}

#[test]
fn an_unusable_tile_is_ignored() {
    let mask = vec![255u8; 16 * 16];
    for (name, mut e) in engines() {
        clear(&mut e);
        // 2x2 declared, 4 bytes given.
        e.set_stamp_pattern(Some(pattern(vec![255, 0, 0, 255], 2, 2, true, 0.0)));
        assert!(e.stamp_masked_dabs(&[dab(20.0, 16.0)], 0xFF808080, 0.0, &params(&mask, 16)));
        let out = e.read_all().unwrap();
        assert_eq!(px(&out, 20, 16), [128, 128, 128, 255], "[{name}]");
    }
}

/// With multipass on, a plain masked stamp queued before a patterned one must not land after it:
/// the layer is the same as with multipass off.
#[test]
fn a_pattern_stamp_keeps_submission_order_under_multipass() {
    use graffux_wgpu::MultipassConfig;
    let mask = vec![255u8; 16 * 16];
    let red = vec![255u8, 0, 0, 255];
    for (name, backend) in [("vulkan", Backends::VULKAN)] {
        let run = |mp: bool| {
            let mut e = Engine::with_backends(W, H, backend).expect("adapter");
            if mp {
                assert!(e.set_multipass(MultipassConfig {
                    enabled: true,
                    draft_scale: 2,
                    ..MultipassConfig::default()
                }));
            }
            assert!(e.upload(&vec![0u8; N * 4]));
            assert!(e.stamp_masked_dabs(&[dab(20.0, 16.0)], 0xFFFFFFFF, 0.0, &params(&mask, 16)));
            e.set_stamp_pattern(Some(pattern(red.clone(), 1, 1, true, 0.0)));
            assert!(e.stamp_masked_dabs(&[dab(24.0, 16.0)], 0xFF000000, 0.0, &params(&mask, 16)));
            assert!(e.flush() || !mp);
            e.read_all().unwrap()
        };
        if Engine::with_backends(W, H, backend).is_none() {
            common::no_adapter(name);
            continue;
        }
        let off = run(false);
        let on = run(true);
        assert_eq!(px(&off, 24, 16), [255, 0, 0, 255], "[{name}] off: pattern over plain");
        assert_eq!(px(&on, 24, 16), px(&off, 24, 16), "[{name}] on matches off at the overlap");
        assert!(on == off, "[{name}] layer differs with multipass on");
    }
}
