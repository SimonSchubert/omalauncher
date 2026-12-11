import importlib.util
from pathlib import Path
import tempfile
import tomllib
import unittest
from unittest.mock import patch

SOURCE = Path(__file__).resolve().parents[2] / "app/src/main/assets/drawer/drawer-tools.py"
spec = importlib.util.spec_from_file_location("drawer_tools", SOURCE)
tools = importlib.util.module_from_spec(spec)
spec.loader.exec_module(tools)


class DrawerToolsTest(unittest.TestCase):
    def test_switch_preserves_other_settings(self):
        samples = [
            '[gestures]',
            'gestures.swipe-up="drawer.owl"\n',
            "[gestures]\nswipe-up='.stock-drawer.owl' # comment\n",
            'gestures={swipe-up="drawer.owl",swipe-down="controls.owl"}\n',
            '# swipe-up = ".stock-drawer.owl"\n[home]\ncolumns=9\n',
        ]
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "style.toml"
            for text in samples:
                with self.subTest(text=text):
                    path.write_text(text)
                    expected = tomllib.loads(text)
                    for panel in (tools.STOCK, tools.CUSTOM):
                        tools.set_drawer(path, panel)
                        expected.setdefault("gestures", {})["swipe-up"] = panel
                        self.assertEqual(tomllib.loads(path.read_text()), expected)

    def test_only_installed_exporters_are_listed(self):
        with tempfile.TemporaryDirectory() as directory:
            config = Path(directory)
            widgets = config / "widgets"
            widgets.mkdir()
            (widgets / "disk.owl").write_text('widget "Disk" { }')
            widget = widgets / "groups.owl"
            widget.write_text('widget "Groups" { }')
            with patch.object(tools, "CONFIG", config), patch.object(tools, "EXPORTS", config / "drawer-folders"):
                data = {"name": "Group", "apps": ["a:org.example/.Main"]}
                tools.publish(widget.name, data)
                self.assertEqual(tools.providers(), [dict(data, provider=widget.name)])
                widget.unlink()
                self.assertEqual(tools.providers(), [])


if __name__ == "__main__":
    unittest.main()
