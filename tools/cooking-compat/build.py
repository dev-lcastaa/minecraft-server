#!/usr/bin/env python3
"""Build the cooking overlay from the installed jars, without editing shared files."""
from copy import deepcopy
from collections import defaultdict
import json
from pathlib import Path
import tomllib
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
PACK = ROOT / "server-config/new-world/datapacks/cooking-compat"
THIRST_SETTINGS = [ROOT / "server-config/config/thirst/item_settings.toml",
                   ROOT / "client-config/config/thirst/item_settings.toml"]
KETTLE_INPUTS = 4
HONEY = {"item": "minecraft:honey_bottle"}


def dump(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, sort_keys=True) + "\n")


def catalog():
    recipes = {}
    for path in sorted((ROOT / "mods").glob("*.jar")):
        with ZipFile(path) as jar:
            for name in sorted(jar.namelist()):
                parts = name.split("/")
                if len(parts) < 4 or parts[0] != "data" or parts[2] != "recipes" or not name.endswith(".json"):
                    continue
                try:
                    data = json.loads(jar.read(name))
                except (ValueError, UnicodeDecodeError):
                    continue
                ident = parts[1] + ":" + "/".join(parts[3:])[:-5]
                if data.get("type") == "forge:conditional":
                    # Preserve the original enable/mod/tag conditions on the
                    # actual serializer rather than registering a wrapper.
                    if len(data.get("recipes", [])) != 1:
                        continue
                    wrapped = data["recipes"][0]
                    data = deepcopy(wrapped["recipe"])
                    data["conditions"] = wrapped["conditions"]
                recipes[ident] = data
    return recipes


def ingredients(recipe):
    if recipe["type"] == "minecraft:crafting_shaped":
        return [deepcopy(recipe["key"][char]) for row in recipe["pattern"] for char in row if char != " "]
    return deepcopy(recipe["ingredients"])


CHEF = json.loads(Path(__file__).with_name("chef_drinks.json").read_text())
HOT = ("coffee", "hot_cocoa", "apple_cider", "matcha_latte", "mocha", "acorn_latte")


def hot_drink(item):
    path = item.split(":")[-1]
    if "iced" in path:
        return False
    return path.endswith("_tea") or path.endswith(HOT)


def drink_item(item):
    path = item.split(":")[-1]
    # Spiced Apple Cider is already spiced, so it gets no kettle upgrade of its own.
    if path == "spiced_apple_cider":
        return False
    if item.startswith("kubejs:") and path in CHEF["drinks"]:
        return True
    if item.startswith("farmersrespite:") and path.removeprefix("long_").removeprefix("strong_") in (
            "coffee", "apple_cider", "hot_cocoa"):
        return True
    return "juice" in path or path.endswith("_tea") or path in ("matcha_latte", "berry_matcha_latte")


def sync_thirst_settings(variants):
    """Keep Thirst's generated thirst_nourished rows in step with the variant items on both sides."""
    rows = sorted(f'\t\t["{v["id"]}", {v["hydration"]}, {v["quenching"]}],' for v in variants)
    for path in THIRST_SETTINGS:
        lines = path.read_text().split("\n")
        generated = [i for i, line in enumerate(lines) if line.startswith('\t\t["kubejs:thirst_nourished_')]
        if not generated or generated != list(range(generated[0], generated[-1] + 1)):
            raise ValueError(f"thirst_nourished rows must be one contiguous block: {path}")
        lines[generated[0]:generated[-1] + 1] = rows
        path.write_text("\n".join(lines))


def item_models(items):
    remaining = set(items)
    models = {}
    for item in tuple(remaining):
        if item.startswith("kubejs:"):
            model = json.loads((ROOT / "client-config/kubejs/assets/kubejs/models/item"
                                / (item[7:] + ".json")).read_text())
            models[item] = {"parent": model["parent"], "texture": model["textures"]["layer0"]}
            remaining.remove(item)
    for path in sorted((ROOT / "mods").glob("*.jar")):
        with ZipFile(path) as jar:
            for item in tuple(remaining):
                namespace, name = item.split(":")
                model_path = f"assets/{namespace}/models/item/{name}.json"
                try:
                    model = json.loads(jar.read(model_path))
                except KeyError:
                    continue
                texture = model.get("textures", {}).get("layer0")
                if texture is None:
                    raise ValueError(f"Drink item has no layer0 texture: {item}")
                models[item] = {
                    "parent": model.get("parent", "minecraft:item/generated"),
                    "texture": texture,
                }
                remaining.remove(item)
        if not remaining:
            break
    if remaining:
        raise ValueError(f"Drink items have no item model: {sorted(remaining)}")
    return models


def cutting_audit():
    definitions = []
    tags = defaultdict(list)
    known = set()
    for path in sorted((ROOT / "mods").glob("*.jar")):
        with ZipFile(path) as jar:
            for name in jar.namelist():
                if name.startswith("assets/") and name.endswith("/lang/en_us.json"):
                    for key in json.loads(jar.read(name)):
                        parts = key.split(".")
                        if len(parts) == 3 and parts[0] in ("item", "block") and parts[1] != "minecraft":
                            known.add(parts[1] + ":" + parts[2])
                parts = name.split("/")
                if not name.endswith(".json") or len(parts) < 4 or parts[0] != "data":
                    continue
                if parts[2:4] == ["tags", "items"]:
                    data = json.loads(jar.read(name))
                    ident = parts[1] + ":" + "/".join(parts[4:])[:-5]
                    if data.get("replace"):
                        tags[ident] = []
                    tags[ident].extend(data["values"])
                if parts[2] == "recipes":
                    try:
                        data = json.loads(jar.read(name))
                    except ValueError:
                        continue
                    for recipe in [data] + [r.get("recipe", {}) for r in data.get("recipes", [])]:
                        if recipe.get("type") == "farmersdelight:cutting":
                            definitions.append({"source": name, "recipe": recipe})
    vanilla_saplings = {
        "minecraft:" + name for name in
        ("oak_sapling", "spruce_sapling", "birch_sapling", "jungle_sapling",
         "acacia_sapling", "dark_oak_sapling", "cherry_sapling", "mangrove_propagule")
    }
    tags["minecraft:saplings"].extend(sorted(vanilla_saplings))
    known.update(vanilla_saplings | {"minecraft:charcoal", "minecraft:chorus_fruit"})

    def expand(value, seen=None):
        seen = set() if seen is None else seen
        if isinstance(value, list):
            return set().union(*(expand(v, seen) for v in value)) if value else set()
        if isinstance(value, dict):
            if "item" in value:
                return {value["item"]}
            if "id" in value:
                return expand(value["id"], seen)
            if "tag" in value:
                return expand("#" + value["tag"], seen)
            return set()
        if isinstance(value, str):
            if not value.startswith("#"):
                return {value}
            ident = value[1:]
            if ident in seen:
                return set()
            return expand(tags.get(ident, []), seen | {ident})
        return set()

    covered = set().union(*(expand(d["recipe"]["ingredients"]) for d in definitions))
    return definitions, known, covered, expand


def chef_effect(variant):
    """Kettle upgrades of a chef drink keep its effect, one minute longer."""
    effect = CHEF["effects"].get(variant["base_item"].removeprefix("kubejs:"))
    if not effect:
        return ""
    name, seconds = effect
    return f".food(food => food.hunger(0).saturation(0).alwaysEdible().effect('{name}', {(seconds + 60) * 20}, 0, 1.0))"


def build():
    originals = catalog()
    for name, inputs in CHEF["drinks"].items():
        originals["kubejs:chef/" + name] = {
            "type": "minecraft:crafting_shapeless", "ingredients": [{"item": i} for i in inputs],
            "result": {"item": "kubejs:" + name, "count": 4},
        }
    replacements = {}
    removals = []
    fluids = {}
    provenance = {}
    copper_pot_recipes = {}
    juice_items = set()
    monster_items = set()
    items = {}
    thirst_drink_rows = tomllib.loads(
        (ROOT / "server-config/config/thirst/item_settings.toml").read_text()
    )["Drinks"]["drinks"]
    thirst_drinks = {row[0]: (row[1], row[2]) for row in thirst_drink_rows}
    variants = []
    native_cutting, known_items, covered_cutting, expand_ingredient = cutting_audit()
    candidate_audit = {}

    def add(ident, data, source=None):
        replacements[ident] = data
        if source:
            provenance[ident] = source

    def tag(ident, values):
        namespace, name = ident.split(":")
        dump(PACK / f"data/{namespace}/tags/items/{name}.json", {"replace": False, "values": values})

    raw = ["oceanic_delight:squid_tentacles", "oceanic_delight:glow_squid_tentacles", "miners_delight:tentacles"]
    cooked = ["oceanic_delight:grilled_squid_tentacles", "miners_delight:baked_tentacles"]
    tag("cooking_compat:raw_tentacles", raw)
    tag("cooking_compat:cooked_tentacles", cooked)
    tag("forge:tentacles", ["miners_delight:tentacles"])
    tag("forge:foods/tentacles", raw[:2] + cooked[:1])
    # Do not broaden the native smelting inputs: that creates two competing
    # furnace recipes for the same raw item.
    for ident, data in originals.items():
        if ident.split(":")[0] not in ("oceanic_delight", "miners_delight", "minersdelight"):
            continue
        if data.get("type") not in ("minecraft:crafting_shaped", "minecraft:crafting_shapeless", "farmersdelight:cooking"):
            continue

        def exchange(value):
            if isinstance(value, list):
                return [exchange(v) for v in value]
            if isinstance(value, dict):
                if value.get("item") in raw:
                    return {"tag": "cooking_compat:raw_tentacles"}
                if value.get("item") in cooked:
                    return {"tag": "cooking_compat:cooked_tentacles"}
                return {key: exchange(val) for key, val in value.items()}
            return value

        updated = deepcopy(data)
        for field in ("ingredients", "key"):
            if field in updated:
                updated[field] = exchange(updated[field])
        if updated != data:
            result = updated.get("result", {})
            if isinstance(result, dict) and isinstance(result.get("item"), str):
                result_id = result["item"]
                if result_id.split(":")[0] != ident.split(":")[0]:
                    condition = {"type": "forge:item_exists", "item": result_id}
                    conditions = updated.setdefault("conditions", [])
                    if condition not in conditions:
                        conditions.append(condition)
            add(ident, updated, ident)

    def cutting(name, ingredient, output, count):
        add("cooking_compat:cutting/" + name, {
            "type": "farmersdelight:cutting", "ingredients": [ingredient],
            "tool": {"tag": "forge:tools/knives"},
            "result": [{"item": output, "count": count}],
        })

    # String -> wool uses four string; two wool -> three carpets. These
    # deliberately lossy yields cannot multiply string via crafting loops.
    cutting("cobweb", {"item": "minecraft:cobweb"}, "minecraft:string", 1)
    cutting("wool", {"tag": "minecraft:wool"}, "minecraft:string", 2)
    cutting("carpet", {"tag": "minecraft:wool_carpets"}, "minecraft:string", 1)
    cutting("flax", {"item": "supplementaries:flax"}, "minecraft:string", 1)
    cutting("rope", {"item": "supplementaries:rope"}, "minecraft:string", 1)
    # Mirror shipped raw butchering yields after cooking, with no extra bone
    # rolls and no second recipe for already-covered raw meat.
    thermal = defaultdict(set)
    for recipe in originals.values():
        if recipe.get("type") in ("minecraft:smelting", "minecraft:smoking", "minecraft:campfire_cooking"):
            ingredient = recipe.get("ingredient", {})
            if isinstance(ingredient, dict) and "item" in ingredient and isinstance(recipe.get("result"), str):
                thermal[ingredient["item"]].add(recipe["result"])
    meat_outputs = {
        "minecraft:beef": "minecraft:cooked_beef",
        "minecraft:porkchop": "minecraft:cooked_porkchop",
        "minecraft:mutton": "minecraft:cooked_mutton",
        "minecraft:chicken": "minecraft:cooked_chicken",
        "minecraft:rabbit": "minecraft:cooked_rabbit",
        "minecraft:cod": "minecraft:cooked_cod",
        "minecraft:salmon": "minecraft:cooked_salmon",
        "farmersdelight:minced_beef": "farmersdelight:cooked_minced_beef",
        "farmersdelight:bacon": "farmersdelight:cooked_bacon",
        "farmersdelight:chicken_cuts": "farmersdelight:cooked_chicken_cuts",
        "farmersdelight:cod_slice": "farmersdelight:cooked_cod_slice",
        "farmersdelight:salmon_slice": "farmersdelight:cooked_salmon_slice",
    }
    cooked_meats = {}
    for native in native_cutting:
        recipe = native["recipe"]
        meat = [result for result in recipe["result"] if result.get("item") in meat_outputs]
        if len(meat) != 1:
            continue
        result = meat[0]
        for raw in expand_ingredient(recipe["ingredients"]):
            for cooked_meat in thermal[raw] - covered_cutting:
                if cooked_meat in known_items:
                    cooked_meats[cooked_meat] = (meat_outputs[result["item"]], result.get("count", 1))
    for meat, (output, count) in cooked_meats.items():
        cutting(meat.split(":")[1], {"item": meat}, output, count)
    candidate_audit["cooked_meat_gaps"] = sorted(cooked_meats)

    plantable = (expand_ingredient({"tag": "minecraft:saplings"}) & known_items) - covered_cutting
    saplings = sorted(item for item in plantable if item.endswith("_sapling") or item == "minecraft:mangrove_propagule")
    tag("cooking_compat:unprocessed_saplings", [{"id": item, "required": False} for item in saplings])
    cutting("saplings", {"tag": "cooking_compat:unprocessed_saplings"}, "minecraft:stick", 1)
    candidate_audit["saplings_added"] = saplings
    candidate_audit["tree_seeds_not_woody_saplings"] = sorted(plantable - set(saplings))
    candidate_audit["saplings_already_covered"] = sorted(expand_ingredient({"tag": "minecraft:saplings"}) & covered_cutting)

    # Audit every existing one-input dye craft, not just a chosen flower list.
    # Subtract all native cutting inputs, including arrays and recursively
    # resolved tags. Ambiguous fruits/materials with conflicting dye recipes
    # are deliberately not assigned an arbitrary cutting output.
    dyes = defaultdict(set)
    dye_sources = {}
    for source, recipe in originals.items():
        if recipe.get("type") not in ("minecraft:crafting_shaped", "minecraft:crafting_shapeless"):
            continue
        output = recipe.get("result", {})
        if not isinstance(output, dict) or not output.get("item", "").endswith("_dye"):
            continue
        inputs = ingredients(recipe)
        if len(inputs) == 1:
            for item in (expand_ingredient(inputs) & known_items) - covered_cutting:
                dyes[item].add((output["item"], output.get("count", 1)))
                dye_sources.setdefault(item, (source, recipe.get("conditions")))
    candidate_audit["dye_processing_added"] = {}
    candidate_audit["ambiguous_dyes_not_added"] = {}
    for item, outputs in sorted(dyes.items()):
        if len(outputs) != 1:
            candidate_audit["ambiguous_dyes_not_added"][item] = sorted(outputs)
            continue
        output, count = next(iter(outputs))
        name = item.replace(":", "_") + "_dye"
        cutting(name, {"item": item}, output, count)
        source, conditions = dye_sources[item]
        ident = "cooking_compat:cutting/" + name
        provenance[ident] = source
        if conditions:
            replacements[ident]["conditions"] = deepcopy(conditions)
        candidate_audit["dye_processing_added"][item] = {"item": output, "count": count}

    non_food = {"chorus_crate", "chorus_fruit_from_crate", "endstone_stove", "shulker_bowl"}
    for ident, recipe in originals.items():
        if not ident.startswith("endersdelight:"):
            continue
        kind = recipe.get("type")
        if kind == "farmersdelight:cooking":
            updated = deepcopy(recipe)
            updated["type"] = "dungeonsdelight:monster_cooking"
            add(ident, updated, ident)
            monster_items.add(recipe["result"]["item"])
        elif kind in ("minecraft:crafting_shaped", "minecraft:crafting_shapeless"):
            name = ident.split(":")[1]
            if name in non_food or name == "chorus_juice":
                continue
            inputs = ingredients(recipe)
            updated = {
                "type": "dungeonsdelight:monster_cooking", "ingredients": inputs,
                "result": deepcopy(recipe["result"]), "cookingtime": 200,
                "experience": 1.0, "recipe_book_tab": "meals",
            }
            if {"item": "endersdelight:shulker_bowl"} in inputs:
                inputs.remove({"item": "endersdelight:shulker_bowl"})
                updated["container"] = {"item": "endersdelight:shulker_bowl"}
            if len(inputs) > 6:
                if name != "chorus_pie":
                    raise ValueError(f"unhandled monster pot capacity: {ident}")
                # The original pie requires nine ingredients, while the
                # Monster Pot has six slots. Both steps remain Monster Pot
                # recipes and consume every original ingredient exactly once.
                mix = "kubejs:chorus_pie_filling"
                items[mix] = "Chorus Pie Filling"
                first = inputs[:6]
                updated["ingredients"] = [{"item": mix}] + inputs[6:]
                add("cooking_compat:monster_cooking/chorus_pie_filling", {
                    "type": "dungeonsdelight:monster_cooking", "ingredients": first,
                    "result": {"item": mix}, "cookingtime": 200,
                    "experience": 0, "recipe_book_tab": "misc",
                }, ident)
            add(ident, updated, ident)
            monster_items.add(recipe["result"]["item"])

    portable_recipes = dict(originals)
    portable_recipes.update(replacements)
    for source, recipe in sorted(portable_recipes.items()):
        if recipe.get("type") != "dungeonsdelight:monster_cooking":
            continue
        result = recipe.get("result", {})
        if not isinstance(result, dict) or drink_item(result.get("item", "")):
            continue
        alias = "cooking_compat:copper_pot/" + source.replace(":", "/")
        portable = deepcopy(recipe)
        portable["type"] = "farmersdelight:cooking"
        add(alias, portable, source)
        copper_pot_recipes[alias] = source

    # The kettle's 2x2 grid (hydration-compat kettle_slots) accepts four item
    # ingredients and fluid outputs. Private, unbottleable intermediate fluids
    # preserve larger recipes' ingredient multiplicities without pretending
    # Ingredient.count works.
    for ident, recipe in originals.items():
        result = recipe.get("result", {})
        if not isinstance(result, dict) or not (drink_item(result.get("item", ""))
                                                or ident.startswith("kubejs:chef/")):
            continue
        if recipe.get("type") not in ("minecraft:crafting_shaped", "minecraft:crafting_shapeless",
                                     "farmersdelight:cooking", "dungeonsdelight:monster_cooking"):
            continue
        juice_items.add(result["item"])
        inputs = ingredients(recipe)
        container = deepcopy(recipe.get("container", {"item": "minecraft:glass_bottle"}))
        inputs = [i for i in inputs if i != {"item": container["item"]}]
        if not inputs:
            raise ValueError(f"juice has no brewing ingredients: {ident}")
        servings = result.get("count", 1)
        # processBrewing keeps the entire tank's volume, regardless of the
        # recipe's declared result amount, while consuming ingredients once.
        # Require a full 1000 mB tank and divide it into the original yield;
        # 250 mB bases would otherwise quadruple a one-serving recipe.
        volume = 1000
        if volume % servings:
            raise ValueError(f"juice yield cannot divide kettle tank: {ident}")
        stem = ident.replace(":", "_").replace("/", "_")
        base = "minecraft:water"
        for index in range(0, len(inputs), KETTLE_INPUTS):
            last = index + KETTLE_INPUTS >= len(inputs)
            fluid = "kubejs:juice_" + stem + ("_ready" if last else f"_stage_{index // KETTLE_INPUTS + 1}")
            fluids[fluid] = (result["item"].split(":")[1].replace("_", " ").title()
                             + ("" if last else " (Brewing)"))
            brew = {
                "type": "farmersrespite:brewing",
                "base": {"fluid": base, "count": volume},
                "result": {"fluid": fluid, "count": volume},
                "ingredients": inputs[index:index + KETTLE_INPUTS],
                "brewingtime": recipe.get("cookingtime", 200),
                "experience": recipe.get("experience", 0.35) if last else 0,
            }
            if "conditions" in recipe:
                brew["conditions"] = deepcopy(recipe["conditions"])
            stage_id = ident if index == 0 else "cooking_compat:brewing/" + stem + f"_{index // KETTLE_INPUTS + 1}"
            add(stage_id, brew, ident)
            base = fluid
        # Batch output (e.g. four aloe juices) is poured one container at a
        # time. Never return four filled bottles for one empty bottle.
        pour_output = deepcopy(result)
        pour_output["count"] = 1
        pour = {
            "type": "farmersrespite:kettle_pouring", "fluid": base, "amount": volume // servings,
            "container": container, "output": pour_output,
        }
        if "conditions" in recipe:
            pour["conditions"] = deepcopy(recipe["conditions"])
        add("cooking_compat:pouring/" + stem, pour, ident)

    for recipe in originals.values():
        outputs = recipe.get("results", []) + [recipe.get("result", {}), recipe.get("output", {})]
        for output in outputs:
            item = output.get("item", "") if isinstance(output, dict) else ""
            if drink_item(item):
                juice_items.add(item)

    # Existing Delightful/Farmer's Respite brewing and pouring already use
    # the real kettle serializers and remain intact. Remove non-kettle
    # integrations by exact ID, never replaceInput/replaceOutput.
    # Create already brews this tea as a fluid; use that registered fluid,
    # not a second ingredient recipe with different costs.
    add("cooking_compat:pouring/builders_tea", {
        "type": "farmersrespite:kettle_pouring", "fluid": "create:tea", "amount": 250,
        "container": {"item": "minecraft:glass_bottle"},
        "output": {"item": "create:builders_tea", "count": 1},
    }, "create:filling/builders_tea")
    kettle_items = {
        r["output"]["item"] for r in list(originals.values()) + list(replacements.values())
        if r.get("type") == "farmersrespite:kettle_pouring" and isinstance(r.get("output"), dict)
    }
    pouring_sources = defaultdict(list)
    for ident, recipe in list(originals.items()) + list(replacements.items()):
        output = recipe.get("output", {})
        item = output.get("item") if isinstance(output, dict) else None
        if (recipe.get("type") != "farmersrespite:kettle_pouring"
                or item not in juice_items & thirst_drinks.keys()):
            continue
        source = {
            "fluid": recipe["fluid"],
            "amount": recipe["amount"],
            "container": deepcopy(recipe.get("container", {"item": "minecraft:glass_bottle"})),
            "conditions": deepcopy(recipe.get("conditions")),
        }
        source_key = json.dumps(source, sort_keys=True)
        if all(json.dumps(existing, sort_keys=True) != source_key for existing in pouring_sources[item]):
            pouring_sources[item].append(source)

    variant_models = item_models(juice_items & thirst_drinks.keys())
    ready_fluids = defaultdict(list)
    for item in sorted(juice_items & thirst_drinks.keys()):
        sources = pouring_sources[item]
        if not sources:
            raise ValueError(f"Configured tea/juice has no kettle pouring source: {item}")
        namespace, path = item.split(":")
        is_tea = hot_drink(item)
        ingredient = "festive_delight:cinnamon_powder" if is_tea else "minecraft:sugar"
        verb = "Spiced" if is_tea else "Sweetened"
        strong = path.startswith("strong_")
        name = path.removeprefix("strong_").replace("_", " ").title()
        display = f"Strong {verb} {name}" if strong else f"{verb} {name}"
        variant_id = "kubejs:thirst_nourished_" + item.replace(":", "_").replace("/", "_")
        variants.append({
            "id": variant_id,
            "base_item": item,
            "display_name": display,
            "strong": strong,
            "ingredient": ingredient,
            "hydration": thirst_drinks[item][0],
            "quenching": thirst_drinks[item][1],
            "source_fluids": sorted({source["fluid"] for source in sources}),
            "container": sources[0]["container"]["item"],
            **variant_models[item],
        })
        items[variant_id] = display

        for index, source in enumerate(sorted(sources, key=lambda value: json.dumps(value, sort_keys=True)), 1):
            stem = variant_id.split(":")[1]
            fluid = f"kubejs:{stem}_ready_{index}"
            fluids[fluid] = display + " (Thirst Nourished)"
            ready_fluids[variant_id].append((source, fluid))
            brew = {
                "type": "farmersrespite:brewing",
                "base": {"fluid": source["fluid"], "count": 1000},
                "result": {"fluid": fluid, "count": 1000},
                "ingredients": [{"item": ingredient}],
                "brewingtime": 200,
                "experience": 0.35,
            }
            pour = {
                "type": "farmersrespite:kettle_pouring",
                "fluid": fluid,
                "amount": source["amount"],
                "container": source["container"],
                "output": {"item": variant_id, "count": 1},
            }
            if source["conditions"] is not None:
                brew["conditions"] = deepcopy(source["conditions"])
                pour["conditions"] = deepcopy(source["conditions"])
            add(f"cooking_compat:thirst_nourished/{stem}_brew_{index}", brew)
            add(f"cooking_compat:thirst_nourished/{stem}_pour_{index}", pour)

    # Strong = honey, as in Farmer's Respite. Every Spiced/Sweetened drink has a
    # Strong form giving double Thirst Nourishment: brew the base drink with its
    # spice/sugar and honey in one go, or add honey to the finished upgrade.
    # Drinks with a native strong tea/juice reuse that Strong variant.
    native_strong = {
        recipe["base"]["fluid"]: recipe["result"]["fluid"] for recipe in originals.values()
        if recipe.get("type") == "farmersrespite:brewing" and recipe.get("ingredients") == [HONEY]
    }
    by_fluid = {(source["fluid"], source["amount"], json.dumps(source["container"], sort_keys=True)): (variant, fluid)
                for variant in variants if variant["strong"]
                for source, fluid in ready_fluids[variant["id"]]}
    for variant in [variant for variant in variants if not variant["strong"]]:
        stem = variant["id"].split(":")[1]
        targets = {}
        for source, ready in ready_fluids[variant["id"]]:
            key = (native_strong.get(source["fluid"]), source["amount"],
                   json.dumps(source["container"], sort_keys=True))
            targets[ready] = by_fluid.get(key)
        natives = {target[0]["id"] for target in targets.values() if target}
        if len(natives) > 1:
            raise ValueError(f"ambiguous native strong drink for {variant['id']}: {natives}")
        if natives:
            strong = next(target[0] for target in targets.values() if target)
        else:
            strong = {
                **variant,
                "id": "kubejs:thirst_nourished_strong_" + stem.removeprefix("thirst_nourished_"),
                "display_name": "Strong " + variant["display_name"],
                "strong": True,
                "source_fluids": [],
            }
            variants.append(strong)
            items[strong["id"]] = strong["display_name"]
        strong.setdefault("strengthens", []).append(variant["id"])
        for index, (source, ready) in enumerate(ready_fluids[variant["id"]], 1):
            if targets[ready]:
                fluid = targets[ready][1]
            else:
                fluid = f"kubejs:{stem}_strong_ready_{index}"
                fluids[fluid] = strong["display_name"] + " (Thirst Nourished)"
                pour = {
                    "type": "farmersrespite:kettle_pouring", "fluid": fluid, "amount": source["amount"],
                    "container": source["container"], "output": {"item": strong["id"], "count": 1},
                }
                if source["conditions"] is not None:
                    pour["conditions"] = deepcopy(source["conditions"])
                add(f"cooking_compat:thirst_nourished/{stem}_strong_pour_{index}", pour)
                strong["source_fluids"] = sorted(set(strong["source_fluids"]) | {source["fluid"]})
            for kind, base, inputs in (("strong_brew", source["fluid"], [{"item": variant["ingredient"]}, HONEY]),
                                       ("strengthen", ready, [HONEY])):
                brew = {
                    "type": "farmersrespite:brewing",
                    "base": {"fluid": base, "count": 1000},
                    "result": {"fluid": fluid, "count": 1000},
                    "ingredients": inputs,
                    "brewingtime": 200,
                    "experience": 0.35,
                }
                if source["conditions"] is not None:
                    brew["conditions"] = deepcopy(source["conditions"])
                add(f"cooking_compat:thirst_nourished/{stem}_{kind}_{index}", brew)

    # Golden tonics: one batch fills one bottle; sugar sweetens the finished golden brew.
    golden, sweet = ("kubejs:juice_golden_carrot_apple_tonic_ready",
                     "kubejs:juice_sweetened_golden_carrot_apple_tonic_ready")
    for fluid, base, inputs, item in (
            (golden, "minecraft:water", ["minecraft:golden_carrot", "minecraft:golden_apple",
                                         "minecraft:gold_nugget", "minecraft:glowstone_dust"],
             "kubejs:golden_carrot_apple_tonic"),
            (sweet, golden, ["minecraft:sugar"], "kubejs:sweetened_golden_carrot_apple_tonic")):
        name = item.split(":")[1]
        fluids[fluid] = name.replace("_", " ").title()
        add("cooking_compat:brewing/" + name, {
            "type": "farmersrespite:brewing", "base": {"fluid": base, "count": 1000},
            "result": {"fluid": fluid, "count": 1000}, "ingredients": [{"item": i} for i in inputs],
            "brewingtime": 200, "experience": 0.35,
        })
        add("cooking_compat:pouring/" + name, {
            "type": "farmersrespite:kettle_pouring", "fluid": fluid, "amount": 1000,
            "container": {"item": "minecraft:glass_bottle"}, "output": {"item": item, "count": 1},
        })

    brewing_keys = defaultdict(list)
    for ident, recipe in {**originals, **replacements}.items():
        if recipe.get("type") == "farmersrespite:brewing":
            key = json.dumps([recipe["base"], sorted(json.dumps(i, sort_keys=True) for i in recipe["ingredients"])],
                             sort_keys=True)
            brewing_keys[key].append(ident)
    clashes = {key: idents for key, idents in brewing_keys.items() if len(idents) > 1}
    if clashes:
        raise ValueError(f"kettle recipes share a fluid and ingredients: {clashes}")
    sync_thirst_settings(variants)

    for ident, recipe in originals.items():
        outputs = recipe.get("results", []) + [recipe.get("result", {}), recipe.get("output", {})]
        if any(isinstance(o, dict) and o.get("item") in juice_items & kettle_items for o in outputs):
            if ident not in replacements and recipe.get("type") not in ("farmersrespite:brewing", "farmersrespite:kettle_pouring"):
                removals.append(ident)

    # Native Doggy rice foods already implement IDogFoodHandler, including
    # bowl return on feeding. Keep those items rather than inventing dog food.
    tag("cooking_compat:dog_rice", ["doggytalents:uncooked_rice", "farmersdelight:rice"])
    rice = deepcopy(originals["doggytalents:uncooked_rice_bowl"])
    rice["ingredients"] = [
        {"tag": "cooking_compat:dog_rice"} if i == {"item": "doggytalents:uncooked_rice"} else i
        for i in rice["ingredients"]
    ]
    add("doggytalents:uncooked_rice_bowl", rice, "doggytalents:uncooked_rice_bowl")
    add("cooking_compat:dog_rice_bowl", {
        "type": "farmersdelight:cooking",
        "ingredients": [{"item": "doggytalents:uncooked_rice_bowl"}],
        "result": {"item": "doggytalents:rice_bowl"},
        "cookingtime": 100, "experience": 0.1, "recipe_book_tab": "meals",
    })
    tag("forge:fruits/banana", [{"id": "alexsmobs:banana", "required": False}])
    for flavor, ingredient in (("chocolate", {"item": "minecraft:cocoa_beans"}),
                               ("banana", {"tag": "forge:fruits/banana"})):
        add("cooking_compat:" + flavor + "_cake_slice", {
            "type": "minecraft:crafting_shapeless",
            "ingredients": [{"item": "farmersdelight:cake_slice"}, ingredient],
            "result": {"item": "abnormals_delight:" + flavor + "_cake_slice"},
            "conditions": [{"type": "forge:not", "value": {"type": "forge:mod_loaded", "modid": "neapolitan"}}],
        })

    salted_rice_ball = deepcopy(originals["mekanismdelight:salted_rice_ball"])
    salted_rice_ball["ingredients"] = [
        {"item": "mekanism:salt"} if ingredient == {"tag": "forge:dusts/salt"} else ingredient
        for ingredient in salted_rice_ball["ingredients"]
    ]
    salted_rice_ball.setdefault("conditions", []).append(
        {"type": "forge:item_exists", "item": "mekanism:salt"})
    add("mekanismdelight:salted_rice_ball", salted_rice_ball, "MekanismDelight salt rework")

    nut_butter = deepcopy(originals["delightful:food/cooking/nut_butter_bottle_from_salt"])
    nut_butter["ingredients"] = [
        {"item": "mekanism:salt"} if ingredient == {"tag": "forge:salt"} else ingredient
        for ingredient in nut_butter["ingredients"]
    ]
    nut_butter["conditions"] = [
        condition for condition in nut_butter.get("conditions", [])
        if not (isinstance(condition.get("value"), dict)
                and condition["value"].get("tag") == "forge:salt")
    ]
    nut_butter["conditions"].append({"type": "forge:item_exists", "item": "mekanism:salt"})
    add("delightful:food/cooking/nut_butter_bottle_from_salt", nut_butter, "Delightful salt rework")

    dump(PACK / "pack.mcmeta", {"pack": {"pack_format": 15, "description": "Cross-mod cutting, kettle juices and Ender Monster Pot recipes"}})
    for path in (PACK / "data").glob("*/recipes/**/*.json"):
        parts = path.relative_to(PACK / "data").parts
        ident = parts[0] + ":" + "/".join(parts[2:])[:-5]
        if ident not in replacements:
            path.unlink()
    for ident, recipe in replacements.items():
        namespace, name = ident.split(":")
        dump(PACK / f"data/{namespace}/recipes/{name}.json", recipe)
    script = (
        "// Generated by tools/cooking-compat/build.py from installed recipes.\n"
        "// Remove/re-add by ID: KubeJS 2001.6.5 can skip schema-less replacements.\n"
        "const COOKING_COMPAT_RECIPES = " + json.dumps(replacements, indent=2, sort_keys=True) + "\n"
        "const COOKING_COMPAT_REMOVALS = " + json.dumps(sorted(removals)) + "\n"
        + Path(__file__).with_name("recipe_runtime.js").read_text()
    )
    startup = (
        "// Generated by tools/cooking-compat/build.py. Restart both sides after installing.\n"
        "// No buckets or placeable blocks: intermediate brews cannot bypass the kettle.\n"
        "const COOKING_COMPAT_FLUIDS = " + json.dumps(fluids, indent=2, sort_keys=True) + "\n"
        "StartupEvents.registry('fluid', event => {\n"
        "  Object.keys(COOKING_COMPAT_FLUIDS).forEach(id => {\n"
        "    event.create(id).displayName(COOKING_COMPAT_FLUIDS[id]).thinTexture(0xAB6699).noBucket().noBlock()\n"
        "  })\n"
        "})\n"
        "StartupEvents.registry('item', event => {\n"
        "  event.create('kubejs:chorus_pie_filling').displayName('Chorus Pie Filling').texture('endersdelight:item/chorus_pie')\n"
        "  var drinkAnimation = Java.loadClass('net.minecraft.world.item.UseAnim').DRINK\n"
        "  " + "\n  ".join(
            "event.create(" + json.dumps(variant["id"]) + ")"
            + ".displayName(" + json.dumps(variant["display_name"]) + ")"
            + ".maxStackSize(16).parentModel(" + json.dumps(variant["parent"]) + ")"
            + ".texture(" + json.dumps(variant["texture"]) + ").glow(true)"
            + ".food(food => food.hunger(0).saturation(0).alwaysEdible())"
            + ".useAnimation(drinkAnimation)"
            + chef_effect(variant)
            for variant in variants
        ) + "\n"
        "})\n"
        # Food items hand nothing back on their own, so return the serving container here.
        "const COOKING_COMPAT_CONTAINERS = "
        + json.dumps({variant["id"]: variant["container"] for variant in variants}, sort_keys=True) + "\n"
        "ForgeEvents.onEvent('net.minecraftforge.event.entity.living.LivingEntityUseItemEvent$Finish', event => {\n"
        "  var container = COOKING_COMPAT_CONTAINERS[String(event.getItem().id)]\n"
        "  if (!container) return\n"
        "  var entity = event.getEntity()\n"
        "  if (!(entity instanceof Java.loadClass('net.minecraft.world.entity.player.Player'))) return\n"
        "  if (entity.isCreative()) return\n"
        "  if (event.getResultStack().isEmpty()) event.setResultStack(Item.of(container))\n"
        "  else if (!entity.level.isClientSide()) entity.give(Item.of(container))\n"
        "})\n"
    )
    tooltip = (
        "// Generated by tools/cooking-compat/build.py.\n"
        "ItemEvents.tooltip(event => {\n"
        "  event.add(" + json.dumps([variant["id"] for variant in variants if not variant["strong"]])
        + ", Text.aqua('Thirst Nourishment for 1:30.'))\n"
        "  event.add(" + json.dumps([variant["id"] for variant in variants if variant["strong"]])
        + ", Text.aqua('Thirst Nourishment for 3:00.'))\n"
        "  event.add('minecraft:honey_bottle', Text.gold('Causes Thirst for 45 seconds.'))\n"
        "  event.add(" + json.dumps(sorted(item for item in juice_items if "tea" in item or hot_drink(item)))
        + ", Text.gray('Comfort for 1 minute. Restores thirst, not hunger.'))\n"
        "  event.add(['doggytalents:rice_bowl', 'doggytalents:natto_rice'], Text.gray('Compatible with Doggy Talents food bowls; feeding returns the bowl.'))\n"
        "})\n"
    )
    for base in [ROOT / "server-config/kubejs", ROOT / "client-config/kubejs"]:
        for name, content in [("server_scripts/cooking_compat.js", script), ("startup_scripts/cooking_compat.js", startup),
                              ("client_scripts/cooking_compat_tooltips.js", tooltip)]:
            path = base / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
    dump(ROOT / "tools/cooking-compat/manifest.json", {
        "sources": provenance, "removals": sorted(removals),
        "copper_pot_recipes": copper_pot_recipes,
        "juice_items": sorted(juice_items), "monster_items": sorted(monster_items),
        "thirst_nourished_variants": variants,
        "conditional_food_limits": {
            "neapolitan:chocolate_cake": "Neapolitan is not installed; registered Abnormals Delight slices have fallback recipes.",
            "neapolitan:banana_cake": "Neapolitan is not installed; registered slices use Alex's Mobs bananas.",
            "cherry_soda": "Cherry Cream Soda is a 1.21.1/NeoForge Abnormals Delight 6.x feature requiring Environmental and Neapolitan. It is not registered in installed 1.20.1/Forge 5.0.1; adding dependencies alone cannot enable it.",
        },
        "fluids": fluids, "items": items, "recipe_count": len(replacements),
        "cutting_audit": {
            "native_definition_count": len(native_cutting),
            "native_distinct_source_count": len({d["source"] for d in native_cutting}),
            "native_expanded_ingredient_count": len(covered_cutting),
            **candidate_audit,
        },
    })
    print(f"Built {len(replacements)} recipes, {len(fluids)} fluids; {len(juice_items)} juice/tea drinks, "
          f"{len(variants)} thirst upgrades, {len(monster_items)} Monster Pot foods.")


if __name__ == "__main__":
    build()
