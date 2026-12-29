#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Generate the JPA entities of the migrated single-table clinical forms (issue #5693).

Each entity maps every answer column of its unchanged Flyway table from the published ON/BC
MariaDB schema contracts (which reflect the baseline plus every applied migration), ordered to
match the table's CREATE TABLE definition, together with a static column table that
ClinicalFormValues iterates without reflection.

    python3 scripts/forms/generate_clinical_form_entities.py           # rewrite the sources
    python3 scripts/forms/generate_clinical_form_entities.py --check   # fail on any drift

The generated classes are never edited by hand. ClinicalFormEntitySchemaContractUnitTest
verifies every generated entity against the published schema contracts and checks every field
binding; scripts/ci/test_clinical_form_entity_generator.py verifies that committed sources
match this script's output.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import textwrap
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ON_CONTRACT = ROOT / "database/mysql/schema-contract/on.json"
BC_CONTRACT = ROOT / "database/mysql/schema-contract/bc.json"
DDL_SOURCES = {
    "common": ROOT / "database/mysql/migration/common/V1__baseline_schema.sql",
    "on": ROOT / "database/mysql/migration/on/V1.0.1__on_schema.sql",
    "bc": ROOT / "database/mysql/migration/bc/V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql",
}
PACKAGE = "io.github.carlos_emr.carlos.form.model.clinical"
TARGET = ROOT / "src/main/java" / PACKAGE.replace(".", "/")
SINCE = "2026-12-26"

# Table -> (entity class, title, province scope, header superclass)
TABLES: dict[str, tuple[str, str, str, str]] = {
    "formAdfV2": ("FormAdfV2", "Advance Directives (ADF v2)", "common", "StandardClinicalForm"),
    "formAlpha": ("FormAlpha", "ALPHA Antenatal Psychosocial Health Assessment", "common", "StandardClinicalForm"),
    "formAnnual": ("FormAnnual", "Annual Health Review", "common", "StandardClinicalForm"),
    "formAnnualV2": ("FormAnnualV2", "Annual Health Review v2", "common", "StandardClinicalForm"),
    "formBCClientChartChecklist": (
        "FormBCClientChartChecklist", "BC Client Chart Checklist", "bc", "StandardClinicalForm",
    ),
    "formBCHP": ("FormBCHP", "BC Health Passport", "common", "StandardClinicalForm"),
    "formchf": ("FormChf", "Congestive Heart Failure (CHF)", "common", "StandardClinicalForm"),
    "formConsult": ("FormConsult", "Consultant Letterhead", "common", "StandardClinicalForm"),
    "formCounseling": ("FormCounseling", "Counseling", "common", "StandardClinicalForm"),
    "formDischargeSummary": ("FormDischargeSummary", "Discharge Summary", "common", "BigIntClinicalForm"),
    "formGrowthChart": ("FormGrowthChart", "Growth Chart", "common", "StandardClinicalForm"),
    "formImmunAllergy": ("FormImmunAllergy", "Immunization / Allergy", "common", "StandardClinicalForm"),
    "formMentalHealth": ("FormMentalHealth", "Mental Health", "common", "StandardClinicalForm"),
    "formMentalHealthForm1": ("FormMentalHealthForm1", "Ontario Mental Health Form 1", "common", "MentalHealthStatutoryForm"),
    "formMentalHealthForm14": ("FormMentalHealthForm14", "Ontario Mental Health Form 14", "common", "MentalHealthStatutoryForm"),
    "formMentalHealthForm42": ("FormMentalHealthForm42", "Ontario Mental Health Form 42", "common", "MentalHealthStatutoryForm"),
    "formMMSE": ("FormMMSE", "Mini-Mental State Examination (MMSE)", "common", "StandardClinicalForm"),
    "formPalliativeCare": ("FormPalliativeCare", "Palliative Care", "common", "StandardClinicalForm"),
    "formPeriMenopausal": ("FormPeriMenopausal", "Perimenopausal Assessment", "common", "StandardClinicalForm"),
    "formPositionHazard": ("FormPositionHazard", "Position Hazard", "on", "ProviderlessClinicalForm"),
    "formreceptionassessment": ("FormReceptionAssessment", "Reception Assessment", "common", "StandardClinicalForm"),
    "formSelfAssessment": ("FormSelfAssessment", "Self Assessment", "common", "StandardClinicalForm"),
}

HEADERS = {
    "StandardClinicalForm": {"ID", "demographic_no", "provider_no", "formCreated", "formEdited"},
    "ProviderlessClinicalForm": {"ID", "demographic_no", "formCreated", "formEdited"},
    "MentalHealthStatutoryForm": {"id", "demographic_no", "formCreated", "formEdited"},
    "BigIntClinicalForm": {"id", "demographic_no", "provider_no", "formCreated", "formEdited"},
}

JAVA_KEYWORDS = {
    "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
    "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
    "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
    "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
    "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
    "volatile", "while", "true", "false", "null", "record", "yield", "var", "sealed", "permits",
}
RESERVED_FIELDS = {"id", "demographicNo", "providerNo", "formCreated", "formEdited", "serialVersionUID", "COLUMNS"}

TEXT_TYPE = re.compile(r"^(?:varchar|char)\(\d+\)$|^int\(\d+\)$|^text$|^mediumtext$|^longtext$")
COLUMN_LINE = re.compile(r"^\s*`([^`]+)`\s+(\S+)")

HEADER_NOTE = [
    " * <p>Generated by {@code scripts/forms/generate_clinical_form_entities.py} from the published",
    " * ON/BC MariaDB schema contracts; regenerate rather than edit.",
    " * {@code ClinicalFormEntitySchemaContractUnitTest} fails the build when this mapping and the",
    " * schema contracts disagree.</p>",
    " *",
    f" * @since {SINCE}",
    " */",
]


def load_contract_columns(path: Path) -> dict[str, dict[str, tuple[str, str, object]]]:
    """Returns table -> {column_name: (column_type, is_nullable, column_default)}."""
    data = json.loads(path.read_text(encoding="utf-8"))
    tables: dict[str, dict[str, tuple[str, str, object]]] = {}
    for row in data["schema"]["columns"]:
        table, col, col_type, nullable, default = row[0], row[1], row[2].lower(), row[3], row[4]
        tables.setdefault(table, {})[col] = (col_type, nullable, default)
    return tables


def physical_column_order(scope: str, table: str) -> list[str]:
    """Extracts the exact physical column order from the table's CREATE TABLE statement."""
    sql = DDL_SOURCES[scope].read_text(encoding="utf-8")
    pattern = re.compile(
        r"CREATE TABLE (?:IF NOT EXISTS )?`" + re.escape(table) + r"` \((.*?)\n\)",
        re.DOTALL,
    )
    match = pattern.search(sql)
    if match is None:
        raise SystemExit(f"{table}: CREATE TABLE not found in {DDL_SOURCES[scope].relative_to(ROOT)}")
    order = []
    for line in match.group(1).splitlines():
        if not line.strip().startswith("`"):
            continue
        col_match = COLUMN_LINE.match(line)
        if col_match is None:
            raise SystemExit(f"{table}: unreadable DDL line {line.strip()!r}")
        order.append(col_match.group(1))
    return order


def field_name(column: str) -> str:
    """Lower-camel Java field name without underscores; physical column name stays in @Column."""
    parts = column.split("_")
    candidate = parts[0][0].lower() + parts[0][1:] if parts[0] else ""
    for part in parts[1:]:
        if part:
            candidate += part[0].upper() + part[1:]
    if not candidate or not candidate[0].isalpha():
        candidate = "col" + candidate
    if candidate in JAVA_KEYWORDS or candidate in RESERVED_FIELDS:
        candidate = "col" + candidate[0].upper() + candidate[1:]
    if not re.fullmatch(r"[a-z][A-Za-z0-9]*", candidate):
        raise SystemExit(f"column {column!r} produced invalid Java field name {candidate!r}")
    return candidate


def body_columns(
    table: str,
    superclass: str,
    order: list[str],
    contract: dict[str, tuple[str, str, object]],
) -> list[tuple[str, str, str, str, str]]:
    header = HEADERS[superclass]
    if set(order) != set(contract):
        raise SystemExit(
            f"{table}: DDL columns differ from schema contract: "
            f"only_ddl={set(order) - set(contract)} only_contract={set(contract) - set(order)}"
        )
    missing_header = header - set(contract)
    if missing_header:
        raise SystemExit(f"{table}: missing header columns {sorted(missing_header)} for {superclass}")
    body = []
    seen: set[str] = set()
    for name in order:
        if name in header:
            continue
        physical, nullable, _default = contract[name]
        if nullable != "YES":
            raise SystemExit(f"{table}.{name}: only nullable answer columns are mapped (nullable={nullable!r})")
        if physical == "tinyint(1)":
            kind, java = "Checkbox", "Byte"
        elif physical == "date":
            kind, java = "Day", "Date"
        elif TEXT_TYPE.match(physical):
            kind, java = "Text", "String"
        else:
            raise SystemExit(f"{table}.{name}: unmapped physical type {physical!r}")
        field = field_name(name)
        if field.lower() in seen:
            raise SystemExit(f"{table}.{name}: duplicate Java field {field}")
        seen.add(field.lower())
        body.append((name, physical, kind, java, field))
    return body


def wrapped(text: str) -> list[str]:
    return [" * " + line for line in textwrap.wrap(text, 92)]


def render(table: str, entity: str, title: str, superclass: str, body: list[tuple[str, str, str, str, str]]) -> str:
    kinds = sorted({kind for _, _, kind, _, _ in body})
    imports = (
        [f"{PACKAGE}.ClinicalFormColumn.{kind}" for kind in kinds]
        + ["jakarta.persistence.Column", "jakarta.persistence.Entity", "jakarta.persistence.Table", "java.util.List"]
    )
    if "Day" in kinds:
        imports += ["jakarta.persistence.Temporal", "jakarta.persistence.TemporalType", "java.util.Date"]

    lines = [
        "/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */",
        f"package {PACKAGE};",
        "",
        *[f"import {name};" for name in sorted(imports)],
        "",
        "/**",
        *wrapped(f"Every column of the unchanged {{@code {table}}} table: the {title} clinical form."),
        " *",
        *HEADER_NOTE,
        "@Entity",
        f'@Table(name = "{table}")',
        f"public class {entity} extends {superclass} {{",
        "    private static final long serialVersionUID = 1L;",
        "",
        f"    private static final List<ClinicalFormColumn<{entity}>> COLUMNS =",
        f"            List.<ClinicalFormColumn<{entity}>>of(",
    ]
    entries = []
    for name, physical, kind, _, field in body:
        is_numeric = physical.startswith("int(")
        constructor = f"Text.<{entity}>forNumericColumn" if is_numeric else f"new {kind}<{entity}>"
        reader = f'            {constructor}("{name}", form -> form.{field},'
        writer = f"(form, value) -> form.{field} = value)"
        single = f"{reader} {writer}"
        entries.append(single if len(single) <= 120 else f"{reader}\n                    {writer}")
    lines.append(",\n".join(entries) + ");")
    lines.append("")
    for name, physical, kind, java, field in body:
        if kind == "Day":
            lines.append("    @Temporal(TemporalType.DATE)")
        lines.append(f'    @Column(name = "{name}", columnDefinition = "{physical}")')
        lines.append(f"    private {java} {field};")
    lines += [
        "",
        "    /** The answer columns in physical order; the header is mapped by the superclass. */",
        f"    public static List<ClinicalFormColumn<{entity}>> columns() {{",
        "        return COLUMNS;",
        "    }",
        "}",
        "",
    ]
    return "\n".join(lines)


def sources() -> dict[str, str]:
    on_tables = load_contract_columns(ON_CONTRACT)
    bc_tables = load_contract_columns(BC_CONTRACT)
    generated = {}
    for table, (entity, title, scope, superclass) in TABLES.items():
        if scope == "common":
            if table not in on_tables or table not in bc_tables:
                raise SystemExit(f"{table}: expected in both ON and BC contracts")
            if on_tables[table] != bc_tables[table]:
                raise SystemExit(f"{table}: ON and BC contracts differ")
            contract = on_tables[table]
        elif scope == "on":
            if table not in on_tables:
                raise SystemExit(f"{table}: expected in ON contract")
            contract = on_tables[table]
        elif scope == "bc":
            if table not in bc_tables:
                raise SystemExit(f"{table}: expected in BC contract")
            contract = bc_tables[table]
        else:
            raise SystemExit(f"{table}: unknown scope {scope!r}")
        order = physical_column_order(scope, table)
        body = body_columns(table, superclass, order, contract)
        generated[f"{entity}.java"] = render(table, entity, title, superclass, body)
    return generated


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--check", action="store_true", help="report drift without writing")
    arguments = parser.parse_args()
    drift = []
    for name, source in sources().items():
        path = TARGET / name
        if arguments.check:
            if not path.exists() or path.read_text(encoding="utf-8") != source:
                drift.append(str(path.relative_to(ROOT)))
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(source, encoding="utf-8")
    if drift:
        print("Regenerate with scripts/forms/generate_clinical_form_entities.py:", *drift, sep="\n  ")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
