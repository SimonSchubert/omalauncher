#!/usr/bin/env python3
import argparse
import re
import shutil
import sys
from pathlib import Path

SKIP_CONTENT = ("docs/plans/", ".claude/", "AGENTS.md", "fastlane/", "scripts/play-crashes.sh", "scripts/ppify.py")

RULES = [
    (re.compile(r"^package dev\.omalauncher[ \t]*$", re.M), "package dev.omalauncher.pp"),
    (re.compile(r"\bdev\.omalauncher\.(?!pp\b)(?=[A-Za-z_$])"), "dev.omalauncher.pp."),
    (re.compile(r"\bdev\\\.omalauncher\\\.(?!pp\b)(?=[A-Za-z_])"), r"dev\\.omalauncher\\.pp\\."),
    (re.compile(r"\bdev/omalauncher/(?!pp\b)(?=[A-Za-z_])"), "dev/omalauncher/pp/"),
    (re.compile(r"\bkotlin/dev/omalauncher(?=\")"), "kotlin/dev/omalauncher/pp"),
    (re.compile(r"\bJava_dev_omalauncher_(?!pp_)"), "Java_dev_omalauncher_pp_"),
]


def move_sources(root):
    moved = 0
    for pkg in sorted(root.rglob("kotlin/dev/omalauncher")):
        if not pkg.is_dir() or ".git" in pkg.parts:
            continue
        target = pkg / "pp"
        target.mkdir(exist_ok=True)
        for entry in list(pkg.iterdir()):
            if entry.name == "pp":
                continue
            if (target / entry.name).exists():
                sys.exit(f"{target / entry.name} exists already: is this tree half rewritten?")
            shutil.move(str(entry), str(target / entry.name))
            moved += 1
    return moved


def rewrite(root):
    changed = 0
    for path in root.rglob("*"):
        rel = path.relative_to(root).as_posix()
        if ".git" in path.parts or path.is_symlink() or not path.is_file() or rel.startswith(SKIP_CONTENT):
            continue
        try:
            text = path.read_text(encoding="utf-8")
        except (UnicodeDecodeError, OSError):
            continue
        new = text
        for pattern, replacement in RULES:
            new = pattern.sub(replacement, new)
        if new != text:
            path.write_text(new, encoding="utf-8")
            changed += 1
    return changed


def main():
    parser = argparse.ArgumentParser(
        description="Rewrite a checkout of upstream Omalauncher into OmaLauncher++'s dev.omalauncher.pp namespace, in place: "
        "Kotlin sources move under dev/omalauncher/pp/, and package names, imports, paths and JNI symbols follow. "
        "The app id (a bare dev.omalauncher), URLs, the omalauncher command and ~/.config/omalauncher stay. "
        "See .claude/skills/merge-upstream.",
    )
    parser.add_argument("tree", type=Path, help="a scratch worktree, never the main checkout")
    root = parser.parse_args().tree.resolve()
    if not (root / "settings.gradle.kts").is_file():
        sys.exit(f"{root} is not a checkout of the app")
    if root == Path(__file__).resolve().parent.parent:
        sys.exit("refusing to rewrite the checkout this script is in: give it a scratch worktree of upstream")
    print(f"moved {move_sources(root)} entries, rewrote {rewrite(root)} files")


if __name__ == "__main__":
    main()
