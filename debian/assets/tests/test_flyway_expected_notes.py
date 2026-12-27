# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
"""FlywayRunner knows every helper procedure that a migration drops before it creates it.

`DROP PROCEDURE IF EXISTS` makes MariaDB write note 1305 when there is nothing to drop, and Flyway logs it as a
warning. FlywayRunner summarizes the notes for the names that it lists. The note of any other name stays in the
installation log, and the installation tests refuse that log. Run (from debian/assets):
    python3 -m unittest discover -v -s tests -t .
"""

from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[3]
MIGRATIONS = ROOT / "database" / "mysql" / "migration"
RUNNER = ROOT / "debian/assets/flyway-runner/src/main/java/io/github/carlos_emr/carlos/deb/FlywayRunner.java"
DROPPED = re.compile(r"\bDROP\s+PROCEDURE\s+IF\s+EXISTS\s+`?(\w+)`?", re.IGNORECASE)


def dropped():
    """Name of each procedure and the first script that drops it."""
    names = {}
    for script in sorted(MIGRATIONS.rglob("V*.sql")):
        for name in DROPPED.findall(re.sub(r"(?m)^\s*--.*$", "", script.read_text(encoding="utf-8"))):
            names.setdefault(name, script.relative_to(MIGRATIONS).as_posix())
    return names


def expected(source):
    """The alternatives of the pattern PROCEDURE, which is written as a sum of string literals."""
    pattern = re.search(r"Pattern PROCEDURE = Pattern\.compile\((.*?)\);\n", source, re.DOTALL).group(1)
    text = "".join(re.findall(r'"((?:[^"\\]|\\.)*)"', pattern))
    return re.search(r"\(\?:([^()]*)\) does not exist ", text).group(1).split("|")


class TestExpectedNotes(unittest.TestCase):
    def setUp(self):
        self.expected = expected(RUNNER.read_text(encoding="utf-8"))
        self.dropped = dropped()

    def test_every_dropped_procedure_is_expected(self):
        self.assertGreater(len(self.dropped), 20)
        missing = {name: script for name, script in self.dropped.items() if name not in self.expected}
        self.assertEqual(missing, {}, "Add these names to PROCEDURE in FlywayRunner.java and to FlywayRunnerNotesTest.java")

    def test_only_exact_names_of_existing_migrations_are_expected(self):
        self.assertEqual(sorted(set(self.expected)), sorted(self.expected), "a name is listed twice")
        self.assertEqual([name for name in self.expected if not re.fullmatch(r"\w+", name)], [], "not an exact name")
        self.assertEqual(sorted(set(self.expected) - self.dropped.keys()), [], "no migration drops these")


if __name__ == "__main__":
    unittest.main()
