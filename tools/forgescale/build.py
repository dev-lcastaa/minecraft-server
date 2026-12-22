import importlib.util
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR = ROOT / "mods/forgescale-1.20.1-2.14.0.jar"


def classpath():
    spec = importlib.util.spec_from_file_location("season_build", SOURCE.parent / "jade-season-compat/build.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module.classpath()


def compile_to(classes, *extra):
    cp = classpath()
    if not cp:
        raise SystemExit("Set MC_LIBRARIES to Forge 1.20.1 SRG libraries")
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-nowarn",
                    "-proc:none", "-cp", cp, "-d", classes, *(SOURCE / "src").rglob("*.java"), *extra], check=True)


def build():
    with tempfile.TemporaryDirectory(dir=SOURCE) as work:
        classes = Path(work)
        compile_to(classes)
        with ZipFile(classes / JAR.name, "w") as jar:
            jar.writestr(ZipInfo("pack.mcmeta"), (SOURCE / "pack.mcmeta").read_bytes(), ZIP_DEFLATED)
            for base, folder in [(SOURCE, "META-INF"), (SOURCE, "coremods"), (classes, "serverfixes")]:
                for path in sorted((base / folder).rglob("*")):
                    if path.is_file():
                        jar.writestr(ZipInfo(path.relative_to(base).as_posix()), path.read_bytes(), ZIP_DEFLATED)
        (classes / JAR.name).replace(JAR)


if __name__ == "__main__":
    build()
