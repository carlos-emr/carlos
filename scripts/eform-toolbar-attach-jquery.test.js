/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Which jQuery the eForm toolbar's Attach button opens its dialog with, run from the shipped source.
 *
 * The eForm pages load jQuery with jQuery UI, then the form's own scripts, then the toolbar. A form
 * that loads its own jQuery (the OSCAR 19 Rourke Baby Record loads ../js/jquery-1.9.1.min.js, served
 * as the legacy jQuery+compat bundle) replaces window.jQuery with a copy that has no .dialog(), and
 * jQuery.noConflict() gives back only $. eform_page_jquery.js keeps CARLOS's copy before the form
 * runs; the toolbar must open the picker with that copy, and must not disable itself when it cannot.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const toolbarDir = path.join(__dirname, '../src/main/webapp/eform/eformFloatingToolbar');
const toolbar = fs.readFileSync(path.join(toolbarDir, 'eform_floating_toolbar.js'), 'utf8');
const capture = fs.readFileSync(path.join(toolbarDir, 'eform_page_jquery.js'), 'utf8');

function slice(from, to) {
  const start = toolbar.indexOf(from);
  const end = toolbar.indexOf(to, start);
  assert.ok(start >= 0 && end > start, `toolbar source no longer holds ${from}`);
  return toolbar.slice(start, end);
}

const attachCode = slice('function eformToolbarJQuery()',
  '/** Preserve the lab source when transferring a picker selection to the saved form. */');

/**
 * A stand-in for one jQuery copy: records what each wrapped selection is asked to do. withUi gives
 * it jQuery UI's .dialog().
 */
function fakeJQuery(label, withUi) {
  const log = [];
  const handlers = [];
  const dialogs = [];
  const fn = {
    on(event, selector, handler) { handlers.push({ event, selector, handler }); return this; },
    data(key, value) { if (value !== undefined) { this.stored = value; return this; } return this.stored; },
    off() { return this; },
    attr() { return 'Attach documents'; },
    load(url) { log.push(['load', this.selector, url]); return this; },
    find() { return Object.assign(Object.create(fn), { length: 0, each() { return this; } }); },
    get length() { return 0; },
  };
  if (withUi) {
    fn.dialog = function (options) { log.push(['dialog', this.selector, options.title]); dialogs.push(options); return this; };
  }
  function jq(selector) {
    return Object.assign(Object.create(fn), { selector });
  }
  jq.fn = fn;
  jq.label = label;
  jq.log = log;
  jq.handlers = handlers;
  jq.dialogs = dialogs;
  return jq;
}

/** A page whose toolbar script has run with the given saved and global jQuery copies. */
function page({ saved, global }) {
  const errors = [];
  const toolbarElement = { classList: { added: [], add(name) { this.added.push(name); } } };
  const values = { demographicNo: '1', fdid: '2', context: '/carlos' };
  const window = { jQuery: global };
  if (saved) window.__carlosEformJQuery = saved;
  const context = vm.createContext({
    window,
    jQuery: global,
    document: {
      getElementById(id) { return id === 'eform_floating_toolbar' ? toolbarElement : { value: values[id] }; },
      body: { appendChild() {} },
      createElement() { return {}; },
      createTextNode(text) { return text; },
    },
    eformDialogHost: () => ({}),
    showError: message => errors.push(message),
  });
  vm.runInContext(attachCode, context);
  const registered = (saved || global).handlers.find(h => h.selector === '*[data-poload]');
  return {
    errors,
    toolbarElement,
    window,
    click() {
      assert.ok(registered, 'the Attach click handler was registered');
      registered.handler.call({ id: 'attachButton' });
    },
  };
}

test('Attach opens the picker with the saved jQuery when the form replaced window.jQuery', () => {
  const carlos = fakeJQuery('carlos', true);
  const formCopy = fakeJQuery('form', false);
  const p = page({ saved: carlos, global: formCopy });

  assert.equal(formCopy.handlers.length, 0, 'the handler is not bound through the form\'s copy');
  p.click();

  assert.deepEqual(carlos.log.map(entry => entry.slice(0, 2)),
    [['load', '#attachDocumentDisplay'], ['dialog', '#attachDocumentDisplay']]);
  assert.deepEqual(formCopy.log, []);
  assert.deepEqual(p.errors, []);
});

test('a page without a saved copy still opens the picker with window.jQuery', () => {
  const carlos = fakeJQuery('carlos', true);
  const p = page({ saved: null, global: carlos });

  p.click();

  assert.deepEqual(carlos.log.map(entry => entry[0]), ['load', 'dialog']);
});

test('without jQuery UI the toolbar says so, loads nothing and stays enabled', () => {
  const formCopy = fakeJQuery('form', false);
  const p = page({ saved: null, global: formCopy });

  p.click();

  assert.deepEqual(formCopy.log, []);
  assert.equal(p.errors.length, 1);
  assert.match(p.errors[0], /attachment picker could not be opened/);
  assert.deepEqual(p.toolbarElement.classList.added, []);
});

test('closing the picker cancels a preview still loading when the form replaced window.jQuery', () => {
  // The picker fragment's own dialogclose cleanup is bound through window.jQuery, here the form's
  // copy, so the events of a dialog opened through the saved copy never reach it.
  const carlos = fakeJQuery('carlos', true);
  const formCopy = fakeJQuery('form', false);
  const p = page({ saved: carlos, global: formCopy });
  const cancelled = [];
  p.window.cancelAttachmentPreview = () => cancelled.push('cancelled');

  p.click();
  assert.equal(carlos.dialogs.length, 1);
  carlos.dialogs[0].close.call({});

  assert.deepEqual(cancelled, ['cancelled']);
});

test('closing the picker before its fragment defined the preview cleanup does nothing', () => {
  const carlos = fakeJQuery('carlos', true);
  const p = page({ saved: null, global: carlos });

  p.click();

  assert.doesNotThrow(() => carlos.dialogs[0].close.call({}));
});

test('eform_page_jquery.js keeps the first jQuery and nothing the form runs later replaces it', () => {
  const carlos = fakeJQuery('carlos', true);
  const formCopy = fakeJQuery('form', false);
  const window = { jQuery: carlos };
  window.window = window;
  const context = vm.createContext(window);

  vm.runInContext(capture, context);
  assert.equal(window.__carlosEformJQuery, carlos);

  // The form loads its own jQuery, assigns the name itself, and the capture script runs again.
  window.jQuery = formCopy;
  vm.runInContext('window.__carlosEformJQuery = jQuery;', context);
  vm.runInContext(capture, context);

  assert.equal(window.__carlosEformJQuery, carlos);
});

test('eform_page_jquery.js leaves the name unset on a page without jQuery', () => {
  const window = {};
  window.window = window;
  vm.runInContext(capture, vm.createContext(window));
  assert.equal('__carlosEformJQuery' in window, false);
});

test('letter paperclip ignores delegate order but blocks changed or repeated attachments', () => {
  const inputs = [
    { name: 'labNo', value: 'HL7:7' },
    { name: 'labNo', value: 'MDS:7' },
    { name: 'docNo', value: '7' },
    // Distinct pairs can have the same comma-joined representation.
    { name: 'custom', value: 'a,b' },
    { name: 'custom,a', value: 'b' },
  ];
  const fields = {
    tdAttachedDocs: {}, demographicNo: { value: '1' }, fdid: { value: '2' },
    context: { value: '/carlos' }, error: { value: 'false' },
    attachDocumentList: { querySelectorAll: () => inputs },
  };
  const opened = [];
  const alerts = [];
  const window = { popupEformUpload() {}, fetchAttached() {}, open: url => opened.push(url) };
  const context = vm.createContext({
    window, alert: message => alerts.push(message),
    document: { getElementById: id => fields[id], querySelector: () => null },
    fetch: async () => ({ ok: true, text: async () => '' }),
    DOMPurify: { sanitize: html => html },
  });
  vm.runInContext(slice('function installLetterAttachments()', 'function addEFormAttachments()'), context);
  context.installLetterAttachments();

  inputs.reverse();
  window.popupEformUpload();
  assert.deepEqual(opened, ['/carlos/eform/attachEform?demo=1&requestId=2']);
  assert.deepEqual(alerts, []);

  inputs.push({ name: 'docNo', value: '7' });
  window.popupEformUpload();
  inputs.pop();
  inputs.find(input => input.value === 'HL7:7').value = 'MDS:7';
  window.popupEformUpload();
  assert.equal(opened.length, 1);
  assert.equal(alerts.length, 2);
  for (const message of alerts) assert.match(message, /Save your toolbar attachment changes/);
});
