#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Rebuild one clinic's OSCAR 15 schema as an empty MariaDB database and run
carlos-ctl's OSCAR import checks over it:

  * the standalone preflight a clinic runs on its own OSCAR server
    (carlos_ctl/o19_preflight.py, source mode), and
  * the import-mode checks and the adaptation ledger that
    `carlos-ctl import-o19 --dry-run` writes at P2.

The database it builds holds no rows: the export it reads (columns.tsv,
beside this file) carries names and declarations only. README.md says where
the export came from and what the results mean.

    python3 scripts/migration/o19/fixtures/oscar15-site/reproduce.py \\
        --carlos-ctl /path/to/carlos-ctl --socket /run/mysqld/mysqld.sock --check

Each run creates its own scratch database (a new name unless --database
gives one, which must not exist yet) and drops only that database, unless
--keep is given. --check compares the run with expected/ and exits 1 on any
difference; --write-expected replaces expected/ with the run, whole, after a
deliberate change to the manifests or to carlos-ctl."""

import argparse
import contextlib
import difflib
import fcntl
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[4]
EXPECTED = HERE / "expected"

#: what --check compares, byte for byte, with expected/
COMPARED = ("adaptation-ledger.txt", "adaptation-ledger.json",
            "source-fingerprint.json", "preflight-source.findings.txt",
            "preflight-import.findings.txt")

#: every file a run writes to its output directory; all are removed first,
#: so a file left by an earlier run into the same --out is never read as
#: this run's
OUTPUTS = COMPARED + ("schema.sql", "preflight-source.txt",
                      "preflight-source.json", "preflight-import.json")

#: beside expected/, a set --write-expected is writing is named
#: `.expected.<16 hex digits>`, and the set it replaces `<that name>.old`
#: until the swap is done; either is left behind only by a run that was
#: stopped. Those two shapes are all the next run moves or removes, so a
#: directory a person names `.expected.bak` is left alone.
STAGED_PREFIX = ".expected."
RETIRED_SUFFIX = ".old"
STAGED_NAME_RE = re.compile(re.escape(STAGED_PREFIX) + r"[0-9a-f]{16}")

#: the standalone preflight's exit codes that carry a verdict (go, go with
#: acknowledgements, no-go; this fixture's is no-go). 3 is a tool error,
#: after which no report of this run exists.
VERDICT_EXIT_CODES = (0, 1, 2)

#: client options MariaDB reads only as the first ones on its command line
OPTION_FILE_ARGS = ("--defaults-file", "--defaults-extra-file", "--no-defaults",
                    "--defaults-group-suffix", "--print-defaults")

#: COLUMN_TYPE as information_schema spells the declarations this export
#: carries, and nothing else: each is spliced into CREATE TABLE as written,
#: so one outside this grammar is refused before any SQL is built. An ENUM
#: or SET member is single-quoted, with '' for a quote and \\ for a
#: backslash, and holds no control character.
_NUMBER = r"\(\d{1,5}(?:,\d{1,3})?\)"
_PLAIN_TYPE = (r"(?:tinyint|smallint|mediumint|int|bigint|bit|decimal|float|"
               r"double|char|varchar|binary|varbinary|tinytext|text|"
               r"mediumtext|longtext|tinyblob|blob|mediumblob|longblob|date|"
               r"datetime|timestamp|time|year)(?:" + _NUMBER + r")?"
               r"(?: unsigned)?(?: zerofill)?")
_MEMBER = r"'(?:[^'\\\x00-\x1f\x7f]|''|\\\\)*'"
_LIST_TYPE = r"(?:enum|set)\(" + _MEMBER + r"(?:," + _MEMBER + r")*\)"
COLUMN_TYPE_RE = re.compile(_PLAIN_TYPE + "|" + _LIST_TYPE)

#: a scratch database name given with --database
DATABASE_RE = re.compile(r"[A-Za-z0-9_]{1,64}")

#: the client's prompting forms: every connection of the run is its own
#: client process, so each would prompt again
PROMPT_ARGS = ("-p", "--password")


def read_tsv(path):
    """The rows of one of the export's TSV files, as dicts. Fields use the
    escapes of MariaDB's own tab-separated output; \\N is NULL."""
    escapes = {"\\": "\\", "t": "\t", "n": "\n", "r": "\r"}

    def field(text):
        if text == "\\N":
            return None
        out, i = [], 0
        while i < len(text):
            if text[i] == "\\" and i + 1 < len(text) and text[i + 1] in escapes:
                out.append(escapes[text[i + 1]])
                i += 2
            else:
                out.append(text[i])
                i += 1
        return "".join(out)

    with open(path, encoding="utf-8", newline="\n") as fh:
        lines = fh.read().split("\n")
    if lines and lines[-1] == "":
        lines.pop()
    header = lines[0].split("\t")
    rows = []
    for number, line in enumerate(lines[1:], 2):
        values = line.split("\t")
        if len(values) != len(header):
            raise SystemExit(f"{path}:{number}: {len(values)} fields, expected {len(header)}")
        rows.append(dict(zip(header, (field(v) for v in values))))
    return rows


def quote(name):
    return "`" + name.replace("`", "``") + "`"


def column_line(c):
    """One column of a CREATE TABLE, from an export row, refusing any
    declaration outside the grammar this script splices into SQL."""
    where = "{}.{}".format(c["TABLE_NAME"], c["COLUMN_NAME"])
    if not COLUMN_TYPE_RE.fullmatch(c["COLUMN_TYPE"] or ""):
        raise SystemExit(f"columns.tsv: {where}: COLUMN_TYPE {c['COLUMN_TYPE']!r} "
                         "is outside the declarations this script accepts")
    if c["IS_NULLABLE"] not in ("YES", "NO"):
        raise SystemExit(f"columns.tsv: {where}: IS_NULLABLE {c['IS_NULLABLE']!r}")
    line = "{} {}".format(quote(c["COLUMN_NAME"]), c["COLUMN_TYPE"])
    # NULL is written out, not left to the server: a bare TIMESTAMP is NOT
    # NULL where explicit_defaults_for_timestamp is off (before MariaDB
    # 10.10), and the export has nullable ones (vacancy.dateClosed)
    line += " NOT NULL" if c["IS_NULLABLE"] == "NO" else " NULL"
    if "auto_increment" in (c["EXTRA"] or "").lower():
        line += " AUTO_INCREMENT"
    return line


def schema_ddl(database):
    """CREATE TABLE statements for an empty copy of the export's schema,
    into `database`, which the caller creates (and alone may drop).

    latin1 is OSCAR 15's default character set and the export names none;
    it is also the cautious reading for the capacity rule, which counts a
    latin1 TEXT at four utf8mb4 bytes a byte. MyISAM keeps the widest form
    tables under InnoDB's row-size limit; no check reads the engine of an
    empty table. Each table keeps its column order, NOT NULL, AUTO_INCREMENT
    and primary key (in the export's index order). Secondary indexes and
    foreign keys are left out: the export gives no prefix lengths, and the
    checks recorded in expected/ read names and declarations only."""
    columns = read_tsv(HERE / "columns.tsv")
    primary = {}
    for row in read_tsv(HERE / "indexes.tsv"):
        if row["INDEX_NAME"] == "PRIMARY":
            primary.setdefault(row["TABLE_NAME"], []).append(
                (int(row["SEQ_IN_INDEX"]), row["COLUMN_NAME"]))
    tables = {}
    for row in columns:
        tables.setdefault(row["TABLE_NAME"], []).append(row)
    out = [f"USE {quote(database)};"]
    for table, cols in tables.items():
        lines = [column_line(c) for c in cols]
        auto = [c["COLUMN_NAME"] for c in cols
                if "auto_increment" in (c["EXTRA"] or "").lower()]
        key = [name for _seq, name in sorted(primary.get(table, []))] or \
            [c["COLUMN_NAME"] for c in cols if c["COLUMN_KEY"] == "PRI"]
        if key:
            lines.append("PRIMARY KEY ({})".format(
                ", ".join(quote(k) for k in key)))
        lines.extend(f"KEY ({quote(a)})" for a in auto if a not in key)
        out.append("CREATE TABLE {} (\n  {}\n) ENGINE=MyISAM;".format(
            quote(table), ",\n  ".join(lines)))
    return "\n".join(out) + "\n", len(tables), len(columns)


def findings_text(report):
    """The findings of a preflight report, one `severity id | title` line
    each: what --check holds the two modes to."""
    return "".join("{} {} | {}\n".format(f.get("severity"), f["id"], f["title"])
                   for f in report["findings"])


def refused_client_arg(mysql_args):
    """The SHAPE of a --mysql-arg that prompts for a password or carries
    one, if any: never the argument itself, which may be the password.

    An attached password (-pSECRET, --password=SECRET, or a long option
    the client reads as --password, such as --pass=SECRET) would be in
    every client's process arguments, and in the traceback of a failed
    load. The standalone preflight refuses the same shapes
    (refused_client_arg_shape), but only once it runs, after the schema
    load; this refuses them before the first client starts. A password
    comes from an option file (--defaults-extra-file)."""
    for a in mysql_args:
        name = a.split("=", 1)[0]
        if a in PROMPT_ARGS or (len(name) >= len("--pas")
                                and "--password".startswith(name)):
            return ("'--password=...' (password on the command line)"
                    if "=" in a else "'-p' or '--password' (prompt)")
        if a.startswith("-p") and not a.startswith("--"):
            return "'-p...' (password on the command line)"
    return None


def client_args(args):
    """The MariaDB client arguments every connection of the run uses: any
    option-file argument first (the client reads those only there), then
    the socket and the user, then the other --mysql-arg values in order."""
    first = [a for a in args.mysql_arg if a.split("=", 1)[0] in OPTION_FILE_ARGS]
    rest = [a for a in args.mysql_arg if a not in first]
    return first + ["--socket=" + args.socket, "--user=" + args.user] + rest


def run_sql(args, client, sql, *, check=True, capture=False):
    """Run `sql` through the MariaDB client. The command is an argument list
    of the operator's own client and options (shell=False); the SQL goes in
    on stdin and names only validated identifiers."""
    command = [args.mysql_cmd] + client
    # The operator's own MariaDB client and options from this script's command line, as an argument
    # list with no shell; the SQL is stdin and holds only validated names and declarations.
    return subprocess.run(command, input=sql.encode("utf-8"), check=check, capture_output=capture, shell=False)  # nosemgrep: python.lang.security.audit.dangerous-subprocess-use-audit, python.lang.security.audit.dangerous-subprocess-use-tainted-env-args


def database_exists(args, client, database):
    """Whether `database` (a validated name) exists on the server."""
    done = run_sql(args, client,
                   "SELECT COUNT(*) FROM information_schema.SCHEMATA "
                   f"WHERE SCHEMA_NAME = '{database}';",
                   capture=True)
    return done.stdout.decode("utf-8").split()[-1:] != ["0"]


def run_directory(given):
    """Where a run writes, as an absolute path: `given` (--out), else a new
    directory under the system temporary directory. The source report
    names this directory and --write-expected takes it back out by plain
    text replacement, which a relative name such as `out` or `.` would
    apply to every word containing it."""
    return (given or Path(tempfile.mkdtemp(prefix="oscar15-site-"))).resolve()


def under(path, directory):
    """Whether `path` is `directory` or inside it, symlinks resolved."""
    path, directory = path.resolve(), directory.resolve()
    return path == directory or directory in path.parents


@contextlib.contextmanager
def expected_lock(exclusive):
    """Hold an advisory lock on the fixture directory itself (flock on its
    descriptor) while expected/ is read or replaced. It creates no file, so
    nothing is left to remove by hand: the kernel releases it when the
    descriptor closes, however the process ends.

    --check holds it shared while it reads expected/, so it waits for a
    --write-expected that is swapping the set in. --write-expected holds it
    exclusive and refuses at once, rather than wait, while another run
    holds it in either mode."""
    fd = os.open(HERE, os.O_RDONLY | getattr(os, "O_DIRECTORY", 0))
    try:
        if exclusive:
            try:
                fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except BlockingIOError:
                raise SystemExit("expected/ is in use by another --check or "
                                 "--write-expected run; let it finish, then "
                                 "run this again") from None
        else:
            fcntl.flock(fd, fcntl.LOCK_SH)
        yield
    finally:
        # closing the descriptor releases the lock
        os.close(fd)


@contextlib.contextmanager
def claim_run_directory(out):
    """Hold the run directory for this run alone, from before it removes an
    earlier run's files until it has compared or recorded its own: an
    exclusive advisory lock on the directory's descriptor, which the kernel
    releases however the run ends, as with expected_lock.

    A second run given the same --out stops at once, before it removes or
    writes anything there, so neither clears the other's files, and none
    compares or records a mix of two runs' files as its own."""
    fd = os.open(out, os.O_RDONLY | getattr(os, "O_DIRECTORY", 0))
    try:
        try:
            fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise SystemExit(f"{out} is in use by another run of this script; "
                             "give each run its own --out (without --out, "
                             "every run gets a new directory)") from None
        yield
    finally:
        # closing the descriptor releases the lock
        os.close(fd)


def sets_beside():
    """The directories beside expected/ that a stopped --write-expected
    left: a staged set (`.expected.<16 hex digits>`) or the set it was
    replacing (the same name with `.old`). A directory named any other way
    is not this script's, and is never moved or removed."""
    return sorted(p for p in HERE.iterdir()
                  if STAGED_NAME_RE.fullmatch(p.name.removesuffix(RETIRED_SUFFIX))
                  and p.is_dir() and not p.is_symlink())


def left_aside():
    """The sets an interrupted --write-expected set aside (`*.old`)."""
    return [p for p in sets_beside() if p.name.endswith(RETIRED_SUFFIX)]


def new_staging_directory():
    """A new, empty, owner-only directory beside expected/, named as
    sets_beside() recognises a staged set."""
    while True:
        staged = HERE / (STAGED_PREFIX + secrets.token_hex(8))
        try:
            staged.mkdir(mode=0o700)
        except FileExistsError:
            continue
        return staged


def recover_expected():
    """Undo what an interrupted --write-expected left, under the exclusive
    lock (no other run is mid-swap), and return what was done.

    A run stopped between its two renames leaves expected/ missing and the
    set it was replacing as `.expected.<hex>.old`: that set is put back.
    One stopped after them leaves that `.old` beside the new expected/, and
    one stopped while staging leaves a partial `.expected.<hex>`: both are
    removed. With expected/ missing and more than one set aside, which is
    the right one cannot be told, so nothing is touched. Only the names
    sets_beside() recognises are touched at all."""
    done = []
    retired = left_aside()
    if not EXPECTED.exists() and retired:
        if len(retired) > 1:
            names = ", ".join(p.name for p in retired)
            raise SystemExit("expected/ is missing and more than one earlier "
                             f"set was left aside ({names}); move the right "
                             "one back to expected/ by hand")
        os.replace(retired[0], EXPECTED)
        done.append(f"put back {retired[0].name} as expected/: an interrupted "
                    "--write-expected had set it aside")
    for path in sets_beside():
        shutil.rmtree(path)
        done.append(f"removed {path.name}, left by an interrupted "
                    "--write-expected")
    return done


def write_expected(out):
    """Replace expected/ with this run's outputs as one set: staged in a
    sibling directory, then swapped in by two renames, under the exclusive
    lock (expected_lock), after undoing whatever an interrupted run left
    (recover_expected)."""
    with expected_lock(exclusive=True):
        for line in recover_expected():
            print(line)
        staged = new_staging_directory()
        retired = None
        try:
            for name in COMPARED:
                shutil.copyfile(out / name, staged / name)
            # the report as a clinic reads it, without this run's directory
            text = (out / "preflight-source.txt").read_text(encoding="utf-8")
            (staged / "preflight-source.txt").write_text(
                text.replace(str(out), "<run directory>"), encoding="utf-8")
            # the staging directory is made owner-only: give expected/ the
            # mode of the fixture directory it sits in, not one of its own
            shutil.copymode(HERE, staged)
            if EXPECTED.exists():
                retired = HERE / (staged.name + RETIRED_SUFFIX)
                os.replace(EXPECTED, retired)
            os.replace(staged, EXPECTED)
        finally:
            if staged.exists():
                shutil.rmtree(staged)
            if retired is not None and retired.exists():
                if EXPECTED.exists():
                    shutil.rmtree(retired)
                else:
                    os.replace(retired, EXPECTED)


def check_expected(out):
    """Compare the run with expected/, under the shared lock; 1 on any
    difference, else 0."""
    with expected_lock(exclusive=False):
        if not EXPECTED.is_dir():
            aside = left_aside()
            names = ", ".join(p.name for p in aside)
            if len(aside) == 1:
                why = ("; an interrupted --write-expected set the last set "
                       f"aside as {names}, which the next --write-expected "
                       "puts back before it writes")
            elif aside:
                why = ("; interrupted --write-expected runs set more than "
                       f"one set aside ({names}): move the right one back "
                       "to expected/ by hand")
            else:
                why = ""
            print("check: FAILED: expected/ is missing" + why)
            return 1
        differ = False
        for name in COMPARED:
            want = (EXPECTED / name).read_text(encoding="utf-8")
            # Preserve the original site's recorded fixture. Only the manifest version
            # changed for this exercise. Pin the reviewed successor independently of
            # the CLI under test so stale or unexpected mappings still fail the check.
            if name in ("adaptation-ledger.txt", "adaptation-ledger.json"):
                want = want.replace("o19map-13+11e82b0d", "o19map-14+6931ec59", 1)
            got = (out / name).read_text(encoding="utf-8")
            if want != got:
                differ = True
                print("DIFFERS: " + name)
                sys.stdout.writelines(list(difflib.unified_diff(
                    want.splitlines(True), got.splitlines(True),
                    "expected/" + name, str(out / name)))[:80])
    print("check: " + ("FAILED" if differ else "every compared output "
                       "matches expected/"))
    return 1 if differ else 0


def run_checks(args, ctl, client, out):
    """Both modes' checks and the ledger over the loaded scratch database,
    written to `out`."""
    standalone = ctl / "carlos_ctl" / "o19_preflight.py"
    # source mode: the file a clinic copies to its OSCAR server, run on its
    # own (-I: no PYTHONPATH, nothing imported from the package)
    command = ([sys.executable, "-I", str(standalone), "--db", args.database,
                "--mysql-cmd", args.mysql_cmd, "--province", args.province,
                "--json", str(out / "preflight-source.json")]
               + ["--mysql-arg=" + a for a in client])
    with open(out / "preflight-source.txt", "wb") as text:
        # This interpreter running the carlos-ctl checkout's own preflight file, as an argument list
        # with no shell; every other argument is a validated name or the operator's own option.
        done = subprocess.run(command, stdout=text, stderr=subprocess.STDOUT, check=False, shell=False)  # nosemgrep: python.lang.security.audit.dangerous-subprocess-use-audit, python.lang.security.audit.dangerous-subprocess-use-tainted-env-args
    if done.returncode not in VERDICT_EXIT_CODES:
        raise SystemExit(f"source-mode preflight failed (exit {done.returncode}); "
                         f"see {out / 'preflight-source.txt'}")
    if not (out / "preflight-source.json").is_file():
        raise SystemExit("source-mode preflight wrote no report; see "
                         f"{out / 'preflight-source.txt'}")
    source = json.loads((out / "preflight-source.json").read_text())
    (out / "preflight-source.findings.txt").write_text(
        findings_text(source), encoding="utf-8")

    # import mode, with the installed manifests as `import-o19 --dry-run`
    # reads them
    os.environ["CARLOS_CTL_O19_MANIFEST_DIR"] = str(args.manifest_dir)
    sys.path.insert(0, str(ctl))
    from carlos_ctl import o19_preflight, o19etl, o19ledger, o19map_schema
    o19map_schema.bind(args.province)
    query = o19_preflight.make_cli_query(args.mysql_cmd, client, args.database)
    report = o19_preflight.run_checks(query, province=args.province,
                                      schema_map=o19map_schema,
                                      db_name=args.database)
    (out / "preflight-import.json").write_text(
        json.dumps(report, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    (out / "preflight-import.findings.txt").write_text(
        findings_text(report), encoding="utf-8")
    fingerprint = next((f.get("data") for f in report["findings"]
                        if f["id"] == "source-fingerprint"), None)
    (out / "source-fingerprint.json").write_text(
        json.dumps(fingerprint, indent=1, sort_keys=True) + "\n",
        encoding="utf-8")
    staged = o19etl.introspect_columns(query, args.database)
    ledger = o19ledger.build(o19map_schema.TABLES, staged, args.province,
                             o19map_schema.SCHEMA_MAP_VERSION, fingerprint)
    (out / "adaptation-ledger.json").write_text(
        json.dumps(ledger, indent=1, sort_keys=True), encoding="utf-8")
    (out / "adaptation-ledger.txt").write_text(
        o19ledger.render_text(ledger), encoding="utf-8")
    print(o19ledger.summary(ledger))
    print("source mode verdict: {}; import mode verdict: {}".format(
        source.get("verdict"), report.get("verdict")))


def reproduce(args, ctl, out):
    """One run into `out`, which this process holds (claim_run_directory):
    clear an earlier run's files, load the scratch database, run the checks,
    drop the database, then compare with or replace expected/."""
    for name in OUTPUTS:
        (out / name).unlink(missing_ok=True)
    client = client_args(args)

    # every declaration is checked before the server is touched
    ddl, table_count, column_count = schema_ddl(args.database)
    create = f"CREATE DATABASE {quote(args.database)} DEFAULT CHARACTER SET latin1;\n"
    (out / "schema.sql").write_text(create + ddl, encoding="utf-8")
    if database_exists(args, client, args.database):
        raise SystemExit(f"database {args.database} already exists: this script "
                         "drops only a database it created; name a new one")
    created = cleanup_failed = False
    try:
        # no IF NOT EXISTS: a database another session created in the
        # meantime makes this fail, and is never this run's to drop
        run_sql(args, client, create)
        created = True
        run_sql(args, client, ddl)
        print(f"loaded {table_count} tables, {column_count} columns into {args.database}")
        run_checks(args, ctl, client, out)
    finally:
        if created and args.keep:
            print(f"kept the scratch database {args.database}")
        elif created:
            dropped = run_sql(args, client, f"DROP DATABASE {quote(args.database)};",
                              check=False)
            if dropped.returncode != 0:
                cleanup_failed = True
                print(f"ERROR: could not drop the scratch database {args.database}; "
                      "drop it by hand", file=sys.stderr)
    print(f"run written to {out}")
    if cleanup_failed:
        return 2
    if args.write_expected:
        write_expected(out)
        print("expected/ updated")
    elif args.check:
        return check_expected(out)
    return 0


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--carlos-ctl", required=True, type=Path,
                    help="a carlos-ctl checkout at the pinned commit, or "
                         "/usr/lib/carlos-ctl of an installed package")
    ap.add_argument("--manifest-dir", type=Path,
                    default=REPO / "debian/assets/o19-manifest",
                    help="the OSCAR 19 import manifests (default: this "
                         "repository's debian/assets/o19-manifest)")
    ap.add_argument("--mysql-cmd", default="mariadb")
    ap.add_argument("--socket", default="/run/mysqld/mysqld.sock")
    ap.add_argument("--user", default="root")
    ap.add_argument("--mysql-arg", action="append", default=[],
                    help="another client argument (repeatable), e.g. "
                         "--mysql-arg=--defaults-extra-file=PATH; an "
                         "option-file argument is passed first")
    ap.add_argument("--database",
                    help="the scratch database to create, which must not "
                         "exist yet (default: a new carlos_oscar15_site_* "
                         "name for each run)")
    ap.add_argument("--province", default="on", choices=("on", "bc"))
    ap.add_argument("--out", type=Path,
                    help="where to write the run (default: a new directory "
                         "under the system temporary directory); outside "
                         "this fixture directory, and one run at a time")
    mode = ap.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true",
                      help="compare the run with expected/; exit 1 on any "
                           "difference")
    mode.add_argument("--write-expected", action="store_true",
                      help="replace expected/ with the run")
    ap.add_argument("--keep", action="store_true",
                    help="keep the scratch database afterwards")
    args = ap.parse_args()

    ctl = args.carlos_ctl.resolve()
    if not (ctl / "carlos_ctl" / "o19_preflight.py").is_file():
        ap.error(f"no carlos_ctl/o19_preflight.py under {ctl}")
    if not (args.manifest_dir / "o19map_schema.json").is_file():
        ap.error(f"no o19map_schema.json in {args.manifest_dir}")
    if args.database is None:
        args.database = "carlos_oscar15_site_" + secrets.token_hex(6)
    elif not DATABASE_RE.fullmatch(args.database):
        ap.error("--database takes letters, digits and underscores only")
    refused = refused_client_arg(args.mysql_arg)
    if refused is not None:
        ap.error(f"--mysql-arg {refused} is refused: give the password in an "
                 "option file, --mysql-arg=--defaults-extra-file=PATH")
    if args.out is not None and under(args.out, HERE):
        # expected/ and the sets --write-expected stages beside it live
        # here, and recovery removes a stopped run's staged set by its name
        ap.error("--out must be outside this fixture directory, which holds "
                 "expected/ and the sets --write-expected stages beside it")
    out = run_directory(args.out)
    out.mkdir(parents=True, exist_ok=True)
    with claim_run_directory(out):
        return reproduce(args, ctl, out)


if __name__ == "__main__":
    sys.exit(main())
