"""Regression tests for svgpath/import_package (slice 8 audit D2, D3, D11).

  python3 -I -m unittest discover -s branding/icons -p 'test_*.py'
"""
import multiprocessing
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import import_package as ip  # noqa: E402
import svgpath  # noqa: E402


def _parse(d, q):
    try:
        q.put(("ok", svgpath.parse(d)))
    except ValueError as e:
        q.put(("err", str(e)))


class ParseTerminates(unittest.TestCase):
    def test_number_after_z_is_rejected_not_looped(self):
        q = multiprocessing.Queue()
        p = multiprocessing.Process(target=_parse, args=("M0 0L1 1Z 5", q))
        p.start()
        p.join(5)
        hung = p.is_alive()
        if hung:
            p.terminate()
        self.assertFalse(hung, "parse did not terminate")
        self.assertEqual(q.get(timeout=2)[0], "err")

    def test_valid_z_forms_still_parse(self):
        self.assertEqual(svgpath.parse("M0 0L1 1ZM2 2z"), [
            ("M", [0.0, 0.0]), ("L", [1.0, 1.0]), ("Z", []), ("M", [2.0, 2.0]), ("z", [])])
        self.assertEqual(len(svgpath.parse("M0 0L1 1Z Z")), 4)

    def test_bad_path_is_a_value_error(self):
        with self.assertRaises(ValueError):
            svgpath.parse("M0 0Z 5")


class LeadingLowercaseMove(unittest.TestCase):
    M = (0.09375, 0, 0, 0.09375, 2.0, 2.0)

    def test_first_m_is_absolute_and_takes_the_translation(self):
        self.assertEqual(ip.apply("m4 4h8", self.M), "m2.375 2.375h0.75")

    def test_matches_the_affine_route(self):
        a = svgpath.flatten(svgpath.parse(ip.apply("m4 4h8", self.M)))
        b = svgpath.flatten(svgpath.parse(ip.apply("M4 4L12 4", (0.09375, 0, 0, 0.09375, 2.0, 2.0))))
        self.assertEqual(a, b)

    def test_later_lowercase_commands_stay_relative(self):
        self.assertEqual(ip.apply("M4 4m2 2", self.M), "M2.375 2.375m0.188 0.188")


class SafeKeys(unittest.TestCase):
    def test_traversal_and_separators_are_rejected(self):
        for bad in ("../../x", "a/b", "a\\b", "..", ".hidden", "", "/abs", "a..b", None, 5):
            with self.assertRaises(ValueError, msg=repr(bad)):
                ip.check_key(bad)

    def test_ordinary_keys_pass(self):
        for good in ("arrow-left", "phosphor_x", "brush2", "a.b"):
            self.assertEqual(ip.check_key(good), good)


if __name__ == "__main__":
    unittest.main()
