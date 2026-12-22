import importlib.util
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("forgescale", ROOT / "tools/forgescale/build.py")
build = importlib.util.module_from_spec(spec)
spec.loader.exec_module(build)


class ForgeScaleTest(unittest.TestCase):
    def test_packaged_engine(self):
        cp = build.classpath()
        if not cp:
            self.skipTest("Set MC_LIBRARIES to Forge 1.20.1 SRG libraries")
        with tempfile.TemporaryDirectory() as work:
            build.compile_to(work, ROOT / "tests/ForgeScaleTest.java", ROOT / "tests/ForgeScaleSchedulerTest.java")
            with ZipFile(build.JAR) as jar:
                for path in ("META-INF/coremods.json", "coremods/save.js", "coremods/chunk_wait.js",
                             "coremods/loaded_queries.js", "coremods/loaded_predicates.js", "coremods/chunk_pipeline.js",
                             "coremods/chunk_workers.js", "coremods/structure_heights.js", "coremods/noise.js",
                             "coremods/terrain_math.js"):
                    self.assertEqual(jar.read(path), (build.SOURCE / path).read_bytes())
            args = ["benchmark"] if os.environ.get("FORGESCALE_BENCHMARK") else []
            lights, = (ROOT / "mods").glob("dynamiclights-*.jar")
            valhelsia, = (ROOT / "mods").glob("valhelsia_structures-forge-*.jar")
            moogs, = (ROOT / "mods").glob("MoogsStructureLib-forge-*.jar")
            runtime = os.pathsep.join([str(build.JAR), work, cp, str(ROOT / "mods/scp_ultimate-1.2.2-forge-1.20.1.jar"),
                                       str(ROOT / "mods/unusualend-2.3.1.2.jar"), str(lights), str(valhelsia), str(moogs)])
            java = [os.environ.get("FORGESCALE_JAVA", "java"), "-Dforgescale.loadedPredicates=true", "-cp", runtime]
            subprocess.run([*java, "serverfixes.forgescale.ForgeScaleSchedulerTest", *args],
                           cwd=work, check=True, timeout=30)
            subprocess.run([*java, "serverfixes.forgescale.ForgeScaleTest", work, *args],
                           cwd=work, check=True, timeout=90)
