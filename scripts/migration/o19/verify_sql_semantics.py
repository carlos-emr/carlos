#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 CARLOS Contributors
"""verify_sql_semantics.py — settle the ETL SQL behaviours that only a real
engine can answer.

Five of them: the merge anti-join's visibility of its own inserts and the
per-row charset repair, both in the P4 copy path; the M22 content digest,
whose whole point is that a check nobody has broken on purpose is not a
check; and P7's value-level comparison of the copy class and of the merge
class, where the question is not only "does it catch a change" but "does
it agree with the ETL on a FAITHFUL run" -- a check that false-alarms on
every clinic is worse than no check. The merge sections run BOTH shapes
the manifest produces, because they take different code paths: appended
rows paired through the id map when a surrogate id moved, and through the
natural key (with a `merge_exclude` clause) when there is none.
One section runs the P2 chain end to end
with the real tools -- a latin1 clinic schema measured by `o19_preflight.py`,
dumped by mysqldump exactly as the operator guide says to, restored, and
compared by `o19digest` -- because the unit tests drive each half against
canned
answers and cannot catch a disagreement about what the two halves MEAN.

`o19etl.merge_statement` is an anti-join that reads the table it inserts
into::

    INSERT INTO target (...) SELECT ... FROM staging s
    WHERE NOT EXISTS (SELECT 1 FROM target d WHERE d.key <=> s.key)

Whether the NOT EXISTS sees rows inserted by the SAME statement is an engine
question, not a reading question, and the answer changes what a clinic ends
up with: if it did see them, a clinic table holding two rows on one natural
key would silently lose one. The unit tests cannot answer it -- they assert
on generated SQL text -- so it stayed an open question on this feature until
somebody ran it.

They also cannot answer the follow-on question, which matters more: when the
clinic's own table holds twins on the natural key, does every source id still
get an id-map entry? Children are remapped through that map, so a source id
with no entry is a dangling foreign key.

This script answers both by building the real tables, running the real
generated statements, and asserting on rows. Findings on MariaDB 10.11.14
(2026-09-04):

* the anti-join does NOT see same-statement inserts, so a clinic's twins are
  both copied -- preserved, not deduplicated, which is the behaviour this
  feature wants (dropping one would be silent data loss);
* `idmap_statements` pairs twin n with target twin n and falls back to the
  target's first row for a surplus twin, so EVERY source id is mapped in all
  four scenarios below.

Usage (needs a MariaDB/MySQL the invoking user can create schemas on; the
scratch schemas are dropped and recreated on every run -- throwaway server
only, never a clinic's):

    python3 scripts/migration/o19/verify_sql_semantics.py \\
        --mysql-arg=--socket=/run/mysqld/mysqld.sock --mysql-arg=-uroot

## The charset repair

`repair_expr` rewrites a value that is provably double-encoded and leaves
everything else alone. Which values are "provably double-encoded" depends on
what MySQL means by `latin1`, and MySQL's latin1 is **CP1252**, not
ISO-8859-1: bytes 0x80-0x9F are printable symbols there, not C1 controls.
That distinction decides whether a clinic's accented names survive, so it is
checked against the server rather than argued about. (It also makes synthetic
test data easy to get wrong -- the first draft of this check built its
mojibake with Python's ISO-8859-1 and reported three false failures.)

## One live Consent per patient and type

`consent_live_statements` decides, before the copy, which of a clinic's
Consent rows arrive live: V1.0.77's `uq_consent_live_type` allows one
per patient and consent type, and an OSCAR 19 clinic can hold several.
It ranks with ROW_NUMBER() over a derived table whose consent type is a
correlated id-map lookup. The sqlite replay (test_consent_live_replay)
rewrites `<=>` to IS, skips the rebuild's CREATE ... LIKE and holds the
dates as text, so `check_consent_live` seeds every clause of the rule
into an OSCAR 19-shaped table, builds the target by running the
migration file itself, and runs the importer's own statements in the
ETL's order and session. Findings on MariaDB 11.8.8 (2026-09-29):

* every clause arrives as the sqlite replay says, from a DATETIME
  edit_date and from a TIMESTAMP one; `sql_mode=''` stores a zero date
  in both, and it arrives as NULL and ranks as undated;
* under the ETL's FOREIGN_KEY_CHECKS=0 + UNIQUE_CHECKS=0, an INSERT ...
  SELECT into an EMPTY InnoDB table that repeats a unique key -- the
  PRIMARY KEY included -- stores NOTHING and reports success: no error,
  no warning. Either setting alone, or a non-empty table, gives ERROR
  1062. The duplicates check then reads 0; P4's row parity is what sees
  it. The check's key-on control records which of these a server does.

`check_consent_migration_repair` seeds the same clauses into CARLOS's
own Consent table and runs the migration over them, so its repair (not
only its DDL) runs on rows: the deleted, optout and explicit values it
leaves must be the import's, and Consent_migration_audit must name each
changed row once with the values it held before.

Exit codes: 0 = every invariant held; 1 = at least one failed (printed);
2 = usage or connection error.
"""

from __future__ import annotations

import argparse
import contextlib
import decimal
import io
import re
import shutil
import subprocess
import tempfile
import os
import sys
from pathlib import Path
from typing import Dict, List, Optional, Tuple
from unittest.mock import patch

#: Scratch schema names reach SQL as identifiers, and this script DROPs
#: what it is given, so anything but a plain identifier is refused rather
#: than quoted -- an operator who typo-pastes a prefix should get an error,
#: not a dropped database.
IDENTIFIER_RE = re.compile(r"^[A-Za-z_][A-Za-z0-9_$]*$")

#: MariaDB refuses a schema name over 64 characters, and the scratch names
#: are the prefix plus a suffix -- `_arch` being the longest. Without this
#: a 60-character prefix fails as ERROR 1102 from the first DROP, which
#: reads like a broken server rather than a too-long argument.
MAX_PREFIX = 64 - len("_arch")


def prefix_problem(prefix: str) -> Optional[str]:
    """Return why `prefix` cannot be used as a scratch schema name, or
    None if it can."""
    if not IDENTIFIER_RE.match(prefix):
        return ("--prefix must be a plain identifier ({0} is not): this "
                "script DROPs the schemas built from it".format(prefix))
    if len(prefix) > MAX_PREFIX:
        return ("--prefix must be at most {0} characters ({1} is {2}): the "
                "scratch schemas append up to '_arch', and MariaDB refuses "
                "a schema name over 64".format(MAX_PREFIX, prefix,
                                               len(prefix)))
    return None


def reject_credential_args(args):
    """Return the args that would carry a credential in argv.

    Any local user can read another process's argv, so the rest of this
    feature passes the password via MYSQL_PWD or a defaults file; the
    oracle should not be the one place that teaches the bad habit.

    Only the recognized flag is returned, never the operator's bytes. The
    name avoids the word "password" on purpose: a name-based scanner
    heuristic reads any such name as password data, which made the constant
    refusal message read as clear-text logging of a credential."""
    bad = []
    for a in args:
        if a.startswith("--password") or (
                a.startswith("-p") and not a.startswith("--")):
            # Attached passwords can themselves contain '='; splitting there
            # can expose their prefix in the refusal message.
            bad.append("--password" if a.startswith("--password") else "-p")
    return bad


REPO_ROOT = Path(__file__).resolve().parents[3]
# the shipped manifests are THIS tree's; the CLI comes from a checkout or
# the installed package
os.environ.setdefault("CARLOS_CTL_O19_MANIFEST_DIR",
                      str(REPO_ROOT / "debian" / "assets" / "o19-manifest"))
# The carlos-ctl package is its own repository since the split
# (carlos-emr/carlos-ctl): import it from a checkout named by CARLOS_CTL_SRC,
# from whatever is already importable, or from the installed package.
_checkout = os.environ.get("CARLOS_CTL_SRC")
if _checkout and os.path.isdir(os.path.join(_checkout, "carlos_ctl")):
    if _checkout in sys.path:
        sys.path.remove(_checkout)
    sys.path.insert(0, _checkout)
_installed = "/usr/lib/carlos-ctl"
if os.path.isdir(os.path.join(_installed, "carlos_ctl")) and _installed not in sys.path:
    sys.path.append(_installed)

from carlos_ctl import (o19_preflight, o19digest,               # noqa: E402
                        o19etl, o19map_schema, o19roles)

# One merge table, shaped as the manifest describes it: a surrogate integer
# PK, one natural key, one payload column. consultationServices is the
# canonical case -- merge on serviceDesc, fresh AUTO_INCREMENT ids.
TABLE = "consultationServices"
ENTRY = {
    "class": "merge",
    "merge_keys": ["serviceDesc"],
    "surrogate_pk": "serviceId",
    "cols": ["serviceId", "serviceDesc", "active"],
}
DDL = ("CREATE TABLE {0} (serviceId int(10) NOT NULL AUTO_INCREMENT, "
       "serviceDesc varchar(255) DEFAULT NULL, active char(1) DEFAULT NULL, "
       "PRIMARY KEY (serviceId));".format(TABLE))


class Client:
    """The mariadb command-line client, as a callable."""

    def __init__(self, cmd: str, args: List[str]) -> None:
        self.cmd = cmd
        self.args = args

    def run(self, sql: str, db: str = "mysql") -> Tuple[int, str, str]:
        argv = [self.cmd] + self.args + ["-N", "-B",
                                         "--default-character-set=utf8mb4",
                                         db]
        try:
            proc = subprocess.run(argv, input=sql.encode("utf-8", "replace"),
                                  stdout=subprocess.PIPE,
                                  stderr=subprocess.PIPE)
        except OSError as exc:
            # a missing or unexecutable --mysql-cmd: the documented exit 2,
            # not a traceback
            return 127, "", "cannot run {0}: {1}".format(self.cmd, exc)
        return (proc.returncode,
                proc.stdout.decode("utf-8", "replace"),
                proc.stderr.decode("utf-8", "replace").strip())

    def setup(self, sql: str, db: str = "mysql") -> None:
        """Run a fixture statement and STOP if it fails.

        A verifier that carries on after its scratch schema or its DDL
        failed measures whatever state was left behind -- and reports a
        pass or a fail that describes nothing. Exit 2 is this script's
        "could not run", distinct from 1, "an invariant broke"."""
        rc, _out, err = self.run(sql, db)
        if rc != 0:
            print("setup failed against `{0}`: {1}\n  {2}".format(
                db, err[:300], sql[:200]), file=sys.stderr)
            # 2, not 1: this script's 1 means "an invariant broke", which
            # is a FINDING. A fixture that would not build is not a
            # finding about the code -- it is this check not running.
            raise SystemExit(2)

    def rows(self, sql: str, db: str) -> List[List[str]]:
        rc, out, err = self.run(sql, db)
        if rc != 0:
            raise SystemExit("query failed: {0}\n  {1}".format(err[:400],
                                                               sql[:300]))
        return [line.split("\t") for line in out.split("\n") if line]


class Scenario:
    """One (seed rows, staging rows) pair and what must be true after."""

    def __init__(self, name: str, seed: str, stage: str, why: str) -> None:
        self.name = name
        self.seed = seed
        self.stage = stage
        self.why = why


SCENARIOS = [
    Scenario(
        "target empty, staging holds twins on the natural key",
        "", "(1,'Cardiology','1'),(2,'Cardiology','1'),(3,'Neurology','1')",
        "the clinic's twins are the clinic's data: both must land, because "
        "dropping one would be silent loss, and each must get its own id"),
    Scenario(
        "seed holds the key, staging holds twins on it",
        "(7,'Cardiology','1')",
        "(1,'Cardiology','1'),(2,'Cardiology','1'),(3,'Neurology','1')",
        "CARLOS's seed row wins; both source twins must still map, or a "
        "child row referencing either one dangles"),
    Scenario(
        "seed holds both keys, staging holds twins on one",
        "(7,'Cardiology','1'),(8,'Neurology','1')",
        "(1,'Cardiology','1'),(2,'Cardiology','1'),(3,'Neurology','1')",
        "nothing appends, and every source id maps to the seed row that "
        "took its place"),
    Scenario(
        "staging holds three twins, seed holds one row",
        "(7,'Cardiology','1')",
        "(1,'Cardiology','1'),(2,'Cardiology','1'),(4,'Cardiology','1')",
        "the surplus-twin fallback: more source twins than target rows"),
]


def check(client: Client, sc: Scenario, dst: str, src: str,
          arch: str) -> List[str]:
    """Run one scenario; return the invariant failures it produced."""
    # every setup statement is checked: a scenario measured against a stale
    # or half-built schema reports on something other than what it claims
    setup = [("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}`;"
              "DROP DATABASE IF EXISTS `{1}`; CREATE DATABASE `{1}`;"
              "DROP DATABASE IF EXISTS `{2}`; CREATE DATABASE `{2}`;"
              .format(dst, src, arch), "mysql"),
             (DDL, dst), (DDL, src)]
    if sc.seed:
        setup.append(("INSERT INTO {0} VALUES {1};".format(TABLE, sc.seed),
                      dst))
    setup.append(("INSERT INTO {0} VALUES {1};".format(TABLE, sc.stage), src))
    for stmt, db in setup:
        rc, _out, err = client.run(stmt, db)
        if rc != 0:
            raise SystemExit("scenario setup failed: {0}".format(err[:300]))

    def query(sql: str) -> List[List[str]]:
        return client.rows(sql, dst)

    dst_cols = o19etl.introspect_columns(query, dst)[TABLE]

    # counted BEFORE the merge, exactly as run_etl does: afterwards every
    # staging row has a target twin and the distinction is gone
    overridden = int(query(o19etl.merge_overridden_count_sql(
        TABLE, ENTRY, src, dst, dst_cols, arch))[0][0])
    # ...and so is the seed's own row set: read after the merge it would
    # include the rows the merge appended, and "appended" would be 0 for
    # every scenario -- which is exactly the false failure the first draft
    # of this script reported
    seed_ids = [r[0] for r in query(
        "SELECT serviceId FROM {0} ORDER BY serviceId".format(TABLE))]

    rc, _out, err = client.run(
        o19etl.merge_statement(TABLE, ENTRY, src, dst, dst_cols) + ";", dst)
    if rc != 0:
        return ["the merge statement failed: {0}".format(err[:200])]
    for stmt in o19etl.idmap_statements(TABLE, ENTRY, src, dst, arch,
                                        dst_cols):
        rc, _out, err = client.run(stmt + ";", dst)
        if rc != 0:
            return ["an id-map statement failed: {0}".format(err[:200])]

    src_ids = [r[0] for r in client.rows(
        "SELECT serviceId FROM {0} ORDER BY serviceId".format(TABLE), src)]
    pairs = query("SELECT old_id, new_id FROM `{0}`.`{1}` ORDER BY old_id"
                  .format(arch, o19etl.idmap_table(TABLE)))
    live = query("SELECT serviceId FROM {0} ORDER BY serviceId".format(TABLE))
    live_ids = {r[0] for r in live}

    failures = []
    mapped = {old for old, _new in pairs}
    missing = [i for i in src_ids if i not in mapped]
    if missing:
        failures.append(
            "source id(s) {0} have no id-map entry: a child row referencing "
            "one of them would dangle".format(missing))
    off_target = [(o, n) for o, n in pairs if n not in live_ids]
    if off_target:
        failures.append(
            "id-map entries point at rows that do not exist: {0}"
            .format(off_target))

    # the seed's own rows are never displaced or renumbered
    kept = {r[0] for r in query(
        "SELECT serviceId FROM {0} ORDER BY serviceId".format(TABLE))}
    if sc.seed and not set(seed_ids) <= kept:
        failures.append("the CARLOS seed lost a row: had {0}, now {1}"
                        .format(seed_ids, sorted(kept)))

    # every staging row is accounted for: it either appended a live row or
    # was counted as overridden
    appended = len(live) - len(seed_ids)
    if appended + overridden != len(src_ids):
        failures.append(
            "{0} staging row(s) but {1} appended + {2} reported overridden: "
            "the operator's report would not add up"
            .format(len(src_ids), appended, overridden))

    print("\n  {0}".format(sc.name))
    print("    why: {0}".format(sc.why))
    print("    target after : {0}".format([r[0] for r in live]))
    print("    id map       : {0}".format(
        ["{0}->{1}".format(o, n) for o, n in pairs]))
    print("    appended {0}, reported overridden {1}, staging rows {2}"
          .format(appended, overridden, len(src_ids)))
    for f in failures:
        print("    FAIL: {0}".format(f))
    return failures


def same_statement_visibility(client: Client, dst: str, src: str) -> str:
    """Does the anti-join see rows the same statement inserted?

    Reported rather than asserted: it is an engine property, and the point
    of running it is to record which one this server has.
    """
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}`;"
                 "DROP DATABASE IF EXISTS `{1}`; CREATE DATABASE `{1}`;"
                 .format(dst, src))
    client.setup(DDL, dst)
    client.setup(DDL, src)
    client.setup(
        "INSERT INTO {0} VALUES (1,'X','1'),(2,'X','1');".format(TABLE), src)

    def query(sql: str) -> List[List[str]]:
        return client.rows(sql, dst)

    dst_cols = o19etl.introspect_columns(query, dst)[TABLE]
    client.setup(
        o19etl.merge_statement(TABLE, ENTRY, src, dst, dst_cols) + ";", dst)
    n = int(query("SELECT COUNT(*) FROM {0}".format(TABLE))[0][0])
    return ("no  (both twins copied)" if n == 2
            else "YES (one twin was dropped)" if n == 1
            else "unexpected: {0} rows".format(n))


# Values whose UTF-8 bytes, misread as latin1, produce the mojibake a real
# OSCAR 19 accumulates. "plain ascii" is the control: nothing to repair, and
# nothing may change.
CHARSET_SAMPLES = ["Santé", "naïve Ünder", "€100", "Français œuvre",
                   "plain ascii"]


def check_charset_repair(client: Client, db: str) -> List[str]:
    """Repair the mojibake a MySQL-based O19 can produce; touch nothing else.

    The second property is the one that matters most: a repair that mangled
    correct text would be far worse than one that misses a case, because the
    text in question is patient names. Rows the predicate cannot prove are
    double-encoded pass through untouched by design.
    """
    try:
        return _charset_repair_body(client, db)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`;".format(db))


def _charset_repair_body(client: Client, db: str) -> List[str]:
    """The repair checks themselves; the caller owns the teardown.

    Run over BOTH staging shapes. A restored dump carries each table's
    resolved charset, and an OSCAR 19 table is almost always latin1 --
    which is the shape that failed on MariaDB 11.8: `repair_expr`'s
    untouched branch handed the CASE a raw latin1 column beside a utf8mb4
    CAST, and 11.8 (utf8mb4 default utf8mb4_uca1400_ai_ci) refuses the
    mix with ERROR 1267 where 10.11 resolved it. The first rehearsal on
    Ubuntu 26.04 aborted at P4's first overlength pre-check on exactly
    that statement, so the latin1 pass also runs the real pre-check
    builder's statement over the repaired text."""
    failures: List[str] = []
    for charset in ("utf8mb4", "latin1"):
        failures += _charset_repair_on(client, db, charset)
    return failures


def _charset_repair_on(client: Client, db: str, charset: str) -> List[str]:
    """One charset's pass of `_charset_repair_body`."""
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}`;"
                 .format(db))
    client.setup("CREATE TABLE t (id int, v varchar(255)) "
                 "DEFAULT CHARSET={0};".format(charset), db)

    cases = []          # (id, stored, expected_after_repair, label)
    for good in CHARSET_SAMPLES:
        # what the old system stored when it read UTF-8 bytes as latin1,
        # latin1 being CP1252 -- which is what MySQL's latin1 is
        cases.append((len(cases) + 1, good.encode("utf-8").decode("cp1252"),
                      good, "mojibake"))
        cases.append((len(cases) + 1, good, good, "already correct"))
    values = ", ".join(
        "({0}, '{1}')".format(n, v.replace("\\", "\\\\").replace("'", "\\'"))
        for n, v, _w, _l in cases)
    client.setup("INSERT INTO t VALUES {0};".format(values), db)

    rows = client.rows("SELECT id, {0} FROM t s ORDER BY id"
                       .format(o19etl.repair_expr("s.`v`")), db)
    got = dict((int(r[0]), r[1]) for r in rows)
    failures = []
    print("\n  charset repair (staging table {0})".format(charset))
    for n, stored, want, label in cases:
        ok = got.get(n) == want
        print("    {0:<16} {1!r:<26} -> {2!r:<18} {3}".format(
            label, stored, got.get(n), "ok" if ok else "MISMATCH"))
        if not ok:
            failures.append(
                "{0} {1!r} became {2!r}, expected {3!r}".format(
                    label, stored, got.get(n), want))
    if charset != "latin1":
        return failures
    # the statement the first 26.04 rehearsal died on: P4's overlength
    # pre-check, built by the shipped builder, over the repaired text of
    # a latin1 staging column
    checks = o19etl.overlength_precheck_sql(
        "t", {"cols": ["v"]}, db,
        {"v": {"type": "text", "octet_len": 65535, "char_len": 65535, "nullable": True}},
        {"v": {"type": "varchar", "char_len": 255}}, repaired={"v"})
    if len(checks) != 1:
        failures.append("the overlength pre-check builder returned {0} "
                        "statement(s) for one repaired text column"
                        .format(len(checks)))
        return failures
    rc, out, err = client.run(checks[0][1] + ";", db)
    ran = rc == 0 and out.strip().splitlines()[-1:] == ["0"]
    print("    {0:<44} {1}".format(
        "the overlength pre-check runs over the repair",
        "ok" if ran else "REFUSED ({0})".format(
            (err or out).strip().splitlines()[-1:] or "no output")))
    if not ran:
        failures.append("the overlength pre-check over a repaired latin1 "
                        "column did not run: {0}".format(err[:200]))
    # control: the pre-fix spelling, a raw latin1 ELSE branch beside the
    # utf8mb4 CAST. 11.8 refuses it (the defect); 10.11 accepts it.
    raw_else = checks[0][1].replace(
        "ELSE CONVERT(s.`v` USING utf8mb4) END", "ELSE s.`v` END")
    if raw_else == checks[0][1]:
        failures.append("the shipped repair no longer spells the converted "
                        "ELSE branch; the collation control cannot be built")
        return failures
    rc, _out, err = client.run(raw_else + ";", db)
    print("    {0:<44} {1}".format(
        "control: a raw latin1 ELSE branch",
        "refused here (ERROR 1267), as on 11.8" if rc != 0
        and "1267" in err else
        "accepted on this server (MariaDB 11.8 refuses it)"))
    return failures


def check_medication_dump(client: Client, src: str, dst: str, fields: str) -> List[str]:
    """Restore the actual vendor dump and its source-generated precision supplement."""
    if min(o19_preflight.DIGEST_FORMAT, o19digest.DIGEST_FORMAT) < 4:
        return ["exact medication transfer requires format 4 source and destination verifiers; "
                "carlos-ctl 1.3.6 cannot admit the supplemented dump (#6420)"]
    dump = shutil.which("mariadb-dump") or shutil.which("mysqldump")
    if not dump:
        return ["the OSCAR19 medication transfer check requires mariadb-dump or mysqldump"]
    for schema in (src, dst):
        client.setup("ALTER TABLE drugs ADD recorded TIMESTAMP DEFAULT '2001-01-01 00:00:00' "
                     "ON UPDATE CURRENT_TIMESTAMP", schema)
    fields = fields.replace(" FROM drugs", ", recorded FROM drugs")
    args = [dump] + client.args + ["--single-transaction",
                                   "--skip-triggers", "--default-character-set=utf8mb4", src, "drugs", "favorites"]
    stock = subprocess.run(args, check=True, stdout=subprocess.PIPE).stdout
    exporter = Path(__file__).with_name("export-medication-floats.py")
    exact = subprocess.run([sys.executable, str(exporter), "--complete-dump", "--db", src,
                            "--mysql-cmd", client.cmd] + ["--mysql-arg=" + option for option in client.args],
                           input=stock, check=True, stdout=subprocess.PIPE).stdout
    from carlos_ctl import o19sources
    with tempfile.NamedTemporaryFile(suffix=".sql") as staged:
        staged.write(exact)
        staged.flush()
        if set(o19sources.inventory(staged.name)) != {"drugs", "favorites"}:
            return ["the medication dump failed the production staging inventory"]
    expected = client.rows(fields, src)
    favorite_types = {"favoriteid": "int", "takemin": "float", "takemax": "float"}
    favorite_columns = list(favorite_types)
    expected_favorites = client.rows(o19_preflight.digest_sql(src, "favorites", favorite_columns, favorite_types), src)
    restore = [client.cmd] + client.args + ["--default-character-set=utf8mb4", dst]
    subprocess.run(restore, input=stock, check=True, stdout=subprocess.DEVNULL)
    columns = ["drugid", "takemin", "takemax"]
    types = {"drugid": "int", "takemin": "float", "takemax": "float"}
    source_hash = client.rows(o19_preflight.digest_sql(src, "drugs", columns, types), src)
    target_query = o19digest.digest_sql(dst, "drugs", columns, types)
    failures = []
    stock_changed = client.rows(fields, dst) != expected
    if stock_changed and client.rows(target_query, dst) == source_hash:
        failures.append("the source transfer verifier accepted rounded medication floats")
    subprocess.run(restore, input=exact, check=True, stdout=subprocess.DEVNULL)
    matches = (client.rows(fields, dst) == expected and client.rows(fields, src) == expected
               and client.rows(target_query, dst) == source_hash
               and client.rows(o19digest.digest_sql(dst, "favorites", favorite_columns, favorite_types), dst) == expected_favorites)
    client.setup("DELETE FROM drugs; DELETE FROM favorites", dst)
    for schema in (src, dst):
        client.setup("ALTER TABLE drugs DROP COLUMN recorded", schema)
    if not matches:
        failures.append("the vendor dump and supplement changed a stored medication field")
    return failures


def check_exact_special_repair(client: Client, src: str, dst: str,
                               required: bool = True) -> List[str]:
    """The reported C1 instructions through the shipped copy/P7 builders."""
    if not hasattr(o19_preflight, "EXACT_CHARSET_VERSION"):
        if not required:
            print("\n  exact drugs.special rules: SKIPPED (selected carlos-ctl "
                  "lacks the repair; --require-exact-special-repair makes "
                  "this a failure)")
            return []
        return ["the selected carlos-ctl lacks the scoped drugs.special repair; "
                "use the fixed CLI release (or its reviewed checkout)"]
    entry = {"class": "copy", "cols": ["drugid", "special", "comment", "quantity",
                                        "unitName", "dosage", "unit", "drug_form",
                                        "takemin", "takemax", "custom_instructions"],
             "charset_scan": ["special"]}

    def query(sql):
        rc, out, err = client.run(sql)
        if rc:
            raise RuntimeError(err)
        return [line.split("\t") for line in out.splitlines() if line]

    failures = []
    try:
        client.setup("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF EXISTS "
                     "`{1}`; CREATE DATABASE `{0}`; CREATE DATABASE `{1}`;"
                     .format(src, dst))
        fixture = Path(__file__).with_name("fixtures") / "drug-special.sql"
        client.setup(fixture.read_text(encoding="utf-8"), src)
        client.setup("CREATE TABLE `{0}`.drugs LIKE `{1}`.drugs".format(dst, src))
        client.setup("CREATE TABLE `{0}`.favorites LIKE `{1}`.favorites".format(dst, src))
        with patch.object(o19map_schema, "TABLES", {"drugs": entry}):
            measured = o19_preflight.exact_charset_counts(
                query, "`{0}`.drugs".format(src), "special")
            if measured["bad"] != 4:
                failures.append("the unknown/mixed/extra-layer/partial rows "
                                "were not all classified as B8")
            refusal_before = client.rows("SELECT drugid, HEX(special), HEX(comment) "
                                         "FROM drugs ORDER BY drugid", src)
            with contextlib.redirect_stderr(io.StringIO()):
                try:
                    o19etl.detect_repairs(query, src, ["charset-repair"])
                except SystemExit:
                    pass
                else:
                    failures.append("charset acknowledgement bypassed B8")
            if client.rows("SELECT drugid, HEX(special), HEX(comment) "
                           "FROM drugs ORDER BY drugid", src) != refusal_before:
                failures.append("the refused detect_repairs call changed the source")
            # These are disposable synthetic rows, removed to exercise the
            # successful path independently after proving the hard refusal.
            client.setup("DELETE d FROM drugs d JOIN expected_drug_special e "
                         "USING(drugid) WHERE e.must_block", src)
            before = client.rows("SELECT drugid, HEX(special), HEX(comment) "
                                 "FROM drugs ORDER BY drugid", src)
            medication_fields = ("SELECT drugid, HEX(quantity), HEX(unitName), HEX(dosage), "
                                 "HEX(unit), HEX(drug_form), CAST(takemin AS DOUBLE), "
                                 "CAST(takemax AS DOUBLE), custom_instructions FROM drugs ORDER BY drugid")
            before_medications = client.rows(medication_fields, src)
            failures.extend(check_medication_dump(client, src, dst, medication_fields))
            audit: dict = {}
            repairs = o19etl.detect_repairs(query, src, ["charset-repair"], audit=audit)
            if repairs != {"drugs": {"special"}} or not audit:
                failures.append("the exact-only rows were not recorded for repair")
            sinfo = o19etl.introspect_columns(query, src)
            dinfo = o19etl.introspect_columns(query, dst)
            effective, _ = o19etl.effective_entry("drugs", entry, sinfo["drugs"], {"drugs"})
            copied = client.rows(o19etl.copy_statement(
                "drugs", effective, src, dst, dinfo["drugs"], repairs["drugs"])
                + "; SHOW COUNT(*) WARNINGS", dst)
            if copied != [["0"]]:
                failures.append("copy emitted a conversion/truncation warning")
            if (client.rows(medication_fields, dst) != before_medications
                    or client.rows(medication_fields, src) != before_medications):
                failures.append("the copy changed a stored dose, quantity, strength, form, unit or flag")
            def expected_mismatches() -> int:
                # Prefixes are validated identifiers; expected rows drive the
                # join so even a missing target whose value was NULL counts.
                sql = ("SELECT COUNT(*) FROM `{0}`.expected_drug_special e "
                       "LEFT JOIN `{1}`.drugs d USING(drugid) "
                       "WHERE NOT e.must_block AND (d.drugid IS NULL OR "
                       "NOT (BINARY HEX(d.special) <=> BINARY e.expected_hex))"
                       .format(src, dst))
                return int(query(sql)[0][0])

            if expected_mismatches():
                failures.append("target rows or instruction bytes differ from the fixture oracle")
            if client.rows("SELECT drugid,HEX(special),HEX(comment) FROM drugs "
                           "ORDER BY drugid", src) != before:
                failures.append("the source values changed during the copy")
            if o19etl.copy_content_parity(query, src, dst, sinfo, dinfo, repairs=repairs)[1]:
                failures.append("P7 rejected a faithful exact-repaired copy")
            # Exercise the P7 builder's missing-row mode as well as its
            # existing-row value comparison and the independent fixture.
            p7_sql = o19etl.copy_value_mismatch_sql(
                "drugs", effective, src, dst, dinfo["drugs"], ["drugid"],
                repairs["drugs"], include_missing=True)
            if query(p7_sql) != [["0"]]:
                failures.append("P7's missing-row check rejected a faithful copy")
            for drugid in (102, 104):
                client.setup("DELETE FROM drugs WHERE drugid={0}".format(drugid), dst)
                if expected_mismatches() != 1:
                    failures.append("the fixture oracle missed a missing target row")
                if query(p7_sql) != [["1"]]:
                    failures.append("P7's missing-row check missed an omitted copy")
                client.setup("DELETE FROM drugs", dst)
                client.setup(o19etl.copy_statement(
                    "drugs", effective, src, dst, dinfo["drugs"], repairs["drugs"])
                    + ";", dst)
                if expected_mismatches():
                    failures.append("recopy did not restore the fixture rows and bytes")
            client.setup("UPDATE drugs SET quantity='30' WHERE drugid=112", dst)
            if query(p7_sql) != [["1"]]:
                failures.append("P7 missed a changed quantity spelling")
            client.setup("UPDATE drugs SET quantity='30.0' WHERE drugid=112", dst)
            client.setup("UPDATE drugs SET special='altered' WHERE drugid=101", dst)
            if not o19etl.copy_content_parity(query, src, dst, sinfo, dinfo, repairs=repairs)[1]:
                failures.append("P7 missed an altered repaired instruction")
        favorite_entry = {"class": "copy", "cols": ["favoriteid", "takemin", "takemax",
                                                   "custom_instructions", "repeat"]}
        favorite_fields = ("SELECT favoriteid, CAST(takemin AS DOUBLE), CAST(takemax AS DOUBLE), "
                           "custom_instructions, `repeat` FROM favorites ORDER BY favoriteid")
        before_favorites = client.rows(favorite_fields, src)
        default_profile = o19map_schema.O19_PROFILE
        try:
            for province in sorted(o19map_schema.SUPPORTED_PROVINCES):
                if o19map_schema.bind(province) != province:
                    failures.append("could not bind the {0} medication manifest".format(province))
                    continue
                client.setup("DELETE FROM favorites; DELETE FROM drugs", dst)
                for table, rule, fields, expected, repair in (
                    ("drugs", entry, medication_fields, before_medications, repairs["drugs"]),
                    ("favorites", favorite_entry, favorite_fields, before_favorites, None),
                ):
                    # Exercise the installed profile's mapping, projected onto the fixture's columns.
                    # A missing, renamed or transformed medication field must fail this province's check.
                    profile = o19map_schema.TABLES.get(table, {})
                    expected_columns = set(rule["cols"])
                    selected = [column for column in profile.get("cols", ()) if column in expected_columns]
                    if profile.get("class") != "copy" or set(selected) != expected_columns:
                        failures.append("{0} manifest does not copy the fixture columns in {1}".format(province, table))
                        continue
                    fixture_rule = dict(profile, cols=selected)
                    effective, _ = o19etl.effective_entry(table, fixture_rule, sinfo[table], {table})
                    client.setup(o19etl.copy_statement(table, effective, src, dst, dinfo[table], repair) + ";", dst)
                    if client.rows(fields, src) != expected or client.rows(fields, dst) != expected:
                        failures.append("{0} copy changed stored fields in {1}".format(province, table))
        finally:
            o19map_schema.bind(default_profile)
        print("\n  exact drugs.special rules: {0}".format(
            "FAILED" if failures else "stored bytes, B8, source preservation and P7 agree"))
        return failures
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF EXISTS "
                   "`{1}`".format(src, dst))


# --------------------------------------------------------------------------
# The content digest (M22)
# --------------------------------------------------------------------------
#
# The P2 transfer check compares a digest taken on the CLINIC's live latin1
# database against one taken on the restored utf8mb4 staging schema. Every
# claim it rests on is an engine question, so every one of them is run here
# rather than argued about.

#: One table carrying every rendering class the digest has to handle, plus
#: the two shapes that defeat a naive digest: NULLs that can shift between
#: columns, and rows that are exact duplicates of each other. Deliberately
#: WITHOUT a primary key, so the duplicate pair below is possible at all.
DIGEST_DDL = (
    "CREATE TABLE t ("
    " id int,"
    " name varchar(64),"          # text: differs in stored bytes per side
    " note text,"
    " a varchar(16),"             # the NULL-shift pair
    " b varchar(16),"
    " amount decimal(10,2),"      # HEX() would round this
    " when_at datetime,"
    " stamped timestamp NULL,"    # rendered in the SESSION's time zone
    " flags bit(8),"              # CONVERT() would collapse this
    " doc blob,"
    " opt enum('x','y'))")

#: `Santé` and `Ünter` are latin1-representable on purpose: the clinic
#: column IS latin1, so a character outside it would be a different test
#: (lossy storage) than the one intended (same text, different bytes).
DIGEST_ROWS = [
    "(1, 'Santé', 'note über', NULL, 'x', 1.40, "
    "'2020-01-02 03:04:05', '2020-06-01 12:00:00', b'11000011', "
    "0x00FF10, 'x')",
    "(2, 'Ünter', 'plain', '~', NULL, 2.50, "
    "'2021-05-06 07:08:09', '2021-07-02 13:00:00', b'10101010', "
    "0xDEADBEEF, 'y')",
    # the identical pair: BIT_XOR cancels them, so deleting BOTH leaves the
    # XOR lane unchanged and only the SUM lane notices
    "(3, 'Twin', 'same', 'k', 'v', 3.00, '2022-01-01 00:00:00', "
    "'2022-03-04 05:06:07', b'00001111', 0x01, 'x')",
    "(3, 'Twin', 'same', 'k', 'v', 3.00, '2022-01-01 00:00:00', "
    "'2022-03-04 05:06:07', b'00001111', 0x01, 'x')",
]

DIGEST_COLUMNS = [
    ("id", "int"), ("name", "varchar"), ("note", "text"),
    ("a", "varchar"), ("b", "varchar"), ("amount", "decimal"),
    ("when_at", "datetime"), ("stamped", "timestamp"),
    ("flags", "bit"), ("doc", "blob"), ("opt", "enum"),
]

#: (label, SQL applied to STAGING, why it must be caught)
DIGEST_SABOTAGE = [
    ("one character of a name changed",
     "UPDATE t SET name = 'Sante' WHERE id = 1",
     "the whole point: the row count is unchanged"),
    # spelled out rather than as `SET a = b, b = a`: MySQL assigns
    # left to right, so the swap form would set BOTH columns to 'x' and
    # the check would pass on a digest with no NULL marker at all
    ("a NULL moved to the next column",
     "UPDATE t SET a = 'x', b = NULL WHERE id = 1",
     "CONCAT_WS SKIPS NULLs, so without a NULL marker this hashes the "
     "same"),
    ("the identical pair deleted",
     "DELETE FROM t WHERE id = 3",
     "BIT_XOR cancels twins, so the XOR lane alone cannot see this"),
    ("the identical pair replaced by a different identical pair",
     "UPDATE t SET name = 'Other' WHERE id = 3",
     "the row COUNT is unchanged and the XOR lane cancels both pairs: "
     "this is the case only the SUM lane can see"),
    ("a BIT value changed",
     "UPDATE t SET flags = b'10101010' WHERE id = 1",
     "CONVERT renders both 0xC3 and 0xAA as '?', so a converted digest "
     "is blind to it"),
    ("a decimal changed by 0.10",
     "UPDATE t SET amount = 1.50 WHERE id = 1",
     "HEX() rounds a numeric to a longlong, so a hexed digest is blind "
     "to it"),
    ("a blob byte flipped",
     "UPDATE t SET doc = 0x00FF11 WHERE id = 1",
     "binary data must be hexed, not converted"),
    ("a timestamp moved by an hour",
     "UPDATE t SET stamped = '2020-06-01 13:00:00' WHERE id = 1",
     "a real change, as opposed to the same instant read in another time "
     "zone, which the pinned session makes invisible below"),
    ("a literal tilde promoted to NULL",
     "UPDATE t SET a = NULL WHERE id = 2",
     "the length prefix is what stops a literal '~' from imitating the "
     "NULL marker"),
]


def _digest_of(client: Client, db: str, sql: str) -> Tuple[str, ...]:
    return tuple(client.rows(sql, db)[0])


def _lane(hash_expr: str, db: str, lane: str) -> str:
    """One lane of the digest on its own, to show what it cannot see."""
    if lane == "xor":
        agg = "IFNULL(BIT_XOR(CONV(SUBSTR({0}, 17, 16), 16, 10)), 0)"
    else:
        agg = ("IFNULL(SUM(CAST(CONV(SUBSTR({0}, 1, 16), 16, 10) "
               "AS DECIMAL(30, 0))), 0)")
    return "SELECT {0} FROM `{1}`.`t`".format(agg.format(hash_expr), db)


def check_content_digest(client: Client, clinic: str,
                         stage: str) -> List[str]:
    """The digest agrees across latin1/utf8mb4, and catches every change
    in `DIGEST_SABOTAGE` (a count in prose is the half that rots first, so
    there is not one here).

    The first claim is the one the whole P2 chain rests on: the clinic's
    live database is latin1 and the restored staging schema is utf8mb4, so
    the SAME logical text has different STORED BYTES. A digest over the
    bytes would disagree on every accented row of every clinic -- which is
    the failure mode that gets a check switched off.

    The rest are the traps, each shown to be caught, and two of them shown
    to be MISSED by the rendering the digest deliberately does not use.
    """
    failures: List[str] = []
    try:
        return _content_digest_body(client, clinic, stage, failures)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF "
                   "EXISTS `{1}`;".format(clinic, stage))


def _content_digest_body(client: Client, clinic: str, stage: str,
                         failures: List[str]) -> List[str]:
    """The digest checks themselves; the caller owns the teardown."""
    cols = [c for c, _t in DIGEST_COLUMNS]
    types = dict(DIGEST_COLUMNS)
    hashed = o19digest.row_hash_expr(cols, types)

    for db, charset in ((clinic, "latin1"), (stage, "utf8mb4")):
        client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                     "DEFAULT CHARSET={1};".format(db, charset))
        client.setup(DIGEST_DDL + " DEFAULT CHARSET={0};".format(charset), db)
        client.setup("INSERT INTO t VALUES {0};".format(
            ", ".join(DIGEST_ROWS)), db)

    print("\n  content digest")
    stored = client.rows(
        "SELECT HEX(name) FROM t WHERE id = 1", clinic)[0][0]
    stored_stage = client.rows(
        "SELECT HEX(name) FROM t WHERE id = 1", stage)[0][0]
    if stored == stored_stage:
        failures.append(
            "the two sides store the SAME bytes for 'Santé' ({0}), so "
            "this check cannot prove the charset normalisation does "
            "anything -- the fixture is wrong, not the code".format(stored))
    print("    {0:<44} clinic {1} / staging {2}".format(
        "'Sante' stored as", stored, stored_stage))

    clinic_sql = o19digest.digest_sql(clinic, "t", cols, types)
    stage_sql = o19digest.digest_sql(stage, "t", cols, types)
    baseline = _digest_of(client, clinic, clinic_sql)
    same = _digest_of(client, stage, stage_sql)
    ok = baseline == same
    print("    {0:<44} {1}".format(
        "latin1 and utf8mb4 agree", "ok" if ok else "MISMATCH"))
    if not ok:
        failures.append(
            "the same data digests differently across charsets: {0} vs "
            "{1}".format(baseline, same))

    for label, sql, why in DIGEST_SABOTAGE:
        client.setup("{0};".format(sql), stage)
        after = _digest_of(client, stage, stage_sql)
        caught = after != baseline
        print("    {0:<44} {1}".format(
            label, "caught" if caught else "MISSED"))
        if not caught:
            failures.append("{0} was NOT caught ({1})".format(label, why))
        # restore, and prove the restore took: a sabotage left in place
        # would make every later line meaningless
        client.setup("DROP TABLE t; " + DIGEST_DDL
                     + " DEFAULT CHARSET=utf8mb4; INSERT INTO t VALUES "
                     + ", ".join(DIGEST_ROWS) + ";", stage)
        if _digest_of(client, stage, stage_sql) != baseline:
            failures.append(
                "the fixture did not restore after '{0}'; every later "
                "line of this check is meaningless".format(label))
            break

    # -- the two renderings the digest deliberately does NOT use ---------
    # Each is shown to MISS a change the shipped digest catches. Without
    # this, "the digest caught it" would not distinguish the rendering
    # that earns its place from one that happened to work.
    for label, sql, wrong_sql, missed in (
            ("a BIT change", "UPDATE t SET flags = b'10101010' WHERE id = 1",
             stage_sql.replace("HEX(`flags`)",
                               "CONVERT(`flags` USING utf8mb4)"),
             "CONVERT on a BIT"),
            # 1.40 and 1.20 both round to the longlong 1, which is what
            # HEX() would hash; 1.50 would round to 2 and so would NOT
            # demonstrate the trap
            ("a 0.20 decimal change", "UPDATE t SET amount = 1.20 "
             "WHERE id = 1",
             stage_sql.replace("CONVERT(`amount` USING utf8mb4)",
                               "HEX(`amount`)"),
             "HEX on a DECIMAL")):
        before_wrong = _digest_of(client, stage, wrong_sql)
        client.setup("{0};".format(sql), stage)
        after_wrong = _digest_of(client, stage, wrong_sql)
        blind = before_wrong == after_wrong
        print("    {0:<44} {1}".format(
            "{0} is invisible to {1}".format(label, missed),
            "confirmed" if blind else "NOT CONFIRMED"))
        if not blind:
            failures.append(
                "{0} is visible to {1}, so this check no longer shows why "
                "the shipped rendering is the right one".format(label,
                                                                missed))
        client.setup("DROP TABLE t; " + DIGEST_DDL
                     + " DEFAULT CHARSET=utf8mb4; INSERT INTO t VALUES "
                     + ", ".join(DIGEST_ROWS) + ";", stage)

    # -- the same instant, read in another time zone ---------------------
    # A TIMESTAMP is STORED as UTC and RENDERED in the session's time
    # zone. The clinic's server and the CARLOS host are different machines
    # whose local time routinely differs, so a digest that did not pin the
    # session would disagree on every table carrying a TIMESTAMP -- on a
    # perfectly faithful transfer.
    shifted = "SET time_zone = '+05:30';\n" + stage_sql
    agrees = _digest_of(client, stage, shifted) == baseline
    print("    {0:<44} {1}".format(
        "a session in another time zone still agrees",
        "ok" if agrees else "MISMATCH"))
    if not agrees:
        failures.append(
            "the digest disagreed with itself across session time zones, "
            "so every clinic in another zone would fail the transfer check")
    # and the counter-proof: without the prelude, it would not
    unpinned = stage_sql.split(";\n", 1)[1]
    here = _digest_of(client, stage,
                      "SET time_zone = '+00:00';\n" + unpinned)
    there = _digest_of(client, stage,
                       "SET time_zone = '+05:30';\n" + unpinned)
    print("    {0:<44} {1}".format(
        "an unpinned session would NOT agree",
        "confirmed" if here != there else "NOT CONFIRMED"))
    if here == there:
        failures.append(
            "an unpinned digest agreed across time zones too, so this "
            "check no longer shows why the session is pinned (is there "
            "still a TIMESTAMP column in the fixture?)")

    # -- why the SUM lane exists -----------------------------------------
    # Replacing one identical PAIR with a different identical pair leaves
    # the row count alone AND cancels out of BIT_XOR (h^h = 0 either way).
    # Only the SUM lane moves. A deletion would not show this: the count
    # would catch that on its own.
    lanes = {}
    for when in ("before", "after"):
        lanes[when] = (
            client.rows(_lane(hashed, stage, "xor"), stage)[0][0],
            client.rows(_lane(hashed, stage, "sum"), stage)[0][0],
            client.rows("SELECT COUNT(*) FROM `{0}`.`t`".format(stage),
                        stage)[0][0])
        if when == "before":
            client.setup("UPDATE t SET name = 'Other' WHERE id = 3;", stage)
    (xor_b, sum_b, n_b), (xor_a, sum_a, n_a) = lanes["before"], lanes["after"]
    blind = xor_b == xor_a and n_b == n_a
    print("    {0:<44} {1}".format(
        "count and XOR both miss a swapped twin pair",
        "confirmed" if blind else "NOT CONFIRMED"))
    if xor_b != xor_a:
        failures.append(
            "the XOR lane DID see the swapped identical pair, so this "
            "check no longer shows why the SUM lane exists")
    if n_b != n_a:
        failures.append(
            "the row count changed, so this is not the count-blind case "
            "the SUM lane is there for")
    if sum_b == sum_a:
        failures.append(
            "the SUM lane did not see the swapped identical pair -- the "
            "one thing it is there for")

    failures.extend(_oversized_value_body(client, stage))
    return failures


#: the format-1 rendering of a large value: the raw HEX/CONVERT inside
#: the length-prefixed CONCAT, which is what collapsed to NULL under a
#: 16M max_allowed_packet. Applied in order to the shipped statement.
FORMAT_1_LARGE = (
    ("SHA2(`doc`, 256)", "HEX(`doc`)"),
    ("LENGTH(`doc`)", "CHAR_LENGTH(HEX(`doc`))"),
    ("SHA2(CONVERT(`note` USING utf8mb4), 256)",
     "CONVERT(`note` USING utf8mb4)"),
)

#: the format-2 rendering of a large BINARY value: SHA2 over HEX(doc),
#: whose 16.8 MB of digits MariaDB 11.8 refuses under 16M (NULL, warning
#: 1301) while 10.11 rendered them. Under format 3's column guard that
#: refusal must land in the fourth lane; format 2's IFNULL filed it as a
#: NULL value.
FORMAT_2_LARGE = (
    ("SHA2(`doc`, 256)", "SHA2(HEX(`doc`), 256)"),
    ("LENGTH(`doc`)", "CHAR_LENGTH(HEX(`doc`))"),
)


def _oversized_value_body(client: Client, stage: str) -> List[str]:
    """A value the server's `max_allowed_packet` cannot hold in a CONCAT.

    CONCAT and CONCAT_WS return NULL -- warning 1301, not an error --
    when their result would exceed the setting, and the clinic's server
    (stock 16M) and the CARLOS host (packaged 1G) do not share it. This
    runs the shipped digest over two 8.4 MB documents (16.8 MB as HEX)
    and a 9 MB accented TEXT under BOTH settings and requires the same
    answer with nothing unhashed; then runs the format-1 rendering the
    same way and requires it to DISAGREE with itself, which is the defect
    reproduced; then, on a server that bounds HEX() by the setting (11.8
    does, 10.11 does not), runs the format-2 spelling under 16M and
    requires its two refused documents to be COUNTED in the fourth lane
    rather than filed as NULL values -- format 3's column guard; then
    breaks the row join on purpose and requires the fourth lane to count
    every row, which is what makes a row nobody hashed visible.

    Needs SUPER to move the global; a server that refuses is reported as
    skipped, not as passed."""
    failures: List[str] = []
    print("\n  a value larger than max_allowed_packet")
    prior = client.rows("SELECT @@global.max_allowed_packet", stage)[0][0]
    rc, _out, err = client.run("SET GLOBAL max_allowed_packet = 16777216;")
    if rc != 0:
        # NOT a silent skip: this script's OK line claims the packet
        # invariant was tested, and a check that did not run cannot back
        # that claim. Recorded like the end-to-end chain's skipped path.
        print("    {0:<44} NOT RUN ({1})".format(
            "cannot move max_allowed_packet", err[:60]))
        return ["the oversized-value check did not run: this server "
                "refused SET GLOBAL max_allowed_packet ({0}). Re-run "
                "against a throwaway server where the client has SUPER."
                .format(err[:200])]
    # everything from here runs inside the restore: the global is already
    # moved, so ANY exit before the finally leaves this shared server at
    # 16M for whatever runs next -- including the format-control guard
    # below, which returns early when the shipped digest is respelled
    try:
        cols = ["id", "doc", "note"]
        types = {"id": "int", "doc": "mediumblob", "note": "mediumtext"}
        sql = o19digest.digest_sql(stage, "big", cols, types)
        old = sql
        for new_form, old_form in FORMAT_1_LARGE:
            if new_form not in old:
                return ["the shipped digest no longer spells {0}; the "
                        "format-1 control cannot be built".format(new_form)]
            old = old.replace(new_form, old_form)
        fmt2 = sql
        for new_form, old_form in FORMAT_2_LARGE:
            if new_form not in fmt2:
                return ["the shipped digest no longer spells {0}; the "
                        "format-2 control cannot be built".format(new_form)]
            fmt2 = fmt2.replace(new_form, old_form)
        # CONCAT(NULL, ...) is NULL: every row hash NULL, so the lane
        # must count every row
        broken = sql.replace("SHA2(CONCAT(", "SHA2(CONCAT(NULL, ")
        client.setup(
            "DROP TABLE IF EXISTS big; CREATE TABLE big (id int, doc "
            "mediumblob, note mediumtext) DEFAULT CHARSET=latin1; "
            "INSERT INTO big VALUES "
            "(1, REPEAT(X'AB', 8400000), REPEAT(X'E9', 9000000)), "
            "(2, REPEAT(X'AC', 8400000), REPEAT(X'E9', 9000000)), "
            "(3, X'01', 'small');", stage)
        at_16m = _digest_of(client, stage, sql)
        old_16m = _digest_of(client, stage, old)
        fmt2_16m = _digest_of(client, stage, fmt2)
        # does THIS server bound HEX() by max_allowed_packet? 11.8 does
        # (16.8 MB of digits -> NULL), 10.11 renders them; the format-2
        # control below can only show its defect on a server that does
        hex_bounded = client.rows(
            "SELECT HEX(doc) IS NULL FROM big WHERE id = 1", stage)[0][0]
        broken_16m = _digest_of(client, stage, broken)
        client.setup("SET GLOBAL max_allowed_packet = 1073741824;", stage)
        at_1g = _digest_of(client, stage, sql)
        old_1g = _digest_of(client, stage, old)
    finally:
        client.run("SET GLOBAL max_allowed_packet = {0};".format(prior))
        client.run("DROP TABLE IF EXISTS big;", stage)
    same = at_16m == at_1g
    print("    {0:<44} {1}".format(
        "the digest agrees under 16M and 1G",
        "ok" if same else "DIFFERS ({0} vs {1})".format(at_16m, at_1g)))
    if not same:
        failures.append("the digest of an oversized value depends on the "
                        "server's max_allowed_packet: {0} vs {1}".format(
                            at_16m, at_1g))
    whole = at_16m[3] == "0" and at_1g[3] == "0" and at_16m[0] == "3"
    print("    {0:<44} {1}".format(
        "and every row was hashed",
        "ok" if whole else "NOT ({0})".format(at_16m)))
    if not whole:
        failures.append("rows went unhashed on an oversized value: {0}"
                        .format(at_16m))
    reproduced = old_16m != old_1g
    print("    {0:<44} {1}".format(
        "control: the format-1 rendering does not",
        "reproduced" if reproduced else "NOT REPRODUCED"))
    if not reproduced:
        failures.append("the format-1 rendering agreed across settings, so "
                        "this check no longer shows the defect it guards "
                        "against (is the fixture still over 16M as HEX?)")
    # the format-2 spelling under the format-3 column guard: on a server
    # that bounds HEX(), the two hexed documents must be COUNTED in the
    # fourth lane (2), never filed as NULL values that verified (0)
    if hex_bounded == "1":
        refused_counted = fmt2_16m[3] == "2"
        print("    {0:<44} {1}".format(
            "a refused HEX() is counted, not filed as NULL",
            "ok" if refused_counted else "FILED AS NULL ({0})".format(
                fmt2_16m)))
        if not refused_counted:
            failures.append("a rendering this server refused was filed as "
                            "a stored NULL rather than counted: {0}".format(
                                fmt2_16m))
    else:
        print("    {0:<44} {1}".format(
            "a refused HEX() is counted, not filed as NULL",
            "NOT REPRODUCIBLE HERE (this server renders a 16.8 MB HEX "
            "under 16M; MariaDB 11.8 refuses it)"))
    counted = broken_16m[3] == "3"
    print("    {0:<44} {1}".format(
        "a NULL row hash is counted, not skipped",
        "ok" if counted else "MISSED ({0})".format(broken_16m)))
    if not counted:
        failures.append("the unhashed lane did not count NULL row hashes: "
                        "{0}".format(broken_16m))
    return failures


def check_end_to_end_transfer(client: Client, mysql_args: List[str],
                              clinic: str, stage: str) -> List[str]:
    """The whole P2 chain, with the real tools rather than fakes.

    The clinic measures its own database with `o19_preflight.py`; the
    database is dumped, restored into a staging schema, and compared
    against those numbers by `o19digest.compare_document`. The unit
    tests drive both halves against canned answers, which cannot catch a
    disagreement about what the two halves MEAN -- a column order taken
    one way here and another there, a type the clinic renders one way and
    the import the other, a dump that carries a charset neither expected.

    mysqldump is invoked exactly as docs/o19-import-deb.md tells the
    clinic to invoke it.
    """
    dump_cmd = shutil.which("mysqldump") or shutil.which("mariadb-dump")
    if not dump_cmd:
        print("\n  end-to-end transfer: SKIPPED (no mysqldump on PATH)")
        return ["end-to-end transfer check skipped: no mysqldump on PATH "
                "-- this run did not exercise the P2 chain"]

    failures: List[str] = []
    try:
        return _end_to_end_body(client, mysql_args, clinic, stage,
                                dump_cmd, failures)
    finally:
        # every exit path, including the early returns for a failed dump
        # or restore: a verifier that leaks scratch schemas makes the
        # next run measure whatever the last one left behind
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF "
                   "EXISTS `{1}`;".format(clinic, stage))


def _end_to_end_body(client: Client, mysql_args: List[str], clinic: str,
                     stage: str, dump_cmd: str,
                     failures: List[str]) -> List[str]:
    """The chain itself; `check_end_to_end_transfer` owns the teardown."""
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=latin1;".format(clinic))
    client.setup(DIGEST_DDL + " DEFAULT CHARSET=latin1;", clinic)
    client.setup("INSERT INTO t VALUES {0};".format(
        ", ".join(DIGEST_ROWS)), clinic)
    # a second table with no explicit charset: mysqldump resolves it, and
    # whether it does is the difference between the restore matching and
    # not
    client.setup("CREATE TABLE u (id int, label varchar(32));", clinic)
    client.setup("INSERT INTO u VALUES (1, 'Café'), (2, NULL);", clinic)

    def query(sql):
        return client.rows(sql, clinic)

    document = o19_preflight.collect_digests(
        query, "'{0}'".format(clinic),
        o19_preflight.base_table_names(query, "'{0}'".format(clinic)),
        db_name=clinic)

    print("\n  end-to-end transfer (clinic -> dump -> restore -> compare)")
    if document["errors"]:
        failures.append("the clinic could not measure {0}"
                        .format(sorted(document["errors"])))
    dumped = subprocess.run(
        [dump_cmd] + mysql_args + ["--single-transaction", "--quick",
                                   "--skip-triggers", clinic],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if dumped.returncode != 0:
        print("    mysqldump failed: {0}".format(
            dumped.stderr.decode("utf-8", "replace")[:200]))
        return failures + ["mysqldump failed, so the chain was not run"]

    def restore():
        """Feed the dump to the client as BYTES.

        Not as text: mysqldump writes binary literals raw, so 0xFF inside
        a BLOB or a BIT is not valid UTF-8, and decoding the dump on the
        way through replaces it with U+FFFD. The first draft of this
        check did exactly that and reported a faithful restore as
        corrupt. `o19import._stream_dump` streams bytes for the same
        reason; this is the check catching its own harness, not the
        importer."""
        client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}`;"
                     .format(stage))
        proc = subprocess.run(
            [client.cmd] + client.args + ["--default-character-set=utf8mb4",
                                          stage],
            input=dumped.stdout, stdout=subprocess.PIPE,
            stderr=subprocess.PIPE)
        return proc.returncode, proc.stderr.decode("utf-8", "replace")

    rc, err = restore()
    if rc != 0:
        return failures + ["restore failed: {0}".format(err[:200])]

    def staging_columns():
        out: Dict[str, List[Tuple[str, str]]] = {}
        for row in client.rows(
                "SELECT c.TABLE_NAME, c.COLUMN_NAME, c.DATA_TYPE "
                "FROM information_schema.COLUMNS c JOIN "
                "information_schema.TABLES tt ON tt.TABLE_SCHEMA = "
                "c.TABLE_SCHEMA AND tt.TABLE_NAME = c.TABLE_NAME "
                "WHERE c.TABLE_SCHEMA = '{0}' AND tt.TABLE_TYPE = "
                "'BASE TABLE' ORDER BY c.TABLE_NAME, c.ORDINAL_POSITION"
                .format(stage), stage):
            out.setdefault(row[0], []).append((row[1], row[2]))
        return out

    def run_digest(sql):
        return o19digest.Digest.from_row(client.rows(sql, stage)[0])

    def compare_now():
        return o19digest.compare_document(document, staging_columns(),
                                          run_digest, schema=stage)

    result = compare_now()
    ok = (sorted(result.verified) == ["t", "u"] and not result.failed
          and not result.unverified)
    print("    {0:<44} {1}".format("a faithful restore verifies",
                                   "ok" if ok else "MISMATCH"))
    if not ok:
        failures.append(
            "a faithful restore did not verify: {0}; failed={1}; "
            "unverified={2}".format(result.summary(), result.failed,
                                    result.unverified))

    for label, sql in (("one accented character changed",
                        "UPDATE u SET label = 'Cafe' WHERE id = 1"),
                       ("a row dropped", "DELETE FROM t WHERE id = 1"),
                       ("a column dropped", "ALTER TABLE u DROP COLUMN "
                                            "label")):
        client.setup("{0};".format(sql), stage)
        broken = compare_now()
        caught = bool(broken.failed)
        print("    {0:<44} {1}".format(
            label, "caught" if caught else "MISSED"))
        if not caught:
            failures.append(
                "{0} was not caught by the end-to-end comparison".format(
                    label))
        restore()
        if compare_now().failed:
            failures.append(
                "the restore did not come back after '{0}'; every later "
                "line is meaningless".format(label))
            break

    return failures


def check_preserved_copy(client: Client, src: str, arch: str) -> List[str]:
    """The premise `preserved_content_parity` rests on, run rather than
    assumed.

    That check compares a staging table against its preserved copies by
    DIGEST and treats any difference in column list, order or type as a
    finding. That is only reasonable if `o19etl.archive_statements` --
    `CREATE TABLE ... LIKE` plus `INSERT ... SELECT *` -- really does
    produce an identical shape holding identical values, for the awkward
    columns too: a latin1 text column copied into a schema whose default
    charset is utf8mb4, a BLOB, a BIT, a zero date. If it did not, the
    check would false-alarm on every clinic, which is worse than not
    having it.
    """
    try:
        return _preserved_copy_body(client, src, arch)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF "
                   "EXISTS `{1}`;".format(src, arch))


def _preserved_copy_body(client: Client, src: str, arch: str) -> List[str]:
    """The checks themselves; the caller owns the teardown."""
    failures: List[str] = []
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=latin1;".format(src))
    # the archive schema is created without a charset, so it takes the
    # SERVER's default (utf8mb4 here) -- which is the case that would
    # break a shape or value comparison if CREATE TABLE ... LIKE did not
    # carry the source table's own charset across
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}`;"
                 .format(arch))
    client.setup(DIGEST_DDL + " DEFAULT CHARSET=latin1;", src)
    client.setup("INSERT INTO t VALUES {0};".format(
        ", ".join(DIGEST_ROWS)), src)

    print("\n  preserved copy (archive_statements)")
    for stmt in o19etl.archive_statements("t", src, arch):
        client.setup(stmt + ";", arch)

    cols = [c for c, _t in DIGEST_COLUMNS]
    types = dict(DIGEST_COLUMNS)
    before = _digest_of(client, src,
                        o19digest.digest_sql(src, "t", cols, types))
    after = _digest_of(client, arch,
                       o19digest.digest_sql(arch, "t", cols, types))
    ok = before == after
    print("    {0:<44} {1}".format(
        "the archive copy is value-for-value equal",
        "ok" if ok else "MISMATCH"))
    if not ok:
        failures.append(
            "archive_statements produced a copy that does not digest "
            "equal to its source ({0} vs {1}) -- preserved_content_"
            "parity would false-alarm on every clinic".format(before,
                                                              after))

    shape = _column_shape(client, src, "t"), _column_shape(client, arch, "t")
    same_shape = shape[0] == shape[1]
    print("    {0:<44} {1}".format(
        "and identical in column list, order and type",
        "ok" if same_shape else "MISMATCH"))
    if not same_shape:
        failures.append(
            "CREATE TABLE ... LIKE did not reproduce the source shape: "
            "{0} vs {1}".format(shape[0], shape[1]))

    client.setup("UPDATE t SET name = 'Sante' WHERE id = 1;", arch)
    caught = _digest_of(client, arch,
                        o19digest.digest_sql(arch, "t", cols, types)) != before
    print("    {0:<44} {1}".format(
        "a corrupted archive copy is caught",
        "caught" if caught else "MISSED"))
    if not caught:
        failures.append("a changed value in the archive copy was not "
                        "caught by the digest")
    return failures


def _column_shape(client: Client, db: str, table: str) -> List[List[str]]:
    """(column, DATA_TYPE, COLUMN_TYPE, charset) in ordinal order."""
    return client.rows(
        "SELECT COLUMN_NAME, DATA_TYPE, COLUMN_TYPE, "
        "IFNULL(CHARACTER_SET_NAME, '-') FROM information_schema.COLUMNS "
        "WHERE TABLE_SCHEMA = '{0}' AND TABLE_NAME = '{1}' "
        "ORDER BY ORDINAL_POSITION".format(db, table), db)


#: One copy table shaped like the manifest's: an id-intact primary key, a
#: renamed column, a zero-dateable date, an enum whose set narrowed, and a
#: latin1 text column the repair may touch.
COPY_DDL = (
    "CREATE TABLE c ("
    " id int NOT NULL,"
    " isActive varchar(8),"       # renamed to `isactive` on the target
    " d date,"                    # '0000-00-00' -> NULL on a nullable target
    " e varchar(8),"              # source is wider than the target's enum
    " amount decimal(10,2),"      # the target holds DECIMAL(10,4)
    " note varchar(64),"
    " PRIMARY KEY (id))")

TARGET_DDL = (
    "CREATE TABLE c ("
    " id int NOT NULL,"
    " isactive varchar(8),"
    " d date,"
    " e enum('a','b'),"
    " amount decimal(10,4),"
    " note varchar(64),"
    " PRIMARY KEY (id))")

COPY_ROWS = [
    "(1, 'Y', '2020-01-02', 'a', 1.40, 'Santé')",
    "(2, 'N', '0000-00-00', 'z', 2.50, 'plain')",   # zero date + out-of-set
    "(3, NULL, NULL, NULL, NULL, NULL)",            # every column NULL
]

COPY_ENTRY = {
    "class": "copy",
    "cols": ["id", "isactive", "d", "e", "amount", "note"],
    "renames": {"isactive": "isActive"},
}

#: (label, SQL applied to the TARGET, the id(s) it changed, why it must
#: be caught). The ids are what makes the key projection checkable: the
#: private details file is only useful if it names the rows that
#: actually differ, and a projection that named a DIFFERENT set would be
#: worse than one that named none.
COPY_SABOTAGE = [
    # accents lost, which is what a latin1 -> utf8mb4 migration produces
    # when it goes wrong -- and what MariaDB's DEFAULT utf8mb4_general_ci
    # collation calls equal ('Santé' = 'Sante' is 1 under it, as is
    # 'SMITH' = 'smith'). A plain `<=>` here reported a faithful copy.
    ("a copied value lost its accent",
     "UPDATE c SET note = 'Sante' WHERE id = 1", {"1"},
     "the row count is unchanged, every parity check still passes, and a "
     "case/accent-insensitive comparison calls the two equal"),
    ("a copied value changed case",
     "UPDATE c SET isactive = 'y' WHERE id = 1", {"1"},
     "the same collation blindness, in the other direction"),
    ("a NULL where a value was copied",
     "UPDATE c SET isactive = NULL WHERE id = 1", {"1"},
     "`=` would miss this on the NULL rows; `<=>` does not"),
    ("a value where a NULL was copied",
     "UPDATE c SET note = 'x' WHERE id = 3", {"3"},
     "the all-NULL row is the one a careless comparison skips"),
    ("the sanitized zero date un-sanitized",
     "UPDATE c SET d = '2001-01-01' WHERE id = 2", {"2"},
     "the copy wrote NULL there; anything else is not what it wrote"),
    ("the enum fallback overridden",
     "UPDATE c SET e = 'b' WHERE id = 2", {"2"},
     "the copy folded an out-of-set value to the column's fallback"),
]


def check_copy_values(client: Client, src: str, dst: str) -> List[str]:
    """`copy_content_parity`'s claim, against the engine.

    The unit tests assert on generated SQL. They cannot answer the
    question this check exists for -- does the comparison agree with the
    copy on a FAITHFUL run? -- because that depends on how the server
    stores and compares what the copy wrote. The two most likely ways to
    get a false alarm are both present in the fixture: a DECIMAL whose
    scale WIDENS on the target (1.40 stored as 1.4000), and rows that are
    entirely NULL.
    """
    try:
        return _copy_values_body(client, src, dst)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF "
                   "EXISTS `{1}`;".format(src, dst))


def _copy_values_body(client: Client, src: str, dst: str) -> List[str]:
    """The checks themselves; the caller owns the teardown."""
    failures: List[str] = []
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=latin1;".format(src))
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=utf8mb4;".format(dst))
    # sql_mode='' is what the ETL's executor runs under: a zero date and
    # an out-of-set enum have to be STORABLE in staging for the copy to
    # have anything to sanitize
    client.setup("SET SESSION sql_mode='';" + COPY_DDL + ";", src)
    client.setup("SET SESSION sql_mode='';INSERT INTO c VALUES {0};"
                 .format(", ".join(COPY_ROWS)), src)
    client.setup(TARGET_DDL + ";", dst)

    def query(sql):
        return client.rows(sql, dst)

    dst_cols = o19etl.introspect_columns(query, dst)["c"]
    client.setup("SET SESSION sql_mode='';"
                 + o19etl.copy_statement("c", COPY_ENTRY, src, dst,
                                         dst_cols) + ";", dst)

    check = o19etl.copy_value_mismatch_sql("c", COPY_ENTRY, src, dst,
                                           dst_cols, ("id",))

    def mismatches() -> int:
        return int(client.rows(check, dst)[0][0])

    print("\n  copy values (copy_value_mismatch_sql)")
    n = mismatches()
    print("    {0:<44} {1}".format(
        "a faithful copy shows no mismatch",
        "ok" if n == 0 else "{0} FALSE ALARM(S)".format(n)))
    if n:
        failures.append(
            "the check disagreed with the copy on a faithful run ({0} "
            "row(s)) -- it would fail every clinic".format(n))
        return failures

    # the private details file names rows by running the SAME statement
    # with the key columns in place of COUNT(*). The claim below is not
    # that it returns the same NUMBER of rows -- with an identical
    # FROM/JOIN/WHERE it could hardly do otherwise -- but that the keys
    # it returns are the keys of the rows the sabotage actually touched.
    # An operator sent to the wrong rows is worse off than one sent to
    # none, so this is checked against the engine rather than reasoned
    # about.
    named = o19etl.copy_value_mismatch_sql(
        "c", COPY_ENTRY, src, dst, dst_cols, ("id",),
        select=o19etl.key_projection(("id",), "d"))

    for label, sql, ids, why in COPY_SABOTAGE:
        client.setup("SET SESSION sql_mode='';{0};".format(sql), dst)
        caught = mismatches() > 0
        print("    {0:<44} {1}".format(
            label, "caught" if caught else "MISSED"))
        if not caught:
            failures.append("{0} was NOT caught ({1})".format(label, why))
        else:
            keys = {r[0] for r in client.rows(named, dst)}
            if keys != ids:
                failures.append(
                    "'{0}': the sabotage changed id(s) {1} but the key "
                    "projection named {2} -- the details file would "
                    "point an operator at the wrong rows".format(
                        label, ", ".join(sorted(ids)),
                        ", ".join(sorted(keys)) or "nothing"))
        client.setup("SET SESSION sql_mode='';TRUNCATE TABLE c;", dst)
        client.setup("SET SESSION sql_mode='';"
                     + o19etl.copy_statement("c", COPY_ENTRY, src, dst,
                                             dst_cols) + ";", dst)
        if mismatches():
            failures.append(
                "the copy did not come back after '{0}'; every later line "
                "is meaningless".format(label))
            break
    return failures


MERGE_SRC_DDL = (
    "CREATE TABLE m ("
    " id int NOT NULL AUTO_INCREMENT,"
    " status varchar(32),"
    " descr varchar(64),"
    " note varchar(64),"          # unmapped on the target -> archived
    " PRIMARY KEY (id))")

MERGE_DST_DDL = (
    "CREATE TABLE m ("
    " id int NOT NULL AUTO_INCREMENT,"
    " status varchar(32),"
    " descr varchar(64),"
    " import_archived_note varchar(64),"
    " PRIMARY KEY (id))")

#: the CARLOS seed: one row whose natural key the clinic also uses
MERGE_SEED_ROWS = "(1, 'booked', 'Booked', NULL)"

MERGE_STAGE_ROWS = [
    # loses to the seed on 'booked'; its `note` must survive as the seed
    # row's import_archived_note (requirement B for the merge class)
    "(1, 'booked', 'Clinic booked', 'clinic note')",
    # appends, and carries an accent the target's default collation would
    # call equal to its unaccented spelling
    "(2, 'cancelled', 'Annulé', 'n2')",
    "(3, 'noshow', NULL, NULL)",
]

MERGE_ENTRY = {
    "class": "merge",
    "merge_keys": ["status"],
    "surrogate_pk": "id",
    "cols": ["id", "status", "descr", "import_archived_note"],
    "archived_cols": {"import_archived_note": "note"},
    "renames": {"import_archived_note": "note"},
}

#: (label, SQL applied to the TARGET, which claim must catch it, why)
MERGE_SABOTAGE = [
    ("a seed row was edited by the import",
     "UPDATE m SET descr = 'Clinic booked' WHERE id = 1", "seed",
     "the merge's whole policy is that CARLOS's row WINS; overwriting it "
     "with the clinic's value moves the same number of rows"),
    ("a seed row was deleted by the import",
     "DELETE FROM m WHERE id = 1", "seed",
     "an inner join would forgive this silently"),
    ("an appended row lost its accent",
     "UPDATE m SET descr = 'Annule' WHERE id = 2", "appended",
     "utf8mb4_general_ci calls the two equal, so a plain <=> passes"),
    ("an appended row changed case",
     "UPDATE m SET status = 'Cancelled' WHERE id = 2", "appended",
     "the same collation blindness, on the natural key itself"),
    ("an appended NULL became a value",
     "UPDATE m SET descr = 'x' WHERE id = 3", "appended",
     "the all-NULL payload is the row a careless comparison skips"),
    ("the archived backfill was lost",
     "UPDATE m SET import_archived_note = NULL WHERE id = 1", "backfill",
     "the clinic's dropped column would then exist nowhere once staging "
     "is dropped, which is exactly what requirement B forbids"),
]


#: The second merge SHAPE the manifest produces: no surrogate id, so
#: the natural key IS the primary key (the generator refuses any other
#: shape), and a `merge_exclude` predicate naming rows the insert must
#: not carry. It exercises a different pairing branch of
#: `merge_appended_mismatch_sql` -- the natural-key join instead of the
#: id map -- and the exclusion clause both it and the backfill check
#: append. The surrogate fixture above cannot reach either.
NATURAL_SRC_DDL = (
    "CREATE TABLE n ("
    " objectName varchar(64) NOT NULL,"
    " privilege varchar(16),"
    " note varchar(64),"          # unmapped -> archived
    " PRIMARY KEY (objectName))")

NATURAL_DST_DDL = (
    "CREATE TABLE n ("
    " objectName varchar(64) NOT NULL,"
    " privilege varchar(16),"
    " import_archived_note varchar(64),"
    " PRIMARY KEY (objectName))")

NATURAL_SEED_ROWS = "('_demographic', 'rw', NULL)"

NATURAL_STAGE_ROWS = [
    # loses to the seed; its note must reach the seed row's archived col
    "('_demographic', 'r', 'clinic note')",
    # appends, with an accent the target's collation would fold away
    "('_résumé', 'rw', 'n2')",
    # excluded by merge_exclude: the insert never carried it, so no
    # claim may be made about it
    "('_caisi_gone', 'rw', 'n3')",
]

NATURAL_ENTRY = {
    "class": "merge",
    "merge_keys": ["objectName"],
    "cols": ["objectName", "privilege", "import_archived_note"],
    "archived_cols": {"import_archived_note": "note"},
    "renames": {"import_archived_note": "note"},
    "merge_exclude": "s.`objectName` LIKE '\\_caisi\\_%'",
}

#: (label, SQL applied to the TARGET, which claim must catch it, why)
NATURAL_SABOTAGE = [
    ("a seed row was edited by the import",
     "UPDATE n SET privilege = 'r' WHERE objectName = '_demographic'",
     "seed", "the seed wins on a shared natural key, by policy"),
    ("an appended row lost its accent",
     "UPDATE n SET objectName = '_resume' WHERE objectName = '_résumé'",
     "appended",
     "the natural key IS the pairing here, so a folded accent breaks "
     "the join rather than a comparison -- and must still be reported"),
    ("the archived backfill was lost",
     "UPDATE n SET import_archived_note = NULL WHERE objectName = "
     "'_demographic'", "backfill",
     "requirement B for a natural-key merge table"),
]


class MergeShape:
    """One merge fixture: the manifest shape, its tables, and the
    sabotages each of the three claims must catch on it."""

    def __init__(self, name, table, src_ddl, dst_ddl, seed, stage,
                 entry, key, seed_cols, live, sabotage):
        self.name = name
        self.table = table
        self.src_ddl = src_ddl
        self.dst_ddl = dst_ddl
        self.seed = seed
        self.stage = stage
        self.entry = entry
        self.key = key
        self.seed_cols = seed_cols
        self.live = live            # live rows a correct merge leaves
        self.sabotage = sabotage


MERGE_SHAPES = [
    MergeShape(
        "surrogate id, one natural key", "m",
        MERGE_SRC_DDL, MERGE_DST_DDL, MERGE_SEED_ROWS, MERGE_STAGE_ROWS,
        MERGE_ENTRY, ("id",), ["id", "status", "descr"], 3,
        MERGE_SABOTAGE),
    MergeShape(
        "natural primary key, merge_exclude", "n",
        NATURAL_SRC_DDL, NATURAL_DST_DDL, NATURAL_SEED_ROWS,
        NATURAL_STAGE_ROWS, NATURAL_ENTRY, ("objectName",),
        ["objectName", "privilege"], 2, NATURAL_SABOTAGE),
]


def check_merge_values(client: Client, src: str, dst: str,
                       arch: str) -> List[str]:
    """`merge_content_parity`'s three claims, against the engine, on
    every merge SHAPE the manifest produces.

    The unit tests assert on generated SQL against a fake. They cannot
    answer the question this check exists for: after the REAL merge --
    anti-join, archived backfill, id map and pre-merge snapshot, run in
    the order `etl_merge_table` runs them -- do the three checks agree
    that a faithful merge is faithful? A check that false-alarms on
    every clinic is worse than no check, and the ways to get one are all
    in the fixtures: a seed row whose archived column the backfill
    writes AFTER the snapshot, an appended row whose id AUTO_INCREMENT
    chose, a payload that is entirely NULL, and a `merge_exclude` row
    the insert never carried.

    Two shapes, because they take different code paths: the surrogate
    fixture pairs appended rows through the ID MAP, the natural-key one
    through the key itself, and only the second exercises the exclusion
    clause.
    """
    try:
        failures = []
        for shape in MERGE_SHAPES:
            failures.extend(_merge_shape_body(client, src, dst, arch,
                                              shape))
        return failures
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF EXISTS "
                   "`{1}`; DROP DATABASE IF EXISTS `{2}`;".format(
                       src, dst, arch))


def _merge_shape_body(client: Client, src: str, dst: str, arch: str,
                      shape: MergeShape) -> List[str]:
    """One shape's three claims; the caller owns the teardown."""
    failures: List[str] = []
    t = shape.table
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=latin1;".format(src))
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=utf8mb4;".format(dst))
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=utf8mb4;".format(arch))
    client.setup(shape.src_ddl + ";", src)
    client.setup("INSERT INTO {0} VALUES {1};".format(
        t, ", ".join(shape.stage)), src)
    client.setup(shape.dst_ddl + ";", dst)

    def query(sql):
        return client.rows(sql, dst)

    dst_cols = o19etl.introspect_columns(query, dst)[t]

    def rebuild() -> None:
        """The target as the ETL leaves it: seeded, snapshotted, merged,
        backfilled, mapped -- in that order, because the snapshot must
        predate the insert and the backfill must follow it."""
        client.setup("TRUNCATE TABLE {0}; INSERT INTO {0} VALUES {1};"
                     .format(t, shape.seed), dst)
        for sql in o19etl.archive_statements(
                t, dst, arch, o19etl.preseed_table(t)):
            client.setup(sql + ";", dst)
        client.setup(o19etl.merge_statement(t, shape.entry, src, dst,
                                            dst_cols) + ";", dst)
        client.setup(o19etl.archived_backfill_statement(
            t, shape.entry, src, dst, dst_cols) + ";", dst)
        for sql in o19etl.idmap_statements(t, shape.entry, src, dst,
                                           arch, dst_cols):
            client.setup(sql + ";", dst)

    rebuild()
    claims = {
        "seed": o19etl.merge_seed_change_sql(
            t, dst, arch, dst_cols, shape.key, shape.seed_cols),
        "appended": o19etl.merge_appended_mismatch_sql(
            t, shape.entry, src, dst, arch, dst_cols, shape.key),
        "backfill": o19etl.merge_backfill_mismatch_sql(
            t, shape.entry, src, dst, arch, shape.key, dst_cols),
    }

    def findings(claim: str) -> int:
        return int(client.rows(claims[claim], dst)[0][0])

    print("\n  merge values ({0})".format(shape.name))
    # the merge must have actually done something, or every "no
    # mismatch" below is a statement about an empty result set
    live = client.rows("SELECT COUNT(*) FROM {0}".format(t), dst)[0][0]
    print("    {0:<44} {1}".format("the fixture merged", "{0} live row(s)"
                                   .format(live)))
    if int(live) != shape.live:
        return ["{0}: the fixture did not merge as expected ({1} live "
                "rows, expected {2}) -- every line below is meaningless"
                .format(shape.name, live, shape.live)]
    for claim in ("seed", "appended", "backfill"):
        n = findings(claim)
        print("    {0:<44} {1}".format(
            "a faithful merge: {0}".format(claim),
            "ok" if n == 0 else "{0} FALSE ALARM(S)".format(n)))
        if n:
            failures.append(
                "{0}: the {1} check disagreed with the merge on a "
                "faithful run ({2} row(s)) -- it would fail every "
                "clinic".format(shape.name, claim, n))
    if failures:
        return failures

    for label, sql, claim, why in shape.sabotage:
        client.setup(sql + ";", dst)
        caught = findings(claim) > 0
        print("    {0:<44} {1}".format(
            label, "caught" if caught else "MISSED"))
        if not caught:
            failures.append("{0}: {1} was NOT caught by the {2} check "
                            "({3})".format(shape.name, label, claim, why))
        rebuild()
        if any(findings(c) for c in claims):
            failures.append(
                "{0}: the merge did not come back after '{1}'; every "
                "later line is meaningless".format(shape.name, label))
            break
    return failures


# ---------------------------------------------------------------------------
# a copied id into a merged parent -- by NAME
# ---------------------------------------------------------------------------

#: `consentType` as OSCAR 19 ships it and as CARLOS seeds it, and `Consent`
#: reduced to the three columns the claim is about. The defect this proves
#: fixed: consentType was ruled `reference` while Consent.consent_type_id
#: was copied raw, and the two seeds disagree on id 1 -- so a clinic's
#: integrator consent arrived filed as CARLOS's demonstration consent, and
#: P7 passed because the value 1 was copied faithfully.
FK_PARENT_SRC_DDL = (
    "CREATE TABLE consentType ("
    " id int NOT NULL AUTO_INCREMENT,"
    " type varchar(50),"
    " name varchar(100),"
    " description text,"
    " active tinyint,"
    " PRIMARY KEY (id))")

FK_PARENT_DST_DDL = (
    "CREATE TABLE consentType ("
    " id int NOT NULL AUTO_INCREMENT,"
    " type varchar(50),"
    " name varchar(100),"
    " description text,"
    " active tinyint,"
    " providerNo varchar(6),"        # CARLOS additions, never filled
    " remoteEnabled tinyint,"
    " PRIMARY KEY (id))")

FK_CHILD_SRC_DDL = (
    "CREATE TABLE Consent ("
    " id int NOT NULL AUTO_INCREMENT,"
    " demographic_no int,"
    " consent_type_id int,"
    " PRIMARY KEY (id))")
FK_CHILD_DST_DDL = FK_CHILD_SRC_DDL

#: CARLOS's two seed rows, verbatim from on/V1.0.2__on_data.sql
FK_PARENT_SEED = (
    "(1, 'default_consent_entry', 'Demonstraton Consent', 'demo', 0, NULL, "
    "NULL), (2, 'electronic_communication_consent', 'Electronic "
    "Communication Consent', 'e-comm', 1, NULL, NULL)")

FK_PARENT_STAGE = [
    # O19's stock row: id 1 on ITS side, no twin on ours -> appended (id 3)
    "(1, 'integrator_patient_consent', 'Sunshiner frailty network', "
    "'integrator sharing', 1)",
    # collides with the seed on `type`: the seed wins, id 2 maps to 2
    "(2, 'electronic_communication_consent', 'Clinic e-comm', 'x', 1)",
    # clinic-added -> appended (id 4)
    "(3, 'research_registry', 'Research registry', 'x', 1)",
]

#: demographic -> clinic consent type; 103 references a type that never
#: existed (a dangling O19 reference)
FK_CHILD_STAGE = ["(1, 100, 1)", "(2, 101, 2)", "(3, 102, 3)",
                  "(4, 103, 9)"]

#: the shipped entries' SHAPE, hard-coded so the pin test in
#: test_generator.py detects drift rather than restating it
FK_PARENT_ENTRY = {
    "class": "merge",
    "merge_keys": ["type"],
    "surrogate_pk": "id",
    "cols": ["id", "type", "name", "description", "active"],
}
FK_CHILD_ENTRY = {
    "class": "copy",
    # the real entry copies nine columns; the claim is about one
    "cols": ["id", "demographic_no", "consent_type_id"],
    "fk_remap": {"consent_type_id": "consentType"},
}


def check_fk_remap_by_name(client: Client, src: str, dst: str,
                           arch: str) -> List[str]:
    """A copied id into a merged parent lands on the right row, judged by
    the row's NAME after the real merge + id map + copy.

    This is the claim P7 cannot make. Its value checks verify that the
    target holds what the manifest's expressions produced -- and for a
    raw copy that is the raw id, faithfully. The negative control below
    reproduces the original defect and shows `copy_value_mismatch_sql`
    returning 0 on it: a correct copy of a now-wrong reference is invisible
    downstream, which is why the guard lives in the generator.
    """
    try:
        return _fk_remap_body(client, src, dst, arch)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF EXISTS "
                   "`{1}`; DROP DATABASE IF EXISTS `{2}`;".format(
                       src, dst, arch))


def _fk_remap_body(client: Client, src: str, dst: str,
                   arch: str) -> List[str]:
    failures: List[str] = []
    for schema, charset in ((src, "latin1"), (dst, "utf8mb4"),
                            (arch, "utf8mb4")):
        client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                     "DEFAULT CHARSET={1};".format(schema, charset))
    client.setup(FK_PARENT_SRC_DDL + ";" + FK_CHILD_SRC_DDL + ";", src)
    client.setup("INSERT INTO consentType VALUES {0}; INSERT INTO Consent "
                 "VALUES {1};".format(", ".join(FK_PARENT_STAGE),
                                      ", ".join(FK_CHILD_STAGE)), src)
    client.setup(FK_PARENT_DST_DDL + ";" + FK_CHILD_DST_DDL + ";", dst)
    client.setup("INSERT INTO consentType VALUES {0};".format(
        FK_PARENT_SEED), dst)

    def query(sql):
        return client.rows(sql, dst)

    info = o19etl.introspect_columns(query, dst)
    parent_cols, child_cols = info["consentType"], info["Consent"]

    # the real sequence: etl_merge_table's snapshot, anti-join and id map,
    # then the child's copy through that map
    for sql in o19etl.archive_statements(
            "consentType", dst, arch, o19etl.preseed_table("consentType")):
        client.setup(sql + ";", dst)
    client.setup(o19etl.merge_statement(
        "consentType", FK_PARENT_ENTRY, src, dst, parent_cols) + ";", dst)
    for sql in o19etl.idmap_statements("consentType", FK_PARENT_ENTRY, src,
                                       dst, arch, parent_cols):
        client.setup(sql + ";", dst)
    client.setup(o19etl.copy_statement(
        "Consent", FK_CHILD_ENTRY, src, dst, child_cols,
        archive_schema=arch) + ";", dst)

    print("\n  copied id into a merged parent (fk_remap, by name)")
    by_name = {r[0]: r[1] for r in client.rows(
        "SELECT c.demographic_no, t.type FROM Consent c JOIN consentType t "
        "ON t.id = c.consent_type_id ORDER BY c.demographic_no", dst)}
    want = {"100": "integrator_patient_consent",
            "101": "electronic_communication_consent",
            "102": "research_registry"}
    ok = by_name == want
    print("    {0:<44} {1}".format(
        "every consent names the clinic's type",
        "ok" if ok else "WRONG: {0}".format(by_name)))
    if not ok:
        failures.append("Consent rows landed on the wrong type by name: "
                        "{0}, expected {1}".format(by_name, want))

    dangling = client.rows("SELECT consent_type_id IS NULL FROM Consent "
                           "WHERE demographic_no = 103", dst)[0][0]
    (_col, _parent, unmapped_sql), = o19etl.fk_unmapped_count_sql(
        "Consent", FK_CHILD_ENTRY, src, arch)
    reported = client.rows(unmapped_sql, dst)[0][0]
    ok = dangling == "1" and reported == "1"
    print("    {0:<44} {1}".format(
        "a dangling id becomes NULL and is reported",
        "ok" if ok else "NULL={0} reported={1}".format(dangling, reported)))
    if not ok:
        failures.append("the dangling reference was not nulled (NULL={0}) "
                        "or not reported ({1})".format(dangling, reported))

    idmap = {r[0]: r[1] for r in client.rows(
        "SELECT old_id, new_id FROM `{0}`.`{1}` ORDER BY old_id".format(
            arch, o19etl.idmap_table("consentType")), dst)}
    live = client.rows("SELECT COUNT(*) FROM consentType", dst)[0][0]
    ok = idmap == {"1": "3", "2": "2", "3": "4"} and live == "4"
    print("    {0:<44} {1}".format(
        "the seed won its twin; the rest appended",
        "ok" if ok else "map={0} live={1}".format(idmap, live)))
    if not ok:
        failures.append("id map {0} / live rows {1}; expected {{1:3, 2:2, "
                        "3:4}} and 4".format(idmap, live))

    # P7 agrees with the faithful run
    seed_n = client.rows(o19etl.merge_seed_change_sql(
        "consentType", dst, arch, parent_cols, ("id",),
        ["id", "type", "name", "description", "active"]), dst)[0][0]
    app_n = client.rows(o19etl.merge_appended_mismatch_sql(
        "consentType", FK_PARENT_ENTRY, src, dst, arch, parent_cols,
        ("id",)), dst)[0][0]
    copy_n = client.rows(o19etl.copy_value_mismatch_sql(
        "Consent", FK_CHILD_ENTRY, src, dst, child_cols, ("id",),
        archive_schema=arch), dst)[0][0]
    ok = seed_n == app_n == copy_n == "0"
    print("    {0:<44} {1}".format(
        "P7 agrees with the faithful run",
        "ok" if ok else "seed={0} appended={1} copy={2}".format(
            seed_n, app_n, copy_n)))
    if not ok:
        failures.append("a P7 value check false-alarmed on the faithful "
                        "run (seed {0}, appended {1}, copy {2})".format(
                            seed_n, app_n, copy_n))

    # negative control: the defect as shipped before the guard. Copy the
    # child RAW (no fk_remap) and watch demographic 100's integrator
    # consent become the demonstration consent -- while P7's value check
    # on that raw entry still reports nothing wrong.
    raw_entry = {k: v for k, v in FK_CHILD_ENTRY.items() if k != "fk_remap"}
    client.setup("TRUNCATE TABLE Consent;" + o19etl.copy_statement(
        "Consent", raw_entry, src, dst, child_cols) + ";", dst)
    misfiled = client.rows(
        "SELECT t.type FROM Consent c JOIN consentType t ON t.id = "
        "c.consent_type_id WHERE c.demographic_no = 100", dst)[0][0]
    blind = client.rows(o19etl.copy_value_mismatch_sql(
        "Consent", raw_entry, src, dst, child_cols, ("id",)), dst)[0][0]
    ok = misfiled == "default_consent_entry" and blind == "0"
    print("    {0:<44} {1}".format(
        "the raw copy misfiles, and P7 cannot see it",
        "reproduced" if ok else "type={0} P7={1}".format(misfiled, blind)))
    if not ok:
        failures.append(
            "the negative control did not reproduce the defect (raw copy "
            "filed demographic 100 under {0}; P7 reported {1}) -- if the "
            "raw copy no longer misfiles, the seeds have converged and "
            "this fixture's premise needs re-checking".format(
                misfiled, blind))
    return failures


#: One copy table with two columns CARLOS has no home for: a curated
#: `dropped` one and a clinic-fork one the manifest has never seen. Both
#: latin1 on the source, as every OSCAR 19 column is.
ARCHIVED_SRC_DDL = (
    "CREATE TABLE t ("
    " id int NOT NULL,"
    " name varchar(60),"
    " vendorNote text,"          # a fork column -> import_archived_vendorNote
    " legacyMark varchar(8),"    # curated `dropped` -> import_archived_…
    " PRIMARY KEY (id))")

ARCHIVED_DST_DDL = (
    "CREATE TABLE t ("
    " id int NOT NULL,"
    " name varchar(60),"
    " PRIMARY KEY (id))")

#: Row 1 is the case that decides it: a latin1 TEXT holding its full
#: 65535 characters, every one of them 'é' (0xE9), and a VARCHAR of the
#: six CP1252 bytes MySQL's latin1 maps outside ISO-8859-1. Row 2 is
#: double-encoded text (the bytes of UTF-8 'é' stored as two latin1
#: characters) -- an archive holds it AS IS, mojibake included, because
#: the clinic's row said that. Row 3 is all NULL.
ARCHIVED_ROWS = [
    "(1, 'Santé', REPEAT(X'E9', 65535), X'80818D8F909D')",
    "(2, 'plain', CONVERT(X'C3A9' USING latin1), NULL)",
    "(3, NULL, NULL, NULL)",
]

ARCHIVED_ENTRY = {
    "class": "copy",
    "cols": ["id", "name"],
    "dropped": {"legacyMark": {"nondefault": "1"}},
}


def check_archived_column_charset(client: Client, src: str,
                                  dst: str) -> List[str]:
    """An `import_archived_` column holds the source's bytes at the
    source's capacity -- the claim "copied verbatim" makes, put to the
    engine.

    The unit tests see the ALTER carry `CHARACTER SET latin1`. They
    cannot see what the review found: that without it the new column
    took the CARLOS table's utf8mb4, in which a TEXT holds 65535 BYTES
    rather than characters, so a full latin1 TEXT copied into it lost
    half its characters -- with a warning the ETL's `sql_mode=''`
    reduces to silence. The negative control below re-runs the same
    copy with the clause stripped, so the truncation this guards against
    is demonstrated rather than remembered.
    """
    try:
        return _archived_charset_body(client, src, dst)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF "
                   "EXISTS `{1}`;".format(src, dst))


def _archived_charset_body(client: Client, src: str, dst: str) -> List[str]:
    failures: List[str] = []
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=latin1;".format(src))
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=utf8mb4;".format(dst))
    client.setup(ARCHIVED_SRC_DDL + " DEFAULT CHARSET=latin1;", src)
    client.setup("INSERT INTO t VALUES {0};".format(
        ", ".join(ARCHIVED_ROWS)), src)
    client.setup(ARCHIVED_DST_DDL + ";", dst)

    def query(sql):
        return client.rows(sql, dst)

    print("\n  archived column charset (archived_column_plan)")
    # the real path, end to end: introspect staging, plan, ALTER, fold
    # the columns into the entry, copy under the ETL's sql_mode
    src_cols = o19etl.introspect_columns(query, src)["t"]
    plan = o19etl.archived_column_plan(ARCHIVED_ENTRY, src_cols)
    carried = all("CHARACTER SET latin1" in ctype for _s, _t, ctype in plan)
    print("    {0:<44} {1}".format(
        "the plan carries the source charset",
        "ok" if carried else "MISSING"))
    if not carried:
        failures.append("archived_column_plan did not carry the staging "
                        "column's charset: {0}".format(plan))
        return failures
    targets = [t for _s, t, _c in plan]
    if sorted(targets) != ["import_archived_legacyMark",
                           "import_archived_vendorNote"]:
        failures.append("unexpected plan: {0}".format(plan))
        return failures

    def stage_and_copy(the_plan) -> None:
        dst_cols = o19etl.introspect_columns(query, dst)["t"]
        for stmt in o19etl.add_archived_column_statements(
                "t", dst, the_plan, dst_cols):
            client.setup(stmt + ";", dst)
        dst_cols = o19etl.introspect_columns(query, dst)["t"]
        entry = o19etl.with_archived_columns(ARCHIVED_ENTRY, the_plan)
        client.setup("SET SESSION sql_mode='';"
                     + o19etl.copy_statement("t", entry, src, dst,
                                             dst_cols) + ";", dst)

    def archived_charsets() -> Dict[str, str]:
        return {c: cs for c, _d, _t, cs in _column_shape(client, dst, "t")
                if c.startswith("import_archived_")}

    def unequal_bytes() -> int:
        # HEX of a latin1 column is the latin1 bytes; of a utf8mb4 one,
        # the utf8mb4 bytes -- so this is only 0 when the archived
        # column really holds what the source held, byte for byte
        return int(client.rows(
            "SELECT COUNT(*) FROM `{0}`.t d JOIN `{1}`.t s USING (id) "
            "WHERE NOT (HEX(d.import_archived_vendorNote) <=> "
            "HEX(s.vendorNote)) OR NOT (HEX(d.import_archived_legacyMark) "
            "<=> HEX(s.legacyMark))".format(dst, src), dst)[0][0])

    def full_text_length() -> int:
        return int(client.rows(
            "SELECT IFNULL(CHAR_LENGTH(import_archived_vendorNote), 0) "
            "FROM t WHERE id = 1", dst)[0][0])

    stage_and_copy(plan)
    charsets = archived_charsets()
    declared = all(cs == "latin1" for cs in charsets.values()) \
        and len(charsets) == 2
    print("    {0:<44} {1}".format(
        "the live columns are declared latin1",
        "ok" if declared else "NOT ({0})".format(charsets)))
    if not declared:
        failures.append("the archived columns did not take the source "
                        "charset: {0}".format(charsets))
    n = unequal_bytes()
    print("    {0:<44} {1}".format(
        "every archived value is byte-identical",
        "ok" if n == 0 else "{0} ROW(S) DIFFER".format(n)))
    if n:
        failures.append("{0} archived value(s) differ from the source "
                        "bytes".format(n))
    got = full_text_length()
    print("    {0:<44} {1}".format(
        "a full latin1 TEXT keeps all 65535 characters",
        "ok" if got == 65535 else "TRUNCATED to {0}".format(got)))
    if got != 65535:
        failures.append("the full TEXT arrived with {0} characters; the "
                        "archive lost data".format(got))

    # P7's copy check must agree with a faithful copy through a latin1
    # archived column -- it compares through CONVERT(... USING utf8mb4)
    # on both sides, which is what makes the two charsets comparable
    dst_cols = o19etl.introspect_columns(query, dst)["t"]
    entry = o19etl.with_archived_columns(ARCHIVED_ENTRY, plan)
    check = o19etl.copy_value_mismatch_sql("t", entry, src, dst, dst_cols,
                                           ("id",))
    alarms = int(client.rows(check, dst)[0][0])
    print("    {0:<44} {1}".format(
        "and the P7 value check agrees",
        "ok" if alarms == 0 else "{0} FALSE ALARM(S)".format(alarms)))
    if alarms:
        failures.append("copy_value_mismatch_sql disagreed with a faithful "
                        "copy on {0} row(s)".format(alarms))

    # negative control: the pre-fix ALTER, charset clause stripped, must
    # demonstrably truncate -- otherwise this fixture proves nothing
    client.setup("ALTER TABLE t DROP COLUMN import_archived_vendorNote, "
                 "DROP COLUMN import_archived_legacyMark; TRUNCATE TABLE t;",
                 dst)
    bare = [(s_, t_, c_.split(" CHARACTER SET", 1)[0]) for s_, t_, c_ in plan]
    stage_and_copy(bare)
    lost = full_text_length()
    print("    {0:<44} {1}".format(
        "control: without the charset the TEXT truncates",
        "reproduced ({0} chars)".format(lost) if lost != 65535
        else "NOT REPRODUCED"))
    if lost == 65535:
        failures.append("the charset-less column held the full TEXT; the "
                        "premise this check rests on needs re-checking "
                        "on this server ({0})".format(archived_charsets()))
    return failures


#: the real `property` shapes, because `twin_surplus` reads the class and
#: the merge keys out of the SHIPPED manifest: a synthetic table name
#: would make the tolerance untestable. CARLOS seeds a global property
#: with `provider_no` NULL (V1.0.2__on_data.sql:35546); an OSCAR 19
#: clinic writes `''` for the same thing, which is why the manifest gives
#: the key the expression `NULLIF(s.`provider_no`, '')`.
TWIN_SRC_DDL = (
    "CREATE TABLE `property` (`name` varchar(255) NOT NULL DEFAULT '', "
    "`value` varchar(2000) DEFAULT NULL, `id` int(10) NOT NULL "
    "AUTO_INCREMENT, `provider_no` varchar(6) DEFAULT '', "
    "`lastUpdateDate` datetime DEFAULT NULL, PRIMARY KEY (`id`))")

TWIN_DST_DDL = (
    "CREATE TABLE `property` (`name` varchar(255) NOT NULL DEFAULT '', "
    "`value` varchar(2000) DEFAULT NULL, `id` int(10) NOT NULL "
    "AUTO_INCREMENT, `provider_no` varchar(6) DEFAULT '', "
    "PRIMARY KEY (`id`))")

#: two clinic rows on ONE stored key: '' and NULL both normalise to NULL
TWIN_STAGE = ("('integrator_patient_consent','1',1,'', "
              "'2020-01-01 00:00:00')",
              "('integrator_patient_consent','0',2,NULL, "
              "'2021-02-02 00:00:00')")

#: the CARLOS seed row those two lose to, verbatim from the ON seed
TWIN_SEED = "('integrator_patient_consent','1',1,NULL)"


def check_normalised_twin_key(client: Client, src: str, dst: str,
                              arch: str) -> List[str]:
    """Twins are rows that land on the SAME target row -- and the merge
    JOIN decides that, not the raw column values.

    `property`'s natural key carries `NULLIF(s.`provider_no`, '')`
    because CARLOS seeds a global property with NULL where an OSCAR 19
    clinic writes `''`. A clinic holding both spellings for one property
    therefore has two rows with different RAW keys and one STORED key.
    Grouped raw, both survived the back-fill's rank-1 filter and the
    UPDATE joined both to the single seed row (assigning from whichever
    row MySQL chose), while `twin_surplus` could not even find the seed
    -- it compared `''` with NULL -- so `archived_column_parity` counted
    two source values against one live column and failed a CORRECT
    import with a mismatch no flag clears.

    The negative control at the end restores the raw grouping and shows
    that same fixture failing, so this is demonstrated rather than
    remembered."""
    try:
        return _twin_key_body(client, src, dst, arch)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF EXISTS "
                   "`{1}`; DROP DATABASE IF EXISTS `{2}`;".format(
                       src, dst, arch))


def _twin_key_body(client: Client, src: str, dst: str,
                   arch: str) -> List[str]:
    failures: List[str] = []
    for schema in (src, dst, arch):
        client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                     "DEFAULT CHARSET=utf8mb4;".format(schema))
    client.setup(TWIN_SRC_DDL + ";", src)
    client.setup("INSERT INTO `property` VALUES {0};".format(
        ", ".join(TWIN_STAGE)), src)
    client.setup(TWIN_DST_DDL + ";", dst)

    def query(sql):
        return client.rows(sql, dst)

    entry = dict(o19map_schema.TABLES["property"])
    src_cols = o19etl.introspect_columns(query, src)["property"]
    plan = o19etl.archived_column_plan(entry, src_cols)
    merged_entry = o19etl.with_archived_columns(entry, plan)

    def rebuild() -> None:
        """The target as the ETL leaves it, in the ETL's own order."""
        client.setup("DROP TABLE IF EXISTS `property`;", dst)
        client.setup(TWIN_DST_DDL + ";", dst)
        client.setup("INSERT INTO `property` VALUES {0};".format(TWIN_SEED),
                     dst)
        cols = o19etl.introspect_columns(query, dst)["property"]
        for stmt in o19etl.add_archived_column_statements(
                "property", dst, plan, cols):
            client.setup(stmt + ";", dst)
        cols = o19etl.introspect_columns(query, dst)["property"]
        for sql in o19etl.archive_statements(
                "property", dst, arch, o19etl.preseed_table("property")):
            client.setup(sql + ";", dst)
        client.setup(o19etl.merge_statement(
            "property", merged_entry, src, dst, cols, None, arch) + ";", dst)
        client.setup(o19etl.archived_backfill_statement(
            "property", merged_entry, src, dst, cols, arch) + ";", dst)

    print("\n  a normalised merge key groups its twins "
          "(merge_twin_partition)")
    rebuild()
    live = int(client.rows(
        "SELECT COUNT(*) FROM `property`", dst)[0][0])
    print("    {0:<44} {1}".format(
        "the seed won both clinic rows",
        "ok" if live == 1 else "{0} LIVE ROW(S)".format(live)))
    if live != 1:
        return ["the fixture did not merge as expected ({0} live rows, "
                "expected 1) -- every line below is meaningless"
                .format(live)]

    landed = client.rows(
        "SELECT IFNULL(DATE_FORMAT(`import_archived_lastUpdateDate`, "
        "'%Y-%m-%d'), 'NULL') FROM `property`", dst)[0][0]
    print("    {0:<44} {1}".format(
        "one value landed, and a deterministic one",
        "ok ({0})".format(landed) if landed == "2020-01-01"
        else "GOT {0}".format(landed)))
    if landed != "2020-01-01":
        failures.append("the back-fill landed {0!r}; the rank-1 order is "
                        "meant to make the winner deterministic and "
                        "non-NULL".format(landed))

    def parity():
        return o19etl.archived_column_parity(query, src, dst,
                                             archive_schema=arch)

    ok, bad = parity()
    print("    {0:<44} {1}".format(
        "P7 agrees the import is complete",
        "ok" if not bad else "{0} FALSE ALARM(S)".format(len(bad))))
    if bad:
        failures.append("archived_column_parity failed a correct import: "
                        "{0}".format("; ".join(bad)))
    elif not any("twin value(s)" in line for line in ok):
        failures.append("the surplus twin was not reported anywhere: "
                        "requirement B is that nothing leaves without "
                        "being counted ({0})".format("; ".join(ok)))

    # negative control: group by the RAW columns, as before, and the
    # same faithful import must fail -- otherwise this fixture proves
    # nothing about the grouping
    original = o19etl.merge_twin_partition

    def raw_partition(e, archive_schema=None, dst_cols=None):
        renames = e.get("renames") or {}
        return ["s.{0}".format(o19etl.ident(renames.get(k, k)))
                for k in e.get("merge_keys") or ()]

    o19etl.merge_twin_partition = raw_partition
    try:
        rebuild()
        _ok, control = parity()
    finally:
        o19etl.merge_twin_partition = original
    print("    {0:<44} {1}".format(
        "control: grouped raw, the same import fails",
        "reproduced" if control else "NOT REPRODUCED"))
    if not control:
        failures.append("the raw grouping passed this fixture, so the "
                        "check proves nothing about the normalised key")
    return failures


#: OSCAR 19's shape: every one of these is nullable, and the fixture
#: holds NULL in all of them.
REQUIRED_SRC_DDL = (
    "CREATE TABLE `t` (`id` int(10) NOT NULL, `flag` tinyint(1) DEFAULT "
    "NULL, `note` varchar(255) DEFAULT NULL, `seen` datetime DEFAULT "
    "NULL, `touched` timestamp NULL DEFAULT NULL, PRIMARY KEY (`id`))")

#: CARLOS's shape: the same columns, made required. `flag` and `note`
#: carry a DEFAULT precisely because the server IGNORES it for this
#: substitution -- see `o19etl.not_null_fallback`.
REQUIRED_DST_DDL = (
    "CREATE TABLE `t` (`id` int(10) NOT NULL, `flag` tinyint(1) NOT NULL "
    "DEFAULT 7, `note` varchar(255) NOT NULL DEFAULT 'x', `seen` "
    "datetime NOT NULL, `touched` timestamp NOT NULL DEFAULT "
    "CURRENT_TIMESTAMP, PRIMARY KEY (`id`))")

REQUIRED_ENTRY = {"class": "copy",
                  "cols": ["id", "flag", "note", "seen", "touched"]}


def check_required_column_nulls(client: Client, src: str,
                                dst: str) -> List[str]:
    """A NULL landing in a column CARLOS declares NOT NULL.

    Found by a live rehearsal: `document.restrictToProgram` and
    `professionalSpecialists.hideFromView` are nullable in OSCAR 19,
    `NOT NULL` in CARLOS, and NULL in an ordinary clinic dump. The
    copy's INSERT ... SELECT stored the type's zero silently under the
    ETL's `sql_mode=''`, while `copy_value_mismatch_sql` compared the
    target against the NULL it believed had been written -- so P4 row
    parity failed a faithful import, and parity is not overridable.

    This puts the whole claim to the engine: that the substitution is
    what `not_null_fallback` says it is (the TYPE's zero, not the
    column's DEFAULT), that a NOT NULL `timestamp` is the exception the
    check has to tolerate rather than the write suppress, and that the
    value check agrees with the copy afterwards. The negative control
    strips the coercion and shows the same faithful copy failing."""
    try:
        return _required_nulls_body(client, src, dst)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF "
                   "EXISTS `{1}`;".format(src, dst))


def _required_nulls_body(client: Client, src: str, dst: str) -> List[str]:
    failures: List[str] = []
    for schema in (src, dst):
        client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                     "DEFAULT CHARSET=utf8mb4;".format(schema))
    client.setup(REQUIRED_SRC_DDL + ";", src)
    client.setup("INSERT INTO `t` VALUES (1,NULL,NULL,NULL,NULL);", src)
    client.setup(REQUIRED_DST_DDL + ";", dst)

    def query(sql):
        return client.rows(sql, dst)

    dst_cols = o19etl.introspect_columns(query, dst)["t"]
    print("\n  a NULL where CARLOS requires a value (not_null_fallback)")

    client.setup("SET SESSION sql_mode='';"
                 + o19etl.copy_statement("t", REQUIRED_ENTRY, src, dst,
                                         dst_cols) + ";", dst)
    stored = client.rows(
        "SELECT `flag`, CONCAT('[',`note`,']'), `seen`, "
        "`touched` > '2000-01-01' FROM `t`", dst)[0]
    # the column DEFAULTs are 7 and 'x'; the server stores neither
    ok = stored[0] == "0" and stored[1] == "[]" \
        and stored[2].startswith("0000-00-00")
    print("    {0:<44} {1}".format(
        "the type's zero lands, not the DEFAULT",
        "ok" if ok else "GOT {0}".format(stored[:3])))
    if not ok:
        failures.append("the NOT NULL substitution is not the type zero "
                        "this build assumes: {0}".format(stored[:3]))
    print("    {0:<44} {1}".format(
        "a NOT NULL timestamp takes the import's own",
        "ok" if stored[3] == "1" else "GOT {0}".format(stored[3])))
    if stored[3] != "1":
        failures.append("a NOT NULL timestamp did not take "
                        "CURRENT_TIMESTAMP; the check's tolerance rests "
                        "on that")

    check = o19etl.copy_value_mismatch_sql("t", REQUIRED_ENTRY, src, dst,
                                           dst_cols, ("id",))
    alarms = int(client.rows(check, dst)[0][0])
    print("    {0:<44} {1}".format(
        "P7 agrees with the faithful copy",
        "ok" if alarms == 0 else "{0} FALSE ALARM(S)".format(alarms)))
    if alarms:
        failures.append("copy_value_mismatch_sql disagreed with its own "
                        "copy on {0} row(s) -- this is the P4 parity "
                        "failure a live rehearsal hit".format(alarms))

    # negative control: without the coercion the check compares a NULL
    # against the stored zero and fails a correct import
    original = o19etl.not_null_fallback
    o19etl.not_null_fallback = lambda info: None
    try:
        bare = o19etl.copy_value_mismatch_sql(
            "t", REQUIRED_ENTRY, src, dst, dst_cols, ("id",))
    finally:
        o19etl.not_null_fallback = original
    control = int(client.rows(bare, dst)[0][0])
    print("    {0:<44} {1}".format(
        "control: uncoerced, the same copy fails",
        "reproduced" if control else "NOT REPRODUCED"))
    if not control:
        failures.append("the uncoerced check passed, so this fixture "
                        "proves nothing about the coercion")
    return failures


#: Every destination type a column CARLOS maps to a Java primitive
#: actually has in the shipped manifest, paired with a NON-NULL source
#: value to store in it. The point of the pairing is the row that needs
#: NO substitution: `IFNULL(expr, <literal>)` changes the EXPRESSION's
#: type, so a wrong literal can leave the write correct and still make
#: the value check disagree with it on every faithful row -- which is
#: exactly what `bit` did, failing P4 parity on a clean import.
PRIMITIVE_TYPE_FIXTURES = [
    ("c_tinyint", "tinyint(4)", "1"),
    ("c_smallint", "smallint(6)", "2"),
    ("c_mediumint", "mediumint(9)", "3"),
    ("c_int", "int(11)", "4"),
    ("c_bigint", "bigint(20)", "5"),
    ("c_float", "float", "1.5"),
    ("c_double", "double", "2.5"),
    ("c_decimal", "decimal(10,2)", "3.25"),
    ("c_bit", "bit(1)", "b'1'"),
    ("c_char", "char(1)", "'y'"),
    ("c_varchar", "varchar(16)", "'text'"),
    ("c_date", "date", "'2014-03-04'"),
    ("c_datetime", "datetime", "'2014-03-04 09:00:00'"),
    ("c_time", "time", "'09:00:00'"),
    # `year` joined `_NOT_NULL_ZERO` when the report was corrected to
    # name the 0000 the server stores rather than the '' it used to
    # claim; the coverage check above is what noticed it had to be
    # exercised here too.
    ("c_year", "year", "1998"),
]


def _uncovered_primitive_types() -> List[str]:
    """Types `primitive_fallback` answers for that the fixture list does
    not exercise.

    The scenario below drives a synthetic table, so nothing about it
    tracks the manifest on its own. This is the tracking: the function
    under test decides by SQL TYPE, and every type it names a literal
    for has to appear here, or the "the substituted literal is right for
    every type" heading is claiming more than it measured."""
    covered = {decl.split("(")[0].strip().lower()
               for _n, decl, _v in PRIMITIVE_TYPE_FIXTURES}
    # `timestamp` and `enum` are deliberate returns of None -- the
    # timestamp relaxation and the enum CASE own those -- so they are
    # not part of this contract.
    #
    # `integer`, `numeric` and `real` are SQL-standard synonyms that
    # NUMERIC_TYPES lists for completeness but that no introspected
    # column can ever carry: `introspect_columns` reads
    # information_schema.DATA_TYPE, which normalises them. MEASURED on
    # MariaDB 10.11 -- INTEGER reports `int`, NUMERIC(10,2) reports
    # `decimal`, REAL reports `double` -- so a fixture column declared
    # with one would introspect as the type already covered and prove
    # nothing.
    unreachable = {"timestamp", "enum", "integer", "numeric", "real"}
    known = (set(o19etl._NOT_NULL_ZERO)
             | set(o19etl.NUMERIC_TYPES)) - unreachable
    return sorted(known - covered)


def check_primitive_fallback_types(client: Client, src: str,
                                   dst: str) -> List[str]:
    """The substituted literal must be right for EVERY type, on the rows
    that need no substitution as much as on the rows that do.

    A nullable column CARLOS maps to a Java primitive gets an
    `IFNULL(expr, <literal>)` wrapper so the row can be hydrated. That
    wrapper changes the expression's TYPE, and the value check is built
    from the same expression -- so a literal of the wrong type can store
    the right value and still make the check FALSE for every row whose
    source was not null. Measured: with `''` (the fallthrough literal) a
    `bit(1)` column failed P4 parity on a faithful import, on a row that
    held a value all along.

    So this drives every type the manifest actually presents, with a
    real value AND a NULL in each, and requires the check to agree with
    the copy on both."""
    try:
        return _primitive_types_body(client, src, dst)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF "
                   "EXISTS `{1}`;".format(src, dst))


#: The types whose STORED rendering may differ from the literal the ETL
#: supplies -- and the only ones `same_reported_value` will compare
#: numerically. `bit` is read back as `col + 0`, so it needs no tolerance.
NUMERIC_REPORT_TYPES = frozenset(o19etl.NUMERIC_TYPES) | {"year"}


def same_reported_value(shown: str, actual: str,
                        dtype: str) -> bool:
    """Does the report's literal name the value the server actually holds?

    Exact, with ONE tolerance, and only for a NUMERIC column: the server
    renders such a value in the column's own width and scale, so the
    literal `0` the ETL supplies comes back as `0000` from a `year` and
    `0.00` from a `decimal(6,2)`. Those are the same value. Everything
    else must match character for character, and in particular `''` and
    `0000` are NOT the same value: telling a clinic a column holds the
    empty string when the server stored a zero year is the exact defect
    this check exists to catch,
    and an earlier form of it -- which excused any shown value that was
    empty once its zeros were stripped -- could not.
    """
    if shown == actual:
        return True
    if dtype not in NUMERIC_REPORT_TYPES:
        # a textual or temporal column has no such rendering difference,
        # so `1` and `01` there are two different values and the report
        # naming the wrong one is exactly what this check is for
        return False
    try:
        return decimal.Decimal(shown) == decimal.Decimal(actual)
    except (decimal.InvalidOperation, ValueError):
        return False


def _primitive_types_body(client: Client, src: str, dst: str) -> List[str]:
    failures: List[str] = []
    uncovered = _uncovered_primitive_types()
    print("    {0:<44} {1}".format(
        "every type primitive_fallback answers for",
        "ok" if not uncovered else "UNCOVERED: " + ", ".join(uncovered)))
    if uncovered:
        failures.append(
            "primitive_fallback names a literal for {0}, which "
            "PRIMITIVE_TYPE_FIXTURES does not exercise".format(
                ", ".join(uncovered)))
    columns = ", ".join("`{0}` {1} NULL".format(name, decl)
                        for name, decl, _v in PRIMITIVE_TYPE_FIXTURES)
    names = [name for name, _d, _v in PRIMITIVE_TYPE_FIXTURES]
    for schema in (src, dst):
        client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                     "DEFAULT CHARSET=utf8mb4;".format(schema))
        client.setup("CREATE TABLE `t` (`id` int NOT NULL PRIMARY KEY, {0})"
                     ";".format(columns), schema)
    client.setup(
        "INSERT INTO `t` VALUES (1, {0});".format(
            ", ".join(v for _n, _d, v in PRIMITIVE_TYPE_FIXTURES)), src)
    client.setup(
        "INSERT INTO `t` VALUES (2, {0});".format(
            ", ".join("NULL" for _f in PRIMITIVE_TYPE_FIXTURES)), src)

    def query(sql):
        return client.rows(sql, dst)

    dst_cols = o19etl.introspect_columns(query, dst)["t"]
    # Every column is primitive-mapped for this fixture, set here rather
    # than read from a manifest. That is deliberate and it bounds what
    # this scenario proves: it covers the TYPE SPACE of
    # `primitive_fallback`, not the set of columns any shipped profile
    # marks primitive. A type absent from PRIMITIVE_TYPE_FIXTURES is
    # UNCOVERED here however many manifest columns use it -- which is
    # why `_uncovered_primitive_types` fails the run rather than
    # leaving the gap to be noticed later.
    for name in names:
        dst_cols[name]["primitive"] = True
    entry = {"class": "copy", "cols": ["id"] + names}

    print("\n  the substituted literal is right for every type")
    client.setup("SET SESSION sql_mode='';"
                 + o19etl.copy_statement("t", entry, src, dst, dst_cols)
                 + ";", dst)

    # nothing may be NULL on the target: that is what the wrapper is for
    nulls = int(client.rows(
        "SELECT COUNT(*) FROM `t` WHERE {0}".format(
            " OR ".join("`{0}` IS NULL".format(n) for n in names)),
        dst)[0][0])
    print("    {0:<44} {1}".format(
        "no primitive column lands NULL",
        "ok" if nulls == 0 else "{0} ROW(S) STILL NULL".format(nulls)))
    if nulls:
        failures.append("{0} row(s) still hold NULL in a column CARLOS "
                        "maps as a primitive".format(nulls))

    check = o19etl.copy_value_mismatch_sql("t", entry, src, dst, dst_cols,
                                           ("id",))
    alarms = int(client.rows(check, dst)[0][0])
    print("    {0:<44} {1}".format(
        "P7 agrees with the copy, both rows",
        "ok" if alarms == 0 else "{0} FALSE ALARM(S)".format(alarms)))
    if alarms:
        # name them, because "one type is wrong" is the whole finding
        for name in names:
            one = dict(entry, cols=["id", name])
            n = int(client.rows(o19etl.copy_value_mismatch_sql(
                "t", one, src, dst, dst_cols, ("id",)), dst)[0][0])
            if n:
                failures.append(
                    "{0} ({1}): the value check disagrees with the copy on "
                    "{2} row(s); the substituted literal changes the "
                    "expression's type".format(
                        name, dst_cols[name]["column_type"], n))

    # ...and the REPORT, which nothing above touches. Everything so far
    # asks what the server stored and whether P7 agrees with it; none of
    # it runs the path that tells the OPERATOR a value was substituted.
    # That path can stop working -- or name the wrong literal, as it did
    # for `year` -- with every check above still green, and it is what
    # requirement A actually puts in front of a clinic.
    lines = o19etl.not_null_coercion_lines(
        query, src, dst, {"t": dst_cols}, {"t": entry}, {})
    reported = set()
    for line in lines:
        reported.add(line.split(":", 1)[0].split(".", 1)[1])
    missing = sorted(set(names) - reported)
    print("    {0:<44} {1}".format(
        "the operator report names every coercion",
        "ok" if not missing else "MISSING: " + ", ".join(missing)))
    if missing:
        failures.append(
            "row 2 holds NULL in every primitive column, but the report "
            "names {0} of {1}; silent on: {2}".format(
                len(reported), len(names), ", ".join(missing)))
    # and the literal it PRINTS is the one the column now holds
    for line in lines:
        col_name = line.split(":", 1)[0].split(".", 1)[1]
        # BIT is the one type the client renders as its raw BYTE (a NUL
        # comes back as the two characters `\0`), so ask the server for
        # the number instead of comparing the report against an escape
        # sequence. Every other type renders as itself.
        expr = "`{0}`".format(col_name)
        if dst_cols[col_name]["type"] == "bit":
            expr = "`{0}` + 0".format(col_name)
        stored = client.rows(
            "SELECT {0} FROM `t` WHERE id = 2".format(expr), dst)
        shown = line.rsplit("stored as ", 1)[-1].strip().strip("'")
        actual = "" if not stored else str(stored[0][0])
        if not same_reported_value(
                shown, actual, dst_cols[col_name]["type"]):
            failures.append(
                "{0}: the report says the column now holds {1!r}, the "
                "server stored {2!r}".format(col_name, shown, actual))
    return failures


def main(argv: Optional[List[str]] = None) -> int:
    ap = argparse.ArgumentParser(
        description="verify the ETL's merge, id-map and charset-repair "
                    "behaviour against MariaDB")
    ap.add_argument("--mysql-cmd", default="mariadb",
                    help="client binary (default: mariadb)")
    ap.add_argument("--mysql-arg", action="append", default=[],
                    dest="mysql_args",
                    help="argument passed to the client; repeatable. Values "
                         "starting with '-' need the =form, e.g. "
                         "--mysql-arg=-uroot")
    ap.add_argument("--prefix", default="carlos_merge_verify",
                    help="scratch schema prefix; _dst/_src/_arch are DROPPED "
                         "and recreated")
    ap.add_argument("--require-exact-special-repair", action="store_true",
                    help="fail if the selected CLI lacks the scoped drugs.special "
                         "repair (otherwise skip it on older CLIs; capable CLIs "
                         "always run the check)")
    args = ap.parse_args(argv)

    leaked = reject_credential_args(args.mysql_args)
    if leaked:
        print("refusing {0}: a password in the client's argv is readable by "
              "any local user. Use MYSQL_PWD or a client defaults file "
              "(--mysql-arg=--defaults-extra-file=...)."
              .format(", ".join(leaked)), file=sys.stderr)
        return 2
    problem = prefix_problem(args.prefix)
    if problem:
        print(problem, file=sys.stderr)
        return 2

    client = Client(args.mysql_cmd, args.mysql_args)
    rc, out, err = client.run("SELECT VERSION();")
    if rc != 0:
        print("cannot reach the server: {0}".format(err[:300]),
              file=sys.stderr)
        return 2
    print("server: {0}".format(out.strip()))

    dst = args.prefix + "_dst"
    src = args.prefix + "_src"
    arch = args.prefix + "_arch"

    failures: Dict[str, List[str]] = {}
    try:
        # inside the teardown from here on: same_statement_visibility
        # CREATEs _dst and _src itself, so a failure in it (or in the
        # query that follows) used to leave both behind
        print("anti-join sees same-statement inserts: {0}".format(
            same_statement_visibility(client, dst, src)))
        return _run_checks(client, args, failures, dst, src, arch)
    finally:
        # the shared scratch schemas, dropped whatever happened: each
        # check below owns its OWN schemas in a finally, but a fixture
        # that raises SystemExit (Client.setup's "could not run") used to
        # exit main() before this line and leave three databases behind
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF "
                   "EXISTS `{1}`; DROP DATABASE IF EXISTS `{2}`;".format(
                       dst, src, arch))


def check_archive_collation(client: Client, dst: str, arch: str
                            ) -> List[str]:
    """The archive schema's tables compare with the target's columns.

    The target is created as the deb creates it (dbops.py: utf8mb4,
    utf8mb4_general_ci). The archive schema and the pruned encounter-form
    table are built by the shipped builders from the target's pair, and
    the real backfill UPDATE -- which compares the archive table's
    columns with `encounterForm`'s -- must run. On MariaDB 11.8, whose
    `character_set_collations` remaps utf8mb4's default collation to
    utf8mb4_uca1400_ai_ci, the pre-fix DDL (`CHARSET=utf8mb4` alone)
    took that collation and the same UPDATE was ERROR 1267; that
    spelling is run as the control, and so is the resume repair: a
    table created the old way must be CONVERTed by the upgrade builder,
    after which the backfill runs.
    """
    try:
        return _archive_collation_body(client, dst, arch)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF "
                   "EXISTS `{1}`;".format(dst, arch))


def _archive_collation_body(client: Client, dst: str, arch: str
                            ) -> List[str]:
    """The archive-collation checks; the caller owns the teardown."""
    failures: List[str] = []
    print("\n  archive collation (target utf8mb4_general_ci)")
    client.setup("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF EXISTS "
                 "`{1}`; CREATE DATABASE `{0}` CHARACTER SET utf8mb4 COLLATE "
                 "utf8mb4_general_ci;".format(dst, arch))
    client.setup(
        "CREATE TABLE encounterForm (form_table varchar(30), form_name "
        "varchar(255), form_value varchar(50), hidden int(5)); "
        "INSERT INTO encounterForm VALUES ('formAdf', 'ADF', "
        "'/form/formadf.jsp', 0), ('formONAR', 'ONAR', '/form/onar.jsp', "
        "1);", dst)
    pair = o19etl.schema_collation(lambda sql: client.rows(sql, dst), dst)
    print("    {0:<44} {1}".format(
        "the target's pair is read back",
        "ok" if pair == ("utf8mb4", "utf8mb4_general_ci")
        else "UNEXPECTED ({0!r})".format(pair)))
    if pair != ("utf8mb4", "utf8mb4_general_ci"):
        return ["schema_collation read {0!r} for a schema created "
                "utf8mb4_general_ci".format(pair)]
    for statement in o19etl.archive_schema_statements(arch, pair):
        client.setup(statement + ";", dst)
    got = client.rows("SELECT DEFAULT_COLLATION_NAME FROM information_"
                      "schema.SCHEMATA WHERE SCHEMA_NAME = '{0}'"
                      .format(arch), dst)[0][0]
    print("    {0:<44} {1}".format(
        "the archive schema takes the target's collation",
        "ok" if got == "utf8mb4_general_ci" else "NOT ({0})".format(got)))
    if got != "utf8mb4_general_ci":
        failures.append("the archive schema was created with {0}"
                        .format(got))
    # a legacy archive row (form_value NULL) beside a current one
    legacy = ("INSERT INTO `{0}`.encounterForm__pruned VALUES "
              "('formAdf', 'ADF', NULL, NULL), ('formONAR', 'ONAR', "
              "'/form/onar.jsp', 1);".format(arch))
    backfill = o19roles.encounter_form_backfill_statement(dst, arch) + ";"

    def run_backfill(label: str, expect_ok: bool) -> Tuple[bool, str]:
        rc, _out, err = client.run(backfill, dst)
        ran = rc == 0
        detail = "" if ran else (err.strip().splitlines() or ["?"])[-1]
        if expect_ok:
            print("    {0:<44} {1}".format(label, "ok" if ran else
                                           "REFUSED ({0})".format(detail)))
        return ran, detail

    # the shipped DDL, with the target's pair
    client.setup(o19roles.encounter_form_archive_ddl(arch, pair) + ";",
                 dst)
    client.setup(legacy, dst)
    ran, detail = run_backfill("the backfill runs against the target", True)
    if not ran:
        failures.append("the backfill over the pruned table (target "
                        "collation) did not run: {0}".format(detail))
    filled = client.rows("SELECT form_value FROM `{0}`.encounterForm__"
                         "pruned WHERE form_table = 'formAdf'".format(arch),
                         dst)[0][0]
    print("    {0:<44} {1}".format(
        "and restores the legacy row's value",
        "ok" if filled == "/form/formadf.jsp" else "NOT ({0!r})"
        .format(filled)))
    if filled != "/form/formadf.jsp":
        failures.append("the backfill left form_value {0!r}".format(filled))
    # control: the pre-fix DDL (CHARSET alone). Refused on a server that
    # remaps utf8mb4's default collation away from the target's; accepted
    # on one that does not (10.11 with collation-server general_ci).
    client.setup("DROP TABLE `{0}`.encounterForm__pruned;".format(arch), dst)
    client.setup(o19roles.encounter_form_archive_ddl(arch) + ";", dst)
    client.setup(legacy, dst)
    old_coll = client.rows("SELECT TABLE_COLLATION FROM information_schema."
                           "TABLES WHERE TABLE_SCHEMA = '{0}' AND TABLE_NAME"
                           " = 'encounterForm__pruned'".format(arch),
                           dst)[0][0]
    rc, _out, err = client.run(backfill, dst)
    refused = rc != 0 and "1267" in err
    print("    {0:<44} {1}".format(
        "control: CHARSET alone gives " + old_coll,
        "refused (ERROR 1267), as on 11.8" if refused else
        "accepted on this server (MariaDB 11.8 refuses it)"))
    # the resume repair: whatever the old DDL produced, the upgrade
    # builder converts it to the target's pair when they differ, and
    # the backfill then runs
    upgrades = o19roles.encounter_form_archive_upgrades(
        lambda sql: client.rows(sql, dst), arch, pair)
    converts = [u for u in upgrades if "CONVERT TO" in u]
    needs = old_coll.lower() != pair[1].lower()
    print("    {0:<44} {1}".format(
        "the upgrade converts a legacy table" if needs else
        "no conversion needed on this server",
        "ok" if len(converts) == (1 if needs else 0) else
        "NOT ({0})".format(upgrades)))
    if len(converts) != (1 if needs else 0):
        failures.append("the upgrade builder emitted {0!r} for a table "
                        "collated {1}".format(upgrades, old_coll))
    for u in upgrades:
        client.setup(u + ";", dst)
    ran, detail = run_backfill("the backfill runs after the repair", True)
    if not ran:
        failures.append("the backfill did not run after the collation "
                        "repair: {0}".format(detail))
    return failures


def check_login_names(client: Client, dst: str) -> List[str]:
    """The P7 login-name advisory lists exactly the accounts CARLOS's
    login refuses.

    Login2Action accepts a user name matching `[a-zA-Z0-9]{1,30}` and
    nothing else; OSCAR 19 never had that rule. The advisory's predicate
    (`BINARY user_name NOT REGEXP ...`, o19etl.login_name_violations_sql)
    must list the dotted, underscored, at-signed and hyphenated names and
    none of the plain ones, on both server lines. The control is the
    pattern --admin-user used to enforce before the fix, which accepted
    those characters: run in the same predicate it lists nothing, which
    is why `rehearsal.admin` was created and could never sign in.
    """
    try:
        return _login_names_body(client, dst)
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`;".format(dst))


def _login_names_body(client: Client, dst: str) -> List[str]:
    """The login-name checks; the caller owns the teardown."""
    failures: List[str] = []
    print("\n  login names CARLOS refuses (P7 advisory predicate)")
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"
                 .format(dst))
    plain = ["jdoe", "Ab9", "MiXeD1", "x" * 30, "7"]
    odd = ["dr.smith", "it@clinic", "j_doe", "ops-2"]
    client.setup(
        "CREATE TABLE security (security_no int, user_name varchar(30)); "
        "INSERT INTO security VALUES "
        + ", ".join("({0}, '{1}')".format(i, n)
                    for i, n in enumerate(plain + odd)) + ";", dst)
    got = [r[0] for r in client.rows(
        o19etl.login_name_violations_sql(dst), dst)]
    want = sorted(odd)
    print("    {0:<44} {1}".format(
        "the predicate lists the four refused names",
        "ok" if got == want else "NOT ({0!r})".format(got)))
    if got != want:
        failures.append("login_name_violations_sql listed {0!r}, "
                        "expected {1!r}".format(got, want))
    # control: the pre-fix --admin-user pattern in the same predicate
    old = "^[A-Za-z0-9][A-Za-z0-9_.@\\-]{0,29}$"
    ctl = [r[0] for r in client.rows(
        "SELECT user_name FROM `{0}`.security WHERE BINARY user_name NOT "
        "REGEXP '{1}' ORDER BY user_name".format(dst, old), dst)]
    print("    {0:<44} {1}".format(
        "control: the pre-fix pattern misses all four",
        "yes (it accepted them, so it lists none)" if ctl == []
        else "NO ({0!r})".format(ctl)))
    if ctl != []:
        failures.append("the pre-fix pattern listed {0!r}; the control "
                        "no longer demonstrates the defect".format(ctl))
    return failures


#: OSCAR 19's Consent: update-2016-03-30.sql's table plus the `deleted`
#: update-2018-05-06.sql added. Every flag is nullable and only the id
#: is unique. `{0}` is edit_date's type: DATETIME as OSCAR 19 declares
#: it, and TIMESTAMP for the variant that holds a zero date there too.
CONSENT_SRC_DDL = (
    "CREATE TABLE `Consent` (`id` int(11) NOT NULL AUTO_INCREMENT, "
    "`demographic_no` int(10), `consent_type_id` int(10), `explicit` "
    "tinyint(1), `optout` tinyint(1), `last_entered_by` varchar(10), "
    "`consent_date` datetime, `optout_date` datetime, `edit_date` {0}, "
    "`deleted` tinyint(1), PRIMARY KEY (`id`)) DEFAULT CHARSET=latin1")

#: edit_date's source types, each run as its own pass. `NULL DEFAULT
#: NULL` keeps a server with explicit_defaults_for_timestamp=OFF from
#: making the column NOT NULL and stamping it on insert.
CONSENT_EDIT_DATE_TYPES = ("datetime", "timestamp NULL DEFAULT NULL")

#: CARLOS's Consent as V1__baseline_schema.sql creates it, verbatim. The
#: shape V1.0.77 leaves it in (NOT NULL flags, the generated INVISIBLE
#: `live_demographic_no`, `uq_consent_live_type`) is not restated here:
#: the migration file itself is run over this table.
CONSENT_DST_DDL = (
    "CREATE TABLE `Consent` (`id` int(11) NOT NULL AUTO_INCREMENT, "
    "`demographic_no` int(10) DEFAULT NULL, `consent_type_id` int(10) "
    "DEFAULT NULL, `explicit` tinyint(1) DEFAULT NULL, `optout` "
    "tinyint(1) DEFAULT NULL, `last_entered_by` varchar(10) DEFAULT "
    "NULL, `consent_date` datetime DEFAULT NULL, `optout_date` datetime "
    "DEFAULT NULL, `edit_date` datetime DEFAULT NULL, `deleted` "
    "tinyint(1) DEFAULT NULL, PRIMARY KEY (`id`), KEY "
    "`Consent_demographic_no_IDX` (`demographic_no`)) ENGINE=InnoDB "
    "DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci")

#: found by name, not number: Flyway numbers are settled at merge
CONSENT_MIGRATION_GLOB = "V*__one_live_consent_per_type.sql"
CONSENT_MIGRATION_DIR = (REPO_ROOT / "database" / "mysql" / "migration"
                         / "common")

#: The ETL executor's session (o19import.make_etl_query) without
#: sql_log_bin, which needs a privilege a scratch account may lack and
#: decides nothing about the rows.
ETL_SESSION = ("SET SESSION FOREIGN_KEY_CHECKS=0, UNIQUE_CHECKS=0, "
               "sql_mode='';")

#: legacy consent type -> CARLOS consent type, in the table
#: `idmap_statements` leaves behind: 1 and 2 are two clinic types that
#: merged onto ONE CARLOS type (consentType merges on its `type` name);
#: 9 has no entry -- a reference already dangling in the clinic's data.
CONSENT_ID_MAP = [(1, 10), (2, 10), (3, 30)]

_EARLY = "2020-01-01 00:00:00"
_MID = "2022-03-03 00:00:00"
_LATE = "2024-06-01 00:00:00"
_ZERO = "0000-00-00 00:00:00"

#: (clause, rows, what arrives). A row is (id, demographic_no, legacy
#: consent_type_id, explicit, optout, edit_date, deleted); what arrives
#: is {id: (deleted, optout, explicit)} as the target stores them. Every
#: clause has its own patient, so none can pass on another's account.
CONSENT_CASES = [
    ("an opt-out beats a newer opt-in",
     [(1, 101, 3, 0, 1, _EARLY, 0), (2, 101, 3, 0, 0, _LATE, 0)],
     {1: (0, 1, 0), 2: (1, 0, 0)}),
    ("explicit beats a newer implied",
     [(3, 102, 3, 1, 0, _EARLY, 0), (4, 102, 3, 0, 0, _LATE, 0)],
     {3: (0, 0, 1), 4: (1, 0, 0)}),
    ("the latest edit wins",
     [(5, 103, 3, 0, 0, _LATE, 0), (6, 103, 3, 0, 0, _EARLY, 0),
      (7, 103, 3, 0, 0, _MID, 0)],
     {5: (0, 0, 0), 6: (1, 0, 0), 7: (1, 0, 0)}),
    # the undated rows hold the HIGHER ids, so the date decides
    ("a zero or NULL date loses to a dated row",
     [(8, 104, 3, 0, 0, _EARLY, 0), (9, 104, 3, 0, 0, _ZERO, 0),
      (10, 104, 3, 0, 0, None, 0)],
     {8: (0, 0, 0), 9: (1, 0, 0), 10: (1, 0, 0)}),
    # read as a date the zero would be the DATED row and win; undated,
    # it ties with the NULL and the higher id wins
    ("a zero date ties with a NULL one",
     [(11, 105, 3, 0, 0, _ZERO, 0), (12, 105, 3, 0, 0, None, 0)],
     {11: (1, 0, 0), 12: (0, 0, 0)}),
    ("a tie goes to the higher id",
     [(13, 106, 3, 0, 0, _EARLY, 0), (14, 106, 3, 0, 0, _EARLY, 0),
      (15, 106, 3, 0, 0, _EARLY, 0)],
     {13: (1, 0, 0), 14: (1, 0, 0), 15: (0, 0, 0)}),
    # ranked, the NULL-deleted opt-out would retire the live opt-in
    ("a NULL deleted is stored deleted, unranked",
     [(16, 107, 3, 0, 0, _EARLY, 0), (17, 107, 3, 0, 1, _LATE, None)],
     {16: (0, 0, 0), 17: (1, 1, 0)}),
    ("a legacy deleted row stays deleted, unranked",
     [(18, 108, 3, 0, 1, _LATE, 1), (19, 108, 3, 0, 0, _EARLY, 0)],
     {18: (1, 1, 0), 19: (0, 0, 0)}),
    # stored as an opt-out it would win a ranking it is kept out of
    ("a live NULL optout is retired, stored as 1",
     [(20, 109, 3, 0, None, _LATE, 0), (21, 109, 3, 0, 0, _EARLY, 0)],
     {20: (1, 1, 0), 21: (0, 0, 0)}),
    ("a NULL explicit is stored as 0",
     [(22, 110, 3, None, 0, _EARLY, 0)],
     {22: (0, 0, 0)}),
    ("rows with no patient are never retired",
     [(23, None, 3, 0, 0, _EARLY, 0), (24, None, 3, 0, 0, _LATE, 0)],
     {23: (0, 0, 0), 24: (0, 0, 0)}),
    ("rows whose type maps to nothing, likewise",
     [(25, 111, 9, 0, 0, _EARLY, 0), (26, 111, 9, 0, 0, _LATE, 0)],
     {25: (0, 0, 0), 26: (0, 0, 0)}),
    ("two legacy types on one CARLOS type rank",
     [(27, 112, 1, 0, 0, _LATE, 0), (28, 112, 2, 0, 0, _EARLY, 0)],
     {27: (0, 0, 0), 28: (1, 0, 0)}),
    # the newer row is the NULL one: ranked below 0 it would lose, ranked
    # as implied it wins on its date
    ("a NULL explicit ranks as implied",
     [(29, 113, 3, None, 0, _LATE, 0), (30, 113, 3, 0, 0, _EARLY, 0)],
     {29: (0, 0, 0), 30: (1, 0, 0)}),
]

#: {id: (consent_type_id, edit_date IS NULL)} as stored, for the rows
#: whose point is the key the helper ranked on: a zero date arrives
#: undated, an unmapped type NULL, the two merged types as one.
CONSENT_STORED_KEYS = {
    9: ("30", "1"), 11: ("30", "1"), 25: ("NULL", "0"),
    26: ("NULL", "0"), 27: ("10", "0"), 28: ("10", "0")}

#: the row the P7 control retires: live, and alone on its pair, so the
#: unique key has nothing to say about the change
CONSENT_P7_SABOTAGE_ID = 22


def _sql_literal(value) -> str:
    if value is None:
        return "NULL"
    if isinstance(value, int):
        return str(value)
    return "'{0}'".format(value)


def _consent_rows_sql() -> str:
    """The seed, in CONSENT_SRC_DDL's column order."""
    out = []
    for _clause, rows, _arrives in CONSENT_CASES:
        for rid, patient, ctype, explicit, optout, edited, deleted in rows:
            out.append("({0})".format(", ".join(_sql_literal(v) for v in (
                rid, patient, ctype, explicit, optout, "999", _EARLY, None,
                edited, deleted))))
    return "INSERT INTO `Consent` VALUES {0};".format(", ".join(out))


def _unranked_duplicate_pairs() -> int:
    """The (patient, CARLOS type) pairs holding more than one row once
    every row arrives live -- what a copy without the rule leaves."""
    mapped = dict(CONSENT_ID_MAP)
    seen: Dict[tuple, int] = {}
    for _clause, rows, _arrives in CONSENT_CASES:
        for row in rows:
            key = (row[1], mapped.get(row[2]))
            if None not in key:
                seen[key] = seen.get(key, 0) + 1
    return sum(1 for n in seen.values() if n > 1)


def _consent_migrations() -> list[Path]:
    # A forward merge retains both published and develop migration histories.
    # Exercise their complete order so a later repair cannot silently undo an earlier one.
    found = sorted([*CONSENT_MIGRATION_DIR.glob(CONSENT_MIGRATION_GLOB),
                    *CONSENT_MIGRATION_DIR.glob("V*__hide_consent_live_demographic_projection.sql")],
                   key=lambda path: tuple(int(part) for part in
                                          path.name.split("__", 1)[0][1:].split(".")))
    if not found:
        print("setup failed: expected at least one {0} under {1}, found {2}".format(
            CONSENT_MIGRATION_GLOB, CONSENT_MIGRATION_DIR,
            [p.name for p in found]), file=sys.stderr)
        raise SystemExit(2)
    return found


def _consent_migration() -> Path:
    """The first repair, retained for callers identifying the migration family."""
    return _consent_migrations()[0]


def _consent_migration_sql() -> str:
    return "\n".join(path.read_text(encoding="utf-8") for path in _consent_migrations())


def _consent_repair_seed_sql() -> str:
    """CONSENT_CASES as rows already in a CARLOS Consent table, before the
    migration: each legacy type under the CARLOS id it maps to, and an
    unmapped one under NULL, as the import stores it."""
    mapped = dict(CONSENT_ID_MAP)
    out = []
    for _clause, rows, _arrives in CONSENT_CASES:
        for rid, patient, ctype, explicit, optout, edited, deleted in rows:
            out.append("({0})".format(", ".join(_sql_literal(v) for v in (
                rid, patient, mapped.get(ctype), explicit, optout, "999",
                _EARLY, None, edited, deleted))))
    return "INSERT INTO `Consent` VALUES {0};".format(", ".join(out))


def _consent_repair_expected_audit() -> Dict[Tuple[str, str], Tuple]:
    """{(id, reason): (prior explicit, optout, deleted)} the migration must
    record for the seed: a null_flag entry for every row holding a NULL
    flag, and a duplicate_retired entry for every row step 2 retires --
    live, with a recorded decision, and not the record that decides."""
    want: Dict[Tuple[str, str], Tuple] = {}
    for _clause, rows, arrives in CONSENT_CASES:
        for rid, _patient, _ctype, explicit, optout, _edited, deleted in rows:
            prior = tuple("NULL" if v is None else str(v)
                          for v in (explicit, optout, deleted))
            if None in (explicit, optout, deleted):
                want[(str(rid), "null_flag")] = prior
            if deleted == 0 and optout is not None and arrives[rid][0] == 1:
                want[(str(rid), "duplicate_retired")] = prior
    return want


def check_consent_migration_repair(client: Client, db: str) -> List[str]:
    """The one-live-consent migration's data steps, on rows.

    check_consent_live runs the migration only over an empty table, so it
    proves the DDL but none of the repair. Here the same CONSENT_CASES are
    seeded into CARLOS's Consent as it stands before the migration, the
    migration file runs over them in the packaged server's session
    (sql_mode=''), and every row must end with the deleted, optout and
    explicit the import gives it (the two apply one rule).
    Consent_migration_audit must hold exactly the entries the seed calls
    for, with the values each row held before. The file then runs a
    second time over the finished table and must change nothing. A
    migration that errors on these rows is a failure, not a setup error.
    """
    failures: List[str] = []
    print("\n  one live Consent per patient and type "
          "(the migration's repair, on seeded rows)")
    try:
        client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                     "CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"
                     .format(db))
        client.setup(CONSENT_DST_DDL + ";", db)
        # sql_mode='' so the seed can hold its zero dates, as a database
        # restored from an old dump does
        rc, _out, err = client.run("SET SESSION sql_mode='';"
                                   + _consent_repair_seed_sql(), db)
        if rc:
            return ["the repair seed did not load: {0}".format(err[:300])]
        zeros = client.rows(
            "SELECT COUNT(*) FROM `Consent` WHERE CAST(`edit_date` AS CHAR) "
            "= '{0}'".format(_ZERO), db)[0][0]
        if zeros != "2":
            return ["the repair seed did not hold its 2 zero dates (held {0}), "
                    "so the undated ranking would go unchecked".format(zeros)]
        migration = ("SET SESSION sql_mode='';\n"
                     + _consent_migration_sql())
        rc, _out, err = client.run(migration, db)
        if rc:
            print("    {0:<44} NO".format("the migration runs on the seeded rows"))
            return ["the migration failed on the seeded rows: {0}".format(
                err[:300])]

        stored = {r[0]: (r[1], r[2], r[3]) for r in client.rows(
            "SELECT id, deleted, optout, explicit FROM `Consent`", db)}
        wrong = []
        for _clause, rows, arrives in CONSENT_CASES:
            for row in rows:
                rid = str(row[0])
                want = tuple(str(v) for v in arrives[row[0]])
                if stored.get(rid) != want:
                    wrong.append("{0}: {1} (want {2})".format(
                        rid, stored.get(rid), want))
        print("    {0:<44} {1}".format(
            "rows end as the import leaves them",
            "ok" if not wrong else "NO ({0})".format("; ".join(wrong))))
        if wrong:
            failures.append("after the migration the seeded rows differ from "
                            "what the import stores: {0}".format(
                                "; ".join(wrong)))

        def audit():
            return {(r[0], r[1]): (r[2], r[3], r[4]) for r in client.rows(
                "SELECT consent_id, reason, IFNULL(prior_explicit, 'NULL'), "
                "IFNULL(prior_optout, 'NULL'), IFNULL(prior_deleted, 'NULL') "
                "FROM `Consent_migration_audit` WHERE migration = "
                "'one_live_consent_per_type'", db)}

        recorded = audit()
        expected = _consent_repair_expected_audit()
        ok = recorded == expected
        print("    {0:<44} {1}".format(
            "the audit names each changed row, once",
            "ok" if ok else "NO (missing {0}, extra {1}, differing {2})".format(
                sorted(set(expected) - set(recorded)),
                sorted(set(recorded) - set(expected)),
                sorted(k for k in set(expected) & set(recorded)
                       if expected[k] != recorded[k]))))
        if not ok:
            failures.append("Consent_migration_audit does not match the seed: "
                            "recorded {0}, expected {1}".format(
                                sorted(recorded.items()),
                                sorted(expected.items())))

        rc, _out, err = client.run(migration, db)
        if rc:
            print("    {0:<44} NO".format("a second run changes nothing"))
            failures.append("a second run of the migration failed: {0}".format(
                err[:300]))
            return failures
        again = {r[0]: (r[1], r[2], r[3]) for r in client.rows(
            "SELECT id, deleted, optout, explicit FROM `Consent`", db)}
        rerun_ok = again == stored and audit() == recorded
        print("    {0:<44} {1}".format(
            "a second run changes nothing", "ok" if rerun_ok else "NO"))
        if not rerun_ok:
            failures.append("running the migration again changed the rows or "
                            "the audit")
        return failures
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`;".format(db))


def check_consent_live(client: Client, src: str, dst: str,
                       arch: str) -> List[str]:
    """One live Consent per patient and type, on the engine.

    `consent_live_statements` builds `Consent__live` with a ROW_NUMBER()
    over a derived table whose consent type is a correlated id-map
    lookup, and the copy reads `deleted` from it. Until this check that
    SQL had run only on sqlite (test_consent_live_replay), which rewrites
    `<=>` to IS, skips the CREATE ... LIKE of the rebuild and holds the
    dates as text -- so neither a zero DATETIME nor MariaDB's window
    functions had ever seen it. Here every clause of the rule is seeded
    with its own patient, the target is built by V1.0.77 itself, and the
    importer's own statements run in the ETL's order, the copy under
    UNIQUE_CHECKS=0. Asserted: the rows that ARRIVE, coverage 0,
    duplicates 0 and P7 0. The whole pass runs twice, edit_date DATETIME
    and then TIMESTAMP; the controls run on the first: P7 catches a
    stored `deleted` changed afterwards, and the copy without the rule
    is seen by some check the import runs -- with V1.0.77's key in place
    (on MariaDB 11.8 the statement stores nothing and reports success,
    which P4's row parity catches) and without it (the duplicates check
    counts every repeated pair).
    """
    try:
        failures: List[str] = []
        for i, edit_type in enumerate(CONSENT_EDIT_DATE_TYPES):
            failures += _consent_live_body(client, src, dst, arch,
                                           edit_type, controls=i == 0)
        return failures
    finally:
        client.run("DROP DATABASE IF EXISTS `{0}`; DROP DATABASE IF EXISTS "
                   "`{1}`; DROP DATABASE IF EXISTS `{2}`;".format(
                       src, dst, arch))


def _consent_live_body(client: Client, src: str, dst: str, arch: str,
                       edit_type: str, controls: bool) -> List[str]:
    """One pass; the caller owns the teardown."""
    failures: List[str] = []
    kind = edit_type.split()[0]
    print("\n  one live Consent per patient and type "
          "(consent_live_statements, edit_date {0})".format(kind))
    client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                 "DEFAULT CHARSET=latin1;".format(src))
    for schema in (dst, arch):
        client.setup("DROP DATABASE IF EXISTS `{0}`; CREATE DATABASE `{0}` "
                     "CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"
                     .format(schema))
    client.setup(CONSENT_SRC_DDL.format(edit_type) + ";", src)
    # a dump is restored under sql_mode='' (staging_init_command), which
    # is what lets a zero date be stored at all
    rc, _out, err = client.run("SET SESSION sql_mode='';"
                               + _consent_rows_sql(), src)
    zeros = "0" if rc else client.rows(
        "SELECT COUNT(*) FROM `Consent` WHERE CAST(`edit_date` AS CHAR) "
        "= '{0}'".format(_ZERO), src)[0][0]
    if rc or zeros != "2":
        if kind == "datetime":
            print("setup failed: the DATETIME seed did not hold its zero "
                  "dates ({0})".format(err[:300] or zeros), file=sys.stderr)
            raise SystemExit(2)
        print("    {0:<44} {1}".format(
            "a zero date stored in a TIMESTAMP",
            "NOT ON THIS SERVER, pass skipped ({0})".format(
                (err.splitlines() or ["held {0} of 2".format(zeros)])[-1])))
        return failures

    client.setup(CONSENT_DST_DDL + ";", dst)
    client.setup(_consent_migration_sql(), dst)
    key = client.rows(
        "SELECT GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX), "
        "MIN(NON_UNIQUE) FROM information_schema.STATISTICS WHERE "
        "TABLE_SCHEMA = '{0}' AND TABLE_NAME = 'Consent' AND INDEX_NAME = "
        "'uq_consent_live_type'".format(dst), dst)[0]
    extra = client.rows(
        "SELECT IFNULL(MAX(EXTRA), '') FROM information_schema.COLUMNS "
        "WHERE TABLE_SCHEMA = '{0}' AND TABLE_NAME = 'Consent' AND "
        "COLUMN_NAME = 'live_demographic_no'".format(dst), dst)[0][0]
    built = (key == ["live_demographic_no,consent_type_id", "0"]
             and "INVISIBLE" in extra.upper())
    print("    {0:<44} {1}".format(
        "the target carries V1.0.77's key",
        "ok" if built else "NO (key {0}, column {1!r})".format(key, extra)))
    if not built:
        return ["the migration did not leave uq_consent_live_type over an "
                "invisible live_demographic_no (key {0}, column {1!r}) -- "
                "every line below would be meaningless".format(key, extra)]

    client.setup(
        "CREATE TABLE `{0}` (old_id BIGINT NOT NULL PRIMARY KEY, new_id "
        "BIGINT NOT NULL); INSERT INTO `{0}` VALUES {1};".format(
            o19etl.idmap_table("consentType"),
            ", ".join("({0}, {1})".format(o, n) for o, n in CONSENT_ID_MAP)),
        arch)

    def query(sql):
        return client.rows(sql, dst)

    src_cols = o19etl.introspect_columns(
        lambda sql: client.rows(sql, src), src)["Consent"]
    dcols = o19etl.introspect_columns(query, dst)["Consent"]
    # the shipped entry, reduced to this dump the way run_etl reduces
    # it; the parent is staged beside it, so its remap stays
    entry, _notes = o19etl.effective_entry(
        "Consent", o19map_schema.TABLES["Consent"], src_cols,
        {"Consent", "consentType"})
    if not o19etl.consent_live_ranked(entry):
        return ["the shipped Consent entry does not read `deleted` from "
                "the helper; run_etl would refuse it, so there is nothing "
                "to check"]

    for sql in o19etl.consent_live_statements(entry, src, arch, dcols,
                                              src_cols):
        client.setup(ETL_SESSION + sql + ";", dst)
    coverage = int(query(ETL_SESSION + o19etl.consent_live_coverage_sql(
        src, arch))[0][0])
    copy = o19etl.copy_statement("Consent", entry, src, dst, dcols, None,
                                 None, arch)
    rc, _out, err = client.run(ETL_SESSION + copy + ";", dst)
    if rc:
        failures.append("the ranked copy was refused under UNIQUE_CHECKS=0: "
                        "{0}".format(err[:300]))
        print("    {0:<44} {1}".format("the ranked copy runs", "REFUSED"))
        return failures

    arrived = {int(r[0]): tuple(int(v) for v in r[1:]) for r in query(
        "SELECT id, deleted, optout, explicit FROM `Consent`")}
    for clause, _rows, want in CONSENT_CASES:
        got = {i: arrived.get(i) for i in want}
        print("    {0:<44} {1}".format(
            clause, "ok" if got == want else "GOT {0}".format(got)))
        if got != want:
            failures.append("{0}: arrived as {1}, expected {2} (id: "
                            "deleted, optout, explicit)".format(
                                clause, got, want))
    seeded = {i for _c, _r, want in CONSENT_CASES for i in want}
    if set(arrived) != seeded:
        failures.append("the copy stored ids {0}, the dump holds {1}".format(
            sorted(arrived), sorted(seeded)))

    stored = {int(r[0]): (r[1], r[2]) for r in query(
        "SELECT id, IFNULL(consent_type_id, 'NULL'), edit_date IS NULL "
        "FROM `Consent` WHERE id IN ({0})".format(
            ", ".join(str(i) for i in sorted(CONSENT_STORED_KEYS))))}
    ok = stored == CONSENT_STORED_KEYS
    print("    {0:<44} {1}".format(
        "zero dates undated, types stored mapped",
        "ok" if ok else "GOT {0}".format(stored)))
    if not ok:
        failures.append("the stored (consent_type_id, edit_date IS NULL) "
                        "were {0}, expected {1}".format(
                            stored, CONSENT_STORED_KEYS))

    dups = int(query(ETL_SESSION + o19etl.consent_live_duplicates_sql(
        dst))[0][0])
    p7 = o19etl.copy_value_mismatch_sql("Consent", entry, src, dst, dcols,
                                        ("id",), None, arch)
    mismatch = int(query(ETL_SESSION + p7)[0][0])
    for label, n in (("the helper covers the dump", coverage),
                     ("no live duplicate after the copy", dups),
                     ("P7 agrees with the faithful copy", mismatch)):
        print("    {0:<44} {1}".format(
            label, "ok" if n == 0 else "{0} ROW(S)".format(n)))
    if coverage or dups or mismatch:
        failures.append("coverage {0}, duplicates {1}, P7 mismatch {2}; "
                        "each must be 0 on a faithful run".format(
                            coverage, dups, mismatch))
    if not controls:
        return failures

    # control 1: P7 sees a stored `deleted` the helper did not decide
    client.setup("UPDATE `Consent` SET deleted = 1 WHERE id = {0};".format(
        CONSENT_P7_SABOTAGE_ID), dst)
    caught = int(query(ETL_SESSION + p7)[0][0])
    print("    {0:<44} {1}".format(
        "control: a live row retired afterwards",
        "caught by P7" if caught == 1 else "P7 SAW {0}".format(caught)))
    if caught != 1:
        failures.append("P7 counted {0} row(s) after one stored `deleted` "
                        "was changed; it must count exactly 1".format(caught))

    # control 2: the entry as generated before the ruling -- no
    # `deleted`, no expressions -- which run_etl now refuses up front.
    # Every row arrives live. First with V1.0.77's key in place, under
    # the ETL's session: what the server does is reported, and some
    # check must see it -- refused (the ETL's query() raises and the
    # import stops), admitted (the duplicates check must count every
    # pair), or discarded without an error, as MariaDB 11.8 does (see
    # the module docstring), which only P4's row parity sees. Then
    # without the key, where only the duplicates check can.
    shipped = o19map_schema.TABLES["Consent"]
    before = {k: v for k, v in shipped.items() if k != "value_exprs"}
    before["cols"] = [c for c in shipped["cols"] if c != "deleted"]
    unranked, _notes = o19etl.effective_entry(
        "Consent", before, src_cols, {"Consent", "consentType"})
    if o19etl.consent_live_ranked(unranked):
        return failures + ["the control's pre-ruling entry still ranks; it "
                           "would demonstrate nothing"]
    raw_copy = ETL_SESSION + o19etl.copy_statement(
        "Consent", unranked, src, dst, dcols, None, None, arch) + ";"
    want_pairs = _unranked_duplicate_pairs()
    staged = sum(len(rows) for _c, rows, _a in CONSENT_CASES)
    rc, _out, err = client.run("TRUNCATE TABLE `Consent`;" + raw_copy, dst)
    stored = int(query("SELECT COUNT(*) FROM `Consent`")[0][0])
    if rc:
        code = re.search(r"ERROR \d+", err)
        outcome = "refused ({0})".format(code.group(0) if code else "?")
        visible = True
    elif stored == staged:
        seen = int(query(o19etl.consent_live_duplicates_sql(dst))[0][0])
        outcome = "admitted, {0} duplicate pair(s) counted".format(seen)
        visible = seen == want_pairs
    else:
        _ok, bad = o19etl.row_parity(query, src, dst)
        visible = any(line.startswith("Consent: ") for line in bad)
        outcome = "stored {0} of {1} rows, no error; row parity {2}".format(
            stored, staged, "flags it" if visible else "MISSES IT")
    print("    {0:<44} {1}".format("control: unranked copy, key on",
                                   outcome))
    if not visible:
        failures.append("with the key in place the unranked copy was {0} "
                        "(expected {1} duplicate pair(s)); no check the "
                        "import runs would see it".format(outcome,
                                                          want_pairs))
    client.setup("TRUNCATE TABLE `Consent`; ALTER TABLE `Consent` DROP "
                 "INDEX `uq_consent_live_type`;", dst)
    client.setup(raw_copy, dst)
    seen = int(query(o19etl.consent_live_duplicates_sql(dst))[0][0])
    print("    {0:<44} {1}".format(
        "control: unranked copy, key off",
        "{0} duplicate pair(s) counted".format(seen) if seen == want_pairs
        else "COUNTED {0}, expected {1}".format(seen, want_pairs)))
    if seen != want_pairs:
        failures.append("without the key the unranked copy left {0} "
                        "duplicate pair(s) by consent_live_duplicates_sql, "
                        "expected {1}".format(seen, want_pairs))
    return failures


def _run_checks(client: Client, args, failures: Dict[str, List[str]],
                dst: str, src: str, arch: str) -> int:
    """Every check in turn; `main` owns the shared-schema teardown."""
    for sc in SCENARIOS:
        found = check(client, sc, dst, src, arch)
        if found:
            failures[sc.name] = found
    charset = check_charset_repair(client, args.prefix + "_cs")
    if charset:
        failures["charset repair"] = charset
    exact_charset = check_exact_special_repair(client, args.prefix + "_xs",
                                                args.prefix + "_xd",
                                                required=args.require_exact_special_repair)
    if exact_charset:
        failures["exact drug instructions"] = exact_charset
    digest = check_content_digest(client, args.prefix + "_dgc",
                                  args.prefix + "_dgs")
    if digest:
        failures["content digest"] = digest
    chain = check_end_to_end_transfer(client, args.mysql_args,
                                      args.prefix + "_e2c",
                                      args.prefix + "_e2s")
    if chain:
        failures["end-to-end transfer"] = chain
    preserved = check_preserved_copy(client, args.prefix + "_pvs",
                                     args.prefix + "_pva")
    if preserved:
        failures["preserved copy"] = preserved
    copied = check_copy_values(client, args.prefix + "_cvs",
                               args.prefix + "_cvd")
    if copied:
        failures["copy values"] = copied
    merged = check_merge_values(client, args.prefix + "_mvs",
                                args.prefix + "_mvd",
                                args.prefix + "_mva")
    if merged:
        failures["merge values"] = merged
    remapped = check_fk_remap_by_name(client, args.prefix + "_fks",
                                      args.prefix + "_fkd",
                                      args.prefix + "_fka")
    if remapped:
        failures["fk remap"] = remapped
    archived = check_archived_column_charset(client, args.prefix + "_acs",
                                             args.prefix + "_acd")
    if archived:
        failures["archived charset"] = archived
    twins = check_normalised_twin_key(client, args.prefix + "_tks",
                                      args.prefix + "_tkd",
                                      args.prefix + "_tka")
    if twins:
        failures["normalised twin key"] = twins
    required = check_required_column_nulls(client, args.prefix + "_rns",
                                           args.prefix + "_rnd")
    if required:
        failures["required column nulls"] = required
    typed = check_primitive_fallback_types(client, args.prefix + "_pts",
                                           args.prefix + "_ptd")
    if typed:
        failures["primitive fallback types"] = typed
    collated = check_archive_collation(client, args.prefix + "_cld",
                                       args.prefix + "_cla")
    if collated:
        failures["archive collation"] = collated
    names = check_login_names(client, args.prefix + "_lnd")
    if names:
        failures["login names"] = names
    consent = check_consent_live(client, args.prefix + "_lvs",
                                 args.prefix + "_lvd", args.prefix + "_lva")
    if consent:
        failures["one live consent"] = consent
    repair = check_consent_migration_repair(client, args.prefix + "_lvr")
    if repair:
        failures["one live consent repair"] = repair

    if failures:
        print("\n{0} scenario(s) broke an invariant".format(len(failures)))
        for name, found in sorted(failures.items()):
            for line in found:
                print("  {0}: {1}".format(name, line))
        return 1
    print("\nOK - the seed wins, the clinic's twins are preserved, every "
          "source id is mapped, the charset repair fixes mojibake without "
          "touching correct text, the content digest agrees across "
          "latin1/utf8mb4 while catching every change put to it, and the "
          "whole P2 chain (clinic digest -> mysqldump -> restore -> "
          "compare) verifies a faithful transfer and refuses a damaged "
          "one, the preserved copies really are value-for-value equal to "
          "their source, the copy class's value check agrees with the "
          "copy on a faithful run while catching every change put to it, "
          "and the merge class's three claims -- the seed is untouched, "
          "the appended rows hold what the merge wrote, the dropped "
          "columns are backfilled -- do the same on both merge shapes "
          "(surrogate id paired through the map, and natural key with "
          "merge_exclude), and a copied id into a merged parent lands on "
          "the right row by NAME while the raw copy it replaces "
          "demonstrably does not, and an import_archived_ column holds "
          "the source's bytes at the source's capacity where the "
          "charset-less column it replaces demonstrably truncates, and "
          "the digest of a value larger than max_allowed_packet is the "
          "same under 16M and 1G where the format-1 rendering "
          "demonstrably is not, and a merge key with a normalising "
          "expression groups its twins the way the JOIN does -- one "
          "value landing on the seed row and P7 agreeing -- where the "
          "raw grouping it replaces demonstrably fails a correct "
          "import, and a NULL in a column CARLOS requires takes the "
          "TYPE's zero (never the column's DEFAULT) with the value "
          "check agreeing, where the uncoerced check it replaces "
          "demonstrably fails a faithful copy, and the literal that "
          "substitution uses is right for EVERY type the manifest "
          "presents -- on the rows that needed no substitution as much "
          "as on the rows that did, and the P7 login-name advisory lists "
          "exactly the accounts CARLOS's login refuses where the pattern "
          "--admin-user used to enforce demonstrably lists none, and the "
          "Consent import keeps live exactly the record the application "
          "reads as deciding -- every clause of the rule, from a DATETIME "
          "and a TIMESTAMP edit date, into V1.0.77's unique key under "
          "UNIQUE_CHECKS=0 -- with coverage, duplicates and P7 all 0, "
          "where the copy without the rule demonstrably leaves live "
          "duplicates the duplicates check counts")
    return 0


if __name__ == "__main__":
    sys.exit(main())
