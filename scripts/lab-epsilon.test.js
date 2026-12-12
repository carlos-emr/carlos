/* SPDX-License-Identifier: GPL-2.0-or-later */
// Pins the synthetic Epsilon feed that lab-epsilon-playwright-checks.js uploads (#4124): the
// row indices it asserts on a live deployment must keep pointing at the PDF and non-PDF payloads.
const test = require('node:test');
const assert = require('node:assert/strict');
const {
  removeEpsilonLabRows, buildFeed, assertGlucoseRows, PDF, HTML_PAYLOAD, PDF_ROW, HTML_ROW, HEADER, FT_LINE,
} = require('./lab-epsilon-playwright-checks');

const feed = buildFeed('PW4124TEST', 'FAKE-PWTEST');
const lines = feed.split('\r\n').filter(Boolean);

/** The OBX segments of the n-th PID, as the uploader stores them (one message per PID). */
function obxOfPatient(n) {
  const starts = lines.map((line, i) => (line.startsWith('PID') ? i : -1)).filter(i => i >= 0);
  const end = n + 1 < starts.length ? starts[n + 1] : lines.length;
  return lines.slice(starts[n], end).filter(line => line.startsWith('OBX')).map(line => line.split('|'));
}

test('is one Epsilon v2.3 ORU^R01 message with one MSH and two fictitious patients', () => {
  assert.ok(feed.includes('\r\n') && !/[^\r]\n/.test(feed), 'segments must be CR LF separated, as the samples are');
  assert.equal(lines.filter(line => line.startsWith('MSH')).length, 1);
  assert.match(lines[0], /^MSH\|\^~\\&\|Epsilon-System\|.*\|ORU\^R01\|.*\|2\.3\|/);
  const pids = lines.filter(line => line.startsWith('PID'));
  assert.equal(pids.length, 2);
  assert.match(pids[0], /\|FAKE-PWTEST\^Workflow\|\|19800102\|F$/);
  assert.match(pids[1], /\|FAKE-PW4124\^Second\|/);
});

test('groups every row under the header and names it by OBX-3.2', () => {
  for (const n of [0, 1]) {
    for (const obx of obxOfPatient(n)) assert.equal(obx[3].split('^')[0], HEADER);
  }
  const rows = obxOfPatient(0);
  assert.deepEqual(rows.map(obx => obx[2]), ['NM', 'NM', 'NM', 'FT', 'ED', 'ED']);
  assert.equal(rows[0][3].split('^')[1], 'Glucose Random');
  assert.equal(rows[3][5], FT_LINE);
});

test('the same code has two Toronto 01:30 observations and an undated observation after the service day', () => {
  const rows = obxOfPatient(0).filter(row => row[2] === 'NM');
  assert.equal(lines.find(line => line.startsWith('OBR|')).split('|')[6], '20251101235500');
  assert.ok(rows.every(row => row[3] === `${HEADER}^Glucose Random^GLU` && row[11] === 'F'));
  assert.deepEqual(rows.map(row => [row[5], row[14]]),
    [['4.1', '20251102013000-0400'], ['5.2', '20251102013000-0500'], ['6.3', undefined]]);
});

test('the JSP check detects missing or reordered readings and a substituted date', () => {
  const rows = [['4.1', '2025-11-02 01:30:00', 'Final'], ['5.2', '2025-11-02 01:30:00', 'Final'],
    ['6.3', '', 'Final']];
  assertGlucoseRows(rows, 'sample');
  assert.throws(() => assertGlucoseRows(rows.slice(1), 'sample'), /glucose result/);
  assert.throws(() => assertGlucoseRows([rows[1], rows[0], rows[2]], 'sample'), /glucose result/);
  rows[2][1] = '2025-11-01 23:55:00';
  assert.throws(() => assertGlucoseRows(rows, 'sample'), /glucose result/);
});

test('puts the PDF and the non-PDF ED payload at the rows the check addresses', () => {
  const rows = obxOfPatient(0);
  assert.equal(PDF_ROW.segment, 0);
  assert.equal(HTML_ROW.segment, 0);
  assert.equal(rows[PDF_ROW.group][5], `^TEXT^PDF^Base64^${PDF.toString('base64')}`);
  assert.equal(rows[HTML_ROW.group][5], `^TEXT^HTML^Base64^${HTML_PAYLOAD.toString('base64')}`);
  assert.equal(PDF.subarray(0, 5).toString('ascii'), '%PDF-');
});

function cleanupSql({left = '0'} = {}) {
  const writes = [], reads = [];
  return {writes, reads, rows() { return []; },
    execute(query) { writes.push(query); },
    value(query) { reads.push(query); return left; }};
}

test('two PID cleanup removes their unshared routing locks before deleting messages', () => {
  const sql = cleanupSql();
  removeEpsilonLabRows(sql, ['175', '176']);
  const statement = sql.writes.join('\n');
  assert.match(statement, /DELETE FROM providerLabRoutingLock WHERE lab_no IN \(175,176\) AND NOT EXISTS \(SELECT 1 FROM providerLabRouting other\s+WHERE other\.lab_no=providerLabRoutingLock\.lab_no AND other\.lab_type<>'HL7'\)/);
  assert.ok(statement.indexOf("DELETE FROM providerLabRouting WHERE lab_type='HL7'") < statement.indexOf('DELETE FROM providerLabRoutingLock'));
  assert.ok(statement.indexOf('DELETE FROM providerLabRoutingLock') < statement.indexOf('DELETE FROM hl7TextMessage'));
  // The final assertion uses the same ownership guard; a foreign DOC mutex is retained.
  assert.match(sql.reads.join('\n'), /FROM providerLabRoutingLock WHERE lab_no IN \(175,176\) AND NOT EXISTS/);
  assert.match(sql.reads.join('\n'), /other\.lab_type<>'HL7'/);
});

test('cleanup fails when either owned PID message or eligible lock remains', () => {
  assert.throws(() => removeEpsilonLabRows(cleanupSql({left:'1'}), ['175','176']), /not all removed/);
});

test('cleanup refuses invalid IDs without writes and does nothing for no owned messages', () => {
  for (const ids of [['0'], ['-1'], ['175); DELETE FROM document; --'], ['175', 'unknown']]) {
    const sql = cleanupSql();
    assert.throws(() => removeEpsilonLabRows(sql, ids), /Invalid owned Epsilon/);
    assert.deepEqual(sql.writes, []);
  }
  const sql = cleanupSql(); removeEpsilonLabRows(sql, []); assert.deepEqual(sql.writes, []);
});
