#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Ontario DHDR page browser checks (#3983), in real Chromium, with no Tomcat, database or
 * provincial connection.
 *
 * The page is the shipped WEB-INF/jsp/dhdr/history.jsp, rendered here from its source with the
 * English bundle by a small JSP/EL renderer that refuses any tag or expression it does not know,
 * and served with the Content-Security-Policy that DhdrWebReplies builds. Every script, style
 * and library is the shipped file. The DHDR routes answer with fixtures, and each fixture is
 * built from the Java record that the route serialises, so a component added, removed or
 * renamed on either side fails the check. Three loopback servers give the three origins the
 * page meets: CARLOS, the PCOI viewlet, and one the page's frame policy does not allow (which
 * also stands in for ONE ID on the reconnect trip).
 *
 * The Java tests cover the routes themselves (privileges, methods, availability, audit,
 * persistence, the policy text); this check covers what only a browser shows: the views,
 * grouping, filters, chips and sort markers; the consent prompt and its self-closing
 * messages; the viewlet's sandbox, origin-checked messages, load attempts and frame policy;
 * the 15-second session check, Stay signed in, the time limits and the reports sent as a
 * window leaves; and the reconnect to ONE ID and back. The logout broadcast is a filter on the
 * installed application and is not exercised here.
 *
 * Run: node scripts/dhdr-playwright-checks.js (CHROME_BIN may select the packaged Chromium).
 */
'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const {parseProperties} = require('./lib/java-properties');

const ROOT = path.join(__dirname, '..');
const WEB = path.join(ROOT, 'src/main/webapp');
const DHDR_JAVA = path.join(ROOT, 'src/main/java/io/github/carlos_emr/carlos/integration/dhdr');
const CONTEXT = '/carlos';
const PATIENT = '424242';
const OTHER_PATIENT = '515151';
const TOKEN = 'synthetic-csrf-token';
const VIEWLET_ENDPOINT = 'PCOI_VIEWLET';

// ---------------------------------------------------------------------------------------------
// The Java contracts the fixtures are built from
// ---------------------------------------------------------------------------------------------

function javaSource(relative) {
  return fs.readFileSync(path.join(DHDR_JAVA, relative), 'utf8');
}

/** The components of a record, with their declared types, read from its source. */
function recordComponents(relative, record) {
  const source = javaSource(relative).replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/[^\n]*/g, '');
  const start = source.indexOf(`record ${record}(`);
  assert(start >= 0, `${relative} declares no record ${record}`);
  const open = source.indexOf('(', start);
  let depth = 0;
  let end = -1;
  for (let i = open; i < source.length; i++) {
    if (source[i] === '(') depth++;
    if (source[i] === ')' && --depth === 0) {
      end = i;
      break;
    }
  }
  const parts = [];
  let angle = 0;
  let current = '';
  for (const char of source.slice(open + 1, end)) {
    if (char === '<') angle++;
    if (char === '>') angle--;
    if (char === ',' && angle === 0) {
      parts.push(current);
      current = '';
    } else {
      current += char;
    }
  }
  parts.push(current);
  return parts.map((part) => part.trim()).filter(Boolean).map((part) => {
    const match = /^(.*\S)\s+(\w+)$/s.exec(part.replace(/@\w+(\([^)]*\))?\s*/g, ''));
    assert(match, `Unreadable component "${part}" in ${record}`);
    return {type: match[1].replace(/\s+/g, ' '), name: match[2]};
  });
}

function defaultFor(type) {
  if (type === 'boolean') return false;
  if (['int', 'long', 'double'].includes(type)) return 0;
  if (/^List</.test(type)) return [];
  return null;
}

/**
 * A fixture shaped exactly as Jackson writes the record: every component, nulls included. A
 * value for a name the record does not have fails, so the fixture cannot drift from the code.
 */
function build(relative, record, values) {
  const components = recordComponents(relative, record);
  const names = components.map((component) => component.name);
  for (const key of Object.keys(values)) {
    assert(names.includes(key), `${record} has no component "${key}"`);
  }
  return Object.fromEntries(components.map((component) =>
    [component.name, Object.prototype.hasOwnProperty.call(values, component.name) ? values[component.name]
      : defaultFor(component.type)]));
}

function enumConstants(relative, enumName) {
  const source = javaSource(relative).replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/[^\n]*/g, '');
  const start = source.indexOf(`enum ${enumName}`);
  assert(start >= 0, `${relative} declares no enum ${enumName}`);
  const body = source.slice(source.indexOf('{', start) + 1);
  const constants = body.slice(0, body.search(/;|\}/));
  return constants.split(',').map((item) => item.trim().replace(/\(.*$/s, '')).filter(Boolean);
}

const SEARCH_OUTCOMES = enumConstants('dto/DhdrSearchOutcome.java', 'DhdrSearchOutcome');
const STEP_STATUSES = enumConstants('dto/DhdrConsentStep.java', 'Status');
const IDENTITY_STATES = enumConstants('viewmodel/DhdrIdentityComparison.java', 'State');

function stringConstant(relative, name) {
  const match = new RegExp(`static final String ${name}\\s*=\\s*((?:"(?:[^"\\\\]|\\\\.)*"\\s*\\+?\\s*)+);`)
    .exec(javaSource(relative));
  assert(match, `${relative} has no String constant ${name}`);
  return [...match[1].matchAll(/"((?:[^"\\]|\\.)*)"/g)].map((part) => JSON.parse(`"${part[1]}"`)).join('');
}

const MANDATED = {
  consentBlocked: stringConstant('support/DhdrMessages.java', 'CONSENT_BLOCKED'),
  consentRefused: stringConstant('support/DhdrMessages.java', 'CONSENT_REFUSED'),
  consentCancelled: stringConstant('support/DhdrMessages.java', 'CONSENT_CANCELLED')
};

// ---------------------------------------------------------------------------------------------
// Labels and the page's policy, as the server makes them
// ---------------------------------------------------------------------------------------------

const BUNDLE = parseProperties(fs.readFileSync(path.join(ROOT, 'src/main/resources/oscarResources_en.properties')));

function label(key) {
  assert(BUNDLE.has(key), `oscarResources_en.properties has no ${key}`);
  return BUNDLE.get(key);
}

function format(template, values) {
  return template.replace(/\{(\d+)\}/g, (match, index) => (index < values.length ? String(values[index]) : match));
}

/** DhdrHistoryViewModelAssembler.labelsJson: every dhdr.history.* key, unprefixed, and the mandated wording. */
function labelsJson() {
  const assembler = javaSource('assembler/DhdrHistoryViewModelAssembler.java');
  const prefix = /SCRIPT_LABEL_PREFIX = "([^"]+)"/.exec(assembler)[1];
  const labels = {};
  for (const [key, value] of BUNDLE) {
    if (key.startsWith(prefix)) labels[key.slice(prefix.length)] = value;
  }
  const mandated = [...assembler.matchAll(/labels\.put\("([^"]+)", DhdrMessages\.([A-Z_]+)\)/g)];
  assert(mandated.length >= 4, 'the assembler no longer adds the mandated wording as this check expects');
  for (const [, key, constant] of mandated) labels[key] = stringConstant('support/DhdrMessages.java', constant);
  return JSON.stringify(labels);
}

/** DhdrWebReplies.contentSecurityPolicy, checked against its source so the two cannot part. */
function pagePolicy(nonce, frameOrigins) {
  const replies = fs.readFileSync(path.join(DHDR_JAVA, 'web/DhdrWebReplies.java'), 'utf8');
  for (const literal of ['"script-src \'self\' \'nonce-" + nonce + "\'; frame-src " + frames',
    '"; object-src \'none\'; base-uri \'self\'"']) {
    assert(replies.includes(literal), `DhdrWebReplies no longer builds the policy as this check does: ${literal}`);
  }
  return `script-src 'self' 'nonce-${nonce}'; frame-src ${frameOrigins.join(' ')}; object-src 'none'; base-uri 'self'`;
}

/** The report-only policy the packaged web server adds to every page. */
const PACKAGED_REPORT_ONLY = (() => {
  const snippet = fs.readFileSync(path.join(ROOT, 'debian/assets/nginx/snippets/carlos-emr-headers.conf'), 'utf8');
  const match = /add_header Content-Security-Policy-Report-Only "([^"]+)"/.exec(snippet);
  assert(match, 'the packaged report-only policy was not found');
  return match[1];
})();

// ---------------------------------------------------------------------------------------------
// A JSP renderer for the tags and EL the DHDR pages use, and nothing else
// ---------------------------------------------------------------------------------------------

const encoders = {
  // nosemgrep: javascript.audit.detect-replaceall-sanitization.detect-replaceall-sanitization -- Test-only stand-in for SafeEncode: renders this repo's own JSP with synthetic fixtures and the English label file; no user input reaches it.
  html: (value) => String(value ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    .replace(/"/g, '&#34;').replace(/'/g, '&#39;'),
  uriComponent: (value) => encodeURIComponent(String(value ?? '')),
  javaScript: (value) => String(value ?? '').replace(/[\\'"/<>&\u0000-\u001f]/g,
    (char) => `\\x${char.charCodeAt(0).toString(16).padStart(2, '0')}`)
};
encoders.htmlAttribute = encoders.html;

function tokenize(expression) {
  const tokens = [];
  const pattern = /\s*(?:('(?:[^'\\]|\\.)*')|(\d+)|(==|!=|\|\||&&|[()?:,!])|([A-Za-z_]\w*(?::[A-Za-z_]\w*)?(?:\.[A-Za-z_]\w*)*))/y;
  let index = 0;
  while (index < expression.length) {
    if (/^\s*$/.test(expression.slice(index))) break;
    pattern.lastIndex = index;
    const match = pattern.exec(expression);
    assert(match, `Unreadable EL "${expression}" at ${index}`);
    index = pattern.lastIndex;
    if (match[1] !== undefined) tokens.push({literal: match[1].slice(1, -1).replace(/\\(.)/g, '$1')});
    else if (match[2] !== undefined) tokens.push({literal: Number(match[2])});
    else if (match[3] !== undefined) tokens.push({op: match[3]});
    else if (['and', 'or', 'not', 'empty', 'eq', 'ne'].includes(match[4])) tokens.push({op: match[4]});
    else tokens.push({name: match[4]});
  }
  return tokens;
}

const EL_FUNCTIONS = {
  'carlos:forHtmlAttribute': encoders.htmlAttribute,
  'carlos:forHtmlContent': encoders.html,
  'carlos:forUriComponent': encoders.uriComponent,
  'carlos:forJavaScript': encoders.javaScript,
  'carlos:assetVersion': () => '0000000000',
  'fn:length': (value) => (value ? value.length : 0),
  'fn:startsWith': (value, prefix) => String(value ?? '').startsWith(prefix)
};

/** Evaluates the subset of EL the pages use; anything else fails the check. */
function evaluate(expression, scope) {
  const tokens = tokenize(expression);
  let position = 0;
  const peek = () => tokens[position];
  const take = (op) => {
    const token = tokens[position];
    assert(token && token.op === op, `Expected "${op}" in EL "${expression}"`);
    position++;
  };
  const isOp = (...ops) => peek() && ops.includes(peek().op);
  function resolve(name) {
    const [first, ...rest] = name.split('.');
    assert(Object.prototype.hasOwnProperty.call(scope, first), `EL names "${first}", which the render does not define`);
    return rest.reduce((value, property) => {
      assert(value !== null && value !== undefined && Object.prototype.hasOwnProperty.call(value, property),
        `EL "${name}" reads a property the model does not have: ${property}`);
      return value[property];
    }, scope[first]);
  }
  function primary() {
    const token = tokens[position++];
    assert(token, `EL "${expression}" ended early`);
    if (Object.prototype.hasOwnProperty.call(token, 'literal')) return token.literal;
    if (token.op === '(') {
      const value = ternary();
      take(')');
      return value;
    }
    assert(token.name, `Unexpected "${token.op}" in EL "${expression}"`);
    if (isOp('(')) {
      const fn = EL_FUNCTIONS[token.name];
      assert(fn, `EL function ${token.name} is not one this check renders`);
      take('(');
      const args = [];
      while (!isOp(')')) {
        args.push(ternary());
        if (isOp(',')) take(',');
      }
      take(')');
      return fn(...args);
    }
    return resolve(token.name);
  }
  function comparison() {
    const left = primary();
    if (isOp('==', 'eq', '!=', 'ne')) {
      const equal = ['==', 'eq'].includes(tokens[position++].op);
      const right = primary();
      return equal ? String(left) === String(right) : String(left) !== String(right);
    }
    return left;
  }
  function unary() {
    if (isOp('not', '!')) {
      position++;
      return !unary();
    }
    if (isOp('empty')) {
      position++;
      const value = unary();
      return value === null || value === undefined || value === '' || (Array.isArray(value) && value.length === 0);
    }
    return comparison();
  }
  function and() {
    let value = unary();
    while (isOp('and', '&&')) {
      position++;
      value = unary() && value;
    }
    return value;
  }
  function or() {
    let value = and();
    while (isOp('or', '||')) {
      position++;
      value = and() || value;
    }
    return value;
  }
  function ternary() {
    const condition = or();
    if (isOp('?')) {
      take('?');
      const yes = ternary();
      take(':');
      const no = ternary();
      return condition ? yes : no;
    }
    return condition;
  }
  const value = ternary();
  assert(position === tokens.length, `EL "${expression}" has more than this check reads`);
  return value;
}

/** An attribute: one ${...} gives its value; text with ${...} in it gives a string. */
function attributeValue(raw, scope) {
  const whole = /^\$\{([^}]*)\}$/.exec(raw);
  if (whole) return evaluate(whole[1], scope);
  return raw.replace(/\$\{([^}]*)\}/g, (match, expression) => String(evaluate(expression, scope) ?? ''));
}

/*
 * csrf-token.jspf's one expression, which writes the nonce attribute when the page published
 * one. The renderer writes what it writes, so the expression is pinned word for word: changed,
 * or joined by another, it fails here instead of passing on the renderer's own copy.
 */
const NONCE_EXPRESSION = 'request.getAttribute("cspNonce") == null ? "" : " nonce=\\"" + '
  + 'io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute( '
  + 'String.valueOf(request.getAttribute("cspNonce"))) + "\\""';

function inlineIncludes(source, nonce) {
  // Comments first: global-head.jspf and csrf-token.jspf quote their own include lines in theirs.
  const rendered = source.replace(/<%--[\s\S]*?--%>/g, '').replace(/<%@\s*include\s+file="([^"]+)"\s*%>/g, (match, file) => {
    const target = path.join(WEB, file);
    assert(target.startsWith(WEB + path.sep), `include outside the web root: ${file}`);
    return inlineIncludes(fs.readFileSync(target, 'utf8'), nonce);
  })
    .replace(/<%=([\s\S]*?)%>/g, (match, expression) => {
      assert.equal(expression.replace(/\s+/g, ' ').trim(), NONCE_EXPRESSION,
        'a JSP expression the renderer does not know (csrf-token.jspf\'s nonce attribute is the only one)');
      return nonce ? ` nonce="${encoders.htmlAttribute(nonce)}"` : '';
    })
    .replace(/<%@[\s\S]*?%>/g, '');
  assert(!rendered.includes('<%'), 'a scriptlet the renderer does not know');
  return rendered;
}

function parseTags(source) {
  const root = {children: []};
  const stack = [root];
  // Attributes in either quote: a tag inside an HTML attribute uses single quotes, as Jasper allows.
  const tag = /<(\/?)(c|fmt|carlos):(\w+)((?:\s+[\w-]+=(?:"[^"]*"|'[^']*'))*)\s*(\/?)>/g;
  let last = 0;
  let match;
  while ((match = tag.exec(source))) {
    const top = stack[stack.length - 1];
    if (match.index > last) top.children.push({text: source.slice(last, match.index)});
    last = tag.lastIndex;
    const name = `${match[2]}:${match[3]}`;
    if (match[1]) {
      const open = stack.pop();
      assert(open.name === name, `</${name}> closes <${open.name}>`);
      continue;
    }
    const attributes = Object.fromEntries([...match[4].matchAll(/([\w-]+)=(?:"([^"]*)"|'([^']*)')/g)]
      .map((m) => [m[1], m[2] ?? m[3]]));
    const node = {name, attributes, children: []};
    top.children.push(node);
    if (!match[5]) stack.push(node);
  }
  assert(stack.length === 1, `<${stack[stack.length - 1].name}> is never closed`);
  if (last < source.length) root.children.push({text: source.slice(last)});
  return root;
}

function messageText(node, scope) {
  const key = attributeValue(node.attributes.key, scope);
  const params = node.children.filter((child) => child.name === 'fmt:param')
    .map((param) => attributeValue(param.attributes.value, scope));
  const template = label(key);
  return params.length ? format(template, params).replace(/''/g, '\'') : template;
}

function renderNodes(nodes, scope) {
  let out = '';
  for (const node of nodes) {
    if (node.text !== undefined) {
      out += node.text.replace(/\$\{([^}]*)\}/g, (match, expression) => String(evaluate(expression, scope) ?? ''));
      continue;
    }
    const a = node.attributes;
    switch (node.name) {
      case 'fmt:setLocale':
      case 'fmt:setBundle':
        break;
      case 'c:set':
        scope[a.var] = attributeValue(a.value, scope);
        break;
      case 'c:if':
        if (attributeValue(a.test, scope)) out += renderNodes(node.children, scope);
        break;
      case 'c:choose': {
        const chosen = node.children.filter((child) => child.name)
          .find((child) => child.name === 'c:otherwise' || attributeValue(child.attributes.test, scope));
        if (chosen) out += renderNodes(chosen.children, scope);
        break;
      }
      case 'c:forEach':
        for (const item of attributeValue(a.items, scope) || []) {
          out += renderNodes(node.children, {...scope, [a.var]: item});
        }
        break;
      case 'fmt:message':
        if (a.var) scope[a.var] = messageText(node, scope);
        else out += messageText(node, scope);
        break;
      case 'carlos:encode':
        out += encoders[a.context || 'html'](attributeValue(a.value, scope));
        break;
      case 'carlos:scriptPolicy':
        break;
      case 'carlos:stylesheet':
        out += `<link rel="stylesheet" href="${encoders.htmlAttribute(CONTEXT + a.href)}"/>`;
        break;
      case 'carlos:script': {
        const deferAttr = a.defer ? ` defer="${encoders.htmlAttribute(a.defer)}"` : '';
        const nonceAttr = scope.requestScope && scope.requestScope.cspNonce
          ? ` nonce="${encoders.htmlAttribute(scope.requestScope.cspNonce)}"` : '';
        out += `<script src="${encoders.htmlAttribute(CONTEXT + a.src)}"${deferAttr}${nonceAttr}></script>`;
        break;
      }
      default:
        throw new Error(`<${node.name}> is not a tag this check renders`);
    }
  }
  return out;
}

/** Renders one of the DHDR pages from its source, as Jasper would for this model. */
function renderPage(jsp, model, nonce) {
  const source = inlineIncludes(fs.readFileSync(path.join(WEB, 'WEB-INF/jsp', jsp), 'utf8'), nonce);
  assert(!/<%(?!--)/.test(source), `${jsp} has a scriptlet this check does not render`);
  const html = renderNodes(parseTags(source).children,
    {model, pageContext: {request: {contextPath: CONTEXT}}, requestScope: {cspNonce: nonce ?? ''}}).trim();
  const left = /\$\{|<(?:c|fmt|carlos):/.exec(html);
  assert(!left, `${jsp} left a tag or expression unrendered: ${left && html.slice(left.index, left.index + 80)}`);
  return html;
}

// ---------------------------------------------------------------------------------------------
// Fixtures (FAKE, synthetic)
// ---------------------------------------------------------------------------------------------

const day = (text) => Date.parse(`${text}T12:00:00Z`);

function drugEvent(values) {
  return build('viewmodel/DhdrEventRow.java', 'DhdrEventRow', {
    service: false, dosageForm: 'TABLET', dose: '1', frequency: 'DAILY', daysSupply: '30', quantity: '30',
    refillsRemaining: '2', quantityRemaining: '60', prescriberPhone: '555-0100', pharmacyName: 'FAKE PHARMACY ONE',
    pharmacyFax: '555-0199', drugIdentifier: '00000001', drugIdentifierType: 'DIN', rxNumber: 'RX-FAKE',
    pharmacist: 'FAKE-PHARMACIST', pharmacyPhone: '555-0198', ...values,
    // The detail shows the prescriber's names apart; the summary shows them joined.
    prescriberLastName: values.prescriber ? values.prescriber.split(', ')[0] : null,
    prescriberFirstName: values.prescriber ? values.prescriber.split(', ')[1] : null,
    dispensedDay: values.dispensedDate, dispensedSort: day(values.dispensedDate)
  });
}

const ALPHA = 'FAKE-PRESCRIBER, Alpha';
const BETA = 'FAKE-PRESCRIBER, Beta';
const ATORVASTATIN = 'atorvastatin|20 mg|tablet';

/** Most recent first, as the server sends them. */
function drugEvents() {
  return [
    drugEvent({id: 'd1', groupKey: ATORVASTATIN, dispensedDate: '2026-11-20', genericName: 'ATORVASTATIN',
      genericSort: 'atorvastatin', strength: '20 mg', prescriber: ALPHA}),
    drugEvent({id: 'd4', groupKey: 'metformin|500 mg|tablet', dispensedDate: '2026-10-05', genericName: 'METFORMIN',
      genericSort: 'metformin', strength: '500 mg', prescriber: BETA}),
    drugEvent({id: 'd2', groupKey: ATORVASTATIN, dispensedDate: '2026-09-20', genericName: 'ATORVASTATIN',
      genericSort: 'atorvastatin', strength: '20 mg', prescriber: BETA}),
    drugEvent({id: 'd5', groupKey: 'amoxicillin|500 mg|capsule', dispensedDate: '2026-08-01',
      genericName: 'AMOXICILLIN', genericSort: 'amoxicillin', strength: '500 mg', dosageForm: 'CAPSULE',
      prescriber: ALPHA}),
    drugEvent({id: 'd3', groupKey: ATORVASTATIN, dispensedDate: '2026-07-20', genericName: 'ATORVASTATIN',
      genericSort: 'atorvastatin', strength: '20 mg', prescriber: ALPHA})
  ];
}

function serviceEvents() {
  return [
    drugEvent({id: 's1', groupKey: 'service|medscheck', service: true, dispensedDate: '2026-10-10',
      serviceType: 'PROFESSIONAL_SERVICE', serviceDescription: 'FAKE MedsCheck review', genericSort: 'fake medscheck'}),
    drugEvent({id: 's2', groupKey: 'service|cessation', service: true, dispensedDate: '2026-06-10',
      serviceType: 'PROFESSIONAL_SERVICE', serviceDescription: 'FAKE cessation follow-up', genericSort: 'fake cessation'})
  ];
}

function emrMedications() {
  return [
    build('viewmodel/EmrMedicationRow.java', 'EmrMedicationRow', {prescribedDate: '2026-11-01',
      dateSort: day('2026-11-01'), din: '00000001', name: 'ATORVASTATIN 20 MG', genericSort: 'atorvastatin',
      strength: '20 mg', prescriber: 'FAKE-DOCTOR', current: true}),
    build('viewmodel/EmrMedicationRow.java', 'EmrMedicationRow', {prescribedDate: '2026-07-25',
      dateSort: day('2026-07-25'), din: '00000002', name: 'AMOXICILLIN 500 MG', genericSort: 'amoxicillin',
      strength: '500 mg', prescriber: 'FAKE-DOCTOR', current: false})
  ];
}

function identity(searched) {
  const item = (name, emr, dhdr, state) => {
    assert(IDENTITY_STATES.includes(state), `unknown identity state ${state}`);
    return build('viewmodel/DhdrIdentityComparison.java', 'Item', {name, emr, dhdr: searched ? dhdr : null,
      state: searched ? state : 'NOT_SEARCHED'});
  };
  return build('viewmodel/DhdrIdentityComparison.java', 'DhdrIdentityComparison', {
    items: [item('FIRST_NAME', 'Synthetic', 'Synthetic', 'MATCH'),
      item('LAST_NAME', 'FAKE-PATIENT', 'FAKE-PATIENTE', 'MISMATCH'),
      item('HEALTH_CARD_NUMBER', '9999999999', '9999999999', 'MATCH'),
      item('GENDER', 'F', 'F', 'MATCH'),
      item('BIRTH_DATE', '1980-01-01', '1980-01-01', 'MATCH')],
    emrAge: '46', dhdrAge: searched ? '46' : null
  });
}

function notice(values) {
  return build('viewmodel/DhdrNotice.java', 'DhdrNotice', {kind: 'ISSUE', level: 'warning', items: [], actions: [],
    ...values});
}

function searchResult(values = {}) {
  const outcome = values.outcome || 'RESULTS';
  assert(SEARCH_OUTCOMES.includes(outcome), `unknown search outcome ${outcome}`);
  const answered = outcome === 'RESULTS' || outcome === 'NO_RECORDS';
  return build('viewmodel/DhdrSearchResultViewModel.java', 'DhdrSearchResultViewModel', {
    outcome, status: answered || outcome === 'CONSENT_BLOCKED' ? 'SUCCESS' : 'NOT_SENT',
    periodMode: 'DAYS_BACK', periodDays: 30, periodText: 'FAKE period: last 30 days', searchedAt: '2026-12-08 10:15',
    organisationName: 'FAKE CLINIC ORGANISATION', identity: identity(true),
    drugEvents: answered ? drugEvents() : [], serviceEvents: answered ? serviceEvents() : [],
    drugFilters: build('viewmodel/DhdrFilterOptions.java', 'DhdrFilterOptions', {
      genericNames: ['AMOXICILLIN', 'ATORVASTATIN', 'METFORMIN'], prescribers: [ALPHA, BETA],
      dispensedDates: ['2026-11-20', '2026-10-05', '2026-09-20', '2026-08-01', '2026-07-20']}),
    serviceFilters: build('viewmodel/DhdrFilterOptions.java', 'DhdrFilterOptions', {
      genericNames: [], prescribers: [], dispensedDates: ['2026-10-10', '2026-06-10']}),
    emrMedications: emrMedications(), drugTotal: answered ? 5 : 0, serviceTotal: answered ? 2 : 0,
    printToken: answered ? 'print-token-1' : null, searchRef: 'search-ref-1', invalidFields: [],
    ...values
  });
}

function consentStep(values) {
  assert(STEP_STATUSES.includes(values.status), `unknown consent step status ${values.status}`);
  return build('viewmodel/DhdrConsentStepViewModel.java', 'DhdrConsentStepViewModel', {items: [], actions: [],
    ...values});
}

function historyModel() {
  return build('viewmodel/DhdrHistoryViewModel.java', 'DhdrHistoryViewModel', {
    demographicNo: Number(PATIENT), locale: {language: 'en'}, serviceLabel: 'DHDR',
    patientName: 'FAKE-PATIENT, Synthetic', identity: identity(false), setUp: true, missingSetup: [],
    defaultMode: 'DAYS_BACK', defaultDays: '120', defaultFrom: '', defaultTo: '', today: '2026-12-08',
    latestDate: '2026-12-09', earliestDate: '1900-01-01', maxDaysBack: 36500, canSaveDefault: true,
    disclaimerBeforeLink: 'FAKE disclaimer before ', disclaimerUrl: 'https://dhdr-info.example.invalid/',
    disclaimerAfterLink: ' FAKE disclaimer after.', labelsJson: labelsJson()
  });
}

// ---------------------------------------------------------------------------------------------
// The three origins
// ---------------------------------------------------------------------------------------------

const TYPES = {'.js': 'text/javascript', '.css': 'text/css', '.woff2': 'font/woff2', '.woff': 'font/woff',
  '.ttf': 'font/ttf', '.svg': 'image/svg+xml', '.png': 'image/png', '.gif': 'image/gif', '.map': 'application/json'};

function listen(handler) {
  const sockets = new Set();
  const server = http.createServer((request, response) => {
    Promise.resolve(handler(request, response)).catch((error) => {
      state.serverErrors.push(`${request.method} ${request.url}: ${error.message}`);
      if (!response.headersSent) response.writeHead(500);
      response.end();
    });
  });
  server.on('connection', (socket) => {
    sockets.add(socket);
    socket.on('close', () => sockets.delete(socket));
  });
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve({
    origin: `http://127.0.0.1:${server.address().port}`,
    close: () => new Promise((done) => {
      for (const socket of sockets) socket.destroy();
      server.close(() => done());
    })
  })));
}

async function readBody(request) {
  let raw = '';
  for await (const chunk of request) raw += chunk;
  return raw;
}

function formParams(raw) {
  const params = {};
  for (const [name, value] of new URLSearchParams(raw)) (params[name] ||= []).push(value);
  return params;
}

function sendJson(response, body, status = 200) {
  response.writeHead(status, {'Content-Type': 'application/json;charset=UTF-8', 'Cache-Control': 'no-store'});
  response.end(JSON.stringify(body));
}

/** A consent route's answer with an HTTP status other than 200. */
class Reply {
  constructor(status, body) {
    this.status = status;
    this.body = body;
  }
}

/** DhdrConsentStep.Status.httpStatus(), read from its source: the status each step is answered with. */
const STEP_HTTP_STATUS = (() => {
  const body = /public int httpStatus\(\) \{([\s\S]*?)\n {8}\}/.exec(javaSource('dto/DhdrConsentStep.java'));
  assert(body, 'DhdrConsentStep.Status.httpStatus() is no longer where this check reads it');
  assert(/default -> 200;/.test(body[1]), 'DhdrConsentStep.Status.httpStatus() no longer answers 200 by default');
  const codes = {};
  for (const match of body[1].matchAll(/case ([A-Z_, ]+) -> (\d{3});/g)) {
    for (const name of match[1].split(',')) codes[name.trim()] = Number(match[2]);
  }
  assert(Object.keys(codes).length, 'DhdrConsentStep.Status.httpStatus() names no status');
  return codes;
})();

/**
 * Sends a consent route's answer: a step, sent with the HTTP status the server gives it; a
 * Reply; or a function that answers by itself.
 */
function answer(response, value) {
  if (typeof value === 'function') {
    value(response);
  } else if (value instanceof Reply) {
    sendJson(response, value.body, value.status);
  } else {
    sendJson(response, value, STEP_HTTP_STATUS[value.status] || 200);
  }
}

/** What DhdrConsentController answers to values it does not accept and to a failure, read from its source. */
function consentFailure(kind) {
  const source = javaSource('web/DhdrConsentController.java');
  const shapes = {INVALID: {code: 'SC_BAD_REQUEST', status: 400, rest: {errors: []}},
    INTERNAL_ERROR: {code: 'SC_SERVICE_UNAVAILABLE', status: 503, rest: {}}};
  const shape = shapes[kind];
  assert(shape, `no consent failure ${kind}`);
  for (const literal of [`HttpServletResponse.${shape.code}, Map.of(`, `"status", ${kind},`,
    `"message", DhdrText.get(asked.texts(), "dhdr.history.consent.msg.${kind}")`]) {
    assert(source.includes(literal), `DhdrConsentController no longer answers ${kind} as this check does: ${literal}`);
  }
  return new Reply(shape.status, {status: kind, message: label(`dhdr.history.consent.msg.${kind}`), ...shape.rest});
}

/** A promise the case resolves when a held answer may go. */
function gate() {
  let open;
  const opened = new Promise((resolve) => {
    open = resolve;
  });
  return {opened, open};
}

function sendHtml(response, html, headers = {}, status = 200) {
  response.writeHead(status, {'Content-Type': 'text/html;charset=UTF-8', 'Cache-Control': 'no-store', ...headers});
  response.end(html);
}

/**
 * dhdr/viewletOutcome's answer when a case sets none: what DhdrConsentOverrideService.recordOutcome
 * and DhdrConsentStepViewModelAssembler answer for each ending. Only an outcome the viewlet
 * returned itself brings a search; the others leave Search again.
 */
function recordedOutcome(params) {
  const ending = params.ending[0];
  const overrideRef = params.overrideRef[0];
  const recorded = (values) => consentStep({status: 'OUTCOME_RECORDED', overrideRef, decision: 'CONTINUE', ...values});
  switch (ending) {
    case 'MESSAGE':
      // PcoiViewletMessageParser.classifyMessage: a success, then an error, then a cancel alone.
      if (params.successCode) {
        return recorded({finalOutcome: 'OVERRIDE_REPORTED', level: 'success', message: 'FAKE consent session closed',
          search: searchResult()});
      }
      if (params.errorCode) {
        return recorded({finalOutcome: 'VIEWLET_ERROR', level: 'danger',
          message: label('dhdr.history.consent.msg.outcome.VIEWLET_ERROR'), search: searchResult()});
      }
      if (params.utilityCode && params.utilityCode.join(',') === 'PCOI_CONSENT_CANCELLED') {
        return recorded({finalOutcome: 'VIEWLET_CANCELLED', level: 'info', message: MANDATED.consentCancelled,
          search: searchResult()});
      }
      return recorded({finalOutcome: 'NO_RESULT_REPORTED', level: 'info',
        message: label('dhdr.history.consent.msg.outcome.NO_RESULT_REPORTED'), search: searchResult()});
    case 'CLOSED_NO_MESSAGE':
      return recorded({finalOutcome: 'NO_RESULT_REPORTED', level: 'info',
        message: label('dhdr.history.consent.msg.outcome.NO_RESULT_REPORTED'), search: searchResult()});
    case 'CONTEXT_ABANDONED':
      return recorded({finalOutcome: 'CONTEXT_ABANDONED', level: 'info', message: MANDATED.consentCancelled,
        toast: true});
    case 'NOT_LOADED':
    case 'ORGANISATION_SWITCH':
    case 'SUPERSEDED': {
      const outcome = ending === 'NOT_LOADED' ? 'VIEWLET_NOT_LOADED' : ending;
      return recorded({finalOutcome: outcome, level: 'warning',
        message: label(`dhdr.history.consent.msg.outcome.${outcome}`), actions: ['SEARCH_AGAIN']});
    }
    case 'WINDOW_LEFT':
      return recorded({finalOutcome: 'WINDOW_LEFT', level: 'info', message: ''});
    default:
      throw new Error(`no fixture answer for the ending ${ending}`);
  }
}

const state = {
  calls: [],
  serverErrors: [],
  notFound: [],
  searchReplies: [],
  decisionReply: null,
  contextReply: null,
  attemptReply: null,
  sessionStatus: 'SESSION_CURRENT',
  sessionReply: null,
  outcomeReply: null,
  reportOnly: false,
  viewletOrigin: '',
  viewletLoads: {},
  frameOrigins: [],
  oneIdOrigin: ''
};

function calls(route) {
  return state.calls.filter((call) => call.route === route);
}

async function appHandler(request, response) {
  const url = new URL(request.url, 'http://127.0.0.1');
  if (url.pathname === '/favicon.ico') {
    response.writeHead(204).end(); // the browser's own request; the installed server has one
    return;
  }
  if (!url.pathname.startsWith(`${CONTEXT}/`)) {
    state.notFound.push(url.pathname);
    response.writeHead(404).end();
    return;
  }
  const route = url.pathname.slice(CONTEXT.length + 1);
  if (request.method === 'GET' && route === 'dhdr/history') {
    const nonce = crypto.randomBytes(18).toString('base64url');
    const headers = {'Content-Security-Policy': pagePolicy(nonce, state.frameOrigins)};
    if (state.reportOnly) headers['Content-Security-Policy-Report-Only'] = PACKAGED_REPORT_ONLY;
    const model = historyModel();
    model.demographicNo = Number(url.searchParams.get('demographicNo'));
    sendHtml(response, renderPage('dhdr/history.jsp', model, nonce), headers);
    return;
  }
  if (request.method === 'GET' && route === 'dhdr/resume') {
    const model = build('viewmodel/DhdrResumeViewModel.java', 'DhdrResumeViewModel',
      {locale: {language: 'en'}, historyPath: `${CONTEXT}/dhdr/history`, maxAgeMinutes: 15});
    sendHtml(response, renderPage('dhdr/resume.jsp', model, null));
    return;
  }
  if (request.method === 'GET' && route === 'csrfguard') {
    response.writeHead(200, {'Content-Type': 'text/javascript'});
    response.end(`var masterTokenValue = "${TOKEN}";`);
    return;
  }
  if (request.method === 'GET') {
    const file = path.resolve(WEB, `.${decodeURIComponent(url.pathname.slice(CONTEXT.length))}`);
    const type = TYPES[path.extname(file)];
    if (!type || !file.startsWith(WEB + path.sep) || /[\\/](WEB-INF|META-INF)[\\/]/.test(file) || !fs.existsSync(file)) {
      state.notFound.push(url.pathname);
      response.writeHead(404).end();
      return;
    }
    response.writeHead(200, {'Content-Type': type});
    response.end(fs.readFileSync(file));
    return;
  }
  assert.equal(request.method, 'POST', `${route} was asked with ${request.method}`);
  const raw = await readBody(request);
  const params = formParams(raw);
  const call = {route, raw, params, headers: request.headers};
  state.calls.push(call);
  if (route === 'oneId/connect') {
    response.writeHead(302, {Location: `${state.oneIdOrigin}/oneid/authorize`}).end();
    return;
  }
  // Every DHDR fetch carries the token in its header and the marker CARLOS's idle timers read.
  assert.equal(request.headers['csrf-token'], TOKEN, `${route} without the CSRF token`);
  assert.match(request.headers['x-requested-with'] || '', /XMLHttpRequest/, `${route} without X-Requested-With`);
  assert.match(request.headers['content-type'] || '', /^application\/x-www-form-urlencoded/);
  assert.deepEqual(params.demographicNo, [PATIENT], `${route} for another patient`);
  switch (route) {
    case 'dhdr/search': {
      const next = state.searchReplies.length ? state.searchReplies.shift() : searchResult();
      if (typeof next === 'function') {
        next(response, params);
      } else {
        sendJson(response, next);
      }
      return;
    }
    case 'dhdr/searchDefault':
      sendJson(response, build('viewmodel/DhdrSearchDefaultSavedViewModel.java', 'DhdrSearchDefaultSavedViewModel',
        {saved: true, message: 'FAKE default saved', invalidFields: []}));
      return;
    case 'dhdr/print':
      response.writeHead(200, {'Content-Type': 'application/pdf', 'Cache-Control': 'no-store'});
      response.end('%PDF-1.4\n% FAKE DHDR printout\n%%EOF\n');
      return;
    case 'dhdr/consentDecision':
      answer(response, state.decisionReply(params));
      return;
    case 'dhdr/consentContext':
      answer(response, state.contextReply(params));
      return;
    case 'dhdr/viewletAttempt':
      answer(response, state.attemptReply ? state.attemptReply(params)
        : consentStep({status: 'ATTEMPT_RECORDED', overrideRef: params.overrideRef[0]}));
      return;
    case 'dhdr/viewletOutcome':
      answer(response, state.outcomeReply ? state.outcomeReply(params) : recordedOutcome(params));
      return;
    case 'dhdr/consentSession':
      answer(response, state.sessionReply ? state.sessionReply(params)
        : consentStep({status: state.sessionStatus, overrideRef: params.overrideRef[0]}));
      return;
    default:
      state.notFound.push(url.pathname);
      response.writeHead(404).end();
  }
}

/**
 * The viewlet: a page that answers at once, or never (a load that does not come), or once and
 * then never (mode=once, counted by session).
 */
async function viewletHandler(request, response) {
  const url = new URL(request.url, 'http://127.0.0.1');
  if (url.pathname === '/viewlet' && url.searchParams.get('mode') === 'hang') {
    return; // the socket stays open until the server closes
  }
  if (url.pathname === '/viewlet' && url.searchParams.get('mode') === 'once') {
    const session = url.searchParams.get('session');
    state.viewletLoads[session] = (state.viewletLoads[session] || 0) + 1;
    if (state.viewletLoads[session] > 1) return;
  }
  if (url.pathname === '/viewlet' || url.pathname === '/popup') {
    sendHtml(response, '<!doctype html><title>FAKE viewlet</title><p id="viewlet">FAKE PCOI viewlet</p>');
    return;
  }
  response.writeHead(404).end();
}

/** ONE ID (and an origin outside the page's frame policy). */
let appOrigin = '';
async function outsideHandler(request, response) {
  const url = new URL(request.url, 'http://127.0.0.1');
  if (url.pathname === '/oneid/authorize') {
    response.writeHead(302, {Location: `${appOrigin}${CONTEXT}/dhdr/resume`}).end();
    return;
  }
  if (url.pathname === '/viewlet') {
    sendHtml(response, '<!doctype html><title>outside</title><p>outside the policy</p>');
    return;
  }
  response.writeHead(404).end();
}

// ---------------------------------------------------------------------------------------------
// Browser helpers
// ---------------------------------------------------------------------------------------------

async function until(predicate, what, timeout = 10000) {
  const end = Date.now() + timeout;
  for (;;) {
    const value = predicate();
    if (value) return value;
    if (Date.now() > end) {
      throw new Error(`Timed out waiting for ${what} (last requests: ${state.calls.slice(-6)
        .map((call) => call.route).join(', ')})`);
    }
    await new Promise((resolve) => setTimeout(resolve, 25));
  }
}

/** Console errors and page errors, less the ones a case expects. */
function watchConsole(page) {
  const problems = [];
  page.on('pageerror', (error) => problems.push(`pageerror: ${error.message}`));
  page.on('console', (message) => {
    if (message.type() === 'error') problems.push(message.text());
  });
  return {
    assertClean(allowed = []) {
      const left = problems.filter((text) => !allowed.some((pattern) => pattern.test(text)));
      assert.deepEqual(left, [], `the console logged errors (not found: ${state.notFound.join(', ') || 'none'})`);
    }
  };
}

async function openHistory(context, {patient = PATIENT, clock = false} = {}) {
  const page = await context.newPage();
  const consoleWatch = watchConsole(page);
  if (clock) await page.clock.install();
  const response = await page.goto(`${appOrigin}${CONTEXT}/dhdr/history?demographicNo=${patient}`);
  assert.equal(response.status(), 200);
  await page.waitForFunction(() => window.CarlosDhdrHistory && window.CarlosDhdrConsent
    && document.querySelector('input[name="CSRF-TOKEN"]').value);
  return {page, console: consoleWatch, response};
}

async function search(page, days) {
  if (days !== undefined) {
    await page.locator('label[for="dhdrModeDays"]').click();
    await page.locator('#dhdrDays').fill(String(days));
  }
  const before = calls('dhdr/search').length;
  await page.locator('#dhdrSearchButton').click();
  await until(() => calls('dhdr/search').length > before, 'the search request');
  await page.waitForFunction(() => document.getElementById('dhdrSearching').hidden);
}

const rowIds = (page, selector) => page.locator(`${selector} tbody tr`).evaluateAll((rows) =>
  rows.map((row) => row.getAttribute('data-row') || (row.querySelector('[data-group]')
    ? `group:${row.querySelector('[data-group]').getAttribute('data-group')}:${row.querySelector('.badge').textContent}`
    : row.className)));

const DRUG_SUMMARY = '#dhdrPaneDrugSummary table[data-list="drug"]';

function viewletMessage() {
  return {successes: [{code: '201', reason: 'FAKE override accepted by the viewlet'}], errors: [],
    utility: {code: 'CLOSE_WINDOW'}};
}

function viewletReady(overrideRef, values = {}) {
  return consentStep({status: 'VIEWLET_READY', overrideRef, decision: 'CONTINUE',
    launchUrl: `${state.viewletOrigin}/viewlet?session=${overrideRef}`, viewletOrigin: state.viewletOrigin,
    viewletEndpoint: VIEWLET_ENDPOINT, usableSeconds: 600, idleSeconds: 1800, loadSeconds: 5, ...values});
}

/** Searches into a block and chooses Continue; returns when the viewlet window is open. */
async function openViewlet(page, overrideRef, values = {}) {
  state.searchReplies.push(searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true,
    searchRef: `ref-${overrideRef}`}));
  state.decisionReply = () => viewletReady(overrideRef, values);
  await search(page);
  await page.locator('#dhdrConsentModal').waitFor({state: 'visible'});
  await page.locator('[data-consent-decision="CONTINUE"]').click();
  await page.locator('#dhdrViewletModal').waitFor({state: 'visible'});
}

function viewletFrame(page) {
  return page.frames().find((frame) => frame.url().startsWith(`${state.viewletOrigin}/viewlet`));
}

const attempts = (overrideRef) => calls('dhdr/viewletAttempt').filter((call) => call.params.overrideRef[0] === overrideRef)
  .map((call) => `${call.params.attemptNo[0]}:${call.params.status[0]}:${(call.params.blockedOrigin || [''])[0]}`);
const outcomes = (overrideRef) => calls('dhdr/viewletOutcome')
  .filter((call) => call.params.overrideRef[0] === overrideRef).map((call) => call.params.ending[0]);

// ---------------------------------------------------------------------------------------------
// The cases
// ---------------------------------------------------------------------------------------------

async function check(name, body) {
  try {
    await body();
    assert.deepEqual(state.serverErrors.splice(0), [], 'the fixture server refused a request');
    console.log(`  ok - ${name}`);
  } catch (error) {
    throw h.markFailedStep(error, name);
  }
}

async function run(browser) {
  const context = await browser.newContext();
  try {
    let page;
    let watch;

    await check('the page runs under its own policy', async () => {
      const opened = await openHistory(context);
      page = opened.page;
      watch = opened.console;
      const policy = opened.response.headers()['content-security-policy'];
      assert.match(policy, /script-src 'self' 'nonce-[A-Za-z0-9_-]{24}'; frame-src /);
      // Both csrf-token.jspf external scripts (csrfTokenFetch.js and csrfTokenReady.js) carry
      // the header's nonce and ran: the token is in place.
      // Chrome hides the attribute once the policy applies; the property keeps it.
      const nonce = /'nonce-([A-Za-z0-9_-]{24})'/.exec(policy)[1];
      assert.equal(await page.evaluate((value) => [...document.scripts].filter((s) => s.nonce === value).length,
        nonce), 2);
      assert.equal(await page.evaluate(() => window.csrfTokenReady instanceof Promise), true);
      assert.equal(await page.locator('input[name="CSRF-TOKEN"]').first().inputValue(), TOKEN);
      assert.equal(await page.locator('#dhdrConnectionText').textContent(),
        label('dhdr.history.label.connection.notSearched'));
      assert.equal(await page.locator('[data-period-field="DAYS_BACK"]').isHidden(), false);
      assert.equal(await page.locator('[data-period-field="DATE_RANGE"]').first().isHidden(), true);
      assert.equal(await page.locator('#dhdrResults').isHidden(), true);
      watch.assertClean();
    });

    await check('a search shows the four views, grouped and most recent first', async () => {
      await search(page, 30);
      const call = calls('dhdr/search').at(-1);
      assert.deepEqual(call.params, {mode: ['DAYS_BACK'], days: ['30'], demographicNo: [PATIENT]});
      await page.locator('#dhdrResults').waitFor({state: 'visible'});
      const counts = await page.locator('[data-count]').evaluateAll((badges) =>
        badges.map((badge) => `${badge.getAttribute('data-count')}=${badge.textContent}`));
      assert.deepEqual([...new Set(counts)].sort(), ['drug=5', 'emr=2', 'service=2']);
      // DHDR04.02/04.03: the three atorvastatin dispenses are one group, collapsed, at its latest.
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), [`group:${ATORVASTATIN}:3`, 'd4', 'd5']);
      assert.equal(await page.locator(`${DRUG_SUMMARY} [data-group]`).getAttribute('aria-expanded'), 'false');
      assert.equal(await page.locator('#dhdrPeriodText').textContent(), 'FAKE period: last 30 days');
      assert.equal(await page.locator('#dhdrConnectionText').textContent(),
        label('dhdr.history.label.connection.connected'));
      // DHDR03.02: the DHDR row marks the name that differs.
      const mismatch = page.locator('#dhdrIdentityBody tr').nth(1).locator('td.table-warning');
      assert.equal(await mismatch.count(), 1);
      assert.match(await mismatch.textContent(), /FAKE-PATIENTE/);
      assert.equal(await page.locator('#dhdrPrint').isDisabled(), false);
      watch.assertClean();
    });

    await check('a group opens to its events and an event to its detail', async () => {
      await page.locator(`${DRUG_SUMMARY} [data-group]`).click();
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), [`group:${ATORVASTATIN}:3`, 'd1', 'd2', 'd3', 'd4', 'd5']);
      await page.locator(`${DRUG_SUMMARY} tr[data-row="d2"] [data-detail]`).click();
      const detail = page.locator(`${DRUG_SUMMARY} tr.dhdr-detail`);
      assert.equal(await detail.count(), 1);
      assert.match(await detail.textContent(), /Prescriber first nameBetaPrescriber last nameFAKE-PRESCRIBER/);
      const toggle = page.locator(`${DRUG_SUMMARY} tr[data-row="d2"] [data-detail]`);
      assert.equal(await toggle.getAttribute('aria-expanded'), 'true');
      await toggle.click();
      assert.equal(await detail.count(), 0);
      await page.locator('#dhdrCollapseAll').click();
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), [`group:${ATORVASTATIN}:3`, 'd4', 'd5']);
      await page.locator('#dhdrExpandAll').click();
      assert.equal(await page.locator(`${DRUG_SUMMARY} tr.dhdr-group-member`).count(), 3);
      await page.locator('#dhdrCollapseAll').click();
    });

    await check('a filter shows its chip and regroups what it leaves', async () => {
      await page.locator('#dhdrFilterPrescriber').selectOption(ALPHA);
      const chip = page.locator('#dhdrFilterChips .badge');
      assert.equal(await chip.count(), 1);
      assert.equal((await chip.textContent()).trim(), `${label('dhdr.history.label.filter.prescriber')}: ${ALPHA}`);
      assert.equal(await page.locator('#dhdrShownCount').textContent(), format(label('dhdr.history.label.shownOf'), [3, 5]));
      // The group keeps two of its three events, shown at the most recent of those two.
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), [`group:${ATORVASTATIN}:2`, 'd5']);
      await page.locator(`${DRUG_SUMMARY} [data-group]`).click();
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), [`group:${ATORVASTATIN}:2`, 'd1', 'd3', 'd5']);
      // With one event left the group is a plain row, in date order.
      await page.locator('#dhdrFilterPrescriber').selectOption(BETA);
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), ['d4', 'd2']);
      await page.locator('#dhdrFilterChips [data-remove-filter="prescriber"]').click();
      assert.equal(await page.locator('#dhdrFilterChips .badge').count(), 0);
      assert.equal(await page.locator('#dhdrShownCount').textContent(), '');
      assert.equal(await page.locator('#dhdrFilterPrescriber').inputValue(), '__all__');
      // The group opened under the filter stays open with all three of its events.
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), [`group:${ATORVASTATIN}:3`, 'd1', 'd2', 'd3', 'd4', 'd5']);
      await page.locator('#dhdrCollapseAll').click();
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), [`group:${ATORVASTATIN}:3`, 'd4', 'd5']);
    });

    await check('the sort is marked and runs both ways', async () => {
      const header = (name) => page.locator(`${DRUG_SUMMARY} thead th`, {hasText: label(name)}).first();
      assert.equal(await header('dhdr.history.col.dispensedDate').getAttribute('aria-sort'), 'descending');
      const dateButton = page.locator('#dhdrToolbar [data-sort="date"]');
      await dateButton.click();
      assert.equal(await header('dhdr.history.col.dispensedDate').getAttribute('aria-sort'), 'ascending');
      assert.equal(await dateButton.getAttribute('aria-pressed'), 'true');
      assert.equal(await dateButton.getAttribute('title'), label('dhdr.history.label.sort.ascending'));
      assert.match(await dateButton.locator('i').getAttribute('class'), /fa-arrow-up-wide-short/);
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), ['d5', 'd4', `group:${ATORVASTATIN}:3`]);
      await page.locator('#dhdrToolbar [data-sort="name"]').click();
      assert.equal(await header('dhdr.history.col.genericName').getAttribute('aria-sort'), 'ascending');
      assert.equal(await header('dhdr.history.col.dispensedDate').getAttribute('aria-sort'), 'none');
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), ['d5', `group:${ATORVASTATIN}:3`, 'd4']);
      await page.locator('#dhdrToolbar [data-sort="name"]').click();
      assert.equal(await header('dhdr.history.col.genericName').getAttribute('aria-sort'), 'descending');
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), ['d4', `group:${ATORVASTATIN}:3`, 'd5']);
      await dateButton.click();
      assert.equal(await header('dhdr.history.col.dispensedDate').getAttribute('aria-sort'), 'descending');
    });

    await check('the comparative and service views', async () => {
      await page.locator('#dhdrTabDrugComparative').click();
      await page.locator('#dhdrPaneDrugComparative').waitFor({state: 'visible'});
      const emr = page.locator('#dhdrPaneDrugComparative table[data-list="emr"] tbody tr');
      assert.equal(await emr.count(), 2);
      await page.locator('#dhdrEmrCurrentOnly').check();
      assert.equal(await emr.count(), 1);
      assert.equal(await page.locator('#dhdrToggleDhdrSide').isHidden(), false);
      await page.locator('#dhdrToggleDhdrSide').click();
      assert.equal(await page.locator('#dhdrPaneDrugComparative [data-dhdr-side]').first().isHidden(), true);
      await page.locator('#dhdrToggleDhdrSide').click();
      await page.locator('#dhdrTabServiceSummary').click();
      await page.locator('#dhdrPaneServiceSummary').waitFor({state: 'visible'});
      assert.deepEqual(await rowIds(page, '#dhdrPaneServiceSummary table[data-list="service"]'), ['s1', 's2']);
      assert.equal(await page.locator('#dhdrToggleDhdrSide').isHidden(), true);
      // The filter lists follow the view: the service view offers its own dates.
      const dates = await page.locator('#dhdrFilterDate option').evaluateAll((options) => options.map((o) => o.value));
      assert.deepEqual(dates, ['__all__', '2026-10-10', '2026-06-10']);
      await page.locator('#dhdrTabDrugSummary').click();
      watch.assertClean();
    });

    await check('a reversed dispense is listed and marked, never counted and never stands for its group', async () => {
      const reversedMark = label('dhdr.history.label.status.REVERSED');
      const notCounted = (n) => format(label('dhdr.history.label.notCounted'), [n]);
      const warning = format(label('dhdr.history.msg.notCompleted'), [4]);
      const unread = format(label('dhdr.history.msg.unreadRecords'), [2]);
      const reversed = (values) => drugEvent({status: reversedMark, notCompleted: true, prescriber: ALPHA, ...values});
      const [d1, d4, d2] = drugEvents();
      const [s1, s2] = serviceEvents();
      state.searchReplies.push(searchResult({
        drugEvents: [
          reversed({id: 'r1', groupKey: ATORVASTATIN, dispensedDate: '2026-11-25', genericName: 'ATORVASTATIN',
            genericSort: 'atorvastatin', strength: '20 mg'}),
          d1,
          reversed({id: 'r4', groupKey: d4.groupKey, dispensedDate: '2026-10-06', genericName: 'METFORMIN',
            genericSort: 'metformin', strength: '500 mg'}),
          d4, d2,
          reversed({id: 'r5', groupKey: 'amoxicillin|500 mg|capsule', dispensedDate: '2026-08-01',
            genericName: 'AMOXICILLIN', genericSort: 'amoxicillin', strength: '500 mg'})],
        serviceEvents: [{...s1, status: reversedMark, notCompleted: true}, s2],
        drugTotal: 3, serviceTotal: 1, notices: [notice({kind: 'UNREAD_RECORDS', text: unread}),
          notice({kind: 'NOT_COMPLETED', text: warning})]}));
      await search(page);
      const counts = await page.locator('[data-count]').evaluateAll((badges) =>
        badges.map((badge) => `${badge.getAttribute('data-count')}=${badge.textContent}`));
      assert.deepEqual([...new Set(counts)].sort(), ['drug=3', 'emr=2', 'service=1']);
      const shown = await page.locator('#dhdrNotices').textContent();
      assert(shown.includes(warning) && shown.includes(unread));
      const said = `${format(label('dhdr.history.label.announce.results'), [3, 1])} ${unread} ${warning}`;
      await page.waitForFunction((text) => document.getElementById('dhdrAnnouncer').textContent === text, said);
      // The newest event of each group is the reversed one: the group stands at, and is ordered by, the
      // newest that took place, and says how many it holds beside those counted.
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), [`group:${ATORVASTATIN}:2`, `group:${d4.groupKey}:1`, 'r5']);
      const groups = page.locator(`${DRUG_SUMMARY} tr.dhdr-group`);
      const groupTexts = await groups.allTextContents();
      assert.match(groupTexts[0], /2026-11-20/);
      assert.match(groupTexts[1], /2026-10-05/);
      for (const text of groupTexts) {
        assert(text.includes(notCounted(1)), 'a closed group hides that it holds a reversed dispense');
        assert(!text.includes(reversedMark), 'a group is shown as its reversed dispense');
      }
      const struck = (selector) => page.locator(`${selector} tbody tr[data-row], ${selector} tbody tr.dhdr-group`)
        .evaluateAll((rows) => rows.filter((row) => [...row.cells].every((cell) =>
          getComputedStyle(cell).textDecorationLine === 'line-through')).map((row) => row.getAttribute('data-row')));
      assert.deepEqual(await struck(DRUG_SUMMARY), ['r5']);
      await page.locator('#dhdrExpandAll').click();
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY),
        [`group:${ATORVASTATIN}:2`, 'r1', 'd1', 'd2', `group:${d4.groupKey}:1`, 'r4', 'd4', 'r5']);
      assert.deepEqual(await struck(DRUG_SUMMARY), ['r1', 'r4', 'r5']);
      assert.deepEqual(await page.locator(`${DRUG_SUMMARY} tr[data-row]`, {hasText: reversedMark})
        .evaluateAll((rows) => rows.map((row) => row.getAttribute('data-row'))), ['r1', 'r4', 'r5']);
      await page.locator(`${DRUG_SUMMARY} tr[data-row="r1"] [data-detail]`).click();
      const detail = page.locator(`${DRUG_SUMMARY} tr.dhdr-detail`);
      assert((await detail.textContent()).startsWith(`${label('dhdr.history.col.status')}${reversedMark}`));
      await page.locator(`${DRUG_SUMMARY} tr[data-row="d1"] [data-detail]`).click();
      assert((await detail.nth(1).textContent()).startsWith(label('dhdr.history.col.dispensedDate')));
      await page.locator('#dhdrFilterGeneric').selectOption('AMOXICILLIN');
      assert.equal(await page.locator('#dhdrShownCount').textContent(),
        `${format(label('dhdr.history.label.shownOf'), [0, 3])} (${notCounted(1)})`);
      assert.deepEqual(await struck('#dhdrPaneDrugComparative table[data-list="drug"]'), ['r5']);
      assert.deepEqual(await struck('#dhdrPaneServiceSummary table[data-list="service"]'), ['s1']);
      await search(page);
      watch.assertClean();
    });

    await check('an event sent for another patient says so, also from inside a closed group', async () => {
      const patientItem = (name, shown, mark = '') => build('viewmodel/DhdrEventPatient.java', 'Item',
        {label: label(`dhdr.history.label.item.${name}`), value: shown, mark});
      const differs = label('dhdr.history.label.identity.mismatch');
      const missing = label('dhdr.history.label.identity.missing');
      const serious = label('dhdr.history.label.eventPatient.danger');
      const mild = label('dhdr.history.label.eventPatient.warning');
      const other = build('viewmodel/DhdrEventPatient.java', 'DhdrEventPatient', {level: 'danger', text: serious,
        items: [patientItem('LAST_NAME', 'FAKE-<b>OTHER</b>', differs),
          patientItem('HEALTH_CARD_NUMBER', '8888888888', differs), patientItem('GENDER', '', missing),
          patientItem('BIRTH_DATE', '1980-01-01')]});
      const respelled = build('viewmodel/DhdrEventPatient.java', 'DhdrEventPatient', {level: 'warning', text: mild,
        items: [patientItem('LAST_NAME', 'FAKE-PATIENTE', differs)]});
      const [d1, d4, d2, d5, d3] = drugEvents();
      const [s1, s2] = serviceEvents();
      state.searchReplies.push(searchResult({drugEvents: [d1, {...d4, patient: respelled}, {...d2, patient: other}, d5, d3],
        serviceEvents: [{...s1, patient: other}, s2]}));
      await search(page);
      const line = (selector) => page.locator(`${selector} tr.dhdr-event-patient`);
      // The group shows its newest event, which is the chart's patient's own; the group says it holds another's.
      const group = page.locator(`${DRUG_SUMMARY} tr.dhdr-group`);
      const check1 = format(label('dhdr.history.label.eventPatient.group'), [1]);
      assert.equal(await group.locator('.badge.text-bg-danger').textContent(), check1);
      assert.equal(await line(DRUG_SUMMARY).count(), 1);
      assert.equal(await line(DRUG_SUMMARY).textContent(),
        ` ${mild} ${label('dhdr.history.label.item.LAST_NAME')}: FAKE-PATIENTE (${differs})`);
      await page.locator('#dhdrExpandAll').click();
      const marked = await page.locator(`${DRUG_SUMMARY} tbody tr`).evaluateAll((rows) => rows
        .filter((row) => row.classList.contains('dhdr-event-patient'))
        .map((row) => [row.previousElementSibling.getAttribute('data-row'), row.className, row.cells[0].textContent,
          [...row.querySelectorAll('strong')].slice(1).map((node) => node.textContent)]));
      const item = (name) => label(`dhdr.history.label.item.${name}`);
      const wrong = [`${item('LAST_NAME')}: FAKE-<b>OTHER</b> (${differs})`,
        `${item('HEALTH_CARD_NUMBER')}: 8888888888 (${differs})`, `${item('GENDER')}: ${missing}`];
      assert.deepEqual(marked, [
        ['d2', 'dhdr-event-patient table-danger',
          ` ${serious} ${wrong.join(' | ')} | ${item('BIRTH_DATE')}: 1980-01-01`, wrong],
        ['d4', 'dhdr-event-patient table-warning', ` ${mild} ${item('LAST_NAME')}: FAKE-PATIENTE (${differs})`,
          [`${item('LAST_NAME')}: FAKE-PATIENTE (${differs})`]]]);
      assert.equal(await line('#dhdrPaneDrugComparative table[data-list="drug"]').count(), 2);
      assert.equal(await line('#dhdrPaneServiceSummary table[data-list="service"]').count(), 1);
      await page.locator('#dhdrCollapseAll').click();
      await search(page);
      watch.assertClean();
    });

    await check('a dispense is named by its product and ingredients when DHDR sends no generic name', async () => {
      const product = label('dhdr.history.col.productName');
      const ingredients = label('dhdr.history.col.ingredients');
      const event = (id, dispensedDate, values) => drugEvent({id, groupKey: id, dispensedDate, prescriber: ALPHA,
        strength: '5 mg', genericName: '', genericSort: '', ...values});
      state.searchReplies.push(searchResult({
        drugEvents: [
          event('p1', '2026-11-20', {genericName: 'FAKEDRUGINE', genericSort: 'fakedrugine', productName: 'FAKE-BRAND',
            frequency: 'FAKE daily', instructions: 'FAKE take one', route: 'FAKE oral',
            patientInstruction: 'FAKE with food'}),
          event('p2', '2026-11-19', {productName: 'FAKE-BRAND'}),
          event('p3', '2026-11-18', {ingredients: 'FAKE-ONE 1 %; FAKE-TWO'}),
          event('p4', '2026-11-17', {genericName: 'FAKEDRUGOL', genericSort: 'fakedrugol'})],
        serviceEvents: [], drugTotal: 4, serviceTotal: 0,
        drugFilters: build('viewmodel/DhdrFilterOptions.java', 'DhdrFilterOptions',
          {genericNames: ['FAKEDRUGINE', 'FAKEDRUGOL', ''], prescribers: [ALPHA], dispensedDates: ['2026-11-20']})}));
      await search(page);
      const names = await page.locator(`${DRUG_SUMMARY} tbody tr[data-row]`).evaluateAll((rows) =>
        rows.map((row) => [...row.cells[3].childNodes].map((node) => node.textContent)));
      assert.deepEqual(names, [['FAKEDRUGINE', `${product}: FAKE-BRAND`], ['FAKE-BRAND', product],
        ['FAKE-ONE 1 %; FAKE-TWO', ingredients], ['FAKEDRUGOL']]);
      const patientInstruction = label('dhdr.history.col.patientInstruction');
      const directions = await page.locator(`${DRUG_SUMMARY} tr[data-row="p1"]`).evaluate((row) =>
        [...row.cells[7].childNodes].map((node) => node.textContent));
      assert.deepEqual(directions, ['FAKE daily', 'FAKE take one', `${patientInstruction}: FAKE with food`]);
      await page.locator(`${DRUG_SUMMARY} tr[data-row="p1"] [data-detail]`).click();
      await page.locator(`${DRUG_SUMMARY} tr[data-row="p3"] [data-detail]`).click();
      const detail = page.locator(`${DRUG_SUMMARY} tr.dhdr-detail`);
      const first = await detail.nth(0).textContent();
      assert(first.includes(`${product}FAKE-BRAND`) && !first.includes(ingredients));
      assert(first.includes(`${patientInstruction}FAKE with food`));
      assert(first.includes(`${label('dhdr.history.col.route')}FAKE oral`));
      assert((await detail.nth(1).textContent()).includes(`${ingredients}FAKE-ONE 1 %; FAKE-TWO`));
      // The product name is not a generic name, so it is not offered as one.
      await page.locator('#dhdrFilterGeneric').selectOption('__none__');
      assert.deepEqual(await rowIds(page, DRUG_SUMMARY), ['p2', 'p3', 'dhdr-detail']);
      await search(page);
      watch.assertClean();
    });

    await check('save default, and the printout opens as a PDF', async () => {
      await page.locator('#dhdrSaveDefault').click();
      await page.locator('#dhdrDefaultSaved').waitFor({state: 'visible'});
      assert.equal(await page.locator('#dhdrDefaultSaved').textContent(), 'FAKE default saved');
      const popup = context.waitForEvent('page');
      await page.locator('#dhdrPrint').click();
      const printed = await popup;
      await until(() => calls('dhdr/print').length === 1, 'the print request');
      assert.deepEqual(calls('dhdr/print')[0].params.printToken, ['print-token-1']);
      await printed.waitForURL(/^blob:/);
      await printed.close();
    });

    await check('a reply that is not the route\'s answer becomes a notice', async () => {
      state.searchReplies.push((response) => sendHtml(response, '<!doctype html><title>Sign in</title>'));
      await search(page);
      assert((await page.locator('#dhdrNotices').textContent())
        .includes(format(label('dhdr.history.msg.unexpectedReply'), [200])));
      assert.equal(await page.locator('#dhdrResults').isHidden(), true);
      state.searchReplies.push((response) => sendHtml(response, '<!doctype html><title>Forbidden</title>', {}, 403));
      await page.locator('#dhdrNotices [data-action="TRY_AGAIN"]').click();
      await page.waitForFunction((text) => document.getElementById('dhdrNotices').textContent.includes(text),
        label('dhdr.history.msg.forbidden'));
      // CARLOS's JSON answer when a ONE ID session's grant has ended (UnauthenticatedRejectionResolver)
      // is no search answer: it is reported like a sign-in page, not as DHDR's internal error.
      state.searchReplies.push((response) => sendJson(response, {error: 'unauthorized'}, 401));
      await page.locator('#dhdrNotices [data-action="TRY_AGAIN"]').click();
      await page.waitForFunction((text) => document.getElementById('dhdrNotices').textContent.includes(text),
        format(label('dhdr.history.msg.unexpectedReply'), [401]));
      assert.equal((await page.locator('#dhdrNotices').textContent())
        .includes(label('dhdr.history.msg.INTERNAL_ERROR')), false);
      state.searchReplies.push(searchResult({outcome: 'SERVICE_REPORTED_ERROR',
        notices: [notice({level: 'danger', text: 'FAKE service error', code: 'E042', severity: 'error',
          supportRef: 'FAKE-REF-1', at: '2026-12-08 10:16', actions: ['TRY_AGAIN']})]}));
      await page.locator('#dhdrNotices [data-action="TRY_AGAIN"]').click();
      await page.waitForFunction(() => document.getElementById('dhdrNotices').textContent.includes('FAKE service error'));
      const facts = await page.locator('#dhdrNotices .small').textContent();
      assert.match(facts, /E042/);
      assert.match(facts, /FAKE-REF-1/);
      watch.assertClean([/status of 403/, /status of 401/]);
      await page.close();
    });

    await check('the consent prompt, refused and cancelled, closes by itself', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context, {clock: true});
      for (const [decision, wording] of [['REFUSE', MANDATED.consentRefused], ['CANCEL', MANDATED.consentCancelled]]) {
        state.searchReplies.push(searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true,
          searchRef: `ref-${decision}`}));
        state.decisionReply = (params) => consentStep({status: 'DECISION_RECORDED', decision: params.decision[0],
          level: 'info', message: wording, toast: true});
        await search(consent);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'visible'});
        // DHDR09.03: the mandated message, verbatim.
        assert.equal(await consent.locator('#dhdrConsentMessage').textContent(), MANDATED.consentBlocked);
        await consent.locator('#dhdrConsentReason').fill('FAKE reason for the record');
        await consent.locator(`[data-consent-decision="${decision}"]`).click();
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        const call = calls('dhdr/consentDecision').at(-1);
        assert.deepEqual(call.params, {demographicNo: [PATIENT], searchRef: [`ref-${decision}`], decision: [decision],
          reason: ['FAKE reason for the record']});
        const toast = consent.locator('#dhdrConsentToast');
        await toast.waitFor({state: 'visible'});
        assert.equal(await consent.locator('#dhdrConsentToastText').textContent(), wording);
        assert.equal(await toast.getAttribute('data-bs-delay'), '8000');
        assert.equal(await consent.locator('#dhdrConsentNotices [data-consent-action="SEARCH_AGAIN"]').count(), 1);
        await consent.clock.fastForward(9000);
        await toast.waitFor({state: 'hidden'});
      }
      consoleWatch.assertClean();
      await consent.close();
    });

    await check('the events sent with a consent block are listed as partial, whatever is chosen', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context, {clock: true});
      const partial = format(label('dhdr.history.msg.blockedPartial'), [7]);
      const blocked = {outcome: 'CONSENT_BLOCKED', consentBlocked: true, drugEvents: drugEvents(),
        serviceEvents: serviceEvents(), drugTotal: 5, serviceTotal: 2, printToken: 'print-token-blocked',
        notices: [notice({kind: 'CONSENT_BLOCKED', text: MANDATED.consentBlocked}),
          notice({kind: 'BLOCKED_PARTIAL', text: partial})]};
      for (const decision of ['REFUSE', 'CANCEL']) {
        state.searchReplies.push(searchResult({...blocked, searchRef: `ref-partial-${decision}`}));
        state.decisionReply = (params) => consentStep({status: 'DECISION_RECORDED', decision: params.decision[0],
          level: 'info', message: 'FAKE recorded', toast: true});
        await search(consent);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'visible'});
        assert.equal(await consent.locator('#dhdrResults').isHidden(), false, 'the returned events are hidden');
        // One announcement: that access is blocked first, then what is listed and that it is partial.
        const totals = format(label('dhdr.history.label.announce.results'), [5, 2]);
        await consent.waitForFunction((text) => document.getElementById('dhdrAnnouncer').textContent === text,
          `${MANDATED.consentBlocked} ${totals} ${partial}`);
        await consent.locator(`[data-consent-decision="${decision}"]`).click();
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        assert.equal(await consent.locator('#dhdrResults').isVisible(), true);
        assert.match(await consent.locator(DRUG_SUMMARY).textContent(), /METFORMIN/);
        assert.equal(await consent.locator('#dhdrPrint').isEnabled(), true);
        assert.equal(await consent.locator('#dhdrPrintForm input[name="printToken"]').inputValue(),
          'print-token-blocked');
        assert((await consent.locator('#dhdrNotices').textContent()).includes(partial));
      }
      // A block that came without events still shows no list.
      state.searchReplies.push(searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true, searchRef: 'ref-empty'}));
      await search(consent);
      await consent.locator('#dhdrConsentModal').waitFor({state: 'visible'});
      assert.equal(await consent.locator('#dhdrResults').isHidden(), true);
      consoleWatch.assertClean();
      await consent.close();
    });

    await check('the viewlet: sandboxed, timed, and read only from its own frame', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context, {clock: true});
      await openViewlet(consent, 'ovr-message');
      const frame = consent.locator('#dhdrViewletFrameBox iframe');
      assert.equal(await frame.count(), 1);
      assert.equal(await frame.getAttribute('sandbox'), 'allow-forms allow-scripts allow-same-origin allow-modals');
      assert.equal(await frame.getAttribute('src'), `${state.viewletOrigin}/viewlet?session=ovr-message`);
      await until(() => attempts('ovr-message').length === 1, 'the load record');
      assert.deepEqual(attempts('ovr-message'), ['1:LOADED:']);
      assert.deepEqual(calls('dhdr/viewletAttempt').at(-1).params.endpoint, [VIEWLET_ENDPOINT]);
      await consent.locator('#dhdrViewletLoading').waitFor({state: 'hidden'});
      // The time limits: when inactivity signs the user out, with the button, and the ONE ID time.
      assert.match(await consent.locator('#dhdrViewletLimitsText').textContent(),
        new RegExp(`^${label('dhdr.history.consent.label.signOutAt').replace('{0}.', '')}`));
      assert.equal(await consent.locator('#dhdrViewletStay').isHidden(), false);
      assert.match(await consent.locator('#dhdrViewletConnectionText').textContent(), /^ONE ID connection: (9:5\d|10:00) left$/);
      // A message from the page itself, and one from another window of the viewlet's origin, are not read.
      await consent.evaluate((message) => window.postMessage(message, '*'), viewletMessage());
      const popupOpened = context.waitForEvent('page');
      await consent.evaluate((url) => window.open(url, 'fakeViewletPopup'), `${state.viewletOrigin}/popup`);
      const popup = await popupOpened;
      await popup.waitForLoadState();
      await popup.evaluate((message) => window.opener.postMessage(message, '*'), viewletMessage());
      await popup.close();
      await consent.waitForTimeout(300);
      assert.deepEqual(outcomes('ovr-message'), []);
      // The frame's own message is reported once, with its codes and never its text.
      await viewletFrame(consent).evaluate((message) => {
        window.parent.postMessage(message, '*');
        window.parent.postMessage(message, '*');
      }, viewletMessage());
      await until(() => outcomes('ovr-message').length === 1, 'the outcome report');
      const report = calls('dhdr/viewletOutcome').at(-1);
      assert.deepEqual(report.params, {demographicNo: [PATIENT], overrideRef: ['ovr-message'], ending: ['MESSAGE'],
        successCode: ['201'], utilityCode: ['CLOSE_WINDOW'], dropped: ['0']});
      assert(!report.raw.includes('FAKE'), 'the viewlet\'s own text was sent to CARLOS');
      await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
      await consent.locator('#dhdrResults').waitFor({state: 'visible'});
      assert.match(await consent.locator('#dhdrConsentNotices').textContent(), /201: FAKE override accepted by the viewlet/);
      // One announcement carries the outcome and the search after it, so neither replaces the other.
      const said = `FAKE consent session closed ${label('dhdr.history.label.announce.results')
        .replace('{0}', '5').replace('{1}', '2')}`;
      await consent.waitForFunction((text) => document.getElementById('dhdrAnnouncer').textContent === text, said);
      await consent.waitForTimeout(300);
      assert.deepEqual(outcomes('ovr-message'), ['MESSAGE']);
      consoleWatch.assertClean();
      await consent.close();
    });

    await check('the session check, Stay signed in, and a superseded window reporting once', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context, {clock: true});
      state.sessionStatus = 'SESSION_CURRENT';
      await openViewlet(consent, 'ovr-poll');
      const polls = () => calls('dhdr/consentSession').filter((call) => call.params.overrideRef[0] === 'ovr-poll');
      await consent.clock.fastForward(15000);
      await until(() => polls().length === 1, 'the 15-second session check');
      assert.deepEqual(polls()[0].params.autoRefresh, ['true']);
      await consent.locator('#dhdrViewletStay').click();
      await until(() => polls().length === 2, 'Stay signed in');
      assert.equal(polls()[1].params.autoRefresh, undefined);
      state.sessionStatus = 'SESSION_SUPERSEDED';
      await consent.clock.fastForward(15000);
      await until(() => outcomes('ovr-poll').length === 1, 'the superseded report');
      assert.deepEqual(outcomes('ovr-poll'), ['SUPERSEDED']);
      await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
      const seen = polls().length;
      await consent.clock.fastForward(45000);
      await consent.waitForTimeout(300);
      assert.equal(polls().length, seen, 'the page kept checking a finished session');
      assert.deepEqual(outcomes('ovr-poll'), ['SUPERSEDED']);
      state.sessionStatus = 'SESSION_CURRENT';
      consoleWatch.assertClean();
      await consent.close();
    });

    await check('a session opened with ONE ID shows its fixed end, with no button', async () => {
      const {page: consent} = await openHistory(context, {clock: true});
      await openViewlet(consent, 'ovr-fixed', {fixedEndSeconds: 600, idleSeconds: 1800});
      assert.match(await consent.locator('#dhdrViewletLimitsText').textContent(),
        new RegExp(`^${label('dhdr.history.consent.label.sessionEndsAt').replace(' {0}.', '')}`));
      assert.equal(await consent.locator('#dhdrViewletStay').isHidden(), true);
      await consent.locator('#dhdrViewletClose').click();
      await until(() => outcomes('ovr-fixed').length === 1, 'the close report');
      assert.deepEqual(outcomes('ovr-fixed'), ['CLOSED_NO_MESSAGE']);
      await consent.close();
    });

    await check('three loads that do not come, then the step is cancelled', async () => {
      const {page: consent} = await openHistory(context);
      await openViewlet(consent, 'ovr-hang', {launchUrl: `${state.viewletOrigin}/viewlet?mode=hang`, loadSeconds: 1});
      await until(() => outcomes('ovr-hang').length === 1, 'the NOT_LOADED report', 15000);
      assert.deepEqual(attempts('ovr-hang'), ['1:FAILED:', '2:FAILED:', '3:FAILED:']);
      assert.deepEqual(outcomes('ovr-hang'), ['NOT_LOADED']);
      await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
      await consent.close();
    });

    await check('an origin outside the frame policy is counted as blocked', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      await openViewlet(consent, 'ovr-blocked', {launchUrl: `${state.oneIdOrigin}/viewlet`, loadSeconds: 5});
      await until(() => outcomes('ovr-blocked').length === 1, 'the NOT_LOADED report', 15000);
      assert.deepEqual(attempts('ovr-blocked'), [1, 2, 3].map((n) => `${n}:BLOCKED:${state.oneIdOrigin}`));
      assert.deepEqual(outcomes('ovr-blocked'), ['NOT_LOADED']);
      // The three blocked loads end the step while the window is still opening; it closes all the same.
      await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
      consoleWatch.assertClean([/Refused to frame/, /Content Security Policy/]);
      await consent.close();
    });

    await check('the packaged web server\'s report-only header does not block the viewlet', async () => {
      state.reportOnly = true;
      try {
        const {page: consent, console: consoleWatch, response} = await openHistory(context);
        assert.equal(response.headers()['content-security-policy-report-only'], PACKAGED_REPORT_ONLY);
        const reported = consent.evaluate(() => new Promise((resolve) => document.addEventListener(
          'securitypolicyviolation', (event) => resolve(event.disposition), {once: true})));
        await openViewlet(consent, 'ovr-report-only');
        assert.equal(await reported, 'report');
        await until(() => attempts('ovr-report-only').length === 1, 'the load record');
        await consent.waitForTimeout(500);
        assert.deepEqual(attempts('ovr-report-only'), ['1:LOADED:']);
        assert.equal(await consent.locator('#dhdrViewletModal').isVisible(), true);
        assert.deepEqual(outcomes('ovr-report-only'), []);
        await consent.locator('#dhdrViewletReload').click();
        await until(() => attempts('ovr-report-only').length === 2, 'the reload record');
        assert.deepEqual(attempts('ovr-report-only'), ['1:LOADED:', '2:LOADED:']);
        consoleWatch.assertClean([/violates the following report-only Content Security Policy directive/]);
        await consent.locator('#dhdrViewletClose').click();
        await until(() => outcomes('ovr-report-only').length === 1, 'the close report');
        await consent.close();
      } finally {
        state.reportOnly = false;
      }
    });

    await check('a Reload after a load that worked counts its own failed loads', async () => {
      const {page: consent} = await openHistory(context);
      await openViewlet(consent, 'ovr-reload', {launchUrl: `${state.viewletOrigin}/viewlet?mode=once&session=ovr-reload`,
        loadSeconds: 1});
      await until(() => attempts('ovr-reload').length === 1, 'the load record');
      assert.deepEqual(attempts('ovr-reload'), ['1:LOADED:']);
      await consent.locator('#dhdrViewletReload').click();
      assert.equal(await consent.locator('#dhdrViewletLoadingText').textContent(),
        label('dhdr.history.consent.label.loading').replace('{0}', '1').replace('{1}', '3'));
      await until(() => outcomes('ovr-reload').length === 1, 'the NOT_LOADED report', 15000);
      // The first load worked; the step ends after three more that failed in a row. Only the first
      // three loads are recorded.
      assert.equal(state.viewletLoads['ovr-reload'], 4);
      assert.deepEqual(attempts('ovr-reload'), ['1:LOADED:', '2:FAILED:', '3:FAILED:']);
      assert.deepEqual(outcomes('ovr-reload'), ['NOT_LOADED']);
      await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
      await consent.close();
    });

    await check('a window that leaves reports it, with the viewlet open and before it opened', async () => {
      const first = await openHistory(context);
      await openViewlet(first.page, 'ovr-leave-open');
      await first.page.goto('about:blank');
      await until(() => outcomes('ovr-leave-open').length === 1, 'the WINDOW_LEFT report');
      assert.deepEqual(outcomes('ovr-leave-open'), ['WINDOW_LEFT']);
      await first.page.close();

      const second = await openHistory(context);
      state.searchReplies.push(searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true, searchRef: 'ref-ctx'}));
      state.decisionReply = () => consentStep({status: 'CONTEXT_FAILED', overrideRef: 'ovr-leave-early', decision: 'CONTINUE',
        level: 'danger', message: 'FAKE context failure', actions: ['TRY_AGAIN', 'CANCEL']});
      await search(second.page);
      await second.page.locator('[data-consent-decision="CONTINUE"]').click();
      await second.page.waitForFunction(() => document.getElementById('dhdrConsentNotice').textContent
        .includes('FAKE context failure'));
      await second.page.goto('about:blank');
      await until(() => outcomes('ovr-leave-early').length === 1, 'the WINDOW_LEFT report');
      assert.deepEqual(outcomes('ovr-leave-early'), ['WINDOW_LEFT']);
      await second.page.close();
    });

    await check('the organisation picker\'s announcement closes the viewlet', async () => {
      const {page: consent} = await openHistory(context);
      await openViewlet(consent, 'ovr-organisation');
      const picker = await context.newPage();
      await picker.goto(`${appOrigin}${CONTEXT}/dhdr/resume`);
      await picker.evaluate((name) => new BroadcastChannel(name).postMessage('organisation-switch'),
        `carlos_oneid_organisation_${CONTEXT}`);
      await until(() => outcomes('ovr-organisation').length === 1, 'the organisation switch report');
      assert.deepEqual(outcomes('ovr-organisation'), ['ORGANISATION_SWITCH']);
      await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
      await picker.close();
      await consent.close();
    });

    await check('a context request with no step answer keeps the step; one CARLOS could not read ends it', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      // Another window of the browser hears the take-over announcements.
      const listener = await context.newPage();
      await listener.goto(`${appOrigin}${CONTEXT}/dhdr/resume`);
      await listener.evaluate((name) => {
        window.heard = [];
        new BroadcastChannel(name).addEventListener('message', (event) => window.heard.push(event.data));
      }, `carlos_dhdr_consent_${CONTEXT}`);
      const heard = () => listener.evaluate(() => window.heard.length);
      const prompt = consent.locator('#dhdrConsentModal');
      const promptNotice = consent.locator('#dhdrConsentNotice');
      const otherSession = (overrideRef) => consentStep({status: 'OTHER_SESSION_OPEN', overrideRef,
        decision: 'CONTINUE', level: 'warning', message: 'FAKE another window has a consent session open',
        actions: ['TAKE_OVER', 'CANCEL'], otherRef: 'ovr-other-window'});
      try {
        // Not read: sent again it would be read the same way, so the step ends, and nothing was taken over.
        state.searchReplies.push(searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true,
          searchRef: 'ref-unread'}));
        state.decisionReply = () => otherSession('ovr-unread');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        await promptNotice.locator('[data-consent-action="TAKE_OVER"]').waitFor();
        state.contextReply = () => consentFailure('INVALID');
        await promptNotice.locator('[data-consent-action="TAKE_OVER"]').click();
        await prompt.waitFor({state: 'hidden'});
        assert.deepEqual(calls('dhdr/consentContext').at(-1).params.takeOver, ['true']);
        // A take-over names the session it was offered, so it never ends one the user was not shown.
        assert.deepEqual(calls('dhdr/consentContext').at(-1).params.takeOverRef, ['ovr-other-window']);
        assert((await consent.locator('#dhdrConsentNotices').textContent())
          .includes(label('dhdr.history.consent.msg.INVALID')));
        const searchAgain = consent.locator('#dhdrConsentNotices [data-consent-action="SEARCH_AGAIN"]');
        assert.equal(await searchAgain.count(), 1);
        await consent.waitForTimeout(300);
        assert.equal(await heard(), 0, 'a take-over CARLOS could not read was announced');
        assert.deepEqual(outcomes('ovr-unread'), []);

        // A failure on the server: the step stays, with Try again and Cancel, and Cancel reports it.
        state.searchReplies.push(searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true,
          searchRef: 'ref-failed'}));
        state.decisionReply = () => otherSession('ovr-failed');
        await searchAgain.click();
        await prompt.waitFor({state: 'visible'});
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        await promptNotice.locator('[data-consent-action="TAKE_OVER"]').waitFor();
        state.contextReply = () => consentFailure('INTERNAL_ERROR');
        await promptNotice.locator('[data-consent-action="TAKE_OVER"]').click();
        await promptNotice.locator('[data-consent-action="TRY_AGAIN"]').waitFor();
        assert.equal(await prompt.isVisible(), true);
        assert((await promptNotice.textContent()).includes(label('dhdr.history.consent.msg.INTERNAL_ERROR')));
        assert.equal(await promptNotice.locator('[data-consent-action="CANCEL"]').count(), 1);
        // The other session may have been closed before the failure, so the other windows are told.
        await listener.waitForFunction(() => window.heard.length === 1);
        const contexts = calls('dhdr/consentContext').length;
        await promptNotice.locator('[data-consent-action="TRY_AGAIN"]').click();
        await until(() => calls('dhdr/consentContext').length === contexts + 1, 'the context request again');
        assert.deepEqual(calls('dhdr/consentContext').at(-1).params.takeOver, ['false']);
        assert.equal(calls('dhdr/consentContext').at(-1).params.takeOverRef, undefined);
        await promptNotice.locator('[data-consent-action="CANCEL"]').waitFor();
        state.outcomeReply = (params) => consentStep({status: 'OUTCOME_RECORDED', overrideRef: params.overrideRef[0],
          decision: 'CONTINUE', level: 'info', message: MANDATED.consentCancelled, toast: true});
        await promptNotice.locator('[data-consent-action="CANCEL"]').click();
        await until(() => outcomes('ovr-failed').length === 1, 'the cancel report');
        assert.deepEqual(outcomes('ovr-failed'), ['CONTEXT_ABANDONED']);
        await prompt.waitFor({state: 'hidden'});
        assert.equal(await heard(), 1);
        consoleWatch.assertClean([/status of 400/, /status of 503/]);
      } finally {
        state.contextReply = null;
        state.outcomeReply = null;
      }
      await listener.close();
      await consent.close();
    });

    await check('an ending whose report went unanswered is sent again, and the next prompt waits for it', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      try {
        await openViewlet(consent, 'ovr-again');
        await until(() => attempts('ovr-again').length === 1, 'the load record');
        state.outcomeReply = () => consentFailure('INTERNAL_ERROR');
        const picker = await context.newPage();
        await picker.goto(`${appOrigin}${CONTEXT}/dhdr/resume`);
        await picker.evaluate((name) => new BroadcastChannel(name).postMessage('organisation-switch'),
          `carlos_oneid_organisation_${CONTEXT}`);
        await picker.close();
        const tryAgain = consent.locator('#dhdrConsentNotices [data-consent-action="TRY_AGAIN"]');
        await tryAgain.waitFor();
        await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
        assert.deepEqual(outcomes('ovr-again'), ['ORGANISATION_SWITCH']);
        // Try again sends the same ending. While it is on its way the notice says so, with no
        // buttons; its failure brings a new Try again.
        const retried = gate();
        state.outcomeReply = () => (response) => retried.opened.then(() => answer(response, consentFailure('INTERNAL_ERROR')));
        await tryAgain.click();
        await until(() => outcomes('ovr-again').length === 2, 'the report sent again');
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotices').textContent.includes(words),
          label('dhdr.history.consent.label.ending'));
        assert.equal(await consent.locator('#dhdrConsentNotices [data-consent-action]').count(), 0);
        // Said by itself while nothing follows it; a quick answer would replace it (the viewlet case).
        await consent.waitForFunction((words) => document.getElementById('dhdrAnnouncer').textContent === words,
          label('dhdr.history.consent.label.ending'));
        retried.open();
        await tryAgain.waitFor();
        // Another search sends it by itself, and the prompt that search brings waits for its answer.
        const held = gate();
        state.outcomeReply = (params) => (response) => held.opened.then(() => answer(response, consentStep({
          status: 'OUTCOME_RECORDED', overrideRef: params.overrideRef[0], decision: 'CONTINUE', level: 'warning',
          message: 'FAKE organisation changed', actions: ['SEARCH_AGAIN']})));
        state.searchReplies.push(searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true, searchRef: 'ref-next'}));
        await search(consent);
        await until(() => outcomes('ovr-again').length === 3, 'the report sent with the search');
        assert.deepEqual(outcomes('ovr-again'), Array(3).fill('ORGANISATION_SWITCH'));
        await consent.waitForTimeout(300);
        assert.equal(await consent.locator('#dhdrConsentModal').isVisible(), false, 'the prompt did not wait');
        held.open();
        await consent.locator('#dhdrConsentModal').waitFor({state: 'visible'});
        assert((await consent.locator('#dhdrConsentNotices').textContent()).includes('FAKE organisation changed'));
        state.decisionReply = (params) => consentStep({status: 'DECISION_RECORDED', decision: params.decision[0],
          level: 'info', message: MANDATED.consentRefused, toast: true});
        await consent.locator('[data-consent-decision="REFUSE"]').click();
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        assert.deepEqual(calls('dhdr/consentDecision').at(-1).params.searchRef, ['ref-next']);
        consoleWatch.assertClean([/status of 503/]);
      } finally {
        state.outcomeReply = null;
      }
      await consent.close();
    });

    await check('a late answer for a step that has ended leaves the next prompt alone', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      const held = gate();
      let answered = false;
      state.attemptReply = (params) => (response) => held.opened.then(() => {
        answer(response, consentStep({status: 'FINISHED', overrideRef: params.overrideRef[0], level: 'warning',
          message: 'FAKE finished elsewhere', actions: ['SEARCH_AGAIN']}));
        answered = true;
      });
      // The search after the viewlet is still blocked, so it brings the prompt again, for a new step.
      state.outcomeReply = (params) => consentStep({status: 'OUTCOME_RECORDED', overrideRef: params.overrideRef[0],
        decision: 'CONTINUE', level: 'success', message: 'FAKE consent session closed',
        search: searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true, searchRef: 'ref-late-next'})});
      try {
        await openViewlet(consent, 'ovr-late');
        await until(() => attempts('ovr-late').length === 1, 'the load record');
        await viewletFrame(consent).evaluate((message) => window.parent.postMessage(message, '*'), viewletMessage());
        await until(() => outcomes('ovr-late').length === 1, 'the outcome report');
        await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
        await consent.locator('#dhdrConsentModal').waitFor({state: 'visible'});
        held.open();
        await until(() => answered, 'the late answer to the load record');
        await consent.waitForTimeout(300);
        assert.equal(await consent.locator('#dhdrConsentModal').isVisible(), true, 'a late answer closed the next prompt');
        assert(!(await consent.locator('#dhdrConsentNotices').textContent()).includes('FAKE finished elsewhere'));
        state.decisionReply = (params) => consentStep({status: 'DECISION_RECORDED', decision: params.decision[0],
          level: 'info', message: MANDATED.consentCancelled, toast: true});
        await consent.locator('[data-consent-decision="CANCEL"]').click();
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        assert.deepEqual(calls('dhdr/consentDecision').at(-1).params.searchRef, ['ref-late-next']);
        consoleWatch.assertClean([/status of 409/]); // the late FINISHED answer
      } finally {
        state.attemptReply = null;
        state.outcomeReply = null;
      }
      await consent.close();
    });

    const blockedSearch = (searchRef) => searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true, searchRef});
    const recordedDecision = (wording) => (params) => consentStep({status: 'DECISION_RECORDED',
      decision: params.decision[0], level: 'info', message: wording, toast: true});
    const held = (gateHeld, body) => () => (response) => gateHeld.opened.then(() => answer(response, body()));

    await check('a prompt that comes while a Continue is on its way waits; the viewlet still opens', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      const decision = gate();
      try {
        state.searchReplies.push(blockedSearch('ref-held'));
        state.decisionReply = held(decision, () => viewletReady('ovr-held'));
        await search(consent);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'visible'});
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        await until(() => calls('dhdr/consentDecision').some((call) => call.params.searchRef[0] === 'ref-held'),
          'the decision');
        // Another block reaches the page while the answer is on its way. Replacing the step would
        // drop the answer, and the session it opens would be neither shown nor closed.
        await consent.evaluate(() => document.getElementById('dhdrPage').dispatchEvent(
          new CustomEvent('dhdr:consentBlocked', {detail: {searchRef: 'ref-waiting'}})));
        decision.open();
        await consent.locator('#dhdrViewletModal').waitFor({state: 'visible'});
        await until(() => attempts('ovr-held').length === 1, 'the load record');
        // The step ends with no search after it, so the prompt that waited opens.
        const picker = await context.newPage();
        await picker.goto(`${appOrigin}${CONTEXT}/dhdr/resume`);
        await picker.evaluate((name) => new BroadcastChannel(name).postMessage('organisation-switch'),
          `carlos_oneid_organisation_${CONTEXT}`);
        await picker.close();
        await until(() => outcomes('ovr-held').length === 1, 'the organisation switch report');
        assert.deepEqual(outcomes('ovr-held'), ['ORGANISATION_SWITCH']);
        await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
        await consent.locator('[data-consent-decision="REFUSE"]').waitFor({state: 'visible'});
        assert((await consent.locator('#dhdrConsentNotices').textContent())
          .includes(label('dhdr.history.consent.msg.outcome.ORGANISATION_SWITCH')));
        state.decisionReply = recordedDecision(MANDATED.consentRefused);
        await consent.locator('[data-consent-decision="REFUSE"]').click();
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        assert.deepEqual(calls('dhdr/consentDecision').at(-1).params.searchRef, ['ref-waiting']);
        consoleWatch.assertClean();
      } finally {
        decision.open();
      }
      await consent.close();
    });

    await check('a search started while a Continue is on its way ends that step once it is answered', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      const decision = gate();
      try {
        state.searchReplies.push(blockedSearch('ref-before'));
        state.decisionReply = held(decision, () => viewletReady('ovr-deferred'));
        await search(consent);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'visible'});
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        await until(() => calls('dhdr/consentDecision').some((call) => call.params.searchRef[0] === 'ref-before'),
          'the decision');
        // The page's own search (the prompt covers its button), still blocked.
        state.searchReplies.push(blockedSearch('ref-after'));
        const searches = calls('dhdr/search').length;
        await consent.evaluate(() => {
          window.CarlosDhdrHistory.search(window.CarlosDhdrHistory.currentPeriod());
        });
        await until(() => calls('dhdr/search').length === searches + 1, 'the second search');
        await consent.waitForFunction(() => document.getElementById('dhdrSearching').hidden);
        await consent.waitForTimeout(300);
        assert.deepEqual(outcomes('ovr-deferred'), [], 'the ending overtook the decision it ends');
        decision.open();
        await until(() => outcomes('ovr-deferred').length === 1, 'the ending reported after the answer');
        assert.deepEqual(outcomes('ovr-deferred'), ['CONTEXT_ABANDONED']);
        // The step's viewlet never opens; the prompt for the newer search does.
        await consent.locator('#dhdrConsentToast').waitFor({state: 'visible'});
        await consent.locator('[data-consent-decision="REFUSE"]').waitFor({state: 'visible'});
        assert.equal(await consent.locator('#dhdrViewletModal').isVisible(), false);
        assert.equal(await consent.locator('#dhdrViewletFrameBox iframe').count(), 0);
        assert.deepEqual(attempts('ovr-deferred'), []);
        state.decisionReply = recordedDecision(MANDATED.consentRefused);
        await consent.locator('[data-consent-decision="REFUSE"]').click();
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        assert.deepEqual(calls('dhdr/consentDecision').at(-1).params.searchRef, ['ref-after']);
        consoleWatch.assertClean();
      } finally {
        decision.open();
      }
      await consent.close();
    });

    await check('a Continue whose answer failed, then Cancel, closes the session it recorded', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      state.searchReplies.push(blockedSearch('ref-lost'));
      state.decisionReply = () => consentFailure('INTERNAL_ERROR');
      await search(consent);
      await consent.locator('#dhdrConsentModal').waitFor({state: 'visible'});
      await consent.locator('[data-consent-decision="CONTINUE"]').click();
      await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotice').textContent.includes(words),
        label('dhdr.history.consent.msg.INTERNAL_ERROR'));
      // The Continue was recorded all the same: Cancel finds it, and the step it began is ended
      // and reported, so a session it may have opened is closed.
      state.decisionReply = () => consentStep({status: 'CONFLICT', overrideRef: 'ovr-lost', decision: 'CONTINUE',
        level: 'warning', message: label('dhdr.history.consent.msg.CONFLICT'), actions: ['SEARCH_AGAIN']});
      await consent.locator('[data-consent-decision="CANCEL"]').click();
      await until(() => outcomes('ovr-lost').length === 1, 'the ending of the recorded Continue');
      assert.deepEqual(outcomes('ovr-lost'), ['CONTEXT_ABANDONED']);
      assert.deepEqual(calls('dhdr/consentDecision').at(-1).params.decision, ['CANCEL']);
      await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
      await consent.locator('#dhdrConsentToast').waitFor({state: 'visible'});
      assert.equal(await consent.locator('#dhdrConsentToastText').textContent(), MANDATED.consentCancelled);
      consoleWatch.assertClean([/status of 503/, /status of 409/]);
      await consent.close();
    });

    await check('a search while an ending is offered again keeps its own result', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      const report = gate();
      try {
        await openViewlet(consent, 'ovr-newer');
        await until(() => attempts('ovr-newer').length === 1, 'the load record');
        state.outcomeReply = () => consentFailure('INTERNAL_ERROR');
        await viewletFrame(consent).evaluate((message) => window.parent.postMessage(message, '*'), viewletMessage());
        await consent.locator('#dhdrConsentNotices [data-consent-action="TRY_AGAIN"]').waitFor();
        // The user searches: the report goes again with it, and the search that follows the
        // report, which is older than the user's, is not shown over it.
        state.outcomeReply = held(report, () => consentStep({status: 'OUTCOME_RECORDED', overrideRef: 'ovr-newer',
          decision: 'CONTINUE', finalOutcome: 'OVERRIDE_REPORTED', level: 'success', message: 'FAKE consent session closed',
          search: searchResult({periodText: 'FAKE period: after the report'})}));
        state.searchReplies.push(searchResult({periodText: 'FAKE period: the user\'s search'}));
        await search(consent);
        await until(() => outcomes('ovr-newer').length === 2, 'the report sent with the search');
        await consent.locator('#dhdrResults').waitFor({state: 'visible'});
        assert.equal(await consent.locator('#dhdrPeriodText').textContent(), 'FAKE period: the user\'s search');
        report.open();
        await consent.waitForFunction(() => document.getElementById('dhdrConsentNotices').textContent
          .includes('FAKE consent session closed'));
        assert.equal(await consent.locator('#dhdrPeriodText').textContent(), 'FAKE period: the user\'s search');
        assert.deepEqual(outcomes('ovr-newer'), ['MESSAGE', 'MESSAGE']);
        consoleWatch.assertClean([/status of 503/]);
      } finally {
        report.open();
        state.outcomeReply = null;
      }
      await consent.close();
    });

    await check('no session check while a take-over is on its way', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context, {clock: true});
      const takeOver = gate();
      try {
        state.searchReplies.push(blockedSearch('ref-hold-over'));
        const offered = (otherRef) => consentStep({status: 'OTHER_SESSION_OPEN', overrideRef: 'ovr-hold-over',
          decision: 'CONTINUE', level: 'warning', message: `FAKE another window has ${otherRef} open`,
          actions: ['TAKE_OVER', 'CANCEL'], otherRef});
        state.decisionReply = () => offered('ovr-first-other');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        const button = consent.locator('#dhdrConsentNotice [data-consent-action="TAKE_OVER"]');
        await button.waitFor();
        // Another session opened since the offer: the server offers that one, and the next
        // take-over names it.
        state.contextReply = () => offered('ovr-second-other');
        await button.click();
        await consent.locator('#dhdrConsentNotice').getByText('FAKE another window has ovr-second-other open')
          .waitFor();
        assert.deepEqual(calls('dhdr/consentContext').at(-1).params.takeOverRef, ['ovr-first-other']);
        state.contextReply = held(takeOver, () => viewletReady('ovr-hold-over'));
        await button.click();
        await until(() => calls('dhdr/consentContext').at(-1).params.takeOverRef[0] === 'ovr-second-other',
          'the take-over of the session offered now');
        // The poll's answer could end the step while the take-over's own answer is still to come.
        const polls = () => calls('dhdr/consentSession').filter((call) => call.params.overrideRef[0] === 'ovr-hold-over');
        const seen = polls().length;
        await consent.clock.fastForward(31000);
        await consent.waitForTimeout(300);
        assert.equal(polls().length, seen, 'the page checked the session while its take-over was on its way');
        takeOver.open();
        await consent.locator('#dhdrViewletModal').waitFor({state: 'visible'});
        await until(() => attempts('ovr-hold-over').length === 1, 'the load record');
        await consent.clock.fastForward(15000);
        await until(() => polls().length === seen + 1, 'the session check once the answer came');
        await consent.locator('#dhdrViewletClose').click();
        await until(() => outcomes('ovr-hold-over').length === 1, 'the close report');
        assert.deepEqual(outcomes('ovr-hold-over'), ['CLOSED_NO_MESSAGE']);
        consoleWatch.assertClean();
      } finally {
        takeOver.open();
        state.contextReply = null;
      }
      await consent.close();
    });

    const offeredTakeOver = (overrideRef) => () => consentStep({status: 'OTHER_SESSION_OPEN', overrideRef,
      decision: 'CONTINUE', level: 'warning', message: 'FAKE another window has a consent session open',
      actions: ['TAKE_OVER', 'CANCEL'], otherRef: 'ovr-other-window'});
    const switchOrganisation = async () => {
      const picker = await context.newPage();
      await picker.goto(`${appOrigin}${CONTEXT}/dhdr/resume`);
      await picker.evaluate((name) => new BroadcastChannel(name).postMessage('organisation-switch'),
        `carlos_oneid_organisation_${CONTEXT}`);
      await picker.close();
    };

    await check('a CARLOS session that ends at the prompt keeps its buttons, and Cancel reports the step', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context, {clock: true});
      try {
        state.searchReplies.push(blockedSearch('ref-signed-out'));
        state.decisionReply = offeredTakeOver('ovr-signed-out');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        const promptNotice = consent.locator('#dhdrConsentNotice');
        await promptNotice.locator('[data-consent-action="TAKE_OVER"]').waitFor();
        // A sign-in page instead of the session check: the prompt says so, and keeps the
        // buttons it showed, since it has no other way out.
        state.sessionReply = () => (response) => sendHtml(response, '<!DOCTYPE html><title>FAKE sign in</title>');
        await consent.clock.fastForward(15000);
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotice').textContent
          .includes(words), label('dhdr.history.consent.msg.sessionEnded'));
        assert.equal(await promptNotice.locator('[data-consent-action="TAKE_OVER"]').count(), 1);
        await promptNotice.locator('[data-consent-action="CANCEL"]').click();
        await until(() => outcomes('ovr-signed-out').length === 1, 'the cancel report');
        assert.deepEqual(outcomes('ovr-signed-out'), ['CONTEXT_ABANDONED']);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        consoleWatch.assertClean();
      } finally {
        state.sessionReply = null;
      }
      await consent.close();
    });

    await check('the JSON 401 of an ended ONE ID grant at the session check says the session ended', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context, {clock: true});
      try {
        state.searchReplies.push(blockedSearch('ref-grant-ended'));
        state.decisionReply = offeredTakeOver('ovr-grant-ended');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        const promptNotice = consent.locator('#dhdrConsentNotice');
        await promptNotice.locator('[data-consent-action="TAKE_OVER"]').waitFor();
        // Not a step answer: it has no status, so the prompt is not closed as if the step were.
        state.sessionReply = () => new Reply(401, {error: 'unauthorized'});
        await consent.clock.fastForward(15000);
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotice').textContent
          .includes(words), label('dhdr.history.consent.msg.sessionEnded'));
        assert.equal(await promptNotice.locator('[data-consent-action="TAKE_OVER"]').count(), 1);
        await promptNotice.locator('[data-consent-action="CANCEL"]').click();
        await until(() => outcomes('ovr-grant-ended').length === 1, 'the cancel report');
        assert.deepEqual(outcomes('ovr-grant-ended'), ['CONTEXT_ABANDONED']);
        consoleWatch.assertClean([/status of 401/]);
      } finally {
        state.sessionReply = null;
      }
      await consent.close();
    });

    await check('a prompt that waited for a step is dropped when a newer search starts', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      const decision = gate();
      try {
        state.searchReplies.push(blockedSearch('ref-stale-first'));
        state.decisionReply = held(decision, () => viewletReady('ovr-stale'));
        await search(consent);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'visible'});
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        await until(() => calls('dhdr/consentDecision').some((call) => call.params.searchRef[0] === 'ref-stale-first'),
          'the decision');
        await consent.evaluate(() => document.getElementById('dhdrPage').dispatchEvent(
          new CustomEvent('dhdr:consentBlocked', {detail: {searchRef: 'ref-stale-waiting'}})));
        // A newer search, not blocked, leaves the waiting prompt out of date.
        state.searchReplies.push(searchResult({periodText: 'FAKE period: the newer search'}));
        const searches = calls('dhdr/search').length;
        await consent.evaluate(() => window.CarlosDhdrHistory.search(window.CarlosDhdrHistory.currentPeriod()));
        await until(() => calls('dhdr/search').length === searches + 1, 'the newer search');
        await consent.waitForFunction(() => document.getElementById('dhdrSearching').hidden);
        decision.open();
        await until(() => outcomes('ovr-stale').length === 1, 'the ending reported after the answer');
        assert.deepEqual(outcomes('ovr-stale'), ['CONTEXT_ABANDONED']);
        await consent.locator('#dhdrConsentToast').waitFor({state: 'visible'});
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        await consent.waitForTimeout(300);
        assert.equal(await consent.locator('#dhdrConsentModal').isVisible(), false, 'an out-of-date prompt opened');
        assert.equal(await consent.locator('#dhdrPeriodText').textContent(), 'FAKE period: the newer search');
        assert.equal(calls('dhdr/consentDecision').filter((call) => call.params.searchRef[0] === 'ref-stale-waiting')
          .length, 0);
        consoleWatch.assertClean();
      } finally {
        decision.open();
      }
      await consent.close();
    });

    await check('a take-over learned while Try again is on its way is reported once its answer comes', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context, {clock: true});
      const sessionCheck = gate();
      const retry = gate();
      try {
        state.searchReplies.push(blockedSearch('ref-held-try'));
        state.decisionReply = () => consentStep({status: 'CONTEXT_FAILED', overrideRef: 'ovr-held-try',
          decision: 'CONTINUE', level: 'danger', message: 'FAKE Patient-open was not acknowledged',
          actions: ['TRY_AGAIN', 'CANCEL']});
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        const tryAgain = consent.locator('#dhdrConsentNotice [data-consent-action="TRY_AGAIN"]');
        await tryAgain.waitFor();
        // A session check goes out; Try again is sent before its answer comes.
        state.sessionReply = held(sessionCheck, () => consentStep({status: 'SESSION_SUPERSEDED',
          overrideRef: 'ovr-held-try'}));
        const polls = () => calls('dhdr/consentSession').filter((call) => call.params.overrideRef[0] === 'ovr-held-try');
        await consent.clock.fastForward(15000);
        await until(() => polls().length === 1, 'the session check');
        state.contextReply = held(retry, () => viewletReady('ovr-held-try'));
        await tryAgain.click();
        await until(() => calls('dhdr/consentContext').some((call) => call.params.overrideRef[0] === 'ovr-held-try'),
          'Try again');
        sessionCheck.open();
        await consent.waitForTimeout(300);
        assert.deepEqual(outcomes('ovr-held-try'), [], 'the take-over was reported before the request it follows');
        retry.open();
        await until(() => outcomes('ovr-held-try').length === 1, 'the take-over reported after the answer');
        assert.deepEqual(outcomes('ovr-held-try'), ['SUPERSEDED']);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        assert.equal(await consent.locator('#dhdrViewletModal').isVisible(), false);
        assert.deepEqual(attempts('ovr-held-try'), []);
        consoleWatch.assertClean();
      } finally {
        sessionCheck.open();
        retry.open();
        state.sessionReply = null;
        state.contextReply = null;
      }
      await consent.close();
    });

    await check('a load record that finds the step taken over reports the take-over', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      state.attemptReply = (params) => consentStep({status: 'FINISHED', overrideRef: params.overrideRef[0],
        decision: 'CONTINUE', finalOutcome: 'SUPERSEDED', level: 'warning',
        message: label('dhdr.history.consent.msg.FINISHED'), actions: ['SEARCH_AGAIN']});
      try {
        await openViewlet(consent, 'ovr-load-taken');
        await until(() => outcomes('ovr-load-taken').length === 1, 'the take-over report');
        assert.deepEqual(outcomes('ovr-load-taken'), ['SUPERSEDED']);
        await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
        assert((await consent.locator('#dhdrConsentNotices').textContent())
          .includes(label('dhdr.history.consent.msg.outcome.SUPERSEDED')));
        consoleWatch.assertClean([/status of 409/]);
      } finally {
        state.attemptReply = null;
      }
      await consent.close();
    });

    await check('a step another request is running ends with its report, and the page says why', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      try {
        state.searchReplies.push(blockedSearch('ref-running'));
        state.decisionReply = () => consentStep({status: 'CONTEXT_FAILED', overrideRef: 'ovr-running',
          decision: 'CONTINUE', level: 'danger', message: 'FAKE Patient-open was not acknowledged',
          actions: ['TRY_AGAIN', 'CANCEL']});
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        const tryAgain = consent.locator('#dhdrConsentNotice [data-consent-action="TRY_AGAIN"]');
        await tryAgain.waitFor();
        // The server's answer while another request for the step runs (a Continue sent again).
        state.contextReply = () => consentStep({status: 'CONFLICT', overrideRef: 'ovr-running',
          decision: 'CONTINUE', level: 'warning', message: label('dhdr.history.consent.msg.CONFLICT'),
          actions: ['SEARCH_AGAIN']});
        await tryAgain.click();
        await until(() => outcomes('ovr-running').length === 1, 'the ending of the running step');
        assert.deepEqual(outcomes('ovr-running'), ['CONTEXT_ABANDONED']);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotices').textContent
          .includes(words), label('dhdr.history.consent.msg.CONFLICT'));
        assert.equal(await consent.locator('#dhdrConsentNotices [data-consent-action="SEARCH_AGAIN"]').count(), 1);
        assert.equal(await consent.locator('#dhdrConsentToast').isVisible(), false,
          'the page said the user cancelled a step it ended itself');
        consoleWatch.assertClean([/status of 409/]);
      } finally {
        state.contextReply = null;
      }
      await consent.close();
    });

    await check('a take-over that goes on to the viewlet says what became of the other session\'s close', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      try {
        state.searchReplies.push(blockedSearch('ref-over-viewlet'));
        state.decisionReply = offeredTakeOver('ovr-over-viewlet');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        state.contextReply = () => viewletReady('ovr-over-viewlet',
          {supersededNotice: label('dhdr.history.consent.msg.superseded.FAILED')});
        await consent.locator('#dhdrConsentNotice [data-consent-action="TAKE_OVER"]').click();
        await consent.locator('#dhdrViewletModal').waitFor({state: 'visible'});
        await consent.waitForFunction((words) => document.getElementById('dhdrViewletNotice').textContent
          .includes(words), label('dhdr.history.consent.msg.superseded.FAILED'));
        await consent.waitForFunction((words) => document.getElementById('dhdrAnnouncer').textContent === words,
          label('dhdr.history.consent.msg.superseded.FAILED'));
        await until(() => attempts('ovr-over-viewlet').length === 1, 'the load record');
        await consent.locator('#dhdrViewletClose').click();
        await until(() => outcomes('ovr-over-viewlet').length === 1, 'the close report');
        assert.deepEqual(outcomes('ovr-over-viewlet'), ['CLOSED_NO_MESSAGE']);
        // The step's ending says it again, since the window may have closed before it was read.
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotices').textContent
          .includes(words), label('dhdr.history.consent.msg.superseded.FAILED'));
        consoleWatch.assertClean();
      } finally {
        state.contextReply = null;
      }
      await consent.close();
    });

    await check('a held take-over is not reported again when the request\'s answer already reported it', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context, {clock: true});
      const sessionCheck = gate();
      const retry = gate();
      try {
        state.searchReplies.push(blockedSearch('ref-held-recorded'));
        state.decisionReply = () => consentStep({status: 'CONTEXT_FAILED', overrideRef: 'ovr-held-recorded',
          decision: 'CONTINUE', level: 'danger', message: 'FAKE Patient-open was not acknowledged',
          actions: ['TRY_AGAIN', 'CANCEL']});
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        const tryAgain = consent.locator('#dhdrConsentNotice [data-consent-action="TRY_AGAIN"]');
        await tryAgain.waitFor();
        state.sessionReply = held(sessionCheck, () => consentStep({status: 'SESSION_SUPERSEDED',
          overrideRef: 'ovr-held-recorded'}));
        const polls = () => calls('dhdr/consentSession')
          .filter((call) => call.params.overrideRef[0] === 'ovr-held-recorded');
        await consent.clock.fastForward(15000);
        await until(() => polls().length === 1, 'the session check');
        // The server found the take-over while Try again ran, sent the close itself, and its
        // answer is the report: what became of that close is said, and nothing is reported again.
        state.contextReply = held(retry, () => consentStep({status: 'OUTCOME_RECORDED',
          overrideRef: 'ovr-held-recorded', decision: 'CONTINUE', finalOutcome: 'SUPERSEDED', level: 'warning',
          message: label('dhdr.history.consent.msg.outcome.SUPERSEDED'), actions: ['SEARCH_AGAIN'],
          closeNotice: label('dhdr.history.consent.msg.close.FAILED')}));
        await tryAgain.click();
        await until(() => calls('dhdr/consentContext').some((call) => call.params.overrideRef[0] === 'ovr-held-recorded'),
          'Try again');
        // The session check's answer is read before Try again's, so the take-over is held for it.
        const checked = consent.waitForResponse((response) => response.url().includes('/dhdr/consentSession'));
        sessionCheck.open();
        await (await checked).finished();
        for (let turn = 0; turn < 5; turn++) {
          await consent.evaluate(() => Promise.resolve());
        }
        retry.open();
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotices').textContent
          .includes(words), label('dhdr.history.consent.msg.close.FAILED'));
        await consent.waitForTimeout(300);
        assert.deepEqual(outcomes('ovr-held-recorded'), [], 'a take-over the answer reported was reported again');
        consoleWatch.assertClean();
      } finally {
        sessionCheck.open();
        retry.open();
        state.sessionReply = null;
        state.contextReply = null;
      }
      await consent.close();
    });

    await check('a second Continue answered with a conflict ends the step; a take-over its report finds is what is said', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      try {
        // The first Continue's answer was lost; the server answers the second with the Continue it recorded.
        state.searchReplies.push(blockedSearch('ref-second-continue'));
        state.decisionReply = () => consentStep({status: 'CONFLICT', overrideRef: 'ovr-second-continue',
          decision: 'CONTINUE', level: 'warning', message: label('dhdr.history.consent.msg.CONFLICT'),
          actions: ['SEARCH_AGAIN']});
        // Meanwhile another window took the step over: the report is answered as the take-over's.
        state.outcomeReply = (params) => consentStep({status: 'OUTCOME_RECORDED', overrideRef: params.overrideRef[0],
          decision: 'CONTINUE', finalOutcome: 'SUPERSEDED', level: 'warning',
          message: label('dhdr.history.consent.msg.outcome.SUPERSEDED'), actions: ['SEARCH_AGAIN']});
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        await until(() => outcomes('ovr-second-continue').length === 1, 'the ending of the step');
        assert.deepEqual(outcomes('ovr-second-continue'), ['CONTEXT_ABANDONED']);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotices').textContent
          .includes(words), label('dhdr.history.consent.msg.outcome.SUPERSEDED'));
        assert(!(await consent.locator('#dhdrConsentNotices').textContent())
          .includes(label('dhdr.history.consent.msg.CONFLICT')), 'the page gave its own reason for a step taken over');
        consoleWatch.assertClean([/status of 409/]);
      } finally {
        state.outcomeReply = null;
      }
      await consent.close();
    });

    await check('a take-over answered as taken over itself still says what became of the other session\'s close', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      try {
        state.searchReplies.push(blockedSearch('ref-over-over'));
        state.decisionReply = offeredTakeOver('ovr-over-over');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        // The take-over closed the other session, whose close failed; then a third window took this
        // step over before its own close could be sent, which the page's report sends.
        state.contextReply = () => consentStep({status: 'FINISHED', overrideRef: 'ovr-over-over', decision: 'CONTINUE',
          finalOutcome: 'SUPERSEDED', level: 'warning', message: label('dhdr.history.consent.msg.FINISHED'),
          actions: ['SEARCH_AGAIN'], supersededNotice: label('dhdr.history.consent.msg.superseded.FAILED')});
        await consent.locator('#dhdrConsentNotice [data-consent-action="TAKE_OVER"]').click();
        await until(() => outcomes('ovr-over-over').length === 1, 'the take-over report');
        assert.deepEqual(outcomes('ovr-over-over'), ['SUPERSEDED']);
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotices').textContent
          .includes(words), label('dhdr.history.consent.msg.outcome.SUPERSEDED'));
        assert((await consent.locator('#dhdrConsentNotices').textContent())
          .includes(label('dhdr.history.consent.msg.superseded.FAILED')), 'what became of the other session\'s close was lost');
        consoleWatch.assertClean([/status of 409/]);
      } finally {
        state.contextReply = null;
      }
      await consent.close();
    });

    await check('a take-over answered with a conflict still says what became of the other session\'s close', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      try {
        state.searchReplies.push(blockedSearch('ref-over-conflict'));
        state.decisionReply = offeredTakeOver('ovr-over-conflict');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        // The take-over closed the other session, whose close failed, then lost its own step to a
        // request still running on it; meanwhile another window took the step over.
        state.contextReply = () => consentStep({status: 'CONFLICT', overrideRef: 'ovr-over-conflict',
          decision: 'CONTINUE', level: 'warning', message: label('dhdr.history.consent.msg.CONFLICT'),
          actions: ['SEARCH_AGAIN'], supersededNotice: label('dhdr.history.consent.msg.superseded.FAILED')});
        state.outcomeReply = (params) => consentStep({status: 'OUTCOME_RECORDED', overrideRef: params.overrideRef[0],
          decision: 'CONTINUE', finalOutcome: 'SUPERSEDED', level: 'warning',
          message: label('dhdr.history.consent.msg.outcome.SUPERSEDED'), actions: ['SEARCH_AGAIN']});
        await consent.locator('#dhdrConsentNotice [data-consent-action="TAKE_OVER"]').click();
        await until(() => outcomes('ovr-over-conflict').length === 1, 'the ending of the step');
        assert.deepEqual(outcomes('ovr-over-conflict'), ['CONTEXT_ABANDONED']);
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotices').textContent
          .includes(words), label('dhdr.history.consent.msg.outcome.SUPERSEDED'));
        assert((await consent.locator('#dhdrConsentNotices').textContent())
          .includes(label('dhdr.history.consent.msg.superseded.FAILED')), 'what became of the other session\'s close was lost');
        consoleWatch.assertClean([/status of 409/]);
      } finally {
        state.contextReply = null;
        state.outcomeReply = null;
      }
      await consent.close();
    });

    await check('a take-over\'s close notice stays in the viewlet window when a blocked load replaces its notice', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      try {
        state.searchReplies.push(blockedSearch('ref-kept'));
        state.decisionReply = offeredTakeOver('ovr-kept');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        state.contextReply = () => viewletReady('ovr-kept', {launchUrl: `${state.oneIdOrigin}/viewlet`,
          loadSeconds: 5, supersededNotice: label('dhdr.history.consent.msg.superseded.FAILED')});
        // Blocked loads fail at once, and the third one's ending replaces the window's notices: every
        // state the notice passes through is kept, so the blocked ones can be checked afterwards.
        await consent.evaluate(() => {
          const box = document.getElementById('dhdrViewletNotice');
          window.viewletNotices = [];
          new MutationObserver(() => window.viewletNotices.push(box.textContent))
            .observe(box, {childList: true, subtree: true, characterData: true});
        });
        await consent.locator('#dhdrConsentNotice [data-consent-action="TAKE_OVER"]').click();
        await until(() => outcomes('ovr-kept').length === 1, 'the NOT_LOADED report', 15000);
        const blockedShown = (await consent.evaluate(() => window.viewletNotices))
          .filter((shown) => shown.includes(state.oneIdOrigin));
        assert(blockedShown.length > 0, 'the blocked load was not shown');
        assert(blockedShown.every((shown) => shown.includes(label('dhdr.history.consent.msg.superseded.FAILED'))),
          'the blocked load\'s notice replaced what became of the other session\'s close');
        assert.deepEqual(outcomes('ovr-kept'), ['NOT_LOADED']);
        await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
        // The window closed before the notice could be read: the step's ending says it again.
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotices').textContent
          .includes(words), label('dhdr.history.consent.msg.superseded.FAILED'));
        consoleWatch.assertClean([/Refused to frame/, /Content Security Policy/]);
      } finally {
        state.contextReply = null;
      }
      await consent.close();
    });

    await check('a take-over answered with another offer is still announced to the other windows', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      const listener = await context.newPage();
      await listener.goto(`${appOrigin}${CONTEXT}/dhdr/resume`);
      await listener.evaluate((name) => {
        window.heard = [];
        new BroadcastChannel(name).addEventListener('message', (event) => window.heard.push(event.data));
      }, `carlos_dhdr_consent_${CONTEXT}`);
      try {
        state.searchReplies.push(blockedSearch('ref-offer-again'));
        state.decisionReply = offeredTakeOver('ovr-offer-again');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        // The session offered was taken over and its close sent; by then another was open, which is
        // offered in turn.
        state.contextReply = () => consentStep({status: 'OTHER_SESSION_OPEN', overrideRef: 'ovr-offer-again',
          decision: 'CONTINUE', level: 'warning', message: 'FAKE another window has a consent session open',
          actions: ['TAKE_OVER', 'CANCEL'], otherRef: 'ovr-third-window',
          supersededNotice: label('dhdr.history.consent.msg.superseded.CLOSED')});
        await consent.locator('#dhdrConsentNotice [data-consent-action="TAKE_OVER"]').click();
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotice').textContent
          .includes(words), label('dhdr.history.consent.msg.superseded.CLOSED'));
        // The notice is said as it is shown, with what became of the other session's close.
        await consent.waitForFunction((words) => document.getElementById('dhdrAnnouncer').textContent === words,
          `FAKE another window has a consent session open ${label('dhdr.history.consent.msg.superseded.CLOSED')}`);
        await listener.waitForFunction(() => window.heard.length === 1);
        await consent.locator('#dhdrConsentNotice [data-consent-action="CANCEL"]').click();
        await until(() => outcomes('ovr-offer-again').length === 1, 'the cancel report');
        consoleWatch.assertClean();
      } finally {
        state.contextReply = null;
        await listener.close();
      }
      await consent.close();
    });

    await check('an organisation switch while a lost Continue is sent again keeps the prompt', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      const again = gate();
      try {
        state.searchReplies.push(blockedSearch('ref-lost-switch'));
        state.decisionReply = () => consentFailure('INTERNAL_ERROR');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        await consent.waitForFunction((words) => document.getElementById('dhdrConsentNotice').textContent
          .includes(words), label('dhdr.history.consent.msg.INTERNAL_ERROR'));
        state.decisionReply = held(again, () => consentFailure('INTERNAL_ERROR'));
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        await until(() => calls('dhdr/consentDecision').filter((call) => call.params.searchRef[0] === 'ref-lost-switch')
          .length === 2, 'Continue sent again');
        const reported = calls('dhdr/viewletOutcome').length;
        await switchOrganisation();
        await consent.waitForTimeout(300);
        again.open();
        // Nothing is known of the step, so the prompt stays as it would had the switch come
        // first, and the next choice finds a Continue that was recorded.
        await consent.locator('[data-consent-decision="CANCEL"]').waitFor({state: 'visible'});
        assert.equal(await consent.locator('#dhdrConsentModal').isVisible(), true);
        await consent.waitForTimeout(300);
        assert.equal(calls('dhdr/viewletOutcome').length, reported, 'an ending was reported for no step');
        state.decisionReply = () => consentStep({status: 'CONFLICT', overrideRef: 'ovr-lost-switch',
          decision: 'CONTINUE', level: 'warning', message: label('dhdr.history.consent.msg.CONFLICT'),
          actions: ['SEARCH_AGAIN']});
        await consent.locator('[data-consent-decision="CANCEL"]').click();
        await until(() => outcomes('ovr-lost-switch').length === 1, 'the ending of the recorded Continue');
        assert.deepEqual(outcomes('ovr-lost-switch'), ['CONTEXT_ABANDONED']);
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});
        consoleWatch.assertClean([/status of 503/, /status of 409/]);
      } finally {
        again.open();
      }
      await consent.close();
    });

    await check('the prompt and the viewlet say so while the step\'s ending is reported', async () => {
      const {page: consent, console: consoleWatch} = await openHistory(context);
      const ending = gate();
      try {
        state.searchReplies.push(blockedSearch('ref-ending-prompt'));
        state.decisionReply = offeredTakeOver('ovr-ending-prompt');
        await search(consent);
        await consent.locator('[data-consent-decision="CONTINUE"]').click();
        await consent.locator('#dhdrConsentNotice [data-consent-action="CANCEL"]').waitFor();
        state.outcomeReply = (params) => (response) => ending.opened.then(() => answer(response,
          recordedOutcome(params)));
        await consent.locator('#dhdrConsentNotice [data-consent-action="CANCEL"]').click();
        await until(() => outcomes('ovr-ending-prompt').length === 1, 'the cancel report');
        await consent.locator('#dhdrConsentStatus').waitFor({state: 'visible'});
        assert.equal(await consent.locator('#dhdrConsentStatusText').textContent(),
          label('dhdr.history.consent.label.ending'));
        assert.equal(await consent.locator('#dhdrConsentNotice [data-consent-action]').count(), 0);
        assert.equal(await consent.locator('[data-consent-decision="CONTINUE"]').isVisible(), false);
        ending.open();
        await consent.locator('#dhdrConsentModal').waitFor({state: 'hidden'});

        const closing = gate();
        state.outcomeReply = (params) => (response) => closing.opened.then(() => answer(response,
          recordedOutcome(params)));
        await openViewlet(consent, 'ovr-ending-viewlet');
        await until(() => attempts('ovr-ending-viewlet').length === 1, 'the load record');
        await consent.locator('#dhdrViewletClose').click();
        await until(() => outcomes('ovr-ending-viewlet').length === 1, 'the close report');
        await consent.locator('#dhdrViewletLoadingText').waitFor({state: 'visible'});
        assert.equal(await consent.locator('#dhdrViewletLoadingText').textContent(),
          label('dhdr.history.consent.label.ending'));
        assert.equal(await consent.locator('#dhdrViewletModal').isVisible(), true);
        closing.open();
        await consent.locator('#dhdrViewletModal').waitFor({state: 'hidden'});
        consoleWatch.assertClean();
      } finally {
        ending.open();
        state.outcomeReply = null;
      }
      await consent.close();
    });

    await check('a consent step that needs ONE ID shows the button, which keeps the search', async () => {
      const {page: consent} = await openHistory(context);
      state.searchReplies.push(searchResult({outcome: 'CONSENT_BLOCKED', consentBlocked: true, searchRef: 'ref-conn'}));
      state.decisionReply = () => consentStep({status: 'CONNECT_REQUIRED', overrideRef: 'ovr-connect', decision: 'CONTINUE',
        level: 'warning', message: 'FAKE connect first', actions: ['CONNECT']});
      await search(consent, 45);
      await consent.locator('[data-consent-decision="CONTINUE"]').click();
      const button = consent.locator('#dhdrConsentNotice [data-consent-action="CONNECT"]');
      await button.waitFor();
      const before = calls('oneId/connect').length;
      await consent.waitForTimeout(300);
      assert.equal(calls('oneId/connect').length, before, 'a consent step connected without being asked');
      state.searchReplies.push(searchResult({periodDays: 45}));
      const searches = calls('dhdr/search').length;
      await button.click();
      await until(() => calls('dhdr/search').length === searches + 1, 'the search after the return');
      assert.deepEqual(calls('dhdr/search').at(-1).params, {mode: ['DAYS_BACK'], days: ['45'], demographicNo: [PATIENT]});
      await consent.locator('#dhdrResults').waitFor({state: 'visible'});
      assert.equal(calls('oneId/connect').length, before + 1);
      await consent.close();
    });

    await check('the reconnect: once without asking, back to this patient, then the button', async () => {
      const {page: own} = await openHistory(context);
      const other = await openHistory(context, {patient: OTHER_PATIENT});
      const searchesBefore = calls('dhdr/search').length;
      const connectsBefore = calls('oneId/connect').length;
      state.searchReplies.push(searchResult({outcome: 'CONNECT_REQUIRED', connectRequired: true, connectUnasked: true,
        notices: [notice({level: 'warning', text: 'FAKE connect ONE ID', actions: ['CONNECT']})]}));
      // The search after the return answers "connect" again: the button, never a second trip.
      state.searchReplies.push(searchResult({outcome: 'CONNECT_REQUIRED', connectRequired: true, connectUnasked: true,
        notices: [notice({level: 'warning', text: 'FAKE connect ONE ID again', actions: ['CONNECT']})]}));
      await own.locator('label[for="dhdrModeAll"]').click();
      await own.locator('#dhdrSearchButton').click();
      await until(() => calls('dhdr/search').length === searchesBefore + 2, 'the search after the return');
      const connect = calls('oneId/connect').at(-1);
      assert.equal(calls('oneId/connect').length, connectsBefore + 1);
      assert.deepEqual(Object.keys(connect.params).sort(), ['CSRF-TOKEN', 'returnDestination']);
      assert.deepEqual(connect.params.returnDestination, ['DHDR_RESUME']);
      assert.deepEqual(calls('dhdr/search').at(-1).params, {mode: ['ALL_EVENTS'], demographicNo: [PATIENT]});
      await own.waitForFunction(() => document.getElementById('dhdrNotices').textContent
        .includes('FAKE connect ONE ID again'));
      assert.equal(await own.locator('#dhdrNotices [data-action="CONNECT"]').count(), 1);
      await own.waitForTimeout(300);
      assert.equal(calls('oneId/connect').length, connectsBefore + 1, 'the page went round again by itself');
      assert.equal(await own.evaluate(() => sessionStorage.getItem('carlos.dhdr.waitingSearch')), null);
      // The other patient's window neither searched nor holds a note.
      assert.equal(await other.page.evaluate(() => sessionStorage.length), 0);
      assert.equal(calls('dhdr/search').filter((call) => call.params.demographicNo[0] !== PATIENT).length, 0);
      // The button keeps the period too; any other answer then clears the mark.
      state.searchReplies.push(searchResult({periodMode: 'ALL_EVENTS'}));
      await own.locator('#dhdrNotices [data-action="CONNECT"]').click();
      await until(() => calls('dhdr/search').length === searchesBefore + 3, 'the search after the button');
      await own.locator('#dhdrResults').waitFor({state: 'visible'});
      assert.equal(await own.evaluate(() => sessionStorage.getItem('carlos.dhdr.autoConnect')), null);
      await other.page.close();
      await own.close();
    });

    await check('without a ONE ID grant the page shows the button and does not connect', async () => {
      const {page: own} = await openHistory(context);
      const before = calls('oneId/connect').length;
      state.searchReplies.push(searchResult({outcome: 'CONNECT_REQUIRED', connectRequired: true, connectUnasked: false,
        notices: [notice({level: 'warning', text: 'FAKE no grant', actions: ['CONNECT']})]}));
      await search(own);
      await own.locator('#dhdrNotices [data-action="CONNECT"]').waitFor();
      await own.waitForTimeout(300);
      assert.equal(calls('oneId/connect').length, before);
      assert.equal(await own.locator('#dhdrConnectionText').textContent(),
        label('dhdr.history.label.connection.notConnected'));
      await own.close();
    });

    await check('dhdr/resume with an old, missing or malformed note says what to do', async () => {
      const resume = await context.newPage();
      await resume.goto(`${appOrigin}${CONTEXT}/dhdr/resume`);
      await resume.locator('#dhdrResumeNothing').waitFor({state: 'visible'});
      for (const note of [{demographicNo: PATIENT, period: {mode: 'ALL_EVENTS'}, savedAt: Date.now() - 16 * 60 * 1000},
        {demographicNo: '42a', period: {mode: 'ALL_EVENTS'}, savedAt: Date.now()},
        {demographicNo: '4.2', period: {mode: 'ALL_EVENTS'}, savedAt: Date.now()}]) {
        await resume.evaluate((value) => sessionStorage.setItem('carlos.dhdr.waitingSearch', JSON.stringify(value)), note);
        await resume.reload();
        await resume.locator('#dhdrResumeNothing').waitFor({state: 'visible'});
        assert.equal(resume.url(), `${appOrigin}${CONTEXT}/dhdr/resume`);
        assert.equal(await resume.evaluate(() => sessionStorage.getItem('carlos.dhdr.waitingSearch')), null);
      }
      await resume.close();
    });
  } finally {
    await context.close();
  }
}

let servers = [];

h.runCheck({
  name: 'dhdr',
  async run() {
    const app = await listen(appHandler);
    const viewlet = await listen(viewletHandler);
    const outside = await listen(outsideHandler);
    servers = [app, viewlet, outside];
    appOrigin = app.origin;
    state.viewletOrigin = viewlet.origin;
    state.frameOrigins = [viewlet.origin];
    state.oneIdOrigin = outside.origin;
    const browser = await h.launchBrowser({chromePath: process.env.CHROME_BIN || process.env.CHROME_PATH
      || process.env.CARLOS_SMOKE_CHROMIUM}, {logoutOnClose: false});
    try {
      await run(browser);
    } catch (error) {
      if (state.serverErrors.length) error.message += `; fixture server: ${state.serverErrors.join('; ')}`;
      throw error;
    } finally {
      await browser.close();
    }
  },
  async cleanup() {
    await Promise.all(servers.map((server) => server.close()));
  }
});
