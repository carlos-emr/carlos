# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Exercise the production archive reader and both lookup directions without network access."""
import csv
import importlib.util
import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

spec = importlib.util.spec_from_file_location("builder", Path(__file__).with_name("build-address-index.py"))
builder = importlib.util.module_from_spec(spec)
spec.loader.exec_module(builder)


class AddressIndexTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.source = Path(folder.name) / "nar.zip"
        self.target = Path(folder.name) / "index.zip"
        with zipfile.ZipFile(self.source, "w") as archive:
            rows = io.StringIO()
            writer = csv.writer(rows)
            writer.writerow(builder.FIELDS + ["APT_NO_LABEL"])
            for unit in ("201", "202"):
                writer.writerow(["1234", "A", "ÉCOLE", "RUE", "O", "QUÉBEC", "QC", "G1A 1A1", unit])
            writer.writerow(["1234", "", "ÉCOLE", "RUE", "", "QUÉBEC", "QC", "", ""])
            archive.writestr("Addresses/Address_24_part_1.csv", rows.getvalue().encode("utf-8-sig"))
            archive.writestr("Addresses/Address_35.csv", ",".join(builder.FIELDS) +
                             "\n42,,EXAMPLE,ST,W,OTTAWA,ON,K1A0A1\n")
            archive.writestr("Locations/Location_35.csv", "ignored")

    def test_partitions(self):
        with patch.object(builder, "verify") as verify, patch.object(builder, "ROWS", 4), \
                patch.object(builder, "PROVINCES", {"QC", "ON"}), patch.object(builder, "MIN_USABLE", 3):
            builder.build(self.source, self.target)
            verify.assert_called_once_with(self.source)
            original = self.target.read_bytes()
            builder.build(self.source, self.target)
            self.assertEqual(self.target.read_bytes(), original)
        with zipfile.ZipFile(self.target) as index:
            self.assertEqual(index.read("nar-202606-v1"), b"2")
            self.assertEqual(index.read("G1A"), index.read("QC234"))
            self.assertEqual(index.read("QC234").decode(), "G1A1A1\tQC\tQUÉBEC\t1234A RUE ÉCOLE O\n")
            self.assertEqual(index.read("K1A"), index.read("ON42"))
            self.assertEqual(index.read("ON42"), b"K1A0A1\tON\tOTTAWA\t42 EXAMPLE ST W\n")

    def test_invalid_or_incomplete_archive_cannot_replace_previous_index(self):
        self.target.write_bytes(b"previous")
        with self.assertRaises(ValueError):
            builder.build(self.source, self.target)
        with patch.object(builder, "verify"), self.assertRaises(ValueError):
            builder.build(self.source, self.target)
        self.assertEqual(self.target.read_bytes(), b"previous")

    def test_schema_drift(self):
        with zipfile.ZipFile(self.source, "w") as archive:
            archive.writestr("Addresses/Address_24.csv", "CIVIC_NO,WRONG\n1,no\n")
        with self.assertRaises(ValueError):
            builder.project(self.source, io.StringIO())


if __name__ == "__main__":
    unittest.main()
