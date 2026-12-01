"""Build a client-only label patch for the installed container screen classes."""
import importlib.util
import json
import os
from pathlib import Path
import subprocess
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "container-label-compat-1.20.1-1.0.0.jar"


def classpath():
    spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    cp = module.classpath()
    if not cp:
        raise RuntimeError("Forge SRG libraries not found; set MC_LIBRARIES")
    # Scanning bundled multi-release libraries may need a newer ASM than Forge.
    asm = sorted((p for p in cp.split(os.pathsep) if "/org/ow2/asm/" in p), reverse=True)
    return os.pathsep.join([*asm, cp])


def scan_inputs(cp):
    vanilla = [p for p in cp.split(os.pathsep)
               if p.endswith("-client.jar") or p.endswith("-srg.jar")]
    return [*dict.fromkeys(vanilla), str(ROOT / "mods"), str(ROOT / "client-config/mods")]


def find_targets(cp):
    result = subprocess.run(["java", "-cp", cp, str(SOURCE / "FindTargets.java"), *scan_inputs(cp)],
                            check=True, text=True, capture_output=True)
    return json.loads(result.stdout)


def build():
    targets = find_targets(classpath())
    script = (SOURCE / "coremods/container_labels.js").read_text().replace(
        "__TARGETS__", json.dumps(targets, sort_keys=True))
    entries = {p.relative_to(SOURCE).as_posix(): p.read_bytes()
               for p in (SOURCE / "META-INF").rglob("*") if p.is_file()}
    entries["pack.mcmeta"] = (SOURCE / "pack.mcmeta").read_bytes()
    entries["coremods/container_labels.js"] = script.encode()
    destination = ROOT / "client-config/mods" / JAR_NAME
    with ZipFile(destination, "w", ZIP_DEFLATED) as jar:
        for name, data in sorted(entries.items()):
            info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            jar.writestr(info, data)
    print(f"Built {JAR_NAME}: {len(targets)} container screen classes")


if __name__ == "__main__":
    build()
