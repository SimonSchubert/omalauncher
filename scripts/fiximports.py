#!/usr/bin/env python3
import argparse
import re
import sys
from bisect import insort
from collections import defaultdict
from pathlib import Path

ERROR = re.compile(r"^e: (?:file://)?(?P<path>[^\s:]+\.kt):(?P<line>\d+):\d+ Unresolved reference:? '?(?P<name>\w+)'?")
PACKAGE = re.compile(r"^package\s+([\w.]+)", re.M)
DECLARATION = re.compile(
    r"^(?:(?:public|internal|data|sealed|enum|abstract|open|value|annotation|inline|const|operator|infix|suspend|tailrec|external)\s+)*"
    r"(?:fun\s+interface|class|object|interface|fun|val|var|typealias)\s+"
    r"(?:<[^>]*>\s*)?(?:[\w.<>?, ]+\.)?(?P<name>\w+)"
)
IMPORT = re.compile(r"^import\s+([\w.]+?)(?:\s+as\s+\w+)?\s*$")


def source_roots(root, tests):
    for module in root.iterdir():
        src = module / "src"
        if not src.is_dir():
            continue
        for source_set in src.iterdir():
            if source_set.name.startswith("test") and not tests:
                continue
            for lang in ("kotlin", "java"):
                if (source_set / lang).is_dir():
                    yield source_set / lang


def index(root, tests):
    found = defaultdict(set)
    for base in source_roots(root, tests):
        for file in base.rglob("*.kt"):
            text = file.read_text(encoding="utf-8")
            package = PACKAGE.search(text)
            if not package:
                continue
            for line in text.splitlines():
                match = DECLARATION.match(line)
                if match:
                    found[match.group("name")].add(package.group(1))
    return found


def errors(log):
    by_file = defaultdict(dict)
    for line in log.read_text(encoding="utf-8", errors="replace").splitlines():
        match = ERROR.match(line.strip())
        if match:
            by_file[Path(match.group("path"))].setdefault(match.group("name"), int(match.group("line")))
    return by_file


def fix(file, names, declared, report):
    lines = file.read_text(encoding="utf-8").split("\n")
    own = PACKAGE.search("\n".join(lines))
    own = own.group(1) if own else ""
    changed = False
    for name, line_no in names.items():
        packages = sorted(declared.get(name, set()) - {own})
        if len(packages) != 1:
            report.append((file, name, packages))
            continue
        wanted = f"import {packages[0]}.{name}"
        stale = [i for i, line in enumerate(lines) if (m := IMPORT.match(line)) and m.group(1).endswith("." + name)]
        if wanted in lines:
            lines = [line for i, line in enumerate(lines) if i not in stale or line == wanted]
        elif stale:
            lines[stale[0]] = wanted
            lines = [line for i, line in enumerate(lines) if i not in stale[1:]]
        else:
            imports = [i for i, line in enumerate(lines) if line.startswith("import ")]
            if imports:
                block = lines[imports[0] : imports[-1] + 1]
                insort(block, wanted)
                lines[imports[0] : imports[-1] + 1] = block
            else:
                at = next(i for i, line in enumerate(lines) if line.startswith("package ")) + 1
                lines[at:at] = ["", wanted]
        changed = True
    return lines, changed


def main():
    parser = argparse.ArgumentParser(
        description="Fix the imports that kotlinc reports as unresolved, after a merge moved classes to other packages: "
        "for each 'Unresolved reference' in the log, import the one top-level declaration of that name in the repo, "
        "replacing an import of it from a package where it no longer is. Names declared in no package or in several are "
        "listed for you to fix by hand. See .claude/skills/merge-upstream.",
    )
    parser.add_argument("log", type=Path, help="the build's output, e.g. ./gradlew ... --continue 2>&1 | tee build.log")
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent.parent)
    parser.add_argument("--dry-run", action="store_true", help="list what would change without writing")
    args = parser.parse_args()
    root = args.root.resolve()

    by_file = errors(args.log)
    if not by_file:
        sys.exit("no 'Unresolved reference' errors in the log")
    declared = {tests: index(root, tests) for tests in (False, True)}
    report = []
    fixed = 0
    for file, names in sorted(by_file.items()):
        if not file.is_file():
            report.append((file, "(file not found)", []))
            continue
        lines, changed = fix(file, names, declared["/src/test" in file.as_posix()], report)
        if changed:
            fixed += 1
            if not args.dry_run:
                file.write_text("\n".join(lines), encoding="utf-8")
            print(f"fixed {file.relative_to(root) if file.is_relative_to(root) else file}")
    for file, name, packages in report:
        where = ", ".join(packages) if packages else "nowhere"
        print(f"by hand: {file} {name} (declared in {where})")
    print(f"{fixed} files fixed, {len(report)} names left")


if __name__ == "__main__":
    main()
