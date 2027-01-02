"""Compile and package the walkie talkie mod into the server mods folder and client overlay.

Run with `python3 tools/walkie-talkie/build.py`; the jars are committed.
"""
import importlib.util
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo


SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "walkie-talkie-1.20.1-1.0.0.jar"


def classpath():
    """Real SRG Minecraft/Forge classes (see jade-season-compat) plus Simple Voice Chat and Better Inventory."""
    spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
    season = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(season)
    base = season.classpath()
    if base is None:
        return None
    return os.pathsep.join([base, *map(str, (ROOT / "mods").glob("voicechat-*.jar")),
                           *map(str, (ROOT / "mods").glob("betterinventory-*.jar"))])


def compile_classes(classes):
    cp = classpath()
    if cp is None:
        raise SystemExit("Forge 1.20.1 SRG libraries not found; set MC_LIBRARIES")
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-proc:none", "-nowarn", "-cp", cp, "-d", str(classes),
                    *map(str, sorted((SOURCE / "src").rglob("*.java")))], check=True, cwd=ROOT)
    return {path.relative_to(classes).as_posix(): path.read_bytes() for path in sorted(classes.rglob("*.class"))}


def resources():
    paths = [SOURCE / "pack.mcmeta"]
    paths.extend(path for folder in ("META-INF", "assets", "data")
                 for path in (SOURCE / folder).rglob("*") if path.is_file())
    return {path.relative_to(SOURCE).as_posix(): path.read_bytes() for path in paths}


def build():
    contents = resources()
    work = Path(tempfile.mkdtemp(prefix="backpack-tabs-build-"))
    try:
        contents.update(compile_classes(work))
    finally:
        shutil.rmtree(work)
    server_jar = ROOT / "mods" / JAR_NAME
    with ZipFile(server_jar, "w", compression=ZIP_DEFLATED) as jar:
        for name, data in sorted(contents.items()):
            info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            jar.writestr(info, data)
    (ROOT / "client-config/mods" / JAR_NAME).write_bytes(server_jar.read_bytes())
    print(f"Built {JAR_NAME}")


if __name__ == "__main__":
    build()
