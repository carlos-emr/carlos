/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/library/eforms/editControl.js'), 'utf8');
const functions = [
  source.slice(source.indexOf('function editControlContents('), source.indexOf('function InitToolbarButtons(')),
  source.slice(source.indexOf('function doHtml('), source.indexOf('function block(')),
].join('\n');

function editor({ purifier, ie = false, designMode = 'on', legacyText = false, insertText = () => true } = {}) {
  const changes = [];
  const warnings = [];
  const alerts = [];
  const body = {
    appendChild: value => changes.push(['appendChild', value]),
    insertAdjacentHTML: (...args) => changes.push(['insertAdjacentHTML', ...args]),
    set innerHTML(value) { changes.push(['innerHTML', value]); },
    set textContent(value) { changes.push(['textContent', value]); },
    set innerText(value) { changes.push(['innerText', value]); },
  };
  if (legacyText) delete body.textContent;
  const editorDocument = {
    body,
    createTextNode: value => ({ text: value }),
    execCommand: (...args) => {
      changes.push(args);
      return args[0] === 'insertText' ? insertText() : true;
    },
  };
  const textarea = { set value(value) { changes.push(['value', value]); } };
  const document = {
    designMode,
    getElementById: id => {
      assert.equal(id, 'editor');
      return designMode ? { contentWindow: { document: editorDocument } } : textarea;
    },
  };
  const scope = {
    cfg_editorname: designMode ? 'editor' : 'other-editor',
    alert: message => alerts.push(message),
    console: { warn: warning => warnings.push(warning) },
    document,
    isIE: () => ie,
    jQuery: fragment => ({
      find: selector => {
        assert.equal(selector, 'img');
        return {
          convertImageNodes() {
            fragment.imagePath = fragment.imagePath.replace('template-path', '/image.png');
          },
        };
      },
    }),
    window: { editor: { document: editorDocument } },
    ...(purifier && { DOMPurify: purifier }),
  };
  vm.runInNewContext(functions, scope);
  return { scope, changes, warnings, alerts };
}

test('letter content is sanitized once before updating its image URLs and inserting nodes', () => {
  const seen = [];
  const clean = { imagePath: 'template-path' };
  const purifier = {
    sanitize(html, config) {
      assert.equal(config.RETURN_DOM_FRAGMENT, true);
      seen.push(html);
      return clean;
    },
  };
  const { scope, changes } = editor({ purifier });
  scope.seteditControlContents('editor', '<img src="template-path">');
    assert.deepEqual(seen, ['<img src="template-path">']);
  assert.deepEqual(changes, [['textContent', ''], ['appendChild', { imagePath: '/image.png' }]]);
});

test('letter content is text when the sanitizer is missing or unsupported', () => {
  for (const purifier of [undefined, { isSupported: false, sanitize: assert.fail }]) {
    for (const ie of [false, true]) {
      const { scope, changes, warnings } = editor({ purifier, ie });
      scope.seteditControlContents('editor', '<b>A & B</b>');
      assert.deepEqual(changes, [['textContent', '<b>A & B</b>']]);
      assert.equal(warnings.length, 1);
    }
  }
});

test('the text-only display preserves the stored letter by refusing a save', () => {
  const { scope, changes, alerts } = editor({ ie: true, legacyText: true });
  scope.seteditControlContents('editor', '<b>A & B</b>');
  assert.deepEqual(changes, [['innerText', '<b>A & B</b>']]);
  assert.throws(() => scope.editControlContents('editor'), /letter HTML is unavailable/);
  assert.equal(alerts.length, 1);
});

test('letter content is preserved in the textarea fallback', () => {
  const { scope, changes } = editor({ designMode: '', purifier: { sanitize: assert.fail } });
  scope.seteditControlContents('editor', '<b>A & B</b>');
  assert.deepEqual(changes, [['value', '<b>A & B</b>']]);
});

test('insertion uses sanitized markup in both editor branches', () => {
  const purifier = { sanitize: () => '<b>A &amp; B</b>' };
  const modern = editor({ purifier });
  modern.scope.doHtml('<b>A & B</b>');
  assert.deepEqual(modern.changes, [['insertHtml', false, '<b>A &amp; B</b>']]);

  const legacy = editor({ purifier, ie: true });
  legacy.scope.doHtml('<b>A & B</b>');
  assert.deepEqual(legacy.changes, [['insertAdjacentHTML', 'beforeend', '<b>A &amp; B</b>']]);
});

test('insertion uses text when no sanitizer is available', () => {
  const modern = editor();
  modern.scope.doHtml('<b>A & B</b>');
  assert.deepEqual(modern.changes, [['insertText', false, '<b>A & B</b>']]);

  const legacy = editor({ ie: true });
  legacy.scope.doHtml('<b>A & B</b>');
  assert.deepEqual(legacy.changes, [['appendChild', { text: '<b>A & B</b>' }]]);
});

test('text insertion appends a text node if the command is unavailable', () => {
  const fallback = editor({ insertText: () => false });
  fallback.scope.doHtml('<b>A & B</b>');
  assert.deepEqual(fallback.changes, [
    ['insertText', false, '<b>A & B</b>'],
    ['appendChild', { text: '<b>A & B</b>' }],
  ]);
});
