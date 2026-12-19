/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const SOURCE = fs.readFileSync(
  path.join(__dirname, '..', '..', '..', 'src', 'main', 'webapp', 'share', 'javascript', 'oscarMDSIndex.js'),
  'utf8'
);

function createMockElement(tag) {
  const el = {
    tagName: String(tag).toUpperCase(),
    children: [],
    style: {},
    parentElement: null,
    appendChild(child) {
      child.parentElement = this;
      this.children.push(child);
      return child;
    },
    remove() {
      if (this.parentElement) {
        this.parentElement.children = this.parentElement.children.filter(c => c !== this);
        this.parentElement = null;
      }
    }
  };
  return el;
}

function loadContext(overrides = {}) {
  const nodes = new Map();
  const base = {
    console,
    URLSearchParams,
    document: {
      getElementById: id => nodes.get(id) || null,
      createElement: createMockElement,
      createTextNode: text => ({ nodeType: 3, textContent: String(text) }),
    },
    window: {
      CarlosDocumentMetadata: { unlink() {} },
      getComputedStyle: el => ({ display: (el && el.style && el.style.display) || 'table' }),
    },
    location: {
      search: '?method=prepareForIndexPage&providerNo=999998',
      reloaded: false,
      reload() { this.reloaded = true; },
    },
    ...overrides,
  };
  const context = vm.createContext(base);
  vm.runInContext(SOURCE, context, { filename: 'oscarMDSIndex.js' });
  return { context, nodes };
}

test('declares exactly the 9 CATEGORY constants and does not declare CATEGORY_HRM', () => {
  const { context } = loadContext();
  assert.equal(context.CATEGORY_ALL, 1);
  assert.equal(context.CATEGORY_DOCUMENTS, 2);
  assert.equal(context.CATEGORY_HL7, 3);
  assert.equal(context.CATEGORY_NORMAL, 4);
  assert.equal(context.CATEGORY_ABNORMAL, 5);
  assert.equal(context.CATEGORY_PATIENT, 6);
  assert.equal(context.CATEGORY_PATIENT_SUB, 7);
  assert.equal(context.CATEGORY_TYPE_DOC, 'DOC');
  assert.equal(context.CATEGORY_TYPE_HL7, 'HL7');
  assert.equal(typeof context.CATEGORY_HRM, 'undefined');
});

test('re_bold applies bold weight safely when target element exists', () => {
  const { context, nodes } = loadContext();
  const el = createMockElement('a');
  nodes.set('totalAll', el);
  context.re_bold('totalAll');
  assert.equal(el.style.fontWeight, 'bold');
  assert.doesNotThrow(() => context.re_bold('missingId'));
});

test('updateGlobalDataAndSideNav trims whitespace, removes unassigned id, and assigns patient', () => {
  const { context } = loadContext({
    patientDocs: { '-1': ['42', '43'], '10': ['9'] },
  });
  const ok = context.updateGlobalDataAndSideNav(' 42 ', '10');
  assert.equal(ok, true);
  assert.deepEqual(Array.from(context.patientDocs['-1']), ['43']);
  assert.deepEqual(Array.from(context.patientDocs['10']), ['9', '42']);
});

test('addDocToList builds safe DOM nodes without innerHTML and wires removeProv', () => {
  const removed = [];
  const { context, nodes } = loadContext({
    removeProv(anchor) {
      removed.push(anchor);
      anchor.parentElement.remove();
    },
  });
  const container = createMockElement('div');
  nodes.set('providerList77', container);

  context.addDocToList('999998', '<script>FAKE</script>', '77');
  assert.equal(container.children.length, 1);
  const entry = container.children[0];
  assert.equal(entry.tagName, 'DIV');
  assert.equal(entry.children[0].nodeType, 3);
  assert.equal(entry.children[0].textContent, '<script>FAKE</script>');
  assert.equal(entry.children[1].tagName, 'INPUT');
  assert.equal(entry.children[1].type, 'hidden');
  assert.equal(entry.children[1].name, 'flagproviders');
  assert.equal(entry.children[1].value, '999998');
  const anchor = entry.children[3];
  assert.equal(anchor.tagName, 'A');
  anchor.onclick({ preventDefault() {} });
  assert.equal(removed.length, 1);
  assert.equal(container.children.length, 0);
});

test('removeLink delegates to CarlosDocumentMetadata.unlink with updateDocLabData callback', () => {
  const calls = [];
  let updated = null;
  const { context } = loadContext({
    window: {
      CarlosDocumentMetadata: {
        unlink(docType, docId, providerNo, el, onSuccess) {
          calls.push([docType, docId, providerNo, el]);
          onSuccess();
          return 'unlinked';
        },
      },
    },
  });
  context.updateDocLabData = id => { updated = id; };
  const result = context.removeLink('DOC', '55', '999998', { tag: 'A' });
  assert.equal(result, 'unlinked');
  assert.equal(calls.length, 1);
  assert.deepEqual(calls[0].slice(0, 3), ['DOC', '55', '999998']);
  assert.equal(updated, '55');
});

test('replaceQueryString updates existing parameter or appends absent parameter safely', () => {
  const { context } = loadContext();
  assert.equal(
    context.replaceQueryString('?view=all&page=1', 'view', 'documents'),
    '?view=documents&page=1'
  );
  assert.equal(
    context.replaceQueryString('?method=prepareForIndexPage&page=1', 'page', '2'),
    '?method=prepareForIndexPage&page=2'
  );
  assert.equal(
    context.replaceQueryString('?method=prepareForIndexPage', 'inPreview', '1'),
    '?method=prepareForIndexPage&inPreview=1'
  );
  assert.equal(
    context.replaceQueryString('?q=old', 'q', '$1$&'),
    '?q=$1$&'
  );
});

test('reloadChangeView dispatches all 7 categories and bolds matching sidebar item', () => {
  const { context, nodes } = loadContext();
  const events = [];
  context.resetCurrentFirstDocLab = () => events.push('reset');
  context.showAllDocLabs = () => events.push('all');
  context.showCategory = cat => events.push('cat:' + cat);
  context.showAb_Normal = mode => events.push('abn:' + mode);
  context.showThisPatientDocs = pat => events.push('pat:' + pat);
  context.showSubType = (pat, type) => events.push('sub:' + pat + ':' + type);
  context.showhideSubCat = (dir, pat) => events.push('toggle:' + dir + ':' + pat);
  context.un_bold = el => events.push('bold:' + (el && el.id));

  for (const id of ['totalAll', 'totalDocs', 'totalHL7s', 'totalNormals', 'totalAbnormals', 'patient9all', 'patient9docs', 'patient9hl7s']) {
    const el = createMockElement('a');
    el.id = id;
    nodes.set(id, el);
  }

  context.selected_category = context.CATEGORY_ALL;
  context.reloadChangeView();
  context.selected_category = context.CATEGORY_DOCUMENTS;
  context.reloadChangeView();
  context.selected_category = context.CATEGORY_HL7;
  context.reloadChangeView();
  context.selected_category = context.CATEGORY_NORMAL;
  context.reloadChangeView();
  context.selected_category = context.CATEGORY_ABNORMAL;
  context.reloadChangeView();
  context.selected_category = context.CATEGORY_PATIENT;
  context.selected_category_patient = '9';
  context.reloadChangeView();
  context.selected_category = context.CATEGORY_PATIENT_SUB;
  context.selected_category_type = context.CATEGORY_TYPE_DOC;
  context.reloadChangeView();
  context.selected_category_type = context.CATEGORY_TYPE_HL7;
  context.reloadChangeView();

  assert.deepEqual(events, [
    'reset', 'all', 'bold:totalAll',
    'reset', 'cat:DOC', 'bold:totalDocs',
    'reset', 'cat:HL7', 'bold:totalHL7s',
    'reset', 'abn:normal', 'bold:totalNormals',
    'reset', 'abn:abnormal', 'bold:totalAbnormals',
    'reset', 'pat:9', 'bold:patient9all',
    'reset', 'sub:9:DOC', 'toggle:plus:9', 'bold:patient9docs',
    'reset', 'sub:9:HL7', 'toggle:plus:9', 'bold:patient9hl7s',
  ]);
});

test('inSummaryView and refreshView reload in summary view or update preview search params', () => {
  const { context, nodes } = loadContext();
  const summaryEl = createMockElement('table');
  summaryEl.style.display = 'table';
  nodes.set('summaryView', summaryEl);

  assert.equal(context.inSummaryView(), true);
  context.refreshView();
  assert.equal(context.location.reloaded, true);

  context.location.reloaded = false;
  summaryEl.style.display = 'none';
  assert.equal(context.inSummaryView(), false);
  context.selected_category = context.CATEGORY_PATIENT_SUB;
  context.selected_category_patient = '42';
  context.selected_category_type = context.CATEGORY_TYPE_DOC;
  context.refreshView();
  assert.equal(context.location.reloaded, false);
  assert.match(context.location.search, /selectedCategory=7/);
  assert.match(context.location.search, /selectedCategoryPatient=42/);
  assert.match(context.location.search, /selectedCategoryType=DOC/);
  assert.match(context.location.search, /inPreview=1/);
});
