#!/usr/bin/env python3
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FOLDERS = [ROOT / "app/src/main/res", ROOT / "core/src/main/res"]
RES = FOLDERS[0]
PLACEHOLDER = re.compile(r"%(\d+\$)?[-#+ 0,(]*\d*(\.\d+)?[a-zA-Z%]")


def locales():
    return sorted(p.name.removeprefix("values-") for p in RES.glob("values-*") if re.fullmatch(r"values-([a-z]{2}|b\+zh\+Hant)", p.name))


def escape(text):
    text = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    text = re.sub(r"(?<!\\)'", r"\\'", text)
    text = re.sub(r'(?<!\\)"', r'\\"', text)
    if text[:1] in ("@", "?"):
        text = "\\" + text
    return text


def placeholders(text):
    return sorted(m.group(0) for m in PLACEHOLDER.finditer(text) if m.group(0) != "%%")


def main():
    parser = argparse.ArgumentParser(
        description="Add one UI string to res/values*/strings_<area>.xml, English and every translation in one call.",
        epilog="Example: scripts/add-string.py files files_renamed en='renamed %1$s' de='%1$s umbenannt' fr=... "
        "Write values as plain text: ' \" & < > are escaped for you, \\n stays a newline escape. "
        "docs/translations.md says how each language addresses the user and where its terms are.",
    )
    parser.add_argument("area", help="the file's suffix: strings_<area>.xml (home, settings, linux, ...)")
    parser.add_argument("key")
    parser.add_argument("values", nargs="+", metavar="lang=text", help="en and every values-* language")
    parser.add_argument("--note", help="a note for translators, written above the English string")
    args = parser.parse_args()

    values = {}
    for item in args.values:
        lang, sep, text = item.partition("=")
        if not sep or not text:
            parser.error(f"expected lang=text, got {item!r}")
        values[lang] = text

    wanted = ["en"] + locales()
    problems = []
    missing = [lang for lang in wanted if lang not in values]
    if missing:
        problems.append("missing: " + " ".join(missing))
    unknown = [lang for lang in values if lang not in wanted]
    if unknown:
        problems.append("no values folder for: " + " ".join(unknown))

    res = next((folder for folder in FOLDERS if (folder / f"values/strings_{args.area}.xml").exists()), RES)
    files = {lang: res / ("values" if lang == "en" else f"values-{lang}") / f"strings_{args.area}.xml" for lang in wanted}
    if not files["en"].exists():
        areas = sorted(p.stem.removeprefix("strings_") for folder in FOLDERS for p in (folder / "values").glob("strings_*.xml"))
        problems.append(f"no strings_{args.area}.xml; areas: {' '.join(areas)}")
    else:
        for lang in wanted:
            for folder in FOLDERS:
                for path in sorted((folder / ("values" if lang == "en" else f"values-{lang}")).glob("strings*.xml")):
                    if f'name="{args.key}"' in path.read_text(encoding="utf-8"):
                        problems.append(f"{args.key} is already in {path.relative_to(ROOT)}")

    english = values.get("en", "")
    for lang, text in values.items():
        if lang in wanted and placeholders(text) != placeholders(english):
            problems.append(f"{lang}: placeholders {placeholders(text)} differ from en {placeholders(english)}")
    plain = PLACEHOLDER.sub("", english)
    if "de" in values and plain == plain.lower() and PLACEHOLDER.sub("", values["de"]) != PLACEHOLDER.sub("", values["de"]).lower():
        problems.append("de: the English is lower case, so the German is too (AGENTS.md)")

    if problems:
        print("\n".join(problems), file=sys.stderr)
        sys.exit(1)

    for lang, path in files.items():
        lines = []
        if lang == "en" and args.note:
            lines.append(f"    <!-- {escape(args.note)} -->\n")
        lines.append(f'    <string name="{args.key}">{escape(values[lang])}</string>\n')
        if path.exists():
            content = path.read_text(encoding="utf-8")
            end = content.rindex("</resources>")
            content = content[:end] + "".join(lines) + content[end:]
        else:
            content = '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n' + "".join(lines) + "</resources>\n"
        path.write_text(content, encoding="utf-8")
    print(f"added {args.key} to strings_{args.area}.xml in {len(files)} folders")


main()
