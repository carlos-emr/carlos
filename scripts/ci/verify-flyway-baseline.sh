#!/usr/bin/env bash
# Verify that the CARLOS Flyway baseline applies cleanly for one province.
#
# Body of the "Migrate the V1 baseline and smoke-check the result" step of
# .github/workflows/db-schema-verify.yml, moved here so it can be
# linted with shellcheck and run locally against a disposable MariaDB. Two paths are
# exercised: a fresh `flyway migrate` (common + province) with content
# assertions, and the existing-install adoption path (genesis SQL loaded
# without Flyway history, baselined at V1.0.2, then migrated forward).
#
# Required environment (the workflow passes them via `env:`):
#   PROV             province location: on | bc
#   MYSQL_PWD        root password for the mariadb client (kept off argv)
#   FLYWAY_PASSWORD  same password for the packaged Flyway runner (kept off argv)
# Requires `mariadb`, JDK 25 and `curl` on PATH and a server on 127.0.0.1:3306 that
# was started with the CARLOS my.cnf (innodb_page_size=32K).
#
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# This software is published under the GNU Affero General Public License.
# This program is free software; you can redistribute it and/or
# modify it under the terms of the GNU Affero General Public License
# as published by the Free Software Foundation; either version 3
# of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program; if not, write to the Free Software
# Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos

# $MYSQL is a command prefix ("mariadb -h ... -uroot") and is word-split on purpose.
# shellcheck disable=SC2086
set -euo pipefail

# PROV is interpolated into migration paths and database names, so refuse
# anything but the two provinces the repository ships migrations for.
case "${PROV:-}" in
  on|bc) ;;
  *)
    echo "::error::PROV must be 'on' or 'bc' (got '${PROV:-}')" >&2
    exit 2
    ;;
esac
cd "$(dirname "$0")/../../database/mysql"
MYSQL="mariadb -h 127.0.0.1 -uroot"

unique_single_column_index_count() {
  local schema_name=$1
  local table_name=$2
  local index_name=$3
  local column_name=$4

  $MYSQL -N -e "
    SELECT COUNT(*) FROM (
      SELECT index_name FROM information_schema.statistics
      WHERE table_schema='${schema_name}' AND table_name='${table_name}' AND index_name='${index_name}'
      GROUP BY index_name
      HAVING COUNT(*)=1 AND MIN(column_name)='${column_name}' AND MIN(seq_in_index)=1 AND MIN(non_unique)=0
    ) AS exact_index"
}

# The BC billing reference lists bc/V1.0.59.70 seeds, in one row: status types, bill
# types, MSP start-time codes, service code conditions, CDM service codes, age rules,
# Teleplan adjustment codes, Teleplan explanatory codes.
BC_BILLING_LIST_COUNTS="SELECT CONCAT_WS(',',
  (SELECT COUNT(*) FROM billingstatus_types), (SELECT COUNT(*) FROM billingtypes),
  (SELECT COUNT(*) FROM billing_msp_servicecode_times), (SELECT COUNT(*) FROM billing_service_code_conditions),
  (SELECT COUNT(*) FROM billing_cdm_service_codes), (SELECT COUNT(*) FROM ctl_billingservice_age_rules),
  (SELECT COUNT(*) FROM teleplan_adj_codes), (SELECT COUNT(*) FROM teleplan_refusal_code))"
BC_BILLING_LIST_EXPECTED="16,4,47,8,3,149,70,698"

# Build the same runner and Java migration that the Debian package uses.
# The standalone SQL CLI cannot discover migrations in the CARLOS classpath.
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
python3 ../../scripts/ci/prepare-flyway-runner.py "$work/runner"
run_flyway() {
  FLYWAY_URL="jdbc:mariadb://127.0.0.1:3306/$1" FLYWAY_USER=root \
    timeout 30m java -cp "$work/runner/classes:$work/runner/lib/*" \
    io.github.carlos_emr.carlos.deb.FlywayRunner "$2" \
    "classpath:db/migration/common,classpath:db/migration/${PROV}"
}

$MYSQL -e "CREATE DATABASE carlos_${PROV};"
# This minimal classpath has no SLF4J provider. Check the runner's own count
# before log delegation so a silent backend cannot make a noisy install pass.
run_flyway "carlos_${PROV}" migrate | tee "$work/fresh.log"
grep -Fq 'guarded table operation(s) skipped, 0 migration warning(s).' "$work/fresh.log"
run_flyway "carlos_${PROV}" validate

# History validation cannot detect physical index/collation drift.
python3 ../../scripts/schema-contract.py --check \
  --database "carlos_${PROV}" --province "$PROV" \
  --client-arg=-h --client-arg=127.0.0.1 --client-arg=-uroot
MYSQL_HOST=127.0.0.1 MYSQL_USER=root SCHEMA_POLICY_REFERENCE="carlos_${PROV}" \
  python3 ../../scripts/test-schema-policy-mariadb.py

# Every expected migration must actually have applied — catches a silently-empty or
# missing province location, which migrate+validate alone would not flag. Derive the
# expected version list from the shipped migration files (common + this province) so a
# newly added forward migration is asserted automatically instead of needing this list
# hand-updated (mirrors populate_db.sh's dynamic discovery).
EXPECTED=$(find migration/common migration/${PROV} ../../src/main/java/db/migration/common \
  -maxdepth 1 \( -name 'V*.sql' -o -name 'V*__*.java' \) -printf '%f\n' \
  | sed -n 's/^V\([0-9][0-9._]*\)__.*$/\1/p' | tr '_' '.' | sort -u -V)
if [ -z "${EXPECTED}" ]; then
  echo "::error::no versioned migrations found for ${PROV} — cannot verify applied history"
  exit 1
fi
for v in ${EXPECTED}; do
  ok=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM flyway_schema_history WHERE version='${v}' AND success=1")
  if [ "${ok}" != "1" ]; then
    echo "::error::migration version ${v} missing from flyway_schema_history for ${PROV}"
    exit 1
  fi
done

# Smoke checks: a real, populated schema (not an empty or half-applied DB).
TABLES=$($MYSQL -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='carlos_${PROV}' AND table_name<>'flyway_schema_history'")
echo "province ${PROV}: ${TABLES} tables"
if [ "${TABLES}" -lt 300 ]; then
  echo "::error::Only ${TABLES} tables after migrate for ${PROV} — baseline did not apply fully"
  exit 1
fi

# Required reference data must be present: the carlosdoc admin privilege seed and ICD codes.
ADMIN_GRANT=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup='admin' AND objectName='_admin'")
ICD=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM icd9")
if [ "${ADMIN_GRANT}" -lt 1 ]; then
  echo "::error::carlosdoc admin privilege seed missing after migrate for ${PROV}"
  exit 1
fi
if [ "${ICD:-0}" -lt 1 ]; then
  echo "::error::diagnostic code table (icd9) empty after migrate for ${PROV}"
  exit 1
fi
if [ "${PROV}" = "on" ]; then
  OHIP_FILENAME_UQ=$(unique_single_column_index_count carlos_on billing_on_diskname billing_on_diskname_ohipfilename_uq ohipfilename)
  HTML_FILENAME_UQ=$(unique_single_column_index_count carlos_on billing_on_filename billing_on_filename_htmlfilename_uq htmlfilename)
  if [ "${OHIP_FILENAME_UQ}" != "1" ] || [ "${HTML_FILENAME_UQ}" != "1" ]; then
    echo "::error::CARLOS EMR Ontario billing filename unique indexes are missing or malformed after migrate"
    exit 1
  fi
fi
# measurementType.validation has no foreign key: a rule id the seed never created is taken later by
# whatever rule the application adds first, which then refuses every reading of that type.
DANGLING_RULES="SELECT GROUP_CONCAT(t.type ORDER BY t.type) FROM measurementType t LEFT JOIN validations v ON v.id=t.validation WHERE v.id IS NULL"
UNBOUND_TYPES=$($MYSQL -N carlos_${PROV} -e "${DANGLING_RULES}")
if [ "${UNBOUND_TYPES}" != "NULL" ]; then
  echo "::error::measurement types name a validation rule that does not exist after migrate for ${PROV}: ${UNBOUND_TYPES}"
  exit 1
fi
# The same migration on installs that already gave the ids away, on disposable schemas of this server.
MYSQL_HOST=127.0.0.1 MYSQL_USER=root python3 ../../scripts/test-measurement-validation-migration.py
PHCP_GROUPS=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM dxphcpgroup")
if [ "${PHCP_GROUPS:-0}" -lt 1 ]; then
  echo "::error::PHCP diagnosis grouping reference data missing after migrate for ${PROV}"
  exit 1
fi
if [ "${PROV}" = "bc" ]; then
  BC_PRECISE_PHCP_GROUP=$($MYSQL -N carlos_bc -e "SELECT COUNT(*) FROM dxphcpgroup WHERE dxcode='2740' AND level2='ICD-9 240-279'")
  if [ "${BC_PRECISE_PHCP_GROUP:-0}" != "1" ]; then
    echo "::error::BC four-digit diagnosis 2740 was not grouped by its 274 chapter prefix"
    exit 1
  fi
  BC_PADDED_PHCP_GROUP=$($MYSQL -N carlos_bc -e "SELECT COUNT(*) FROM dxphcpgroup WHERE dxcode='0320' AND level2='ICD-9 001-139'")
  BC_CANONICAL_PHCP_GROUP=$($MYSQL -N carlos_bc -e "SELECT COUNT(*) FROM dxphcpgroup WHERE dxcode='320' AND level2='ICD-9 320-389'")
  if [ "${BC_PADDED_PHCP_GROUP:-0}" != "1" ]; then
    echo "::error::BC zero-padded diagnosis 0320 was not kept distinct in its 032 chapter"
    exit 1
  fi
  if [ "${BC_CANONICAL_PHCP_GROUP:-0}" != "1" ]; then
    echo "::error::BC diagnosis 320 did not prefer its canonical non-zero-padded chapter"
    exit 1
  fi
fi

COMMON_RESTORED=$($MYSQL -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='carlos_${PROV}' AND table_name IN ('demographicstudy','study','studydata','form_hsfo2_visit','providerstudy')")
# Exercise the default-measurement seed against MariaDB, not only as SQL text.
DEFAULT_GROUPS=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM measurementGroup WHERE (name,typeDisplayName) IN (('Vitals','BP'),('Vitals','Heart Rate'),('Vitals','RR'),('Vitals','Temp'),('Vitals','Oxygen Saturation'),('Anthropometrics','HT'),('Anthropometrics','WT'),('Anthropometrics','Body Mass Index'),('Anthropometrics','Waist'),('Anthropometrics','Head circumference'),('Diabetes Review','A1C'),('Diabetes Review','Blood Glucose'),('Diabetes Review','FBS'),('Diabetes Review','Alb creat ratio'),('Diabetes Review','EGFR'),('Diabetes Review','LDL'),('Diabetes Review','HDL'),('Diabetes Review','Triglycerides'),('Diabetes Review','TC/HDL'),('Respiratory Review','Oxygen Saturation'),('Respiratory Review','RR'),('Respiratory Review','PEFR value'),('Respiratory Review','Forced Expiratory Volume 1 Second'),('Respiratory Review','Spirometry'),('Respiratory Review','Smoking Status'),('Mental Health Scores','PHQ9 Score'),('Mental Health Scores','GAD7 Anxiety Score'))")
if [ "${DEFAULT_GROUPS}" != "27" ]; then
  echo "::error::expected 27 default measurement-group mappings for ${PROV}, found ${DEFAULT_GROUPS}"
  exit 1
fi
DUPLICATE_DEFAULTS=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM (SELECT name, typeDisplayName FROM measurementGroup WHERE (name,typeDisplayName) IN (('Vitals','BP'),('Vitals','Heart Rate'),('Vitals','RR'),('Vitals','Temp'),('Vitals','Oxygen Saturation'),('Anthropometrics','HT'),('Anthropometrics','WT'),('Anthropometrics','Body Mass Index'),('Anthropometrics','Waist'),('Anthropometrics','Head circumference'),('Diabetes Review','A1C'),('Diabetes Review','Blood Glucose'),('Diabetes Review','FBS'),('Diabetes Review','Alb creat ratio'),('Diabetes Review','EGFR'),('Diabetes Review','LDL'),('Diabetes Review','HDL'),('Diabetes Review','Triglycerides'),('Diabetes Review','TC/HDL'),('Respiratory Review','Oxygen Saturation'),('Respiratory Review','RR'),('Respiratory Review','PEFR value'),('Respiratory Review','Forced Expiratory Volume 1 Second'),('Respiratory Review','Spirometry'),('Respiratory Review','Smoking Status'),('Mental Health Scores','PHQ9 Score'),('Mental Health Scores','GAD7 Anxiety Score')) GROUP BY name, typeDisplayName HAVING COUNT(*) <> 1) duplicates")
if [ "${DUPLICATE_DEFAULTS}" != "0" ]; then
  echo "::error::default measurement-group mappings contain duplicates for ${PROV}"
  exit 1
fi
DEFAULT_STYLES=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM measurementGroupStyle WHERE groupName IN ('Vitals', 'Anthropometrics', 'Diabetes Review', 'Respiratory Review', 'Mental Health Scores') AND cssID=0")
if [ "${DEFAULT_STYLES}" != "5" ]; then
  echo "::error::expected five default measurement-group styles for ${PROV}, found ${DEFAULT_STYLES}"
  exit 1
fi
ORPHAN_TEST_STYLE=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM measurementGroupStyle mgs LEFT JOIN measurementGroup mg ON mg.name=mgs.groupName WHERE mgs.groupName='Test' AND mg.id IS NULL")
if [ "${ORPHAN_TEST_STYLE}" != "0" ]; then
  echo "::error::orphan Test measurement-group style survived migration for ${PROV}"
  exit 1
fi

# Reapplying this data-only seed must be safe for interrupted/manual upgrade recovery.
$MYSQL carlos_${PROV} < migration/common/V1.0.10__seed_default_measurement_groups.sql
REAPPLIED_GROUPS=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM measurementGroup WHERE (name,typeDisplayName) IN (('Vitals','BP'),('Vitals','Heart Rate'),('Vitals','RR'),('Vitals','Temp'),('Vitals','Oxygen Saturation'),('Anthropometrics','HT'),('Anthropometrics','WT'),('Anthropometrics','Body Mass Index'),('Anthropometrics','Waist'),('Anthropometrics','Head circumference'),('Diabetes Review','A1C'),('Diabetes Review','Blood Glucose'),('Diabetes Review','FBS'),('Diabetes Review','Alb creat ratio'),('Diabetes Review','EGFR'),('Diabetes Review','LDL'),('Diabetes Review','HDL'),('Diabetes Review','Triglycerides'),('Diabetes Review','TC/HDL'),('Respiratory Review','Oxygen Saturation'),('Respiratory Review','RR'),('Respiratory Review','PEFR value'),('Respiratory Review','Forced Expiratory Volume 1 Second'),('Respiratory Review','Spirometry'),('Respiratory Review','Smoking Status'),('Mental Health Scores','PHQ9 Score'),('Mental Health Scores','GAD7 Anxiety Score'))")
REAPPLIED_STYLES=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM measurementGroupStyle WHERE groupName IN ('Vitals', 'Anthropometrics', 'Diabetes Review', 'Respiratory Review', 'Mental Health Scores') AND cssID=0")
if [ "${REAPPLIED_GROUPS}" != "${DEFAULT_GROUPS}" ] || [ "${REAPPLIED_STYLES}" != "${DEFAULT_STYLES}" ]; then
  echo "::error::reapplying the default measurement-group seed created duplicates for ${PROV}"
  exit 1
fi

# A missing measurement type must be skipped, and a mapped Test style must be preserved.
$MYSQL carlos_${PROV} -e "DELETE FROM measurementGroupStyle WHERE groupName='Test'; DELETE FROM measurementGroup WHERE name='Test'; DELETE FROM measurementGroup WHERE name='Mental Health Scores' AND typeDisplayName='GAD7 Anxiety Score'; DELETE FROM measurementType WHERE typeDisplayName='GAD7 Anxiety Score'; INSERT INTO measurementGroup (name,typeDisplayName) VALUES ('Test','BP'); INSERT INTO measurementGroupStyle (groupName,cssID) VALUES ('Test',0);"
$MYSQL carlos_${PROV} < migration/common/V1.0.10__seed_default_measurement_groups.sql
UNAVAILABLE_MAPPING=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM measurementGroup WHERE name='Mental Health Scores' AND typeDisplayName='GAD7 Anxiety Score'")
PRESERVED_TEST_STYLE=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM measurementGroupStyle WHERE groupName='Test'")
if [ "${UNAVAILABLE_MAPPING}" != "0" ]; then
  echo "::error::seed created a mapping for an unavailable measurement type in ${PROV}"
  exit 1
fi
if [ "${PRESERVED_TEST_STYLE}" != "1" ]; then
  echo "::error::seed did not preserve a mapped Test style in ${PROV}"
  exit 1
fi
if [ "${COMMON_RESTORED}" != "5" ]; then
  echo "::error::restored common legacy tables missing for ${PROV} (found ${COMMON_RESTORED}/5)"
  exit 1
fi
REPORTING_GRANT=$($MYSQL -N carlos_${PROV} -e "SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup='doctor' AND objectName='_admin.reporting'")
if [ "${REPORTING_GRANT}" -lt 1 ]; then
  echo "::error::doctor reporting privilege missing after migrate for ${PROV}"
  exit 1
fi
if [ "${PROV}" = "bc" ]; then
  BC_RESTORED=$($MYSQL -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='carlos_bc' AND table_name IN ('billing_history','billing_private_transactions','teleplanS00','teleplanS21','wcb','formBCAR2020','hl7_message')")
  if [ "${BC_RESTORED}" != "7" ]; then
    echo "::error::restored BC legacy tables missing (found ${BC_RESTORED}/7)"
    exit 1
  fi
  BC_REF=$($MYSQL -N carlos_bc -e "SELECT COUNT(*) FROM professionalSpecialists")
  if [ "${BC_REF:-0}" -lt 1 ]; then
    echo "::error::BC professionalSpecialists reference data missing"
    exit 1
  fi

  # A fresh BC install must hold the eight billing reference lists (#6997): they were
  # created empty, which left the claim status and bill type pickers, the MSP age and
  # start-time rules and the Teleplan explanatory codes with nothing to read. The row
  # counts are the legacy lists'; the migration test checks every row against them.
  BC_BILLING_LISTS=$($MYSQL -N carlos_bc -e "${BC_BILLING_LIST_COUNTS}")
  if [ "${BC_BILLING_LISTS}" != "${BC_BILLING_LIST_EXPECTED}" ]; then
    echo "::error::BC billing reference lists differ from the seed after migrate (found ${BC_BILLING_LISTS}, expected ${BC_BILLING_LIST_EXPECTED})"
    exit 1
  fi
  # Empty, partly filled and clinic-edited lists, on disposable schemas of this server.
  MYSQL_HOST=127.0.0.1 MYSQL_USER=root python3 ../../scripts/test-bc-billing-reference-migration.py

  # formBCNewBorn2008 is a 649-column legacy form. Its free-text fields must stay
  # off-row-capable under utf8mb4 or MariaDB rejects the definition with error 1118.
  BC_TABLE_OPTIONS=$($MYSQL -N -e "SELECT LOWER(CONCAT(engine, '|', row_format, '|', table_collation)) FROM information_schema.tables WHERE table_schema='carlos_bc' AND table_name='formBCNewBorn2008'")
  if [ "${BC_TABLE_OPTIONS}" != "innodb|dynamic|utf8mb4_general_ci" ]; then
    echo "::error::formBCNewBorn2008 has unexpected table options: ${BC_TABLE_OPTIONS}"
    exit 1
  fi

  # Use the exact approved narrative families. A broad 'note' match would incorrectly
  # include 18 DATE columns and the three ProblemListSeeNotes TINYINT flags.
  BC_NARRATIVE_COLUMNS=$($MYSQL -N -e "SELECT COUNT(DISTINCT column_name) FROM information_schema.columns WHERE table_schema='carlos_bc' AND table_name='formBCNewBorn2008' AND (LOWER(column_name) LIKE '%comment%' OR LOWER(column_name) LIKE '%text%' OR LOWER(column_name) REGEXP '^section13note(2|3)?(pg2|pg3)?$' OR LOWER(column_name) REGEXP '^section14progressnotes[1-8](pg2|pg3)?$' OR LOWER(column_name) REGEXP '^problemsrequiringfollowup(pg2|pg3)?$')")
  BC_NARRATIVE_TEXT=$($MYSQL -N -e "SELECT COUNT(DISTINCT column_name) FROM information_schema.columns WHERE table_schema='carlos_bc' AND table_name='formBCNewBorn2008' AND data_type='text' AND is_nullable='YES' AND (column_default IS NULL OR UPPER(column_default)='NULL') AND (LOWER(column_name) LIKE '%comment%' OR LOWER(column_name) LIKE '%text%' OR LOWER(column_name) REGEXP '^section13note(2|3)?(pg2|pg3)?$' OR LOWER(column_name) REGEXP '^section14progressnotes[1-8](pg2|pg3)?$' OR LOWER(column_name) REGEXP '^problemsrequiringfollowup(pg2|pg3)?$')")
  if [ "${BC_NARRATIVE_COLUMNS}" != "111" ] || [ "${BC_NARRATIVE_TEXT}" != "111" ]; then
    echo "::error::formBCNewBorn2008 narrative columns are not the expected 111 nullable TEXT fields (matched=${BC_NARRATIVE_COLUMNS}, text=${BC_NARRATIVE_TEXT})"
    exit 1
  fi

  BC_NOTE_STRUCTURED=$($MYSQL -N -e "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='carlos_bc' AND table_name='formBCNewBorn2008' AND ((data_type='tinyint' AND LOWER(column_name) REGEXP '^problemlistseenotes(pg2|pg3)?$') OR (data_type='date' AND LOWER(column_name) REGEXP '^section13note[1-3]date(resolved)?(pg2|pg3)?$'))")
  # V1.0.59.112 gives the short texts of this form the lengths of OSCAR 19.
  BC_STRUCTURED_FIELDS=$($MYSQL -N -e "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='carlos_bc' AND table_name='formBCNewBorn2008' AND ((column_name='demographic_no' AND data_type='int') OR (column_name IN ('MothersName','Section9Date','SIGNATURE','pg1_formDate') AND data_type='mediumtext' AND is_nullable='YES'))")
  if [ "${BC_NOTE_STRUCTURED}" != "21" ] || [ "${BC_STRUCTURED_FIELDS}" != "5" ]; then
    echo "::error::formBCNewBorn2008 structured field types changed unexpectedly (note exceptions=${BC_NOTE_STRUCTURED}/21, representatives=${BC_STRUCTURED_FIELDS}/5)"
    exit 1
  fi

  # Prove long four-byte Unicode narrative content survives insert, read, and update.
  BC_FORM_ID=$($MYSQL -N carlos_bc -e "SET NAMES utf8mb4; INSERT INTO formBCNewBorn2008 (demographic_no, Section15GeneralComment, Section14ProgressNotes1Pg2, Section16TextPg3, ProblemsrequiringFollowup) VALUES (-2008, CONCAT('comment-', CONVERT(0xF09F9880 USING utf8mb4)), CONCAT(REPEAT('N', 300), '\\nprogress'), CONCAT(REPEAT('T', 300), CONVERT(0xF09F9880 USING utf8mb4)), CONCAT('follow-up-', CONVERT(0xF09F9880 USING utf8mb4))); SELECT LAST_INSERT_ID();")
  if ! [[ "${BC_FORM_ID}" =~ ^[0-9]+$ ]]; then
    echo "::error::failed to insert formBCNewBorn2008 utf8mb4 regression row"
    exit 1
  fi
  BC_ROUNDTRIP=$($MYSQL -N carlos_bc -e "SET NAMES utf8mb4; SELECT COUNT(*) FROM formBCNewBorn2008 WHERE ID=${BC_FORM_ID} AND SHA2(Section15GeneralComment,256)=SHA2(CONCAT('comment-', CONVERT(0xF09F9880 USING utf8mb4)),256) AND SHA2(Section14ProgressNotes1Pg2,256)=SHA2(CONCAT(REPEAT('N',300), '\\nprogress'),256) AND CHAR_LENGTH(Section16TextPg3)=301 AND OCTET_LENGTH(Section16TextPg3)=304 AND SHA2(ProblemsrequiringFollowup,256)=SHA2(CONCAT('follow-up-', CONVERT(0xF09F9880 USING utf8mb4)),256)")
  $MYSQL carlos_bc -e "SET NAMES utf8mb4; UPDATE formBCNewBorn2008 SET Section14ProgressNotes1Pg2=CONCAT(REPEAT('U',320), CONVERT(0xF09F9880 USING utf8mb4)) WHERE ID=${BC_FORM_ID}"
  BC_UPDATE_ROUNDTRIP=$($MYSQL -N carlos_bc -e "SET NAMES utf8mb4; SELECT COUNT(*) FROM formBCNewBorn2008 WHERE ID=${BC_FORM_ID} AND CHAR_LENGTH(Section14ProgressNotes1Pg2)=321 AND OCTET_LENGTH(Section14ProgressNotes1Pg2)=324")
  $MYSQL carlos_bc -e "DELETE FROM formBCNewBorn2008 WHERE ID=${BC_FORM_ID}"
  if [ "${BC_ROUNDTRIP}" != "1" ] || [ "${BC_UPDATE_ROUNDTRIP}" != "1" ]; then
    echo "::error::formBCNewBorn2008 long utf8mb4 narrative round-trip failed"
    exit 1
  fi
fi

# Existing install adoption path: load the genesis schema/data without Flyway history,
# baseline it at the operator-approved V1.0.2 cutover point, then migrate forward.
# This catches installer regressions that a fresh baselineOnMigrate-only check misses.
ADOPT_DB="carlos_${PROV}_adopt"
$MYSQL -e "CREATE DATABASE ${ADOPT_DB};"
{
  echo "SET FOREIGN_KEY_CHECKS=0;"
  cat "migration/common/V1__baseline_schema.sql" \
      "migration/${PROV}/V1.0.1__${PROV}_schema.sql" \
      "migration/${PROV}/V1.0.2__${PROV}_data.sql"
  echo "SET FOREIGN_KEY_CHECKS=1;"
} | $MYSQL "${ADOPT_DB}"

# Some live clinics already have the legacy PHCP lookup. Prove the forward migration
# adopts its old shape, preserves clinic-specific mappings, and seeds missing codes.
$MYSQL "${ADOPT_DB}" -e "CREATE TABLE dxphcpgroup (dxcode int NOT NULL, level1 varchar(100) NOT NULL, level2 varchar(100) NOT NULL, PRIMARY KEY (dxcode)) ENGINE=MyISAM DEFAULT CHARSET=latin1; INSERT INTO dxphcpgroup (dxcode, level1, level2) VALUES (2, 'Clinic padded sentinel', 'Custom padded grouping'), (250, 'Clinic PHCP sentinel', 'Custom diabetes grouping'), (320, 'Clinic collision sentinel', 'Custom collision grouping');"

# Real BC installs can already have this live legacy form even though the consolidated
# V1.0.1 fixture does not. Verify that V1.0.6's IF NOT EXISTS leaves its columns and data alone,
# and that V1.0.59.112 widens its short text as in every other installation.
if [ "${PROV}" = "bc" ]; then
  $MYSQL "${ADOPT_DB}" -e "CREATE TABLE formBCNewBorn2008 (ID int NOT NULL AUTO_INCREMENT, demographic_no int NOT NULL DEFAULT 0, Section16Text varchar(255) DEFAULT NULL, PRIMARY KEY (ID)) ENGINE=MyISAM DEFAULT CHARSET=utf8mb4; INSERT INTO formBCNewBorn2008 (demographic_no, Section16Text) VALUES (-2008, 'legacy-sentinel');"
fi

# Include rows that permissive casts would attach to a different patient or fax.
$MYSQL "$ADOPT_DB" -e "
  INSERT INTO HRMDocumentToDemographic (demographicNo, hrmDocumentId)
    VALUES (' +00027', '2147483647'), ('27suffix', '99999999999999999999');
  INSERT INTO HRMDocumentToProvider (providerNo, hrmDocumentId) VALUES ('001A', '-2147483648');
  INSERT INTO FaxClientLog (requestId, faxId) VALUES ('', '2147483648'), (NULL, '0');"

run_flyway "$ADOPT_DB" baseline
BASELINE_OK=$($MYSQL -N "${ADOPT_DB}" -e "SELECT COUNT(*) FROM flyway_schema_history WHERE version='1.0.2' AND type='BASELINE' AND success=1")
if [ "${BASELINE_OK}" != "1" ]; then
  echo "::error::adoption baseline V1.0.2 missing for ${PROV}"
  exit 1
fi
run_flyway "$ADOPT_DB" migrate
run_flyway "$ADOPT_DB" validate

CONVERTED=$($MYSQL -N "$ADOPT_DB" -e "
  SELECT (SELECT COUNT(*) FROM HRMDocumentToDemographic WHERE demographicNo=27 AND hrmDocumentId=2147483647)=1
     AND (SELECT COUNT(*) FROM HRMDocumentToDemographic WHERE demographicNo IS NULL AND hrmDocumentId IS NULL)=1
     AND (SELECT COUNT(*) FROM HRMDocumentToProvider WHERE providerNo='001A' AND hrmDocumentId=-2147483648)=1
     AND (SELECT COUNT(*) FROM FaxClientLog WHERE requestId IS NULL AND faxId IS NULL)=1
     AND (SELECT COUNT(*) FROM FaxClientLog WHERE requestId IS NULL AND faxId=0)=1
     AND (SELECT COUNT(*) FROM LegacyIdentifierReview)=5
     AND (SELECT COUNT(*) FROM LegacyIdentifierReview WHERE sourceTable='HRMDocumentToDemographic'
          AND sourceColumn='demographicNo' AND originalValue='27suffix')=1;")
if [ "$CONVERTED" != 1 ]; then
  echo "::error::Legacy HRM or fax identifiers were lost or coerced for $PROV"
  exit 1
fi


for v in ${EXPECTED}; do
  case "${v}" in
    1|1.0.1|1.0.2) continue ;;
  esac
  ok=$($MYSQL -N "${ADOPT_DB}" -e "SELECT COUNT(*) FROM flyway_schema_history WHERE version='${v}' AND success=1")
  if [ "${ok}" != "1" ]; then
    echo "::error::adopted migration version ${v} missing from flyway_schema_history for ${PROV}"
    exit 1
  fi
done

if [ "${PROV}" = "on" ]; then
  ADOPT_OHIP_FILENAME_UQ=$(unique_single_column_index_count "${ADOPT_DB}" billing_on_diskname billing_on_diskname_ohipfilename_uq ohipfilename)
  ADOPT_HTML_FILENAME_UQ=$(unique_single_column_index_count "${ADOPT_DB}" billing_on_filename billing_on_filename_htmlfilename_uq htmlfilename)
  if [ "${ADOPT_OHIP_FILENAME_UQ}" != "1" ] || [ "${ADOPT_HTML_FILENAME_UQ}" != "1" ]; then
    echo "::error::CARLOS EMR Ontario billing filename unique indexes are missing or malformed after adopted migrate"
    exit 1
  fi
fi

ADOPT_UNBOUND_TYPES=$($MYSQL -N "${ADOPT_DB}" -e "${DANGLING_RULES}")
if [ "${ADOPT_UNBOUND_TYPES}" != "NULL" ]; then
  echo "::error::measurement types name a validation rule that does not exist after adopted migrate for ${PROV}: ${ADOPT_UNBOUND_TYPES}"
  exit 1
fi

ADOPT_TABLES=$($MYSQL -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='${ADOPT_DB}' AND table_name<>'flyway_schema_history'")
if [ "${ADOPT_TABLES}" -lt 300 ]; then
  echo "::error::Only ${ADOPT_TABLES} tables after adopted migrate for ${PROV}"
  exit 1
fi

ADOPT_PHCP_SENTINEL=$($MYSQL -N "${ADOPT_DB}" -e "SELECT COUNT(*) FROM dxphcpgroup WHERE dxcode='250' AND level1='Clinic PHCP sentinel' AND level2='Custom diabetes grouping'")
ADOPT_PHCP_PADDED=$($MYSQL -N "${ADOPT_DB}" -e "SELECT COUNT(*) FROM dxphcpgroup WHERE dxcode='002' AND level1='Clinic padded sentinel' AND level2='Custom padded grouping'")
ADOPT_PHCP_SEED=$($MYSQL -N "${ADOPT_DB}" -e "SELECT COUNT(*) FROM dxphcpgroup WHERE dxcode='003' AND level2='ICD-9 001-139'")
ADOPT_PHCP_KEY_TYPE=$($MYSQL -N -e "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='${ADOPT_DB}' AND table_name='dxphcpgroup' AND column_name='dxcode' AND data_type='varchar' AND character_maximum_length=5")
ADOPT_PHCP_AUDIT=$($MYSQL -N -e "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='${ADOPT_DB}' AND table_name='dxphcpgroup' AND column_name IN ('lastUpdateUser','lastUpdateDate')")
if [ "${ADOPT_PHCP_SENTINEL}" != "1" ] || [ "${ADOPT_PHCP_PADDED}" != "1" ] || [ "${ADOPT_PHCP_SEED}" != "1" ] || [ "${ADOPT_PHCP_KEY_TYPE}" != "1" ] || [ "${ADOPT_PHCP_AUDIT}" != "2" ]; then
  echo "::error::adopted PHCP lookup did not preserve clinic mappings, expand padded keys, seed code 003, or add audit columns for ${PROV}"
  exit 1
fi

if [ "${PROV}" = "bc" ]; then
  ADOPT_BC_PHCP_COLLISION=$($MYSQL -N "${ADOPT_DB}" -e "SELECT COUNT(*) FROM dxphcpgroup WHERE dxcode IN ('0320','320') AND level1='Clinic collision sentinel' AND level2='Custom collision grouping'")
  if [ "${ADOPT_BC_PHCP_COLLISION}" != "2" ]; then
    echo "::error::adopted BC PHCP lookup did not preserve the legacy 0320/320 collision mapping"
    exit 1
  fi
  ADOPT_BC_ENGINE=$($MYSQL -N -e "SELECT engine FROM information_schema.tables WHERE table_schema='${ADOPT_DB}' AND table_name='formBCNewBorn2008'")
  if [ "$ADOPT_BC_ENGINE" != InnoDB ]; then
    echo "::error::Adopted BC newborn form still uses $ADOPT_BC_ENGINE"
    exit 1
  fi
  ADOPT_BC_TYPE=$($MYSQL -N -e "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='${ADOPT_DB}' AND table_name='formBCNewBorn2008' AND column_name='Section16Text' AND data_type='mediumtext' AND is_nullable='YES'")
  ADOPT_BC_COLUMNS=$($MYSQL -N -e "SELECT GROUP_CONCAT(column_name ORDER BY ordinal_position) FROM information_schema.columns WHERE table_schema='${ADOPT_DB}' AND table_name='formBCNewBorn2008'")
  ADOPT_BC_SENTINEL=$($MYSQL -N "${ADOPT_DB}" -e "SELECT COUNT(*) FROM formBCNewBorn2008 WHERE demographic_no=-2008 AND Section16Text='legacy-sentinel'")
  if [ "${ADOPT_BC_TYPE}" != "1" ] || [ "${ADOPT_BC_COLUMNS}" != "ID,demographic_no,Section16Text" ] || [ "${ADOPT_BC_SENTINEL}" != "1" ]; then
    echo "::error::BC adopted formBCNewBorn2008 has other columns (${ADOPT_BC_COLUMNS}), a text that was not widened, or lost its sentinel data"
    exit 1
  fi
  # An adopted install gets the same lists: bc/V1.0.6 creates the tables, V1.0.59.70 fills them.
  ADOPT_BC_BILLING_LISTS=$($MYSQL -N "${ADOPT_DB}" -e "${BC_BILLING_LIST_COUNTS}")
  if [ "${ADOPT_BC_BILLING_LISTS}" != "${BC_BILLING_LIST_EXPECTED}" ]; then
    echo "::error::adopted BC billing reference lists differ from the seed (found ${ADOPT_BC_BILLING_LISTS}, expected ${BC_BILLING_LIST_EXPECTED})"
    exit 1
  fi
fi

echo "Flyway baseline verified for province ${PROV}: ${TABLES} fresh tables, ${ADOPT_TABLES} adopted tables, reference data present"
