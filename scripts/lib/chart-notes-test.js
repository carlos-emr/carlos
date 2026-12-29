/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../../src/main/webapp/js/chartNotes.js'), 'utf8');

// Install the real listeners on a small event target, preserving the editor globals.
function install(context) {
  const listeners = {};
  const doc = context.document ??= {};
  doc.forms ??= {};
  const previous = doc.addEventListener;
  doc.addEventListener = (type, handler) => { listeners[type] = handler; };
  vm.runInContext(source, context);
  doc.addEventListener = previous;
  const click = (noteAction, properties = {}) => {
    const control = {dataset: {noteAction}, matches: () => true, ...properties};
    return listeners.click({target: {closest: () => control}, preventDefault() {}, stopPropagation() {}});
  };
  click.change = markup => listeners.change({target: {matches: selector =>
    selector.split(', ').some(attr => markup.includes(attr.slice(1, -1)))}});
  return click;
}

function loadBatch(context, offset, maxId) {
  context.window = context;
  install(context);
  // An appended print batch has no compact-save issue marker in the document.
  context.document.querySelector ??= () => null;
  const marker = {dataset: {offset, maxId, size: '0'}, remove() {}, querySelectorAll: () => []};
  context.initializeNoteBatch({querySelector: () => marker});
}

module.exports = {install, loadBatch};
