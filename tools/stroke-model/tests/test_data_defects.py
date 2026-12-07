"""Regression tests for the slice 8 audit: a flipped byte in a gzip member, a stroke missing a
column, and the linear baseline being fitted on horizons that do not exist.

  cd tools/stroke-model && python -m unittest discover -s tests -v
"""
from __future__ import annotations

import gzip
import json
import sys
import tempfile
import unittest
import warnings
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from strokemodel.data import HORIZONS, Stroke, read_file, stroke_examples  # noqa: E402
import train  # noqa: E402

COLUMNS = ("x", "y", "pressure", "touchMajor", "touchMinor", "orientation", "tilt", "size")


def member(obj: dict) -> bytes:
    return gzip.compress((json.dumps(obj) + "\n").encode())


def full_stroke(n: int = 30, drop: str | None = None) -> dict:
    t = [i * 8_000_000 for i in range(n)]
    samples = {"t": t, **{c: [float(i) for i in range(n)] for c in COLUMNS if c != drop}}
    return {"type": "stroke", "samples": samples}


class CorruptMember(unittest.TestCase):
    def test_flipped_byte_inside_deflate_stream_costs_only_the_tail(self):
        head = [member({"type": "session", "schema": 4}), member(full_stroke())]
        bad = bytearray(gzip.compress(("x" * 4000 + "\n").encode() * 1))
        for i in range(14, 17):
            bad[i] ^= 0xFF
        path = Path(tempfile.mkdtemp()) / "s.jsonl.gz"
        path.write_bytes(b"".join(head) + bytes(bad))
        with warnings.catch_warnings(record=True) as caught:
            warnings.simplefilter("always")
            strokes = read_file(path)  # must not raise zlib.error
        self.assertEqual(len(strokes), 1)
        self.assertTrue(any("damaged" in str(w.message) for w in caught))


class MissingColumn(unittest.TestCase):
    def test_stroke_lacking_a_column_is_skipped_not_fatal(self):
        session = {"schema": 4}
        good = Stroke(session, full_stroke())
        bad = Stroke(session, full_stroke(drop="pressure"))
        self.assertGreater(len(list(stroke_examples(good))), 0)
        self.assertEqual(list(stroke_examples(bad)), [])
        self.assertGreater(len(train.build_arrays([bad, good])[0]), 0)


class LinearBaselineMask(unittest.TestCase):
    def test_missing_horizons_are_not_fitted_as_zero_movement(self):
        rng = np.random.default_rng(0)
        n, feat = 64, 5
        H = rng.normal(size=(n, feat, 1)).astype(np.float32)
        S = np.zeros((n, 0), np.float32)
        C = np.zeros((n, 0), np.float32)
        X = train.flat(H, S, C)
        Y = np.zeros((n, HORIZONS, 2))
        Y[:, :, 0] = 3.0  # every real target is +3 in x
        M = np.ones((n, HORIZONS))
        M[: n // 2, -1] = 0.0  # half the examples have no last horizon; their target is 0.0
        W = train.fit_linear((H, S, C, Y, M))
        pred = X @ W
        self.assertAlmostEqual(float(pred[:, 2 * (HORIZONS - 1)].mean()), 3.0, places=4)


if __name__ == "__main__":
    unittest.main()
