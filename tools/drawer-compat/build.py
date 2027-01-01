"""Package the drawer storage coremod into the server mods folder and client overlay.

Run with `python3 tools/drawer-compat/build.py`; the jars are committed.
"""
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo


SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "drawer-compat-1.20.1-1.0.0.jar"


def contents():
    paths = [SOURCE / "pack.mcmeta"]
    paths.extend(path for folder in ("META-INF", "coremods", "assets")
                 for path in (SOURCE / folder).rglob("*") if path.is_file())
    return {path.relative_to(SOURCE).as_posix(): path.read_bytes() for path in paths}


def build():
    server_jar = ROOT / "mods" / JAR_NAME
    with ZipFile(server_jar, "w", compression=ZIP_DEFLATED) as jar:
        for name, data in sorted(contents().items()):
            info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            jar.writestr(info, data)
    (ROOT / "client-config/mods" / JAR_NAME).write_bytes(server_jar.read_bytes())
    print(f"Built {JAR_NAME}")


if __name__ == "__main__":
    build()
