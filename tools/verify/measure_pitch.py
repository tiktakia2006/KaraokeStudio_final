import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app" / "src"
SHIM = Path(__file__).resolve().parent / "kotlin_shim"
SOURCES = [
    *sorted((APP / "main/java/com/example/karaokestudio/domain").rglob("*.kt")),
    *[APP / f"main/java/com/example/karaokestudio/audio/{name}.kt" for name in ("DemoAudioGenerator", "DemoMelody", "ClassicSongs", "WavInfo")],
    APP / "test/java/com/example/karaokestudio/data/VoiceSynth.kt",
    SHIM / "Measure.kt",
]


def main():
    compiler = os.environ.get("KOTLINC") or shutil.which("kotlinc")
    if compiler is None:
        print("kotlinc не знайдено: додайте його в PATH або задайте змінну KOTLINC")
        return 2
    with tempfile.TemporaryDirectory() as temp:
        classes = Path(temp) / "classes"
        build = subprocess.run([compiler, *map(str, SOURCES), "-d", str(classes)], capture_output=True, text=True)
        if build.returncode != 0:
            print("\n".join(line for line in (build.stdout + build.stderr).splitlines() if "error:" in line))
            return 1
        stdlib = Path(compiler).resolve().parent.parent / "lib" / "kotlin-stdlib.jar"
        run = subprocess.run(["java", "-cp", os.pathsep.join([str(classes), str(stdlib)]), "MeasureKt"], capture_output=True, text=True)
        print("\n".join(line for line in run.stdout.splitlines() if line.startswith("|")))
        return run.returncode


if __name__ == "__main__":
    sys.exit(main())
