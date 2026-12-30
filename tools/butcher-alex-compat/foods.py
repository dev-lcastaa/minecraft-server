"""Each animal's own cuts, and one signature dish for each."""

# id: (name, hunger raw, hunger cooked, tag family or None, Krea icon prompt)
CUTS = {
    "bison_ribs": ("Bison Ribs", 3, 8, "beef", "a rack of thick bison ribs with long curved bones, dark red meat"),
    "bison_hump": ("Bison Hump", 4, 9, "beef", "a rounded boneless bison hump roast, dark red meat with a white fat cap"),
    "moose_haunch": ("Moose Haunch", 4, 9, "beef", "a very large moose leg haunch with one thick bone sticking out, deep purple red meat"),
    "gazelle_loin": ("Gazelle Loin", 2, 6, "mutton", "a slim long lean gazelle tenderloin, bright rose red meat"),
    "gazelle_leg": ("Gazelle Leg", 3, 7, "mutton", "a slender gazelle leg of meat with a long thin shin bone"),
    "gazelle_rack": ("Gazelle Rack", 3, 7, "mutton", "a small crown of thin gazelle rib chops with slender white bones"),
    "tusklin_chop": ("Tusklin Chop", 3, 7, "pork", "a thick boar chop with a curved bone, pink meat and blue grey rind"),
    "tusklin_ham": ("Tusklin Ham", 4, 10, "pork", "a big round boar ham with blue grey bristly rind and a bone knob"),
    "tusklin_ribs": ("Tusklin Ribs", 3, 8, "pork", "a slab of short boar spare ribs, pink meat with blue grey rind edge"),
    "kangaroo_tail": ("Kangaroo Tail", 3, 7, None, "a thick tapered kangaroo tail cut into joined segments, red meat at the cut end"),
}

# id: (name, tier, returned container, cooking method, ingredients, count, Krea icon prompt)
DISHES = {
    "bison_hump_roast": ("Bison Hump Roast", 4, "minecraft:bowl", "pot",
                         ["kubejs:bison_hump", "minecraft:potato", "minecraft:carrot", "farmersdelight:onion"], 1,
                         "a bowl with sliced roast beef, potatoes, carrots and gravy"),
    "moose_hunters_pie": ("Moose Hunter's Pie", 3, None, "craft",
                          ["kubejs:moose_haunch", "farmersdelight:wheat_dough", "farmersdelight:onion",
                           "minecraft:sweet_berries"], 1,
                          "a golden crusted round meat pie with red berries on top"),
    "spiced_gazelle_skewer": ("Spiced Gazelle Skewer", 2, "minecraft:stick", "craft",
                              ["kubejs:gazelle_loin", "farmersdelight:onion", "mynethersdelight:bullet_pepper",
                               "minecraft:stick"], 1,
                              "a grilled meat skewer on a wooden stick with onion and red pepper"),
    "glazed_tusklin_ham": ("Glazed Tusklin Ham", 4, "minecraft:bowl", "pot",
                           ["kubejs:tusklin_ham", "minecraft:honey_bottle", "minecraft:sweet_berries"], 1,
                           "a shiny honey glazed ham on a wooden bowl with red berries"),
    "kangaroo_tail_soup": ("Kangaroo Tail Soup", 3, "minecraft:bowl", "pot",
                           ["kubejs:kangaroo_tail", "minecraft:carrot", "minecraft:potato", "farmersdelight:onion"], 1,
                           "a wooden bowl of rich brown soup with meat chunks and carrots"),
}

# hunger, saturation modifier, stack size; the chef specials' tiers.
TIERS = {2: (4, 0.375, 16), 3: (8, 0.53125, 8), 4: (10, 0.7, 4)}


def cooked(cut):
    return f"cooked_{cut}"


def item_ids():
    return [f"kubejs:{n}" for cut in CUTS for n in (cut, cooked(cut))] + [f"kubejs:{d}" for d in DISHES]


def names():
    out = {}
    for cut, spec in CUTS.items():
        out[cut] = f"Raw {spec[0]}"
        out[cooked(cut)] = f"Cooked {spec[0]}"
    out.update({dish: spec[0] for dish, spec in DISHES.items()})
    return out


def prompts():
    out = {}
    for cut, spec in CUTS.items():
        out[cut] = f"raw uncooked {spec[4]}"
        out[cooked(cut)] = f"well cooked browned roasted {spec[4].split(',')[0]} with dark grill marks"
    out.update({dish: spec[6] for dish, spec in DISHES.items()})
    return out


def reward_tiers():
    tiers = {}
    for cut, spec in CUTS.items():
        tiers[f"kubejs:{cut}"] = "tier_1"
        tiers[f"kubejs:{cooked(cut)}"] = "tier_1"
    tiers.update({f"kubejs:{dish}": f"tier_{spec[1]}" for dish, spec in DISHES.items()})
    return tiers


def registry():
    """Rows for the startup script."""
    rows = []
    title = names()
    for cut, spec in CUTS.items():
        rows.append({"id": cut, "name": title[cut], "hunger": spec[1], "saturation": 0.3, "stack": 64, "meat": True})
        rows.append({"id": cooked(cut), "name": title[cooked(cut)], "hunger": spec[2], "saturation": 0.8,
                     "stack": 64, "meat": True})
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
            family = [f"forge:{state}_meat"] + ([f"forge:{state}_{spec[3]}"] if spec[3] else [])
            for tag in family:
                tags.setdefault(tag, []).append(f"kubejs:{name}")
    for dish, spec in DISHES.items():
        _, _, container, method, ingredients, count, _ = spec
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
