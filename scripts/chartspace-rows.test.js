/* Copyright (c) 2026 CARLOS Contributors. */
/* SPDX-License-Identifier: GPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const SOURCE_PATH = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-rows.js');
const rows = require(SOURCE_PATH);
const { FakeDocument, byTag, byClass } = require('./chartspace-fake-dom.js');

function withDom(fn) {
  const doc = new FakeDocument();
  global.window = { document: doc };
  delete require.cache[require.resolve(SOURCE_PATH)];
  try {
    return fn(require(SOURCE_PATH), doc);
  } finally {
    delete global.window;
    delete require.cache[require.resolve(SOURCE_PATH)];
  }
}

const I18N = {
  msgEmpty: 'No records',
  msgNoAccess: 'You do not have access to this section',
  msgError: 'This section could not be loaded',
  msgChanged: 'This box has changed. Reload the chart to show it.',
  flags: {
    ABNORMAL: 'Abnormal', URGENT: 'Urgent', UNREAD: 'Unread', OVERDUE: 'Overdue',
    HIGH_PRIORITY: 'High priority', NO_REPORT: 'No report', REPORT_UNKNOWN: 'Not known', UNAVAILABLE: 'Cannot be opened'
  }
};

test('every list block is registered in the browser, each loading its own id', async () => {
  assert.deepEqual(rows.LIST_BLOCKS,
    ['documents', 'labs', 'ticklers', 'measurements', 'consultations', 'econsults', 'forms', 'eforms',
      'socialHistory', 'medicalHistory', 'concerns', 'reminders', 'familyHistory', 'otherMeds', 'riskFactors',
      'familyDoctor', 'messenger', 'hrm', 'diseaseRegistry', 'unresolvedIssues', 'resolvedIssues', 'dsAlerts', 'careTeam']);
  // Under Node the module exports itself; in the browser it registers every list block.
  assert.match(fs.readFileSync(SOURCE_PATH, 'utf8'),
    /LIST_BLOCKS\.forEach\(function \(id\) \{\s*root\.ChartSpace\.blocks\[id\] = rowBlock\(id\);/);
  for (const id of rows.LIST_BLOCKS) {
    const calls = [];
    await rows.rowBlock(id).load('/carlos', '2', (url) => {
      calls.push(url);
      return Promise.resolve({ ok: true, headers: { get: () => 'application/json' }, json: async () => ({ status: 'EMPTY', items: [] }) });
    });
    assert.deepEqual(calls, [`/carlos/encounter/chartspace/block?id=${id}&demographicNo=2`]);
  }
});

test('toViewModel keeps only an application-relative path as a link', () => {
  const vm = rows.toViewModel({
    status: 'OK',
    items: ['/viewer?id=1', '//evil.example/x', '/\\evil.example', 'javascript:alert(1)', 'https://x', 42]
      .map((p) => ({ title: 't', path: p }))
  });
  assert.deepEqual(vm.items.map((i) => i.path), ['/viewer?id=1', '', '', '', '', '']);
});

test('toViewModel keeps known flags once each and drops anything else', () => {
  const vm = rows.toViewModel({
    status: 'OK',
    items: [{ title: 't', flags: ['ABNORMAL', 'ABNORMAL', 'constructor', 'WAT', 7, 'UNREAD'] }, { title: 'u', flags: 'ABNORMAL' }]
  });
  assert.deepEqual(vm.items[0].flags, ['ABNORMAL', 'UNREAD']);
  assert.deepEqual(vm.items[1].flags, []);
});

test('toViewModel turns the server ERROR status and anything unexpected into ERROR', () => {
  [{ status: 'ERROR', items: [] }, null, '<html>', { status: 'OK' }]
    .forEach((input) => assert.equal(rows.toViewModel(input).state, 'ERROR'));
  assert.deepEqual(rows.toViewModel({ status: 'NO_ACCESS', items: [] }), { state: 'NO_ACCESS', items: [] });
});

test('render links each title to its page under the context path, in a new window, as text', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({
      status: 'OK',
      items: [
        { title: '<b>FAKE x-ray</b>', date: '2025-06-01', hint: 'radiology', path: '/documentManager/ViewShowDocument?segmentID=10', flags: ['URGENT', 'ABNORMAL'] },
        { title: 'FAKE no page', date: '', path: '' }
      ]
    }), I18N, { contextPath: '/carlos' });
    const lines = byTag(body, 'li');
    const link = byTag(lines[0], 'a')[0];
    assert.equal(link.getAttribute('href'), '/carlos/documentManager/ViewShowDocument?segmentID=10');
    assert.equal(link.getAttribute('target'), '_blank');
    assert.equal(link.getAttribute('rel'), 'noopener');
    assert.equal(link.textContent, '<b>FAKE x-ray</b>');
    assert.equal(byTag(body, 'b').length, 0);
    // Resting on a row shows it whole: title, markers, date and the loader's detail, one per line.
    assert.equal(lines[0].getAttribute('data-tip'), '<b>FAKE x-ray</b>\nUrgent, Abnormal\n2025-06-01\nradiology');
    assert.equal(lines[0].getAttribute('title'), null, 'no native tooltip besides the detail card');
    assert.equal(lines[1].getAttribute('data-tip'), 'FAKE no page');
    assert.deepEqual(byClass(lines[0], 'cs-tag').map((t) => t.textContent), ['Urgent', 'Abnormal']);
    assert.equal(byClass(lines[0], 'cs-row-date')[0].textContent, '2025-06-01');
    assert.equal(byTag(lines[1], 'a').length, 0, 'a row without a page is plain text');
    assert.equal(byClass(lines[1], 'cs-row-date').length, 0);
  });
});

test('render says every marker in text: a tag, or hidden text for unread', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({
      status: 'OK',
      items: [
        { title: 'lab', flags: ['ABNORMAL', 'UNREAD'] },
        { title: 'tickler', flags: ['OVERDUE', 'HIGH_PRIORITY'] },
        { title: 'req', flags: ['NO_REPORT'] },
        { title: 'req', flags: ['REPORT_UNKNOWN'] }
      ]
    }), I18N, { contextPath: '/carlos' });
    const lines = byTag(body, 'li');
    assert.ok(lines[0].className.split(' ').includes('cs-row-unread'));
    assert.equal(byClass(lines[0], 'visually-hidden')[0].textContent, 'Unread');
    assert.deepEqual(byClass(lines[0], 'cs-tag').map((t) => t.textContent), ['Abnormal']);
    assert.deepEqual(byClass(lines[1], 'cs-tag').map((t) => t.className), ['cs-tag cs-tag-overdue', 'cs-tag cs-tag-high-priority']);
    assert.ok(lines[1].className.split(' ').includes('cs-row-overdue'));
    assert.deepEqual(byClass(lines[2], 'cs-tag').map((t) => t.textContent), ['No report']);
    assert.deepEqual(byClass(lines[3], 'cs-tag').map((t) => t.textContent), ['Not known']);
  });
});

test('render shows a measurement value after its title', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, block.toViewModel({ status: 'OK', items: [{ title: 'BP', value: '120/80', date: '2025-01-02' }] }), I18N, {});
    assert.equal(byClass(body, 'cs-row-value')[0].textContent, '120/80');
  });
});

test('render shows NO_ACCESS as text with a decorative icon', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, { state: 'NO_ACCESS', items: [] }, I18N, {});
    assert.equal(body.textContent, I18N.msgNoAccess);
    assert.equal(byClass(body, 'cs-icon')[0].getAttribute('aria-hidden'), 'true');
  });
});

test('a widget box whose widget the server no longer has says it changed, with no rows', () => {
  assert.deepEqual(rows.toViewModel({ status: 'CHANGED', items: [{ title: 'FAKE', value: '74' }] }),
    { state: 'CHANGED', items: [] }, 'rows sent with CHANGED are never shown');
  withDom((block, doc) => {
    const body = doc.createElement('div');
    block.render(body, { state: 'CHANGED', items: [] }, I18N, {});
    assert.equal(body.textContent, I18N.msgChanged);
    assert.equal(byClass(body, 'cs-state-changed').length, 1);
    assert.equal(byClass(body, 'cs-icon-changed')[0].getAttribute('aria-hidden'), 'true');
  });
});

test('render source uses no innerHTML-style sinks (secondary static check)', () => {
  const source = fs.readFileSync(SOURCE_PATH, 'utf8');
  ['innerHTML', 'outerHTML', 'insertAdjacentHTML', 'document.write'].forEach((sink) => {
    assert.ok(!source.includes(sink), `source must not use ${sink}`);
  });
});

test('a row tip lists its labelled details, naming coded values and leaving unknown ones out', () => {
  withDom((r, doc) => {
    const labels = Object.assign({}, I18N, {
      details: { consultant: 'Consultant', consultStatus: 'Status', urgency: 'Urgency', subject: 'Subject' },
      detailCodes: { consultStatus: { 2: 'Specialist called' }, urgency: { 1: 'Urgent' } }
    });
    const vm = r.toViewModel({ status: 'OK', items: [{ title: 'Cardiology - FAKE-Heart, A', date: '2025-01-01', details: [
      { key: 'consultant', value: 'FAKE-Heart, A' }, { key: 'consultStatus', value: '2' }, { key: 'urgency', value: '9' },
      { key: 'unlabelled', value: 'FAKE x' }, { key: 'subject', value: '  ' }, { key: 'subject', value: 7 }, null] }] });
    const body = doc.createElement('div');
    r.render(body, vm, labels, { contextPath: '/carlos' });
    assert.equal(byTag(body, 'li')[0].getAttribute('data-tip'),
      'Cardiology - FAKE-Heart, A\n2025-01-01\nConsultant: FAKE-Heart, A\nStatus: Specialist called');
  });
});

test('details are text: markup in a value stays text in the tip', () => {
  withDom((r, doc) => {
    const vm = r.toViewModel({ status: 'OK', items: [{ title: 'FAKE form', details: [{ key: 'subject', value: '<img src=x>' }] }] });
    const body = doc.createElement('div');
    r.render(body, vm, Object.assign({}, I18N, { details: { subject: 'Subject' } }), {});
    assert.equal(byTag(body, 'li')[0].getAttribute('data-tip'), 'FAKE form\nSubject: <img src=x>');
  });
});

test('a detail that only repeats the row text is left out', () => {
  withDom((r, doc) => {
    const vm = r.toViewModel({ status: 'OK', items: [{ title: 'URINALYSIS', details: [{ key: 'discipline', value: 'URINALYSIS' }] }] });
    const body = doc.createElement('div');
    r.render(body, vm, Object.assign({}, I18N, { details: { discipline: 'Discipline' } }), {});
    assert.equal(byTag(body, 'li')[0].getAttribute('data-tip'), 'URINALYSIS');
  });
});

test('a partial decision support response warns without hiding the alerts that did load', () => {
  withDom((block, doc) => {
    const body = doc.createElement('div');
    const labels = { ...I18N, msgIncomplete: 'Some guidelines could not be evaluated.' };
    const json = { status: 'OK', items: [{ title: 'FAKE warning' }] };
    block.render(body, block.toViewModel({ ...json, incomplete: true }), labels);
    assert.equal(byClass(body, 'cs-state-error')[0].textContent, labels.msgIncomplete);
    assert.equal(byTag(body, 'li')[0].textContent, 'FAKE warning');
    block.render(body, block.toViewModel(json), labels);
    assert.equal(byClass(body, 'cs-state-error').length, 0);
  });
});
