//! A layer's growable world-space extent (spec/infinite-workspace.md). Pure integer maths, no GPU:
//! the engine asks [`Extent::grown_to_cover`] what storage a painted region needs and then
//! reallocates to it.

use crate::resident::Rect;

/// Pixels a layer grows by at a time unless the caller says otherwise, so a slow pan does not
/// reallocate on every dab.
pub const DEFAULT_GROWTH_STEP: i32 = 256;

/// The world-space rectangle a layer has storage for: `[x, x + w) x [y, y + h)`.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Extent {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
}

/// Rounds `v` down to a multiple of `step`.
fn floor_to(v: i64, step: i64) -> i64 {
    v.div_euclid(step) * step
}

/// Rounds `v` up to a multiple of `step`.
fn ceil_to(v: i64, step: i64) -> i64 {
    -floor_to(-v, step)
}

impl Extent {
    /// The extent of a fixed-size layer: origin `(0, 0)`.
    pub fn sized(w: i32, h: i32) -> Extent {
        Extent { x: 0, y: 0, w, h }
    }

    pub fn as_rect(self) -> Rect {
        Rect::new(self.x, self.y, self.w, self.h)
    }

    /// Whether the (non-empty) world rectangle `r` lies wholly inside this extent.
    pub fn contains(self, r: Rect) -> bool {
        r.x >= self.x
            && r.y >= self.y
            && i64::from(r.x) + i64::from(r.w) <= i64::from(self.x) + i64::from(self.w)
            && i64::from(r.y) + i64::from(r.h) <= i64::from(self.y) + i64::from(self.h)
    }

    /// The extent after growing to cover `r` (world space). Only the sides `r` crosses move, and
    /// each moves outward to a multiple of `step` (`step <= 1` means exactly to `r`). Unchanged
    /// when `r` is empty or already covered. `None` when the result would be wider or taller than
    /// `max_dimension`, or would not fit `i32`: the caller then keeps clamping, as before.
    pub fn grown_to_cover(self, r: Rect, step: i32, max_dimension: i32) -> Option<Extent> {
        if r.is_empty() || self.contains(r) {
            return Some(self);
        }
        let step = i64::from(step.max(1));
        let side = |lo: i32, hi: i64, cur_lo: i32, cur_hi: i64| {
            let new_lo = if lo < cur_lo {
                floor_to(lo.into(), step)
            } else {
                cur_lo.into()
            };
            let new_hi = if hi > cur_hi {
                ceil_to(hi, step)
            } else {
                cur_hi
            };
            (new_lo, new_hi)
        };
        let (x0, x1) = side(
            r.x,
            i64::from(r.x) + i64::from(r.w),
            self.x,
            i64::from(self.x) + i64::from(self.w),
        );
        let (y0, y1) = side(
            r.y,
            i64::from(r.y) + i64::from(r.h),
            self.y,
            i64::from(self.y) + i64::from(self.h),
        );
        let (w, h) = (x1 - x0, y1 - y0);
        let cap = i64::from(max_dimension);
        if w > cap || h > cap {
            return None;
        }
        Some(Extent {
            x: i32::try_from(x0).ok()?,
            y: i32::try_from(y0).ok()?,
            w: i32::try_from(w).ok()?,
            h: i32::try_from(h).ok()?,
        })
    }

    /// World rectangle to local space (`world - origin`).
    pub fn to_local(self, r: Rect) -> Rect {
        Rect::new(r.x - self.x, r.y - self.y, r.w, r.h)
    }

    /// Local rectangle to world space (`local + origin`).
    pub fn to_world(self, r: Rect) -> Rect {
        Rect::new(r.x + self.x, r.y + self.y, r.w, r.h)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const BIG: i32 = 1 << 16;

    #[test]
    fn covered_or_empty_regions_leave_the_extent_alone() {
        let e = Extent::sized(100, 80);
        assert_eq!(
            e.grown_to_cover(Rect::new(10, 10, 20, 20), 64, BIG),
            Some(e)
        );
        assert_eq!(e.grown_to_cover(Rect::new(0, 0, 100, 80), 64, BIG), Some(e));
        assert_eq!(
            e.grown_to_cover(Rect::new(500, 500, 0, 9), 64, BIG),
            Some(e)
        );
    }

    #[test]
    fn growing_right_and_down_keeps_the_origin() {
        let e = Extent::sized(100, 80);
        let g = e
            .grown_to_cover(Rect::new(90, 70, 30, 30), 64, BIG)
            .unwrap();
        assert_eq!(
            g,
            Extent {
                x: 0,
                y: 0,
                w: 128,
                h: 128
            }
        );
    }

    #[test]
    fn growing_left_and_up_moves_the_origin_by_whole_steps() {
        let e = Extent::sized(100, 80);
        let g = e
            .grown_to_cover(Rect::new(-5, -70, 10, 10), 64, BIG)
            .unwrap();
        assert_eq!(
            g,
            Extent {
                x: -64,
                y: -128,
                w: 164,
                h: 208
            }
        );
        assert!(g.contains(Rect::new(-5, -70, 10, 10)));
        assert!(g.contains(e.as_rect()));
    }

    #[test]
    fn a_step_of_one_or_less_grows_exactly() {
        let e = Extent::sized(10, 10);
        let g = e.grown_to_cover(Rect::new(-3, 4, 20, 2), 0, BIG).unwrap();
        assert_eq!(
            g,
            Extent {
                x: -3,
                y: 0,
                w: 17 + 3,
                h: 10
            }
        );
    }

    #[test]
    fn the_cap_and_i32_overflow_refuse_growth() {
        let e = Extent::sized(100, 80);
        assert_eq!(e.grown_to_cover(Rect::new(0, 0, 5000, 10), 64, 4096), None);
        assert_eq!(
            e.grown_to_cover(Rect::new(i32::MAX - 10, 0, 10, 10), 64, i32::MAX),
            None
        );
    }

    #[test]
    fn local_and_world_round_trip() {
        let e = Extent {
            x: -64,
            y: 32,
            w: 10,
            h: 10,
        };
        let r = Rect::new(-60, 40, 4, 4);
        assert_eq!(e.to_local(r), Rect::new(4, 8, 4, 4));
        assert_eq!(e.to_world(e.to_local(r)), r);
    }
}
