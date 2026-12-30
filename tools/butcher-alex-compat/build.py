#!/usr/bin/env python3
"""Generate Butcher's Delight carcasses for Alex's Mobs from one table.

Writes the mirrored KubeJS scripts, loot tables, models and textures. Geometry is
Butcher's Delight's own, referenced by parent; textures are built from this repo's
Butcher's Delight Refresh pack (layout) and the Krea swatches in art/ (hide).
"""
import json
from pathlib import Path
from zipfile import ZipFile

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
TOOL = ROOT / "tools/butcher-alex-compat"
SERVER = ROOT / "server-config/kubejs"
CLIENT = ROOT / "client-config/kubejs"
PACK = ROOT / "client-config/resourcepacks/butchers-delight-refresh/assets/butchersdelight/textures"
BD_JAR = ROOT / "mods/Butchersdelight beta 1.20.1 2.1.0.jar"

FOODS = "butchersdelightfoods:"

# Butcher's Delight blockstates whose models each animal borrows, and the key in
# those models that holds the unskinned hide.
BASES = {
    "cow": ("deadcowblock", ["hookedcow", "hookedcowskinned", "hookedcowprocess_1",
                             "hookedcowprocess_2", "hookedcowprocess_3"], "dead_cow"),
    "goat": ("deadgoatblock", ["hooked_goat", "hookedgoatskinned", "hookedgoatp_1",
                               "hookedgoatp_2", "hookedgoatp_3"], "goat"),
    "sheep": ("deadsheepblock", ["hookedsheep", "hookedsheepskinned", "hookedsheepp_1",
                                 "hookedsheepp_2", "hookedsheepp_3"], "dead_sheep"),
    "pig": ("deadpigblock", ["hookedpig", "hookedpigp_1", "hookedpigp_2", "hookedpigp_3"], "pig"),
}

# hooked: drops for each hook stage, in order. floor: drops for cutting it on the
# ground. replaces: death drops the carcass takes the place of.
ANIMALS = {
    "bison": {
        "name": "Bison", "base": "cow",
        "replaces": ["alexsdelight:raw_bison", "minecraft:beef", "alexsmobs:bison_fur"],
        "floor": {"alexsdelight:raw_bison": 3, "alexsmobs:bison_fur": 1},
        "hooked": [{"alexsmobs:bison_fur": 2},
                   {"alexsdelight:raw_bison": 2},
                   {"alexsdelight:raw_bison": 2, "minecraft:beef": 1},
                   {"alexsdelight:raw_bison": 2, "minecraft:beef": 1},
                   {"alexsdelight:raw_bison": 1, "minecraft:beef": 1, "minecraft:bone": 1}],
    },
    "moose": {
        "name": "Moose", "base": "cow",
        "replaces": ["alexsmobs:moose_ribs"],
        "floor": {"alexsmobs:moose_ribs": 2, "minecraft:leather": 1},
        "hooked": [{"minecraft:leather": 3},
                   {"alexsmobs:moose_ribs": 2},
                   {"minecraft:beef": 2},
                   {"alexsmobs:moose_ribs": 2},
                   {"alexsmobs:moose_ribs": 1, "minecraft:beef": 1, "minecraft:bone": 2}],
    },
    "kangaroo": {
        "name": "Kangaroo", "base": "goat",
        "replaces": ["alexsmobs:kangaroo_meat", "alexsmobs:kangaroo_hide"],
        "floor": {"alexsmobs:kangaroo_meat": 2, "alexsmobs:kangaroo_hide": 1},
        "hooked": [{"alexsmobs:kangaroo_hide": 2},
                   {"alexsmobs:kangaroo_meat": 1},
                   {"alexsmobs:kangaroo_meat": 1},
                   {"alexsmobs:kangaroo_meat": 1},
                   {"alexsmobs:kangaroo_meat": 1, "minecraft:bone": 1}],
    },
    "gazelle": {
        "name": "Gazelle", "base": "sheep",
        "replaces": ["minecraft:mutton"],
        "floor": {"minecraft:mutton": 2},
        "hooked": [{"minecraft:leather": 1},
                   {"minecraft:mutton": 1},
                   {FOODS + "sheepshank": 1},
                   {FOODS + "sheeprack": 1},
                   {FOODS + "sheeploin": 1, "minecraft:bone": 1}],
    },
    "tusklin": {
        "name": "Tusklin", "base": "pig",
        "replaces": ["minecraft:porkchop"],
        "floor": {"minecraft:porkchop": 4},
        "hooked": [{"minecraft:porkchop": 2},
                   {FOODS + "ham": 1},
                   {FOODS + "porkribs": 1},
                   {FOODS + "porkloin": 1, "minecraft:porkchop": 1, "minecraft:bone": 1}],
    },
}


def item_id(animal):
    return f"kubejs:dead_{animal}"


def floor_id(animal):
    return f"kubejs:{animal}_carcass"


def hooked_id(animal, stage):
    return f"kubejs:hooked_{animal}" + (f"_{stage}" if stage else "")


def runtime_data():
    stages, carcasses = {}, {}
    for animal, spec in ANIMALS.items():
        hooked = spec["hooked"]
        carcasses[item_id(animal)] = {"floor": floor_id(animal), "hooked": hooked_id(animal, 0)}
        stages[floor_id(animal)] = {"next": "minecraft:air", "drops": spec["floor"], "wear": 2}
        for stage, drops in enumerate(hooked):
            last = stage == len(hooked) - 1
            stages[hooked_id(animal, stage)] = {
                "next": "butchersdelight:hook" if last else hooked_id(animal, stage + 1),
                "drops": drops, "wear": 1,
            }
    return {
        "carcasses": carcasses,
        "stages": stages,
        "deaths": {f"alexsmobs:{a}": {"carcass": item_id(a), "replaces": s["replaces"]}
                   for a, s in ANIMALS.items()},
    }


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    text = value if isinstance(value, str) else json.dumps(value, indent=2) + "\n"
    path.write_text(text)


def scripts():
    header = "// Generated by tools/butcher-alex-compat/build.py; edit that, not this file.\n"
    startup_data = [[a, s["name"], len(s["hooked"])] for a, s in ANIMALS.items()]
    for folder, data in (("startup_scripts", f"var bacAnimals = {json.dumps(startup_data)}\n"),
                         ("server_scripts", f"var bacData = {json.dumps(runtime_data(), indent=2)}\n"),
                         ("client_scripts", f"var bacItems = {json.dumps([item_id(a) for a in ANIMALS])}\n")):
        body = (TOOL / "src" / f"{folder}.js").read_text()
        for root in (SERVER, CLIENT):
            write(root / folder / "butcher_alex_compat.js", header + data + body)


def pool(name):
    return {"rolls": 1, "entries": [{"type": "minecraft:item", "name": name}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}


def loot_tables():
    for animal, spec in ANIMALS.items():
        blocks = {floor_id(animal): [item_id(animal)]}
        for stage in range(len(spec["hooked"])):
            # A whole carcass comes back with its hook; a cut one is spent.
            blocks[hooked_id(animal, stage)] = ["butchersdelight:hook"] + ([item_id(animal)] if not stage else [])
        for block, drops in blocks.items():
            write(SERVER / "data/kubejs/loot_tables/blocks" / f"{block.split(':')[1]}.json",
                  {"type": "minecraft:block", "pools": [pool(d) for d in drops]})


def bd_model(jar, blockstate):
    state = json.loads(jar.read(f"assets/butchersdelight/blockstates/{blockstate}.json"))
    model = state["variants"].get("facing=north")["model"].split(":")[1]
    return json.loads(jar.read(f"assets/butchersdelight/models/{model}.json"))


def block_assets(jar, block, blockstate, hide_texture, animal):
    source = bd_model(jar, blockstate)
    textures = dict(source["textures"])
    for key, value in textures.items():
        if value == f"butchersdelight:block/{hide_texture}":
            textures[key] = f"kubejs:block/{animal}_hide"
    if "particle" in textures and textures["particle"] != f"kubejs:block/{animal}_hide":
        textures["particle"] = f"kubejs:block/{animal}_hide"
    name = block.split(":")[1]
    assets = CLIENT / "assets/kubejs"
    write(assets / "models/block" / f"{name}.json",
          {"parent": source["parent"], "textures": textures, "render_type": "cutout_mipped"})
    write(assets / "blockstates" / f"{name}.json", {"variants": {
        f"facing={facing}": {"model": f"kubejs:block/{name}", **({"y": y} if y else {})}
        for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})


def hide(layout, swatch):
    """Paint the swatch over a model texture, keeping its shading, eyes and muzzle."""
    layout = layout.convert("RGBA")
    width, height = layout.size
    swatch = swatch.convert("RGB")
    edge = int(min(swatch.size) * 0.6)
    left, top = (swatch.width - edge) // 2, (swatch.height - edge) // 2
    fur = swatch.crop((left, top, left + edge, top + edge)).resize((64, 64), Image.BOX)
    luma = lambda p: 0.299 * p[0] + 0.587 * p[1] + 0.114 * p[2]
    pixels = [layout.getpixel((x, y)) for x in range(width) for y in range(height)]
    opaque = [luma(p) for p in pixels if p[3] and luma(p) >= 40]
    mean = sum(opaque) / len(opaque)
    out = layout.copy()
    for y in range(height):
        for x in range(width):
            r, g, b, a = layout.getpixel((x, y))
            if not a or luma((r, g, b)) < 40:
                continue
            # Gentle shading only: the cow's patches must not show through.
            shade = min(1.15, max(0.85, 1 + (luma((r, g, b)) - mean) / 500))
            out.putpixel((x, y), tuple(min(255, int(c * shade)) for c in fur.getpixel((x, y))) + (a,))
    return out


def icon(source):
    """Cut the flat backdrop out of a Krea icon and shrink it to 32 pixels."""
    image = source.convert("RGBA").resize((256, 256), Image.NEAREST)
    pixels = image.load()

    def near(a, b, limit=60):
        return sum(abs(a[i] - b[i]) for i in range(3)) <= limit

    # Flood from the border; some renders put a frame around the backdrop.
    for inset in (0, 12):
        seed = pixels[inset + 2, inset + 2][:3]
        edge = 255 - inset
        stack = [(i, j) for i in range(inset, edge + 1) for j in (inset, edge)]
        stack += [(j, i) for i, j in stack]
        seen = set()
        while stack:
            x, y = stack.pop()
            if (x, y) in seen or not (0 <= x < 256 and 0 <= y < 256):
                continue
            seen.add((x, y))
            if pixels[x, y][3] and not near(pixels[x, y], seed):
                continue
            pixels[x, y] = (0, 0, 0, 0)
            stack += [(x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)]
    for x in range(256):
        for y in range(256):
            if x < 12 or y < 12 or x > 243 or y > 243:
                pixels[x, y] = (0, 0, 0, 0)
    image = image.crop(image.getbbox())
    side = max(image.size)
    square = Image.new("RGBA", (side, side))
    square.paste(image, ((side - image.width) // 2, (side - image.height) // 2))
    return square.resize((32, 32), Image.NEAREST)


def assets():
    target = CLIENT / "assets/kubejs"
    with ZipFile(BD_JAR) as jar:
        for animal, spec in ANIMALS.items():
            floor_state, hooked_states, hide_texture = BASES[spec["base"]]
            block_assets(jar, floor_id(animal), floor_state, hide_texture, animal)
            for stage, blockstate in enumerate(hooked_states[:len(spec["hooked"])]):
                block_assets(jar, hooked_id(animal, stage), blockstate, hide_texture, animal)
            textures = target / "textures"
            (textures / "block").mkdir(parents=True, exist_ok=True)
            (textures / "item").mkdir(parents=True, exist_ok=True)
            hide(Image.open(PACK / "block" / f"{hide_texture}.png"),
                 Image.open(TOOL / "art" / f"fur_{animal}.png")).save(textures / "block" / f"{animal}_hide.png")
            icon(Image.open(TOOL / "art" / f"icon_{animal}.png")).save(textures / "item" / f"dead_{animal}.png")
            write(target / "models/item" / f"dead_{animal}.json",
                  {"parent": "minecraft:item/generated", "textures": {"layer0": f"kubejs:item/dead_{animal}"}})


def main():
    scripts()
    loot_tables()
    assets()


if __name__ == "__main__":
    main()
