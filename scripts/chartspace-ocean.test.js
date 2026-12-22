/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const path = require('node:path');
const test = require('node:test');

const SOURCE_PATH = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-ocean.js');
const { FakeDocument, byClass, descendants } = require('./chartspace-fake-dom.js');

function withDom(fn) {
  const doc = new FakeDocument();
  global.window = { document: doc };
  delete require.cache[require.resolve(SOURCE_PATH)];
  try {
    return fn(require(SOURCE_PATH), doc);
  } finally {
    delete global.window;
    delete require.cache[require.resolve(SOURCE_PATH)];
  }
}

const I18N = { msgError: 'This section could not be loaded', oceanOff: 'The Ocean toolbar is turned off' };

test('the Ocean box loads without a request, OK when Ocean may show and EMPTY otherwise', async () => {
  await withDom(async (ocean) => {
    assert.deepEqual(ocean.toViewModel(await ocean.oceanBlock('w1', true).load()), { state: 'OK', items: [] });
    assert.deepEqual(ocean.toViewModel(await ocean.oceanBlock('w1', false).load()), { state: 'EMPTY', items: [] });
    assert.equal(ocean.toViewModel({ status: 'NO_ACCESS' }).state, 'ERROR');
    assert.equal(ocean.toViewModel(null).state, 'ERROR');
  });
});

test('an OK Ocean box offers the toolbar its #ocean_placeholder, once per page', () => {
  withDom((ocean, doc) => {
    const first = doc.createElement('div');
    const second = doc.createElement('div');
    doc.body.appendChild(first);
    doc.body.appendChild(second);
    ocean.render(first, { state: 'OK', items: [] }, I18N);
    ocean.render(second, { state: 'OK', items: [] }, I18N);
    assert.equal(descendants(doc.body).filter((n) => n.id === ocean.PLACEHOLDER_ID).length, 1);
    assert.equal(doc.getElementById(ocean.PLACEHOLDER_ID).parentNode, first);
  });
});

test('an Ocean box that may not show says so, as text', () => {
  withDom((ocean, doc) => {
    const body = doc.createElement('div');
    doc.body.appendChild(body);
    ocean.render(body, { state: 'EMPTY', items: [] }, I18N);
    assert.equal(doc.getElementById(ocean.PLACEHOLDER_ID), null);
    assert.equal(byClass(body, 'cs-state-text')[0].textContent, I18N.oceanOff);
    ocean.render(body, { state: 'ERROR', items: [] }, I18N);
    assert.equal(byClass(body, 'cs-state-text')[0].textContent, I18N.msgError);
  });
});

const OCEAN = { host: 'https://ocean.example/a b', jquery: '/carlos/library/jquery/jquery-3.7.1.min.js', loader: '/carlos/js/custom/ocean/cme.js' };

function scripts(doc) {
  return descendants(doc.body).filter((n) => n.tagName === 'SCRIPT' || n.tagName === 'script');
}

test('an Ocean box the page has no loader for adds jQuery, then the loader with the host, once', () => {
  withDom((ocean, doc) => {
    const body = doc.createElement('div');
    doc.body.appendChild(body);
    const block = ocean.oceanBlock('w1', true, OCEAN);
    block.render(body, { state: 'OK', items: [] }, I18N);
    assert.equal(global.window.section, 'chartspace');
    let added = scripts(doc);
    assert.equal(added.length, 1, 'jQuery first: the loader needs it');
    assert.equal(added[0].src, OCEAN.jquery);
    added[0].onload();
    added = scripts(doc);
    assert.equal(added.length, 2);
    const loader = doc.getElementById(ocean.LOADER_ID);
    assert.equal(loader.src, OCEAN.loader);
    assert.equal(loader.getAttribute('ocean-host'), encodeURIComponent(OCEAN.host));
    block.render(body, { state: 'OK', items: [] }, I18N);
    assert.equal(scripts(doc).length, 2, 'a second render adds nothing');
  });
});

test('an Ocean box leaves the loading to the page when it has the loader, may not show, or has no settings', () => {
  withDom((ocean, doc) => {
    const existing = doc.createElement('script');
    existing.setAttribute('id', ocean.LOADER_ID);
    doc.body.appendChild(existing);
    const body = doc.createElement('div');
    doc.body.appendChild(body);
    ocean.oceanBlock('w1', true, OCEAN).render(body, { state: 'OK', items: [] }, I18N);
    assert.equal(scripts(doc).length, 1);
  });
  withDom((ocean, doc) => {
    const body = doc.createElement('div');
    doc.body.appendChild(body);
    ocean.oceanBlock('w1', false, OCEAN).render(body, { state: 'EMPTY', items: [] }, I18N);
    ocean.oceanBlock('w2', true).render(body, { state: 'OK', items: [] }, I18N);
    assert.equal(scripts(doc).length, 0);
    assert.equal(global.window.section, undefined);
  });
});

test('an Ocean box on a page that has jQuery adds only the loader', () => {
  withDom((ocean, doc) => {
    global.window.jQuery = function () {};
    const body = doc.createElement('div');
    doc.body.appendChild(body);
    ocean.oceanBlock('w1', true, OCEAN).render(body, { state: 'OK', items: [] }, I18N);
    const added = scripts(doc);
    assert.equal(added.length, 1);
    assert.equal(added[0].id, ocean.LOADER_ID);
  });
});

test('the shared loader validates ocean-host over HTTPS and injects the toolbar script once the placeholder exists', () => {
  const source = require('node:fs').readFileSync(path.join(path.dirname(SOURCE_PATH), '../custom/ocean/cme.js'), 'utf8');
  const appended = [];
  const attrs = {};
  const placeholder = {
    setAttribute(k, v) { attrs[k] = v; }
  };
  let hostAttr = 'https://ocean.example.test';
  const doc = {
    readyState: 'complete',
    head: { appendChild(el) { appended.push(el); } },
    getElementById(id) {
      if (id === 'mainScript') {
        return { getAttribute(name) { return name === 'ocean-host' ? hostAttr : null; } };
      }
      if (id === 'ocean_placeholder') {
        return placeholder;
      }
      if (id === 'carlosOceanToolbarScript') {
        return appended.find(el => el.attrs.id === 'carlosOceanToolbarScript') || null;
      }
      return null;
    },
    createElement(tag) {
      return { tag, attrs: {}, setAttribute(k, v) { this.attrs[k] = v; } };
    }
  };
  const win = { document: doc, URL };
  require('node:vm').runInNewContext(source, { window: win, document: doc, URL });
  assert.equal(attrs['data-ocean-origin'], 'https://ocean.example.test');
  assert.equal(appended.length, 1);
  assert.equal(appended[0].src, 'https://ocean.example.test/ocean/js/oscar/OscarToolbar.js');

  // Invalid / non-HTTPS / IPv4 hosts must be rejected without injecting any script
  appended.length = 0;
  hostAttr = 'http://127.0.0.1';
  require('node:vm').runInNewContext(source, { window: win, document: doc, URL });
  assert.equal(appended.length, 0);
});
