/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Source tests for the links that open the add/edit immunization form (issue #6999).
 *
 * The form is shown by the read route /prevention/ViewAddPreventionData and saved by the POST-only
 * route /prevention/AddPrevention; its buttons Save & Submit and Delete have POST-only routes too. The flowsheet and health tracker pages opened the save route in a
 * popup, which is a GET, so every "add" button and every recorded immunization answered HTTP 405.
 *
 * Run with:
 *   node --test scripts/prevention-form-links.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const WEBAPP = path.join(__dirname, '..', 'src', 'main', 'webapp');
const MEASUREMENTS = path.join(WEBAPP, 'WEB-INF', 'jsp', 'encounter', 'oscarMeasurements');
const ASSEMBLERS = path.join(
  __dirname, '..', 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
  'encounter', 'oscarMeasurements', 'pageUtil',
);
const SAVE_ROUTE = '/prevention/AddPrevention';
const WRITE_ROUTES = [SAVE_ROUTE, '/prevention/AddPreventionAndSubmit', '/prevention/DeletePrevention'];
const VIEW_ROUTE = '/prevention/ViewAddPreventionData';

/** Every page, fragment and script of the web application, as [relative path, source]. */
function webSources(dir = WEBAPP, found = []) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) { webSources(full, found); }
    else if (/\.(jsp|jspf|js|html)$/.test(entry.name)) {
      found.push([path.relative(WEBAPP, full), fs.readFileSync(full, 'utf8')]);
    }
  }
  return found;
}

test('shouldOpenTheImmunizationForm_atItsViewRoute', () => {
  const pages = [
    ['HealthTrackerPage.jspf', 'CarlosHealthTrackerViewModelAssembler.java', 'card.addPreventionUrl', 'entry.popupUrl', 'card.preventionEntries'],
    ['TemplateFlowSheetPage.jspf', 'CarlosTemplateFlowsheetViewModelAssembler.java', 'row.addUrl', 'entry.popupUrl', 'data-prevention-type='],
  ];
  for (const [jspfFile, assemblerFile, addBinding, editBinding, preventionMarker] of pages) {
    const assembler = fs.readFileSync(path.join(ASSEMBLERS, assemblerFile), 'utf8');
    const builders = [...assembler.matchAll(/String\s+(addPreventionUrl|popupUrl)\s*=\s*LocalAddress\.of\("\/prevention\/(\w+)"\)([\s\S]*?);/g)];
    assert.equal(builders.length, 2, `${assemblerFile}: expected 2 links to the immunization form`);
    const seenParams = [];
    for (const [, varName, route, chain] of builders) {
      assert.equal(`/prevention/${route}`, VIEW_ROUTE, `${assemblerFile}: ${varName} opens a route that refuses GET`);
      const param = chain.match(/\.with\("(id|prevention)",/);
      assert.ok(param, `${assemblerFile}: ${varName} must pass id or prevention`);
      assert.equal(param[1], varName === 'addPreventionUrl' ? 'prevention' : 'id',
        `${assemblerFile}: ${varName} must pass the matching parameter`);
      seenParams.push(param[1]);
    }
    // One link adds a new immunization of a type, the other opens a recorded one.
    assert.deepEqual(seenParams.sort(), ['id', 'prevention']);

    // Ensure no additional /prevention/ URL builder or literal query string bypasses the view route.
    const allPreventionRoutes = [
      ...[...assembler.matchAll(/\/prevention\/(\w+)\?(id|prevention)=/g)].map((match) => match[1]),
      ...[...assembler.matchAll(/LocalAddress\.of\("\/prevention\/(\w+)"\)/g)].map((match) => match[1]),
    ];
    assert.equal(allPreventionRoutes.length, 2, `${assemblerFile}: unexpected additional /prevention/ links`);
    for (const route of allPreventionRoutes) {
      assert.equal(`/prevention/${route}`, VIEW_ROUTE, `${assemblerFile}: /prevention/${route} refuses GET`);
    }

    const source = fs.readFileSync(path.join(MEASUREMENTS, jspfFile), 'utf8');
    const markerIndex = source.indexOf(preventionMarker);
    assert.ok(markerIndex >= 0, `${jspfFile}: expected prevention section marker ${preventionMarker}`);
    const preventionSection = source.slice(markerIndex);
    const renderedAdd = new RegExp(`(?:href|data-popup-url)="\\$\\{pageContext\\.request\\.contextPath\\}\\$\\{carlos:forHtmlAttribute\\(${addBinding.replace('.', '\\.')}\\)\\}"`);
    const renderedEdit = new RegExp(`(?:href|data-popup-url)="\\$\\{pageContext\\.request\\.contextPath\\}\\$\\{carlos:forHtmlAttribute\\(${editBinding.replace('.', '\\.')}\\)\\}"`);
    assert.match(source, renderedAdd, `${jspfFile}: must render ${addBinding}`);
    assert.match(preventionSection, renderedEdit, `${jspfFile}: must render ${editBinding} in the prevention section`);
    const directPopups = [...source.matchAll(/\/prevention\/(\w+)\?(id|prevention)=/g)];
    assert.deepEqual(directPopups.map((popup) => popup[0]), [],
      `${jspfFile}: expected prevention URLs to come from ${assemblerFile}`);
  }
});

test('shouldNeverPutParametersOnTheSaveRoute_inAnyPage', () => {
  // A query string on the save route is the mark of a link: saves post their fields in the body.
  const offenders = webSources()
    .filter(([, source]) => WRITE_ROUTES.some((route) => source.includes(`${route}?`)))
    .map(([file]) => file);
  assert.deepEqual(offenders, []);
});

test('shouldPostEveryUseOfTheSaveRoute_fromAFormOrAFetch', () => {
  const uses = [];
  for (const [file, source] of webSources()) {
    const lines = source.split('\n');
    lines.forEach((line, index) => {
      if (!WRITE_ROUTES.some((route) => line.includes(route)) || line.includes('<%--')) { return; }
      // The request that names the route also names its method: on the <form> tag itself, or in
      // the fetch() call a few lines below a `var url = ...` assignment.
      const nearby = lines.slice(index, index + 6).join('\n');
      // A button with an address of its own sends the form that it stands in.
      const button = /formaction=/.test(line);
      uses.push({ where: `${file}:${index + 1}`, post: button || /method\s*[=:]\s*["']post["']/i.test(nearby) });
    });
  }
  assert.ok(uses.length >= 3, 'expected the immunization form with its three save/submit/delete endpoints (legacy Rh forms retired)');
  assert.deepEqual(uses.filter((use) => !use.post).map((use) => use.where), []);
});
