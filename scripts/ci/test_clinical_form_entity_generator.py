# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""The committed clinical form entities are exactly the generator's output (issue #5693).

ClinicalFormEntitySchemaContractUnitTest checks the entities against the published ON/BC MariaDB
schema contracts in the Java build; this test checks that nobody edited a generated entity, or the
generator, without regenerating, and that the generator refuses tables it cannot map faithfully.
"""
import importlib.util
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location(
    "generate_clinical_form_entities", ROOT / "scripts/forms/generate_clinical_form_entities.py")
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)

STANDARD_HEADER = {
    "ID": ("int(10)", "NO", None),
    "demographic_no": ("int(10)", "NO", "0"),
    "provider_no": ("int(10)", "YES", "NULL"),
    "formCreated": ("date", "YES", "NULL"),
    "formEdited": ("timestamp", "NO", "current_timestamp()"),
}
STANDARD_ORDER = ["ID", "demographic_no", "provider_no", "formCreated", "formEdited"]


class ClinicalFormEntityGeneratorTest(unittest.TestCase):
    def test_every_committed_entity_is_the_generators_output(self):
        generated = MODULE.sources()
        self.assertEqual(set(generated), {f"{entity}.java" for entity, _, _, _ in MODULE.TABLES.values()})
        for name, source in generated.items():
            path = MODULE.TARGET / name
            with self.subTest(file=name):
                self.assertTrue(path.is_file(), f"{path} is missing")
                self.assertEqual(
                    path.read_text(encoding="utf-8"),
                    source,
                    f"{path.name} differs from the generator; run scripts/forms/generate_clinical_form_entities.py",
                )

    def test_no_entity_exists_that_the_generator_does_not_produce(self):
        produced = set(MODULE.sources())
        hand_written = {
            "BigIntClinicalForm.java",
            "ClinicalFormColumn.java",
            "ClinicalFormEntity.java",
            "MentalHealthStatutoryForm.java",
            "ProviderlessClinicalForm.java",
            "StandardClinicalForm.java",
            "package-info.java",
        }
        self.assertEqual({path.name for path in MODULE.TARGET.glob("*.java")}, produced | hand_written)

    def test_maps_each_physical_kind_to_its_java_type(self):
        contract = dict(STANDARD_HEADER)
        contract.update({
            "tick": ("tinyint(1)", "YES", "NULL"),
            "day": ("date", "YES", "NULL"),
            "note": ("varchar(255)", "YES", "NULL"),
            "code": ("char(2)", "YES", "NULL"),
            "count": ("int(10)", "YES", "NULL"),
            "body": ("text", "YES", "NULL"),
            "long_body": ("mediumtext", "YES", "NULL"),
            "huge_body": ("longtext", "YES", "NULL"),
        })
        order = STANDARD_ORDER + ["tick", "day", "note", "code", "count", "body", "long_body", "huge_body"]
        body = MODULE.body_columns("formSynthetic", "StandardClinicalForm", order, contract)
        self.assertEqual(
            [(name, kind, java) for name, _, kind, java, _ in body],
            [
                ("tick", "Checkbox", "Byte"),
                ("day", "Day", "Date"),
                ("note", "Text", "String"),
                ("code", "Text", "String"),
                ("count", "Text", "String"),
                ("body", "Text", "String"),
                ("long_body", "Text", "String"),
                ("huge_body", "Text", "String"),
            ],
        )

    def test_refuses_a_column_it_cannot_map_faithfully(self):
        for name, spec in [
            ("blob1", ("blob", "YES", "NULL")),
            ("wide", ("tinyint(4)", "YES", "NULL")),
            ("required", ("varchar(5)", "NO", None)),
        ]:
            with self.subTest(column=name):
                contract = dict(STANDARD_HEADER)
                contract[name] = spec
                with self.assertRaises(SystemExit):
                    MODULE.body_columns("formSynthetic", "StandardClinicalForm", STANDARD_ORDER + [name], contract)

    def test_refuses_ddl_contract_mismatch_or_missing_header(self):
        contract = dict(STANDARD_HEADER)
        with self.assertRaises(SystemExit):
            MODULE.body_columns("formSynthetic", "StandardClinicalForm", STANDARD_ORDER + ["extra"], contract)
        missing = {k: v for k, v in STANDARD_HEADER.items() if k != "provider_no"}
        with self.assertRaises(SystemExit):
            MODULE.body_columns("formSynthetic", "StandardClinicalForm", list(missing.keys()), missing)


if __name__ == "__main__":
    unittest.main()
