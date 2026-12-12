#!/usr/bin/env python3
# Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Run from a clean CARLOS checkout with Python 3.10+ and local Docker.

    python3 -B /path/to/verify_temporal_snapshots.py

Only uses disposable local mariadb:11.4 and mariadb:11.8.8 containers. No
network, downloads, ports, host volumes or application data. Each database
lives in a private tmpfs and is discarded on exit. Run against trusted CARLOS
source. This tests a snapshot strategy, not an application conversion.
"""
import ast
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import time


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def carlos_functions():
    # Load only the three unmodified definitions and their real exception type.
    # No checkout edits and no unrelated JUnit XML dependencies are needed.
    ci = Path("scripts/ci").resolve()
    sys.path.insert(0, str(ci))
    from evidence_errors import EvidenceError
    source = ci / "installed_package_state.py"
    tree = ast.parse(source.read_text(encoding="utf-8"))
    names = {"quote_identifier", "cell_encoding", "validated_rows"}
    defs = [n for n in tree.body if isinstance(n, ast.FunctionDef) and n.name in names]
    require(len(defs) == 3, "Unexpected CARLOS snapshot source")
    scope = {"re": re, "json": json, "EvidenceError": EvidenceError}
    exec(compile(ast.Module(body=defs, type_ignores=[]), str(source), "exec"), scope)
    return scope["cell_encoding"], scope["validated_rows"], EvidenceError


encode, validated, EvidenceError = carlos_functions()


def docker(*args, timeout=60):
    return subprocess.run(["docker", *args], check=True, capture_output=True,
                          text=True, timeout=timeout).stdout.strip()


def digest(rows):
    return hashlib.sha256(json.dumps(rows, ensure_ascii=True).encode()).digest()


def qualify(image):
    cid = docker("run", "-d", "--rm", "--pull=never", "--network=none",
                 "--tmpfs", "/var/lib/mysql:rw,size=768m", "-e",
                 "MARIADB_ALLOW_EMPTY_ROOT_PASSWORD=1", image, "--skip-networking",
                 "--innodb-page-size=32768")
    try:
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            if docker("exec", cid, "cat", "/proc/1/comm") == "mariadbd":
                try:
                    docker("exec", cid, "mariadb", "--no-defaults", "--protocol=socket", "-uroot", "-e", "SELECT 1")
                    break
                except subprocess.CalledProcessError:
                    pass
            time.sleep(0.4)
        else:
            raise RuntimeError("Disposable test instance did not initialize")

        def sql(query, zone="+00:00"):
            # Each invocation opens a new socket session, so pin AND verify it.
            command = ("SET SESSION time_zone='" + zone + "'; "
                       "SET SESSION sql_mode='STRICT_ALL_TABLES'; "
                       "SELECT @@session.time_zone, @@innodb_page_size; " + query)
            result = subprocess.run(["docker", "exec", cid, "mariadb",
                "--no-defaults", "--protocol=socket", "-uroot", "--batch",
                "--raw", "--skip-column-names", "--show-warnings", "-e", command],
                capture_output=True, text=True, timeout=20)
            require(result.returncode == 0 and not result.stderr.strip(),
                    "Test database statement failed: " + result.stderr)
            rows = result.stdout.splitlines()
            require(rows and rows[0] == zone + "\t32768", "Session or InnoDB mismatch")
            return rows[1:]

        version, = sql("SELECT VERSION()")
        first = "2025-11-02 05:30:00.123456"
        second = "2025-11-02 06:30:00.123456"
        require(sql(f"""
            CREATE DATABASE synthetic;
            CREATE TABLE synthetic.events (
              id INT PRIMARY KEY, stamp TIMESTAMP(6) NULL, day_value DATE NULL
            ) ENGINE=InnoDB;
            INSERT INTO synthetic.events VALUES
              (1, '{first}', NULL), (2, '{second}', NULL),
              (3, NULL, '0000-00-00'), (4, NULL, '0001-01-01'), (5, NULL, NULL);
            CREATE TABLE synthetic.candidate LIKE synthetic.events;
            INSERT INTO synthetic.candidate SELECT * FROM synthetic.events;
        """) == [], "Warnings or output during setup")

        def read(zone="+00:00", table="candidate", keyed=True, order="ASC", duplicate=False):
            cells = [encode("stamp", "timestamp(6)"), encode("day_value", "date")]
            if keyed:
                cells.insert(0, encode("id", "int"))
            query = f"SELECT JSON_ARRAY({','.join(cells)}) FROM synthetic.{table}"
            if duplicate:
                query += " UNION ALL " + query + " WHERE id=1"
            else:
                query += " ORDER BY id " + order
            return validated(sql(query, zone), len(cells))

        def expected_cell(value):
            return None if value is None else "H" + str(value).encode("ascii").hex().upper()

        source = read(table="events")
        expected = [(1, first, None), (2, second, None), (3, None, "0000-00-00"),
                    (4, None, "0001-01-01"), (5, None, None)]
        actual = sorted([json.loads(line) for line in source])
        require(actual == [[expected_cell(v) for v in row] for row in expected],
                "UTC values, microseconds, NULL, zero or year one changed")
        require(digest(source) == digest(read(order="DESC")), "Query order affected snapshot")
        require(digest(source) != digest(read(duplicate=True)), "Duplicate not detected")
        toronto = "America/Toronto"
        local = read(toronto)
        require([json.loads(row)[1] for row in local[:2]] ==
                [expected_cell("2025-11-02 01:30:00.123456")] * 2,
                "Expected repeated Toronto hour")
        unkeyed = read(keyed=False)
        require(sql(f"""UPDATE synthetic.candidate SET stamp=CASE id
                    WHEN 1 THEN '{second}' ELSE '{first}' END WHERE id IN (1,2)""") == [],
                "Unexpected swap warning")
        require(digest(local) == digest(read(toronto)), "Toronto negative control changed")
        require(digest(unkeyed) == digest(read(keyed=False)), "Unkeyed control changed")
        require(digest(source) != digest(read()), "Keyed UTC comparison missed swap")
        require(sql(f"""UPDATE synthetic.candidate SET stamp=CASE id
                    WHEN 1 THEN '2025-11-02 05:30:00.123457' ELSE '{second}' END
                    WHERE id IN (1,2)""") == [], "Unexpected microsecond warning")
        require(digest(source) != digest(read()), "One-microsecond shift not detected")
        require(sql(f"UPDATE synthetic.candidate SET stamp='{first}' WHERE id=1;"
                    "DELETE FROM synthetic.candidate WHERE id=5") == [], "Delete failed")
        require(digest(source) != digest(read()), "Missing row not detected")
        require(digest(source) == digest(read(table="events")), "Source was modified")
        for bad in ["Warning: truncated", '["H!",null,null]', '[null,null]']:
            try:
                validated([bad], 3)
            except EvidenceError:
                continue
            raise RuntimeError("Malformed evidence accepted")
        print(f"{version} | PASS | UTC keyed snapshot detected swap, duplicate, "
              "missing row and 1 us drift. Toronto and unkeyed UTC missed swap. "
              "NULL, zero and year one distinct. Reordered rows stable. Invalid evidence rejected.")
    finally:
        docker("stop", "--time", "15", cid)


if __name__ == "__main__":
    for tag in ("mariadb:11.4", "mariadb:11.8.8"):
        qualify(tag)
