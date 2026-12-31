/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * scripts/lib/server-log.js lets the lab-upload rollback and signed-feed checks assert on the server
 * log (#4436): after a database rejection the ERROR log must name the database's own message, and
 * Hibernate's HHH000099 session assertion must be absent.
 */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { splitLogEvents, storageFailureLogProblems, serverLogFromEnvironment } = require('./lib/server-log');

const PROBE = 'Synthetic upload rollback probe';

// The log of a rejected insert as 2026.08.0~alpha19 wrote it: the database error only at WARN, then
// Hibernate's own assertion, then the upload's ERROR with the cleanup in its stack.
const BEFORE_FIX = [
  `2026-10-08 11:00:01,101 WARN  hibernate.SqlExceptionHelper (SqlExceptionHelper.java:145) - SQL Error: 1644, SQLState: 45000`,
  `2026-10-08 11:00:01,102 WARN  hibernate.SqlExceptionHelper (SqlExceptionHelper.java:146) - (conn=44) ${PROBE}`,
  `2026-10-08 11:00:01,140 ERROR hibernate.AssertionFailure (AssertionFailure.java:23) - HHH000099: an assertion failure occurred (this may indicate a bug in Hibernate, but is more likely due to unsafe use of the session): org.hibernate.AssertionFailure: Entry for instance of 'io.github.carlos_emr.carlos.commn.model.Hl7TextInfo' has a null identifier`,
  `org.hibernate.AssertionFailure: Entry for instance of 'io.github.carlos_emr.carlos.commn.model.Hl7TextInfo' has a null identifier`,
  `\tat io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader.clean(MessageUploader.java:644)`,
  `2026-10-08 11:00:01,150 ERROR lab.InsideLabUploadController (InsideLabUploadController.java:205) - Error occurred while processing uploaded lab file`,
  '',
].join('\n');

// What a rejected insert logs once clean no longer runs in the failed session: the database's own message in
// Hibernate's warning, and at ERROR the types of the failure and where it arose.
const UPLOAD = '[lab-upload 00000000-0000-4000-8000-000000000001] ';
const AFTER_FIX = [
  `2026-10-08 11:00:01,101 WARN  spi.SqlExceptionHelper (SqlExceptionHelper.java:143) - ${UPLOAD}HHH000247: ErrorCode: 1644, SQLState: 45000`,
  `2026-10-08 11:00:01,102 WARN  spi.SqlExceptionHelper (SqlExceptionHelper.java:144) - ${UPLOAD}(conn=44) ${PROBE}`,
  `2026-10-08 11:00:01,140 INFO  upload.MessageUploader (MessageUploader.java:662) - ${UPLOAD}Not cleaning up a failed lab upload: its transaction is already rollback-only, so nothing it wrote can commit`,
  `2026-10-08 11:00:01,141 ERROR handlers.HL7Handler (HL7Handler.java:98) - ${UPLOAD}Could not upload message: `,
  `org.hibernate.exception.JDBCConnectionException`,
  `  at org.hibernate.exception.internal.StandardSQLExceptionConverter.convert:34`,
  `  [remaining frames omitted]`,
  `Caused by: java.sql.SQLTransientConnectionException`,
  `  at org.mariadb.jdbc.export.ExceptionFactory.createException:333`,
  '',
].join('\n');

test('splitLogEvents keeps stack lines with the event that precedes them', () => {
  const events = splitLogEvents(AFTER_FIX);
  assert.deepEqual(events.map((event) => [event.level, event.logger]), [
    ['WARN', 'spi.SqlExceptionHelper'],
    ['WARN', 'spi.SqlExceptionHelper'],
    ['INFO', 'upload.MessageUploader'],
    ['ERROR', 'handlers.HL7Handler'],
  ]);
  assert.match(events[3].text, /Caused by: java\.sql\.SQLTransientConnectionException/);
});

// What the server appends to the first line of each event of a request.
const numbered = (text) => text.replace(/^\d{4}-\d\d-\d\d .*$/gm, '$& [request 00000000-0000-4000-8000-0000000000aa]');

test('splitLogEvents reads the same events whether or not their lines name the request', () => {
  assert.notEqual(numbered(AFTER_FIX), AFTER_FIX);
  assert.deepEqual(splitLogEvents(numbered(AFTER_FIX)), splitLogEvents(AFTER_FIX));
  assert.deepEqual(storageFailureLogProblems(numbered(AFTER_FIX), PROBE), []);
  // Only the server's own mark at the end of the line goes, not something like it in a message.
  const message = '2026-10-08 11:00:01,101 WARN  a.B (B.java:1) - [request 00000000-0000-4000-8000-0000000000aa] FAKE';
  assert.equal(splitLogEvents(message)[0].text, message);
});

test('splitLogEvents drops text before the first event header', () => {
  assert.deepEqual(splitLogEvents('\tat truncated.Frame(Frame.java:1)\nnot a header').length, 0);
  assert.deepEqual(splitLogEvents(null), []);
});

test('storageFailureLogProblems reports the pre-fix log: a session assertion and no real cause at ERROR', () => {
  // The database message is present, but only at WARN, which is all the issue says an administrator got.
  const problems = storageFailureLogProblems(BEFORE_FIX, PROBE);
  assert.equal(problems.length, 2);
  assert.match(problems[0], /Hibernate session assertion \(HHH000099\).*hibernate\.AssertionFailure/);
  assert.match(problems[1], /no ERROR event names the database's refusal/);
});

test('storageFailureLogProblems accepts the fixed log, with and without an upload reference', () => {
  assert.deepEqual(storageFailureLogProblems(AFTER_FIX, PROBE), []);
  // The signed feed's uploads carry no reference.
  assert.deepEqual(storageFailureLogProblems(AFTER_FIX.replaceAll(UPLOAD, ''), PROBE), []);
});

test('storageFailureLogProblems refuses an ERROR that quotes the database, which can repeat a value of the report', () => {
  for (const quoted of [
    AFTER_FIX.replace('org.hibernate.exception.JDBCConnectionException',
      `$&: could not execute statement [(conn=44) ${PROBE}] [insert into hl7TextInfo (...) values (...)]`),
    AFTER_FIX.replace('Caused by: java.sql.SQLTransientConnectionException', `$&: (conn=44) ${PROBE}`),
    `${AFTER_FIX}2026-10-08 11:00:01,142 ERROR handlers.HL7Handler (HL7Handler.java:99) - ${UPLOAD}${PROBE}\n`,
  ]) {
    const problems = storageFailureLogProblems(quoted, PROBE);
    assert.equal(problems.length, 1);
    assert.match(problems[0], /ERROR event quotes the database's own message/);
  }
});

test('storageFailureLogProblems ties the refusal at ERROR to the database message of the same upload', () => {
  const another = UPLOAD.replace('000001', '000002');
  const warning = AFTER_FIX.split('\n')[1];
  for (const unrelated of [
    AFTER_FIX.replace(PROBE, 'Another refusal'),
    AFTER_FIX.replace(`${warning}\n`, ''),
    AFTER_FIX.replace(warning, warning.replace(UPLOAD, another)),
    AFTER_FIX.replace(warning, warning.replace(UPLOAD, '')),
    AFTER_FIX.replace(warning, warning.replace('spi.SqlExceptionHelper', 'other.Reader')),
  ]) {
    const problems = storageFailureLogProblems(unrelated, PROBE);
    assert.equal(problems.length, 1);
    assert.match(problems[0], /no refusal at ERROR belongs to the upload/);
  }
});

test('storageFailureLogProblems says so when nothing was logged, e.g. the wrong unit was named', () => {
  const problems = storageFailureLogProblems('', PROBE);
  assert.equal(problems.length, 1);
  assert.match(problems[0], /nothing was logged.*may read it/);
});

test('storageFailureLogProblems recognizes the assertion by its message when the logger is renamed', () => {
  const log = `2026-10-08 11:00:01,140 ERROR hibernate.Something (X.java:1) - HHH000099: an assertion failure occurred\n${AFTER_FIX}`;
  assert.match(storageFailureLogProblems(log, PROBE)[0], /session assertion/);
});

test('serverLogFromEnvironment is not configured without a source and reads nothing', () => {
  const reader = serverLogFromEnvironment({});
  assert.equal(reader.configured, false);
  assert.equal(reader.mark(), null);
  assert.equal(reader.since(null), '');
});

test('serverLogFromEnvironment rejects a journal unit that is not a unit name', () => {
  for (const bad of ['--output=json', '-n', 'carlos-emr; id', 'a b', '']) {
    if (bad === '') {
      assert.equal(serverLogFromEnvironment({ LAB_UPLOAD_JOURNAL_UNIT: bad }).configured, false);
      continue;
    }
    assert.throws(() => serverLogFromEnvironment({ LAB_UPLOAD_JOURNAL_UNIT: bad }), /LAB_UPLOAD_JOURNAL_UNIT/);
  }
  assert.equal(serverLogFromEnvironment({ LAB_UPLOAD_JOURNAL_UNIT: 'carlos-emr@host.service' }).configured, true);
});

test('serverLogFromEnvironment reads only what a log file gained after the mark', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'server-log-test-'));
  try {
    const file = path.join(dir, 'catalina.out');
    fs.writeFileSync(file, '2026-10-08 10:00:00,000 ERROR old.Logger (Old.java:1) - before the check\n');
    const reader = serverLogFromEnvironment({ LAB_UPLOAD_SERVER_LOG: file });
    assert.equal(reader.configured, true);
    const mark = reader.mark();
    fs.appendFileSync(file, AFTER_FIX);
    const events = splitLogEvents(reader.since(mark));
    assert.equal(events.length, 4);
    assert.ok(events.every((event) => !event.text.includes('before the check')));

    // A log rotated or truncated below the mark is read from its start rather than skipped.
    fs.writeFileSync(file, '2026-10-08 12:00:00,000 ERROR new.Logger (New.java:1) - after rotation\n');
    assert.match(reader.since(mark), /after rotation/);
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('serverLogFromEnvironment reads a replaced log from its start even when it outgrew the mark', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'server-log-test-'));
  try {
    const file = path.join(dir, 'catalina.out');
    fs.writeFileSync(file, '2026-10-08 10:00:00,000 ERROR old.Logger (Old.java:1) - before the check\n');
    const reader = serverLogFromEnvironment({ LAB_UPLOAD_SERVER_LOG: file });
    const mark = reader.mark();

    // Rotation by rename: a new file takes the name and is already larger than the mark when read.
    const replacement = path.join(dir, 'catalina.out.new');
    fs.writeFileSync(replacement, `${AFTER_FIX}${AFTER_FIX}`);
    fs.renameSync(replacement, file);

    const events = splitLogEvents(reader.since(mark));
    assert.equal(events.length, 8, 'the whole replacement log, not the part past the old offset');
    assert.deepEqual(storageFailureLogProblems(reader.since(mark), PROBE), []);
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('serverLogFromEnvironment reads a truncated log from its start even after it regrew past the mark', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'server-log-test-'));
  try {
    const file = path.join(dir, 'catalina.out');
    fs.writeFileSync(file, '2026-10-08 10:00:00,000 ERROR old.Logger (Old.java:1) - before the check\n');
    const reader = serverLogFromEnvironment({ LAB_UPLOAD_SERVER_LOG: file });
    const mark = reader.mark();

    // copytruncate-style rotation: the same file is emptied and written again beyond its old length.
    fs.writeFileSync(file, `${AFTER_FIX}${AFTER_FIX}`);

    assert.equal(splitLogEvents(reader.since(mark)).length, 8);
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('serverLogFromEnvironment keeps reading after the mark when the same log only grew', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'server-log-test-'));
  try {
    const file = path.join(dir, 'catalina.out');
    fs.writeFileSync(file, '');
    const reader = serverLogFromEnvironment({ LAB_UPLOAD_SERVER_LOG: file });
    const emptyMark = reader.mark();
    fs.appendFileSync(file, AFTER_FIX);
    assert.equal(splitLogEvents(reader.since(emptyMark)).length, 4, 'a mark taken on an empty log');

    const mark = reader.mark();
    fs.appendFileSync(file, BEFORE_FIX);
    const later = splitLogEvents(reader.since(mark));
    assert.equal(later.length, 4);
    assert.ok(later.every((event) => !event.text.includes('Not cleaning up')), 'nothing from before the mark');
  } finally {
    fs.rmSync(dir, { recursive: true, force: true });
  }
});

test('serverLogFromEnvironment brackets the journal with a cursor and passes the unit as one argument', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'server-log-test-'));
  const originalPath = process.env.PATH;
  try {
    const argsFile = path.join(dir, 'args.log');
    // Stands in for journalctl: prints a cursor for `-n 1 --show-cursor`, and a log for `--after-cursor`.
    fs.writeFileSync(path.join(dir, 'journalctl'), [
      '#!/bin/sh',
      `printf '%s\\n' "$*" >> '${argsFile}'`,
      'case "$*" in',
      '  *--show-cursor*) printf "2026-10-08 10:00:00,000 INFO  old.Logger (Old.java:1) - old\\n-- cursor: s=abc;i=1\\n" ;;',
      '  *--after-cursor=s=abc\\;i=1*) printf "%s" "$LOG_AFTER" ;;',
      '  *) printf "unexpected arguments\\n" ;;',
      'esac',
      '',
    ].join('\n'), { mode: 0o755 });
    process.env.PATH = `${dir}${path.delimiter}${originalPath}`;
    process.env.LOG_AFTER = AFTER_FIX;
    const reader = serverLogFromEnvironment({ LAB_UPLOAD_JOURNAL_UNIT: 'carlos-emr' });
    assert.equal(reader.configured, true);
    const mark = reader.mark();
    assert.deepEqual(mark, { cursor: 's=abc;i=1' });
    assert.deepEqual(storageFailureLogProblems(reader.since(mark), PROBE), []);
    const calls = fs.readFileSync(argsFile, 'utf8').trim().split('\n');
    assert.equal(calls.length, 2);
    assert.match(calls[0], /^-u carlos-emr --no-pager -q -o cat -n 1 --show-cursor$/);
    assert.match(calls[1], /^-u carlos-emr --no-pager -q -o cat --after-cursor=s=abc;i=1$/);
  } finally {
    process.env.PATH = originalPath;
    delete process.env.LOG_AFTER;
    fs.rmSync(dir, { recursive: true, force: true });
  }
});
