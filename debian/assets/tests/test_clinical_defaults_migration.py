"""The one-time install and upgrade defaults preserve local settings."""

from pathlib import Path
import re
import runpy
import tempfile
import unittest

ASSETS = Path(__file__).resolve().parents[1]
disable_filters = runpy.run_path(str(ASSETS / "disable-legacy-chart-filters.py"))["disable_filters"]


class ClinicalDefaultsMigrationTest(unittest.TestCase):
    def test_fresh_install_and_upgrade_write_effective_defaults(self):
        for initial in (
            b"program=off\nFILTER_ON_FACILITY=false\n",
            b"program=on\nprogram = yes\nFILTER_ON_FACILITY=true\nkeep = clinic\n",
            b"# deployment override\nkeep=value\\",
        ):
            with self.subTest(initial=initial), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                config, marker = root / "carlos.properties", root / ".defaults-applied"
                config.write_bytes(initial)
                config.chmod(0o640)
                disable_filters(config, marker)
                result = config.read_bytes()
                self.assertTrue(result.startswith(initial))
                self.assertTrue(result.endswith(b"\nprogram=off\nFILTER_ON_FACILITY=false\n"))
                self.assertEqual(config.stat().st_mode & 0o777, 0o640)
                self.assertTrue(marker.is_file())

                # Resume once if configuration was written before the marker.
                marker.unlink()
                disable_filters(config, marker)
                self.assertEqual(config.read_bytes(), result)

                # A later deliberate facility setting survives package reconfiguration.
                custom = result + b"FILTER_ON_FACILITY=true\n"
                config.write_bytes(custom)
                disable_filters(config, marker)
                self.assertEqual(config.read_bytes(), custom)

    def test_configure_applies_defaults_after_rendering(self):
        script = (ASSETS.parent / "carlos-emr.postinst").read_text()
        render = re.search(r"\bcarlos-ctl init-config \|\|", script)
        self.assertIsNotNone(render)
        self.assertGreater(script.index("disable-legacy-chart-filters.py"), render.end())
