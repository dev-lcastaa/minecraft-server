import json
import os
from pathlib import Path
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]


def recipe_sources():
    version = "1.20.1-20230612.114412"
    libraries = Path(os.environ.get("MC_LIBRARIES", Path.home() / ".local/share/ModrinthApp/meta/libraries"))
    vanilla = libraries / "net/minecraft/client" / version / f"client-{version}-extra.jar"
    for path in [vanilla, *sorted((ROOT / "mods").glob("*.jar"))]:
        with ZipFile(path) as jar:
            for name in sorted(jar.namelist()):
                if not name.startswith("data/") or "/recipes/" not in name or not name.endswith(".json"):
                    continue
                try:
                    yield f"{path.name}!{name}", name, json.loads(jar.read(name))
                except (json.JSONDecodeError, UnicodeDecodeError):
                    continue
    packs = ROOT / "server-config/new-world/datapacks"
    for path in sorted(packs.glob("*/data/*/recipes/**/*.json")):
        relative = path.relative_to(packs)
        yield f"datapacks/{relative}", Path(*relative.parts[1:]).as_posix(), json.loads(path.read_text())
    base = ROOT / "server-config/kubejs/data"
    for path in sorted(base.glob("*/recipes/**/*.json")):
        name = path.relative_to(base).as_posix()
        yield f"kubejs/data/{name}", f"data/{name}", json.loads(path.read_text())
