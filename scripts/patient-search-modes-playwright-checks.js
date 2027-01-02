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
 * Browser regression check for patient search: every mode, against the database.
 *
 * WHY THIS IS WORTH A CHECK OF ITS OWN. Patient search is the single most-used
 * control in the product -- it is how every clinician reaches every patient --
 * and it had no coverage beyond "the page renders". It is also the one place
 * where being WRONG is a privacy incident rather than an inconvenience: a search
 * that over-matches shows one patient's name, date of birth and health number to
 * a clinician who asked about someone else.
 *
 * WHAT IT ASSERTS, and why in both directions:
 *   1. Everything the page shows actually matches what was typed, under that
 *      mode's own rule. This is the direction that catches over-matching, and it
 *      is checked against the database, not against the page's own claim.
 *   2. Everything the database says matches IS shown. This is the direction that
 *      catches a search that quietly finds nothing -- the failure a "does the
 *      page render" check passes straight through.
 *
 * The modes do not share a matching rule, and that is the point: `hin` is a
 * prefix match, `chart_no` and the name are prefix matches, `phone` and `address`
 * are substring matches, and `dob` matches year, month and day exactly, with
 * omitted or whole-segment `%` wildcards (DobSearchPattern and DemographicDaoImpl).
 * A check that assumed one
 * rule would pass on the mode it was written for and mean nothing on the rest.
 *
 * IT ALSO DRIVES REAL JAVASCRIPT, which is why it is a browser check and not an
 * HTTP one. checkTypeIn() lowercases a name search, rewrites a scanned health
 * card barcode into a HIN search, and refuses malformed date-of-birth keywords
 * with an alert() while allowing partial dates and whole-segment wildcards.
 * searchInactive() and searchAll() rewrite the hidden ptstatus field before
 * submitting. None of that exists server-side.
 *
 * ENTERED THE WAY A CLINICIAN ENTERS IT: login, the schedule's Search control,
 * then the form. Never by navigating to a search URL.
 *
 * READ-ONLY: it types and submits searches. It creates, edits and deletes
 * nothing, and it opens no patient record.
 *
 * Defaults are for the local devcontainer:
 *   MYSQL_PASSWORD=... npm run test:patient-search-modes-playwright
 *
 * Required environment:
 *   MYSQL_PASSWORD                the dev database password; the check compares
 *                                 the rendered result set against SQL
 * Optional environment (the common contract is in lib/playwright-harness.js):
 *   SEARCH_MODES=all              comma-separated subset of the mode names
 *   SEARCH_INACTIVE_STATUSES=     override the deployment's inactive_statuses
 *                                 property (default: the app's own default)
 *   SEARCH_TIMEOUT_MS=20000       per-step allowance
 *
 * IMPLEMENTS: coverage plan section 2.4, `patient-search-modes`
 * (docs/ui-tests/playwright-coverage-plan-2026.08.md). App defects this check
 * finds are recorded in docs/ui-tests/app-findings-log.md, not worked around.
 */

const {
  SkipCheck, assert, assertStrictPage, createRecorder, createSqlRunner, launchBrowser, login,
  newContext, readConfig, runCheck, sqlString, withExpectedDialogs,
} = require('./lib/playwright-harness');
const { clickAndAwaitReload, clickOpensPopupOrNavigates } = require('./lib/playwright-ui');

/*
 * The app's own default for the `inactive_statuses` property, read out of
 * demographicsearchresults.jsp. A deployment that changed the property must pass
 * SEARCH_INACTIVE_STATUSES to match, or the active/inactive assertions below
 * would be comparing against a different definition of "active" than the app's.
 */
const DEFAULT_INACTIVE_STATUSES = ['IN', 'DE', 'IC', 'ID', 'MO', 'FI'];

/** How many candidate rows the seed queries consider. Keeps them O(window). */
const SEED_WINDOW = 200;

/** A seed must match few enough patients to fit the page's own 10-row limit. */
const PAGE_LIMIT = 10;

/**
 * One row per search mode: how the app matches, and how to seed a search of it.
 *
 * `predicate(alias, value)` is the mode's matching rule transcribed from
 * DemographicDaoImpl, as SQL against the demographic table. It is the whole
 * assertion -- get it wrong and the check is comparing the app against a
 * different query than the one it runs.
 *
 * `seedValue(row)` turns a candidate row into the string a user would type.
 */
const MODES = [
  {
    name: 'search_demographic_no',
    title: 'demographic number',
    // "d.demographicNo = :demographicNo" -- exact.
    columns: ['demographic_no'],
    seedValue: (row) => row[0],
    predicate: (alias, value) => {
      // Refused rather than coerced: Number('1 OR 1=1') is NaN, which would
      // build syntactically invalid SQL and fail with a message about MySQL
      // syntax instead of about the value that was wrong.
      // The SHAPE, not the value. This guard exists because a numeric column
      // compared against an unchecked string is a future injection point -- but
      // the value reaching it comes from this check's own SELECT over
      // demographic_no, so printing it would put a patient-joining identifier
      // into stdout and RESULT_JSON to tell the reader something they can
      // re-derive in one query.
      const candidate = String(value).trim();
      assert(/^\d+$/.test(candidate),
        `a demographic number search takes digits only; the seeded value was ${candidate.length} character(s) `
        + `and ${/^\d*$/.test(candidate) ? 'empty' : 'contained a non-digit'}`);
      return `${alias}.demographic_no = ${Number(value)}`;
    },
  },
  {
    name: 'search_name',
    title: 'name',
    // "d.lastName like :lastName" (+ firstName when a comma is typed), each
    // with a trailing % only. checkTypeIn() lowercases the box first.
    columns: ['last_name', 'first_name'],
    seedValue: (row) => `${row[0]},${row[1]}`,
    predicate: (alias, value) => {
      const [last, first] = String(value).split(',');
      return `${alias}.last_name LIKE ${sqlString(`${last.trim()}%`)}`
        + ` AND (${alias}.first_name LIKE ${sqlString(`${first.trim()}%`)}`
        + ` OR ${alias}.alias LIKE ${sqlString(`${first.trim()}%`)})`;
    },
  },
  {
    name: 'search_hin',
    title: 'health number',
    // The shared patient-list query binds a HIN prefix. Its current-merge
    // exclusion applies to every mode and is included in seedFor below.
    columns: ['hin'],
    seedValue: (row) => row[0],
    predicate: (alias, value) => `${alias}.hin LIKE ${sqlString(`${value}%`)}`,
  },
  {
    name: 'search_chart_no',
    title: 'chart number',
    // "d.chartNo like :chartNo" with a trailing % -- prefix.
    columns: ['chart_no'],
    seedValue: (row) => row[0],
    predicate: (alias, value) => `${alias}.chart_no LIKE ${sqlString(`${value}%`)}`,
  },
  {
    name: 'search_phone',
    title: 'phone',
    // The shared patient-list predicate searches home, work and the cell
    // extension. Compare digit-only substrings on both sides so canonical
    // and pre-conversion punctuation have the same matching semantics.
    // Unknown statuses stay eligible. The MERGED exclusion applies only
    // to the cell branch, matching the DAO.
    columns: ['phone'],
    // Pick a positive control from ordinary dial strings. Free-text notes and
    // extension labels are not part of the substring used for this comparison.
    seedValue: (row) => {
      const base = String(row[0]).trim().replace(/;ext=\d+$/i, '');
      return /^[+0-9 ()./-]+$/.test(base) ? base : '';
    },
    predicate: (alias, value) => {
      const term = String(value).trim();
      let digits = term.replace(/[^0-9]/g, '');
      if (term.startsWith('011') && digits.length > 3) digits = digits.slice(3);
      if (!digits) return '1 = 0';
      if (digits.length === 11 && digits.startsWith('1')) digits = digits.slice(1);
      const pattern = sqlString(`%${digits}%`);
      const matches = (column) => `REGEXP_REPLACE(${column}, '[^0-9]', '') LIKE ${pattern}`;
      return `((${matches(`${alias}.phone`)} OR ${matches(`${alias}.phone2`)})`
        + ` OR ((${alias}.patient_status IS NULL OR ${alias}.patient_status <> 'MERGED') AND EXISTS (`
        + `SELECT 1 FROM demographicExt dext WHERE dext.demographic_no = ${alias}.demographic_no`
        + ` AND dext.key_val = 'demo_cell' AND ${matches('dext.value')})))`;
    },
  },
  {
    name: 'search_address',
    title: 'address',
    // "d.address like :address" wrapped in %...% -- substring.
    columns: ['address'],
    seedValue: (row) => row[0],
    predicate: (alias, value) => `${alias}.address LIKE ${sqlString(`%${value}%`)}`,
  },
  {
    name: 'search_dob',
    title: 'date of birth',
    // THREE independent LIKE matches, one per column, not a date comparison.
    // DobSearchPattern (issue #3956) turns YYYY[-MM[-DD]] into one bound value
    // per column: digits exactly (month/day zero-padded), a typed or omitted
    // segment as the % wildcard. See dobPredicate().
    columns: ['year_of_birth', 'month_of_birth', 'date_of_birth'],
    seedValue: (row) => `${row[0]}-${row[1]}-${row[2]}`,
    predicate: (alias, value) => dobPredicate(alias, value),
  },
  {
    // Same form mode, partial keyword: the year-month shape the 8-digit rule
    // used to refuse in the browser and the 3-segment split used to refuse in
    // the DAO.
    name: 'search_dob',
    title: 'date of birth (year and month)',
    columns: ['year_of_birth', 'month_of_birth'],
    seedValue: (row) => `${row[0]}-${row[1]}`,
    predicate: (alias, value) => dobPredicate(alias, value),
  },
  {
    // Same form mode, whole-segment wildcard: any month of a given year and day.
    name: 'search_dob',
    title: 'date of birth (any month)',
    columns: ['year_of_birth', 'date_of_birth'],
    seedValue: (row) => `${row[0]}-%-${row[1]}`,
    predicate: (alias, value) => dobPredicate(alias, value),
  },
];

/**
 * The DOB rule, transcribed from DobSearchPattern.parse(): up to three hyphen
 * segments, digits bound exactly (a one-digit month/day padded to two), and a
 * "%" or omitted segment bound as the LIKE wildcard. Only the shapes this
 * check seeds are modelled; anything else is refused rather than guessed at.
 */
function dobPredicate(alias, value) {
  const segments = String(value).trim().replace(/-$/, '').split('-');
  assert(segments.length >= 1 && segments.length <= 3,
    `a date of birth search takes one to three segments; the seeded value had ${segments.length}`);
  const [year, month = '%', day = '%'] = segments;
  const bind = (segment, width) => (segment === '%' ? '%' : segment.padStart(width, '0'));
  for (const [segment, pattern] of [[year, /^(\d{4}|%)$/], [month, /^(\d{1,2}|%)$/], [day, /^(\d{1,2}|%)$/]]) {
    // The shape, never the value: the value is a patient's date of birth.
    assert(pattern.test(segment), 'a seeded date of birth segment did not match the DOB search grammar');
  }
  for (const [segment, maximum] of [[month, 12], [day, 31]]) {
    assert(segment === '%' || (Number(segment) >= 1 && Number(segment) <= maximum),
      'a seeded date of birth segment did not match the DOB search grammar');
  }
  assert([year, month, day].some((segment) => segment !== '%'),
    'an all-wildcard keyword did not match the DOB search grammar');
  return `${alias}.year_of_birth LIKE ${sqlString(bind(year, 4))}`
    + ` AND ${alias}.month_of_birth LIKE ${sqlString(bind(month, 2))}`
    + ` AND ${alias}.date_of_birth LIKE ${sqlString(bind(day, 2))}`;
}

/** The app's definition of "active", as SQL for one table alias. */
function activePredicate(alias, inactiveStatuses) {
  const list = inactiveStatuses.map((status) => sqlString(status)).join(', ');
  return `${alias}.patient_status NOT IN (${list})`;
}

/**
 * Refuse to run where the page applies a restriction this oracle does not model.
 *
 * demographicsearchresults.jsp:352-360 passes `providerNo` and `outOfDomain`
 * into every DAO call, and the DAO adds PROGRAM_DOMAIN_RESTRICTION when
 * `providerNo != null && !outOfDomain`. `outOfDomain` starts true and is only
 * turned off when the Caisi module is loaded AND
 * pmm.client.search.outside.of.domain.enabled is not "true".
 *
 * On such a deployment the page shows a SUBSET of what this oracle expects, and
 * the check would report "the application hid a patient it should have shown"
 * -- a confident, specific, wrong verdict about a working search.
 *
 * A skip that names the condition beats modelling a program-domain join that
 * cannot be verified without exactly that deployment to run it on. Adding the
 * restriction blind would be trading a visible false failure for an invisible
 * false pass.
 */
function assertDomainRestrictionInactive(sql) {
  const modules = sql.value("SELECT value FROM property WHERE name = 'ModuleNames' LIMIT 1") || '';
  if (!/caisi/i.test(modules)) {
    return;
  }
  const outside = sql.value(
    "SELECT value FROM property WHERE name = 'pmm.client.search.outside.of.domain.enabled' LIMIT 1",
  );
  // The JSP's own default for the property is "true", so only an explicit
  // non-true value narrows the search.
  if (outside !== null && outside !== '' && String(outside).trim().toLowerCase() !== 'true') {
    throw new SkipCheck(
      'the Caisi module is loaded and pmm.client.search.outside.of.domain.enabled is not true, so the search '
      + 'page restricts results to the provider\'s program domain. This check\'s SQL oracle does not model that '
      + 'restriction and would report working behaviour as a missing patient.',
    );
  }
}

/**
 * Find a value a clinician could type that matches between 1 and 10 patients.
 *
 * The upper bound is not arbitrary: the form posts limit2=10, so a seed matching
 * more than a page would make "everything that matches is shown" false for a
 * reason that is not a defect. The candidate window keeps the correlated count
 * from scanning the whole table once per row.
 */
function seedFor(sql, mode, inactive) {
  const notBlank = mode.columns.map((column) => `c.${column} <> ''`).join(' AND ');
  // demographicsearchresults.jsp:416-428 asks DemographicMerged.getHead() for
  // every row and SKIPS any record whose head is not itself, so a merged tail is
  // never rendered however well it matches. The oracle had no such filter, so a
  // tail landed in `expected`, the browser correctly showed no row for it, and
  // the "everything that matches is shown" assertion reported an application
  // defect that was the check's own model being wrong.
  //
  // getHead() reads demographic_merged where deleted = 0
  // (DemographicMergedDaoImpl.findCurrentByDemographicNo) and takes the last
  // row's merged_to. A demographic carries at most one current merge row in
  // practice, so "any current row pointing elsewhere" is the same predicate.
  //
  // DECLARED BEFORE ITS FIRST USE, which is the candidate query below. It sat
  // after that query and `const` is not hoisted into scope: every call died with
  // "Cannot access 'notAMergedTail' before initialization" before a single
  // search mode ran.
  const notAMergedTail = (alias) => `NOT EXISTS (SELECT 1 FROM demographic_merged dm WHERE `
    + `dm.demographic_no = ${alias}.demographic_no AND dm.deleted = 0 `
    + `AND dm.merged_to <> ${alias}.demographic_no)`;

  const candidates = sql.rows(
    `SELECT ${mode.columns.map((column) => `d.${column}`).join(', ')} FROM ( `
    + `SELECT * FROM demographic c `
    + `WHERE ${notBlank} AND ${activePredicate('c', inactive)} AND c.patient_status <> 'MERGED' `
    + `AND ${notAMergedTail('c')} `
    + `ORDER BY c.demographic_no LIMIT ${SEED_WINDOW}) d`,
  );
  for (const row of candidates) {
    const value = mode.seedValue(row);
    if (!String(value).trim()) {
      continue;
    }
    const matches = sql.rows(
      `SELECT x.demographic_no FROM demographic x `
      + `WHERE ${mode.predicate('x', value)} AND ${activePredicate('x', inactive)} AND ${notAMergedTail('x')}`,
    ).map((match) => match[0]);
    if (matches.length >= 1 && matches.length <= PAGE_LIMIT) {
      return { value, expected: matches.sort() };
    }
  }
  return null;
}

/** The search form, wherever we are -- the results page re-includes it. */
async function searchForm(page, timeout) {
  const form = page.locator('form[name="titlesearch"]').first();
  await form.waitFor({ state: 'attached', timeout });
  const keyword = form.locator('#keyword, input[name="keyword"]').first();
  if (!await keyword.isVisible().catch(() => false)) {
    // demographicsearchresults.jsp hides the form behind its own Search toggle
    // on some layouts; click the toggle rather than forcing a hidden fill.
    await page.locator('#searchPopUpButton').first().click({ timeout }).catch(() => {});
    await keyword.waitFor({ state: 'visible', timeout });
  }
  return { form, keyword };
}

/** Demographic numbers the results table is currently showing, as strings. */
async function shownDemographicNumbers(page) {
  // The row's link TEXT is the patient's own number; its onclick carries the
  // HEAD record instead when the patient was merged, so the text is the honest
  // reading of "which patient is this row".
  const texts = await page.locator('a[title="Master Demographic File"], button[title="Master Demographic File"]').allTextContents();
  return texts.map((text) => text.trim()).filter((text) => /^\d+$/.test(text)).sort();
}

/** Type a search the way a user types it and wait for the results page. */
async function runSearch(page, mode, value, timeout, submit = 'active') {
  const { form, keyword } = await searchForm(page, timeout);
  await form.locator('select[name="search_mode"]').first().selectOption(mode);
  await keyword.fill('');
  // Typed, not filled: the date-of-birth box reformats on every input event,
  // and the barcode branch of checkTypeIn() reads what the box contains.
  await keyword.type(String(value), { delay: 15 });
  const control = submit === 'active'
    ? form.locator('input[type="submit"]').first()
    : form.locator(`input[type="button"][data-record-click="search-${submit.toLowerCase()}"]`).first();
  await clickAndAwaitReload(page, control, { timeout, label: `the ${mode} search` });
}

/** One mode: search it, then check the result set in both directions. */
async function checkMode(page, sql, mode, inactive, timeout) {
  const seed = seedFor(sql, mode, inactive);
  if (!seed) {
    throw new SkipCheck(
      `no ${mode.title} in this dataset matches between 1 and ${PAGE_LIMIT} active patients, `
      + 'so a result set could not be compared against SQL',
    );
  }

  await runSearch(page, mode.name, seed.value, timeout);
  const shown = await shownDemographicNumbers(page);

  // Direction 1: nothing is shown that does not match. This is the privacy
  // direction -- an over-matching search puts one patient's record in front of
  // a clinician who asked about another.
  const extra = shown.filter((number) => !seed.expected.includes(number));
  // COUNTS, NOT IDENTIFIERS. runCheck() writes a thrown message to stdout and
  // into RESULT_JSON, and the material here is the worst kind to put there: the
  // typed value is a health number, a phone number, an address or a date of
  // birth, and the rendered predicate carries it. The demographic numbers join
  // straight back to those patients. CLAUDE.md's rule is that a diagnostic
  // names the field and never its content; the mode and the count are enough
  // to reproduce this locally against the same dataset.
  assert(extra.length === 0,
    `Searching by ${mode.title} returned ${extra.length} patient(s) that do not match what was typed. `
    + 'This is the privacy direction: the page showed records the search should not have matched. '
    + 'Re-run this check locally to see which, or compare the mode\'s predicate against the DAO.');

  // Direction 2: everything that matches is shown. This is the direction a
  // "does the page render" check passes straight through.
  const missing = seed.expected.filter((number) => !shown.includes(number));
  // Counts only: see the note above.
  assert(missing.length === 0,
    `Searching by ${mode.title} did not show ${missing.length} patient(s) it should have. `
    + 'The one legitimate cause is the Caisi program-domain '
    + 'restriction, which narrows results to the provider\'s own programs; anything else is a defect.');

  if (mode.name === 'search_phone') {
    // Reuse digits known to match an active patient. The same digits in a note
    // must yield an empty results table, even when the fragment is short.
    const note = 'room ' + String(seed.value).replace(/[^0-9]/g, '').slice(-4);
    await runSearch(page, mode.name, note, timeout);
    await page.locator('#patientResults').waitFor({ state: 'visible', timeout });
    assert(await page.locator('#search-page input[name="keyword"]').inputValue() === note,
      'The results page did not receive the typed note');
    assert((await shownDemographicNumbers(page)).length === 0,
      'Phone search returned patients for incidental digits in free text');
  }

  return { mode: mode.name, title: mode.title, matched: shown.length };
}

/**
 * The active / inactive / all contract, which lives entirely in JavaScript.
 *
 * searchInactive() and searchAll() rewrite the hidden ptstatus field and submit;
 * there is no separate route and no separate form. If either handler breaks, the
 * button silently performs an ordinary active search, and a clinician looking
 * for a discharged patient is told they do not exist.
 */
async function checkStatusScope(page, sql, inactive, timeout) {
  const list = inactive.map((status) => sqlString(status)).join(', ');
  const row = sql.rows(
    `SELECT demographic_no FROM demographic `
    + `WHERE patient_status IN (${list}) ORDER BY demographic_no LIMIT 1`,
  );
  if (!row.length) {
    throw new SkipCheck('this dataset has no inactive patient, so the active/inactive scope cannot be checked');
  }
  const [number] = row[0];

  // Searched by demographic number, not by name: that mode is an exact match, so
  // the patient either is or is not in the result set. A name prefix can match
  // more than the page's ten rows, which would make "absent" ambiguous between
  // the status filter working and the patient being on page two.
  await runSearch(page, 'search_demographic_no', number, timeout, 'active');
  // The identifier stays out of the message: it joins straight back to a
  // patient, and runCheck() writes this to stdout and RESULT_JSON.
  assert(!(await shownDemographicNumbers(page)).includes(number),
    'The default (active) search showed a patient whose patient_status is inactive');

  await runSearch(page, 'search_demographic_no', number, timeout, 'Inactive');
  assert((await shownDemographicNumbers(page)).includes(number),
    'The Inactive button did not show the inactive patient this check searched for. '
    + 'searchInactive() sets the hidden ptstatus field to "inactive" before submitting; '
    + 'if that handler is broken the button performs an ordinary active search.');

  await runSearch(page, 'search_demographic_no', number, timeout, 'All');
  assert((await shownDemographicNumbers(page)).includes(number),
    'The All button did not show the inactive patient this check searched for. '
    + 'searchAll() clears the hidden ptstatus field.');

  // Deliberately returns no identifier: main()'s return value becomes
  // RESULT_JSON, which is written to disk and archived by CI.
  return { statusScopeChecked: true };
}

/**
 * A malformed date of birth is refused in the browser, before any request is made.
 *
 * Issue #3956 deliberately widened what is ACCEPTED: YYYY, YYYY-MM and
 * YYYY-MM-DD, with % as a whole-segment wildcard, so "2020" is now a valid
 * year search (the partial shapes are checked against SQL as their own modes
 * above). What must still be refused is anything outside that grammar: an
 * incomplete year would otherwise reach the server and silently find nothing,
 * which reads to a clinician as "no such patient". The server parser
 * (DobSearchPattern) refuses the same shapes, so this is feedback, not the
 * only guard -- but losing it is still a usability regression worth catching.
 */
async function checkDobValidation(page, timeout) {
  const refused = [];
  for (const typed of ['198', '1980-13']) {
    const before = page.url();
    // Through the strict wiring's ONE handler, not a second listener. Playwright
    // delivers a dialog to every listener, so adding one alongside the strict
    // handler does not replace it: the alert would still be recorded as an
    // unexpected dialog and this check would fail its own assertStrictPage()
    // precisely when the validation works. See withExpectedDialogs().
    const dialogs = await withExpectedDialogs(page, async () => {
      const { form, keyword } = await searchForm(page, timeout);
      await form.locator('select[name="search_mode"]').first().selectOption('search_dob');
      await keyword.fill('');
      await keyword.type(typed, { delay: 15 });
      await form.locator('input[type="submit"]').first().click({ timeout });
      // No navigation is the assertion, so there is nothing to wait FOR. Give the
      // handler a beat and then check the page did not move.
      await page.waitForTimeout(750);
    });

    // The typed value is a fixed literal, not patient data, so naming it is safe.
    assert(dialogs.length > 0,
      `Typing the malformed date of birth "${typed}" was accepted without complaint. checkTypeIn() is `
      + 'supposed to refuse anything that is not YYYY, YYYY-MM or YYYY-MM-DD (with % segments).');
    assert(dialogs[0].type === 'alert',
      `Expected an alert() for a malformed date of birth, saw ${dialogs[0].type}`);
    assert(page.url() === before,
      'The form submitted anyway after warning about the date format, so the warning is cosmetic');
    refused.push(typed);
  }
  return { dialog: 'alert', refused: refused.length };
}

async function main() {
  const config = readConfig({ require: ['MYSQL_PASSWORD'] });
  const timeout = Number(process.env.SEARCH_TIMEOUT_MS || '20000');
  const selected = (process.env.SEARCH_MODES || '').split(',').map((name) => name.trim()).filter(Boolean);
  const inactive = (process.env.SEARCH_INACTIVE_STATUSES || '')
    .split(',').map((status) => status.trim()).filter(Boolean);
  const inactiveStatuses = inactive.length ? inactive : DEFAULT_INACTIVE_STATUSES;

  const modes = selected.length
    ? selected.flatMap((name) => {
      // Every variant of a form mode (search_dob has full, year-month and
      // wildcard keyword shapes), not just the first entry with that name.
      const variants = MODES.filter((candidate) => candidate.name === name);
      // A failure, not a skip: the name comes from the suite manifest, so a
      // typo would report SKIP forever and the mode would stop being checked.
      assert(variants.length > 0, `SEARCH_MODES names ${name}, which is not a search mode this page offers`);
      return variants;
    })
    : MODES;

  const sql = createSqlRunner(config.mysql);
  // EVERYTHING between createSqlRunner and the try/finally has to clean up
  // after itself. createSqlRunner writes MYSQL_PASSWORD to a 0600 option file
  // and only dispose() removes it, so a throw out here -- the domain-restriction
  // skip below, or a browser that will not launch -- would leave that file in
  // the temp directory with nothing running to collect it.
  const recorder = createRecorder();
  let browser;
  try {
    assertDomainRestrictionInactive(sql);
    browser = await launchBrowser(config);
  } catch (error) {
    sql.dispose();
    throw error;
  }
  try {
    const context = await newContext(browser, config);
    const schedulePage = await login(context, config, recorder);

    // The Search control is a same-tab href under the caisi module and a
    // popupPage2 otherwise, so take whichever this deployment does.
    const { page } = await clickOpensPopupOrNavigates(
      schedulePage, schedulePage.locator('#search a').first(),
      {
        context, label: 'patient-search', recorder, timeout,
      },
    );

    const results = [];
    const skipped = [];
    for (const mode of modes) {
      try {
        results.push(await checkMode(page, sql, mode, inactiveStatuses, timeout));
      } catch (error) {
        if (error instanceof SkipCheck) {
          skipped.push(`${mode.title}: ${error.message}`);
          continue;
        }
        throw error;
      }
    }
    assert(results.length > 0,
      `No search mode could be checked against this dataset:\n    - ${skipped.join('\n    - ')}`);

    let scope = null;
    try {
      scope = await checkStatusScope(page, sql, inactiveStatuses, timeout);
    } catch (error) {
      if (!(error instanceof SkipCheck)) {
        throw error;
      }
      skipped.push(`status scope: ${error.message}`);
    }
    const dob = await checkDobValidation(page, timeout);

    assertStrictPage(recorder);
    for (const line of skipped) {
      console.log(`  skipped ${line}`);
    }
    console.log(`  checked ${results.length} search mode(s) against the database`);
    return { modes: results, scope, dob };
  } finally {
    sql.dispose();
    await browser.close().catch(() => {});
  }
}

if (require.main === module) {
  runCheck({ name: 'patient-search-modes', run: main });
}

module.exports = {
  DEFAULT_INACTIVE_STATUSES, MODES, PAGE_LIMIT, activePredicate, assertDomainRestrictionInactive, main,
  seedFor, shownDemographicNumbers,
};
