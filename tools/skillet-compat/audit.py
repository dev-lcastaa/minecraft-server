import json
from functools import lru_cache
import re
import sys
import tomllib
from pathlib import Path
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
MODS = ROOT / "mods"
sys.path.insert(0, str(ROOT / "tools"))
from recipe_sources import recipe_sources

FOOD_CENSUS = ROOT / "tools/food-catalog/registry_snapshot.json"
REVIEWED_TIERS = ROOT / "tools/food-catalog/reviewed_tiers.json"
REPORT = Path(__file__).resolve().parent / "recipe-audit.json"
CRAFTING_TYPES = {"minecraft:crafting_shaped", "minecraft:crafting_shapeless",
                  "the_bumblezone:container_shapeless_recipe_bz"}
# Special crafting recipes whose output is computed in code rather than declared in JSON.
SPECIAL_CRAFTING = {
    "minecraft:crafting_special_suspiciousstew": (["minecraft:suspicious_stew"], 4),
}
# Edible bucket meals that the drink suffix rule would otherwise skip.
BUCKET_MEALS = {"mynethersdelight:hot_wings_bucket"}
RAW_OR_INTERMEDIATE = {
    # A potion-like Species consumable, not a prepared meal.
    "species:wicked_dope",
    "ad_astra:cheese",
    "biomeswevegone:baobab_fruit", "biomeswevegone:blooming_oddion", "biomeswevegone:green_apple",
    "delightful:acorn", "delightful:cantaloupe_slice", "delightful:nut_dough", "delightful:salmonberries",
    "dungeonsdelight:chorus_petal", "dungeonsdelight:sculk_apple",
    "farmersdelight:cabbage", "farmersdelight:onion", "farmersdelight:pie_crust",
    "farmersdelight:rice_bale", "farmersdelight:tomato", "farmersdelight:wheat_dough",
    "festive_delight:sugar_cane",
    "minecraft:apple", "minecraft:beetroot", "minecraft:carrot", "minecraft:chorus_fruit",
    "minecraft:glow_berries", "minecraft:melon_slice", "minecraft:potato", "minecraft:pumpkin",
    "minecraft:sweet_berries", "minecraft:wheat",
    "miners_delight:cave_carrot",
    "mynethersdelight:ghast_dough", "mynethersdelight:golden_egg",
    "oceanic_delight:sea_grape",
    "sons_of_sins:flesh_of_demise", "sons_of_sins:heart", "sons_of_sins:muscle", "sons_of_sins:ribs",
}
STORAGE_RECIPE_MARKERS = ("unpack", "uncompress", "from_crate", "from_storage", "storage/", "thatch_revert")
RECIPE_REVERSAL_MARKERS = ("from_slices", "uncraft", "bucket_alt")
INGREDIENT_OUTPUTS = {"alexscaves:block_of_frosting", "unusualend:chorus_petal"}
NON_MEALS = {
    "minecraft:melon", "supplementaries:soap", "scp_ultimate:syringe",
    "alexscaves:gingerbarrel", "alexscaves:licoroot", "alexscaves:licoroot_sprout",
    "alexscaves:peppermint_powder", "alexscaves:sugar_glass",
}


def _recipes():
    found = {}
    for source, name, data in recipe_sources():
        parts = name.split("/")
        ident = parts[1] + ":" + "/".join(parts[3:])[:-5]
        if "!" not in source:
            found[ident] = [(source, data)]
        else:
            found.setdefault(ident, []).append((source.split("!")[0], data))
    return found


@lru_cache(maxsize=None)
def _source_mod_id(source):
    if source.startswith(("client-1.20.1-", "datapacks/", "kubejs/")):
        return None
    with ZipFile(MODS / source) as jar:
        try:
            metadata = jar.read("META-INF/mods.toml").decode("utf-8")
        except KeyError:
            return None
    match = re.search(r'(?m)^modId\s*=\s*"([^"]+)"', metadata)
    return match.group(1) if match else None


def _conditional_recipe(data):
    if data.get("type") != "forge:conditional":
        recipe = dict(data)
        conditions = recipe.pop("conditions", [])
        return [(recipe, conditions)]
    variants = []
    for entry in data.get("recipes", []):
        if not isinstance(entry, dict) or not isinstance(entry.get("recipe"), dict):
            continue
        conditions = entry.get("conditions", [])
        for recipe, nested_conditions in _conditional_recipe(entry["recipe"]):
            variants.append((recipe, conditions + nested_conditions))
    return variants


def _outputs(recipe):
    if recipe.get("type") in SPECIAL_CRAFTING:
        return SPECIAL_CRAFTING[recipe["type"]][0]
    values = recipe.get("result", recipe.get("results", recipe.get("output", [])))
    if isinstance(values, str):
        return [values]
    if isinstance(values, dict):
        values = [values]
    if not isinstance(values, list):
        return []
    return sorted({value["item"] for value in values
                   if isinstance(value, dict) and isinstance(value.get("item"), str)})


def _ingredient_count(recipe):
    if recipe["type"] in SPECIAL_CRAFTING:
        return SPECIAL_CRAFTING[recipe["type"]][1]
    if recipe["type"] == "minecraft:crafting_shaped":
        return sum(char != " " for row in recipe.get("pattern", []) for char in row)
    return len(recipe.get("ingredients", []))


def unpacks_storage(recipe):
    if _ingredient_count(recipe) != 1:
        return False
    inputs = recipe.get("ingredients") or list(recipe.get("key", {}).values())
    return bool(re.search(r'(?:crate|sack|bale|storage_block|_block"|:block_of_|_bag")',
                          json.dumps(inputs)))

# Bottled and canned drinks whose names don't say so.
OTHER_DRINKS = ("faithfulbackrooms:almond_water",)


def _decision(ident, outputs):
    if any(marker in ident for marker in STORAGE_RECIPE_MARKERS):
        return "storage_or_reversal", "keep", "Storage unpacking or recipe reversal is not meal preparation."
    if any(marker in ident for marker in RECIPE_REVERSAL_MARKERS):
        return "storage_or_reversal", "keep", "Slice assembly or a recipe reversal stays in ordinary crafting."
    if any(output in INGREDIENT_OUTPUTS for output in outputs):
        return "raw_or_intermediate", "keep", "An edible recipe ingredient stays in ordinary crafting."
    output = outputs[0]
    path = output.split(":", 1)[1]
    if output in NON_MEALS or (output.startswith("alexscaves:") and
            (path.startswith("block_of_") or path.endswith(
                ("_block", "_slab", "_stairs", "_wall", "_door", "_bricks")))):
        return "non_meal", "keep", "Building materials and non-meal items remain in crafting."
    if output in RAW_OR_INTERMEDIATE:
        return "raw_or_intermediate", "keep", "Raw produce or a food ingredient stays in ordinary crafting."
    if output in OTHER_DRINKS or output not in BUCKET_MEALS and (path.endswith("_juice") or path.endswith("_tea")
                                       or path.endswith("_bottle") or path.endswith("_bucket")):
        return "drink", "keep", "Drinks remain outside the skillet and use their drink-station recipes."
    if "dough" in path or "pie_crust" in path:
        return "intermediate", "keep", "Dough and crust are intermediate ingredients, not finished dishes."
    return "prepared_food", "move", "Finished edible crafting-table food moves to the skillet."


def audit():
    snapshot = json.loads(FOOD_CENSUS.read_text())["items"]
    food_ids = {row["id"] for row in snapshot}
    food_ids.update(json.loads((ROOT / "tools/bounty-backport-compat/coverage.json")
                               .read_text())["food_objective_exclusions"])
    # Placeable pies and feasts are not edible items, but their recipes are still meals.
    food_ids.update(json.loads(REVIEWED_TIERS.read_text()))
    drinks = {row["id"] for row in snapshot if row["use_animation"] == "DRINK"}
    drinks.update(entry[0] for entry in tomllib.loads(
        (ROOT / "server-config/config/thirst/item_settings.toml").read_text())["Drinks"]["drinks"])
    recipes = _recipes()
    candidates = {}
    for ident, variants in sorted(recipes.items()):
        for source, original in variants:
            for recipe, conditions in _conditional_recipe(original):
                if recipe.get("type") not in CRAFTING_TYPES | set(SPECIAL_CRAFTING):
                    continue
                outputs = sorted(set(_outputs(recipe)) & food_ids)
                if not outputs:
                    continue
                candidate = candidates.setdefault(ident, {
                    "id": ident,
                    "outputs": set(),
                    "variants": [],
                })
                candidate["outputs"].update(outputs)
                candidate["variants"].append({
                    "source": source,
                    "source_mod_id": _source_mod_id(source),
                    "type": recipe["type"],
                    "ingredient_slots": _ingredient_count(recipe),
                    "conditions": conditions,
                    "recipe": recipe,
                })
    for candidate in candidates.values():
        candidate["outputs"] = sorted(candidate["outputs"])
        candidate["variants"].sort(key=lambda variant: variant["source"])
        classification, decision, reason = _decision(candidate["id"], candidate["outputs"])
        if drinks.intersection(candidate["outputs"]):
            classification, decision, reason = "drink", "keep", "Drink crafting is unchanged."
        elif any(unpacks_storage(v["recipe"]) for v in candidate["variants"]):
            classification, decision, reason = "storage_or_reversal", "keep", "Unpacks stored food."
        candidate["classification"] = classification
        candidate["decision"] = decision
        candidate["decision_reason"] = reason
    conflicts = [
        {"id": ident, "sources": sorted(v["source"] for v in candidate["variants"])}
        for ident, candidate in sorted(candidates.items())
        if len(candidate["variants"]) > 1
    ]
    return {
        "source": "tools/food-catalog/registry_snapshot.json",
        "candidate_count": len(candidates),
        "recipe_variant_count": sum(len(candidate["variants"]) for candidate in candidates.values()),
        "unique_edible_outputs": len({item for candidate in candidates.values() for item in candidate["outputs"]}),
        "recipe_id_conflicts": conflicts,
        "recipes": list(candidates.values()),
    }


def write_report():
    report = audit()
    REPORT.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n")
    return report


if __name__ == "__main__":
    result = write_report()
    print(f"Wrote {REPORT.relative_to(ROOT)}: {result['candidate_count']} candidates, "
          f"{result['unique_edible_outputs']} distinct edible outputs, "
          f"{len(result['recipe_id_conflicts'])} conflicting recipe ids")
