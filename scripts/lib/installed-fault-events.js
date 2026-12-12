/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const {createHash, randomUUID} = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const {EVENT_START, serverLogFromEnvironment, splitLogEvents} = require('./server-log');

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
  'pageUtil.InsideLabUpload2Action': {role: 'invalid-lab-upload', message: 'Error occurred while processing uploaded lab file:',
    causes: ['java.lang.RuntimeException', ...labCauses]},
  'app.CarlosExceptionMappingInterceptor': {role: 'cpp-rollback', causes: cppCauses},
  'pageUtil.EctConsultationFormFax2Action': {role: 'consultation-no-sender'},
  'core.FaxSender': {role: 'fax-relay-refusal', causes: ['io.github.carlos_emr.carlos.fax.provider.FaxProviderException']},
};
const cmlRules = [
  {role: 'invalid-cml-parser', logger: 'parsers.Factory', frame: 'parsers.CMLHandler.init',
    message: 'Could not create message handler: io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler. Using default message handler instead.',
    exception: 'ca.uhn.hl7v2.parser.EncodingNotSupportedException'},
  {role: 'invalid-cml-fallback', logger: 'parsers.Factory', frame: 'parsers.DefaultGenericHandler.init',
    message: 'Could not create message handler', exception: 'java.lang.StringIndexOutOfBoundsException'},
  {role: 'invalid-cml-upload', logger: 'handlers.CMLHandler', frame: 'upload.MessageUploader.routeReport',
    message: 'Could not upload message:', exception: 'java.lang.Exception'},
  {role: 'invalid-cml-handler', logger: 'handlers.CMLHandler', frame: 'upload.MessageUploader.routeReport',
    message: 'Error', exception: 'java.lang.Exception'},
];
const cmlLoggers = new Set(cmlRules.map(rule => rule.logger));

function recognizedCmlEvent(event, message, stack) {
  const firstFrame = stack.map(line => /^\s+at io\.github\.carlos_emr\.carlos\.lab\.ca\.all\.([\w.$]+)\(/.exec(line)?.[1]).find(Boolean);
  const causes = stack.map(line => /^(?:Caused by: |Suppressed: )?([\w.$]+(?:Exception|Error))(?::|$)/.exec(line)?.[1]).filter(Boolean);
  const rule = cmlRules.find(item => item.logger === event.logger && item.message === message && item.frame === firstFrame
    && causes.length === 1 && causes[0] === item.exception);
  if (!rule) return null;
  const markers = new Set(event.text.match(/SYNTHETIC INVALID LAB [A-F0-9]{8}\b/g));
  const digest = createHash('sha256').update(event.text.trimEnd()).digest('hex');
  return {role: rule.role, digest, marker: markers.size === 1 ? [...markers][0] : null};
}

function recognizedEvent(event) {
  if (event.level !== 'ERROR') return null;
  const [first, ...rest] = event.text.split('\n');
  if (event.logger === 'pageUtil.EctConsultationFormFax2Action') {
    // Only the empty or omitted account from an observed cover-page submission.
    const match = / \(EctConsultationFormFax2Action\.java:242\) - Consultation fax aborted: no active fax account configured for the sender fax number(?: (null)?)?$/.exec(first);
    if (!match || rest.some(line => line.trim())) return null;
    return {role: types[event.logger].role, sender: match[1] ?? '', digest: createHash('sha256').update(first).digest('hex')};
  }
  const body = first.slice(first.indexOf(') - ') + 4).trim();
  const prefix = uploadPrefix.exec(body);
  const reference = prefix?.[1];
  const message = prefix ? body.slice(prefix[0].length) : body;
  if (event.logger !== 'app.CarlosExceptionMappingInterceptor' && event.logger !== 'core.FaxSender'
      && !uploadReference.test(reference)) return null;
  if (cmlLoggers.has(event.logger)) {
    const record = recognizedCmlEvent(event, message, rest);
    return record && {...record, reference};
  }
  if (!Object.hasOwn(types, event.logger)) return null;
  const rule = types[event.logger];
  const causes = rest.map(line => /^(?:Caused by: |Suppressed: )?([\w.$]+(?:Exception|Error|Throwable))$/.exec(line)?.[1]).filter(Boolean);
  if (causes.length !== rule.causes.length || causes.some((name, i) => name !== rule.causes[i])) return null;
  let incident, faxId;
  if (rule.role === 'cpp-rollback') {
    incident = incidentInLog.exec(message)?.[1];
    if (!incident || !message.startsWith('Unhandled ' + cppCauses[0] + ' ') || !message.includes(' (POST) provider=')) return null;
  } else if (rule.role === 'fax-relay-refusal') {
    faxId = /^Fax send failed for fax id ([1-9]\d*) using provider MIDDLEWARE$/.exec(body)?.[1];
    if (!faxId || !/^  at io\.github\.carlos_emr\.carlos\.fax\.provider\.MiddlewareFaxProviderClient\.sendFax:\d+$/.test(rest[1])
        || !rest.some(line => /^  at io\.github\.carlos_emr\.carlos\.fax\.core\.FaxSender\.send:\d+$/.test(line))
        || rest.some(line => /^(?:Caused by:|Suppressed:|\[repeated or truncated exception)/.test(line))) return null;
  } else if (message !== rule.message) return null;
  // Include the timestamp, source location, message and redacted stack. A
  // second occurrence with the same identity is ambiguous and fails the audit.
  const trace = rest.filter(line => /^(?:  at |Caused by: |Suppressed: |[\w.$]+(?:Exception|Error|Throwable)$)/.test(line));
  const digest = createHash('sha256').update([first, ...trace].join('\n')).digest('hex');
  return {role: rule.role, digest, incident, reference, faxId};
}

function startFaultObservation(scenario, env = process.env, timing = {}) {
  const directory = env.CARLOS_PACKAGE_FAULT_RECEIPTS;
  if (!directory) return null;
  const log = serverLogFromEnvironment(env);
  if (!log.configured) throw new Error('Installed fault observation requires a readable application log');
  if (!['invalid-lab', 'cpp-rollback', 'fax-relay-refusal', 'consultation-no-sender'].includes(scenario)) throw new Error('Unknown installed fault scenario');
  const mark = log.mark();
  const {timeoutMs = 15000, intervalMs = 500, settleMs = 1000} = timing;
  const pause = ms => new Promise(resolve => setTimeout(resolve, ms));
  return async function confirm(evidence = '', reference) {
    const incident = scenario === 'cpp-rollback' && incidentOnPage.exec(evidence)?.[1].toLowerCase();
    if (scenario === 'cpp-rollback' && !incident) throw new Error('The rejected CPP response did not identify its incident');
    if (scenario === 'invalid-lab' && !uploadReference.test(reference)) throw new Error('The rejected lab response did not identify its upload');
    if (scenario === 'fax-relay-refusal' && (typeof evidence !== 'string' || !/^[1-9]\d*$/.test(evidence))) {
      throw new Error('The refused relay send did not identify its owned fax job');
    }
    if (scenario === 'consultation-no-sender' && evidence !== '' && evidence !== null) {
      throw new Error('The refused consultation included a sender account');
    }
    function read() {
      const records = splitLogEvents(log.since(mark)).map(recognizedEvent).filter(Boolean);
      if (scenario === 'consultation-no-sender') return records.filter(record => record.role === scenario && record.sender === String(evidence));
      if (scenario === 'fax-relay-refusal') return records.filter(record => record.role === scenario && record.faxId === evidence);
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
    if (sawEvent && !selected.length) throw new Error('The application log lost a previously observed fault');
    if (scenario === 'consultation-no-sender' && !selected.length) {
      throw new Error('No matching consultation sender refusal was observed');
    }
    if (scenario === 'fax-relay-refusal' && !selected.length) {
      throw new Error('No matching middleware refusal was observed for the owned fax job');
    }
    if (selected.some(record => record.role.startsWith('invalid-cml-'))) {
      if (!/^SYNTHETIC INVALID LAB [A-F0-9]{8}$/.test(evidence) || selected[0].marker !== evidence
          || selected.length !== cmlRules.length || selected.some((record, index) => record.role !== cmlRules[index].role)) {
        throw new Error('The rejected CML upload could not be correlated with its fixture and four journal events');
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
