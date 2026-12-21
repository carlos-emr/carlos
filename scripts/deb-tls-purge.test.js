// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 CARLOS Contributors
const { test } = require('node:test');
const assert = require('node:assert/strict');
const { spawnSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');

const read = name => fs.readFileSync(path.join(__dirname, '..', 'debian', name), 'utf8');
const postinst = read('carlos-emr.postinst');
const postrm = read('carlos-emr.postrm');
const cert = read('assets/bin/carlos-emr-cert');

function block(text, start, end) {
  const i = text.indexOf(start);
  const j = text.indexOf(end, i + start.length);
  assert.ok(i >= 0 && j > i, start);
  return text.slice(i, j);
}

function fixture(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-tls-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  fs.mkdirSync(path.join(dir, 'tls'));
  return (commands, ...args) => {
    const result = spawnSync('bash', ['-euc', commands, '_', ...args], {
      cwd: dir, encoding: 'utf8', env: { PATH: process.env.PATH, CONF_DIR: dir }
    });
    assert.equal(result.status, 0, result.stderr + result.stdout);
    return result.stdout.trim();
  };
}

// Run the real certificate functions and maintainer decisions in a private
// directory. No service, ACME endpoint, debconf or database is contacted.
const helpers = block(cert, 'TLS_DIR=', 'case "${1:-status}" in') + `
install() { command install -d "\${@: -1}"; }
fix_perms() { :; }
reload_nginx() { :; }
set_stapling() { :; }
certbot() { echo "certbot $*"; }
certificate() {
  case "$1" in
    selfsigned) cmd_selfsigned ;;
    manual) cmd_manual ;;
    acme) echo "issued $2"; echo acme > "$MODE_FILE" ;;
    *) exit 2 ;;
  esac
}
db_get() { case "$1" in
    carlos-emr/tls-mode) RET="$CHOICE" ;;
    carlos-emr/acme-email) RET="\${EMAIL-admin@example.invalid}" ;;
    *) exit 3 ;;
esac; }
`;
const configure = block(postinst, 'FIRST_TLS=0', 'case "$1" in') +
  block(postinst, '        db_get carlos-emr/tls-mode', '        db_get carlos-emr/reset-seed-admin') +
  block(postinst, '        cert_failed() {', '        # --- nginx ---');
const issue = block(postinst, '    # Only issue against', '    db_get carlos-emr/reset-seed-admin');
const local = body => body.replaceAll('/usr/lib/carlos-emr/carlos-emr-cert', 'certificate');

for (const choice of ['manual', 'selfsigned', 'acme']) {
  test(`first installation with ${choice} uses a placeholder and issues only on explicit ACME`, t => {
    const output = fixture(t)(helpers + `
CHOICE="$1"
FRESH_ENV=1
${local(configure + issue)}
test -s "$FULLCHAIN" && test -s "$PRIVKEY"
echo "effective $(current_mode)"
`, choice);
    assert.equal(output.includes('issued admin@example.invalid'), choice === 'acme');
    assert.match(output, choice === 'acme' ? /effective acme/ : /effective selfsigned/);
  });

  test(`upgrade and timer respect recorded ${choice} despite stale answers`, t => {
    const output = fixture(t)(helpers + `
cmd_selfsigned
echo "$1" > "$MODE_FILE"
before="$(sha256sum "$FULLCHAIN" "$PRIVKEY" "$MODE_FILE")"
FRESH_ENV=0
CHOICE=acme
${local(configure + issue)}
CHOICE=manual
${local(configure + issue)}
cmd_renew
test "$before" = "$(sha256sum "$FULLCHAIN" "$PRIVKEY" "$MODE_FILE")"
`, choice, '1.0');
    assert.doesNotMatch(output, /^issued /m);
    assert.equal(output.includes('certbot renew --quiet --cert-name localhost'), choice === 'acme');
  });
}

test('operator adoption during configure, existing files and upgrades preclude late issuance', t => {
  const output = fixture(t)(helpers + `
FRESH_ENV=1
CHOICE=acme
${local(configure)}
test -n "$ACME_PLACEHOLDER"
test "$(current_mode)" = selfsigned
cmd_manual
${local(issue)}
${local(configure + issue)}
set -- configure 1.0
${local(configure + issue)}
test "$(current_mode)" = manual
`);
  assert.doesNotMatch(output, /^issued /m);
});

test('an expiring CA-issued pair awaiting adoption survives init-config and renewal', t => {
  fixture(t)(helpers + `
openssl req -x509 -newkey rsa:2048 -nodes -keyout ca.key -out ca.pem -days 30 -subj /CN=TestCA
openssl req -newkey rsa:2048 -nodes -keyout "$PRIVKEY" -out site.csr -subj /CN=site.invalid
openssl x509 -req -days 1 -in site.csr -CA ca.pem -CAkey ca.key -set_serial 1 -out "$FULLCHAIN"
echo selfsigned > "$MODE_FILE"
before="$(sha256sum "$FULLCHAIN" "$PRIVKEY")"
cmd_selfsigned
cmd_renew
test "$before" = "$(sha256sum "$FULLCHAIN" "$PRIVKEY")"
`);
});

test('config seeds the current manual mode on reconfiguration', t => {
  const selection = block(read('carlos-emr.config'), '# The operator can switch', 'db_input high carlos-emr/tls-mode');
  const output = fixture(t)('echo manual > tls/mode\ndb_set() { echo "$*"; }\n' + selection);
  assert.equal(output, 'carlos-emr/tls-mode manual');
});

for (const [assignment, expected] of [['', 'carlos'], ['""clinic_1""', 'clinic_1'], ['bad-name', 'carlos']]) {
  test(`purge probes ${expected} after removing the environment file (${assignment || 'default'})`, t => {
    const capture = block(postrm, '        O19_DBNAME=""', "        # The eForm render browser's settings");
    const probe = block(postrm, '        O19_DB=unknown', "        cat >&2 <<'NOTICE'");
    const output = fixture(t)(`
printf 'CARLOS_DB_NAME=earlier\\nCARLOS_DB_NAME=%s\\n' "$1" > carlos-emr.env
mariadb() { echo "$*" > query; echo "$2"; }
${capture}
test ! -e carlos-emr.env
${probe}
test "$O19_DB" = present
cat query
`, assignment);
    assert.ok(output.includes("SCHEMA_NAME = '" + expected + "'"));
  });
}
