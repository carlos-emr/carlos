/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const {createHash, randomUUID} = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const readline = require('node:readline');
const {EVENT_START, serverLogFromEnvironment, splitLogEvents} = require('./server-log');

const receiptName = /^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}\.json$/;
const incidentInLog = /\[incident ([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})\]/;
const incidentOnPage = /<p\b[^>]*\bid="incident-reference"[^>]*>[^<]*<code>\s*([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})\s*<\/code>/i;
const labCauses = ['ca.uhn.hl7v2.HL7Exception', 'org.xml.sax.SAXParseException'];
const cppCauses = ['org.springframework.dao.DataAccessResourceFailureException',
  'org.hibernate.exception.JDBCConnectionException', 'java.sql.SQLTransientConnectionException'];
const types = {
  'upload.PhsStarHandler': {role: 'invalid-lab-parser', message: 'Unexpected error.:', causes: labCauses},
  'pageUtil.InsideLabUpload2Action': {role: 'invalid-lab-upload', message: 'Error occurred while processing uploaded lab file:',
    causes: ['java.lang.RuntimeException', ...labCauses]},
  'app.CarlosExceptionMappingInterceptor': {role: 'cpp-rollback', causes: cppCauses},
};

function recognizedEvent(event) {
  if (event.level !== 'ERROR' || !Object.hasOwn(types, event.logger)) return null;
  const rule = types[event.logger];
  const [first, ...rest] = event.text.split('\n');
  const message = first.slice(first.indexOf(') - ') + 4).trim();
  const causes = rest.map(line => /^(?:Caused by: |Suppressed: )?([\w.$]+(?:Exception|Error|Throwable))$/.exec(line)?.[1]).filter(Boolean);
  if (causes.length !== rule.causes.length || causes.some((name, i) => name !== rule.causes[i])) return null;
  let incident;
  if (rule.role === 'cpp-rollback') {
    incident = incidentInLog.exec(message)?.[1];
    if (!incident || !message.startsWith('Unhandled ' + cppCauses[0] + ' ') || !message.includes(' (POST) provider=')) return null;
  } else if (message !== rule.message) return null;
  // Include the timestamp, source location, message and redacted stack. A
  // second occurrence with the same identity is ambiguous and fails the audit.
  const trace = rest.filter(line => /^(?:  at |Caused by: |Suppressed: |[\w.$]+(?:Exception|Error|Throwable)$)/.test(line));
  const digest = createHash('sha256').update([first, ...trace].join('\n')).digest('hex');
  return {role: rule.role, digest, incident};
}

function startFaultObservation(scenario, env = process.env) {
  const directory = env.CARLOS_PACKAGE_FAULT_RECEIPTS;
  if (!directory) return null;
  const log = serverLogFromEnvironment(env);
  if (!log.configured) throw new Error('Installed fault observation requires a readable application log');
  const mark = log.mark();
  return function confirm(responseHtml = '') {
    const records = splitLogEvents(log.since(mark)).map(recognizedEvent).filter(Boolean);
    let selected;
    if (scenario === 'invalid-lab') {
      selected = records.filter(record => record.role.startsWith('invalid-lab-'));
    } else if (scenario === 'cpp-rollback') {
      const id = incidentOnPage.exec(responseHtml)?.[1].toLowerCase();
      if (!id) throw new Error('The rejected CPP response did not identify its incident');
      selected = records.filter(record => record.role === 'cpp-rollback' && record.incident === id);
    } else throw new Error('Unknown installed fault scenario');
    if (new Set(selected.map(record => record.role)).size !== selected.length) {
      throw new Error('Multiple indistinguishable errors occurred during one owned fault request');
    }
    if (scenario === 'invalid-lab' && selected.length === 1) {
      throw new Error('The two errors from the rejected lab upload could not be correlated');
    }
    // Successful UI and database assertions still govern the scenario. A
    // rejection that emits no ERROR needs no exemption from the global audit.
    if (!selected.length) return;
    const events = selected.map(({role, digest}) => ({role, digest}));
    fs.writeFileSync(path.join(directory, randomUUID() + '.json'), JSON.stringify(events) + '\n',
      {flag: 'wx', mode: 0o600});
  };
}

async function verifiedEventLines(logFile, directory) {
  const expected = new Map();
  const roles = new Set(Object.values(types).map(rule => rule.role));
  for (const entry of fs.readdirSync(directory, {withFileTypes: true})) {
    if (!entry.isFile() || !receiptName.test(entry.name)) throw new Error('Invalid installed fault receipt');
    const events = JSON.parse(fs.readFileSync(path.join(directory, entry.name), 'utf8'));
    if (!Array.isArray(events) || events.length < 1 || events.length > 2) throw new Error('Invalid installed fault list');
    for (const {role, digest} of events) {
      if (!roles.has(role) || !/^[a-f0-9]{64}$/.test(digest) || expected.has(digest)) throw new Error('Invalid or repeated installed fault event');
      expected.set(digest, role);
    }
  }
  if (!expected.size) return [];
  const found = new Map();
  let current, lineNumber = 0;
  function finish() {
    const record = current && recognizedEvent(current);
    if (record && expected.get(record.digest) === record.role) {
      if (found.has(record.digest)) throw new Error('An installed fault matches multiple journal events');
      found.set(record.digest, [current.start, record.role]);
    }
    current = null;
  }
  const lines = readline.createInterface({input: fs.createReadStream(logFile), crlfDelay: Infinity});
  for await (const line of lines) {
    lineNumber++;
    const header = EVENT_START.exec(line);
    if (header || line.startsWith('CATALINA ')) {
      finish();
      if (header && header[2] === 'ERROR' && Object.hasOwn(types, header[3])) {
        current = {level: header[2], logger: header[3], text: line, start: lineNumber};
      }
    } else if (current) current.text += '\n' + line;
  }
  finish();
  if (found.size !== expected.size) throw new Error('The audited journal is missing an observed installed fault');
  return [...found.values()];
}

if (require.main === module) {
  verifiedEventLines(process.argv[2], process.argv[3]).then(lines => {
    for (const [number, role] of lines) process.stdout.write(number + '\t' + role + '\n');
  }).catch(() => {
    console.error('Could not reconcile the installed fault receipts with the application log');
    process.exitCode = 2;
  });
}

module.exports = {startFaultObservation, verifiedEventLines};
