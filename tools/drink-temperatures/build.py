"""Generate Cold Sweat food temperatures for juices (cooling) and hot drinks (warming).

Reads drinks from the food catalog (DRINK use animation) and the KubeJS thirst-nourished
drinks, then writes one Cold Sweat food entry per group into the modpack-fixes datapack.
Rerun after adding drinks; the datapack registry needs a server restart.
"""
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
CATALOG = ROOT / "tools/food-catalog/catalog.json"
KUBEJS_DRINKS = ROOT / "server-config/kubejs/startup_scripts/cooking_compat.js"
OUTPUT = ROOT / "server-config/new-world/datapacks/modpack-fixes/data/serverfixes/cold_sweat/item/food"
TEMPERATURE = 5

COOLING = re.compile(r"juice|nectar")
WARMING = re.compile(r"tea|coffee|cocoa|hot_chocolate|latte|cider|hot_cream|bone_broth")


def drinks():
    catalog = json.loads(CATALOG.read_text())["items"]
    ids = {item["id"] for item in catalog if item.get("use_animation") == "DRINK"}
    ids.update(re.findall(r'event\.create\("(kubejs:thirst_nourished_[a-z0-9_]+)"', KUBEJS_DRINKS.read_text()))
    return sorted(ids)


def classify(item_id):
    path = item_id.split(":", 1)[1]
    if COOLING.search(path):
        return "cooling"
    if WARMING.search(path):
        return "warming"
    return None


def build():
    groups = {"cooling": [], "warming": []}
    for item_id in drinks():
        group = classify(item_id)
        if group:
            groups[group].append(item_id)
    OUTPUT.mkdir(parents=True, exist_ok=True)
    for group, items in groups.items():
        entry = {"item": {"items": items}, "temperature": -TEMPERATURE if group == "cooling" else TEMPERATURE}
        (OUTPUT / f"{group}_drinks.json").write_text(json.dumps(entry, indent=2) + "\n")
    print(f"Wrote {len(groups['cooling'])} cooling and {len(groups['warming'])} warming drinks")


if __name__ == "__main__":
    build()
