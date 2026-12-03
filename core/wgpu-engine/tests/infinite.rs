//! Grow-on-paint (spec/infinite-workspace.md): painting beyond the initial extent grows storage
//! instead of clamping, existing pixels keep their world position, and a fixed-size engine that
//! never asks to grow behaves exactly as before. Runs once per backend with an adapter.

mod common;

use graffux_wgpu::resident::Rect;
use graffux_wgpu::wgpu::Backends;
use graffux_wgpu::{Engine, GpuDab, SubstrateParams};

const W: i32 = 40;
const H: i32 = 32;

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

fn dab(x: f32, y: f32) -> GpuDab {
    let mut d = GpuDab::legacy(x, y, 6.0, 1.0, 0.0);
    d.resolved = 0.0;
    d
}

fn stamp(e: &mut Engine, dabs: &[GpuDab], stroke_max: bool) {
    assert!(e.stamp_dabs(
        dabs,
        0xFFFF_FFFF,
        1.0,
        false,
        SubstrateParams::default(),
        stroke_max
    ));
}

fn alpha(e: &mut Engine, world_x: i32, world_y: i32) -> u8 {
    let (ox, oy) = e.origin();
    let (w, pixels) = (e.width(), e.read_all().expect("readback"));
    pixels[(((world_y - oy) * w + (world_x - ox)) * 4 + 3) as usize]
}

#[test]
fn a_fixed_size_engine_still_clamps_and_never_moves() {
    for (name, mut e) in engines() {
        assert!(e.upload(&vec![0u8; (W * H * 4) as usize]), "{name}");
        stamp(&mut e, &[dab(W as f32 + 20.0, 5.0)], false);
        assert_eq!(
            (e.width(), e.height(), e.origin()),
            (W, H, (0, 0)),
            "{name}"
        );
        assert!(
            e.read_all().unwrap().iter().all(|b| *b == 0),
            "{name}: off-layer dab painted"
        );
    }
}

#[test]
fn painting_beyond_the_extent_grows_instead_of_clamping() {
    for (name, mut e) in engines() {
        assert!(e.upload(&vec![0u8; (W * H * 4) as usize]));
        let mut dabs = [dab(20.0, 16.0)];
        assert!(e.localize_dabs(&mut dabs), "{name}");
        stamp(&mut e, &dabs, false);
        assert_eq!(
            e.extent().as_rect(),
            Rect::new(0, 0, W, H),
            "{name}: inside dab must not grow"
        );
        let before = alpha(&mut e, 20, 16);
        assert!(before > 200, "{name}");

        let mut far = [dab(-30.0, 90.0)];
        assert!(e.localize_dabs(&mut far), "{name}");
        stamp(&mut e, &far, false);
        let x = e.extent();
        assert!(
            x.x <= -37 && x.y == 0 && x.w >= W + 37 && x.h >= 97,
            "{name}: {x:?}"
        );
        assert!(x.as_rect().w * x.as_rect().h > W * H);
        assert!(alpha(&mut e, -30, 90) > 200, "{name}: grown dab missing");
        assert_eq!(alpha(&mut e, 20, 16), before, "{name}: old pixel moved");
        assert_eq!(alpha(&mut e, 0, 0), 0, "{name}: new area not transparent");
    }
}

#[test]
fn growth_mid_stroke_keeps_the_stroke_max_state() {
    for (name, mut e) in engines() {
        assert!(e.upload(&vec![0u8; (W * H * 4) as usize]));
        let mut d = dab(20.0, 16.0);
        d.alpha = 0.5;
        stamp(&mut e, &[d], true);
        let once = alpha(&mut e, 20, 16);
        assert!(e.grow_to_cover(Rect::new(-100, -100, 10, 10)), "{name}");
        let (ox, oy) = e.origin();
        let mut again = d;
        again.x -= ox as f32;
        again.y -= oy as f32;
        stamp(&mut e, &[again], true);
        assert_eq!(
            alpha(&mut e, 20, 16),
            once,
            "{name}: stroke max reset by growth"
        );
    }
}

#[test]
fn growth_refuses_while_a_subsystem_holds_layer_sized_storage() {
    for (name, mut e) in engines() {
        assert!(e.doc_open());
        assert!(!e.grow_to_cover(Rect::new(-50, 0, 10, 10)), "{name}");
        assert_eq!(
            (e.width(), e.height(), e.origin()),
            (W, H, (0, 0)),
            "{name}"
        );
    }
}

#[test]
fn an_oversized_request_refuses_and_changes_nothing() {
    for (name, mut e) in engines() {
        assert!(
            !e.grow_to_cover(Rect::new(0, 0, i32::MAX / 2, 10)),
            "{name}"
        );
        assert!(!e.grow_to_cover(Rect::new(0, 0, 0, 0)), "{name}");
        assert_eq!((e.width(), e.height()), (W, H), "{name}");
    }
}
