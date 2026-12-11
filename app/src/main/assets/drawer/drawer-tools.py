import json
import os
from pathlib import Path
import sys
import tempfile
import tomllib

CONFIG = Path.home() / ".config/omalauncher"
STOCK = ".stock-drawer.owl"
CUSTOM = "drawer-custom.owl"


def set_drawer(path, panel):
    original = path.read_text(encoding="utf-8")
    import tomlkit
    document = tomlkit.parse(original)
    expected = tomllib.loads(original)
    expected.setdefault("gestures", {})["swipe-up"] = panel
    if "gestures" not in document:
        document["gestures"] = tomlkit.table()
    document["gestures"]["swipe-up"] = panel
    updated = tomlkit.dumps(document)
    if tomllib.loads(updated) != expected:
        raise ValueError("unexpected changes to style.toml")
    if updated == original:
        return
    with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=path.parent, delete=False) as output:
        temporary = Path(output.name)
        try:
            output.write(updated)
            output.flush()
            if path.read_text(encoding="utf-8") != original:
                raise ValueError("style.toml changed while updating it")
            os.replace(temporary, path)
        finally:
            temporary.unlink(missing_ok=True)


EXPORTS = CONFIG / "drawer-folders"


def publish(widget, data):
    if Path(widget).name != widget or not widget.endswith(".owl"):
        raise ValueError("invalid widget name")
    title = data["name"]
    apps = data["apps"]
    if not isinstance(title, str) or not isinstance(apps, list) or not all(isinstance(k, str) for k in apps):
        raise ValueError("expected a folder name and a list of app keys")
    EXPORTS.mkdir(exist_ok=True)
    with tempfile.NamedTemporaryFile(mode="w", dir=EXPORTS, delete=False) as out:
        json.dump({"name": title, "apps": apps}, out, ensure_ascii=False)
    os.replace(out.name, EXPORTS / (widget + ".json"))


def providers():
    folders = []
    for path in sorted(EXPORTS.glob("*.owl.json")):
        widget = path.stem
        if not (CONFIG / "widgets" / widget).is_file():
            continue
        try:
            item = json.loads(path.read_text())
            if not isinstance(item["name"], str) or not isinstance(item["apps"], list):
                continue
            folders.append({"provider": widget, "name": item["name"], "apps": item["apps"]})
        except (OSError, ValueError, KeyError, TypeError):
            continue
    return folders


def main(args):
    action = args[0]
    style = CONFIG / "style/style.toml"
    if action == "providers":
        print(json.dumps(providers(), ensure_ascii=False))
    elif action == "publish":
        publish(args[1], json.loads(args[2]))
    elif action == "mode":
        with style.open("rb") as stream:
            print(tomllib.load(stream).get("gestures", {}).get("swipe-up", "drawer.owl"))
    else:
        set_drawer(style, {"stock": STOCK, "custom": CUSTOM}[action])
        print("ok")


if __name__ == "__main__":
    main(sys.argv[1:])
