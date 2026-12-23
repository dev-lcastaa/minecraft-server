import importlib.util
import os
import struct
from pathlib import Path
import subprocess
import tempfile
import unittest
import zlib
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
            build.compile_to(work, ROOT / "tests/ForgeScaleTest.java", ROOT / "tests/ForgeScaleSchedulerTest.java",
                             ROOT / "tests/ForgeScaleEntityDataTest.java",
                             ROOT / "tests/ForgeScalePredicateRefsTest.java",
                             ROOT / "tests/ForgeScaleSelectorTest.java",
                             ROOT / "tests/ForgeScaleFunctionRunnerTest.java",
                             ROOT / "tests/ForgeScaleSolidEntitiesTest.java",
                             ROOT / "tests/ForgeScaleParallelSelectTest.java")
            stubs = Path(work, "stubs")
            subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                            "-nowarn", "-proc:none", "-cp", cp, "-d", stubs,
                            *(ROOT / "tests/predicate_stubs").rglob("*.java")], check=True)
            with ZipFile(build.JAR) as jar:
                for path in ("META-INF/coremods.json", "coremods/save.js", "coremods/chunk_wait.js",
                             "coremods/loaded_queries.js", "coremods/loaded_predicates.js", "coremods/chunk_pipeline.js",
                             "coremods/chunk_workers.js", "coremods/structure_heights.js", "coremods/noise.js",
                             "coremods/terrain_math.js", "coremods/path_trace.js",
                             "coremods/entity_data.js", "coremods/path_budget.js",
                             "coremods/predicate_refs.js", "coremods/selectors.js",
                             "coremods/functions.js", "coremods/solid_entities.js",
                             "coremods/structure_lock.js",
                             "coremods/parallel_select.js", "coremods/release_noise.js"):
                    self.assertEqual(jar.read(path), (build.SOURCE / path).read_bytes())
            args = ["benchmark"] if os.environ.get("FORGESCALE_BENCHMARK") else []
            lights, = (ROOT / "mods").glob("dynamiclights-*.jar")
            valhelsia, = (ROOT / "mods").glob("valhelsia_structures-forge-*.jar")
            moogs, = (ROOT / "mods").glob("MoogsStructureLib-forge-*.jar")
            runtime = os.pathsep.join([str(build.JAR), work, cp, str(ROOT / "mods/scp_ultimate-1.2.2-forge-1.20.1.jar"),
                                       str(ROOT / "mods/unusualend-2.3.1.2.jar"), str(lights), str(valhelsia), str(moogs)])
            java = [os.environ.get("FORGESCALE_JAVA", "java"), "-Dforgescale.loadedPredicates=true",
                    "-Dforgescale.pathBudgetMicros=3000", "-cp", runtime]
            subprocess.run([*java, "serverfixes.forgescale.ForgeScaleSchedulerTest", *args],
                           cwd=work, check=True, timeout=30)
            subprocess.run([*java, "serverfixes.forgescale.ForgeScaleTest", work, *args],
                           cwd=work, check=True, timeout=90)
            for enabled in ("true", "false"):
                subprocess.run([java[0], f"-Dforgescale.lockFreeEntityData={enabled}", "-cp", runtime,
                                "serverfixes.forgescale.ForgeScaleEntityDataTest"], cwd=work, check=True, timeout=90)
            for enabled in ("true", "false"):
                subprocess.run([java[0], f"-Dforgescale.predicateRefs={enabled}", f"-Dstubs={stubs}", "-cp", runtime,
                                "serverfixes.forgescale.ForgeScalePredicateRefsTest", stubs],
                               cwd=work, check=True, timeout=90)
            for enabled in ("true", "false"):
                subprocess.run([java[0], f"-Dforgescale.fastSelectors={enabled}", "-cp", runtime,
                                "serverfixes.forgescale.ForgeScaleSelectorTest"], cwd=work, check=True, timeout=90)
            for enabled in ("true", "false"):
                subprocess.run([java[0], f"-Dforgescale.compiledFunctions={enabled}", "-cp", runtime,
                                "serverfixes.forgescale.ForgeScaleFunctionRunnerTest"], cwd=work, check=True, timeout=90)
            subprocess.run([java[0], "-Dforgescale.solidLookup=true", "-cp", runtime,
                            "serverfixes.forgescale.ForgeScaleSolidEntitiesTest"], cwd=work, check=True, timeout=90)
            subprocess.run([java[0], "-cp", runtime, "serverfixes.forgescale.ForgeScaleParallelSelectTest"],
                           cwd=work, check=True, timeout=90)


compare_spec = importlib.util.spec_from_file_location("compare_worlds", ROOT / "tools/forgescale/compare_worlds.py")
compare_worlds = importlib.util.module_from_spec(compare_spec)
compare_spec.loader.exec_module(compare_worlds)


def _name(value):
    data = value.encode()
    return struct.pack(">H", len(data)) + data


class Ints(tuple):
    pass


def _payload(value):
    if isinstance(value, Ints):
        return 11, struct.pack(f">i{len(value)}i", len(value), *value)
    if isinstance(value, str):
        return 8, _name(value)
    if isinstance(value, int):
        return 3, struct.pack(">i", value)
    if isinstance(value, tuple):
        return 12, struct.pack(f">i{len(value)}q", len(value), *value)
    if isinstance(value, list):
        tags = [_payload(item) for item in value]
        kind = tags[0][0] if tags else 0
        return 9, struct.pack(">bi", kind, len(tags)) + b"".join(body for _, body in tags)
    body = b""
    for key, item in value.items():
        kind, data = _payload(item)
        body += struct.pack(">b", kind) + _name(key) + data
    return 10, body + b"\0"


def _region(path, chunks):
    header, body = bytearray(8192), bytearray()
    for index, nbt in enumerate(chunks):
        data = zlib.compress(b"\x0a" + _name("") + _payload(nbt)[1])
        record = struct.pack(">ib", len(data) + 1, 2) + data
        record += b"\0" * (-len(record) % 4096)
        sector = 2 + len(body) // 4096
        header[index * 4:index * 4 + 4] = struct.pack(">I", sector << 8 | len(record) // 4096)
        body += record
    path.write_bytes(header + body)


def _chunk(x, stone_first, structure="minecraft:village", biome="minecraft:plains"):
    # Two-entry block palette, 4 bits each: slot 0 alternates, everything else is the first entry.
    palette = [{"Name": "minecraft:stone"}, {"Name": "minecraft:dirt"}]
    if not stone_first:
        palette.reverse()
    data = (0 if stone_first else 0x1111111111111111,) * 256
    return {"xPos": x, "zPos": 0, "Status": "minecraft:full",
            "structures": {"starts": {structure: {"id": structure, "ChunkX": x}}, "References": {}},
            "sections": [{"Y": 0, "block_states": {"palette": palette, "data": data},
                          "biomes": {"palette": [biome]}}]}


class CompareWorldsTest(unittest.TestCase):
    def test_semantic_chunk_comparison(self):
        with tempfile.TemporaryDirectory() as work:
            first, second = Path(work, "a"), Path(work, "b")
            first.mkdir()
            second.mkdir()
            _region(first / "r.0.0.mca", [_chunk(0, True), _chunk(1, True)])
            _region(second / "r.0.0.mca", [_chunk(0, False), _chunk(1, True, biome="minecraft:desert")])
            report = compare_worlds.compare(compare_worlds.load(first), compare_worlds.load(second))
            self.assertEqual(report["chunks"], 2)
            self.assertEqual(report["different_blocks"], 0, "palette order alone is not a block difference")
            self.assertEqual(report["biome_chunks"], [(1, 0)])
            _region(second / "r.0.0.mca", [_chunk(0, True, structure="minecraft:igloo"), _chunk(1, True)])
            self.assertEqual(compare_worlds.main([str(first), str(second)]), 1)
            changed = _chunk(1, True)
            changed["sections"][0]["block_states"]["data"] = (1,) + (0,) * 255
            _region(second / "r.0.0.mca", [_chunk(0, True), changed])
            report = compare_worlds.compare(compare_worlds.load(first), compare_worlds.load(second))
            self.assertEqual((report["structure_chunks"], report["different_blocks"]), ([], 1))
            self.assertEqual(compare_worlds.main([str(first), str(second), "--block-tolerance", "0.001"]), 0)

    def test_structure_references_compare_as_sets(self):
        with tempfile.TemporaryDirectory() as work:
            first, second = Path(work, "a"), Path(work, "b")
            first.mkdir()
            second.mkdir()
            left, right, moved = _chunk(0, True), _chunk(0, True), _chunk(0, True)
            left["structures"]["References"] = {"minecraft:mineshaft": (-35, -36)}
            right["structures"]["References"] = {"minecraft:mineshaft": (-36, -35)}
            moved["structures"]["References"] = {"minecraft:mineshaft": (-35, -37)}
            _region(first / "r.0.0.mca", [left])
            _region(second / "r.0.0.mca", [right])
            report = compare_worlds.compare(compare_worlds.load(first), compare_worlds.load(second))
            self.assertEqual(report["structure_chunks"], [])
            _region(second / "r.0.0.mca", [moved])
            report = compare_worlds.compare(compare_worlds.load(first), compare_worlds.load(second))
            self.assertEqual(report["structure_chunks"], [(0, 0)])

    def test_late_bound_fields_are_named_and_optionally_skipped(self):
        def chunk(piece):
            result = _chunk(0, True)
            result["structures"]["starts"] = {"test:structure": {"Children": [piece]}}
            return result

        cabin = {"id": "alexscaves:underground_cabin", "TPX": 1, "TPY": 20, "PlacedInCave": 0,
                 "BB": Ints((0, 20, 0, 8, 28, 8))}
        entrance = {"id": "bettermineshafts:bmsverticalentrance", "tunnelDir": 1, "yAxisLen": 30}
        with tempfile.TemporaryDirectory() as work:
            first, second = Path(work, "a"), Path(work, "b")
            first.mkdir()
            second.mkdir()

            def run(left, right, ignore):
                _region(first / "r.0.0.mca", [chunk(left)])
                _region(second / "r.0.0.mca", [chunk(right)])
                return compare_worlds.compare(compare_worlds.load(first), compare_worlds.load(second), ignore)

            sunk = dict(cabin, TPY=-5, PlacedInCave=1, BB=Ints((0, -5, 0, 8, 3, 8)))
            self.assertEqual(set(run(cabin, sunk, False)["structure_diffs"]), {
                f"test:structure/alexscaves:underground_cabin.{key}" for key in ("TPY", "PlacedInCave", "BB")})
            self.assertEqual(run(cabin, sunk, True)["structure_chunks"], [])
            self.assertEqual(run(entrance, dict(entrance, tunnelDir=2, yAxisLen=40), True)["structure_chunks"], [])
            # A horizontal move or a different piece is a real mismatch.
            shifted = dict(sunk, BB=Ints((1, -5, 0, 9, 3, 8)))
            self.assertEqual(list(run(cabin, shifted, True)["structure_diffs"]),
                             ["test:structure/alexscaves:underground_cabin.BB"])
            self.assertEqual(run(cabin, entrance, True)["structure_chunks"], [(0, 0)])
