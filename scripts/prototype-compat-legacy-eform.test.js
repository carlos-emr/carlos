/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * The Prototype.js shim as legacy clinic eForms use it, run from the shipped source.
 *
 * EForm aliases a form's ../share/javascript/prototype.js to prototype-compat.js?legacyEform=1
 * (EFormLegacyPrototypeAliasUnitTest pins the alias). This pins what the page then relies on: the
 * shim takes over $ only for that flagged copy, $$ accepts the digit-leading class names the
 * OSCAR 19 Rourke Baby Record uses, and next()/previous() take Prototype's argument forms.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const shimPath = path.join(__dirname, '../src/main/webapp/share/javascript/prototype-compat.js');
const source = fs.readFileSync(shimPath, 'utf8');
const SHIM_URL = 'https://emr.example.test/carlos/share/javascript/prototype-compat.js';

/** What querySelectorAll throws for a selector it cannot parse. */
class DOMException extends Error {
  constructor(message, name) { super(message); this.name = name; }
}

/** Loads the shim into a fresh realm with only the browser globals it touches while loading. */
function loadShim({ scriptSrc = SHIM_URL, dollar, querySelectorAll = () => [] } = {}) {
  class HTMLElement {
    constructor(tagName, className = '') {
      this.tagName = tagName;
      this.className = className;
      this.nextElementSibling = null;
      this.previousElementSibling = null;
    }
    // The real matches() rejects a number as an invalid selector; refusing it here keeps a
    // regression of the numeric overload from passing silently.
    matches(selector) {
      if (typeof selector !== 'string') throw new TypeError('matches() was given a non-string selector');
      return selector === this.tagName || selector === '.' + this.className;
    }
  }
  class HTMLFormElement extends HTMLElement {}
  const elementsById = {};
  const sandbox = {
    HTMLElement,
    HTMLFormElement,
    DOMException,
    CSS: { escape: token => `esc(${token})` },
    navigator: { userAgent: 'node' },
    document: {
      currentScript: scriptSrc === null ? null : { src: scriptSrc },
      getElementById: id => elementsById[id] || null,
      querySelectorAll,
    },
  };
  sandbox.window = sandbox;
  if (dollar !== undefined) sandbox.$ = dollar;
  vm.createContext(sandbox);
  vm.runInContext(source, sandbox, { filename: shimPath });
  return { window: sandbox, HTMLElement, elementsById };
}

/** checkbox, span, label, em as consecutive element siblings. */
function siblings(HTMLElement) {
  const row = [new HTMLElement('input'), new HTMLElement('span'), new HTMLElement('label', 'name'),
    new HTMLElement('em')];
  row.forEach((element, i) => {
    element.nextElementSibling = row[i + 1] || null;
    element.previousElementSibling = row[i - 1] || null;
  });
  return row;
}

test('the flagged eForm copy takes $ over from jQuery, as Prototype.js did', () => {
  const jQuery = () => ({ length: 0 });
  const { window, elementsById } = loadShim({ scriptSrc: SHIM_URL + '?legacyEform=1', dollar: jQuery });
  elementsById.panel = { id: 'panel' };

  assert.notEqual(window.$, jQuery);
  assert.equal(window.$('panel'), elementsById.panel);
  assert.equal(window.$('missing'), null);
  assert.deepEqual(Array.from(window.$('panel', 'missing')), [elementsById.panel, null]);
});

for (const [label, scriptSrc] of [
  ['no query string', SHIM_URL],
  ['another flag value', SHIM_URL + '?legacyEform=10'],
  ['a script with no src to read', null],
]) {
  test(`CARLOS's own pages keep jQuery in $: ${label}`, () => {
    const jQuery = () => ({ length: 0 });
    const { window } = loadShim({ scriptSrc, dollar: jQuery });

    assert.equal(window.$, jQuery);
  });
}

test('the flag is read among other query parameters', () => {
  const jQuery = () => ({ length: 0 });
  const { window } = loadShim({ scriptSrc: SHIM_URL + '?v=3&legacyEform=1&x=2', dollar: jQuery });

  assert.notEqual(window.$, jQuery);
});

test('$ is defined when nothing else holds it', () => {
  const { window, elementsById } = loadShim();
  elementsById.panel = { id: 'panel' };

  assert.equal(window.$('panel'), elementsById.panel);
});

test('$$ retries a selector with digit-leading class names and leaves the rest of it alone', () => {
  const seen = [];
  const { window } = loadShim({
    querySelectorAll(selector) {
      seen.push(selector);
      if (/\.-?\d/.test(selector)) throw new DOMException('not a valid selector', 'SyntaxError');
      return ['match'];
    },
  });

  assert.deepEqual(Array.from(window.$$('td.1w input.nutrition.2y, .18m')), ['match']);
  assert.deepEqual(seen, [
    'td.1w input.nutrition.2y, .18m',
    'td.esc(1w) input.nutrition.esc(2y), .esc(18m)',
  ]);
});

test('$$ passes a valid selector through once and still throws for an invalid one', () => {
  const seen = [];
  const { window } = loadShim({
    querySelectorAll(selector) {
      seen.push(selector);
      if (selector.includes('..')) throw new DOMException('not a valid selector', 'SyntaxError');
      if (selector === 'boom') throw new TypeError('not a selector error');
      return ['match'];
    },
  });

  assert.deepEqual(Array.from(window.$$('input.visit')), ['match']);
  assert.deepEqual(seen, ['input.visit']);
  assert.throws(() => window.$$('td..bad'), { name: 'SyntaxError' });
  assert.throws(() => window.$$('boom'), TypeError);
});

test('next() and previous() walk element siblings', () => {
  const { HTMLElement } = loadShim();
  const [checkbox, span, label, em] = siblings(HTMLElement);

  assert.equal(checkbox.next(), span);
  assert.equal(checkbox.next().next(), label);
  assert.equal(em.previous(), label);
  assert.equal(em.next(), undefined);
  assert.equal(checkbox.previous(), undefined);
});

test('next() and previous() accept a selector, and a selector with an index', () => {
  const { HTMLElement } = loadShim();
  const [checkbox, span, label, em] = siblings(HTMLElement);
  span.className = 'name';

  assert.equal(checkbox.next('label'), label);
  assert.equal(checkbox.next('.name'), span);
  assert.equal(checkbox.next('.name', 1), label);
  assert.equal(em.previous('.name', 1), span);
  assert.equal(checkbox.next('textarea'), undefined);
});

test('next() and previous() accept the index alone, as Prototype does', () => {
  const { HTMLElement } = loadShim();
  const [checkbox, span, label, em] = siblings(HTMLElement);

  assert.equal(checkbox.next(0), span);
  assert.equal(checkbox.next(1), label);
  assert.equal(checkbox.next(2), em);
  assert.equal(checkbox.next(3), undefined);
  assert.equal(em.previous(1), span);
});
