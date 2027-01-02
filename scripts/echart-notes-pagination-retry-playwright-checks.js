#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Issue #3609: one failed pagination fetch used to stop loading older notes for the rest of the
 * chart session. ChartNotesAjax.jsp reports the rendered count in a trailing batch marker;
 * a response missing that marker (a 500, a CSRF rejection, a login redirect, a dropped connection)
 * left notesLastBatchSize at -1, which notesLoader() read as "the chart is fully loaded": the scroll
 * poll was cleared for good, the throbber hid, and nothing told the clinician.
 *
 * User path: Schedule ▸ Search ▸ Master Record ▸ E-Chart (first page of notes) ▸ scroll the note pane
 * to the top (older notes page in) ▸ "Load All Notes". The failures are injected at the network layer
 * with Playwright routes on the CaseManagementViewNotesPage POST the pane makes, so the
 * application code is the real one end to end.
 *
 * Asserts, on an owned patient with 45 signed notes dated 10 days apart:
 *   1. a pagination fetch answered 401 (what an expired session gets on an AJAX call) shows the
 *      "Older notes could not be loaded" indicator with its Retry link, inserts nothing into the
 *      pane, rolls the offset back and leaves the scroll poll armed;
 *   2. the next scroll to the top asks for the SAME batch again and, once it renders, the indicator
 *      hides and paging continues until all 45 notes are present exactly once, in date order;
 *   2b. a 200 page that is not the fragment (what expired.jsp and domain-error.jsp answer) is taken
 *      back out of the pane, counts as a failed fetch, and paging goes on to all 45;
 *   3. a persistent error (every pagination request answered 500) is retried only
 *      NOTES_MAX_FAILED_LOADS (3) times, after which the poll stops: no request a second, the error
 *      page is never inserted at the top of the chart, and the indicator stays up;
 *   4. the indicator's Retry link, once the server answers again, loads the batch, re-arms the poll,
 *      and paging continues to all 45;
 *   5. a failed Load All Notes can simply be clicked again;
 *   6. a note save (the one fragment reload an operator reaches; filter and Full/Quick chart reloads
 *      share the path) starts paging over from the first page, so after paging to 40 notes and
 *      saving, scrolling to the top still reaches all 45 once each;
 *   7. Load All during a pending page waits for it (#7697). A 500 on that page or a partial
 *      200 on Load All recovers with Retry, preserving order and scroll position. A filter
 *      reset supersedes both the pending request and the queued click.
 *
 * Fixtures: the owned FAKE-PW patient with 45 SQL-seeded notes (token FAKE-PW<hex> NOTEnn); every note,
 * eChart and note-support row of the patient is deleted in cleanup and asserted gone.
 * The 401 and 500s this check provokes are consumed from the strict recorder exactly as drawn (that
 * status on the CaseManagementViewNotesPage POST and the browser's console line for each); any other signal
 * stays strict.
 */
const h = require('./lib/playwright-harness');
const {runWorkflow, expectValue} = require('./lib/workflow-session');
const {waitForNavbars} = require('./echart-navbar-modules-playwright-checks');

const TOTAL = 45;
const PAGE = 20;
const MAX_FAILED_LOADS = 3;
const pad = n => String(n).padStart(2, '0');
// Chart actions carry ?chartContext=...; match the action with or without a query.
const NOTES_ROUTE = url => url.pathname.endsWith('/CaseManagementViewNotesPage');
const NOTE_SAVE_ROUTE = url => url.pathname.endsWith('/CaseManagementEntrySave');

/** A chart must become usable even while its print icon is still in flight. */
async function openChartBeforePrintIcon(s, firstPage) {
  const icon = h.appUrl(s.config.baseUrl, '/encounter/graphics/printer.png');
  let resumeImage;
  const pending = new Promise(resolve => { resumeImage = resolve; });
  const holdImage = async route => {
    await pending;
    await route.continue();
  };
  await s.context.route(icon, holdImage);
  async function verifyChart() {
    try {
      const request = await s.context.waitForEvent('request', {
        predicate: request => request.url() === icon && request.resourceType() === 'image',
        timeout: 30000,
      });
      const chart = request.frame().page();
      await chart.bringToFront();
      await waitForNavbars(chart, 30000);
      await firstPage(chart);
      const editor = chart.locator('#caseManagementEntryForm textarea[name="caseNote_note"]');
      await editor.waitFor({state: 'visible', timeout: 30000});
      h.assert(await editor.isEditable(), 'The note editor was not editable while the print icon was pending');
      const ready = await chart.evaluate(() => ({
        state: document.readyState, patient: String(window.demographicNo), provider: String(window.providerNo),
        csrf: Boolean(window.CarlosAjax?.getCsrfToken()),
      }));
      h.assert(ready.state === 'interactive' && ready.patient === String(s.patient)
        && ready.provider === String(s.provider) && ready.csrf,
      'Expected the owned, authenticated chart to be ready before the image finished');
      return chart;
    } finally {
      resumeImage();
    }
  }
  try {
    // The normal Master Record opener also waits for network idle. Check the
    // requesting frame while the opener runs, then let the genuine image finish.
    const [verified, opened] = await Promise.allSettled([verifyChart(), s.chart({navbarTimeout: 30000})]);
    if (verified.status === 'rejected') throw verified.reason;
    if (opened.status === 'rejected') throw opened.reason;
    h.assert(verified.value === opened.value, 'The pending image and the owned chart came from different pages');
    return opened.value;
  } finally {
    await s.context.unroute(icon, holdImage);
  }
}

/** The pagination POST the notes pane makes, or null for any other request to its address. */
function paginationParams(request) {
  if (request.method() !== 'POST' || !NOTES_ROUTE(new URL(request.url()))) return null;
  const params = new URLSearchParams(request.postData() || '');
  if (!params.has('offset')) return null;
  return {offset: Number(params.get('offset')), numToReturn: Number(params.get('numToReturn'))};
}

async function workflow(s) {
  const {sql, patient, provider, marker, recorder} = s;
  const q = h.sqlString;
  s.cleanup(() => {
    const owned = `SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient}`;
    sql.execute(`DELETE FROM casemgmt_issue_notes WHERE note_id IN (${owned});
      DELETE FROM casemgmt_note_ext WHERE note_id IN (${owned});
      DELETE FROM casemgmt_note_link WHERE note_id IN (${owned});
      DELETE FROM casemgmt_note WHERE demographic_no=${patient};
      DELETE FROM eChart WHERE demographicNo=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient}`) === '0', 'Owned notes were not removed');
  });
  const program = sql.value(`SELECT id FROM program WHERE name='OSCAR' ORDER BY id LIMIT 1`);
  const role = sql.value(`SELECT role_id FROM program_provider WHERE provider_no=${q(provider)} AND program_id=${program || 0} LIMIT 1`);
  h.assert(program && role, 'The default OSCAR program or the test provider\'s role in it is missing');
  const values = [];
  const sharedRevision = q(sql.value('SELECT UUID()'));
  const addNote = (number, daysOld, revision) => values.push(
    `(NOW(),DATE_SUB(NOW(), INTERVAL ${daysOld} DAY),${patient},${q(provider)},${q(`${marker} NOTE${pad(number)}`)},1,${q(provider)},'',${q(program)},${q(role)},'x',${revision},'0',0)`);
  for (let i = 1; i <= TOTAL; i += 1) {
    // The two rows on either side of each page boundary have identical dates. NOTE99 is the
    // older saved version of NOTE03 and must never surface as a separate timeline entry.
    if (i === 3) addNote(99, 1000, sharedRevision);
    const revision = i === 3 ? sharedRevision : ['NULL', "''", "'   '", 'UUID()'][i % 4];
    addNote(i, 10 * (1 + Math.floor(i / 2)), revision);
  }
  sql.execute(`INSERT INTO casemgmt_note (update_date,observation_date,demographic_no,provider_no,note,signed,signing_provider_no,
    encounter_type,program_no,reporter_caisi_role,history,uuid,locked,archived) VALUES ${values.join(',')}`);
  // The labels, including those on tied dates, give an independent expected ID sequence.
  // Exclude the older revision of NOTE03.
  const noteIds = sql.rows(`SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient}
    AND note <> ${q(`${marker} NOTE99`)} ORDER BY note DESC`).map(([id]) => `n${id}`);
  h.assert(noteIds.length === TOTAL, 'Unexpected number of seeded notes');

  /** The owned notes the pane shows, in display order, as numbers (NOTE07 -> 7). */
  const shown = chart => chart.evaluate(m => {
    const text = document.getElementById('encMainDiv').innerText;
    // m is the workflow's fixed-prefix hexadecimal fixture marker, not application input.
    // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp
    return (text.match(new RegExp(`${m} NOTE\\d\\d`, 'g')) || []).map(x => Number(x.slice(-2)));
  }, marker);
  const range = (from, to) => Array.from({length: to - from + 1}, (_, i) => from + i);
  const descending = (hi, lo) => range(lo, hi).reverse(); // oldest (highest number) first, as the pane lists them
  const paneState = chart => chart.evaluate(() => ({
    offset: window.notesOffset,
    failed: window.notesFailedLoads,
    retrieveOk: window.notesRetrieveOk,
    pollArmed: window.notesScrollCheckInterval !== null,
    indicator: (() => { const el = document.getElementById('notesLoadFailed'); return el && el.offsetParent !== null; })(),
    throbber: (() => { const el = document.getElementById('notesLoading'); return el && el.offsetParent !== null; })(),
    paneText: document.getElementById('encMainDiv').innerText,
  }));
  // All windows edit the same patient's note. Closing a window sends its release
  // asynchronously. Wait for that release before opening the next editor, or the old
  // window can release the new editor's lock while the test is paging through notes.
  const editorLocks = `SELECT COUNT(*) FROM casemgmt_note_lock
    WHERE demographic_no=${patient} AND provider_no=${q(provider)}`;
  async function reopenChart(previous) {
    await expectValue(sql, editorLocks, '1', 'The open chart did not hold its note lock');
    await Promise.all([
      previous.waitForEvent('close', {timeout: 20000}),
      previous.close({runBeforeUnload: true}),
    ]);
    await expectValue(sql, editorLocks, '0', 'The previous chart did not release its note lock');
    return s.chart();
  }
  const firstPage = async chart => {
    await chart.waitForFunction(m => {
      const pane = document.getElementById('encMainDiv');
      // m is the workflow's fixed-prefix hexadecimal fixture marker.
      // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp
      return pane && (pane.innerText.match(new RegExp(`${m} NOTE\\d\\d`, 'g')) || []).length >= 20;
    }, marker, {timeout: 20000});
    await chart.waitForTimeout(1500);
    const notes = await shown(chart);
    h.assert(JSON.stringify(notes) === JSON.stringify(descending(PAGE, 1)),
      `The first page should list NOTE20 down to NOTE01 once each, it lists ${JSON.stringify(notes)}`);
  };
  /** Keep the pane at the top (where the poll pages) until every owned note is present. */
  const allLoaded = chart => chart.waitForFunction(({m, total}) => {
    document.getElementById('encMainDivWrapper').scrollTop = 0;
    // m is the workflow's fixed-prefix hexadecimal fixture marker, not application input.
    // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp
    return (document.getElementById('encMainDiv').innerText.match(new RegExp(`${m} NOTE\\d\\d`, 'g')) || []).length >= total;
  }, {m: marker, total: TOTAL}, {timeout: 40000, polling: 500})
    .catch(() => { throw new Error('Scrolling to the top did not page in all 45 notes within 40 s'); });
  /** Keep the pane at the top until the indicator is showing. */
  const indicatorShown = chart => chart.waitForFunction(() => {
    document.getElementById('encMainDivWrapper').scrollTop = 0;
    const el = document.getElementById('notesLoadFailed');
    return el && el.offsetParent !== null;
  }, null, {timeout: 15000, polling: 500})
    .catch(() => { throw new Error('The "notes could not be loaded" indicator did not appear after the failed pagination fetch'); });
  /** Keep the pane at the top until the failure cap has cleared the poll. */
  const pollStopped = chart => chart.waitForFunction(() => {
    document.getElementById('encMainDivWrapper').scrollTop = 0;
    return window.notesScrollCheckInterval === null;
  }, null, {timeout: 20000, polling: 500})
    .catch(() => { throw new Error('The scroll poll was not stopped after repeated failed fetches (it would retry once a second for ever)'); });
  /** Consume the error statuses this check drew, and only those; everything else stays strict. */
  const consumeProvokedErrors = (status, expected) => {
    let consumed = 0;
    for (let i = recorder.badResponses.length - 1; i >= 0; i -= 1) {
      const entry = recorder.badResponses[i];
      if (entry.status === status && entry.method === 'POST' && /\/CaseManagementViewNotesPage(?:\?|$)/.test(entry.url)) {
        recorder.badResponses.splice(i, 1);
        consumed += 1;
      }
    }
    for (let i = recorder.consoleIssues.length - 1; i >= 0; i -= 1) {
      const entry = recorder.consoleIssues[i];
      // Chrome's "Failed to load resource: the server responded with a status of NNN" line
      // carries the URL in its location, not in its text.
      if (entry.text.includes(`status of ${status} (`) && /CaseManagementViewNotesPage/.test((entry.location && entry.location.url) || '')) {
        recorder.consoleIssues.splice(i, 1);
      }
    }
    h.assert(consumed === expected, `The browser recorded ${consumed} provoked ${status}(s) on the notes fetch, expected ${expected}`);
  };

  // What UnauthenticatedRejectionResolver answers an AJAX caller whose session has expired.
  const SESSION_EXPIRED = JSON.stringify({error: 'unauthenticated', message: 'Session expired, sign in again'});
  const ERROR_PAGE = '<!DOCTYPE html><html><body><h1>HTTP Status 500 - Internal Server Error</h1><p>CARLOS Error: injected by the check</p></body></html>';
  // What CaseManagementViewNotesPage answers, with status 200, when the session has lost its role.
  const EXPIRED_PAGE = '<!DOCTYPE html><html><head><title>Session Expired</title></head><body><h3>Your session has expired. Please login</h3></body></html>';

  let chart;
  await s.step('the 20 newest notes, editor and both sidebars are ready while the print icon is pending', async () => {
    chart = await openChartBeforePrintIcon(s, firstPage);
  });

  let seen = [];
  await s.step('a pagination fetch answered 401 (session expired) shows the indicator, inserts nothing and keeps the poll armed', async () => {
    seen = [];
    let faked = false;
    await chart.route(NOTES_ROUTE, async route => {
      const page = paginationParams(route.request());
      if (!page) return route.continue();
      seen.push(page);
      if (!faked && page.offset === PAGE) {
        faked = true;
        // A session that expired mid-chart: the AJAX caller is answered 401 with a JSON body,
        // which carries none of ChartNotesAjax.jsp's bootstrap scripts.
        return route.fulfill({status: 401, contentType: 'application/json', body: SESSION_EXPIRED});
      }
      return route.continue();
    });
    await indicatorShown(chart);
    const state = await paneState(chart);
    const indicatorText = await chart.locator('#notesLoadFailed').innerText();
    h.assert(/older notes could not be loaded/i.test(indicatorText), `The indicator reads "${indicatorText}", not the expected message`);
    h.assert(await chart.locator('#notesLoadFailed button', {hasText: /retry/i}).count() === 1, 'The indicator offers no Retry button');
    h.assert(!state.paneText.includes('unauthenticated') && !state.paneText.includes('Session expired'),
      'The 401 body was inserted into the notes pane');
    h.assert(JSON.stringify(await shown(chart)) === JSON.stringify(descending(PAGE, 1)), 'The first page of notes was disturbed by the failed fetch');
    h.assert(state.offset === 0, `notesOffset was not rolled back after the failed fetch (it is ${state.offset})`);
    h.assert(state.failed === 1, `notesFailedLoads should be 1 after one failure, it is ${state.failed}`);
    h.assert(state.retrieveOk === true, 'one failed fetch was treated as the end of the chart (notesRetrieveOk false)');
    h.assert(state.pollArmed, 'one failed fetch cleared the scroll poll for the rest of the session');
    h.assert(!state.throbber, 'The loading throbber is still showing after the failed fetch');
    consumeProvokedErrors(401, 1);
  });

  await s.step('the next scroll to the top retries the same batch, the indicator hides and paging continues to all 45', async () => {
    await allLoaded(chart);
    h.assert(seen.length >= 2 && seen[0].offset === PAGE && seen[1].offset === PAGE,
      `The retry should ask for offset ${PAGE} again; the pane requested ${JSON.stringify(seen.map(p => p.offset))}`);
    // The batch that comes back empty is the last one; wait for it so the final state is settled.
    await chart.waitForFunction(() => {
      document.getElementById('encMainDivWrapper').scrollTop = 0;
      return window.notesLastBatchSize === 0;
    }, null, {timeout: 15000, polling: 500}).catch(() => {});
    const notes = await shown(chart);
    h.assert(JSON.stringify(notes) === JSON.stringify(descending(TOTAL, 1)),
      `After paging the pane should list NOTE45 down to NOTE01 once each, it lists ${notes.length} notes: ${JSON.stringify(notes)}`);
    const state = await paneState(chart);
    h.assert(!state.indicator, 'The indicator is still showing after a successful retry');
    h.assert(state.failed === 0, 'The failure streak was not reset by the successful retry');
    h.assert(!state.pollArmed, 'The poll kept running after the server reported the chart fully loaded');
    await chart.unroute(NOTES_ROUTE);
  });

  await s.step('a 200 page that is not the fragment is taken back out of the pane and paging goes on', async () => {
    chart = await reopenChart(chart);
    await firstPage(chart);
    let faked = false;
    await chart.route(NOTES_ROUTE, async route => {
      const page = paginationParams(route.request());
      if (!page) return route.continue();
      if (!faked && page.offset === PAGE) {
        faked = true;
        return route.fulfill({status: 200, contentType: 'text/html', body: EXPIRED_PAGE});
      }
      return route.continue();
    });
    await indicatorShown(chart);
    const state = await paneState(chart);
    h.assert(!state.paneText.includes('session has expired'), 'The 200 "session expired" page was left above the notes');
    h.assert(JSON.stringify(await shown(chart)) === JSON.stringify(descending(PAGE, 1)), 'The first page of notes was disturbed by the 200 page');
    h.assert(state.failed === 1 && state.offset === 0 && state.pollArmed, `A 200 non-fragment page was not treated as a failed fetch (failed=${state.failed}, offset=${state.offset}, poll=${state.pollArmed})`);
    await allLoaded(chart);
    const notes = await shown(chart);
    h.assert(JSON.stringify(notes) === JSON.stringify(descending(TOTAL, 1)),
      `After the retry the pane should list NOTE45 down to NOTE01 once each, it lists ${notes.length} notes`);
    h.assert(!(await paneState(chart)).paneText.includes('session has expired'), 'The "session expired" text reappeared in the pane');
    await chart.unroute(NOTES_ROUTE);
  });

  await s.step('a persistent 500 is retried only three times, then the poll stops and nothing is inserted into the pane', async () => {
    chart = await reopenChart(chart);
    await firstPage(chart);
    seen = [];
    await chart.route(NOTES_ROUTE, async route => {
      const page = paginationParams(route.request());
      if (!page) return route.continue();
      seen.push(page);
      return route.fulfill({status: 500, contentType: 'text/html', body: ERROR_PAGE});
    });
    await pollStopped(chart);
    const requestsAtStop = seen.length;
    // Hold the pane at the top for a while longer: a stopped poll issues nothing more.
    await chart.waitForTimeout(3500);
    await chart.evaluate(() => { document.getElementById('encMainDivWrapper').scrollTop = 0; });
    await chart.waitForTimeout(1500);
    h.assert(seen.length === MAX_FAILED_LOADS && requestsAtStop === MAX_FAILED_LOADS,
      `Expected exactly ${MAX_FAILED_LOADS} retries of the failing batch, the pane made ${seen.length} requests: ${JSON.stringify(seen.map(p => p.offset))}`);
    h.assert(seen.every(p => p.offset === PAGE), `Every retry should ask for offset ${PAGE}; the pane asked for ${JSON.stringify(seen.map(p => p.offset))}`);
    const state = await paneState(chart);
    h.assert(state.indicator, 'The indicator is not showing after the failure cap stopped the poll');
    h.assert(state.failed === MAX_FAILED_LOADS, `notesFailedLoads is ${state.failed}, expected ${MAX_FAILED_LOADS}`);
    h.assert(!state.paneText.includes('Internal Server Error') && !state.paneText.includes('injected by the check'),
      'The 500 error page was inserted at the top of the notes pane');
    h.assert(JSON.stringify(await shown(chart)) === JSON.stringify(descending(PAGE, 1)), 'The first page of notes was disturbed by the failed fetches');
    consumeProvokedErrors(500, MAX_FAILED_LOADS);
  });

  await s.step('Retry loads the batch once the server answers again, re-arms the poll and paging continues to all 45', async () => {
    await chart.unroute(NOTES_ROUTE);
    seen = [];
    await chart.route(NOTES_ROUTE, async route => {
      const page = paginationParams(route.request());
      if (page) seen.push(page);
      return route.continue();
    });
    await chart.locator('#notesLoadFailed button', {hasText: /retry/i}).click();
    await chart.waitForFunction(({m, want}) => {
      // m is the workflow's fixed-prefix hexadecimal fixture marker, not application input.
      // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp
      return (document.getElementById('encMainDiv').innerText.match(new RegExp(`${m} NOTE\\d\\d`, 'g')) || []).length >= want;
    }, {m: marker, want: 2 * PAGE}, {timeout: 15000}).catch(() => { throw new Error('Retry did not load the second page of notes within 15 s'); });
    h.assert(seen.length >= 1 && seen[0].offset === PAGE && seen[0].numToReturn === PAGE,
      `Retry should ask for offset ${PAGE}; the pane requested ${JSON.stringify(seen)}`);
    let state = await paneState(chart);
    h.assert(!state.indicator, 'The indicator is still showing after Retry succeeded');
    h.assert(state.failed === 0, 'The failure streak was not reset by Retry');
    h.assert(state.pollArmed, 'Retry did not re-arm the scroll poll');
    await allLoaded(chart);
    await chart.waitForFunction(() => {
      document.getElementById('encMainDivWrapper').scrollTop = 0;
      return window.notesLastBatchSize === 0;
    }, null, {timeout: 15000, polling: 500}).catch(() => {});
    const notes = await shown(chart);
    h.assert(JSON.stringify(notes) === JSON.stringify(descending(TOTAL, 1)),
      `After Retry and paging the pane should list NOTE45 down to NOTE01 once each, it lists ${notes.length} notes`);
    state = await paneState(chart);
    h.assert(!state.pollArmed, 'The poll kept running after the server reported the chart fully loaded');
    await chart.unroute(NOTES_ROUTE);
  });

  await s.step('a failed Load All Notes shows the indicator and can simply be clicked again', async () => {
    chart = await reopenChart(chart);
    await firstPage(chart);
    let failed = false;
    seen = [];
    await chart.route(NOTES_ROUTE, async route => {
      const page = paginationParams(route.request());
      if (!page) return route.continue();
      seen.push(page);
      if (!failed) {
        failed = true;
        return route.fulfill({status: 500, contentType: 'text/html', body: ERROR_PAGE});
      }
      return route.continue();
    });
    const loadAll = chart.locator('#note-control-panel button', {hasText: /load all/i});
    await loadAll.click();
    await chart.locator('#notesLoadFailed').waitFor({state: 'visible', timeout: 10000})
      .catch(() => { throw new Error('The indicator did not appear after Load All Notes failed'); });
    let state = await paneState(chart);
    h.assert(state.offset === 0, `A failed Load All left notesOffset at ${state.offset}; it must come back so the button works again`);
    h.assert(JSON.stringify(await shown(chart)) === JSON.stringify(descending(PAGE, 1)), 'The first page of notes was disturbed by the failed Load All');
    await loadAll.click();
    await chart.waitForFunction(({m, total}) => {
      // m is the workflow's fixed-prefix hexadecimal fixture marker, not application input.
      // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp
      return (document.getElementById('encMainDiv').innerText.match(new RegExp(`${m} NOTE\\d\\d`, 'g')) || []).length >= total;
    }, {m: marker, total: TOTAL}, {timeout: 30000}).catch(() => { throw new Error('The second Load All Notes did not show all 45 notes within 30 s'); });
    await chart.waitForTimeout(1500);
    const notes = await shown(chart);
    h.assert(JSON.stringify(notes) === JSON.stringify(descending(TOTAL, 1)),
      `Load All should list NOTE45 down to NOTE01 once each, it lists ${notes.length} notes`);
    h.assert(seen.length === 2 && seen[0].offset === PAGE && seen[1].offset === PAGE && seen[1].numToReturn >= 1000000,
      `The second Load All should ask for the whole chart from offset ${PAGE} again; the pane requested ${JSON.stringify(seen)}`);
    state = await paneState(chart);
    h.assert(!state.indicator, 'The indicator is still showing after the second Load All succeeded');
    consumeProvokedErrors(500, 1);
    await chart.unroute(NOTES_ROUTE);
  });

  async function checkTimeline(count) {
    const ids = await chart.locator('#encMainDiv .note-contents').evaluateAll(notes => notes.map(note => note.id));
    h.assert(JSON.stringify(ids) === JSON.stringify(noteIds.slice(-count)), `Unexpected note IDs or order: ${JSON.stringify(ids)}`);
    h.assert(JSON.stringify(await shown(chart)) === JSON.stringify(descending(count, 1)), 'Unexpected visible notes or order');
    h.assert(await chart.locator('#encMainDiv [data-note-batch]').count() === 0, 'A stale batch marker remains');
  }

  async function checkQueuedLoadAll(scenario) {
    chart = await reopenChart(chart);
    await firstPage(chart);
    const requests = [];
    let release;
    const pending = new Promise(resolve => { release = resolve; });
    await chart.route(NOTES_ROUTE, async route => {
      const page = paginationParams(route.request());
      if (!page) return route.continue();
      requests.push([page.offset, page.numToReturn]);
      if (requests.length === 1) {
        const response = scenario === 'failed page' ? null : await route.fetch();
        await pending;
        if (!response) return route.fulfill({status: 500, contentType: 'text/html', body: ERROR_PAGE});
        return route.fulfill({response});
      } else if (requests.length === 2 && scenario === 'partial Load All') {
        // The server sent two older notes but the fragment ended before its batch marker.
        const body = noteIds.slice(0, 2).map((id, i) =>
          `<div class="note"><div class="note-contents" id="${id}">${marker} NOTE${TOTAL - i}</div></div>`).join('');
        return route.fulfill({status: 200, contentType: 'text/html', body});
      }
      return route.continue();
    });
    const settled = () => chart.waitForFunction(() => window.notesLoadsInFlight === 0);
    const pane = await chart.locator('#encMainDiv').elementHandle();
    const anchor = await chart.locator('#encMainDiv .note').first().elementHandle();
    const top = () => anchor.evaluate(note => note.getBoundingClientRect().top
      - document.getElementById('encMainDivWrapper').getBoundingClientRect().top);
    let position;
    try {
      await Promise.all([
        chart.waitForRequest(r => NOTES_ROUTE(new URL(r.url())) && paginationParams(r)?.offset === PAGE),
        chart.locator('#encMainDivWrapper').evaluate(wrapper => { wrapper.scrollTop = 0; }),
      ]);
      // Move slightly off the top so the poll cannot race the manual Retry.
      await chart.locator('#encMainDivWrapper').evaluate(wrapper => { wrapper.scrollTop = 12; });
      position = await top();
      const loadAll = chart.locator('#note-control-panel button', {hasText: /load all/i});
      await loadAll.click();
      await loadAll.click();
      h.assert(await chart.evaluate(() => window.notesLoadsInFlight === 1),
        'Load All started a competing request before the middle page settled');
      if (scenario === 'filter reset') {
        await chart.locator('#notesFilterToggle').click();
        await chart.locator('#filter input[data-note-action="filter"]').click();
        await chart.waitForFunction(oldPane => !oldPane.isConnected, pane);
        await firstPage(chart);
      }
    } finally {
      release();
    }
    await settled();
    const expected = [[PAGE, PAGE]];
    if (scenario === 'filter reset') {
      expected.push([0, PAGE]);
      h.assert(await pane.evaluate(el => !el.querySelector('[data-note-batch]') && el.querySelectorAll('.note-contents').length === 20),
        'A late page was inserted into the detached pane');
      await checkTimeline(PAGE);
    } else {
      if (scenario !== 'failed page') expected.push([2 * PAGE, 1000000]);
      if (scenario === 'failed page' || scenario === 'partial Load All') {
        const confirmed = scenario === 'failed page' ? PAGE : 2 * PAGE;
        await checkTimeline(confirmed);
        h.assert((await paneState(chart)).indicator, 'The failed batch was not reported');
        await chart.locator('#notesLoadFailed button', {hasText: /retry/i}).click();
        expected.push([confirmed, 1000000]);
        await settled();
        if (scenario === 'failed page') consumeProvokedErrors(500, 1);
      }
      await checkTimeline(TOTAL);
      h.assert(Math.abs(await top() - position) <= 2, 'The reader lost their position during Load All or Retry');
    }
    h.assert(JSON.stringify(requests) === JSON.stringify(expected),
      `Expected requests ${JSON.stringify(expected)}, got ${JSON.stringify(requests)}`);
    const state = await paneState(chart);
    h.assert(!state.indicator && !state.throbber && state.failed === 0, 'The pane did not settle after loading notes');
    await chart.unroute(NOTES_ROUTE);
  }
  for (const scenario of ['success', 'failed page', 'partial Load All', 'filter reset']) {
    await s.step(`Load All waits for a pending page (${scenario})`, () => checkQueuedLoadAll(scenario));
  }

  await s.step('a note save re-renders the fragment and paging starts over, so no batch is skipped', async () => {
    chart = await reopenChart(chart);
    const requestedOffsets = [];
    chart.on('request', request => {
      if (!NOTES_ROUTE(new URL(request.url()))) return;
      const page = paginationParams(request);
      if (page) requestedOffsets.push(page.offset);
    });
    await firstPage(chart);
    // Scroll until the second batch has been requested. A further poll can legitimately
    // request another batch before Playwright observes the rendered notes.
    await chart.waitForFunction(({m, want}) => {
      if (window.notesOffset === 0) document.getElementById('encMainDivWrapper').scrollTop = 0;
      // m is the workflow's fixed-prefix hexadecimal fixture marker, not application input.
      // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp
      return (document.getElementById('encMainDiv').innerText.match(new RegExp(`${m} NOTE\\d\\d`, 'g')) || []).length >= want;
    }, {m: marker, want: 2 * PAGE}, {timeout: 20000, polling: 500})
      .catch(() => { throw new Error('Scrolling to the top did not page in the second batch within 20 s'); });
    await chart.evaluate(() => { const w = document.getElementById('encMainDivWrapper'); w.scrollTop = w.scrollHeight; });
    const beforeSave = await shown(chart);
    h.assert(beforeSave.length >= 2 * PAGE && beforeSave.length <= TOTAL
      && JSON.stringify(beforeSave) === JSON.stringify(descending(beforeSave.length, 1)),
      `Paging before save must list each note in order through NOTE01, it lists ${JSON.stringify(beforeSave)}`);
    const olderOffsets = requestedOffsets.filter(offset => offset > 0);
    h.assert(olderOffsets.length && olderOffsets.every((offset, i) => offset === (i + 1) * PAGE),
      `Paging before save must request consecutive batches, it requested ${JSON.stringify(requestedOffsets)}`);
    // The pagination state lives in the page script; the fragment the save renders into #notCPP
    // must start it over or the next scroll to the top asks for the third batch and the second,
    // just replaced, is never shown again.
    await expectValue(sql, editorLocks, '1', 'The reopened chart did not hold its note lock before saving');
    await chart.locator('textarea[name="caseNote_note"]').fill(`${marker} reload probe`);
    const saveIndex = requestedOffsets.length;
    const [saveResponse] = await Promise.all([
      chart.waitForResponse(r => NOTE_SAVE_ROUTE(new URL(r.url())) && r.request().method() === 'POST', {timeout: 20000}),
      chart.locator('#saveImg').click(),
    ]);
    h.assert(saveResponse.ok(), `The chart note save returned HTTP ${saveResponse.status()} before paging reset`);
    await chart.waitForFunction(({m, want}) => {
      // m is the workflow's fixed-prefix hexadecimal fixture marker, not application input.
      // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp
      return window.notesOffset === 0 && (document.getElementById('encMainDiv').innerText.match(new RegExp(`${m} NOTE\\d\\d`, 'g')) || []).length >= want;
    }, {m: marker, want: PAGE - 1}, {timeout: 20000})
      .catch(() => { throw new Error('The saved note did not re-render the fragment with paging reset to the first page'); });
    await allLoaded(chart);
    await chart.waitForFunction(() => {
      document.getElementById('encMainDivWrapper').scrollTop = 0;
      return window.notesLastBatchSize === 0;
    }, null, {timeout: 15000, polling: 500});
    const afterSave = requestedOffsets.slice(saveIndex);
    const firstPageIndex = afterSave.lastIndexOf(0);
    const reloadedOffsets = afterSave.slice(firstPageIndex);
    h.assert(firstPageIndex >= 0 && reloadedOffsets.length === Math.ceil(TOTAL / PAGE) + 1
      && reloadedOffsets.every((offset, i) => offset === i * PAGE),
      `Saving must restart at offset 0 and page through the empty last batch, it requested ${JSON.stringify(afterSave)}`);
    const notes = await shown(chart);
    h.assert(JSON.stringify(notes) === JSON.stringify(descending(TOTAL, 1)),
      `After a save and re-paging the pane should list NOTE45 down to NOTE01 once each, it lists ${notes.length} notes: ${JSON.stringify(notes)}`);
    const state = await paneState(chart);
    h.assert(!state.pollArmed, 'The poll kept running after the server reported the chart fully loaded');
  });
}

if (require.main === module) runWorkflow('echart-notes-pagination-retry', workflow, {openPatient: true});
module.exports = {workflow, NOTES_ROUTE, NOTE_SAVE_ROUTE, paginationParams};
