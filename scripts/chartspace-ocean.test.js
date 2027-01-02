/* Copyright (c) 2026 CARLOS Contributors. */
/* SPDX-License-Identifier: GPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const SOURCE_PATH = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'chartspace', 'chartspace-ocean.js');
const { FakeDocument, byClass, descendants, make } = require('./chartspace-fake-dom.js');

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

const OCEAN_SCRIPTS = path.join(path.dirname(SOURCE_PATH), '../custom/ocean');
const TOOLBAR = 'https://ocean.example.test/oscar_resources/OscarToolbar.js';

/** A page with the loader's own script tag; scripts() lists what the loader added to the head. */
function oceanPage(host) {
  const doc = new FakeDocument();
  doc.readyState = 'complete';
  doc.head = doc.createElement('head');
  const inBody = doc.getElementById.bind(doc);
  doc.getElementById = (id) => inBody(id) || descendants(doc.head).find((node) => node.id === id) || null;
  make(doc, doc.body, 'script', { id: 'mainScript', 'ocean-host': host, src: '/carlos/js/custom/ocean/conreq.js?no-cache=1' });
  const win = { document: doc, URL, jQuery() {}, timers: [], setTimeout(fn) { this.timers.push(fn); } };
  return {
    doc,
    win,
    scripts: () => descendants(doc.head).map((script) => script.src),
    load(name) {
      const source = fs.readFileSync(path.join(OCEAN_SCRIPTS, name), 'utf8');
      vm.runInNewContext(source, { window: win, document: doc, URL, URLSearchParams });
    }
  };
}

/** The chart's placeholder as newCaseManagementView.jsp renders it. */
function chartPlaceholder(page) {
  const placeholder = make(page.doc, page.doc.body, 'div', { id: 'ocean_placeholder' });
  placeholder.style = { display: 'none' };
  return placeholder;
}

test('the chart loader shows the placeholder and gives the toolbar its container and host before asking Ocean for it', () => {
  const page = oceanPage('https%3A%2F%2Focean.example.test');
  const placeholder = chartPlaceholder(page);
  let ready = null;
  page.doc.head.appendChild = function (script) {
    // The toolbar looks for these as soon as it runs.
    ready = { container: page.doc.getElementById('ocean_div')?.parentNode.id, host: page.win.oceanHost };
    return Object.getPrototypeOf(this).appendChild.call(this, script);
  };
  page.load('cme.js');
  assert.deepEqual(page.scripts(), [TOOLBAR]);
  assert.deepEqual(ready, { container: 'ocean_placeholder', host: 'https://ocean.example.test' });
  assert.equal(placeholder.style.display, '');
  assert.equal(placeholder.getAttribute('data-ocean-origin'), 'https://ocean.example.test');
  assert.equal(page.win.section, undefined, 'the chart leaves the section unnamed, so the toolbar waits for the notes');
  page.load('cme.js');
  assert.equal(page.scripts().length + descendants(placeholder).length, 2, 'a second run adds nothing');
});

test('the chart loader waits for the placeholder and for jQuery, which the toolbar uses at once', () => {
  const page = oceanPage('https://ocean.example.test');
  delete page.win.jQuery;
  page.load('cme.js');
  const placeholder = chartPlaceholder(page);
  page.win.timers.shift()();
  assert.deepEqual(page.scripts(), []);
  assert.equal(placeholder.style.display, 'none');
  page.win.jQuery = function () {};
  page.win.timers.shift()();
  assert.deepEqual(page.scripts(), [TOOLBAR]);
  assert.equal(page.win.timers.length, 0);
});

test('the Ocean loaders refuse a host that is not a public HTTPS name', () => {
  for (const host of ['http://127.0.0.1', 'http://ocean.example.test', 'https://ocean.local', '']) {
    const page = oceanPage(host);
    const placeholder = chartPlaceholder(page);
    make(page.doc, page.doc.body, 'span', { id: 'ocean' });
    page.load('global.js');
    page.load('cme.js');
    page.load('conreq.js');
    assert.deepEqual(page.scripts(), [], host);
    assert.equal(placeholder.style.display, 'none', host);
    assert.equal(page.doc.getElementById('ocean_div'), null, host);
  }
});

/** The placeholder of the page itself: the eChart's own markup, or the one a ChartSpace Ocean box makes. */
const PLACEHOLDERS = {
  eChart: /<div id="ocean_placeholder"[\s\S]*?<\/div>/.exec(fs.readFileSync(path.join(__dirname,
    '../src/main/webapp/WEB-INF/jsp/casemgmt/newCaseManagementView.jsp'), 'utf8'))[0]
    .replace(/\$\{carlos:forHtmlAttribute\((\w+)\)\}/g, 'FAKE $1'),
  ChartSpace: `<div id="box"></div><script>${fs.readFileSync(SOURCE_PATH, 'utf8')}</script><script>
    ChartSpace.oceanBlock('w1', true).render(document.getElementById('box'), { state: 'OK', items: [] },
      { oceanUnavailable: 'FAKE oceanUnavailable', oceanAddressRefused: 'FAKE oceanAddressRefused' });</script>`
};

for (const [chart, placeholder] of Object.entries(PLACEHOLDERS)) {
  test(`the ${chart} says so when the Ocean toolbar cannot be shown`, async (t) => {
    const browser = await require('./lib/test-chromium').launchTestChromium();
    t.after(() => browser.close());
    /** Opens the chart with this Ocean address and answer to the toolbar's script; returns the text to read. */
    async function shown(host, answer) {
      const page = await browser.newPage();
      await page.route('**/*', (route) => (route.request().url().endsWith('/OscarToolbar.js') ? answer(route)
        : route.fulfill({ contentType: 'text/html', body: `<!DOCTYPE html><html><body>${placeholder}
          <script>window.jQuery = function () {};</script>
          <script id="mainScript" ocean-host="${encodeURIComponent(host)}">${
  fs.readFileSync(path.join(OCEAN_SCRIPTS, 'cme.js'), 'utf8')}</script></body></html>` })));
      await page.goto('http://carlos.invalid/chart', { waitUntil: 'networkidle' });
      const text = await page.locator('#ocean_placeholder').innerText();
      const visible = await page.locator('#ocean_placeholder').isVisible();
      await page.close();
      return visible ? text.trim() : '(hidden)';
    }
    const toolbar = (route) => route.fulfill({ contentType: 'text/javascript',
      body: "document.getElementById('ocean_div').textContent = 'FAKE toolbar';" });
    const host = 'https://ocean.example.test';
    assert.equal(await shown(host, (route) => route.abort()), 'FAKE oceanUnavailable');
    assert.equal(await shown(host, (route) => route.fulfill({ status: 404, body: '' })), 'FAKE oceanUnavailable');
    assert.equal(await shown(host, toolbar), 'FAKE toolbar');
    for (const refused of ['http://ocean.example.test', 'https://10.1.2.3', 'https://ocean.clinic.local', 'https://oceanhost', '']) {
      assert.equal(await shown(refused, toolbar), 'FAKE oceanAddressRefused', refused);
    }
  });
}

/**
 * The consultation form as ConsultationFormRequest.jsp renders it, with its attachments, and a stand-in
 * for the toolbar's Refer link: it runs the page's eRefer first, then opens Ocean.
 */
function consultationPage(attachments) {
  const page = oceanPage('https://ocean.example.test');
  const { doc, win } = page;
  const form = make(doc, doc.body, 'form', { id: 'EctConsultationFormRequest2Form' });
  form.querySelectorAll = (selector) => byClass(form, selector.replace(/^\./, ''));
  form.querySelector = (selector) => (selector === 'input[name="CSRF-TOKEN"]' ? { value: 'FAKE-token' } : null);
  make(doc, form, 'input', { id: 'demographicNo' }).value = '41';
  make(doc, form, 'input', { id: 'requestId' }).value = '77';
  make(doc, form, 'span', { id: 'ocean', 'data-attachments-failed': 'FAKE attachments failed',
    'data-attachments-waiting': 'FAKE attachments waiting' });
  make(doc, form, 'span', { id: 'oceanReferButton' });
  attachments.forEach(([name, value]) => Object.assign(make(doc, form, 'input', { className: 'delegateAttachment' }), { name, value }));
  page.requests = [];
  page.alerts = [];
  page.answer = { ok: true, redirected: false };
  win.fetch = async (url, options) => {
    page.requests.push({ url, method: options.method, token: options.headers['CSRF-TOKEN'],
      body: Object.fromEntries(new URLSearchParams(options.body)) });
    return page.answer;
  };
  win.alert = (message) => page.alerts.push(message);
  page.questions = [];
  win.confirm = (message) => {
    page.questions.push(message);
    page.answer = page.afterQuestion || page.answer;
    return page.confirmed;
  };
  page.load('global.js');
  page.load('conreq.js');
  page.opened = 0;
  page.refer = {
    click() {
      let stopped = false;
      const event = { currentTarget: page.refer, stopImmediatePropagation() { stopped = true; } };
      win.eRefer(event);
      if (!stopped) page.opened += 1;
    }
  };
  page.settle = () => new Promise((resolve) => setImmediate(resolve));
  return page;
}

test('the consultation loader gives the toolbar its container, host, section and page functions', () => {
  const page = consultationPage([]);
  assert.deepEqual(page.scripts(), [TOOLBAR]);
  assert.equal(page.doc.getElementById('ocean_div')?.parentNode.id, 'ocean');
  assert.equal(page.win.oceanHost, 'https://ocean.example.test');
  assert.equal(page.win.section, 'consultation', 'without it the toolbar waits for the notes of a chart');
  assert.equal(typeof page.win.eRefer, 'function');
  assert.equal(typeof page.win.attachOceanAttachments, 'function');
  assert.equal(page.doc.getElementById('ocean').getAttribute('data-erefer-endpoint'), null,
    'the attachments go through the page function eRefer, not to an address that the toolbar knows');
});

test('Refer queues the chosen attachments first and opens Ocean once they are queued', async () => {
  const page = consultationPage([['docNo', '10'], ['labNo', 'HL7:20'], ['eFormNo', '30'], ['hrmNo', '40']]);
  page.refer.click();
  page.refer.click();
  assert.equal(page.opened, 0, 'Ocean must not open before the attachments are queued');
  await page.settle();
  assert.deepEqual(page.requests, [{ url: '/carlos/encounter/eReferAttach', method: 'POST', token: 'FAKE-token',
    body: { demographicNo: '41', documents: 'D10|LHL7:20|E30|H40|', waitingBatches: 'ask' } }],
  'a second click while they are being queued sends nothing');
  assert.equal(page.opened, 1);
  page.refer.click();
  await page.settle();
  assert.equal(page.requests.length, 2, 'a later referral queues its attachments again');
  assert.equal(page.requests[1].body.waitingBatches, 'remove', 'they replace what this form queued before');
  assert.equal(page.opened, 2);
  assert.deepEqual(page.alerts, []);
});

test('Refer opens Ocean when nothing is attached only if the waiting-batch check succeeds', async () => {
  const okPage = consultationPage([]);
  okPage.answer = { ok: true, status: 200, redirected: false };
  okPage.refer.click();
  await okPage.settle();
  assert.equal(okPage.opened, 1);
  assert.deepEqual(okPage.requests.map((request) => [request.body.documents, request.body.waitingBatches]), [['|', 'ask']]);
  assert.deepEqual(okPage.alerts, []);

  // A failed waiting-batch check must NOT open Ocean even with no attachments, or stale queued attachments could leak.
  const failedPage = consultationPage([]);
  failedPage.answer = { ok: false, status: 500, redirected: false };
  failedPage.refer.click();
  await failedPage.settle();
  assert.equal(failedPage.opened, 0);
  assert.deepEqual(failedPage.requests.map((request) => [request.body.documents, request.body.waitingBatches]), [['|', 'ask']]);
  assert.deepEqual(failedPage.alerts, ['FAKE attachments failed']);
});

test('Refer does not open Ocean when clearing waiting attachments fails on an empty referral', async () => {
  for (const removeReply of [{ ok: false, status: 500, redirected: false }, { ok: false, status: 409, redirected: false }]) {
    const page = consultationPage([]);
    page.answer = { ok: false, status: 409, redirected: false };
    page.confirmed = true;
    page.afterQuestion = removeReply;
    page.refer.click();
    await page.settle();
    assert.equal(page.opened, 0);
    assert.deepEqual(page.requests.map((request) => request.body.waitingBatches), ['ask', 'remove']);
    assert.deepEqual(page.alerts, ['FAKE attachments failed']);
  }
});

test('Refer asks before it goes on while attachments of an earlier referral wait for Ocean', async () => {
  // Ocean asks only for the patient, so it would take the earlier attachments for this referral.
  for (const attachments of [[['docNo', '10']], []]) {
    const page = consultationPage(attachments);
    page.answer = { ok: false, status: 409, redirected: false };
    page.confirmed = false;
    page.refer.click();
    await page.settle();
    assert.deepEqual(page.questions, ['FAKE attachments waiting']);
    assert.equal(page.opened, 0, 'the earlier referral can be finished first');
    assert.equal(page.requests.length, 1);

    page.confirmed = true;
    page.afterQuestion = { ok: true, status: 200, redirected: false };
    page.refer.click();
    await page.settle();
    assert.equal(page.opened, 1);
    assert.deepEqual(page.requests.map((request) => request.body.waitingBatches), ['ask', 'ask', 'remove']);
    assert.deepEqual(page.alerts, []);
  }
});

test('Refer asks again on a later click when this form has queued no attachments itself', async () => {
  // What waits then was queued by another form or another user, also after a removal the user agreed to.
  for (const removedFirst of [false, true]) {
    const page = consultationPage([]);
    if (removedFirst) {
      page.answer = { ok: false, status: 409, redirected: false };
      page.confirmed = true;
      page.afterQuestion = { ok: true, status: 200, redirected: false };
    }
    page.refer.click();
    await page.settle();
    assert.equal(page.opened, 1);

    page.requests.length = 0;
    page.answer = { ok: false, status: 409, redirected: false };
    page.confirmed = false;
    page.questions.length = 0;
    page.afterQuestion = undefined;
    page.refer.click();
    await page.settle();
    assert.deepEqual(page.requests.map((request) => request.body.waitingBatches), ['ask']);
    assert.deepEqual(page.questions, ['FAKE attachments waiting']);
    assert.equal(page.opened, 1);
  }
});

test('Refer keeps Ocean closed and says so when the attachments cannot be queued', async () => {
  for (const answer of [{ ok: false }, { ok: true, redirected: true }]) {
    const page = consultationPage([['docNo', '10']]);
    page.answer = answer;
    page.refer.click();
    await page.settle();
    assert.equal(page.opened, 0);
    assert.deepEqual(page.alerts, ['FAKE attachments failed']);
    page.answer = { ok: true, redirected: false };
    page.refer.click();
    await page.settle();
    assert.equal(page.opened, 1, 'the user can try again');
  }
});

test('Refer keeps Ocean closed and says so when an attachment is of a kind Ocean cannot take', async () => {
  // Ocean takes HL7 labs only, and the queue keeps no source, so another kind must never be sent.
  // It passes over a form without an error, so the referral would leave without it.
  for (const refused of [['labNo', 'MDS:20'], ['formNo', '50']]) {
    const page = consultationPage([['docNo', '10'], refused]);
    page.refer.click();
    await page.settle();
    assert.equal(page.opened, 0, refused[0]);
    assert.deepEqual(page.requests, [], refused[0]);
    assert.deepEqual(page.alerts, ['FAKE attachments failed'], refused[0]);
  }
});

test('changed attachments of an existing Ocean referral are saved, an emptied list included', async () => {
  for (const [attachments, documents] of [[[['docNo', '10'], ['labNo', 'HL7:20']], 'D10|LHL7:20|'], [[], '|']]) {
    const page = consultationPage(attachments);
    page.win.attachOceanAttachments();
    await page.settle();
    assert.deepEqual(page.requests, [{ url: '/carlos/encounter/eReferEdit', method: 'POST', token: 'FAKE-token',
      body: { demographicNo: '41', documents, requestId: '77' } }]);
    assert.deepEqual(page.alerts, []);
    page.answer = { ok: false };
    page.win.attachOceanAttachments();
    await page.settle();
    assert.deepEqual(page.alerts, ['FAKE attachments failed']);
  }
});

test('a refusal that comes with a text for the user shows that text, any other answer the general one', async () => {
  const answer = (status, type, text) => ({ ok: false, status, redirected: false,
    headers: { get: (name) => (name === 'Content-Type' ? type : null) }, text: async () => text });
  for (const [refusal, shown] of [
    [answer(403, 'text/plain; charset=UTF-8', 'FAKE reason'), 'FAKE reason'],
    [answer(403, null, ''), 'FAKE attachments failed'],
    [answer(403, 'text/html; charset=UTF-8', '<html>FAKE page</html>'), 'FAKE attachments failed'],
    [answer(500, 'text/plain', 'FAKE trace'), 'FAKE attachments failed']]) {
    const page = consultationPage([['docNo', '10']]);
    page.answer = refusal;
    page.win.attachOceanAttachments();
    await page.settle();
    page.refer.click();
    await page.settle();
    assert.deepEqual(page.alerts, [shown, shown]);
    assert.equal(page.opened, 0);
  }
});

test('a form stored on an existing Ocean referral does not stop its other attachments from being saved', async () => {
  // The picker offers no forms on such a referral, so the user could not take the stored one off.
  const page = consultationPage([['formNo', '50'], ['docNo', '10']]);
  page.win.attachOceanAttachments();
  await page.settle();
  assert.equal(page.requests.length, 1);
  assert.match(page.requests[0].body.documents, /\bD10\|/);
  assert.deepEqual(page.alerts, []);
});

const CONSULTATION_FORM = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp'), 'utf8');
const CONSULTATION_SPECIALISTS_JS = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/encounter/carlosConsultationFormSpecialists.js'), 'utf8');
const CONSULTATION_ASSEMBLER = fs.readFileSync(path.join(__dirname,
  '../src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/CarlosConsultationFormRequestViewModelAssembler.java'), 'utf8');

/** One loaded copy of jQuery: it knows only the widgets and data that were set through itself. */
function jQueryCopy(fields, hasWidgets) {
  const stored = new Map();
  const dataOf = (node) => stored.get(node) || stored.set(node, {}).get(node);
  return (target) => {
    const node = fields[target] || (typeof target === 'string' ? { handlers: {} } : target);
    const set = {
      0: node,
      length: 1,
      append: () => set,
      appendTo: () => set,
      val(value) { if (value === undefined) return node.value; node.value = value; return set; },
      on(type, handler) { node.handlers[type] = handler.bind(node); return set; },
      data(key, value) { if (value === undefined) return dataOf(node)[key]; dataOf(node)[key] = value; return set; }
    };
    if (hasWidgets) {
      set.autocomplete = (options, term) => {
        if (options !== 'search') return set.data('ui-autocomplete', { ...options, searches: [] });
        assert.ok(set.data('ui-autocomplete'), 'cannot call methods on autocomplete prior to initialization');
        set.data('ui-autocomplete').searches.push(term);
        return set;
      };
    }
    return set;
  };
}

test('the Service and Specialist lists keep working when the toolbar replaces the page\'s jQuery', () => {
  const lists = CONSULTATION_SPECIALISTS_JS.slice(
    CONSULTATION_SPECIALISTS_JS.indexOf('const pageJQuery'),
    CONSULTATION_SPECIALISTS_JS.indexOf('function initContactSearchAutocomplete(')
  );
  // The directory may be answered before the toolbar's own jQuery arrives, or after it and before its widgets.
  for (const toolbarFirst of [false, true]) {
    const fields = Object.fromEntries(['#serviceInput', '#service', '#specialistInput', '#specialist'].map((id) => [id, { value: '', handlers: {} }]));
    const pageCopy = jQueryCopy(fields, true);
    const fakeElement = () => ({ className: '', textContent: '', children: [], appendChild(child) { this.children.push(child); return child; } });
    const win = { jQuery: pageCopy };
    const page = vm.createContext({ window: win, document: { createElement: fakeElement } });
    vm.runInContext(lists, page);
    if (toolbarFirst) win.jQuery = jQueryCopy(fields, false);
    page.initServiceAutocomplete();
    page.initSpecialistAutocomplete();
    win.jQuery = jQueryCopy(fields, true);
    for (const id of ['#serviceInput', '#specialistInput']) {
      fields[id].handlers.click();
      assert.deepEqual(pageCopy(fields[id]).data('ui-autocomplete').searches, [''], id + ' opens its whole list on a click');
    }
    // The list stores each entry on what _renderItem returns and reads it back when the entry is chosen.
    const specialist = { name: 'FAKE-One', serviceNames: [] };
    const entry = pageCopy(fields['#specialistInput']).data('ui-autocomplete')._renderItem({}, specialist);
    entry.data('ui-autocomplete-item', specialist);
    assert.equal(pageCopy(entry[0]).data('ui-autocomplete-item'), specialist, 'a chosen specialist is found again');
  }
});

test('the consultation form loads the shared Ocean functions before its loader, only for an Ocean clinic', () => {
  assert.match(CONSULTATION_ASSEMBLER, /boolean oceanEnabled = "ocean"\.equals\(props\.get\("cme_js"\)\);/);
  const block = /<c:if test="\$\{page\.oceanEnabled\}">[\s\S]*?<\/c:if>/.exec(CONSULTATION_FORM)[0];
  assert.deepEqual(Array.from(block.matchAll(/js\/custom\/ocean\/(\w+\.js)/g), (m) => m[1]), ['global.js', 'conreq.js']);
  assert.equal(CONSULTATION_FORM.match(/js\/custom\/ocean\/global\.js/g).length, 1);
  const oceanSpan = /<span id="ocean"[\s\S]*?>/.exec(CONSULTATION_FORM)[0];
  assert.match(oceanSpan, /data-attachments-failed="\$\{carlos:forHtmlAttribute\(oceanAttachmentsFailed\)\}"/);
  assert.match(oceanSpan, /data-attachments-waiting="\$\{carlos:forHtmlAttribute\(oceanAttachmentsWaiting\)\}"/);
});
