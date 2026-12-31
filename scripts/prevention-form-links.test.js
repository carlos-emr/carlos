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
  for (const [file, links] of [['HealthTrackerPage.jspf', 2], ['TemplateFlowSheetPage.jspf', 2]]) {
    const source = fs.readFileSync(path.join(MEASUREMENTS, file), 'utf8');
    const popups = [...source.matchAll(/\/prevention\/(\w+)\?(id|prevention)=/g)];
    assert.equal(popups.length, links, `${file}: expected ${links} links to the immunization form`);
    for (const popup of popups) {
      assert.equal(`/prevention/${popup[1]}`, VIEW_ROUTE, `${file}: the ${popup[2]} link opens a route that refuses GET`);
    }
    // One link adds a new immunization of a type, the other opens a recorded one.
    assert.deepEqual(popups.map((popup) => popup[2]).sort(), ['id', 'prevention']);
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
  assert.ok(uses.length >= 5, 'expected the immunization form with two buttons, the Rh injection and Rh immune globulin forms');
  assert.deepEqual(uses.filter((use) => !use.post).map((use) => use.where), []);
});
