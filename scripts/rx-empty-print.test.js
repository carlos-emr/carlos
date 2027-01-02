/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp'), 'utf8');
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/viewScript.js'), 'utf8');
const start = js.indexOf('function printIframe(');
const end = js.indexOf('function printPaste2Parent(', start);
assert(start >= 0 && end > start);
const printSource = js.slice(start, end);

for (const scenario of ['uninitialized', 'empty', 'missing-frame', 'ready', 'legacy-browser']) {
  test(`ordinary prescription print handles ${scenario} preview without a missing-frame exception`, () => {
    const calls = [];
    const unload = () => {};
    const context = vm.createContext({notesConflict: false, msgs: {},
      frames: {}, navigator: { appName: scenario === 'legacy-browser' ? 'Microsoft Internet Explorer' : 'Netscape' },
      onbeforeunload: unload, alert() { calls.push('alert'); },
      self: { focus() { calls.push('self-focus'); } },
    });
    context.window = context;
    if (scenario !== 'uninitialized') context.hasPreview = scenario !== 'empty';
    if (['ready', 'legacy-browser'].includes(scenario)) {
      context.frames.preview = { document: { getElementById() { return {}; } }, focus() { calls.push('preview-focus'); }, print() { calls.push('print'); } };
    }
    vm.runInContext(printSource, context);
    assert.doesNotThrow(() => context.printIframe());
    if (scenario === 'ready') {
      assert.deepEqual(calls, ['preview-focus', 'print', 'self-focus']);
      assert.equal(context.window.onbeforeunload, null);
      assert.equal(typeof context.self.onfocus, 'function');
    } else {
      assert.deepEqual(calls, scenario === 'legacy-browser' ? ['alert'] : []);
      assert.equal(context.window.onbeforeunload, unload);
    }
  });
}

test('ordinary Print is server-rendered disabled when no prescription preview exists', () => {
  assert.match(jsp, /id="printButton"\s+<c:if test="\$\{not viewScript\.previewAvailable\}">disabled="disabled"<\/c:if>/);
});

const commentStart = js.indexOf('function setComment(');
const commentEnd = js.indexOf('function setDefaultAddr(', commentStart);
assert(commentStart >= 0 && commentEnd > commentStart);
const literalComment = '  <img src=x onerror=alert(1)> & "clinical"\nnext line  ';
const commentSource = js.slice(commentStart, commentEnd);

for (const scenario of ['empty', 'missing-frame', 'missing-document', 'missing-fields', 'inaccessible', 'ready']) {
  test(`initial prescription comment safely handles ${scenario} preview and stays literal`, () => {
    const notes = { style: {}, set innerHTML(value) { throw new Error('Clinical text must not be parsed as HTML'); } };
    const hidden = {};
    const frames = {};
    if (!['empty', 'missing-frame'].includes(scenario)) {
      frames.preview = {};
      if (scenario === 'inaccessible') Object.defineProperty(frames.preview, 'document', {
        get() { throw new Error('Preview document unavailable'); },
      });
      else if (scenario !== 'missing-document') frames.preview.document = {
        getElementById: () => scenario === 'ready' ? notes : null,
        getElementsByName: () => scenario === 'ready' ? [hidden] : [],
      };
    }
    const context = vm.createContext({notesConflict: false, frames, hasPreview: scenario !== 'empty',
      config: { comment: literalComment },
      document: { getElementById: () => null } });
    context.window = context;
    vm.runInContext(commentSource, context);
    assert.doesNotThrow(() => context.setComment());
    if (scenario === 'ready') {
      assert.equal(notes.textContent, literalComment);
      assert.equal(notes.style.whiteSpace, 'pre-wrap');
      assert.equal(hidden.value, literalComment.replace(/\n/g, '\r\n'));
    } else {
      assert.equal(notes.textContent, undefined);
      assert.equal(hidden.value, undefined);
    }
  });
}

test('empty prescription address initialization returns before default-address and iframe access', () => {
  const addressStart = js.indexOf('function addressSelect(');
  const addressEnd = js.indexOf('function popupPrint(', addressStart);
  const source = js.slice(addressStart, addressEnd);
  assert.match(source, /function addressSelect\(rememberChoice\)\s*\{\s*if \(!window\.hasPreview \|\| !window\.frames\.preview\) \{\s*return;\s*\}/);
});

test('only a hand-picked prescription address becomes the remembered default', () => {
  // Issue #4673: the page-load call must not store the address preselected for this patient's
  // visit site, or it becomes the default on the next patient's prescription.
  const addressStart = js.indexOf('function addressSelect(');
  const addressEnd = js.indexOf('function popupPrint(', addressStart);
  const source = js.slice(addressStart, addressEnd);
  assert.match(source, /if \(rememberChoice\) \{\s*setDefaultAddr\(\);\s*\}/);
  assert.doesNotMatch(source.replace(/if \(rememberChoice\) \{\s*setDefaultAddr\(\);\s*\}/, ''), /setDefaultAddr\(\)/);
  assert.match(js, /window\.addEventListener\('load', function \(\) \{\s*addressSelect\(false\);\s*showFaxWarning\(\);\s*\}\);/);
  assert.match(jsp, /id="addressSel"[^>]*data-on-change="rx-view\.address-change"/);
  assert.match(js, /'rx-view\.address-change': function \(\) \{\s*addressSelect\(true\);\s*\}/);
  assert.doesNotMatch(jsp, /session\.setAttribute\("RX_ADDR"/);
  assert.doesNotMatch(jsp, /"cur_appointment_no"/);
});

for (const inaccessible of [false, true]) {
  test(`ordinary Print refuses an unfinished preview before clearing unload state (${inaccessible})`, () => {
    const notice = {hidden: true}; const unload = () => {};
    const frame = {focus() { assert.fail('unfinished preview focused'); }, print() { assert.fail('unfinished preview printed'); }};
    Object.defineProperty(frame, 'document', {get() { if (inaccessible) throw new Error('unavailable'); return {getElementById() {return null;}}; }});
    const context = vm.createContext({notesConflict: false, hasPreview: true, frames: {preview: frame}, document: {getElementById() {return notice;}}, onbeforeunload: unload});
    context.window = context;
    vm.runInContext(printSource, context);
    assert.doesNotThrow(() => context.printIframe());
    assert.equal(context.window.onbeforeunload, unload);
    if (!inaccessible) assert.equal(notice.hidden, false);
  });
}
