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
    """Spine, hips and ribs, hanging from where the legs end."""
    half = width / 2
    return [*box("bones", "bone", (7.25, low, z + 2), (8.75, 3, z + 3.5)),
            *box("bones", "bone", (8 - half * 0.7, 0, z + 0.5), (8 + half * 0.7, 2, z + 2.5)),
            *[b for i in range(3) for b in box(
                "bones", "bone", (8 - half, low + 1 + i * 2.25, z), (8 + half, low + 1.9 + i * 2.25, z + 3))]]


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
SHARED = ("meat", "fat", "bone", "dark", "pink")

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


def parts(animal, present, furred):
    for part, material, low, high in SHAPES[animal]:
        if part not in present:
            continue
        if not furred and material in ("fur", "belly", "mane"):
            material = "fat" if material == "belly" else "meat"
        yield material, low, high


def element(material, low, high):
    size = [min(16, max(1, high[i] - low[i])) for i in range(3)]
    spans = {"north": (0, 1), "south": (0, 1), "east": (2, 1), "west": (2, 1), "up": (0, 2), "down": (0, 2)}
    return {"from": list(low), "to": list(high), "faces": {
        face: {"uv": [0, 0, size[u], size[v]], "texture": f"#{material}"} for face, (u, v) in spans.items()}}


def model(animal, boxes, **extra):
    boxes = list(boxes)
    used = sorted({material for material, _, _ in boxes})
    textures = {m: texture_id(animal, m) for m in used}
    return {"ambientocclusion": False, "render_type": "cutout_mipped",
            "textures": {**textures, "particle": texture_id(animal, "fur")},
            "elements": [element(*b) for b in boxes], **extra}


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
    return model(animal, [*parts(animal, STAGES[stages][stage], stage == 0), *bar, *hook],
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


def textures(animal, swatch, meat_layout):
    """16 pixel tiles, keyed by texture file name."""
    side = int(min(swatch.size) * 0.45)
    left, top = (swatch.width - side) // 2, (swatch.height - side) // 2
    fur = swatch.convert("RGB").crop((left, top, left + side, top + side)).resize((16, 16), Image.BOX)

    def mix(base, color, amount):
        return Image.blend(base.convert("RGB"), Image.new("RGB", (16, 16), color), amount).convert("RGBA")

    # A patch of flank from the skinned cow: all muscle, no face or gaps.
    meat = meat_layout.convert("RGBA").crop((24, 16, 40, 32))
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
        "carcass_meat": meat,
        "carcass_fat": mix(meat, (236, 190, 170), 0.45),
        "carcass_bone": mix(flat, (232, 224, 204), 0.92),
        "carcass_dark": mix(flat, (34, 24, 20), 0.88),
        "carcass_pink": mix(flat, (206, 128, 126), 0.85),
    }
