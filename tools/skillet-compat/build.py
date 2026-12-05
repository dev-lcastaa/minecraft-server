import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import uuid
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo


SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "skillet-compat-1.20.1-1.0.0.jar"
MOD_JARS = ("FarmersDelight-1.20.1-1.3.4.jar",)
RECIPE_SCRIPT = Path("kubejs/server_scripts/skillet_recipes.js")


def classpath():
    spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
    season = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(season)
    base = season.classpath()
    if base is None:
        return None
    return os.pathsep.join([base, *(str(ROOT / "mods" / jar) for jar in MOD_JARS)])


def compile_to(classes, *extra):
    cp = classpath()
    if cp is None:
        raise SystemExit("Forge 1.20.1 SRG libraries not found; set MC_LIBRARIES")
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-proc:none", "-nowarn", "-cp", cp, "-d", str(classes),
                    *map(str, (SOURCE / "src").rglob("*.java")), *map(str, extra)], check=True, cwd=ROOT)


COOKBOOK_TABS = ("tier_1", "tier_2", "tier_3", "tier_4", "drinks", "monster_foods", "excluded")


def cookbook_tags(catalog_items, extra_tiers):
    """Ultimate Cookbook tab tags keyed by tab name, built from the reviewed food catalog."""
    tags = {tab: set() for tab in COOKBOOK_TABS}
    tiers = {item["id"]: item["tier"] for item in catalog_items}
    tiers.update(extra_tiers)
    for item_id, tier in tiers.items():
        if tier == "drink":
            tags["drinks"].add(item_id)
        elif tier == "excluded":
            tags["excluded"].add(item_id)
        elif item_id.startswith("dungeonsdelight:"):
            tags["monster_foods"].add(item_id)
        else:
            tags[tier].add(item_id)
    return {tab: {"replace": False, "values": [{"id": item_id, "required": False} for item_id in sorted(ids)]}
            for tab, ids in tags.items()}


def build():
    work = SOURCE / (".build-" + uuid.uuid4().hex)
    work.mkdir()
    try:
        classes = work / "classes"
        classes.mkdir()
        compile_to(classes)
        spec = importlib.util.spec_from_file_location("skillet_audit", SOURCE / "audit.py")
        audit = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(audit)
        report = audit.write_report()
        catalog_spec = importlib.util.spec_from_file_location(
            "food_catalog_build", ROOT / "tools/food-catalog/build.py")
        catalog_builder = importlib.util.module_from_spec(catalog_spec)
        catalog_spec.loader.exec_module(catalog_builder)
        catalog = catalog_builder.build()
        food_items = {item["id"]: item for item in catalog["items"]}
        reviewed = catalog_builder.reviewed_tiers()
        routes = {}
        for entry in report["recipes"]:
            if entry["decision"] == "keep":
                continue
            experiences = {}
            for item_id in entry["outputs"]:
                item = food_items.get(item_id)
                if item and item["experience_per_cook"] is not None:
                    experiences[item_id] = item["experience_per_cook"]
                elif not item and item_id in reviewed:
                    experiences[item_id] = catalog_builder.XP_PER_COOK[reviewed[item_id]]
            if experiences:
                routes[entry["id"]] = experiences
        hydration_spec = importlib.util.spec_from_file_location(
            "hydration_build", ROOT / "tools/hydration-compat/build.py")
        hydration = importlib.util.module_from_spec(hydration_spec)
        hydration_spec.loader.exec_module(hydration)
        entries = {path.relative_to(SOURCE).as_posix(): path.read_bytes()
                   for folder in ("META-INF", "coremods", "assets", "data")
                   for path in (SOURCE / folder).rglob("*") if path.is_file()}
        entries["pack.mcmeta"] = (SOURCE / "pack.mcmeta").read_bytes()
        for tab, tag in cookbook_tags(catalog["items"], hydration.PHASE_SIX_MEAL_TIERS).items():
            entries[f"data/skillet_compat/tags/items/cookbook/{tab}.json"] = json.dumps(tag, indent=2).encode()
        entries["skillet_meals.json"] = json.dumps(routes, sort_keys=True).encode()
        entries.update({path.relative_to(classes).as_posix(): path.read_bytes()
                        for path in (classes / "serverfixes").rglob("*.class")})
        artifact = work / JAR_NAME
        with ZipFile(artifact, "w", compression=ZIP_DEFLATED) as jar:
            for name, data in sorted(entries.items()):
                info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
                info.compress_type = ZIP_DEFLATED
                info.external_attr = 0o100644 << 16
                jar.writestr(info, data)
        with ZipFile(artifact) as jar:
            required = {
                "pack.mcmeta",
                "skillet_meals.json",
                "META-INF/coremods.json",
                "META-INF/mods.toml",
                "assets/skillet_compat/textures/gui/skillet.png",
                "assets/skillet_compat/textures/item/bbq_ribs_feast.png",
                "assets/skillet_compat/blockstates/bbq_ribs_feast.json",
                "assets/skillet_compat/models/block/bbq_ribs_feast.json",
                "assets/skillet_compat/models/item/bbq_ribs_feast.json",
                "assets/skillet_compat/models/item/bbq_ribs_serving.json",
                "assets/skillet_compat/models/item/ultimate_cookbook.json",
                "assets/skillet_compat/textures/item/ultimate_cookbook.png",
                "data/skillet_compat/recipes/ultimate_cookbook.json",
                *(f"data/skillet_compat/tags/items/cookbook/{tab}.json" for tab in COOKBOOK_TABS),
                "coremods/skillet_compat.js",
                "serverfixes/skillet/UltimateCookbookItem.class",
                "serverfixes/skillet/SkilletRuntime.class",
            }
            missing = required - set(jar.namelist())
            if missing:
                raise RuntimeError(f"Skillet add-on is missing required JAR entries: {sorted(missing)}")
        destination = ROOT / "mods" / JAR_NAME
        artifact.replace(destination)
        client = ROOT / "client-config/mods" / JAR_NAME
        client.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(destination, client)
        # Replace the previously deployed unconditional removal script on persistent worlds.
        script = "// Crafting routes are now applied to loaded recipes by skillet-compat.\n"
        for base in (ROOT / "server-config", ROOT / "client-config"):
            target = base / RECIPE_SCRIPT
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(script)
        if destination.read_bytes() != client.read_bytes():
            raise RuntimeError("Server and client skillet add-on JARs differ")
        print(f"Built and mirrored {JAR_NAME}")
    finally:
        shutil.rmtree(work)


if __name__ == "__main__":
    build()
