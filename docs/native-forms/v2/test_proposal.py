#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, version 3 of the License.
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
"""Exercise the proposed schema in a private disposable MariaDB. No external DB option."""
from contextlib import contextmanager
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import re
import subprocess
import time

DOCKER = ["docker", "--host=unix:///var/run/docker.sock"]
IMAGE = "mariadb@sha256:2b25eed044d8a905fc485627cd479a424b44561ae5f5a39b63cc3e89edbb20d8"
PROPOSAL = Path(__file__).with_name("proposal.sql").read_text(encoding="utf-8")
SESSION = "SET time_zone='+00:00'; SET sql_mode='STRICT_ALL_TABLES,NO_ZERO_DATE';\n"


def check(ok, message):
    if not ok:
        raise AssertionError(message)


@contextmanager
def database():
    cid = subprocess.check_output(DOCKER + [
        "run", "--detach", "--rm", "--pull=never", "--network=none",
        "--tmpfs", "/var/lib/mysql:rw,size=512m", "--env", "MARIADB_ALLOW_EMPTY_ROOT_PASSWORD=1",
        IMAGE, "--skip-log-bin"], text=True).strip()
    check(re.fullmatch("[0-9a-f]{64}", cid), "Unrecognized Docker ID")
    try:
        shell = DOCKER + ["exec", "-i", cid]
        for _ in range(90):
            if subprocess.run(shell + ["healthcheck.sh", "--connect", "--innodb_initialized"],
                              capture_output=True).returncode == 0:
                break
            time.sleep(1)
        else:
            raise RuntimeError("MariaDB was not ready")
        yield shell
    finally:
        subprocess.run(DOCKER + ["stop", "--time", "6", cid], check=True, stdout=subprocess.DEVNULL)


def query(shell, sql, schema="native_test", user="root", error=None, raw=False):
    cmd = shell + ["mariadb", "--protocol=socket", "-u" + user, "--skip-column-names",
                   "--default-character-set=utf8mb4", "--batch", "--raw"]
    if schema:
        cmd.append(schema)
    if raw:
        return subprocess.check_output(cmd, input=(SESSION + sql).encode(), timeout=40)
    result = subprocess.run(cmd, input=SESSION + sql, text=True, capture_output=True, timeout=40)
    if error is not None:
        check(result.returncode != 0 and f"ERROR {error} " in result.stderr,
              f"Expected SQL error {error}, got {result.stderr[-400:]}")
        return
    check(result.returncode == 0, result.stderr[-500:])
    return result.stdout.splitlines()


def uid(n):
    return f"'018ee763-62c5-7100-8cba-{n:012d}'"


A, B = uid(1), uid(2)
ANSWERS = """'{"score":"6.20","unknown":null,"checked":false,"blank":"","units":"kg"}'"""
DEFINITION = """
INSERT INTO form_definition_version (form_key, edition, language_tag, region, release_no, answer_schema,
    renderer_contract, package_sha256, package_ref, lastUpdateUser)
VALUES ('example','2019','en-CA','ON',1,2,1,UNHEX(SHA2('sample-release',256)),'local-release-1','installer');
"""


def instance(identifier):
    return f"""
    INSERT INTO form_instance (instance_id, definition_id, demographic_no, origin_site, created_by, lastUpdateUser)
        VALUES ({identifier}, 1, 101, 4, 11, 'test');
    """


def revision(n, parent, base, op, actor=11, owner=A, data=ANSWERS, digest=None):
    kind = {"AUTOSAVE": "DRAFT", "DISCARD": "DISCARDED"}.get(op, "PUBLISHED")
    digest = digest or f"UNHEX(SHA2({data},256))"
    return f"""
    INSERT INTO form_revision (instance_id, rev_no, parent_rev, base_rev, operation, revision_kind,
        security_no, provider_no, acting_site, appointment_scope, language_tag,
        snapshot, snapshot_sha256, lastUpdateUser)
    VALUES ({owner}, {n}, {parent}, {base}, '{op}', '{kind}', {actor}, '00{actor}', 4, 0, 'en-CA',
        {data}, {digest}, 'test');
    """


def reserve(n, actor=11):
    return f"""INSERT INTO form_request (security_no, request_id, command_sha256, lastUpdateUser)
        VALUES ({actor},{uid(100+n)},UNHEX(SHA2('sample-command-{n}',256)),'test');"""


def finish(n, op, actor=11):
    return f"""
    INSERT INTO form_event (event_id, instance_id, rev_no, security_no, operation, lastUpdateUser)
        VALUES ({uid(200+n)}, {A}, {n}, {actor}, '{op}', 'test');
    UPDATE form_request SET event_id={uid(200+n)}
        WHERE event_id IS NULL AND security_no={actor} AND request_id={uid(100+n)};
    SELECT ROW_COUNT();
    """


def first_save(shell):
    request = f"""
    START TRANSACTION;
    {reserve(1)}
    {instance(A)}
    {revision(1, "NULL", "NULL", "PUBLISH")}
    UPDATE form_instance SET last_seq=1, chart_rev=1, chart_updated_at=UTC_TIMESTAMP(6)
        WHERE instance_id={A} AND last_seq=0 AND chart_rev IS NULL;
    SELECT ROW_COUNT();
    {finish(1, "PUBLISH")}
    INSERT INTO form_delivery (event_id, destination, retry_at, lastUpdateUser)
        VALUES ({uid(201)},'test-consumer',UTC_TIMESTAMP(6),'test');
    COMMIT;
    """

    def submit():
        try:
            check(query(shell, request) == ["1", "1"], "First save did not update exactly one pointer and receipt")
            return "committed"
        except AssertionError as exc:
            if "ERROR 1062 " not in str(exc):
                raise
            # A new session sees only committed receipts. Application authorization is a separate obligation.
            result = query(shell, f"""
                SELECT e.rev_no FROM form_request r JOIN form_event e ON e.event_id=r.event_id
                JOIN form_instance i ON i.instance_id=e.instance_id
                WHERE i.demographic_no=101 AND r.security_no=11 AND r.request_id={uid(101)}
                  AND r.command_sha256=UNHEX(SHA2('sample-command-1',256));
            """)
            check(result == ["1"], "Receipt failed to resolve")
            return "retry"
    with ThreadPoolExecutor(max_workers=2) as pool:
        check(sorted(pool.map(lambda _: submit(), range(2))) == ["committed", "retry"], "Duplicate first save")
    check(query(shell, f"""
        SELECT COUNT(*) FROM form_request WHERE request_id={uid(101)}
        AND security_no=11 AND command_sha256=UNHEX(SHA2('changed-command',256));
    """) == ["0"], "Mismatched command accepted")


def draft(n, actor):
    return f"""
    START TRANSACTION;
    {reserve(n, actor)}
    SELECT chart_rev FROM form_instance WHERE instance_id={A} FOR UPDATE;
    {revision(n, 1, 1, "AUTOSAVE", actor)}
    INSERT INTO form_draft (instance_id, security_no, provider_no, acting_site, appointment_scope,
                            draft_rev, lastUpdateUser)
        VALUES ({A}, {actor}, '00{actor}', 4, 0, {n}, 'test');
    UPDATE form_instance SET last_seq={n} WHERE instance_id={A} AND last_seq={n-1} AND chart_rev=1;
    SELECT ROW_COUNT();
    {finish(n, "AUTOSAVE", actor)}
    COMMIT;
    """


def publication(shell):
    check(query(shell, draft(2, 11) + draft(3, 12)) == ["1"] * 6, "Private drafts or chart sequence changed")
    result = query(shell, f"""
        START TRANSACTION;
        {reserve(4)}
        SELECT chart_rev FROM form_instance WHERE instance_id={A} FOR UPDATE;
        {revision(4, 2, 1, "PUBLISH")}
        DELETE FROM form_draft WHERE instance_id={A} AND security_no=11 AND provider_no='0011'
            AND acting_site=4 AND appointment_scope=0 AND draft_rev=2;
        SELECT ROW_COUNT();
        UPDATE form_instance SET last_seq=4, chart_rev=4, chart_updated_at=UTC_TIMESTAMP(6)
            WHERE instance_id={A} AND chart_rev=1 AND last_seq=3;
        SELECT ROW_COUNT();
        {finish(4, "PUBLISH")}
        COMMIT;
    """)
    check(result == ["1"] * 4, "Publication lost a pointer")
    stale = query(shell, f"""
        START TRANSACTION;
        SELECT COUNT(*) FROM form_draft d JOIN form_revision r
            ON r.instance_id=d.instance_id AND r.rev_no=d.draft_rev
            JOIN form_instance i ON i.instance_id=d.instance_id
            WHERE d.instance_id={A} AND d.security_no=12 AND d.provider_no='0012'
              AND d.acting_site=4 AND d.appointment_scope=0 AND d.draft_rev=3
              AND r.base_rev <=> i.chart_rev FOR UPDATE;
        UPDATE form_draft SET lastUpdateUser='stale' WHERE instance_id={A} AND security_no=12
            AND provider_no='0012' AND acting_site=4 AND appointment_scope=0 AND draft_rev=2;
        SELECT ROW_COUNT();
        ROLLBACK;
    """)
    check(stale == ["0", "0"], "Stale draft accepted")


def negative_cases(shell):
    # Each expected failure gets an independent connection. An SQL error aborts batch execution.
    rejects = [
        (1062, DEFINITION),
        (1062, reserve(1)),
        (1062, f"INSERT INTO form_delivery SELECT * FROM form_delivery WHERE event_id={uid(201)};"),
        (1451, "DELETE FROM form_definition_version WHERE definition_id=1;"),
        (1452, f"UPDATE form_instance SET chart_rev=3 WHERE instance_id={A};"),
        (1452, f"UPDATE form_draft SET security_no=11 WHERE instance_id={A};"),
        (1452, f"UPDATE form_draft SET appointment_scope=1 WHERE instance_id={A};"),
        (1452, f"UPDATE form_draft SET draft_rev=4 WHERE instance_id={A};"),
        (1452, "START TRANSACTION;" + instance(B) + revision(2, 1, 1, "PUBLISH", owner=B)),
        (1452, revision(5, 4, 3, "PUBLISH")),
        (4025, revision(5, 5, 4, "PUBLISH")),
        (4025, revision(5, 4, 4, "ATTEST")),
        (4025, revision(5, 4, 4, "AMEND")),
        (4025, revision(5, 4, 4, "PUBLISH", data="'[]'")),
        (4025, revision(5, 4, 4, "PUBLISH", data="'{'")),
        (4025, revision(5, 4, 4, "PUBLISH", digest="UNHEX(SHA2('wrong',256))")),
        (1452, "START TRANSACTION;" + reserve(5) + revision(5, 4, 4, "PUBLISH") + finish(5, "WITHDRAW")),
    ]
    for code, stmt in rejects:
        query(shell, stmt, error=code)
    # Representative least-privilege checks. The shared application account must not bypass these in production.
    query(shell, """
        CREATE USER 'fixture_writer'@'localhost';
        GRANT SELECT, INSERT ON native_test.form_revision TO 'fixture_writer'@'localhost';
        GRANT SELECT, INSERT ON native_test.form_event TO 'fixture_writer'@'localhost';
    """)
    query(shell, "DELETE FROM form_event;", user="fixture_writer", error=1142)
    query(shell, "UPDATE form_revision SET rev_no=9;", user="fixture_writer", error=1142)
    return len(rejects) + 2


def verify(shell, schema):
    data = query(shell, f"""
        SELECT COUNT(*) FROM form_instance WHERE instance_id={A} AND last_seq=4 AND chart_rev=4;
        SELECT COUNT(*) FROM form_revision;
        SELECT COUNT(*) FROM form_revision WHERE compat_id BETWEEN 1 AND 2147483647
            AND snapshot_sha256=UNHEX(SHA2(snapshot,256)) AND BINARY snapshot=BINARY {ANSWERS};
        SELECT COUNT(*) FROM form_event;
        SELECT COUNT(*) FROM form_event e JOIN form_revision r
            ON e.instance_id=r.instance_id AND e.rev_no=r.rev_no AND e.security_no=r.security_no
            AND e.operation=r.operation JOIN form_request q ON e.event_id=q.event_id AND e.security_no=q.security_no;
        SELECT COUNT(*) FROM form_request;
        SELECT COUNT(*) FROM form_draft WHERE instance_id={A} AND security_no=12 AND draft_rev=3;
        SELECT COUNT(*) FROM form_delivery WHERE event_id={uid(201)} AND destination='test-consumer';
        SELECT COUNT(*) FROM form_instance WHERE instance_id={B};
    """, schema=schema)
    check(data == ["1", "4", "4", "4", "4", "4", "1", "1", "0"], f"Inconsistent history in {schema}")


def main():
    with database() as shell:
        query(shell, "CREATE DATABASE native_test; CREATE DATABASE recovery;", schema=None)
        query(shell, PROPOSAL)
        query(shell, DEFINITION)
        first_save(shell)
        publication(shell)
        cases = negative_cases(shell)
        verify(shell, "native_test")
        backup = subprocess.check_output(shell + ["mariadb-dump", "--protocol=socket", "-uroot",
                                         "--single-transaction", "--hex-blob", "native_test"], text=True)
        query(shell, backup, schema="recovery")
        verify(shell, "recovery")
        for table in query(shell, "SHOW TABLES;"):
            check(re.fullmatch("form_[a-z_]+", table), "Unexpected table")
            sql = f"SELECT * FROM {table} ORDER BY 1,2;"
            check(query(shell, sql, raw=True) == query(shell, sql, schema="recovery", raw=True),
                  f"Restore mismatch for {table}")
        print("PASS", query(shell, "SELECT VERSION();")[0], "first-save race, two drafts, stale publication,",
              cases, "expected rejections, failed-event rollback, seven-table dump and restore")


if __name__ == "__main__":
    main()
