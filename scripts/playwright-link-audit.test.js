/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const {
  ERROR_PAGE_RE, auditCatalogue, catalogueLinks, dedupe, findingsSince, itemLocator, snapshotRecorder, resolveAuditLink,
} = require('./lib/playwright-link-audit');
const { createRecorder } = require('./lib/playwright-harness');

const adminSkips = require('./admin-index-links-playwright-checks').SKIP_ITEMS;
const masterSkips = require('./master-record-tabs-playwright-checks').SKIP_ITEMS;
const chartSkips = require('./echart-navbar-modules-playwright-checks').SKIP_ITEMS;
const { watchPopupModuleRefresh } = require('./echart-navbar-modules-playwright-checks');

test('the same item rendered in two permission branches is opened once', () => {
  // admin.jsp renders several groups twice, once per oscarSec branch, so an
  // un-deduped catalogue would open the same page twice and double the runtime.
  const items = [
    { text: 'System Messages', href: '/SystemMessage', route: '' },
    { text: 'System Messages', href: '/SystemMessage', route: '' },
    { text: 'Issue Editor', href: '/issueAdmin?method=list', route: '' },
  ];
  assert.equal(dedupe(items).length, 2);
});

test('two different items that share a label are both kept', () => {
  // "Manage Billing Form" appears twice in admin.jsp pointing at different
  // routes; dropping one would silently stop checking a real page.
  const items = [
    { text: 'Manage Billing Form', href: '', route: '/billing/CA/BC/ManageBillingform' },
    { text: 'Manage Billing Form', href: '', route: '/billing/CA/ON/ManageBillingform' },
  ];
  assert.equal(dedupe(items).length, 2);
});

test('browser findings are attributed to the item that was open at the time', () => {
  // A failure that says only "something broke somewhere in 120 pages" does not
  // get acted on; naming the page is the whole point of the slice.
  const recorder = createRecorder();
  recorder.pageErrors.push({ label: 'earlier', text: 'ReferenceError: old' });
  const before = snapshotRecorder(recorder);
  recorder.pageErrors.push({ label: 'x', text: 'ReferenceError: contextPath is not defined\n  at foo' });
  recorder.consoleIssues.push({ label: 'x', type: 'error', text: 'TypeError: bad' });
  recorder.badResponses.push({ label: 'x', status: 500, resourceType: 'document' });
  recorder.requestFailures.push({ label: 'x', resourceType: 'script', errorText: 'net::ERR_ABORTED' });

  const problems = findingsSince(recorder, before, 'Manage Billing Form');
  assert.equal(problems.length, 4);
  assert.ok(problems.every((line) => line.startsWith('Manage Billing Form: ')));
  assert.match(problems[0], /uncaught ReferenceError: contextPath is not defined$/, 'only the first stack line is kept');
  assert.match(problems[2], /HTTP 500/);
  assert.match(problems[3], /script request failed \(net::ERR_ABORTED\)/);
  // The pre-existing error belongs to an earlier item, not this one.
  assert.ok(!problems.some((line) => line.includes('old')));
});

test('an item that raised nothing produces no findings', () => {
  const recorder = createRecorder();
  const before = snapshotRecorder(recorder);
  assert.deepEqual(findingsSince(recorder, before, 'Usage Report'), []);
});

test('the error-page pattern matches what CARLOS actually renders, and not prose', () => {
  for (const body of [
    'CARLOS has encountered an unexpected error',
    'HTTP Status 500 - Internal Server Error',
    'Exception Report',
    'There is no Action mapped for namespace [/] and action name [patientlistbyappt]',
    'Whitelabel Error Page',
  ]) {
    assert.ok(ERROR_PAGE_RE.test(body), `should be treated as an error page: ${body}`);
  }
  for (const body of [
    'Billing Report Centre',
    'No results found for this date range',
    'Error messages will appear here',
    'HTTP Status 200',
  ]) {
    assert.ok(!ERROR_PAGE_RE.test(body), `should not be treated as an error page: ${body}`);
  }
});

test('every skip rule names a reason, so nothing is quietly excluded', () => {
  for (const [surface, rules] of [['admin', adminSkips], ['master record', masterSkips], ['chart', chartSkips]]) {
    assert.ok(rules.length > 0, `${surface} should declare its skips explicitly`);
    for (const rule of rules) {
      assert.ok(rule.match instanceof RegExp, `${surface} skip needs a pattern`);
      assert.ok(rule.reason && rule.reason.length > 25,
        `${surface} skip ${rule.match} must explain why that page is not opened`);
    }
  }
});

test('the admin skips catch the three items that are not read-only', () => {
  const matches = (rules, text) => rules.some((rule) => rule.match.test(text));
  assert.ok(matches(adminSkips, 'Update Drugref'), 'a 15-60 minute DrugRef rebuild must not run inside this check');
  assert.ok(matches(adminSkips, 'Database/Document Download'), 'a full backup archive must not be downloaded');
  assert.ok(matches(adminSkips, 'Log Out'), 'logging out would end the session the remaining items need');
  // Everything else must still be opened.
  for (const text of ['Manage Billing Form', 'Usage Report', 'System Messages', 'Add a Provider Record', 'Merge Patient Records']) {
    assert.ok(!matches(adminSkips, text), `${text} should be opened, not skipped`);
  }
});

test('the chart skips exclude the writing "+" controls and nothing else', () => {
  const matches = (text) => chartSkips.some((rule) => rule.match.test(text));
  assert.ok(matches('+'), 'the add control opens a writing form');
  assert.ok(matches('Add Measurement'), 'an add control opens a writing form');
  for (const text of ['Allergies', 'Prescriptions', 'Preventions', 'Labs', 'Dx Registry', 'Consultations']) {
    assert.ok(!matches(text), `${text} is a read-only module link and must be opened`);
  }
});

test('the master-record skips keep the destructive items out of a read-only check', () => {
  const matches = (text) => masterSkips.some((rule) => rule.match.test(text));
  assert.ok(matches('Delete'), 'a delete must not run in a read-only check');
  assert.ok(matches('Merge'), 'merge has its own check and mutates two records');
  for (const text of ['Appt. History', 'Billing History', 'E-Chart', 'Prevention', 'Tickler', 'Documents']) {
    assert.ok(!matches(text), `${text} should be opened, not skipped`);
  }
});

test('catalogueLinks is evaluated in the browser, so it takes no server-side state', () => {
  // It runs through page.$$eval: the function body must be self-contained, or it
  // throws a ReferenceError inside the page instead of cataloguing anything.
  const source = catalogueLinks.toString();
  assert.match(source, /\$\$eval/);
  assert.doesNotMatch(source, /require\(/, 'the browser-side body cannot require anything');
});

/*
 * Identity, not text. dedupe() deliberately keeps two items that share a label
 * but point at different routes -- and that is worth nothing if the click then
 * resolves by text, because both audits would open the first one and the second
 * route would never be visited while the run reported two successes.
 */

test('a catalogued item is clicked by position, never by its label', () => {
  const clicked = [];
  const fakePage = {
    locator(selector) {
      return {
        nth(index) {
          clicked.push(`${selector}#${index}`);
          return { selector, index };
        },
      };
    },
  };
  const first = { text: 'Manage Billing Form', index: 4, selector: 'a' };
  const second = { text: 'Manage Billing Form', index: 9, selector: 'a' };
  itemLocator(fakePage, first);
  itemLocator(fakePage, second);
  assert.deepEqual(clicked, ['a#4', 'a#9'],
    'two same-text items must resolve to two different anchors');
});

test('an item that did not come from catalogueLinks cannot be clicked', () => {
  // A hand-written item has no index, so locating it would fall back to "the
  // first anchor" -- exactly the bug this replaced. Fail loudly instead.
  const fakePage = { locator: () => ({ nth: () => ({}) }) };
  assert.throws(() => itemLocator(fakePage, { text: 'Search' }), /no index/);
  assert.throws(() => itemLocator(fakePage, { text: 'Search', index: -1 }), /no index/);
});

test('the scoped selector travels with the item, so the index means the same list', () => {
  // The eChart navbar catalogues '#leftNavBar a, #rightNavBar a'. An index taken
  // from that list addresses a different anchor in the page-wide 'a' list.
  const fakePage = {
    locator: (selector) => ({ nth: (index) => ({ selector, index }) }),
  };
  const located = itemLocator(fakePage, { text: 'Allergies', index: 2, selector: '#leftNavBar a, #rightNavBar a' });
  assert.equal(located.selector, '#leftNavBar a, #rightNavBar a');
  assert.equal(located.index, 2);
});

test('an unexpected dialog on an audited page is a finding, not silence', () => {
  // A page that starts asking for confirmation blocks the user-facing flow. The
  // snapshot used to omit unexpectedDialogs entirely, so the audit stayed green
  // through exactly that break.
  const recorder = createRecorder();
  const before = snapshotRecorder(recorder);
  assert.equal(before.unexpectedDialogs, 0, 'the snapshot must count dialogs');
  recorder.unexpectedDialogs.push({ label: 'admin:Manage Billing Form', type: 'confirm', text: 'Are you sure?' });
  const problems = findingsSince(recorder, before, 'Manage Billing Form');
  assert.equal(problems.length, 1);
  assert.match(problems[0], /Manage Billing Form: raised an unexpected confirm dialog/);
});

test('a dialog raised before the snapshot belongs to the previous item', () => {
  const recorder = createRecorder();
  recorder.unexpectedDialogs.push({ label: 'earlier', type: 'alert', text: 'old' });
  const before = snapshotRecorder(recorder);
  assert.deepEqual(findingsSince(recorder, before, 'Issue Editor'), []);
});

/*
 * What the catalogue classifies, and what it therefore opens.
 *
 * Both of these were silent: an opener the catalogue read as same-tab sent the
 * audit down the navigation branch, where it waited for a navigation that never
 * came and then read the UNCHANGED host page -- reporting the opener's own
 * content as the item's destination, which passes for every broken popup. And a
 * route shape the extractor did not recognise on an href="#" anchor dropped the
 * item from the catalogue entirely, so the page was never opened while the run
 * still reported a full sweep.
 */
function anchorDouble(attributes, text) {
  return {
    textContent: text,
    getAttribute: (name) => (Object.prototype.hasOwnProperty.call(attributes, name) ? attributes[name] : null),
  };
}

function catalogue(anchors, baseURI = 'http://carlos.test/carlos/admin/admin.jsp') {
  // The browser-side body reads document.baseURI, which is the resolution base
  // the anonymous-access check needs to place a bare onclick route inside the
  // context path. Supply it the way the page would.
  const page = {
    $$eval: async (selector, fn) => {
      const previous = global.document;
      global.document = { baseURI };
      try {
        return fn(anchors);
      } finally {
        if (previous === undefined) {
          delete global.document;
        } else {
          global.document = previous;
        }
      }
    },
  };
  return catalogueLinks(page);
}

test('window.open and target="_blank" are classified as popups, like popupPage()', async () => {
  const items = await catalogue([
    anchorDouble({ href: '#', onclick: "popupPage(600,900,'/carlos/admin/providerAdd')" }, 'Add Provider'),
    anchorDouble({ href: '#', onclick: "window.open('/carlos/report/reportIndex')" }, 'Reports'),
    anchorDouble({ href: '/carlos/oscarMessenger/DisplayMessages', target: '_blank' }, 'Messenger'),
    anchorDouble({ href: '/carlos/admin/systemMessage' }, 'System Messages'),
    anchorDouble({ href: '/carlos/encounter', 'data-popup': 'chart' }, 'Encounter'),
    anchorDouble({ href: '#', 'data-popup': 'named', 'data-popup-url': '/carlos/demographic/Contact' }, 'Contacts'),
  ]);
  assert.deepEqual(items.map((item) => [item.text, item.opensPopup]), [
    ['Add Provider', true],
    ['Reports', true],
    ['Messenger', true],
    ['System Messages', false],
    ['Encounter', true],
    ['Contacts', true],
  ]);
  assert.equal(items.at(-1).route, '/carlos/demographic/Contact');
});

test('relative and bare onclick routes are catalogued, not only absolute ones', async () => {
  const items = await catalogue([
    anchorDouble({ href: '#', onclick: "popupPage(700,1000,'../encounter/IncomingEncounter?providerNo=999998')" }, 'Encounter'),
    anchorDouble({ href: '#', onclick: "popup(500,700,'DemographicEdit?demographic_no=1')" }, 'Edit Demographic'),
    anchorDouble({ href: '#', onclick: "popup(500,700,'viewformwcb?formId=3')" }, 'WCB Form'),
    anchorDouble({ href: '#', onclick: "popupPage(600,900,'/carlos/billing/CA/ON/billingON')" }, 'Billing'),
  ]);
  assert.deepEqual(items.map((item) => item.route), [
    '../encounter/IncomingEncounter?providerNo=999998',
    'DemographicEdit?demographic_no=1',
    'viewformwcb?formId=3',
    '/carlos/billing/CA/ON/billingON',
  ]);
});

test('a window name or a feature string is not mistaken for a route', async () => {
  // popupPage()'s own arguments sit in the same quoted list. Reporting one of
  // them as a route would make every opener look like it resolved to something,
  // and would pull anchors with no destination at all into the sweep.
  const items = await catalogue([
    anchorDouble({ href: '#', onclick: "showHideDetail('_blank')" }, 'Toggle Detail'),
    anchorDouble({ href: '#', onclick: "resizeTo('width=600')" }, 'Resize'),
    anchorDouble({ href: '#', onclick: 'return false;' }, 'Inert'),
  ]);
  assert.deepEqual(items, []);
});

test('the navigation wait is armed before the click, not after it', () => {
  // waitForLoadState() asked for after the click resolves instantly against the
  // document still on screen, so the audit read the opener's body and reported
  // it as this item's destination -- a pass for every broken page.
  const source = require('node:fs').readFileSync(require.resolve('./lib/playwright-link-audit'), 'utf8');
  const openItem = source.slice(source.indexOf('async function openItem'), source.indexOf('Click every item, assert the destination'));
  const armed = openItem.indexOf("waitForURL((url) => String(url) !== before");
  const clicked = openItem.indexOf('await link.click({ timeout });');
  assert.ok(armed > -1, 'the same-tab branch must arm a navigation wait');
  assert.ok(clicked > armed, 'the navigation wait must be created before the click');
  // And the page is relabelled once it navigates, or a later assertStrictPage
  // scoped to this item's label finds nothing recorded under it and passes.
  assert.match(openItem, /relabelStrictPage\(hostPage, label\)/);
});

test('a hostile onclick cannot hang the catalogue inside the page', async () => {
  // CodeQL js/redos on the bare-path pattern: with '/' allowed inside the
  // segment class, `(?:\/[^...]*)*` could split the same string exponentially
  // many ways, so an unterminated quote full of slashes backtracked forever.
  // The catalogue runs inside the browser, so that is a hang rather than a
  // failure -- and onclick text can carry a name somebody typed into an eForm.
  const hostile = `popupPage(600,900,"0${'/'.repeat(64)}`;
  const started = Date.now();
  const items = await catalogue([anchorDouble({ href: '#', onclick: hostile }, 'Hostile')]);
  const elapsed = Date.now() - started;
  assert.ok(elapsed < 1000, `cataloguing took ${elapsed}ms; the route pattern is backtracking`);
  // Unterminated, so there is no route to find -- the point is that it returns.
  assert.deepEqual(items, []);
});

test('each surface audit asserts its landing page before cataloguing it', () => {
  // auditCatalogue snapshots findings PER ITEM and measures from the first one
  // onward, so anything the surface's own startup produced -- a pageerror, a
  // failed resource, a script served as text/html, an unanswered confirm() --
  // is recorded and then read by nothing. The audit could report 120 pages
  // opened cleanly while the panel that lists them was itself broken.
  const fs = require('node:fs');
  const path = require('node:path');
  const audits = [
    ['admin-index-links-playwright-checks.js', 'catalogueLinks(adminPage)'],
    ['master-record-tabs-playwright-checks.js', 'catalogueLinks(masterPage)'],
    ['echart-navbar-modules-playwright-checks.js', 'catalogueLinks(chartPage'],
  ];
  for (const [name, catalogueCall] of audits) {
    const source = fs.readFileSync(path.join(__dirname, name), 'utf8');
    const asserted = source.indexOf('assertStrictPage(recorder');
    const catalogued = source.indexOf(catalogueCall);
    assert.ok(asserted > -1, `${name} must assert its landing page`);
    assert.ok(catalogued > -1, `${name}: could not find the catalogue call`);
    assert.ok(asserted < catalogued,
      `${name}: the landing page must be asserted BEFORE the catalogue, or its own startup errors go unread`);
  }
});

test('the tenth-surface audit folds its opening findings into the result', () => {
  // surface-audit opens ten surfaces in one run, so it cannot use one scoped
  // assertStrictPage; it snapshots before each open and attributes what happened
  // to that surface instead. Either shape is fine -- silence is not.
  const fs = require('node:fs');
  const path = require('node:path');
  const source = fs.readFileSync(path.join(__dirname, 'surface-audit-playwright-checks.js'), 'utf8');
  assert.match(source, /const beforeOpen = snapshotRecorder\(recorder\)/);
  assert.match(source, /const openingFindings = findingsSince\(recorder, beforeOpen/);
  assert.match(source, /failures: \[\.\.\.openingFindings, \.\.\.result\.failures\]/);
});

test('fragment hrefs are dropped, but an opener written href="#" keeps its route', async () => {
  const items = await catalogue([
    anchorDouble({ href: '#custom' }, 'Custom'),
    anchorDouble({ href: '#collapseClinical' }, 'Clinical'),
    anchorDouble({ href: '#' }, 'Bare'),
    // The common CARLOS opener shape: no destination in href, all of it in onclick.
    anchorDouble({ href: '#', onclick: "popupPage(600,900,'/carlos/admin/providerAdd')" }, 'Add Provider'),
  ]);
  assert.deepEqual(items.map((item) => item.text), ['Add Provider']);
  assert.equal(items[0].href, '');
  assert.equal(items[0].route, '/carlos/admin/providerAdd');
});

test('each item carries the document it was read from, for resolving its route', async () => {
  const items = await catalogue(
    [anchorDouble({ href: '#', onclick: "popup(500,700,'DemographicEdit?demographic_no=1')" }, 'Edit')],
    'http://carlos.test/carlos/demographic/demographicsearchresults.jsp',
  );
  assert.equal(items[0].baseURI, 'http://carlos.test/carlos/demographic/demographicsearchresults.jsp');
});

/*
 * A fake host page good enough to drive auditCatalogue without a browser.
 *
 * Every item is treated as one that acts IN PLACE: waitForURL settles by
 * rejecting (the page never leaves), which is the common case on the admin
 * surface and the case both tests below are about. onClick lets a test push a
 * browser finding at the moment the item is clicked, so findingsSince attributes
 * it to that item.
 */
/**
 * Run a page-side function against a fake `document`, so the production body is
 * what executes rather than a restatement of it in the double.
 */
function runInPage(fn, arg) {
  const previous = global.document;
  global.document = { body: { get innerHTML() { return runInPage.markup; } } };
  try {
    return fn(arg);
  } finally {
    if (previous === undefined) delete global.document; else global.document = previous;
  }
}

function fakeAuditPage(options = {}) {
  const waitForUrlTimeouts = [];
  const screenshots = [];
  let pending = 0;
  // The host page's markup, so openItem can tell an in-place action from a click
  // that did nothing. `actsInPlace` makes each click change it. A STRING, not a
  // length: openItem fingerprints the markup now, and a double that modelled
  // only its length could not tell a same-length replacement from no change --
  // which is the case the fingerprint exists for.
  let markup = 'x'.repeat(100);
  runInPage.markup = markup;
  const page = {
    url: () => 'http://127.0.0.1:8080/carlos/admin',
    locator(selector) {
      return {
        nth: (index) => ({
          textContent: async () => options.textFor(index),
          scrollIntoViewIfNeeded: async () => {},
          evaluate: async () => [],
          click: async () => {
            if (options.actsInPlace) { markup += 'y'; runInPage.markup = markup; }
            if (options.onClick) { options.onClick(index); }
          },
        }),
        first: () => ({ inputValue: async () => '' }),
        innerText: async () => 'a page with content',
        allTextContents: async () => [],
        evaluate: async () => false,
      };
    },
    // Two different callers evaluate against this page: openItem probes
    // document.body.innerHTML.length, csrfBootstrapFinding asks whether the
    // page reads the token. Answering `markup` to both made the CSRF probe see
    // a truthy value and report a finding for every item.
    // Two different callers evaluate against this page, and they are told apart
    // by what they ask for: openItem passes bodyFingerprint, csrfBootstrapFinding
    // asks whether the page reads the token. Answering the same value to both
    // made the CSRF probe see something truthy and report a finding per item.
    evaluate: async (fn, arg) => (String(fn).includes('document.body.innerHTML')
      ? runInPage(fn, arg)
      : false),
    waitForFunction: async (fn, arg) => {
      // openItem's predicate reads document.body.innerHTML in the page. Model
      // the DOM it reads rather than paraphrasing what the predicate does, so
      // the REAL function under test is what runs.
      const result = runInPage(fn, arg);
      if (result) { return { jsonValue: async () => result }; }
      throw new Error('timeout');
    },
    async screenshot({ path: outputPath }) { screenshots.push(outputPath); },
    waitForURL(predicate, waitOptions) {
      waitForUrlTimeouts.push(waitOptions.timeout);
      pending += 1;
      // Settle on a COMPRESSED clock so the test does not sit through the real
      // wait. What is asserted is the timeout the audit ASKED FOR, which is the
      // thing the fix changes; the fake's own delay is irrelevant to that.
      return new Promise((_resolve, reject) => {
        setTimeout(() => { pending -= 1; reject(new Error('no navigation')); }, 1);
      });
    },
    waitForLoadState: async () => {},
    goBack: async () => {},
  };
  return {
    page, waitForUrlTimeouts, screenshots, pendingWaiters: () => pending,
  };
}

test('a click that navigates nowhere stops waiting after the navigation-start bound', async () => {
  // waitForURL used to be armed with the FULL per-item timeout while a separate
  // settle timer ended the race at 4s. Every in-place item -- most of the admin
  // surface -- therefore left a live waiter on the page for another 16s whose
  // result nothing reads, and a long sweep ran several of them at once. The
  // bound belongs on waitForURL itself.
  const { auditCatalogue } = require('./lib/playwright-link-audit');
  const items = [{
    text: 'Search', index: 0, selector: 'a', href: '/search', opensPopup: false,
  }];
  // actsInPlace: this test is about the navigation-wait bound, so the item is
  // one that legitimately acts in place rather than an inert one.
  const fake = fakeAuditPage({ textFor: () => 'Search', actsInPlace: true });
  const result = await auditCatalogue({
    context: { pages: () => [] },
    hostPage: fake.page,
    items,
    recorder: createRecorder(),
    labelPrefix: 'admin',
    timeout: 20000,
  });
  assert.deepEqual(result.opened, ['Search']);
  assert.deepEqual(fake.waitForUrlTimeouts, [4000],
    'the navigation wait must carry NAVIGATION_START_TIMEOUT, not the item timeout');
  assert.equal(fake.pendingWaiters(), 0, 'no navigation waiter may outlive the item it belongs to');
});

test('the navigation-start bound never exceeds the item timeout', async () => {
  const { auditCatalogue } = require('./lib/playwright-link-audit');
  const fake = fakeAuditPage({ textFor: () => 'Search', actsInPlace: true });
  await auditCatalogue({
    context: { pages: () => [] },
    hostPage: fake.page,
    items: [{
      text: 'Search', index: 0, selector: 'a', href: '/search', opensPopup: false,
    }],
    recorder: createRecorder(),
    labelPrefix: 'admin',
    timeout: 1500,
  });
  assert.deepEqual(fake.waitForUrlTimeouts, [1500],
    'a caller asking for less than 4s must not be given more');
});

test('two items with the same label get two screenshots, not one overwritten', async () => {
  // catalogueLinks keeps same-text items apart by index on purpose (two admin
  // entries routinely share a label and point at different routes). The
  // screenshot name was built from the label alone, so the second failure
  // overwrote the first and that item's evidence was gone from the artifacts.
  const fs = require('node:fs');
  const os = require('node:os');
  const path = require('node:path');
  const { auditCatalogue } = require('./lib/playwright-link-audit');
  const screenshotDir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-audit-'));
  const recorder = createRecorder();
  const fake = fakeAuditPage({
    textFor: () => 'Manage Billing Form',
    actsInPlace: true,
    onClick: (index) => { recorder.pageErrors.push({ text: `ReferenceError from anchor ${index}` }); },
  });
  const items = [
    {
      text: 'Manage Billing Form', index: 4, selector: 'a', href: '/billing/form', opensPopup: false,
    },
    {
      text: 'Manage Billing Form', index: 9, selector: 'a', href: '/billing/other', opensPopup: false,
    },
  ];
  const result = await auditCatalogue({
    context: { pages: () => [] },
    hostPage: fake.page,
    items,
    recorder,
    labelPrefix: 'admin',
    timeout: 1000,
    screenshotDir,
  });
  assert.equal(result.failures.length, 2, 'both items must report their own finding');
  assert.equal(fake.screenshots.length, 2);
  assert.equal(new Set(fake.screenshots).size, 2,
    `both screenshots landed on the same file: ${fake.screenshots.join(', ')}`);
  for (const item of items) {
    assert.ok(fake.screenshots.some((name) => path.basename(name).startsWith(`admin-${item.index}-`)),
      `no screenshot is attributable to item ${item.index}: ${fake.screenshots.join(', ')}`);
  }
  fs.rmSync(screenshotDir, { recursive: true, force: true });
});

test('a same-tab surface that goes nowhere fails instead of auditing the schedule', async () => {
  // openSurface's non-popup branch armed its load-state waits AFTER the click,
  // against the schedule's own already-loaded document, and asserted no
  // navigation at all. A broken or in-place handler therefore returned the
  // schedule page; catalogueLinks then catalogued the SCHEDULE's links and
  // surface.minimum was satisfied by the schedule's own navigation, so the
  // surface reported a clean audit without ever being opened.
  const { openSurface } = require('./surface-audit-playwright-checks');
  const surface = {
    name: 'same-tab-surface',
    title: 'Same Tab Surface',
    entry: { selector: '#sameTab', popup: false },
  };
  // A control whose click does nothing at all -- the broken handler.
  const inert = {
    count: async () => 1,
    scrollIntoViewIfNeeded: async () => {},
    click: async () => {},
  };
  const schedulePage = {
    url: () => 'http://127.0.0.1:8080/carlos/provider/providercontrol',
    locator: () => ({ first: () => inert }),
    mainFrame: () => ({}),
    waitForEvent: () => new Promise((_r, reject) => {
      setTimeout(() => reject(new Error('no navigation')), 1);
    }),
    waitForLoadState: async () => {},
  };
  await assert.rejects(
    () => openSurface({}, schedulePage, surface, null, 50),
    /without navigating|did not take the schedule anywhere/,
    'a click that navigates nothing must fail the surface, not hand back the schedule',
  );
});

test('a same-tab surface that only reloads the schedule is not treated as opened', async () => {
  // framenavigated alone is satisfied by a same-address reload, which leaves
  // the audit on the schedule just as surely as no navigation at all.
  const { openSurface } = require('./surface-audit-playwright-checks');
  const surface = {
    name: 'same-tab-surface',
    title: 'Same Tab Surface',
    entry: { selector: '#sameTab', popup: false },
  };
  const control = {
    count: async () => 1,
    scrollIntoViewIfNeeded: async () => {},
    click: async () => {},
  };
  const schedulePage = {
    url: () => 'http://127.0.0.1:8080/carlos/provider/providercontrol',
    locator: () => ({ first: () => control }),
    mainFrame: () => ({}),
    waitForEvent: async () => ({}),
    waitForLoadState: async () => {},
  };
  await assert.rejects(
    () => openSurface({}, schedulePage, surface, null, 50),
    /did not take the schedule anywhere/,
    'a same-address reload must not count as opening the surface',
  );
});

test('an opener written as a javascript: href is catalogued, not dropped', async () => {
  // 256 anchors across the webapp write their opener in the href rather than an
  // onclick -- five in admin.jsp alone. They carry no onclick, so reading
  // openers from onclick alone found no route; hasRealHref rejects javascript:
  // (rightly, it is not a destination); and the anchor fell out of the
  // catalogue entirely. The audits then reported a complete sweep of a surface
  // they had never opened part of.
  const items = await catalogue([
    anchorDouble({ href: 'javascript: popupPage( 500, 900, "/carlos/quickBillingBC");' }, 'Quick Billing'),
    anchorDouble({ href: 'javascript: location.href="/carlos/plain"' }, 'Same Tab'),
  ]);
  assert.equal(items.length, 2, 'both javascript: openers must be catalogued');

  const [popup, sameTab] = items;
  assert.equal(popup.text, 'Quick Billing');
  assert.equal(popup.route, '/carlos/quickBillingBC');
  assert.equal(popup.opensPopup, true, 'popupPage in a javascript: href still opens a popup');
  assert.equal(popup.href, '', 'a javascript: href is not a destination to navigate to');

  assert.equal(sameTab.route, '/carlos/plain');
  assert.equal(sameTab.opensPopup, false);
});

test('a javascript: href with no route in it is still not catalogued', async () => {
  // The scheme alone is not a reason to keep an anchor: href="javascript:void(0)"
  // with no onclick goes nowhere, and cataloguing it would put an item in the
  // sweep that can only ever be reported as "opened" without opening anything.
  assert.deepEqual(await catalogue([anchorDouble({ href: 'javascript:void(0)' }, 'Inert')]), []);
});

test('an item whose click does nothing is a finding, not an opened page', async () => {
  // The host page's body is non-empty whatever the click did, so an item that
  // neither navigated nor opened a popup nor changed anything was counted as
  // opened -- and an inert or broken control could make up the per-surface
  // minimum on its own.
  //
  // Navigation is deliberately NOT the test here, unlike the surface audit:
  // plenty of admin items legitimately inject a panel in place. The test is
  // whether anything happened at all.
  const { auditCatalogue } = require('./lib/playwright-link-audit');
  const fake = fakeAuditPage({ textFor: () => 'Inert Control' });
  const result = await auditCatalogue({
    context: { pages: () => [] },
    hostPage: fake.page,
    items: [{
      text: 'Inert Control', index: 0, selector: 'a', href: '/x', opensPopup: false,
    }],
    recorder: createRecorder(),
    labelPrefix: 'admin',
    timeout: 1000,
  });
  assert.deepEqual(result.opened, [], 'a click that did nothing must not count as an opened page');
  assert.equal(result.failures.length, 1);
  assert.match(result.failures[0], /clicking it did nothing/);
});

/**
 * A popup double: enough of a Playwright page for the audit to read it, probe
 * it and close it.
 *
 * @param body what body.innerText returns -- the destination's content
 */
function fakePopup(body) {
  const state = { closed: false, listeners: [] };
  state.page = {
    url: () => 'http://127.0.0.1:8080/carlos/admin/popup',
    locator: () => ({ innerText: async () => body,
      allTextContents: async () => /^HTTP Status/.test(body) ? [body] : [],
      first: () => ({ count: async () => 0 }), count: async () => 0 }),
    evaluate: async () => false,
    waitForLoadState: async () => {},
    on: (event, handler) => { state.listeners.push(event); void handler; },
    close: async () => { state.closed = true; },
  };
  return state;
}

test('an item that opens an unclassified popup is not reported as inert', async () => {
  // Several CARLOS handlers reach window.open through a helper catalogueLinks'
  // pattern does not name. Those clicks leave the host page untouched, so
  // without counting the context's new page they would trade a false pass for a
  // false failure -- the item works, and the audit would call it broken.
  const { auditCatalogue } = require('./lib/playwright-link-audit');
  const popup = fakePopup('a popup with content');
  const pages = [{}];
  const fake = fakeAuditPage({
    textFor: () => 'Hidden Opener',
    // The click is what opens the popup.
    onClick: () => { pages.push(popup.page); },
  });
  const result = await auditCatalogue({
    context: { pages: () => pages },
    hostPage: fake.page,
    items: [{
      text: 'Hidden Opener', index: 0, selector: 'a', href: '/x', opensPopup: false,
    }],
    recorder: createRecorder(),
    labelPrefix: 'admin',
    timeout: 1000,
  });
  assert.equal(pages.length, 2, 'the double must actually have opened a page, or this test proves nothing');
  assert.deepEqual(result.failures, []);
  assert.deepEqual(result.opened, ['Hidden Opener']);
  // THE POPUP IS THE DESTINATION. Counting it only as evidence that something
  // happened, then auditing the untouched host page, passed every uncatalogued
  // opener no matter what its popup contained -- and left the page open.
  assert.ok(popup.listeners.length > 0, 'the popup must be wired for strict diagnostics, not just counted');
  assert.equal(popup.closed, true, 'the popup must be closed, or a long sweep leaks one page per opener');
});

test('a broken popup from an unclassified opener is a failure, not a clean host page', async () => {
  const { auditCatalogue } = require('./lib/playwright-link-audit');
  const popup = fakePopup('HTTP Status 500 - Internal Server Error');
  const pages = [{}];
  const fake = fakeAuditPage({
    textFor: () => 'Hidden Opener',
    onClick: () => { pages.push(popup.page); },
  });
  const result = await auditCatalogue({
    context: { pages: () => pages },
    hostPage: fake.page,
    items: [{
      text: 'Hidden Opener', index: 0, selector: 'a', href: '/x', opensPopup: false,
    }],
    recorder: createRecorder(),
    labelPrefix: 'admin',
    timeout: 1000,
  });
  assert.deepEqual(result.opened, []);
  assert.deepEqual(result.failures, ['Hidden Opener: audit destination rendered an error page']);
  assert.equal(popup.closed, true);
});

test('a blank popup from an unclassified opener is a failure too', async () => {
  const { auditCatalogue } = require('./lib/playwright-link-audit');
  const popup = fakePopup('   ');
  popup.page.url = () => 'http://127.0.0.1:8080/carlos/admin/popup?patient=private#fragment';
  const pages = [{}];
  const fake = fakeAuditPage({
    textFor: () => 'Hidden Opener',
    onClick: () => { pages.push(popup.page); },
  });
  const result = await auditCatalogue({
    context: { pages: () => pages },
    hostPage: fake.page,
    items: [{
      text: 'Hidden Opener', index: 0, selector: 'a', href: '/x', opensPopup: false,
    }],
    recorder: createRecorder(),
    labelPrefix: 'admin',
    timeout: 1000,
  });
  assert.deepEqual(result.failures, [
    'Hidden Opener: audit destination rendered a blank page (http://127.0.0.1:8080/carlos/admin/popup)',
  ]);
});

test('the administration shell keeps its route in rel, and that is catalogued', async () => {
  // 124 anchors in the administration left nav are written
  //   <a href='javascript:void(0);' class="xlink" rel="<ctx>/admin/UnLock">
  // and the .xlink handler (leftNav.jspf:906) reads $(this).attr('rel') and
  // loads it into an iframe. href gives nothing -- void(0) has no route -- and
  // there is no onclick, so every one of those was dropped: admin-index-links
  // swept the Administration panel with its primary navigation missing.
  const items = await catalogue([
    anchorDouble({ href: 'javascript:void(0);', rel: '/carlos/admin/UnLock' }, 'Unlock Accounts'),
    anchorDouble({ href: 'javascript:void(0);', rel: '/carlos/admin/ProviderRole' }, 'Provider Roles'),
  ]);
  assert.deepEqual(items.map((item) => [item.text, item.route]), [
    ['Unlock Accounts', '/carlos/admin/UnLock'],
    ['Provider Roles', '/carlos/admin/ProviderRole'],
  ]);
});

test('an ordinary rel keyword is not mistaken for a route', async () => {
  // rel is a standard HTML attribute. Treating every value as a route would put
  // an item in the catalogue for every noopener link on the page, each of them
  // then reported as a route that cannot be reached.
  const items = await catalogue([
    anchorDouble({ href: 'javascript:void(0);', rel: 'noopener' }, 'Noopener'),
    anchorDouble({ href: 'javascript:void(0);', rel: 'noreferrer nofollow' }, 'Nofollow'),
    anchorDouble({ href: 'javascript:void(0);', rel: 'stylesheet' }, 'Stylesheet'),
  ]);
  assert.deepEqual(items, []);
});

test('an onclick route still wins over rel when both are present', async () => {
  // rel is the fallback, not the override: an anchor carrying both is driven by
  // its handler, and the handler reads the onclick.
  const items = await catalogue([
    anchorDouble({
      href: '#',
      onclick: "popupPage(600,900,'/carlos/admin/fromOnclick')",
      rel: '/carlos/admin/fromRel',
    }, 'Both'),
  ]);
  assert.equal(items[0].route, '/carlos/admin/fromOnclick');
});

test('an in-place destination is read from the container, not from the shell around it', async () => {
  // The Administration shell loads a .contentLink route into #dynamic-content
  // by AJAX and an .xlink route into an iframe inside it. The host body still
  // holds the whole shell either way, so reading document.body found plenty of
  // text no matter what came back -- a blank or error destination passed as an
  // opened item.
  const { auditCatalogue } = require('./lib/playwright-link-audit');
  const shellText = 'Administration  Providers  Billing  Reports';
  const panel = { text: '', frames: 0 };
  const page = {
    url: () => 'http://127.0.0.1:8080/carlos/administration',
    locator: (selector) => {
      if (selector === '#dynamic-content') {
        return {
          first: () => ({
            count: async () => 1,
            innerText: async () => panel.text,
            locator: () => ({
              first: () => ({
                count: async () => panel.frames,
                contentFrame: () => ({ locator: () => ({ innerText: async () => panel.text }) }),
              }),
            }),
          }),
        };
      }
      return {
        nth: () => ({
          textContent: async () => 'Broken Item',
          scrollIntoViewIfNeeded: async () => {},
          evaluate: async () => [],
          click: async () => { panel.text = ''; },
        }),
        first: () => ({ inputValue: async () => '' }),
        innerText: async () => shellText,
        evaluate: async () => false,
      };
    },
    evaluate: async (fn) => (String(fn).includes('innerHTML.length') ? 1 : false),
    waitForFunction: async () => true,
    waitForURL: () => new Promise((_r, reject) => { setTimeout(() => reject(new Error('none')), 1); }),
    waitForLoadState: async () => {},
    goBack: async () => {},
  };
  const result = await auditCatalogue({
    context: { pages: () => [] },
    hostPage: page,
    items: [{
      text: 'Broken Item', index: 0, selector: 'a', route: '/carlos/admin/x', opensPopup: false,
    }],
    recorder: createRecorder(),
    labelPrefix: 'admin',
    inPlaceTarget: '#dynamic-content',
    timeout: 500,
  });
  assert.deepEqual(result.opened, [], 'a blank panel must not count as an opened page');
  assert.equal(result.failures.length, 1);
  assert.match(result.failures[0], /rendered a blank page/);
});

/*
 * resolveControl(): the three strategies the schedule really uses.
 *
 * Review noted this engine drives ten surfaces with no unit coverage of its
 * control resolution, while everything around it is pinned. The strategies are
 * not interchangeable -- a label regex that is end-anchored stops matching the
 * moment <oscar:newLab> appends its "<sup>N</sup>" count, and the title
 * strategy exists only because CSS has no attribute-regex -- so each gets a
 * case here.
 */
test('a selector-strategy surface resolves to the first match of its selector', async () => {
  const { resolveControl } = require('./surface-audit-playwright-checks');
  const calls = [];
  const page = {
    locator: (selector) => { calls.push(selector); return { first: () => ({ selector }) }; },
  };
  const control = await resolveControl(page, { entry: { selector: '#inboxLink', popup: true } });
  assert.deepEqual(calls, ['#inboxLink']);
  assert.equal(control.selector, '#inboxLink');
});

test('a label-strategy surface matches on text that carries a live count beside it', async () => {
  // <oscar:newLab> appends "<sup>3</sup>" inside the anchor, so "Inbox" becomes
  // "Inbox3" the moment a lab is waiting. An end-anchored regex would stop
  // finding the control exactly when the clinic has results to read.
  const { resolveControl } = require('./surface-audit-playwright-checks');
  let filterArg = null;
  const page = {
    locator: () => ({
      filter: (options) => { filterArg = options; return { first: () => ({ matched: true }) }; },
    }),
  };
  const entry = { label: /^\s*Inbox/i, popup: true };
  const control = await resolveControl(page, { entry });
  assert.equal(control.matched, true);
  assert.equal(filterArg.hasText, entry.label);
  assert.ok(entry.label.test('Inbox3'), 'the manifest pattern must survive a live count');
  assert.ok(entry.label.test('  Inbox '));
});

test('a title-strategy surface addresses the anchor by position, never by guessing', async () => {
  // CSS has no attribute-regex, so the titles are read once and the match is
  // addressed by its index in the SAME list -- not by clicking whatever came
  // first, which is how an icon-only control gets confused with another.
  const { resolveControl } = require('./surface-audit-playwright-checks');
  const titles = ['Open the schedule', 'Edit your personal setting', 'Scratch pad'];
  const page = {
    $$eval: async () => titles,
    locator: (selector) => ({ nth: (index) => ({ selector, index }) }),
  };
  const control = await resolveControl(page, { entry: { title: /Edit your personal setting/i, popup: true } });
  assert.equal(control.index, 1, 'the index must be the position in the list the titles came from');
  assert.equal(control.selector, 'a[title]');
});

test('a title-strategy surface that matches nothing resolves to null, not to the first anchor', async () => {
  // The null is what openSurface turns into a SkipCheck (optional) or a
  // failure (required). Returning a locator here would click something
  // arbitrary and report the wrong surface as opened.
  const { resolveControl } = require('./surface-audit-playwright-checks');
  const page = {
    $$eval: async () => ['Open the schedule', 'Scratch pad'],
    locator: () => ({ nth: () => ({ wrong: true }) }),
  };
  assert.equal(await resolveControl(page, { entry: { title: /nothing matches this/i, popup: true } }), null);
});

test('the per-surface limit bounds attempts, not successes', () => {
  // `opened` counts only items that opened cleanly, so with SURFACE_LIMIT=1 a
  // first item that failed or was skipped left the loop running through the
  // whole catalogue -- the opposite of what a budget is for, and it turns a
  // quick diagnostic run into the full sweep it was meant to avoid.
  const source = require('node:fs').readFileSync(require.resolve('./lib/playwright-link-audit'), 'utf8');
  const audit = source.slice(source.indexOf('async function auditCatalogue'));
  const body = audit.slice(0, audit.indexOf('\n}\n'));
  assert.match(body, /let attempted = 0;/);
  assert.match(body, /if \(limit && attempted >= limit\)/);
  assert.ok(!/opened\.length >= limit/.test(body),
    'a failed or skipped item still consumes the budget');
  // And the counter increments before the item is processed, or a throw would
  // let the same item be retried against the budget forever.
  assert.ok(body.indexOf('attempted += 1;') < body.indexOf('target = await openItem'));
});

test('the browser-side CSRF audit leaves the shared helper alone, like the static one', () => {
  // It briefly judged CarlosAjax callers, mirroring the static audit's widening
  // that produced issue #3665 finding 10. The helper sends with XMLHttpRequest
  // so CSRFGuard's script equips every send with the token header; a page that
  // only calls it has nothing to bootstrap, and reporting it would send a
  // maintainer to add an include the page does not need. The two halves must
  // agree, or a surface audit fails on a page the static audit passes.
  const source = require('node:fs').readFileSync(require.resolve('./lib/playwright-link-audit'), 'utf8');
  const finding = source.slice(source.indexOf('async function csrfBootstrapFinding'));
  const body = finding.slice(0, finding.indexOf('\n}\n'));
  assert.doesNotMatch(body, /matchAll\(\/\\bCarlosAjax/, 'the probe must not scan for helper calls');
  assert.match(body, /CarlosAjax/, 'the probe must say why the helper is out of scope');
  assert.match(body, /CSRF-TOKEN[^\n]*\n?[^\n]*fetch/, 'the rule\'s own case, a page reading the token for its own fetch/XHR, stays');
});

/*
 * SAME LENGTH, DIFFERENT PANEL.
 *
 * The in-place test compared document.body.innerHTML.length before and after
 * the click. The Administration shell swaps one templated panel for another
 * inside #dynamic-content, and two templates of the same size compare equal --
 * so a working item read as "clicking it did nothing" and was reported broken.
 * Length alone can only ever notice a change that also changes the size.
 */
const { bodyFingerprint } = require('./lib/playwright-link-audit');

test('two bodies of the same length but different content fingerprint differently', () => {
  const a = runInPageWith('<div>Provider Roles</div>', () => bodyFingerprint(null));
  const b = runInPageWith('<div>Provider Rules</div>', () => bodyFingerprint(null));
  assert.equal('<div>Provider Roles</div>'.length, '<div>Provider Rules</div>'.length,
    'the two panels must be the same length, or this test proves nothing');
  assert.notEqual(a, b);
});

test('an unchanged body reports no change, and a changed one reports the new fingerprint', () => {
  const before = runInPageWith('<div>panel</div>', () => bodyFingerprint(null));
  assert.equal(runInPageWith('<div>panel</div>', () => bodyFingerprint(before)), null,
    'nothing changed, so the predicate must stay falsy and waitForFunction must keep waiting');
  const after = runInPageWith('<div>other</div>', () => bodyFingerprint(before));
  assert.ok(after && after !== before);
});

test('a missing previous fingerprint reads the current one rather than comparing', () => {
  // openItem calls this with null to take the before-value. Returning null there
  // would make markupBefore null and skip the in-place test entirely.
  for (const previous of [null, undefined]) {
    assert.match(runInPageWith('<div>panel</div>', () => bodyFingerprint(previous)), /^\d+:\d+$/);
  }
});

test('an item that swaps in a same-length panel is not reported as inert', async () => {
  const { auditCatalogue } = require('./lib/playwright-link-audit');
  const fake = fakeAuditPage({
    textFor: () => 'Provider Roles',
    // Replace the markup with content of exactly the same length.
    onClick: () => { runInPage.markup = 'z'.repeat(runInPage.markup.length); },
  });
  // A STABLE list, as Playwright's own pages() returns: openItem asks which page
  // is new by identity, so a double handing back a fresh object each call would
  // claim a popup appeared on every click.
  const pages = [{}];
  const result = await auditCatalogue({
    context: { pages: () => pages },
    hostPage: fake.page,
    items: [{
      text: 'Provider Roles', index: 0, selector: 'a', href: '/x', opensPopup: false,
    }],
    recorder: createRecorder(),
    labelPrefix: 'admin',
    timeout: 1000,
  });
  assert.deepEqual(result.failures, [],
    'a same-length panel swap is a working item; the length-only test called it broken');
  assert.deepEqual(result.opened, ['Provider Roles']);
});

/** Run a page-side function against a body carrying this markup. */
function runInPageWith(markup, fn) {
  const previous = runInPage.markup;
  runInPage.markup = markup;
  try {
    return runInPage(fn);
  } finally {
    runInPage.markup = previous;
  }
}


test('hidden audit entries are revealed through outer controls before the chart hover menu', async () => {
  const { revealAuditLink } = require('./lib/playwright-link-audit');
  const events = [];
  const page = { locator: selector => {
    assert.equal(selector, 'a, button');
    return { nth: index => ({
      evaluate: async () => `control-${index}`,
      click: async () => events.push(`click ${index}`),
      hover: async () => events.push(`hover ${index}`),
    }) };
  } };
  await revealAuditLink(page, { evaluate: async () => [{ index: 3, hover: false, markup: 'control-3' }, { index: 9, hover: true, markup: 'control-9' }] }, 100);
  assert.deepEqual(events, ['click 3', 'hover 9']);
});


test('menu reveal refuses to click a different control after the page changes', async () => {
  const { revealAuditLink } = require('./lib/playwright-link-audit');
  let clicked = false;
  const page = { locator: () => ({ nth: () => ({
    evaluate: async () => '<button>Delete</button>',
    click: async () => { clicked = true; },
  }) }) };
  await assert.rejects(revealAuditLink(page, {
    evaluate: async () => [{ index: 3, hover: false, markup: '<button>Expand</button>' }],
  }, 100), /refusing to click a different control/);
  assert.equal(clicked, false);
});


test('iframe destination uses the synchronous FrameLocator and preserves blank/error results', async () => {
  const { destinationText } = require('./lib/playwright-link-audit');
  for (const text of ['Actual iframe destination', '', 'HTTP Status 500']) {
    const iframe = {
      count: async () => 1,
      contentFrame: () => ({ locator: selector => {
        assert.equal(selector, 'body');
        return { innerText: async () => text };
      } }),
    };
    const panel = {
      count: async () => 1,
      innerText: async () => 'Shell text must never hide the iframe',
      locator: selector => { assert.equal(selector, 'iframe'); return { first: () => iframe }; },
    };
    const page = { locator: selector => { assert.equal(selector, '#dynamic-content'); return { first: () => panel }; } };
    assert.equal(await destinationText({ page, isPopup: false }, '#dynamic-content', 100), text);
  }
});

test('a missing required in-place container cannot pass using shell text', async () => {
  const { destinationText } = require('./lib/playwright-link-audit');
  const url = 'http://localhost/carlos/administration';
  const page = {
    url: () => url,
    locator: () => ({ first: () => ({ count: async () => 0 }),
      innerText: async () => 'Administration navigation and header' }),
  };
  await assert.rejects(destinationText({ page, isPopup: false, cameFrom: url },
    '#dynamic-content', 100), /required destination container/);
});

for (const [url, text, error] of [
  ['http://localhost/carlos/administration#panel', 'Administration shell', /required destination container/],
  ['http://localhost/carlos/report', 'Report destination', null],
  ['http://localhost/carlos/report', 'HTTP Status 500', /rendered an error page/],
]) {
  test(`missing shell panel handles navigation to ${url} with ${text}`, async () => {
    const { destinationText } = require('./lib/playwright-link-audit');
    const page = { url: () => url, locator: () => ({
      first: () => ({ count: async () => 0 }), innerText: async () => text,
      allTextContents: async () => /^HTTP Status/.test(text) ? [text] : [],
    }) };
    const result = destinationText({ page, isPopup: false,
      cameFrom: 'http://localhost/carlos/administration' }, '#dynamic-content', 100);
    if (error) await assert.rejects(result, error);
    else assert.equal(await result, text);
  });
}

test('plain current-document links are skipped without inflating destination coverage', async () => {
  const f = fakeAuditPage({ textFor: () => 'Current page', onClick: () => { throw new Error('self-link was clicked'); } });
  const result = await auditCatalogue({ context: {}, hostPage: f.page,
    items: [{ index: 0, text: 'Current page', href: f.page.url(), hasClickHandler: false }],
    recorder: createRecorder(), labelPrefix: 'self-link', timeout: 20 });
  assert.deepEqual(result, { opened: [], skipped: 1, failures: [] });
});

test('current-document exclusion preserves handlers, popups and different destinations', () => {
  const { isCurrentDocumentLink } = require('./lib/playwright-link-audit');
  const host = 'https://example.invalid/carlos/view?id=1';
  const item = { href: 'view?id=1', baseURI: host, hasClickHandler: false };
  assert.equal(isCurrentDocumentLink(item, host), true);
  for (const changed of [{ hasClickHandler: true }, { opensPopup: true }, { route: '/action' },
    { href: 'view?id=2' }, { href: '/elsewhere' }, { href: 'http://[' }]) {
    assert.equal(isCurrentDocumentLink({ ...item, ...changed }, host), false);
  }
});


test('JavaScript-encoded query separators resolve to the URL the browser opens', async () => {
  const items = await catalogue([
    anchorDouble({ href: '#', onclick: String.raw`popupPage(600,900,'/carlos/messenger/DisplayMessages?providerNo=999998\x26userName=Test')` }, 'Messages'),
    anchorDouble({ href: '#', onclick: String.raw`window.open('/carlos/encounter/IncomingConsultation?providerNo=999998\u0026userName=Test')` }, 'Consultations'),
    anchorDouble({ href: String.raw`javascript:window.open('/carlos/documentManager/ViewDocumentReport?function=providers\x26functionid=999998')` }, 'Documents'),
  ]);
  assert.equal(items[0].route, '/carlos/messenger/DisplayMessages?providerNo=999998&userName=Test');
  assert.equal(items[1].route, '/carlos/encounter/IncomingConsultation?providerNo=999998&userName=Test');
  assert.equal(items[2].route, '/carlos/documentManager/ViewDocumentReport?function=providers&functionid=999998');
});


for (const [literal, expected] of [
  [String.raw`'/carlos/foo\x2fbar'`, '/carlos/foo/bar'],
  [String.raw`'foo\x2Fbar'`, 'foo/bar'],
  [String.raw`'/carlos/O\'Reilly'`, "/carlos/O'Reilly"],
  [String.raw`'/carlos/report?q=\X26\U0026'`, '/carlos/report?q=X26U0026'],
  [String.raw`'\u002fcarlos\x2freport'`, '/carlos/report'],
]) {
  test(`route extraction decodes the complete literal ${literal}`, async () => {
    const items = await catalogue([anchorDouble({href: '#', onclick: `popup(${literal}, '_blank')`}, 'Open')]);
    assert.equal(items[0].route, expected);
  });
}


for (const [literal, expected] of [
  [String.raw`'/carlos\u{2f}report'`, '/carlos/report'],
  [String.raw`'\u{0000002F}carlos/report'`, '/carlos/report'],
  [String.raw`'/carlos/report?q=\u{1F600}'`, '/carlos/report?q=😀'],
]) {
  test(`route extraction decodes Unicode code-point literal ${literal}`, async () => {
    const items = await catalogue([anchorDouble({href: '#', onclick: `popup(${literal}, '_blank')`}, 'Open')]);
    assert.equal(items[0].route, expected);
  });
}

test('an invalid Unicode code point fails the audit instead of inventing a route', async () => {
  await assert.rejects(() => catalogue([anchorDouble({
    href: '#', onclick: String.raw`popup('/carlos/\u{110000}')`,
  }, 'Open')]), RangeError);
});

test('popup teardown awaits its cleanup and still closes the popup if cleanup fails', async () => {
  for (const failCleanup of [false, true]) {
    const popup = fakePopup('a chart destination');
    const pages = [{}];
    const fake = fakeAuditPage({ textFor: () => 'Chart', onClick: () => { pages.push(popup.page); } });
    let cleaned = false;
    const audit = auditCatalogue({
      context: { pages: () => pages }, hostPage: fake.page,
      items: [{ text: 'Chart', index: 0, selector: 'a', href: '/x', opensPopup: false }],
      recorder: createRecorder(), labelPrefix: 'master', timeout: 1000,
      async beforePopupClose(page) {
        assert.equal(page, popup.page);
        await new Promise(resolve => setImmediate(resolve));
        assert.equal(popup.closed, false, 'the chart must remain alive until its release finishes');
        cleaned = true;
        if (failCleanup) throw new Error('Release failed');
      },
    });
    if (failCleanup) await assert.rejects(audit, /Release failed/);
    else assert.deepEqual((await audit).failures, []);
    assert.equal(cleaned, true);
    assert.equal(popup.closed, true);
  }
});

function popupRefreshFixture({registered = true, status = 200} = {}) {
  const vm = require('node:vm');
  const deferred = () => {
    let resolve;
    const promise = new Promise(done => { resolve = done; });
    return {promise, resolve};
  };
  const response = deferred(); const body = deferred(); const detached = deferred(); const retired = deferred();
  const window = {name: 'formWindow', openWindows: {}, reloadWindows: {}};
  if (registered) {
    window.openWindows.formWindow = {closed: false};
    window.reloadWindows.formWindow = '/carlos/encounter/displayForms?demographicNo=123';
    window.reloadWindows.formWindowdiv = 'forms';
  }
  const state = {armed: false, disposed: 0, domWaits: 0, predicate: null};
  const previous = {isConnected: true, dispose: async () => { state.disposed++; }};
  const document = {baseURI: 'https://fixture.invalid/carlos/', getElementById: id => id === 'forms' ? {children: [{}]} : null};
  const evaluate = (fn, argument) => vm.runInNewContext(`(${fn.toString()})(argument)`, {window, document, URL, argument});
  const chart = {
    evaluate: async (fn, argument) => evaluate(fn, argument),
    locator(selector) {
      assert.equal(selector, 'id=forms');
      return {locator: () => ({first: () => ({elementHandle: async () => previous})})};
    },
    waitForResponse(predicate) { state.armed = true; state.predicate = predicate; return response.promise; },
    async waitForFunction(fn, argument) {
      state.domWaits++;
      await (argument === previous ? detached.promise : retired.promise);
      assert.equal(evaluate(fn, argument), true);
    },
  };
  const popup = {isClosed: () => false, evaluate: async fn => evaluate(fn)};
  const request = (method = 'POST', url = 'https://fixture.invalid/carlos/encounter/displayForms?demographicNo=123') => ({
    request: () => ({method: () => method}), url: () => url,
    status: () => status, finished: () => body.promise,
  });
  return {chart, popup, state, request, response, body, detached, retired, previous, window};
}

test('chart popup refresh waits for its exact response, DOM replacement and retired close callback before the next link', async () => {
  const fixture = popupRefreshFixture();
  const watcher = await watchPopupModuleRefresh(fixture.chart, fixture.popup, 1000);
  assert.equal(fixture.state.armed, true, 'Response observation must precede popup closure');
  assert.equal(fixture.state.predicate(fixture.request()), true);
  assert.equal(fixture.state.predicate(fixture.request('GET')), false);
  assert.equal(fixture.state.predicate(fixture.request('POST', 'https://fixture.invalid/carlos/encounter/displayForms?demographicNo=456')), false);
  let complete = false;
  watcher.settled.then(() => { complete = true; });
  fixture.response.resolve(fixture.request());
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(complete, false, 'Headers alone do not finish the refresh');
  fixture.body.resolve();
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(complete, false, 'An old attached module cannot be resolved for the next click');
  fixture.previous.isConnected = false;
  fixture.detached.resolve();
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(complete, false, 'The close callback must finish removing its registered window');
  delete fixture.window.openWindows.formWindow;
  delete fixture.window.reloadWindows.formWindow;
  fixture.retired.resolve();
  await watcher.settled;
  assert.equal(complete, true);
  assert.equal(fixture.state.disposed, 1);
});

test('chart popup refresh reports an unsuccessful response without retrying or accepting replacement markup', async () => {
  const fixture = popupRefreshFixture({status: 500});
  const watcher = await watchPopupModuleRefresh(fixture.chart, fixture.popup, 1000);
  fixture.response.resolve(fixture.request()); fixture.body.resolve();
  await assert.rejects(watcher.settled, /module refresh failed/);
  assert.equal(fixture.state.domWaits, 0);
  assert.equal(fixture.state.disposed, 1);
});

test('unregistered and already closed popups do not invent a module refresh', async () => {
  const fixture = popupRefreshFixture({registered: false});
  assert.equal(await watchPopupModuleRefresh(fixture.chart, fixture.popup, 1000), null);
  assert.equal(await watchPopupModuleRefresh(fixture.chart, {isClosed: () => true}, 1000), null);
  assert.equal(fixture.state.armed, false);
  assert.equal(fixture.state.disposed, 0);
});

function identityAnchor(text, attributes, module = 'docs', navbar = 'leftNavBar') {
  return {
    textContent: text, attributes: { ...attributes }, isConnected: true,
    parentElement: { id: module, parentElement: { id: navbar, parentElement: null } },
    getAttribute(name) { return this.attributes[name] ?? null; },
  };
}

function identityPage(initialAnchors) {
  const state = { anchors: initialAnchors, clicked: [], disposed: 0, beforePin: null,
    baseURI: 'https://127.0.0.1/carlos/encounter' };
  const inDocument = callback => {
    const before = global.document;
    global.document = { baseURI: state.baseURI };
    try { return callback(); }
    finally { if (before === undefined) delete global.document; else global.document = before; }
  };
  const page = {
    $$eval: async (_selector, fn) => inDocument(() => fn(state.anchors)),
    locator: () => ({ nth: index => ({ async elementHandle() {
      if (state.beforePin) state.beforePin();
      const anchor = state.anchors[index];
      if (!anchor) return null;
      return {
        evaluate: async fn => inDocument(() => fn(anchor)),
        click: async () => state.clicked.push(anchor),
        dispose: async () => { state.disposed += 1; },
      };
    } }) }),
  };
  return { page, state };
}

async function identityItem(page, text) {
  const items = await catalogueLinks(page, { selector: '#leftNavBar a, #rightNavBar a', identity: true });
  return items.find(item => item.text === text);
}

test('refreshed navbar positions re-resolve the original destination inside its recorded module', async () => {
  const docs = identityAnchor('Documents', { href: '#', onclick: "popup('/carlos/docs?demographicNo=1')" });
  const { page, state } = identityPage([docs]);
  const item = await identityItem(page, 'Documents');
  state.anchors.unshift(identityAnchor('Td', { href: '/carlos/preventions?type=Td' }, 'preventions'));
  const link = await resolveAuditLink(page, item, 100);
  await link.click();
  await link.dispose();
  assert.deepEqual(state.clicked, [docs]);
  assert.equal(item.index, 0, 'the original evidence index is retained, not silently rewritten');
});

test('same-label destinations are resolved by the complete handler and original container', async () => {
  const first = identityAnchor('Documents', { href: '#', onclick: "popup('/carlos/docs?demographicNo=1')" });
  const second = identityAnchor('Documents', { href: '#', onclick: "popup('/carlos/docs?demographicNo=2')" });
  const { page, state } = identityPage([first, second]);
  const items = await catalogueLinks(page, { identity: true });
  state.anchors.reverse();
  const link = await resolveAuditLink(page, items[1], 100);
  await link.click();
  await link.dispose();
  assert.deepEqual(state.clicked, [second]);
});

test('changed destination attributes cannot pass because the visible text stayed the same', async () => {
  for (const [name, changed] of [['href', '/carlos/other'], ['onclick', "popup('/carlos/other')"],
    ['rel', '/carlos/other'], ['target', '_blank'], ['id', 'replacement-link']]) {
    const anchor = identityAnchor('Documents', { href: '/carlos/docs', onclick: '', rel: '', target: '', id: 'original-link' });
    const { page, state } = identityPage([anchor]);
    const item = await identityItem(page, 'Documents');
    anchor.attributes[name] = changed;
    await assert.rejects(resolveAuditLink(page, item, 100), /missing or changed/);
    assert.deepEqual(state.clicked, []);
  }
});

test('identical text and destination in another module cannot replace a missing original link', async () => {
  const original = identityAnchor('Documents', { href: '/carlos/docs' }, 'docs');
  const { page, state } = identityPage([original]);
  const item = await identityItem(page, 'Documents');
  state.anchors = [identityAnchor('Documents', { href: '/carlos/docs' }, 'other-module')];
  await assert.rejects(resolveAuditLink(page, item, 100), /missing or changed/);
  assert.deepEqual(state.clicked, []);
});

test('the same extracted destination does not excuse a changed JavaScript opener', async () => {
  const original = identityAnchor('Documents', { href: "javascript:popup('/carlos/docs')" });
  const { page, state } = identityPage([original]);
  const item = await identityItem(page, 'Documents');
  original.attributes.href += ';deleteSomething()';
  assert.equal((await identityItem(page, 'Documents')).route, item.route);
  await assert.rejects(resolveAuditLink(page, item, 100), /missing or changed/);
  assert.deepEqual(state.clicked, []);
});

test('a changed document base cannot silently redirect an unchanged relative destination', async () => {
  const { page, state } = identityPage([identityAnchor('Documents', { href: 'docs' })]);
  const item = await identityItem(page, 'Documents');
  state.baseURI = 'https://127.0.0.1/other/encounter';
  await assert.rejects(resolveAuditLink(page, item, 100), /missing or changed/);
  assert.deepEqual(state.clicked, []);
});

test('duplicate full identities are rejected instead of blindly selecting the first', async () => {
  const original = identityAnchor('Documents', { href: '/carlos/docs' });
  const { page, state } = identityPage([original]);
  const item = await identityItem(page, 'Documents');
  state.anchors.push(identityAnchor('Documents', { href: '/carlos/docs' }));
  await assert.rejects(resolveAuditLink(page, item, 100), /ambiguous/);
  assert.deepEqual(state.clicked, []);
});

test('a second refresh between matching and pinning is verified before returning any click target', async () => {
  const { page, state } = identityPage([identityAnchor('Documents', { href: '/carlos/docs' })]);
  const item = await identityItem(page, 'Documents');
  state.beforePin = () => state.anchors.unshift(identityAnchor('Wrong destination', { href: '/carlos/delete' }));
  await assert.rejects(resolveAuditLink(page, item, 100), /changed after identity resolution/);
  assert.deepEqual(state.clicked, []);
  assert.equal(state.disposed, 1);
});

test('a pinned node cannot retarget after another link is inserted ahead of it', async () => {
  const original = identityAnchor('Documents', { href: '/carlos/docs' });
  const { page, state } = identityPage([original]);
  const item = await identityItem(page, 'Documents');
  const link = await resolveAuditLink(page, item, 100);
  state.anchors.unshift(identityAnchor('Delete', { href: '/carlos/delete' }));
  await link.click();
  await link.dispose();
  assert.deepEqual(state.clicked, [original]);
});

test('a pinned link whose handler changes is refused immediately before clicking', async () => {
  const original = identityAnchor('Documents', { href: '#', onclick: "popup('/carlos/docs')" });
  const { page, state } = identityPage([original]);
  const item = await identityItem(page, 'Documents');
  const link = await resolveAuditLink(page, item, 100);
  original.attributes.onclick = "popup('/carlos/delete')";
  await assert.rejects(link.click(), /changed after identity resolution/);
  await link.dispose();
  assert.deepEqual(state.clicked, []);
});

test('a detached pinned link cannot transfer its click to a replacement node', async () => {
  const original = identityAnchor('Documents', { href: '/carlos/docs' });
  const { page, state } = identityPage([original]);
  const item = await identityItem(page, 'Documents');
  const link = await resolveAuditLink(page, item, 100);
  original.isConnected = false;
  state.anchors = [identityAnchor('Documents', { href: '/carlos/docs' })];
  await assert.rejects(link.click(), /changed after identity resolution/);
  await link.dispose();
  assert.deepEqual(state.clicked, []);
});

test('identity-aware deduplication keeps otherwise identical destinations from separate modules', async () => {
  const { page } = identityPage([
    identityAnchor('Documents', { href: '/carlos/docs' }, 'docs'),
    identityAnchor('Documents', { href: '/carlos/docs' }, 'other-module'),
  ]);
  assert.equal(dedupe(await catalogueLinks(page, { identity: true })).length, 2);
});

test('the audit awaits fresh-module readiness before resolving or clicking the next item', async () => {
  let ready = false;
  const fake = fakeAuditPage({ textFor: () => ready ? 'Documents' : 'Still refreshing', actsInPlace: true });
  const result = await auditCatalogue({ context: { pages: () => [] }, hostPage: fake.page,
    items: [{ text: 'Documents', index: 0, href: '/carlos/docs' }], recorder: createRecorder(), timeout: 100,
    async beforeItem() { await new Promise(resolve => setImmediate(resolve)); ready = true; },
  });
  assert.deepEqual(result.failures, []);
  assert.deepEqual(result.opened, ['Documents']);
});

test('failed module readiness remains a finding and never clicks stale markup', async () => {
  let clicked = false;
  const fake = fakeAuditPage({ textFor: () => 'Documents', onClick: () => { clicked = true; } });
  const result = await auditCatalogue({ context: { pages: () => [] }, hostPage: fake.page,
    items: [{ text: 'Documents', index: 0, href: '/carlos/docs' }], recorder: createRecorder(), timeout: 100,
    async beforeItem() { throw new Error('The refreshed documents module failed'); },
  });
  assert.equal(clicked, false);
  assert.deepEqual(result.opened, []);
  assert.match(result.failures[0], /refreshed documents module failed/);
});
