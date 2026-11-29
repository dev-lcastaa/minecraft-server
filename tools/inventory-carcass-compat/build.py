from pathlib import Path
import shutil
import subprocess
from uuid import uuid4
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo


SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "inventory-carcass-compat-1.20.1-1.0.0.jar"
SCRIPT = Path("kubejs/startup_scripts/inventory_carcass_stacks.js")
HELPERS = tuple(Path("net/serverfixes/inventory") / (name + ".class")
                for name in ("CarryOnPermissionProbeEvent", "ButcherDrops"))
PACK = ROOT / "server-config/new-world/datapacks/butchers-delight-compat"


def build():
    work = SOURCE / (".build-" + uuid4().hex)
    work.mkdir()
    try:
        api = {
            "net.minecraft.core.BlockPos": "public class BlockPos {}",
            "net.minecraft.world.entity.player.Player": "public class Player {}",
            "net.minecraft.world.level.LevelAccessor": "public interface LevelAccessor {}",
            "net.minecraft.world.level.Level": "public class Level implements LevelAccessor {}",
            "net.minecraft.server.level.ServerLevel": """
                public class ServerLevel extends net.minecraft.world.level.Level {
                    public boolean m_7967_(net.minecraft.world.entity.Entity entity) { return true; }
                }
            """,
            "net.minecraft.world.entity.Entity": "public class Entity {}",
            "net.minecraft.world.entity.item.ItemEntity": """
                public class ItemEntity extends net.minecraft.world.entity.Entity {
                    public ItemEntity(net.minecraft.world.level.Level level, double x, double y, double z,
                        net.minecraft.world.item.ItemStack stack) {}
                    public void m_32010_(int delay) {}
                }
            """,
            "net.minecraft.world.level.ItemLike": "public interface ItemLike {}",
            "net.minecraft.world.item.Item": "public class Item implements net.minecraft.world.level.ItemLike {}",
            "net.minecraft.world.item.ItemStack": """
                public class ItemStack { public ItemStack(net.minecraft.world.level.ItemLike item) {} }
            """,
            "net.minecraft.resources.ResourceLocation": "public class ResourceLocation { public ResourceLocation(String id) {} }",
            "net.minecraftforge.registries.IForgeRegistry": """
                public interface IForgeRegistry {
                    boolean containsKey(net.minecraft.resources.ResourceLocation key);
                    Object getValue(net.minecraft.resources.ResourceLocation key);
                }
            """,
            "net.minecraftforge.registries.ForgeRegistries": """
                public class ForgeRegistries { public static final IForgeRegistry ITEMS = null; }
            """,
            "net.minecraft.world.level.block.state.BlockState": "public class BlockState {}",
            "net.minecraftforge.event.level.BlockEvent": """
                public class BlockEvent {
                    public static class BreakEvent {
                        public BreakEvent(net.minecraft.world.level.Level level,
                            net.minecraft.core.BlockPos pos,
                            net.minecraft.world.level.block.state.BlockState state,
                            net.minecraft.world.entity.player.Player player) {}
                    }
                }
            """,
        }
        sources = []
        for name, body in api.items():
            path = work / (name.replace(".", "/") + ".java")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("package " + name.rsplit(".", 1)[0] + ";\n" + body)
            sources.append(str(path))
        sources.extend(str(path) for path in (SOURCE / "src").rglob("*.java"))
        compiler = ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
        output = ["-d", str(work), *sources]
        result = subprocess.run(
            [*compiler, "--release", "17", *output], cwd=ROOT, capture_output=True, text=True,
        )
        if result.returncode and "release version 17 not supported" in result.stderr:
            # The local reduced Java 25 runtime lacks ct.sym; these helpers use only our API stubs.
            print("No Java 17 ct.sym; compiling the helpers with source/target 17")
            subprocess.run(
                [*compiler, "-source", "17", "-target", "17", *output], cwd=ROOT, check=True,
            )
        elif result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
        entries = {Path("pack.mcmeta"): (SOURCE / "pack.mcmeta").read_bytes()}
        for folder in ("META-INF", "coremods"):
            entries.update({
                path.relative_to(SOURCE): path.read_bytes()
                for path in (SOURCE / folder).rglob("*") if path.is_file()
            })
        entries.update({
            path.relative_to(PACK): path.read_bytes()
            for path in (PACK / "data").rglob("*.json")
        })
        for helper in HELPERS:
            entries[helper] = (work / helper).read_bytes()
        server = ROOT / "mods" / JAR_NAME
        with ZipFile(server, "w", compression=ZIP_DEFLATED) as jar:
            for path, content in sorted(entries.items()):
                info = ZipInfo(path.as_posix(), (1980, 1, 1, 0, 0, 0))
                info.compress_type = ZIP_DEFLATED
                info.external_attr = 0o100644 << 16
                jar.writestr(info, content)
        client = ROOT / "client-config/mods" / JAR_NAME
        client.parent.mkdir(parents=True, exist_ok=True)
        client.write_bytes(server.read_bytes())
        for relative in (SCRIPT, Path("kubejs/server_scripts/butchers_cleaver_compat.js"),
                         Path("kubejs/client_scripts/butchers_cleaver_compat.js")):
            overlay = ROOT / "client-config" / relative
            overlay.parent.mkdir(parents=True, exist_ok=True)
            overlay.write_bytes((ROOT / "server-config" / relative).read_bytes())
        print(f"Built {JAR_NAME}; mirrored add-on and startup script")
    finally:
        shutil.rmtree(work)


if __name__ == "__main__":
    build()
