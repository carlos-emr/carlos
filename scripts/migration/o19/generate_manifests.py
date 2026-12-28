#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
# The loop over SOURCE_OPTIONAL_COLUMNS, by José Martínez Ríos (#5395), was contributed under
# AGPL-3.0-only and stays under it. See docs/legal/relicensing/outside-authors-2026-12-24.md.
"""generate_manifests.py — regenerate the OSCAR 19 import manifests.

Parses the OSCAR 19 schema sources (a Bitbucket oscaremr/oscar checkout) and
the CARLOS Flyway migration set, diffs them, deep-merges the hand-curated
overlays (overrides_schema.py / overrides_props.py in this directory), and
writes the shipped manifests as JSON DATA:

    debian/assets/o19-manifest/o19map_schema.json
    debian/assets/o19-manifest/o19map_props.json
    debian/assets/o19-manifest/o19_preflight.json

The carlos-emr package installs them under /usr/share/carlos-emr/o19-manifest/,
and the carlos-ctl CLI (its own repository and package since the split, see
carlos-emr/carlos-ctl) loads them from there at run time -- o19map_schema.py
and o19map_props.py over there are loaders, not data. The manifests describe
THIS tree's schema, so they live and regenerate beside it; every file carries
`"format": MANIFEST_FORMAT`, which the loader checks before trusting a key.

The standalone assessment script (carlos_ctl/o19_preflight.py in the
carlos-ctl repository) is copied ALONE to the clinic's OSCAR 19 server and may
read no file beside itself, so it keeps an inlined copy of o19_preflight.json
between its BEGIN/END GENERATED DATA markers. `carlos-ctl o19-preflight
--write-standalone` re-inlines the installed manifest at any time; this
generator refreshes the checked-in copy when pointed at a carlos-ctl checkout
with --ctl-src (the block is also compared under --check then).

The generated files are DATA — never edit them by hand. Curation lives in
the overrides files, which survive regeneration. Any O19 table not classified
by the overlay is emitted with class "unknown", which the manifest integrity
test (scripts/migration/o19/tests/test_manifest_integrity.py) fails on —
forcing every table to be consciously classified before the manifest ships.

Usage:
    python3 scripts/migration/o19/generate_manifests.py \\
        --oscar-src /path/to/oscar [--ctl-src /path/to/carlos-ctl]
    python3 scripts/migration/o19/generate_manifests.py \\
        --oscar-src /path/to/oscar --check

--check regenerates in memory and exits non-zero if the committed outputs
differ (drift detection for reviews).

The CARLOS migration directory is only ever READ. The carlos_ctl package
(the properties parser the props phase uses) is imported from --ctl-src,
$CARLOS_CTL_SRC, an installed carlos-ctl package, or /usr/lib/carlos-ctl.
"""

from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import os
import re
import sys
import subprocess
import tempfile
from pathlib import Path
from typing import Dict, List, Optional, Tuple

REPO_ROOT = Path(__file__).resolve().parents[3]
# The shipped manifests, installed by debian/rules under
# /usr/share/carlos-emr/o19-manifest/ (see util.MANIFEST_DIR in carlos-ctl).
MANIFEST_DIR = REPO_ROOT / "debian" / "assets" / "o19-manifest"
#: The manifest FORMAT version, carried by every file as `"format"`. Bump
#: it when a consumer could misread the previous shape (a renamed key, a
#: changed value type), never for content changes: the loader refuses a
#: format it does not know, and the content is versioned separately by
#: SCHEMA_MAP_VERSION / PROPS_MAP_VERSION.
MANIFEST_FORMAT = 1
#: Schema format 4 adds the merge refinements of issue #6479 (`exact_keys`,
#: `clinic_wins`) and the DX_CODE_TABLES / APPOINTMENT_STATUS_RULES keys. A
#: format 3 CLI would ignore the two table attributes and let CARLOS's seed
#: win on every clinic-customised status: it must refuse, not misread.
#: Format 6 requires the importer to derive clinic preferences after
#: replacing the Facility seed. Format 5 silently keeps install defaults.
# Format 7 requires verbatim native form copies, including zero dates,
# and validation of every revision, patient link and child answer.
# Format 8 requires clinical Invoice verification and an Ontario BC-AR
# destination. Older importers could silently archive personal invoices.
# Format 9 preserves Rourke 2009 NULL answers and zero dates in Ontario
# and BC, including the original answer columns of both BC editions.
SCHEMA_MANIFEST_FORMAT = 9
#: Preflight format 2 adds APPOINTMENT_STATUS_RULES to the inlined block.
PREFLIGHT_MANIFEST_FORMAT = 2


def manifest_format(kind: str) -> int:
    """The envelope format a manifest of `kind` carries; the CLI's
    o19manifest.manifest_format is the reading side of the same table."""
    if kind == "o19map-schema":
        return SCHEMA_MANIFEST_FORMAT
    if kind == "o19-preflight":
        return PREFLIGHT_MANIFEST_FORMAT
    return MANIFEST_FORMAT

#: manifest kind -> file name; the kind is written into the file too
MANIFEST_FILES = {
    "o19map-schema": "o19map_schema.json",
    "o19map-props": "o19map_props.json",
    "o19-preflight": "o19_preflight.json",
}
#: where the carlos-ctl package is imported from, in order (see
#: ctl_module); resolved once from --ctl-src / $CARLOS_CTL_SRC
CTL_SRC: Optional[Path] = None
#: the carlos_ctl modules the generator may import; imports below use
#: literal names so callers cannot choose executable module paths.
CTL_MODULES = ("o19_preflight",)
MIGRATION_DIR = REPO_ROOT / "database" / "mysql" / "migration"

# O19 schema sources, relative to --oscar-src, in load order. Data/ICD scripts
# are included because some of them CREATE tables (icd9.sql creates `icd9`,
# which exists in both systems — omitting these made icd9 look CARLOS-only).
O19_SQL_SOURCES = [
    "database/mysql/oscarinit.sql",
    "database/mysql/oscarinit_on.sql",
    "database/mysql/oscardata.sql",
    "database/mysql/oscardata_on.sql",
    "database/mysql/icd9.sql",
    "database/mysql/icd10.sql",
    "database/mysql/measurementMapData.sql",
    "database/mysql/caisi/*.sql",
    "database/mysql/caisi/updates/*.sql",
    "database/mysql/olis/olisinit.sql",
    "database/mysql/updates/*.sql",
]

O19_PROPERTIES = "src/main/resources/oscar_mcmaster.properties"
# the message bundle a carried sign-line template's ${...} tokens resolve
# against, on each side of the migration
O19_RESOURCE_BUNDLE = "src/main/resources/oscarResources_en.properties"
CARLOS_RESOURCE_BUNDLE = (REPO_ROOT / "src" / "main" / "resources"
                          / "oscarResources_en.properties")
# CARLOS data-normalisation script the importer replays on imported rows
# (Flyway runs on the stock deploy before the import and never sees them)
PREVENTION_TYPE_SCRIPT = (
    REPO_ROOT / "database" / "mysql" / "updates"
    / "update-2026-03-10-standardize-prevention-types.sql")
PREVENTION_ITEMS_XML = (REPO_ROOT / "src" / "main" / "resources" / "oscar"
                        / "prevention" / "PreventionItems.xml")
CARLOS_PROPERTIES = (REPO_ROOT / "src" / "main" / "resources"
                     / "carlos.properties")

MARKER_BEGIN = "# === BEGIN GENERATED DATA (generate_manifests.py) ==="
MARKER_END = "# === END GENERATED DATA ==="

COLUMN_KEYWORDS = {
    "primary", "unique", "key", "index", "constraint", "foreign",
    "fulltext", "check", "spatial",
}
_COLUMN_IDENTIFIER = r"(?:`(?:[^`]|``)+`|\w+)"


def unquote_identifier(token: str) -> str:
    """Decode a quoted MySQL identifier while preserving its actual name."""
    return token[1:-1].replace("``", "`") if token.startswith("`") else token


# --------------------------------------------------------------------------
# SQL DDL parsing (quote- and paren-aware; regexes only locate statements)
# --------------------------------------------------------------------------

def _walk_parens(text: str, open_idx: int) -> int:
    """Return index just past the ')' matching the '(' at open_idx.

    Respects '...', "..." and `...` quoting with backslash escapes, so
    parentheses inside string literals or quoted identifiers do not count.
    """
    depth = 0
    i = open_idx
    n = len(text)
    while i < n:
        c = text[i]
        if c in ("'", '"', "`"):
            quote = c
            i += 1
            while i < n:
                if text[i] == "\\" and quote != "`":
                    i += 2
                    continue
                if text[i] == quote:
                    # '' / "" style escaped quote inside literal
                    if quote != "`" and i + 1 < n and text[i + 1] == quote:
                        i += 2
                        continue
                    break
                i += 1
            i += 1
            continue
        if c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
            if depth == 0:
                return i + 1
        i += 1
    raise ValueError("unbalanced parentheses at offset {}".format(open_idx))


def _split_top_level(body: str) -> List[str]:
    """Split on commas not nested in parens or quotes."""
    parts: List[str] = []
    depth = 0
    cur: List[str] = []
    i = 0
    n = len(body)
    while i < n:
        c = body[i]
        if c in ("'", '"', "`"):
            quote = c
            cur.append(c)
            i += 1
            while i < n:
                cur.append(body[i])
                if body[i] == "\\" and quote != "`":
                    i += 1
                    if i < n:
                        cur.append(body[i])
                    i += 1
                    continue
                if body[i] == quote:
                    if quote != "`" and i + 1 < n and body[i + 1] == quote:
                        i += 1
                        cur.append(body[i])
                        i += 1
                        continue
                    break
                i += 1
            i += 1
            continue
        if c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
        if c == "," and depth == 0:
            parts.append("".join(cur))
            cur = []
        else:
            cur.append(c)
        i += 1
    parts.append("".join(cur))
    return parts


def strip_line_comments(text: str) -> str:
    """Remove ordinary SQL comments outside string literals.

    initcaisi.sql carries a commented-out `-- CREATE TABLE surveyData` whose
    empty body would otherwise REPLACE the real oscarinit definition. Quote
    state is tracked so INSERT data containing '--' is left untouched.
    """
    out: List[str] = []
    i = 0
    n = len(text)
    while i < n:
        c = text[i]
        if text.startswith("/*", i) and not text.startswith("/*!", i):
            end = text.find("*/", i + 2)
            end = n if end == -1 else end + 2
            out.extend(char if char in "\r\n" else " " for char in text[i:end])
            i = end
            continue
        if c in ("'", '"', "`"):
            quote = c
            out.append(c)
            i += 1
            while i < n:
                out.append(text[i])
                if text[i] == "\\" and quote != "`":
                    i += 1
                    if i < n:
                        out.append(text[i])
                    i += 1
                    continue
                if text[i] == quote:
                    if quote != "`" and i + 1 < n and text[i + 1] == quote:
                        i += 1
                        out.append(text[i])
                        i += 1
                        continue
                    break
                i += 1
            i += 1
            continue
        if c == "#" or (c == "-"
                        and text[i:i + 3] in ("-- ", "--\t", "--\n", "--\r")
                        or text[i:i + 2] == "--" and i + 2 == n):
            while i < n and text[i] != "\n":
                i += 1
            continue
        out.append(c)
        i += 1
    return "".join(out)


_CREATE_RE = re.compile(
    r"create\s+table\s+(if\s+not\s+exists\s+)?`?(\w+)`?\s*\(", re.I)
_DROP_RE = re.compile(r"drop\s+table\s+(?:if\s+exists\s+)?`?(\w+)`?", re.I)
_ALTER_RE = re.compile(r"alter\s+table\s+(?:if\s+exists\s+)?`?(\w+)`?\s+", re.I)
_RENAME_RE = re.compile(r"rename\s+table\s+`?(\w+)`?\s+to\s+`?(\w+)`?", re.I)
_INSERT_RE = re.compile(
    r"insert\s+(ignore\s+)?into\s+`?(\w+)`?[^;]*?values\s*", re.I)


class Statement:
    """One DDL statement located by walk_ddl().

    `body` is the CREATE's parenthesised column list or the ALTER's clause
    text; `sql` is the statement's source text, which the MariaDB oracle in
    verify_ddl_parse.py replays verbatim.
    """

    __slots__ = ("kind", "table", "body", "sql", "if_not_exists", "new_name")

    def __init__(self, kind: str, table: str, body: str = "", sql: str = "",
                 if_not_exists: bool = False, new_name: str = "") -> None:
        self.kind = kind
        self.table = table
        self.body = body
        self.sql = sql
        self.if_not_exists = if_not_exists
        self.new_name = new_name


def walk_ddl(text: str):
    """Yield the CREATE/DROP/RENAME/ALTER statements of `text`, in order.

    Document order is not a nicety: dump-style sources (the CARLOS V1
    baseline included) pair `DROP TABLE IF EXISTS x` with the `CREATE TABLE
    x` that follows it, so phase-ordered application -- all CREATEs, then
    all DROPs -- would delete every table a file both drops and creates.

    CREATE bodies are extracted by paren-walking so nothing inside a string
    literal is misread, and the cursor skips past each body so statement
    text inside an INSERTed string is never re-matched.

    Kept separate from Schema so literal DDL has two consumers: the model
    below, and verify_ddl_parse.py, which replays those statements through
    MariaDB. Known guarded dynamic CARLOS effects are modeled in load_schema;
    independent physical-contract inventory checks cover that separate path.
    """
    # Dynamic migrations contain DDL inside CONCAT string literals. Those
    # fragments are not executable declarations and can carry only part of
    # a column type. Preserve offsets while excluding them from matching.
    masked = list(text)
    uncommented = list(text)
    quote = None
    cursor = 0
    while cursor < len(text):
        char = text[cursor]
        if quote is None:
            if text.startswith("/*", cursor) and not text.startswith("/*!", cursor):
                end = text.find("*/", cursor + 2)
                end = len(text) if end == -1 else end + 2
                for index in range(cursor, end):
                    if text[index] not in "\r\n":
                        masked[index] = uncommented[index] = " "
                cursor = end
                continue
            if char in ("'", '"'):
                quote = char
                masked[cursor] = " "
        else:
            masked[cursor] = " "
            if char == "\\":
                cursor += 1
                if cursor < len(text):
                    masked[cursor] = " "
            elif char == quote:
                if cursor + 1 < len(text) and text[cursor + 1] == quote:
                    cursor += 1
                    masked[cursor] = " "
                else:
                    quote = None
        cursor += 1
    text = "".join(uncommented)
    searchable = "".join(masked)
    patterns = (("create", _CREATE_RE), ("drop", _DROP_RE),
                ("rename", _RENAME_RE), ("alter", _ALTER_RE))
    i = 0
    n = len(text)
    while i < n:
        # the earliest match across all four patterns, keyed on the offset
        # alone so nothing else in the tuple is ever compared
        found = [(m.start(), kind, m)
                 for kind, rx in patterns
                 for m in (rx.search(searchable, i),) if m]
        if not found:
            return
        _, kind, m = min(found, key=lambda hit: hit[0])
        if kind == "create":
            open_idx = m.end() - 1
            try:
                close = _walk_parens(text, open_idx)
            except ValueError:
                i = m.end()
                continue
            yield Statement("create", m.group(2),
                            body=text[open_idx + 1:close - 1],
                            sql=text[m.start():close],
                            if_not_exists=bool(m.group(1)))
            i = close
        elif kind == "drop":
            yield Statement("drop", m.group(1), sql=text[m.start():m.end()])
            i = m.end()
        elif kind == "rename":
            yield Statement("rename", m.group(1),
                            sql=text[m.start():m.end()], new_name=m.group(2))
            i = m.end()
        else:  # alter
            stmt_end = searchable.find(";", m.end())
            if stmt_end == -1:
                stmt_end = n
            yield Statement("alter", m.group(1),
                            body=text[m.end():stmt_end],
                            sql=text[m.start():stmt_end])
            i = stmt_end + 1


_POSITION_RE = re.compile(rf"\s+(?:(first)|after\s+({_COLUMN_IDENTIFIER}))\s*$", re.I)


def split_column_position(ctype: str) -> Tuple[str, Optional[str]]:
    """Split a trailing ``FIRST`` / ``AFTER <col>`` off a column definition.

    Returns ``(type_text, position)`` where position is None, "FIRST", or the
    column to sit after. Leaving the clause inside the type text was wrong
    twice over: the column landed at the end of the table rather than where
    MySQL puts it, and "AFTER id" travelled on as part of the declared type,
    which default_nondefault_expr() and the surrogate-key check then read.
    """
    m = _POSITION_RE.search(ctype)
    if not m:
        return ctype, None
    return ctype[:m.start()].rstrip(), ("FIRST" if m.group(1) else unquote_identifier(m.group(2)))


def place_column(cols: Dict[str, str], name: str, ctype: str,
                 position: Optional[str]) -> Dict[str, str]:
    """Insert or move `name` per MySQL's FIRST / AFTER positioning.

    Column ORDER is not cosmetic here: it is what the manifest emits as each
    table's `cols` list, so a generator that always appends describes a table
    the clinic does not have. 27 ALTERs in the OSCAR 19 corpus position a
    column this way -- `vacancy.vacancyName AFTER id`,
    `demographic.preferred_lang AFTER chart_no`, `formConsult.t_name2 AFTER
    t_name` among them.

    An AFTER naming a column the model does not carry falls back to
    appending; a real server would refuse the statement outright, so there is
    no correct position to choose and appending at least keeps the column.
    """
    if position is None and name in cols:
        cols[name] = ctype                     # plain redefinition, in place
        return cols
    rest = [(k, v) for k, v in cols.items() if k != name]
    if position == "FIRST":
        return dict([(name, ctype)] + rest)
    anchor = None
    if position is not None:
        lower = position.lower()
        anchor = next((k for k, _v in rest if k.lower() == lower), None)
    if anchor is None:
        return dict(rest + [(name, ctype)])
    out: Dict[str, str] = {}
    for k, v in rest:
        out[k] = v
        if k == anchor:
            out[name] = ctype
    return out


def resolve_pk_case(pk: List[str], cols: Dict[str, str]) -> List[str]:
    """Bind each PRIMARY KEY name to the column it actually names.

    MySQL resolves a column reference case-insensitively, so
    ``ID int(10) ... PRIMARY KEY (id)`` -- which OSCAR's update-hsfo.sql
    writes for three tables -- has `ID` as its primary key, not `id`.
    Recording the clause's spelling verbatim left `pks[t][0]` naming a
    column absent from `tables[t]`, and the surrogate-PK detection in
    build_tables() looks the name up in that dict: the miss reads as "no
    integer surrogate key", so no id map is built and no child foreign
    key is remapped through one. Harmless for the three tables that hit
    it today (all archive-class, which carry neither), and silent if one
    ever became copy- or merge-class.

    A name matching no column is dropped: MySQL would refuse the CREATE
    outright, so carrying it forward could only mislead.
    """
    by_lower = {c.lower(): c for c in cols}
    return [by_lower[c.lower()] for c in pk if c.lower() in by_lower]


class Schema:
    """Table -> ordered {column: type}, plus primary keys.

    if_not_exists_mode:
      "skip"  — a guarded CREATE on an existing table is a no-op (exact
                MySQL semantics; right for the deterministic CARLOS side).
      "union" — a guarded CREATE merges columns the table does not have
                yet. Right for the O19 side, whose patch history re-issues
                tables through overlapping scripts: the manifest should be
                the SUPERSET of live schemas, with per-site stragglers
                handled by the ETL's runtime column intersection and the
                preflight unknown-column flow.
    """

    def __init__(self, if_not_exists_mode: str = "skip") -> None:
        self.tables: Dict[str, Dict[str, str]] = {}
        self.pks: Dict[str, List[str]] = {}
        self.if_not_exists_mode = if_not_exists_mode

    def apply_create(self, name: str, body: str,
                     if_not_exists: bool = False) -> None:
        """Read complete quoted column names and retain union/guarded CREATE rules."""
        # CREATE TABLE IF NOT EXISTS on an existing table is a NO-OP in
        # MySQL — the restore migrations (V1.0.5/V1.0.6) re-issue old
        # definitions guarded this way, and replacing the baseline's
        # fuller definition with them silently dropped columns.
        merge_into: Optional[Dict[str, str]] = None
        if name in self.tables:
            if self.if_not_exists_mode == "union":
                # patch-soup model: a re-issued CREATE (guarded or not) on a
                # live database never removes columns — an unguarded one
                # simply errors and a guarded one no-ops — so the parsed
                # schema unions columns instead of replacing the table.
                merge_into = self.tables[name]
            elif if_not_exists:
                return
        cols: Dict[str, str] = {}
        pk: List[str] = []
        for part in _split_top_level(body):
            part = part.strip()
            if not part:
                continue
            m = re.match(rf"({_COLUMN_IDENTIFIER})\s*(.*)", part, re.S)
            if not m:
                continue
            quoted = m.group(1).startswith("`")
            first = unquote_identifier(m.group(1))
            # A BACKTICKED first token is a column name, never a
            # constraint keyword -- MySQL requires the quoting precisely
            # so a column may be called `key`, `index` or `check`. Without
            # this, such a column vanished from the map entirely: not
            # copied, not listed as dropped, not shadow-captured, and
            # invisible to the unruled-rename gate, which is a silent
            # data drop rather than a parse warning. O19 has one live
            # case (`key` in phr_document_ext), harmless today only
            # because that table is archive-class and carries no column
            # map.
            if not quoted and first.lower() in COLUMN_KEYWORDS:
                pm = re.match(r"primary\s+key\s*\((.*)\)", part, re.I | re.S)
                if pm:
                    # `col`(20) -- MySQL allows an index prefix in a
                    # PRIMARY KEY. Split the prefix off FIRST: stripping
                    # backticks first leaves the closing one attached to
                    # the name (`col` -> col`(20) -> col`).
                    pk = [unquote_identifier(c.strip().split("(")[0].strip())
                          for c in pm.group(1).split(",")]
                continue
            ctype = re.sub(r"\s+", " ", m.group(2)).strip().rstrip(",")
            inline_pk = re.search(r"\bprimary\s+key\b", ctype, re.I)
            if inline_pk and not pk:
                pk = [first]
            cols[first] = ctype
        if merge_into is not None:
            existing_lower = {c.lower() for c in merge_into}
            for c, ctype in cols.items():
                if c.lower() not in existing_lower:
                    merge_into[c] = ctype
            return
        # a later unguarded CREATE (updates re-creating) replaces it
        self.tables[name] = cols
        pk = resolve_pk_case(pk, cols)
        if pk:
            self.pks[name] = pk
        elif name in self.pks:
            del self.pks[name]

    def apply_alter(self, name: str, clause_text: str) -> None:
        """Apply ordered column/key changes while retaining names and declarations."""
        if name not in self.tables:
            # ALTER against a table this source set never created (e.g. a
            # BC-only table altered by a shared update script) — ignore.
            return
        cols = self.tables[name]
        for clause in _split_top_level(clause_text):
            clause = clause.strip().rstrip(";").strip()
            # parenthesized multi-column form: ADD (a INT, b VARCHAR(5))
            m = re.match(r"add\s+(?:column\s+)?\((.+)\)\s*$", clause,
                         re.I | re.S)
            if m:
                for part in _split_top_level(m.group(1)):
                    pm = re.match(rf"\s*({_COLUMN_IDENTIFIER})\s+(.+)", part, re.S)
                    if pm and (pm.group(1).startswith("`") or pm.group(1).lower() not in COLUMN_KEYWORDS):
                        cols[unquote_identifier(pm.group(1))] = re.sub(
                            r"\s+", " ", pm.group(2)).strip()
                continue
            # `ALTER TABLE x DROP PRIMARY KEY` -- ignored entirely until the
            # MariaDB oracle compared keys on ALTERs, which is how seven
            # tables in the O19 update history (rschedule, scheduledate,
            # reportTemplates, hash_audit, log, billingperclimit,
            # msgDemoMap) kept a key the clinic's database does not have.
            # The generic DROP COLUMN branch below never sees this: its
            # keyword guard excludes "primary".
            if re.match(r"drop\s+primary\s+key\s*$", clause, re.I):
                self.pks.pop(name, None)
                continue
            # ...and its mirror: `ADD PRIMARY KEY (col, ...)`, which the
            # ADD COLUMN branch below never reaches because its keyword
            # guard excludes "primary". reportTemplates drops the key and
            # re-adds it this way in the same statement.
            # The optional name between `KEY` and `(` is an index name:
            # `ADD PRIMARY KEY billcenter_code(billcenter_code)`
            # (update-2012-10-30.sql, the single occurrence in the corpus).
            # MySQL accepts it and then discards it -- a primary key is
            # always called PRIMARY -- so it is skipped, not recorded.
            pm = re.match(r"add\s+(?:constraint\s+`?\w+`?\s+)?primary\s+"
                          r"key(?:\s+`?\w+`?)?\s*\((.*)\)\s*$",
                          clause, re.I | re.S)
            if pm:
                added = [unquote_identifier(c.strip().split("(")[0].strip())
                         for c in pm.group(1).split(",")]
                added = resolve_pk_case(added, cols)
                if added:
                    self.pks[name] = added
                continue
            m = re.match(r"add\s+(?:column\s+)?(?:if\s+not\s+exists\s+)?"
                         rf"({_COLUMN_IDENTIFIER})\s+(.+)", clause, re.I | re.S)
            if m and (m.group(1).startswith("`") or m.group(1).lower() not in COLUMN_KEYWORDS):
                column = unquote_identifier(m.group(1))
                ctype, position = split_column_position(
                    re.sub(r"\s+", " ", m.group(2)).strip())
                cols = place_column(cols, column, ctype, position)
                self.tables[name] = cols
                # ...and the other half of the same pair: five of those
                # seven files drop the key and then add a column that
                # declares the new one inline
                if re.search(r"\bprimary\s+key\b", ctype, re.I):
                    self.pks[name] = [column]
                continue
            m = re.match(rf"drop\s+(?:column\s+)?({_COLUMN_IDENTIFIER})\s*$", clause, re.I)
            if m and (m.group(1).startswith("`") or m.group(1).lower() not in (
                    "primary", "index", "key", "foreign")):
                # a column reference is case-insensitive in MySQL, so
                # `DROP COLUMN name` drops a column declared `NAME`
                victim = next((c for c in cols
                               if c.lower() == unquote_identifier(m.group(1)).lower()), None)
                if victim is not None:
                    del cols[victim]
                continue
            m = re.match(
                rf"change\s+(?:column\s+)?({_COLUMN_IDENTIFIER})\s+({_COLUMN_IDENTIFIER})\s+(.+)",
                clause, re.I | re.S)
            if m:
                old, new, ctype = unquote_identifier(m.group(1)), unquote_identifier(m.group(2)), m.group(3)
                # `change name NAME ...` renames the column declared `name`:
                # the reference is case-insensitive even though the result
                # is not. Matching case-sensitively left the old spelling
                # standing (update-2012-11-11.sql on vacancy_template).
                old = next((c for c in cols if c.lower() == old.lower()), old)
                if old in cols and name in self.pks:
                    # the key follows the column: leaving the old spelling
                    # in self.pks names a column that no longer exists, and
                    # the surrogate-key detection looks that name up in
                    # tables[t] -- the same miss resolve_pk_case() fixes for
                    # CREATE, one statement later
                    self.pks[name] = [new if c == old else c
                                      for c in self.pks[name]]
                if old in cols:
                    # preserve position: rebuild dict with rename in place
                    rebuilt: Dict[str, str] = {}
                    for k, v in cols.items():
                        if k == old:
                            rebuilt[new] = re.sub(r"\s+", " ", ctype).strip()
                        else:
                            rebuilt[k] = v
                    self.tables[name] = rebuilt
                    cols = rebuilt
                continue
            # Keep the final declaration as well as the names. Ignoring
            # MODIFY hid capacity changes in later OSCAR/CARLOS updates.
            m = re.match(rf"modify\s+(?:column\s+)?({_COLUMN_IDENTIFIER})\s+(.+)",
                         clause, re.I | re.S)
            if m:
                identifier = unquote_identifier(m.group(1))
                column = next((c for c in cols
                               if c.lower() == identifier.lower()), None)
                if column is not None:
                    ctype, position = split_column_position(
                        re.sub(r"\s+", " ", m.group(2)).strip())
                    cols = place_column(cols, column, ctype, position)
                    self.tables[name] = cols
                continue
        # A DROP COLUMN takes the column out of the primary key too, and a
        # key naming no column would be looked up in tables[t] and missed.
        # Re-resolving against the final column set covers every clause that
        # removes or re-spells one, including any added later.
        if name in self.pks:
            resolved = resolve_pk_case(self.pks[name], cols)
            if resolved:
                self.pks[name] = resolved
            else:
                del self.pks[name]

    def feed(self, text: str) -> None:
        """Apply every DDL statement in `text`, in document order."""
        for stmt in walk_ddl(text):
            self.apply(stmt)

    def apply(self, stmt: "Statement") -> None:
        """Apply one walked statement to the model."""
        if stmt.kind == "create":
            self.apply_create(stmt.table, stmt.body,
                              if_not_exists=stmt.if_not_exists)
        elif stmt.kind == "drop":
            self.tables.pop(stmt.table, None)
            self.pks.pop(stmt.table, None)
        elif stmt.kind == "rename":
            old, new = stmt.table, stmt.new_name
            if old in self.tables:
                self.tables[new] = self.tables.pop(old)
                if old in self.pks:
                    self.pks[new] = self.pks.pop(old)
        else:  # alter
            self.apply_alter(stmt.table, stmt.body)


def count_insert_rows(text: str) -> Dict[str, int]:
    """Count VALUES tuples per table (extended INSERTs counted per tuple).

    INSERT IGNORE tuples count too: forward migrations seed whole tables
    that way (V1.0.5's lst_* lookups, bed_type), and skipping them left
    those copy-class tables with a floor of 0 that every Flyway-built
    target violates. A re-added row that a later migration deletes is
    accounted for by SEED_COUNT_DELETIONS, not by the counter."""
    counts: Dict[str, int] = {}
    for m in _INSERT_RE.finditer(text):
        table = m.group(2)
        i = m.end()
        # walk tuples: '(' ... ')' [, '(' ... ')']* until ';'
        n = len(text)
        rows = 0
        while i < n:
            while i < n and text[i] in " \r\n\t":
                i += 1
            if i >= n or text[i] != "(":
                break
            i = _walk_parens(text, i)
            rows += 1
            while i < n and text[i] in " \r\n\t":
                i += 1
            if i < n and text[i] == ",":
                i += 1
                continue
            break
        counts[table] = counts.get(table, 0) + rows
    return counts


_SQL_STRING_ESCAPES = {
    "0": "\0", "b": "\b", "n": "\n", "r": "\r", "t": "\t", "Z": "\x1a",
    "'": "'", '"': '"', "\\": "\\", "%": r"\%", "_": r"\_",
}
_SQL_STRING = r"'(?:[^'\\]|\\[\s\S]|'')*'|\"(?:[^\"\\]|\\[\s\S]|\"\")*\""
_SQL_STRING_RE = re.compile(_SQL_STRING)


def _unquote_sql(literal: str) -> str:
    """Decode one MariaDB string literal in the seed scripts' SQL mode."""
    quote = literal[0]
    body = literal[1:-1]

    def decode(match):
        escaped = match.group(1)
        if escaped is None:
            return quote
        if escaped not in _SQL_STRING_ESCAPES:
            raise SystemExit(f"unsupported SQL string escape: {match.group()!r}")
        return _SQL_STRING_ESCAPES[escaped]

    return re.sub(r"\\([\s\S])|" + re.escape(quote * 2), decode, body)


#: An INSERT whose rows `seed_rows` reads: an optional column list, and
#: `VALUE` as well as `VALUES` -- OSCAR's update-2009-02-25b.sql inserts
#: its `f` status with the singular form, which MySQL accepts.
_SEED_INSERT_RE = re.compile(
    r"insert\s+(?:ignore\s+)?into\s+`?(\w+)`?\s*(\([^()]*\))?\s*"
    r"values?\s*(?=\()", re.I)
_SEED_INT_RE = re.compile(r"[-+]?\d+")
_DEFAULT_RE = re.compile(r"\bdefault\s+(" + _SQL_STRING + r"|null\b|[-+]?\d+)", re.I)


def sql_scalar(field: str):
    """One literal of a VALUES tuple as Python: a quoted string unquoted,
    NULL as None, an integer as int. Anything else (an expression, a
    function call) is refused: a seed row the generator cannot read
    exactly must not become a "stock" value by approximation."""
    f = field.strip()
    if _SQL_STRING_RE.fullmatch(f):
        return _unquote_sql(f)
    if f.upper() == "NULL":
        return None
    if _SEED_INT_RE.fullmatch(f):
        return int(f)
    raise SystemExit("unsupported seed literal: {0!r}".format(f))


def seed_rows(text: str, table: str, columns: List[str]) -> List[Dict[str, object]]:
    """Every row an INSERT into `table` in `text` writes, as {column:
    value}, in file order. `text` must be comment-stripped.

    A statement with a column list fills those columns; one without
    fills `columns` (the table's column order) positionally, so a tuple
    written before later columns were appended fills only the leading
    ones. A column the statement does not set is ABSENT from the dict,
    for the caller to take at its default."""
    return [{name: sql_scalar(value) for name, value in fields.items()}
            for fields in _seed_insert_fields(text, table, columns)]


def seed_string_column(text: str, table: str, columns: List[str], column: str) -> List[str]:
    """Read the quoted field for a named column without decoding other fields."""
    out: List[str] = []
    for fields in _seed_insert_fields(text, table, columns):
        if column not in fields:
            continue
        value = sql_scalar(fields[column])
        if not isinstance(value, str):
            raise SystemExit(f"{table}.{column}: expected a quoted seed value")
        out.append(value)
    return out


def _seed_insert_fields(text: str, table: str, columns: List[str]):
    for m in _SEED_INSERT_RE.finditer(text):
        if m.group(1) != table:
            continue
        names = columns
        if m.group(2):
            canonical_names = {name.lower(): name for name in columns}
            names = [unquote_identifier(c.strip()).lower()
                     for c in m.group(2)[1:-1].split(",")]
            names = [canonical_names.get(name, name) for name in names]
        i = m.end()
        n = len(text)
        while i < n:
            while i < n and text[i] in " \r\n\t":
                i += 1
            if i >= n or text[i] != "(":
                break
            end = _walk_parens(text, i)
            fields = _split_top_level(text[i + 1:end - 1])
            if len(fields) > len(names):
                raise SystemExit("{0}: a seed row has {1} values for {2} "
                                 "columns".format(table, len(fields), len(names)))
            yield dict(zip(names, fields))
            i = end
            while i < n and text[i] in " \r\n\t":
                i += 1
            if i < n and text[i] == ",":
                i += 1
                continue
            break


def column_default(table: str, column: str, definition: str):
    """The value a column takes when an INSERT does not set it: its
    literal DEFAULT, else NULL for a nullable column. A NOT NULL column
    with no default has no such value, and is refused."""
    m = _DEFAULT_RE.search(definition)
    if m:
        return sql_scalar(m.group(1))
    if re.search(r"\bnot\s+null\b", definition, re.I):
        raise SystemExit("{0}.{1}: NOT NULL with no default, so a seed row "
                         "that omits it has no stock value".format(table, column))
    return None


def stock_rows(oscar_root: Path, sources: List[Path], o19: "Schema", table: str,
               columns: List[str]) -> Tuple[List[list], List[str]]:
    """The stock OSCAR rows of `table`: every row an OSCAR 19 seed or
    update script inserts, projected onto `columns` (key first), a column
    the script does not set at the column's default. Also returns the key
    values a FRESH install seeds (the scripts outside `updates/`).

    The update scripts count because a clinic that started on an older
    OSCAR holds THEIR rows, not the fresh seed's: update-2008-04-21.sql
    created the statuses before short letters existed, so those rows have
    NULL short letters; update-2009-02-25b.sql added `f` as "Custumized 6".
    A clinic that never touched them changed nothing, and a stock row that
    differs only because the clinic upgraded must not count as its own."""
    if table not in o19.tables:
        raise SystemExit("{0}: not an OSCAR 19 table".format(table))
    order = list(o19.tables[table])
    rows = set()
    fresh = set()
    for path in sources:
        text = strip_line_comments(read_sql(path))
        for row in seed_rows(text, table, order):
            values = tuple(row[c] if c in row else column_default(
                table, c, o19.tables[table][c]) for c in columns)
            rows.add(values)
            if "updates" not in path.relative_to(oscar_root).parts:
                fresh.add(values[0])
    if not fresh:
        raise SystemExit(f"{table}: no fresh-install stock OSCAR 19 rows found")
    return ([list(r) for r in sorted(rows, key=repr)],
            sorted(fresh))


_PREVENTION_MAP_RE = re.compile(
    r"UPDATE\s+preventions\s+SET\s+prevention_type\s*=\s*'([^']+)'\s+"
    r"WHERE\s+prevention_type\s*=\s*'([^']+)'\s*;", re.I)


# Only rewrite a legacy entry when both spellings describe the same recorded product.
EQUIVALENT_PREVENTION_CODES = {
    "CHOLERA": "Chol-O", "dTap": "Tdap", "DTaP-HBV-IPV-Hib": "DTaP-HB-IPV-Hib",
    "Flu": "Inf", "HepA": "HA", "HepAB": "HAHB", "HepB": "HB", "HPV Vaccine": "HPV",
    "MenC-C": "Men-C-C", "MMRV": "MMR-Var", "Pneumovax": "Pneu-P-23", "Rabies": "Rab",
    "Typhoid": "Typh-I", "VZ": "Var", "Zostavax": "LZV",
}


def parse_prevention_type_map(text: str) -> Dict[str, str]:
    """legacy prevention_type -> canonical code, from the direct-mapping
    UPDATE statements of the standardize-prevention-types script (the
    script's catch-all section uses a different statement shape and is
    deliberately not replicated by the importer)."""
    out: Dict[str, str] = {}
    for canonical, legacy in _PREVENTION_MAP_RE.findall(text):
        if legacy in out and out[legacy] != canonical:
            raise SystemExit("prevention type {!r} mapped twice ({} / {})"
                             .format(legacy, out[legacy], canonical))
        out[legacy] = canonical
    return out


_PREVENTION_ITEM_RE = re.compile(r"<item\b[^>]*?\bname=\"([^\"]+)\"", re.S)


def parse_prevention_items(text: str) -> List[str]:
    """The canonical prevention type codes PreventionItems.xml declares."""
    return sorted(set(_PREVENTION_ITEM_RE.findall(text)))


#: Java root scanned for the entity mappings behind `PRIMITIVE_COLUMNS`.
JAVA_ROOT = REPO_ROOT / "src" / "main" / "java"

#: `@Table` and `@jakarta.persistence.Table` both appear in this tree
#: (28 files use the fully qualified form), and missing one of them
#: silently drops a whole entity from the scan -- which is how
#: `casemgmt_note` was missed the first time, leaving every migrated
#: chart's notes pane answering HTTP 500.
_TABLE_RE = re.compile(
    r"@(?:jakarta\.persistence\.)?Table\s*\(\s*name\s*=\s*\"([^\"]+)\"")
_DEFAULT_ENTITY_RE = re.compile(
    r"@(?:jakarta\.persistence\.)?Entity\s+public\s+class\s+(\w+)\b")
_PRIMITIVE = r"boolean|byte|short|int|long|float|double|char"
#: a field declaration whose Java type is a PRIMITIVE. `String`, the
#: boxed types and every entity reference are deliberately absent,
#: because those can hold null.
_PRIMITIVE_FIELD_RE = re.compile(
    r"(?:private|protected|public)\s+(?:final\s+)?"
    r"(?:" + _PRIMITIVE + r")\s+(\w+)\s*[;=]")
# CVCImmunization.ispa has package access. Anchoring a bare type at the
# start of a line avoids treating static and transient members as columns.
_PACKAGE_FIELD_RE = re.compile(
    r"^[ \t]*(?:" + _PRIMITIVE + r")\s+(\w+)\s*[;=]", re.MULTILINE)
#: a GETTER whose return type is a primitive. CARLOS mixes field access
#: and PROPERTY access: `CaseManagementNote` annotates its getters, so
#: its fields carry no `@Column` at all and the field name is not the
#: column name (`includeissue` is `include_issue_innote`). Reading the
#: getters is the only way to see those.
_PRIMITIVE_GETTER_RE = re.compile(
    r"public\s+(?:final\s+)?(?:" + _PRIMITIVE + r")\s+"
    r"(?:get|is)(\w+)\s*\(\s*\)")
_COLUMN_NAME_RE = re.compile(
    r"@(?:jakarta\.persistence\.)?Column\s*\([^)]*\bname\s*=\s*"
    r"\"([^\"]+)\"")
_TRANSIENT_RE = re.compile(r"@(?:jakarta\.persistence\.)?Transient\b")
_ID_RE = re.compile(r"@(?:jakarta\.persistence\.)?(?:Embedded)?Id\b")
#: an explicit `@Access(AccessType.X)`. JPA lets an entity DECLARE its
#: access type, and that declaration outranks where the identifier sits.
#: `value =` is optional in Java's single-element annotation syntax, so
#: both `@Access(AccessType.PROPERTY)` and
#: `@Access(value = AccessType.PROPERTY)` are legal and mean the same
#: thing. All 34 entities here use the first form today; accepting both
#: costs nothing and keeps a rename from silently changing a ruling.
_ACCESS_RE = re.compile(
    r"@(?:jakarta\.persistence\.)?Access\s*\(\s*"
    r"(?:value\s*=\s*)?"
    r"(?:jakarta\.persistence\.)?AccessType\.(\w+)")
#: any member declaration at class-body depth -- used only to see which
#: KIND of member the entity's `@Id` sits on.
_ANY_FIELD_RE = re.compile(
    r"(?:private|protected|public)\s+(?:final\s+)?"
    r"[\w.$]+(?:\s*<[^;=()]*>)?(?:\s*\[\s*\])*\s+\w+\s*[;=]")
_ANY_GETTER_RE = re.compile(
    r"public\s+(?:final\s+)?[\w.$]+(?:\s*<[^;()]*>)?(?:\s*\[\s*\])*"
    r"\s+(?:get|is)\w+\s*\(\s*\)")


def _column_name(annotations: str) -> Optional[str]:
    """The `@Column(name = ...)` of one member, with JPA's quoting
    removed.

    CARLOS spells a column whose name is a MySQL reserved word with
    backticks INSIDE the annotation -- `@Column(name = "`repeat`")` on
    `Favorite.repeat` -- which is JPA's way of asking the provider to
    quote the identifier, not part of the identifier. Passing the
    backticks through would produce a manifest column no CARLOS schema
    carries, and the caller would silently drop a genuinely primitive
    column."""
    named = _COLUMN_NAME_RE.search(annotations)
    if not named:
        return None
    return named.group(1).strip().strip("`\"")


def jpa_access_is_property(text: str, depths: List[int]) -> bool:
    """True when this entity is mapped through its GETTERS.

    JPA decides an entity's access type by where its `@Id` sits: on a
    field, the provider reads fields and every annotation on a getter is
    IGNORED; on a getter, it reads properties. The distinction matters
    here because the two disagree about nullability. `BillingONPayment`
    holds `private Integer paymentTypeId` (field access) and exposes
    `public int getPaymentTypeId()`; Hibernate hydrates the FIELD, which
    takes NULL happily, so reading the getter would have the import
    write 0 over a value the clinic left empty. `ConsentType.active` is
    the same shape.

    An explicit class-level `@Access(AccessType.X)` is read FIRST,
    because JPA lets an entity declare its access type and that
    declaration outranks where its identifier happens to sit. All 34
    entities in this tree that carry one also carry a local `@Id` that
    agrees with it today — reading the annotation is what keeps that a
    fact rather than a coincidence, and what protects an entity that
    later inherits its `@Id` from a `@MappedSuperclass`.

    No identifier and no `@Access` at all (a mapped-superclass fragment,
    an `@Embeddable`) is treated as field access: the conservative
    answer, since it only ever drops columns from the manifest."""
    declared = _ACCESS_RE.search(text)
    while declared is not None and depths[declared.start()] != 0:
        declared = _ACCESS_RE.search(text, declared.end())
    if declared is not None:
        return declared.group(1).upper() == "PROPERTY"
    found = _ID_RE.search(text)
    while found is not None and depths[found.start()] != 1:
        found = _ID_RE.search(text, found.end())
    if found is None:
        return False
    rest = text[found.end():]
    field = _ANY_FIELD_RE.search(rest)
    getter = _ANY_GETTER_RE.search(rest)
    if getter is None:
        return False
    return field is None or getter.start() < field.start()


def _blank_literals(text: str) -> str:
    """`text` with comments and string/char literals blanked to spaces,
    same length. Used only to count brace depth: a `{` inside a comment
    or a string would otherwise move every field after it into an
    imaginary method body."""
    out = list(text)
    i, n = 0, len(text)
    while i < n:
        c = text[i]
        if c == "/" and i + 1 < n and text[i + 1] == "/":
            while i < n and text[i] != "\n":
                out[i] = " "
                i += 1
        elif c == "/" and i + 1 < n and text[i + 1] == "*":
            out[i] = out[i + 1] = " "
            i += 2
            while i < n and not (text[i] == "*" and i + 1 < n
                                 and text[i + 1] == "/"):
                if text[i] != "\n":
                    out[i] = " "
                i += 1
            if i < n:
                out[i] = " "
                if i + 1 < n:
                    out[i + 1] = " "
                i += 2
        elif c in "\"'":
            quote = c
            i += 1
            while i < n and text[i] != quote:
                if text[i] == "\\":
                    out[i] = " "
                    i += 1
                if i < n and text[i] != "\n":
                    out[i] = " "
                i += 1
            if i < n:
                i += 1
        else:
            i += 1
    return "".join(out)


def _depths(text: str) -> List[int]:
    """Brace depth BEFORE the character at each offset."""
    blanked = _blank_literals(text)
    depth = 0
    out = []
    for c in blanked:
        out.append(depth)
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
    return out


#: Columns that keep the fallback of a primitive column although the
#: entity can load NULL by now (`Prevention` holds both as `Character`).
#: The import has to stay as the released carlos-ctl does it: its own copy
#: of the manifest carries these columns, and the value that it stores for
#: a missing state decides whether a dashboard counts the prevention.
#: Remove this together with the next carlos-ctl release.
#: The pinned CLI also requires the original message-routing rule for
#: dumps predating update-2019-03-28.sql and its two adaptive columns.
#: Retire the pair with the companion change and populated upgrade proof.
#: `casemgmt_note.archived` is kept for its readers. The queries behind the
#: chart's CPP boxes, consultation requests, decision support, the provider
#: service report and the eForm note tags all ask for `archived = 0`. NULL
#: never meets that, so a note imported with NULL would drop out of them.
#: Keep it until those queries accept NULL.
KEPT_PRIMITIVE_COLUMNS = {
    "casemgmt_note": ("archived",),
    "preventions": ("never", "refused"),
    "messagelisttbl": ("destinationFacilityId", "sourceFacilityId"),
}


def scan_primitive_columns(java_root: Path, ov_schema=None) -> Dict[str, List[str]]:
    """{table (as the entity spells it): [column, ...]} for every column
    a CARLOS JPA entity maps to a JAVA PRIMITIVE.

    Insertability is not readability. Hibernate cannot hydrate NULL into
    an `int` field: it throws `IllegalArgumentException: Can not set int
    field ... to null value` the first time anything loads the row. So a
    NULL the schema permits is still a row the application cannot read,
    and the ETL has to supply a value for these columns whatever the
    column's own nullability says. Measured, not theorised: a migrated
    clinic's schedule answered HTTP 500 for every provider holding a
    message, because `messagelisttbl.destinationFacilityId` --
    nullable, and absent from the OSCAR 19 dump entirely -- reached
    `MessageList.destinationFacilityId`, an `int`.

    Deliberately conservative, because a column wrongly included would
    have the import write a type zero where the clinic meant NULL:

    * require one named `@Table`, or a reviewed stable table mapped by
      one plain `@Entity` using its class name as the default table;
    * only declarations at CLASS BODY depth count, so a local variable
      inside a method cannot be mistaken for a field (`boolean matches
      = ...` in an `equals` override is the shape that would);
    * `static` and `@Transient` fields are skipped;
    * GETTERS are read only on an entity JPA maps through its getters
      (`jpa_access_is_property`) -- on a field-access entity a primitive
      getter over a boxed field says nothing about what the column may
      hold;
    * a column name the CARLOS schema does not carry is dropped by the
      caller."""
    if ov_schema is None:
        ov_schema = load_module(Path(__file__).with_name("overrides_schema.py"))
    reviewed = set().union(*ov_schema.STABLE_COPY_TABLES.values())
    out: Dict[str, List[str]] = {}
    for path in sorted(java_root.rglob("*.java")):
        text = path.read_text(encoding="utf-8", errors="replace")
        tables = _TABLE_RE.findall(text)
        package_fields = []
        if not tables and path.stem in reviewed:
            # A new default mapping must not change NULL handling in any
            # unrelated table. Reject renamed, nested or ambiguous entities.
            code = _blank_literals(text)
            entity = _DEFAULT_ENTITY_RE.search(code)
            if (not entity or entity.group(1) != path.stem or "{" in code[:entity.start()]
                    or re.search(r"@(?:jakarta\.persistence\.)?Table\b", code)
                    or len(re.findall(r"@(?:jakarta\.persistence\.)?Entity\b", code)) != 1):
                continue
            tables = [path.stem]
            package_fields = list(_PACKAGE_FIELD_RE.finditer(code))
        if len(tables) != 1:
            continue
        depths = _depths(text)
        columns = []

        def annotations_before(start: int) -> str:
            """The annotations attached to the member starting at
            `start`: everything back to the previous statement or block
            boundary."""
            head = text[:start]
            cut = max(head.rfind(";"), head.rfind("}"), head.rfind("{"))
            return head[cut + 1:]

        for m in list(_PRIMITIVE_FIELD_RE.finditer(text)) + package_fields:
            # depth 1 is the class body: depth 0 is outside the class and
            # depth 2+ is inside a method, a constructor or an initializer
            if depths[m.start()] != 1:
                continue
            annotations = annotations_before(m.start())
            if _TRANSIENT_RE.search(annotations) or " static " in m.group(0):
                continue
            named = _column_name(annotations)
            columns.append(named if named else m.group(1))
        # ...and the getters, but ONLY where JPA reads them. On a
        # field-access entity the getter's type is the API's, not the
        # persisted state's, and a primitive getter over a boxed field
        # would have the import write a zero the clinic never had.
        if jpa_access_is_property(text, depths):
            for m in _PRIMITIVE_GETTER_RE.finditer(text):
                if depths[m.start()] != 1:
                    continue
                annotations = annotations_before(m.start())
                if _TRANSIENT_RE.search(annotations):
                    continue
                named = _column_name(annotations)
                if named:
                    columns.append(named)
                else:
                    # JPA's default: the property name, first letter
                    # lowered
                    prop = m.group(1)
                    columns.append(prop[:1].lower() + prop[1:])
        if columns:
            out.setdefault(tables[0], []).extend(columns)
    return {t: sorted(set(cols)) for t, cols in out.items()}


def read_sql(path: Path) -> str:
    """Read one SQL source. Undecodable bytes are replaced rather than
    fatal: the O19 tree carries latin1-era files, and a stray byte in a
    comment must not stop the whole generation."""
    return path.read_text(encoding="utf-8", errors="replace")


def load_schema(files: List[Path],
                if_not_exists_mode: str = "skip") -> Schema:
    """Parse a list of SQL files into one `Schema`, applying CREATEs and
    ALTERs in the order given.

    Order matters: the O19 `updates/*.sql` patches redefine tables the
    base init created, so the caller passes the base files first."""
    schema = Schema(if_not_exists_mode)
    for f in files:
        feed_schema_file(schema, f)
    return schema


def widen_varchar(schema: Schema, table: str, column: str, length: int) -> None:
    """Model one guarded widen-only MODIFY of a CARLOS migration: the
    column becomes VARCHAR(`length`) unless it is already at least that
    wide, and keeps the rest of its declaration, which the migration
    re-states from information_schema (nullability, default, comment)."""
    cols = schema.tables.get(table, {})
    declared = next((c for c in cols if c.lower() == column.lower()), None)
    m = re.match(r"varchar\((\d+)\)(.*)$", cols.get(declared) or "", re.I | re.S)
    if not m:
        raise ValueError("widening {0}.{1} requires its VARCHAR declaration"
                         .format(table, column))
    if int(m.group(1)) < length:
        schema.apply_alter(table, "MODIFY COLUMN `{0}` varchar({1}){2}".format(
            declared, length, m.group(2)))


def feed_schema_file(schema: Schema, f: Path) -> None:
    """Apply one SQL file to `schema`, including the modeled effects of
    the CARLOS migrations whose DDL is dynamic.

    Split out of `load_schema` so a caller can watch the schema change
    file by file (`carlos_forward_columns`) and still see exactly the
    columns `load_schema` would."""
    schema.feed(strip_line_comments(read_sql(f)))
    # These committed CARLOS migrations execute guarded dynamic DDL.
    # Do not parse arbitrary CONCAT fragments as SQL declarations. Model
    # their canonical schema effects explicitly instead; independent
    # physical-contract tests require the resulting column inventory.
    if f.name == "V1.0.54__allow_dashboard_exclusion_history.sql":
        key = schema.tables.get("demographicExt", {}).get("key_val", "")
        kind = re.match(r"varchar\(\d+\)", key, re.I)
        if not kind:
            raise ValueError("dashboard helper requires the demographicExt key declaration")
        schema.apply_alter("demographicExt", "ADD COLUMN IF NOT EXISTS "
                           "dashboard_single_value_key " + kind.group() +
                           " GENERATED ALWAYS AS (CASE WHEN key_val = 'excludeIndicator' "
                           "THEN NULL ELSE key_val END) VIRTUAL INVISIBLE")
    elif f.name == "V1.0.59__archive_security_mfa_setting.sql":
        schema.apply_alter("SecurityArchive", "ADD COLUMN IF NOT EXISTS "
                           "usingMfa TINYINT(1) NULL DEFAULT NULL")
    elif f.name == "V1.0.59.36__preserve_bc_history_amount.sql":
        schema.apply_alter("billing_history", "MODIFY COLUMN amount VARCHAR(9) NOT NULL DEFAULT ''")
    elif f.name == "V1.0.59.123__widen_eform_value_names.sql":
        widen_varchar(schema, "eform_values", "var_name", 255)
    elif f.name == "V1.0.59.124__preserve_bc_history_payment_amount.sql":
        widen_varchar(schema, "billing_history", "amount_received", 10)
    elif f.name in ("V1.0.59.8.1__cds_import_ledger.sql",
                    "V1.0.59.15__cds_file_verification_epoch.sql"):
        # Of these migrations' guarded widenings, residentialCity's is the
        # one a shipped ruling reads: the map copies the other columns, but
        # it leaves residentialCity unfilled, so its type is the declaration
        # an adaptive ruling states and carlos-ctl decides the copy from.
        # test_manifest_integrity holds every adaptive ruling to the
        # physical schema contract, which a migrated database exports.
        table = ("demographic" if f.name.startswith("V1.0.59.8.1__")
                 else "demographicArchive")
        widen_varchar(schema, table, "residentialCity", 80)
    elif f.name == "V1.0.57__preserve_rourke2020_immunization_notes.sql":
        for column in ("p3_immunization", "p4_immunization"):
            schema.apply_alter("formRourke2020", "ADD COLUMN IF NOT EXISTS "
                               + column + " TEXT NULL")
    elif f.name == "V1.0.59.49__cds_export_attempt_checkpoint.sql":
        # A resumed CDS export's checkpoint pointer, added column by column behind a
        # same-shape guard (CARLOS export metadata; not an OSCAR 19 copy target).
        for column, definition in (("checkpoint_member", "VARCHAR(64) NULL"),
                                   ("checkpoint_digest", "VARCHAR(64) NULL"),
                                   ("checkpoint_bytes", "BIGINT NULL"),
                                   ("checkpoint_charts", "BIGINT NULL"),
                                   ("adopted_charts", "BIGINT NULL")):
            schema.apply_alter("cds_export_attempt", "ADD COLUMN IF NOT EXISTS "
                               + column + " " + definition)


def flyway_version(path: Path) -> Tuple[int, ...]:
    """Numeric Flyway version of V<major>[.<minor>...]__desc.sql: the
    migrations must be applied in VERSION order (V1.0.10 after V1.0.9),
    which a lexicographic sort gets wrong."""
    m = re.match(r"V(\d+(?:\.\d+)*)__", path.name)
    if not m:
        raise SystemExit("not a Flyway migration file name: {}".format(path))
    return tuple(int(x) for x in m.group(1).split("."))


def carlos_migration_files(dirs: List[Path]) -> List[Path]:
    """All migration files of the given directories as ONE list in Flyway
    version order (the baseline V1 first, province and common deltas
    interleaved by version exactly as Flyway applies them)."""
    files = [f for d in dirs for f in d.glob("V*__*.sql")]
    return sorted(files, key=lambda f: (flyway_version(f), f.name))


def expand_sources(base: Path, patterns: List[str], strict: bool = False) -> List[Path]:
    """Resolve the configured source patterns against `base`, globs sorted
    for determinism.

    A missing NON-glob file warns rather than dying: the source list
    spans several OSCAR 19 patch levels and not every checkout carries
    every file. Audits use strict mode: every configured file or glob must
    resolve before any source declarations can be trusted."""
    out: List[Path] = []
    missing = []
    for pat in patterns:
        if "*" in pat:
            matches = sorted(path for path in base.glob(pat) if path.is_file())
            out.extend(matches)
            if not matches:
                missing.append(str(base / pat))
        else:
            p = base / pat
            if p.is_file():
                out.append(p)
            else:
                missing.append(str(p))
                if not strict:
                    print("warning: missing O19 source {}".format(p),
                          file=sys.stderr)
    if strict and missing:
        raise FileNotFoundError("incomplete OSCAR source checkout: " + ", ".join(missing))
    return out


# --------------------------------------------------------------------------
# properties parsing
# --------------------------------------------------------------------------

def parse_properties(path: Path) -> Dict[str, str]:
    """Active key=value pairs with java.util.Properties semantics (the same
    parser the props phase uses, so the baseline diff compares like with
    like); last occurrence wins."""
    parse_properties_text = ctl_module("o19_preflight").parse_properties_text
    return dict(parse_properties_text(
        path.read_text(encoding="latin-1")))


def ctl_module(name: str):
    """Import `carlos_ctl.<name>` from wherever the CLI is available.

    The CLI lives in its own repository (carlos-emr/carlos-ctl) since the
    package split; this generator needs its properties parser so the
    baseline diff compares like with like. Resolution order: --ctl-src /
    $CARLOS_CTL_SRC (a checkout), whatever `carlos_ctl` is already
    importable, then the installed package's directory. The STANDALONE
    o19_preflight module is asked for the parser rather than o19props:
    o19props imports the props manifest at load, which is the file this
    generator is about to write -- a circular start.
    """
    if name not in CTL_MODULES:
        raise ValueError("ctl_module: {0!r} is not one of {1}".format(
            name, ", ".join(CTL_MODULES)))
    src = CTL_SRC or (Path(os.environ["CARLOS_CTL_SRC"])
                      if os.environ.get("CARLOS_CTL_SRC") else None)
    # The named checkout goes FIRST: it must win over any other carlos_ctl
    # already importable (another checkout on PYTHONPATH), or the
    # properties baseline would come from one parser while the preflight
    # block is rewritten in another tree. The installed package is the
    # last resort and goes last.
    if src and (src / "carlos_ctl").is_dir():
        if str(src) in sys.path:
            sys.path.remove(str(src))
        sys.path.insert(0, str(src))
    installed = "/usr/lib/carlos-ctl"
    if installed not in sys.path and (Path(installed) / "carlos_ctl").is_dir():
        sys.path.append(installed)
    try:
        # This is the only supported module. Keep the import literal:
        # adding a module requires an explicit code change, not constructing
        # an executable import path from the caller's string.
        from carlos_ctl import o19_preflight
        return o19_preflight
    except ImportError as exc:
        raise SystemExit(
            "generator: cannot import carlos_ctl.{0} ({1}). Point --ctl-src "
            "(or $CARLOS_CTL_SRC) at a checkout of carlos-emr/carlos-ctl, or "
            "install the carlos-ctl package.".format(name, exc))


# keys whose stock value is a credential. Their defaults are NEVER emitted
# into the shipped manifest (a plaintext password in a package is a
# finding, whatever its origin); the props phase always surfaces such a
# key for review instead of baseline-diffing it.
SECRET_KEY_RE = re.compile(
    r"(^|[._])(password|passwd|pass|secret|api_key|apikey|conformancekey|"
    r"token|pgp_key|user|username|userid)$", re.I)


def is_secret_key(key: str) -> bool:
    """Credential-shaped key names (passwords, keys, tokens, and the account
    names that pair with them). Decided by NAME only — the props overlay's
    dispositions never participate, so a carry-secret prefix such as
    `email.` still lets plain settings (host, port) keep their harmless
    stock defaults in the baseline."""
    return SECRET_KEY_RE.search(key) is not None


def split_secret_defaults(defaults: Dict[str, str]
                          ) -> Tuple[Dict[str, str], List[str]]:
    """(defaults without secret keys, sorted secret key names)."""
    kept = {k: v for k, v in defaults.items() if not is_secret_key(k)}
    secret = sorted(k for k in defaults if is_secret_key(k))
    return kept, secret


# --------------------------------------------------------------------------
# overlay loading and manifest assembly
# --------------------------------------------------------------------------

def load_module(path: Path):
    """Import an overlay module from an explicit path.

    Both Optionals are checked rather than silenced: importlib returns
    spec=None for a path it has no loader for, and spec.loader=None for a
    namespace package. The `# type: ignore` that used to sit here turned
    "you pointed --oscar-src at the wrong thing" into an AttributeError
    on None, several frames from the cause.
    """
    spec = importlib.util.spec_from_file_location(path.stem, path)
    if spec is None or spec.loader is None:
        raise SystemExit(
            "generator: cannot import {0} as a Python module — expected a "
            "curated overlay (.py) file".format(path))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def integer_column(definition: str) -> bool:
    """Whether a stored column DEFINITION begins with an integer type.

    `Schema.tables[t][col]` is the whole definition after the name --
    type, NOT NULL, DEFAULT and COMMENT, whitespace-collapsed -- so a
    substring test for "int" reads `varchar(20) COMMENT 'appointment
    slug'`, `DEFAULT 'internal'` and `enum('Uninterested', ...)` as
    integers. Two columns in the CARLOS schema already carry "int" in
    their definition text without being integers
    (appointment_status.short_letters, form_hsfo2_visit.PtView); neither
    is a single-column primary key today, so this was latent.

    It decides whether a merge table's primary key is a SURROGATE the
    ETL must reassign. Read wrong for a string key, the refusal on the
    next branch is skipped and `surrogate_pk` is emitted for a varchar:
    `idmap_statements` then builds `old_id BIGINT NOT NULL PRIMARY KEY`
    and inserts the string into it, where under the ETL's `sql_mode=''`
    non-numeric codes all coerce to 0 -- a duplicate-key abort mid-merge,
    or, for numeric-prefixed codes, distinct keys collapsing onto one id
    and every child row remapped through the map re-pointed at the wrong
    parent. Anchored like `default_nondefault_expr` beside it."""
    return bool(re.match(r"(tiny|small|medium|big)?int\b|integer\b",
                         definition.strip().lower()))


def default_nondefault_expr(coltype: str, col: str) -> str:
    """The predicate that decides whether a dropped column actually holds
    anything -- numeric columns compared against 0, everything else
    against the empty string, both guarded on NULL.

    This is what lets the preflight say "dropped, and empty in your
    data" rather than warning about every dropped column."""
    t = coltype.lower()
    if re.match(r"(tiny|small|medium|big)?int|decimal|double|float|numeric",
                t):
        return "s.`{0}` IS NOT NULL AND s.`{0}` <> 0".format(col)
    return "s.`{0}` IS NOT NULL AND s.`{0}` <> ''".format(col)


#: The FK naming convention both schemas use: `<parent>_id`, `<parent>Id`,
#: `<parent>_no`, `<parent>No`. Anchored at the END of the name on purpose --
#: a rule that merely looked for a parent's name anywhere in a column
#: (`provider.specialty`, `billingdetail.diagnostic_code`) flags fifteen
#: columns of the shipped schema that are not keys at all.
FK_SUFFIX_RE = re.compile(r"(_?id|_?no)$", re.IGNORECASE)


def fk_parent_by_name(col, parents):
    """The table `col` names by the FK naming convention, or None.

    `parents` maps a FOLDED table name (case and underscores removed) to
    the table. A bare `id` / `no` names nothing. This sees names, not
    semantics: a key spelled outside the convention (`tickler.category_id`
    into tickler_category, `consultationRequests.serviceId`) is invisible
    here and is ruled in FK_REMAP by hand."""
    m = FK_SUFFIX_RE.search(col)
    if not m or m.start() == 0:
        return None
    return parents.get(col[:m.start()].replace("_", "").lower())


def renumbered_parents(tables):
    """folded name -> table, for every table whose ids the import does
    NOT keep: `reference` (CARLOS's seed stands, the clinic's rows never
    land) and `merge` with a surrogate id (appended rows are renumbered).
    A copy-class parent keeps its ids; so does a merge on its own PK."""
    return {
        t.replace("_", "").lower(): t
        for t, e in tables.items()
        if e.get("class") == "reference"
        or (e.get("class") == "merge" and e.get("surrogate_pk"))}


def flagged_fk_columns(tables):
    """(child, column, parent) for every copied or merged column that
    names a renumbered parent other than its own table -- ruled or not.
    Reads `cols` only: an unfilled CARLOS-only column and a dropped O19
    column carry no id into the target and are never flagged."""
    parents = renumbered_parents(tables)
    out = []
    for t, e in sorted(tables.items()):
        if e.get("class") not in ("copy", "merge"):
            continue
        for col in e.get("cols") or ():
            parent = fk_parent_by_name(col, parents)
            if parent and parent != t:
                out.append((t, col, parent))
    return out


class TableRules(object):
    """Every overlay ruling `build_tables` consults, resolved once.

    The classification and the six checks that follow it read the same
    sixteen buckets. Passing them one by one made each helper's signature
    a transcription of this class, which is how a helper ends up reading a
    bucket it was never meant to see."""

    def __init__(self, ov, province: str = "on"):
        """Resolve base and per-province table rulings for one destination profile."""
        self.ov = ov
        self.province = province
        # Rulings scoped to ONE province, dropped when generating any
        # other. A table CARLOS ships only in Ontario is O19-only there
        # and shared in BC, so the same overlay entry means opposite
        # things in the two profiles: `formBCAR2007` is archived patient
        # data against an Ontario schema and an ordinary copy against a
        # BC one. Without the scope the generator refuses the BC run
        # (correctly -- an inverted bucket) and there is nowhere to put
        # the answer.
        scope = dict(getattr(ov, "PROVINCE_SCOPED", {}))
        added = dict(getattr(ov, "BY_PROVINCE", {}).get(province, {}))
        self._scope = scope
        self._added = added

        def keep(names, bucket=None):
            """`names` minus the entries scoped to another province, plus
            the ones BY_PROVINCE adds for this one."""
            extra = added.get(bucket) or ({} if isinstance(names, dict)
                                          else set())
            if isinstance(names, dict):
                out = {k: v for k, v in names.items()
                       if scope.get(k, province) == province}
                out.update(extra)
                return out
            return {n for n in names
                    if scope.get(n, province) == province} | set(extra)

        self._keep = keep
        self.merge_keys = keep(dict(ov.CLASS_MERGE), "CLASS_MERGE")
        self.reference = keep(set(ov.CLASS_REFERENCE), "CLASS_REFERENCE")
        self.archive_shared = keep(
            set(getattr(ov, "ARCHIVE_SHARED", ())), "ARCHIVE_SHARED")
        self.replace_seed = keep(
            set(getattr(ov, "REPLACE_SEED", ())), "REPLACE_SEED")
        # per-province like the buckets above: a table whose seed one
        # province produces by INSERT ... SELECT is exactly countable
        # (and so not tolerated) in another
        self.pristine_tolerated = keep(
            set(getattr(ov, "PRISTINE_TOLERATED_TABLES", ())),
            "PRISTINE_TOLERATED_TABLES")
        # tables whose dropped columns are preserved in o19_archive only,
        # because the live table cannot take another column
        self.archive_twins_exempt = keep(
            set(getattr(ov, "ARCHIVE_TWINS_EXEMPT", ())),
            "ARCHIVE_TWINS_EXEMPT")
        self.archive_patient = keep(set(ov.ARCHIVE_PATIENT),
                                    "ARCHIVE_PATIENT")
        self.archive_other = keep(set(ov.ARCHIVE_OTHER), "ARCHIVE_OTHER")
        self.drop = keep(set(ov.DROP), "DROP")
        # table -> {target: source}
        self.renames = dict(getattr(ov, "RENAMES", {}))
        # table -> {target: expr}
        self.value_exprs = keep(dict(getattr(ov, "VALUE_EXPRS", {})), "VALUE_EXPRS")
        self.billing_rules = keep(dict(getattr(ov, "BILLING_FILENAME_RULES", {})), "BILLING_FILENAME_RULES")
        # child -> {col: parent}
        self.fk_remap = dict(getattr(ov, "FK_REMAP", {}))
        self.b3 = set(ov.B3_COLUMNS)                     # {(table, col)}
        self.b3_exprs = dict(getattr(ov, "B3_NONDEFAULT_EXPRS", {}))
        self.chunk_tables = keep(set(ov.CHUNK_TABLES), "CHUNK_TABLES")
        self.charset_scan = dict(ov.CHARSET_SCAN)
        self.merge_exclude = dict(getattr(ov, "MERGE_EXCLUDE", {}))
        # issue #6479: keys compared byte for byte, and the columns on
        # which a clinic-customised row wins over CARLOS's seed row
        self.exact_keys = dict(getattr(ov, "EXACT_MERGE_KEYS", {}))
        self.clinic_wins = dict(getattr(ov, "CLINIC_WINS", {}))
        self.startup_rows = list(getattr(ov, "STARTUP_CREATED_ROWS", []))
        self.not_renames = dict(getattr(ov, "NOT_RENAMES", {}))
        self.not_renamed_tables = dict(
            getattr(ov, "NOT_RENAMED_TABLES", {}))
        # (child, col) -> why it is NOT a key into a renumbered parent.
        # Keyed by a PAIR, so the province scope is read off the table
        # half: a ruling about a table only one province has is stale in
        # the other, and the generator refuses stale entries.
        self.not_fk = {pair: why
                       for pair, why in getattr(ov, "NOT_FK", {}).items()
                       if scope.get(pair[0], province) == province}
        self.not_fk.update(added.get("NOT_FK") or {})


def _shared_table_class(t, carlos, r):
    """The class ruling for one shared table, and the merge keys that
    come with it.

    Returns the entry; `reference` and `archive` are complete as
    they stand, everything else goes on to be given columns."""
    reference, archive_shared = r.reference, r.archive_shared
    merge_keys, merge_exclude = r.merge_keys, r.merge_exclude
    replace_seed = r.replace_seed

    entry: Dict[str, object] = {}
    if t in reference:
        entry["class"] = "reference"
        return entry
    if t in archive_shared:
        return {"class": "archive"}
    if t in merge_keys:
        entry["class"] = "merge"
        entry["merge_keys"] = list(merge_keys[t])
        if t in merge_exclude:
            entry["merge_exclude"] = merge_exclude[t]
        exact = list(r.exact_keys.get(t) or ())
        if exact:
            stray = [k for k in exact if k not in merge_keys[t]]
            if stray:
                raise SystemExit(
                    "EXACT_MERGE_KEYS {}: {} not among its merge keys {}"
                    .format(t, stray, merge_keys[t]))
            entry["exact_keys"] = exact
        for k in merge_keys[t]:
            if k not in carlos.tables[t]:
                raise SystemExit(
                    "merge key {}.{} not a CARLOS column".format(t, k))
        pk = carlos.pks.get(t) or []
        if (len(pk) == 1 and pk[0] not in merge_keys[t]
                and integer_column(carlos.tables[t].get(pk[0], ""))):
            # integer surrogate id off the natural key: the ETL must
            # reassign it on appended rows instead of copying the
            # clinic's id (which may collide with a CARLOS seed row).
            entry["surrogate_pk"] = pk[0]
        elif pk and set(pk) != set(merge_keys[t]):
            # no surrogate to reassign: the anti-join key must BE the
            # primary key, or two rows differing only in a non-key
            # column would both try to insert the same PK
            raise SystemExit(
                "merge keys for {} must equal its primary key {} (no "
                "surrogate id to reassign); got {}".format(
                    t, pk, merge_keys[t]))
    else:
        entry["class"] = "copy"
        if t in replace_seed:
            entry["replace_seed"] = True
    if t in r.archive_twins_exempt:
        # requirement B's column half cannot be done here: the live table
        # has no room for another column. The ETL reads this ONE flag --
        # archived_column_plan returns nothing for the table -- so the
        # copy, both P7 checks and the pre-check probe all agree without
        # a second rule anywhere.
        entry["archive_twins"] = False
    return entry


def _shared_table_columns(t, o19, carlos, r):
    """(cols, renames, mapped_sources) for one shared table: which
    CARLOS columns the dump can fill, and from which O19 column."""
    renames, value_exprs = r.renames, r.value_exprs

    t_ren = renames.get(t, {})
    # MySQL column names are case-insensitive: `displayOrder` and
    # `displayorder` are the same column, so matching must fold case
    # (the ETL still SELECTs the O19 side's actual spelling).
    o19_by_lower = {c.lower(): c for c in o19.tables[t]}
    cols: List[str] = []
    ren_out: Dict[str, str] = {}
    mapped_sources = set()
    for target in carlos.tables[t]:
        source = o19_by_lower.get(t_ren.get(target, target).lower())
        if source is not None:
            cols.append(target)
            mapped_sources.add(source)
            if source != target:
                ren_out[target] = source
    # a value_exprs target the dump lacks (a CARLOS-added column such
    # as pharmacyInfo.uid or tickler.creation_date) is still copied —
    # from its expression, not a source column — so it joins the map
    for col in value_exprs.get(t, {}):
        if col in carlos.tables[t] and col not in cols:
            cols.append(col)
    # Known later O19 columns must survive even when the reproducible baseline
    # predates them. The CLI intersects these with the actual staged schema.
    for col in sorted(getattr(r.ov, "SOURCE_OPTIONAL_COLUMNS", {}).get(t, ())):
        if col not in carlos.tables[t]:
            raise SystemExit("optional source column has no target: {}.{}".format(t, col))
        if col not in cols:
            cols.append(col)
    # A derived destination can also need a lossless source twin. Leave
    # that source for the CLI's normal dropped-column preservation path.
    for source in sorted(getattr(r.ov, "PRESERVE_EXPRESSION_INPUTS", {}).get(t, ())):
        if source not in mapped_sources or source not in value_exprs.get(t, {}):
            raise SystemExit("missing preserved expression input: {}.{}".format(t, source))
        mapped_sources.remove(source)
    return cols, ren_out, mapped_sources


def _dropped_columns(t, o19, mapped_sources, r):
    """The O19 columns of one shared table that CARLOS has no home
    for, each with the predicate that decides whether a row holds
    anything but the column's default."""
    b3, b3_exprs = r.b3, r.b3_exprs

    dropped: Dict[str, dict] = {}
    for source_col, coltype in o19.tables[t].items():
        if source_col in mapped_sources:
            continue
        d: Dict[str, object] = {
            "nondefault": b3_exprs.get(
                (t, source_col),
                default_nondefault_expr(coltype, source_col)),
        }
        if (t, source_col) in b3:
            d["b3"] = True
        dropped[source_col] = d
    return dropped


def _apply_table_rules(t, entry, o19, carlos, cols, r):
    """The remaining per-table overlay rulings: synthesized values,
    id remapping, the chunk key and the charset scan list."""
    value_exprs, fk_remap = r.value_exprs, r.fk_remap
    merge_keys = r.merge_keys
    chunk_tables, charset_scan = r.chunk_tables, r.charset_scan

    if t in value_exprs:
        entry["value_exprs"] = dict(value_exprs[t])
    billing_rule = r.billing_rules.get(t)
    if billing_rule:
        entry["billing_filename"] = billing_rule
    if t in fk_remap:
        for col, parent in fk_remap[t].items():
            if col not in cols:
                raise SystemExit("fk_remap {}.{} is not a copied column"
                                 .format(t, col))
            if parent not in merge_keys or parent not in carlos.tables:
                raise SystemExit(
                    "fk_remap {}.{} names {} which is not a merge-class "
                    "table".format(t, col, parent))
        entry["fk_remap"] = dict(fk_remap[t])
    if t in chunk_tables:
        pk = carlos.pks.get(t) or o19.pks.get(t) or []
        if len(pk) != 1:
            raise SystemExit(
                "chunk table {} needs a single-column PK, found {}"
                .format(t, pk))
        entry["chunk_by"] = pk[0]
    if t in charset_scan:
        for c in charset_scan[t]:
            if c not in carlos.tables[t] or c not in o19.tables[t]:
                raise SystemExit(
                    "charset_scan column {}.{} missing on one side"
                    .format(t, c))
        entry["charset_scan"] = list(charset_scan[t])


def classify_shared_table(t, o19, carlos, r):
    """One shared table's manifest entry: its class, the columns the dump
    can fill, the columns it cannot, and the overlay rulings that apply.

    Split out of `build_tables` so a single table's fate is nameable. The
    order matters and is the original's: the class decides whether
    columns are even asked for, and `dropped` is what the rename refusals
    downstream read."""
    entry = _shared_table_class(t, carlos, r)
    if entry["class"] in ("reference", "archive"):
        return entry
    cols, ren_out, mapped_sources = _shared_table_columns(t, o19, carlos, r)
    entry["cols"] = cols
    if ren_out:
        entry["renames"] = ren_out
    dropped = _dropped_columns(t, o19, mapped_sources, r)
    if dropped:
        entry["dropped"] = dropped
    _apply_table_rules(t, entry, o19, carlos, cols, r)
    return entry


def _warn_unknown_overlay_tables(o19, carlos, r):
    """Overlay entries naming a table neither side has: a warning, not
    a refusal -- a patch level that lacks the table is ordinary."""
    archive_patient, archive_other = r.archive_patient, r.archive_other
    drop, reference = r.drop, r.reference
    replace_seed, merge_keys = r.replace_seed, r.merge_keys
    archive_shared, chunk_tables = r.archive_shared, r.chunk_tables

    # overlay entries naming tables that exist on neither side are stale
    # (typo, or the table moved between patch levels) — surface them.
    all_names = set(o19.tables) | set(carlos.tables)
    for bucket, names in (("ARCHIVE_PATIENT", archive_patient),
                          ("ARCHIVE_OTHER", archive_other),
                          ("DROP", drop), ("CLASS_REFERENCE", reference),
                          ("REPLACE_SEED", replace_seed),
                          ("CLASS_MERGE", set(merge_keys)),
                          ("ARCHIVE_SHARED", archive_shared),
                          ("CHUNK_TABLES", chunk_tables)):
        for name in sorted(names - all_names):
            print("warning: overlay {} names unknown table {}"
                  .format(bucket, name), file=sys.stderr)


def _refuse_inverted_buckets(o19, carlos, r):
    """A bucket meaning 'CARLOS has no such table' that now names one
    CARLOS does have."""
    archive_patient, archive_other = r.archive_patient, r.archive_other
    drop = r.drop

    # ... but a name that exists on BOTH sides while sitting in a bucket
    # that means "CARLOS does not have this table" is not a typo to
    # warn about, it is a ruling that has silently inverted. These three
    # buckets are read ONLY in the o19_only loop below, so the day a
    # Flyway migration adds a CARLOS table of that name -- which is
    # exactly what V1.0.5__restore_live_legacy_common_tables.sql does for
    # a living -- the table stops being O19-only, falls through to the
    # `else` that assigns class "copy", and "removed-module
    # infrastructure, do not migrate" quietly becomes "copy every clinic
    # row into the live CARLOS table". Nothing warned, and --check still
    # passed on the next regeneration. Refuse instead: the maintainer
    # decides whether the new CARLOS table wants the clinic's rows.
    inverted = sorted(
        (bucket, name)
        for bucket, names in (("ARCHIVE_PATIENT", archive_patient),
                              ("ARCHIVE_OTHER", archive_other),
                              ("DROP", drop))
        for name in names & set(o19.tables) & set(carlos.tables))
    if inverted:
        raise SystemExit(
            "overlay bucket(s) that mean \"CARLOS has no such table\" now "
            "name a table CARLOS DOES have. Left alone each becomes class "
            "\"copy\" with no warning, so a removed module's rows would be "
            "copied into the live schema. Re-rule each in "
            "overrides_schema.py -- move it to CLASS_REFERENCE / "
            "ARCHIVE_SHARED / CLASS_MERGE, or delete the entry to accept "
            "the copy deliberately:\n  " + "\n  ".join(
                "{0} names {1}, which now exists on both sides".format(
                    bucket, name) for bucket, name in inverted))


def _refuse_stale_column_rules(carlos, tables, r):
    """Column-level overlay entries that no longer describe the diff."""
    ov = r.ov
    b3, value_exprs = r.b3, r.value_exprs
    merge_exclude, startup_rows = r.merge_exclude, r.startup_rows

    # column-level overlay entries that no longer describe the diff are
    # errors, not warnings: a stale B3 flag silently un-blocks a workflow
    # the clinic may still use, a stale VALUE_EXPR silently stops
    # synthesizing a required column
    for t, col in sorted(b3):
        if col not in tables.get(t, {}).get("dropped", {}):
            raise SystemExit(
                "B3_COLUMNS names {}.{}, which is not a dropped column of a "
                "shared table (stale entry)".format(t, col))
    for t, exprs in sorted(value_exprs.items()):
        if tables.get(t, {}).get("class") not in ("copy", "merge"):
            raise SystemExit(
                "VALUE_EXPRS names {}, which is not a copy/merge table"
                .format(t))
        for col in exprs:
            if col not in carlos.tables[t]:
                raise SystemExit(
                    "VALUE_EXPRS names {}.{}, not a CARLOS column"
                    .format(t, col))
    for t in getattr(ov, "CREDENTIAL_TABLES", ()):
        if tables.get(t, {}).get("class") != "copy":
            raise SystemExit(
                "CREDENTIAL_TABLES names {}, which is not a copy-class "
                "table".format(t))
    for t in merge_exclude:
        if tables.get(t, {}).get("class") != "merge":
            raise SystemExit(
                "MERGE_EXCLUDE names {}, which is not a merge-class table"
                .format(t))
    for t, _where in startup_rows:
        # the seed script deletes these before the id-intact copy; only a
        # copy-class table can hold them (a merge table keeps its seeds)
        if tables.get(t, {}).get("class") != "copy":
            raise SystemExit(
                "STARTUP_CREATED_ROWS names {}, which is not a copy-class "
                "table".format(t))


def _refuse_unruled_fk_columns(tables, r):
    """A copied id into a table whose ids the import does not keep.

    This is the one relationship that crosses manifest classes, and the
    class rulings are curated by hand with nothing else reading them
    together: `consentType` was ruled `reference` (CARLOS's seed stands)
    while `Consent.consent_type_id` was copied raw -- and the two seeds
    disagree on id 1, so every clinic's integrator consent arrived filed
    as the demonstration consent. P7 passed: the value 1 was copied
    faithfully, and faithfulness to the manifest is all it can check. A
    correct copy of a now-wrong reference is invisible downstream, which
    is why the refusal lives here, where the ruling is made."""
    flagged = flagged_fk_columns(tables)
    flagged_keys = {(t, col) for t, col, _p in flagged}
    for (t, col), reason in sorted(r.not_fk.items()):
        # `"   "` is truthy, and a ruling whose reason is whitespace is
        # the refusal being switched off quietly
        if not isinstance(reason, str) or not reason.strip():
            raise SystemExit(
                "NOT_FK[{!r}, {!r}] has no reason; a ruling without one is "
                "not a ruling".format(t, col))
        if (t, col) not in flagged_keys:
            raise SystemExit(
                "NOT_FK names {}.{}, which is not an id-shaped column into "
                "a reference or surrogate-id parent (stale entry)"
                .format(t, col))
        if col in tables.get(t, {}).get("fk_remap", {}):
            raise SystemExit(
                "NOT_FK names {}.{}, which FK_REMAP also remaps -- one "
                "ruling, not both".format(t, col))
    unruled = []
    for t, col, parent in flagged:
        if col in tables[t].get("fk_remap", {}) or (t, col) in r.not_fk:
            continue
        why = ("reference: ids never land"
               if tables[parent]["class"] == "reference"
               else "merge, surrogate id: ids may move")
        unruled.append("{}.{} -> {} ({})".format(t, col, parent, why))
    if unruled:
        raise SystemExit(
            "unruled foreign key(s) into a table whose ids the import does "
            "not keep: a copied column named like <parent>_id / <parent>Id "
            "whose parent is reference-class (CARLOS's seed stands, the "
            "clinic's ids never land) or merge-class with a surrogate id "
            "(appended rows are renumbered). Copied raw, the id points at "
            "whichever CARLOS row happens to hold it. Rule each in "
            "overrides_schema.py, as FK_REMAP[child] = {column: parent} (a "
            "reference-class parent must move to CLASS_MERGE first -- "
            "nothing maps ids for a table whose rows are ignored) or as a "
            "NOT_FK entry with a reason:\n  " + "\n  ".join(unruled))


def _refuse_unruled_column_renames(o19, carlos, tables, r):
    """A column dropped on one side while a column on the other goes
    unwritten -- how a rename hides."""
    not_renames = r.not_renames

    # -- renames: a decision, never an accident ---------------------------
    # Columns are matched by NAME (case-folded), so a genuine rename is
    # invisible twice over: the O19 column falls into `dropped` and the
    # CARLOS column silently takes its default. Each half looks
    # deliberate alone. The signature is the CO-OCCURRENCE, so refuse to
    # emit a manifest while any table has both an unmatched O19 column
    # and an unfilled CARLOS column that nobody has ruled on.
    for (t, col), ruling in sorted(not_renames.items()):
        if (not isinstance(ruling, (tuple, list)) or len(ruling) != 2):
            raise SystemExit(
                "NOT_RENAMES[{!r}, {!r}] must be (reason, the CARLOS "
                "columns the ruling covers)".format(t, col))
        reason, covered = ruling
        # `"   "` is truthy, and a ruling whose reason is whitespace is
        # not a ruling -- it is the refusal being switched off quietly
        if not isinstance(reason, str) or not reason.strip():
            raise SystemExit(
                "NOT_RENAMES[{!r}, {!r}] has no reason; a ruling without "
                "one is not a ruling".format(t, col))
        # the list check comes first: a non-sequence (a bare int, None)
        # makes the generator expression raise TypeError, which is a
        # traceback where a maintainer should get the refusal that names
        # the entry and says what shape it must take
        if (not isinstance(covered, (tuple, list))
                or not all(isinstance(c, str) for c in covered)):
            raise SystemExit(
                "NOT_RENAMES[{!r}, {!r}] must name the covered CARLOS "
                "columns as a sequence of names".format(t, col))
        if col not in tables.get(t, {}).get("dropped", {}):
            # a table pair filed here reads as a column ruling and would
            # die with a confusing "stale entry"; name the right namespace
            hint = (" -- a table pair belongs in NOT_RENAMED_TABLES"
                    if col in carlos.tables or col in o19.tables else "")
            raise SystemExit(
                "NOT_RENAMES names {}.{}, which is not a dropped column of "
                "a shared table (stale entry){}".format(t, col, hint))
    unruled = []
    for t, entry in sorted(tables.items()):
        dropped = entry.get("dropped") or {}
        if not dropped:
            continue
        mapped = set(entry.get("cols") or ())
        unfilled = [c for c in carlos.tables.get(t, ()) if c not in mapped]
        if not unfilled:
            continue
        for col in sorted(dropped):
            if (t, col) in not_renames:
                # a ruling covers the CARLOS columns it was written
                # against, and only those. CARLOS is the side still
                # moving: a Flyway migration that adds a column to an
                # already-ruled table would otherwise face this drop
                # with nobody having looked at the pair.
                covered = list(not_renames[(t, col)][1])
                if sorted(covered) != sorted(unfilled):
                    unruled.append(
                        "{0}: the ruling on O19 {0}.{1} covers CARLOS "
                        "{0}.{{{2}}}, but the unwritten columns are now "
                        "{0}.{{{3}}}".format(
                            t, col, ", ".join(covered), ", ".join(unfilled)))
                continue
            unruled.append(
                "{0}: O19 {0}.{1} is dropped while CARLOS {0}.{{{2}}} "
                "is never written".format(t, col, ", ".join(unfilled)))
    if unruled:
        raise SystemExit(
            "unruled possible rename(s) -- a column dropped on one side "
            "while a column on the other side goes unwritten is how a "
            "rename hides. Rule each in overrides_schema.py, as "
            "RENAMES[table][carlos_col] = o19_col or as a NOT_RENAMES "
            "entry giving a reason and the CARLOS columns it covers "
            "(a ruling whose covered columns no longer match is listed "
            "here too, and is re-ruled the same way):\n  "
            + "\n  ".join(unruled))


def _refuse_unruled_table_renames(o19, carlos, o19_only, r):
    """The same question one level up: an O19-only table archived while
    a CARLOS table with almost the same columns keeps its seed."""
    not_renamed_tables = r.not_renamed_tables

    # The same question one level up: a table renamed between O19 and
    # CARLOS classifies as O19-only `archive` while its CARLOS twin keeps
    # its Flyway seed, and nothing says so. Jaccard rather than a
    # containment ratio: `intersection / min(len)` makes any four-column
    # audit table "match" every larger one that happens to have id/date.
    #
    # Ruled pairs go in NOT_RENAMED_TABLES, a namespace of its own: the
    # column loop above reads element 2 of every NOT_RENAMES key as a
    # dropped column name, so filing a table pair there would be rejected
    # as a stale entry and the escape hatch would not exist.
    o19_only_named = {t: {c.lower() for c in o19.tables[t]}
                      for t in o19_only if len(o19.tables[t]) >= 3}
    carlos_only = {t: {c.lower() for c in carlos.tables[t]}
                   for t in set(carlos.tables) - set(o19.tables)
                   if len(carlos.tables[t]) >= 3}
    candidates = {}
    for a, ca in sorted(o19_only_named.items()):
        for b, cb in sorted(carlos_only.items()):
            union = ca | cb
            if not union:
                continue
            overlap = len(ca & cb) / float(len(union))
            if overlap >= 0.70:
                candidates[(a, b)] = (overlap, len(ca), len(cb))
    for pair, reason in sorted(not_renamed_tables.items()):
        if not isinstance(reason, str) or not reason.strip():
            raise SystemExit(
                "NOT_RENAMED_TABLES[{!r}] has no reason; a ruling without "
                "one is not a ruling".format(pair))
        # a ruling for a pair the detector no longer raises is dead
        # weight that would silently cover a FUTURE pair of the same
        # names, so it is an error rather than a warning
        if pair not in candidates:
            raise SystemExit(
                "NOT_RENAMED_TABLES names {}, which is no longer a "
                "flagged O19-only/CARLOS-only twin (stale entry)"
                .format(pair))
    twins = [
        "{0} (O19-only, {1} cols) ~ {2} (CARLOS-only, {3} cols): {4:.0f}% "
        "of their column names agree".format(a, na, b, nb, overlap * 100)
        for (a, b), (overlap, na, nb) in sorted(candidates.items())
        if (a, b) not in not_renamed_tables]
    if twins:
        raise SystemExit(
            "possible table rename(s): an O19-only table archived while a "
            "CARLOS table with almost the same columns keeps its seed is "
            "how a table rename hides. Rule each in overrides_schema.py "
            "as a NOT_RENAMED_TABLES entry keyed (o19_table, "
            "carlos_table) with a reason:\n  " + "\n  ".join(twins))


def _classify_o19_only(tables, o19_only, r):
    """Tables only OSCAR 19 has: archived, dropped, or unknown."""
    archive_patient, archive_other = r.archive_patient, r.archive_other
    drop = r.drop

    for t in o19_only:
        if t in archive_patient:
            tables[t] = {"class": "archive", "patient_data": True,
                         "accept_class": "archived-forms"}
        elif t in archive_other:
            tables[t] = {"class": "archive"}
        elif t in drop:
            tables[t] = {"class": "drop"}
        else:
            tables[t] = {"class": "unknown"}


def build_tables(o19: Schema, carlos: Schema, ov,
                 province: str = "on") -> Dict[str, dict]:
    """Classify every table into the manifest: `copy`, `merge`, `archive`,
    `reference` or `seed`, with its column mapping, chunk key, dropped
    columns and renames.

    Shared tables are classified by the overlays; tables only OSCAR 19
    has become archive. The overlays decide policy, this decides shape.

    The refusals below run AFTER every shared table is classified because
    each reads the finished entries -- a stale B3 flag is one that names
    no dropped column, and an unruled rename is a dropped column facing
    an unwritten one. They are ordered cheapest-refusal-first only so the
    maintainer sees the simplest problem first."""
    r = TableRules(ov, province)
    shared = sorted(set(o19.tables) & set(carlos.tables))
    o19_only = sorted(set(o19.tables) - set(carlos.tables))

    tables = {}
    for t in shared:
        tables[t] = classify_shared_table(t, o19, carlos, r)

    _warn_unknown_overlay_tables(o19, carlos, r)
    _refuse_inverted_buckets(o19, carlos, r)
    _refuse_stale_column_rules(carlos, tables, r)
    _refuse_unruled_fk_columns(tables, r)
    _refuse_unruled_column_renames(o19, carlos, tables, r)
    _refuse_unruled_table_renames(o19, carlos, o19_only, r)
    _classify_o19_only(tables, o19_only, r)
    return tables


# --------------------------------------------------------------------------
# dated schema patches: the source fingerprint and column origins
# --------------------------------------------------------------------------
#
# OSCAR changed its schema through dated scripts, `update-YYYY-MM-DD.sql`,
# and a clinic's database carries the objects of the scripts that were run
# on it. Which tables and columns are present therefore says where on the
# patch history a source sits -- an OSCAR 15 release line with selected
# backports reads differently from the OSCAR 19 commit this manifest is
# built from -- and the script that first created a CARLOS column is the
# column's origin. Two sets are read: OSCAR 19's own scripts (the pinned
# commit) and the frozen set CARLOS inherited, which adds the scripts of
# later lines (upstream `stable` and Open-O) up to
# CARLOS_LEGACY_PATCHES_FROM.

#: OSCAR 19's dated scripts, relative to --oscar-src
O19_UPDATES_DIR = "database/mysql/updates"
#: the frozen legacy scripts CARLOS inherited
LEGACY_UPDATES_DIR = REPO_ROOT / "database" / "mysql" / "updates"
#: The only names that carry a date. hsfo_update_*, formRourke20xx and the
#: misdated update-08-14-2025-* cannot be placed in time and are left out.
PATCH_NAME_RE = re.compile(r"^update-(\d{4})-(\d{2})-(\d{2})(.*)\.sql$")
#: Objects recorded per patch. Every one is checked at the source, so
#: three or four already tell a whole patch from a half-run one; the cap
#: keeps the standalone file small, not the evidence thin.
PATCH_MARKER_LIMIT = 6
PATCH_MARKER_BEGIN = ("# === BEGIN GENERATED SCHEMA PATCHES "
                      "(generate_manifests.py) ===")
PATCH_MARKER_END = "# === END GENERATED SCHEMA PATCHES ==="

_PATCH_ADD_RE = re.compile(
    r"add\s+(?:column\s+)?(?:if\s+not\s+exists\s+)?"
    rf"({_COLUMN_IDENTIFIER})\s+\S", re.I | re.S)
_PATCH_ADD_MANY_RE = re.compile(r"add\s+(?:column\s+)?\((.+)\)\s*$",
                                re.I | re.S)
_PATCH_DROP_RE = re.compile(
    rf"drop\s+(?:column\s+)?(?:if\s+exists\s+)?({_COLUMN_IDENTIFIER})\s*$",
    re.I)
_PATCH_CHANGE_RE = re.compile(
    rf"change\s+(?:column\s+)?({_COLUMN_IDENTIFIER})\s+"
    rf"({_COLUMN_IDENTIFIER})\s", re.I | re.S)


def patch_province(rest: str) -> str:
    """'on' or 'bc' for a script written for one province, else ''.

    The province is a word after the date: update-2015-04-09.bc.sql,
    update-2012-05-09-bc_only.sql, update-2018-07-23-on.sql. A BC script
    is absent from every Ontario database by design, so the fingerprint
    must not read it as a gap."""
    words = set(re.split(r"[-_.()\s]+", rest.lower()))
    if "bc" in words:
        return "bc"
    if "on" in words:
        return "on"
    return ""


def schema_patch_files(oscar: Path, before: str
                       ) -> List[Tuple[str, str, str, Path]]:
    """(name, origin, province, path) for every dated script, oldest first.

    `origin` is "oscar" for a script of the pinned OSCAR 19 commit and
    "later" for one only CARLOS's inherited set carries. A name both
    sets carry is read from OSCAR 19's copy. Scripts dated `before` or
    later are CARLOS's own and are left out."""
    found: Dict[str, Tuple[str, Path]] = {}
    for f in sorted((oscar / O19_UPDATES_DIR).glob("*.sql")):
        if PATCH_NAME_RE.match(f.name):
            found[f.name] = ("oscar", f)
    for f in sorted(LEGACY_UPDATES_DIR.glob("*.sql")):
        m = PATCH_NAME_RE.match(f.name)
        if (m and f.name not in found
                and "-".join(m.group(1, 2, 3)) < before):
            found[f.name] = ("later", f)

    def when(name):
        m = PATCH_NAME_RE.match(name)
        return (m.group(1, 2, 3), name)

    return [(name, found[name][0],
             patch_province(PATCH_NAME_RE.match(name).group(4)),
             found[name][1])
            for name in sorted(found, key=when)]


#: what a dated script does to a table or column (patch_schema_events)
INTRODUCED = "introduced"
REMOVED = "removed"


def _alter_events(table: str, clause_text: str) -> List[Tuple[str, str]]:
    """(INTRODUCED or REMOVED, `table.column`) for each column one ALTER's
    clauses add or remove, in clause order: `DROP x, ADD x` leaves x and
    `ADD x, DROP x` does not."""
    events: List[Tuple[str, str]] = []
    for clause in _split_top_level(clause_text):
        clause = clause.strip().rstrip(";").strip()
        many = _PATCH_ADD_MANY_RE.match(clause)
        if many:
            for part in _split_top_level(many.group(1)):
                m = re.match(rf"\s*({_COLUMN_IDENTIFIER})\s+\S", part, re.S)
                if m and (m.group(1).startswith("`")
                          or m.group(1).lower() not in COLUMN_KEYWORDS):
                    events.append((INTRODUCED, table + "."
                                   + unquote_identifier(m.group(1)).lower()))
            continue
        m = _PATCH_ADD_RE.match(clause)
        if m and (m.group(1).startswith("`")
                  or m.group(1).lower() not in COLUMN_KEYWORDS):
            events.append((INTRODUCED, table + "." + unquote_identifier(
                m.group(1)).lower()))
            continue
        m = _PATCH_DROP_RE.match(clause)
        if m and (m.group(1).startswith("`") or m.group(1).lower() not in (
                "primary", "index", "key", "foreign", "constraint")):
            events.append((REMOVED, table + "." + unquote_identifier(
                m.group(1)).lower()))
            continue
        m = _PATCH_CHANGE_RE.match(clause)
        if m:
            old = unquote_identifier(m.group(1)).lower()
            new = unquote_identifier(m.group(2)).lower()
            if old != new:
                events.append((REMOVED, table + "." + old))
                events.append((INTRODUCED, table + "." + new))
    return events


def patch_statement_events(text: str
                           ) -> List[Tuple[str, List[Tuple[str, str]]]]:
    """patch_schema_events grouped by statement: (the statement's kind --
    create, drop, rename or alter -- and its events), in script order."""
    out: List[Tuple[str, List[Tuple[str, str]]]] = []
    for st in walk_ddl(strip_line_comments(text)):
        t = st.table.lower()
        events: List[Tuple[str, str]] = []
        if st.kind == "create":
            events.append((INTRODUCED, t))
            for part in _split_top_level(st.body):
                m = re.match(rf"\s*({_COLUMN_IDENTIFIER})", part)
                if m and (m.group(1).startswith("`")
                          or m.group(1).lower() not in COLUMN_KEYWORDS):
                    events.append((INTRODUCED, t + "." + unquote_identifier(
                        m.group(1)).lower()))
        elif st.kind == "drop":
            events.append((REMOVED, t))
        elif st.kind == "rename":
            events.append((REMOVED, t))
            events.append((INTRODUCED, st.new_name.lower()))
        else:
            events.extend(_alter_events(t, st.body))
        out.append((st.kind, events))
    return out


def patch_schema_events(text: str) -> List[Tuple[str, str]]:
    """(INTRODUCED or REMOVED, object) for each table and column one dated
    script creates or removes, lower-cased, in the order the script runs
    them: tables as `table`, columns as `table.column`.

    The order is what decides an object's origin when one script both
    removes and creates it: update-2011-04-01.sql drops DemographicContact
    and creates it again, and is the origin of the table it leaves (no
    earlier script created it; for one an earlier script left standing,
    see _fold_recreations).

    A CREATE introduces its table AND its columns, so that a later
    script re-adding one of them is not taken for its origin."""
    return [event for _kind, events in patch_statement_events(text)
            for event in events]


def _fold_recreations(statements: List[Tuple[str, List[Tuple[str, str]]]],
                      known: Dict[str, Tuple[bool, Dict[str, None]]]
                      ) -> List[Tuple[str, str]]:
    """One script's events (patch_statement_events), with each table it
    re-creates folded into what the re-creation changed.

    `known` holds each table the earlier dated scripts left standing, as
    (complete, columns in order): complete when a dated script's CREATE
    gave its whole definition; not when the scripts only altered it (it
    came from an install the history does not show) or made it by RENAME
    or CREATE ... LIKE, so that `columns` are only some of its columns.
    It is updated in place to what this script leaves.

    A script that removes a `known` table and leaves it standing again,
    last made by a CREATE, re-creates it (update-2011-03-14.sql drops
    EyeformConsultationReport and creates it with the columns
    update-2011-03-10.sql gave it). A database that never ran the script
    has that table too, so the table is not the script's: the script
    removes the columns the new definition lacks and introduces only the
    ones the earlier definition lacked. Against an incomplete earlier
    definition it introduces none, since nothing tells a column it brings
    from one the install already had."""
    sim: Dict[str, list] = {t: [True, dict(cols), False, False]
                            for t, (_complete, cols) in known.items()}
    # standing, columns, removed by this script, last made by a CREATE
    for kind, events in statements:
        for ev, obj in events:
            t, _, col = obj.partition(".")
            s = sim.get(t)
            if s is None:
                continue
            if not col:
                if ev == REMOVED:
                    s[:3] = [False, {}, True]
                else:
                    s[0], s[1], s[3] = True, {}, kind == "create"
            elif s[0]:
                if ev == INTRODUCED:
                    s[1][col] = None
                else:
                    s[1].pop(col, None)
    recreated = {t: s[1] for t, s in sim.items() if s[0] and s[2] and s[3]}

    out: List[Tuple[str, str]] = []
    folded = set()
    for _kind, events in statements:
        for ev, obj in events:
            t = obj.partition(".")[0]
            if t not in recreated:
                out.append((ev, obj))
            elif t not in folded:
                # what the re-creation changed takes the place of the
                # table's first event; one event per column, so where in
                # the script it sits decides nothing
                folded.add(t)
                complete, old = known[t]
                new = recreated[t]
                out.extend((REMOVED, t + "." + c) for c in old if c not in new)
                if complete:
                    out.extend((INTRODUCED, t + "." + c)
                               for c in new if c not in old)

    for kind, events in statements:
        for ev, obj in events:
            t, _, col = obj.partition(".")
            if t in recreated:
                continue
            if not col:
                if ev == REMOVED:
                    known.pop(t, None)
                elif t not in known:
                    # complete only when the CREATE listed its columns:
                    # a RENAME or a CREATE ... LIKE shows none of them
                    known[t] = (kind == "create" and any(
                        o.startswith(t + ".") for _e, o in events), {})
            elif ev == INTRODUCED:
                known.setdefault(t, (False, {}))[1][col] = None
            elif t in known:
                known[t][1].pop(col, None)
    for t, cols in recreated.items():
        known[t] = (True, cols)
    return out



def spread_markers(markers: List[str],
                   limit: int = PATCH_MARKER_LIMIT) -> Tuple[str, ...]:
    """At most `limit` of a script's markers, evenly spaced from its first
    object to its last, in script order. A script a clinic ran only partway
    (MySQL stops a script at its first error) left its early objects and
    not its late ones; the first few markers alone would call it whole."""
    if len(markers) <= limit:
        return tuple(markers)
    last = len(markers) - 1
    return tuple(markers[(i * last) // (limit - 1)] for i in range(limit))


def schema_patch_history(oscar: Path, ov,
                         install_objects: frozenset = frozenset(),
                         province_tables: Optional[Dict[str, frozenset]]
                         = None) -> Dict:
    """The dated scripts that leave a visible trace, and the origin of
    every table and column they create.

    Returns {"patches": [(name, origin, province, markers)], "origin":
    {object: name}, "unmarked": n}. An object's ORIGIN is the script whose
    creation of it still stands: the first one after the object was last
    dropped or renamed away, so an object a script removed and a later
    one restored belongs to the later one. A script's MARKERS are the
    objects it is the origin of, except that a new table speaks for its
    own columns -- at most PATCH_MARKER_LIMIT of them, spread from the
    script's first object to its last (spread_markers). An object some
    later script removes is nobody's marker: its absence at a source
    could mean either script ran. A script that drops a table an earlier
    script left and creates it again re-creates it (_fold_recreations):
    the table stays the earlier script's, and the re-creation is marked
    only by the columns the earlier definition lacked. A script left with
    no marker (data only, wholly undone later, or a re-creation that
    changed nothing) is counted in `unmarked`.

    `install_objects` are the tables and columns (lower-cased, `table` and
    `table.column`) an OSCAR 19 install creates from its own scripts. A
    'later' script is never credited with one of them: a fresh OSCAR 19
    database has it without that script, and finding it there must not
    read as a sign of the later line.

    `province_tables` maps each province to the tables (lower-cased) its
    OSCAR 19 install scripts create (province_install_tables). A script
    whose name carries no province but whose objects all sit on tables
    only one province's install has (the BC forms) is tagged with that
    province, so a clinic of the other is not told it lacks it. One whose
    objects sit on such tables and also on tables every clinic can have
    is marked by the latter alone, so that it reads the same in either
    province."""
    before = getattr(ov, "CARLOS_LEGACY_PATCHES_FROM", "9999-12-31")
    files = schema_patch_files(oscar, before)
    # every creation and removal by its position: (the script's index,
    # the step within it), so that the order inside one script counts as
    # much as the order between scripts. A script that drops a table no
    # earlier script left and creates it again is the origin of the one
    # it leaves; one that creates a table and drops it is the origin of
    # nothing.
    intros: Dict[str, List[Tuple[int, int]]] = {}
    removals: Dict[str, List[Tuple[int, int]]] = {}
    per_patch: List[List[str]] = []
    known: Dict[str, Tuple[bool, Dict[str, None]]] = {}
    for i, (_name, _origin, _province, path) in enumerate(files):
        ordered = []
        for step, (kind, obj) in enumerate(_fold_recreations(
                patch_statement_events(read_sql(path)), known)):
            if kind == INTRODUCED:
                if obj not in ordered:
                    ordered.append(obj)
                intros.setdefault(obj, []).append((i, step))
            else:
                removals.setdefault(obj, []).append((i, step))
        per_patch.append(ordered)

    def last_removal(obj):
        hits = list(removals.get(obj, ()))
        if "." in obj:
            hits.extend(removals.get(obj.split(".", 1)[0], ()))
        return max(hits) if hits else (-1, -1)

    origin_index: Dict[str, int] = {}
    for obj, hits in intros.items():
        gone = last_removal(obj)
        # strictly after: a creation the same step removes is not standing
        standing = [pos for pos in hits if pos > gone]
        if standing:
            origin_index[obj] = standing[0][0]
    patches = []
    unmarked = 0
    many = bool(province_tables) and len(province_tables) > 1
    if many:
        # a table one province's install has and another's lacks; one no
        # install script creates is a dated script's, whatever the province
        one_province = (frozenset.union(*province_tables.values())
                        - frozenset.intersection(*province_tables.values()))
    for i, (name, origin, province, _path) in enumerate(files):
        mine = [o for o in per_patch[i] if origin_index.get(o) == i]
        if origin == "later":
            mine = [o for o in mine if o not in install_objects]
        new_tables = {o for o in mine if "." not in o}
        markers = [o for o in mine
                   if "." not in o or o.split(".", 1)[0] not in new_tables]
        if not markers:
            unmarked += 1
            continue
        if not province and many:
            touched = {m.split(".", 1)[0] for m in markers}
            homes = [p for p, names in sorted(province_tables.items())
                     if touched & names]
            if len(homes) == 1 and touched <= province_tables[homes[0]]:
                province = homes[0]
            else:
                # also on tables every clinic can have (update-2012-05-29.sql:
                # vacancy and formONAR): marked by those alone, since a
                # clinic of another province lacks the others whether or
                # not it ran the script, and would read it as partial
                common = [m for m in markers
                          if m.split(".", 1)[0] not in one_province]
                markers = common or markers
        patches.append((name, origin, province, spread_markers(markers)))
    return {"patches": patches,
            "origin": {o: files[i][0] for o, i in origin_index.items()},
            "unmarked": unmarked}


# --------------------------------------------------------------------------
# adaptive column mapping
# --------------------------------------------------------------------------
#
# The manifest maps the columns ONE OSCAR 19 commit has. A clinic on another
# line can carry a column that commit lacks but CARLOS has under the same
# name; without a ruling the import keeps it as import_archived_<column> and
# leaves the CARLOS column empty. Every CARLOS column a copy or merge table's
# map does not fill is ruled here, generically:
#
#   adaptive  the CLI copies a same-named source column into it when the dump
#             carries one: the table is plainly copied, the column is not a
#             key, not generated, not on a login table, does not name another
#             table's ids by the FK convention or hold ids of the source's own
#             lists (the overlay's ADAPTIVE_HELD_COLUMNS), and came to CARLOS
#             from OSCAR's lineage rather than from a CARLOS migration.
#             Recorded as {column: {"origin": dated script or "", "type":
#             CARLOS's COLUMN_TYPE, "nullable": CARLOS's declaration (None
#             when the server decides it), "primitive": true when an entity
#             reads it as a Java primitive}}: the CLI also requires every
#             value the source declaration allows to arrive unchanged -- a
#             type that holds them all (adaptive_type_ok), no NULL where
#             CARLOS's column cannot keep one, and no date whose zero the
#             copy would store as NULL (adaptive_value_refusal) -- so any
#             other same-named column is archived as before;
#   held      anything else, with the reason: the source column keeps today's
#             treatment and the operator report lists it as needing a ruling.
#
# Generated rather than decided at run time so the preflight and the copy
# read one list -- the preflight cannot see the target -- and so the list is
# reviewed here, in the generated JSON, before any clinic meets it.

#: the genesis baseline (database/mysql/migration/README.md): V1 plus the
#: province V1.0.1/V1.0.2 files. Every later file is a CARLOS migration.
GENESIS_VERSIONS = ((1,), (1, 0, 1), (1, 0, 2))
_GENERATED_RE = re.compile(
    r"\bgenerated\s+always\b|\bas\s*\(.*\)\s*(?:virtual|stored|persistent)\b",
    re.I | re.S)
_UNIQUE_PART_RE = re.compile(
    r"^(?:constraint\s+(?:`[^`]*`|\w+)\s+)?unique\s+(?:key\s+|index\s+)?"
    r"(?:(?:`[^`]*`|\w+)\s*)?\((.*)\)", re.I | re.S)
# MariaDB: ADD [CONSTRAINT [symbol]] UNIQUE [INDEX|KEY] [IF NOT EXISTS]
# [name] (...); CARLOS's idempotent migrations use the IF NOT EXISTS form
_UNIQUE_ADD_RE = re.compile(
    r"add\s+(?:constraint\s+(?:`[^`]*`|\w+)\s+)?unique\s+(?:key\s+|index\s+)?"
    r"(?:if\s+not\s+exists\s+)?(?:(?:`[^`]*`|\w+)\s*)?\((.*)\)", re.I | re.S)
_UNIQUE_INDEX_RE = re.compile(
    r"create\s+unique\s+index\s+(?:if\s+not\s+exists\s+)?(?:`[^`]*`|\w+)"
    r"\s+on\s+`?(\w+)`?\s*\(([^)]*)\)", re.I)


_BASE_TYPE_RE = re.compile(
    r"\s*([a-z]+)(\s*\([^)]*\))?((?:\s+(?:unsigned|signed|zerofill)\b)*)",
    re.I)


def _value_list(definition: str, i: int) -> Optional[str]:
    """The `('a','b')` list of an ENUM or SET declaration that starts at
    `definition[i]`, after any spaces, spelled the way information_schema's
    COLUMN_TYPE spells it. Each member keeps its case and inner spaces, and
    loses its trailing spaces as the server's CREATE TABLE drops them. Each
    is single-quoted, with `''` for a quote and `\\\\` for a backslash and
    nothing between members. None when no list this can read starts there.

    The members are values: `'Not Set'` is not `'NotSet'`. carlos-ctl reads
    the list the same way (o19etl._value_list) and copies an adaptive
    ENUM or SET only into one whose members match character for character."""
    n = len(definition)
    while i < n and definition[i].isspace():
        i += 1
    if i >= n or definition[i] != "(":
        return None
    i += 1
    members: List[str] = []
    while True:
        while i < n and definition[i].isspace():
            i += 1
        if i >= n or definition[i] not in "'\"":
            return None
        quote, i, member = definition[i], i + 1, []
        while True:
            if i >= n:
                return None
            ch = definition[i]
            if ch == "\\":
                # a backslash or a quote, escaped; any other escape is not
                # read, so the column keeps the archive path
                if i + 1 >= n or definition[i + 1] not in "\\'\"":
                    return None
                member.append(definition[i + 1])
                i += 2
            elif ch == quote:
                if i + 1 < n and definition[i + 1] == quote:
                    member.append(quote)
                    i += 2
                else:
                    i += 1
                    break
            else:
                member.append(ch)
                i += 1
        members.append("".join(member).rstrip(" "))
        while i < n and definition[i].isspace():
            i += 1
        if i < n and definition[i] == ")":
            break
        if i >= n or definition[i] != ",":
            return None
        i += 1
    return "(" + ",".join("'" + m.replace("\\", "\\\\").replace("'", "''")
                          + "'" for m in members) + ")"


def column_nullable(definition: str) -> Optional[bool]:
    """Whether a column definition lets the column hold NULL: False for
    one declared NOT NULL (or PRIMARY KEY), True otherwise, read with its
    string literals blanked so a DEFAULT or COMMENT text that says "not
    null" is not taken for the attribute. None for a TIMESTAMP that says
    neither NULL nor NOT NULL: the server's explicit_defaults_for_timestamp
    decides that one, so the manifest cannot.

    carlos-ctl copies an adaptive column only when every value its source
    declaration allows arrives unchanged (adaptive_value_refusal): a NULL
    into a NOT NULL column, or a zero date into a nullable DATE, DATETIME or
    TIMESTAMP, would not, and a ruling of None is read the way that
    refuses."""
    bare = _SQL_STRING_RE.sub("''", definition)
    if re.search(r"\bnot\s+null\b", bare, re.I) or \
            re.search(r"\bprimary\s+key\b", bare, re.I):
        return False
    if column_base_type(definition).startswith("timestamp") and \
            not re.search(r"\bnull\b", bare, re.I):
        return None
    return True


def column_base_type(definition: str) -> str:
    """The type a column definition declares, spelled the way
    information_schema's COLUMN_TYPE spells it: lower-cased, length and
    sign kept, every attribute after them dropped (`int(10) unsigned`,
    `varchar(255)`, `datetime`). ZEROFILL is spelled as the server spells
    it, `unsigned zerofill`; an ENUM or SET keeps its members as data
    (_value_list), and one whose list cannot be read has no type here.

    carlos-ctl compares it with the source column's COLUMN_TYPE before it
    copies an adaptive column (adaptive_type_ok), so a same-named column
    of another type keeps the archive path instead of being converted, as
    does a column with no type."""
    m = _BASE_TYPE_RE.match(definition)
    if not m:
        return ""
    base = m.group(1).lower()
    if base in ("enum", "set"):
        listed = _value_list(definition, m.end(1))
        return base + listed if listed else ""
    if base == "integer":
        base = "int"
    length = re.sub(r"\s+", "", m.group(2) or "").lower()
    words = (m.group(3) or "").lower().split()
    sign = ("unsigned zerofill" if "zerofill" in words
            else "unsigned" if "unsigned" in words else "")
    return (base + length + (" " + sign if sign else "")).strip()


def _key_columns(text: str) -> List[str]:
    """Column names of a key's column list, prefix lengths dropped."""
    return [unquote_identifier(c.strip().split("(")[0].strip()).lower()
            for c in text.split(",") if c.strip()]


def carlos_unique_columns(files: List[Path]) -> Dict[str, set]:
    """table (lower) -> the columns any UNIQUE key of it names, lower.

    Conservative on purpose: a key a later migration dropped still
    counts, so a column that was ever unique stays held. Holding one
    column too many costs a ruling; filling a unique column from a source
    that never enforced it could refuse the copy halfway.

    Reads literal DDL only: a key added from inside a dynamic statement
    (a CONCAT'd string run by PREPARE/EXECUTE, as V1.0.54 does) is
    invisible here, because walk_ddl masks string literals. Such a
    migration's column needs its own ruling if the map leaves it
    unfilled."""
    out: Dict[str, set] = {}
    for f in files:
        text = strip_line_comments(read_sql(f))
        for st in walk_ddl(text):
            t = st.table.lower()
            if st.kind == "create":
                for part in _split_top_level(st.body):
                    part = part.strip()
                    m = _UNIQUE_PART_RE.match(part)
                    if m:
                        out.setdefault(t, set()).update(
                            _key_columns(m.group(1)))
                        continue
                    m = re.match(rf"({_COLUMN_IDENTIFIER})\s+(.*)", part,
                                 re.S)
                    if (m and (m.group(1).startswith("`") or m.group(
                            1).lower() not in COLUMN_KEYWORDS)
                            and re.search(r"\bunique\b", m.group(2), re.I)):
                        out.setdefault(t, set()).add(
                            unquote_identifier(m.group(1)).lower())
            elif st.kind == "alter":
                for clause in _split_top_level(st.body):
                    m = _UNIQUE_ADD_RE.match(clause.strip())
                    if m:
                        out.setdefault(t, set()).update(
                            _key_columns(m.group(1)))
        for m in _UNIQUE_INDEX_RE.finditer(text):
            out.setdefault(m.group(1).lower(), set()).update(
                _key_columns(m.group(2)))
    return out


def carlos_forward_columns(files: List[Path]) -> Dict[Tuple[str, str], str]:
    """(table, column), lower-cased -> the CARLOS migration that added
    the column after the genesis baseline.

    Such a column is CARLOS's own: no OSCAR line has it, so a source
    column that happens to share its name is not known to mean the same
    thing, and it is held. Fed through `feed_schema_file`, so the
    modeled dynamic migrations count like the literal ones."""
    schema = Schema()
    seen = None
    added: Dict[Tuple[str, str], str] = {}
    for f in files:
        if seen is None and flyway_version(f) not in GENESIS_VERSIONS:
            # the first CARLOS migration: what the genesis files created
            # is the baseline every later file is compared against
            seen = {(t.lower(), c.lower())
                    for t, cols in schema.tables.items() for c in cols}
        feed_schema_file(schema, f)
        if seen is None:
            continue
        current = {(t.lower(), c.lower())
                   for t, cols in schema.tables.items() for c in cols}
        for pair in sorted(current - seen):
            added.setdefault(pair, f.name)
        seen = current
    return added


def ids_not_carried(tables: Dict[str, dict], carlos: Schema
                    ) -> Dict[str, str]:
    """folded name -> table, for every CARLOS table whose ids the import
    does not carry across: renumbered ones (`renumbered_parents`), and
    those the import never writes -- archive- or drop-class shared tables
    and the tables CARLOS alone has. A source column naming one of these
    by the FK convention would arrive pointing at the wrong rows."""
    out = renumbered_parents(tables)
    for t in carlos.tables:
        if tables.get(t, {}).get("class") not in ("copy", "merge"):
            out.setdefault(t.replace("_", "").lower(), t)
    return out


def curated_held_columns(tables: Dict[str, dict], carlos: Schema, ov
                         ) -> Dict[Tuple[str, str], str]:
    """(table, lower-cased column) -> reason, from the overlay's
    ADAPTIVE_HELD_COLUMNS: ids of the source installation's own lists
    under names the FK convention cannot see, which the adaptive rule
    would otherwise copy. Refuses a table that is not a copy-class CARLOS
    table and a column CARLOS's table lacks; classify_unfilled_columns
    refuses one its map fills or another rule holds first."""
    out: Dict[Tuple[str, str], str] = {}
    for t, cols in sorted(getattr(ov, "ADAPTIVE_HELD_COLUMNS", {}).items()):
        if (tables.get(t, {}).get("class") != "copy"
                or t not in carlos.tables):
            raise SystemExit("ADAPTIVE_HELD_COLUMNS names {0}, which is not "
                             "a copy-class CARLOS table".format(t))
        declared = {c.lower() for c in carlos.tables[t]}
        for col, reason in sorted(cols.items()):
            if col.lower() not in declared:
                raise SystemExit("ADAPTIVE_HELD_COLUMNS names {0}.{1}, not a "
                                 "CARLOS column".format(t, col))
            out[(t, col.lower())] = reason
    return out


def classify_unfilled_columns(tables: Dict[str, dict], carlos: Schema,
                              carlos_files: List[Path],
                              origins: Dict[str, str], ov,
                              primitives: Optional[Dict[str, List[str]]] = None
                              ) -> None:
    """Rule every CARLOS column a copy or merge table's map leaves unfilled
    (module comment above): write `adaptive` {column: {origin, type,
    nullable[, primitive]}} and `held` {column: reason} into the entry,
    both keyed by CARLOS's spelling.

    `origin` is the dated script that created the column ("" when none
    does: it came with an install script); the operator ledger cites it.
    `type` and `nullable` are CARLOS's declaration (column_base_type,
    column_nullable), and `primitive: true` marks a column a CARLOS entity
    reads as a Java primitive (`primitives`, the scan_primitive_columns
    result): carlos-ctl copies the dump's column only when CARLOS's keeps
    every value it can hold, NULL and the zero date included. A column the
    map fills, by copy or by value expression, is not unfilled and gets
    neither; nor does one whose same-named source column the map already
    reads under another name or drops. The overlay's ADAPTIVE_HELD_COLUMNS
    (curated_held_columns) holds the few the rule cannot tell apart from
    plain values: ids of the source installation's own lists."""
    primitive = dict((t.lower(), {c.lower() for c in cols})
                     for t, cols in (primitives or {}).items())
    # The adaptive and regular paths must use the same compatibility rules.
    for table, columns in KEPT_PRIMITIVE_COLUMNS.items():
        primitive.setdefault(table.lower(), set()).update(c.lower() for c in columns)
    login = dict(getattr(ov, "ADAPTIVE_LOGIN_TABLES", {}))
    for t in getattr(ov, "CREDENTIAL_TABLES", ()):
        login.setdefault(t, "API credentials")
    curated = curated_held_columns(tables, carlos, ov)
    unique = carlos_unique_columns(carlos_files)
    forward = carlos_forward_columns(carlos_files)
    parents = ids_not_carried(tables, carlos)
    for t, entry in sorted(tables.items()):
        if entry.get("class") not in ("copy", "merge") or t not in carlos.tables:
            continue
        # `cols` and `value_exprs` name CARLOS's columns; `renames` maps
        # a CARLOS column to the source spelling it reads, so it adds none
        filled = {c.lower() for c in entry.get("cols", ())}
        filled.update(c.lower() for c in entry.get("value_exprs", {}))
        # a source column the map already reads under another name, or
        # drops on purpose, has its ruling; CARLOS's same-named column is
        # never filled from it (carlos-ctl skips it the same way)
        filled.update(s.lower() for s in entry.get("renames", {}).values())
        filled.update(c.lower() for c in entry.get("dropped", {}))
        pk = {c.lower() for c in carlos.pks.get(t) or ()}
        adaptive: Dict[str, str] = {}
        held: Dict[str, str] = {}
        for col, ctype in carlos.tables[t].items():
            low = col.lower()
            if low in filled:
                continue
            parent = fk_parent_by_name(col, parents)
            if entry["class"] == "merge":
                held[col] = ("merge table: its rows are matched against "
                             "the CARLOS seed")
            elif t in login:
                held[col] = "login table ({0})".format(login[t])
            elif low in pk:
                held[col] = "primary key"
            # before the key check: nothing can write a generated column,
            # whatever key it is part of (Consent.live_demographic_no)
            elif _GENERATED_RE.search(ctype):
                held[col] = "generated column"
            elif low in unique.get(t.lower(), ()):
                held[col] = "unique key"
            elif parent and parent != t:
                held[col] = ("names {0} ids, which the import does not "
                             "carry across".format(parent))
            elif (t, low) in curated:
                held[col] = curated[(t, low)]
            elif (t.lower(), low) in forward:
                held[col] = ("added by CARLOS ({0}); no OSCAR line has it"
                             .format(forward[(t.lower(), low)]))
            else:
                adaptive[col] = {
                    "origin": origins.get(t.lower() + "." + low, ""),
                    "type": column_base_type(ctype),
                    "nullable": column_nullable(ctype)}
                if low in primitive.get(t.lower(), ()):
                    adaptive[col]["primitive"] = True
        if adaptive:
            entry["adaptive"] = adaptive
        if held:
            entry["held"] = held
    # a curated hold the map now fills, or that a key or another rule
    # holds first, is a ruling nobody reads: refuse it rather than keep it
    for (t, low), reason in sorted(curated.items()):
        if reason not in (r for c, r in tables[t].get("held", {}).items()
                          if c.lower() == low):
            raise SystemExit(
                "ADAPTIVE_HELD_COLUMNS names {0}.{1}, which the map fills "
                "or another rule holds; remove the entry".format(t, low))


# --------------------------------------------------------------------------
# emission
# --------------------------------------------------------------------------

def _fmt(obj, indent: int = 0, pair_width: Optional[int] = None) -> str:
    """Deterministic, diff-friendly repr wrapped for the 100-col house
    style. `pair_width` additionally puts a dict value on its own line
    when `key: value` would exceed it — the generated block inside
    o19_preflight.py lives in a hand-written 79-column file, and two
    long SQL predicates in it were the file's only lint findings."""
    pad = "    " * indent
    if isinstance(obj, dict):
        if not obj:
            return "{}"
        lines = ["{"]
        for k in obj:
            value = _fmt(obj[k], indent + 1, pair_width)
            one = "{}    {!r}: {},".format(pad, k, value)
            if (pair_width and len(one) > pair_width
                    and "\n" not in value):
                lines.append("{}    {!r}:".format(pad, k))
                lines.append("{}        {},".format(pad, value))
            else:
                lines.append(one)
        lines.append(pad + "}")
        return "\n".join(lines)
    if isinstance(obj, list):
        if not obj:
            return "[]"
        one = "[" + ", ".join(repr(x) for x in obj) + "]"
        # with a pair_width, a one-line list must also fit when a dict
        # moves it onto its own line (pad + 8 columns)
        width = 96 if pair_width is None else pair_width - 8
        if len(one) + len(pad) <= width:
            return one
        lines = ["["]
        for x in obj:
            lines.append("{}    {!r},".format(pad, x))
        lines.append(pad + "]")
        return "\n".join(lines)
    return repr(obj)


GENERATED_HEADER = """\
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
# GENERATED by scripts/migration/o19/generate_manifests.py — DO NOT EDIT.
# Curation lives in scripts/migration/o19/overrides_schema.py /
# overrides_props.py; edit those and regenerate.
"""


def content_version(base: str, content) -> str:
    """The overlay's token with a short digest of the content it
    describes appended.

    The ETL ledger refuses a --resume across a changed token, which is
    the whole point of having one — but a token maintained by hand drifts
    the moment someone changes a classification and forgets to bump it,
    and then two package builds with DIFFERENT tables share a version
    and a resume across them is accepted. Deriving the suffix from the
    content makes that impossible to forget. The base stays the
    hand-maintained token so the shape remains deliberately
    non-CalVer."""
    digest = hashlib.sha256(
        repr(content).encode("utf-8")).hexdigest()[:8]
    return "{0}+{1}".format(base, digest)


def schema_map_version(tables, ov, province: str, primitives: Dict[str, List[str]]) -> str:
    """Bind the ETL checkpoint to the province, table rulings and the columns
    on which an imported SQL NULL must be replaced for Java hydration."""
    return content_version(
        ov.SCHEMA_MAP_VERSION,
        [("__province__", province), ("__primitive_columns__", sorted(primitives.items()))]
        + sorted(tables.items()))


def phone_conversion_section() -> Dict:
    """Compile the field registry in isolation so --check sees source edits, never stale classes."""
    helper = Path(__file__).with_name("PhoneConversionFields.java")
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run(["javac", "-proc:none", "-d", classes, "-sourcepath", str(JAVA_ROOT),
                        str(helper)], check=True)
        rows = subprocess.check_output(["java", "-cp", classes, helper.stem], text=True)
    sections = ("contact_columns", "contact_keys", "whole_columns",
                "notes_columns", "notes_keys", "added_row_keys")
    result = {"version": 1, "archive_table": "phone_number_original",
              **{section: {} for section in sections}}
    for line in rows.splitlines():
        section, table, name = line.split("\t")
        # XML tags share an archived column. Multiple phones can share a notes target.
        names = result[section].setdefault(table, [])
        if name not in names:
            names.append(name)
    if not all(result[section] for section in sections):
        raise ValueError("Incomplete phone conversion registry")
    return result


def schema_manifest_data(tables, carlos: Schema, seed_counts, ov,
                         o19_commit: str, extras: Optional[Dict] = None,
                         profiles: Optional[Dict] = None) -> Dict:
    """The schema manifest (`o19map_schema.json`) as data, in the order the
    file carries it.

    Output is deterministic -- sorted throughout and carrying the O19
    source commit rather than a wall-clock stamp -- so an unchanged
    input regenerates byte-identical output and `--check` means
    something. Every value is JSON-shaped: tuples are emitted as lists,
    and the loader in carlos-ctl hands them to the ETL as lists too.

    The keys, and what they mean to the importer:

    * TABLES / CARLOS_COLUMNS: the classified O19 tables and the CARLOS
      columns behind each copy/merge-class one.
    * SEED_ROW_COUNTS: rows the CARLOS Flyway migrations seed into
      copy/merge-class tables, counted from literal VALUES tuples. The P0
      pristine sweep requires copy-class tables to hold EXACTLY these
      rows (else none) and merge-class tables AT LEAST these rows: merge
      tables are CARLOS reference seeds that later migrations may also
      grow via INSERT ... SELECT, which no static count can see; clinical
      data never lives there.
    * PRISTINE_TOLERATED_TABLES: copy-class tables the P0 pristine sweep
      tolerates rows in -- all REPLACE_SEED, and all with a row count the
      deploy produces that no static count of the Flyway migrations can
      predict. Per province, because a seed that is uncountable in one
      province's migration set may be a literal in another's.
    * SUPPORTED_PROVINCES: provinces this build will RUN, not merely
      carry a profile for; a profile becomes supported once a full
      rehearsal of that province has passed P0-P7.
    * REQUIRED_TABLES: tables the import cannot run without.
    * CREDENTIAL_TABLES: copy-class tables whose rows are credentials,
      copied verbatim and named in the ETL report under a rotate/verify
      advisory.
    * CLAIM_HEADER_TABLE: the claim header P7 aggregates by fiscal year,
      per province (the money check).
    * STARTUP_CREATED_ROWS: rows the webapp creates on its first start,
      tolerated by the P0 sweep on a booted host and deleted by the seed
      script before the clinic's rows copy.
    * STOCK_ROLE_NAMES / ROLE_TEMPLATE_MIN_JACCARD: role names the CARLOS
      seed defines; any other imported role is clinic-custom and gets its
      CARLOS-era grants from a template stock role.
    * PREVENTION_TYPE_MAP / KNOWN_PREVENTION_TYPES: legacy prevention
      type spellings -> Health Canada code (from the standardize script
      the roles post-step replays), and the codes PreventionItems.xml
      renders.
    * PRIMITIVE_COLUMNS: columns a CARLOS JPA entity maps to a JAVA
      PRIMITIVE; the ETL supplies a value for these whatever the
      column's own nullability says (o19etl.primitive_fallback).
    * DX_CODE_TABLES: dxresearch coding system -> the code table the
      Disease Registry joins an entry to; P7 fails on a live entry whose
      code that table lacks (issue #6479 C).
    * APPOINTMENT_STATUS_RULES: the stock OSCAR status rows, CARLOS's
      codes and the codes CARLOS adds, for the preflight's status-code
      check (issue #6479 A; see apply_clinic_wins).
    * PROFILES: every province beyond the default, selected by the
      loader's bind(); only the PROFILE_NAMES are repeated per province.
    """
    extras = extras or {}
    province = extras.get("province", "on")
    copy_tables = sorted(t for t, e in tables.items()
                         if e["class"] in ("copy", "merge"))
    carlos_columns = {t: list(carlos.tables[t]) for t in copy_tables}
    seeded = {t: seed_counts[t] for t in sorted(seed_counts)
              if t in copy_tables and seed_counts[t] > 0}
    primitives = primitive_columns(copy_tables, carlos, extras)
    data: Dict = {}
    data["SCHEMA_MAP_VERSION"] = schema_map_version(tables, ov, province, primitives)
    data["O19_PROFILE"] = province
    # Pin both source revisions without a wall-clock stamp.
    data["O19_SOURCE_COMMIT"] = o19_commit
    data["O19_STABLE_SOURCE_COMMIT"] = ov.STABLE_SOURCE_COMMIT
    data["TABLES"] = tables
    data["CARLOS_COLUMNS"] = carlos_columns
    data["SEED_ROW_COUNTS"] = seeded
    data["PRISTINE_TOLERATED_TABLES"] = sorted(
        TableRules(ov, province).pristine_tolerated)
    data["SUPPORTED_PROVINCES"] = list(ov.SUPPORTED_PROVINCES)
    data["REQUIRED_TABLES"] = list(ov.REQUIRED_TABLES)
    data["CARLOSDOC_SEED_DELETES"] = [list(x)
                                      for x in ov.CARLOSDOC_SEED_DELETES]
    data["SEED_PROVIDER_NO"] = ov.SEED_PROVIDER_NO
    data["SEED_USER_NAME"] = ov.SEED_USER_NAME
    data["CREDENTIAL_TABLES"] = list(getattr(ov, "CREDENTIAL_TABLES", []))
    data["CLAIM_HEADER_TABLE"] = dict(getattr(ov, "CLAIM_HEADER_TABLE", {}))
    data["STARTUP_CREATED_ROWS"] = [
        list(x) for x in getattr(ov, "STARTUP_CREATED_ROWS", [])]
    data["STOCK_ROLE_NAMES"] = list(extras.get("stock_role_names", []))
    data["ROLE_TEMPLATE_MIN_JACCARD"] = getattr(
        ov, "ROLE_TEMPLATE_MIN_JACCARD", 0.3)
    data["PREVENTION_TYPE_MAP"] = dict(sorted(
        (old, new) for old, new in extras.get("prevention_type_map", {}).items()
        if EQUIVALENT_PREVENTION_CODES.get(old) == new))
    data["KNOWN_PREVENTION_TYPES"] = list(
        extras.get("known_prevention_types", []))
    data["PRIMITIVE_COLUMNS"] = primitives
    data["DX_CODE_TABLES"] = dx_code_tables(tables, carlos, ov)
    data["APPOINTMENT_STATUS_RULES"] = dict(
        extras.get("status_rules") or {"columns": [], "stock": [],
                                       "carlos": [], "carlos_added": []})
    data["PHONE_CONVERSION"] = phone_conversion_section()
    data["PROFILES"] = _schema_profiles(ov, extras, profiles)
    return data


def dx_code_tables(tables, carlos: "Schema", ov) -> Dict[str, str]:
    """DX_CODE_TABLES, checked: each coding system's table must be a
    table CARLOS has, holding a column of its own name (what the Disease
    Registry query joins on), and one the import merges -- a reference
    table would ignore the clinic's codes the check then reports."""
    out = {}
    for system, table in sorted(getattr(ov, "DX_CODE_TABLES", {}).items()):
        if table not in carlos.tables or table not in carlos.tables[table]:
            raise SystemExit("DX_CODE_TABLES {}: CARLOS has no {}.{}"
                             .format(system, table, table))
        if tables.get(table, {}).get("class") != "merge":
            raise SystemExit("DX_CODE_TABLES {}: {} is not merge-class"
                             .format(system, table))
        out[system] = table
    return out


#: The names above that are PER-PROVINCE. Everything else in the manifest
#: is a curated overlay list that holds for every profile. The loader in
#: carlos-ctl (o19map_schema._PROFILE_NAMES) carries the same list; the
#: contract test there pins the two together.
PROFILE_NAMES = ("SCHEMA_MAP_VERSION", "O19_PROFILE", "TABLES",
                 "CARLOS_COLUMNS", "SEED_ROW_COUNTS", "STOCK_ROLE_NAMES",
                 "PRIMITIVE_COLUMNS", "PRISTINE_TOLERATED_TABLES")


def _schema_profiles(ov, extras, profiles) -> Dict:
    """`PROFILES`: every province beyond the manifest's default. Same
    shape as the top-level names; only what actually differs between
    provinces is repeated."""
    extras = extras or {}
    out: Dict = {}
    if not profiles:
        return out
    default = extras.get("province", "on")
    for province, data in sorted(profiles.items()):
        if province == default:
            continue
        p_tables = data["tables"]
        copy_tables = sorted(t for t, e in p_tables.items()
                             if e["class"] in ("copy", "merge"))
        p_extras = dict(extras, province=province)
        seeded = {t: data["seed_counts"][t]
                  for t in sorted(data["seed_counts"])
                  if t in copy_tables and data["seed_counts"][t] > 0}
        primitives = primitive_columns(copy_tables, data["carlos"], p_extras)
        body = {
            "SCHEMA_MAP_VERSION": schema_map_version(p_tables, ov, province, primitives),
            "O19_PROFILE": province,
            "TABLES": p_tables,
            "CARLOS_COLUMNS": {t: list(data["carlos"].tables[t])
                               for t in copy_tables},
            "SEED_ROW_COUNTS": seeded,
            "STOCK_ROLE_NAMES": data["stock_role_names"],
            "PRIMITIVE_COLUMNS": primitives,
            "PRISTINE_TOLERATED_TABLES": sorted(
                TableRules(ov, province).pristine_tolerated),
        }
        out[province] = {name: body[name] for name in PROFILE_NAMES}
    return out


def emit_json(kind: str, data: Dict) -> str:
    """One shipped manifest file: the format version and kind first, so
    a loader can refuse before it reads a single data key, then the data
    in emission order. indent=1 keeps the diff line-per-value without
    the file being four times the size it needs to be."""
    if kind not in MANIFEST_FILES:
        raise SystemExit("unknown manifest kind: {0}".format(kind))
    envelope = {"format": manifest_format(kind), "kind": kind,
                "generator": "scripts/migration/o19/generate_manifests.py"}
    envelope.update(data)
    return json.dumps(envelope, indent=1, ensure_ascii=False) + "\n"



def primitive_columns(copy_tables: List[str], carlos: Schema,
                      extras: Dict) -> Dict[str, List[str]]:
    """The entity scan narrowed to what the manifest can act on: tables
    the import writes, and columns the CARLOS schema actually has.

    Matched case-INSENSITIVELY and emitted in the SCHEMA's spelling,
    because an entity and a migration do not always agree on case and
    the ETL looks these up against information_schema."""
    scanned = extras.get("primitive_columns", {})
    lowered = {t.lower(): cols for t, cols in scanned.items()}
    out: Dict[str, List[str]] = {}
    for table in copy_tables:
        declared = [*lowered.get(table.lower(), ()),
                    *KEPT_PRIMITIVE_COLUMNS.get(table, ())]
        if not declared:
            continue
        have = {c.lower(): c for c in carlos.tables[table]}
        cols = sorted({have[d.lower()] for d in declared
                       if d.lower() in have})
        if cols:
            out[table] = cols
    return out


def undisposed_property_keys(o19_defaults, ov):
    """Stock O19 property keys the overlay classifies neither by an exact
    KEYS entry nor by a PREFIX_RULES prefix.

    Curation is what decides whether a clinic's setting is carried,
    renamed, dropped or surfaced for review. A key nobody has ruled on
    is not "left alone" — it silently falls off the migration, and the
    operator never sees it in the props report either. The count is 0
    today; this exists so it stays that way, because the gap is
    invisible from the generated manifest itself.
    """
    prefixes = [prefix for prefix, _spec in ov.PREFIX_RULES]
    return sorted(key for key in o19_defaults
                  if key not in ov.KEYS
                  and not any(key.startswith(p) for p in prefixes))


def overlay_disposition(key, ov) -> str:
    """The overlay's disposition letter for one key, resolved the way the
    props phase resolves it: exact KEYS first, then the ordered
    PREFIX_RULES. The shipped `o19props.disposition` cannot be reused
    here — it reads the generated module this function helps build."""
    spec = ov.KEYS.get(key)
    if spec is not None:
        return spec["d"]
    for prefix, pspec in ov.PREFIX_RULES:
        if key.startswith(prefix):
            return pspec["d"]
    return "unknown"


def divergent_carlos_defaults(o19_defaults, carlos_defaults, ov):
    """CARLOS's own default for every `carry` key whose stock O19 default
    says something DIFFERENT.

    Baseline-diff (plan §8.1 rule 1) drops a clinic key whose value
    equals the O19 default so the CARLOS default wins. That inference is
    only behaviour-neutral while both products ship the same default;
    for these keys they do not, so the clinic's consultation, lab and UI
    behaviour flips at cutover. The props phase reports each one instead
    of returning before anything is recorded. Only `carry` keys qualify:
    a translate/deploy-owned/dropped-flag key is never copied verbatim
    anyway, and CARLOS owning its value there is the documented intent.
    Keys in the overlay's DIVERGENCE_REPORT_EXEMPT are left out on purpose
    (the overlay says why).
    """
    exempt = getattr(ov, "DIVERGENCE_REPORT_EXEMPT", {})
    return {key: carlos_defaults[key]
            for key, o19_value in o19_defaults.items()
            if key in carlos_defaults
            and key not in exempt
            and carlos_defaults[key] != o19_value
            and overlay_disposition(key, ov) == "carry"}


def bundle_key_renames(o19_bundle, carlos_bundle, ov):
    """O19 message-bundle key -> its CARLOS spelling, for the namespaces
    the overlay declares renamed.

    Only keys whose CARLOS twin actually EXISTS are emitted: the props
    phase treats anything it cannot map as needs-review, because a
    sign-line token that resolves to nothing silently drops words from
    the signed clinical note. Refuses a declared prefix that matches no
    O19 key (stale curation) or whose old spelling still resolves in
    CARLOS (then nothing needed rewriting and the rule is wrong).
    """
    renames = {}
    for old_prefix, new_prefix in getattr(ov, "BUNDLE_PREFIX_RENAMES", ()):
        matched = [k for k in o19_bundle if k.startswith(old_prefix)]
        if not matched:
            raise SystemExit(
                "generator: BUNDLE_PREFIX_RENAMES prefix {0!r} matches no "
                "key of the OSCAR 19 message bundle — stale curation"
                .format(old_prefix))
        still_live = [k for k in carlos_bundle if k.startswith(old_prefix)]
        if still_live:
            raise SystemExit(
                "generator: BUNDLE_PREFIX_RENAMES prefix {0!r} still "
                "resolves in the CARLOS bundle ({1} key(s)) — nothing "
                "needs rewriting".format(old_prefix, len(still_live)))
        for key in matched:
            target = new_prefix + key[len(old_prefix):]
            if target in carlos_bundle:
                renames[key] = target
    return renames


def props_manifest_data(o19_defaults, ov, carlos_defaults=None,
                        bundle_renames=None, *, map_base: str) -> Dict:
    """The properties manifest (`o19map_props.json`) as data.

    Refuses outright if any stock OSCAR 19 property key has no
    disposition: an undisposed key drops out of the migration with
    nobody having decided that, so it is a generation failure rather
    than a warning. Credential-bearing stock defaults are never
    emitted.

    * O19_DEFAULTS: stock values eligible for baseline comparison.
      An explicit carry decision can require review even at the stock value.
    * SECRET_DEFAULT_KEYS: stock keys whose value is a credential; their
      defaults are deliberately not shipped — the props phase always
      surfaces these for review instead of baseline-diffing them.
    * CARLOS_DEFAULTS: CARLOS's own default for the `carry` keys where it
      DIFFERS from the O19 default: the baseline diff leaves such a key
      untouched (CARLOS wins), which silently flips the clinic's
      behaviour at cutover unless the props report names it.
    * BUNDLE_KEY_RENAMES: oscarResources bundle keys CARLOS renamed,
      verified against the CARLOS bundle: a `rewrite: bundle` value's
      ${...} tokens are remapped through this before the value is
      carried, and a token that is not a key here is refused.
    * KEYS / PREFIX_RULES: the curated dispositions (PREFIX_RULES as
      [prefix, spec] pairs, first match wins).
    """
    undisposed = undisposed_property_keys(o19_defaults, ov)
    if undisposed:
        raise SystemExit(
            "generator: {0} stock OSCAR 19 property key(s) have no "
            "disposition in overrides_props.py — every key needs an exact "
            "KEYS entry or a matching PREFIX_RULES prefix, or it drops out "
            "of the migration without anyone deciding that:\n  ".format(
                len(undisposed)) + "\n  ".join(undisposed))
    defaults, secret_keys = split_secret_defaults(o19_defaults)
    # The installed importer compares stock defaults before classifying a
    # property. Exclude explicit choices from that comparison only. Missing
    # properties still inherit the new installation's defaults.
    for key, spec in ov.KEYS.items():
        if spec.get("preserve_explicit"):
            if spec["d"] != "carry" or key not in defaults:
                raise ValueError("expected a stock, non-secret carry property: " + key)
            del defaults[key]
    data: Dict = {}
    data["PROPS_MAP_VERSION"] = content_version(
        map_base, (sorted(ov.KEYS.items()), list(ov.PREFIX_RULES)))
    data["O19_DEFAULTS"] = dict(sorted(defaults.items()))
    data["SECRET_DEFAULT_KEYS"] = list(secret_keys)
    data["CARLOS_DEFAULTS"] = dict(sorted(divergent_carlos_defaults(
        defaults, carlos_defaults or {}, ov).items()))
    data["BUNDLE_KEY_RENAMES"] = dict(sorted(
        (bundle_renames or {}).items()))
    data["KEYS"] = dict(sorted(ov.KEYS.items()))
    data["PREFIX_RULES"] = [list(rule) for rule in ov.PREFIX_RULES]
    return data



#: The names in the preflight's generated block that are PER-PROVINCE.
#: Everything else there is a curated overlay list (REQUIRED_TABLES, the
#: dropped property keys) or derived from a province-neutral source, and
#: holds for every profile.
PREFLIGHT_PROFILE_NAMES = ("SCHEMA_MAP_VERSION", "O19_PROFILE",
                           "PATIENT_DATA_TABLES", "KNOWN_TABLES",
                           "B3_FLAGGED_COLUMNS", "CHARSET_SCAN",
                           "STOCK_ROLE_NAMES")

def _preflight_profile(schema: Dict) -> Dict:
    """The preflight's per-province data for one profile.

    ONE definition, used for the module-level default and for every
    `PROFILES` entry alike: a second province derived by a second code
    path would be a second set of rulings, and the drift would be
    invisible from the generated file."""
    tables = schema["TABLES"]
    known = {t: e["class"] for t, e in sorted(tables.items())}
    patient = sorted(t for t, e in tables.items() if e.get("patient_data"))
    b3_cols: Dict[str, Dict[str, str]] = {}
    for t, e in sorted(tables.items()):
        for col, d in e.get("dropped", {}).items():
            if d.get("b3"):
                # ETL predicates address the staging alias `s.`; preflight
                # queries the table directly, so strip the alias.
                b3_cols.setdefault(t, {})[col] = \
                    d["nondefault"].replace("s.`", "`")
    charset = {t: e["charset_scan"] for t, e in sorted(tables.items())
               if e.get("charset_scan")}
    return {
        "SCHEMA_MAP_VERSION": schema["SCHEMA_MAP_VERSION"],
        "O19_PROFILE": schema["O19_PROFILE"],
        "PATIENT_DATA_TABLES": patient,
        "KNOWN_TABLES": known,
        "B3_FLAGGED_COLUMNS": b3_cols,
        "CHARSET_SCAN": charset,
        "STOCK_ROLE_NAMES": sorted(set(schema["STOCK_ROLE_NAMES"])),
    }


#: The names of the preflight block, in emission order, before PROFILES.
#: Shared with carlos_ctl.o19manifest.PREFLIGHT_BLOCK_NAMES, which renders
#: the same block from the installed JSON (--write-standalone).
PREFLIGHT_BLOCK_NAMES = (
    "SCHEMA_MAP_VERSION", "O19_PROFILE", "SUPPORTED_PROVINCES",
    "REQUIRED_TABLES", "PATIENT_DATA_TABLES", "KNOWN_TABLES",
    "B3_FLAGGED_COLUMNS", "CHARSET_SCAN", "DROPPED_PROP_PREFIXES",
    "DROPPED_PROP_KEYS", "STOCK_ROLE_NAMES", "LEGACY_PREVENTION_TYPES",
    "APPOINTMENT_STATUS_RULES",
)
#: the block names rendered against the file's 79 columns (a dict value
#: or a list moves onto its own lines); the CLI's copy is the same tuple
WRAPPED_PREFLIGHT_NAMES = ("B3_FLAGGED_COLUMNS", "APPOINTMENT_STATUS_RULES")


def preflight_manifest_data(schema: Dict, props_ov, legacy_prevention_types=None) -> Dict:
    """The preflight manifest (`o19_preflight.json`) as data: table
    classes, patient tables, dropped columns and their emptiness
    predicates, and the property keys the import prunes.

    * O19_PROFILE is the province this data was curated FOR. The check
      refuses a host configured for another one: every ruling here --
      which table is copied, which column is dropped, which row counts
      as patient data -- was decided against one province's schema, and
      running it against another would classify silently and wrongly.
    * SUPPORTED_PROVINCES: provinces this build will RUN, not merely
      carry a profile for.
    * DROPPED_PROP_PREFIXES / DROPPED_PROP_KEYS are DERIVED from the
      properties overlay, never maintained beside it: the same lists
      prune the clinic's `property` TABLE, and a hand-written copy had
      drifted six prefixes behind the file rules — so hsfo_* keys were
      dropped from oscar.properties while the matching property rows
      survived the import and CARLOS read them back.
    * APPOINTMENT_STATUS_RULES: copied from the schema manifest; the
      standalone assessment has no other copy of it.
    * PROFILES: every province beyond the default; only the
      PREFLIGHT_PROFILE_NAMES are repeated per province.
    """
    default = _preflight_profile(schema)
    data: Dict = {}
    data["SCHEMA_MAP_VERSION"] = default["SCHEMA_MAP_VERSION"]
    data["O19_PROFILE"] = default["O19_PROFILE"]
    data["SUPPORTED_PROVINCES"] = list(schema["SUPPORTED_PROVINCES"])
    data["REQUIRED_TABLES"] = list(schema["REQUIRED_TABLES"])
    data["PATIENT_DATA_TABLES"] = default["PATIENT_DATA_TABLES"]
    data["KNOWN_TABLES"] = default["KNOWN_TABLES"]
    data["B3_FLAGGED_COLUMNS"] = default["B3_FLAGGED_COLUMNS"]
    data["CHARSET_SCAN"] = default["CHARSET_SCAN"]
    data["DROPPED_PROP_PREFIXES"] = [
        p for p, spec in props_ov.PREFIX_RULES
        if spec.get("d") == "dropped-flag"]
    data["DROPPED_PROP_KEYS"] = sorted(
        k for k, spec in props_ov.KEYS.items()
        if spec.get("d") == "dropped-flag")
    data["STOCK_ROLE_NAMES"] = default["STOCK_ROLE_NAMES"]
    data["LEGACY_PREVENTION_TYPES"] = sorted(schema["PREVENTION_TYPE_MAP"] if legacy_prevention_types is None
                                           else legacy_prevention_types)
    # the same in every province (main() refuses otherwise), so not
    # repeated per profile
    data["APPOINTMENT_STATUS_RULES"] = dict(
        schema.get("APPOINTMENT_STATUS_RULES")
        or {"columns": [], "stock": [], "carlos": [], "carlos_added": []})
    data["PROFILES"] = {}
    for province, profile in sorted(schema["PROFILES"].items()):
        body = _preflight_profile(profile)
        data["PROFILES"][province] = {
            name: body[name] for name in PREFLIGHT_PROFILE_NAMES}
    return data


def render_preflight_block(data: Dict) -> str:
    """Render the marker-delimited data block of `o19_preflight.py` from
    the preflight manifest data (the JSON's keys, format envelope aside).

    The preflight ships as one standalone file for the clinic's server,
    so its manifest data is inlined between markers rather than read
    from a file. Each extra province is a SEPARATE module-level dict
    rather than one nested literal, because that file is 79 columns wide
    and a fourth level of indentation pushes the longest B3 predicate
    past it.

    carlos_ctl.o19manifest.render_preflight_block is a copy of this
    function (the CLI re-inlines the installed manifest without this
    generator); keep the two byte-for-byte, the contract test in the
    carlos-ctl repository compares their output.
    """
    lines = [MARKER_BEGIN]
    for name in PREFLIGHT_BLOCK_NAMES:
        width = 79 if name in WRAPPED_PREFLIGHT_NAMES else None
        lines.append("{0} = {1}".format(
            name, _fmt(data[name], pair_width=width)))
    others = sorted(data.get("PROFILES") or {})
    for province in others:
        body = data["PROFILES"][province]
        lines.append("PROFILE_{0} = {{".format(province.upper()))
        for name in PREFLIGHT_PROFILE_NAMES:
            width = 75 if name == "B3_FLAGGED_COLUMNS" else None
            rendered = _fmt(body[name], indent=1, pair_width=width)
            lines.append("    {0!r}: {1},".format(name, rendered))
        lines.append("}")
    lines.append("PROFILES = {"
                 + ", ".join("{0!r}: PROFILE_{1}".format(p, p.upper())
                             for p in others)
                 + "}")
    lines.append(MARKER_END)
    block = "\n".join(lines)
    # o19_preflight.py is a hand-written 79-column file and the lint gate
    # covers it. A generated line that overflows is caught HERE, naming
    # the line, rather than as an E501 on a DO-NOT-EDIT block whose author
    # is this function.
    for line in block.split("\n"):
        if len(line) > 79:
            raise SystemExit(
                "generated preflight line exceeds 79 columns ({0}): "
                "{1}".format(len(line), line))
    return block


def marked_block(text: str, begin: str = MARKER_BEGIN,
                 end: str = MARKER_END) -> str:
    """The text from `begin` through `end` inclusive, or "" when the
    markers are missing, repeated or out of order."""
    b, e = text.find(begin), text.find(end)
    if (b == -1 or e < b or text.count(begin) != 1
            or text.count(end) != 1):
        return ""
    return text[b:e + len(end)]


def replace_marked(text: str, block: str, begin: str = MARKER_BEGIN,
                   end: str = MARKER_END, where: object = "text") -> str:
    """`text` with the span between one pair of generated markers replaced
    by `block`. Missing or malformed markers are fatal -- writing the block
    somewhere else would corrupt the file `where` names."""
    current = marked_block(text, begin, end)
    if not current:
        raise SystemExit("{}: generated markers {!r} missing or malformed"
                         .format(where, begin))
    b = text.find(begin)
    return text[:b] + block + text[b + len(current):]


def write_atomically(path: Path, text: str) -> None:
    """Write `text` to `path` through a sibling temporary file and one
    rename, keeping the file's mode: a run stopped partway leaves the old
    file or the new one, never a mixture."""
    tmp = path.with_name("." + path.name + ".generating")
    try:
        tmp.write_text(text, encoding="utf-8")
        os.chmod(tmp, path.stat().st_mode & 0o7777)
        os.replace(tmp, path)
    finally:
        if tmp.exists():
            tmp.unlink()


def rewrite_markers(path: Path, block: str, begin: str = MARKER_BEGIN,
                    end: str = MARKER_END) -> bool:
    """Replace the text between one pair of generated markers in `path`
    (by default the generated-data block). Returns whether the file
    changed. Missing or malformed markers are fatal -- writing the block
    somewhere else would corrupt the file."""
    text = path.read_text(encoding="utf-8")
    new = replace_marked(text, block, begin, end, path)
    if new != text:
        write_atomically(path, new)
        return True
    return False


def patch_block_expected(text: str) -> bool:
    """Whether a carlos-ctl `o19_preflight.py` carries the schema-patch
    block at all. One that names neither marker is a release from before
    the source fingerprint, which this generator may still be pointed at
    (carlos pins the CLI it ships); one marker without the other is a
    damaged file, and rewrite_markers refuses it."""
    return PATCH_MARKER_BEGIN in text or PATCH_MARKER_END in text


def render_patch_block(history: Dict, commit: str) -> str:
    """Render the schema-patch block of `o19_preflight.py`: the dated
    scripts the source fingerprint looks for (`schema_patch_history`).

    A block of its own, NOT part of the preflight manifest: the history is
    OSCAR's, it does not change with CARLOS's schema, and a key the
    installed manifest carried that an older carlos-ctl does not know
    would make that CLI refuse the whole file (o19_preflight.load_manifest
    rejects unknown keys). The CLI's code reads it from the module; only
    this generator writes it, and `--check` compares it."""
    lines = [
        PATCH_MARKER_BEGIN,
        "#: Dated OSCAR schema scripts and the tables (`table`) and columns",
        "#: (`table.column`) each one left, lower-cased: (script, origin,",
        "#: province, objects). origin 'oscar' is a script of the OSCAR 19",
        "#: commit {0}; 'later' is one only".format(commit[:12]),
        "#: the later lines CARLOS inherited carry (upstream `stable`,",
        "#: Open-O), never credited with an object an OSCAR 19 install",
        "#: creates itself. province is '' for every province. A script",
        "#: that left nothing visible, or whose objects a later one removed,",
        "#: is only counted (SCHEMA_PATCH_UNMARKED). Read by",
        "#: check_source_fingerprint.",
        "SCHEMA_PATCH_UNMARKED = {0}".format(history["unmarked"]),
        "SCHEMA_PATCHES = (",
    ]
    for name, origin, province, markers in history["patches"]:
        head = "    ({0!r}, {1!r}, {2!r}, (".format(name, origin, province)
        body = ", ".join(repr(m) for m in markers)
        one = head + body + (",))," if len(markers) == 1 else ")),")
        if len(one) <= 79:
            lines.append(one)
            continue
        lines.append(head)
        # packed several to a line: the block is data a person reads by
        # script name, and one marker a line doubled its length
        row = "       "
        for m in markers:
            item = " {0!r},".format(m)
            if len(row) + len(item) > 79 and row.strip():
                lines.append(row)
                row = "       "
            row += item
        lines.append(row)
        lines.append("    )),")
    lines.append(")")
    lines.append(PATCH_MARKER_END)
    block = "\n".join(lines)
    for line in block.split("\n"):
        if len(line) > 79:
            raise SystemExit("generated schema-patch line exceeds 79 "
                             "columns ({0}): {1}".format(len(line), line))
    return block


# --------------------------------------------------------------------------

#: Every province this manifest is generated for, in emission order. The
#: FIRST is the module-level profile (the names `o19map_schema` binds by
#: default); the rest go into `PROFILES` and are selected at run time by
#: `bind()`. One package serves both, because debconf picks the province
#: at install time from the same .deb -- and the profile the import
#: actually uses is asserted against the host's province before any work
#: (o19import.run_p0, o19_preflight).
PROVINCES = ("on", "bc")


def o19_sql_sources(province: str) -> List[str]:
    """The SQL an OSCAR 19 install of `province` loads, in load order.

    From OSCAR 19's own `createdatabase_generic.sh`: the common init and
    data, then the province's, then ICD, CAISI and the measurement map.
    `olis/olisinit.sql` is Ontario-only (OLIS is the Ontario lab
    network); BC additionally loads `rourke2009_from_oscarinit_bc.sql`,
    which is where a BC install's `formRourke2009` comes from."""
    out = []
    for entry in O19_SQL_SOURCES:
        if entry.endswith("_on.sql"):
            out.append(entry.replace("_on.sql", "_{0}.sql".format(province)))
        elif "olis/" in entry:
            if province == "on":
                out.append(entry)
        else:
            out.append(entry)
    if province == "bc":
        out.append("database/mysql/rourke2009_from_oscarinit_bc.sql")
    return out


def carlos_schema_files(province: str) -> List[Path]:
    """The Flyway migrations a CARLOS install of `province` applies."""
    return carlos_migration_files(
        [MIGRATION_DIR / "common", MIGRATION_DIR / province])


def load_o19_schema(oscar: Path, province: str) -> Schema:
    """The schema an OSCAR 19 install of `province` creates from its own
    scripts (o19_sql_sources), as the superset of its patch levels."""
    return load_schema(expand_sources(oscar, o19_sql_sources(province)),
                       if_not_exists_mode="union")


def with_stable_tables(o19: Schema, carlos: Schema, province: str, ov) -> Schema:
    """Add reviewed stable tables to the copy plan, leaving the original
    install schema intact for patch fingerprints and adaptive columns."""
    stable = load_schema([Path(__file__).with_name("fixtures") / "stable-tables.sql"])
    reviewed = set().union(*ov.STABLE_COPY_TABLES.values())
    if reviewed != stable.tables.keys():
        raise SystemExit("stable table fixture and STABLE_COPY_TABLES differ: "
                         + ", ".join(sorted(reviewed ^ stable.tables.keys())))

    combined = Schema("union")
    combined.tables = o19.tables.copy()
    combined.pks = o19.pks.copy()
    for table in sorted(ov.STABLE_COPY_TABLES["common"] |
                        ov.STABLE_COPY_TABLES.get(province, set())):
        if table in o19.tables:
            raise SystemExit(f"stable table {table} already exists in the OSCAR 19 baseline")
        if table not in carlos.tables:
            raise SystemExit(f"stable table {table} has no CARLOS target in {province}")
        combined.tables[table] = stable.tables[table]
        if table in stable.pks:
            combined.pks[table] = stable.pks[table]
    return combined


NATIVE_FORM_TABLES = frozenset({"formRourke2017", "form_boolean_value", "formInvoice",
                                "formBCAR2020", "formBCAR2020Data", "formBCAR2020Text"})


def native_form_schema() -> Schema:
    """The declarations of the optional clinical histories that OSCAR's own scripts do not create."""
    fixtures = Path(__file__).resolve().parent / "fixtures"
    schema = load_schema([fixtures / "galaxy-native-tables.sql", fixtures / "legacy-invoice.sql"])
    if set(schema.tables) != NATIVE_FORM_TABLES:
        raise SystemExit("Unexpected optional native form schema")
    return schema


def add_native_form_tables(source: Schema, target: Schema, province: str) -> None:
    """Preserve optional clinical histories outside the pinned upstream schema.

    The Invoice fixture represents the historic JSP declaration. Galaxy
    separately added the Rourke and antenatal tables, which upstream's
    `stable` branch has too (STABLE_COPY_TABLES): there only the spelling
    of a default may differ, never a column, its type, its nullability or
    a key. Ontario installations can contain all six. Keep the upstream
    patch fingerprint unchanged.
    """
    def declared(columns: Dict[str, str]) -> Dict[str, Tuple[str, Optional[bool]]]:
        return {c: (column_base_type(d), column_nullable(d)) for c, d in columns.items()}

    patch = native_form_schema()
    for name in sorted(NATIVE_FORM_TABLES):
        columns = patch.tables[name]
        if name in source.tables and (
                declared(source.tables[name]) != declared(columns)
                or list(source.pks.get(name) or ()) != list(patch.pks.get(name) or ())):
            raise SystemExit(f"Review overlapping OSCAR schema for {name}")
        if set(columns) != set(target.tables.get(name, {})):
            raise SystemExit(f"Native form column drift for {name} in {province}")
        source.tables[name] = columns.copy()
        if name in patch.pks:
            source.pks[name] = list(patch.pks[name])


def province_install_tables(oscar: Path) -> Dict[str, frozenset]:
    """Each province's tables (lower-cased) as its OSCAR 19 install
    scripts create them: o19_sql_sources without the dated
    `updates/*.sql`, which createdatabase_generic.sh never loads.

    Both provinces' sources carry the dated scripts, so with them every
    table a dated script creates sits in both sets, and a script on a
    table only BC's install creates (formBCAR2007, which oscarinit_bc.sql
    and update-2008-02-21.sql both create) could never be tagged BC."""
    dated = O19_UPDATES_DIR + "/*.sql"
    return {p: frozenset(t.lower() for t in load_schema(
                expand_sources(oscar, [s for s in o19_sql_sources(p)
                                       if s != dated]),
                if_not_exists_mode="union").tables)
            for p in PROVINCES}


def schema_objects(schema: Schema) -> frozenset:
    """Every table and `table.column` of a schema, lower-cased: the
    spelling the schema-patch markers use."""
    out = set()
    for t, cols in schema.tables.items():
        out.add(t.lower())
        out.update("{0}.{1}".format(t.lower(), c.lower()) for c in cols)
    return frozenset(out)


def mark_rourke_2009_history(tables: Dict, carlos: Schema, province: str) -> None:
    """Preserve NULL answers even where the legacy entity uses Java primitives.

    Ontario keeps its original columns. BC combines both editions under
    their original names. The importer checks the actual source layout
    before intersecting it with this list.
    """
    name = "formRourke2009"
    history = tables[name]
    columns = list(carlos.tables[name])
    expected = {"on": 1227, "bc": 1515}[province]
    if (history.get("class") != "copy" or len(columns) != expected
            or history.get("cols") != columns or set(history) - {"class", "cols", "charset_scan"}):
        raise SystemExit("Review the {} formRourke2009 column mapping".format(province))
    history["native_form"] = "verbatim-v1"


def build_profile(oscar: Path, province: str, ov_schema,
                  origins: Optional[Dict[str, str]] = None,
                  o19: Optional[Schema] = None,
                  primitives: Optional[Dict[str, List[str]]] = None) -> Dict:
    """Everything that differs between provinces: the classified tables,
    the CARLOS columns behind them, the seed floors P0 sweeps against and
    the stock role names.

    `origins` maps a lower-cased `table.column` to the dated script that
    created it (`schema_patch_history`); the adaptive rulings cite it.
    `o19` is the province's OSCAR 19 schema when the caller has already
    read it (load_o19_schema); it is only read here, never changed.
    `primitives` is the JPA entity scan (scan_primitive_columns), which
    the adaptive rulings mark."""
    o19_sources = expand_sources(oscar, o19_sql_sources(province))
    if o19 is None:
        o19 = load_o19_schema(oscar, province)
    carlos_files = carlos_schema_files(province)
    carlos = load_schema(carlos_files)
    o19 = with_stable_tables(o19, carlos, province, ov_schema)

    # comments are stripped first: a `-- note` between VALUES tuples would
    # otherwise end the tuple walk early and under-count the seed
    seed_counts: Dict[str, int] = {}
    stock_role_names: List[str] = []
    for f in carlos_files:
        text = strip_line_comments(read_sql(f))
        for t, n in count_insert_rows(text).items():
            seed_counts[t] = seed_counts.get(t, 0) + n
        # secRole VALUES (role_no, role_name, description)
        if "secRole" in carlos.tables:
            stock_role_names.extend(seed_string_column(
                text, "secRole", list(carlos.tables["secRole"]), "role_name"))
    # rows a later migration DELETEs again are not part of the floor
    for t, n in sorted(getattr(ov_schema, "SEED_COUNT_DELETIONS",
                               {}).items()):
        if t not in seed_counts:
            # a deletion for a table this province does not seed at all
            continue
        if seed_counts.get(t, 0) < n:
            raise SystemExit(
                "SEED_COUNT_DELETIONS: {} subtracts {} from a seed of {} "
                "rows in the {} profile (stale entry)".format(
                    t, n, seed_counts.get(t, 0), province))
        seed_counts[t] -= n

    # Curated literal SELECT seeds whose predicates hold on the fresh reference
    # target. Do not infer arbitrary INSERT ... SELECT cardinality from SQL text.
    for t, n in sorted(getattr(ov_schema, "SEED_COUNT_ADDITIONS", {}).items()):
        if t not in seed_counts or type(n) is not int or n < 1:
            raise SystemExit("SEED_COUNT_ADDITIONS: invalid fresh reference count for " + t)
        seed_counts[t] += n

    add_native_form_tables(o19, carlos, province)
    tables = build_tables(o19, carlos, ov_schema, province)
    for name in sorted(NATIVE_FORM_TABLES):
        tables[name]["native_form"] = "verbatim-v1"
    mark_rourke_2009_history(tables, carlos, province)
    unknown = sorted(t for t, e in tables.items() if e["class"] == "unknown")
    if unknown:
        print("NOTE: {0} O19-only tables are UNCLASSIFIED (class 'unknown') "
              "in the {1} profile:".format(len(unknown), province),
              file=sys.stderr)
        for t in unknown:
            print("  " + t, file=sys.stderr)
        print("classify them in overrides_schema.py — the integrity test "
              "fails while any remain.", file=sys.stderr)
    for t, e in tables.items():
        for col, parent in e.get("fk_remap", {}).items():
            if not tables.get(parent, {}).get("surrogate_pk"):
                raise SystemExit(
                    "fk_remap {}.{} -> {}: the parent has no surrogate PK "
                    "to remap ({} profile)".format(t, col, parent, province))
    status_rules = apply_clinic_wins(oscar, tables, o19, carlos, carlos_files,
                                     o19_sources, ov_schema, province)
    # last: the rulings read the finished entries (a clinic-wins column
    # or a value expression is filled, not unfilled)
    classify_unfilled_columns(tables, carlos, carlos_files, origins or {},
                              ov_schema, primitives)
    return {"province": province, "o19": o19, "carlos": carlos,
            "tables": tables, "seed_counts": seed_counts,
            "stock_role_names": sorted(set(stock_role_names)),
            "status_rules": status_rules}


#: The table whose status codes the preflight's appointment-status check
#: reads (issue #6479 A). Its CLINIC_WINS entry supplies the columns.
APPOINTMENT_STATUS_TABLE = "appointment_status"


def apply_clinic_wins(oscar_root, tables, o19, carlos, carlos_files, o19_sources, ov,
                      province: str) -> Dict:
    """Attach `clinic_wins` to every CLINIC_WINS table's entry and return
    the APPOINTMENT_STATUS_RULES the preflight checks status codes with.

    `clinic_wins` = {"cols": the columns the clinic's row wins on,
    "stock": every stock OSCAR row as [key, *cols]}. The ETL lets the
    clinic's values replace CARLOS's on a shared key wherever the clinic's
    row equals none of the stock rows for its key.

    APPOINTMENT_STATUS_RULES = {"columns": [key, *cols], "stock": the
    same rows, "carlos": the codes CARLOS's seed defines, "carlos_added":
    those a FRESH OSCAR 19 install does not seed (`f`, `h`). A clinic
    holding one of those with values that are not stock, or a code that
    differs from a CARLOS code only by letter case, is stopped in
    preflight for a decision: CARLOS gives `h` a fixed meaning
    (Confirmed, followed by Here)."""
    rules: Dict = {"columns": [], "stock": [], "carlos": [],
                   "carlos_added": []}
    for t, cols in sorted(getattr(ov, "CLINIC_WINS", {}).items()):
        entry = tables.get(t)
        if not entry or entry.get("class") != "merge":
            raise SystemExit("CLINIC_WINS {}: not a merge-class table in "
                             "the {} profile".format(t, province))
        keys = entry["merge_keys"]
        if len(keys) != 1:
            raise SystemExit("CLINIC_WINS {}: needs exactly one merge key, "
                             "has {}".format(t, keys))
        bad = [c for c in cols if c not in entry["cols"] or c in keys
               or c == entry.get("surrogate_pk")]
        if bad:
            raise SystemExit("CLINIC_WINS {}: {} not copied non-key "
                             "column(s)".format(t, bad))
        stock, fresh = stock_rows(oscar_root, o19_sources, o19, t, keys + list(cols))
        entry["clinic_wins"] = {"cols": list(cols), "stock": stock}
        if t != APPOINTMENT_STATUS_TABLE:
            continue
        carlos_codes = []
        for f in carlos_files:
            carlos_codes.extend(seed_string_column(
                strip_line_comments(read_sql(f)), t, list(carlos.tables[t]), keys[0]))
        if not carlos_codes:
            raise SystemExit("{}: no CARLOS seed rows found".format(t))
        rules = {"columns": keys + list(cols), "stock": stock,
                 "carlos": sorted(set(carlos_codes)),
                 "carlos_added": sorted(set(carlos_codes) - set(fresh))}
    for t in sorted(getattr(ov, "EXACT_MERGE_KEYS", {})):
        if not tables.get(t, {}).get("exact_keys"):
            raise SystemExit("EXACT_MERGE_KEYS {}: not a merge-class table "
                             "in the {} profile".format(t, province))
    return rules


def main() -> int:
    """Generate (or, with `--check`, verify) the manifest modules from an
    OSCAR 19 checkout plus the curated overlays.

    `--check` regenerates in memory and exits non-zero on drift, which
    is what pins a hand-edited manifest. Returns the process exit
    code."""
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--oscar-src", required=True,
                    help="path to an oscaremr/oscar (OSCAR 19) checkout")
    ap.add_argument("--oscar-commit", help="verified source commit for an extracted OSCAR archive")
    ap.add_argument("--check", action="store_true",
                    help="verify committed outputs match; write nothing")
    ap.add_argument("--ctl-src", type=Path, default=None,
                    help="a checkout of carlos-emr/carlos-ctl: its "
                         "carlos_ctl package supplies the properties "
                         "parser, and its o19_preflight.py generated-data "
                         "block is rewritten (or, with --check, compared)")
    args = ap.parse_args()
    if args.oscar_commit is not None and not re.fullmatch(r"[0-9a-f]{40}", args.oscar_commit):
        return ap.error("--oscar-commit must be a full lowercase commit SHA")
    global CTL_SRC
    CTL_SRC = args.ctl_src

    oscar = Path(args.oscar_src)
    if not (oscar / "database/mysql/oscarinit.sql").is_file():
        return ap.error("--oscar-src does not look like an OSCAR checkout")

    here = Path(__file__).resolve().parent
    ov_schema = load_module(here / "overrides_schema.py")
    ov_props = load_module(here / "overrides_props.py")

    o19_schemas = {p: load_o19_schema(oscar, p) for p in PROVINCES}
    install_objects = frozenset().union(
        *(schema_objects(o19_schemas[p]) for p in PROVINCES))
    history = schema_patch_history(
        oscar, ov_schema, install_objects, province_install_tables(oscar))
    # read before the profiles: the adaptive rulings mark the columns an
    # entity reads as a primitive, and the manifest ships the same scan
    primitive_scan = scan_primitive_columns(JAVA_ROOT, ov_schema)
    profiles = {p: build_profile(oscar, p, ov_schema, history["origin"],
                                 o19_schemas[p], primitive_scan)
                for p in PROVINCES}
    default = profiles[PROVINCES[0]]
    carlos = default["carlos"]
    tables, seed_counts = default["tables"], default["seed_counts"]
    stock_role_names = default["stock_role_names"]
    extras = {
        # the province every ruling below was curated against; both
        # emitters stamp it so the import can refuse a host configured
        # for a different one (o19import.run_p0, o19_preflight)
        "province": PROVINCES[0],
        "primitive_columns": primitive_scan,
        "stock_role_names": sorted(set(stock_role_names)),
        "prevention_type_map": parse_prevention_type_map(
            read_sql(PREVENTION_TYPE_SCRIPT)),
        "known_prevention_types": parse_prevention_items(
            PREVENTION_ITEMS_XML.read_text(encoding="utf-8")),
        "status_rules": default["status_rules"],
    }
    # Emitted once, not per province: the preflight check and the merge
    # would otherwise need a profile-aware copy of rules that today do not
    # differ. Refuse rather than silently ship the default's for both.
    for province, profile in sorted(profiles.items()):
        if profile["status_rules"] != default["status_rules"]:
            raise SystemExit("appointment status rules differ between the "
                             "{} and {} profiles".format(PROVINCES[0],
                                                         province))
    if not extras["stock_role_names"]:
        raise SystemExit("no secRole seed rows found in the CARLOS "
                         "migrations")
    if not extras["primitive_columns"]:
        # an empty scan would silently disarm the NULL-into-a-primitive
        # protection for every table at once
        raise SystemExit("no JPA entity primitives found under {}"
                         .format(JAVA_ROOT))
    if not extras["prevention_type_map"]:
        raise SystemExit("no prevention type mappings parsed from {}"
                         .format(PREVENTION_TYPE_SCRIPT))

    commit = "unknown"
    head = oscar / ".git"
    if head.exists():
        cp = subprocess.run(["git", "-C", str(oscar), "rev-parse", "HEAD"],
                            capture_output=True, text=True)
        if cp.returncode == 0:
            commit = cp.stdout.strip()

    if args.oscar_commit is not None:
        if commit != "unknown" and commit != args.oscar_commit:
            return ap.error("--oscar-commit differs from the source checkout HEAD")
        commit = args.oscar_commit

    o19_defaults = parse_properties(oscar / O19_PROPERTIES)
    # the file the deb installs as /etc/carlos-emr/carlos.properties: what
    # actually wins for any key the import leaves out of the fragment
    carlos_defaults = parse_properties(CARLOS_PROPERTIES)
    bundle_renames = bundle_key_renames(
        parse_properties(oscar / O19_RESOURCE_BUNDLE),
        parse_properties(CARLOS_RESOURCE_BUNDLE), ov_props)

    schema = schema_manifest_data(
        tables, carlos, seed_counts, ov_schema, commit, extras, profiles)
    outputs = {
        "o19map-schema": schema,
        "o19map-props": props_manifest_data(
            o19_defaults, ov_props, carlos_defaults, bundle_renames,
            map_base=ov_schema.SCHEMA_MAP_VERSION),
        "o19-preflight": preflight_manifest_data(schema, ov_props, extras["prevention_type_map"]),
    }
    targets = [(MANIFEST_DIR / MANIFEST_FILES[kind], emit_json(kind, data))
               for kind, data in outputs.items()]
    preflight_block = render_preflight_block(outputs["o19-preflight"])
    patch_block = render_patch_block(history, commit)
    preflight = (args.ctl_src / "carlos_ctl" / "o19_preflight.py"
                 if args.ctl_src else None)
    if preflight is not None and not preflight.is_file():
        return ap.error("--ctl-src has no carlos_ctl/o19_preflight.py")

    if args.check:
        rc = 0
        for path, content in targets:
            if (not path.is_file()
                    or path.read_text(encoding="utf-8") != content):
                print("DRIFT: {} differs from regenerated content"
                      .format(path))
                rc = 1
        # the embedded preflight data is generated too — drift there is
        # exactly the stale-classification case --check exists to catch
        if preflight is not None:
            text = preflight.read_text(encoding="utf-8")
            if marked_block(text) != preflight_block:
                print("DRIFT: generated-data block in {} differs".format(
                    preflight))
                rc = 1
            if not patch_block_expected(text):
                print("note: {} predates the schema-patch block (an older "
                      "carlos-ctl); not compared".format(preflight))
            elif marked_block(text, PATCH_MARKER_BEGIN,
                              PATCH_MARKER_END) != patch_block:
                print("DRIFT: schema-patch block in {} differs".format(
                    preflight))
                rc = 1
        return rc

    # both CLI blocks are replaced in memory before anything is written: a
    # malformed marker must stop the run while the manifests are untouched,
    # not leave new manifests beside an old CLI file, and the blocks are
    # then written together in one rename
    if preflight is not None:
        text = preflight.read_text(encoding="utf-8")
        new = replace_marked(text, preflight_block, where=preflight)
        data_changed = new != text
        patch_changed = False
        has_patch_block = patch_block_expected(text)
        if has_patch_block:
            patched = replace_marked(new, patch_block, PATCH_MARKER_BEGIN,
                                     PATCH_MARKER_END, preflight)
            patch_changed = patched != new
            new = patched

    MANIFEST_DIR.mkdir(parents=True, exist_ok=True)
    for path, content in targets:
        path.write_text(content, encoding="utf-8")
        print("wrote {}".format(path))

    if preflight is not None:
        if new != text:
            write_atomically(preflight, new)
        print("{} generated-data block in {}".format(
            "rewrote" if data_changed else "already current:", preflight))
        if not has_patch_block:
            print("note: {} predates the schema-patch block (an older "
                  "carlos-ctl); not written".format(preflight))
        else:
            print("{} schema-patch block in {}".format(
                "rewrote" if patch_changed else "already current:",
                preflight))
    else:
        print("note: no --ctl-src given — the generated-data block in the "
              "carlos-ctl checkout's o19_preflight.py was not refreshed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
