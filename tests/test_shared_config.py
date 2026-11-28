import hashlib
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET
from zipfile import ZipFile

from tools.project_config import ROOT, load_config, render_roku

spec = importlib.util.spec_from_file_location("roku_builder", ROOT / "roku/build.py")
builder = importlib.util.module_from_spec(spec)
spec.loader.exec_module(builder)


class SharedConfigurationTests(unittest.TestCase):
    def setUp(self):
        self.original = (ROOT / "shared/app.properties").read_text()

    def read_variant(self, **changes):
        values = load_config()
        values.update(changes)
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "app.properties"
            path.write_text("\n".join(f"{key}={value}" for key, value in values.items()))
            return load_config(path)

    def test_rejects_invalid_release_versions(self):
        for version in ("v1.2.3", "1.2", "1.2.3-beta", "01.2.3", "1000.0.0", "0.0.0"):
            with self.subTest(version=version), self.assertRaises(ValueError):
                self.read_variant(**{"app.version": version})

    def test_release_workflow_overrides_version_without_editing_source(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "channel.zip"
            with patch.dict("os.environ", {"PPV_BUILD_VERSION": "4.5.6"}):
                builder.build_package(output)
            with ZipFile(output) as archive:
                self.assertIn("major_version=4\nminor_version=5\nbuild_version=6", archive.read("manifest").decode())
        self.assertEqual((ROOT / "shared/app.properties").read_text(), self.original)

    def test_rejects_unsafe_or_ambiguous_api_configuration(self):
        for key, value in (
            ("api.baseUrl", "file:///etc/"),
            ("api.baseUrl", "https://user:password@example.com/"),
            ("api.baseUrl", "https://example.com/no-trailing-slash"),
            ("api.streamsPath", "../streams"),
            ("api.streamsPath", "/streams"),
            ("theme.primary", "red"),
            ("updates.repository", "https://github.com/owner/repo"),
        ):
            with self.subTest(key=key, value=value), self.assertRaises(ValueError):
                self.read_variant(**{key: value})

    def test_duplicate_and_escaped_properties_fail_instead_of_diverging(self):
        for extra in ("app.version=9.9.9", r"app.brand=TV\nPlus", "nav.home other=Unexpected"):
            with tempfile.TemporaryDirectory() as directory:
                path = Path(directory) / "app.properties"
                path.write_text(self.original + "\n" + extra + "\n")
                with self.assertRaises(ValueError):
                    load_config(path)

    def test_native_string_formats_escape_the_same_brand_correctly(self):
        config = self.read_variant(**{"app.brand": 'TV "Plus" & <Sports>'})
        xml = render_roku('<Label text="{{app.brand}}" />', config, ".xml")
        self.assertEqual(ET.fromstring(xml).get("text"), config["app.brand"])
        brs = render_roku('brand = "{{app.brand}}"', config, ".brs")
        self.assertEqual(brs, 'brand = "TV ""Plus"" & <Sports>"')
        with self.assertRaises(ValueError):
            render_roku("{{unknown.setting}}", config, ".xml")

    def test_one_config_change_updates_the_entire_roku_package(self):
        config = self.read_variant(**{
            "app.version": "2.3.4", "app.name": "Example TV", "app.brand": "Example",
            "api.baseUrl": "https://example.com/v2/", "api.streamsPath": "events",
            "nav.home": "Discover", "theme.primary": "#123456",
            "theme.surface": "#345678", "theme.focusRing": "#ABCDEF",
        })
        original_texture = ROOT / "roku/images/ui/card.png"
        original_digest = hashlib.sha256(original_texture.read_bytes()).hexdigest()
        with tempfile.TemporaryDirectory() as directory:
            output = builder.build_package(Path(directory) / "channel.zip", settings=config)
            with ZipFile(output) as archive:
                manifest = archive.read("manifest").decode()
                self.assertIn("title=Example TV", manifest)
                self.assertIn("major_version=2\nminor_version=3\nbuild_version=4", manifest)
                self.assertEqual(json.loads(archive.read("config.json"))["apiUrl"], "https://example.com/v2/events")
                self.assertEqual(json.loads(archive.read("config.json"))["bridgeUrl"], "")
                self.assertIn('"Discover"', archive.read("components/Browse.brs").decode())
                self.assertIn("0x123456FF", archive.read("components/NavPill.brs").decode())
                self.assertNotEqual(archive.read("images/ui/card.png"), original_texture.read_bytes())
                for name in archive.namelist():
                    if name.endswith((".brs", ".xml")):
                        self.assertNotIn(b"{{", archive.read(name), name)
                self.assertIsNone(archive.testzip())
        self.assertEqual(hashlib.sha256(original_texture.read_bytes()).hexdigest(), original_digest)


if __name__ == "__main__":
    unittest.main()
