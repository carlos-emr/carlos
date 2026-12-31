/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const {createHash, randomUUID} = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const {EVENT_START, serverLogFromEnvironment, splitLogEvents, withoutRequestNumber} = require('./server-log');

const receiptName = /^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}\.json$/;
const incidentInLog = /\[incident ([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})\]/;
const incidentOnPage = /<p\b[^>]*\bid="incident-reference"[^>]*>[^<]*<code>\s*([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})\s*<\/code>/i;
const uploadReference = /^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/;
const uploadPrefix = /^\[lab-upload ([a-f0-9-]{36})\] /;
const labCauses = ['ca.uhn.hl7v2.HL7Exception', 'org.xml.sax.SAXParseException'];
const cppCauses = ['org.springframework.dao.DataAccessResourceFailureException',
  'org.hibernate.exception.JDBCConnectionException', 'java.sql.SQLTransientConnectionException'];
const types = {
  'upload.PhsStarHandler': {role: 'invalid-lab-parser', message: 'Unexpected error.:', causes: labCauses},
  'pageUtil.InsideLabUploadController': {role: 'invalid-lab-upload', message: 'Error occurred while processing uploaded lab file:',
    causes: ['java.lang.RuntimeException', ...labCauses]},
  'mvc.IncidentLog': {role: 'cpp-rollback', causes: cppCauses},
};
const cmlRules = [
  {role: 'invalid-cml-parser', logger: 'parsers.Factory', frame: 'parsers.CMLHandler.init',
    message: 'Could not create message handler: io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler. Using default message handler instead.',
    exception: 'ca.uhn.hl7v2.parser.EncodingNotSupportedException'},
  {role: 'invalid-cml-fallback', logger: 'parsers.Factory', frame: 'parsers.DefaultGenericHandler.init',
    message: 'Could not create message handler:', exception: 'ca.uhn.hl7v2.parser.EncodingNotSupportedException'},
  {role: 'invalid-cml-upload', logger: 'handlers.CMLHandler', frame: 'upload.MessageUploader.routeReport',
    message: 'Could not upload message:', exception: 'java.lang.Exception'},
];
const cmlLoggers = new Set(cmlRules.map(rule => rule.logger));

// What LogSafe.exceptionTrace writes: types and frames. A line with any other text, such as an exception's
// message, is not part of a recognized trace.
const typeLine = /^(?:Caused by: |Suppressed: )?([\w.$]+(?:Exception|Error|Throwable))$/;

// Include the timestamp, source location, message and redacted stack. A
// second occurrence with the same identity is ambiguous and fails the audit.
function eventDigest(first, stack) {
  const trace = stack.filter(line => line.startsWith('  at ') || typeLine.test(line));
  return createHash('sha256').update([first, ...trace].join('\n')).digest('hex');
}

function recognizedCmlEvent(event, message, first, stack) {
  const firstFrame = stack.map(line => /^ {2}at io\.github\.carlos_emr\.carlos\.lab\.ca\.all\.([\w.$]+):-?\d+$/.exec(line)?.[1]).find(Boolean);
  const causes = stack.map(line => typeLine.exec(line)?.[1]).filter(Boolean);
  const rule = cmlRules.find(item => item.logger === event.logger && item.message === message && item.frame === firstFrame
    && causes.length === 1 && causes[0] === item.exception);
  return rule ? {role: rule.role, digest: eventDigest(first, stack)} : null;
}

function recognizedEvent(event) {
  if (event.level !== 'ERROR') return null;
  const [first, ...rest] = event.text.split('\n');
  const body = first.slice(first.indexOf(') - ') + 4).trim();
  const prefix = uploadPrefix.exec(body);
  const reference = prefix?.[1];
  const message = prefix ? body.slice(prefix[0].length) : body;
  if (event.logger !== 'mvc.IncidentLog'
      && !uploadReference.test(reference)) return null;
  if (cmlLoggers.has(event.logger)) {
    const record = recognizedCmlEvent(event, message, first, rest);
    return record && {...record, reference};
  }
  if (!Object.hasOwn(types, event.logger)) return null;
  const rule = types[event.logger];
  const causes = rest.map(line => typeLine.exec(line)?.[1]).filter(Boolean);
  if (causes.length !== rule.causes.length || causes.some((name, i) => name !== rule.causes[i])) return null;
  let incident;
  if (rule.role === 'cpp-rollback') {
    incident = incidentInLog.exec(message)?.[1];
    if (!incident || !message.startsWith('Unhandled ' + cppCauses[0] + ' ') || !message.includes(' (POST) provider=')) return null;
  } else if (message !== rule.message) return null;
  return {role: rule.role, digest: eventDigest(first, rest), incident, reference};
}

function startFaultObservation(scenario, env = process.env, timing = {}) {
  const directory = env.CARLOS_PACKAGE_FAULT_RECEIPTS;
  if (!directory) return null;
  const log = serverLogFromEnvironment(env);
  if (!log.configured) throw new Error('Installed fault observation requires a readable application log');
  if (!['invalid-lab', 'cpp-rollback'].includes(scenario)) throw new Error('Unknown installed fault scenario');
  const mark = log.mark();
  const {timeoutMs = 15000, intervalMs = 500, settleMs = 1000} = timing;
  const pause = ms => new Promise(resolve => setTimeout(resolve, ms));
  return async function confirm(evidence = '', reference) {
    const incident = scenario === 'cpp-rollback' && incidentOnPage.exec(evidence)?.[1].toLowerCase();
    if (scenario === 'cpp-rollback' && !incident) throw new Error('The rejected CPP response did not identify its incident');
    if (scenario === 'invalid-lab' && !uploadReference.test(reference)) throw new Error('The rejected lab response did not identify its upload');
    let logged = '';
    function read() {
      logged = log.since(mark);
      const records = splitLogEvents(logged).map(recognizedEvent).filter(Boolean);
      return scenario === 'invalid-lab' ? records.filter(record => record.role.startsWith('invalid-') && record.reference === reference)
        : records.filter(record => record.role === 'cpp-rollback' && record.incident === incident);
    }
    const deadline = Date.now() + timeoutMs;
    const minimumEvents = scenario === 'invalid-lab' ? 2 : 1;
    let selected = read();
    let sawEvent = selected.length > 0;
    while (true) {
      const expected = selected.some(record => record.role.startsWith('invalid-cml-')) ? cmlRules.length : minimumEvents;
      if (selected.length >= expected) {
        // The stack and further events can reach journald after the HTTP response.
        await pause(settleMs);
        selected = read();
        break;
      }
      const remaining = deadline - Date.now();
      if (remaining <= 0) break;
      await pause(Math.min(intervalMs, remaining));
      selected = read();
      sawEvent ||= selected.length > 0;
    }
    // The rejected file's own text is unique to this run. It stands for a patient's report, which the
    // application must not write to its log: neither in an event of this upload nor in any other line.
    if (scenario === 'invalid-lab' && evidence && logged.includes(evidence)) {
      throw new Error('The application log repeats the text of the rejected lab file');
    }
    if (sawEvent && !selected.length) throw new Error('The application log lost a previously observed fault');
    if (selected.some(record => record.role.startsWith('invalid-cml-'))) {
      if (!/^SYNTHETIC INVALID LAB [A-F0-9]{8}$/.test(evidence)
          || selected.length !== cmlRules.length || selected.some((record, index) => record.role !== cmlRules[index].role)) {
        throw new Error('The rejected CML upload could not be correlated with its fixture and three journal events');
      }
    }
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

// The shell audit numbers records by LF. HAPI can echo a lone HL7 carriage
// return inside an exception message. Counting that byte as a new record
// would assign the next verified event to the wrong awk line.
async function* journalLines(logFile) {
  let pending = '';
  for await (const chunk of fs.createReadStream(logFile, {encoding: 'utf8'})) {
    const lines = (pending + chunk).split('\n');
    pending = lines.pop();
    for (const line of lines) yield line.replace(/\r$/, '');
  }
  if (pending) yield pending;
}

async function verifiedEventLines(logFile, directory) {
  const expected = new Map();
  const roles = new Set([...Object.values(types), ...cmlRules].map(rule => rule.role));
  for (const entry of fs.readdirSync(directory, {withFileTypes: true})) {
    if (!entry.isFile() || !receiptName.test(entry.name)) throw new Error('Invalid installed fault receipt');
    const events = JSON.parse(fs.readFileSync(path.join(directory, entry.name), 'utf8'));
    if (!Array.isArray(events) || events.length < 1 || events.length > cmlRules.length) throw new Error('Invalid installed fault list');
    if (events.some(event => event?.role?.startsWith('invalid-cml-'))
        && (events.length !== cmlRules.length || events.some((event, index) => event.role !== cmlRules[index].role))) {
      throw new Error('Incomplete installed CML fault list');
    }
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
  for await (const line of journalLines(logFile)) {
    lineNumber++;
    const header = EVENT_START.exec(line);
    if (header || line.startsWith('CATALINA ')) {
      finish();
      if (header && header[2] === 'ERROR' && (Object.hasOwn(types, header[3]) || cmlLoggers.has(header[3]))) {
        current = {level: header[2], logger: header[3], text: withoutRequestNumber(line), start: lineNumber};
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
