/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * Opens the chart's notes panel in a real browser without the application: the markup of ChartNotes.jsp,
 * the production scripts, and a stand-in server whose answers the test controls. All data is FAKE.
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
  return source.replace(/<%--[\s\S]*?--%>/g, '')
    .replace(/<fmt:message\b[^>]*\bvar="[^"]*"[^>]*\/>/g, '')
    .replace(/<fmt:message key="([^"]+)"\s*\/>/g, (tag, key) => messages[key])
    .replace(/<carlos:encode\b[\s\S]*?%>'[^>]*\/>/g, '')
    .replace(/<%[\s\S]*?%>/g, '')
    .replace(/<\/?(?:c|carlos|fmt|oscar|source):\w+[^>]*>/g, '')
    .replace(/\$\{[^}]*\}/g, '');
}

const chartNotes = fs.readFileSync(path.join(WEB, 'WEB-INF/jsp/casemgmt/ChartNotes.jsp'), 'utf8');
const PROVIDERS = [['900001', 'FAKE-Smith, Anna'], ['900002', 'FAKE-Jones, <b>Ben</b> & Co']];
const ISSUES = [['12', 'FAKE Diabetes'], ['13', 'FAKE Asthma']];

function escape(text) {
  return text.replace(/&/g, '&amp;').replace(/</g, '&lt;');
}

/** What the server renders into #notCPP: always with an empty filter panel. */
function chartNotesPanel() {
  const start = chartNotes.indexOf('<div id="topContent"');
  const end = chartNotes.lastIndexOf('<script');
  let panel = markup(chartNotes.slice(start, end))
    .replace('data-patient=""', `data-patient="${PATIENT}"`)
    .replace('data-provider=""', 'data-provider="999998"')
    .replace('data-increment=""', 'data-increment="20"')
    .replace('data-chart-patient=""', `data-chart-patient="${PATIENT}"`);
  // The row the page repeats for each provider and issue, once for each FAKE one.
  for (const [name, rows] of [['filter_providers', PROVIDERS], ['issues', ISSUES]]) {
    const row = new RegExp(`<li>\\s*<label><input type="checkbox" name="${name}" value=""[\\s\\S]*?</li>`);
    if (!row.test(panel)) throw new Error(`ChartNotes.jsp has no ${name} row`);
    panel = panel.replace(row, () => rows.map(([value, label]) => '<li><label><input type="checkbox" '
      + `name="${name}" value="${value}" data-note-action="check"/> ${escape(label)}</label></li>`).join(''));
  }
  return panel;
}

/** The chart script, as the server sends it for a provider with English messages. */
function chartScript() {
  const source = fs.readFileSync(path.join(WEB, 'js/newCaseManagementView.js.jsp'), 'utf8');
  const labels = Object.fromEntries([...source.matchAll(/<fmt:message\b[^>]*>/g)].map(([tag]) =>
    [/var="([^"]+)"/.exec(tag)?.[1], messages[/key="([^"]+)"/.exec(tag)[1]]]));
  return source.replace(/<%--[\s\S]*?--%>/g, '').replace(/<%[\s\S]*?%>/g, '').replace(/<fmt:[^>]*>/g, '')
    .replace(/\$\{carlos:forJavaScriptBlock\((\w+)\)\}/g, (expression, name) => JSON.stringify(labels[name]).slice(1, -1));
}

/** The first page of a chart's notes: one older note and the editor the server opened. */
function firstNotes({text = '\n[25-Dec-2026 .: ]\n', id = '0', reason = '\n[25-Dec-2026 .: ]\n'} = {}) {
  const value = escape(text).replace(/\n/g, '&#10;');
  return `<div id="nc1" class="note"><div id="n501"><div id="txt501">FAKE older note</div></div></div>
    <div id="nc0${id}" class="note"><input type="hidden" id="signed${id}" value="false"><input type="hidden" id="full${id}" value="true">
    <input type="hidden" id="bgColour${id}" value="color:#000000;background-color:#CCCCFF;"><input type="hidden" id="editWarn${id}" value="false">
    <div id="n${id}"><textarea name="caseNote_note" id="caseNote_note${id}">${value}</textarea>
    <div class="sig" id="sig${id}">${noteIssues(id)}</div></div></div>
    <div hidden data-note-batch data-size="1" data-offset="0" data-max-id="1" data-found="${id !== '0'}" data-saved-id="${id}"
    data-initial="true" data-restored-draft-pending="false" data-locked="false" data-same-user="false" data-lock-address=""
    data-single-line="false" data-reason="${escape(reason).replace(/\n/g, '&#10;')}"></div>`;
}

/** The signature and issue fields of the open editor; a save answers with them and the new note's number. */
function noteIssues(id, saved) {
  return `<div id="noteIssues"${saved ? ` data-saved-note-id="${saved.id}"` : ''}>
    <input id="observationDate" name="observation_date" value="25-Dec-2026"><img id="observationDate_cal" alt="">
    <select id="encTypeSelect${saved ? saved.id : id}" name="caseNote.encounter_type"><option selected value="face to face encounter with client">Office</option></select>
    <input id="issueAutocomplete" class="issueAutocomplete"><input type="button" id="asgnIssues">
    </div><span hidden data-issue-fields data-index="0" ${saved ? `data-saved-id="${saved.id}" data-original-id="${saved.from}"
    data-note-text="${escape(saved.text).replace(/"/g, '&quot;').replace(/\n/g, '&#10;')}"` : ''}></span>`;
}

const SCRIPTS = ['library/jquery/jquery-3.7.1.min.js', 'library/jquery/jquery-ui-1.14.2.min.js', 'js/jqueryNoConflict.js',
  'share/javascript/prototype-compat.js', 'share/javascript/carlos-ajax.js', 'share/javascript/select.js'];

function chartPage() {
  return `<!doctype html><html><head><meta charset="utf-8">${SCRIPTS.map(file => `<script src="/${file}"></script>`).join('')}
    <script data-chart-context="">window.carlosChartContext = '';</script>
    <script src="/js/newCaseManagementView.js.jsp"></script></head>
    <body><div id="notCPP">${chartNotesPanel()}</div>
    <script>var appointmentNo = '0', unsavedNoteWarning = 'FAKE unsaved note warning', msgDraftSaved = 'Draft Saved';</script>
    <script src="/js/chartNotes.js"></script></body></html>`;
}

/**
 * Opens the page. `answers.notes(params)` answers a request for a page of notes and `answers.entry(params)`
 * every request to the note editor; both return a response for Playwright's route.fulfill, or null to drop the
 * connection. `requests` records what the page sent.
 */
async function openChart(browser, answers) {
  const page = await browser.newPage();
  const requests = [];
  page.setDefaultTimeout(10000);
  const errors = [];
  const dialogs = [];
  page.on('pageerror', error => errors.push(error.message));
  page.on('dialog', dialog => { dialogs.push(dialog.message()); return dialog.accept(); });
  await page.route('**/*', async route => {
    const url = new URL(route.request().url());
    const file = path.join(WEB, url.pathname);
    if (url.pathname === '/chart') return route.fulfill({contentType: 'text/html', body: chartPage()});
    if (url.pathname === '/js/newCaseManagementView.js.jsp') {
      return route.fulfill({contentType: 'text/javascript', body: chartScript()});
    }
    if (url.pathname.endsWith('.js') && fs.existsSync(file)) {
      return route.fulfill({contentType: 'text/javascript', body: fs.readFileSync(file)});
    }
    if (route.request().method() !== 'POST') return route.fulfill({status: 204});
    const params = new URLSearchParams(route.request().postData() || '');
    requests.push({path: url.pathname, params});
    const answer = await (url.pathname === '/CaseManagementView' ? answers.notes : answers.entry)(params);
    if (!answer) return route.abort('connectionreset');
    return route.fulfill({contentType: 'text/html; charset=utf-8', ...answer});
  });
  await page.goto(ORIGIN + '/chart');
  return {page, requests, errors, dialogs};
}

module.exports = {openChart, chartNotesPanel, firstNotes, noteIssues, messages, PATIENT};
