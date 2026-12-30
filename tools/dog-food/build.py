"""Generate the serverfixes:dog_food item tag of dog-safe Delight foods.

A food qualifies when its id or any (recursively expanded) recipe ingredient is meat or fish
and none of them is known to be unsafe for dogs (alliums, chocolate, grapes, alcohol,
caffeine, sweets, spicy or monster/nether ingredients).
"""
import importlib.util
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from recipe_sources import recipe_sources  # noqa: E402

CATALOG = ROOT / "tools/food-catalog/catalog.json"
TAG = ROOT / "server-config/new-world/datapacks/modpack-fixes/data/serverfixes/tags/items/dog_food.json"

# Word fragments that falsely look like meat ("salmonberries", "chopped clover", "cactus steak").
NOT_MEAT = re.compile(r"salmonberr|chopped|cactus_steak|vegan|fake_meat")
MEAT = re.compile(
    r"beef|pork|chicken|mutton|lamb|rabbit|venison|bacon|(?<![a-z])ham(?![a-z])|steak|sausage|meat|ribs?\b"
    r"|cod|salmon|fish|tuna|squid|calamari|shrimp|prawn|crab|lobster|eel|turkey|duck|goat|liver|loin"
    r"|chop|patty|drumstick|fillet|filet|strider|hoglin|shank|tripe|broth|kebab|skewer|sniffer|bison"
    r"|kangaroo|moose|llam+a|sheep|caviar|roe|fish_egg|tentacle")
UNSAFE = re.compile(
    r"onion|garlic|leek|chive|shallot|scallion|chocolate|cocoa|cacao|grape|raisin|wine|beer"
    r"|(?<![a-z])(ale|rum|tea|tart)(?![a-z])|_tea|mead|alcohol|vodka|coffee|caffeine|sugar|honey|candy|candied"
    r"|cookie|cake|(?<![a-z])pie(?![a-z])|_pie|pudding|ice_cream|popsicle|jam|syrup|sweet|gummy|avocado"
    r"|macadamia|nutmeg|pufferfish|rotten|poison|spider|chili|pepper|hot_sauce|spicy|curry|nether_wart"
    r"|blaz|chorus|(?<!t)ender|magma|wither|sculk|warped|crimson|fungus|mushroom|salt|silverfish|insect"
    r"|bug_|ghast|(?<![a-z])bat_|weird|chloro|gongylidia|bruschetta|caesar|deviled|vegan|soft_serve|tartar"
    r"|takoyaki|plutonium|polonium|uranium|sawdust")
# Foods made for dogs, even though their recipe uses rotten flesh.
ALWAYS = {"farmersdelight:dog_food"}


def _food_catalog():
    spec = importlib.util.spec_from_file_location("food_catalog", ROOT / "tools/food-catalog/build.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def _ingredient_ids(node, out):
    if isinstance(node, dict):
        for key, value in node.items():
            if key in ("result", "results", "output", "conditions", "container"):
                continue
            if key in ("item", "tag") and isinstance(value, str):
                out.add(value)
            else:
                _ingredient_ids(value, out)
    elif isinstance(node, list):
        for value in node:
            _ingredient_ids(value, out)


def ingredients(items):
    catalog = _food_catalog()
    found = {}
    for _source, _path, wrapper in recipe_sources():
        for recipe, _conditions in catalog._conditional_variants(wrapper):
            ids = set()
            _ingredient_ids(recipe, ids)
            for output in catalog._output_ids(recipe):
                if output in items:
                    found.setdefault(output, set()).update(ids)
    return found


def expand(item_id, direct, items, seen=()):
    result = set(direct.get(item_id, ()))
    for ingredient in list(result):
        if ingredient in items and ingredient != item_id and ingredient not in seen and len(seen) < 5:
            result |= expand(ingredient, direct, items, (*seen, item_id))
    return result


def is_delight(item_id):
    namespace = item_id.split(":")[0]
    return "delight" in namespace


def classify(item_id, parts):
    text = " ".join(part.lower() for part in (item_id, *parts))
    meaty = bool(MEAT.search(NOT_MEAT.sub(" ", text)))
    return item_id in ALWAYS or (meaty and not UNSAFE.search(text))


def dog_foods():
    items = {item["id"]: item for item in json.loads(CATALOG.read_text())["items"]}
    direct = ingredients(items)
    # The butchering cuts are newer than the catalog; all are plain meat.
    spec = importlib.util.spec_from_file_location("butcher_foods", ROOT / "tools/butcher-alex-compat/foods.py")
    butcher = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(butcher)
    cuts = [f"kubejs:{name}" for cut in butcher.CUTS for name in (cut, butcher.cooked(cut))]
    cuts.append(f"kubejs:{butcher.STRIDER}")
    return sorted(cuts + [
        item_id for item_id, item in items.items()
        if is_delight(item_id) and item.get("edible") and item.get("use_animation") == "EAT"
        and not item.get("placeable") and classify(item_id, expand(item_id, direct, items))])


def build():
    foods = dog_foods()
    TAG.parent.mkdir(parents=True, exist_ok=True)
    TAG.write_text(json.dumps({"replace": False, "values": [
        {"id": item_id, "required": False} for item_id in foods]}, indent=2) + "\n")
    print(f"Wrote {len(foods)} dog-safe foods to {TAG.relative_to(ROOT)}")


if __name__ == "__main__":
    build()
