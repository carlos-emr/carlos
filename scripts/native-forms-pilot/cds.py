# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
"""Bind the disposable CDS reader to exactly one reviewed, immutable wide archive."""

import json
from pathlib import Path
import re
import subprocess

from fixture import ARCHIVE, CONTRACT, HEADER, SCHEMA, TABLES, VIEW, part, schema
from prepare import PILOT, digest, indented, regular, require

KIT = Path(__file__).resolve().parent
STORAGE = "ecf851d594fbe8adb6fd99bfa6ffc500a51bd92d8f87b891eb9b571f0ddb4853"
PATCH = "b2e850e9b4faf0276b2f3129cfb71303c6d78d50c68da1861394d3c962d8fce1"
GUARD = "4864c13075a7cb2df1483fa82487d49cb1cda4e7686d552dfdbdb9f8fd3fa3b0"
CHECK = "a3d89e568fc516cd8623fc76e19a1d1de2af2c4dbd9cbcbc58abea247b86312b"
APPEND = "dc63364eca5398efb5b9a450a7c28cff0ad55c43fa744d64a1cd42fc837bf8b8"
TEST = (Path("src/test/java/io/github/carlos_emr/carlos/demographic/cdsexport/service")
        / "CdsExportPartitionMariaDbIntegrationTest.java")
JAVA = Path("src/main/java/io/github/carlos_emr/carlos/commn/dao/CdsExportPartitionReadSupport.java")
PROFILE = "native_form_partition_profile"
RESOURCES = Path("src/main/resources/cds-export")
PROFILES = {
    "carlos": {"on": "v1", "bc": "v2"},
    "oscar-on": {"on": "v3", "bc": "v3"},
    "oscar-bc": {"on": "v4", "bc": "v4"},
}


def encoded(value):
    return (json.dumps(value, ensure_ascii=False, separators=(",", ":")) + "\n").encode()


def contract(source, province, variant, fields):
    """Build only the CDS physical descriptor. The Flyway contract is never rewritten."""
    physical = json.loads(source)
    require(physical["format"] == 2 and physical["province"] == province, "Unexpected CDS source")
    # The reader checks name, engine, columns, generated expressions and ordered primary key.
    result = {key: [row for row in physical["schema"][key] if row[0] != VIEW]
              for key in ("columns", "keys", "tables")}
    existing = {row[0] for row in physical["schema"]["tables"]}
    require(VIEW in existing and not existing.intersection([PROFILE, ARCHIVE, *TABLES]),
            "Expected unpartitioned physical profile")

    def table(name, engine, columns, primary="ID"):
        result["tables"].append([name, engine])
        result["keys"].append([name, "PRIMARY", 1, primary, None, None, None])
        for i, (key, kind, nullable, charset, collation) in enumerate(columns, start=1):
            result["columns"].append([name, key, kind, "YES" if nullable else "NO",
                                      None, "", charset, collation, None, i])

    # Use every historical field, including all source-only BC answers. No projection from
    # the compatibility view, which deliberately exposes only canonical field names.
    table(ARCHIVE, variant["engine"],
          [(c[0], c[1], c[2], c[6], c[7]) for c in variant["columns"]])
    for page, name in enumerate(TABLES):
        columns = []
        for key, (kind, nullable) in fields.items():
            if key == "ID" or part(key) == page:
                text = "char" in kind or kind.endswith("text")
                columns.append((key, kind, nullable, "utf8mb4" if text else None,
                                "utf8mb4_general_ci" if text else None))
        table(name, "InnoDB", columns)
    table(PROFILE, "InnoDB", [
        ("logical_name", "varchar(64)", False, "ascii", "ascii_bin"),
        ("schema_sha256", "char(64)", False, "ascii", "ascii_bin"),
        ("projection_sha256", "varbinary(64)", True, None, None),
        ("archive_max", "int(11)", False, None, None),
        ("archive_rows", "bigint(20)", False, None, None),
        ("phase", "enum('PREPARING','READY')", False, "utf8mb4", "utf8mb4_general_ci"),
    ], "logical_name")
    return encoded({"format": 2, "province": province, "parentSha256": digest(source), "schema": result})


def catalogue(data):
    """Keep each physical guide in Reports and resolve its owner through the header ID."""
    require(data["tables"].pop(VIEW) == "DOCUMENT"
            and data["patientScopes"].pop(VIEW) == ["demographic_no"], "Unexpected CDS ruling")
    data["rulingNotes"].pop(VIEW)
    data["requiredScopes"]["Reports"].remove(VIEW)
    for name in [ARCHIVE, *TABLES]:
        data["tables"][name] = "DOCUMENT"
        data["requiredScopes"]["Reports"].append(name)
        if name in (ARCHIVE, HEADER):
            data["patientScopes"][name] = ["demographic_no"]
            note = "One encounter-form revision. Read the immutable archive under its CDS source lock."
        else:
            note = "Guide owned by its native_rourke2009 header via ID. Include in the same revision."
        data["rulingNotes"][name] = note
    data["tables"][PROFILE] = "OPERATIONAL"
    data["rulingNotes"][PROFILE] = "Physical partition metadata and consistency checks. No chart fields."
    return indented(data)


def bind_partition(application: Path, profile: str, storage: bytes):
    """Called only after prepare.assemble has made a fresh detached copy."""
    require(profile in PROFILES and digest(storage) == STORAGE, "Unreviewed archive contract")
    require(application.name == "application" and application.resolve(strict=True) == application
            and not any((p / ".git").is_file() or (p / ".git/HEAD").exists()
                        for p in (application, *application.parents))
            and re.fullmatch(rb"-DbuildNumber=(?:[0-9a-f]{40}|[0-9a-f]{64})\n",
                             regular(application / ".mvn/maven.config")), "Expected detached assembly")
    patch = regular(KIT / "cds-wiring.patch")
    support = regular(KIT / "cds" / JAVA.name)
    require(digest(patch) == PATCH and digest(support) == GUARD and PILOT.encode() in support
            and SCHEMA.encode() in support, "Unverified disposable CDS binding")
    test = regular(KIT / "cds" / TEST.name)
    require(digest(test) == CHECK and not any((application / p).exists() for p in (TEST, JAVA)),
            "Unexpected CDS rehearsal sources")
    variants = json.loads(storage)["variants"]
    fields = schema(regular(application / CONTRACT))
    resources = application / RESOURCES
    path = resources / "source-catalogue.json"
    descriptor = resources / "source-schema/clinical_source_catalogue.json"
    original = regular(path)
    scope = json.loads(regular(descriptor))
    require(scope["columns"][0]["expression"] == digest(original), "CDS catalogue differs from pin")
    data = json.loads(original)
    contracts = {}
    for province, version in PROFILES[profile].items():
        source = regular(application / "database/mysql/schema-contract" / f"{province}.json")
        pin = data["profiles"][province]
        require(digest(source) == pin["physicalContractSha256"], "CDS physical contract differs from pin")
        contracts[province] = contract(source, province, variants[version], fields)
        pin["physicalContractSha256"] = digest(contracts[province])
    updated = catalogue(data)
    scope["columns"][0]["expression"] = digest(updated)
    apply = ["git", "apply", "--no-index", "--whitespace=error"]
    subprocess.run([*apply, "--check", "-"], input=patch, cwd=application, check=True)
    physical = resources / "partition-physical"
    physical.mkdir()
    subprocess.run([*apply, "-"], input=patch, cwd=application, check=True)
    (application / JAVA).write_bytes(support)
    (application / TEST).write_bytes(test)
    for province, payload in contracts.items():
        (physical / f"{province}.json").write_bytes(payload)
    path.write_bytes(updated)
    descriptor.write_bytes(indented(scope))


def stage_rehearsal(target: Path):
    """Prepare a second, independent two-chart fixture for the CDS owned-database test."""
    append = regular(KIT / "cds/append-fixture.sql")
    require(digest(append) == APPEND and PILOT.encode() in append, "Unexpected CDS revision fixture")
    for name in ("seed-history.sql", "install-history.sql"):
        sql = regular(target / name)
        guard = b"COALESCE(DATABASE(),'') <> 'carlos_rourke_rehearsal'"
        require(sql.count(guard) == 1, "Missing disposable rehearsal database guard")
        if name == "seed-history.sql":
            # Force a ranged read of a multibyte field with a Windows-1252 character.
            empty = b"  `c_famHistory` = NULL,"
            require(sql.count(empty) == 3, "Unexpected synthetic archive text")
            sql = sql.replace(empty, "  `c_famHistory` = REPEAT('été € ', 3000),".encode(), 1)
        with (target / ("cds-" + name)).open("xb") as output:
            output.write(sql.replace(guard, b"COALESCE(DATABASE(),'') <> 'cds_export_test'"))
    with (target / "cds-append-fixture.sql").open("xb") as output:
        output.write(append)
