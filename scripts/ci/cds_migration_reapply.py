#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Exercise interrupted unpublished CDS DDL on the harness's newly owned MariaDB."""
import hashlib
from pathlib import Path


def verify_export_migration_reapply(repository: Path, query):
    """The caller supplies the isolated fixture root connection, never a deployed database."""
    folder = repository / 'database/mysql/migration/common'
    names = ('V1.0.59.40__cds_native_field_baselines.sql',
             'V1.0.59.41__cds_export_ledger.sql',
             'V1.0.59.42__cds_export_artifact_attempts.sql',
             'V1.0.59.44__index_cds_hrm_patient_scope.sql',
             'V1.0.59.45__cds_export_held_patients.sql',
             'V1.0.59.46__index_measurements_deleted_owners.sql',
             'V1.0.59.47__index_cds_laboratory_result_native_lab.sql',
             'V1.0.59.48__index_cds_import_unit_patient_id.sql',
             'V1.0.59.49__cds_export_attempt_checkpoint.sql')
    migrations = [folder.joinpath(name).read_text() for name in names]
    def first_statement(sql):
        # Semicolons in explanatory comments are not SQL statement boundaries.
        return '\n'.join(line for line in sql.splitlines() if not line.lstrip().startswith('--')).split(';', 1)[0] + ';'
    database = 'cds_export_reapply_fixture'
    # Deliberately refuse reuse: the enclosing harness owns a fresh MariaDB server.
    query('CREATE DATABASE ' + database + ' CHARACTER SET utf8mb4 COLLATE utf8mb4_bin')
    def execute(sql):
        return query('USE ' + database + ';\n' + sql)
    try:
        execute('CREATE TABLE cds_import_unit (id INT PRIMARY KEY);'
                'CREATE TABLE cds_import_checkpoint (id INT PRIMARY KEY);'
                "INSERT INTO cds_import_unit VALUES (1); INSERT INTO cds_import_checkpoint VALUES (2);"
                'CREATE TABLE secObjectName (objectName VARCHAR(80), description VARCHAR(255), orgapplicable INT);'
                'CREATE TABLE secObjPrivilege (roleUserGroup VARCHAR(80),objectName VARCHAR(80),privilege VARCHAR(80),priority INT);'
                "INSERT INTO secObjPrivilege VALUES ('admin','_cds_export','|0|',0);")
        # Crash after the first implicit-commit ALTER, retaining already captured evidence.
        execute(first_statement(migrations[0]))
        execute("UPDATE cds_import_unit SET native_baseline='preserved native witness'")
        execute(migrations[0]); execute(migrations[0])
        if execute("SELECT CONCAT(COUNT(*),':',SUM(data_type='longtext' AND is_nullable='YES')) "
                   "FROM information_schema.columns WHERE table_schema=DATABASE() "
                   "AND table_name IN ('cds_import_unit','cds_import_checkpoint') AND column_name='native_baseline'") != ['2:2']:
            raise RuntimeError('Partial native-witness DDL did not recover exactly')
        if execute('SELECT native_baseline FROM cds_import_unit') != ['preserved native witness']:
            raise RuntimeError('Migration replay replaced a native witness')
        # Crash after creating only the run table, before its index/event/privilege steps.
        execute(first_statement(migrations[1]))
        execute(migrations[1]); execute(migrations[1])
        execute("INSERT INTO cds_export_run "
                "(id,submission_key,operator,provider_no,request_document,request_digest,compatibility_digest,state,"
                "owner_epoch,cancel_requested,processed_patients,blocked_patients,created_at,updated_at,revision) VALUES "
                "('00000000-0000-4000-8000-000000000001','one','unix:fixture','100','{}',REPEAT('a',64),REPEAT('b',64),'FAILED',1,0,0,0,NOW(6),NOW(6),0),"
                "('00000000-0000-4000-8000-000000000002','two','unix:fixture','100','{}',REPEAT('a',64),REPEAT('b',64),'FAILED',2,0,0,0,NOW(6),NOW(6),0)")
        # Crash after CREATE and one existing attempt. Replay must preserve that row
        # and backfill only the missing run/epoch, rather than inserting fresh UUIDs.
        execute(first_statement(migrations[2]))
        execute("INSERT INTO cds_export_attempt "
                "(id,run_id,epoch,request_digest,state,context_document,created_at,updated_at,expires_at,revision) "
                "VALUES ('00000000-0000-4000-8000-000000000003','00000000-0000-4000-8000-000000000001',1,"
                "REPEAT('a',64),'CAPTURING','preserved attempt',NOW(6),NOW(6),NOW(6),0)")
        execute(migrations[2]); execute(migrations[2])
        if execute("SELECT CONCAT(COUNT(*),':',SUM(state='LEGACY_UNVERIFIED'),':',SUM(context_document='preserved attempt')) FROM cds_export_attempt") != ['2:1:1']:
            raise RuntimeError('Attempt replay lost evidence or duplicated a generation')
        if execute("SELECT privilege FROM secObjPrivilege WHERE roleUserGroup='admin' AND objectName='_cds_export'") != ['|0|']:
            raise RuntimeError('Migration replay changed an explicit privilege denial')
        if execute("SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() "
                   "AND table_name='cds_export_run' AND index_name='idx_cds_export_history'") != ['3']:
            raise RuntimeError('Partial history-index DDL did not recover')
        execute('CREATE TABLE HRMDocumentToDemographic (id INT PRIMARY KEY, demographicNo VARCHAR(20) NULL);'
                "INSERT INTO HRMDocumentToDemographic VALUES (1,'00027suffix'),(2,'  +27suffix'),"
                "(3,'garbage'),(4,NULL),(5,'99999999999999999999');")
        original = execute('SELECT id,HEX(demographicNo) FROM HRMDocumentToDemographic ORDER BY id')
        # Simulate the virtual column having committed before its index was created.
        execute("ALTER TABLE HRMDocumentToDemographic ADD COLUMN cds_patient_key DECIMAL(20,0) "
                "GENERATED ALWAYS AS (CAST(NULLIF(REGEXP_SUBSTR(demographicNo, "
                "'^[[:space:]]*[+]?[0-9]+'), '') AS DECIMAL(20,0))) VIRTUAL INVISIBLE")
        execute(migrations[3]); execute(migrations[3])
        if execute('SELECT id,HEX(demographicNo) FROM HRMDocumentToDemographic ORDER BY id') != original:
            raise RuntimeError('HRM patient index replay changed a source owner')
        execute("INSERT INTO HRMDocumentToDemographic VALUES(6,'28')")
        if execute('SELECT id,demographicNo FROM HRMDocumentToDemographic WHERE cds_patient_key=28') != ['6\t28']:
            raise RuntimeError('HRM patient index broke a legacy positional insert')
        if execute("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() "
                   "AND table_name='HRMDocumentToDemographic' AND column_name='cds_patient_key' "
                   "AND extra='VIRTUAL GENERATED, INVISIBLE'") != ['1']:
            raise RuntimeError('HRM derived key is not invisible to legacy row shapes')
        if execute('SELECT id FROM HRMDocumentToDemographic WHERE cds_patient_key=27 ORDER BY id') != ['1', '2']:
            raise RuntimeError('HRM patient index lost a numeric alias')
        if execute("SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() "
                   "AND table_name='HRMDocumentToDemographic' AND index_name='idx_cds_hrm_patient_key' "
                   "AND column_name='cds_patient_key'") != ['1']:
            raise RuntimeError('HRM patient index did not recover after partial DDL')
        execute(migrations[4]); execute(migrations[4])
        execute("INSERT INTO cds_export_held_patient (id,run_id,epoch,demographic_no,safe_code,created_at) "
                "VALUES ('00000000-0000-4000-8000-0000000000a1','00000000-0000-4000-8000-000000000001',1,27,"
                "'CDS_EXPORT_UNMAPPED_DATA',NOW(6))")
        execute(migrations[4])
        if execute('SELECT COUNT(*) FROM cds_export_held_patient') != ['1']:
            raise RuntimeError('Held-patient DDL replay changed recorded held patients')
        # measurementsDeleted indexes (#6200): crash after the first ALTER committed; the replay
        # adds only the other one, changes no row and refuses a same-name index of another shape.
        execute('CREATE TABLE measurementsDeleted (id INT UNSIGNED PRIMARY KEY, '
                'demographicNo INT NOT NULL DEFAULT 0, originalId INT UNSIGNED NOT NULL, '
                'dataField MEDIUMTEXT NOT NULL);'
                "INSERT INTO measurementsDeleted VALUES (1,27,7,'75'),(2,28,7,'76'),(3,27,8,'170');")
        rows = 'SELECT id,demographicNo,originalId,HEX(dataField) FROM measurementsDeleted ORDER BY id'
        deleted = execute(rows)
        execute('ALTER TABLE measurementsDeleted ADD INDEX idx_measurementsDeleted_demographicNo (demographicNo)')
        execute(migrations[5]); execute(migrations[5])
        indexes = ("SELECT index_name,GROUP_CONCAT(column_name ORDER BY seq_in_index) "
                   "FROM information_schema.statistics WHERE table_schema=DATABASE() "
                   "AND table_name='measurementsDeleted' AND index_name<>'PRIMARY' "
                   "GROUP BY index_name ORDER BY index_name")
        if execute(indexes) != ['idx_measurementsDeleted_demographicNo\tdemographicNo',
                                'idx_measurementsDeleted_originalId_demographicNo\toriginalId,demographicNo']:
            raise RuntimeError('Partial measurementsDeleted index DDL did not recover exactly')
        if execute(rows) != deleted:
            raise RuntimeError('measurementsDeleted index replay changed a deleted version')
        execute('ALTER TABLE measurementsDeleted DROP INDEX idx_measurementsDeleted_demographicNo, '
                'ADD INDEX idx_measurementsDeleted_demographicNo (originalId)')
        try:
            execute(migrations[5])
            refused = False
        except Exception:
            refused = True
        if not refused:
            raise RuntimeError('A same-name measurementsDeleted index of another shape was accepted')
        # cds_laboratory_result index by local report: a replay changes nothing, no imported
        # result is changed, and a same-name index of another shape is refused.
        execute('CREATE TABLE cds_laboratory_result (id CHAR(64) PRIMARY KEY, demographicNo INT NOT NULL, '
                'nativeLabNo INT NULL, resultText MEDIUMTEXT NULL);'
                "INSERT INTO cds_laboratory_result VALUES ('a',27,7,'6.1'),('b',27,NULL,'7.2'),('c',28,8,'5.0');")
        results = 'SELECT id,demographicNo,COALESCE(nativeLabNo,-1),HEX(resultText) FROM cds_laboratory_result ORDER BY id'
        imported = execute(results)
        execute(migrations[6]); execute(migrations[6])
        laboratory_indexes = ("SELECT index_name,GROUP_CONCAT(column_name ORDER BY seq_in_index) "
                              "FROM information_schema.statistics WHERE table_schema=DATABASE() "
                              "AND table_name='cds_laboratory_result' AND index_name<>'PRIMARY' "
                              "GROUP BY index_name ORDER BY index_name")
        if execute(laboratory_indexes) != [
                'idx_cds_laboratory_result_nativeLabNo_demographicNo\tnativeLabNo,demographicNo']:
            raise RuntimeError('cds_laboratory_result index replay did not end with exactly its index')
        if execute(results) != imported:
            raise RuntimeError('cds_laboratory_result index replay changed an imported result')
        execute('ALTER TABLE cds_laboratory_result DROP INDEX idx_cds_laboratory_result_nativeLabNo_demographicNo, '
                'ADD INDEX idx_cds_laboratory_result_nativeLabNo_demographicNo (demographicNo)')
        try:
            execute(migrations[6])
            refused = False
        except Exception:
            refused = True
        if not refused:
            raise RuntimeError('A same-name cds_laboratory_result index of another shape was accepted')
        # cds_import_unit index by run, patient key and id: a replay changes nothing, no unit is
        # changed, and a same-name index of another shape is refused.
        # The fixture's first cds_import_unit served the native-witness replay above.
        execute('DROP TABLE cds_import_unit;'
                'CREATE TABLE cds_import_unit (id VARCHAR(64) PRIMARY KEY, run_id VARCHAR(36) NOT NULL, '
                'patient_key VARCHAR(64) NOT NULL, unit_key VARCHAR(64) NOT NULL, category VARCHAR(64) NOT NULL, '
                'target_references LONGTEXT NULL, KEY idx_cds_units_patient (run_id, patient_key, unit_key));'
                "INSERT INTO cds_import_unit VALUES ('b','r','p','u2','Demographics','x'),"
                "('a','r','p','u1','ClinicalNotes',NULL),('c','r','q','u3','Demographics','y');")
        unit_rows = ('SELECT id,run_id,patient_key,unit_key,category,COALESCE(HEX(target_references),\'-\') '
                     'FROM cds_import_unit ORDER BY id')
        units = execute(unit_rows)
        execute(migrations[7]); execute(migrations[7])
        unit_indexes = ("SELECT index_name,GROUP_CONCAT(column_name ORDER BY seq_in_index) "
                        "FROM information_schema.statistics WHERE table_schema=DATABASE() "
                        "AND table_name='cds_import_unit' AND index_name<>'PRIMARY' "
                        "GROUP BY index_name ORDER BY index_name")
        if execute(unit_indexes) != [
                'idx_cds_units_patient\trun_id,patient_key,unit_key',
                'idx_cds_units_patient_id\trun_id,patient_key,id,category']:
            raise RuntimeError('cds_import_unit index replay did not end with exactly its indexes')
        if execute(unit_rows) != units:
            raise RuntimeError('cds_import_unit index replay changed an imported unit')
        execute('ALTER TABLE cds_import_unit DROP INDEX idx_cds_units_patient_id, '
                'ADD INDEX idx_cds_units_patient_id (run_id)')
        try:
            execute(migrations[7])
            refused = False
        except Exception:
            refused = True
        if not refused:
            raise RuntimeError('A same-name cds_import_unit index of another shape was accepted')
        # cds_export_attempt checkpoint pointer: the columns are added once, a replay changes
        # nothing, no existing attempt row is rewritten, and a same-name column of another shape
        # is refused.
        attempt_rows = ('SELECT id,run_id,epoch,state,COALESCE(HEX(context_document),\'-\'),expires_at,revision '
                        'FROM cds_export_attempt ORDER BY id')
        attempts = execute(attempt_rows)
        checkpoint_columns = ("SELECT CONCAT(column_name,':',column_type,':',is_nullable,':',"
                              "COALESCE(collation_name,'-')) FROM information_schema.columns "
                              "WHERE table_schema=DATABASE() AND table_name='cds_export_attempt' "
                              "AND ordinal_position>17 ORDER BY ordinal_position")
        # Crash after the first column was added: the replay adds only the missing ones.
        execute('ALTER TABLE cds_export_attempt ADD COLUMN checkpoint_member VARCHAR(64) NULL')
        execute(migrations[8]); execute(migrations[8])
        if execute(checkpoint_columns) != [
                'checkpoint_member:varchar(64):YES:utf8mb4_bin',
                'checkpoint_digest:varchar(64):YES:utf8mb4_bin',
                'checkpoint_bytes:bigint(20):YES:-',
                'checkpoint_charts:bigint(20):YES:-',
                'adopted_charts:bigint(20):YES:-']:
            raise RuntimeError('cds_export_attempt checkpoint replay did not end with exactly its columns')
        if execute(attempt_rows) != attempts:
            raise RuntimeError('cds_export_attempt checkpoint replay changed an attempt')
        if execute("SELECT COUNT(*) FROM cds_export_attempt WHERE checkpoint_member IS NOT NULL "
                   "OR checkpoint_digest IS NOT NULL OR checkpoint_bytes IS NOT NULL "
                   "OR checkpoint_charts IS NOT NULL OR adopted_charts IS NOT NULL") != ['0']:
            raise RuntimeError('cds_export_attempt checkpoint replay invented a checkpoint')
        execute('ALTER TABLE cds_export_attempt MODIFY checkpoint_charts INT NULL')
        try:
            execute(migrations[8])
            refused = False
        except Exception:
            refused = True
        if not refused:
            raise RuntimeError('A same-name cds_export_attempt column of another shape was accepted')
        favorite_migration = folder / 'V1.0.59.59__widen_medication_favorites.sql'
        execute("CREATE TABLE favorites (customName VARCHAR(60), freqcode VARCHAR(6), duration VARCHAR(4), "
                "quantity VARCHAR(2048) DEFAULT 'ancien', `repeat` BIGINT UNSIGNED, special LONGTEXT, "
                "unit VARCHAR(5) COLLATE utf8mb4_bin DEFAULT 'unité' COMMENT 'déjà', method VARCHAR(5), "
                "route TINYTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_bin, drug_form VARCHAR(50), unitName VARCHAR(10));"
                "INSERT INTO favorites (quantity, unit) VALUES ('2.5', NULL), (NULL, 'mL')")
        rows = "SELECT COALESCE(HEX(quantity),'NULL'),COALESCE(HEX(unit),'NULL') FROM favorites ORDER BY quantity"
        execute("UPDATE favorites SET route=REPEAT('A', 240) WHERE quantity IS NOT NULL")
        original_rows = execute(rows)
        execute(favorite_migration.read_text())
        execute("UPDATE favorites SET route=REPEAT(CONVERT(0xF09FA7AA USING utf8mb4), 120) WHERE quantity IS NULL")
        if sorted(execute("SELECT CONCAT(CHAR_LENGTH(route),':',OCTET_LENGTH(route)) FROM favorites")) != ['120:480','240:240']:
            raise RuntimeError('Favorite route lost its old byte capacity or cannot hold the required four-byte text')
        columns = ("SELECT COLUMN_NAME, COLUMN_TYPE, COALESCE(COLUMN_DEFAULT,''), COALESCE(COLLATION_NAME,''), "
                   "COLUMN_COMMENT FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE() "
                   "AND TABLE_NAME='favorites' ORDER BY ORDINAL_POSITION")
        first = execute(columns)
        execute(favorite_migration.read_text())
        target = ("SELECT CONCAT_WS(':', MAX(IF(COLUMN_NAME='quantity',CHARACTER_MAXIMUM_LENGTH,NULL)), "
                  "MAX(IF(COLUMN_NAME='unit',CHARACTER_MAXIMUM_LENGTH,NULL)), "
                  "MAX(IF(COLUMN_NAME='special',DATA_TYPE,NULL)), MAX(IF(COLUMN_NAME='repeat',DATA_TYPE,NULL))) "
                  "FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='favorites'")
        if (execute(rows) != original_rows or execute(columns) != first or execute(target) != ['2048:50:longtext:bigint']
                or not any('utf8mb4_bin' in column and 'unité' in column and 'déjà' in column for column in first)):
            raise RuntimeError('Medication favorite migration lost rows or narrowed existing column attributes')
        prescription_method = (folder / 'V1.0.59.61__widen_prescription_method.sql').read_text()
        execute("CREATE TABLE drugs (id INT PRIMARY KEY, method VARCHAR(5) COLLATE utf8mb4_bin "
                "DEFAULT 'Take' COMMENT 'méthode'); INSERT INTO drugs VALUES (1,'Rub'),(2,NULL)")
        definition = ("SELECT COLUMN_TYPE,IS_NULLABLE,COLUMN_DEFAULT,COLLATION_NAME,COLUMN_COMMENT "
                      "FROM information_schema.columns WHERE TABLE_SCHEMA=DATABASE() "
                      "AND TABLE_NAME='drugs' AND COLUMN_NAME='method'")
        for width in (5, 120):
            if width == 120:
                execute("ALTER TABLE drugs MODIFY method VARCHAR(120) COLLATE utf8mb4_bin "
                        "DEFAULT 'Take' COMMENT 'méthode'")
            before = execute(definition)
            expected = [before[0].replace('varchar(5)', 'varchar(50)')]
            for _ in range(2):
                execute(prescription_method)
                if execute(definition) != expected or execute(
                        "SELECT id,IFNULL(method,'NULL') FROM drugs WHERE id<=2 ORDER BY id") != ['1\tRub', '2\tNULL']:
                    raise RuntimeError('Prescription method migration changed existing data or column attributes')
            execute("SET SESSION sql_mode='STRICT_ALL_TABLES'; "
                    "REPLACE INTO drugs VALUES (3,'Rub well in')")
            if execute("SELECT method FROM drugs WHERE id=3") != ['Rub well in']:
                raise RuntimeError('Issued prescription method was truncated')
        medication_migrations = [next(folder.glob(f'V1.0.59.{number}__*.sql')) for number in range(56, 62)]
        execute("CREATE TABLE formBPMH (id INT PRIMARY KEY, drugs BLOB COMMENT 'prior bytes', "
                "note VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin); "
                "INSERT INTO formBPMH VALUES (1,X'00FF01','note é'),(2,NULL,NULL); "
                "ALTER TABLE drugs ADD COLUMN archived_before_lifecycle TINYINT(1) NULL; "
                "UPDATE drugs SET archived_before_lifecycle=1 WHERE id=1")
        def history_rows():
            return execute("SELECT id,IFNULL(HEX(drugs),'-'),IFNULL(HEX(note),'-') FROM formBPMH ORDER BY id")
        before = history_rows()
        for width in ('medium', 'long'):
            if width == 'long':
                execute("ALTER TABLE formBPMH MODIFY drugs LONGBLOB COMMENT 'prior bytes', "
                        "MODIFY note LONGTEXT CHARACTER SET utf8mb4 COLLATE utf8mb4_bin")
            for _ in range(2):
                for migration in medication_migrations:
                    execute(migration.read_text())
                types = execute("SELECT COLUMN_NAME,DATA_TYPE,IFNULL(COLLATION_NAME,'-'),COLUMN_COMMENT "
                                "FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() "
                                "AND TABLE_NAME='formBPMH' AND COLUMN_NAME IN ('drugs','note') ORDER BY COLUMN_NAME")
                if types != [f'drugs\t{width}blob\t-\tprior bytes', f'note\t{width}text\tutf8mb4_bin\t'] or history_rows() != before:
                    raise RuntimeError('BPMH replay changed history bytes, storage width or existing attributes')
                if execute("SELECT archived_before_lifecycle FROM drugs WHERE id=1") != ['1']:
                    raise RuntimeError('Medication replay changed existing archive history')
        verify_medication_default_expressions(folder, execute)
        verify_medication_comment_literals(folder, execute)
        names += tuple(migration.name for migration in medication_migrations)
        return {'protocol': 1, 'status': 'PARTIAL_DDL_REPLAY_PASSED',
                'nativeWitnessPreserved': True, 'existingAttemptPreserved': True,
                'missingAttemptBackfilledOnce': True, 'explicitDenialPreserved': True,
                'hrmSourceOwnersPreserved': True, 'hrmPatientIndexRecovered': True,
                'hrmLegacyInsertCompatible': True, 'heldPatientsPreserved': True,
                'measurementsDeletedIndexesRecovered': True,
                'laboratoryResultIndexReplayed': True,
                'importUnitIndexReplayed': True,
                'attemptCheckpointReplayed': True,
                'migrations': {name: hashlib.sha256(folder.joinpath(name).read_bytes()).hexdigest() for name in names}}
    finally:
        query('DROP DATABASE ' + database)


def verify_medication_default_expressions(folder: Path, execute):
    """Widen synthetic columns and exercise their defaults on new rows after each replay."""
    execute("ALTER TABLE formBPMH MODIFY drugs BLOB DEFAULT (UNHEX('00FF01')), "
            "MODIFY note VARCHAR(40) DEFAULT (CONCAT('O''Neil ', 'as written', CHAR(92), 'dose')); "
            "ALTER TABLE favorites MODIFY special VARCHAR(40) DEFAULT (CONCAT('Use ', 'as recorded')), "
            "MODIFY quantity VARCHAR(5) DEFAULT (CONCAT('2', '.5')), "
            "MODIFY drug_form VARCHAR(20) DEFAULT 'current_timestamp()'; "
            "ALTER TABLE drugs MODIFY method VARCHAR(40) DEFAULT (LOWER('TAKE'))")
    for key in (901, 902):
        for version in (57, 59, 60, 61):
            execute(next(folder.glob(f'V1.0.59.{version}__*.sql')).read_text())
        execute(f"INSERT INTO formBPMH (id) VALUES ({key}); INSERT INTO drugs (id) VALUES ({key}); "
                f"INSERT INTO favorites (customName) VALUES ('default-{key}')")
        if execute(f"SELECT HEX(drugs), note FROM formBPMH WHERE id={key}") != ['00FF01' + chr(9) + "O'Neil as written" + chr(92) + 'dose']:
            raise RuntimeError('The widened medication-history binary or text default changed')
        if execute(f"SELECT special, quantity, drug_form FROM favorites WHERE customName='default-{key}'") != [
                'Use as recorded\t2.5\tcurrent_timestamp()']:
            raise RuntimeError('The widened favourite fields changed an expression default')
        if execute(f"SELECT method FROM drugs WHERE id={key}") != ['take']:
            raise RuntimeError('The widened prescription method changed an expression default')


def verify_medication_comment_literals(folder: Path, execute):
    """Replay with the caller's backslash mode and verify the stored comment and default bytes."""
    maria_db = 'mariadb' in execute('SELECT VERSION()')[0].lower()
    comment = "O'Neil " + chr(92) + "original"
    default = "O'" + chr(92) + 'N'
    prefix = "SET SESSION sql_mode='STRICT_ALL_TABLES,NO_BACKSLASH_ESCAPES';\n"
    for expression in (False, True):
        # MySQL canonicalizes expression defaults with backslash escapes. Enable them when
        # creating test expressions and writing the rows even though the migration caller disables them.
        def quote(value):
            if not maria_db:
                value = value.replace(chr(92), chr(92) * 2)
            return "'" + value.replace("'", "''") + "'"

        literal = quote(comment)
        value = quote(default)
        default_sql = f"(CONCAT({value}, ''))" if expression else value
        binary_sql = f"(CAST({default_sql} AS BINARY))" if not maria_db else default_sql
        setup_mode = prefix if maria_db else "SET SESSION sql_mode='STRICT_ALL_TABLES';\n"
        execute(setup_mode + f"ALTER TABLE formBPMH MODIFY drugs BLOB DEFAULT {binary_sql} COMMENT {literal}, "
                f"MODIFY note VARCHAR(40) DEFAULT {default_sql} COMMENT {literal}; "
                f"ALTER TABLE favorites MODIFY unit VARCHAR(5) DEFAULT {default_sql} COMMENT {literal}; "
                f"ALTER TABLE drugs MODIFY method VARCHAR(30) DEFAULT {default_sql} COMMENT {literal}")
        for attempt in range(2):
            for version in (57, 59, 60, 61):
                migration = next(folder.glob(f'V1.0.59.{version}__*.sql')).read_text()
                if execute(prefix + migration + "\nSELECT FIND_IN_SET('NO_BACKSLASH_ESCAPES', @@SESSION.sql_mode) > 0") != ['1']:
                    raise RuntimeError('Medication widening did not restore the caller SQL mode')
            key = 911 + 2 * expression + attempt
            execute(setup_mode + f"INSERT INTO formBPMH (id) VALUES ({key}); INSERT INTO drugs (id) VALUES ({key}); "
                    f"INSERT INTO favorites (customName) VALUES ('default-{key}')")
            expected_default = default.encode().hex().upper()
            if (execute(f'SELECT HEX(drugs), HEX(note) FROM formBPMH WHERE id={key}') != [f'{expected_default}\t{expected_default}']
                    or execute(f'SELECT HEX(method) FROM drugs WHERE id={key}') != [expected_default]
                    or execute(f"SELECT HEX(unit) FROM favorites WHERE customName='default-{key}'") != [expected_default]):
                raise RuntimeError('Medication widening changed a default with an apostrophe and backslash')
    rows = execute("SELECT COLUMN_NAME, DATA_TYPE, HEX(COLUMN_COMMENT) "
                   "FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND "
                   "((TABLE_NAME='formBPMH' AND COLUMN_NAME IN ('drugs','note')) OR "
                   "(TABLE_NAME='favorites' AND COLUMN_NAME='unit') OR "
                   "(TABLE_NAME='drugs' AND COLUMN_NAME='method')) ORDER BY COLUMN_NAME")
    expected = comment.encode().hex().upper()
    if rows != [f'{name}\t{kind}\t{expected}' for name, kind in
                [('drugs', 'mediumblob'), ('method', 'varchar'), ('note', 'mediumtext'), ('unit', 'varchar')]]:
        raise RuntimeError('The widened medication fields changed a column comment in NO_BACKSLASH_ESCAPES mode')
