import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app" / "src"
SHIM = Path(__file__).resolve().parent / "kotlin_shim"
ALLOWED_IMPORTS = (
    "org.junit.",
    "kotlin.",
    "java.",
    "com.example.karaokestudio.domain.",
    "com.example.karaokestudio.data.backup.",
    "com.example.karaokestudio.audio.DemoAudioGenerator",
    "com.example.karaokestudio.audio.DemoMelody",
    "com.example.karaokestudio.audio.ClassicSongs",
    "com.example.karaokestudio.audio.ClassicSong",
    "com.example.karaokestudio.audio.ClassicPhrase",
    "com.example.karaokestudio.audio.DemoPreset",
    "com.example.karaokestudio.audio.WavInfo",
)
MAIN_FILES = [
    *sorted((APP / "main/java/com/example/karaokestudio/domain").rglob("*.kt")),
    APP / "main/java/com/example/karaokestudio/audio/DemoAudioGenerator.kt",
    APP / "main/java/com/example/karaokestudio/audio/DemoMelody.kt",
    APP / "main/java/com/example/karaokestudio/audio/WavInfo.kt",
    APP / "main/java/com/example/karaokestudio/audio/ClassicSongs.kt",
    APP / "main/java/com/example/karaokestudio/data/backup/MiniJson.kt",
    APP / "main/java/com/example/karaokestudio/data/backup/BackupArchive.kt",
]


def find_compiler():
    explicit = os.environ.get("KOTLINC")
    if explicit and Path(explicit).exists():
        return explicit
    return shutil.which("kotlinc")


def testable(path):
    for line in path.read_text(encoding="utf-8").splitlines():
        match = re.match(r"import ([\w.]+)", line)
        if match and not match.group(1).startswith(ALLOWED_IMPORTS):
            return False
    return True


def run(command, **kwargs):
    return subprocess.run(command, capture_output=True, text=True, **kwargs)


def main():
    compiler = find_compiler()
    if compiler is None:
        print("kotlinc не знайдено: додайте його в PATH або задайте змінну KOTLINC")
        return 2
    tests = [path for path in sorted((APP / "test").rglob("*.kt")) if testable(path)]
    with tempfile.TemporaryDirectory() as temp:
        shim_jar = Path(temp) / "shim.jar"
        result = run([compiler, str(SHIM / "Shim.kt"), str(SHIM / "Runner.kt"), "-d", str(shim_jar)])
        if result.returncode != 0:
            print(result.stdout + result.stderr)
            return 1
        classes = Path(temp) / "classes"
        sources = [str(path) for path in MAIN_FILES + tests]
        result = run([compiler, *sources, "-cp", str(shim_jar), "-d", str(classes)])
        errors = [line for line in (result.stdout + result.stderr).splitlines() if "error:" in line]
        if result.returncode != 0:
            print("\n".join(errors) or result.stderr)
            return 1
        names = sorted(
            str(path.relative_to(classes)).replace(os.sep, ".")[: -len(".class")]
            for path in classes.rglob("*Test.class")
        )
        stdlib = Path(compiler).resolve().parent.parent / "lib" / "kotlin-stdlib.jar"
        classpath = os.pathsep.join([str(classes), str(shim_jar), str(stdlib)])
        outcome = run(["java", "-cp", classpath, "RunnerKt", *names])
        lines = [line for line in outcome.stdout.splitlines() if line.startswith(("FAIL", "PASS"))]
        print("\n".join(lines))
        print("Тестових файлів:", len(tests))
        return outcome.returncode


if __name__ == "__main__":
    sys.exit(main())
