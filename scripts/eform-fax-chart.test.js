/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const read = name => fs.readFileSync(path.join(__dirname, '../src/main/webapp', name), 'utf8');
const chart = read('js/newCaseManagementView.js');
const cover = read('WEB-INF/jsp/fax/CoverPage.jsp');
const callback = cover.split('id="eformFaxReceipt"')[1].split('<script>')[1].split('</script>')[0];

function fixture() {
  const receipt = {hidden: false, dataset: {job: '51', patient: '42', provider: '999998',
    text: 'eForm fax queued 2026-08-15 08:00:00 Z — Referral — to Clinic (16045550101), Lab (16045550102)'}};
  const fields = {noteId: {value: '13'}, elements: {demographicNo: {value: '42'},
    appointmentNo: {value: '5'}, encounterDraftEditor: {value: 'page-1'}}};
  const input = [];
  const editor = {value: 'Clinical history', parentNode: {id: 'n13'}, dispatchEvent: e => input.push(e.type)};
  const nodes = {caseNote_note13: editor, signed13: {value: 'false'}};
  const document = {getElementById: id => nodes[id], forms: {caseManagementEntryForm: fields}};
  const context = {document, $: document.getElementById, Event, caseNote: 'caseNote_note13', ctx: '/carlos',
    chartContext: 'visit', providerNo: '999998', demographicNo: 42, lostNoteLock: false, departingNote: null,
    noteLockIsSettling: () => false, noteSwitchSavePending: false, adjustCaseNote() {}, setCaretPosition() {}};
  function section(start, end) {
    const a = chart.indexOf(start);
    const b = chart.indexOf(end, a);
    assert.ok(a >= 0 && b > a);
    return chart.slice(a, b);
  }
  vm.runInNewContext([
    section('var eformFaxTargets', 'function urlencode'),
    section('function heldNoteReference()', 'function renewNoteLock'),
    section('function editorNoteId()', 'function editorOpenOn'),
    section('var noteSignPreflightPending', 'function writeToEncounterNote')
  ].join('\n'), context);
  const source = {opener: context, location: {pathname: '/carlos/fax/faxAction'},
    document: {getElementById: id => id === 'eformFaxReceipt' ? receipt : null}};
  function confirm() {
    receipt.hidden = false;
    vm.runInNewContext(callback, {window: source, document: source.document});
    return receipt.hidden;
  }
  return {source, receipt, context, editor, fields, nodes, input, confirm};
}

test('a queued fax appends once, preserves edits and distinguishes a new submission', () => {
  const f = fixture();
  f.context.registerEformFaxWindow(f.source);
  f.editor.value += ' entered while previewing';
  assert.equal(f.input.length, 0);
  assert.ok(f.confirm());
  assert.ok(f.confirm());
  assert.equal(f.editor.value, 'Clinical history entered while previewing\n' + f.receipt.dataset.text);
  assert.deepEqual(f.input, ['input']);
  f.receipt.dataset.job = '53';
  assert.ok(f.confirm());
  assert.equal(f.input.length, 2);
});

test('a nested eForm inherits only the chooser’s original editor', () => {
  const f = fixture();
  const chooser = {opener: f.context};
  f.source.opener = chooser;
  f.context.registerEformFaxWindow(chooser);
  f.context.registerEformFaxWindow(f.source, chooser);
  assert.ok(f.confirm());
  f.fields.noteId.value = '14';
  f.context.registerEformFaxWindow(f.source, chooser);
  assert.equal(f.confirm(), false);
});

test('leave a manual receipt when the original editable encounter cannot be proven', () => {
  for (const change of [
    f => { f.fields.elements.demographicNo.value = '43'; }, f => { f.fields.elements.appointmentNo.value = '6'; },
    f => { f.context.demographicNo = 43; }, f => { f.receipt.dataset.patient = '43'; },
    f => { f.receipt.dataset.provider = '999999'; }, f => { f.fields.noteId.value = '14'; },
    f => { f.nodes.signed13.value = 'true'; }, f => { f.context.lostNoteLock = true; },
    f => { f.editor.disabled = true; }, f => { f.editor.readOnly = true; },
    f => { f.nodes.caseNote_note13 = {...f.editor}; }, f => { f.fields.elements.encounterDraftEditor.value = 'page-2'; },
    f => { f.context.noteSignPreflightPending = true; }, f => { f.context.noteSwitchSavePending = true; },
    f => { f.context.departingNote = {}; }, f => { f.source.opener = null; }, f => { f.source.location.pathname = '/carlos/eform/efmformadd_data'; },
    f => { f.source.document.getElementById = () => null; }, f => { f.context.chartContext = 'another'; }
  ]) {
    const f = fixture();
    f.context.registerEformFaxWindow(f.source);
    change(f);
    assert.equal(f.confirm(), false, String(change));
    assert.equal(f.editor.value, 'Clinical history');
    assert.deepEqual(f.input, []);
    assert.equal(f.context.heldNoteInsertions.length, 0);
  }
});

const {launchTestChromium} = require('./lib/test-chromium');
const {openChart, firstNotes, chartNotesPanel, PATIENT} = require('./lib/echart-notes-page');

test('built-in Fax and toolbar Save and Fax reach the original chart only after queue confirmation', async t => {
  const browser = await launchTestChromium();
  t.after(() => browser.close());
  const {page, errors} = await openChart(browser, {
    notes: () => ({body: firstNotes({text: 'FAKE history'})}),
    entry: params => ({body: params.get('ajaxview') ? chartNotesPanel() : ''}),
  });
  const editor = page.locator('#caseNote_note0');
  await editor.waitFor();
  // These values are normally supplied by the layout and by the JSP's page UUID.
  await page.evaluate(patient => {
    window.ctx = '';
    window.demographicNo = patient;
    window.providerNo = '999998';
    document.forms.caseManagementEntryForm.elements.demographicNo.value = patient;
    document.forms.caseManagementEntryForm.elements.encounterDraftEditor.value = 'fake-editor';
  }, PATIENT);
  const toolbar = read('eform/eformFloatingToolbar/eform_floating_toolbar.js');
  const actions = ['remoteFax', 'checkEFormPhoneInputs', 'editorStillLoading', 'selectedEformFaxRecipient',
    'clearWorkflowFlags', 'setHiddenFormInput'].map(name => {
      const start = toolbar.indexOf('function ' + name + '(');
      assert.ok(start >= 0);
      return toolbar.slice(start, toolbar.indexOf('\n}', start) + 2);
    }).join('\n');
  const text = 'eForm fax queued 2026-08-15 08:00:00 Z — FAKE referral — to Clinic (16045550101)';
  let id = 50;
  await page.context().route('**/eform/efmformadd_data*', route => route.fulfill({
    contentType: 'text/html', body: `<form action="/preview" method="post"><input id="otherFaxInput" value="6045550101">
      <button type="button" onclick="submitFaxButtonAjax()">Fax</button>
      <button type="button" onclick="remoteFax()">Save and Fax</button></form>
      <script>${read('library/eforms/faxControl.js')}</script>
      <script>${actions}
      function remoteSave() { document.forms[0].requestSubmit(); }</script>`,
  }));
  await page.context().route('**/preview', route => {
    const data = new URLSearchParams(route.request().postData());
    assert.equal(data.get('faxEForm'), 'true');
    assert.equal(data.get('recipientFaxNumber'), '6045550101');
    return route.fulfill({contentType: 'text/html', body: '<form action="/fax/faxAction" method="post"><button>Queue</button></form>'});
  });
  await page.context().route('**/fax/faxAction', route => route.fulfill({
    contentType: 'text/html; charset=utf-8', body: `<div id="eformFaxReceipt" data-job="${++id}"
      data-provider="999998" data-patient="${PATIENT}" data-text="${text}">Manual entry needed</div>
      <script>${callback}</script>`,
  }));
  await editor.fill('FAKE history');
  let expected = 'FAKE history';
  for (const button of ['Fax', 'Save and Fax', 'Fax']) {
    const popup = page.waitForEvent('popup', {timeout: 30000});
    await page.evaluate(() => window.popupPage(700, 800, 'fakeForm', '/eform/efmformadd_data?fid=1'));
    const form = await popup;
    form.on('pageerror', error => errors.push(error.message));
    await form.getByRole('button', {name: button, exact: true}).click();
    const queue = form.getByRole('button', {name: 'Queue'});
    await queue.waitFor();
    assert.equal(await editor.inputValue(), expected);
    if (id === 52) await page.locator('#signed0').evaluate(field => { field.value = 'true'; });
    await queue.click();
    await form.locator('#eformFaxReceipt').waitFor({state: 'attached'});
    if (id <= 52) expected += '\n' + text;
    assert.equal(await form.locator('#eformFaxReceipt').isVisible(), id > 52);
    assert.equal(await editor.inputValue(), expected);
    await form.close();
  }
  assert.deepEqual(errors, []);
});
