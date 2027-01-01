/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/admin/manageCSSStyles.jsp'), 'utf8');
const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/admin/manageCSSStyles.js'), 'utf8');
function makeTarget(extra = {}) {
  const listeners = new Map();
  return {
    value: '',
    style: {},
    selectedIndex: 0,
    options: [{value: '', text: ''}],
    addEventListener(type, fn) {
      if (!listeners.has(type)) listeners.set(type, []);
      listeners.get(type).push(fn);
    },
    dispatch(type, event = {}) {
      for (const fn of listeners.get(type) || []) fn(event);
    },
    ...extra,
  };
}
function setup(colourPicker) {
  const nodes = {};
  for (const id of ['style', 'styleText', 'styleName', 'editStyle', 'example', 'apply-btn',
    'font-size', 'font-style', 'font-variant', 'font-weight', 'text-decoration', 'color', 'background-color']) {
    nodes[id] = makeTarget();
  }
  nodes.colorSwatch = makeTarget({type: 'color', value: '#000000'});
  nodes.backgroundColorSwatch = makeTarget({type: 'color', value: '#ffffff'});
  nodes.manageCssStylesForm = makeTarget({
    dataset: {
      noStyleError: 'admin.manageCodeStyles.noStyleError',
      noStyleNameError: 'admin.manageCodeStyles.noStyleNameError',
      confirmDelete: 'admin.manageCodeStyles.confirmDelete',
    },
  });
  nodes.style.options = [{value:'-1', text:'None'}, {value:'27', text:'Saved', dataset:{style:'color:#123456;background-color:#ffffff'}}];
  const alerts = [];
  const handlers = {change: {}, input: {}, click: {}};
  let startFn;
  const carlosPage = {
    start(name, fn) {
      if (name === 'admin.manageCodeStyles') startFn = fn;
    },
    on(type, map) {
      Object.assign(handlers[type], map);
    },
  };
  const doc = makeTarget({getElementById: id => nodes[id] || null});
  const context = vm.createContext({
    document: doc,
    carlosPage,
    alert: msg => alerts.push(msg),
    confirm: () => true,
  });
  if (colourPicker) context.CarlosColourPicker = colourPicker;
  context.window = context;
  vm.runInContext(source, context);
  assert.equal(typeof startFn, 'function');
  startFn(nodes.manageCssStylesForm);
  const api = {
    checkfields() {
      let prevented = false;
      handlers.click['admin.manageCodeStyles.save'](
        {form: nodes.manageCssStylesForm},
        {preventDefault() { prevented = true; }},
      );
      return !prevented;
    },
    deleteStyle() {
      let prevented = false;
      handlers.click['admin.manageCodeStyles.delete'](
        {form: nodes.manageCssStylesForm},
        {preventDefault() { prevented = true; }},
      );
      return !prevented;
    },
    edit() {
      handlers.click['admin.manageCodeStyles.edit']({}, {preventDefault() {}});
    },
    reinit() {
      handlers.click['admin.manageCodeStyles.clear']({}, {preventDefault() {}});
    },
    checkColours() {
      handlers.change['admin.manageCodeStyles.checkColours']();
    },
    addStyle(id, option) {
      handlers.change['admin.manageCodeStyles.addStyle']({id, selectedIndex: 0, options: [option]});
    },
  };
  return {nodes, context: Object.assign(context, api), alerts};
}
test('Save preserves a manually entered colour when its picker is empty', () => {
  const {nodes, context} = setup();
  nodes.styleName.value = 'Manual';
  nodes.styleText.value = 'color:#123456;text-decoration:underline;';
  assert.equal(context.checkfields(), true);
  assert.equal(nodes.styleText.value, 'color:#123456;text-decoration:underline;');
});
test('Save and Delete each send the form to an address of their own', () => {
  assert.match(jsp, /<form id="manageCssStylesForm" action="[^"]*\/admin\/manageCSSStylesSave"\s+method="post"/);
  assert.match(jsp, /data-on-click="admin\.manageCodeStyles\.delete"\s+formaction="[^"]*\/admin\/manageCSSStylesDelete"/);
});
test('Delete asks first, and only for a style that is chosen', () => {
  const {nodes, context} = setup();
  let answer = true;
  const questions = [];
  context.confirm = question => { questions.push(question); return answer; };
  assert.equal(context.deleteStyle(), false);
  nodes.style.selectedIndex = 1;
  assert.equal(context.deleteStyle(), true);
  answer = false;
  assert.equal(context.deleteStyle(), false);
  assert.deepEqual(questions, ['admin.manageCodeStyles.confirmDelete', 'admin.manageCodeStyles.confirmDelete']);
});
test('editing a style reads its last declaration without a trailing semicolon', () => {
  const {nodes, context} = setup();
  nodes.style.selectedIndex = 1;
  context.edit();
  assert.equal(nodes.color.value, '#123456');
  assert.equal(nodes['background-color'].value, '#ffffff');
});
test('loading a saved style does not let the next picker poll overwrite a manual edit', () => {
  const {nodes, context} = setup();
  nodes.style.selectedIndex = 1;
  context.edit();
  nodes.styleText.value = 'color:#abcdef;';
  context.checkColours();
  assert.equal(nodes.styleText.value, 'color:#abcdef;');
});
test('changing text colour preserves the complete background colour declaration', () => {
  const {nodes, context} = setup();
  nodes.styleText.value = 'background-color:#ffffff; color:#123456';
  context.addStyle('color', {value:'#abcdef'});
  assert.equal(nodes.styleText.value, 'background-color:#ffffff;color:#abcdef;');
});

test('Save incorporates a popup picker change without an onchange event', () => {
  const {nodes, context} = setup();
  nodes.styleName.value = 'Popup';
  nodes.color.value = '#abcdef';
  assert.equal(context.checkfields(), true);
  assert.equal(nodes.styleText.value, 'color:#abcdef;');
});
test('clearing a picker explicitly removes only its declaration', () => {
  const {nodes, context} = setup();
  nodes.style.selectedIndex = 1;
  context.edit();
  nodes.color.value = '';
  context.checkColours();
  assert.equal(nodes.styleText.value, 'background-color:#ffffff;');
});

test('native colour swatches sync with text inputs and replace Tigra picker.js', () => {
  assert.doesNotMatch(jsp, /\/picker\.js|TCP\.popup/);
  assert.match(jsp, /id="colorSwatch"\s+type="color"/);
  assert.match(jsp, /id="backgroundColorSwatch"\s+type="color"/);
  const colourPicker = require('../src/main/webapp/share/javascript/carlos-colour-picker.js');
  const {nodes, context} = setup(colourPicker);
  nodes.colorSwatch.value = '#1248ab';
  nodes.colorSwatch.dispatch('input');
  assert.equal(nodes.color.value, '#1248AB');
  assert.equal(nodes.styleText.value, 'color:#1248AB;');
  assert.equal(nodes.colorSwatch.value, '#1248ab');
  nodes.style.selectedIndex = 1;
  context.edit();
  assert.equal(nodes.colorSwatch.value, '#123456');
  assert.equal(nodes.backgroundColorSwatch.value, '#ffffff');
  context.reinit();
  assert.equal(nodes.color.value, '');
  assert.equal(nodes.colorSwatch.value, '#000000');
  assert.equal(nodes.backgroundColorSwatch.value, '#ffffff');
});

test('manageCSSStyles binds native swatches through CarlosColourPicker so selecting fallback #000000 commits on close', () => {
  const colourPicker = require('../src/main/webapp/share/javascript/carlos-colour-picker.js');
  const {nodes} = setup(colourPicker);

  assert.equal(nodes.color.value, '');
  nodes.colorSwatch.dispatch('click');
  nodes.colorSwatch.dispatch('blur');
  assert.equal(nodes.color.value, '#000000');
  assert.equal(nodes.styleText.value, 'color:#000000;');
});
