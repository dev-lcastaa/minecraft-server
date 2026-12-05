import importlib.util
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "pack-overhaul-compat-1.20.1-1.0.0.jar"


def classpath():
    spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module.classpath()


def compile_to(classes, *extra):
    cp = classpath()
    if cp is None:
        raise SystemExit("Forge 1.20.1 SRG libraries not found; set MC_LIBRARIES")
    # Doggy Talents Next and EMI are SRG-mapped, so they compile alongside Forge for the dog food handler
    # and the effect column's EMI exclusion area.
    cp = os.pathsep.join([cp, *map(str, sorted((ROOT / "mods").glob("DoggyTalentsNext-*.jar"))),
                          str(ROOT / "mods/emi-1.1.24+1.20.1+forge.jar")])
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-proc:none", "-nowarn", "-cp", cp, "-d", str(classes),
                    *map(str, (SOURCE / "src").rglob("*.java")), *map(str, extra)], check=True, cwd=ROOT)


def build():
    native_drinks = set()
    for path in (ROOT / "mods").glob("*.jar"):
        with ZipFile(path) as jar:
            for name in jar.namelist():
                if "/moonlight/soft_fluids/" not in name or not name.endswith(".json"):
                    continue
                definition = json.loads(jar.read(name))
                if definition.get("food", {}).get("divider", 1) != 1:
                    continue
                for container in definition.get("containers", []):
                    native_drinks.update(item for item in container.get("filled", [])
                                         if isinstance(item, str) and not item.startswith("#"))
    script = ROOT / "server-config/kubejs/server_scripts/storage_drinks.js"
    text, count = re.subn(r"var STORAGE_NATIVE_DRINKS = \[[^\n]*\]",
                         "var STORAGE_NATIVE_DRINKS = " + json.dumps(sorted(native_drinks)),
                         script.read_text(), count=1)
    if count != 1:
        raise SystemExit("Missing native drink catalog marker in storage_drinks.js")
    script.write_text(text)
    with tempfile.TemporaryDirectory(prefix="pack-overhaul-build-") as temporary:
        classes = Path(temporary)
        compile_to(classes)
        entries = {path.relative_to(SOURCE).as_posix(): path.read_bytes()
                   for folder in ("META-INF", "coremods")
                   for path in (SOURCE / folder).rglob("*") if path.is_file()}
        entries["pack.mcmeta"] = (SOURCE / "pack.mcmeta").read_bytes()
        entries.update({path.relative_to(classes).as_posix(): path.read_bytes()
                        for path in (classes / "serverfixes").rglob("*.class")})
        jar_path = ROOT / "mods" / JAR_NAME
        with ZipFile(jar_path, "w", ZIP_DEFLATED) as jar:
            for name, contents in sorted(entries.items()):
                info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
                info.compress_type = ZIP_DEFLATED
                info.external_attr = 0o100644 << 16
                jar.writestr(info, contents)
        shutil.copyfile(jar_path, ROOT / "client-config/mods" / JAR_NAME)
    for script in ("startup_scripts/bulk_storage.js", "server_scripts/storage_drinks.js"):
        relative = Path("kubejs") / script
        shutil.copyfile(ROOT / "server-config" / relative, ROOT / "client-config" / relative)
    for name in ("supplementaries-common.toml", "easymagic-server.toml",
                 "mbackrooms/Mbackrooms-Config-Common.toml"):
        shutil.copyfile(ROOT / "server-config/config" / name, ROOT / "client-config/config" / name)
    print(f"Built and mirrored {JAR_NAME}, storage scripts and configs")


if __name__ == "__main__":
    build()
