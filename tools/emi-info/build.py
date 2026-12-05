"""Compile the hand-written EMI info pages for modded items into the EMI compat add-on.

descriptions/<namespace>.json holds a list of {"items": [path, ...], "text": "..."} entries.
Similar variants share one entry, so EMI shows a single info page that cycles through them.
"""
import json
import re
import sys
from pathlib import Path
from zipfile import BadZipFile, ZipFile

SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
DESCRIPTIONS = SOURCE / "descriptions"
TARGET = ROOT / "tools/emi-jei-compat/assets/emi_jei_compat/emi_info"
MAX_TEXT = 600
ITEM_MODEL = re.compile(r"assets/([a-z0-9_.-]+)/models/item/([a-z0-9_.-]+)\.json")
LANG = re.compile(r"assets/[^/]+/lang/en_us\.json")
LANG_KEY = re.compile(r"(item|block)\.([a-z0-9_-]+)\.([a-z0-9_.-]+)")


def mod_jars():
    return sorted([*ROOT.glob("mods/*.jar"), *ROOT.glob("client-config/mods/*.jar")])


def inventory():
    """Every modded item id with an item model, mapped to its English name and source jar."""
    items, names = {}, {}
    for jar in mod_jars():
        try:
            archive = ZipFile(jar)
        except BadZipFile:
            continue
        with archive:
            for entry in archive.namelist():
                match = ITEM_MODEL.fullmatch(entry)
                if match and match[1] != "minecraft":
                    items.setdefault(f"{match[1]}:{match[2]}", jar.name)
                elif LANG.fullmatch(entry):
                    try:
                        lang = json.loads(archive.read(entry).decode("utf-8-sig"))
                    except ValueError:
                        continue
                    for key, value in lang.items():
                        match = LANG_KEY.fullmatch(key)
                        if match and isinstance(value, str):
                            item = f"{match[2]}:{match[3]}"
                            if match[1] == "item" or item not in names:
                                names[item] = value
    return {item: {"name": names.get(item), "jar": jar} for item, jar in sorted(items.items())}


def load_descriptions():
    pages = {}
    for path in sorted(DESCRIPTIONS.glob("*.json")):
        namespace = path.stem.split("@")[0]
        for entry in json.loads(path.read_text(encoding="utf-8")):
            items = entry["items"]
            text = entry["text"].strip()
            if not items or not text or len(text) > MAX_TEXT:
                raise SystemExit(f"{path.name}: bad entry {entry!r}")
            pages.setdefault(namespace, []).append(
                {"items": [i if ":" in i else f"{namespace}:{i}" for i in items], "text": text})
    return pages


def build():
    pages = load_descriptions()
    known = inventory()
    covered = {item for entries in pages.values() for entry in entries for item in entry["items"]}
    missing = sorted(item for item in known if item not in covered)
    if TARGET.exists():
        for old in TARGET.glob("*.json"):
            old.unlink()
    TARGET.mkdir(parents=True, exist_ok=True)
    for namespace, entries in sorted(pages.items()):
        (TARGET / f"{namespace}.json").write_text(
            json.dumps(entries, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Wrote {sum(map(len, pages.values()))} EMI info pages covering {len(covered)} items; "
          f"{len(missing)} of {len(known)} modded items have no page")
    return missing


if __name__ == "__main__":
    if sys.argv[1:] == ["--inventory"]:
        print(json.dumps(inventory(), indent=1))
    else:
        build()
