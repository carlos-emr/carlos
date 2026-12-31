/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/admin/manageCSSStyles.jsp'), 'utf8');
// nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- Executes only the inline handler from this fixed, checked-in JSP fixture; no user-supplied HTML is accepted or rendered.
const source = jsp.match(/<script type="text\/javascript">([\s\S]*?)<\/script\s*>/i)[1]
  .replace(/<fmt:message key="([^"]+)"\s*\/>/g, '$1');
function setup() {
  const nodes = {};
  for (const id of ['style', 'styleText', 'styleName', 'editStyle', 'example', 'apply-btn',
    'font-size', 'font-style', 'font-variant', 'font-weight', 'text-decoration', 'color', 'background-color']) {
    nodes[id] = {value:'', style:{}, selectedIndex:0, options:[{value:'', text:''}]};
  }
  nodes.style.options = [{value:'-1', text:'None'}, {value:'27', text:'Saved', dataset:{style:'color:#123456;background-color:#ffffff'}}];
  const alerts = [];
  const context = vm.createContext({document:{getElementById:id => nodes[id] || null}, alert:msg => alerts.push(msg), setInterval() {}});
  vm.runInContext(source, context);
  context.init();
  return {nodes, context, alerts};
}
test('Save preserves a manually entered colour when its picker is empty', () => {
  const {nodes, context} = setup();
  nodes.styleName.value = 'Manual';
  nodes.styleText.value = 'color:#123456;text-decoration:underline;';
  assert.equal(context.checkfields(), true);
  assert.equal(nodes.styleText.value, 'color:#123456;text-decoration:underline;');
});
test('Save and Delete each send the form to an address of their own', () => {
  assert.match(jsp, /<form action="[^"]*\/admin\/manageCSSStylesSave" method="post"/);
  assert.match(jsp, /onclick="return deleteStyle\(\);"\s+formaction="[^"]*\/admin\/manageCSSStylesDelete"/);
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
  const {nodes, context} = setup();
  nodes.colorSwatch = {value:'#000000'};
  nodes.backgroundColorSwatch = {value:'#ffffff'};
  context.pickColour('color', '#1248ab');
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
  const makeTarget = (extra = {}) => {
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
  };
  const nodes = {};
  for (const id of ['style', 'styleText', 'styleName', 'editStyle', 'example', 'apply-btn',
    'font-size', 'font-style', 'font-variant', 'font-weight', 'text-decoration', 'color', 'background-color']) {
    nodes[id] = makeTarget();
  }
  nodes.colorSwatch = makeTarget({type: 'color', value: '#000000'});
  nodes.backgroundColorSwatch = makeTarget({type: 'color', value: '#ffffff'});
  const doc = makeTarget({getElementById: id => nodes[id] || null});
  const context = vm.createContext({document: doc, CarlosColourPicker: colourPicker, alert() {}});
  vm.runInContext(source, context);
  doc.dispatch('DOMContentLoaded');

  assert.equal(nodes.color.value, '');
  nodes.colorSwatch.dispatch('click');
  nodes.colorSwatch.dispatch('blur');
  assert.equal(nodes.color.value, '#000000');
  assert.equal(nodes.styleText.value, 'color:#000000;');
});
