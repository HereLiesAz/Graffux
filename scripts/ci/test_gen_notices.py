"""Tests for scripts/gen-notices.py: licences come from each library's POM (or its parent's), grouped by licence."""
import importlib.util
import os
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("gen_notices", os.path.join(HERE, "..", "gen-notices.py"))
gen = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gen)

POM = """<project xmlns="http://maven.apache.org/POM/4.0.0">{body}</project>"""


def write_pom(cache, g, a, v, body):
    d = os.path.join(cache, g, a, v, "abc123")
    os.makedirs(d)
    with open(os.path.join(d, f"{a}-{v}.pom"), "w", encoding="utf-8") as f:
        f.write(POM.format(body=body))


class GenNoticesTest(unittest.TestCase):
    def render(self, deps, poms):
        with tempfile.TemporaryDirectory() as cache, tempfile.NamedTemporaryFile("w", suffix=".txt", delete=False) as f:
            for g, a, v, body in poms:
                write_pom(cache, g, a, v, body)
            f.write(deps)
            f.close()
            try:
                return gen.render(f.name, cache)
            finally:
                os.unlink(f.name)

    def test_licence_is_read_from_the_pom_and_the_resolved_version_wins(self):
        deps = "releaseRuntimeClasspath\n+--- org.example:lib:1.0 -> 2.0\n\\--- project :core:common\n"
        lic = "<licenses><license><name>The Apache Software License, Version 2.0</name></license></licenses>"
        out = self.render(deps, [("org.example", "lib", "2.0", lic)])
        self.assertIn("org.example:lib 2.0", out)
        self.assertNotIn("1.0", out.split("Native engine")[0].replace("Licence", ""))
        self.assertIn(gen.APACHE, out)
        self.assertNotIn("project", out.split("Native engine")[0].split("====")[1])

    def test_a_pom_with_no_licence_takes_its_parents(self):
        deps = "+--- org.example:child:1.0\n"
        child = "<parent><groupId>org.example</groupId><artifactId>parent</artifactId><version>3</version></parent>"
        parent = "<licenses><license><name>MIT License</name></license></licenses>"
        out = self.render(deps, [("org.example", "child", "1.0", child), ("org.example", "parent", "3", parent)])
        self.assertIn("MIT License", out)
        self.assertNotIn("not stated", out)

    def test_a_missing_pom_is_named_rather_than_dropped(self):
        out = self.render("+--- org.example:ghost:1.0\n", [])
        self.assertIn("org.example:ghost 1.0", out)
        self.assertIn("Licence not stated in its POM", out)

    def test_the_native_engine_is_always_listed(self):
        out = self.render("", [])
        self.assertIn("wgpu", out)
        self.assertIn("GLM", out)


if __name__ == "__main__":
    unittest.main()
