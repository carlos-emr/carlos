#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
"""Create or verify native-form storage contracts against clean disposable SQL schemas."""
import argparse
import json
from pathlib import Path
import re
import subprocess

from mariadb_fixture import (
    CARLOS, OSCAR, REVISION, carlos_install, demand, oscar_install, temporary_database,
)

NAMES = {
    "con": "carlos-on", "cbc": "carlos-bc",
    "o5036on": "oscar19-5036-on", "o5040on": "oscar19-5040-on", "o5040bc": "oscar19-5040-bc",
}
PAIRS = {"o5036on": "con", "o5040on": "con", "o5040bc": "cbc"}
STUDY = "rehabStudy2004"
FLAGS = "form_boolean_value"
PAGES = ("formBCAR2020Data", "formBCAR2020Text")
EDITIONS = ("formRourke2017", "formRourke2020")
BCAR = "formBCAR2020"
CHECKS = {
    "formBCAR2020": "page-value-service",
    "formBPMH": "medication-history",
    "formGrowth0_36": "growth-0-36",
    "formRhImmuneGlobulin": "rh-immune-globulin",
    "formVTForm": "vascular-tracker",
    "wcb": "billing-wcb",
    "formInvoice": "unresolved",
}
COLUMN_KEYS = ["name", "type", "nullable", "key", "default", "extra", "charset", "collation"]


def query_schema(sql, db):
    demand(db in NAMES, "Unknown schema")
    return sql(f"""
    SELECT c.table_name,c.column_name,c.column_type,c.is_nullable,c.column_key,c.column_default,
           c.extra,t.engine,c.character_set_name,c.collation_name
      FROM information_schema.COLUMNS c
      JOIN information_schema.TABLES t ON t.table_schema=c.table_schema AND t.table_name=c.table_name
     WHERE c.table_schema='{db}' AND (c.table_name LIKE 'form%' OR c.table_name IN ('rehabStudy2004','wcb'))
     ORDER BY c.table_name, c.ordinal_position;""")


def decode(rows):
    def optional(value):
        return None if value == "NULL" else value
    result = {}
    for name, column, datatype, nullable, key, default, extra, engine, charset, collation in rows:
        tab = result.setdefault(name, {"name": name, "engine": engine, "columns": []})
        tab["columns"].append([column, datatype, nullable == "YES", key, optional(default),
                               extra, optional(charset), optional(collation)])
    return result


def repository_data(carlos):
    def blob(path):
        return subprocess.check_output(["git", "-C", carlos, "show", REVISION + ":" + path]).decode()
    manifest = json.loads(blob("debian/assets/o19-manifest/o19map_schema.json"))
    study_source = blob("src/main/java/io/github/carlos_emr/carlos/form/RehabStudyForms.java")
    study = set(re.findall(r'new RehabStudyFormType<>\(\s*"[^"]+",\s*"[^"]+",\s*"([^"]+)"', study_source))
    demand(len(study) == 18, "Review rehabilitation study bindings")
    return study, {"con": manifest, "cbc": manifest["PROFILES"]["bc"]}


def field_map(table):
    return {c[0]: c for c in table["columns"]}


def text_capacity(datatype):
    size = re.fullmatch(r"(?:var)?char\((\d+)\)", datatype)
    if size:
        return int(size.group(1))
    return {"tinytext": 255, "text": 65535, "mediumtext": 16777215, "longtext": 4294967295}.get(datatype)


def compare(source, target, importer):
    result = {"sourcePresent": source is not None, "targetPresent": target is not None,
              "importClass": importer.get("class", "unmapped")}
    for key in ("held", "dropped"):
        if importer.get(key):
            result[key] = sorted(importer[key])
    if source is None or target is None:
        return result
    left, right = field_map(source), field_map(target)
    common = sorted(left.keys() & right.keys())
    result["sharedColumns"] = len(common)
    result["sourceOnly"] = sorted(left.keys() - right.keys())
    result["targetOnly"] = sorted(right.keys() - left.keys())
    result["changedMetadata"] = sum(left[n] != right[n] for n in common)
    # Conservative test of one-byte text capacity only. UTF-8 bytes still need a live preflight.
    result["smallerTextCapacity"] = [
        n for n in common if text_capacity(left[n][1]) and text_capacity(right[n][1])
        and text_capacity(left[n][1]) > text_capacity(right[n][1])
    ]
    if importer.get("class") == "copy":
        mapped = set(importer["cols"])
        result["sourceOutsideCopyList"] = sorted(left.keys() - mapped)
        result["copyListOutsideSource"] = sorted(mapped - left.keys())
        result["copyListOutsideTarget"] = sorted(mapped - right.keys())
    return result


def describe(route, schemas, study, manifests):
    name = route["table"]
    related = []
    adapter = CHECKS.get(name, "native-row")
    if name in study:
        adapter = "rehab-study"
        related.append({"table": STUDY, "role": "study-prefill", "patient": "demographic_no",
                        "selectedBy": "lowest-studyID", "history": "stored-studyID"})
    elif name in EDITIONS:
        adapter = "native-row-and-flags"
        related.append({"table": FLAGS, "role": "flags", "ownerKey": "form_id",
                        "discriminator": {"form_name": name}, "field": "field_name", "value": "value",
                        "states": ["absent", "null", "false", "true"]})
    elif name == BCAR:
        for table, role in zip(PAGES, ("short-values", "long-values")):
            related.append({"table": table, "role": role, "ownerKey": "form_id",
                            "coordinates": ["page_no", "field"], "value": "val"})
    tables = [name, *(r["table"] for r in related)]
    variants, profiles = {}, {}
    parent_keys = set()
    for db, label in NAMES.items():
        model = schemas[db]
        refs = profiles[label] = {}
        for t in tables:
            tab = model.get(t)
            if not tab:
                refs[t] = None
                continue
            if t == name:
                fields = field_map(tab)
                pk = [col[0] for col in fields.values() if col[3] == "PRI"]
                demand(len(pk) == 1 and pk[0].lower() == "id" and "demographic_no" in fields,
                       f"Unexpected identity in {db}.{name}")
                parent_keys.add(pk[0])
                demand(("studyID" in fields) == (name in study), f"Unexpected study key in {name}")
            variant = next((k for k, v in variants.items() if v == tab), None)
            if variant is None:
                variant = f"v{len(variants)+1}"
                variants[variant] = tab
            refs[t] = variant
    demand(len(parent_keys) == (0 if name == "formInvoice" else 1), f"Review key of {name}")
    comparisons = {}
    for source, target in PAIRS.items():
        manifest = manifests[target]
        comparisons[NAMES[source]] = {
            "target": NAMES[target],
            "importProfile": manifest["SCHEMA_MAP_VERSION"],
            "tables": {t: compare(schemas[source].get(t), schemas[target].get(t),
                                  manifest["TABLES"].get(t, {})) for t in tables},
        }
    return {"schema": 1, "id": route["id"], "backend": "legacy", "adapter": adapter,
            "purpose": "storage-inventory", "authorizesWrites": False,
            "parent": {"table": name, "primaryKey": next(iter(parent_keys), None),
                       "patient": "demographic_no" if parent_keys else None},
            "related": related, "profiles": profiles, "columnKeys": COLUMN_KEYS,
            "variants": variants, "comparison": comparisons}


def render(data):
    # Keep each metadata tuple together so schema diffs remain legible even on very wide tables.
    encoded = json.dumps(data, indent=2, ensure_ascii=False)
    return re.sub(r'(?m)^        \[\n(?:          [^\n]*\n){8}        \]',
                  lambda match: '        ' + json.dumps(json.loads(match.group(0)), ensure_ascii=False), encoded) + "\n"


def contracts(routes, carlos, schemas):
    study, manifests = repository_data(carlos)
    demand(len(routes) == len({r["table"] for r in routes.values()}) == 61, "Check native inventory")
    demand(study.issubset({r["table"] for r in routes.values()}), "Missing study form")
    result = {}
    for key, route in sorted(routes.items()):
        demand(key == route["id"] and re.fullmatch("[a-z0-9-]+", key), "Invalid form identifier")
        result[key] = describe(route, schemas, study, manifests)
    return result


def deliver(path, content, write):
    if write:
        path.parent.mkdir(exist_ok=True, parents=True)
        path.write_bytes(content.encode())
    else:
        demand(path.read_bytes() == content.encode(), f"Unexpected change to {path}")


def ident(s):
    demand(re.fullmatch("[A-Za-z0-9_]+", s), "Illegal SQL fixture identifier")
    return chr(96) + s + chr(96)


def qualified(db, table):
    return ident(db) + "." + ident(table)


STRICT = "SET SESSION sql_mode='STRICT_ALL_TABLES,NO_AUTO_VALUE_ON_ZERO'; SET time_zone='+00:00';"


def sentinel(col, index, number, target=None):
    name, kind, nullable = col[:3]
    scalar = kind.split("(")[0]
    if name.lower() == "id":
        return str(70000 + number)
    if name == "demographic_no":
        return "901"
    if name == "studyID":
        return str(106 - number)
    if name == "form_id":
        return "70001"
    if name == "field":
        return "probe"
    if name == "page_no":
        return str(number - 1)
    if number == 2 and nullable:
        return None
    if name == "provider_no":
        return "0095" if text_capacity(kind) else "95"
    if scalar in ("int", "bigint"):
        return str(number * 1000 + index)
    if scalar == "tinyint":
        return str(number % 2)
    if scalar == "double":
        return str(number + 0.25)
    if scalar == "date":
        return "2025-03-04"
    if scalar in ("datetime", "timestamp"):
        return f"2025-03-04 05:06:0{number}"
    if scalar == "time":
        return f"05:06:0{number}"
    if scalar in ("blob", "mediumblob"):
        return "blob-{}-{}".format(number, index)
    size = text_capacity(kind)
    demand(size, f"Unhandled SQL fixture datatype {kind}")
    if target is not None and text_capacity(target[1]):
        size = min(size, text_capacity(target[1]))
    return (f"{index % 10}é'{index}-{number}" if number == 1 else "")[:size]


def quote(value):
    return "NULL" if value is None else "'" + value.replace("'", "''") + "'"


def insert(table, columns, rows):
    encoded = ["(" + ",".join(map(quote, row)) + ")" for row in rows]
    return (f"INSERT INTO {table} (" + ",".join(map(ident, columns)) + ") VALUES " +
            ",".join(encoded) + "; SELECT @@warning_count;")


def order(table):
    if table == STUDY:
        return "studyID DESC"
    if table == FLAGS:
        return "form_name, field_name"
    if table in PAGES:
        return "page_no"
    return "ID"


def synthetic(table, fields, target, editions):
    if table == FLAGS:
        demand(list(fields) == ["form_name", "form_id", "field_name", "value"], "Unrecognized flag table")
        return [[name, "70001", f"probe{i}", value] for name in editions
                for i, value in enumerate((None, "0", "1"))]
    return [[sentinel(col, i, row, target.get(name)) for i, (name, col) in enumerate(fields.items())]
            for row in (1, 2)]


def expected(data):
    return [["NULL" if item is None else item for item in row] for row in data]


def check_rows(actual, samples):
    count = 0
    for table, data in samples.items():
        for n, row in enumerate(expected(data)):
            demand(count < len(actual), f"Missing row in {table}")
            if actual[count] != row:
                differences = [i for i, (x, y) in enumerate(zip(row, actual[count])) if x != y]
                raise ValueError(f"Row {n} mismatched in {table}, column positions {differences[:8]}")
            count += 1
    demand(len(actual) == count, f"Unexpected row count, got {len(actual)} expected {count}")


def scoped_reads(sql, db, parents, samples):
    # First record, another patient, and stale/nonexistent ID. Never permit patient-only selection.
    query, want = [], []
    for tab in sorted(parents.intersection(samples)):
        ref = qualified(db, tab)
        query.append(f"SELECT COUNT(*) FROM {ref} WHERE ID=70001 AND demographic_no=901;")
        query.append(f"SELECT COUNT(*) FROM {ref} WHERE ID=70001 AND demographic_no=902;")
        query.append(f"SELECT COUNT(*) FROM {ref} WHERE ID=70003 AND demographic_no=901;")
        want.extend([["1"], ["0"], ["0"]])
    if STUDY in samples:
        query.append(f"SELECT studyID FROM {qualified(db, STUDY)} WHERE demographic_no=901 ORDER BY studyID LIMIT 1;")
        want.append(["104"])
    for t in set(EDITIONS).intersection(samples):
        join = (f" FROM {qualified(db, t)} p JOIN {qualified(db, FLAGS)} f "
                f"ON p.ID=f.form_id AND f.form_name='{t}' WHERE p.ID=70001 AND p.demographic_no=")
        query.append("SELECT f.value" + join + "901 ORDER BY f.field_name;")
        query.append("SELECT COUNT(*)" + join + "901 AND f.field_name='missing';")
        query.append("SELECT COUNT(*)" + join + "902;")
        want.extend([["NULL"], ["0"], ["1"], ["0"], ["0"]])
    if BCAR in samples:
        for t in PAGES:
            join = (f" FROM {qualified(db, BCAR)} p JOIN {qualified(db, t)} f "
                    "ON p.ID=f.form_id WHERE p.ID=70001 AND p.demographic_no=")
            query.append("SELECT f.page_no" + join + "901 ORDER BY f.page_no;")
            query.append("SELECT COUNT(*)" + join + "902;")
            want.extend([["0"], ["1"], ["0"]])
    demand(sql(STRICT + "\n".join(query)) == want, f"Owner/history/related-row query failed in {db}")
    return len(query)


def no_warnings(sql, statements, inserts):
    rows = sql(STRICT + "\n".join(statements))
    demand(rows == [["0"]] * inserts, "Unexpected SQL diagnostic in synthetic inserts")


def summarize(samples):
    return {"tables": len(samples), "rows": sum(len(rows) for rows in samples.values()),
            "values": sum(len(row) for rows in samples.values() for row in rows),
            "nulls": sum(row.count(None) for rows in samples.values() for row in rows)}


def exercise_schema(sql, db, schemas, tables, parents):
    fixture = "test_" + db
    selected = tables.intersection(schemas[db])
    target = schemas[PAIRS.get(db, db)]
    commands, reads, samples = [f"CREATE DATABASE {ident(fixture)};"], [], {}
    for table in sorted(selected):
        ref = qualified(fixture, table)
        fields = field_map(schemas[db][table])
        other = field_map(target[table]) if table in target else {}
        sample = synthetic(table, fields, other, sorted(selected.intersection(EDITIONS)))
        samples[table] = sample
        commands.append(f"CREATE TABLE {ref} LIKE {qualified(db, table)};")
        commands.append(insert(ref, fields, sample))
        reads.append(f"SELECT * FROM {ref} ORDER BY {order(table)};")
    no_warnings(sql, commands, len(samples))
    check_rows(sql(STRICT + "\n".join(reads)), samples)
    return samples, {**summarize(samples), "scopedReads": scoped_reads(sql, fixture, parents, samples),
                     "parents": len(selected.intersection(parents)),
                     "absentParents": sorted(parents - selected)}


def exercise_transfer(sql, db, samples, schemas, parents):
    target = PAIRS[db]
    fixture = "cross_" + db
    commands, reads, shared, skipped = [f"CREATE DATABASE {ident(fixture)};"], [], {}, {}
    for table, rows in samples.items():
        if table not in schemas[target]:
            skipped[table] = "no-target-table"
            continue
        ref = qualified(fixture, table)
        source = list(field_map(schemas[db][table]))
        dest = field_map(schemas[target][table])
        common = [i for i, col in enumerate(source) if col in dest]
        cols = ",".join(ident(source[i]) for i in common)
        if len(common) != len(source):
            skipped[table] = {"excludedSourceColumns": len(source) - len(common)}
        shared[table] = [[row[i] for i in common] for row in rows]
        commands.append(f"CREATE TABLE {ref} LIKE {qualified(target, table)};")
        commands.append(f"INSERT INTO {ref} ({cols}) SELECT {cols} FROM {qualified('test_' + db, table)};")
        commands.append("SELECT @@warning_count;")
        reads.append(f"SELECT {cols} FROM {ref} ORDER BY {order(table)};")
    no_warnings(sql, commands, len(shared))
    check_rows(sql(STRICT + "\n".join(reads)), shared)
    return {**summarize(shared), "scopedReads": scoped_reads(sql, fixture, parents, shared),
            "parents": len(set(shared).intersection(parents)), "excluded": skipped}


def test_database(sql, schemas, inventory):
    tables = {d["parent"]["table"] for d in inventory.values()}
    related = {r["table"] for d in inventory.values() for r in d["related"]}
    report = {"server": sql("SELECT VERSION();")[0][0], "carlosRevision": REVISION,
              "nativeFormCount": len(tables), "schemaProbes": {}, "sharedColumnProbes": {}}
    for db, label in NAMES.items():
        print("Synthetic SQL checks", db, flush=True)
        samples, result = exercise_schema(sql, db, schemas, tables | related, tables)
        report["schemaProbes"][label] = result
        if db in PAIRS:
            report["sharedColumnProbes"][label] = exercise_transfer(sql, db, samples, schemas, tables)
    return report


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--carlos", type=Path, required=True, help="CARLOS working tree containing pinned migration files")
    cli.add_argument("--routes", type=Path, required=True, help="Catalog of native IDs and exact table names")
    cli.add_argument("--oscar5036", type=Path, required=True, help="OSCAR 5036 usr/share/oscar-emr directory")
    cli.add_argument("--oscar5040", type=Path, required=True, help="OSCAR 5040 usr/share/oscar-emr directory")
    cli.add_argument("--storage", type=Path, required=True, help="Private staging directory with one <id>.json per form")
    cli.add_argument("--report", type=Path, default=Path(__file__).with_name("results.json"))
    cli.add_argument("--write", action="store_true", help="Regenerate staged inventories and report after all tests")
    args = cli.parse_args()
    routes = json.loads(args.routes.read_bytes())
    with temporary_database() as sql:
        for db in CARLOS:
            carlos_install(sql, db, args.carlos)
        for db in OSCAR:
            oscar_install(sql, db, args.oscar5036 if db == "o5036on" else args.oscar5040)
        schemas = {db: decode(query_schema(sql, db)) for db in NAMES}
        inventory = contracts(routes, args.carlos, schemas)
        report = test_database(sql, schemas, inventory)
    for key, doc in inventory.items():
        deliver(args.storage / (key + ".json"), render(doc), args.write)
    deliver(args.report, json.dumps(report, indent=2) + "\n", args.write)
    print("Passed schema and synthetic SQL probes for", len(inventory), "inventories")


if __name__ == "__main__":
    main()
