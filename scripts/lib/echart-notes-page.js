/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * Opens the chart's notes panel and history box in a real browser without the application: the markup of
 * ChartNotes.jsp and newEncounterLayout.jsp, the production scripts, and a stand-in server whose answers
 * the test controls. All data is FAKE.
 */
const fs = require('node:fs');
const path = require('node:path');

const WEB = path.join(__dirname, '../../src/main/webapp');
const RESOURCES = path.join(__dirname, '../../src/main/resources');
const ORIGIN = 'http://chart.test';
const PATIENT = '1001';

const messages = Object.fromEntries(fs.readFileSync(path.join(RESOURCES, 'oscarResources_en.properties'), 'utf8')
  .split('\n').map(line => /^([\w.]+)\s*=\s*(.*)$/.exec(line)).filter(Boolean).map(match => [match[1], match[2]]));

/** The page's own markup: messages in English, every other tag and scriptlet taken out. */
function markup(source) {
  const vars = {};
  return source.replace(/<%--[\s\S]*?--%>/g, '')
    .replace(/<fmt:message\b[^>]*\bkey="([^"]+)"[^>]*\bvar="([^"]+)"[^>]*\/>/g, (tag, key, name) => {
      vars[name] = messages[key] ?? '';
      return '';
    })
    .replace(/<fmt:message\b[^>]*\bvar="([^"]+)"[^>]*\bkey="([^"]+)"[^>]*\/>/g, (tag, name, key) => {
      vars[name] = messages[key] ?? '';
      return '';
    })
    .replace(/<fmt:message key="([^"]+)"\s*\/>/g, (tag, key) => messages[key])
    .replace(/<carlos:encode\b[\s\S]*?%>'[^>]*\/>/g, '')
    .replace(/<%[\s\S]*?%>/g, '')
    .replace(/<\/?(?:c|carlos|fmt|oscar|source):\w+[^>]*>/g, '')
    .replace(/\$\{carlos:forHtmlAttribute\((\w+)\)\}/g, (tag, name) => Object.hasOwn(vars, name) ? attribute(vars[name]) : '')
    .replace(/\$\{[^}]*\}/g, '');
}

const chartNotes = fs.readFileSync(path.join(WEB, 'WEB-INF/jsp/casemgmt/ChartNotes.jsp'), 'utf8');
// Use the actual JSP trailers so changing either end of the protocol breaks the browser tests.
function trailer(source) {
  return source.replace(/(?:\s*<\/c:(?:otherwise|choose)>)*\s*$/, '').split('\n').pop().trim();
}
const panelEnd = trailer(chartNotes);
const batchEnd = trailer(fs.readFileSync(path.join(WEB, 'WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp'), 'utf8'));
const layoutScript = fs.readFileSync(path.join(WEB, 'js/encounterLayout.js'), 'utf8');
const PROVIDERS = [['900001', 'FAKE-Smith, Anna'], ['900002', 'FAKE-Jones, <b>Ben</b> & Co']];
const ISSUES = [['12', 'FAKE Diabetes'], ['13', 'FAKE Asthma']];

function escape(text) {
  return text.replace(/&/g, '&amp;').replace(/</g, '&lt;');
}

/**
 * What the server renders into #notCPP: always with an empty filter panel. `draftId` is the provider's stored draft,
 * when the chart opens on one.
 */
function chartNotesPanel(draftId = '') {
  const start = chartNotes.indexOf('<div id="topContent"');
  const end = chartNotes.lastIndexOf('<script');
  let panel = markup(chartNotes.slice(start, end))
    .replace('data-patient=""', `data-patient="${PATIENT}"`)
    .replace('data-provider=""', 'data-provider="999998"')
    .replace('data-increment=""', 'data-increment="20"')
    .replace('name="encounterDraftId" value=""', `name="encounterDraftId" value="${draftId}"`)
    .replace('data-chart-patient=""', `data-chart-patient="${PATIENT}"`);
  // The row the page repeats for each provider and issue, once for each FAKE one.
  for (const [name, rows] of [['filter_providers', PROVIDERS], ['issues', ISSUES]]) {
    const row = new RegExp(`<li>\\s*<label><input type="checkbox" name="${name}" value=""[\\s\\S]*?</li>`);
    if (!row.test(panel)) throw new Error(`ChartNotes.jsp has no ${name} row`);
    panel = panel.replace(row, () => rows.map(([value, label]) => '<li><label><input type="checkbox" '
      + `name="${name}" value="${value}" data-note-action="check"/> ${escape(label)}</label></li>`).join(''));
  }
  return panel + panelEnd;
}

/** The box in which an item of the medical, social or other history is added and edited. */
function historyBox() {
  const layout = fs.readFileSync(path.join(WEB, 'WEB-INF/jsp/casemgmt/newEncounterLayout.jsp'), 'utf8');
  const start = layout.indexOf('<div id="showEditNote"');
  const end = layout.indexOf('</form>', start);
  if (start < 0 || end < 0) throw new Error('newEncounterLayout.jsp has no history box');
  return markup(layout.slice(start, end)) + '</form></div>';
}

/** Read only the localized data attributes for the fixture's fixed script tag. */
function chartMessageAttributes() {
  const source = fs.readFileSync(path.join(WEB, 'WEB-INF/jsp/casemgmt/caseManagementScript.jspf'), 'utf8');
  const labels = Object.fromEntries([...source.matchAll(/<fmt:message key="([^"]+)" var="([^"]+)"\/>/g)]
    .map(([, key, name]) => [name, messages[key]]));
  const fields = [...source.matchAll(/(data-[a-z-]+)="\$\{carlos:forHtmlAttribute\((\w+)\)\}"/g)];
  if (!fields.length) throw new Error('The chart script has no localized data attributes');
  return fields.map(([, field, name]) => `${field}="${attribute(labels[name])}"`).join(' ');
}

/** The first page of a chart's notes: one older note and the editor the server opened. */
function firstNotes({text = '\n[25-Dec-2026 .: ]\n', id = '0', templates = [], reason = '\n[25-Dec-2026 .: ]\n'} = {}) {
  return `<div id="nc1" class="note"><div id="n501"><div id="txt501">FAKE older note</div></div></div>
    <div id="nc0${id}" class="note"><input type="hidden" id="signed${id}" value="false"><input type="hidden" id="full${id}" value="true">
    <input type="hidden" id="bgColour${id}" value="color:#000000;background-color:#CCCCFF;"><input type="hidden" id="editWarn${id}" value="false">
    <div id="n${id}"><textarea name="caseNote_note" id="caseNote_note${id}">${attribute(text)}</textarea>
    <div class="sig" id="sig${id}">${noteIssues(id)}</div></div></div>
    <div hidden data-note-batch data-size="1" data-offset="0" data-max-id="1" data-found="${id !== '0'}" data-saved-id="${id}"
    data-initial="true" data-restored-draft-pending="false" data-locked="false" data-same-user="false" data-lock-address=""
    data-single-line="false" data-reason="${attribute(reason)}">${templates.map(name =>
      `<span data-template="${attribute(name)}"></span>`).join('')}</div>${batchEnd}`;
}

/** The notes behind the first page, as one batch. */
function olderNotes() {
  return `<div id="nc202" class="note"><div id="n400"><div id="txt400">FAKE oldest note</div></div></div>
    <div hidden data-note-batch data-size="1" data-offset="20" data-max-id="2" data-found="false" data-saved-id="0"
    data-initial="false"></div>${batchEnd}`;
}

function attribute(text) {
  return escape(text).replace(/"/g, '&quot;').replace(/\n/g, '&#10;');
}

/**
 * The date, type and issue fields below the open editor of note `id`, as noteIssueList.jsp renders them. After a
 * save that kept the editor open, `savedFrom` is the number the note had before it got `id`.
 */
function noteIssues(id, savedFrom) {
  const saved = savedFrom === undefined ? '' : id;
  return `<div id="summary${id}"><div id="observation${id}">Encounter Date: <img id="observationDate_cal" alt="">
    <input type="text" id="observationDate" name="observation_date" value="15-Jul-2026 9:30"> rev 1</div>
    <span id="encType${id}"><select id="encTypeSelect${id}" name="caseNote.encounter_type">
    <option selected value="face to face encounter with client">Office</option></select></span>
    <div id="noteIssues" data-saved-note-id="${saved}"><input id="issueAutocomplete" class="issueAutocomplete">
    <input type="button" id="asgnIssues" value="Assign"></div>
    <div id="autosaveTime" role="status"></div>
    <span hidden data-issue-fields data-original-id="${saved && savedFrom}" data-saved-id="${saved}" data-preserve="${Boolean(saved)}"
    data-note-text="" data-index="${id}" data-select="encTypeSelect${id}"></span></div>`;
}

const SCRIPTS = ['library/jquery/jquery-3.7.1.min.js', 'library/jquery/jquery-ui-1.14.2.min.js', 'js/jqueryNoConflict.js',
  'share/javascript/prototype-compat.js', 'share/javascript/carlos-ajax.js', 'share/calendar/calendar.js', 'share/calendar/lang/calendar-en.js', 'share/calendar/calendar-setup.js',
  'share/javascript/select.js', 'js/validateTextInputs.js', 'js/noteFormatToolbar.js'];

function chartPage(draftId) {
  return `<!doctype html><html><head><meta charset="utf-8"><link rel="stylesheet" href="/css/encounterStyles.css">${SCRIPTS.map(file => `<script src="/${file}"></script>`).join('')}
    <script data-chart-context="">window.carlosChartContext = '';</script>
    <script src="/js/newCaseManagementView.js" data-show-family-doctor="true"
      data-show-referring-doctor="false" ${chartMessageAttributes()}></script></head>
    <body><div id="notCPP">${chartNotesPanel(draftId)}</div>${historyBox()}
    <script>var appointmentNo = '0', unsavedNoteWarning = 'FAKE unsaved note warning', msgDraftSaved = 'Draft Saved',
      fullChartMsg = 'View Full Chart', quickChartMsg = 'View Quick Chart',
      issueSaveError = ${JSON.stringify(messages['encounter.issueSaveError.msg'])},
      noteLockLostError = ${JSON.stringify(messages['encounter.noteLockLostError.msg'])};
    'Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec'.split(' ').forEach((name, index) => { month[index] = name; });
    ${['assembleMainChartParams', 'selectedNoteInsteadOfOpening']
      .map(name => new RegExp(`function ${name}[\\s\\S]*?\\n}`).exec(layoutScript)[0]).join('\n')}</script>
    <script src="/js/encounterControls.js"></script><script src="/js/chartNotes.js"></script></body></html>`;
}

/**
 * Opens the page. `answers.notes(params, query, path)` answers a request for a page of notes or for one note, and
 * `answers.entry(params, query)` every request to the note editor; both return a response for Playwright's route.fulfill, or null to drop the
 * connection. Questions are answered with OK unless `answers.confirm` is false. The chart opens on the draft
 * `answers.draftId` when there is one. `requests` records what the page sent.
 */
async function openChart(browser, answers) {
  const page = await browser.newPage();
  const requests = [];
  page.setDefaultTimeout(10000);
  const errors = [];
  const dialogs = [];
  page.on('pageerror', error => errors.push(error.message));
  // The chart's own handlers catch and log what goes wrong in them.
  page.on('console', message => {
    if (message.type() === 'error' && !message.text().startsWith('Failed to load resource')) errors.push(message.text());
  });
  let closing = false;
  page.on('dialog', async dialog => {
    dialogs.push(dialog.message());
    try {
      await (answers.confirm === false ? dialog.dismiss() : dialog.accept());
    } catch (error) {
      if (!closing) throw error;
    }
  });
  // Closing cuts off a request that is still running, and the page reports that with an alert. Neither the alert nor
  // the stand-in server's late answer can reach the closed page; outside a test, Node would fail the whole file for it.
  const close = page.close.bind(page);
  page.close = async () => {
    closing = true;
    await page.unrouteAll({behavior: 'ignoreErrors'});
    await close();
  };
  await page.route('**/*', async route => {
    const url = new URL(route.request().url());
    const file = path.join(WEB, url.pathname);
    if (url.pathname === '/chart') return route.fulfill({contentType: 'text/html', body: chartPage(answers.draftId)});
    if (url.pathname.endsWith('.js') && fs.existsSync(file)) {
      return route.fulfill({contentType: 'text/javascript', body: fs.readFileSync(file)});
    }
    if (url.pathname === '/css/encounterStyles.css') {
      return route.fulfill({contentType: 'text/css', body: fs.readFileSync(file)});
    }
    if (url.pathname.startsWith('/encounter/graphics/') && fs.existsSync(file)) {
      return route.fulfill({contentType: 'image/png', body: fs.readFileSync(file)});
    }
    if (route.request().method() !== 'POST') return route.fulfill({status: 204});
    const params = new URLSearchParams(route.request().postData() || '');
    requests.push({path: url.pathname, query: url.searchParams, params});
    const notes = url.pathname === '/CaseManagementViewNotesPage' || url.pathname === '/CaseManagementViewNote';
    const answer = await (notes ? answers.notes : answers.entry)(params, url.searchParams, url.pathname);
    if (!answer) return route.abort('connectionreset');
    return route.fulfill({contentType: 'text/html; charset=utf-8', ...answer});
  });
  await page.goto(ORIGIN + '/chart');
  return {page, requests, errors, dialogs};
}

module.exports = {openChart, chartNotesPanel, firstNotes, olderNotes, noteIssues, messages, PATIENT};
