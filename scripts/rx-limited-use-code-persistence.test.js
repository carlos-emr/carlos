/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),{deferNativeLinkSyntaxErrors}=require('./rx-limited-use-code-persistence-playwright-checks');
const hrefs=Array(3).fill('javascript: return void();'),error=()=>({label:'limited-use-rx',text:'Illegal return statement'});
test('LU diagnostic deferral preserves unrelated errors and requires three exact native broken hrefs',()=>{
 const before={label:'other',text:'earlier'},other={label:'limited-use-rx',text:'other problem'},recorder={pageErrors:[before,error(),error(),error(),other]};
 assert.equal(deferNativeLinkSyntaxErrors(recorder,1,hrefs).length,3);assert.deepEqual(recorder.pageErrors,[before,other]);
 for(const links of [hrefs.slice(1),['#',...hrefs.slice(1)]]){const current={pageErrors:[error(),error(),error()]};assert.equal(deferNativeLinkSyntaxErrors(current,0,links).length,0);assert.equal(current.pageErrors.length,3);}
 const current={pageErrors:[error(),error()]};assert.equal(deferNativeLinkSyntaxErrors(current,0,hrefs).length,0);assert.equal(current.pageErrors.length,2);
});

const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const rxDirectory = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx');

for (const page of ['LimitedUseCode.jsp']) {
  test(`${page}: offered LU links cancel navigation and append repeated codes to only their directions`, () => {
    const source = fs.readFileSync(path.join(rxDirectory, page), 'utf8');
    assert.match(source,
      /data-on-click="rx\.addLuCode"\s+data-target-id="\$\{carlos:forHtmlAttribute\(page\.targetId\)\}"\s+data-lu-code="\$\{carlos:forHtmlAttribute\(limitedUseCode\.useId\)\}">\s*<carlos:encode\s+value="\$\{limitedUseCode\.useId\}"\s+context="html"\s*\/>\s*<\/button>/,
      'LU button must htmlAttribute-encode data attributes and html-encode visible code');
    assert.match(source,
      /<td>\s*<carlos:encode\s+value="\$\{limitedUseCode\.description\}"\s+context="html"\s*\/>\s*<\/td>/,
      'LU description text must use html encoding');
    assert.doesNotMatch(
      source.replace(/<carlos:encode\s+value="\$\{limitedUseCode\.description\}"\s+context="html"\s*\/>/g, ''),
      /limitedUseCode\.description/,
      'LU description text must not be rendered unencoded');
    const selected = {value: '1 tab daily '}, control = {value: 'control directions'};
    const elements = {instructions_selected: selected, instructions_control: control};
    const edits = [];
    const handlers = {};
    const carlosPage = { on(type, map) { handlers[type] = map; } };
    const context = vm.createContext({
      carlosPage,
      window: null,
      updateProperty(id) { assert.equal(id, 'instructions_selected'); edits.push(elements[id].value); },
      parseIntr() { assert.fail('An LU code must not recalculate the prescribed dose or quantity'); },
      frm: {special: selected, control},
      document: {getElementById(id) {
        assert.ok(Object.hasOwn(elements, id), 'LU selection must target an existing medication');
        return elements[id];
      }},
    });
    context.window = context;
    const readPage = require('./lib/read-rx-card-page');
    const functionSource = readPage(path.join(rxDirectory, 'SearchDrug3.jsp'), 'utf8')
      .match(/function addLuCode\([^]*?\n\s*\}/)[0];
    const luJs = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/limitedUseCode.js'), 'utf8');
    vm.runInContext(`${functionSource}\n${luJs}`, context);
    const click = event => handlers.click['rx.addLuCode']({dataset: {targetId: 'instructions_selected', luCode: '123'}}, event);
    for (let index = 0; index < 3; index++) {
      const event = {defaultPrevented: false, preventDefault() {this.defaultPrevented = true;}};
      click(event);
      assert.equal(event.defaultPrevented, true, 'LU selection must cancel the link default action');
    }
    assert.equal((selected.value.match(/LU Code: 123/g) || []).length, 3);
    assert.ok(selected.value.startsWith('1 tab daily '));
    assert.equal(control.value, 'control directions');
    assert.equal(edits.length, 3);
    assert.equal(edits.at(-1), selected.value);
    const optIn = require('./lib/read-rx-card-page')(path.join(rxDirectory, '../carlosrx/SearchDrug.jsp'), 'utf8');
    const append = optIn.match(/function addLuCode\([^]*?\n\s*\}/)[0];
    vm.runInContext(append, context);
    context.addLuCode('instructions_selected', '321');
    assert.equal(edits.length, 4);
    assert.equal(edits.at(-1), selected.value);
    assert.ok(selected.value.endsWith(' LU Code: 321'));
  });
}
