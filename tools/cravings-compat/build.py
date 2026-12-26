import importlib.util
import json
from pathlib import Path
import shutil
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo


SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "cravings-compat-1.20.1-1.0.0.jar"
REWARD_TIERS = Path("kubejs/config/craving_reward_tiers.json")


def reward_tiers():
    catalog = json.loads((ROOT / "tools/food-catalog/catalog.json").read_text())
    tiers = {
        item["id"]: item["tier"]
        for item in catalog["items"]
        if item["tier"] in {"tier_1", "tier_2", "tier_3", "tier_4"}
    }

    catalog_builder_spec = importlib.util.spec_from_file_location(
        "food_catalog_build", ROOT / "tools/food-catalog/build.py")
    catalog_builder = importlib.util.module_from_spec(catalog_builder_spec)
    catalog_builder_spec.loader.exec_module(catalog_builder)
    tiers.update({
        item_id: tier
        for item_id, tier in catalog_builder.reviewed_tiers().items()
        if tier in {"tier_1", "tier_2", "tier_3", "tier_4"}
    })

    hydration_builder_spec = importlib.util.spec_from_file_location(
        "hydration_build", ROOT / "tools/hydration-compat/build.py")
    hydration_builder = importlib.util.module_from_spec(hydration_builder_spec)
    hydration_builder_spec.loader.exec_module(hydration_builder)
    tiers.update({item_id: tier for item_id, tier in hydration_builder.PHASE_SIX_MEAL_TIERS.items()
                  if tier != "drink"})
    tiers.update({
        "kubejs:chicken_alfredo": "tier_4",
        "skillet_compat:bbq_ribs_serving": "tier_4",
    })
    return tiers


def build():
    entries = [SOURCE / "pack.mcmeta"]
    entries.extend(path for folder in ("META-INF", "coremods")
                   for path in (SOURCE / folder).rglob("*") if path.is_file())
    server_jar = ROOT / "mods" / JAR_NAME
    with ZipFile(server_jar, "w", compression=ZIP_DEFLATED) as jar:
        for path in sorted(entries):
            info = ZipInfo(path.relative_to(SOURCE).as_posix(), (1980, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.external_attr = 0o100644 << 16
            jar.writestr(info, path.read_bytes())
    (ROOT / "client-config/mods" / JAR_NAME).write_bytes(server_jar.read_bytes())
    tier_path = ROOT / "server-config" / REWARD_TIERS
    tier_path.parent.mkdir(parents=True, exist_ok=True)
    tier_path.write_text(json.dumps(reward_tiers(), indent=2, sort_keys=True) + "\n")
    client_tier_path = ROOT / "client-config" / REWARD_TIERS
    client_tier_path.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(tier_path, client_tier_path)
    for name in ("server_scripts/craving_foods.js",):
        path = Path("kubejs") / name
        target = ROOT / "client-config" / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes((ROOT / "server-config" / path).read_bytes())
    print(f"Built {JAR_NAME} and synchronized singleplayer scripts")


if __name__ == "__main__":
    build()
