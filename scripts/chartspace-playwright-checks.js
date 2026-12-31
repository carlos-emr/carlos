#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Browser check for the ChartSpace page (#4349, PR1) at 1180, 1460 and 390 px.
 *
 * Read-only: it logs in through the shared harness (TEST_USER / TEST_PASSWORD /
 * TEST_PIN from the environment, devcontainer defaults otherwise), then opens
 * /encounter/chartspace directly for CHARTSPACE_DEMOGRAPHIC_NO (default 2, a
 * FAKE- demo patient). It never writes and does not validate the schedule.
 *
 * Every page is shown with a known layout, Allergies in the right column,
 * kept for this chart only in the window's sessionStorage as the page's own
 * "this chart only" layouts are (chartspace.js readTemporary): the placement
 * checks do not depend on the provider's preset (Cardiology turns Allergies
 * off), and the provider's saved layout is never touched. The real chart also
 * checks the patient on each available add link and opens Allergies and Add
 * Tickler without submitting either page.
 *
 * Per width: no horizontal scroll, the Allergies card leaves LOADING and shows
 * text, "More boxes" signals data with its yellow mark plus text (never red),
 * the button has a visible keyboard focus ring, opening the hidden panel moves
 * focus to its title and Esc closes it and returns focus to the button, and the
 * one #cs-announcer status region carries a message once the card settles.
 * Check the rendered page, including filter output, for inline code and missing
 * integrity metadata. The same-origin CSRFGuard servlet varies by request.
 *
 * Injected responses (page.route on the block endpoint, own page and recorder;
 * the first load asks for Allergies in a batch, ids=..., whose answer has the
 * injected block put in): at 1180 an HTTP 500 for the request carrying it, a
 * load error that ends in ERROR with text rather than LOADING; at 390 a
 * NO_ACCESS status, a writable EMPTY and a read-only OK with a 300-character
 * unbroken name plus markup (no horizontal scroll, markup shown as text). Each
 * case checks that its route answered a request. The shell's .catch path is
 * covered by the fake-DOM test scripts/chartspace-shell.test.js, not here.
 *
 * A failed login ends the check as SKIP and is never retried (login_lock).
 *
 *   node scripts/chartspace-playwright-checks.js
 *   CHARTSPACE_DEMOGRAPHIC_NO=<id> BASE_URL=... node scripts/chartspace-playwright-checks.js
 */

const {
  SkipCheck,
  assert,
  assertNotErrorPage,
  assertStrictPage,
  createRecorder,
  gotoApp,
  launchBrowser,
  login,
  newContext,
  readConfig,
  runCheck,
  wireStrictPage,
} = require('./lib/playwright-harness');
const { clickOpensPopup } = require('./lib/playwright-ui');

const WIDTHS = [
  { width: 1180, height: 900 },
  { width: 1460, height: 900 },
  { width: 390, height: 844 },
];
// The Allergies box itself. The class is needed: a box tucked into "More boxes" also gets a chip
// in #cs-drawer-chips carrying the same data-block (chartspace.js), and the chip, which comes
// first in the page and never has a data-state, would otherwise stand in for the box.
const CARD = '.cs-block[data-block="allergies"]';
// A request for boxes that carries Allergies: alone (block?id=allergies, a refresh) or in the first
// load's batch (blocks?ids=a,b,c, chartspace-block-fetch.js fetchBlocks). A predicate, as the
// ids are query values.
const ALLERGIES_ROUTE = (url) => (url.pathname.endsWith('/encounter/chartspace/block')
    && url.searchParams.get('id') === 'allergies')
  || (url.pathname.endsWith('/encounter/chartspace/blocks')
    && (url.searchParams.get('ids') || '').split(',').includes('allergies'));
// The page's own key for a layout kept for one chart (chartspace.js TEMPORARY_KEY).
const TEMPORARY_KEY = 'chartspace.layout.temporary';
const FIXTURE_LAYOUT = { version: 2, top: [], left: [], right: ['allergies'] };
// Keep a read-only box tucked so the drawer remains testable even when the
// other boxes all stay visible to offer a first item.
const LIVE_LAYOUT = {
  ...FIXTURE_LAYOUT, right: ['allergies', 'medications', 'ticklers', 'eforms'], hidden: ['labs'],
};

/** Use a known layout for this window only. */
async function useFixtureLayout(page, demographicNo, layout = FIXTURE_LAYOUT) {
  await page.addInitScript(({ key, value }) => {
    try {
      window.sessionStorage.setItem(key, value);
    } catch (e) {
      // No storage: the page shows the saved layout, and the placement checks say so.
    }
  }, { key: TEMPORARY_KEY, value: JSON.stringify({ demographicNo, layout }) });
}

function pagePath(demographicNo) {
  return `/encounter/chartspace?demographicNo=${encodeURIComponent(demographicNo)}`;
}

async function waitForSettledCard(page) {
  await page.waitForFunction(
    (selector) => {
      const card = document.querySelector(selector);
      return card && card.getAttribute('data-state') && card.getAttribute('data-state') !== 'LOADING';
    },
    CARD,
    { timeout: 20000 },
  );
  return page.locator(CARD).getAttribute('data-state');
}

// The page-level status region: a non-empty message after the card settles, kept outside the
// hidden panel, and the boxes' only announcer. The search summary and the layout status are live
// regions of their own; no box is one (it would announce every row it draws).
async function assertAnnouncer(page, label) {
  const announced = await page.waitForFunction(() => {
    const node = document.getElementById('cs-announcer');
    return node && node.textContent.trim().length > 0;
  }, null, { timeout: 5000 }).then(() => true, () => false);
  const info = await page.evaluate(() => {
    const node = document.getElementById('cs-announcer');
    return {
      present: !!node,
      inPanel: !!(node && node.closest('#cs-hidden-panel')),
      announcers: document.querySelectorAll('#cs-announcer[aria-live]').length,
      liveBoxes: document.querySelectorAll('.cs-block[aria-live], .cs-block [aria-live]').length,
    };
  });
  assert(info.present, `${label}: #cs-announcer is missing`);
  assert(announced, `${label}: #cs-announcer stayed empty after the card settled`);
  assert(!info.inPanel, `${label}: #cs-announcer sits inside #cs-hidden-panel`);
  assert(info.announcers === 1, `${label}: expected one live #cs-announcer, found ${info.announcers}`);
  assert(info.liveBoxes === 0, `${label}: ${info.liveBoxes} live region(s) inside the boxes`);
}

async function assertLinkedScripts(page, label) {
  const violations = await page.evaluate(() => {
    const inline = Array.from(document.scripts).filter(script => !script.src || script.textContent.trim());
    const handlers = Array.from(document.querySelectorAll('*')).filter(element =>
      element.getAttributeNames().some(name => /^on[a-z]+$/i.test(name))
    );
    const csrf = new URL('../csrfguard', location.href).href;
    const unpinned = Array.from(document.scripts).filter(script =>
      script.src && script.src !== csrf && !/^sha384-[A-Za-z0-9+/]{64}$/.test(script.integrity)
    );
    return {inline: inline.length, handlers: handlers.length, unpinned: unpinned.length};
  });
  for (const [kind, count] of Object.entries(violations)) {
    assert(count === 0, `${label}: found ${count} ${kind} script violations`);
  }
}

async function checkAddLinks(page, blocks, demographicNo, recorder) {
  const config = page.locator('#cs-config');
  const carlosRx = (await config.getAttribute('data-carlos-rx')) === 'true';
  const contextPath = await config.getAttribute('data-context-path');
  const routes = {
    allergies: [carlosRx ? '/carlosrx/allergies' : '/rx/showAllergy', 'demographicNo'],
    medications: [carlosRx ? '/carlosrx/prescribe' : '/rx/choosePatient', 'demographicNo'],
    ticklers: ['/tickler/ViewAddTickler', 'demographic_no'],
    eforms: ['/eform/efmformslistadd', 'demographic_no'],
  };
  for (const [id, [path, patientKey]] of Object.entries(routes)) {
    const card = page.locator(`.cs-block[data-block="${id}"]`);
    const link = card.locator('.cs-block-head .cs-add');
    const block = blocks[id];
    assert(block && block.status !== 'ERROR', `${id}: missing or failed block`);
    if (!block.add?.length || block.status === 'NO_ACCESS') {
      assert(await link.count() === 0, `${id}: add action without permission`);
      continue;
    }
    assert(await link.isVisible() && await link.getAttribute('target') === '_blank', `${id}: no visible add link`);
    const url = new URL(await link.getAttribute('href'), page.url());
    assert(url.origin === new URL(page.url()).origin && url.pathname === contextPath + path
      && url.searchParams.get(patientKey) === demographicNo, `${id}: wrong add destination or patient`);
    if (id === 'allergies' || id === 'ticklers') {
      const popup = await clickOpensPopup(page, link, { recorder, label: `chartspace-add-${id}` });
      try {
        const opened = new URL(popup.url());
        assert(opened.pathname === url.pathname && opened.searchParams.get(patientKey) === demographicNo,
          `${id}: popup lost the destination or patient`);
        if (id === 'ticklers') {
          const patient = popup.locator('form[name="serviceform"] input[name="demographic_no"]');
          assert(await patient.inputValue() === demographicNo, 'Add Tickler form lost the chart patient');
        }
      } finally {
        await popup.close();
      }
    }
  }
  assert(await page.locator('.cs-block[data-block="labs"] .cs-add').count() === 0,
    'Labs has no add action');
}

async function checkWidth(page, baseUrl, demographicNo, viewport, recorder) {
  const label = `width ${viewport.width}`;
  await page.setViewportSize(viewport);
  const [response] = await Promise.all([
    page.waitForResponse(r => ALLERGIES_ROUTE(new URL(r.url()))),
    gotoApp(page, baseUrl, pagePath(demographicNo)),
  ]);
  await assertNotErrorPage(page, label);
  const state = await waitForSettledCard(page);
  assert(state !== 'LOADING', `${label}: allergies card stayed in LOADING`);
  await assertAnnouncer(page, label);
  await assertLinkedScripts(page, label);

  // The patient is identified in <title> and <h1>; read from the DOM, no hardcoded name.
  const identity = await page.evaluate(() => {
    const h1 = document.querySelector('h1.cs-title');
    const ageNode = h1 && h1.querySelector('.cs-patient-age');
    // The separator dot before the age is aria-hidden; the age text is what remains of the span.
    const age = ageNode
      ? Array.from(ageNode.childNodes)
        .filter((node) => !(node.nodeType === 1 && node.getAttribute('aria-hidden') === 'true'))
        .map((node) => node.textContent).join('').trim()
      : '';
    // The patient name is the heading's own text, before the age span.
    const name = h1
      ? Array.from(h1.childNodes).filter((node) => node.nodeType === 3).map((node) => node.textContent).join('').trim()
      : '';
    return { title: document.title.trim(), heading: h1 ? h1.textContent.trim() : '', name, age };
  });
  assert(identity.title.length > 0 && identity.title !== 'ChartSpace',
    `${label}: <title> is empty or the plain ChartSpace title`);
  assert(identity.heading.length > 0 && identity.heading !== 'ChartSpace',
    `${label}: <h1> is empty or the plain ChartSpace title`);
  assert(identity.name.length > 0, `${label}: <h1> carries no patient name`);
  // <title> is "name · title" or, when the heading carries an age, "name · age · title". Derive the
  // expected prefix from the heading rather than counting separators: a patient name may itself
  // contain a middle dot (CHARTSPACE_DEMOGRAPHIC_NO can select any existing patient).
  const expectedPrefix = identity.age ? `${identity.name} \u00b7 ${identity.age} \u00b7 ` : `${identity.name} \u00b7 `;
  assert(identity.title.startsWith(expectedPrefix) && identity.title.length > expectedPrefix.length,
    `${label}: <title> "${identity.title}" does not start with "${expectedPrefix}" followed by the page title`);

  const overflow = await page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    clientWidth: document.documentElement.clientWidth,
  }));
  assert(overflow.scrollWidth <= overflow.clientWidth,
    `${label}: horizontal scroll (${overflow.scrollWidth} > ${overflow.clientWidth})`);

  const toggle = page.locator('#cs-hidden-toggle');

  // A state with text, never a bare or empty card.
  const cardText = (await page.locator(CARD).evaluate((node) => node.innerText || node.textContent || '')).trim();
  assert(cardText.length > 0, `${label}: allergies card has no text in state ${state}`);
  assert(await page.locator(`#cs-right ${CARD}`).isVisible(), `${label}: ${state} allergies card is hidden`);
  const count = await page.locator('#cs-hidden-panel .cs-block').count();
  assert((await toggle.textContent()).includes(`(${count})`), `${label}: drawer count does not match its boxes`);

  // "More boxes" signals data with a yellow mark AND text, never colour alone, and never red: red in
  // the chart means an abnormal result.
  const signal = await page.evaluate(() => {
    const t = document.getElementById('cs-hidden-toggle');
    const flag = t && t.querySelector('.cs-hidden-flag');
    return {
      hasData: t ? t.getAttribute('data-has-data') : null,
      red: !!t && t.classList.contains('btn-danger'),
      mark: !!(flag && flag.querySelector('.cs-warn-mark')),
      flag: flag ? flag.textContent.replace(/\u25B2/g, '').trim() : '',
    };
  });
  assert(!signal.red, `${label}: "More boxes" is red (btn-danger)`);
  if (signal.hasData === 'true') {
    assert(signal.mark, `${label}: data-has-data=true without the yellow mark`);
    assert(signal.flag.length > 0, `${label}: data-has-data=true without the msgHiddenHasData text`);
  } else {
    assert(!signal.mark, `${label}: the yellow mark shows with data-has-data=${signal.hasData}`);
  }

  // Visible keyboard focus (outline), reached and re-reached by keyboard.
  const disabled = await toggle.isDisabled();
  // Diagnostics for the keyboard checks: card state, toggle state and how many
  // elements the keyboard can reach at all.
  const focusables = await page.evaluate(() => Array.from(document.querySelectorAll(
    'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), '
    + 'select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex^="-"])')).map((el) => ({
    tag: el.tagName.toLowerCase(),
    name: el.id || (el.textContent || '').trim().slice(0, 24),
    // [hidden] panels and display:none ancestors leave no client rects: Tab cannot reach them.
    visible: el.getClientRects().length > 0 && (typeof el.checkVisibility !== 'function' || el.checkVisibility()),
  })));
  // The panel title takes focus programmatically only (tabindex="-1"): never a Tab stop.
  assert(!focusables.some((f) => f.name === 'cs-hidden-title'),
    `${label}: #cs-hidden-title (tabindex=-1) was counted as keyboard-focusable`);
  const visibleFocusables = focusables.filter((f) => f.visible);
  const focusableCount = visibleFocusables.length;
  const focusDiag = `state=${state} toggleDisabled=${disabled} focusable=${focusableCount}`;
  console.log(`${label}: focus diagnostics: ${focusDiag}; candidates: `
    + (focusables.map((f) => `${f.tag}#${JSON.stringify(f.name)} visible=${f.visible}`).join(', ') || 'none'));
  if (!disabled) {
    await toggle.focus();
    await page.keyboard.press('Tab');
    await page.keyboard.press('Shift+Tab');
  } else {
    await page.evaluate(() => document.body.focus());
    await page.keyboard.press('Tab');
  }
  const outline = await page.evaluate(() => {
    const node = document.activeElement;
    if (!node || node === document.body) {
      return null;
    }
    const style = window.getComputedStyle(node);
    return { id: node.id, style: style.outlineStyle, width: parseFloat(style.outlineWidth) };
  });
  if (!outline && state === 'OK' && disabled && focusableCount === 0) {
    // Nothing on the page is keyboard-reachable (the only button is disabled with no
    // hidden sections), so there is no element whose focus ring could be asserted.
    console.log(`${label}: focus: n/a (no focusable elements)`);
    // OK with nothing hidden marks focus and Esc n/a; CI (clean DB, patient 2 in EMPTY) exercises them.
    return state;
  }
  assert(outline, `${label}: keyboard focus did not land on any element (${focusDiag})`);
  if (!disabled) {
    assert(outline.id === 'cs-hidden-toggle', `${label}: Shift+Tab did not return focus to the hidden button`);
  }
  assert(outline.style !== 'none' && outline.width >= 2,
    `${label}: focused element has no visible outline (${outline.style}, ${outline.width}px)`);

  // Opening moves focus to the panel title; Esc closes the layer and hands focus
  // back to the button.
  if (!disabled) {
    await toggle.press('Enter');
    assert(await toggle.getAttribute('aria-expanded') === 'true', `${label}: aria-expanded not true after click`);
    assert(await page.locator('#cs-hidden-panel').isVisible(), `${label}: hidden panel not visible after click`);
    assert(await page.evaluate(() => document.activeElement && document.activeElement.id) === 'cs-hidden-title',
      `${label}: opening the hidden panel did not move focus to #cs-hidden-title`);
    await page.keyboard.press('Escape');
    assert(await toggle.getAttribute('aria-expanded') === 'false', `${label}: aria-expanded not false after Esc`);
    assert(!(await page.locator('#cs-hidden-panel').isVisible()), `${label}: hidden panel still visible after Esc`);
    assert(await page.evaluate(() => document.activeElement && document.activeElement.id) === 'cs-hidden-toggle',
      `${label}: focus did not return to the hidden button after Esc`);
  }
  if (viewport === WIDTHS[0]) {
    await checkAddLinks(page, (await response.json()).blocks, demographicNo, recorder);
  }
  return state;
}

// One stubbed allergies response on its own page and recorder: the injected
// responses (an expected HTTP 500 among them) must not trip the strict assertions
// of the real-endpoint widths. Every case must settle in expectedState with a
// visible, non-empty card and an announcement; verify() adds case-specific checks.
async function checkInjected(context, config, demographicNo, injected) {
  const { label, viewport, status, body, expectedState, verify } = injected;
  const recorder = createRecorder();
  const page = await context.newPage();
  wireStrictPage(page, `chartspace-${label}`, recorder);
  await page.setViewportSize(viewport);
  await useFixtureLayout(page, demographicNo);
  let answered = 0;
  await page.route(ALLERGIES_ROUTE, async (route) => {
    answered++;
    const ids = new URL(route.request().url()).searchParams.get('ids');
    if (!ids || status !== 200) {
      // Alone, or a failure: the whole request answers as injected (a failed batch fails each box).
      await route.fulfill({ status, contentType: 'application/json', body });
      return;
    }
    // A batch: the real answer for the other boxes, with the injected Allergies put in.
    const real = await route.fetch();
    const json = await real.json().catch(() => ({}));
    const blocks = json && typeof json.blocks === 'object' && json.blocks ? json.blocks : {};
    blocks.allergies = JSON.parse(body);
    await route.fulfill({ response: real, contentType: 'application/json', body: JSON.stringify({ ...json, blocks }) });
  });
  try {
    await gotoApp(page, config.baseUrl, pagePath(demographicNo));
    await assertNotErrorPage(page, `${label} load`);
    const state = await waitForSettledCard(page);
    assert(answered > 0, `${label}: no request for Allergies reached the injected route`);
    assert(state === expectedState, `${label}: ended in data-state=${state}, expected ${expectedState}`);
    const add = page.locator(`${CARD} .cs-block-head .cs-add`);
    if (injected.expectAdd) {
      assert(await add.isVisible(), `${label}: missing action to add the first allergy`);
      assert((await add.getAttribute('aria-label'))?.trim().length > 1, `${label}: add link lacks a label`);
    } else {
      assert(await add.count() === 0, `${label}: add action without permission`);
    }
    const text = (await page.locator(CARD).evaluate((node) => node.innerText || '')).trim();
    assert(text.length > 0 && await page.locator(CARD).isVisible(), `${label}: ${state} allergies card has no visible text`);
    await assertAnnouncer(page, label);
    if (verify) {
      await verify(page, label);
    }
    assert(recorder.pageErrors.length === 0, `${label}: the injected response raised an uncaught JavaScript error`);
  } finally {
    await page.unroute(ALLERGIES_ROUTE).catch(() => {});
    await page.close().catch(() => {});
  }
}

// A load error: HTTP 500 is absorbed by the block's load() (response not ok ->
// ERROR), so the card must end in data-state="ERROR" with text, never LOADING.
// The shell's .catch path is covered by scripts/chartspace-shell.test.js (fake DOM).
function loadErrorCase() {
  return {
    label: 'injected-http-500',
    viewport: WIDTHS[0],
    status: 500,
    body: '{"error":"injected by chartspace check"}',
    expectedState: 'ERROR',
  };
}

// NO_ACCESS is never auto-hidden: the card stays in #cs-right and the hidden
// button does not signal data for it.
function noAccessCase() {
  return {
    label: 'injected-no-access',
    viewport: { width: 390, height: 844 },
    status: 200,
    body: JSON.stringify({ status: 'NO_ACCESS', items: [] }),
    expectedState: 'NO_ACCESS',
    verify: async (page, label) => {
      const placement = await page.locator(CARD).evaluate((node) => ({
        inPanel: !!node.closest('#cs-hidden-panel'),
        inRight: !!node.closest('#cs-right'),
        blocks: document.querySelectorAll('.cs-block').length,
      }));
      assert(!placement.inPanel, `${label}: NO_ACCESS card sits inside #cs-hidden-panel`);
      assert(placement.inRight, `${label}: NO_ACCESS card is not in #cs-right`);
      const toggle = page.locator('#cs-hidden-toggle');
      const hasData = await toggle.getAttribute('data-has-data');
      assert(hasData === 'false', `${label}: hidden button has data-has-data=${hasData}, expected false`);
      if (placement.blocks === 1) {
        assert(await toggle.isDisabled(), `${label}: hidden button enabled with a single, visible block`);
      }
    },
  };
}

// A 300-character name with no break points and markup in the text fields: no
// horizontal scroll, the long name shown whole, and markup shown as text only.
function longTextCase() {
  const longName = 'A'.repeat(300);
  return {
    label: 'injected-long-text',
    viewport: { width: 390, height: 844 },
    status: 200,
    body: JSON.stringify({
      status: 'OK',
      items: [
        { description: longName, severityCode: '3', reaction: '', startDate: '' },
        { description: '<b>x</b>', severityCode: '1', reaction: '<i>y</i>', startDate: '' },
      ],
    }),
    expectedState: 'OK',
    verify: async (page, label) => {
      const overflow = await page.evaluate(() => ({
        scrollWidth: document.documentElement.scrollWidth,
        clientWidth: document.documentElement.clientWidth,
      }));
      assert(overflow.scrollWidth <= overflow.clientWidth,
        `${label}: horizontal scroll (${overflow.scrollWidth} > ${overflow.clientWidth})`);
      const rendered = await page.locator(CARD).evaluate((node) => ({
        names: Array.from(node.querySelectorAll('.cs-allergy-name')).map((n) => n.textContent),
        reactions: Array.from(node.querySelectorAll('.cs-allergy-reaction')).map((n) => n.textContent),
        markupElements: node.querySelector('b, i') !== null,
      }));
      assert(rendered.names.some((name) => name.length === longName.length),
        `${label}: the ${longName.length}-character name was not shown whole`);
      assert(rendered.names.includes('<b>x</b>'), `${label}: "<b>x</b>" was not shown literally as text`);
      assert(rendered.reactions.includes('<i>y</i>'), `${label}: "<i>y</i>" was not shown literally as text`);
      assert(!rendered.markupElements, `${label}: server text was parsed into b/i elements inside the card`);
    },
  };
}

async function main() {
  const config = readConfig();
  const demographicNo = process.env.CHARTSPACE_DEMOGRAPHIC_NO || '2';
  assert(/^[1-9]\d*$/.test(demographicNo), 'CHARTSPACE_DEMOGRAPHIC_NO must be a positive integer');
  const recorder = createRecorder();
  const browser = await launchBrowser(config);
  try {
    const context = await newContext(browser, config);
    let page;
    try {
      // No retry: login_lock locks the account after repeated failures.
      page = await login(context, config, recorder);
    } catch (error) {
      throw new SkipCheck(`login did not succeed with the configured credentials: ${error.message}`);
    }
    wireStrictPage(page, 'chartspace', recorder);
    await useFixtureLayout(page, demographicNo, LIVE_LAYOUT);
    for (const viewport of WIDTHS) {
      const state = await checkWidth(page, config.baseUrl, demographicNo, viewport, recorder);
      console.log(`ok ${viewport.width}px allergies=${state}`);
    }
    assertStrictPage(recorder);
    await checkInjected(context, config, demographicNo, loadErrorCase());
    console.log('ok 1180px injected HTTP 500 -> ERROR');
    await checkInjected(context, config, demographicNo, noAccessCase());
    console.log('ok 390px injected NO_ACCESS -> visible card, not hidden');
    await checkInjected(context, config, demographicNo, {
      label: 'injected-empty', viewport: WIDTHS[2], status: 200, expectedState: 'EMPTY', expectAdd: true,
      body: JSON.stringify({ status: 'EMPTY', items: [],
        add: [{ editor: 'rx' }] }),
    });
    console.log('ok 390px injected EMPTY -> visible add link');
    await checkInjected(context, config, demographicNo, longTextCase());
    console.log('ok 390px injected long text and markup -> OK, no scroll, text only');
    await context.close();
  } finally {
    await browser.close().catch(() => {});
  }
}

if (require.main === module) {
  runCheck({ name: 'chartspace', run: main }).catch((error) => {
    console.error(error && error.stack ? error.stack : error);
    process.exitCode = 1;
  });
}
