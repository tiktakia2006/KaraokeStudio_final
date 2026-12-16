import glob
import os
import re
import sys
import xml.dom.minidom

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RES = os.path.join(ROOT, "app", "src", "main", "res")
problems = []


def split_args(text, start):
    depth = 0
    args = []
    current = []
    index = start
    in_string = False
    while index < len(text):
        ch = text[index]
        if in_string:
            current.append(ch)
            if ch == "\\":
                index += 1
                current.append(text[index])
            elif ch == '"':
                in_string = False
        elif ch == '"':
            in_string = True
            current.append(ch)
        elif ch in "([{":
            depth += 1
            current.append(ch)
        elif ch in ")]}":
            if depth == 0:
                break
            depth -= 1
            current.append(ch)
        elif ch == "," and depth == 0:
            args.append("".join(current).strip())
            current = []
        else:
            current.append(ch)
        index += 1
    tail = "".join(current).strip()
    if tail:
        args.append(tail)
    return args


def specifiers(value):
    return re.findall(r"%(?:(\d+)\$)?0?\d*[sd]", value.replace("%%", ""))


for path in glob.glob(os.path.join(RES, "**", "*.xml"), recursive=True):
    try:
        xml.dom.minidom.parse(path)
    except Exception as error:
        problems.append(f"{os.path.relpath(path, ROOT)}: некоректний XML ({error})")

strings_path = os.path.join(RES, "values", "strings.xml")
text = open(strings_path, encoding="utf8").read()
names = re.findall(r'<string name="([^"]+)"', text)
for name in sorted({n for n in names if names.count(n) > 1}):
    problems.append(f"strings.xml: повторюваний ключ {name}")
values = {m.group(1): m.group(2) for m in re.finditer(r'<string name="([^"]+)"[^>]*>(.*?)</string>', text, re.S)}
for name, value in values.items():
    if re.search(r"(?<!\\)'", value):
        problems.append(f"strings.xml: {name} містить неекранований апостроф")
    if re.search(r"%(?!\d+\$0?\d*[sd]|%|s|d)", value.replace("%%", "")):
        problems.append(f"strings.xml: {name} містить некоректний специфікатор формату")
    found = specifiers(value)
    if found and any(f == "" for f in found) and len(found) > 1:
        problems.append(f"strings.xml: {name} змішує позиційні й непозиційні специфікатори")

calls = 0
for path in glob.glob(os.path.join(ROOT, "app", "src", "**", "*.kt"), recursive=True):
    source = open(path, encoding="utf8").read()
    for match in re.finditer(r"(stringResource|getString|AppText\.get)\(\s*R\.string\.([A-Za-z0-9_]+)", source):
        calls += 1
        name = match.group(2)
        after = source[match.end():]
        args = split_args(after, 0)
        if args and args[0] == "":
            args = args[1:]
        extra = len([a for a in args if a])
        value = values.get(name)
        if value is None:
            problems.append(f"{os.path.relpath(path, ROOT)}: немає ресурсу {name}")
            continue
        needed = len(set(specifiers(value))) if any(specifiers(value)) else 0
        plain = len(specifiers(value))
        expected = max(needed, plain) if all(s == "" for s in specifiers(value)) else len({s for s in specifiers(value)})
        if extra != expected:
            problems.append(f"{os.path.relpath(path, ROOT)}: {name} очікує {expected} аргументів, передано {extra}")

used = set()
for path in glob.glob(os.path.join(ROOT, "app", "src", "**", "*.*"), recursive=True):
    if path.endswith((".kt", ".xml")):
        for kotlin_name, xml_name in re.findall(r"R\.string\.([A-Za-z0-9_]+)|@string/([A-Za-z0-9_]+)", open(path, encoding="utf8").read()):
            used.add(kotlin_name or xml_name)
for name in sorted(set(values) - used):
    problems.append(f"strings.xml: ресурс {name} не використовується")
for name in sorted(used - set(values) - {"app_name"}):
    if not any(name in open(path, encoding="utf8").read() for path in glob.glob(os.path.join(RES, "values*", "*.xml"))):
        problems.append(f"немає ресурсу {name}, на який посилається код")

print(f"Рядків: {len(values)}, викликів із форматуванням перевірено: {calls}")
for item in problems:
    print("  ", item)
print(f"ПРОБЛЕМ: {len(problems)}")
sys.exit(1 if problems else 0)
