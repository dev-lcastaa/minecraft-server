"""Each animal's own cuts, and one signature dish for each."""

# id: (name, tag family or None)
CUTS = {
    "bison_ribs": ("Bison Ribs", "beef"),
    "bison_hump": ("Bison Hump", "beef"),
    "moose_haunch": ("Moose Haunch", "beef"),
    "gazelle_loin": ("Gazelle Loin", "mutton"),
    "gazelle_leg": ("Gazelle Leg", "mutton"),
    "gazelle_rack": ("Gazelle Rack", "mutton"),
    "tusklin_chop": ("Tusklin Chop", "pork"),
    "tusklin_ham": ("Tusklin Ham", "pork"),
    "tusklin_ribs": ("Tusklin Ribs", "pork"),
    "kangaroo_tail": ("Kangaroo Tail", None),
}

# A roasted strider's meat; Nether's Delight only has the raw slice.
STRIDER = "cooked_strider_slice"
STRIDER_NAME = "Cooked Strider Slice"

# id: (name, tier, returned container, cooking method, ingredients, count)
DISHES = {
    "bison_hump_roast": ("Bison Hump Roast", 4, "minecraft:bowl", "pot",
                         ["kubejs:bison_hump", "minecraft:potato", "minecraft:carrot", "farmersdelight:onion"], 1),
    "moose_hunters_pie": ("Moose Hunter's Pie", 3, None, "craft",
                          ["kubejs:moose_haunch", "farmersdelight:wheat_dough", "farmersdelight:onion",
                           "minecraft:sweet_berries"], 1),
    "spiced_gazelle_skewer": ("Spiced Gazelle Skewer", 2, "minecraft:stick", "craft",
                              ["kubejs:gazelle_loin", "farmersdelight:onion", "mynethersdelight:bullet_pepper",
                               "minecraft:stick"], 1),
    "glazed_tusklin_ham": ("Glazed Tusklin Ham", 4, "minecraft:bowl", "pot",
                           ["kubejs:tusklin_ham", "minecraft:honey_bottle", "minecraft:sweet_berries"], 1),
    "kangaroo_tail_soup": ("Kangaroo Tail Soup", 3, "minecraft:bowl", "pot",
                           ["kubejs:kangaroo_tail", "minecraft:carrot", "minecraft:potato", "farmersdelight:onion"], 1),
}

# hunger, saturation modifier, stack size; the chef specials' tiers.
TIERS = {1: (2, 0.375, 64), 2: (4, 0.375, 16), 3: (8, 0.53125, 8), 4: (10, 0.7, 4)}


def cooked(cut):
    return f"cooked_{cut}"


def item_ids():
    return [f"kubejs:{n}" for cut in CUTS for n in (cut, cooked(cut))] + [f"kubejs:{d}" for d in [*DISHES, STRIDER]]


def names():
    out = {}
    for cut, spec in CUTS.items():
        out[cut] = f"Raw {spec[0]}"
        out[cooked(cut)] = f"Cooked {spec[0]}"
    out.update({dish: spec[0] for dish, spec in DISHES.items()})
    out[STRIDER] = STRIDER_NAME
    return out


def reward_tiers():
    tiers = {}
    for cut, spec in CUTS.items():
        tiers[f"kubejs:{cut}"] = "tier_1"
        tiers[f"kubejs:{cooked(cut)}"] = "tier_1"
    tiers[f"kubejs:{STRIDER}"] = "tier_1"
    tiers.update({f"kubejs:{dish}": f"tier_{spec[1]}" for dish, spec in DISHES.items()})
    return tiers


def registry():
    """Rows for the startup script."""
    rows = []
    title = names()
    # Meat cuts are tier 1, raw or cooked, like the rest of the pack's.
    hunger, saturation, stack = TIERS[1]
    for cut in CUTS:
        for ident in (cut, cooked(cut)):
            rows.append({"id": ident, "name": title[ident], "hunger": hunger, "saturation": saturation,
                         "stack": stack, "meat": True})
    rows.append({"id": STRIDER, "name": STRIDER_NAME, "hunger": hunger, "saturation": saturation,
                 "stack": stack, "meat": True})
    for dish, spec in DISHES.items():
        hunger, saturation, stack = TIERS[spec[1]]
        rows.append({"id": dish, "name": spec[0], "hunger": hunger, "saturation": saturation, "stack": stack,
                     "container": spec[2]})
    return rows


def recipes():
    """Recipe JSON by id, and the item tags that let other mods' recipes take the cuts."""
    out, tags = {}, {}
    for cut, spec in CUTS.items():
        for method, ticks in (("smelting", 200), ("smoking", 100), ("campfire_cooking", 600)):
            out[f"kubejs:bac/{cooked(cut)}_{method}"] = {
                "type": f"minecraft:{method}", "ingredient": {"item": f"kubejs:{cut}"},
                "result": f"kubejs:{cooked(cut)}", "experience": 0.35, "cookingtime": ticks}
        for name, state in ((cut, "raw"), (cooked(cut), "cooked")):
            family = [f"forge:{state}_meat"] + ([f"forge:{state}_{spec[1]}"] if spec[1] else [])
            for tag in family:
                tags.setdefault(tag, []).append(f"kubejs:{name}")
    for method, ticks in (("smelting", 200), ("smoking", 100), ("campfire_cooking", 600)):
        out[f"kubejs:bac/{STRIDER}_{method}"] = {
            "type": f"minecraft:{method}", "ingredient": {"item": "mynethersdelight:strider_slice"},
            "result": f"kubejs:{STRIDER}", "experience": 0.35, "cookingtime": ticks}
    tags.setdefault("forge:cooked_meat", []).append(f"kubejs:{STRIDER}")
    for dish, spec in DISHES.items():
        _, _, container, method, ingredients, count = spec
        items = [{"item": i} for i in ingredients]
        result = {"item": f"kubejs:{dish}", "count": count}
        if method == "pot":
            recipe = {"type": "farmersdelight:cooking", "ingredients": items, "result": result,
                      "container": {"item": container}, "cookingtime": 200, "experience": 1,
                      "recipe_book_tab": "meals"}
        else:
            recipe = {"type": "minecraft:crafting_shapeless", "ingredients": items, "result": result}
        out[f"kubejs:bac/{dish}"] = recipe
    out["kubejs:bac/bison_ribs_mince"] = {
        "type": "farmersdelight:cutting", "ingredients": [{"item": "kubejs:bison_ribs"}],
        "tool": {"tag": "forge:tools/knives"},
        "result": [{"item": "alexsdelight:bison_mince", "count": 2}, {"item": "minecraft:bone", "count": 1}]}
    return out, tags
