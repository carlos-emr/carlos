#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Create a disposable MariaDB fixture for timing phone conversion, checks and review.

Run against a local test server with a migrated carlos_test_* template. Set
CARLOS_TEST_MARIADB_USER and CARLOS_TEST_MARIADB_PASSWORD, then run

    python3 scripts/phone-synthetic-load.py --port 3307 --template carlos_test_flyway_on

The printed JSON names a fresh schema. Each invocation creates a new one. The
template contributes table definitions only. This fixture has no logins or
unrelated application tables. Use a disposable full installation for UI timing.
The caller owns cleanup of the generated database after collecting measurements.
"""
import argparse
import json
import os
import re
import subprocess
import sys
import uuid

# PhoneFields.contact(), chart ownership, the archive and ClinicSqlScan sources.
TABLES = (
    "demographic", "demographicExt", "provider", "property", "clinic", "site",
    "Contact", "professionalSpecialists", "pharmacyInfo", "billingreferral",
    "billing_on_3rdPartyAddress", "Institution", "Facility", "program",
    "DemographicContact", "phone_number_original", "reportTemplates",
    "reportByExamples", "reportByExamplesFavorite", "eform",
)


def client(port, user, password):
    """Ignore client option files and accept only a loopback TCP connection."""
    command = [
        "mariadb", "--no-defaults", "--protocol=TCP", "--host=127.0.0.1",
        f"--port={port}", f"--user={user}", "--skip-reconnect", "--local-infile=0",
        "--batch", "--skip-column-names", "--default-character-set=utf8mb4",
    ]

    def execute(sql):
        result = subprocess.run(command, input=sql, text=True, capture_output=True, timeout=120,
                                env={**os.environ, "MYSQL_PWD": password})
        if result.returncode:
            # Avoid echoing connection diagnostics or the command line into CI logs.
            raise RuntimeError("MariaDB command failed. Check the test connection, privileges and migrations.")
        return result.stdout.strip()

    return execute


def create_fixture(execute, template, patients):
    if not re.fullmatch(r"carlos_test_[a-z0-9_]{1,52}", template):
        raise ValueError("The template must be a disposable carlos_test_* schema")
    if not isinstance(patients, int) or not 5000 <= patients <= 15000:
        raise ValueError("Choose 5000 to 15000 synthetic patients")
    if "mariadb" not in execute("SELECT VERSION();").lower():
        raise ValueError("A local MariaDB test server is required")
    available = execute(
        "SELECT TABLE_NAME FROM information_schema.TABLES "
        f"WHERE TABLE_SCHEMA='{template}' AND TABLE_TYPE='BASE TABLE' AND ENGINE='InnoDB';"
    ).splitlines()
    missing = sorted(set(TABLES).difference(available))
    if missing:
        raise ValueError("Required InnoDB tables missing from the test template (" + ", ".join(missing) + ")")

    # A separate, unconditional CREATE must succeed before sending any data statements.
    # The caller cannot supply a destination, append to an existing schema or reset one.
    target = "carlos_test_phone_" + uuid.uuid4().hex
    execute(f"CREATE DATABASE `{target}` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;")
    tables = "\n".join(f"CREATE TABLE `{table}` LIKE `{template}`.`{table}`;" for table in TABLES)
    try:
        counts = execute(f"""
            USE `{target}`;
            SET SESSION sql_mode='STRICT_ALL_TABLES,NO_ENGINE_SUBSTITUTION';
            {tables}
            START TRANSACTION;
            INSERT INTO demographic (demographic_no,first_name,last_name,phone,phone2,lastUpdateDate)
            SELECT seq,'Synthetic','Benchmark',
                   IF(seq%10=0,'604-555-0123*','604-555-0123'),
                   IF(seq%4=0,'604-555-0124 x22','604-555-0124'),
                   '2026-01-01 00:00:00'
              FROM seq_1_to_{patients};
            INSERT INTO demographicExt (demographic_no,provider_no,key_val,value,date_time)
            SELECT seq,'-1','demo_cell',
                   IF(seq%5=0,'604-555-0125 (evenings)','604-555-0125'),
                   '2026-01-01 00:00:00'
              FROM seq_1_to_{patients};
            COMMIT;
            SELECT COUNT(*),SUM(phone LIKE '%*'),SUM(phone2 LIKE '% x22'),
                   SUM(value LIKE '% (evenings)')
              FROM demographic JOIN demographicExt USING(demographic_no);
        """)
        totals = [int(field) for field in counts.split()]
        if totals != [patients, patients // 10, patients // 4, patients // 5]:
            raise ValueError("The generated patient counts do not match the fixture")
    except (ValueError, RuntimeError, OSError, subprocess.TimeoutExpired) as error:
        raise RuntimeError(f"Fixture incomplete. Inspect disposable schema {target}.") from error
    return dict(database=target, patients=totals[0], marked=totals[1],
                extensions=totals[2], notes=totals[3], tables=len(TABLES))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--template", required=True, help="migrated carlos_test_* schema on the local test server")
    parser.add_argument("--port", type=int, required=True, help="local MariaDB test port")
    parser.add_argument("--patients", type=int, default=10000, help="5000 to 15000, default 10000")
    args = parser.parse_args()
    if not 1 <= args.port <= 65535:
        parser.error("invalid MariaDB port")
    user = os.environ.get("CARLOS_TEST_MARIADB_USER")
    password = os.environ.get("CARLOS_TEST_MARIADB_PASSWORD")
    if not user or password is None:
        parser.error("set CARLOS_TEST_MARIADB_USER and CARLOS_TEST_MARIADB_PASSWORD for the disposable server")
    try:
        result = create_fixture(client(args.port, user, password), args.template, args.patients)
    except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired) as error:
        print(error if isinstance(error, (ValueError, RuntimeError))
              else "The MariaDB test client is unavailable or timed out.", file=sys.stderr)
        return 1
    print(json.dumps(result))
    return 0


if __name__ == "__main__":
    sys.exit(main())
