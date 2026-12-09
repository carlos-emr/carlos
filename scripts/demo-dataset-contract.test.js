/* SPDX-License-Identifier: GPL-2.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
'use strict';
const assert = require('node:assert/strict');
const { test, after } = require('node:test');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { execFileSync, spawnSync } = require('node:child_process');

/*
 * The demo data a Playwright check runs against must agree with the data the product ships.
 *
 * CARLOS has three ways to get a database that a check can log in to, and they are built from
 * different files:
 *   - the packaged install: the Flyway migrations (database/mysql/migration/{common,on|bc}), plus,
 *     for `carlos-ctl demo-data`, the ADDITIVE artifact scripts/build-demo-additive.sh derives from
 *     the dev snapshot at package build time (INSERT IGNORE only, security tables excluded);
 *   - the devcontainer: .devcontainer/db/scripts/populate_db.sh loads the same Flyway migrations,
 *     then TRUNCATE-RELOADS the whole database from development.sql (a 2023 snapshot), then
 *     patches parts of it back.
 * The suite's checks name security objects (`_eform`, `_admin.fieldnote`, ...) and assert what a
 * role may do with them. When the two builds disagree about a privilege, a check passes on the
 * packaged install and fails in the devcontainer (or the reverse) with nothing to say why.
 *
 * TWO CONTRACTS
 *  1. secObjPrivilege. For every security object named in a scripts/**\/*-playwright-checks.js
 *     source or in scripts/lib/authz-read-routes.js, the (role -> privilege, priority) rows of
 *     every build are identical. The builds are replayed by a small interpreter of exactly the
 *     statement shapes the sources use; any other shape THROWS, so a new migration cannot slip
 *     past unread. Flyway migrations are applied in Flyway's version order, and every later one
 *     that changes secObjPrivilege is applied (today: on V1.0.6, common V1.0.9 and V1.0.46, and
 *     bc V1.0.6). The devcontainer replay follows populate_db.sh: development.sql, then the
 *     re-applied reference migrations, then the security migrations reapply_security_migrations.sh
 *     re-applies (the script itself is run, with a stand-in `mariadb`, so its own discovery picks
 *     them), then development_privileges.sql, which exists because the snapshot "replaces
 *     secObjPrivilege with its older demo snapshot". Beyond the named objects, the devcontainer's
 *     whole table must equal the Ontario seed, so a check written later cannot meet a drift.
 *  2. casemgmt_note_link. No link row of the additive artifact points at a tickler or a document
 *     the artifact does not contain (finding 143).
 *
 * KNOWN DIFFERENCES ARE PINNED EXACTLY, NOT BY OBJECT. A known-different object runs its
 * comparison as a `todo` (so CI stays green while the difference stands), and a SECOND, always-on
 * check fails if that object shows any difference beyond the pinned ones. New drift on an object
 * that is already known to differ is therefore still a failure, and when a difference is fixed the
 * todo simply starts passing.
 *
 * THE ADDITIVE ARTIFACT is built here, offline, with the shipped scripts/build-demo-additive.sh
 * (about half a second per province) into a temporary directory.
 */

const ROOT = path.resolve(__dirname, '..');
const MIGRATION_DIR = path.join(ROOT, 'database', 'mysql', 'migration');
const DEV_SQL = path.join(ROOT, '.devcontainer', 'db', 'scripts', 'development.sql');
const POPULATE_DB = path.join(ROOT, '.devcontainer', 'db', 'scripts', 'populate_db.sh');
const REAPPLY_SECURITY = path.join(ROOT, '.devcontainer', 'db', 'scripts', 'reapply_security_migrations.sh');
const SEED_DATA = path.join(ROOT, '.devcontainer', 'development', 'setup', 'seed_data.sh');
const BUILD_ADDITIVE = path.join(ROOT, 'scripts', 'build-demo-additive.sh');
const EXCLUDE_FILE = path.join(ROOT, 'scripts', 'demo-additive-exclude.txt');
const AUTHZ_READ_ROUTES = path.join(ROOT, 'scripts', 'lib', 'authz-read-routes.js');
const BASELINE_SCHEMA = path.join(MIGRATION_DIR, 'common', 'V1__baseline_schema.sql');

const PRIVILEGE_COLUMNS = ['roleUserGroup', 'objectName', 'privilege', 'priority', 'provider_no'];

// ---------------------------------------------------------------------------------------------
// SQL reading
// ---------------------------------------------------------------------------------------------

/** Index of the `;` that ends the statement starting at `from`, ignoring semicolons inside strings. */
function statementEnd(sql, from) {
  let quoted = false;
  for (let i = from; i < sql.length; i += 1) {
    const c = sql[i];
    if (quoted) {
      if (c === '\\') i += 1;
      else if (c === "'") { if (sql[i + 1] === "'") i += 1; else quoted = false; }
    } else if (c === "'") quoted = true;
    else if (c === ';') return i;
  }
  return sql.length;
}

/**
 * Reads the parenthesised value tuples starting at `index` (a list such as `(1,'a'),(2,'b')`).
 * Strings are unescaped (`''` and backslash escapes); numbers stay text; NULL becomes null.
 */
function readTuples(sql, index) {
  const rows = [];
  let i = index;
  for (;;) {
    while (i < sql.length && /[\s,]/.test(sql[i])) i += 1;
    if (sql[i] !== '(') break;
    i += 1;
    const row = [];
    let current = '';
    let quoted = false;
    let isString = false;
    const push = () => {
      const value = isString ? current : current.trim();
      row.push(!isString && value.toUpperCase() === 'NULL' ? null : value);
      current = '';
      isString = false;
    };
    for (; i < sql.length; i += 1) {
      const c = sql[i];
      if (quoted) {
        if (c === '\\') { i += 1; current += sql[i]; } else if (c === "'") {
          if (sql[i + 1] === "'") { current += "'"; i += 1; } else quoted = false;
        } else current += c;
      } else if (c === "'") { quoted = true; isString = true; current = ''; } else if (c === ',') push();
      else if (c === ')') { push(); i += 1; break; } else current += c;
    }
    rows.push(row);
  }
  return { rows, end: i };
}

function escapeRegExp(text) {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/**
 * Rows of every plain `INSERT [IGNORE] INTO <table> [(columns)] VALUES ...` in `sql`, as arrays
 * ordered by `defaultColumns` (the table's declared order, used when the statement lists none).
 */
function insertedRows(sql, table, defaultColumns) {
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- table comes from this repository's own demo dataset and goes through escapeRegExp
  const start = new RegExp(`(?:^|[;\\n])[ \\t]*INSERT(?:[ \\t]+IGNORE)?[ \\t]+INTO[ \\t]+\`?${escapeRegExp(table)}(?![A-Za-z0-9_$])\`?[ \\t]*`, 'g');
  const out = [];
  let match;
  while ((match = start.exec(sql))) {
    let i = match.index + match[0].length;
    let columns = defaultColumns;
    if (sql[i] === '(') {
      const close = sql.indexOf(')', i);
      columns = sql.slice(i + 1, close).split(',').map((name) => name.trim().replace(/`/g, ''));
      i = close + 1;
    }
    const values = /^\s*VALUES\s*/i.exec(sql.slice(i, i + 40));
    assert.ok(values, `cannot read INSERT INTO ${table}: expected VALUES near "${sql.slice(i, i + 60).replace(/\s+/g, ' ')}"`);
    for (const row of readTuples(sql, i + values[0].length).rows) {
      out.push(Object.fromEntries(defaultColumns.map((name) => [name, columns.includes(name) ? row[columns.indexOf(name)] : null])));
    }
  }
  return out;
}

// ---------------------------------------------------------------------------------------------
// A replay of the statements that change secRole (only what a grant needs: which roles exist)
// ---------------------------------------------------------------------------------------------

const ROLE_COLUMNS = ['role_no', 'role_name', 'description'];

/**
 * Applies to `roles` (a Map from the lower-cased role name to its stored spelling; role_name is
 * unique and case-insensitive) every statement in `sql` that writes secRole, in order. Shapes
 * understood: INSERT [IGNORE] INTO secRole [(cols)] VALUES ... and TRUNCATE [TABLE] secRole.
 * Any other write throws, so a build that renames or removes roles is never silently misread.
 */
function applyRoleStatements(roles, sql, label) {
  if (!/secRole/i.test(sql)) return;
  const start = /(?:^|[;\n])[ \t]*(INSERT(?:[ \t]+IGNORE)?[ \t]+INTO|REPLACE[ \t]+INTO|DELETE[ \t]+FROM|UPDATE|TRUNCATE(?:[ \t]+TABLE)?)[ \t]+`?secRole`?(?![A-Za-z0-9_$])`?/gi;
  let match;
  while ((match = start.exec(sql))) {
    const verb = match[1].replace(/\s+/g, ' ').toUpperCase();
    const where = `${label}: ${verb} secRole`;
    if (verb.startsWith('TRUNCATE')) { roles.clear(); continue; }
    assert.ok(verb.startsWith('INSERT'), `${where} is not a statement shape the role replay understands; extend applyRoleStatements`);
    let i = match.index + match[0].length;
    while (sql[i] === ' ' || sql[i] === '\t') i += 1;
    let columns = ROLE_COLUMNS;
    if (sql[i] === '(') {
      const close = sql.indexOf(')', i);
      columns = sql.slice(i + 1, close).split(',').map((name) => name.trim().replace(/`/g, ''));
      i = close + 1;
    }
    const values = /^\s*VALUES\s*/i.exec(sql.slice(i, i + 40));
    assert.ok(values && columns.includes('role_name'), `${where}: expected VALUES with role_name`);
    for (const row of readTuples(sql, i + values[0].length).rows) {
      const name = row[columns.indexOf('role_name')];
      if (/IGNORE/.test(verb) && roles.has(name.toLowerCase())) continue;
      assert.ok(!roles.has(name.toLowerCase()), `${where} inserts the duplicate role ${name}; the load would stop on it`);
      roles.set(name.toLowerCase(), name);
    }
  }
}

// ---------------------------------------------------------------------------------------------
// A replay of the statements that change secObjPrivilege
// ---------------------------------------------------------------------------------------------

/** The primary key (roleUserGroup, objectName); the column collation is case-insensitive. */
function privilegeKey(row) {
  return `${row.roleUserGroup}\u0000${row.objectName}`.toLowerCase();
}

function sameText(a, b) {
  return String(a).toLowerCase() === String(b).toLowerCase();
}

/** `col = 'lit' AND col = 'lit'` -> [[col, lit]]; anything else throws (the replay models no other predicate). */
function equalityConditions(text, label) {
  return text.trim().split(/\s+AND\s+/i).map((condition) => {
    const parts = /^`?(\w+)`?\s*=\s*'((?:[^']|'')*)'$/.exec(condition.trim());
    assert.ok(parts, `${label}: the replay of secObjPrivilege does not understand the predicate "${condition.trim()}"`);
    return [parts[1], parts[2].replace(/''/g, "'")];
  });
}

/**
 * Applies to `table` (a Map keyed by privilegeKey) every statement in `sql` that writes
 * secObjPrivilege. Returns the number of statements applied. Shapes understood:
 *   INSERT [IGNORE] INTO secObjPrivilege [(cols)] VALUES (...),... [ON DUPLICATE KEY UPDATE c = VALUES(c), ...]
 *   INSERT [IGNORE] INTO secObjPrivilege (cols) SELECT <literals> WHERE NOT EXISTS (SELECT 1 FROM secObjPrivilege WHERE ...)
 *   INSERT [IGNORE] INTO secObjPrivilege (roleUserGroup, cols) SELECT role_name, <literals> FROM secRole
 *     WHERE role_name = 'x' AND NOT EXISTS (SELECT 1 FROM secObjPrivilege WHERE ...)
 *     (a grant only where the build has role x, spelled as the build spells it; needs `roles`, the
 *     build's roles as applyRoleStatements keeps them)
 *   DELETE FROM secObjPrivilege [WHERE col = 'x' AND ...]      TRUNCATE [TABLE] secObjPrivilege
 * UPDATE, REPLACE and any other form throw, so a migration that uses one is never silently ignored.
 */
function applyPrivilegeStatements(table, sql, label, roles = null) {
  if (!/secObjPrivilege/i.test(sql)) return 0;
  const start = /(?:^|[;\n])[ \t]*(INSERT(?:[ \t]+IGNORE)?[ \t]+INTO|REPLACE[ \t]+INTO|DELETE[ \t]+FROM|UPDATE|TRUNCATE(?:[ \t]+TABLE)?)[ \t]+`?secObjPrivilege`?(?![A-Za-z0-9_$])`?/gi;
  let applied = 0;
  let match;
  while ((match = start.exec(sql))) {
    const verb = match[1].replace(/\s+/g, ' ').toUpperCase();
    const from = match.index + match[0].length;
    const body = sql.slice(from, statementEnd(sql, from));
    const where = `${label}: ${verb} secObjPrivilege`;
    applied += 1;
    if (verb.startsWith('TRUNCATE')) { table.clear(); continue; }
    if (verb.startsWith('DELETE')) {
      const predicate = /^\s*WHERE\s+([\s\S]+)$/i.exec(body);
      const conditions = predicate ? equalityConditions(predicate[1], where) : [];
      for (const [key, row] of [...table]) {
        if (conditions.every(([column, value]) => sameText(row[column], value))) table.delete(key);
      }
      continue;
    }
    assert.ok(verb.startsWith('INSERT'), `${where} is not a statement shape the replay understands; extend applyPrivilegeStatements`);
    let rest = body;
    let columns = PRIVILEGE_COLUMNS;
    const listed = /^\s*\(([^)]*)\)/.exec(rest);
    if (listed) {
      columns = listed[1].split(',').map((name) => name.trim().replace(/`/g, ''));
      rest = rest.slice(listed[0].length);
    }
    let rows;
    let guard = null;
    let authority = null;
    const values = /^\s*VALUES\s*/i.exec(rest);
    if (values) {
      const read = readTuples(rest, values[0].length);
      rows = read.rows;
      rest = rest.slice(read.end);
    } else {
      const prerequisite = /^\s*SELECT\s+([\s\S]*?)\s+WHERE\s+EXISTS\s*\(\s*SELECT\s+1\s+FROM\s+`?secObjPrivilege`?\s+WHERE\s+([\s\S]*?)\)\s+AND\s+NOT\s+EXISTS\s*\(\s*SELECT\s+1\s+FROM\s+`?secObjPrivilege`?\s+WHERE\s+([\s\S]*?)\)\s*$/i.exec(rest);
      if (prerequisite) {
        const conditions = /^([\s\S]+?)\s+AND\s+`?privilege`?\s+IN\s*(\([^()]*\))\s*$/i.exec(prerequisite[2]);
        assert.ok(conditions, `${where}: the prerequisite predicate is not understood`);
        const alternatives = readTuples(conditions[2], 0).rows;
        assert.ok(alternatives.length === 1 && [
          ['x', 'w'], ['x', 'w', '|x|', '|w|'],
        ].some((known) => JSON.stringify(known) === JSON.stringify(alternatives[0])),
        `${where}: the prerequisite privilege alternatives are not understood`);
        authority = {conditions: equalityConditions(conditions[1], where), privileges: alternatives[0]};
        rest = `SELECT ${prerequisite[1]} WHERE NOT EXISTS (SELECT 1 FROM secObjPrivilege WHERE ${prerequisite[3]})`;
      }
      const fromRole = /^\s*SELECT\s+`?role_name`?\s*,\s*([\s\S]*?)\s+FROM\s+`?secRole`?\s+WHERE\s+`?role_name`?\s*=\s*'((?:[^']|'')*)'\s+AND\s+NOT\s+EXISTS\s*\(\s*SELECT\s+1\s+FROM\s+`?secObjPrivilege`?\s+WHERE\s+([\s\S]*?)\s*\)\s*$/i.exec(rest);
      if (fromRole) {
        assert.ok(roles, `${where} grants to a role read from secRole, but the replay was not given this build's roles`);
        assert.equal(columns[0], 'roleUserGroup', `${where}: role_name must fill roleUserGroup, the first listed column`);
        const role = fromRole[2].replace(/''/g, "'");
        const stored = roles.get(role.toLowerCase());
        rows = stored === undefined ? [] : readTuples(`(${fromRole[1]})`, 0).rows.map((values) => [stored, ...values]);
        guard = equalityConditions(fromRole[3], where);
        rest = '';
      }
      const select = fromRole ? null : /^\s*SELECT\s+([\s\S]*?)\s+WHERE\s+NOT\s+EXISTS\s*\(\s*SELECT\s+1\s+FROM\s+`?secObjPrivilege`?\s+WHERE\s+([\s\S]*?)\s*\)\s*$/i.exec(rest);
      if (!fromRole) {
        assert.ok(select, `${where} is not a statement shape the replay understands (near "${rest.trim().slice(0, 80).replace(/\s+/g, ' ')}")`);
        rows = readTuples(`(${select[1]})`, 0).rows;
        guard = equalityConditions(select[2], where);
        rest = '';
      }
    }
    let duplicateUpdate = null;
    if (rest.trim() !== '') {
      const clause = /^\s*ON\s+DUPLICATE\s+KEY\s+UPDATE\s+([\s\S]+)$/i.exec(rest);
      assert.ok(clause, `${where}: trailing clause "${rest.trim().slice(0, 60)}" is not understood`);
      duplicateUpdate = clause[1].split(',').map((assignment) => {
        const parts = /^\s*`?(\w+)`?\s*=\s*VALUES\(\s*`?(\w+)`?\s*\)\s*$/.exec(assignment);
        assert.ok(parts && parts[1] === parts[2], `${where}: ON DUPLICATE KEY UPDATE "${assignment.trim()}" is not col = VALUES(col)`);
        return parts[1];
      });
    }
    for (const values of rows) {
      const row = Object.fromEntries(PRIVILEGE_COLUMNS.map((name) => [name, columns.includes(name) ? values[columns.indexOf(name)] : null]));
      const key = privilegeKey(row);
      if (authority && ![...table.values()].some((existing) => authority.conditions.every(([column, value]) => sameText(existing[column], value))
          && authority.privileges.some((value) => sameText(existing.privilege, value)))) continue;
      if (guard && [...table.values()].some((existing) => guard.every(([column, value]) => sameText(existing[column], value)))) continue;
      if (table.has(key)) {
        if (/IGNORE/.test(verb)) continue;
        if (duplicateUpdate) { for (const column of duplicateUpdate) table.get(key)[column] = row[column]; continue; }
        assert.fail(`${where} inserts the duplicate key ${row.roleUserGroup}/${row.objectName}; the load would stop on it`);
      }
      table.set(key, row);
    }
  }
  return applied;
}

/** [role -> "privilege/priority"] for one object in one replayed table. */
function objectPrivileges(table, objectName) {
  const out = new Map();
  for (const row of table.values()) {
    if (sameText(row.objectName, objectName)) out.set(row.roleUserGroup, `${row.privilege}/${row.priority}`);
  }
  return out;
}

// ---------------------------------------------------------------------------------------------
// The builds
// ---------------------------------------------------------------------------------------------

/** Flyway's order: numeric, component by component (V1 < V1.0.1 < ... < V1.0.23 < V1.0.23.1 < V1.0.24). */
function versionOf(fileName) {
  return /^V(\d+(?:\.\d+)*)__/.exec(fileName)[1].split('.').map(Number);
}

function compareVersions(a, b) {
  for (let i = 0; i < Math.max(a.length, b.length); i += 1) {
    const difference = (a[i] || 0) - (b[i] || 0);
    if (difference !== 0) return difference;
  }
  return 0;
}

/** The migrations a province installs, in the order Flyway applies them. */
function flywayMigrations(province) {
  const files = [];
  for (const location of ['common', province]) {
    for (const name of fs.readdirSync(path.join(MIGRATION_DIR, location))) {
      if (/^V\d+(?:\.\d+)*__.*\.sql$/.test(name)) files.push({ name, file: path.join(MIGRATION_DIR, location, name) });
    }
  }
  return files.sort((a, b) => compareVersions(versionOf(a.name), versionOf(b.name)));
}

function flywayState(province) {
  const table = new Map();
  const roles = new Map();
  const applied = [];
  for (const { name, file } of flywayMigrations(province)) {
    const sql = fs.readFileSync(file, 'utf8');
    applyRoleStatements(roles, sql, `${province}/${name}`);
    if (applyPrivilegeStatements(table, sql, `${province}/${name}`, roles) > 0) applied.push(name);
  }
  return { table, roles, applied };
}

let reapplied = null;

/**
 * The migrations reapply_security_migrations.sh feeds to `mariadb`, in its order. The script is
 * run, not re-implemented: a stand-in `mariadb` first on PATH saves each stdin it receives, and
 * each saved stream is matched to the migration the script names before feeding it, so the
 * script's own discovery and ordering decide the list.
 */
function reappliedSecurityMigrations() {
  if (reapplied) return reapplied;
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-reapply-security-'));
  try {
    const bin = path.join(dir, 'bin');
    const captured = path.join(dir, 'captured');
    fs.mkdirSync(bin);
    fs.mkdirSync(captured);
    fs.writeFileSync(path.join(bin, 'mariadb'),
      '#!/bin/sh\nn=$(ls "$CAPTURE_DIR" | wc -l)\ncat > "$CAPTURE_DIR/$(printf %05d $((n))).sql"\n', { mode: 0o755 });
    const stdout = execFileSync('sh', [REAPPLY_SECURITY, MIGRATION_DIR, 'carlos'], {
      encoding: 'utf8',
      timeout: 60000,
      env: { ...process.env, PATH: `${bin}${path.delimiter}${process.env.PATH}`, CAPTURE_DIR: captured },
    });
    const names = [...stdout.matchAll(/^\s*re-applying (\S+\.sql)\s*$/gm)].map((m) => m[1]);
    const streams = fs.readdirSync(captured).sort();
    assert.equal(streams.length, names.length,
      `reapply_security_migrations.sh fed mariadb ${streams.length} stream(s) but named ${names.length}: ${names.join(', ')}`);
    reapplied = names.map((name, i) => {
      const candidates = ['common', 'on'].map((location) => path.join(MIGRATION_DIR, location, name)).filter((file) => fs.existsSync(file));
      assert.equal(candidates.length, 1, `reapply_security_migrations.sh named ${name}, found in ${candidates.length} of common/ and on/`);
      assert.equal(fs.readFileSync(path.join(captured, streams[i]), 'utf8'), fs.readFileSync(candidates[0], 'utf8'),
        `reapply_security_migrations.sh fed mariadb something other than ${name}`);
      return candidates[0];
    });
    return reapplied;
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
}

/**
 * The files populate_db.sh loads into the `carlos` database from development.sql onward, in
 * order: the snapshot, the re-applied reference migrations, the re-applied security migrations,
 * and every later seed script.
 */
/**
 * Where each /scripts/<name> file of the database image comes from in this checkout, read from
 * the image's own COPY lines, so a script copied from elsewhere in the tree (the Query by Example
 * grant list ships from src/main/resources) is read from its real source.
 */
function imageScriptSources() {
  const dockerfile = fs.readFileSync(path.join(ROOT, '.devcontainer', 'db', 'Dockerfile'), 'utf8');
  const sources = new Map();
  for (const m of dockerfile.matchAll(/^COPY \.\/(\S+) \/scripts\/(\S+)\s*$/gm)) sources.set(m[2], path.join(ROOT, m[1]));
  return sources;
}

function devcontainerLoads() {
  const script = fs.readFileSync(POPULATE_DB, 'utf8');
  const sources = imageScriptSources();
  const found = [];
  for (const m of script.matchAll(/^\$SQL carlos < \/scripts\/(\S+\.sql)\s*$/gm)) {
    found.push({ at: m.index, file: sources.get(m[1]) || path.join(ROOT, '.devcontainer', 'db', 'scripts', m[1]) });
  }
  for (const m of script.matchAll(/^\$SQL carlos < \/database\/mysql\/updates\/(\S+\.sql)\s*$/gm)) {
    found.push({ at: m.index, file: path.join(ROOT, 'database', 'mysql', 'updates', m[1]) });
  }
  const refs = /for REF_MIGRATION in([\s\S]*?);\s*do\b/.exec(script);
  assert.ok(refs, 'populate_db.sh no longer has the REF_MIGRATION loop; update devcontainerLoads()');
  for (const m of refs[1].matchAll(/"\$\{MIG\}\/([^"]+\.sql)"/g)) {
    found.push({ at: refs.index + m.index, file: path.join(MIGRATION_DIR, m[1]) });
  }
  const security = /^sh \/scripts\/reapply_security_migrations\.sh "\$\{MIG\}" carlos\b/m.exec(script);
  assert.ok(security, 'populate_db.sh no longer runs reapply_security_migrations.sh "${MIG}" carlos; update devcontainerLoads()');
  // One position for the whole batch: the sort below is stable, so the script's order holds.
  for (const file of reappliedSecurityMigrations()) found.push({ at: security.index, file });
  found.sort((a, b) => a.at - b.at);
  const first = found.findIndex((entry) => entry.file === DEV_SQL);
  assert.ok(first >= 0, 'populate_db.sh no longer loads development.sql; update devcontainerLoads()');
  return found.slice(first).map((entry) => entry.file);
}

function devcontainerState(flywayOn, flywayRoles = flywayState('on').roles) {
  const table = new Map([...flywayOn].map(([key, row]) => [key, { ...row }]));
  const roles = new Map(flywayRoles);
  const applied = [];
  for (const file of devcontainerLoads()) {
    const sql = fs.readFileSync(file, 'utf8');
    applyRoleStatements(roles, sql, path.basename(file));
    if (applyPrivilegeStatements(table, sql, path.basename(file), roles) > 0) applied.push(path.relative(ROOT, file));
  }
  return { table, roles, applied };
}

// ---- the additive artifact ------------------------------------------------------------------

const BASH_AVAILABLE = spawnSync('bash', ['--version'], { stdio: 'ignore' }).status === 0;
// The devcontainer replay runs reapply_security_migrations.sh under sh.
const SH_AVAILABLE = spawnSync('sh', ['-c', 'exit 0'], { stdio: 'ignore' }).status === 0;
let scratch = null;
const artifacts = {};

function additiveArtifact(province) {
  if (!artifacts[province]) {
    scratch = scratch || fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-demo-contract-'));
    const out = path.join(scratch, `demo-${province}.sql`);
    execFileSync('bash', [BUILD_ADDITIVE, DEV_SQL, province, out], { stdio: 'pipe', timeout: 120000 });
    artifacts[province] = fs.readFileSync(out, 'utf8');
  }
  return artifacts[province];
}

after(() => {
  if (scratch) fs.rmSync(scratch, { recursive: true, force: true });
});

function debDemoState(flyway, province) {
  const table = new Map([...flyway].map(([key, row]) => [key, { ...row }]));
  const statements = applyPrivilegeStatements(table, additiveArtifact(province), `additive artifact (${province})`);
  return { table, statements };
}

// ---- which security objects the suite names -------------------------------------------------

function* walk(dir) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) { if (entry.name !== 'node_modules') yield* walk(full); } else yield full;
  }
}

function suiteSources() {
  const checks = [...walk(path.join(ROOT, 'scripts'))].filter((file) => file.endsWith('-playwright-checks.js'));
  return [...checks, AUTHZ_READ_ROUTES].sort();
}

/**
 * Security objects named anywhere in `sources`: every `_name` / `_name.part` token that is the
 * objectName of some secObjPrivilege row (so `_blank`, `_month` and the like are not objects).
 * Returns Map objectName -> number of source files naming it.
 */
function namedObjects(sources, knownObjects) {
  const known = new Set([...knownObjects]);
  const counts = new Map();
  for (const file of sources) {
    const seen = new Set();
    for (const token of fs.readFileSync(file, 'utf8').matchAll(/(?<![A-Za-z0-9_$.])_[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)*/g)) {
      if (known.has(token[0])) seen.add(token[0]);
    }
    for (const name of seen) counts.set(name, (counts.get(name) || 0) + 1);
  }
  return counts;
}

// ---------------------------------------------------------------------------------------------
// Differences between the builds, and the ones already known
// ---------------------------------------------------------------------------------------------

const LEGS = ['flyway-bc', 'devcontainer', 'deb-demo-on', 'deb-demo-bc'];

/** Differences of one object against the Ontario Flyway baseline, as stable text such as `devcontainer|doctor|w/0->x/0`. */
function differences(states, objectName) {
  const reference = objectPrivileges(states['flyway-on'], objectName);
  const out = [];
  for (const leg of LEGS) {
    const actual = objectPrivileges(states[leg], objectName);
    for (const role of new Set([...reference.keys(), ...actual.keys()])) {
      const expected = reference.get(role) || 'absent';
      const observed = actual.get(role) || 'absent';
      if (expected !== observed) out.push(`${leg}|${role}|${expected}->${observed}`);
    }
  }
  return out.sort();
}

/**
 * Differences that exist today and are waiting on a decision. Keyed by object; `diffs` is the exact set pinned (anything
 * beyond it fails), `reason` is the todo text. Empty since finding 193 (#4566) was fixed; an entry looks like
 *   _eform: { reason: 'finding 193: ...', diffs: ['devcontainer|doctor|w/0->x/0'] },
 */
const OPEN_DIFFERENCES = {};

/**
 * Objects compared although no check names them: finding 193 found the devcontainer granting doctor both Episodes objects
 * where the seeds deny them, and this keeps them aligned.
 */
const PINNED_EXTRAS = ['_newCasemgmt.episode', '_episode'];

// ---------------------------------------------------------------------------------------------
// Tests: replay machinery
// ---------------------------------------------------------------------------------------------

test('shouldReplayEachStatementShape_whenBuildingPrivilegeState', () => {
  const replay = (sql, seed = []) => {
    const table = new Map(seed.map((row) => [privilegeKey(row), row]));
    applyPrivilegeStatements(table, sql, 'fixture');
    return [...table.values()].map((row) => `${row.roleUserGroup}/${row.objectName}=${row.privilege}`).sort();
  };
  const row = (roleUserGroup, objectName, privilege) => ({ roleUserGroup, objectName, privilege, priority: '0', provider_no: null });
  assert.deepEqual(replay("INSERT INTO secObjPrivilege VALUES ('a','_x','r',0,'1'),('b','_y','it''s;ok',0,NULL);"), ['a/_x=r', "b/_y=it's;ok"]);
  assert.deepEqual(replay("INSERT IGNORE INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no) VALUES ('a','_x','o',0,'1');",
    [row('a', '_x', 'x')]), ['a/_x=x']);
  assert.deepEqual(replay("INSERT INTO `secObjPrivilege` (`roleUserGroup`,`objectName`,`privilege`) VALUES ('a','_x','w') ON DUPLICATE KEY UPDATE `privilege` = VALUES(`privilege`);",
    [row('a', '_x', 'x')]), ['a/_x=w']);
  assert.deepEqual(replay("INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no) SELECT 'a', '_x', 'x', 0, NULL WHERE NOT EXISTS (SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'a' AND objectName = '_x');",
    [row('a', '_x', 'r')]), ['a/_x=r']);
  assert.deepEqual(replay("DELETE FROM `secObjPrivilege` WHERE `roleUserGroup` = 'a' AND `objectName` = '_x';", [row('a', '_x', 'r'), row('a', '_y', 'r')]), ['a/_y=r']);
  assert.deepEqual(replay('TRUNCATE TABLE `secObjPrivilege`;', [row('a', '_x', 'r')]), []);
  // The case-insensitive primary key: a differently cased role is the same row.
  assert.deepEqual(replay("INSERT IGNORE INTO secObjPrivilege VALUES ('Doctor','_x','o',0,NULL);", [row('doctor', '_x', 'r')]), ['doctor/_x=r']);
  // Text that merely mentions the table is not a statement.
  assert.deepEqual(replay("-- INSERT INTO secObjPrivilege VALUES ('a','_x','r',0,NULL);\nINSERT INTO recyclebin VALUES (1,'secObjPrivilege');"), []);
  // A grant read from secRole: only where the build has the role, spelled as the build spells it, and never over a row of its own.
  const roles = new Map();
  applyRoleStatements(roles, "TRUNCATE TABLE `secRole`;\nINSERT INTO `secRole` VALUES (1,'Nurse','nurse'),(2,'doctor','doctor');\nINSERT IGNORE INTO secRole (role_no, role_name) VALUES (3,'DOCTOR');", 'fixture');
  assert.deepEqual([...roles.values()], ['Nurse', 'doctor']);
  const fromRole = (role, objectName) => `INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no) SELECT role_name, '${objectName}', 'r', 0, NULL FROM secRole WHERE role_name = '${role}' AND NOT EXISTS (SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = '${role}' AND objectName = '${objectName}');`;
  const replayRoles = (sql, seed = []) => {
    const table = new Map(seed.map((entry) => [privilegeKey(entry), entry]));
    applyPrivilegeStatements(table, sql, 'fixture', roles);
    return [...table.values()].map((entry) => `${entry.roleUserGroup}/${entry.objectName}=${entry.privilege}`).sort();
  };
  assert.deepEqual(replayRoles(fromRole('nurse', '_x')), ['Nurse/_x=r']);
  assert.deepEqual(replayRoles(fromRole('RN', '_x')), []);
  assert.deepEqual(replayRoles(fromRole('nurse', '_x'), [row('Nurse', '_x', 'x')]), ['Nurse/_x=x']);
  assert.deepEqual(replayRoles(fromRole('nurse', '_x'), [row('Nurse', '_y', 'x')]), ['Nurse/_x=r', 'Nurse/_y=x']);
});

test('shouldRefuseToReplay_whenAStatementShapeIsNotUnderstood', () => {
  const replay = (sql) => applyPrivilegeStatements(new Map(), sql, 'fixture');
  assert.throws(() => replay("UPDATE secObjPrivilege SET privilege='r' WHERE objectName='_x';"), /not a statement shape the replay understands/);
  assert.throws(() => replay("REPLACE INTO secObjPrivilege VALUES ('a','_x','r',0,NULL);"), /not a statement shape the replay understands/);
  assert.throws(() => replay("INSERT INTO secObjPrivilege SELECT roleUserGroup, objectName, 'r', 0, NULL FROM secObjPrivilege;"), /not a statement shape the replay understands/);
  assert.throws(() => replay("DELETE FROM secObjPrivilege WHERE objectName IN ('_x','_y');"), /does not understand the predicate/);
  assert.throws(() => replay("INSERT INTO secObjPrivilege VALUES ('a','_x','r',0,NULL),('a','_x','w',0,NULL);"), /duplicate key/);
  assert.throws(() => replay("INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no) SELECT role_name, '_x', 'r', 0, NULL FROM secRole WHERE role_name = 'a' AND NOT EXISTS (SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'a' AND objectName = '_x');"),
    /was not given this build's roles/);
  assert.throws(() => applyPrivilegeStatements(new Map(), "INSERT INTO secObjPrivilege (objectName, roleUserGroup, privilege) SELECT role_name, '_x', 'r' FROM secRole WHERE role_name = 'a' AND NOT EXISTS (SELECT 1 FROM secObjPrivilege WHERE roleUserGroup = 'a' AND objectName = '_x');", 'fixture', new Map([['a', 'a']])),
    /must fill roleUserGroup/);
  assert.throws(() => replay("INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege) SELECT role_name, '_x', 'r' FROM secRole WHERE role_name IN ('a','b');"), /not a statement shape the replay understands/);
  for (const write of ["UPDATE secRole SET role_name = 'b' WHERE role_name = 'a';", "DELETE FROM secRole WHERE role_name = 'a';", "REPLACE INTO secRole VALUES (1,'a','a');"]) {
    assert.throws(() => applyRoleStatements(new Map(), write, 'fixture'), /role replay understands/);
  }
  assert.throws(() => applyRoleStatements(new Map([['a', 'a']]), "INSERT INTO secRole VALUES (2,'A','a');", 'fixture'), /duplicate role/);
});

test('shouldReplayTheNurseHistoryGrant_forEachNurseRoleTheBuildHas', () => {
  const sql = fs.readFileSync(path.join(MIGRATION_DIR, 'common', 'V1.0.59.71__nurses_read_chart_history_sections.sql'), 'utf8');
  const objects = ['_newCasemgmt.otherMeds', '_newCasemgmt.riskFactors', '_newCasemgmt.familyHistory', '_newCasemgmt.medicalHistory'];
  const nurseRoles = ['nurse', 'RN', 'RPN', 'Nurse Manager'];
  const grants = (table) => [...table.values()].filter((entry) => objects.includes(entry.objectName) && entry.privilege === 'r'
    && nurseRoles.some((role) => sameText(role, entry.roleUserGroup))).map((entry) => `${entry.roleUserGroup}/${entry.objectName}`).sort();
  for (const province of ['on', 'bc']) {
    const flyway = flywayState(province);
    assert.ok(flyway.applied.includes('V1.0.59.71__nurses_read_chart_history_sections.sql'), `${province} replays V1.0.59.71`);
    assert.equal(grants(flyway.table).length, 16, `${province}: four nurse roles x four sections`);
    for (const objectName of objects) {
      assert.deepEqual([...objectPrivileges(flyway.table, objectName).keys()].filter((role) => !['doctor', 'admin'].includes(role)).sort(),
        [...nurseRoles].sort(), `${province}: ${objectName} is granted to the nurse roles and to no other new role`);
    }
  }
  // A clinic's own decision stands, a deleted role gets nothing, and a second run changes nothing.
  const roles = new Map([['nurse', 'Nurse'], ['rn', 'RN']]);
  const denial = {roleUserGroup: 'RN', objectName: '_newCasemgmt.otherMeds', privilege: 'x', priority: '0', provider_no: null};
  const table = new Map([[privilegeKey(denial), denial]]);
  assert.equal(applyPrivilegeStatements(table, sql, 'clinic', roles), 16);
  applyPrivilegeStatements(table, sql, 'clinic again', roles);
  assert.deepEqual([...table.values()].map((entry) => `${entry.roleUserGroup}/${entry.objectName}=${entry.privilege}`).sort(), [
    'Nurse/_newCasemgmt.familyHistory=r', 'Nurse/_newCasemgmt.medicalHistory=r', 'Nurse/_newCasemgmt.otherMeds=r', 'Nurse/_newCasemgmt.riskFactors=r',
    'RN/_newCasemgmt.familyHistory=r', 'RN/_newCasemgmt.medicalHistory=r', 'RN/_newCasemgmt.otherMeds=x', 'RN/_newCasemgmt.riskFactors=r',
  ]);
});

test('shouldReplayTheActualIndependentImportSeed_withoutOverwritingExplicitDecisions', () => {
  const sql = fs.readFileSync(path.join(MIGRATION_DIR, 'common', 'V1.0.59.43__seed_admin_cds_import_permission.sql'), 'utf8');
  const row = (roleUserGroup, objectName, privilege) => ({roleUserGroup, objectName, privilege, priority: '17', provider_no: '999998'});
  for (const privilege of ['x', 'w', '|x|', '|w|', 'r', '|r|', 'o', '|o|']) {
    const admin = row('admin', '_admin', privilege);
    const table = new Map([[privilegeKey(admin), admin]]);
    applyPrivilegeStatements(table, sql, 'actual import seed');
    applyPrivilegeStatements(table, sql, 'idempotent import seed');
    const grants = [...table.values()].filter((entry) => entry.objectName === '_cds_import');
    assert.equal(grants.length, ['x', 'w', '|x|', '|w|'].includes(privilege) ? 1 : 0);
    if (grants.length) assert.equal(grants[0].privilege, '|x|');
    assert.deepEqual(table.get(privilegeKey(admin)), admin);
    const explicit = row('admin', '_cds_import', privilege);
    const preserved = new Map([[privilegeKey(admin), {...admin, privilege: 'x'}], [privilegeKey(explicit), explicit]]);
    applyPrivilegeStatements(preserved, sql, 'existing import decision');
    assert.deepEqual(preserved.get(privilegeKey(explicit)), explicit);
  }
  const doctor = row('doctor', '_admin', 'x');
  const otherRole = new Map([[privilegeKey(doctor), doctor]]);
  applyPrivilegeStatements(otherRole, sql, 'different role');
  assert.equal(otherRole.size, 1);
  assert.throws(() => applyPrivilegeStatements(new Map(), sql.replace("IN ('x','w','|x|','|w|')", "IN ('x','w','r')"), 'unknown predicate'), /not understood/);
});

test('shouldApplyEveryPrivilegeMigration_inFlywayVersionOrder', () => {
  assert.ok(compareVersions(versionOf('V1.0.23.1__x.sql'), versionOf('V1.0.23__x.sql')) > 0);
  assert.ok(compareVersions(versionOf('V1.0.23.1__x.sql'), versionOf('V1.0.24__x.sql')) < 0);
  assert.ok(compareVersions(versionOf('V1.0.9__x.sql'), versionOf('V1.0.10__x.sql')) < 0);
  assert.ok(compareVersions(versionOf('V1__x.sql'), versionOf('V1.0.1__x.sql')) < 0);
  const on = flywayState('on');
  const bc = flywayState('bc');
  // The migrations that change secObjPrivilege today; a new one appearing here is applied automatically.
  for (const name of ['V1.0.2__on_data.sql', 'V1.0.6__restore_reporting_privilege.sql', 'V1.0.9__remove_carlosdoc_schedule_group_denial.sql', 'V1.0.46__field_note_report_privilege.sql']) {
    assert.ok(on.applied.includes(name), `${name} should be replayed for the Ontario install; replayed: ${on.applied.join(', ')}`);
  }
  for (const name of ['V1.0.2__bc_data.sql', 'V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql', 'V1.0.9__remove_carlosdoc_schedule_group_denial.sql']) {
    assert.ok(bc.applied.includes(name), `${name} should be replayed for the BC install; replayed: ${bc.applied.join(', ')}`);
  }
  assert.ok(on.table.size > 400 && bc.table.size > 400, `Flyway seeds should hold 400+ privilege rows (on ${on.table.size}, bc ${bc.table.size})`);
  assert.equal(objectPrivileges(on.table, '_admin.fieldnote').get('admin'), 'x/0', 'V1.0.46 grants admin _admin.fieldnote');
  assert.equal(objectPrivileges(on.table, '_admin.schedule.groupCreate').get('999998'), undefined, 'V1.0.9 removes the carlosdoc denial');
});

test('shouldReplayDevcontainerLoad_inPopulateDbOrder', { skip: !SH_AVAILABLE && 'sh is not available' }, () => {
  const loads = devcontainerLoads().map((file) => path.relative(ROOT, file));
  assert.equal(loads[0], path.join('.devcontainer', 'db', 'scripts', 'development.sql'));
  const restore = loads.indexOf(path.join('.devcontainer', 'db', 'scripts', 'development_privileges.sql'));
  assert.ok(restore > 0, `populate_db.sh must load development_privileges.sql after the snapshot; loads: ${loads.join(', ')}`);
  const flyway = flywayState('on');
  const dev = devcontainerState(flyway.table);
  assert.ok(dev.applied[0].endsWith('development.sql') && dev.applied.some((file) => file.endsWith('development_privileges.sql')), `replayed: ${dev.applied.join(', ')}`);
  assert.equal(objectPrivileges(dev.table, '_admin.schedule').get('admin'), 'x/0', 'development_privileges.sql restores the admin schedule privilege');
  assert.equal(objectPrivileges(dev.table, '_admin.traceability').size, 0, 'development_privileges.sql removes _admin.traceability');
  // The security migrations come back after the snapshot and before the privilege restore (issue #4369).
  const reapply = loads.indexOf(path.join('database', 'mysql', 'migration', 'common', 'V1.0.46__field_note_report_privilege.sql'));
  assert.ok(reapply > 0 && reapply < restore, `V1.0.46 must be re-applied after the snapshot and before the restore; loads: ${loads.join(', ')}`);
  assert.ok(dev.applied.includes(path.join('database', 'mysql', 'migration', 'common', 'V1.0.46__field_note_report_privilege.sql')), `replayed: ${dev.applied.join(', ')}`);
  assert.equal(objectPrivileges(dev.table, '_admin.fieldnote').get('admin'), 'x/0', 'the re-applied V1.0.46 restores admin _admin.fieldnote');
  // Finding 193 (#4566): the doctor rows the snapshot carried differently from the seeds.
  for (const [objectName, expected] of [['_eform', 'w/0'], ['_admin.flowsheet', 'r/0'], ['_episode', 'o/0'], ['_newCasemgmt.episode', 'o/0']]) {
    assert.equal(objectPrivileges(dev.table, objectName).get('doctor'), expected, `development_privileges.sql gives doctor ${objectName} ${expected}`);
  }
});

test('shouldRepairExistingVolumes_whenSeedDataRuns', () => {
  // An existing devcontainer volume never re-runs populate_db.sh; seed_data.sh is what brings it the repairs above.
  const seed = fs.readFileSync(SEED_DATA, 'utf8');
  const reapply = seed.search(/^sh \/workspace\/\.devcontainer\/db\/scripts\/reapply_security_migrations\.sh\b/m);
  const restore = seed.search(/<\s*\/workspace\/\.devcontainer\/db\/scripts\/development_privileges\.sql\s*$/m);
  assert.ok(reapply >= 0, 'seed_data.sh no longer re-applies the security migrations on an existing volume');
  assert.ok(restore > reapply, 'seed_data.sh must run development_privileges.sql after reapply_security_migrations.sh');
});

test('shouldNameSecurityObjects_fromPlaywrightSourcesAndRouteTable', () => {
  const flyway = flywayState('on');
  const known = new Set([...flyway.table.values()].map((row) => row.objectName));
  const sources = suiteSources();
  assert.ok(sources.length > 100, `expected 100+ sources, found ${sources.length}`);
  assert.ok(sources.includes(AUTHZ_READ_ROUTES));
  const named = namedObjects(sources, known);
  for (const name of ['_eChart', '_demographic', '_eform', '_admin.fieldnote', '_admin.flowsheet', '_edoc', '_rx']) {
    assert.ok(named.has(name), `${name} is named in the suite but was not found`);
  }
  for (const notAnObject of ['_blank', '_self', '_all', '_status']) {
    assert.ok(!named.has(notAnObject), `${notAnObject} is not a security object`);
  }
  assert.ok(named.size >= 25, `expected 25+ named security objects, found ${named.size}`);
});

// ---------------------------------------------------------------------------------------------
// Tests: contract 1, secObjPrivilege
// ---------------------------------------------------------------------------------------------

test('shouldExcludeSecurityTables_fromTheAdditiveArtifact', { skip: !BASH_AVAILABLE && 'bash is not available' }, () => {
  const excluded = new Set(fs.readFileSync(EXCLUDE_FILE, 'utf8').split('\n').map((line) => line.trim()).filter((line) => line && !line.startsWith('#')));
  for (const table of ['secObjPrivilege', 'secObjectName', 'secPrivilege', 'secRole', 'secUserRole', 'security']) {
    assert.ok(excluded.has(table), `${table} must stay on demo-additive-exclude.txt: the demo load must not add privileges to a Flyway install`);
  }
  for (const province of ['on', 'bc']) {
    const sql = additiveArtifact(province);
    assert.ok(sql.length > 1000000, `the ${province} additive artifact should be substantial, got ${sql.length} bytes`);
    const state = debDemoState(new Map(), province);
    assert.equal(state.statements, 0, `the ${province} additive artifact carries ${state.statements} secObjPrivilege statement(s); `
      + 'they would add privileges the Flyway seed does not grant');
    assert.ok(!/INSERT\s+(IGNORE\s+)?INTO\s+`?(secObjectName|secRole|secUserRole|secPrivilege)`?[\s(]/i.test(sql), 'the artifact must not touch the other security tables');
  }
});

test('shouldMatchSecObjPrivilege_acrossSeedsAndDemoData', { skip: !BASH_AVAILABLE && 'bash is not available (the additive artifact cannot be built)' }, async (t) => {
  const flywayOn = flywayState('on');
  const flywayBc = flywayState('bc');
  const states = {
    'flyway-on': flywayOn.table,
    'flyway-bc': flywayBc.table,
    devcontainer: devcontainerState(flywayOn.table).table,
    'deb-demo-on': debDemoState(flywayOn.table, 'on').table,
    'deb-demo-bc': debDemoState(flywayBc.table, 'bc').table,
  };
  const known = new Set(Object.values(states).flatMap((table) => [...table.values()].map((row) => row.objectName)));
  const named = namedObjects(suiteSources(), known);
  const objects = [...new Set([...named.keys(), ...PINNED_EXTRAS])].sort();
  assert.ok(objects.length >= 25, `expected 25+ objects to compare, found ${objects.length}`);

  for (const objectName of objects) {
    const open = OPEN_DIFFERENCES[objectName];
    // The comparison itself: identical in every build. A known difference reports as todo.
    await t.test(`${objectName} is identical in every build`, open ? { todo: open.reason } : {}, () => {
      const found = differences(states, objectName);
      assert.ok(found.length === 0,
        `${objectName} (named in ${named.get(objectName) || 0} suite source(s)) differs from the Ontario Flyway seed: ${found.join('; ')}`);
    });
    // The pin: nothing beyond the known difference may appear, and it is not a todo.
    if (open) {
      await t.test(`${objectName} shows no difference beyond the pinned one`, () => {
        const unexpected = differences(states, objectName).filter((entry) => !open.diffs.includes(entry));
        assert.ok(unexpected.length === 0, `new drift on ${objectName}: ${unexpected.join('; ')}`);
      });
    }
  }
});

test('shouldMatchOntarioSeed_forEveryDevcontainerPrivilege', { skip: !SH_AVAILABLE && 'sh is not available' }, () => {
  // Wider than the named-object contract: a check written later must not meet a drift waiting in an object no check
  // names yet. development.sql truncate-reloads the table, so this holds only while the restore keeps up with it.
  const flyway = flywayState('on').table;
  const dev = devcontainerState(flyway).table;
  const describe = (row) => (row ? `${row.privilege}/${row.priority}/${row.provider_no}` : 'absent');
  const drift = [];
  for (const key of new Set([...flyway.keys(), ...dev.keys()])) {
    const seed = flyway.get(key);
    const actual = dev.get(key);
    if (describe(seed) !== describe(actual)) {
      const { roleUserGroup, objectName } = seed || actual;
      drift.push(`${roleUserGroup}|${objectName}|${describe(seed)}->${describe(actual)}`);
    }
  }
  assert.ok(flyway.size > 400, `the Ontario seed should hold 400+ privilege rows, found ${flyway.size}`);
  assert.deepEqual(drift.sort(), [], 'the devcontainer secObjPrivilege differs from the Ontario Flyway seed; '
    + 'add the seed row to .devcontainer/db/scripts/development_privileges.sql');
});

// ---------------------------------------------------------------------------------------------
// Tests: contract 2, casemgmt_note_link (finding 143)
// ---------------------------------------------------------------------------------------------

/** First column of `CREATE TABLE <table>` in the baseline schema (the key the link rows refer to). */
function keyColumnOf(table) {
  const schema = fs.readFileSync(BASELINE_SCHEMA, 'utf8');
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- table comes from this repository's own baseline schema and goes through escapeRegExp
  const create = new RegExp(`CREATE TABLE \`${escapeRegExp(table)}\` \\(\\s*\`(\\w+)\``).exec(schema);
  assert.ok(create, `the baseline schema has no CREATE TABLE ${table}`);
  return create[1];
}

const LINK_TYPE = { DOCUMENT: '5', TICKLER: '10' }; // CaseManagementNoteLink.DOCUMENT / .TICKLER

/** Link rows of `type` whose target row is absent from `sql`, grouped by target id. */
function orphanedLinks(sql, type, table) {
  const keyColumn = keyColumnOf(table);
  const present = new Set(insertedRows(sql, table, [keyColumn]).map((row) => row[keyColumn]));
  const links = insertedRows(sql, 'casemgmt_note_link', ['id', 'table_name', 'table_id', 'note_id', 'other_id']);
  const orphans = new Map();
  for (const link of links.filter((entry) => entry.table_name === type && !present.has(entry.table_id))) {
    orphans.set(link.table_id, [...(orphans.get(link.table_id) || []), link.note_id]);
  }
  return { orphans, links: links.filter((entry) => entry.table_name === type).length, present: present.size };
}

function describeOrphans({ orphans, links, present }, noun) {
  const list = [...orphans].map(([id, notes]) => `${noun} ${id} -> note ${notes.join(', ')}`).join('; ');
  return `${orphans.size} ${noun} id(s) have link rows but no ${noun} row (${links} ${noun} link rows, ${present} ${noun} rows in the dataset): ${list}. `
    + `On a fresh install the first new ${noun} takes one of those ids and opens an unrelated demo note.`;
}

test('shouldSeedNoTicklersOrDocuments_inFlywayMigrations', () => {
  // Contract 2 looks for the link targets in the additive artifact alone; that is only sound while Flyway seeds none.
  for (const province of ['on', 'bc']) {
    for (const { name, file } of flywayMigrations(province)) {
      const sql = fs.readFileSync(file, 'utf8');
      for (const table of ['tickler', 'document']) {
        assert.ok(!new RegExp(`INSERT\\s+(IGNORE\\s+)?INTO\\s+\`?${table}(?![A-Za-z0-9_$])`, 'i').test(sql),
          `${province}/${name} seeds ${table} rows; the orphan check must then count them as present`);
      }
    }
  }
  assert.equal(keyColumnOf('tickler'), 'tickler_no');
  assert.equal(keyColumnOf('document'), 'document_no');
});

test('shouldFindOrphanedLinks_whenTargetRowsAreMissing', () => {
  // The negative control for the finding test below: the detector must report an orphan when there is one.
  const sql = "INSERT IGNORE INTO `tickler` VALUES (1,7,'x');\n"
    + "INSERT IGNORE INTO `casemgmt_note_link` VALUES (1,10,1,68,NULL),(2,10,4,69,NULL),(3,10,4,70,NULL),(4,5,9,71,NULL);\n"
    + "INSERT IGNORE INTO `document` VALUES (9,'lab');\n";
  const tickler = orphanedLinks(sql, LINK_TYPE.TICKLER, 'tickler');
  assert.deepEqual([...tickler.orphans], [['4', ['69', '70']]]);
  assert.equal(orphanedLinks(sql, LINK_TYPE.DOCUMENT, 'document').orphans.size, 0);
  assert.match(describeOrphans(tickler, 'tickler'), /tickler 4 -> note 69, 70/);
});

for (const [province, label] of [['on', 'Ontario'], ['bc', 'Bc']]) {
  // Ensure removing orphan links never turns the checks into vacuous passes by dropping
  // all valid links or target rows from either province artifact.
  test(`shouldParseLinkRowsAndTargets_from${label}AdditiveArtifact`, { skip: !BASH_AVAILABLE && 'bash is not available' }, () => {
    const sql = additiveArtifact(province);
    for (const [type, table] of [[LINK_TYPE.TICKLER, 'tickler'], [LINK_TYPE.DOCUMENT, 'document']]) {
      const { links, present } = orphanedLinks(sql, type, table);
      assert.ok(links > 0, `the ${label} additive artifact yielded no casemgmt_note_link rows of type ${type} (${table}); `
        + 'the orphan check below would pass vacuously');
      assert.ok(present > 0, `the ${label} additive artifact yielded no ${table} rows; the orphan check below would pass vacuously`);
    }
  });

  test(`shouldLinkNoNoteToMissingTickler_in${label}AdditiveArtifact`, { skip: !BASH_AVAILABLE && 'bash is not available' }, () => {
    const result = orphanedLinks(additiveArtifact(province), LINK_TYPE.TICKLER, 'tickler');
    assert.ok(result.orphans.size === 0, describeOrphans(result, 'tickler'));
  });

  test(`shouldLinkNoNoteToMissingDocument_in${label}AdditiveArtifact`, { skip: !BASH_AVAILABLE && 'bash is not available' }, () => {
    const result = orphanedLinks(additiveArtifact(province), LINK_TYPE.DOCUMENT, 'document');
    assert.ok(result.orphans.size === 0, describeOrphans(result, 'document'));
  });
}

// The alpha20 fixes use existing security objects; packaged upgrades must not need a
// development-only privilege repair or expand a report reader into a role administrator.
for (const province of ['on', 'bc']) {
  test(`shouldKeepReleaseFixPermissionsCompatible_with${province.toUpperCase()}SeedsAndDemo`,
    { skip: !BASH_AVAILABLE && 'bash is not available' }, () => {
      const flyway = flywayState(province);
      const states = [flyway.table, debDemoState(flyway.table, province).table];
      if (province === 'on') states.push(devcontainerState(flyway.table).table);
      const canWrite = value => ['w', 'x'].includes((value || '').split('/')[0]);
      const canUpdate = value => ['u', 'w', 'x'].includes((value || '').split('/')[0]);
      for (const state of states) {
        const roleAdmins = new Set();
        for (const object of ['_admin', '_admin.userAdmin']) {
          for (const [role, value] of objectPrivileges(state, object)) if (canWrite(value)) roleAdmins.add(role);
        }
        assert.deepEqual([...roleAdmins].sort(), ['admin'], `${province}: role administration belongs to seeded administrators`);
        assert.deepEqual([...objectPrivileges(state, '_admin.misc')].filter(([, value]) => canWrite(value)).map(([role]) => role).sort(),
          ['admin'], `${province}: bulk reassignment requires administration write rights`);
        for (const role of ['doctor', 'nurse', 'locum', 'RN', 'RPN', 'receptionist', 'secretary']) {
          assert.ok(canWrite(objectPrivileges(state, '_casemgmt.issues').get(role)), `${province}: ${role} can write clinical issues`);
          assert.ok(canUpdate(objectPrivileges(state, '_demographic').get(role)), `${province}: ${role} can update patient data`);
          assert.ok(!roleAdmins.has(role), `${province}: ${role} cannot administer security roles`);
        }
        assert.ok(!canWrite(objectPrivileges(state, '_admin.misc').get('doctor')), `${province}: report access cannot grant bulk reassignment`);
        assert.ok(canWrite(objectPrivileges(state, '_report').get('doctor')), `${province}: the doctor report path remains available`);
      }
    });
}

/** Document inbox routing and eForm attachment ownership must have real parent rows. */
function orphanedDemoReferences(sql) {
  const documents = new Set(insertedRows(sql, 'document', ['document_no']).map(row => row.document_no));
  const eforms = new Set(insertedRows(sql, 'eform_data', ['fdid']).map(row => row.fdid));
  const missing = {};
  for (const [table, columns] of [
    ['patientLabRouting', ['demographic_no', 'lab_no', 'lab_type', 'id', 'created', 'dateModified']],
    ['providerLabRouting', ['provider_no', 'lab_no', 'status', 'comment', 'timestamp', 'lab_type', 'id']],
  ]) {
    missing[table] = insertedRows(sql, table, columns)
      .filter(row => row.lab_type === 'DOC' && !documents.has(row.lab_no));
  }
  missing.EFormDocs = insertedRows(sql, 'EFormDocs', ['id', 'fdid', 'document_no', 'doctype', 'deleted', 'attach_date', 'provider_no'])
    .filter(row => !eforms.has(row.fdid));
  return missing;
}

test('shouldDetectOnlyMissingParents_inRoutingAndEformAttachmentFixtures', () => {
  const sql = "INSERT INTO document VALUES (3);\nINSERT INTO eform_data VALUES (7);\n"
    + "INSERT INTO patientLabRouting VALUES (1,3,'DOC',1,NULL,NULL),(1,55,'DOC',2,NULL,NULL),(1,55,'HL7',3,NULL,NULL);\n"
    + "INSERT INTO providerLabRouting VALUES ('999998',3,'N','',NULL,'DOC',1),('999998',55,'N','',NULL,'DOC',2);\n"
    + "INSERT INTO EFormDocs VALUES (1,7,3,'D',NULL,NULL,'999998'),(2,8,3,'D',NULL,NULL,'999998');\n";
  const missing = orphanedDemoReferences(sql);
  assert.deepEqual(missing.patientLabRouting.map(row => row.lab_no), ['55']);
  assert.deepEqual(missing.providerLabRouting.map(row => row.lab_no), ['55']);
  assert.deepEqual(missing.EFormDocs.map(row => row.fdid), ['8']);
});

for (const province of ['on', 'bc']) {
  test(`shouldKeepOnlyRealDocumentRoutingAndEformAttachmentParents_in${province.toUpperCase()}Demo`,
    { skip: !BASH_AVAILABLE && 'bash is not available' }, () => {
      for (const sql of [fs.readFileSync(DEV_SQL, 'utf8'), additiveArtifact(province)]) {
        for (const [table, rows] of Object.entries(orphanedDemoReferences(sql))) {
          assert.deepEqual(rows, [], `${province}: ${table} must not attach future IDs to historical demo work`);
        }
        // Valid inbox routes remain; the repair must not discard the whole routing table.
        assert.ok(insertedRows(sql, 'patientLabRouting', ['demographic_no', 'lab_no', 'lab_type', 'id'])
          .some(row => row.lab_type === 'DOC' && row.lab_no === '3'));
        // Without this the orphan check could pass vacuously if the hard-coded column list drifted from the INSERT.
        assert.ok(insertedRows(sql, 'providerLabRouting', ['provider_no', 'lab_no', 'status', 'comment', 'timestamp', 'lab_type', 'id'])
          .some(row => row.lab_type === 'DOC' && row.lab_no === '3'),
          `${province}: providerLabRouting must keep its valid document inbox route`);
      }
    });
}
