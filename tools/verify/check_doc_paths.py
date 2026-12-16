import glob
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
APP = os.path.join(ROOT, "app", "src", "main", "java", "com", "example", "karaokestudio")
BASES = [
    ROOT,
    os.path.join(ROOT, "docs"),
    os.path.join(ROOT, "server"),
    os.path.join(ROOT, "server", "src"),
    os.path.join(ROOT, "server", "test"),
    os.path.join(ROOT, "server", "tools"),
    os.path.join(ROOT, "app"),
    os.path.join(ROOT, "app", "src", "main"),
    APP,
    os.path.join(ROOT, "app", "src", "test", "java", "com", "example", "karaokestudio"),
    os.path.join(ROOT, "app", "src", "androidTest", "java", "com", "example", "karaokestudio"),
    os.path.join(ROOT, "tools"),
    os.path.join(ROOT, "deploy"),
]
EXTENSIONS = (".kt", ".kts", ".js", ".py", ".md", ".yml", ".yaml", ".sql", ".xml", ".mermaid", ".json", ".png", ".svg", ".toml", ".properties", ".service", ".pro", ".txt")
IGNORED = ("outputs/", "keystore.properties", "karaoke-release.jks", "gradlew", "gradle-wrapper.jar", "local.properties", ".env", "data/", "2.json", "3.json", "/privacy", "/health", "/ready", "/metrics", "/admin", "/api/")

ALL_FILES = []
for folder, dirs, files in os.walk(ROOT):
    dirs[:] = [d for d in dirs if d not in {".git", "node_modules", "__pycache__", ".gradle", "build"}]
    for name in files:
        ALL_FILES.append(os.path.relpath(os.path.join(folder, name), ROOT).replace(os.sep, "/"))
SKIPPED_DIRS = ("build/", ".idea/", "recordings/", "backups/")

missing = []
checked = 0
for doc in sorted(glob.glob(os.path.join(ROOT, "**", "*.md"), recursive=True)):
    if "node_modules" in doc:
        continue
    text = open(doc, encoding="utf8").read()
    text = re.sub(r"```.*?```", "", text, flags=re.S)
    for span in re.findall(r"`([^`\n]+)`", text):
        token = span.strip().rstrip(".,;:")
        if " " in token or "*" in token or "<" in token or "{" in token or token.startswith(("http", "-", "$", "npm", "node", "cd ")):
            continue
        if "/" not in token and not token.endswith(EXTENSIONS):
            continue
        if not (token.endswith(EXTENSIONS) or token.endswith("/") or "/" in token):
            continue
        if any(item in token for item in IGNORED) or token.startswith("/"):
            continue
        cleaned = token.split("#")[0].split(":")[0]
        if not cleaned or cleaned.startswith(".") and not cleaned.startswith(".github") or "..." in cleaned.replace("…/", "") or token in SKIPPED_DIRS:
            continue
        if not cleaned.endswith(EXTENSIONS) and not cleaned.endswith("/"):
            continue
        if cleaned in SKIPPED_DIRS or cleaned.startswith("W/"):
            continue
        checked += 1
        suffix = cleaned[2:] if cleaned.startswith("…/") else cleaned
        if cleaned.startswith("…/") or "/" not in cleaned:
            if any(item == suffix or item.endswith("/" + suffix) for item in ALL_FILES):
                continue
            missing.append((os.path.relpath(doc, ROOT), token))
            continue
        candidates = [os.path.join(base, cleaned) for base in BASES]
        candidates.append(os.path.join(os.path.dirname(doc), cleaned))
        if not any(os.path.exists(candidate) for candidate in candidates):
            missing.append((os.path.relpath(doc, ROOT), token))

print(f"Перевірено посилань на файли: {checked}")
for doc, token in missing:
    print(f"  {doc}: {token}")
print(f"НЕ ЗНАЙДЕНО: {len(missing)}")
sys.exit(1 if missing else 0)
