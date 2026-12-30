"""Cooked butchering on Butcher's Delight's roaster, for every animal it can feed you.

The vanilla animals' shapes are this repo's own, written like the Alex's Mobs
ones in shapes.py: hanging, head down, belly toward -z. On the spit the same
boxes lie along x with the belly down.
"""
from PIL import Image, ImageDraw

import shapes
from shapes import box, pair, skeleton

BD = "butchersdelight:"
BDF = "butchersdelightfoods:"

# Where the spit runs, in sixteenths: the root transform grows the roast around it.
AXIS = (8, 8.5, 8)
# Butcher's Delight's own spit posts; a longer roast pushes them outward.
POSTS = (-7.5, 23.5)


def legs(x0, x1, z0, z1, top, knee, hoof=2, thigh=3, hips=(4, -2), material="fur", foot="dark"):
    """A pair of hind legs running up from the hips to the feet."""
    return [*pair("legs", foot, (x0, top - hoof, z0), (x1, top, z1)),
            *pair("legs", material, (x0, knee, z0), (x1, top - hoof, z1)),
            *pair("thighs", material, (x0 - 1.5, hips[1], z0 - 1.5), (x1 + 0.75, hips[0], z1 + thigh - 2))]


COW = [
    *legs(4.5, 6.75, 10, 12.5, 10.5, 3, hips=(3.5, -2)),
    *box("torso", "fur", (3, -8, 8), (13, 0, 15.5)),
    *box("belly", "belly", (4.5, -7, 7.5), (11.5, 0, 8)),
    *box("belly", "pink", (6, -2.5, 6.25), (10, 0.5, 7.5)),  # udder
    *pair("arms", "fur", (3, -11.5, 8), (5.5, -6.5, 11)),
    *pair("arms", "dark", (3, -13, 8), (5.5, -11.5, 11)),
    *box("head", "fur", (5, -13.5, 8.5), (11, -8, 14)),
    *box("head", "pink", (5.5, -15.5, 8.25), (10.5, -13.5, 12)),
    *pair("head", "dark", (4.9, -11, 9.5), (5, -10, 10.5)),
    *pair("ears", "fur", (3, -9.5, 12), (5, -8, 13)),
    *pair("horns", "horn", (3, -11.5, 13), (5, -10.5, 14)),
    *pair("horns", "horn", (2.5, -13.5, 13), (3.5, -10.5, 14)),
    *box("tail", "fur", (7.5, -2, 15.5), (8.5, 6, 16.5)),
    *box("tail", "mane", (7.25, 6, 15.25), (8.75, 8.5, 16.75)),
    *skeleton(8, -8, 9.5),
]

PIG = [
    *legs(4.75, 6.75, 10, 12, 8, 3, hoof=1.5, hips=(4, -1.5)),
    *box("torso", "fur", (3.5, -7, 8), (12.5, 0, 15)),
    *box("torso", "fur", (4.5, -8, 9), (11.5, -7, 14)),
    *box("belly", "belly", (5, -6, 7.25), (11, 0, 8)),
    *pair("arms", "fur", (4, -9.5, 8), (6, -5.5, 10)),
    *pair("arms", "dark", (4, -10.5, 8), (6, -9.5, 10)),
    *box("head", "fur", (4.5, -13.5, 8), (11.5, -8, 14)),
    *box("head", "pink", (6, -15, 8.5), (10, -13.5, 12)),  # the snout
    *pair("head", "dark", (6.5, -15.1, 9.5), (7.25, -15, 10.5)),
    *pair("head", "dark", (4.4, -11, 9), (4.5, -10, 10)),
    *pair("ears", "fur", (3.25, -11, 11.5), (4.5, -8, 13)),
    # A curl of a tail.
    *box("tail", "pink", (7.5, -1, 15), (8.5, 0, 17)),
    *box("tail", "pink", (7.5, 0, 16), (8.5, 2, 17)),
    *box("tail", "pink", (7.5, 1, 15), (8.5, 2, 16)),
    *skeleton(7, -7, 9.5),
]

SHEEP = [
    *legs(5.25, 6.75, 10.5, 12, 9, 2.5, hoof=1.5, hips=(3.5, -2)),
    # Sheared and round.
    *box("torso", "fur", (3.5, -6.5, 8), (12.5, -0.5, 15)),
    *box("torso", "fur", (4.5, -7.5, 9), (11.5, 0.5, 14)),
    *box("belly", "belly", (5, -5.5, 7.5), (11, -1.5, 8)),
    *pair("arms", "fur", (4.25, -10, 8), (5.75, -5.5, 9.75)),
    *pair("arms", "dark", (4.25, -11.5, 8), (5.75, -10, 9.75)),
    *box("head", "fur", (6, -10.5, 9), (10, -7.5, 13)),
    *box("head", "belly", (6.5, -13.5, 9), (9.5, -10.5, 12)),
    *pair("head", "dark", (6.4, -12, 9.5), (6.5, -11, 10.5)),
    *pair("ears", "fur", (3.5, -10, 11), (6, -9, 12.5)),
    *box("tail", "fur", (7, -1, 15), (9, 3, 16.5)),
    *skeleton(6, -7, 9.5),
]

GOAT = [
    *legs(5.5, 7, 10.5, 12, 10, 3, hoof=1.5, hips=(3.5, -1.5)),
    *box("torso", "fur", (4.5, -7, 8.5), (11.5, 0, 14)),
    *box("torso", "fur", (5, -7, 14), (11, -4, 15.5)),  # the high withers
    *box("belly", "belly", (5.5, -6, 8), (10.5, -0.5, 8.5)),
    *pair("arms", "fur", (4.25, -10.5, 8), (6, -5.5, 10)),
    *pair("arms", "dark", (4.25, -12, 8), (6, -10.5, 10)),
    *box("head", "fur", (6.25, -11, 9), (9.75, -7.5, 13)),
    *box("head", "belly", (6.75, -14, 9), (9.25, -11, 11.5)),
    *box("hair", "mane", (7.5, -14.5, 7.5), (8.5, -11.5, 9)),  # beard
    *pair("head", "dark", (6.15, -12, 9.5), (6.25, -10.75, 10.5)),
    *pair("ears", "fur", (4, -9.5, 11), (6.25, -8.5, 12)),
    *pair("horns", "horn", (6, -10, 13), (7, -8.5, 15)),
    *pair("horns", "horn", (6, -8.5, 14.5), (7, -5.5, 15.5)),
    *box("tail", "fur", (7.25, -0.5, 14), (8.75, 2, 15.5)),
    *skeleton(5, -7, 9.5),
]

LLAMA = [
    *legs(5, 6.75, 10.5, 12.5, 10.5, 1.5, hoof=1.5, hips=(3, -2)),
    *box("torso", "fur", (3.75, -6.5, 8), (12.25, 0, 15)),
    *box("belly", "belly", (5, -6, 7.5), (11, -0.5, 8)),
    *pair("arms", "fur", (4, -9.5, 7.5), (5.75, -5, 9.5)),
    *pair("arms", "dark", (4, -11, 7.5), (5.75, -9.5, 9.5)),
    # A long upright neck and tall curved ears.
    *box("head", "fur", (6, -12.5, 10.5), (10, -6.5, 14)),
    *box("head", "fur", (5.75, -15, 9), (10.25, -12, 14)),
    *box("head", "belly", (6.5, -16, 7), (9.5, -13, 9)),
    *pair("head", "dark", (5.65, -14, 10), (5.75, -13, 11)),
    *pair("ears", "fur", (5.75, -16, 13), (7, -15, 16)),
    *box("tail", "fur", (7, -1, 15), (9, 2.5, 17)),
    *skeleton(6, -7, 9.5),
]

HOGLIN = [
    *legs(3.75, 6.5, 9.5, 12.5, 10.5, 4, hoof=2.5, hips=(5, -1)),
    *box("torso", "fur", (2, -7, 7.5), (14, 1, 15.5)),
    *box("belly", "belly", (4, -6, 7), (12, 0, 7.5)),
    *pair("arms", "fur", (1.5, -10, 7), (4.5, -5.5, 11)),
    *pair("arms", "dark", (1.5, -12, 7), (4.5, -10, 11)),
    *box("head", "fur", (3.5, -14, 6.5), (12.5, -7, 14)),
    *box("head", "pink", (4.5, -16, 6.5), (11.5, -14, 11)),
    *pair("head", "dark", (3.4, -10.5, 8), (3.5, -9.5, 9)),
    # Wide floppy ears and tusks that jut forward.
    *pair("ears", "mane", (-0.5, -9, 11), (3.5, -7, 12)),
    *pair("horns", "horn", (2, -15, 6), (3.5, -12.5, 7.5)),
    *pair("horns", "horn", (2, -15, 4), (3.5, -14, 6)),
    *box("hair", "mane", (7, -13, 15), (9, 2, 17.5)),
    *box("tail", "fur", (7.25, 1, 14), (8.75, 6, 15.5)),
    *skeleton(9, -9, 9.5),
]

RABBIT = [
    *pair("legs", "fur", (5.25, 4, 8.5), (7, 5.5, 12.5)),  # the long hind feet
    *pair("legs", "fur", (5.25, 2, 11), (7, 4, 12.5)),
    *pair("thighs", "fur", (4.75, -0.5, 9.5), (7.75, 3, 13.5)),
    *box("torso", "fur", (5.5, -4, 9.5), (10.5, 1, 13.5)),
    *box("belly", "belly", (6.25, -3.5, 9), (9.75, 0, 9.5)),
    *pair("arms", "fur", (5.25, -6, 9), (6.5, -3, 10.5)),
    *box("head", "fur", (6, -7, 9.5), (10, -4, 13)),
    *box("head", "pink", (7.5, -7.5, 9.75), (8.5, -7, 10.75)),
    *pair("head", "dark", (5.9, -5.75, 10.25), (6, -4.75, 11.25)),
    *pair("ears", "fur", (6, -6, 13), (7.25, -0.5, 14)),
    *box("tail", "belly", (6.75, 0.5, 13.5), (9.25, 3, 15.5)),
    *skeleton(4, -4, 8.5),
]

CHICKEN = [
    *pair("legs", "horn", (6, 3, 10.5), (7, 5, 11.5)),
    *pair("legs", "horn", (5.75, 5, 9.75), (7.25, 5.75, 11.5)),  # claws
    *pair("thighs", "fur", (5, 0, 9.5), (7.75, 3, 13)),
    *box("torso", "fur", (5, -4, 9), (11, 1, 14)),
    *box("belly", "belly", (6, -3.5, 8.25), (10, 0, 9)),
    *pair("arms", "fur", (3.75, -3.5, 10), (5, 0, 13)),  # wings
    *box("head", "fur", (6.5, -7, 10), (9.5, -4, 13)),
    *box("head", "horn", (7.25, -8.25, 9.5), (8.75, -7, 11)),
    *box("head", "pink", (7.6, -6.5, 13), (8.4, -4.5, 14.25)),  # comb
    *box("head", "pink", (7.5, -6.75, 9.5), (8.5, -5.75, 10)),
    *pair("head", "dark", (6.4, -5.75, 10.5), (6.5, -5, 11.25)),
    *box("tail", "fur", (6.5, 0.5, 13), (9.5, 3, 15.5)),
    *skeleton(4, -4, 8),
]

STRIDER = [
    *pair("legs", "dark", (4.5, 6, 10), (6.5, 9, 12.5)),
    *pair("legs", "fur", (4.75, 1, 10.25), (6.25, 6, 12.25)),
    *box("torso", "fur", (2.5, -9, 8), (13.5, 2, 15.5)),
    *box("belly", "belly", (4, -7, 7.5), (12, -1, 8)),
    # A wide flat face and the bristles down its sides.
    *box("head", "dark", (4.5, -6.5, 7.25), (7, -5.5, 7.5)),
    *box("head", "dark", (9, -6.5, 7.25), (11.5, -5.5, 7.5)),
    *box("head", "dark", (6, -3, 7.25), (10, -2.25, 7.5)),
    *[b for y in (-7, -3.5, 0) for b in pair("hair", "mane", (0, y, 11), (2.5, y + 0.75, 12))],
    *skeleton(8, -8, 9.5),
]

SHAPES = {"cow": COW, "pig": PIG, "sheep": SHEEP, "goat": GOAT, "llama": LLAMA, "hoglin": HOGLIN,
          "rabbit": RABBIT, "chicken": CHICKEN, "strider": STRIDER, **shapes.SHAPES}
shapes.SHAPES.update({k: v for k, v in SHAPES.items() if k not in shapes.SHAPES})  # for parts()

# How much bigger than drawn each roast sits on the spit.
SIZE = {"cow": 1.15, "pig": 1.0, "sheep": 1.0, "goat": 1.0, "llama": 1.05, "hoglin": 1.3, "rabbit": 1.0,
        "chicken": 1.0, "strider": 1.0, "bison": 1.3, "moose": 1.45, "kangaroo": 1.15, "gazelle": 1.0,
        "tusklin": 1.2}


def cooked(cut):
    return "minecraft:cooked_" + cut


BONE, STRING = "minecraft:bone", "minecraft:string"

# name, the carcasses that go on the spit, raw skin colour, roast colour, and
# what each roasted stage gives when carved.
MOBS = {
    "cow": ("Cow", [BD + "dead_cow"], (86, 62, 44), (112, 52, 20), [
        {cooked("beef"): 2}, {cooked("beef"): 1, BDF + "cookedbeefribs": 1}, {BDF + "cooked_leg_cow": 1},
        {BDF + "coockedbeeftenderloin": 1}, {cooked("beef"): 2, BONE: 2}]),
    "pig": ("Pig", [BD + "deadpig"], (228, 150, 145), (186, 98, 28), [
        {cooked("porkchop"): 2}, {BDF + "cookedporkribs": 1}, {BDF + "cooked_ham": 1},
        {BDF + "cookedporkloin": 1}, {cooked("porkchop"): 1, BONE: 1}]),
    "sheep": ("Sheep", [BD + "deadsheep"], (214, 196, 176), (150, 82, 30), [
        {cooked("mutton"): 2}, {BDF + "cookedsheeprack": 1}, {BDF + "cookedsheepshank": 1},
        {BDF + "cooked_sheeploin": 1}, {cooked("mutton"): 1, BONE: 1}]),
    "goat": ("Goat", [BD + "deadgoat"], (206, 198, 184), (138, 74, 28), [
        {cooked("mutton"): 1}, {BDF + "cooked_goat_rack": 1}, {BDF + "cooked_goat_shank": 1},
        {BDF + "cooked_goat_loin": 1}, {cooked("mutton"): 1, BONE: 1}]),
    "llama": ("Llama", [BD + "deadllama"], (204, 176, 134), (146, 84, 34), [
        {cooked("mutton"): 1}, {BDF + "cooked_llama_ribs": 1}, {BDF + "cooked_llama_leg": 1},
        {BDF + "cooked_llama_loin": 1}, {cooked("mutton"): 1, BONE: 1}]),
    "hoglin": ("Hoglin", [BD + "deadhoglin"], (196, 110, 92), (150, 62, 24), [
        {cooked("porkchop"): 2}, {BDF + "cookedporkribs": 2}, {BDF + "cooked_ham": 2},
        {BDF + "cookedporkloin": 2}, {cooked("porkchop"): 2, BONE: 2}]),
    "rabbit": ("Rabbit", [BD + f"deadrabbit{c}" for c in
                          ("brown", "white", "black", "blackandwhite", "gold", "salt")],
               (166, 128, 90), (162, 90, 32), [{cooked("rabbit"): 1}, {cooked("rabbit"): 1, BONE: 1}]),
    "chicken": ("Chicken", [BD + "deadchiken"], (236, 204, 170), (204, 122, 30), [
        {cooked("chicken"): 1}, {cooked("chicken"): 1, BONE: 1}]),
    "strider": ("Strider", [BD + "deadstrider"], (158, 52, 56), (112, 34, 40), [
        {"kubejs:cooked_strider_slice": 2}, {"kubejs:cooked_strider_slice": 1, STRING: 3, BONE: 1}]),
    "bison": ("Bison", ["kubejs:dead_bison"], None, (92, 40, 18), [
        {"alexsdelight:cooked_bison": 2}, {"alexsdelight:cooked_bison": 2, "kubejs:cooked_bison_ribs": 1},
        {"alexsdelight:cooked_bison": 2, "kubejs:cooked_bison_hump": 1}, {"alexsdelight:cooked_bison": 2},
        {"alexsdelight:cooked_bison": 1, "kubejs:cooked_bison_ribs": 1, BONE: 1}]),
    "moose": ("Moose", ["kubejs:dead_moose"], None, (88, 46, 22), [
        {"alexsmobs:cooked_moose_ribs": 2}, {"alexsmobs:cooked_moose_ribs": 2}, {"kubejs:cooked_moose_haunch": 2},
        {"alexsmobs:cooked_moose_ribs": 2},
        {"alexsmobs:cooked_moose_ribs": 1, "kubejs:cooked_moose_haunch": 1, BONE: 2}]),
    "kangaroo": ("Kangaroo", ["kubejs:dead_kangaroo"], None, (146, 68, 26), [
        {"alexsmobs:cooked_kangaroo_meat": 1}, {"kubejs:cooked_kangaroo_tail": 1},
        {"alexsmobs:cooked_kangaroo_meat": 1}, {"alexsmobs:cooked_kangaroo_meat": 1},
        {"alexsmobs:cooked_kangaroo_meat": 1, BONE: 1}]),
    "gazelle": ("Gazelle", ["kubejs:dead_gazelle"], None, (150, 76, 26), [
        {"kubejs:cooked_gazelle_loin": 1}, {"kubejs:cooked_gazelle_loin": 1}, {"kubejs:cooked_gazelle_leg": 1},
        {"kubejs:cooked_gazelle_rack": 1}, {"kubejs:cooked_gazelle_loin": 1, BONE: 1}]),
    "tusklin": ("Tusklin", ["kubejs:dead_tusklin"], None, (128, 68, 40), [
        {"kubejs:cooked_tusklin_chop": 2}, {"kubejs:cooked_tusklin_ham": 1}, {"kubejs:cooked_tusklin_ribs": 1},
        {"kubejs:cooked_tusklin_chop": 2, BONE: 1}]),
}

# Parts still on the spit at each roasted stage; the first is the whole roast.
KEPT = {
    2: [shapes.WHOLE, shapes.BARE],
    4: shapes.STAGES[4],
    5: shapes.STAGES[5],
}

SPIT = "kubejs:roast_spit"
# Roasting takes as long as Butcher's Delight's own roaster.
ROAST_TICKS = 200


def raw_id(mob):
    return f"kubejs:roasting_{mob}"


def roasted_id(mob, stage):
    return f"kubejs:roasted_{mob}" + (f"_{stage}" if stage else "")


def runtime_data():
    carcasses, stages, raw, loot = {}, {}, {}, {SPIT: [BD + "roaster"]}
    for mob, (_, items, _, _, drops) in MOBS.items():
        for item in items:
            carcasses[item] = raw_id(mob)
        raw[raw_id(mob)] = roasted_id(mob, 0)
        # An uncooked carcass comes back with its spit; a roast is spent.
        loot[raw_id(mob)] = [BD + "roaster", items[0]]
        for stage, given in enumerate(drops):
            stages[roasted_id(mob, stage)] = {
                "next": SPIT if stage == len(drops) - 1 else roasted_id(mob, stage + 1),
                "drops": given, "wear": 1}
            loot[roasted_id(mob, stage)] = [BD + "roaster"]
    return {"spit": SPIT, "carcasses": carcasses, "raw": raw, "ticks": ROAST_TICKS}, stages, loot


def startup_rows():
    return [[mob, spec[0], len(spec[4])] for mob, spec in MOBS.items()]


def texture_id(mob, material, raw):
    if material == "spit":
        return "butchersdelight:block/oak_log"
    state = "raw" if raw else "roast"
    skin = {"fur": "skin", "belly": "belly", "mane": "crisp", "horn": "horn", "dark": "char", "pink": "snout"}
    if material in skin:
        return f"kubejs:block/{mob}_{state}_{skin[material]}"
    return f"kubejs:block/{'carcass' if raw else 'cooked'}_{material}"


def on_spit(mob, present, stage):
    """The hanging boxes turned to lie along the rod, centred on it."""
    opened = present - {"belly"} if stage and "head" not in present else present
    boxes = list(shapes.parts(mob, opened, stage == 0))
    if stage:
        boxes += shapes.butchered(mob, present)
    turned = [(m, (a[1], a[2], a[0]), (b[1], b[2], b[0])) for m, a, b in boxes]
    whole = [(a, b) for part, _, a, b in SHAPES[mob] if part in ("torso", "arms", "legs", "thighs", "head")]
    middle = (min(a[1] for a, _ in whole) + max(b[1] for _, b in whole)) / 2
    torso = [(a, b) for part, _, a, b in SHAPES[mob] if part == "torso"]
    depth = (min(a[2] for a, _ in torso) + max(b[2] for _, b in torso)) / 2
    return shapes.moved(turned, (8 - middle, 8.5 - depth, 0))


def spit(mob):
    """Rod and posts, in world sixteenths, wide enough for this animal."""
    size = SIZE.get(mob, 1)
    left, right = POSTS
    if mob:
        along = [AXIS[0] + (end[0] - AXIS[0]) * size
                 for _, a, b in on_spit(mob, shapes.WHOLE, 0) for end in (a, b)]
        left, right = min(left, min(along) - 1), max(right, max(along) + 1)
    parts = [((left, 8, 7.5), (right, 9, 8.5))]
    for x in (left, right):
        parts.append(((x - 0.5, -16, 7.5), (x + 0.5, 8, 8.5)))
        parts += [((x - 0.5, 7, z), (x + 0.5, 10, z + 1)) for z in (6.5, 8.5)]
    # Shrunk ahead of the root transform, so the spit comes out its own size.
    return [("spit", *[tuple(round(o + (c - o) / size, 4) for c, o in zip(end, AXIS)) for end in box_])
            for box_ in parts]


def element(material, low, high):
    if material != "spit":
        return shapes.element(material, low, high)
    # Posts and rod can be longer than a texture, so their faces just stretch it.
    faces = {face: {"uv": [0, 0, 16, 16], "texture": "#spit"}
             for face in ("north", "south", "east", "west", "up", "down")}
    return {"from": list(low), "to": list(high), "faces": faces}


def model(mob, boxes, raw):
    elements = [element(*b) for b in boxes]
    used = sorted({face["texture"][1:] for e in elements for face in e["faces"].values()})
    textures = {m: texture_id(mob, m, raw) for m in used}
    out = {"ambientocclusion": False, "render_type": "cutout_mipped",
           "textures": {**textures, "particle": "butchersdelight:block/oak_log"}, "elements": elements}
    if mob and SIZE[mob] != 1:
        out["transform"] = {"origin": [c / 16 for c in AXIS], "scale": SIZE[mob]}
    return out


def models():
    """Block models by block id."""
    out = {SPIT: model(None, spit(None), True)}
    for mob, spec in MOBS.items():
        stages = len(spec[4])
        out[raw_id(mob)] = model(mob, [*on_spit(mob, shapes.WHOLE, 0), *spit(mob)], True)
        for stage in range(stages):
            boxes = on_spit(mob, KEPT[stages][stage], stage)
            out[roasted_id(mob, stage)] = model(mob, [*boxes, *spit(mob)], False)
    return out


# The same tiles once roasted: browned meat, golden fat, bone toasted by the fire.
ROASTED = {"o": (74, 36, 14), "d": (110, 58, 26), "m": (142, 80, 38), "l": (174, 108, 54),
           "F": (226, 170, 80), "f": (184, 126, 50), "B": (222, 204, 160), "b": (180, 156, 112)}


def textures(skin_swatch, furs):
    """Raw and roasted skins for every animal, and the cooked tiles under them."""
    def middle(image, part, size):
        side = int(min(image.size) * part)
        left, top = (image.width - side) // 2, (image.height - side) // 2
        return image.convert("RGB").crop((left, top, left + side, top + side)).resize((size, size), Image.BOX)

    skin = middle(skin_swatch, 0.5, 16)
    grain = skin.convert("L")
    mean = sum(grain.getdata()) / 256

    def shaded(color, strength):
        """A flat colour with the roast swatch's mottling."""
        out = Image.new("RGBA", (16, 16))
        out.putdata([tuple(max(0, min(255, int(c * (1 + (v / mean - 1) * strength)))) for c in color) + (255,)
                     for v in grain.getdata()])
        return out

    def toward(color, other, amount):
        return tuple(int(c + (o - c) * amount) for c, o in zip(color, other))

    out = {}
    for mob, (_, _, raw_colour, roast, _) in MOBS.items():
        for state, colour, strength in (("raw", raw_colour, 0.25), ("roast", roast, 0.8)):
            if colour is None:  # Alex's animals go on raw in their own hides
                fur = middle(furs[mob], 0.45, 16).convert("RGBA")
                base = tuple(int(sum(c) / 256) for c in zip(*fur.convert("RGB").getdata()))
                hide = fur
            else:
                base, hide = colour, shaded(colour, strength)
            out[f"{mob}_{state}_skin"] = hide
            out[f"{mob}_{state}_belly"] = shaded(toward(base, (255, 214, 150), 0.3), strength)
            out[f"{mob}_{state}_crisp"] = shaded(toward(base, (24, 10, 4), 0.5), strength)
            horn = shaded((214, 170, 70) if mob == "chicken" else (176, 150, 112), 0.3)
            out[f"{mob}_{state}_horn"] = horn if state == "raw" else Image.blend(
                horn, shaded((60, 36, 20), 0.5), 0.45)
            out[f"{mob}_{state}_char"] = shaded(toward(base, (12, 8, 6), 0.75), 0.4)
            out[f"{mob}_{state}_snout"] = shaded(toward(base, (214, 110, 110), 0.5 if state == "raw" else 0.15),
                                                 strength)

    out.update({name.replace("carcass_", "cooked_"): image for name, image in shapes.meat_tiles(ROASTED).items()})
    return out


def crate(egg, speck):
    """A slatted crate with eggs showing: its top and side textures."""
    wood, light, dark = (150, 112, 66), (178, 138, 86), (92, 66, 36)
    straw = (206, 170, 82)

    def eggs(draw, x, y):
        draw.ellipse([x, y, x + 3, y + 3], fill=egg, outline=speck)
        draw.point((x + 1, y + 1), fill=(255, 255, 250))

    top = Image.new("RGBA", (16, 16), straw)
    draw = ImageDraw.Draw(top)
    for y in range(1, 15, 2):
        draw.line([(2 + y % 4, y), (13 - y % 3, y)], fill=(178, 140, 60))
    for y in (2, 6, 10):
        for x in (2, 6, 10):
            eggs(draw, x, y)
    draw.rectangle([0, 0, 15, 15], outline=dark)
    draw.rectangle([1, 1, 14, 14], outline=light)

    side = Image.new("RGBA", (16, 16), (64, 44, 24))
    draw = ImageDraw.Draw(side)
    for x in (2, 6, 10):  # eggs glimpsed between the slats
        eggs(draw, x, 4)
        eggs(draw, x, 9)
    for y in (0, 7, 13):
        draw.rectangle([0, y, 15, y + 2], fill=wood)
        draw.line([(0, y), (15, y)], fill=light)
        draw.line([(0, y + 2), (15, y + 2)], fill=dark)
    for x in (0, 14):
        draw.rectangle([x, 0, x + 1, 15], fill=light)
        draw.line([(x + 1, 0), (x + 1, 15)], fill=dark)
        for y in (1, 8, 14):
            draw.point((x, y), fill=(60, 60, 66))
    return top, side


# block name: (display name, the egg it holds, shell, outline)
CRATES = {
    "egg_crate": ("Crate of Eggs", "minecraft:egg", (234, 222, 196), (180, 160, 126)),
    "brown_egg_crate": ("Crate of Brown Eggs", "minecraft:brown_egg", (192, 136, 92), (136, 90, 56)),
    "blue_egg_crate": ("Crate of Blue Eggs", "minecraft:blue_egg", (168, 208, 212), (108, 152, 164)),
}


def crate_recipes():
    out = {}
    for name, (_, egg, _, _) in CRATES.items():
        out[f"kubejs:bac/{name}"] = {
            "type": "minecraft:crafting_shaped", "pattern": ["EEE", "EEE", "EEE"],
            "key": {"E": {"item": egg}}, "result": {"item": f"kubejs:{name}"}}
        out[f"kubejs:bac/{name}_unpack"] = {
            "type": "minecraft:crafting_shapeless", "ingredients": [{"item": f"kubejs:{name}"}],
            "result": {"item": egg, "count": 9}}
    return out
