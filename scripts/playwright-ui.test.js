/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const { EventEmitter } = require('node:events');
const { clickAndAwaitClose, clickOpensPopup, clickDownloadsOrOpens, clickOpensPopupOrNavigates, typeAutocomplete } = require('./lib/playwright-ui');
const { createRecorder, wireStrictPage, assertStrictPage } = require('./lib/playwright-harness');
const { workflow: echartWorkflow } = require('./echart-playwright-checks');

function eventPage(text = 'Working page') {
  const page = Object.assign(new EventEmitter(), {
    url: () => 'https://carlos.test/carlos/page',
    waitForLoadState: async () => {},
    waitForURL: async () => {},
    locator: () => ({ innerText: async () => text,
      allTextContents: async () => /^HTTP Status/.test(text) ? [text] : [] }),
  });
  const frame = {};
  page.mainFrame = () => frame;
  return page;
}
function control(click) { return { scrollIntoViewIfNeeded: async () => {}, click }; }
function noOutcomeListeners(page, context, navigationListeners = 0) {
  assert.equal(context.listenerCount('page'), 0, 'a later popup must not satisfy the old check');
  assert.equal(page.listenerCount('framenavigated'), navigationListeners);
  assert.equal(page.listenerCount('download'), 0);
}

for (const inputMode of [undefined, 'fill']) {
  for (const bindsId of [true, false]) {
    test(`autocomplete ${inputMode || 'type'} mode requires the selected widget id (bound: ${bindsId})`, async () => {
      let value = 'old query';
      let hidden = 'stale id';
      const updates = [];
      let picked = false;
      const input = {
        click: async () => {},
        fill: async text => { value = text; hidden = ''; updates.push(text); },
        type: async text => {
          assert.equal(inputMode, undefined, 'complete-query mode must not send intermediate keystrokes');
          for (const letter of text) { value += letter; updates.push(value); }
        },
      };
      const suggestion = {
        waitFor: async () => { assert.equal(value, 'Safety'); },
        click: async () => { picked = true; if (bindsId) hidden = '41'; },
      };
      const menu = { locator: () => ({ first: () => suggestion }) };
      const page = { locator: selector => selector === '#query' ? input
        : selector === '#id' ? { inputValue: async () => hidden } : menu };
      const result = typeAutocomplete(page, '#query', 'Safety', { inputMode, option: 'Safety', hidden: '#id' });
      if (bindsId) assert.equal(await result, '41');
      else await assert.rejects(result, /did not populate #id/);
      assert.equal(picked, true, 'the rendered suggestion must be selected');
      assert.deepEqual(updates, inputMode === 'fill' ? ['', 'Safety'] : ['', 'S', 'Sa', 'Saf', 'Safe', 'Safet', 'Safety']);
    });
  }
}

test('the eChart caller enters Safety in exactly one nonempty autocomplete update', async () => {
  const updates = [];
  let value = 'old query';
  let hidden = 'stale id';
  let picked = false;
  const input = {
    click: async () => {},
    fill: async text => { value = text; hidden = ''; updates.push(text); },
    type: async text => {
      for (const letter of text) { value += letter; updates.push(value); }
    },
  };
  const suggestion = {
    waitFor: async () => { assert.equal(value, 'Safety'); },
    click: async () => { picked = true; hidden = '41'; },
  };
  const menu = { locator: () => ({ first: () => suggestion }) };
  const selected = new Error('stop after the real caller selects its suggestion');
  const page = {
    locator: selector => selector === '#issueAutocomplete' ? input
      : selector === '#newIssueId' ? { inputValue: async () => hidden } : menu,
    waitForResponse: () => { throw selected; },
  };
  let assignmentSteps = 0;
  const fixtureValues = ['1', '2', '45', '0'];
  await assert.rejects(echartWorkflow({
    sql: { value: () => fixtureValues.shift(), execute: () => {} },
    patient: '100', provider: '200', marker: 'owned-test-patient', config: {},
    cleanup: () => {}, context: new EventEmitter(), chart: async () => page,
    step: async (label, action) => {
      if (label === 'an issue assigned to the encounter remains pending before the CPP save') {
        assignmentSteps++;
        await action();
      }
    },
  }), error => error === selected);
  assert.equal(assignmentSteps, 1);
  assert.equal(picked, true, 'the caller must select the rendered suggestion');
  assert.equal(hidden, '41', 'the widget must replace the stale hidden id');
  assert.deepEqual(updates.filter(Boolean), ['Safety']);
});

for (const navigates of [true, false]) {
  test(`a popup URL is read after navigation (navigation succeeds: ${navigates})`, async () => {
    const context = new EventEmitter();
    const page = eventPage();
    const popup = eventPage();
    let url = 'about:blank';
    popup.url = () => url;
    popup.waitForURL = async predicate => {
      if (!navigates) throw new Error('timeout');
      url = 'https://carlos.test/carlos/print';
      assert.equal(predicate(url), true);
    };
    const result = await clickDownloadsOrOpens(page, control(async () => context.emit('page', popup)), { context });
    assert.equal(result.url, navigates ? 'https://carlos.test/carlos/print' : 'about:blank');
    assert.equal(result.page, popup);
    noOutcomeListeners(page, context);
  });
}

test('a download wins and a later popup cannot inherit its recorder', async () => {
  const context = new EventEmitter();
  const page = eventPage();
  const recorder = createRecorder();
  const url = 'https://carlos.test/carlos/print';
  const download = { url: () => url };
  const result = await clickDownloadsOrOpens(page, control(async () => page.emit('download', download)), { context, recorder });
  assert.equal(result.kind, 'download');
  assert.equal(result.url, url);
  assert.equal(result.page, null);
  noOutcomeListeners(page, context);
  const later = eventPage();
  context.emit('page', later);
  assert.equal(later.listenerCount('pageerror'), 0);
});

test('same-address main-frame navigation counts, subframes do not, and errors use the new label', async () => {
  const context = new EventEmitter();
  const page = eventPage();
  const recorder = createRecorder();
  wireStrictPage(page, 'login', recorder);
  const navigationListeners = page.listenerCount('framenavigated');
  const result = await clickOpensPopupOrNavigates(page, control(async () => {
    page.emit('framenavigated', {});
    assert.equal(page.listenerCount('framenavigated'), navigationListeners + 1, 'subframe must not settle the wait');
    page.emit('framenavigated', page.mainFrame());
  }), { context, recorder, label: 'patient-search' });
  assert.equal(result.isPopup, false);
  assert.equal(result.page, page);
  noOutcomeListeners(page, context, navigationListeners);
  page.emit('pageerror', new Error('contextPath is not defined'));
  assert.throws(() => assertStrictPage(recorder, ['patient-search']), /contextPath is not defined/);
  const later = eventPage();
  context.emit('page', later);
  assert.equal(later.listenerCount('pageerror'), 0);
});

test('clickOpensPopup clicks the requested point when a position is given', async () => {
  const context = new EventEmitter();
  const page = eventPage();
  const popup = eventPage();
  const clicks = [];
  const result = await clickOpensPopup(page, control(async (options) => {
    clicks.push(options);
    context.emit('page', popup);
  }), { context, label: 'covered-title', timeout: 1000, position: { x: 4, y: 8 } });
  assert.equal(result, popup);
  assert.deepEqual(clicks[0].position, { x: 4, y: 8 });
  await clickOpensPopup(page, control(async (options) => {
    clicks.push(options);
    context.emit('page', eventPage());
  }), { context, label: 'plain', timeout: 1000 });
  assert.equal('position' in clicks[1], false, 'no position means Playwright clicks the centre');
});

for (const helper of [clickOpensPopup, clickOpensPopupOrNavigates, clickDownloadsOrOpens]) {
  test(`${helper.name} removes all listeners when the click fails`, async () => {
    const context = new EventEmitter();
    const page = eventPage();
    const recorder = createRecorder();
    await assert.rejects(helper(page, control(async () => { throw new Error('hidden control'); }),
      { context, recorder, timeout: 10 }), /hidden control/);
    noOutcomeListeners(page, context);
    const later = eventPage();
    context.emit('page', later);
    assert.equal(later.listenerCount('pageerror'), 0);
    // The old deadline must not reject unobserved after the failed click.
    await new Promise(resolve => setTimeout(resolve, 25));
  });
  test(`${helper.name} times out explicitly and removes its listeners`, async () => {
    const context = new EventEmitter();
    const page = eventPage();
    await assert.rejects(helper(page, control(async () => {}), { context, label: 'inert', timeout: 10 }),
      /inert: clicking .* within 10ms/);
    noOutcomeListeners(page, context);
  });
  test(`${helper.name} records first-document errors synchronously before click resolves`, async () => {
    const context = new EventEmitter();
    const page = eventPage();
    const popup = eventPage();
    const recorder = createRecorder();
    const result = await helper(page, control(async () => {
      context.emit('page', popup);
      popup.emit('pageerror', new Error('startup handler failed'));
    }), { context, recorder, label: 'early-popup' });
    assert.equal(helper === clickOpensPopup ? result : result.page, popup);
    assert.throws(() => assertStrictPage(recorder), /startup handler failed/);
    noOutcomeListeners(page, context);
  });
}

test('a failed destination closes its popup but preserves a same-tab host', async () => {
  for (const isPopup of [true, false]) {
    const context = new EventEmitter();
    const destination = eventPage('HTTP Status 500');
    let closed = false;
    destination.close = async () => { closed = true; };
    const page = isPopup ? eventPage() : destination;
    await assert.rejects(clickOpensPopupOrNavigates(page, control(async () => {
      if (isPopup) context.emit('page', destination);
      else page.emit('framenavigated', page.mainFrame());
    }), { context }), /rendered an error page/);
    assert.equal(closed, isPopup);
    noOutcomeListeners(page, context);
  }
});

test('an aggregate audit can inspect an error destination and keep ownership of its popup', async () => {
  for (const isPopup of [true, false]) {
    const context = new EventEmitter();
    const destination = eventPage('HTTP Status 500');
    let closed = false;
    destination.close = async () => { closed = true; };
    const page = isPopup ? eventPage() : destination;
    const result = await clickOpensPopupOrNavigates(page, control(async () => {
      if (isPopup) context.emit('page', destination);
      else page.emit('framenavigated', page.mainFrame());
    }), { context, checkErrorPage: false });
    assert.equal(result.page, destination);
    assert.equal(result.isPopup, isPopup);
    assert.match(await result.page.locator('body').innerText(), /HTTP Status 500/);
    assert.equal(closed, false, 'the caller must be able to record the error page before closing');
    noOutcomeListeners(page, context);
    if (isPopup) await result.page.close();
    assert.equal(closed, isPopup);
  }
});

/*
 * pickDate.
 *
 * The helper used to locate days with `.flatpickr-day[data-date="..."]`.
 * Flatpickr writes no such attribute -- its day factory sets an `aria-label`
 * rendered through the locale's ariaDateFormat and hangs the Date itself off
 * the element as `dateObj` -- so that locator matched nothing, ever, and the
 * shared date picker could not be used by any check.
 */
function flatpickrDouble(shownDays, options = {}) {
  const clicked = [];
  const steps = [];
  const dayElements = () => shownDays().map((entry) => ({
    dateObj: entry.disabled === 'not-a-date' ? null : new Date(entry.year, entry.month - 1, entry.day),
    classList: { contains: (name) => (name === 'flatpickr-disabled' ? Boolean(entry.disabled) : Boolean(entry[name])) },
  }));
  const days = {
    evaluateAll: async (fn, argument) => fn(dayElements(), argument),
    nth: (index) => ({ click: async () => clicked.push(index) }),
  };
  const calendar = {
    waitFor: async () => {},
    locator: (selector) => ({
      isVisible: async () => options.arrowsVisible !== false,
      click: async () => {
        steps.push(selector.includes('next') ? 1 : -1);
        if (options.onStep) { options.onStep(selector.includes('next') ? 1 : -1); }
      },
    }),
    evaluate: async (fn) => fn({
      querySelector: () => {
        const current = shownDays().find((entry) => !entry.prevMonthDay && !entry.nextMonthDay);
        return current ? { dateObj: new Date(current.year, current.month - 1, current.day) } : null;
      },
    }),
  };
  const input = {
    scrollIntoViewIfNeeded: async () => {},
    click: async () => {},
    inputValue: async () => options.value || '2026-09-20',
    // flatpickr hangs its instance off the input; pickDate reads selectedDates
    // from there because the FORMATTED value differs field to field across
    // CARLOS and cannot be compared against an ISO date. `selectedIso` lets a
    // test say the picker ended up on a different day than was asked for.
    evaluate: async (fn) => fn({
      _flatpickr: options.selectedIso === null ? undefined : {
        selectedDates: [new Date(`${options.selectedIso || options.value || '2026-09-20'}T00:00:00`)],
      },
    }),
  };
  const page = {
    locator: (selector) => {
      if (selector === '.flatpickr-calendar.open') { return calendar; }
      if (selector === '.flatpickr-day') { return days; }
      return input;
    },
  };
  // The calendar's own day list is reached through calendar.locator, so route it.
  calendar.locator = ((original) => (selector) => (selector === '.flatpickr-day' ? days : original(selector)))(calendar.locator);
  return {
    page, input, clicked, steps,
  };
}

test('pickDate selects the requested day by its flatpickr dateObj, not a data-date attribute', async () => {
  const { pickDate } = require('./lib/playwright-ui');
  const september = [];
  for (let day = 1; day <= 30; day += 1) {
    september.push({ year: 2026, month: 9, day });
  }
  const double = flatpickrDouble(() => september, { value: '2026-09-20' });
  const value = await pickDate(double.page, '#appointment_date', '2026-09-20', { timeout: 50 });
  assert.equal(value, '2026-09-20');
  // Index 19 is the 20th, and nothing else was clicked.
  assert.deepEqual(double.clicked, [19]);
  assert.deepEqual(double.steps, []);
});

test('pickDate refuses to click a different day when the date is unreachable', async () => {
  const { pickDate } = require('./lib/playwright-ui');
  // Every day disabled: the old fallback selector clicked whatever came first,
  // so a date-sensitive check passed against the wrong date and proved nothing.
  const days = [{
    year: 2026, month: 9, day: 20, disabled: true,
  }];
  const double = flatpickrDouble(() => days, { arrowsVisible: false });
  await assert.rejects(
    () => pickDate(double.page, '#appointment_date', '2026-09-20', { timeout: 50 }),
    /never offered 2026-09-20 as a selectable day/,
  );
  assert.deepEqual(double.clicked, []);
});

test('pickDate walks to the target month and stops rather than stepping forever', async () => {
  const { pickDate } = require('./lib/playwright-ui');
  let month = 9;
  const shown = () => [{ year: 2026, month, day: 1 }, { year: 2026, month, day: 2 }];
  const double = flatpickrDouble(shown, {
    arrowsVisible: true,
    onStep: (delta) => { month += delta; },
    value: '2026-11-02',
  });
  const value = await pickDate(double.page, '#appointment_date', '2026-11-02', { timeout: 50 });
  assert.equal(value, '2026-11-02');
  // Forward twice, September -> November, then the second day of that month.
  assert.deepEqual(double.steps, [1, 1]);
  assert.deepEqual(double.clicked, [1]);
});

test('pickDate gives up after a bounded number of month steps', async () => {
  const { pickDate } = require('./lib/playwright-ui');
  // A maxDate the arrow silently refuses to cross: the month never changes.
  const double = flatpickrDouble(() => [{ year: 2026, month: 9, day: 1 }], { arrowsVisible: true });
  await assert.rejects(
    () => pickDate(double.page, '#appointment_date', '2030-01-01', { timeout: 50, maxMonthSteps: 3 }),
    /after 3 month step\(s\)/,
  );
  assert.equal(double.steps.length, 3);
  assert.deepEqual(double.clicked, []);
});

test('pickDate reads the calendar rather than any attribute flatpickr does not write', () => {
  const source = require('node:fs').readFileSync(require.resolve('./lib/playwright-ui'), 'utf8');
  const pickDateSource = source.slice(source.indexOf('async function pickDate'), source.indexOf('async function dataTableRows'));
  assert.ok(!/data-date/.test(pickDateSource),
    'flatpickr writes no data-date; a selector using one matches nothing and the helper can never click');
  assert.match(pickDateSource, /element\.dateObj/);
});

test('the DataTables wrapper fallback is only built for a bare id selector', () => {
  // `${selector}_wrapper` is only a valid selector when the table was named by
  // an id. For 'table.dt' or '#outer .dt' the concatenation builds something
  // that matches nothing, or throws inside querySelector -- and a throw makes
  // waitForFunction fail rather than fall back, so the caller sees a timeout
  // instead of the table it asked for.
  const source = require('node:fs').readFileSync(require.resolve('./lib/playwright-ui'), 'utf8');
  const helper = source.slice(source.indexOf('async function dataTableRows'));
  assert.match(helper, /\/\^#\[A-Za-z\]\[\\w-\]\*\$\/\.test\(selector\)/);
  // And the id pattern itself does what it claims.
  const idOnly = /^#[A-Za-z][\w-]*$/;
  assert.ok(idOnly.test('#auditLog'));
  assert.ok(!idOnly.test('table.dt'));
  assert.ok(!idOnly.test('#outer .dt'));
  assert.ok(!idOnly.test('#a > #b'));
});

test('a failed navigation names the page by path, never by its query string', () => {
  // CARLOS puts PHI-correlating identifiers in the query: the Master Record is
  // demographiccontrol?demographic_no=NNN, and demographic-edit-update calls
  // clickAndAwaitReload on exactly that page. runCheck() writes a thrown
  // message to stdout AND into RESULT_JSON, which CI archives, so the whole
  // address in this message put a patient key into the artifacts of every
  // failed save.
  const { pathOnly } = require('./lib/playwright-ui');
  assert.equal(
    pathOnly('http://127.0.0.1:8080/carlos/demographic/demographiccontrol?demographic_no=42&displaymode=edit'),
    'http://127.0.0.1:8080/carlos/demographic/demographiccontrol',
  );
  assert.equal(pathOnly('http://host/carlos/x#frag'), 'http://host/carlos/x');
  assert.equal(pathOnly('http://host/carlos/x'), 'http://host/carlos/x');
  // Not absolute, and the degenerate values a page mid-teardown can hand back.
  assert.equal(pathOnly('about:blank'), 'about:blank');
  assert.equal(pathOnly('/carlos/x?demographic_no=42'), '/carlos/x');
  assert.equal(pathOnly(''), '');
  assert.equal(pathOnly(null), '');
  assert.equal(pathOnly(undefined), '');

  // And the message actually uses it, rather than the raw url.
  const source = require('node:fs').readFileSync(require.resolve('./lib/playwright-ui'), 'utf8');
  const helper = source.slice(source.indexOf('async function clickAndAwaitReload'));
  const body = helper.slice(0, helper.indexOf('\n}\n'));
  assert.match(body, /pathOnly\(watchPage\.url\(\)\)/);
  assert.ok(!/\$\{watchPage\.url\(\)\}/.test(body),
    'the raw url must not be interpolated into a message runCheck() archives');
});



for (const helper of [clickOpensPopup, clickOpensPopupOrNavigates, clickDownloadsOrOpens]) {
  for (const closeFails of [false, true]) {
    test(`${helper.name} closes an observed popup before propagating a click failure (close fails: ${closeFails})`, async () => {
      const context = new EventEmitter();
      const page = eventPage();
      const popup = eventPage();
      const clickError = new Error('click failed after opening popup');
      let closeCount = 0;
      popup.close = async () => {
        closeCount++;
        if (closeFails) throw new Error('already closed');
      };
      await assert.rejects(helper(page, control(async () => {
        context.emit('page', popup);
        throw clickError;
      }), { context, timeout: 50 }), error => error === clickError);
      assert.equal(closeCount, 1);
      noOutcomeListeners(page, context);
    });
  }
}

test('a click failure after same-tab navigation preserves the host page', async () => {
  const context = new EventEmitter();
  const page = eventPage();
  let closed = false;
  page.close = async () => { closed = true; };
  await assert.rejects(clickOpensPopupOrNavigates(page, control(async () => {
    page.emit('framenavigated', page.mainFrame());
    throw new Error('click failed after navigation');
  }), { context, timeout: 50 }), /click failed after navigation/);
  assert.equal(closed, false);
  noOutcomeListeners(page, context);
});

test('a popup that fails its own checks is closed, not leaked', async () => {
  const context = new EventEmitter();
  const page = eventPage();
  const popup = eventPage();
  let closed = false;
  popup.waitForLoadState = async () => { throw new Error('navigation failed'); };
  popup.close = async () => { closed = true; };
  await assert.rejects(clickOpensPopup(page, control(async () => context.emit('page', popup)), { context }),
    /navigation failed/);
  assert.equal(closed, true);
  noOutcomeListeners(page, context);
});

/*
 * WHAT pickDate GUARANTEES.
 *
 * The postcondition was `value.trim() !== ''`. A field that already held a date
 * satisfies that, and so does a click that landed on a neighbouring day -- so
 * the one thing the helper exists to promise, that the date asked for is the
 * date now selected, went unchecked. It is asserted against flatpickr's own
 * selectedDates rather than the rendered string, because dateFormat differs
 * field to field across CARLOS.
 */
test('pickDate fails when the picker ended up on a different day than was asked for', async () => {
  const { pickDate } = require('./lib/playwright-ui');
  const september = [];
  for (let day = 1; day <= 30; day += 1) {
    september.push({ year: 2026, month: 9, day });
  }
  // The day is found and clicked, the field is non-empty -- and flatpickr has
  // the WRONG date selected. The old postcondition passed this.
  const double = flatpickrDouble(() => september, { value: '2026-09-21', selectedIso: '2026-09-21' });
  await assert.rejects(
    () => pickDate(double.page, '#appointment_date', '2026-09-20', { timeout: 50 }),
    /selected 2026-09-21, not the 2026-09-20 that was asked for/,
  );
});

test('pickDate accepts an input whose flatpickr instance cannot be read', async () => {
  // Not every date field in CARLOS is a flatpickr, and an unreadable internal
  // must not fail a check that otherwise succeeded. The non-empty check stands
  // on its own there.
  const { pickDate } = require('./lib/playwright-ui');
  const september = [{ year: 2026, month: 9, day: 20 }];
  const double = flatpickrDouble(() => september, { selectedIso: null });
  assert.equal(await pickDate(double.page, '#appointment_date', '2026-09-20', { timeout: 50 }), '2026-09-20');
});

for (const helper of [clickOpensPopup, clickOpensPopupOrNavigates]) {
  test(`${helper.name} waits for a named blank window to navigate before checking content`, async () => {
    const context = new EventEmitter();
    const opener = eventPage();
    const popup = eventPage();
    let navigated = false;
    popup.waitForURL = async (predicate, options) => {
      assert.equal(predicate(new URL('about:blank')), false);
      assert.equal(predicate(new URL('https://carlos.test/carlos/chart')), true);
      assert.equal(options.waitUntil, 'domcontentloaded');
      await new Promise(resolve => setImmediate(resolve));
      navigated = true;
    };
    popup.locator = () => ({innerText: async () => navigated ? 'Loaded chart' : '', allTextContents: async () => []});
    await helper(opener, control(async () => context.emit('page', popup)), {context});
    assert.equal(navigated, true);
  });
  test(`${helper.name} fails and closes a popup that stays blank`, async () => {
    const context = new EventEmitter();
    const opener = eventPage();
    const popup = eventPage();
    let closed = false;
    popup.waitForURL = async () => { throw new Error('destination never navigated'); };
    popup.close = async () => { closed = true; };
    await assert.rejects(helper(opener, control(async () => context.emit('page', popup)), {context}),
      /destination never navigated/);
    assert.equal(closed, true);
  });
}

for (const outcome of ['expected-close', 'no-popup', 'other-error', 'opener-still-open', 'not-opted-in']) {
  test(`intentional opener closure requires a real usable popup (${outcome})`, async () => {
    const context = new EventEmitter();
    const page = eventPage();
    page.isClosed = () => outcome !== 'opener-still-open';
    const popup = eventPage();
    let popupClosed = false;
    popup.close = async () => { popupClosed = true; };
    const click = control(async () => {
      if (outcome !== 'no-popup') context.emit('page', popup);
      throw new Error(outcome === 'other-error' ? 'Unrelated click failure'
        : 'locator.click: Target page, context or browser has been closed');
    });
    const result = clickOpensPopup(page, click, {
      context, closesOpener: outcome !== 'not-opted-in', timeout: 10,
    });
    if (outcome === 'expected-close') {
      assert.equal(await result, popup);
      assert.equal(popupClosed, false);
    } else {
      await assert.rejects(result, outcome === 'no-popup' ? /opened no popup/
        : outcome === 'other-error' ? /Unrelated click failure/ : /Target page/);
      assert.equal(popupClosed, outcome !== 'no-popup');
    }
    noOutcomeListeners(page, context);
  });
}

test('clickAndAwaitClose accepts a click interrupted by an observed popup close', async () => {
  let close;
  let closed = false;
  const page = {
    waitForEvent(event) {
      assert.equal(event, 'close');
      return new Promise(resolve => { close = resolve; });
    },
    isClosed: () => closed,
  };
  await clickAndAwaitClose(page, control(async options => {
    assert.equal(options.noWaitAfter, true);
    closed = true;
    close();
    throw new Error('locator.click: Target page, context or browser has been closed');
  }));
});

test('clickAndAwaitClose rejects missing closes and unrelated click failures', async () => {
  const page = { waitForEvent: async () => {}, isClosed: () => true };
  await assert.rejects(clickAndAwaitClose(page, control(async () => { throw new Error('unrelated'); })), /unrelated/);
  page.isClosed = () => false;
  await assert.rejects(clickAndAwaitClose(page, control(async () => {
    throw new Error('Target page, context or browser has been closed');
  })), /Target page/);
  page.waitForEvent = async () => { throw new Error('close timed out'); };
  await assert.rejects(clickAndAwaitClose(page, control(async () => {})), /close timed out/);
});
