/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Modifications by CARLOS Contributors, 2026.
//
// An install can provision nothing and still report success: every database
// step in carlos-emr.postinst is non-fatal on purpose, so dpkg is never left
// half-configured over a database problem. These tests pin the other half of
// that bargain — that such an install is RECORDED, ANNOUNCED through debconf and stderr, and FINISHED without reinstalling.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const crypto = require('node:crypto');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const { spawnSync } = require('node:child_process');

const repo = path.join(__dirname, '..');
const read = (...p) => fs.readFileSync(path.join(repo, ...p), 'utf8');
// The carlos-ctl CLI is its own repository since the split
// (carlos-emr/carlos-ctl): CARLOS_CTL_SRC names a checkout, else the installed
// package under /usr/lib/carlos-ctl is read. Tests that need it skip otherwise.
const ctlSrc = [process.env.CARLOS_CTL_SRC, '/usr/lib/carlos-ctl']
  .find((d) => d && fs.existsSync(path.join(d, 'carlos_ctl', 'provision.py')));
const readCtl = (...p) => fs.readFileSync(path.join(ctlSrc, 'carlos_ctl', ...p), 'utf8');
const postinst = read('debian', 'carlos-emr.postinst');
const MARKER = '/var/lib/carlos-emr/.install-incomplete';

test('the postinst records an unfinished install, with what the install asked for', () => {
  const fn = postinst.match(/mark_incomplete\(\) \{[\s\S]*?\n\}/)[0];
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-incomplete-'));
  try {
    const script = `STATE="${root}/state"\nINCOMPLETE_MARKER="\${STATE}/.install-incomplete"\n`
      + `RESET_ADMIN=true\nDEMO_DATA=true\n${fn}\nmark_incomplete "MariaDB was not reachable"`;
    const result = spawnSync('sh', ['-c', script], { encoding: 'utf8' });
    assert.equal(result.status, 0, result.stderr);
    const marker = path.join(root, 'state', '.install-incomplete');
    const body = fs.readFileSync(marker, 'utf8');
    // KEY=value, one line each: carlos_ctl.util.env_get reads this file, and a
    // reason that wrapped would be read back as a stray key.
    assert.match(body, /^reason=MariaDB was not reachable$/m);
    assert.match(body, /^reset_admin=true$/m);
    assert.match(body, /^demo_data=true$/m);
    assert.equal(fs.statSync(marker).mode & 0o777, 0o644);
    // The operator is told the one command that fixes it, not only that
    // something went wrong.
    assert.match(result.stderr, /sudo carlos-ctl finish-install/);
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test('every path that leaves the database unprovisioned records it; a good one clears it', () => {
  // The three ways provisioning can be skipped or fail, each inside the branch
  // that sets MIGRATION_OK=0.
  for (const reason of [
    'the configuration could not be applied',
    'the database settings could not be applied',
    'the seeded administrator credential could not be replaced',
    'the requested demonstration dataset could not be loaded',
    'the database accounts could not be provisioned',
    'the database schema migration failed',
    'MariaDB was not reachable while the package was configured',
  ]) {
    assert.ok(postinst.includes(`mark_incomplete "${reason}"`), reason);
  }

});

test('an unfinished install is announced through debconf, not only on stderr', () => {
  // critical priority: a preseeded or low-priority run must still record it.
  assert.match(postinst, /db_input critical carlos-emr\/install-incomplete/);
  // A note is shown once and then skipped; a SECOND failed attempt is exactly
  // the one an operator is watching for, so the seen flag is cleared first.
  assert.match(postinst,
    /db_fset carlos-emr\/install-incomplete seen false[\s\S]{0,200}db_input critical carlos-emr\/install-incomplete/);
  // Outside the `[ -d /run/systemd/system ]` guard the other trailing blocks
  // sit in: a chroot or image build that provisioned nothing needs it too.
  const noticeStart = postinst.indexOf('db_input critical carlos-emr/install-incomplete');
  const notice = postinst.slice(noticeStart, postinst.indexOf('\nfi\n', noticeStart));
  assert.ok(!notice.includes('/run/systemd/system'));
  assert.ok(postinst.includes('[ "${INSTALL_INCOMPLETE}" = 1 ] || [ -e "${INCOMPLETE_MARKER}" ]'));
  const templates = read('debian', 'carlos-emr.templates');
  // error, not note: this reports a failed install, and note is for
  // informational text (the type debconf documents for error conditions is the
  // one a front end may not let an operator page past unread).
  assert.match(templates, /Template: carlos-emr\/install-incomplete\nType: error\n/);
  assert.match(templates, /sudo carlos-ctl finish-install/);
});

test('the boot-time completion watches the same marker and runs before the EMR', () => {
  const unit = read('debian', 'carlos-emr.carlos-emr-provision.service');
  assert.ok(unit.includes(`ConditionPathExists=${MARKER}`),
    'the unit must be skipped, not merely quick, on a healthy boot');
  assert.match(unit, /^ExecStart=\/usr\/lib\/carlos-emr\/carlos-emr-properties-keeper -- \/usr\/sbin\/carlos-ctl finish-install --boot$/m);
  assert.match(unit, /^After=mariadb\.service/m);
  assert.match(unit, /^Before=carlos-emr\.service$/m);
  assert.match(unit, /^WantedBy=multi-user\.target$/m);
  // Long enough to create the schema: the default 90s would kill a migration
  // part-way through.
  assert.match(unit, /^TimeoutStartSec=(\d+)$/m);
  assert.ok(Number(unit.match(/^TimeoutStartSec=(\d+)$/m)[1]) >= 900);

  const emr = read('debian', 'carlos-emr.carlos-emr.service');
  assert.match(emr, /^Wants=carlos-emr-provision\.service$/m);
  assert.match(emr, /^After=carlos-emr-provision\.service$/m);
  assert.ok(emr.includes('ConditionPathExists=!/var/lib/carlos-emr/.seed-credential-live'));
  // Wants, never Requires: a completion that cannot finish must not stop an
  // EMR whose schema an operator has since fixed by hand.
  assert.ok(!/Requires=carlos-emr-provision/.test(emr));

  assert.match(read('debian', 'rules'),
    /dh_installsystemd --no-start --name=carlos-emr-provision/);
});

test('finish-install reads the marker the postinst wrote, and defaults safely without one', { skip: !ctlSrc && 'set CARLOS_CTL_SRC to a carlos-ctl checkout' }, () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-provision-'));
  try {
    const marker = path.join(root, '.install-incomplete');
    const probe = `
import sys
sys.path.insert(0, ${JSON.stringify(ctlSrc)})
from carlos_ctl import provision
provision.MARKER = ${JSON.stringify(marker)}
print("absent", provision.pending(), provision._answer("reset_admin", True),
      provision._answer("demo_data", False))
open(provision.MARKER, "w").write(
    "reason=MariaDB was not reachable\\nreset_admin=false\\ndemo_data=true\\n")
print("present", provision.pending(), provision._answer("reset_admin", True),
      provision._answer("demo_data", False), "|", provision.reason())
provision.clear()
print("cleared", provision.pending())
provision.clear()
`;
    // Absolute interpreter with an empty PATH: the no-marker case must fall back
    // to its own defaults when debconf-show cannot be reached either.
    const python = spawnSync('python3', ['-c', 'import sys; print(sys.executable)'], { encoding: 'utf8' }).stdout.trim();
    const result = spawnSync(python, ['-c', probe],
      { encoding: 'utf8', env: { ...process.env, PATH: root } });
    assert.equal(result.status, 0, result.stderr);
    const [absent, present, cleared] = result.stdout.trim().split('\n');
    // No marker (and, with PATH emptied, no debconf-show either): replacing the
    // published administrator credential is the answer we assume, never
    // loading demonstration data.
    assert.equal(absent, 'absent False True False');
    // The marker is authoritative — it is what the postinst recorded at the
    // moment it gave up, so a resumed run makes the same decisions.
    assert.equal(present, 'present True False True | MariaDB was not reachable');
    assert.equal(cleared, 'cleared False');  // and clearing twice is not an error
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test('carlos-ctl exposes finish-install, and check points at it', { skip: !ctlSrc && 'set CARLOS_CTL_SRC to a carlos-ctl checkout' }, () => {
  const probe = `
import sys
sys.path.insert(0, ${JSON.stringify(ctlSrc)})
from carlos_ctl import cli, provision
assert cli._VERBS["finish-install"] is provision.cmd_finish_install
assert "finish-install" in cli._USAGE
print("ok")
`;
  const result = spawnSync('python3', ['-c', probe], { encoding: 'utf8' });
  assert.equal(result.status, 0, result.stderr);
  assert.equal(result.stdout.trim(), 'ok');

  // The same unreachable database skips the drugref package's seed load, which
  // lives in ITS maintainer script: point at that rather than reimplement it.
  const provision = readCtl('provision.py');
  assert.match(provision, /dpkg-reconfigure carlos-emr-drugref/);
  assert.match(provision, /table_schema='drugref2'/);

  // One repair at a time: the boot provisioner, a manual run and the postinst
  // all provision with the same verbs, and each would generate its own
  // administrator credential. THE SAME lock file in all three.
  assert.match(provision, /fcntl\.LOCK_EX \| fcntl\.LOCK_NB/);
  // provision.LOCK is the shared database-ownership lock, which the OSCAR 19
  // importer holds for its whole run too (#3678): ONE file, the same path the
  // postinsts open.
  assert.match(provision, /^LOCK = util\.DB_OWNERSHIP_LOCK$/m);
  assert.match(readCtl('util.py'),
    /^DB_OWNERSHIP_LOCK = os\.path\.join\(STATE, "\.finish-install\.lock"\)$/m);
  const importer = readCtl('o19import.py');
  const verb = importer.slice(importer.indexOf('def _cmd_import_o19('));
  assert.ok(verb.indexOf('take_db_ownership_lock(') > 0,
    'import-o19 must take the database-ownership lock');
  // ...before it publishes the ledger the o19 guard reads (_make_ctx writes it).
  assert.ok(verb.indexOf('take_db_ownership_lock(') < verb.indexOf('_make_ctx(args'));
  assert.ok(verb.indexOf('take_db_ownership_lock(') < verb.indexOf('_make_ctx_for_cleanup(args'));
  assert.match(postinst, /PROVISION_LOCK="\$\{STATE\}\/\.finish-install\.lock"/);
  assert.match(postinst, /flock -w 300 9/);
  // Taken before the oscar -> carlos rename, which MOVES the clinical tables —
  // not merely before the provisioning verbs. Every mutating step is inside it.
  assert.ok(postinst.indexOf('acquire_provision_lock ||') <
    postinst.indexOf('DB_NAME_SENTINEL="${STATE}/.db-name-default-migrated"'));
  assert.ok(postinst.indexOf('acquire_provision_lock ||') <
    postinst.indexOf('carlos-ctl init-config'));
  assert.match(postinst,
    /if \[ "\$\{PROVISION_LOCK_HELD\}" = 1 \] && \[ ! -e "\$\{DB_NAME_SENTINEL\}" \]; then/);
  // init-config rewrites carlos.properties and reloads nginx: shared state.
  assert.match(postinst,
    /if \[ "\$\{PROVISION_LOCK_HELD\}" = 1 \]; then\n[\s\S]*?carlos-ctl init-config/);
  assert.match(postinst, /if \[ "\$\{PROVISION_LOCK_HELD\}" = 0 \]; then/);
  // Only a MISSING flock(1) falls through to the pre-lock behavior; a lock file
  // that cannot be opened defers provisioning instead of running unserialized.
  assert.match(postinst, /command -v flock[^\n]*\|\| return 0/);
  assert.match(postinst, /! mkdir -p "\$\{STATE\}"[^\n]*\\\n\s*\|\| ! \( exec 9>"\$\{PROVISION_LOCK\}" \) 2>\/dev\/null \\\n\s*\|\| ! exec 9>"\$\{PROVISION_LOCK\}"; then/);
  // The real exec carries NO redirection of its own: under dash a redirection on
  // `exec` is permanent, and a 2>/dev/null there silenced every later warning.
  for (const script of [postinst, fs.readFileSync(path.join(__dirname, '..', 'debian', 'carlos-emr-drugref.postinst'), 'utf8')]) {
    assert.doesNotMatch(script, /^\s*[^#\n(]*exec 9>"\$\{PROVISION_LOCK\}" 2>/m);
  }
  // The sentinel is the per-start guard; when it cannot be written the mask is
  // the only containment left, and recovery has to lift it again.
  assert.match(provision, /"systemctl", "mask", "carlos-emr\.service"/);
  assert.match(provision, /"systemctl", "unmask", "carlos-emr\.service"/);
  // The postinst falls back to the same mask, so the two paths cannot leave a
  // host in different states.
  assert.match(postinst, /deb-systemd-helper mask carlos-emr\.service/);
  assert.match(postinst, /deb-systemd-helper unmask carlos-emr\.service/);
  // And a chroot or image build, with no systemd to ask, still sees that mask:
  // it is a symlink to /dev/null, readable either way.
  assert.match(postinst,
    /readlink \/etc\/systemd\/system\/carlos-emr\.service[^\n]*= \/dev\/null/);

  // db-users provisions BOTH packages' accounts and rewrites both properties
  // files, so the DrugRef package's configure takes the same lock.
  const drugref = read('debian', 'carlos-emr-drugref.postinst');
  assert.match(drugref, /PROVISION_LOCK="\$\{STATE\}\/\.finish-install\.lock"/);
  assert.match(drugref, /flock -w 300 9/);
  assert.ok(drugref.indexOf('acquire_provision_lock') <
    drugref.indexOf('carlos-ctl db-users'));

  // One predicate for "an OSCAR 19 import is in progress": the shipped guard
  // that carlos-emr.service also runs as its ExecCondition. finish-install
  // does far more than start the EMR, so it must consult it too.
  assert.match(provision, /carlos-emr-o19-guard/);
  assert.ok(provision.indexOf('_o19_import_running()') <
    provision.indexOf('_wait_for_db(120 if boot else 0)'));
  // A configure that deliberately provisioned nothing (the import gate) must
  // not delete the marker a previous failed configure left behind.
  assert.match(postinst, /INSTALL_INCOMPLETE\}" = 0 \] && \[ "\$\{MIGRATION_OK:-1\}" = 1/);

  const validate = readCtl('validate.py');
  // check reports the unfinished install FIRST: it is the one cause behind the
  // dozen unrelated-looking failures the rest of the run then reports.
  assert.ok(validate.indexOf('provision.pending()') < validate.indexOf('print("services")'));
  assert.match(validate, /carlos-ctl finish-install/);
  // A COUNT that failed and a COUNT that returned zero must not read the same.
  assert.match(validate, /could not count the tables in/);
  assert.match(validate, /has NO tables: the schema was never created/);
  // DrugRef shares the EMR's Tomcat; a stopped EMR is not a DrugRef fault.
  assert.match(validate, /because carlos-emr is NOT\s+"\s*"running: DrugRef shares that Tomcat/);
});

// Behavioral tests mock only the external database/systemd boundary. They run
// the complete repair command and assert its exit status and persistent state.
test('repair failure and recovery behavior', { skip: !ctlSrc && 'set CARLOS_CTL_SRC to a carlos-ctl checkout' }, () => {
  const result = spawnSync('python3', [path.join(__dirname, 'deb-install-completion-tests.py')],
    { encoding: 'utf8' });
  assert.equal(result.status, 0, result.stdout + result.stderr);
});

for (const fault of ['mkdir', 'mktemp', 'write', 'chmod', 'mv', 'rm']) {
  test(`marker ${fault} failure remains visible without breaking dpkg configure`, () => {
    const functions = postinst.slice(postinst.indexOf('mark_incomplete() {'),
      postinst.indexOf('# deb-systemd-invoke'));
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-marker-fault-'));
    try {
      const marker = path.join(root, '.install-incomplete');
      fs.writeFileSync(marker, 'reason=previous failure\n');
      const inject = fault === 'write' ? `mktemp() { echo "${root}"; }`
        : `${fault}() { return 1; }`;
      const result = spawnSync('sh', ['-c', `set -e
STATE="${root}"
INCOMPLETE_MARKER="${marker}"
INSTALL_INCOMPLETE=0
${functions}
${inject}
${fault === 'rm' ? 'clear_incomplete' : 'mark_incomplete "injected failure"'}
test "$INSTALL_INCOMPLETE" = 1
echo survived
`], { encoding: 'utf8' });
      assert.equal(result.status, 0, result.stderr);
      assert.match(result.stdout, /survived/);
      assert.match(result.stderr, /sudo carlos-ctl finish-install/);
      assert.ok(fs.existsSync(marker), 'a previous marker must survive failed persistence');
      if (fault !== 'rm') {
        assert.equal(fs.readFileSync(marker, 'utf8'), 'reason=previous failure\n');
      }
    } finally {
      fs.rmSync(root, { recursive: true, force: true });
    }
  });
}

test('configure retains failed requested work and clears a completed retry', () => {
  const functions = postinst.slice(postinst.indexOf('mark_incomplete() {'),
    postinst.indexOf('# deb-systemd-invoke'));
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-marker-retry-'));
  try {
    const result = spawnSync('sh', ['-c', `set -e
STATE="${root}"
INCOMPLETE_MARKER="$STATE/.install-incomplete"
INSTALL_INCOMPLETE=0
${functions}
mark_incomplete "demo-data failed"
MIGRATION_OK=1
clear_incomplete
test -f "$INCOMPLETE_MARKER"
INSTALL_INCOMPLETE=0
clear_incomplete
test ! -e "$INCOMPLETE_MARKER"
`], { encoding: 'utf8' });
    assert.equal(result.status, 0, result.stderr);
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test('a configure that provisioned nothing keeps the marker it did not earn', () => {
  // The OSCAR 19 import gate sets MIGRATION_OK=0 and deliberately skips every
  // provisioning step without marking anything itself. Deleting the marker an
  // earlier failed configure left would throw away the only recovery trigger
  // while still reporting the install as finished.
  const functions = postinst.slice(postinst.indexOf('mark_incomplete() {'),
    postinst.indexOf('# deb-systemd-invoke'));
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-marker-gated-'));
  try {
    const marker = path.join(root, '.install-incomplete');
    fs.writeFileSync(marker, 'reason=MariaDB was not reachable\n');
    const result = spawnSync('sh', ['-c', `set -e
STATE="${root}"
INCOMPLETE_MARKER="${marker}"
INSTALL_INCOMPLETE=0
${functions}
MIGRATION_OK=0
clear_incomplete
test -f "$INCOMPLETE_MARKER"
grep -q 'MariaDB was not reachable' "$INCOMPLETE_MARKER"
`], { encoding: 'utf8' });
    assert.equal(result.status, 0, result.stdout + result.stderr);
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

for (const [active, enabled, success] of [
  ['inactive', 'disabled', true], ['active', 'disabled', false],
  ['inactive', 'enabled', false], ['unknown', 'unknown', false],
]) {
  test(`postinst verifies credential containment (${active}, ${enabled})`, () => {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-containment-'));
    try {
      const start = postinst.indexOf('if [ "$1" = configure ] && [ "${SEED_CREDENTIAL_LIVE:-0}" = 1 ]; then');
      fs.writeFileSync(path.join(root, 'deb-systemd-helper'), '#!/bin/sh\nexit 0\n', { mode: 0o755 });
      const block = postinst.slice(start, postinst.indexOf('# Everything below runs AFTER', start))
        .replaceAll('/run/systemd/system', root);
      const result = spawnSync('sh', ['-c', `set -e
set -- configure
STATE="${root}"
SEED_SENTINEL="$STATE/seed"
SEED_CREDENTIAL_LIVE=1
PATH="${root}:$PATH"
sd_invoke() { return 0; }
systemctl() {
  case "$1" in
    is-active) echo ${active} ;;
    is-enabled) echo ${enabled} ;;
    *) return 1 ;;
  esac
}
${block}
`], { encoding: 'utf8' });
      assert.equal(result.status, success ? 0 : 1, result.stderr);
      assert.match(result.stderr, success ? /guard is in place/ : /could not verify/);
      assert.equal(fs.statSync(path.join(root, 'seed')).mode & 0o777, 0o600);
    } finally {
      fs.rmSync(root, { recursive: true, force: true });
    }
  });
}

// Never run the host's installer when exercising postinst fragments.
function isolateCdsSetup(block, status = 0) {
  const helper = '/usr/lib/carlos-emr/carlos-emr-cds-setup';
  assert.ok(block.includes(helper));
  return `test_cds_setup() {
  echo "cds-setup $*"
  [ "$PROVISION_LOCK_HELD" = 1 ] && [ "$#" = 1 ] && [ "$1" = repair-setup ] || exit 93
  return ${status}
}
${block.replaceAll(helper, 'test_cds_setup')}`;
}

// Execute the shipped nginx decision block with isolated service commands.
// A syntax or service failure must survive the earlier clear_incomplete call.
test('postinst retires the unchanged default nginx symlink before init-config, including deferred configure', () => {
  const start = postinst.indexOf('        if ! retire_nginx_default_site; then');
  const end = postinst.indexOf('        unset CARLOS_CONFIGURE_FIRST_RUN', start);
  assert.ok(start >= 0 && end > start);
  for (const kind of ['symlink', 'dangling', 'regular', 'absent']) {
    for (const locked of [0, 1]) {
      const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-default-site-'));
      try {
        const target = path.join(root, 'stock-site');
        const enabled = path.join(root, 'default');
        fs.writeFileSync(target, 'listen [::]:80;\n');
        if (kind === 'symlink') fs.symlinkSync(target, enabled);
        if (kind === 'dangling') fs.symlinkSync(path.join(root, 'missing'), enabled);
        if (kind === 'regular') fs.writeFileSync(enabled, 'operator site\n');
        fs.writeFileSync(path.join(root, 'carlos-ctl'), `#!/bin/sh
set -e
[ "$1" = init-config ]
[ "\${CARLOS_CONFIGURE_FIRST_RUN:-}" = 1 ]
echo rendered
`, { mode: 0o755 });
        const digest = crypto.createHash('md5').update(fs.readFileSync(target)).digest('hex'); // nosemgrep: javascript.node-stdlib.cryptography.crypto-weak-algorithm.crypto-weak-algorithm -- fixture must match dpkg's Conffiles MD5 format
        fs.writeFileSync(path.join(root, 'dpkg-query'), `#!/bin/sh\nprintf ' ${target} ${digest}\\n'\n`, {mode: 0o755});
        const cleanup = postinst.match(/\nretire_nginx_default_site\(\) \{[\s\S]*?\n\}/)[0];
        const block = isolateCdsSetup(cleanup + '\n' + postinst.slice(start, end))
          .replaceAll('/etc/nginx/sites-available/default', target)
          .replaceAll('/etc/nginx/sites-enabled', root);
        const result = spawnSync('sh', ['-c', `set -eu
PROVISION_LOCK_HELD=${locked}
PATH='${root}':$PATH
STATE='${root}'
SHARE='${root}'
PROPERTIES='${root}/carlos.properties'
python3() {
  if [ "$1" = - ]; then command python3 "$@"; return; fi
  [ "$1" = "$SHARE/disable-legacy-chart-filters.py" ] && [ "$2" = "$PROPERTIES" ] \
    && [ "$3" = "$STATE/.legacy-chart-filters-disabled" ]
}
mark_incomplete() { echo incomplete; }
free_front_door() { :; }; with_kept_properties() { "$@"; }
${block}
`], { encoding: 'utf8' });
        assert.equal(result.status, 0, result.stdout + result.stderr);
        assert.equal(result.stdout.includes('rendered'), locked === 1);
        assert.equal(result.stdout.includes('rendered\ncds-setup repair-setup\n'), locked === 1);
        assert.ok(!result.stdout.includes('incomplete'), result.stdout);
        assert.equal(fs.readFileSync(target, 'utf8'), 'listen [::]:80;\n');
        if (kind === 'regular') assert.equal(fs.readFileSync(enabled, 'utf8'), 'operator site\n');
        if (['symlink', 'dangling'].includes(kind)) {
          const remaining = fs.lstatSync(enabled, { throwIfNoEntry: false });
          assert.equal(Boolean(remaining), kind === 'dangling');
          if (remaining) assert.ok(remaining.isSymbolicLink());
        }
      } finally { fs.rmSync(root, { recursive: true, force: true }); }
    }
  }
});

test('certificate refresh preserves inactive nginx and retains running-service reload recovery', () => {
  const cert = read('debian', 'assets', 'bin', 'carlos-emr-cert');
  const fn = cert.match(/reload_nginx\(\) \{[\s\S]*?\n\}/)[0]
    .replaceAll('/run/systemd/system', '/tmp');
  for (const [syntax, active, reload, start, restart, expectedRc, actions] of [
    [0, 1, 0, 0, 0, 0, []],
    [0, 1, 0, 1, 0, 0, []],
    [0, 0, 0, 0, 0, 0, ['reload']],
    [0, 0, 1, 0, 0, 0, ['reload', 'restart']],
    [0, 0, 1, 0, 1, 1, ['reload', 'restart']],
    [1, 0, 0, 0, 0, 1, []],
    [1, 1, 0, 0, 0, 1, []],
  ]) {
    const result = spawnSync('bash', ['-c', `set -eu
nginx() { return ${syntax}; }
log() { :; }
warn() { echo "$*" >&2; }
systemctl() {
  case "$1" in
    is-active) return ${active} ;;
    reload) echo service:reload; return ${reload} ;;
    start) echo service:start; return ${start} ;;
    restart) echo service:restart; return ${restart} ;;
    *) exit 2 ;;
  esac
}
${fn}
reload_nginx
`], { encoding: 'utf8' });
    assert.equal(result.status, expectedRc, result.stderr);
    assert.deepEqual(result.stdout.trim().split('\n').filter(Boolean), actions.map(a => `service:${a}`));
  }
});

test('postinst records terminal nginx failures and accepts a successful rebind', () => {
  const start = postinst.indexOf('        if nginx -t >/dev/null 2>&1; then');
  assert.ok(start >= 0);
  // Exercise nginx recovery alone. The subsequent mandatory chart migration
  // has its own real-file/provisioning-lock coverage in test_modern_chart_cutover.py.
  const end = postinst.indexOf('\n        # BEGIN MODERN_CHART_CUTOVER', start);
  assert.ok(end > start);
  const block = postinst.slice(start, end).replaceAll('/run/systemd/system', '/tmp');
  // How the step treats nginx by its state: running with the current engine
  // is RELOADED; failed (its
  // own postinst could not bind port 80 on a beta2 fresh install), or down on
  // a first install, or down after this run cleared a port conflict, is
  // STARTED, because systemd refuses to reload a unit that is not running; an
  // nginx an operator stopped before an UPGRADE stays stopped, untouched.
  for (const [state, oldVersion, freed, action] of [
    ['active', '2026.08.0~beta1', '', 'reload'],
    ['failed', '2026.08.0~beta1', '', 'start'],
    ['inactive', '', '', 'start'],
    ['inactive', '2026.08.0~beta1', 'apache2.service ...', 'start'],
    ['inactive', '2026.08.0~beta1', '', null],
  ]) for (const [syntax, reload, restart, bound, incomplete] of [
    [1, 0, 0, 0, true], [0, 1, 0, 0, true],
    [0, 0, 1, 1, true], [0, 0, 0, 1, true],
    [0, 0, 0, 0, false], [0, 0, 0, 2, false],
    [0, 0, 0, 3, true], [0, 0, 0, 4, true],
  ]) {
    const script = `set -eu
set -- configure ${oldVersion}
FRONT_DOOR_FREED='${freed}'
nginx() { return ${syntax}; }
systemctl() { [ "$1" = is-active ] || return 1; echo ${state}; [ ${state} = active ]; }
nginx_limit_zones_changed() { return 1; }
nginx_uses_installed_modsecurity() { return 0; }
sd_invoke() { echo "service:$1"; if [ "$1" = reload ] || [ "$1" = start ]; then return ${reload}; else return ${restart}; fi; }
calls=0
front_door_listening() { calls=$((calls + 1)); if [ ${bound} = 2 ]; then [ "$calls" -gt 1 ]; elif [ ${bound} = 3 ]; then return 2; elif [ ${bound} = 4 ]; then if [ "$calls" -gt 1 ]; then return 2; else return 1; fi; else return ${bound}; fi; }
front_door_blockers() { echo "apache2 (pid 9, apache2.service) is listening on *:80"; }
mark_incomplete() { echo "incomplete:$1|\${2:-}"; }
${block}
`;
    const result = spawnSync('sh', ['-c', script], { encoding: 'utf8' });
    const context = JSON.stringify({ state, oldVersion, freed, syntax, reload, restart, bound, result });
    assert.equal(result.status, 0, result.stderr);
    if (action === null && !syntax) {
      // Left as the operator left it: no service call, nothing owed.
      assert.ok(!result.stdout.includes('service:'), context);
      assert.ok(!result.stdout.includes('incomplete:'), context);
      assert.match(result.stderr, /left stopped, as found/, context);
      continue;
    }
    assert.equal(result.stdout.includes('incomplete:'), incomplete, context);
    if (!syntax) {
      assert.ok(result.stdout.includes(`service:${action}`), context);
      assert.ok(!result.stdout.includes(action === 'start' ? 'service:reload' : 'service:start'), context);
    }
    if (syntax || reload) assert.ok(!result.stdout.includes('service:restart'));
    if (bound === 2 || bound === 4) assert.ok(result.stdout.includes('service:restart'));
    if (bound === 3) assert.ok(!result.stdout.includes('service:restart'));
    if (bound === 3 || bound === 4) assert.match(result.stdout, /probe error/);
    // A failed start, reload, restart or bind names what holds the ports in
    // the recorded reason, not only "see journalctl".
    if (!syntax && (reload || restart || bound === 1)) {
      assert.match(result.stdout, /incomplete:[^|]*\|apache2 \(pid 9, apache2\.service\)/, context);
    }
  }

  // Debian must leave a live stale nginx upgrade pending, even if a
  // policy-rc.d denial reports success or the configuration cannot reload.
  const completion = postinst.slice(postinst.indexOf('# Leave the Debian transaction incomplete'));
  assert.match(completion, /sudo dpkg --configure -a/);
  for (const [state, syntax, mappingAfterRestart, expectedAction, exit] of [
    ['active', 0, 0, 'service:restart', 0],
    ['active', 0, 1, 'service:restart', 1],
    ['active', 1, 1, 'incomplete:the nginx configuration test failed', 1],
    ['inactive', 0, 1, '', 0],
  ]) {
    const result = spawnSync('sh', ['-c', `set -eu
set -- configure 2026.08.0~beta10
mapping_current=1
nginx() { return ${syntax}; }
systemctl() { echo ${state}; }
nginx_limit_zones_changed() { return 1; }
nginx_uses_installed_modsecurity() { return "$mapping_current"; }
sd_invoke() { echo "service:$1"; mapping_current=${mappingAfterRestart}; }
front_door_listening() { return 0; }
mark_incomplete() { echo "incomplete:$1"; }
${block}
${completion.replaceAll('/run/systemd/system', '/tmp')}
`], { encoding: 'utf8' });
    assert.equal(result.status, exit, result.stderr);
    assert.equal(result.stdout.trim(), expectedAction);
    if (exit) assert.match(result.stderr, /sudo dpkg --configure -a/);
  }
});

test('postinst listener proof requires nginx ownership, both ports and the last configured address', () => {
  const fn = postinst.match(/configured_bind_ip\(\) \{[\s\S]*?\n\}/)[0] + '\n'
    + postinst.match(/front_door_listening\(\) \{[\s\S]*?\n\}/)[0];
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-nginx-listeners-'));
  try {
    const envFile = path.join(root, 'env');
    for (const [ip, addresses, owner, expected, processes = '123 nginx: worker process', ssStatus = 0, psStatus = 0] of [
      ['127.0.0.1', ['127.0.0.1:80', '127.0.0.1:443'], 'nginx', 0],
      ['127.0.0.1', ['127.0.0.1:80', '127.0.0.1:443'], 'python3', 1],
      ['127.0.0.1', ['127.0.0.1:80', '127.0.0.1:443'], 'nginx-other', 1],
      ['127.0.0.1', ['127.0.0.1:443'], 'nginx', 1],
      ['127.0.0.1', ['0.0.0.0:80', '127.0.0.1:443'], 'nginx', 1],
      ['::1', ['[::1]:80', '[::1]:443'], 'nginx', 0],
      [' [::1] ', ['[::1]:80', '[::1]:443'], 'nginx', 0],
      [' 127.0.0.1 ', ['127.0.0.1:80', '127.0.0.1:443'], 'nginx', 0],
      ['0.0.0.0', ['0.0.0.0:80', '0.0.0.0:443'], 'nginx', 0],
      ['127.0.0.1', ['127.0.0.1:80', '127.0.0.1:443'], '', 1],
      ['127.0.0.1', ['127.0.0.1:80', '127.0.0.1:443'], 'nginx', 1, '123 nginx: master process /usr/sbin/nginx'],
      ['127.0.0.1', ['127.0.0.1:80', '127.0.0.1:443'], 'nginx', 1, '123 nginx: worker process is shutting down'],
      ['127.0.0.1', ['127.0.0.1:80', '127.0.0.1:443'], 'nginx', 1, '124 nginx: worker process'],
      ['127.0.0.1', [], 'nginx', 1, '', 0, 1],
      ['127.0.0.1', [], 'nginx', 2, '123 nginx: worker process', 2],
      ['127.0.0.1', [], 'nginx', 2, 'ps: permission denied', 0, 1],

    ]) {
      fs.writeFileSync(envFile, `CARLOS_BIND_IP=192.0.2.1\nCARLOS_BIND_IP="${ip}"\n`);
      const sockets = addresses.map(a => `LISTEN 0 511 ${a} 0.0.0.0:* ${owner ? `users:(("${owner}",pid=123,fd=6))` : ''}`).join('\n');
      const result = spawnSync('sh', ['-c', `
ENV_FILE='${envFile}'
ss() { [ "$1" = '-ltnpH' ] || return 2; cat <<'SOCKETS'
${sockets}
SOCKETS
return ${ssStatus}
}
ps() { cat <<'PROCESSES'
${processes}
PROCESSES
return ${psStatus}
}
sleep() { :; }
${fn}
front_door_listening
`], { encoding: 'utf8' });
      assert.equal(result.status, expected, JSON.stringify({ ip, addresses, owner, result }));
    }
  } finally { fs.rmSync(root, { recursive: true, force: true }); }
});

test('postinst HTTP probe uses the last overrides and the matching wildcard address family', () => {
  const start = postinst.indexOf('        PROBE_NAME="$(sed');
  const end = postinst.indexOf('        deadline=', start);
  assert.ok(start >= 0 && end > start);
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-nginx-probe-'));
  try {
    const envFile = path.join(root, 'env');
    for (const [ip, expected] of [['0.0.0.0', '127.0.0.1'], ['::', '::1'], ['::1', '::1'], [' [::] ', '::1'], [' [::1] ', '::1'], [' 192.0.2.8 ', '192.0.2.8']]) {
      fs.writeFileSync(envFile, `CARLOS_SERVER_NAME=old.invalid\nCARLOS_SERVER_NAME="clinic.test"\nCARLOS_BIND_IP=192.0.2.1\nCARLOS_BIND_IP="${ip}"\n`);
      const result = spawnSync('sh', ['-c', `ENV_FILE='${envFile}'\n${postinst.slice(start, end)}\nprintf '%s %s' "$PROBE_NAME" "$PROBE_IP"`], { encoding: 'utf8' });
      assert.equal(result.status, 0, result.stderr);
      assert.equal(result.stdout, `clinic.test ${expected}`);
    }
  } finally { fs.rmSync(root, { recursive: true, force: true }); }
});

test('reconfigure preserves the last deployed overrides, including a reduced heap and bind address', () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-debconf-overrides-'));
  try {
    fs.writeFileSync(path.join(root, 'carlos-emr.env'), [
      'CARLOS_SERVER_NAME=old.invalid', 'CARLOS_BIND_IP=0.0.0.0',
      'CARLOS_PROVINCE=on', 'CARLOS_JAVA_XMX=8g',
      'CARLOS_SERVER_NAME="clinic.test"', 'CARLOS_BIND_IP="127.0.0.1"',
      'CARLOS_PROVINCE="bc"', 'CARLOS_JAVA_XMX="2g"', '',
    ].join('\n'));
    const stubs = `db_set() { printf '%s=%s\\n' "$1" "$2"; }
db_fget() { RET=true; }
db_input() { :; }
db_go() { :; }
db_get() { RET=selfsigned; }`;
    const script = read('debian', 'carlos-emr.config')
      .replace('. /usr/share/debconf/confmodule', stubs)
      .replace('CONF_DIR=/etc/carlos-emr', `CONF_DIR='${root}'`);
    const result = spawnSync('sh', ['-c', script], { encoding: 'utf8' });
    assert.equal(result.status, 0, result.stderr);
    assert.deepEqual(result.stdout.trim().split('\n'), [
      'carlos-emr/server-name=clinic.test', 'carlos-emr/bind-ip=127.0.0.1',
      'carlos-emr/province=bc', 'carlos-emr/java-heap=2g',
    ]);
  } finally { fs.rmSync(root, { recursive: true, force: true }); }
});

// The lock decides; the guard explains (#3678). An OSCAR 19 import holds the
// database-ownership lock for hours, so a configure that finds it held while
// the guard reports an import defers at once, with status 2 and the import's
// own instructions — not after a five-minute wait, and not as an anonymous
// "another provisioning run". Run with flock(1) exactly as the scripts do,
// against a lock held by a real second process.
const hasFlock = spawnSync('sh', ['-c', 'command -v flock'], { encoding: 'utf8' }).status === 0;

/** Spawns a child that holds `lock` the way import-o19 (or another configure) does. */
function holdLock(lock) {
  const holder = require('node:child_process').spawn('sh', ['-c',
    'exec 9>"$1"; flock 9; echo held; exec sleep 60', 'sh', lock],
  { stdio: ['ignore', 'pipe', 'inherit'] });
  return holder;
}

/** Returns once `lock` is held by someone else; throws if it never is. */
function waitHeld(lock) {
  for (let i = 0; i < 200; i += 1) {
    const probe = spawnSync('sh', ['-c', 'exec 9>"$1"; flock -n 9', 'sh', lock]);
    if (probe.status !== 0) return;
    spawnSync('sleep', ['0.05']);
  }
  throw new Error('the holder never took the lock');
}

/**
 * Runs a postinst's real acquire_provision_lock() in sh, with the guard stubbed
 * by `fnGuard(importRunning)` and the five-minute wait shortened; stdout carries
 * `rc=<status>`.
 */
function postinstAcquire(script, fnGuard, { state, importRunning, waitSeconds }) {
  const acquire = script.match(/acquire_provision_lock\(\) \{[\s\S]*?\n\}/)[0]
    .replace('flock -w 300 9', `flock -w ${waitSeconds} 9`);
  const body = `STATE="${state}"\nPROVISION_LOCK="\${STATE}/.finish-install.lock"\n`
    + `${fnGuard(importRunning)}\n${acquire}\n`
    + 'rc=0; acquire_provision_lock || rc=$?; echo "rc=$rc"';
  return spawnSync('sh', ['-c', body], { encoding: 'utf8', timeout: 30000 });
}

test('a configure defers to an OSCAR 19 import holding the lock, at once and by name', { skip: !hasFlock && 'flock(1) not installed' }, () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-dblock-'));
  const lock = path.join(root, '.finish-install.lock');
  // carlos-emr.postinst: the predicate is o19_import_in_progress(); stub it.
  const emrGuard = (running) => `o19_import_in_progress() { return ${running ? 0 : 1}; }`;
  const holder = holdLock(lock);
  try {
    waitHeld(lock);
    const started = Date.now();
    let result = postinstAcquire(postinst, emrGuard,
      { state: root, importRunning: true, waitSeconds: 20 });
    assert.match(result.stdout, /^rc=2$/m, result.stderr);
    assert.ok(Date.now() - started < 10000, 'it waited for an import that holds the lock for hours');
    assert.match(result.stderr, /OSCAR 19 import is in progress and owns the database/);
    assert.match(result.stderr, /carlos-ctl import-o19 \.\.\. --resume/);
    assert.match(result.stderr, /dpkg-reconfigure carlos-emr/);

    // No import: the ordinary wait-then-defer, naming every possible holder.
    result = postinstAcquire(postinst, emrGuard,
      { state: root, importRunning: false, waitSeconds: 1 });
    assert.match(result.stdout, /^rc=1$/m, result.stderr);
    assert.match(result.stderr, /carlos-ctl import-o19\) held the/);

    // carlos-emr-drugref.postinst asks the shipped guard directly.
    const drugref = read('debian', 'carlos-emr-drugref.postinst');
    const guard = path.join(root, 'guard');
    const drugrefGuard = (running) => {
      fs.writeFileSync(guard, `#!/bin/sh\nexit ${running ? 1 : 0}\n`, { mode: 0o755 });
      return `O19_GUARD="${guard}"\n${drugref.match(/o19_import_holds_database\(\) \{[\s\S]*?\n\}/)[0]}`;
    };
    result = postinstAcquire(drugref, drugrefGuard,
      { state: root, importRunning: true, waitSeconds: 20 });
    assert.match(result.stdout, /^rc=2$/m, result.stderr);
    result = postinstAcquire(drugref, drugrefGuard,
      { state: root, importRunning: false, waitSeconds: 1 });
    assert.match(result.stdout, /^rc=1$/m, result.stderr);
  } finally {
    holder.kill();
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test('a free lock is taken at once and the guard is not consulted for it', { skip: !hasFlock && 'flock(1) not installed' }, () => {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-dblock-'));
  try {
    // A guard that would report an import: with the lock free the configure
    // still takes it, and the import gate further down decides, as before.
    const result = postinstAcquire(postinst,
      () => 'o19_import_in_progress() { echo consulted >&2; return 0; }',
      { state: root, importRunning: true, waitSeconds: 1 });
    assert.match(result.stdout, /^rc=0$/m, result.stderr);
    assert.doesNotMatch(result.stderr, /consulted/);
  } finally {
    fs.rmSync(root, { recursive: true, force: true });
  }
});

test('an import holding the lock defers like the import gate: no marker, no migration, no start', () => {
  // Status 2 sets O19_IMPORT_HOLDS_LOCK, and the lock-not-held branch then
  // clears MIGRATION_OK (no Flyway, no start) WITHOUT recording an unfinished
  // install: what is owed is the import's, and a marker would have the boot
  // provisioner run bootstrap-admin and the rest against the imported schema.
  assert.match(postinst,
    /acquire_provision_lock \|\| provision_lock_rc=\$\?\n\s+if \[ "\$\{provision_lock_rc\}" != 0 \]; then\n\s+PROVISION_LOCK_HELD=0\n\s+fi\n\s+if \[ "\$\{provision_lock_rc\}" = 2 \]; then\n\s+O19_IMPORT_HOLDS_LOCK=1/);
  const branch = postinst.match(/if \[ "\$\{PROVISION_LOCK_HELD\}" = 0 \]; then\n\s+MIGRATION_OK=0\n[\s\S]*?\n\s+elif o19_import_in_progress; then/)[0];
  assert.match(branch, /if \[ "\$\{O19_IMPORT_HOLDS_LOCK\}" = 0 \]; then\n\s+mark_incomplete "another provisioning run held the provisioning lock"/);
  // Initialised before use: dpkg passes the caller's environment through.
  assert.ok(postinst.indexOf('O19_IMPORT_HOLDS_LOCK=0') < postinst.indexOf('acquire_provision_lock ||'));
  assert.ok(postinst.indexOf('provision_lock_rc=0') < postinst.indexOf('acquire_provision_lock ||'));
  // The DrugRef configure refuses with the import's instructions.
  const drugref = read('debian', 'carlos-emr-drugref.postinst');
  assert.match(drugref, /if \[ "\$\{provision_lock_rc\}" = 2 \]; then[\s\S]*?OSCAR 19 import is in progress[\s\S]*?exit 1/);
  assert.ok(drugref.indexOf('acquire_provision_lock || provision_lock_rc=$?') <
    drugref.indexOf('carlos-ctl db-users'));
});

test('configure removes only the stock nginx symlink before its first configuration test', () => {
  const start = postinst.indexOf('        if ! retire_nginx_default_site; then');
  const end = postinst.indexOf('        unset CARLOS_CONFIGURE_FIRST_RUN', start);
  assert.ok(start >= 0 && end > start);
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-nginx-order-'));
  try {
    for (const [kind, locked, initStatus, incomplete, migrated, expectedStatus, setupStatus = 0] of [
      ['symlink', true, 0, false, false, 0],
      ['file', true, 0, true, false, 1],
      ['absent', true, 0, true, false, 0, 2],
      ['absent', true, 1, true, false, 1],
      ['absent', true, 1, true, true, 0],
      ['symlink', false, 0, false, false, 0],
    ]) {
      const nginx = path.join(root, kind + '-' + locked + '-' + initStatus + '-' + migrated);
      const enabled = path.join(nginx, 'sites-enabled');
      fs.mkdirSync(enabled, {recursive: true});
      const target = path.join(nginx, 'sites-available', 'default');
      fs.mkdirSync(path.dirname(target));
      fs.writeFileSync(target, 'listen [::]:80 default_server;\n');
      const defaultSite = path.join(enabled, 'default');
      if (kind === 'symlink') fs.symlinkSync(target, defaultSite);
      if (kind === 'file') fs.writeFileSync(defaultSite, 'administrator site\n');
      const cleanup = postinst.match(/\nretire_nginx_default_site\(\) \{[\s\S]*?\n\}/)[0];
      const block = isolateCdsSetup(cleanup + '\n' + postinst.slice(start, end), setupStatus)
        .replaceAll('/etc/nginx', nginx);
      const bin = path.join(nginx, 'bin');
      fs.mkdirSync(bin);
      if (migrated) fs.writeFileSync(path.join(nginx, '.legacy-chart-filters-disabled'), '');
      const digest = crypto.createHash('md5').update(fs.readFileSync(target)).digest('hex'); // nosemgrep: javascript.node-stdlib.cryptography.crypto-weak-algorithm.crypto-weak-algorithm -- fixture must match dpkg's Conffiles MD5 format
      fs.writeFileSync(path.join(bin, 'dpkg-query'), `#!/bin/sh\nprintf ' ${target} ${digest}\\n'\n`, {mode: 0o755});
      fs.writeFileSync(path.join(bin, 'carlos-ctl'), '#!/bin/sh\n'
        + '[ "$1" = init-config ] || exit 2\n'
        + 'printf "init-config\\n"\n'
        + '[ ! -e "$CARLOS_TEST_DEFAULT_SITE" ] || exit 1\n'
        + 'exit "$CARLOS_TEST_INIT_STATUS"\n', {mode: 0o755});
      const script = 'set -e\nPROVISION_LOCK_HELD=' + (locked ? '1' : '0') + '\n'
        + 'STATE="$CARLOS_TEST_NGINX"\nSHARE="$STATE"\nPROPERTIES="$STATE/carlos.properties"\n'
        + 'python3() { if [ "$1" = - ]; then command python3 "$@"; return; fi; [ "$1" = "$SHARE/disable-legacy-chart-filters.py" ]; }\n'
        + 'free_front_door() { :; }\nwith_kept_properties() { "$@"; }\n'
        + 'mark_incomplete() { printf "incomplete\\n"; }\n'
        + block;
      const result = spawnSync('sh', ['-c', script], {
        encoding: 'utf8',
        env: {...process.env, PATH: bin + path.delimiter + process.env.PATH,
          CARLOS_TEST_NGINX: nginx, CARLOS_TEST_DEFAULT_SITE: defaultSite, CARLOS_TEST_INIT_STATUS: String(initStatus)},
      });
      assert.equal(result.stdout.includes('init-config'), locked);
      const setupExpected = locked && kind !== 'file' && initStatus === 0;
      assert.equal(result.stdout.includes('cds-setup repair-setup'), setupExpected);
      if (setupExpected) assert.match(result.stdout, /init-config\ncds-setup repair-setup\n/);
      if (setupStatus !== 0) assert.match(result.stderr, /carlos-ctl cds-export setup-status/);
      assert.equal(result.status, expectedStatus, result.stderr);
      assert.equal(result.stdout.includes('incomplete'), incomplete, JSON.stringify({kind, locked, initStatus, result}));
      if (expectedStatus === 1) {
        assert.doesNotMatch(result.stderr, /The install continues/);
        assert.match(result.stderr, /sudo dpkg --configure -a/);
      } else if (locked && initStatus !== 0) {
        assert.match(result.stderr, /The install continues/);
        assert.match(result.stderr, /carlos-ctl init-config/);
      }
      assert.equal(fs.existsSync(defaultSite), kind === 'file');
      assert.equal(fs.readFileSync(target, 'utf8'), 'listen [::]:80 default_server;\n');
      if (kind === 'file') assert.equal(fs.readFileSync(defaultSite, 'utf8'), 'administrator site\n');
    }
  } finally { fs.rmSync(root, {recursive: true, force: true}); }
});

test('port conflict recovery requires an explicit true debconf answer', () => {
  assert.match(read('debian', 'carlos-emr.templates'),
    /Template: carlos-emr\/stop-port-conflicts\nType: boolean\nDefault: false\n/);
  const fn = postinst.match(/free_front_door\(\) \{[\s\S]*?\n\}/)[0]
    .replaceAll('/run/systemd/system', '/tmp');
  for (const answer of ['false', 'true', '', 'unexpected', 'unavailable']) {
    const get = answer === 'unavailable' ? 'return 1' : `RET='${answer}'`;
    const result = spawnSync('sh', ['-c', `set -eu
systemctl() { echo failed; }
configured_bind_ip() { echo 127.0.0.1; }
host_conflicts() {
  if [ "$2" = --plan ]; then printf '%s\\n' 'will-stop: apache2.service' 'will-stop-unit: apache2.service';
  elif [ "$2" = --approved ] && [ "$3" = apache2.service ]; then echo 'stopped: apache2.service'; fi
}
db_subst() { :; }
db_fset() { :; }
db_input() { :; }
db_go() { :; }
db_get() { ${get}; }
join_lines() { cat; }
log_action() { :; }
${fn}
free_front_door ''
printf '%s' "$FRONT_DOOR_FREED"
`], {encoding: 'utf8'});
    assert.equal(result.status, 0, result.stderr);
    assert.equal(result.stdout.includes('apache2.service'), answer === 'true', answer);
  }
});
