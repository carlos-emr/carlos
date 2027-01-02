/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const harness = require('./lib/playwright-harness');

const {
  SkipCheck, assertStrictPage, createRecorder, createSqlRunner, isLocalTlsTarget,
  parseMysqlBatchOutput, readConfig, relabelStrictPage, runCheck, sqlString, unescapeMysqlBatchValue,
  wirePage, wireStrictPage, withExpectedDialogs,
} = harness;

/** A page double that lets a test deliver the events Playwright would. */
function fakePage() {
  const handlers = {};
  return {
    on(event, handler) { (handlers[event] = handlers[event] || []).push(handler); },
    emit(event, payload) { return Promise.all((handlers[event] || []).map((handler) => handler(payload))); },
    handlers,
  };
}

const consoleMessage = (type, text, location = {}) => ({
  type: () => type, text: () => text, location: () => location,
});
const response = (options) => ({
  url: () => options.url,
  status: () => options.status,
  headers: () => ({ 'content-type': options.contentType || '' }),
  request: () => ({ method: () => options.method || 'GET', resourceType: () => options.resourceType || 'document' }),
});

test('mysql -B output is unescaped, so text containing a backslash compares equal', () => {
  // docs/ui-tests/clinical-workflow-browser-checks.md: a column holding a
  // backslash comes back with it doubled. Every private sql() copy skipped this.
  assert.equal(unescapeMysqlBatchValue('a\\\\_b'), 'a\\_b');
  assert.equal(unescapeMysqlBatchValue('line\\nnext'), 'line\nnext');
  assert.equal(unescapeMysqlBatchValue('col\\tsep'), 'col\tsep');
  assert.equal(unescapeMysqlBatchValue('NULL'), null);
  assert.equal(unescapeMysqlBatchValue('plain'), 'plain');
  // One left-to-right pass: an escaped backslash is not re-read as an escape.
  assert.equal(unescapeMysqlBatchValue('\\\\n'), '\\n');
});

test('mysql -B rows split on tabs and newlines and tolerate an empty result', () => {
  assert.deepEqual(parseMysqlBatchOutput('1\tPW_X\n2\tPW_Y\n'), [['1', 'PW_X'], ['2', 'PW_Y']]);
  assert.deepEqual(parseMysqlBatchOutput(''), []);
  assert.deepEqual(parseMysqlBatchOutput('\n'), []);
});

test('sqlString escapes quotes and backslashes in fixture literals', () => {
  assert.equal(sqlString("O'Brien"), "'O''Brien'");
  assert.equal(sqlString('a\\b'), "'a\\\\b'");
});

test('insertId reads LAST_INSERT_ID in the same call and refuses a missing id', () => {
  const queries = [];
  const runner = (answer) => ({ value(query) { queries.push(query); return answer; } });
  assert.equal(harness.insertId(runner('42'), 'INSERT INTO t(a) VALUES(1)', 'row'), '42');
  assert.equal(queries[0], 'INSERT INTO t(a) VALUES(1); SELECT LAST_INSERT_ID()');
  for (const answer of [null, '', '0', 'abc', '-3']) {
    assert.throws(() => harness.insertId(runner(answer), 'INSERT INTO t(a) VALUES(1)', 'probe'),
      /The owned probe fixture was not created/);
  }
});

test('bound insertId reads its generated key from the INSERT connection without interpolating values', () => {
  const calls = [];
  const runner = createSqlRunner({ host: '127.0.0.1', password: 'secret' }, {
    exec: (_file, args) => { calls.push(args.at(-1)); return '42\n'; }, env: {},
  });
  try {
    const query = 'INSERT INTO synthetic_only(label) VALUES(?)';
    const label = "FAKE O'Brien; -- 雪";
    assert.equal(harness.insertId(runner, query, 'row', [label]), '42');
    assert.equal(calls.length, 1, 'the generated key must use the same CLI connection');
    assert.match(calls[0], /EXECUTE carlos_pw_statement USING @carlos_pw_arg_0; DEALLOCATE PREPARE carlos_pw_statement; SELECT LAST_INSERT_ID\(\)$/);
    assert.doesNotMatch(calls[0], /O'Brien|雪/);
    const encoded = [...calls[0].matchAll(/CONVERT\(X'([a-f0-9]*)' USING utf8mb4\)/g)]
      .map(match => Buffer.from(match[1], 'hex').toString('utf8'));
    assert.deepEqual(encoded, [query, label]);
  } finally { runner.dispose(); }
  assert.throws(() => harness.insertId({ insertId: () => '0' }, 'INSERT INTO t VALUES(?)', 'row', ['x']), /not created/);
});

test('a large bound fixture transaction stays on one connection and keeps SQL out of argv', () => {
  const calls = [];
  const runner = createSqlRunner({ host: '127.0.0.1', password: 'secret' }, {
    exec: (_file, args, options) => {
      if (args.some(arg => Buffer.byteLength(arg) >= 128 * 1024)) {
        throw Object.assign(new Error('argument too large'), { code: 'E2BIG' });
      }
      calls.push({ args, options });
      return '';
    }, env: {},
  });
  const statements = Array.from({ length: 1500 }, (_, row) => ({
    query: 'DELETE FROM synthetic_only WHERE owner_id=?', parameters: [row + 1],
  }));
  try {
    runner.transaction(statements);
    assert.equal(calls.length, 1);
    assert.equal(calls[0].args.includes('-e'), false);
    assert.ok(calls[0].args.includes('--skip-force'));
    const input = calls[0].options.input;
    assert.ok(Buffer.byteLength(input) > 128 * 1024);
    assert.equal(input.match(/EXECUTE carlos_pw_statement USING/g).length, statements.length);
    assert.match(input, /^START TRANSACTION;/);
    assert.match(input, /; COMMIT;\n$/);
  } finally { runner.dispose(); }
});

test('TLS verification is only waived for a demonstrably local target (issue #3598)', () => {
  for (const host of ['localhost', '127.0.0.1', '::1', '10.1.2.3', '192.168.0.9', '172.16.0.1']) {
    assert.equal(isLocalTlsTarget(host), true, `${host} should count as local`);
  }
  for (const host of ['example.com', 'carlos.example.org', '8.8.8.8', '172.32.0.1']) {
    assert.equal(isLocalTlsTarget(host), false, `${host} must not waive certificate checks`);
  }
});

test('readConfig waives certificate checks for a loopback target and not for a remote one', () => {
  const local = readConfig({ env: { BASE_URL: 'http://127.0.0.1:8080/carlos' } });
  assert.equal(local.ignoreHTTPSErrors, true);
  const remote = readConfig({ env: { BASE_URL: 'https://carlos.example.org/carlos', ALLOW_NON_LOCAL_BASE_URL: 'true' } });
  assert.equal(remote.ignoreHTTPSErrors, false);
});

test('readConfig supplies the devcontainer defaults and the documented aliases', () => {
  const config = readConfig({ env: {} });
  assert.equal(config.testUser, 'carlosdoc');
  assert.equal(config.testPin, '2026');
  assert.equal(config.mysql.database, 'carlos');
  assert.equal(config.expectFrontDoor, false);
  const aliased = readConfig({ env: { CARLOS_USER: 'someone', CHROMIUM_PATH: '/x/chrome' } });
  assert.equal(aliased.testUser, 'someone');
  assert.equal(aliased.chromePath, '/x/chrome');
});

test('context locale options cannot override the configured TLS verification policy', async () => {
  let actual;
  const browser = { newContext: async (options) => { actual = options; return options; } };
  const config = readConfig({ env: { BASE_URL: 'https://carlos.example.org/carlos', ALLOW_NON_LOCAL_BASE_URL: 'true' } });
  await harness.newContext(browser, config, { locale: 'fr-CA', ignoreHTTPSErrors: true });
  assert.equal(actual.locale, 'fr-CA');
  assert.equal(actual.ignoreHTTPSErrors, false);
});

test('a missing required variable is a SkipCheck, not a failure (issue #3313)', () => {
  assert.throws(
    () => readConfig({ env: {}, require: ['EFORM_CORPUS_DIR'] }),
    (error) => error instanceof SkipCheck && /EFORM_CORPUS_DIR/.test(error.message),
  );
  assert.doesNotThrow(() => readConfig({ env: { EFORM_CORPUS_DIR: '/tmp/corpus' }, require: ['EFORM_CORPUS_DIR'] }));
});

test('the sql runner keeps the password out of argv and removes its option file', () => {
  const calls = [];
  const runner = createSqlRunner(
    { host: '127.0.0.1', user: 'root', password: 'sup3r-secret', database: 'carlos' },
    { exec: (file, args) => { calls.push({ file, args }); return '7\n'; }, env: {} },
  );
  assert.equal(runner.value('SELECT 7'), '7');
  const [call] = calls;
  assert.equal(call.file, 'mysql');
  assert.ok(!call.args.some((argument) => argument.includes('sup3r-secret')), 'the password must never reach argv');
  const optionArgument = call.args.find((argument) => argument.startsWith('--defaults-extra-file='));
  const optionFile = optionArgument.slice('--defaults-extra-file='.length);
  assert.equal((fs.statSync(optionFile).mode & 0o777), 0o600);
  assert.match(fs.readFileSync(optionFile, 'utf8'), /sup3r-secret/);
  runner.dispose();
  assert.equal(fs.existsSync(optionFile), false, 'dispose must remove the credential file');
});

test('bound SQL keeps query placeholders separate from hostile and Unicode parameter text', () => {
  const calls = [];
  const runner = createSqlRunner({ host: '127.0.0.1', password: 'secret' }, {
    exec: (file, args) => { calls.push(args.at(-1)); return '7\n'; }, env: {},
  });
  const query = 'SELECT ? AS text_value, ? AS absent, ? AS enabled, ? AS amount';
  const hostile = "O'Brien\\path; DROP TABLE drugs; -- 雪\nnext";
  try {
    assert.equal(runner.value(query, [hostile, null, false, 1.5]), '7');
    assert.match(calls[0], /PREPARE carlos_pw_statement FROM @carlos_pw_query/);
    assert.match(calls[0], /EXECUTE carlos_pw_statement USING @carlos_pw_arg_0,@carlos_pw_arg_1,@carlos_pw_arg_2,@carlos_pw_arg_3/);
    assert.doesNotMatch(calls[0], /DROP TABLE|O'Brien|雪/);
    const encoded = [...calls[0].matchAll(/CONVERT\(X'([a-f0-9]*)' USING utf8mb4\)/g)]
      .map(match => Buffer.from(match[1], 'hex').toString('utf8'));
    assert.deepEqual(encoded, [query, hostile]);
    assert.match(calls[0], /SET @carlos_pw_arg_1=NULL; SET @carlos_pw_arg_2=0; SET @carlos_pw_arg_3=1.5/);
    assert.deepEqual(runner.rows('SELECT ?', ['']), [['7']]);
    runner.execute('DELETE FROM synthetic_only WHERE id=?', ['123']);
    assert.equal(calls.length, 3, 'each API must execute its bound statement in one connection');
  } finally { runner.dispose(); }
});

test('bound SQL rejects unsupported values before invoking mysql', () => {
  let calls = 0;
  const runner = createSqlRunner({ host: '127.0.0.1', password: 'secret' }, {
    exec: () => { calls++; return ''; }, env: {},
  });
  try {
    for (const value of [undefined, {}, [], NaN, Infinity, -Infinity]) {
      assert.throws(() => runner.value('SELECT ?', [value]), /Bound SQL values must be/);
    }
    assert.throws(() => runner.value('SELECT ?', 'not an array'), /parameter array/);
    assert.equal(calls, 0);
  } finally { runner.dispose(); }
});

test('bound SQL errors withhold the query and its values', () => {
  const runner = createSqlRunner({ host: '127.0.0.1', password: 'secret' }, {
    exec: () => { const error = new Error('PRIVATE_VALUE SELECT patient'); error.status = 1; throw error; }, env: {},
  });
  try {
    assert.throws(() => runner.value('SELECT ?', ['PRIVATE_VALUE']), error => {
      assert.match(error.message, /database query failed \(mysql exit 1\)/);
      assert.doesNotMatch(error.message, /PRIVATE_VALUE|SELECT|patient/);
      return true;
    });
  } finally { runner.dispose(); }
});

test('the sql runner refuses a non-loopback host without the explicit opt-in', () => {
  assert.throws(
    () => createSqlRunner({ host: 'db.example.com', password: 'x' }, { exec: () => '', env: {} }),
    /non-loopback MYSQL_HOST/,
  );
});

test('wireStrictPage fails the check on the JavaScript signals nothing asserted before', async () => {
  const recorder = createRecorder();
  const page = fakePage();
  wireStrictPage(page, 'chart', recorder, { baseline: [] });

  await page.emit('pageerror', new TypeError('getSomething is not a function'));
  await page.emit('console', consoleMessage('error', 'ReferenceError: contextPath is not defined'));
  // issue #3313 item 3: a script answered as text/html is an error page where code
  // should be, so the editor never initialises.
  await page.emit('response', response({
    url: 'https://host/carlos/eform/displayImage.do?imagefile=stamps.js', status: 200, contentType: 'text/html;charset=UTF-8', resourceType: 'script',
  }));
  await page.emit('requestfailed', {
    url: () => 'https://host/carlos/js/app.js', resourceType: () => 'script', failure: () => ({ errorText: 'net::ERR_ABORTED' }),
  });

  assert.equal(recorder.pageErrors.length, 1);
  assert.equal(recorder.consoleIssues.length, 1);
  assert.equal(recorder.badResponses.length, 1);
  assert.match(recorder.badResponses[0].reason, /text\/html/);
  assert.equal(recorder.requestFailures.length, 1);
  assert.throws(() => assertStrictPage(recorder), /JavaScript-layer problem/);
});

test('an unanswered confirm() is a finding, and an expected one is not', async () => {
  const strict = createRecorder();
  const strictPage = fakePage();
  wireStrictPage(strictPage, 'delete', strict, { baseline: [] });
  await strictPage.emit('dialog', { type: () => 'confirm', message: () => 'Delete?', dismiss: async () => {} });
  assert.equal(strict.unexpectedDialogs.length, 1);
  assert.throws(() => assertStrictPage(strict), /unexpected confirm dialog/);

  const expected = createRecorder();
  const expectedPage = fakePage();
  let accepted = false;
  wireStrictPage(expectedPage, 'delete', expected, {
    baseline: [],
    dialogHandler: async (dialog) => { accepted = true; await dialog.accept(); },
  });
  await expectedPage.emit('dialog', { type: () => 'confirm', message: () => 'Delete?', accept: async () => {} });
  assert.equal(accepted, true);
  assert.equal(expected.unexpectedDialogs.length, 0);
  assert.equal(expected.dialogs.length, 1);
});

test('the console baseline suppresses only its listed legacy defects', async () => {
  const recorder = createRecorder();
  const page = fakePage();
  wireStrictPage(page, 'rx', recorder);
  // #3578, on the baseline: tolerated until the issue closes.
  await page.emit('pageerror', new TypeError("Cannot set properties of null at expandPreview (preview.js:12)"));
  assert.equal(recorder.pageErrors.length, 0);
  // Anything else is the finding.
  await page.emit('pageerror', new TypeError('somethingNew is not a function'));
  assert.equal(recorder.pageErrors.length, 1);
});

test('every console-baseline entry names where its removal is tracked', () => {
  const baseline = JSON.parse(fs.readFileSync(path.join(__dirname, 'lib', 'console-baseline.json'), 'utf8'));
  assert.ok(baseline.allow.length > 0);
  for (const entry of baseline.allow) {
    assert.ok(entry.match, 'an entry needs a match');
    assert.ok(entry.issue, `${entry.match} must name the issue or doc that tracks removing it`);
    assert.ok(entry.note && entry.note.length > 40, `${entry.match} must explain the defect`);
  }
});

test('baseline entries are literal substrings, never compiled patterns', () => {
  // Semgrep's detect-non-literal-regexp flagged the earlier new RegExp(entry.pattern)
  // four times. Nothing the baseline needs is a pattern, so the construct is gone
  // rather than suppressed: a committed pathological regex would have hung a check
  // instead of failing it.
  const source = fs.readFileSync(path.join(__dirname, 'lib', 'playwright-harness.js'), 'utf8');
  assert.doesNotMatch(source, /new RegExp\(/, 'the harness must not build a regex at runtime');
});

test('a baseline entry that is too short, or looks like a regex, is refused at load', () => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-baseline-'));
  const write = (allow) => {
    const file = path.join(directory, `b${Math.random().toString(36).slice(2)}.json`);
    fs.writeFileSync(file, JSON.stringify({ allow }));
    return file;
  };
  const good = { match: 'expandPreview', issue: '#1', note: 'x'.repeat(50) };

  // Short fragments blanket-suppress far more than the one defect they name.
  assert.throws(
    () => harness.loadConsoleBaseline(write([{ ...good, match: 'null' }])),
    /too short to identify one defect/,
  );
  // A regex added by mistake would otherwise match nothing and silently stop working.
  assert.throws(
    () => harness.loadConsoleBaseline(write([{ ...good, match: 'expand.*Preview' }])),
    /looks like a regular expression/,
  );
  assert.throws(
    () => harness.loadConsoleBaseline(write([{ match: 'expandPreview', issue: '#1' }])),
    /needs a match, the issue/,
  );
  assert.equal(harness.loadConsoleBaseline(write([good])).length, 1);
  fs.rmSync(directory, { recursive: true, force: true });
});

test('legacy wirePage records exactly what it recorded before the harness landed', async () => {
  // 75 checks call wirePage. Migrating one to the strict contract must be a
  // reviewed change to that check, not a new failure mode arriving underneath it.
  const recorder = createRecorder();
  const page = fakePage();
  wirePage(page, 'legacy', recorder);
  await page.emit('response', response({
    url: 'https://host/x.js', status: 200, contentType: 'text/html', resourceType: 'script',
  }));
  await page.emit('requestfailed', {
    url: () => 'https://host/y.js', resourceType: () => 'script', failure: () => ({ errorText: 'boom' }),
  });
  let dismissed = false;
  await page.emit('dialog', { type: () => 'confirm', message: () => 'Delete?', dismiss: async () => { dismissed = true; } });
  assert.equal(dismissed, true, 'the shared fallback must dismiss an unhandled legacy dialog');
  assert.deepEqual(recorder.badResponses, []);
  assert.deepEqual(recorder.requestFailures, []);
  assert.deepEqual(recorder.unexpectedDialogs, []);
  // A real 4xx is still recorded, exactly as before.
  await page.emit('response', response({ url: 'https://host/z', status: 500, resourceType: 'document' }));
  assert.equal(recorder.badResponses.length, 1);
});

test('legacy custom dialog handlers own recording while strict handlers retain their audit trail', async () => {
  const recorder = createRecorder();
  const page = fakePage();
  wirePage(page, 'allergy', recorder, async (dialog, entry) => {
    if (entry.text === 'Expected custom allergy') await dialog.accept();
    else { recorder.dialogs.push(entry); await dialog.dismiss(); }
  });
  let accepted = false;
  await page.emit('dialog', { type: () => 'confirm', message: () => 'Expected custom allergy',
    accept: async () => { accepted = true; } });
  assert.equal(accepted, true);
  assert.deepEqual(recorder.dialogs, []);
  await page.emit('dialog', { type: () => 'alert', message: () => 'Unexpected failure', dismiss: async () => {} });
  assert.deepEqual(recorder.dialogs.map(entry => entry.text), ['Unexpected failure']);
});

test('runCheck reports PASS/FAIL/SKIP with the exit code the runner distinguishes', async () => {
  const lines = [];
  const stdout = { log: (line) => lines.push(line) };

  const passed = { exitCode: null, env: {}, on() {}, removeListener() {} };
  await runCheck({ name: 'ok', run: async () => 'value', stdout, processRef: passed });
  assert.equal(passed.exitCode, 0);
  assert.match(lines[0], /^PASS ok$/);

  const failed = { exitCode: null, env: {}, on() {}, removeListener() {} };
  await runCheck({ name: 'bad', run: async () => { throw new Error('the row was not written'); }, stdout, processRef: failed });
  assert.equal(failed.exitCode, 1);
  assert.match(lines[1], /^FAIL bad -- the row was not written$/);

  const skipped = { exitCode: null, env: {}, on() {}, removeListener() {} };
  await runCheck({ name: 'nofixture', run: async () => { throw new SkipCheck('EFORM_CORPUS_DIR is not set'); }, stdout, processRef: skipped });
  assert.equal(skipped.exitCode, 2, 'a missing fixture is a skip, not a failure');
  assert.match(lines[2], /^SKIP nofixture/);
});

test('runCheck always runs cleanup, and a cleanup failure is never silent', async () => {
  const lines = [];
  const stdout = { log: (line) => lines.push(line) };
  let cleaned = false;
  const afterThrow = { exitCode: null, env: {}, on() {}, removeListener() {} };
  await runCheck({
    name: 'seeded',
    run: async () => { throw new Error('assertion failed'); },
    cleanup: async () => { cleaned = true; },
    stdout,
    processRef: afterThrow,
  });
  assert.equal(cleaned, true, 'fixtures must be removed even when the body threw');

  const cleanupBroke = { exitCode: null, env: {}, on() {}, removeListener() {} };
  await runCheck({
    name: 'leaky',
    run: async () => 'fine',
    cleanup: async () => { throw new Error('DELETE failed'); },
    stdout,
    processRef: cleanupBroke,
  });
  assert.equal(cleanupBroke.exitCode, 1, 'a check that leaves its rows behind has not passed');
  assert.match(lines[lines.length - 1], /cleanup failed: DELETE failed/);
});

test('runCheck writes a machine-readable result when RESULT_JSON is set', async () => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-runcheck-'));
  const resultPath = path.join(directory, 'result.json');
  const processRef = { exitCode: null, env: { RESULT_JSON: resultPath }, on() {}, removeListener() {} };
  await runCheck({ name: 'recorded', run: async () => null, stdout: { log() {} }, processRef });
  const written = JSON.parse(fs.readFileSync(resultPath, 'utf8'));
  assert.equal(written.name, 'recorded');
  assert.equal(written.outcome, 'PASS');
  fs.rmSync(directory, { recursive: true, force: true });
});

test('the harness loads without playwright installed, so CI can unit-test it', () => {
  // CI runs `npm ci --ignore-scripts` with no browser binary. A top-level
  // require('playwright') here would take the whole script-regressions job down.
  const source = fs.readFileSync(path.join(__dirname, 'lib', 'playwright-harness.js'), 'utf8');
  const topLevel = source.split('\nasync function launchBrowser')[0];
  assert.doesNotMatch(topLevel, /require\('playwright'\)/);
});

test('a failing query never carries its own text into the error a run logs', () => {
  // execFileSync folds captured stderr into the thrown error's message, and
  // runCheck logs that message -- so the mysql client's echo of the statement
  // would reach the log, and a statement can carry a patient name or a note.
  const runner = createSqlRunner({ host: '127.0.0.1', password: 'secret' }, {
    exec: () => {
      const error = new Error('Command failed: mysql\nERROR 1064 near \'last_name="Wolowitz"\'');
      error.status = 1;
      error.stderr = 'ERROR 1064 near \'last_name="Wolowitz"\'';
      throw error;
    },
  });
  try {
    assert.throws(() => runner.value('SELECT last_name FROM demographic WHERE demographic_no = 2'), (error) => {
      assert.ok(!/Wolowitz|last_name|SELECT/.test(error.message),
        `the bounded message still leaks the statement: ${error.message}`);
      assert.match(error.message, /database query failed/);
      assert.match(error.message, /mysql exit 1/, 'the exit status is safe and worth keeping');
      return true;
    });
  } finally {
    runner.dispose();
  }
});

test('a timed-out query is reported as a timeout, not as a generic failure', () => {
  // The distinction is the whole point of keeping any detail at all: a timeout
  // means the database is unreachable or wedged, a refusal means the query is
  // wrong, and a run that cannot tell them apart wastes the next hour.
  const runner = createSqlRunner({ host: '127.0.0.1', password: 'secret' }, {
    exec: () => {
      const error = new Error('Command failed');
      error.code = 'ETIMEDOUT';
      throw error;
    },
  });
  try {
    assert.throws(() => runner.value('SELECT 1'), /timed out after 30s/);
  } finally {
    runner.dispose();
  }
});

test('SQL output above Node default stays bounded and preserves the full result', () => {
  const {execFileSync} = require('node:child_process');
  let calls = 0;
  const runner = createSqlRunner({host: '127.0.0.1', password: 'private-password'}, {
    exec: (_file, _args, options) => {
      calls++;
      assert.equal(options.maxBuffer, 8 * 1024 * 1024);
      assert.equal(options.timeout, 30000);
      assert.deepEqual(options.stdio, ['ignore', 'pipe', 'pipe']);
      return execFileSync(process.execPath, ['-e', 'process.stdout.write("x".repeat(2 * 1024 * 1024))'], options);
    },
  });
  try {
    const result = runner.value('SELECT owned_synthetic_catalog');
    assert.equal(result.length, 2 * 1024 * 1024);
    assert.equal(result, 'x'.repeat(2 * 1024 * 1024));
    assert.equal(calls, 1);
  } finally { runner.dispose(); }
});

for (const stream of ['stdout', 'stderr']) test('actual SQL child ' + stream + ' overflow fails once without exposing captured bytes', () => {
  const {execFileSync} = require('node:child_process');
  let calls = 0;
  const runner = createSqlRunner({host: '127.0.0.1', password: 'private-password'}, {
    exec: (_file, _args, options) => {
      calls++;
      const code = 'process.' + stream + '.write("PRIVATE_ROW".repeat(1024 * 1024))';
      return execFileSync(process.execPath, ['-e', code], options);
    },
  });
  try {
    assert.throws(() => runner.execute('SELECT PRIVATE_QUERY'), error => {
      assert.match(error.message, /exceeded its 8MiB output limit/);
      assert.doesNotMatch(error.message, /timed out|PRIVATE_ROW|PRIVATE_QUERY|private-password/);
      assert.equal(error.cause, undefined);
      assert.equal(error.stdout, undefined); assert.equal(error.stderr, undefined);
      return true;
    });
    assert.equal(calls, 1, 'unknown child outcome must never be automatically replayed');
  } finally { runner.dispose(); }
});

for (const code of ['ENOBUFS', 'ERR_CHILD_PROCESS_STDIO_MAXBUFFER']) test(code + ' takes precedence over SIGTERM and redacts exception details', () => {
  const runner = createSqlRunner({host: '127.0.0.1', password: 'secret'}, {
    exec: () => {throw Object.assign(new Error('PRIVATE query and row'), {code, signal: 'SIGTERM',
      stdout: 'PRIVATE row', stderr: 'PRIVATE diagnostic'});},
  });
  try {
    assert.throws(() => runner.rows('PRIVATE QUERY'), error => {
      assert.match(error.message, /8MiB output limit/); assert.doesNotMatch(error.message, /PRIVATE|timed out/);
      assert.equal(error.cause, undefined); return true;
    });
  } finally { runner.dispose(); }
});

test('SIGTERM without a timeout code does not invent a 30s timeout', () => {
  const runner = createSqlRunner({host: '127.0.0.1', password: 'secret'}, {
    exec: () => {throw Object.assign(new Error('PRIVATE interrupted query'), {signal: 'SIGTERM'});},
  });
  try {
    assert.throws(() => runner.value('PRIVATE QUERY'), error => {
      assert.match(error.message, /database query failed/); assert.doesNotMatch(error.message, /PRIVATE|timed out/);
      return true;
    });
  } finally { runner.dispose(); }
});

/*
 * A control can navigate the SAME page instead of opening a popup (the
 * schedule's Search is a same-tab href under the caisi module), so the page a
 * check later asserts against is often the one it logged in on. Before the
 * label became mutable, every caller scoping assertStrictPage to
 * ['patient-search', ...] was scoping to a label nothing had been recorded
 * under: the assertion ran, found nothing, and passed.
 */

test('a relabelled page records new findings under the new label', async () => {
  const recorder = createRecorder();
  const page = fakePage();
  wireStrictPage(page, 'login', recorder);

  await page.emit('pageerror', new Error('before the navigation'));
  assert.equal(recorder.pageErrors[0].label, 'login');

  assert.equal(relabelStrictPage(page, 'patient-search'), true);
  await page.emit('pageerror', new Error('after the navigation'));
  assert.equal(recorder.pageErrors[1].label, 'patient-search');

  // And the scoped assertion now actually sees it, which is the whole point.
  assert.throws(() => assertStrictPage(recorder, ['patient-search']), /after the navigation/);
});

test('an earlier finding keeps the label it was recorded under', () => {
  // Relabelling must not rewrite history: the error that happened on the login
  // page happened there, and a run that says otherwise sends someone to the
  // wrong page.
  const recorder = createRecorder();
  const page = fakePage();
  wireStrictPage(page, 'login', recorder);
  return page.emit('pageerror', new Error('on login')).then(() => {
    relabelStrictPage(page, 'patient-search');
    assert.equal(recorder.pageErrors[0].label, 'login');
  });
});

test('relabelling a page that was never wired reports false rather than pretending', () => {
  assert.equal(relabelStrictPage(fakePage(), 'whatever'), false);
});

test('wiring the same page twice relabels it instead of doubling every finding', async () => {
  // Two listener sets would record every finding twice and, worse, a second
  // dialog listener races the first -- the failure already documented on
  // dialogHandler.
  const recorder = createRecorder();
  const page = fakePage();
  wireStrictPage(page, 'first', recorder);
  wireStrictPage(page, 'second', recorder);
  assert.equal(page.handlers.pageerror.length, 1, 'a second wiring must not add a second listener');
  assert.equal(page.handlers.dialog.length, 1);
  await page.emit('pageerror', new Error('once'));
  assert.equal(recorder.pageErrors.length, 1);
  assert.equal(recorder.pageErrors[0].label, 'second');
});

/*
 * withExpectedDialogs.
 *
 * A check that deliberately triggers a confirm() used to add its own
 * page.on('dialog') listener. Playwright delivers to EVERY listener, so the
 * strict one still recorded the dialog as unexpected -- and assertStrictPage()
 * then failed precisely when the validation under test was working. There is
 * one dialog listener per page, and this is how a step borrows it.
 */
test('an expected dialog is answered and is not recorded as unexpected', async () => {
  const recorder = createRecorder();
  const page = fakePage();
  wireStrictPage(page, 'patient-search', recorder);
  let accepted = false;
  const seen = await withExpectedDialogs(page, async () => {
    await page.emit('dialog', {
      type: () => 'alert',
      message: () => 'Please enter a valid date',
      accept: async () => { accepted = true; },
    });
  });
  assert.equal(accepted, true, 'the expected dialog must still be answered');
  assert.equal(seen.length, 1);
  assert.match(seen[0].text, /valid date/);
  assert.equal(recorder.unexpectedDialogs.length, 0,
    'a dialog the check asked for is not a finding');
  assertStrictPage(recorder, ['patient-search']);
});

test('the strict handler is restored after the step, even when it throws', async () => {
  const recorder = createRecorder();
  const page = fakePage();
  wireStrictPage(page, 'patient-search', recorder);
  await assert.rejects(() => withExpectedDialogs(page, async () => {
    throw new Error('the assertion inside the step failed');
  }), /the assertion inside the step failed/);
  // Back to strict: a dialog raised afterwards is a finding again.
  await page.emit('dialog', { type: () => 'confirm', message: () => 'Delete?', dismiss: async () => {} });
  assert.equal(recorder.unexpectedDialogs.length, 1);
});

test('withExpectedDialogs refuses a page that was never wired', async () => {
  // On an unwired page there is no strict handler to stand in for, so the
  // dialog would go unanswered and the click would hang until the timeout.
  await assert.rejects(() => withExpectedDialogs(fakePage(), async () => {}),
    /needs a page wired by wireStrictPage/);
});

test('a dialog can be dismissed rather than accepted when that is the user path', async () => {
  const recorder = createRecorder();
  const page = fakePage();
  wireStrictPage(page, 'chart', recorder);
  let dismissed = false;
  await withExpectedDialogs(page, async () => {
    await page.emit('dialog', {
      type: () => 'confirm',
      message: () => 'Discard this note?',
      accept: async () => { throw new Error('must not accept'); },
      dismiss: async () => { dismissed = true; },
    });
  }, { accept: false });
  assert.equal(dismissed, true);
  assert.equal(recorder.unexpectedDialogs.length, 0);
});

test('login works through the authentication stages in whatever order they arrive', () => {
  // An enrolled authenticator must approve a forced reset before the reset
  // form appears. First-time enrollment can still follow a password change.
  // Recheck the page after each stage so neither sequence ends prematurely.
  const source = fs.readFileSync(require.resolve('./lib/playwright-harness'), 'utf8');
  const login = source.slice(source.indexOf('async function login'));
  const body = login.slice(0, login.indexOf('\nasync function screenshot'));

  // Both stages are reachable repeatedly, from one loop.
  assert.match(body, /for \(let stage = 0; stage < STAGES; stage \+= 1\)/);
  assert.ok(body.indexOf('loginMfa/i.test(url)') > body.indexOf('for (let stage'),
    'the MFA stage must be inside the loop, not ahead of it');
  assert.ok(body.indexOf('forcepasswordreset/i.test(url)') > body.indexOf('for (let stage'),
    'the reset stage must be inside the loop, not ahead of it');

  // The reset submit must accept the MFA page wherever it lands, or that
  // hand-off is a 30s timeout instead of the next turn of the loop. Login2Action
  // forwards the challenge in place at /forcepasswordresetSubmit, so the stage
  // waits for the main frame to navigate rather than for a list of URLs.
  const resetStage = body.slice(body.indexOf('forcepasswordreset/i.test(url)'));
  const resetSubmit = resetStage.slice(0, resetStage.indexOf('continue;'));
  assert.match(resetSubmit, /waitForEvent\('framenavigated', \{ predicate: frame => frame === page\.mainFrame\(\)/);
  assert.doesNotMatch(resetSubmit, /waitForURL\(/);

  // And the loop is bounded, with a diagnosis rather than a silent success when
  // a stage keeps re-serving itself.
  assert.match(body, /const STAGES = \d+;/);
  assert.match(body, /login is still on \$\{pathOnly\(page\.url\(\)\)\} after working through/);
});

/*
 * WHAT LEAVES THE HARNESS WHEN A CHECK FAILS.
 *
 * buildFailureDetails is the one place recorded browser noise crosses out of the
 * run and into a failure message. CARLOS puts demographic_no in the query string
 * of nearly every clinical URL, and CLAUDE.md names it a PHI-correlating
 * operational identifier: it joins straight back to a patient row. Stripping it
 * from the structured `url` field was only half the job -- a pageerror's stack
 * and a console message quote the address they were working on, in prose, in
 * `text` and `message`. Those went out untouched.
 */
test('recorded urls are reduced to their path, losing the identifiers in the query', () => {
  const details = harness.buildFailureDetails({
    badResponses: [{ status: 500, url: 'https://host/carlos/casemgmt/forward.jsp?demographicNo=12345&providerNo=999' }],
    consoleIssues: [], pageErrors: [], requestFailures: [], dialogs: [],
  });
  // The ORIGIN stays on purpose -- which host answered is diagnostic and is not
  // PHI. It is the query that carries demographicNo and providerNo.
  assert.equal(details.badResponses[0].url, 'https://host/carlos/casemgmt/forward.jsp');
  assert.equal(details.badResponses[0].status, 500, 'the status is the finding and must survive');
});

test('the message text is stripped too, not just the url field', () => {
  const details = harness.buildFailureDetails({
    badResponses: [],
    consoleIssues: [{ type: 'error', text: 'Failed to load /carlos/demographic/demographiccontrol.jsp?demographicNo=12345' }],
    pageErrors: [{ message: 'TypeError at https://host/carlos/oscarMDS/Search.do?demographicNo=778 line 4' }],
    requestFailures: [{ errorText: 'net::ERR_ABORTED loading /carlos/lab/lab.jsp?segmentID=44&demographicNo=901' }],
    dialogs: [{ reason: 'confirm on /carlos/appointment/edit.jsp?appointment_no=55' }],
  });
  for (const value of [
    details.consoleIssues[0].text,
    details.pageErrors[0].message,
    details.requestFailures[0].errorText,
    details.dialogs[0].reason,
  ]) {
    assert.ok(!/demographicNo|appointment_no|segmentID|providerNo/i.test(value),
      `an identifier survived into a failure message: ${value}`);
    assert.ok(!value.includes('?'), `a query string survived into a failure message: ${value}`);
  }
  // The message itself is the finding; stripping must not gut it.
  assert.ok(details.pageErrors[0].message.startsWith('TypeError'));
  assert.ok(details.consoleIssues[0].text.startsWith('Failed to load'));
});

test('entries that are not objects pass through rather than throwing', () => {
  const details = harness.buildFailureDetails({
    badResponses: ['a bare string', null],
    consoleIssues: [], pageErrors: [], requestFailures: [], dialogs: [],
  });
  assert.deepEqual(details.badResponses, ['a bare string', null]);
});


test('native PDF audit requires status, MIME and complete PDF bytes and disposes the response', async () => {
  const pdf = Buffer.from('%PDF-1.7\n' + 'x'.repeat(150) + '\n%%EOF\n');
  for (const [status, mime, bytes, valid] of [
    [200, 'application/pdf', pdf, true],
    [403, 'application/pdf', pdf, false],
    [200, 'text/html', pdf, false],
    [200, 'application/pdf', Buffer.from('<html>Login</html>'), false],
    [200, 'application/pdf', pdf.subarray(0, 120), false],
  ]) {
    let disposed = false;
    const page = {
      locator: selector => ({ innerText: async () => '', allTextContents: async () => [], count: async () => selector.includes('embed[type="application/pdf"]') ? 1 : 0 }),
      url: () => 'https://127.0.0.1/carlos/document/observed',
      context: () => ({ request: { get: async url => {
        assert.equal(url, page.url());
        return { status: () => status, headers: () => ({ 'content-type': mime }), body: async () => bytes,
          dispose: async () => { disposed = true; } };
      } } }),
    };
    if (valid) assert.equal(await harness.assertNotErrorPage(page, 'document', {allowPdf: true}), 'Validated PDF document');
    else await assert.rejects(harness.assertNotErrorPage(page, 'document', {allowPdf: true}), /PDF/);
    assert.equal(disposed, true);
    await assert.rejects(harness.assertNotErrorPage(page, 'ordinary HTML'), /blank page/);
  }
});

test('native PDF audit recognises a PDF viewer with no embed by its document type, and nothing else', async () => {
  // Chromium 161, which the packages bundle, shows a PDF in a document with an empty body and neither
  // marker the older viewer had; only the document's content type says it is a PDF.
  const pdf = Buffer.from('%PDF-2.0\n' + 'x'.repeat(150) + '\n%%EOF\n');
  for (const [contentType, valid] of [['application/pdf', true], ['text/html', false], [null, false]]) {
    let fetched = false;
    const page = {
      locator: () => ({ innerText: async () => '', allTextContents: async () => [], count: async () => 0 }),
      evaluate: async () => {
        if (contentType === null) throw new Error('Execution context was destroyed');
        return contentType;
      },
      url: () => 'https://127.0.0.1/carlos/demographic/printDemoLabelAction',
      context: () => ({ request: { get: async () => {
        fetched = true;
        return { status: () => 200, headers: () => ({ 'content-type': 'application/pdf;charset=UTF-8' }), body: async () => pdf,
          dispose: async () => {} };
      } } }),
    };
    if (valid) assert.equal(await harness.assertNotErrorPage(page, 'document', {allowPdf: true}), 'Validated PDF document');
    else await assert.rejects(harness.assertNotErrorPage(page, 'document', {allowPdf: true}), /blank page/);
    assert.equal(fetched, valid, `${contentType} should ${valid ? '' : 'not '}be fetched as a PDF`);
  }
});

test('a failed request knows whether the document that issued it went away', async () => {
  const recorder = createRecorder();
  const page = fakePage();
  wireStrictPage(page, 'walk', recorder, { baseline: [] });
  let address = 'https://host/carlos/page';
  const frame = { isDetached: () => false, url: () => address };
  const other = { isDetached: () => false, url: () => 'https://host/carlos/other' };
  const request = (url, from) => ({ url: () => url, resourceType: () => 'font', frame: () => from, failure: () => ({ errorText: 'net::ERR_ABORTED' }) });
  const stays = request('https://host/carlos/api/poll', other);
  const leaves = request('https://host/carlos/font.woff2', frame);
  await page.emit('request', stays);
  await page.emit('request', leaves);
  await page.emit('requestfailed', stays);
  await page.emit('requestfailed', leaves);
  // The navigation commits after the failure it caused: the answer is read when asked, not when recorded.
  assert.equal(recorder.requestFailures[1].navigatedAway(), false);
  address = 'https://host/carlos/next';
  assert.equal(recorder.requestFailures[1].navigatedAway(), true);
  assert.equal(recorder.requestFailures[0].navigatedAway(), false);
  // A request whose issuing document is unknown is never presumed abandoned.
  await page.emit('requestfailed', { url: () => 'https://host/carlos/x.js', resourceType: () => 'script', failure: () => ({ errorText: 'net::ERR_ABORTED' }) });
  assert.equal(recorder.requestFailures[2].navigatedAway(), false);
  assert.deepEqual(Object.keys(recorder.requestFailures[0]), ['label', 'url', 'resourceType', 'errorText']);
});

test('only the script loads a closing window abandoned, since the mark and under its label, are excused', async () => {
  const recorder = createRecorder();
  const popup = fakePage();
  let closed = false;
  popup.isClosed = () => closed;
  const opener = fakePage();
  wireStrictPage(popup, 'popup', recorder, { baseline: [] });
  wireStrictPage(opener, 'opener', recorder, { baseline: [] });
  const popupFrame = { isDetached: () => false, url: () => 'https://host/carlos/popup' };
  let openerAddress = 'https://host/carlos/opener';
  const openerFrame = { isDetached: () => false, url: () => openerAddress };
  const fail = async (page, frame, name, resourceType = 'script', errorText = 'net::ERR_ABORTED') => {
    const request = { url: () => `https://host/carlos/${name}`, resourceType: () => resourceType, frame: () => frame,
      failure: () => ({ errorText }) };
    await page.emit('request', request);
    await page.emit('requestfailed', request);
  };
  const names = () => recorder.requestFailures.map(entry => entry.url.replace('https://host/carlos/', ''));

  await fail(popup, popupFrame, 'before-the-mark.js');
  const since = recorder.requestFailures.length;
  assert.equal(relabelStrictPage(popup, 'popup-closing'), true);
  await fail(popup, popupFrame, 'logoutBroadcast.js');
  await fail(popup, popupFrame, 'style.css', 'stylesheet');
  await fail(popup, popupFrame, 'blocked.js', 'script', 'net::ERR_BLOCKED_BY_CLIENT');
  await fail(opener, openerFrame, 'opener.js');
  // Issued by no known document: never presumed abandoned.
  await popup.emit('requestfailed', { url: () => 'https://host/carlos/unknown.js', resourceType: () => 'script',
    failure: () => ({ errorText: 'net::ERR_ABORTED' }) });

  // While the window is still open nothing is proven abandoned, so nothing is excused.
  assert.equal(harness.excuseAbandonedScriptLoads(recorder, since, 'popup-closing'), 0);
  closed = true;
  openerAddress = 'https://host/carlos/opener-next';
  assert.equal(harness.excuseAbandonedScriptLoads(recorder, since, 'popup-closing'), 1);
  assert.deepEqual(names(), ['before-the-mark.js', 'style.css', 'blocked.js', 'opener.js', 'unknown.js']);
  // Without a label, a proven-abandoned script load of any page since the mark is excused.
  assert.equal(harness.excuseAbandonedScriptLoads(recorder, since), 1);
  assert.deepEqual(names(), ['before-the-mark.js', 'style.css', 'blocked.js', 'unknown.js']);
});

function fakeSignalProcess() {
  const listeners = {};
  return {
    listeners,
    on(signal, handler) { (listeners[signal] = listeners[signal] || []).push(handler); },
    removeListener(signal, handler) { listeners[signal] = (listeners[signal] || []).filter((h) => h !== handler); },
    emit(signal) { return Promise.all((listeners[signal] || []).map((handler) => handler())); },
  };
}

test('installCleanupSignalHandlers cleans up then exits 130 on SIGINT and 143 on SIGTERM (issue #3600)', async () => {
  for (const [signal, code] of [['SIGINT', 130], ['SIGTERM', 143]]) {
    const proc = fakeSignalProcess();
    const events = [];
    harness.installCleanupSignalHandlers(async () => { events.push('cleanup'); }, {
      signalProcess: proc, exit: (c) => events.push(`exit ${c}`), logError: () => {},
    });
    await proc.emit(signal);
    assert.deepEqual(events, ['cleanup', `exit ${code}`], `${signal} must clean up before exiting`);
  }
});

test('installCleanupSignalHandlers runs cleanup once even when a second signal arrives mid-cleanup', async () => {
  const proc = fakeSignalProcess();
  let runs = 0;
  let release;
  const gate = new Promise((resolve) => { release = resolve; });
  const exits = [];
  harness.installCleanupSignalHandlers(async () => { runs += 1; await gate; }, {
    signalProcess: proc, exit: (c) => exits.push(c), logError: () => {},
  });
  const first = proc.emit('SIGINT');
  const second = proc.emit('SIGTERM');
  assert.equal(exits.length, 0, 'exit must wait for the in-flight cleanup');
  release();
  await Promise.all([first, second]);
  assert.equal(runs, 1);
  assert.ok(exits.length >= 1);
});

test('installCleanupSignalHandlers reports a failing or synchronously throwing cleanup and still exits', async () => {
  for (const cleanup of [() => { throw new Error('sync boom'); }, async () => { throw new Error('async boom'); }]) {
    const proc = fakeSignalProcess();
    const errors = [];
    const exits = [];
    harness.installCleanupSignalHandlers(cleanup, {
      signalProcess: proc, exit: (c) => exits.push(c), logError: (m) => errors.push(m),
    });
    await proc.emit('SIGINT');
    assert.deepEqual(exits, [130]);
    assert.ok(errors.some((m) => /Cleanup after SIGINT failed: (sync|async) boom/.test(m)), errors.join('|'));
  }
});

test('installCleanupSignalHandlers.dispose removes both listeners and a non-function cleanup is refused', () => {
  const proc = fakeSignalProcess();
  const handle = harness.installCleanupSignalHandlers(() => {}, { signalProcess: proc, exit: () => {} });
  assert.equal(proc.listeners.SIGINT.length, 1);
  assert.equal(proc.listeners.SIGTERM.length, 1);
  handle.dispose();
  assert.equal(proc.listeners.SIGINT.length, 0);
  assert.equal(proc.listeners.SIGTERM.length, 0);
  assert.throws(() => harness.installCleanupSignalHandlers(null), /needs a cleanup function/);
  assert.deepEqual(harness.NO_PLAYWRIGHT_SIGNAL_HANDLING, { handleSIGINT: false, handleSIGTERM: false });
});

test('screenshot captures nothing when SCREENSHOT_DIR is unset and validates a directory that is set', async () => {
  const shots = [];
  const page = { screenshot: async (options) => { shots.push(options.path); } };
  for (const unset of ['', '   ', undefined, null]) {
    assert.equal(await harness.screenshot(page, unset, 'optional-shot'), null);
  }
  assert.deepEqual(shots, [], 'an unset SCREENSHOT_DIR must not write or fail');
  // resolveArtifactDir allows /tmp or the cwd, not $TMPDIR (macOS, /var/tmp).
  const dir = fs.mkdtempSync('/tmp/carlos-shot-');
  try {
    const written = await harness.screenshot(page, dir, 'set-shot');
    assert.equal(written, path.join(dir, 'set-shot.png'));
    assert.deepEqual(shots, [written]);
    await assert.rejects(harness.screenshot(page, '/etc', 'outside'), /Artifact directory must be under/);
    await assert.rejects(harness.screenshot(page, dir, '../escape'), /Invalid artifact name/);
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

/*
 * assertRefused() -- the shared "the application refused this request and wrote nothing"
 * assertion every GET-reject, CSRF and authorization check ends with.
 *
 * A refusal needs TWO pieces of evidence: the application's own answer (405, a 403 that
 * CARLOS wrote, or its securityError page) and an unchanged row count. A bare non-200 is not
 * enough: the ModSecurity front door answers 403 to the test's own fixture text, and a
 * mistyped route answers 404; neither says anything about the route under test.
 */
const APP_HEADERS = { 'x-permitted-cross-domain-policies': 'none' };
const WAF_BODY = '<html><head><title>403 Forbidden</title></head><body><center><h1>403 Forbidden</h1></center>'
  + '<hr><center>nginx</center></body></html>';
const SECURITY_ERROR_BODY = '<html><body><h5>Security Exception</h5>\n\n'
  + 'You tried to access a resource with insufficient privileges.<h5>Object:_tickler</h5></body></html>';

function apiResponse({ status, body = '', headers = {}, url = 'https://localhost/carlos/tickler/ViewAddTickler?demographic_no=77' }) {
  return { status: () => status, text: async () => body, headers: () => headers, url: () => url };
}

/** A workflow-session stand-in whose COUNT(*) reads return the given values in order. */
function sessionCounting(...counts) {
  const queries = [];
  return {
    queries,
    s: { sql: { value(query) { queries.push(query); return String(counts.shift()); } } },
  };
}

test('shouldPassAssertRefused_when405AndRowCountUnchanged', async () => {
  const { s, queries } = sessionCounting(3);
  const verdict = await harness.assertRefused(s, {
    response: apiResponse({ status: 405, headers: APP_HEADERS }), table: 'tickler', where: 'demographic_no=77', before: '3',
  });
  assert.equal(verdict.status, 405);
  assert.deepEqual(queries, ['SELECT COUNT(*) FROM tickler WHERE demographic_no=77']);
});

test('shouldBindOwnedRowValues_whenCheckingARefusedMutation', async () => {
  const parameters = ['999998', "FAKE O'Neil & report%"];
  const s = { sql: { value(query, values) {
    assert.equal(query, 'SELECT COUNT(*) FROM dashboard WHERE creator=? AND name LIKE ?');
    assert.deepEqual(values, parameters);
    return '2';
  } } };
  const verdict = await harness.assertRefused(s, {
    response: apiResponse({ status: 403, headers: APP_HEADERS }),
    table: 'dashboard', where: 'creator=? AND name LIKE ?', parameters, before: '2',
  });
  assert.equal(verdict.rows, '2');
});

test('shouldPassAssertRefused_when405CarriesTheApplicationErrorPage', async () => {
  // The app's own error page (errorpage.jsp, <title>Error Page</title>) answers a refused method
  // even where a proxy has stripped the header.
  const { s } = sessionCounting(3);
  await harness.assertRefused(s, {
    response: apiResponse({ status: 405, body: '<!DOCTYPE html><html><head><meta charset="UTF-8">\n<title>\n  Error Page\n</title></head></html>' }),
    table: 'tickler', where: 'id=1', before: 3,
  });
});

test('shouldFailAssertRefused_when405CannotBeAttributedToTheApplication', async () => {
  // A front-door (nginx) or default-servlet 405, for example a POST to a static resource, says
  // nothing about the route under test: it carries neither the application header nor its page.
  for (const body of ['', '<html><head><title>405 Not Allowed</title></head><body><center>nginx</center></body></html>']) {
    const { s } = sessionCounting(3);
    await assert.rejects(harness.assertRefused(s, {
      response: apiResponse({ status: 405, body }), table: 'tickler', where: 'id=1', before: '3',
    }), /HTTP 405 whose origin cannot be shown to be the application/, `body: ${body || '(empty)'}`);
  }
});

test('shouldPassAssertRefused_whenApplication403CarriesItsHeader', async () => {
  const { s } = sessionCounting(0);
  await harness.assertRefused(s, {
    response: apiResponse({ status: 403, headers: APP_HEADERS }), table: 'tickler', where: '1=1', before: 0,
  });
});

test('shouldPassAssertRefused_whenHeadAnswers403WithApplicationHeaderAndNoBody', async () => {
  // A HEAD has no body to recognise the application's page by; the header is the evidence.
  const { s } = sessionCounting(5);
  await harness.assertRefused(s, {
    response: apiResponse({ status: 403, body: '', headers: APP_HEADERS }), table: 'tickler', where: 'id=5', before: '5',
  });
});

test('shouldPassAssertRefused_whenBodyIsTheSecurityErrorPage', async () => {
  const { s } = sessionCounting(2);
  await harness.assertRefused(s, {
    response: apiResponse({ status: 403, body: SECURITY_ERROR_BODY }), table: 'tickler', where: 'id=5', before: '2',
  });
  // An include()d gate cannot set a status, so the same page can arrive under a 200.
  const included = sessionCounting(2);
  await harness.assertRefused(included.s, {
    response: apiResponse({ status: 200, body: SECURITY_ERROR_BODY }), table: 'tickler', where: 'id=5', before: '2',
  });
});

test('shouldPassAssertRefused_whenRedirectedToSecurityError', async () => {
  const { s } = sessionCounting(2);
  await harness.assertRefused(s, {
    response: apiResponse({ status: 302, headers: { location: '/carlos/securityError?type=_tickler' } }),
    table: 'tickler', where: 'id=5', before: '2',
  });
});

test('shouldFailAssertRefused_whenResponseIsWafPage', async () => {
  const { s } = sessionCounting(3);
  await assert.rejects(harness.assertRefused(s, {
    response: apiResponse({ status: 403, body: WAF_BODY }), table: 'tickler', where: 'demographic_no=77', before: '3',
  }), /WAF refusal, not an application refusal/);
  const modsecurity = sessionCounting(3);
  await assert.rejects(harness.assertRefused(modsecurity.s, {
    response: apiResponse({ status: 403, body: '<h1>ModSecurity: Access denied (CRS 949110)</h1>' }),
    table: 'tickler', where: 'demographic_no=77', before: '3',
  }), /WAF refusal, not an application refusal/);
});

test('shouldFailAssertRefused_whenResponseIs404', async () => {
  const { s } = sessionCounting(3);
  await assert.rejects(harness.assertRefused(s, {
    response: apiResponse({ status: 404, body: '<h1>HTTP Status 404</h1>' }), table: 'tickler', where: 'demographic_no=77', before: '3',
  }), /HTTP 404.*not the application's 403\/405\/securityError refusal/);
});

test('shouldFailAssertRefused_whenRowCountChanged', async () => {
  // The route answered with a refusal AND wrote: the row count is the stronger evidence.
  const { s } = sessionCounting(4);
  await assert.rejects(harness.assertRefused(s, {
    response: apiResponse({ status: 405, headers: APP_HEADERS }), table: 'tickler', where: 'demographic_no=77', before: '3',
  }), /changed tickler: COUNT\(\*\) was 3 before the request and 4 after/);
});

test('shouldFailAssertRefused_whenUnmarked403CannotBeAttributedToTheApplication', async () => {
  const { s } = sessionCounting(3);
  await assert.rejects(harness.assertRefused(s, {
    response: apiResponse({ status: 403, body: '<h1>Forbidden</h1>' }), table: 'tickler', where: 'id=1', before: '3',
  }), /403 whose origin cannot be shown to be the application/);
});

test('shouldFailAssertRefused_whenRouteServedOrErrored', async () => {
  for (const status of [200, 204, 302, 401, 500, 502]) {
    const { s } = sessionCounting(3);
    await assert.rejects(harness.assertRefused(s, {
      response: apiResponse({ status }), table: 'tickler', where: 'id=1', before: '3',
    }), new RegExp(`HTTP ${status}`), `HTTP ${status} is not a refusal`);
  }
});

test('shouldPassAssertRefused_whenANamedStatusCarriesTheApplicationHeader', async () => {
  // A JAX-RS resource that @Consumes JSON refuses a form-encoded body with 415 before it runs.
  const { s } = sessionCounting(2);
  const verdict = await harness.assertRefused(s, {
    response: apiResponse({ status: 415, headers: APP_HEADERS }), table: 'tickler', where: 'id=1', before: '2', alsoRefusedBy: [415],
  });
  assert.match(verdict.evidence, /HTTP 415 carrying x-permitted-cross-domain-policies/);
});

test('shouldFailAssertRefused_whenANamedStatusLacksTheHeaderOrWasNotNamed', async () => {
  const unmarked = sessionCounting(2);
  await assert.rejects(harness.assertRefused(unmarked.s, {
    response: apiResponse({ status: 415 }), table: 'tickler', where: 'id=1', before: '2', alsoRefusedBy: [415],
  }), /HTTP 415 whose origin cannot be shown to be the application/);
  // Without the opt-in a 415 is what it always was: not a refusal.
  const unnamed = sessionCounting(2);
  await assert.rejects(harness.assertRefused(unnamed.s, {
    response: apiResponse({ status: 415, headers: APP_HEADERS }), table: 'tickler', where: 'id=1', before: '2',
  }), /HTTP 415 is not the application's 403\/405\/securityError refusal/);
  // The WAF page and a changed row count still fail with a named status.
  const waf = sessionCounting(3);
  await assert.rejects(harness.assertRefused(waf.s, {
    response: apiResponse({ status: 403, body: WAF_BODY }), table: 'tickler', where: 'id=1', before: '2', alsoRefusedBy: [415],
  }), (error) => /WAF refusal/.test(error.message) && /COUNT\(\*\) was 2 before the request and 3 after/.test(error.message));
});

test('shouldRefuseAssertRefused_whenANamedStatusIsOutsideTheAllowList', async () => {
  // A 404 is a mistyped route and a 400 a malformed probe: neither may ever be declared a refusal.
  const { s } = sessionCounting(2);
  for (const alsoRefusedBy of [[404], [400], [401], [200], [302], [500], [415, 404], ['415'], 415]) {
    await assert.rejects(harness.assertRefused(s, {
      response: apiResponse({ status: 404, headers: APP_HEADERS }), table: 'tickler', where: 'id=1', before: '2', alsoRefusedBy,
    }), /alsoRefusedBy names only 409, 415, 422/, JSON.stringify(alsoRefusedBy));
  }
  assert.deepEqual([...harness.ALSO_REFUSED_STATUSES], [409, 415, 422]);
});

test('shouldNameEveryProblem_whenWafPageAndRowCountChanged', async () => {
  const { s } = sessionCounting(4);
  await assert.rejects(harness.assertRefused(s, {
    response: apiResponse({ status: 403, body: WAF_BODY }), table: 'tickler', where: 'id=1', before: '3',
  }), (error) => /WAF refusal, not an application refusal/.test(error.message)
    && /COUNT\(\*\) was 3 before the request and 4 after/.test(error.message));
});

test('shouldAcceptPreReadResponse_whenGivenPlainStatusBodyAndHeaders', async () => {
  const { s } = sessionCounting(1);
  await harness.assertRefused(s, {
    response: { status: 403, body: SECURITY_ERROR_BODY, headers: {} }, table: 'tickler', where: 'id=1', before: 1,
  });
});

test('shouldRefuseAssertRefused_whenCallerGivesNoBeforeCountOrAnUnsafeTable', async () => {
  const { s } = sessionCounting(3);
  await assert.rejects(harness.assertRefused(s, {
    response: apiResponse({ status: 405 }), table: 'tickler', where: 'id=1',
  }), /needs the COUNT\(\*\) taken before the request/);
  await assert.rejects(harness.assertRefused(s, {
    response: apiResponse({ status: 405 }), table: 'tickler; DROP TABLE x', where: 'id=1', before: 3,
  }), /table must be a plain table name/);
  await assert.rejects(harness.assertRefused(s, {
    response: apiResponse({ status: 405 }), table: 'tickler', where: '  ', before: 3,
  }), /needs a where clause that selects only the rows the check owns/);
});

test('shouldNotEchoTheResponseBody_inTheAssertionMessage', async () => {
  // A refusal page can reflect request text, and the message lands in stdout and RESULT_JSON.
  const { s } = sessionCounting(3);
  await assert.rejects(harness.assertRefused(s, {
    response: apiResponse({ status: 200, body: '<p>FAKE-PATIENT-NAME 1234567890</p>' }), table: 'tickler', where: 'id=1', before: '3',
  }), (error) => !/FAKE-PATIENT-NAME|1234567890|demographic_no=77/.test(error.message));
});

test('shouldTagTheStepLabel_whenAStepThrows', () => {
  const error = new Error('boom');
  assert.equal(harness.markFailedStep(error, 'inner step'), error);
  assert.equal(error.failedStep, 'inner step');
  // The innermost label wins: an outer wrapper must not relabel a failure a nested step already named.
  harness.markFailedStep(error, 'outer step');
  assert.equal(error.failedStep, 'inner step');
  // Thrown primitives cannot carry a property; they pass through untouched.
  assert.equal(harness.markFailedStep('plain string', 'step'), 'plain string');
  assert.equal(harness.markFailedStep(null, 'step'), null);
});

test('shouldRecordFailedStep_whenRunCheckBodyThrowsATaggedError', async () => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-runcheck-step-'));
  try {
    const resultPath = path.join(directory, 'result.json');
    const processRef = { exitCode: null, env: { RESULT_JSON: resultPath }, on() {}, removeListener() {} };
    const result = await runCheck({
      name: 'stepped',
      run: async () => { throw harness.markFailedStep(new Error('assertion failed'), 'second step'); },
      stdout: { log() {} },
      processRef,
    });
    assert.equal(result.outcome, 'FAIL');
    assert.equal(result.failedStep, 'second step');
    const written = JSON.parse(fs.readFileSync(resultPath, 'utf8'));
    assert.equal(written.failedStep, 'second step');
    assert.equal('cleanupFailed' in written, false, 'a clean cleanup records nothing');
    assert.equal(processRef.exitCode, 1);
  } finally {
    fs.rmSync(directory, { recursive: true, force: true });
  }
});

test('shouldOmitFailedStep_whenTheFailureHadNoLabelledStep', async () => {
  const processRef = { exitCode: null, env: {}, on() {}, removeListener() {} };
  const result = await runCheck({
    name: 'unlabelled', run: async () => { throw new Error('plain failure'); }, stdout: { log() {} }, processRef,
  });
  assert.equal(result.outcome, 'FAIL');
  assert.equal('failedStep' in result, false);
  const passed = await runCheck({ name: 'ok', run: async () => null, stdout: { log() {} }, processRef: { ...processRef, env: {} } });
  assert.equal('failedStep' in passed, false);
});

test('shouldNotRecordFailedStep_whenTheCheckWasInterrupted', async () => {
  // An interrupted run exits 130/143 and is not a failure at a step; it must never read as a known failure.
  const interruption = new Error('Interrupted by SIGINT');
  const result = await runCheck({
    name: 'interrupted',
    run: async () => { throw harness.markFailedStep(interruption, 'a step'); },
    stdout: { log() {} },
    processRef: { exitCode: null, env: {}, on() {}, removeListener() {} },
    createCancellation: () => ({
      isCancellation: (error) => error === interruption, exitCode: 130, dispose() {}, throwIfCancelled() {},
    }),
  });
  assert.equal(result.detail, 'interrupted');
  assert.equal('failedStep' in result, false);
});

test('shouldRecordAnInterruptionDuringCleanup_whenTheCheckHadPassed', async () => {
  const cancellation = { throwIfCancelled() {}, dispose() {}, exitCode: undefined };
  const processRef = { env: {} };
  const result = await runCheck({ name: 'interrupted-cleanup', run: async () => {},
    cleanup: async () => { cancellation.exitCode = 130; }, createCancellation: () => cancellation, processRef, stdout: { log() {} } });
  assert.equal(result.outcome, 'FAIL');
  assert.equal(result.detail, 'interrupted');
  assert.equal(processRef.exitCode, 130);
});

test('shouldFlagCleanupFailure_whenCleanupFailsAfterALabelledFailure', async () => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-runcheck-cleanup-'));
  try {
    const resultPath = path.join(directory, 'result.json');
    const result = await runCheck({
      name: 'leaky',
      run: async () => { throw harness.markFailedStep(new Error('assertion failed'), 'the known step'); },
      cleanup: async () => { throw new Error('DELETE failed'); },
      stdout: { log() {} },
      processRef: { exitCode: null, env: { RESULT_JSON: resultPath }, on() {}, removeListener() {} },
    });
    assert.equal(result.failedStep, 'the known step');
    assert.equal(result.cleanupFailed, true, 'a known failure that also leaked its fixtures is not a clean known failure');
    assert.equal(JSON.parse(fs.readFileSync(resultPath, 'utf8')).cleanupFailed, true);
  } finally {
    fs.rmSync(directory, { recursive: true, force: true });
  }
});

test('shouldShareOneWafDefinition_betweenTheHarnessAndTheGetRejectProbe', () => {
  const probe = require('./lib/get-reject-probe');
  assert.equal(probe.isWafPage, harness.isWafPage);
  assert.equal(harness.isWafPage(403, WAF_BODY), true);
  assert.equal(harness.isWafPage(403, SECURITY_ERROR_BODY), false);
  assert.equal(harness.isWafPage(404, WAF_BODY), false);
});

/*
 * The browser version a run used. A browser rule can fail a check (Chromium 154 refuses a beforeunload
 * prompt from a handler that removes itself, and names a non-ASCII download "download" under the POSIX
 * locale), and the failure reads exactly like an application defect, so the record names the browser.
 */
const fakeBrowser = (version = '154.0.8025.0', name = 'chromium') => ({
  version: () => version, browserType: () => ({ name: () => name }),
});

test('shouldDescribeBrowserVersion_asNameAndVersion', () => {
  assert.equal(harness.describeBrowserVersion(fakeBrowser()), 'chromium 154.0.8025.0');
  assert.equal(harness.describeBrowserVersion({ version: () => '154.0.8025.0' }), '154.0.8025.0',
    'a browser object that does not name its type still reports the version');
});

test('shouldDescribeNothing_whenTheBrowserDoesNotSayItsVersion', () => {
  for (const browser of [null, undefined, {}, { version: () => '' }, { version: () => '   ' }, { version: () => 154 },
    { version: () => { throw new Error('browser closed'); } }]) {
    assert.equal(harness.describeBrowserVersion(browser), undefined);
  }
});

test('shouldKeepOnlyPlainVersionText_whenTheBrowserReportsMore', () => {
  const described = harness.describeBrowserVersion(fakeBrowser('154.0\n<b>x</b>"', 'chromium'));
  assert.doesNotMatch(described, /[<>"\n]/, 'the text is copied into JUnit and the console');
  assert.equal(harness.describeBrowserVersion(fakeBrowser('1'.repeat(200))).length <= 80, true);
});

test('shouldRecordBrowserVersion_whenLaunchBrowserStartedOne', async (t) => {
  // launchBrowser requires playwright lazily; stand a fake in for it, as the CI job has no browser binary.
  const Module = require('node:module');
  const load = Module._load;
  const launched = [];
  Module._load = function stubbed(request, ...rest) {
    if (request === 'playwright') {
      return { chromium: { launch: async (options) => { launched.push(options); return fakeBrowser('154.0.8025.0'); } } };
    }
    return load.call(this, request, ...rest);
  };
  t.after(() => { Module._load = load; harness.recordBrowserVersion(null); });
  harness.recordBrowserVersion(null);
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-runcheck-browser-'));
  t.after(() => fs.rmSync(directory, { recursive: true, force: true }));
  const resultPath = path.join(directory, 'result.json');
  const processRef = { exitCode: null, env: { RESULT_JSON: resultPath }, on() {}, removeListener() {} };
  const result = await runCheck({
    name: 'browsing',
    run: async () => { await harness.launchBrowser({ chromePath: '', headless: true }); },
    stdout: { log() {} },
    processRef,
  });
  assert.equal(launched.length, 1, 'launchBrowser reached the (fake) playwright');
  assert.equal(launched[0].handleSIGINT,false,'the cooperative entry point owns SIGINT');
  assert.equal(launched[0].handleSIGTERM,false,'the cooperative entry point owns SIGTERM');
  assert.equal(result.browserVersion, 'chromium 154.0.8025.0');
  assert.equal(JSON.parse(fs.readFileSync(resultPath, 'utf8')).browserVersion, 'chromium 154.0.8025.0');
});

test('shouldRecordBrowserVersion_evenWhenTheCheckFails', async (t) => {
  // A browser-caused failure is exactly when the version is wanted.
  t.after(() => harness.recordBrowserVersion(null));
  harness.recordBrowserVersion(fakeBrowser());
  const result = await runCheck({
    name: 'failing',
    run: async () => { throw harness.markFailedStep(new Error('assertion failed'), 'a step'); },
    stdout: { log() {} },
    processRef: { exitCode: null, env: {}, on() {}, removeListener() {} },
  });
  assert.equal(result.outcome, 'FAIL');
  assert.equal(result.failedStep, 'a step');
  assert.equal(result.browserVersion, 'chromium 154.0.8025.0');
});

test('shouldOmitBrowserVersion_whenNoBrowserWasLaunched', async () => {
  harness.recordBrowserVersion(null);
  const result = await runCheck({
    name: 'no-browser', run: async () => null, stdout: { log() {} },
    processRef: { exitCode: null, env: {}, on() {}, removeListener() {} },
  });
  assert.equal('browserVersion' in result, false, 'a skipped or non-browser check records none rather than a guess');
});

/**
 * A browser context double for the teardown logout: a session cookie or none, and a page whose
 * /logoutPage load either posts to /logout (answering `status`) or fails.
 */
function fakeLogoutContext({ signedIn = true, gotoError, status = 302 } = {}) {
  const calls = { newPage: 0, goto: [], pageClosed: 0, predicates: [] };
  const logoutPost = {
    request: () => ({ method: () => 'POST' }), url: () => 'http://127.0.0.1:8080/carlos/logout', status: () => status,
  };
  const page = {
    waitForResponse(predicate) {
      calls.predicates.push(predicate);
      return gotoError ? Promise.reject(new Error('no response')) : Promise.resolve(logoutPost);
    },
    async goto(url) {
      calls.goto.push(url);
      if (gotoError) throw gotoError;
    },
    async close() { calls.pageClosed++; },
  };
  return {
    calls,
    async cookies() { return signedIn ? [{ name: 'JSESSIONID', value: 'ABC' }] : []; },
    async newPage() { calls.newPage++; return page; },
  };
}

const logoutConfig = { baseUrl: new URL('http://127.0.0.1:8080/carlos') };
const warnings = () => { const lines = []; return { lines, warn: (line) => lines.push(line) }; };

test('shouldLogOutThroughTheLogoutPage_whenTheContextHasASession', async () => {
  const context = fakeLogoutContext();
  const log = warnings();
  assert.equal(await harness.logoutContext(context, logoutConfig, { log }), true);
  assert.deepEqual(context.calls.goto, ['http://127.0.0.1:8080/carlos/logoutPage'],
    'the app\'s own logout page, which POSTs its form to /logout (a GET of /logout is refused)');
  const [isLogoutPost] = context.calls.predicates;
  assert.equal(isLogoutPost({ request: () => ({ method: () => 'POST' }), url: () => 'http://127.0.0.1:8080/carlos/logout' }), true);
  assert.equal(isLogoutPost({ request: () => ({ method: () => 'GET' }), url: () => 'http://127.0.0.1:8080/carlos/logout' }), false);
  assert.equal(context.calls.pageClosed, 1, 'the logout page is closed again');
  assert.deepEqual(log.lines, []);
});

test('shouldLeaveTheContextAlone_whenItNeverSignedIn', async () => {
  const context = fakeLogoutContext({ signedIn: false });
  assert.equal(await harness.logoutContext(context, logoutConfig, { log: warnings() }), false);
  assert.equal(context.calls.newPage, 0, 'no session cookie, so nothing to end');
});

test('shouldWarnAndSwallow_whenTheTeardownLogoutFails', async () => {
  for (const context of [fakeLogoutContext({ gotoError: new Error('net::ERR_CONNECTION_REFUSED') }),
    fakeLogoutContext({ status: 403 })]) {
    const log = warnings();
    assert.equal(await harness.logoutContext(context, logoutConfig, { log }), false);
    assert.equal(log.lines.length, 1);
    assert.match(log.lines[0], /^WARN teardown logout did not complete: /);
    assert.equal(context.calls.pageClosed, 1, 'the page is closed even when the logout failed');
  }
});

/**
 * A browser double whose contexts are created and closed through it, recording the order of events.
 * newContext({ session }) gives the context that JSESSIONID (a context made from another one's
 * storageState shares it); without one the context has no session cookie. Cookie reads are counted
 * apart from the events.
 */
function fakeClosingBrowser() {
  const events = [];
  const cookieReads = [];
  const open = [];
  const browser = {
    events,
    cookieReads,
    async newContext({ session } = {}) {
      const context = {
        name: `context${open.length + 1}`,
        async cookies() {
          cookieReads.push(this.name);
          return session ? [{ name: 'JSESSIONID', value: session }] : [];
        },
        async close() { events.push(`close ${this.name}`); },
      };
      open.push(context);
      return context;
    },
    contexts: () => open.slice(),
    async close() { events.push('close browser'); },
  };
  return browser;
}

test('shouldLogEachContextOutOnce_beforeItOrTheBrowserCloses', async () => {
  const browser = fakeClosingBrowser();
  const log = warnings();
  harness.logoutOnClose(browser, logoutConfig, {
    log, logout: async (context) => { browser.events.push(`logout ${context.name}`); },
  });
  const first = await browser.newContext();
  await browser.newContext();
  await first.close();
  await browser.close();
  assert.deepEqual(browser.events, [
    'logout context1', 'close context1',
    // context1 is still listed by the double; it is not logged out a second time.
    'logout context2', 'close browser',
  ]);
  assert.deepEqual(log.lines, []);
});

test('shouldIgnoreRequestFailures_whenTheTeardownLogoutAbandonsALoad', async () => {
  // LogoutBroadcastFilter sends every open page to the login page 500 ms after the teardown
  // logout broadcasts; closing the context then aborts those loads. They are not the check's.
  const browser = fakeClosingBrowser();
  const recorder = createRecorder();
  const aborted = (path) => ({
    url: () => `https://host/carlos${path}`, resourceType: () => 'script', failure: () => ({ errorText: 'net::ERR_ABORTED' }),
  });
  let page;
  harness.logoutOnClose(browser, logoutConfig, {
    log: warnings(),
    logout: async () => { await page.emit('requestfailed', aborted('/library/jquery/jquery-3.7.1.min.js')); },
  });
  const context = await browser.newContext({ session: 'S1' });
  page = fakePage();
  page.context = () => context;
  wireStrictPage(page, 'reader', recorder, { baseline: [] });

  await page.emit('requestfailed', aborted('/js/app.js'));
  await context.close();
  await page.emit('requestfailed', aborted('/share/javascript/Oscar.js'));

  assert.deepEqual(recorder.requestFailures.map((entry) => entry.url), ['https://host/carlos/js/app.js'],
    'a failure while the check runs still counts; the teardown logout and close abandon loads harmlessly');
  assert.throws(() => assertStrictPage(recorder), /1 JavaScript-layer problem/);
});

/** A page of a context whose teardown logout has begun, on `path`; `ask` is one script request and what the server and the browser say to it. */
async function pageAfterTeardownLogout(path, { before = async () => {} } = {}) {
  const browser = fakeClosingBrowser();
  const recorder = createRecorder();
  harness.logoutOnClose(browser, logoutConfig, { log: warnings(), logout: async () => {} });
  const context = await browser.newContext({ session: 'S1' });
  const page = fakePage();
  page.context = () => context;
  page.url = () => `https://host/carlos${path}`;
  wireStrictPage(page, 'reader', recorder, { baseline: [] });
  const ask = async (script, answeredBy, message) => {
    const asked = { url: () => `https://host/carlos${script}`, method: () => 'GET', resourceType: () => 'script', frame: () => null };
    const answered = answeredBy === script ? asked : { ...asked, url: () => `https://host/carlos${answeredBy}`, redirectedFrom: () => asked };
    for (const request of new Set([asked, answered])) await page.emit('request', request);
    await page.emit('response', { ...response({ url: answered.url(), status: 200, contentType: 'text/html;charset=UTF-8' }), request: () => answered });
    await page.emit('console', consoleMessage('error', message));
  };
  await before(ask);
  await context.close();
  return { recorder, page, ask };
}
const OLD_SCRIPT = '/share/javascript/logoutBroadcast.js?v=1';
const refusedType = (path) => `Refused to execute script from 'https://host/carlos${path}' because its MIME type ('text/html') is not executable, and strict MIME type checking is enabled.`;
const refusedDigest = (path) => `Failed to find a valid digest in the 'integrity' attribute for resource 'https://host/carlos${path}' with computed SHA-384 integrity 'x'. The resource has been blocked.`;

test('shouldIgnoreTheScriptOfTheOldSession_whenTheTeardownLogoutIsSlow', async () => {
  // The login page was rendered for the old session, so it asks for the script of signed-in pages; by then the session
  // has ended and the login page answers. The browser names either the script or the page that answered.
  const { recorder, ask } = await pageAfterTeardownLogout('/index');
  await ask(OLD_SCRIPT, '/logoutPage', refusedType('/logoutPage'));
  await ask(OLD_SCRIPT, '/index', refusedType('/index'));
  await ask(OLD_SCRIPT, OLD_SCRIPT, refusedDigest(OLD_SCRIPT));
  assert.deepEqual([recorder.badResponses, recorder.consoleIssues], [[], []]);
});

test('shouldRecordEveryOtherMessageOfTheLoginPage_whenTheTeardownLogoutIsSlow', async () => {
  const other = '/js/global.js';
  const { recorder, page, ask } = await pageAfterTeardownLogout('/index');
  await ask(other, '/logoutPage', refusedType('/logoutPage'));
  await ask(other, other, refusedDigest(other));
  await page.emit('console', consoleMessage('error', "Uncaught TypeError: Cannot read properties of null (reading 'focus')"));
  await page.emit('console', consoleMessage('error', 'Failed to load resource: the server responded with a status of 500 ()'));
  assert.equal(recorder.badResponses.length, 2);
  assert.equal(recorder.consoleIssues.length, 4);
});

test('shouldRecordTheScriptOfTheOldSession_whenNoTeardownLogoutSentThePageToLogin', async () => {
  // Before the close, and on any page but the login page, the same answer is a finding.
  const early = await pageAfterTeardownLogout('/index', { before: ask => ask(OLD_SCRIPT, '/logoutPage', refusedType('/logoutPage')) });
  assert.deepEqual([early.recorder.badResponses.length, early.recorder.consoleIssues.length], [1, 1]);
  const elsewhere = await pageAfterTeardownLogout('/provider/providercontrol');
  await elsewhere.ask(OLD_SCRIPT, '/logoutPage', refusedType('/logoutPage'));
  assert.deepEqual([elsewhere.recorder.badResponses.length, elsewhere.recorder.consoleIssues.length], [1, 1]);
});

test('shouldStillCloseTheBrowser_whenALogoutThrows', async () => {
  const browser = fakeClosingBrowser();
  const log = warnings();
  harness.logoutOnClose(browser, logoutConfig, { log, logout: async () => { throw new Error('page crashed'); } });
  await browser.newContext();
  await browser.close();
  assert.deepEqual(browser.events, ['close browser'], 'a failed logout never stops the teardown');
  assert.deepEqual(log.lines, ['WARN teardown logout did not complete: page crashed']);
});

test('shouldReachTheEnclosingClose_whenTheTemporaryLogoutPageCannotCloseSeparately', async () => {
  for (const enclosing of ['browser', 'context']) {
    const context = fakeLogoutContext();
    const newPage = context.newPage.bind(context);
    let releasePage;
    context.newPage = async () => {
      const page = await newPage();
      page.close = () => new Promise(resolve => { releasePage = resolve; });
      return page;
    };
    let confirmClose;
    const confirmed = new Promise(resolve => { confirmClose = resolve; });
    let reachedClose;
    const reached = new Promise(resolve => { reachedClose = resolve; });
    const close = async () => { reachedClose(true); await confirmed; };
    context.close = close;
    const browser = { newContext: async () => context, contexts: () => [context], close };
    harness.logoutOnClose(browser, logoutConfig, { log: warnings() });
    await browser.newContext();
    let completed = false;
    const closing = (enclosing === 'browser' ? browser.close() : context.close()).then(() => { completed = true; });
    const wasReached = await Promise.race([reached, new Promise(resolve => setTimeout(() => resolve(false), 100))]);
    assert.equal(completed, false, 'the enclosing close must still await confirmation');
    // Also drain the old implementation during the regression run.
    if (releasePage) releasePage();
    confirmClose();
    await closing;
    assert.equal(wasReached, true, `${enclosing}.close must not wait on the redundant page close`);
    assert.equal(completed, true);
    assert.deepEqual(context.calls.goto, ['http://127.0.0.1:8080/carlos/logoutPage']);
  }
});

test('shouldPropagateTheEnclosingCloseFailure_afterTheLogoutPagePosts', async () => {
  for (const enclosing of ['browser', 'context']) {
    const context = fakeLogoutContext();
    const close = async () => { throw new Error('browser transport did not close'); };
    context.close = close;
    const browser = { newContext: async () => context, contexts: () => [context], close };
    harness.logoutOnClose(browser, logoutConfig, { log: warnings() });
    await browser.newContext();
    await assert.rejects(enclosing === 'browser' ? browser.close() : context.close(), /browser transport did not close/);
    assert.deepEqual(context.calls.goto, ['http://127.0.0.1:8080/carlos/logoutPage']);
  }
});

test('shouldLogOutOnlyWhenNotOptedOut_whenLaunchBrowserClosesTheBrowser', async (t) => {
  const Module = require('node:module');
  const load = Module._load;
  Module._load = function stubbed(request, ...rest) {
    if (request === 'playwright') return { chromium: { launch: async () => fakeClosingBrowser() } };
    return load.call(this, request, ...rest);
  };
  t.after(() => { Module._load = load; harness.recordBrowserVersion(null); });
  const config = { ...logoutConfig, chromePath: '', headless: true };
  const kept = await harness.launchBrowser(config, { logoutOnClose: false });
  await kept.newContext();
  await kept.close();
  assert.deepEqual(kept.events, ['close browser'], 'an opted-out browser closes without a logout');
  const wrapped = await harness.launchBrowser(config);
  await wrapped.newContext();
  await wrapped.close();
  assert.deepEqual(wrapped.events, ['close browser']);
  assert.ok(wrapped.cookieReads.includes('context1'), 'by default the session is looked for first');
  assert.deepEqual(kept.cookieReads, [], 'an opted-out browser does not look for a session at all');
});

test('shouldKeepTheSession_whenTheCheckMarksTheContextBeforeClosingIt', async () => {
  // echart-note-draft-recovery closes a context to stand in for a crash, then asserts the lock the session left.
  const browser = fakeClosingBrowser();
  const log = warnings();
  harness.logoutOnClose(browser, logoutConfig, {
    log, logout: async (context) => { browser.events.push(`logout ${context.name}`); },
  });
  const crashed = harness.keepSessionOnClose(await browser.newContext());
  await browser.newContext();
  await crashed.close();
  await browser.close();
  assert.deepEqual(browser.events, ['close context1', 'logout context2', 'close browser'],
    'the kept context is closed without a logout, now and when the browser closes');
});

test('shouldLeaveASharedSessionToItsLastHolder_whenAContextMadeFromItsStorageStateCloses', async () => {
  // report-age-sex-visit makes a mobile context from the main context's storageState and closes it mid-check.
  const browser = fakeClosingBrowser();
  const log = warnings();
  harness.logoutOnClose(browser, logoutConfig, {
    log, logout: async (context) => { browser.events.push(`logout ${context.name}`); },
  });
  await browser.newContext({ session: 'S1' });
  const mobile = await browser.newContext({ session: 'S1' });
  await mobile.close();
  assert.deepEqual(browser.events, ['close context2'], 'the session the main context still uses is not ended');
  await browser.close();
  assert.deepEqual(browser.events, ['close context2', 'logout context1', 'close browser'],
    'the last holder logs the shared session out, once');
  assert.deepEqual(log.lines, []);
});

test('shouldLogEachSessionOut_whenTwoOpenContextsHoldDifferentSessions', async () => {
  const browser = fakeClosingBrowser();
  harness.logoutOnClose(browser, logoutConfig, {
    log: warnings(), logout: async (context) => { browser.events.push(`logout ${context.name}`); },
  });
  await browser.newContext({ session: 'S1' });
  await browser.newContext({ session: 'S2' });
  await browser.close();
  assert.deepEqual(browser.events, ['logout context1', 'logout context2', 'close browser']);
});

test('a CDS route or public qualification property cannot excuse an unproven network failure', () => {
  const recorder=createRecorder();
  recorder.requestFailures.push({label:'cds',url:'https://host/carlos/form/cdsImportStatus',resourceType:'fetch',
    errorText:'net::ERR_ABORTED',cdsMetadataEofEvidence:{classification:'CDS_METADATA_EOF_CONFIRMED'}});
  assert.throws(() => assertStrictPage(recorder), /fetch request failed/);
});

test('only Chromium built-in PDF renderer internal aborts are excluded',async()=>{
 const recorder=createRecorder(),page=fakePage();wireStrictPage(page,'pdf',recorder,{baseline:[]});
 const internal='chrome-extension://mhjfbmdgcfjbbpaeojofohoefgiehjai/06977c87-317a-4972-a20c-7abfa89ea907';
 const failure=(url,type='other',errorText='net::ERR_ABORTED')=>({url:()=>url,resourceType:()=>type,failure:()=>({errorText})});
 await page.emit('requestfailed',failure(internal));assert.equal(recorder.requestFailures.length,0);
 for(const request of [failure('https://host/carlos/pdf'),failure(internal,'script'),failure(internal,'other','net::ERR_FAILED'),failure(internal.replace('mhjfbmdgcfjbbpaeojofohoefgiehjai','anotherextension'))])await page.emit('requestfailed',request);
 assert.equal(recorder.requestFailures.length,4);
});

test('diagnostic redaction handles quoted JSON URLs and embedded Playwright addresses',()=>{
 const input=JSON.stringify({url:'https://host/carlos/route?demographic_no=123#private',nested:{message:'goto("/carlos/chart?demographic_no=456") failed'}},null,2);
 const output=harness.withoutQueryStrings(input);
 assert(!/123|456|demographic_no|private/.test(output));
 const parsed=JSON.parse(output);assert.equal(parsed.url,'https://host/carlos/route');
 assert.equal(parsed.nested.message,'goto("/carlos/chart") failed');
});

test('shared credential configuration refuses opted-in remote cleartext before login',()=>{
 assert.throws(()=>readConfig({env:{BASE_URL:'http://example.invalid/carlos',ALLOW_NON_LOCAL_BASE_URL:'true'}}),/must use https/);
 assert.doesNotThrow(()=>readConfig({env:{BASE_URL:'https://example.invalid/carlos',ALLOW_NON_LOCAL_BASE_URL:'true'}}));
 assert.doesNotThrow(()=>readConfig({env:{BASE_URL:'http://127.0.0.1:8080/carlos'}}));
});

// #6072: exercise the actual detector, including safe clinical/reference text.
for (const [body, headings, refused] of [
  ['HTTP Status: 500 Reference ID: synthetic', ['HTTP Status: 500'], true],
  ['Unable to complete the request', ['HTTP Status: 404'], true],
  ['HTTP Status 403', ['HTTP Status 403'], true],
  ['The patient quoted HTTP Status 404 from a portal.', ['Patient chart'], false],
  ['Portal troubleshooting\nHTTP Status: 500\nCall the clinic', ['Patient chart'], false],
  ['An error occurred\nReference ID: synthetic', ['An error occurred'], true],
  ['Clinical reference ID: 123', ['Patient chart'], false],
  ['An error occurred in the past medical history', ['Patient chart'], false],
]) {
  test(`error-page detector: ${body}`, async () => {
    const page = {url: () => 'https://127.0.0.1/carlos/chart', locator: selector => ({innerText: async () => body, allTextContents: async () => headings})};
    if (refused) await assert.rejects(harness.assertNotErrorPage(page, 'fixture'), /error page/);
    else assert.equal(await harness.assertNotErrorPage(page, 'fixture'), body);
  });
}
test('error-page detector preserves a failed body read', async () => {
  const page = {locator: () => ({innerText: async () => {throw new Error('page closed');}})};
  await assert.rejects(harness.assertNotErrorPage(page, 'fixture'), /page closed/);
});

test('runCheck reports late cancellation in structured results and retains cleanup errors', async () => {
  for (const phase of ['final request', 'cleanup', 'failed cleanup']) {
    const proc = fakeSignalProcess();
    let record;
    const lines = [];
    await runCheck({
      name: 'late-interruption', processRef: proc, env: { RESULT_JSON: 'result.json' },
      stdout: { log: line => lines.push(line) },
      writeFile: (_, body) => { record = JSON.parse(body); },
      run: async () => { if (phase === 'final request') await proc.emit('SIGTERM'); },
      cleanup: async () => {
        if (phase !== 'final request') await proc.emit('SIGTERM');
        if (phase === 'failed cleanup') throw new Error('fixture retained');
      },
    });
    assert.equal(proc.exitCode, 143);
    assert.equal(record.outcome, 'FAIL');
    assert.match(record.detail, /interrupted/);
    assert.match(lines[0], /^FAIL /);
    if (phase === 'failed cleanup') {
      assert.equal(record.cleanupFailed, true);
      assert.match(record.detail, /fixture retained/);
    }
  }
});
