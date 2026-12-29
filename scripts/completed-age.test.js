/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/** The ages in the measurement dialog: completed days, weeks, months and years between two calendar dates. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '../src/main/webapp');
const SCRIPT = fs.readFileSync(path.join(WEBAPP, 'share/javascript/forms/completed-age.js'), 'utf8');

/** The age as a browser in this time zone tells it. The second date is a moment ("2026-03-01T08:00") or a day. */
function age(birth, on, zone = 'America/Toronto') {
  const previous = process.env.TZ;
  process.env.TZ = zone;
  try {
    const context = vm.createContext({ Date });
    vm.runInContext(SCRIPT, context);
    const told = context.completedAge(birth, on.includes('T') ? new Date(on) : on);
    return told && [told.days, told.weeks, told.months, told.years];
  } finally {
    if (previous === undefined) delete process.env.TZ; else process.env.TZ = previous;
  }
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
for (const zone of ZONES) {
  test(`tells the completed age in ${zone}`, () => {
    for (const [birth, now, ...expected] of AGES) {
      assert.deepEqual(age(birth, now, zone), expected, `born ${birth}, on ${now}`);
      assert.deepEqual(age(birth, now.slice(0, 10), zone), expected, `born ${birth}, on the day of ${now}`);
    }
  });
}

test('tells no age for a day it cannot read', () => {
  for (const unknown of ['', '31/2/2026', 'unknown']) {
    assert.equal(age(unknown, '2026-03-01'), null, unknown);
    assert.equal(age('1/2/2026', unknown), null, unknown);
  }
});

test('the measurement dialog takes its ages from this script', () => {
  const dialog = fs.readFileSync(path.join(WEBAPP, 'WEB-INF/jsp/form/demographicMeasurementModal.jsp'), 'utf8');
  assert.match(dialog, /share\/javascript\/forms\/completed-age\.js/);
  assert.match(dialog, /completedAge\(demographicDobString, obsDate\)/);
});
