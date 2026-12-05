import importlib.util
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo


SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "lunch-basket-compat-1.20.1-1.0.0.jar"
SCRIPT = Path("kubejs/server_scripts/lunch_basket_foods.js")
MOD_JARS = ("supplementaries-1.20-3.1.44-forge.jar", "moonlight-1.20-2.16.38B-forge.jar")


def classpath():
    """Real SRG Minecraft/Forge classes (see jade-season-compat) plus Supplementaries."""
    spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
    season = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(season)
    base = season.classpath()
    if base is None:
        raise SystemExit("Forge 1.20.1 SRG libraries not found; set MC_LIBRARIES")
    return os.pathsep.join([base, *(str(ROOT / "mods" / jar) for jar in MOD_JARS)])


def compile_classes(classes):
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-proc:none", "-nowarn", "-cp", classpath(), "-d", str(classes),
                    *map(str, sorted((SOURCE / "src").rglob("*.java")))], check=True, cwd=ROOT)
    return {path.relative_to(classes).as_posix(): path.read_bytes() for path in sorted(classes.rglob("*.class"))}


def build():
    entries = [SOURCE / "pack.mcmeta"]
    entries.extend(
        path for folder in ("META-INF", "coremods", "data", "assets")
        for path in (SOURCE / folder).rglob("*") if path.is_file()
    )
    contents = {path.relative_to(SOURCE).as_posix(): path.read_bytes() for path in entries}
    work = Path(tempfile.mkdtemp(prefix="lunch-basket-build-"))
    try:
        contents.update(compile_classes(work))
    finally:
        shutil.rmtree(work)
    server_jar = ROOT / "mods" / JAR_NAME
    with ZipFile(server_jar, "w", compression=ZIP_DEFLATED) as jar:
        for name in sorted(contents):
            info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            jar.writestr(info, contents[name])
    client_jar = ROOT / "client-config/mods" / JAR_NAME
    client_jar.parent.mkdir(parents=True, exist_ok=True)
    client_jar.write_bytes(server_jar.read_bytes())
    client_script = ROOT / "client-config" / SCRIPT
    client_script.parent.mkdir(parents=True, exist_ok=True)
    client_script.write_bytes((ROOT / "server-config" / SCRIPT).read_bytes())
    print(f"Built {server_jar.name} and synchronized the client overlay")


if __name__ == "__main__":
    build()
