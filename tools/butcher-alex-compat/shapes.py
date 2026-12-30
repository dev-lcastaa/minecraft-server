"""Every animal's own carcass shape and butchering stages.

Coordinates are block sixteenths with the block facing north: the belly looks
toward -z, the meat hook comes down from the back of the ceiling and the animal
hangs from its hind feet. A box is (part, material, from, to); parts are what
butchering takes away.
"""
from PIL import Image, ImageDraw


def box(part, material, low, high):
    return [(part, material, low, high)]


def pair(part, material, low, high):
    """A box and its mirror image across the animal's middle."""
    return [(part, material, low, high),
            (part, material, (16 - high[0], low[1], low[2]), (16 - low[0], high[1], high[2]))]


def skeleton(width, low, z):
    """Vertebrae, pelvis and a cage of ribs, with scraps of meat left on."""
    half = width / 2
    bones = box("bones", "bone", (7.6, low, z + 2.6), (8.4, 3, z + 3.4))  # the cord
    y = low
    while y < 2.5:
        bones += box("bones", "bone", (7.1, y, z + 2.2), (8.9, y + 0.9, z + 3.8))
        y += 1.5
    for i, girth in enumerate((0.7, 0.95, 1, 0.95, 0.75)):
        y, reach = low + 0.8 + i * 1.55, half * girth
        bones += box("bones", "bone", (8 - reach, y, z + 3), (8 + reach, y + 0.6, z + 3.6))
        bones += pair("bones", "bone", (8 - reach, y, z), (8 - reach + 0.6, y + 0.6, z + 3))
        bones += pair("bones", "bone", (8 - reach, y, z), (8 - reach + min(1.8, reach - 0.6), y + 0.6, z + 0.6))
    bones += pair("bones", "bone", (8 - half * 0.8, 0, z + 1.5), (7.1, 2.5, z + 3.5))  # hips
    bones += box("bones", "bone", (8 - half * 0.8, 2.5, z + 2), (8 + half * 0.8, 3.25, z + 3))
    bones += box("bones", "meat", (8.6, low + 3, z + 1.8), (10, low + 5.5, z + 2.8))
    bones += pair("bones", "marbled", (8 - half * 0.75, 1.5, z + 1.25), (8 - half * 0.75 + 1.75, 3.5, z + 2.25))
    return bones


BISON = [
    *pair("legs", "dark", (4.5, 8, 10.5), (7, 10.5, 13.5)),
    *pair("legs", "fur", (4.25, 3, 10), (7.25, 8, 13.5)),
    *pair("thighs", "fur", (2.5, -2, 8.5), (7.75, 4, 15)),
    *box("torso", "fur", (2.5, -7, 8), (13.5, 0, 15.5)),
    *box("belly", "belly", (4.5, -5.5, 7.5), (11.5, 0.5, 8)),
    # The great shoulder hump and its woolly cape.
    *box("hump", "fur", (3, -11, 12), (13, -5, 20)),
    *box("hair", "mane", (1.5, -10.5, 7.25), (14.5, -5.5, 17)),
    *box("hair", "mane", (2.5, -11.5, 13), (13.5, -10, 20.5)),
    *pair("arms", "mane", (1, -10, 7), (4.5, -6, 10.5)),
    *pair("arms", "fur", (1.5, -13.5, 7.5), (4, -10, 10)),
    *pair("arms", "dark", (1.5, -15.5, 7.5), (4, -13.5, 10)),
    *box("head", "mane", (3.5, -14, 7), (12.5, -9, 13)),
    *box("head", "fur", (5, -16, 7), (11, -14, 11.5)),
    *box("head", "dark", (5.5, -16, 5.5), (10.5, -13.5, 7)),
    *pair("head", "dark", (3.4, -12.5, 8), (3.5, -11.5, 9)),
    *pair("horns", "horn", (-0.5, -12.75, 8.75), (3.5, -10.75, 11)),
    *pair("horns", "horn", (-1.5, -15, 9), (0.25, -10.75, 10.75)),
    *pair("horns", "horn", (-0.5, -16, 9.25), (0.5, -15, 10.25)),
    *box("tail", "fur", (7, -3, 15.5), (9, 2, 17)),
    *box("tail", "mane", (6.5, -7, 15.75), (9.5, -3, 17.75)),
    *skeleton(8, -10, 10),
]

MOOSE = [
    *pair("legs", "dark", (5, 8.5, 10.5), (7, 11, 13)),
    *pair("legs", "belly", (5, 1, 10.5), (7, 8.5, 12.75)),
    *pair("thighs", "fur", (4, -2, 9), (7.75, 3, 14.5)),
    *box("torso", "fur", (3.5, -6, 8.5), (12.5, 0, 14.5)),
    *box("hump", "fur", (4, -8, 13), (12, -2, 18)),
    *pair("arms", "fur", (2, -9, 7.5), (4.5, -4, 10.5)),
    *pair("arms", "belly", (2.5, -14.5, 8), (4, -9, 9.75)),
    *pair("arms", "dark", (2.25, -16, 7.75), (4.25, -14.5, 10)),
    *box("head", "fur", (5.5, -8.5, 9), (10.5, -6, 13)),
    *box("head", "fur", (5.25, -12, 8), (10.75, -8.5, 12.5)),
    # The long drooping nose and the bell under the chin.
    *box("head", "fur", (6, -14, 7), (10, -12, 11)),
    *box("head", "mane", (5.5, -16, 6), (10.5, -14, 10.5)),
    *pair("head", "dark", (6.25, -15.5, 5.9), (7.25, -14.75, 6)),
    *pair("head", "dark", (5.15, -10.5, 9), (5.25, -9.5, 10)),
    *box("hair", "mane", (7, -10, 6), (9, -6, 8.5)),
    *pair("ears", "fur", (3, -9, 11), (5.25, -7.5, 12.5)),
    # Broad palmate antlers.
    *pair("horns", "horn", (2.5, -12, 11), (5.25, -10.5, 12)),
    *pair("horns", "horn", (-6, -14, 11), (2.5, -9.5, 12)),
    *pair("horns", "horn", (-7, -13, 11), (-6, -10.5, 12)),
    *[b for x in (-6, -3.25, -0.5) for b in pair("horns", "horn", (x, -16, 11), (x + 1.5, -14, 12))],
    *box("tail", "fur", (7, -1, 14.5), (9, 2.5, 16)),
    *skeleton(7, -9, 10),
]

KANGAROO = [
    # Long feet lie over the hook, shins run down to the heavy haunches.
    *pair("legs", "fur", (5, 8, 5), (7.5, 10, 14)),
    *pair("legs", "dark", (5.5, 8.5, 3.5), (7, 9.5, 5)),
    *pair("legs", "fur", (5.5, 2, 10), (7.5, 8, 12.5)),
    *pair("thighs", "fur", (3.5, -3, 8), (7.5, 3, 14)),
    *box("torso", "fur", (4, -5, 8.5), (12, 1, 14)),
    *box("torso", "fur", (5, -9, 9), (11, -5, 13)),
    *box("belly", "belly", (5.5, -4.5, 8), (10.5, 0.5, 8.5)),
    *box("belly", "belly", (6, -8.5, 8.5), (10, -4.5, 9)),
    # Small forearms dangle in front of the chest, clear of the head.
    *pair("arms", "fur", (3.5, -10, 7), (5, -5, 9)),
    *pair("arms", "dark", (3.5, -11.5, 7), (5, -10, 9)),
    # Narrow muzzle and long ears.
    *box("head", "fur", (6.5, -10, 9.5), (9.5, -9, 12.5)),
    *box("head", "fur", (6, -13, 8.5), (10, -10, 12.5)),
    *box("head", "belly", (7, -15.5, 9), (9, -13, 11.5)),
    *box("head", "dark", (7.25, -16, 9), (8.75, -15.5, 10.5)),
    *pair("head", "dark", (5.9, -12.5, 9.5), (6, -11.5, 10.5)),
    *pair("ears", "fur", (5, -16, 11.5), (6.5, -11, 12.5)),
    *pair("ears", "pink", (5.4, -15.5, 11.4), (6.1, -12, 11.5)),
    # The thick tail sweeps out behind the back.
    *box("tail", "fur", (5.75, -4, 14), (10.25, 1, 18)),
    *box("tail", "fur", (6.5, -9, 16), (9.5, -4, 19)),
    *box("tail", "fur", (7, -13, 18), (9, -9, 20.5)),
    *box("tail", "fur", (7.25, -16, 19.5), (8.75, -13, 21.5)),
    *skeleton(6, -9, 9.5),
]

GAZELLE = [
    *pair("legs", "dark", (6, 8.5, 11), (7.25, 10.5, 12.5)),
    *pair("legs", "fur", (6, 2, 11), (7.25, 8.5, 12.25)),
    *pair("thighs", "fur", (5, -1, 10), (7.75, 4, 13.5)),
    *pair("belly", "belly", (5.25, -0.75, 13.5), (7.75, 3, 13.75)),
    *box("torso", "fur", (5, -6, 9.5), (11, 0, 13.5)),
    *box("belly", "belly", (6, -5.5, 9), (10, 0.5, 9.5)),
    # The dark flank stripe.
    *pair("hair", "mane", (4.75, -6, 9.75), (5, 0, 11)),
    *pair("arms", "fur", (4.75, -10, 7.75), (6.25, -5, 9.5)),
    *pair("arms", "belly", (5, -13, 8), (6, -10, 9)),
    *pair("arms", "dark", (5, -14, 8), (6, -13, 9)),
    *box("head", "fur", (6.75, -8.5, 10), (9.25, -6, 12.5)),
    *box("head", "fur", (6.25, -11, 9), (9.75, -8.5, 12.5)),
    *box("head", "belly", (7, -13.5, 9), (9, -11, 11)),
    *box("head", "dark", (7.25, -14, 9), (8.75, -13.5, 10.5)),
    *pair("head", "dark", (6.15, -11.5, 9.25), (6.25, -8.5, 10.25)),
    *pair("ears", "fur", (4, -9.5, 11.5), (6.25, -8, 12.5)),
    # Long ringed horns that sweep back and hook.
    *pair("horns", "horn", (6, -13, 12), (7, -11, 13)),
    *pair("horns", "horn", (5.5, -15, 13), (6.5, -12.5, 14)),
    *pair("horns", "horn", (5.5, -16, 12), (6.5, -15, 13.5)),
    *box("tail", "mane", (7.25, -3, 13.5), (8.75, 1, 14.75)),
    *skeleton(5, -7, 9.5),
]

TUSKLIN = [
    *pair("legs", "dark", (4, 8, 10), (6.5, 10.5, 13)),
    *pair("legs", "fur", (3.75, 4, 9.5), (6.75, 8, 13.5)),
    *pair("thighs", "fur", (3, -1, 8), (7.75, 5, 14.5)),
    *box("torso", "fur", (2.5, -7, 7.5), (13.5, 0, 15)),
    *box("belly", "belly", (4, -6, 7), (12, 2, 7.5)),
    *pair("arms", "fur", (1.75, -10.5, 6.5), (4.5, -6, 10)),
    *pair("arms", "dark", (1.75, -12.5, 6.5), (4.5, -10.5, 10)),
    # A heavy head ending in a flat snout.
    *box("head", "fur", (4, -13, 7), (12, -7, 13.5)),
    *box("head", "fur", (5.5, -15.25, 7.5), (10.5, -13, 11.5)),
    *box("head", "pink", (5.25, -16, 7.25), (10.75, -15.25, 11.75)),
    *pair("head", "dark", (6.25, -16, 8.75), (7.25, -15.9, 10.25)),
    *pair("head", "dark", (3.9, -10.5, 8), (4, -9.5, 9)),
    *pair("ears", "fur", (1.5, -9, 10.5), (4, -6.5, 12)),
    # Big upturned tusks.
    *pair("horns", "horn", (2.5, -14, 7.5), (5.5, -12.75, 9)),
    *pair("horns", "horn", (1.5, -16, 7.5), (3, -12.75, 9)),
    # The bristle ridge down the back.
    *box("hair", "mane", (7, -12, 14), (9, 3, 16.5)),
    *box("tail", "pink", (7.25, 1, 14.5), (8.75, 2.5, 17.5)),
    *box("tail", "pink", (7.25, -1.5, 16.5), (8.75, 1, 17.75)),
    *skeleton(8, -9, 9.5),
]

SHAPES = {"bison": BISON, "moose": MOOSE, "kangaroo": KANGAROO, "gazelle": GAZELLE, "tusklin": TUSKLIN}

WHOLE = {"legs", "thighs", "torso", "belly", "hump", "arms", "head", "ears", "horns", "tail", "hair"}
SKINNED = WHOLE - {"hair", "ears"}
BARE = {"legs", "bones"}
# Parts still there at each hook stage; only the first keeps its hide.
STAGES = {
    5: [WHOLE, SKINNED, SKINNED - {"head", "horns", "tail"},
        SKINNED - {"head", "horns", "tail", "arms", "hump"}, BARE],
    4: [WHOLE, SKINNED, SKINNED - {"head", "horns", "tail", "arms", "hump"}, BARE],
}

# Per animal: (colour, how far to blend the fur toward it); horns are a colour.
TINTS = {
    "bison": {"belly": ((150, 105, 70), 0.4), "mane": ((28, 16, 10), 0.55), "horn": (168, 152, 128)},
    "moose": {"belly": ((150, 128, 104), 0.7), "mane": ((35, 22, 14), 0.5), "horn": (196, 164, 118)},
    "kangaroo": {"belly": ((246, 224, 190), 0.65), "mane": ((80, 40, 25), 0.5), "horn": (90, 70, 55)},
    "gazelle": {"belly": ((250, 245, 232), 0.85), "mane": ((45, 26, 14), 0.75), "horn": (74, 58, 44)},
    "tusklin": {"belly": ((176, 160, 160), 0.5), "mane": ((20, 24, 40), 0.6), "horn": (236, 224, 190)},
}
SHARED = ("meat", "marbled", "ribs", "sinew", "cut", "cavity", "fat", "bone", "dark", "pink")

# Scale that brings each carcass, hung or lying, up to the live animal's size.
SIZE = {"bison": 2.1, "moose": 2.4, "kangaroo": 1.7, "gazelle": 1.5, "tusklin": 2.0}

HOOK = [
    ("hook", (7.5, 10, 13), (8.5, 16, 14)),
    ("hook", (7.5, 7, 13.5), (8.5, 10, 14.5)),
    ("hook", (7.5, 7, 11.5), (8.5, 8, 13.5)),
    ("hook", (7.5, 8, 11.5), (8.5, 9, 12)),
]


def texture_id(animal, material):
    if material == "hook":
        return "butchersdelight:block/hook"
    if material == "fur":
        return f"kubejs:block/{animal}_hide"
    return f"kubejs:block/{'carcass' if material in SHARED else animal}_{material}"


# What shows where the hide is off, by part.
FLAYED = {"torso": "flank", "thighs": "capped", "hump": "capped", "legs": "sinew"}
# Boxes whose faces differ.
MIXED = {
    "flank": {"default": "meat", "west": "ribs", "east": "ribs", "south": "marbled"},
    "capped": {"default": "meat", "west": "marbled", "east": "marbled", "south": "marbled"},
}
# Tiles drawn as one picture across a face; the rest are cut from at random.
WHOLE_TILE = {"cut", "cavity", "ribs"}


def parts(animal, present, furred):
    for part, material, low, high in SHAPES[animal]:
        if part not in present:
            continue
        if not furred and material in ("fur", "belly", "mane"):
            if material == "belly":  # fat on the belly, sinew on pale shins
                material = "fat" if part == "belly" else "sinew"
            else:
                material = FLAYED.get(part, "meat")
        yield material, low, high


def butchered(animal, present):
    """The cut ends left by what has been taken off, and the opened belly."""
    shape = SHAPES[animal]
    torso = [(low, high) for part, _, low, high in shape if part == "torso"]
    (x0, y0, z0), (x1, y1, z1) = max(torso, key=lambda b: (b[1][0] - b[0][0]) * (b[1][1] - b[0][1]))
    neck = min(low[1] for low, _ in torso)
    out = []
    if "thighs" not in present:
        for part, material, low, high in shape:
            end = min(l[1] for p, m, l, _ in shape if p == "legs" and m != "dark")
            if part == "legs" and material != "dark" and low[1] == end:
                out.append(("cut", (low[0], low[1] - 0.2, low[2]), (high[0], low[1], high[2])))
        return out
    if "head" not in present:
        middle = (z0 + z1) / 2
        out.append(("cut", (5.75, neck - 0.25, middle - 2.25), (10.25, neck, middle + 2.25)))
        out.append(("cut", (6.5, y1 - 4, z1), (9.5, y1 - 1, z1 + 0.25)))  # where the tail was
        # The belly is open: the cavity, the backbone and the ribs over it.
        front = min(low[2] for part, _, low, _ in shape if part in ("torso", "belly") and low[1] < y1)
        left, right = x0 + 0.75, x1 - 0.75
        out.append(("cavity", (left, y0 + 0.5, front - 0.2), (right, y1 - 0.5, front)))
        out.append(("bone", (7.4, y0 + 0.5, front - 0.35), (8.6, y1 - 0.5, front - 0.2)))
        y = y0 + 1
        while y + 0.6 < y1 - 0.5:
            for rib_left, rib_right in ((x0 + 0.25, 7), (9, x1 - 0.25)):
                out.append(("bone", (rib_left, y, front - 0.65), (rib_right, y + 0.55, front - 0.35)))
            y += 1.5
    if "arms" not in present:
        middle = (z0 + z1) / 2
        for low_x, high_x in ((x0 - 0.25, x0), (x1, x1 + 0.25)):
            out.append(("cut", (low_x, y0 + 0.5, middle - 2), (high_x, y0 + 4.5, middle + 2)))
    return out


def element(material, low, high):
    size = [min(16, max(1, high[i] - low[i])) for i in range(3)]
    spans = {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1), "up": (0, 2), "down": (0, 2)}
    faces = {}
    for face, (u, v) in spans.items():
        tile = MIXED[material].get(face, MIXED[material]["default"]) if material in MIXED else material
        if tile in WHOLE_TILE:
            uv = [0, 0, 16, 16]
        else:
            # A different patch of the tile for each box, so none repeats.
            seed = int(abs(low[0] * 3 + low[1] * 5 + low[2] * 7))
            left, top = seed % (int(16 - size[u]) + 1), (seed // 3) % (int(16 - size[v]) + 1)
            uv = [left, top, left + size[u], top + size[v]]
        faces[face] = {"uv": uv, "texture": f"#{tile}"}
    return {"from": list(low), "to": list(high), "faces": faces}


def model(animal, boxes, **extra):
    elements = [element(*b) for b in boxes]
    used = sorted({face["texture"][1:] for e in elements for face in e["faces"].values()})
    textures = {m: texture_id(animal, m) for m in used}
    return {"ambientocclusion": False, "render_type": "cutout_mipped",
            "textures": {**textures, "particle": texture_id(animal, "fur")},
            "elements": elements, **extra}


# Where the hind feet hang from, in sixteenths.
ANKLES = (8, 9, 12)


def scaled(animal, origin):
    """Forge grows the baked model, past the reach of a block model's own boxes."""
    return {"origin": [c / 16 for c in origin], "scale": SIZE[animal]}


def hooked_model(animal, stage, stages):
    size = SIZE[animal]
    # A bar spreads the hind feet; it grows with the animal but stays thin.
    bar = [("hook", (5.75, ANKLES[1] - 0.5 / size, ANKLES[2] - 0.5 / size),
            (10.25, ANKLES[1] + 0.5 / size, ANKLES[2] + 0.5 / size))]
    # The hook is shrunk to match, so that it comes out its own size.
    hook = [(m, *[tuple(round(o + (c - o) / size, 4) for c, o in zip(end, ANKLES)) for end in (low, high)])
            for m, low, high in HOOK]
    present = STAGES[stages][stage]
    # Once the head is off, the belly is slit open.
    opened = present - {"belly"} if stage and "head" not in present else present
    boxes = list(parts(animal, opened, stage == 0))
    if stage:
        boxes += butchered(animal, present)
    return model(animal, [*boxes, *bar, *hook],
                 transform=scaled(animal, ANKLES))


def lying(animal):
    """The whole animal dead on its side, legs out from the belly and tail behind.

    Returns the boxes and the lowest and highest corner of the body (antlers and
    horns are left out of that, so they rest in the ground and not under it).
    """
    hanging = [(part, *found) for part in WHOLE for found in parts(animal, {part}, True)]
    hanging.sort(key=repr)
    belly = min(low[2] for part, _, low, _ in hanging if part == "torso")

    def middle(name):
        boxes = [(low, high) for part, _, low, high in hanging if part == name]
        return (min(low[2] for low, _ in boxes) + max(high[2] for _, high in boxes)) / 2

    hip, shoulder = middle("thighs"), middle("arms")
    top = max(high[1] for part, _, _, high in hanging if part == "arms")

    def turn(part, x, y, z):
        if part in ("legs", "thighs"):  # hind legs swing from the hips
            return x, z - hip, belly + 3 - y
        if part == "arms":  # forelegs swing from the shoulders
            return x, top + (z - shoulder), belly + 3 + (y - top)
        if part == "tail":
            return x, 2 - y, z
        return x, y, z

    turned = []
    for part, material, low, high in hanging:
        first, second = turn(part, *low), turn(part, *high)
        ends = [tuple(map(pick, first, second)) for pick in (min, max)]
        # Roll onto its side: the length lies along x and the width stands up.
        turned.append((part, material, *[(e[1], e[0], e[2]) for e in ends]))
    body = [b for b in turned if b[0] != "horns"]
    low = [min(b[2][i] for b in (body if i == 1 else turned)) for i in range(3)]
    high = [max(b[3][i] for b in (body if i == 1 else turned)) for i in range(3)]
    return [(m, a, b) for _, m, a, b in turned], low, high


def moved(boxes, shift):
    return [(m, tuple(a[i] + shift[i] for i in range(3)), tuple(b[i] + shift[i] for i in range(3)))
            for m, a, b in boxes]


def floor_model(animal):
    boxes, low, high = lying(animal)
    boxes = moved(boxes, (8 - (low[0] + high[0]) / 2, -low[1], 8 - (low[2] + high[2]) / 2))
    return model(animal, boxes, transform=scaled(animal, (8, 0, 8)))


def item_model(animal):
    """The carcass as an item: built lying down, as Butcher's Delight's are."""
    boxes, low, high = lying(animal)
    boxes = moved(boxes, [8 - (low[i] + high[i]) / 2 for i in range(3)])
    scale = round(15 / max(high[0] - low[0], high[2] - low[2]), 3)
    size = SIZE[animal]
    # Minecraft centres a dropped item a quarter block (times its scale) up, so
    # lift it by what the body needs beyond that.
    lift = max(0, round((high[1] - low[1]) / 2 * size - 4 * size + 0.5, 2))

    def view(amount, rotation=(0, 0, 0), up=0):
        return {"rotation": list(rotation), "translation": [0, up, 0], "scale": [amount] * 3}

    hand = view(round(size * 0.35, 3), (0, 45, 0), 2)
    return model(animal, boxes, gui_light="front", display={
        # Seen from the side in a slot, legs down.
        "gui": view(scale, (-90, 0, 0)), "ground": view(size, up=lift), "fixed": view(scale, (-90, 0, 0)),
        "thirdperson_righthand": hand, "thirdperson_lefthand": hand,
        "firstperson_righthand": hand, "firstperson_lefthand": hand,
    })


# Outline, shade, body and light of the meat; fat and its shade; bone and its shade.
FRESH = {"o": (108, 28, 30), "d": (146, 40, 40), "m": (178, 56, 52), "l": (204, 82, 72),
         "F": (236, 200, 184), "f": (204, 156, 142), "B": (236, 228, 204), "b": (192, 178, 148)}


def meat_tiles(palette=FRESH):
    """The 16 pixel tiles under the hide, a few flat shades each as vanilla's are."""
    def tile(chooser):
        image = Image.new("RGBA", (16, 16))
        for y in range(16):
            for x in range(16):
                image.putpixel((x, y), palette[chooser(x, y)] + (255,))
        return image

    def speck(x, y):  # the same scatter on every run
        return (x * 37 + y * 91 + x * y * 13) % 17

    def muscle(x, y):  # short slanted grain in blocks two pixels wide
        n = speck(x // 2, (y + x // 4) // 2)
        return "d" if n < 4 else "l" if n > 13 else "m"

    def capped(x, y):  # a fat cap with a ragged edge
        edge = (4, 4, 5, 5, 4, 3, 3, 4, 5, 5, 4, 4, 3, 4, 5, 4)[x]
        if y < edge:
            return "F" if y < edge - 1 else "f"
        return "F" if speck(x, y) == 0 and y > 9 else muscle(x, y)

    def ribs(x, y):  # bowed bones with fat beside them
        row = (y + (1 if 4 <= x < 12 else 0) - 1) % 5
        if row < 2:
            return "B" if row == 0 else "b"
        return "f" if row == 2 else muscle(x, y)

    def cut(x, y):  # the cut end: rind of fat, rings of meat round the bone
        dx, dy = abs(2 * x - 15), abs(2 * y - 15)
        ring = max(dx, dy, (dx + dy) * 2 // 3)
        if ring <= 3:
            return "b" if dx == 1 and dy == 1 else "B"
        if ring <= 5:
            return "o"
        if ring <= 11:
            return muscle(y, x)
        return "f" if ring == 13 else "F"

    def cavity(x, y):
        return "d" if speck(x // 2, y // 3) > 12 else "o"

    def sinew(x, y):  # pale streaks along the grain
        return "f" if (x + (y // 5) % 2) % 6 == 2 and speck(x, y // 3) > 3 else muscle(x, y)

    def fatty(x, y):
        return "f" if speck(x // 2, y // 2) < 3 else "F"

    def bone(x, y):
        return "b" if speck(x // 2, y // 2) < 3 else "B"

    tiles = {"meat": muscle, "marbled": capped, "ribs": ribs, "sinew": sinew, "cut": cut,
             "cavity": cavity, "fat": fatty, "bone": bone}
    return {f"carcass_{name}": tile(chooser) for name, chooser in tiles.items()}


def textures(animal, swatch):
    """The animal's own tiles, keyed by texture file name."""
    side = int(min(swatch.size) * 0.45)
    left, top = (swatch.width - side) // 2, (swatch.height - side) // 2
    fur = swatch.convert("RGB").crop((left, top, left + side, top + side)).resize((16, 16), Image.BOX)

    def mix(base, color, amount):
        return Image.blend(base.convert("RGB"), Image.new("RGB", (16, 16), color), amount).convert("RGBA")

    tint = TINTS[animal]
    horn = mix(fur, tint["horn"], 0.9)
    rings = ImageDraw.Draw(horn)
    for y in range(1, 16, 3):
        rings.line([(0, y), (15, y)], fill=tuple(int(c * 0.72) for c in tint["horn"]) + (255,))
    flat = Image.new("RGB", (16, 16), (128, 110, 96))
    return {
        f"{animal}_hide": fur.convert("RGBA"),
        f"{animal}_belly": mix(fur, *tint["belly"]),
        f"{animal}_mane": mix(fur, *tint["mane"]),
        f"{animal}_horn": horn,
        "carcass_dark": mix(flat, (34, 24, 20), 0.88),
        "carcass_pink": mix(flat, (206, 128, 126), 0.85),
    }
