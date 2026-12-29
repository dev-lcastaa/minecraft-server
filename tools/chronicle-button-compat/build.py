"""Package the client-only patch that moves the Graveyard chronicle button."""
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "chronicle-button-compat-1.20.1-1.0.0.jar"
FILES = ("META-INF/coremods.json", "META-INF/mods.toml", "coremods/chronicle_button.js", "pack.mcmeta")


def build():
    target = ROOT / "client-config/mods" / JAR_NAME
    with ZipFile(target, "w", compression=ZIP_DEFLATED) as jar:
        for name in FILES:
            info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            jar.writestr(info, (SOURCE / name).read_bytes())
    print(f"Built {JAR_NAME}")


if __name__ == "__main__":
    build()
