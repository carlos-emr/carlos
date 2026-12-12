#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute it and/or modify it under version 2 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Browser regression check for the encounter chart header: is it in the
 * clinician's language, and does it offer ONE way to the calculators?
 *
 * WHY THIS ONE EXISTS. phc007 reported, against a packaged install, that the
 * chart header "remains not i18n", that it "provides TWO links for calculators",
 * and that the note-template search label and placeholder were untranslated.
 * Two separate defects sat behind that:
 *
 *   1. UNTAGGED TEXT. "Template Search", "template name", "Search templates..."
 *      and the copy-to-clipboard confirmation were literals in the markup and in
 *      an inline script, so no translation could reach them.
 *
 *   2. THE WRONG LOCALE. The header is half JSP and half a Java-built HTML
 *      string (Demographic#getStandardIdentificationHtml). The JSP half resolves
 *      <fmt:message> from the browser's Accept-Language; the Java half read
 *      LocaleContextHolder, and CARLOS installs no Spring LocaleResolver on the
 *      Struts/JSP request path, so that is the SERVER's locale. On an
 *      English-defaulted server the two halves disagreed and the header looked
 *      "not i18n" even though the page around it was translated.
 *
 * Defect 2 is why this check walks the chart against the same running server
 * with French, English, and unsupported-language preferences, and asserts
 * the French and English headers differ. A server-locale regression passes every
 * single-language check ever written: one language is always right.
 *
 * WHAT IT ASSERTS, per language:
 *   1. The Java-rendered identity labels (Sex, Age, Next Appt., MRP) are in the
 *      browser's language.
 *   2. The <fmt:message> labels around them are in the SAME language -- the
 *      header is not half translated.
 *   3. The chart offers exactly ONE calculators control -- the drop-down beside
 *      the notes' Filter button, which replaced the header link; the header link
 *      must not return beside it -- and clicking it lists the calculators.
 *   4. The Quick Open legend, its input placeholder and the shortcut overlay's
 *      empty state are in the configured bundle (new translations remain marked
 *      English placeholders until verified), and the input is named by its legend.
 *   5. A reload of the same chart renders the same header as its FIRST open, and
 *      the page's own lang attributes name the language the server negotiated
 *      (an alpha15 report described an English first open that an F5 corrected).
 * and across the supported languages:
 *   6. The French header is not the English header. This is the assertion that
 *      fails if the locale is ever taken from the JVM again.
 *
 * ENTERED THE WAY A CLINIC ENTERS IT: login, Search, the patient's Master
 * Record, E-Chart. Every selector used to get there is a non-translated id,
 * href or title -- a check that navigated by visible text could not run in
 * French at all.
 *
 * NO PATIENT DATA IN THE OUTPUT. The assertions read LABELS, never the values
 * beside them, and the diagnostics quote only label text. demographic_no is not
 * printed; the messages say "the selected patient".
 *
 * READ-ONLY: it opens the chart, opens and closes the calculators drop-down.
 * Nothing is typed into the note editor, nothing is saved.
 *
 * Defaults are for the local devcontainer:
 *   npm run test:encounter-header-i18n-playwright
 *
 * Optional environment (the common contract is in lib/playwright-harness.js):
 *   HEADER_I18N_SEARCH=FAKE-            surname prefix used to reach a patient
 *   HEADER_I18N_DEMOGRAPHIC_NO=2        which patient's chart to open
 *   HEADER_I18N_TIMEOUT_MS=30000        per-step allowance
 */

const {
  assert, assertStrictPage, createRecorder, launchBrowser, login, newContext, readConfig, runCheck,
} = require('./lib/playwright-harness');
const { releaseChartLocks } = require('./lib/chart-lock-cleanup');
const { clickOpensPopupOrNavigates } = require('./lib/playwright-ui');
const { openMasterRecord } = require('./master-record-tabs-playwright-checks');

/*
 * Supported languages plus an unsupported first preference with a French fallback.
 *
 * Every expectation names the oscarResources key it comes from, so a
 * translation change is a one-line edit here rather than a mystery failure.
 * French is the second language because it is the one CARLOS ships most
 * completely and the one the report came from.
 */
const ENGLISH_LABELS = Object.freeze({
  'patient-pronouns': 'Pronouns', 'patient-sex': 'Sex', 'patient-gender': 'Gender',
  'patient-dob': 'DOB', 'patient-age': 'Age', 'patient-hin': 'HIN',
  'patient-phone': 'Phone', 'patient-cell-phone': 'Cell Phone', 'patient-email': 'Email',
  'patient-next-appointment': 'Next Appt.', 'patient-mrp': 'MRP',
});
const FRENCH_LABELS = Object.freeze({
  ...ENGLISH_LABELS,
  'patient-pronouns': 'Pronoms', 'patient-sex': 'Sexe', 'patient-gender': 'Genre',
  'patient-dob': 'DDN', 'patient-age': 'Âge', 'patient-phone': 'Téléphone',
  'patient-cell-phone': 'Tél. cellulaire', 'patient-email': 'Courriel',
  'patient-next-appointment': 'Prochain rendez-vous',
});

const LANGUAGES = [
  {
    // The first chart in a genuinely fresh French browser session, with no route
    // rewriting Accept-Language. Keep this first so the check does not warm the
    // server with an English chart before investigating the initial-open report.
    tag: 'fr-CA',
    nativeLanguage: true,
    expectedLanguage: 'fr',
    javaLabels: FRENCH_LABELS,
    calculators: 'calculatrices',
    templateLegend: 'Quick Open',
    templatePlaceholder: 'template, form, eForm\u2026',
    templateNoMatches: 'No matches',
  },
  {
    tag: 'en-CA',
    acceptLanguage: 'en-CA,en;q=0.9',
    // language subtag the server must state it negotiated (html lang / #header-top-row lang)
    expectedLanguage: 'en',
    // demographic.demographicaddrecordhtm.formSex / global.age  (Java-rendered)
    javaLabels: ENGLISH_LABELS,
    // encounter.calculators.button  (JSP-rendered, the drop-down beside the notes' Filter button)
    calculators: 'calculators',
    // encounter.templateSearch.legend / .namePlaceholder / .noMatches (overlay empty state)
    templateLegend: 'Quick Open',
    templatePlaceholder: 'template, form, eForm\u2026',
    templateNoMatches: 'No matches',
  },
  {
    tag: 'fr-CA',
    acceptLanguage: 'fr-CA,fr;q=0.9',
    expectedLanguage: 'fr',
    javaLabels: FRENCH_LABELS,
    calculators: 'calculatrices',
    templateLegend: 'Quick Open',
    templatePlaceholder: 'template, form, eForm\u2026',
    templateNoMatches: 'No matches',
  },
  {
    tag: 'de-AT',
    acceptLanguage: 'de-AT,de;q=0.9',
    expectedLanguage: 'en',
    javaLabels: ENGLISH_LABELS,
    calculators: 'calculators',
    templateLegend: 'Quick Open',
    templatePlaceholder: 'template, form, eForm\u2026',
    templateNoMatches: 'No matches',
  },
  {
    tag: 'de-DE',
    acceptLanguage: 'de-DE,fr;q=0.9,en;q=0.8',
    expectedLanguage: 'fr',
    javaLabels: FRENCH_LABELS,
    calculators: 'calculatrices',
    templateLegend: 'Quick Open',
    templatePlaceholder: 'template, form, eForm\u2026',
    templateNoMatches: 'No matches',
  },
];

/** The identity block the Java half of the header renders. */
const IDENTITY_LABELS = '#header #patient-label .label';
/** The chart's calculators control: the drop-down toggle ChartNotes.jsp renders beside Filter. */
const CALCULATOR_TOGGLE = '#chartCalculatorsToggle';
/**
 * Every control on the chart that leads to the calculators, whatever its label: the drop-down
 * toggle, and the header links it replaced. Counting both is what catches the header link coming
 * back beside the drop-down -- the duplicate this check exists to refuse.
 */
const CALCULATOR_CONTROLS = `${CALCULATOR_TOGGLE}, #header a[onclick*="ViewCalculators"], #header a[href*="ViewCalculators"]`;
/** The note-template search box, rendered into the chart by ChartNotes.jsp. */
const TEMPLATE_INPUT = '#enTemplate';

/**
 * Parse the actual navigation response without executing any of its scripts.
 *
 * The calculators control is not part of this document: it lives in the notes panel
 * (ChartNotes.jsp), which the chart fetches after its own load, so it is read from the settled
 * chart only (readHeader).
 */
function parseInitialHeader(html) {
  const document = new DOMParser().parseFromString(html, 'text/html');
  const header = document.getElementById('header-top-row');
  const labels = [...document.querySelectorAll('#header #patient-label .label')];
  if (!header || !labels.length) return null;
  return {
    identityLabelsById: Object.fromEntries(labels.map(label => [label.parentElement.id, label.textContent.trim()])),
    lang: { page: document.documentElement.getAttribute('lang') || '', header: header.getAttribute('lang') || '' },
  };
}

function isChartNavigation(request) {
  // An initial popup navigation may exist before Playwright can associate its frame.
  return request.isNavigationRequest() && new URL(request.url()).pathname.endsWith('/CaseManagementEntry');
}

async function readInitialChartHeader(requests, chartPage) {
  const matching = requests.filter(isChartNavigation);
  assert(matching.length === 1, 'Expected exactly one chart document response');
  const response = await matching[0].response();
  assert(response && response.status() === 200 && /text\/html/i.test(response.headers()['content-type'] || ''),
    'The initial chart document was not a successful HTML response');
  // Use the original response, not a second GET that could already have initialized
  // locale/session state. Popup initial-document replacement can disconnect an init-script
  // MutationObserver before parsing; the response retains the exact server-rendered labels.
  return chartPage.evaluate(parseInitialHeader, await response.text());
}

function assertInitialHeader(language, initial, settled) {
  assert(initial, 'The initial server-rendered chart header is missing');
  assert(JSON.stringify(initial.identityLabelsById) === JSON.stringify(settled.identityLabelsById),
    `The ${language.tag} header changed after its initial render (before reload)`);
  assert(initial.lang.page === initial.lang.header
    && initial.lang.page.split('-')[0].toLowerCase() === language.expectedLanguage,
  `The ${language.tag} initial render negotiated ${JSON.stringify(initial.lang)}`);
}

/** Request object stays local; diagnostics retain only language, never URL/query/cookies. */
async function readChartRequestLanguage(requests) {
  const matching = requests.filter(isChartNavigation);
  assert(matching.length === 1, 'Expected exactly one initial chart document request in this fresh session');
  return (await matching[0].allHeaders())['accept-language'] || '';
}

/**
 * Open the chart from the Master Record.
 *
 * By the onclick or the navigation's popup marker, NOT by the link's text: the
 * E-Chart link is itself translated (demographic.demographiceditdemographic.btnEChart
 * is "Dossier electronique" in French), so a text matcher would find nothing in the
 * very language this check exists to exercise.
 */
async function openChart(context, masterPage, recorder, timeout) {
  // The record's navigation (#4468) marks its E-Chart link data-nav-popup="echart"; older pages call popupEChart().
  const chartLink = masterPage.locator('.patient-nav a[data-nav-popup="echart"], a[data-popup="chart"], a[onclick*="popupEChart"]').first();
  assert(await chartLink.count() > 0,
    'The Master Record offers no E-Chart control, so a clinician cannot open the chart from the patient record');
  const { page } = await clickOpensPopupOrNavigates(masterPage, chartLink, {
    context, label: 'echart', recorder, timeout,
  });
  await page.locator(IDENTITY_LABELS).first().waitFor({ state: 'attached', timeout });
  return page;
}

/**
 * Read the header's labels out of one chart.
 *
 * LABELS ONLY. Each entry is the text of a `.label` div, which is the caption
 * ("Sex", "DOB", "HIN (ON)"); the patient's value is its sibling and is never
 * read, so nothing clinical reaches the artifact of a failing run.
 */
async function readHeader(chartPage, timeout) {
  const identityLabels = (await chartPage.locator(IDENTITY_LABELS).allInnerTexts())
    .map((text) => text.trim())
    .filter(Boolean);

  // ChartNotes.jsp is fetched AFTER the chart's own load (viewFullChart POSTs to
  // CaseManagementEntry and renders it into #notCPP), so the template search has
  // to be waited for rather than merely counted.
  const templateInput = chartPage.locator(TEMPLATE_INPUT).first();
  await templateInput.waitFor({ state: 'attached', timeout }).catch(() => {});
  assert(await templateInput.count() > 0,
    'The chart rendered no note-template search box, so its label and placeholder cannot be checked');

  // The calculators drop-down arrives in that same fragment, so it is counted only now. The
  // toggle reads "<label> \u25BE"; the arrow is decoration, not part of the translated label.
  const calculators = chartPage.locator(CALCULATOR_CONTROLS);
  const calculatorCount = await calculators.count();
  const calculatorText = calculatorCount > 0
    ? (await calculators.first().innerText()).replace(/\s*\u25BE\s*$/, '').trim()
    : '';
  const placeholder = (await templateInput.getAttribute('placeholder') || '').trim();

  // The legend is read through the input's own <fieldset> rather than by
  // position, so an added fieldset elsewhere on the chart cannot silently make
  // this check assert against the wrong caption. page.evaluate READS here; the
  // click below is a real click (see lib/playwright-ui.js on that line).
  const legend = await chartPage.evaluate((selector) => {
    const input = document.querySelector(selector);
    const fieldset = input && input.closest('fieldset');
    const element = fieldset && fieldset.querySelector('legend');
    return element ? element.textContent.trim() : '';
  }, TEMPLATE_INPUT);

  // Named by its legend, not by the placeholder: the placeholder is a hint list
  // ("template, form, eForm...") and is no name for a screen reader to announce.
  assert(legend && await chartPage.getByRole('textbox', { name: legend, exact: true }).count() === 1,
    'The Quick Open input must take its accessible name from the legend');
  assert(await templateInput.evaluate((input) => {
    const save = document.getElementById('saveImg');
    return save && input.tabIndex === 0 && save.tabIndex === 0
      && Boolean(input.compareDocumentPosition(save) & Node.DOCUMENT_POSITION_FOLLOWING);
  }), 'Template search must precede Save in natural keyboard order');

  return {
    identityLabels, calculatorCount, calculatorText, placeholder, legend,
    identityLabelsById: await chartPage.locator(IDENTITY_LABELS).evaluateAll((labels) =>
      Object.fromEntries(labels.map((label) => [label.parentElement.id, label.textContent.trim()]))),
  };
}

/**
 * The negotiated language as the server states it: the chart page's html lang
 * and the header container's lang (newEncounterLayout.jsp, newEncounterHeader.jsp).
 * Attributes only; no text, no values.
 */
async function readLangAttributes(chartPage) {
  return chartPage.evaluate(() => {
    const header = document.getElementById('header-top-row');
    return {
      page: document.documentElement.getAttribute('lang') || '',
      header: header ? header.getAttribute('lang') || '' : '',
    };
  });
}

/** Everything one language has to satisfy on its own. */
function assertLanguage(language, header) {
  for (const id of ['patient-sex', 'patient-dob', 'patient-age', 'patient-next-appointment', 'patient-mrp']) {
    assert(Object.hasOwn(header.identityLabelsById, id), `The ${language.tag} chart omitted identity label ${id}`);
  }
  for (const [id, text] of Object.entries(header.identityLabelsById)) {
    const label = id === 'patient-hin' ? text.split(' (')[0] : text;
    assert(label === language.javaLabels[id],
      `The ${language.tag} chart has an unexpected ${id} label: ${JSON.stringify(label)}; `
      + `expected ${JSON.stringify(language.javaLabels[id])}`);
  }

  assert(header.calculatorCount === 1,
    `The ${language.tag} chart offers ${header.calculatorCount} calculators control(s); it must offer exactly `
    + 'one, the drop-down beside Filter. Two is the duplicate phc007 reported (the header link came back beside the '
    + 'drop-down); none means the drop-down is missing, which is also what a clinic that switched every calculator '
    + 'off under eChart Display Settings sees.');

  assert(header.calculatorText.toLowerCase() === language.calculators.toLowerCase(),
    `The ${language.tag} calculators control reads ${JSON.stringify(header.calculatorText)}, not `
    + `${JSON.stringify(language.calculators)}: the JSP-rendered chart text is in a different language than the `
    + 'browser asked for');

  assert(header.legend === language.templateLegend,
    `The ${language.tag} note-template search legend reads ${JSON.stringify(header.legend)}, not `
    + `${JSON.stringify(language.templateLegend)}`);

  assert(header.placeholder === language.templatePlaceholder,
    `The ${language.tag} note-template search placeholder reads ${JSON.stringify(header.placeholder)}, not `
    + `${JSON.stringify(language.templatePlaceholder)}`);
}

/** One full walk: log in with this Accept-Language, reach a chart, read the header. */
async function walkInLanguage(browser, config, language, options) {
  const { searchTerm, preferredDemographicNo, timeout } = options;
  const recorder = createRecorder();
  const context = await newContext(browser, config, {
    locale: language.tag,
  });
  try {
    assert((await context.cookies()).length === 0, 'Locale checks must begin without session cookies');
    const chartRequests = [];
    context.on('request', request => {
      if (isChartNavigation(request)) {
        chartRequests.push(request);
      }
    });
    // Chromium's locale emulation overrides extraHTTPHeaders for Accept-Language,
    // reducing a weighted preference list to the single emulated locale. Apply
    // the intended browser preferences at request dispatch so fallback is tested.
    if (!language.nativeLanguage) {
      await context.route('**/*', (route) => route.continue({
        headers: { ...route.request().headers(), 'accept-language': language.acceptLanguage },
      }));
    }
    const schedulePage = await login(context, config, recorder);
    const { masterPage } = await openMasterRecord(context, schedulePage, recorder, {
      searchTerm, preferredDemographicNo, timeout,
    });
    const chartPage = await openChart(context, masterPage, recorder, timeout);
    const firstRequestLanguage = await readChartRequestLanguage(chartRequests);
    const header = await readHeader(chartPage, timeout);
    const initial = await readInitialChartHeader(chartRequests, chartPage);
    assertInitialHeader(language, initial, header);
    assertLanguage(language, header);
    assert(firstRequestLanguage, 'The initial chart request sent no Accept-Language');
    if (language.nativeLanguage) {
      assert(firstRequestLanguage.toLowerCase().startsWith('fr'),
        'The native French session did not send French as its first language');
    }

    // FIRST OPEN MUST EQUAL RELOAD. An alpha15 field report said the chart's
    // FIRST open rendered the header in English and only an F5 produced the
    // browser's language. Everything above reads the first open of this chart in
    // this session; reading it again after a reload of the same URL pins the two
    // renders to each other, so a regression that depends on per-session or
    // first-request state fails here rather than passing on whichever render a
    // single-read check happened to see. The lang attributes are the server's
    // own statement of the language it negotiated for each render.
    const firstLang = await readLangAttributes(chartPage);
    // The chart releases its note lock from an unload beacon, which a reload
    // cancels before Chromium reports it delivered; release it the way teardown
    // does, then keep the strict recorder blind to that one cancelled beacon and
    // to nothing else.
    await releaseChartLocks(context, config.baseUrl, [chartPage]);
    const failuresBeforeReload = recorder.requestFailures.length;
    chartRequests.length = 0;
    await chartPage.reload({ waitUntil: 'load', timeout });
    const addedByReload = recorder.requestFailures.splice(failuresBeforeReload);
    recorder.requestFailures.push(...addedByReload.filter((entry) => !(entry.resourceType === 'ping'
      && entry.errorText === 'net::ERR_ABORTED')));
    const reloaded = await readHeader(chartPage, timeout);
    const reloadInitial = await readInitialChartHeader(chartRequests, chartPage);
    assertInitialHeader(language, reloadInitial, reloaded);
    assertLanguage(language, reloaded);
    const reloadRequestLanguage = await readChartRequestLanguage(chartRequests);
    assert(firstRequestLanguage === reloadRequestLanguage,
      `The chart request language changed from ${JSON.stringify(firstRequestLanguage)} on first open `
      + `to ${JSON.stringify(reloadRequestLanguage)} on reload`);
    const reloadLang = await readLangAttributes(chartPage);
    assert(JSON.stringify(reloaded.identityLabelsById) === JSON.stringify(header.identityLabelsById)
      && reloaded.calculatorText === header.calculatorText
      && reloaded.legend === header.legend && reloaded.placeholder === header.placeholder,
      `The ${language.tag} chart header differs between its first open and a reload: first `
      + `${JSON.stringify(header.identityLabels)}, reloaded ${JSON.stringify(reloaded.identityLabels)}`);
    assert(firstLang.page === reloadLang.page && firstLang.header === reloadLang.header,
      `The ${language.tag} chart negotiated ${JSON.stringify(firstLang)} on first open but `
      + `${JSON.stringify(reloadLang)} on reload`);
    assert(firstLang.page && firstLang.page === firstLang.header,
      `The ${language.tag} chart page and its header state different negotiated languages: ${JSON.stringify(firstLang)}`);
    assert(firstLang.page.toLowerCase().startsWith(language.expectedLanguage),
      `The ${language.tag} chart states negotiated language ${JSON.stringify(firstLang.page)}, `
      + `expected a ${language.expectedLanguage} tag`);
    // The reload above re-renders the notes panel asynchronously (viewFullChart
    // POSTs ChartNotes.jsp into #notCPP), and caseNote is assigned by that render.
    await chartPage.waitForFunction(() => Boolean(globalThis.caseNote), null, { timeout }).catch(() => {});
    const noteId = await chartPage.evaluate(() => globalThis.caseNote);
    assert(noteId, 'The chart must expose its active note editor');
    const activeNote = chartPage.locator('textarea[id="' + noteId + '"]');
    await activeNote.press('Backslash');
    const overlayInput = chartPage.locator('#templateShortcutOverlay input');
    await overlayInput.waitFor({ state: 'visible', timeout });
    assert(await overlayInput.getAttribute('aria-label') === await overlayInput.getAttribute('placeholder'),
      'The dynamic template search must retain its localized accessible name');
    // A query nothing matches shows the empty state, which is bundle text too. The
    // query is typed into the overlay's own search box, never into the note.
    await overlayInput.fill('zz-no-such-entry-' + Date.now());
    const emptyState = chartPage.locator('#templateShortcutOverlay .templateShortcutEmpty');
    await emptyState.waitFor({ state: 'visible', timeout });
    const emptyText = (await emptyState.innerText()).trim();
    assert(emptyText === language.templateNoMatches,
      `The ${language.tag} shortcut overlay's empty state reads ${JSON.stringify(emptyText)}, not `
      + `${JSON.stringify(language.templateNoMatches)}`);
    await overlayInput.press('Escape');

    // The one control must actually work, not merely be the only one present. The entries are
    // read, not clicked: several open an outside website.
    const toggle = chartPage.locator(CALCULATOR_TOGGLE);
    await toggle.click({ timeout });
    const entries = chartPage.locator('#chartCalculatorsMenu [role="menuitem"]');
    await entries.first().waitFor({ state: 'visible', timeout });
    assert(await toggle.getAttribute('aria-expanded') === 'true',
      `The ${language.tag} calculators control did not report its list as open`);
    assert(/calcul|risk|BMI|body mass|masse/i.test((await entries.allInnerTexts()).join('\n')),
      `The ${language.tag} calculators control opened something that is not the list of calculators`);
    await chartPage.keyboard.press('Escape');
    assert(await chartPage.locator('#chartCalculatorsMenu').isHidden(),
      `Escape left the ${language.tag} calculators list open`);

    assertStrictPage(recorder);
    return header;
  } finally {
    try { await releaseChartLocks(context, config.baseUrl); }
    finally { await context.close(); }
  }
}

async function main() {
  const config = readConfig();
  const options = {
    searchTerm: process.env.HEADER_I18N_SEARCH || 'FAKE-',
    preferredDemographicNo: process.env.HEADER_I18N_DEMOGRAPHIC_NO || '2',
    timeout: Number(process.env.HEADER_I18N_TIMEOUT_MS || '30000'),
  };

  const browser = await launchBrowser(config);
  const headers = {};
  try {
    for (const language of LANGUAGES) {
      const header = await walkInLanguage(browser, config, language, options);
      assertLanguage(language, header);
      headers[language.nativeLanguage ? `${language.tag}-native` : language.tag] = header;
    }
  } finally {
    await browser.close().catch(() => {});
  }

  // THE ASSERTION THAT CATCHES A SERVER-LOCALE REGRESSION. Each language above
  // passes on its own whenever the server happens to be running in that
  // language; only the DIFFERENCE between two browsers against one server shows
  // that the header follows the browser.
  const english = headers['en-CA'];
  const french = headers['fr-CA'];
  assert(JSON.stringify(english.identityLabels) !== JSON.stringify(french.identityLabels),
    'The French and English charts rendered identical identity labels, so the header is not following the browser '
    + 'locale at all -- it is answering in one fixed language (the server\'s) to every clinician');
  assert(english.calculatorText !== french.calculatorText,
    'The calculators control reads the same in both languages, so the chart labels are not being translated');

  return `header locale negotiation verified for ${LANGUAGES.map((language) => language.tag + (language.nativeLanguage ? ' (native)' : '')).join(', ')}; `
    + 'first fresh session render, settled header and reload agree; one calculators control in each; '
    + 'template search legend and placeholder match configured bundle values';
}

if (require.main === module) {
  runCheck({ name: 'encounter-header-i18n', run: main });
}

module.exports = { CALCULATOR_CONTROLS, CALCULATOR_TOGGLE, IDENTITY_LABELS, LANGUAGES, TEMPLATE_INPUT, assertLanguage,
  parseInitialHeader, readInitialChartHeader, assertInitialHeader, readChartRequestLanguage, main };
