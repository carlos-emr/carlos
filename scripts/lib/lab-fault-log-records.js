/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
const assert = require('node:assert/strict');
const {withoutRequestNumber} = require('./server-log');

/** Parse the complete measured journal, retaining only the expected database refusals.
 * The application logs a refusal by its types and frames only: a database quotes the value it refuses, and that
 * value belongs to a patient's report. The database's message stands in the warning that Hibernate writes for the
 * same upload, so every ERROR must follow exactly one such warning.
 * A recognized non-error JUL record is a boundary, never part of an ERROR stack.
 * Unknown records, severe/fatal records and unrelated exception traces fail closed.
 */
function faultErrorRecords(text, expectedSqlMessage) {
  assert.equal(typeof expectedSqlMessage, 'string');
  assert(expectedSqlMessage && !/[\r\n]/.test(expectedSqlMessage));
  const log4j = /^(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2},\d{3}) +(TRACE|DEBUG|INFO|WARN|ERROR|FATAL) +([^\r\n]+)$/;
  const jul = /^(\d{1,2}-(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)-\d{4} \d{2}:\d{2}:\d{2}\.\d{3}) (SEVERE|WARNING|INFO|CONFIG|FINE|FINER|FINEST) \[[^\]\r\n]+\] (?:[A-Za-z_$][\w$]*\.)+[A-Za-z_$][\w$]* [^\r\n]+$/;
  const upload = /\) - (\[lab-upload [a-f0-9-]{36}\] )?/;
  const warning = /^spi\.SqlExceptionHelper \(SqlExceptionHelper\.java:\d+\) - (?:\[lab-upload [a-f0-9-]{36}\] )?\(conn=\d+\) (.*)$/;
  const frame = /^ {2}at [^\s()]+:-?\d+$/;
  const errors = [];
  let current = null;
  let refused = null;
  function finish() {
    if (current?.error) {
      assert(current.rootSeen && current.causeSeen, 'Incomplete measured CML exception trace');
    }
  }
  for (const line of String(text).split(/\r?\n/)) {
    if (!line.trim()) continue;
    const header = log4j.exec(withoutRequestNumber(line));
    if (header) {
      finish();
      assert.notEqual(header[2], 'FATAL', 'Unexpected fatal Log4j record');
      current = {error: header[2] === 'ERROR', rootSeen: false, causeSeen: false};
      const own = upload.exec(header[3])?.[1] || '';
      if (header[2] === 'WARN' && warning.exec(header[3])?.[1] === expectedSqlMessage) {
        assert.equal(refused, null, 'A database refusal was not followed by its error event');
        refused = own;
      }
      if (current.error) {
        assert.equal(refused, own, 'A measured error does not follow the expected database refusal of its upload');
        refused = null;
        current.parts = [line, header[1], header[3], ''];
        errors.push(current.parts);
      }
      continue;
    }
    const java = jul.exec(line);
    if (java) {
      finish();
      assert.notEqual(java[2], 'SEVERE', 'Unexpected severe JUL record');
      current = {error: false};
      continue;
    }
    assert(current?.error, 'Unknown journal record or unexpected non-error continuation');
    if (!current.rootSeen) {
      assert(line === 'org.hibernate.exception.JDBCConnectionException', 'Unexpected root exception trace');
      current.rootSeen = true;
    } else if (line.startsWith('Caused by:')) {
      assert(line === 'Caused by: java.sql.SQLTransientConnectionException', 'Unexpected SQL cause or independent exception trace');
      assert.equal(current.causeSeen, false, 'Duplicate exception cause');
      current.causeSeen = true;
    } else {
      assert(frame.test(line) || line === '  [remaining frames omitted]', 'Unknown exception-stack continuation');
    }
    current.parts[3] += line + '\n';
  }
  finish();
  assert.equal(refused, null, 'A database refusal was not followed by its error event');
  return errors;
}
module.exports = {faultErrorRecords};
