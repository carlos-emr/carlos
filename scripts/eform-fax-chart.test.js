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
  const fields = {noteId: {value: '13'}, elements: {encounterDraftEditor: {value: 'page-1'}}};
  const input = [];
  const editor = {value: 'Clinical history', parentNode: {id: 'n13'}, dispatchEvent: e => input.push(e.type)};
  const nodes = {caseNote_note13: editor, signed13: {value: 'false'}};
  const document = {getElementById: id => nodes[id], forms: {caseManagementEntryForm: fields}};
  const context = {document, $: document.getElementById, Event, caseNote: 'caseNote_note13', ctx: '/carlos',
    chartContext: 'visit', providerNo: '999998', demographicNo: 42, lostNoteLock: false,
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
    f => { f.context.demographicNo = 43; }, f => { f.receipt.dataset.patient = '43'; },
    f => { f.receipt.dataset.provider = '999999'; }, f => { f.fields.noteId.value = '14'; },
    f => { f.nodes.signed13.value = 'true'; }, f => { f.context.lostNoteLock = true; },
    f => { f.editor.disabled = true; }, f => { f.editor.readOnly = true; },
    f => { f.nodes.caseNote_note13 = {...f.editor}; }, f => { f.fields.elements.encounterDraftEditor.value = 'page-2'; },
    f => { f.context.noteSignPreflightPending = true; }, f => { f.context.noteSwitchSavePending = true; },
    f => { f.source.opener = null; }, f => { f.source.location.pathname = '/carlos/eform/efmformadd_data'; },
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
