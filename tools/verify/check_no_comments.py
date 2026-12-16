import ast
import io
import os
import re
import sys
import tokenize

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SKIP_DIRS = {".git", ".gradle", "node_modules", "build", "__pycache__", ".idea", "data", "png", "svg"}
C_LIKE = {".kt", ".kts", ".js", ".mjs", ".java"}
HASH_LIKE = {".yml", ".yaml", ".properties", ".toml", ".service", ".conf"}
HASH_NAMES = {"Dockerfile", ".gitignore", ".dockerignore", ".env.example", "Caddyfile", "proguard-rules.pro"}
JS_REGEX_PREV = set("(,=:[!&|?{};+-*%<>~^")
JS_KEYWORDS_BEFORE_REGEX = {"return", "typeof", "case", "in", "of", "delete", "void", "throw", "new", "else", "do"}


def scan_c_like(text, js):
    found = []
    i = 0
    n = len(text)
    line = 1
    last_significant = ""
    last_word = ""
    template_depth = []
    while i < n:
        ch = text[i]
        two = text[i:i + 2]
        if ch == "\n":
            line += 1
            i += 1
            continue
        if two == "//":
            found.append((line, text[i:text.find("\n", i) if text.find("\n", i) != -1 else n].strip()))
            end = text.find("\n", i)
            i = n if end == -1 else end
            continue
        if two == "/*":
            end = text.find("*/", i + 2)
            end = n if end == -1 else end + 2
            found.append((line, text[i:i + 40].strip()))
            line += text.count("\n", i, end)
            i = end
            continue
        if js and ch == "/" and (last_significant in JS_REGEX_PREV or last_significant == "" or last_word in JS_KEYWORDS_BEFORE_REGEX):
            j = i + 1
            in_class = False
            while j < n and text[j] != "\n":
                if text[j] == "\\":
                    j += 2
                    continue
                if text[j] == "[":
                    in_class = True
                elif text[j] == "]":
                    in_class = False
                elif text[j] == "/" and not in_class:
                    break
                j += 1
            i = j + 1
            while i < n and text[i].isalpha():
                i += 1
            last_significant = ")"
            last_word = ""
            continue
        if text[i:i + 3] == '"""':
            end = text.find('"""', i + 3)
            end = n if end == -1 else end + 3
            line += text.count("\n", i, end)
            i = end
            last_significant = '"'
            last_word = ""
            continue
        if ch in "\"'`":
            quote = ch
            j = i + 1
            while j < n:
                if text[j] == "\\":
                    j += 2
                    continue
                if text[j] == "\n":
                    line += 1
                    if quote != "`":
                        break
                if quote == "`" and text[j:j + 2] == "${":
                    depth = 1
                    j += 2
                    while j < n and depth:
                        if text[j] == "{":
                            depth += 1
                        elif text[j] == "}":
                            depth -= 1
                        j += 1
                    continue
                if text[j] == quote:
                    break
                j += 1
            i = j + 1
            last_significant = '"'
            last_word = ""
            continue
        if ch.isalnum() or ch == "_":
            j = i
            while j < n and (text[j].isalnum() or text[j] == "_"):
                j += 1
            last_word = text[i:j]
            last_significant = "a"
            i = j
            continue
        if not ch.isspace():
            last_significant = ch
            last_word = ""
        i += 1
    return found


def scan_python(text):
    found = []
    for token in tokenize.generate_tokens(io.StringIO(text).readline):
        if token.type == tokenize.COMMENT:
            found.append((token.start[0], token.string))
    tree = ast.parse(text)
    for node in ast.walk(tree):
        if isinstance(node, (ast.Module, ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef)):
            body = getattr(node, "body", [])
            if body and isinstance(body[0], ast.Expr) and isinstance(getattr(body[0], "value", None), ast.Constant) and isinstance(body[0].value.value, str):
                found.append((body[0].lineno, "docstring"))
    return found


def scan_sql(text):
    found = []
    i = 0
    n = len(text)
    line = 1
    while i < n:
        ch = text[i]
        if ch == "\n":
            line += 1
        elif ch == "'":
            j = i + 1
            while j < n:
                if text[j] == "'" and text[j + 1:j + 2] == "'":
                    j += 2
                    continue
                if text[j] == "'":
                    break
                j += 1
            line += text.count("\n", i, j)
            i = j
        elif text[i:i + 2] == "--":
            found.append((line, "--"))
            end = text.find("\n", i)
            i = n if end == -1 else end - 1
        elif text[i:i + 2] == "/*":
            found.append((line, "/*"))
            end = text.find("*/", i)
            end = n if end == -1 else end + 1
            line += text.count("\n", i, end)
            i = end
        i += 1
    return found


def scan_xml(text):
    return [(text.count("\n", 0, m.start()) + 1, "<!--") for m in re.finditer(r"<!--", text)]


def scan_hash(text):
    found = []
    for number, raw in enumerate(text.splitlines(), 1):
        stripped = raw.strip()
        if stripped.startswith("#"):
            if number == 1 and stripped.startswith("#!"):
                continue
            found.append((number, stripped[:40]))
            continue
        quote = None
        for index, ch in enumerate(raw):
            if quote:
                if ch == quote:
                    quote = None
            elif ch in "\"'":
                quote = ch
            elif ch == "#" and index > 0 and raw[index - 1] in " \t":
                found.append((number, raw[index:index + 40]))
                break
    return found


def classify(path):
    name = os.path.basename(path)
    ext = os.path.splitext(name)[1]
    if ext == ".js" or ext == ".mjs":
        return "js"
    if ext in (".kt", ".kts", ".java"):
        return "c"
    if ext == ".py":
        return "py"
    if ext == ".sql":
        return "sql"
    if ext == ".xml":
        return "xml"
    if name in HASH_NAMES or ext in HASH_LIKE:
        return "hash"
    if name.endswith(".md") or ext in (".json", ".mermaid", ".png", ".svg", ".jar", ".zip"):
        return None
    return None


def main():
    problems = []
    checked = 0
    for folder, dirs, files in os.walk(ROOT):
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for name in files:
            path = os.path.join(folder, name)
            kind = classify(path)
            if kind is None:
                continue
            try:
                with open(path, encoding="utf-8") as handle:
                    text = handle.read()
            except UnicodeDecodeError:
                continue
            checked += 1
            if kind == "js":
                found = scan_c_like(text, True)
            elif kind == "c":
                found = scan_c_like(text, False)
            elif kind == "py":
                found = scan_python(text)
            elif kind == "sql":
                found = scan_sql(text)
            elif kind == "xml":
                found = scan_xml(text)
            else:
                found = scan_hash(text)
            for line, snippet in found:
                problems.append(f"{os.path.relpath(path, ROOT)}:{line}: {snippet}")
    print(f"Перевірено файлів: {checked}")
    for item in problems:
        print(item)
    print(f"КОМЕНТАРІВ: {len(problems)}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
