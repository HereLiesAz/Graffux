"""A damaged session file must cost its bad tail only, not the run.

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

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from strokemodel.data import read_file  # noqa: E402


def member(obj: dict) -> bytes:
    return gzip.compress((json.dumps(obj) + "\n").encode())


def stroke(n: int, extra: dict | None = None) -> dict:
    t = list(range(n))
    return {"type": "stroke", "samples": {"t": t, "x": t, "y": t, "p": [1.0] * n}, **(extra or {})}


class DataRobustness(unittest.TestCase):
    def write(self, *members: bytes, cut: int = 0) -> Path:
        path = Path(tempfile.mkdtemp()) / "s.jsonl.gz"
        blob = b"".join(members)
        path.write_bytes(blob[:-cut] if cut else blob)
        return path

    def test_truncated_final_member_keeps_earlier_strokes(self):
        path = self.write(member({"type": "session", "schema": 4}), member(stroke(5)), member(stroke(5)), cut=12)
        with warnings.catch_warnings(record=True) as caught:
            warnings.simplefilter("always")
            strokes = read_file(path)
        self.assertGreaterEqual(len(strokes), 1)
        self.assertTrue(any("truncated" in str(w.message) for w in caught))

    def test_strokes_and_pointers_without_samples_are_dropped(self):
        empty = {"samples": {"t": []}}
        path = self.write(
            member({"type": "session", "schema": 4}),
            member({"type": "stroke", "samples": {"t": []}}),
            member(stroke(5, {"pointers": [empty]})),
        )
        strokes = read_file(path)
        self.assertEqual(len(strokes), 1)
        self.assertEqual(strokes[0].record["pointers"], [])


if __name__ == "__main__":
    unittest.main()
