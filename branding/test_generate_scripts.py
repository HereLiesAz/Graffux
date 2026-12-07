"""Regression tests for the generator scripts (slice 8 audit D9 banner label, D10 paths).

  python3 -I branding/test_generate_scripts.py
"""
import importlib.util
import os
import re
import subprocess
import sys
import types
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)


def load(path, name):
    spec = importlib.util.spec_from_file_location(name, path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


class BannerLabel(unittest.TestCase):
    def test_label_follows_version_properties(self):
        for dep in ("PIL", "cairosvg"):  # only the module's top-level imports; nothing is drawn
            try:
                __import__(dep)
            except ImportError:
                stub = types.ModuleType(dep)
                if dep == "PIL":
                    for sub in ("Image", "ImageDraw", "ImageFont"):
                        setattr(stub, sub, object())
                    sys.modules["PIL"] = stub
                else:
                    sys.modules[dep] = stub
        banner = load(os.path.join(HERE, "generate_banner.py"), "generate_banner")
        text = open(os.path.join(ROOT, "version.properties"), encoding="utf-8").read()
        major = re.search(r"^versionMajor=(\d+)", text, re.M).group(1)
        minor = re.search(r"^versionMinor=(\d+)", text, re.M).group(1)
        self.assertEqual(banner.version_label(), f"V {major}.{minor}")

    def test_fonts_dir_is_overridable(self):
        src = open(os.path.join(HERE, "generate_banner.py"), encoding="utf-8").read()
        self.assertIn('os.environ.get("GRAFFUX_BANNER_FONTS"', src)


class PainterlyLicence(unittest.TestCase):
    def test_licence_source_is_overridable(self):
        env = dict(os.environ, AZPHALT_LICENSE="/tmp/elsewhere/LICENSE")
        out = subprocess.run(
            [sys.executable, "-I", "-c",
             "import importlib.util as u;"
             f"s=u.spec_from_file_location('g',{os.path.join(ROOT, 'tools', 'painterly-packs', 'generate.py')!r});"
             "m=u.module_from_spec(s);s.loader.exec_module(m);print(m.LICENSE_SRC)"],
            capture_output=True, text=True, env=env)
        self.assertEqual(out.stdout.strip(), "/tmp/elsewhere/LICENSE", out.stderr)


if __name__ == "__main__":
    unittest.main()
