# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
"""Build a disposable, populated wide-form cutover rehearsal. Does not connect to a database."""

from dataclasses import dataclass
from hashlib import sha256
from pathlib import Path
import re

from fixture import (ARCHIVE, CAPTURE_SEQUENCE, CONTRACT, INVALID_SEQUENCE, SCHEMA, VIEW,
                     partitions, schema, synthetic)

BC_CONTRACT = CONTRACT.with_name("rourke2009-bc-source.tsv")
BC_SCHEMA = "2c4e10915db3370d58b84a536bb091133d58ffacd5f9b5cd4dda55715a164a84"


@dataclass(frozen=True)
class Profile:
    engine: str
    collation: str
    origin: str
    bc_flags: bool = False

    def columns(self, application):
        if self.bc_flags:
            return schema((application / BC_CONTRACT).read_bytes(), BC_SCHEMA)
        fields = schema((application / CONTRACT).read_bytes())
        if self.origin == "OSCAR19":
            fields = {k: ("text" if t == "mediumtext" else t, n) for k, (t, n) in fields.items()}
        return fields

    def digest(self, fields):
        rows = []
        for key, (kind, nullable) in fields.items():
            text = kind.startswith(("varchar", "char", "text", "mediumtext"))
            rows.append("|".join([key, kind, "YES" if nullable else "NO",
                                  self.collation if text else "-", "1" if key == "ID" else "0",
                                  "auto_increment" if key == "ID" else
                                  "on update current_timestamp()" if key == "formEdited" else ""]))
        return sha256("\n".join(rows).encode("ascii")).hexdigest()


PROFILES = {
    "carlos-on": Profile("Aria", "utf8mb4_general_ci", "CARLOS"),
    "carlos-bc": Profile("MyISAM", "utf8mb4_general_ci", "CARLOS"),
    "oscar-on": Profile("MyISAM", "latin1_general_ci", "OSCAR19"),
    "oscar-bc": Profile("MyISAM", "latin1_swedish_ci", "OSCAR19", True),
}

NOTICE = """-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
-- SPDX-License-Identifier: AGPL-3.0-only
-- Isolated rehearsal only. DDL commits implicitly. Discard the disposable schema after any error.
SET NAMES utf8mb4;
SET SESSION time_zone = '+00:00';
SET SESSION group_concat_max_len = 1048576;"""


def preflight(profile, fields, populated, *, captured=False):
    """Validate actual column order, precision, owner, primary key and engine before the first DDL."""
    if captured:
        if not populated or profile.origin != "OSCAR19":
            raise ValueError("Capture requires a populated OSCAR database")
        rows = """(SELECT COUNT(*) FROM formRourke2009) <> 2
      OR (SELECT COUNT(*) FROM formRourke2009
                  WHERE demographic_no=555005 AND provider_no='999998' AND ID IN (1,2)
                    AND c_pName='DEMO, Sam' AND c_birthDate='2026-01-16'
                    AND BINARY c_birthRemarks=IF(ID=1,'Routine delivery','Review and update')
                    AND formCreated IS NOT NULL AND formEdited IS NOT NULL AND formEdited<=NOW()) <> 2
      OR (SELECT formEdited FROM formRourke2009 WHERE ID=1)
          > (SELECT formEdited FROM formRourke2009 WHERE ID=2)"""
    elif populated:
        rows = """(SELECT COUNT(*) FROM formRourke2009) <> 3
      OR EXISTS (SELECT 1 FROM formRourke2009
                  WHERE demographic_no IS NULL OR provider_no IS NULL OR provider_no <> '999998'
                     OR ID NOT IN (734001,734009,734017)
                     OR demographic_no <> IF(ID=734009,555006,555005)
                     OR formCreated IS NULL OR formEdited IS NULL OR formEdited > NOW())
      OR (SELECT formEdited FROM formRourke2009 WHERE ID=734001)
          >= (SELECT formEdited FROM formRourke2009 WHERE ID=734017)"""
    else:
        rows = "(SELECT COUNT(*) FROM formRourke2009) <> 0"
    return f"""{NOTICE}
{CAPTURE_SEQUENCE}

DELIMITER //
BEGIN NOT ATOMIC
  IF COALESCE(DATABASE(),'') <> 'carlos_rourke_rehearsal'
      OR VERSION() NOT LIKE '11.8.%MariaDB%'
      OR (SELECT COUNT(*) FROM demographic) <> 2
      OR (SELECT COUNT(*) FROM demographic WHERE demographic_no IN (555005,555006)
          AND first_name='Sam' AND last_name='DEMO') <> 2
      OR (SELECT COUNT(*) FROM security WHERE provider_no='999998' AND security_no>0) <> 1
      OR (SELECT COUNT(*) FROM native_form_ledger) <> 0
      OR (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
            AND TABLE_NAME IN ('native_form_ledger','demographic') AND ENGINE='InnoDB') <> 2
      OR EXISTS (SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
            AND (TABLE_NAME IN ('formRourke2009_archive','native_form_partition_profile')
                 OR TABLE_NAME LIKE 'native_rourke2009%'))
      OR EXISTS (SELECT 1 FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA=DATABASE()
                  AND EVENT_OBJECT_TABLE='formRourke2009')
      OR (SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
            AND TABLE_NAME='formRourke2009' AND TABLE_TYPE='BASE TABLE' AND ENGINE='{profile.engine}') <> 1
      OR NOT ((SELECT SHA2(GROUP_CONCAT(CONCAT_WS('|', COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE,
                 IFNULL(COLLATION_NAME,'-'), COLUMN_KEY='PRI', EXTRA)
                 ORDER BY ORDINAL_POSITION SEPARATOR '\\n'),256)
            FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
            AND TABLE_NAME='formRourke2009')
                <=> '{profile.digest(fields)}')
      OR (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE()
            AND TABLE_NAME='formRourke2009') <> {len(fields)}
      OR {INVALID_SEQUENCE}
      OR {rows} THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Source differs from the pinned two-chart rehearsal';
  END IF;
END //
DELIMITER ;"""


def source_rows(source, canonical):
    # Simulate persistent historical data. A BC-only 0 and an absent answer remain different.
    baseline = synthetic(canonical)
    extra = [k for k in source if k not in canonical]
    for i, revision in enumerate([734001, 734009, 734017]):
        row = {k: baseline.get(k) for k in source}
        row.update(ID=str(revision), demographic_no="555006" if i == 1 else "555005",
                   formCreated="2025-03-01", formEdited=f"2025-04-0{i+1} 16:30:0{i}",
                   c_birthDate="2025-01-15", c_birthRemarks=f"Suivi de l'enfant à jour {i}",
                   p1_pConcern1w=[None, "", " "][i])
        if revision == 734017:
            # Reproduce the four-state pattern used to expose the stock OSCAR BC save defect.
            for j, key in enumerate(sorted(extra)):
                row[key] = (None, "0", "1", "7")[j % 4]
        else:
            for j, key in enumerate(extra):
                row[key] = (None, "0", "1")[(j + i) % 3]
        assignments = []
        for k, value in row.items():
            literal = "NULL" if value is None else "'" + value.replace("'", "''") + "'"
            assignments.append(f"  `{k}` = {literal}")
        yield f"INSERT INTO {VIEW} SET\n" + ",\n".join(assignments) + ";"


def final_checks(profile, source, fields, release, *, high, count):
    if (high, count) not in ((734017, 3), (2, 2), (0, 0)):
        raise ValueError("Invalid seeded history")
    if not re.fullmatch("[0-9a-f]{64}", release):
        raise ValueError("Invalid rehearsal release")
    # Compare the projected answers against the archive. Every inapplicable field must be NULL.
    compare = []
    for k in fields:
        expected = f"CONVERT(a.`{k}` USING utf8mb4)" if k in source else "NULL"
        compare.append(f"NOT (BINARY CONVERT(v.`{k}` USING utf8mb4) <=> BINARY {expected})")
    mismatch = "\n       OR ".join(compare)
    return f"""DELIMITER //
BEGIN NOT ATOMIC
  DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
  START TRANSACTION;
  IF (SELECT COUNT(*) FROM {VIEW}) <> {count}
     OR (SELECT COUNT(*) FROM {ARCHIVE}) <> {count}
     OR (SELECT COUNT(*) FROM native_form_partition_profile WHERE phase='PREPARING'
           AND schema_sha256='{SCHEMA}' AND archive_max={high} AND archive_rows={count}
           AND CHAR_LENGTH(projection_sha256)=64) <> 1
     OR (SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA=DATABASE()
            AND ACTION_TIMING='BEFORE'
            AND EVENT_OBJECT_TABLE IN ('formRourke2009_archive','native_rourke2009',
                'native_rourke2009_p1','native_rourke2009_p2','native_rourke2009_p3','native_rourke2009_p4')
            AND BINARY ACTION_STATEMENT =
                'SIGNAL SQLSTATE ''45000'' SET MESSAGE_TEXT=''Immutable form revision''') <> 13
     OR EXISTS (SELECT 1 FROM {ARCHIVE} a LEFT JOIN {VIEW} v ON v.ID=a.ID
         WHERE {mismatch}) THEN
     SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Historical projection mismatch';
  END IF;
  INSERT INTO native_form_ledger(native_table,demographic_no,record_id,form_key,edition,
                                manifest_sha256,origin,security_no,provider_no,lastUpdateUser)
  SELECT '{VIEW}',a.demographic_no,a.ID,'rourke-2009','2009',UNHEX('{release}'),
         '{profile.origin}',s.security_no,s.provider_no,s.provider_no
    FROM {ARCHIVE} a JOIN security s ON s.provider_no='999998' AND s.security_no>0;
  IF ROW_COUNT() <> {count} THEN
     SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Incomplete provenance';
  END IF;
  UPDATE native_form_partition_profile SET phase='READY'
    WHERE logical_name='{VIEW}' AND phase='PREPARING' AND projection_sha256 IS NOT NULL;
  IF ROW_COUNT() <> 1 THEN
     SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Missing partition profile';
  END IF;
  COMMIT;
END //
DELIMITER ;
SELECT phase, archive_max, archive_rows FROM native_form_partition_profile;"""


def rehearsal(target: Path, profile_name: str, release: str):
    profile = PROFILES[profile_name]
    application = target / "application"
    fields = schema((application / CONTRACT).read_bytes())
    source = profile.columns(application)
    seed = [preflight(profile, source, False), *source_rows(source, fields)]

    def install(high, count, *, captured=False):
        return [preflight(profile, source, count > 0, captured=captured),
                f"RENAME TABLE {VIEW} TO {ARCHIVE};",
                *partitions(fields, source, high + 1),
                final_checks(profile, source, fields, release, high=high, count=count)]

    scripts = {"seed-history": seed, "install-history": install(734017, 3),
               "install-empty": install(0, 0)}
    if profile.origin == "OSCAR19":
        # Alternative to the generated fixture for two records saved through the original OSCAR UI.
        scripts["install-captured"] = install(2, 2, captured=True)
    for name, blocks in scripts.items():
        (target / f"{name}.sql").write_text("\n\n".join(blocks) + "\n", encoding="utf-8")
