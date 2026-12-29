# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""The one-time install and upgrade defaults preserve local settings."""

import os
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

    def test_keeps_the_files_inode_its_hard_links_and_a_managed_links_target(self):
        for kind in ("regular file", "managed link"):
            with self.subTest(kind), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                marker = root / ".defaults-applied"
                real = root / "managed.properties"
                real.write_bytes(b"keep = clinic\n")
                real.chmod(0o640)
                other = root / "hard-link"
                os.link(real, other)
                try:
                    os.setxattr(real, "user.carlos-test", b"kept")
                    xattr = True
                except OSError:
                    xattr = False  # no user attributes here: the inode is still checked
                if kind == "managed link":
                    config = root / "carlos.properties"
                    config.symlink_to(real.name)
                else:
                    config = real
                inode = real.stat().st_ino
                disable_filters(config, marker)
                self.assertEqual(config.is_symlink(), kind == "managed link")
                self.assertEqual(real.stat().st_ino, inode)
                self.assertEqual(real.stat().st_nlink, 2)
                self.assertTrue(other.read_bytes().endswith(b"\nprogram=off\nFILTER_ON_FACILITY=false\n"))
                if xattr:
                    self.assertEqual(os.getxattr(real, "user.carlos-test"), b"kept")

    def test_finishes_the_block_after_a_stop_part_way_through_it(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            config, marker = root / "carlos.properties", root / ".defaults-applied"
            block = b"\n\n# Clinical access defaults set by the CARLOS upgrade\nprogram=off\nFILTER_ON_FACILITY=false\n"
            torn = b"keep = clinic\n" + block[:-9]  # stopped inside "FILTER_ON_FACILITY=false"
            config.write_bytes(torn)
            disable_filters(config, marker)
            result = config.read_bytes()
            self.assertEqual(result, torn + block)
            # Java reads the last value of each key: the whole block's.
            last = {}
            for line in result.decode().splitlines():
                if "=" in line and not line.startswith("#"):
                    key, value = line.split("=", 1)
                    last[key.strip()] = value.strip()
            self.assertEqual((last["program"], last["FILTER_ON_FACILITY"]), ("off", "false"))

    def test_configure_applies_defaults_after_rendering(self):
        script = (ASSETS.parent / "carlos-emr.postinst").read_text()
        render = re.search(r"\bcarlos-ctl init-config \|\|", script)
        self.assertIsNotNone(render)
        self.assertGreater(script.index("disable-legacy-chart-filters.py"), render.end())
