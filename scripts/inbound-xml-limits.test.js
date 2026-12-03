/* SPDX-License-Identifier: GPL-2.0-or-later */
// Pins the synthetic input that inbound-xml-limits-playwright-checks.js uploads (#6494), so the
// check cannot pass by uploading files that no longer reach the limits it claims to cross.
const test = require('node:test');
const assert = require('node:assert/strict');
const {
  buildInputs, excellerisBatch, excellerisMessage, phsXml, escapedCharacters, elementDepth,
  MAX_DEPTH, JDK_ENTITY_DEFAULT,
} = require('./inbound-xml-limits-playwright-checks');
const { hrmXml } = require('./lib/gap-records-hrm-fixture');

const PATIENT = 'FAKE-PW0123456789abcdef';
const inputs = buildInputs({ stamp: 'ABCD1234', digits: '1234567', deepDigits: '7654321', patientLast: PATIENT });

test('the escaped batch crosses the JDK default and stays within every limit CARLOS keeps', () => {
  assert.ok(escapedCharacters(inputs.escapedBatch) > JDK_ENTITY_DEFAULT);
  assert.ok(elementDepth(inputs.escapedBatch) <= MAX_DEPTH);
  assert.equal(elementDepth(inputs.escapedBatch), 2);
});

test('the nested batch is one level past the depth limit and small', () => {
  assert.equal(elementDepth(inputs.deepBatch), MAX_DEPTH + 1);
  assert.ok(escapedCharacters(inputs.deepBatch) < JDK_ENTITY_DEFAULT);
  assert.ok(inputs.deepBatch.includes('XML-LIMITS-DEEP') && !inputs.deepBatch.includes('XML-LIMITS-TAIL'));
});

test('each batch writes its messages with nothing between them, since the handler reads every child', () => {
  for (const batch of [inputs.escapedBatch, inputs.deepBatch]) {
    assert.match(batch, /^<\?xml version="1\.0" encoding="UTF-8"\?>\n<HL7Messages [^>]*><Message MsgID="1">/);
    assert.ok(!/<\/Message>\s+<Message/.test(batch) && batch.endsWith('</Message></HL7Messages>'));
    assert.equal((batch.match(/<Message MsgID=/g) || []).length, 3);
  }
});

test('every accession is unique to the run and appears in its own batch only', () => {
  const all = [...inputs.escapedAccessions, ...inputs.deepAccessions];
  assert.equal(new Set(all).size, 6);
  for (const accession of all) assert.match(accession, /^2026-\d{9}$/);
  for (const accession of inputs.escapedAccessions) {
    assert.ok(inputs.escapedBatch.includes(`ORC|RE||${accession}|${accession}`));
    assert.ok(!inputs.deepBatch.includes(accession));
  }
  for (const accession of inputs.deepAccessions) assert.ok(inputs.deepBatch.includes(`ORC|RE||${accession}|${accession}`));
});

test('the messages name only the run\'s fictitious patient', () => {
  const message = excellerisMessage({ accession: '2026-000000001', controlId: 'C1', patientLast: PATIENT, note: 'n' });
  assert.match(message, /^MSH\|\^~\\&\|PATHL7\|/);
  assert.ok(message.includes(`PID|||||${PATIENT}^Workflow^^^^^L||19800102|F`));
  assert.equal(message.split('\n').length, 7);
  assert.ok(excellerisBatch([message]).includes('MSH|^~\\&amp;|PATHL7|'));
  for (const batch of [inputs.escapedBatch, inputs.deepBatch]) {
    assert.equal((batch.match(/PID\|\|\|\|\|([^^]*)\^/g) || []).filter((pid) => !pid.includes(PATIENT)).length, 0);
  }
});

test('the PHS/STAR messages cross the escaped-character default and the depth limit', () => {
  assert.equal(escapedCharacters(inputs.phsEscaped), JDK_ENTITY_DEFAULT + 2);
  assert.ok(elementDepth(inputs.phsEscaped) <= MAX_DEPTH);
  assert.ok(elementDepth(inputs.phsDeep) > MAX_DEPTH);
  assert.ok(!phsXml('x').includes('<!DOCTYPE'));
  assert.ok(phsXml('x').includes('<CM_MSG.1>ADT</CM_MSG.1><CM_MSG.2>A01</CM_MSG.2>'),
    'an ADT^A01, which the PHS/STAR handler reads and does not store');
});

test('the HRM narratives cross the escaped-character default and the depth limit in the owned report', () => {
  const escaped = hrmXml(PATIENT, 'R1', inputs.hrmEscaped);
  assert.ok(escapedCharacters(escaped) >= 150000);
  assert.ok(elementDepth(escaped) <= MAX_DEPTH);
  assert.ok(elementDepth(hrmXml(PATIENT, 'R2', inputs.hrmDeep)) > MAX_DEPTH);
});

test('the depth scanner counts the root as 1 and skips the declaration and self-closing elements', () => {
  assert.equal(elementDepth('<?xml version="1.0"?><a><b/><c><d>x</d></c></a>'), 3);
  assert.equal(elementDepth('<a x="1"></a>'), 1);
});
