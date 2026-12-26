"""Package the client-only EMI recipe integration and JEI bridge fixes."""
import importlib.util
import os
from pathlib import Path
import shutil
import subprocess
import uuid
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "emi-jei-compat-1.20.1-1.0.0.jar"
MOD_JARS = (
    "emi-1.1.24+1.20.1+forge.jar",
    "FarmersDelight-1.20.1-1.3.4.jar",
    "farmersrespite-1.20.1-2.1.2.jar",
    "skillet-compat-1.20.1-1.0.0.jar",
)


def classpath():
    spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
    season = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(season)
    base = season.classpath()
    if base is None:
        raise SystemExit("Forge 1.20.1 SRG libraries not found; set MC_LIBRARIES")
    jars = [ROOT / "mods" / name for name in MOD_JARS]
    missing = [path for path in jars if not path.is_file()]
    if missing:
        raise SystemExit(f"Build the skillet add-on and install EMI first; missing: {missing}")
    return os.pathsep.join([base, *(str(path) for path in jars)])


def compile_to(classes):
    subprocess.run(
        ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
         "-proc:none", "-nowarn", "-cp", classpath(), "-d", str(classes),
         *map(str, (SOURCE / "src").rglob("*.java"))],
        check=True,
        cwd=ROOT,
    )


def build():
    work = SOURCE / (".build-" + uuid.uuid4().hex)
    work.mkdir()
    try:
        classes = work / "classes"
        classes.mkdir()
        compile_to(classes)
        files = [SOURCE / "pack.mcmeta",
                 *(p for d in ("META-INF", "coremods", "assets")
                   for p in (SOURCE / d).rglob("*") if p.is_file())]
        entries = {path.relative_to(SOURCE).as_posix(): path.read_bytes() for path in files}
        entries.update({path.relative_to(classes).as_posix(): path.read_bytes()
                        for path in classes.rglob("*.class")})
        target = ROOT / "client-config/mods" / JAR_NAME
        with ZipFile(target, "w", compression=ZIP_DEFLATED) as jar:
            for name, data in sorted(entries.items()):
                info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
                info.compress_type = ZIP_DEFLATED
                info.external_attr = 0o100644 << 16
                jar.writestr(info, data)
        with ZipFile(target) as jar:
            required = {
                "clientfixes/emi/SkilletEmiPlugin.class",
                "META-INF/mods.toml",
                "coremods/emi_jei.js",
                "assets/emi_jei_compat/lang/en_us.json",
                "assets/emi_jei_compat/textures/gui/cookbook.png",
                "clientfixes/emi/CookbookScreen.class",
                "clientfixes/emi/KettleEmi.class",
                "clientfixes/emi/EffectInfoScrollPlugin.class",
                "clientfixes/emi/ScrollingEffectInfo.class",
                "clientfixes/emi/ItemInfoPlugin.class",
            }
            missing = required - set(jar.namelist())
            if missing:
                raise RuntimeError(f"EMI compatibility JAR is missing required entries: {sorted(missing)}")
        print(f"Built {target.relative_to(ROOT)}")
    finally:
        shutil.rmtree(work)


if __name__ == "__main__":
    build()
