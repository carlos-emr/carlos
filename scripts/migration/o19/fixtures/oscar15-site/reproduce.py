#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-only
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

--check compares the run with expected/ and exits 1 on any difference;
--write-expected records a run there instead, after a deliberate change to
the manifests or to carlos-ctl."""

import argparse
import difflib
import json
import os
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


def schema_ddl(database):
    """CREATE statements for an empty copy of the export's schema.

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
    out = [f"DROP DATABASE IF EXISTS {quote(database)};",
           f"CREATE DATABASE {quote(database)} DEFAULT CHARACTER SET latin1;",
           f"USE {quote(database)};"]
    for table, cols in tables.items():
        lines, auto = [], []
        for c in cols:
            line = "{} {}".format(quote(c["COLUMN_NAME"]), c["COLUMN_TYPE"])
            if c["IS_NULLABLE"] == "NO":
                line += " NOT NULL"
            if "auto_increment" in (c["EXTRA"] or "").lower():
                line += " AUTO_INCREMENT"
                auto.append(c["COLUMN_NAME"])
            lines.append(line)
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
                         "--mysql-arg=--defaults-extra-file=PATH")
    ap.add_argument("--database", default="carlos_oscar15_site_fixture",
                    help="the scratch database to (re)create")
    ap.add_argument("--province", default="on", choices=("on", "bc"))
    ap.add_argument("--out", type=Path,
                    help="where to write the run (default: a new directory "
                         "under the system temporary directory)")
    mode = ap.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true",
                      help="compare the run with expected/; exit 1 on any "
                           "difference")
    mode.add_argument("--write-expected", action="store_true",
                      help="record the run in expected/")
    ap.add_argument("--keep", action="store_true",
                    help="keep the scratch database afterwards")
    args = ap.parse_args()

    ctl = args.carlos_ctl.resolve()
    standalone = ctl / "carlos_ctl" / "o19_preflight.py"
    if not standalone.is_file():
        ap.error(f"no carlos_ctl/o19_preflight.py under {ctl}")
    if not (args.manifest_dir / "o19map_schema.json").is_file():
        ap.error(f"no o19map_schema.json in {args.manifest_dir}")
    out = args.out or Path(tempfile.mkdtemp(prefix="oscar15-site-"))
    out.mkdir(parents=True, exist_ok=True)
    client = ["--socket=" + args.socket, "--user=" + args.user] + args.mysql_arg

    ddl, table_count, column_count = schema_ddl(args.database)
    (out / "schema.sql").write_text(ddl, encoding="utf-8")
    subprocess.run([args.mysql_cmd] + client, input=ddl.encode("utf-8"),
                   check=True)
    print(f"loaded {table_count} tables, {column_count} columns into {args.database}")
    try:
        # source mode: the file a clinic copies to its OSCAR server, run on
        # its own (-I: no PYTHONPATH, nothing imported from the package)
        with open(out / "preflight-source.txt", "wb") as text:
            subprocess.run(
                [sys.executable, "-I", str(standalone), "--db", args.database,
                 "--mysql-cmd", args.mysql_cmd, "--province", args.province,
                 "--json", str(out / "preflight-source.json")]
                + ["--mysql-arg=" + a for a in client],
                stdout=text, stderr=subprocess.STDOUT, check=False)
        source = json.loads((out / "preflight-source.json").read_text())
        (out / "preflight-source.findings.txt").write_text(
            findings_text(source), encoding="utf-8")

        # import mode, with the installed manifests as `import-o19 --dry-run`
        # reads them
        os.environ["CARLOS_CTL_O19_MANIFEST_DIR"] = str(args.manifest_dir)
        sys.path.insert(0, str(ctl))
        from carlos_ctl import o19_preflight, o19etl, o19ledger, o19map_schema
        o19map_schema.bind(args.province)
        query = o19_preflight.make_cli_query(args.mysql_cmd, client,
                                             args.database)
        report = o19_preflight.run_checks(query, province=args.province,
                                          schema_map=o19map_schema,
                                          db_name=args.database)
        (out / "preflight-import.json").write_text(
            json.dumps(report, indent=1, sort_keys=True) + "\n",
            encoding="utf-8")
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
    finally:
        if not args.keep:
            subprocess.run([args.mysql_cmd] + client,
                           input=f"DROP DATABASE IF EXISTS {quote(args.database)};".encode(),
                           check=False)
    print(f"run written to {out}")

    if args.write_expected:
        EXPECTED.mkdir(exist_ok=True)
        for name in COMPARED:
            shutil.copyfile(out / name, EXPECTED / name)
        # the report as a clinic reads it, without this run's directory
        text = (out / "preflight-source.txt").read_text(encoding="utf-8")
        (EXPECTED / "preflight-source.txt").write_text(
            text.replace(str(out), "<run directory>"), encoding="utf-8")
        print("expected/ updated")
    elif args.check:
        differ = False
        for name in COMPARED:
            want = (EXPECTED / name).read_text(encoding="utf-8")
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
    return 0


if __name__ == "__main__":
    sys.exit(main())
