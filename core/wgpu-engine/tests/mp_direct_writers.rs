//! Direct layer writers under multipass: the display (what `readback` shows) must follow the layer
//! (`read_all`) after retouch, selection confinement, shadow restore and bound doc-layer writes.
//! Also: a non-finite retouch dab paints nothing. Skipped per backend when no adapter exists.

mod common;

use graffux_wgpu::wgpu::Backends;
use graffux_wgpu::{Engine, MultipassConfig, Retouch, RETOUCH_CLONE};

const W: i32 = 96;
const H: i32 = 96;
const N: usize = (W * H) as usize;

fn engines() -> Vec<(&'static str, Engine)> {
    let mut out = Vec::new();
    for (name, b) in [("vulkan", Backends::VULKAN), ("gl", Backends::GL)] {
        match Engine::with_backends(W, H, b) {
            Some(mut e) => {
                assert!(e.set_multipass(MultipassConfig {
                    enabled: true,
                    draft_scale: 2,
                    ..MultipassConfig::default()
                }));
                out.push((name, e));
            }
            None => common::no_adapter(name),
        }
    }
    out
}

fn gradient(shift: usize) -> Vec<u8> {
    (0..N)
        .flat_map(|i| {
            let v = (((i % W as usize) + shift) * 2 % 256) as u8;
            [v, v, v, 255]
        })
        .collect()
}

/// A host's display copy: `readback` fills only the dirty rectangle, so the buffer persists.
struct Shown(Vec<u8>);

impl Shown {
    /// Primes the display with the engine's current contents.
    fn new(e: &mut Engine) -> Self {
        let mut s = Shown(vec![0u8; N * 4]);
        s.pull(e);
        s
    }
    fn pull(&mut self, e: &mut Engine) {
        assert!(e.readback(&mut self.0));
    }
}

fn assert_synced(name: &str, what: &str, e: &mut Engine, shown: &mut Shown) {
    let layer = e.read_all().unwrap();
    shown.pull(e);
    let display = &shown.0;
    let diff = layer.iter().zip(display).filter(|(a, b)| a != b).count();
    assert_eq!(
        diff, 0,
        "[{name}] {what}: display differs from layer in {diff} bytes"
    );
}

fn clone_tool() -> Retouch {
    Retouch {
        kind: RETOUCH_CLONE,
        factor: 4,
        amount: 1.0,
        offset: (20.0, 0.0),
        wrap: false,
        wrap_frame: (0, 0, 0, 0),
    }
}

#[test]
fn retouch_resyncs_the_display() {
    for (name, mut e) in engines() {
        assert!(e.upload(&gradient(0)));
        let mut sh = Shown::new(&mut e);
        assert!(e.take_stroke_shadow());
        assert!(e.retouch(clone_tool(), &[[30.0, 30.0, 6.0, 1.0]]));
        assert_synced(name, "retouch", &mut e, &mut sh);
    }
}

#[test]
fn retouch_ignores_non_finite_dabs() {
    for (name, mut e) in engines() {
        let run = |e: &mut Engine, dabs: &[[f32; 4]]| {
            assert!(e.upload(&gradient(0)));
            assert!(e.take_stroke_shadow());
            assert!(e.retouch(clone_tool(), dabs));
            e.read_all().unwrap()
        };
        let finite = [30.0, 30.0, 6.0, 1.0];
        let clean = run(&mut e, &[finite]);
        for bad in [
            [f32::NAN, 30.0, 6.0, 1.0],
            [30.0, 30.0, 6.0, f32::NAN],
            [30.0, f32::INFINITY, 6.0, 1.0],
        ] {
            assert_eq!(run(&mut e, &[finite, bad]), clean, "[{name}] {bad:?}");
        }
    }
}

#[test]
fn confine_and_restore_resync_the_display() {
    for (name, mut e) in engines() {
        assert!(e.upload(&gradient(0)));
        assert!(e.set_selection(&vec![0u8; N]));
        assert!(e.take_stroke_shadow());
        assert!(e.upload_rows(&gradient(50), 0, H));
        let mut sh = Shown::new(&mut e);
        assert!(e.confine_stroke(0, 0, W, H, false));
        assert_synced(name, "confine_stroke", &mut e, &mut sh);
        assert!(e.upload_rows(&gradient(50), 0, H));
        sh.pull(&mut e);
        assert!(e.restore_stroke_shadow());
        assert_synced(name, "restore_stroke_shadow", &mut e, &mut sh);
    }
}

#[test]
fn bound_doc_layer_writes_resync_the_display() {
    for (name, mut e) in engines() {
        assert!(e.doc_open());
        e.doc_layer_put(1, &gradient(0));
        assert!(e.doc_layer_bind(1) > 0);
        let mut sh = Shown::new(&mut e);
        e.doc_layer_put(1, &gradient(50));
        assert_synced(name, "doc_layer_put", &mut e, &mut sh);
        e.doc_layer_write(1, 8, 8, 16, 16, &vec![255u8; 16 * 16 * 4]);
        assert_synced(name, "doc_layer_write", &mut e, &mut sh);
        e.doc_layer_put(2, &gradient(90));
        e.doc_layer_copy(2, 1);
        assert_synced(name, "doc_layer_copy", &mut e, &mut sh);
        e.doc_layer_clear(1);
        assert_synced(name, "doc_layer_clear", &mut e, &mut sh);
    }
}
