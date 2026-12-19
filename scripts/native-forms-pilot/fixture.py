# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
"""Generate a one-use local SQL fixture. Never connect to a server or read a clinical database."""

from collections import Counter
import hashlib
import json
from pathlib import Path
import re

SCHEMA = "22e129ae8cf9562382509ec5b2a7d9db364380509b2f6e6d64debb8cb079b68a"
ROW = "e5ab85bd97a1c060e71d7a25cdbc2e41b7f33911afe1b4abe1c8beb842e46276"
CONTRACT = Path("src/main/resources/native-forms/rourke2009-columns.tsv")
HEADER = "native_rourke2009"
TABLES = [HEADER] + [f"{HEADER}_p{page}" for page in range(1, 5)]
ARCHIVE = "formRourke2009_archive"
VIEW = "formRourke2009"

# A purged high ID can leave AUTO_INCREMENT well above MAX(ID) + 1. Capture
# the engine's next value before the rename, while all writers are stopped.
CAPTURE_SEQUENCE = f"""SET @pilot_source_next = (
  SELECT AUTO_INCREMENT FROM information_schema.TABLES
   WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='{VIEW}' AND TABLE_TYPE='BASE TABLE'
);"""
INVALID_SEQUENCE = f"""@pilot_source_next IS NULL
      OR @pilot_source_next NOT BETWEEN 1 AND 2147483647
      OR @pilot_source_next <= (SELECT COALESCE(MAX(ID),0) FROM {VIEW})"""


def part(key):
    return int(key[1]) if re.match(r"^p[1-4]_", key) else 0


def schema(data, expected=SCHEMA):
    if hashlib.sha256(data).hexdigest() != expected:
        raise ValueError("Unknown physical schema")
    fields = {}
    for line in data.decode("ascii").splitlines():
        if line.startswith("#"):
            continue
        name, kind, nullable = line.split("\t")
        if name in fields or not re.fullmatch(r"[A-Za-z0-9_]+", name):
            raise ValueError("Unexpected column")
        if not re.fullmatch(r"[a-z0-9()]+", kind) or nullable not in ("YES", "NO"):
            raise ValueError("Unexpected column type")
        fields[name] = (kind, nullable == "YES")
    return fields


def synthetic(fields):
    # Reproduce the Ontario OSCAR 19.5036 synthetic browser save without shipping any chart dump.
    demo = {
        "ID": "734001",
        "demographic_no": "555005",
        "provider_no": "999998",
        "formCreated": "2026-12-19",
        "formEdited": "2026-12-19 06:28:10",
        "c_birthRemarks": "Routine delivery",
        "c_pName": "DEMO, Sam",
        "c_birthDate": "2026-01-16",
        "c_fsa": "K1A",
        "c_APGAR1min": "-1",
        "c_APGAR5min": "-1",
    }
    row = {}
    for key, (kind, _) in fields.items():
        if key in demo:
            row[key] = demo[key]
        elif kind == "date" or key in ("c_lastVisited", "c_famHistory"):
            row[key] = None
        elif kind == "tinyint(1)":
            row[key] = "1" if key.endswith("NotDiscussed") else "0"
        else:
            row[key] = ""
    raw = json.dumps(row, ensure_ascii=False, separators=(",", ":")).encode()
    counts = Counter(row.values())
    if (len(row), counts[None], counts[""], counts["1"]) != (1227, 14, 124, 347):
        raise ValueError("Unexpected synthetic answer inventory")
    if hashlib.sha256(raw).hexdigest() != ROW:
        raise ValueError("Synthetic row differs from the OSCAR test vector")
    return row


def guards(table, events):
    for event in events:
        yield (f"CREATE TRIGGER guard_{table}_{event} BEFORE {event} ON {table}\n"
               "  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Immutable form revision';")


def fixture(target, release):
    if not re.fullmatch("[0-9a-f]{64}", release):
        raise ValueError("Invalid test release")
    fields = schema((target / "application" / CONTRACT).read_bytes())
    demo = synthetic(fields)
    (target / "expected.json").write_text(json.dumps(demo, indent=2) + "\n", encoding="ascii")
    blocks = [f"""-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-only
-- Synthetic local fixture only. Run once in batch mode, aborting on the first error.
-- Never use an existing clinical schema or --force. No rollback is provided.
SET NAMES utf8mb4;
SET SESSION time_zone = '+00:00';

{CAPTURE_SEQUENCE}

DELIMITER //
BEGIN NOT ATOMIC
  IF COALESCE(DATABASE(), '') <> 'carlos_rourke_pilot'
      OR VERSION() NOT LIKE '11.8.%MariaDB%'
      OR (SELECT COUNT(*) FROM demographic) <> 1
      OR (SELECT COUNT(*) FROM demographic WHERE demographic_no=555005
            AND first_name='Sam' AND last_name='DEMO') <> 1
      OR (SELECT COUNT(*) FROM security WHERE provider_no='999998' AND security_no>0) <> 1
      OR (SELECT COUNT(*) FROM native_form_ledger) <> 0
      OR (SELECT COUNT(*) FROM formRourke2009) <> 0
      OR {INVALID_SEQUENCE}
      OR (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
            AND TABLE_NAME='formRourke2009' AND ENGINE='Aria') <> 1
      OR (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
            AND TABLE_NAME='formRourke2009') <> 1227
      OR EXISTS (SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
            AND (TABLE_NAME IN ('formRourke2009_archive','native_form_partition_profile')
                 OR TABLE_NAME LIKE 'native_rourke2009%')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Expected a fresh synthetic Ontario pilot';
  END IF;
  RENAME TABLE formRourke2009 TO formRourke2009_archive;
END //
DELIMITER ;"""]
    assignments = []
    for key, value in demo.items():
        literal = "NULL" if value is None else "'" + value.replace("'", "''") + "'"
        assignments.append(f"  `{key}` = {literal}")
    blocks.append("INSERT INTO formRourke2009_archive SET\n" + ",\n".join(assignments) + ";")
    blocks.extend(partitions(fields, fields, 734002))
    blocks[-1] += f"""

DELIMITER //
BEGIN NOT ATOMIC
  IF (SELECT COUNT(*) FROM native_form_partition_profile WHERE phase='PREPARING'
         AND archive_max=734001 AND archive_rows=1 AND CHAR_LENGTH(projection_sha256)=64) <> 1
      OR (SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA=DATABASE()
            AND ACTION_TIMING='BEFORE'
            AND ACTION_STATEMENT LIKE 'SIGNAL SQLSTATE %Immutable form revision%') <> 13
      OR (SELECT COUNT(*) FROM {VIEW} WHERE ID=734001 AND demographic_no=555005
            AND c_birthRemarks='Routine delivery') <> 1 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Incomplete synthetic profile';
  END IF;
  START TRANSACTION;
  INSERT INTO native_form_ledger(native_table,demographic_no,record_id,form_key,edition,
                                manifest_sha256,origin,security_no,provider_no,lastUpdateUser)
  SELECT '{VIEW}',555005,734001,'rourke-2009','2009',
         UNHEX('{release}'),'OSCAR19',security_no,'999998','999998'
    FROM security WHERE provider_no='999998' AND security_no>0;
  UPDATE native_form_partition_profile SET phase='READY'
    WHERE logical_name='{VIEW}' AND phase='PREPARING' AND projection_sha256 IS NOT NULL;
  COMMIT;
END //
DELIMITER ;

SELECT phase, archive_max, archive_rows FROM native_form_partition_profile;"""
    (target / "fixture.sql").write_text("\n\n".join(blocks) + "\n", encoding="ascii")


def partitions(fields, source, next_id):
    """One canonical reader and five physical write tables for each verified archive."""
    if type(next_id) is not int or not 1 <= next_id <= 2147483647:
        raise ValueError("Invalid revision boundary")
    blocks = []
    blocks.append(f"""CREATE TABLE native_form_partition_profile (
  logical_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
  schema_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  projection_sha256 VARBINARY(64),
  archive_max INT NOT NULL,
  archive_rows BIGINT NOT NULL,
  phase ENUM('PREPARING','READY') NOT NULL,
  CHECK (archive_max >= 0 AND archive_rows >= 0)
) ENGINE=InnoDB;

INSERT INTO native_form_partition_profile(logical_name,schema_sha256,archive_max,archive_rows,phase)
SELECT '{VIEW}', '{SCHEMA}', COALESCE(MAX(ID),0), COUNT(*), 'PREPARING'
  FROM {ARCHIVE};""")
    for page, table in enumerate(TABLES):
        primary = "ID INT(10) NOT NULL " + ("" if page else "AUTO_INCREMENT ") + "PRIMARY KEY"
        columns = [primary]
        for key, (kind, nullable) in fields.items():
            if key != "ID" and part(key) == page:
                columns.append(f"`{key}` {kind}" + (" NULL" if nullable else " NOT NULL"))
        if page:
            columns.append(f"FOREIGN KEY(ID) REFERENCES {HEADER}(ID)")
        else:
            columns.append("KEY chart_revision(demographic_no,ID)")
        options = "ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci"
        if not page:
            options += f" AUTO_INCREMENT={next_id}"
        blocks.append(f"CREATE TABLE {table} (\n  " + ",\n  ".join(columns) + f"\n) {options};")
    # The single-chart fixture inserts its synthetic revision after the rename.
    # Use the larger of the preserved sequence and the fixture's own floor.
    blocks.append(f"""DELIMITER //
BEGIN NOT ATOMIC
  DECLARE next_revision BIGINT UNSIGNED DEFAULT GREATEST(@pilot_source_next, {next_id});
  IF next_revision IS NULL OR next_revision NOT BETWEEN 1 AND 2147483647
     OR next_revision <= (SELECT COALESCE(MAX(ID),0) FROM {ARCHIVE}) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Invalid historical revision boundary';
  END IF;
  IF next_revision > {next_id} THEN
    EXECUTE IMMEDIATE CONCAT('ALTER TABLE {HEADER} AUTO_INCREMENT=', next_revision);
  END IF;
  IF NOT (next_revision <=> (SELECT AUTO_INCREMENT FROM information_schema.TABLES
          WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='{HEADER}')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Revision sequence was not preserved';
  END IF;
END //
DELIMITER ;""")
    blocks.extend(guards(ARCHIVE, ("INSERT", "UPDATE", "DELETE")))
    for table in TABLES:
        blocks.extend(guards(table, ("UPDATE", "DELETE")))
    legacy = ",\n  ".join(f"`{key}`" if key in source else f"NULL AS `{key}`" for key in fields)
    current = ",\n  ".join(f"w{part(key)}.`{key}`" for key in fields)
    joins = "\n".join(f"INNER JOIN {TABLES[i]} w{i} USING(ID)" for i in range(1, 5))
    blocks.append(f"""CREATE SQL SECURITY INVOKER VIEW {VIEW} AS
SELECT
  {legacy}
FROM {ARCHIVE}
UNION ALL
SELECT
  {current}
FROM {HEADER} w0
{joins};

UPDATE native_form_partition_profile
   SET projection_sha256=(SELECT SHA2(VIEW_DEFINITION,256) FROM information_schema.VIEWS
          WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='{VIEW}'
            AND SECURITY_TYPE='INVOKER' AND IS_UPDATABLE='NO')
 WHERE logical_name='{VIEW}' AND phase='PREPARING';""")
    return blocks
