/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/**
 * The age box of the Rourke records and the ages in the measurement dialog.
 * Both show completed days, weeks, months and years between two calendar dates.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const {parseFragment} = require('parse5');

const WEBAPP = path.join(__dirname, '../src/main/webapp');
const read = name => fs.readFileSync(path.join(WEBAPP, 'WEB-INF/jsp/form', name), 'utf8');
const DIALOG = read('demographicMeasurementModal.jsp');

/** JSP directives and custom tags can wrap the one inline script in the age tag. */
function inlineScripts(node) {
  const children = node.childNodes ?? [];
  if (node.tagName === 'script' && !node.attrs.some(attr => attr.name === 'src')) {
    return [children.map(child => child.value).join('')];
  }
  return children.flatMap(inlineScripts);
}

const ageTag = fs.readFileSync(path.join(WEBAPP, 'WEB-INF/tags/legacyRourkeAge.tag'), 'utf8');
const ageScripts = inlineScripts(parseFragment(ageTag));
assert.equal(ageScripts.length, 1, 'legacyRourkeAge.tag should define one inline script');

/** The scripts of the application that a page loads from the folder of the forms, in their order. */
function sharedScripts(page) {
  return [...page.matchAll(/share\/javascript\/forms\/([\w-]+\.js)/g)].map(found => found[1])
    .map(name => fs.readFileSync(path.join(WEBAPP, 'share/javascript/forms', name), 'utf8'));
}

/** Runs a check as in a browser of this time zone, at this local time ("2026-03-01T08:00"). */
function at(zone, now, check) {
  const previous = process.env.TZ;
  process.env.TZ = zone;
  try {
    const moment = new Date(now).getTime();
    class Clock extends Date { constructor(...args) { super(...(args.length ? args : [moment])); } }
    return check(Clock);
  } finally {
    if (previous === undefined) delete process.env.TZ; else process.env.TZ = previous;
  }
}

/** What the age box says when a Rourke page is opened, and after each double click on it. */
function rourkeAges(edition, birthDate, zone, now, clicks = 3) {
  const page = read(`formrourke${edition}complete.jsp`);
  const include = page.includes('<%@ include file="demographicMeasurementModal.jsp" %>') ? DIALOG : '';
  const own = page.slice(page.indexOf('var ageUnits'), page.indexOf('//set as default "not discussed"'));
  return at(zone, now, Clock => {
    const boxes = { c_birthDate: { value: birthDate } };
    for (const name of ['currentAge', 'currentAge2', 'currentAge3', 'currentAge4']) boxes[name] = { value: '' };
    const context = vm.createContext({ Date: Clock, document: { getElementById: id => boxes[id] } });
    for (const script of sharedScripts(include + page.slice(0, page.indexOf('var ageUnits')))) vm.runInContext(script, context);
    const tag = page.match(/<guides:legacyRourkeAge\s+birthDate="\$\{frmProperties.c_birthDate}"\s+chooseByAge="(true|false)"\/>/);
    if (tag) {
      // The server supplies these four completed units for the newer editions. Exercise the
      // shared tag with the same calendar-day counts used in the measurement dialog.
      const age = context.completedAge(birthDate, new Clock());
      context.document.currentScript = {dataset: {adaptive: tag[1]}};
      for (const unit of ['day', 'week', 'month', 'year']) {
        context.document.currentScript.dataset[unit] = String(age?.[unit + 's'] ?? '');
      }
      context.window = context;
      vm.runInContext(ageScripts[0], context);
    } else {
      vm.runInContext(own, context);
    }
    const shown = [];
    for (let i = 0; i <= clicks; i++) {
      context.calcAge();
      assert.equal(new Set([boxes.currentAge, boxes.currentAge2, boxes.currentAge3, boxes.currentAge4].map(box => box.value)).size, 1);
      shown.push(boxes.currentAge.value);
    }
    return shown.sort();
  });
}

const ZONES = ['America/Toronto', 'America/Vancouver', 'America/St_Johns', 'UTC'];
const AGES = [
  // birth date, today, days, weeks, months, years
  ['31/12/2025', '2026-01-02T09:00', 2, 0, 0, 0],
  ['31/12/2023', '2026-03-01T09:00', 791, 113, 26, 2],
  ['1/2/2026', '2026-03-01T09:00', 28, 4, 1, 0],
  ['01/01/2026', '2026-01-01T09:00', 0, 0, 0, 0],
  ['25/12/2025', '2026-12-24T23:30', 364, 52, 11, 0],
  ['25/12/2025', '2026-12-25T00:30', 365, 52, 12, 1],
  // A child born on the 31st completes the month when the next one begins, if the month is shorter.
  ['31/1/2026', '2026-02-28T09:00', 28, 4, 0, 0],
  ['31/1/2026', '2026-03-01T09:00', 29, 4, 1, 0],
  ['31/1/2026', '2026-03-28T09:00', 56, 8, 1, 0],
  ['29/2/2024', '2025-02-28T09:00', 365, 52, 11, 0],
  ['29/2/2024', '2025-03-01T09:00', 366, 52, 12, 1],
  // Clocks went forward between the two dates: the last of these days has only 23 hours before midnight.
  ['1/3/2026', '2026-03-15T00:30', 14, 2, 0, 0],
];
for (const edition of ['2009', '2017', '2020']) {
  for (const zone of ZONES) {
    test(`Rourke ${edition} shows the completed age in ${zone}`, () => {
      const label = (count, unit) => count + ' ' + unit + (count === 1 && edition !== '2009' ? '' : 's');
      for (const [birth, now, days, weeks, months, years] of AGES) {
        assert.deepEqual(rourkeAges(edition, birth, zone, now),
          [label(days, 'day'), label(weeks, 'week'), label(months, 'month'), label(years, 'year')].sort(), `born ${birth}, on ${now}`);
      }
    });
  }

  test(`Rourke ${edition} shows no age for a birth date it cannot read`, () => {
    for (const birth of ['', '31/2/2026', 'unknown']) {
      assert.deepEqual(rourkeAges(edition, birth, 'America/Toronto', '2026-03-01T09:00', 0), ['N/A'], birth);
    }
  });
}

test('Rourke 2020 opens with days, then with months, and from two years with years', () => {
  const first = (birth, now) => rourkeAges('2020', birth, 'America/Toronto', now, 0)[0];
  assert.equal(first('31/1/2026', '2026-02-28T09:00'), '28 days');
  assert.equal(first('31/1/2026', '2026-03-01T09:00'), '1 month');
  assert.equal(first('31/1/2024', '2026-01-30T09:00'), '23 months');
  assert.equal(first('31/1/2024', '2026-01-31T09:00'), '2 years');
});
