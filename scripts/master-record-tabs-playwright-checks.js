#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Browser regression check for the patient Master Record: open everything it
 * links to, by clicking it, and fail on any that is broken.
 *
 * WHY THIS EXISTS. The Master Record is the hub a clinician works from -- Appt.
 * History, Billing History, Invoice List, Consultations, Prescriptions, E-Chart,
 * Prevention, Tickler, the AR forms, Documents, eForms, Manage Contacts, Add
 * Relation, Enrollment History, the print/label menu -- and the suite reached
 * almost none of it. `browser-surface` opened the patient edit page and three
 * others; everything else on the page was unguarded. Like the Administration
 * panel, most of these are popupPage() openers, so a break is an HTTP 200 whose
 * inline script throws and leaves a clinician looking at a dead popup.
 *
 * ENTERED THE WAY A CLINICIAN ENTERS IT: login, the schedule's Search control,
 * a search, the patient row. Not a demographic URL. The search step is itself
 * worth asserting -- it is how every clinician reaches every patient.
 *
 * READ-ONLY: it opens each destination and closes it, submits no form, and seeds
 * nothing. Destinations that would mutate or leave the record are in SKIP_ITEMS.
 *
 * Defaults are for the local devcontainer:
 *   npm run test:master-record-tabs-playwright
 *
 * Optional environment (the common contract is in lib/playwright-harness.js):
 *   MASTER_RECORD_SEARCH=FAKE-        surname prefix to search for
 *   MASTER_RECORD_DEMOGRAPHIC_NO=2    prefer this patient from the results.
 *                                     Defaults to 2, not 1: demographic 1's chart
 *                                     answers 500 on the demo dataset because its
 *                                     HRM rows point at report files that never
 *                                     shipped (alpha-11 observation 17).
 *   MASTER_RECORD_WORKFLOW_ENHANCE=false  expect the legacy clinic without the upper PDF toolbar
 *   MASTER_RECORD_LIMIT=0             stop after N items
 *   MASTER_RECORD_TIMEOUT_MS=20000    per-item allowance
 *   MASTER_RECORD_SCREENSHOT_DIR=     capture a screenshot of each failing item
 *
 * IMPLEMENTS: coverage plan section 2.4, `master-record-tabs`
 * (docs/ui-tests/playwright-coverage-plan-2026.08.md). App defects this check
 * finds are recorded in docs/ui-tests/app-findings-log.md, not worked around.
 */

const { checkDemographicLayout } = require('./lib/demographic-layout');
const {
  assert, assertStrictPage, createRecorder, launchBrowser, login, newContext, readConfig, runCheck,
} = require('./lib/playwright-harness');
const {
  clickAndAwaitReload, clickOpensPopup, clickOpensPopupOrNavigates,
} = require('./lib/playwright-ui');
const { assertAuditClean, auditCatalogue, catalogueLinks, dedupe } = require('./lib/playwright-link-audit');

const { releaseChartLocks, closeBrowserWithChartCleanup } = require('./lib/chart-lock-cleanup');

const SKIP_ITEMS = [
  {
    match: /^(log\s*out|exit|close)$/i,
    reason: 'ends the session or the window the remaining items need',
  },
  {
    match: /^(delete|merge)/i,
    reason: 'mutates the patient record; this check is read-only, and the merge flow has its own check',
  },
];

/** Open the schedule's Search control and land on one patient's Master Record. */
async function openMasterRecord(context, schedulePage, recorder, options) {
  const { searchTerm, preferredDemographicNo, timeout } = options;

  // The Search control is conditional in the JSP: a same-tab href to
  // PMmodule/ClientSearch2 with the caisi module loaded, a popupPage2 otherwise
  // (appointmentprovideradminday.jsp, <li id="search">). Assuming either one
  // makes the check wrong on half the deployments, so race them.
  const search = await clickOpensPopupOrNavigates(
    schedulePage,
    schedulePage.locator('#search a').first(),
    {
      context, label: 'patient-search', recorder, timeout,
    },
  );
  const searchPage = search.page;

  await searchPage.locator('#keyword, input[name="keyword"]').first().fill(searchTerm);
  await clickAndAwaitReload(searchPage, searchPage.locator("input[type='submit']").first(), {
    timeout, label: 'the patient search',
  });

  // The Master Record control on a result row, as demographicsearchresults.jsp
  // renders it: a[title="Master Demographic File"] whose onclick is
  // popup(800,1200,'DemographicEdit?demographic_no=N'). Matching on the title is
  // what distinguishes it from the E / Rx / T / C badges in the same row, which
  // go to the chart, prescriptions, tickler and consultations instead.
  const results = searchPage.locator('a[title="Master Demographic File"], button[title="Master Demographic File"]');
  const resultCount = await results.count();
  // The TERM IS NOT IN THE MESSAGE. MASTER_RECORD_SEARCH is a patient surname,
  // and runCheck() writes a thrown message to stdout and into RESULT_JSON,
  // which CI archives. Naming the variable instead of its value loses nothing:
  // whoever set it can read it back, and nobody else needs to.
  assert(resultCount > 0,
    'The patient search returned no rows; set MASTER_RECORD_SEARCH to a surname present in this dataset');

  // Prefer the configured patient so the run is deterministic across datasets;
  // fall back to the first row rather than failing on a dataset that lacks it.
  let chosen = results.first();
  let chosenNo = '';
  for (let index = 0; index < resultCount; index += 1) {
    const candidate = results.nth(index);
    // A literal pattern, compared numerically: building the regex from the
    // environment value would be a dynamic RegExp, which the repo's Semgrep
    // rules flag (and rightly -- nothing here needs one).
    const targetAttr = (await candidate.getAttribute('onclick')) || (await candidate.getAttribute('data-url')) || '';
    const found = targetAttr.match(/demographic_no=(\d+)/);
    if (index === 0 && found) {
      chosenNo = found[1];
    }
    if (found && found[1] === String(preferredDemographicNo)) {
      chosen = candidate;
      chosenNo = found[1];
      break;
    }
  }

  // THE POINT OF THIS FUNCTION. The row's onclick is popup(...), so the Master
  // Record opens in a NEW window. Keeping the search page here would audit the
  // search results and report them as the Master Record -- every item green,
  // nothing of the record actually checked.
  const masterPage = await clickOpensPopup(searchPage, chosen, {
    context, label: 'master-record', recorder, timeout,
  });

  const landed = masterPage.url().match(/demographic_no=(\d+)/);
  assert(landed, `The Master Record popup did not land on a demographic page (${masterPage.url().split('?')[0]})`);
  if (chosenNo) {
    // Neither number is printed: both are PHI-correlating identifiers, and the
    // only thing a reader needs is that the popup opened a DIFFERENT record
    // than the row that was clicked -- which is what the assertion says.
    assert(landed[1] === chosenNo,
      'The Master Record popup opened a different patient record than the result row that was clicked, '
      + 'so everything audited after this belongs to the wrong patient');
  }

  const body = await masterPage.locator('body').innerText({ timeout }).catch(() => '');
  assert(body.trim().length > 0, 'The Master Record rendered a blank page');
  // demographicNo is deliberately NOT returned, and no caller reads it -- all
  // five destructure { masterPage } alone.
  //
  // Not because the return value is archived: runCheck() writes
  // { name, outcome, detail, durationMs } and no more, so a returned object
  // does not reach RESULT_JSON. What IS archived is `detail`, the thrown
  // message -- and an identifier that has crossed into five call sites is one
  // interpolation away from appearing in one. Keeping it out of the return is
  // the cheap end of that.
  return { masterPage, searchPage };
}

/** The workflow-enhanced clinic can have zero, one or several provider schedules. */
async function checkAvailableAppointments(page, timeout) {
  const days = page.locator('.record-appointment-day:visible');
  if (!await days.count()) return;
  const valid = await days.evaluateAll(buttons => {
    const ids = new Set();
    return buttons.every(button => {
      const id = button.getAttribute('aria-controls');
      const panel = document.getElementById(id);
      if (!id || ids.has(id) || !(panel instanceof HTMLDialogElement) || panel.open) return false;
      ids.add(id);
      const heading = document.getElementById(panel.getAttribute('aria-labelledby'));
      const slots = [...panel.querySelectorAll('a[data-popup="page"]')];
      return button.getAttribute('aria-haspopup') === 'dialog' && button.textContent.trim()
        && heading?.textContent.includes(button.textContent.trim()) && !heading.textContent.includes('???')
        && slots.length && slots.every(link => link.textContent.trim() && link.dataset.popupUrl);
    });
  });
  assert(valid, 'Provider dates must open unique, labeled appointment dialogs with booking links');
  const viewport = page.viewportSize();
  try {
    const day = days.first();
    for (const [width, key] of [[1280, 'Enter'], [320, 'Space']]) {
      if (viewport) await page.setViewportSize({ width, height: 850 });
      await day.press(key, { timeout });
      const panel = page.locator('dialog.record-appointment-times[open]');
      await panel.waitFor({ state: 'visible', timeout });
      assert(await panel.evaluate(el => el.contains(document.activeElement)
        && el.scrollWidth <= el.clientWidth + 1 && el.getBoundingClientRect().right <= innerWidth + 1),
      'Appointment times must receive focus and fit inside the viewport');
      if (key === 'Enter') {
        // Exercise the real JSP, without saving a booking or logging any chart values.
        const slot = panel.locator('a[data-popup="page"]').first();
        const target = await slot.evaluate(a => new URL(a.dataset.popupUrl, document.baseURI).href);
        const [popup] = await Promise.all([
          page.waitForEvent('popup', { timeout }),
          slot.press('Enter', { timeout }),
        ]);
        try {
          await popup.waitForURL(url => url.pathname.endsWith('/appointment/addappointment'),
            { waitUntil: 'domcontentloaded', timeout });
          const validBooking = await popup.evaluate(href => {
            const params = new URL(href).searchParams;
            const fields = ['provider_no', 'demographic_no', 'start_time', 'duration'];
            const date = ['year', 'month', 'day'].map(k => params.get(k)?.padStart(2, '0')).join('-');
            return !!document.querySelector('form #reason')
              && document.getElementById('appointment_date')?.value === date
              && fields.every(name => params.get(name)
                && document.querySelector('input[name="' + name + '"]')?.value === params.get(name));
          }, target);
          assert(validBooking, 'Quick booking must open the selected patient, provider, date, time and duration');
        } finally {
          await popup.close();
          await page.bringToFront();
        }
        await page.keyboard.press('Escape');
      } else {
        await panel.getByRole('button').press('Enter', { timeout });
      }
      await panel.waitFor({ state: 'hidden', timeout });
      assert(await day.evaluate(el => el === document.activeElement), 'Closing appointment times lost keyboard focus');
    }
  } finally {
    if (viewport) await page.setViewportSize(viewport);
  }
}

/** Assert the layout without copying chart values into test diagnostics. */
async function checkMasterRecordLayout(page, timeout) {
  const banner = page.locator('.TopStatusBar');
  assert(await banner.isVisible(), 'The Master Record patient context is hidden');
  assert(!await banner.evaluate(el => el.textContent.includes('???')), 'The banner contains an unresolved translation');
  const correctPalette = await page.evaluate(() => {
    const matches = (selector, expected) => {
      const headers = document.querySelectorAll(selector);
      return headers.length > 0 && [...headers].every(el => getComputedStyle(el).backgroundColor === expected);
    };
    return matches('.MainTableTopRowLeftColumn', 'rgb(0, 91, 137)')
      && matches('.MainTableLeftColumn .Header td', 'rgb(185, 229, 250)')
      && matches('#viewDemographics2 .demographicSection > h3', 'rgb(185, 229, 250)')
      && matches('#viewDemographics2 .demographicSection', 'rgb(243, 243, 243)')
      && [...document.querySelectorAll('.demo-toolbar button, .record-print summary, .record-actions input[type="button"], .record-actions a')]
        .every(button => {
          const style = getComputedStyle(button);
          return style.backgroundColor === 'rgb(51, 122, 183)' && style.color === 'rgb(255, 255, 255)';
        });
  });
  assert(correctPalette, 'The Master Record banner, sidebar, heading or action button has an unexpected colour');
  await checkDemographicLayout(page, '#updatedelete');
  await checkAvailableAppointments(page, timeout);
  const print = page.locator('.record-print');
  const summary = print.locator('summary');
  const enhanced = process.env.MASTER_RECORD_WORKFLOW_ENHANCE !== 'false';
  if (enhanced) {
    const options = print.locator('input[data-popup-url]');
    assert(await summary.isVisible() && !await print.evaluate(el => el.open), 'Print options should start collapsed');
    assert(await summary.evaluate(el => el.textContent.trim().length > 0 && !el.textContent.includes('???')),
      'The PDF disclosure has no localized label');
    await summary.press('Enter', { timeout });
    assert(await options.count() >= 6 && await options.first().isVisible(), 'PDF actions did not expand');
    await page.keyboard.press('Tab');
    assert(await options.first().evaluate(el => el === document.activeElement), 'Tab did not reach the first PDF action');
    await page.keyboard.press('Shift+Tab');
    await page.keyboard.press('Space');
    assert(await options.first().isHidden() && await summary.evaluate(el => el === document.activeElement),
      'Collapsing PDF actions lost keyboard focus');
  } else {
    assert(await page.locator('.record-actions, .record-print, .record-appointment-day:visible').count() === 0,
      'A clinic with workflow_enhance=false must not show enhanced Master Record actions');
  }
  const toggle = page.locator('#toggleEmptyFields');
  const readView = page.locator('#viewDemographics2');
  await toggle.press('Enter', { timeout });
  assert(await toggle.getAttribute('aria-expanded') === 'true'
    && !await readView.evaluate(el => el.classList.contains('hide-empties')), 'Show all fields did not expand the view');
  await toggle.press('Space', { timeout });
  assert(await toggle.getAttribute('aria-expanded') === 'false'
    && await readView.evaluate(el => el.classList.contains('hide-empties')), 'Hide empty fields did not restore the view');
  const search = page.locator('#masterRecordSearch');
  await search.click({ timeout });
  const searchPanel = page.locator('#searchTable');
  assert(await searchPanel.isVisible(), 'Search did not open');
  assert(await searchPanel.locator('[name="keyword"]').evaluate(input => document.activeElement === input),
    'Search did not move focus to the keyword field');
  await checkDemographicLayout(page, '#searchTable');
  await search.click({ timeout });
  assert(await page.locator('#searchTable').isHidden(), 'Search did not close');

  const viewport = page.viewportSize();
  if (!viewport) return;
  try {
    await page.setViewportSize({ width: 1280, height: 860 });
    await page.emulateMedia({ media: 'print' });
    const fillsPage = await page.locator('.MainTable').first().evaluate(table => {
      const main = table.querySelector('.MainTableRightColumn');
      return main.getBoundingClientRect().width >= table.getBoundingClientRect().width * 0.95;
    });
    assert(fillsPage, 'The printed summary is constrained to the hidden shortcuts column');
    await page.emulateMedia({ media: null });
    if (enhanced) {
      await summary.click({ timeout });
      for (const width of [1280, 768, 390, 320]) {
        await page.setViewportSize({ width, height: 860 });
        const fits = await print.evaluate(el => el.open && [...el.querySelectorAll('summary, input')].every(item => {
          const rect = item.getBoundingClientRect();
          return rect.width > 0 && rect.left >= -1 && rect.right <= document.documentElement.clientWidth + 1
            && item.scrollWidth <= item.clientWidth + 1;
        }));
        assert(fits, 'An expanded print action is clipped at ' + width + 'px');
      }
      await summary.click({ timeout });
    }
    for (const width of [1280, 768, 390]) {
      await page.setViewportSize({ width, height: 860 });
      if (width === 390) {
        const shortcuts = page.locator('#recordShortcuts');
        await shortcuts.click({ timeout });
        assert(await page.locator('#appt_table').isVisible(), 'The shortcuts did not open on a narrow screen');
        await shortcuts.click({ timeout });
        assert(await page.locator('#recordLinks').isHidden(), 'The shortcuts did not close on a narrow screen');
      }
      const layout = await readView.evaluate(view => {
        const left = view.querySelector('.leftSection').getBoundingClientRect();
        const right = view.querySelector('.rightSection').getBoundingClientRect();
        const clipped = [...view.querySelectorAll('li > .info')].some(el =>
          el.clientWidth > 0 && el.scrollWidth > el.clientWidth + 1);
        return { stacked: right.top >= left.bottom - 1, clipped };
      });
      assert(layout.stacked === (width < 961), 'Master Record sections did not adapt to the viewport');
      assert(!layout.clipped, 'A Master Record value overflows its row');
    }
  } finally {
    await page.emulateMedia({ media: null });
    await page.setViewportSize(viewport);
  }
}

async function main() {
  const config = readConfig();
  const searchTerm = process.env.MASTER_RECORD_SEARCH || 'FAKE-';
  const preferredDemographicNo = process.env.MASTER_RECORD_DEMOGRAPHIC_NO || '2';
  const limit = Number(process.env.MASTER_RECORD_LIMIT || '0');
  const timeout = Number(process.env.MASTER_RECORD_TIMEOUT_MS || '20000');
  const screenshotDir = process.env.MASTER_RECORD_SCREENSHOT_DIR || '';

  const recorder = createRecorder();
  const browser = await launchBrowser(config);
  try {
    const context = await newContext(browser, config);
    const checkScripts = await require('./lib/master-record-scripts').monitorRecordScripts(context);
    const schedulePage = await login(context, config, recorder);
    const { masterPage } = await openMasterRecord(context, schedulePage, recorder, {
      searchTerm, preferredDemographicNo, timeout,
    });

    // The getting-there pages carry no per-item attribution -- auditCatalogue
    // snapshots from here on -- so anything the browser reported while logging
    // in, searching and landing on the record has to be asserted now or it is
    // recorded and thrown away.
    assertStrictPage(recorder, ['login', 'patient-search', 'master-record']);

    await checkMasterRecordLayout(masterPage, timeout);
    await checkScripts(masterPage);
    const items = dedupe(await catalogueLinks(masterPage));
    assert(items.length > 0, 'The Master Record offered no navigable links at all');

    const result = await auditCatalogue({
      context,
      hostPage: masterPage,
      items,
      recorder,
      labelPrefix: 'master-record',
      skipRules: SKIP_ITEMS,
      limit,
      timeout,
      screenshotDir,
      beforePopupClose: page => releaseChartLocks(context, config.baseUrl, [page]),
    });

    console.log(`  opened ${result.opened.length} Master Record item(s), skipped ${result.skipped} by policy`);
    assertAuditClean(result, { surface: 'Master Record', minimumOpened: limit ? 1 : 8 });
    return { opened: result.opened.length, skipped: result.skipped };
  } finally {
    await closeBrowserWithChartCleanup(browser, config.baseUrl);
  }
}

if (require.main === module) {
  runCheck({ name: 'master-record-tabs', run: main });
}

module.exports = { SKIP_ITEMS, checkMasterRecordLayout, main, openMasterRecord };
