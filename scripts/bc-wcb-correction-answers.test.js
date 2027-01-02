/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Source tests for the dependent answers of the WorkSafeBC correction page
 * (WEB-INF/jsp/billing/CA/BC/billingTeleplanCorrectionWCB.jsp).
 *
 * WorkSafeBC wants to know how long the worker has been a patient only of a regular physician, and
 * which rehabilitation program only when the worker is ready for one. The page asks for these two
 * answers in just those cases, so an older report without them can still be corrected.
 *
 * Run with:
 *   node --test scripts/bc-wcb-correction-answers.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const PAGE = path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'billing', 'CA', 'BC', 'billingTeleplanCorrectionWCB.jsp');
const SCRIPT = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'billing', 'CA', 'BC', 'billingTeleplanCorrectionWCB.js');
const SOURCE = fs.readFileSync(PAGE, 'utf8');
const SCRIPT_SOURCE = fs.readFileSync(SCRIPT, 'utf8');

/** Runs the page's own script over the four list boxes with these saved answers. */
function openPage(answers) {
  const start = SCRIPT_SOURCE.indexOf('function requireAnswerAfterYes(');
  const end = SCRIPT_SOURCE.indexOf('function initCalendar(', start);
  assert.ok(start > 0 && end > start, 'billingTeleplanCorrectionWCB.js no longer has requireAnswerAfterYes()');
  const boxes = {};
  for (const id of ['w_rphysician', 'w_duration', 'w_rehab', 'w_rehabtype']) {
    assert.ok(SOURCE.includes(`<select name="${id}" id="${id}"`), `the page has no list box ${id}`);
    const listeners = [];
    boxes[id] = {
      value: answers[id] || '',
      required: false,
      addEventListener(type, listener) {
        assert.equal(type, 'change');
        listeners.push(listener);
      },
      choose(value) {
        this.value = value;
        listeners.forEach((listener) => listener({ target: this }));
      },
    };
  }
  const setup = SCRIPT_SOURCE.slice(start, end)
    + "\nrequireAnswerAfterYes('w_rphysician', 'w_duration');\nrequireAnswerAfterYes('w_rehab', 'w_rehabtype');";
  vm.runInNewContext(setup, { document: { getElementById: (id) => boxes[id] } });
  return boxes;
}

const asked = (boxes) => [boxes.w_duration.required, boxes.w_rehabtype.required];

test('an older report without any answer can be saved as it is', () => {
  assert.deepEqual(asked(openPage({})), [false, false]);
  assert.deepEqual(asked(openPage({ w_rphysician: 'N', w_rehab: 'N' })), [false, false]);
});

test('a saved Yes asks for its own answer only', () => {
  assert.deepEqual(asked(openPage({ w_rphysician: 'Y' })), [true, false]);
  assert.deepEqual(asked(openPage({ w_rehab: 'Y' })), [false, true]);
});

test('the page asks, and stops asking, as the user changes the answer', () => {
  const boxes = openPage({ w_rphysician: 'Y', w_rehab: 'N' });

  boxes.w_rehab.choose('Y');
  boxes.w_rphysician.choose('');
  assert.deepEqual(asked(boxes), [false, true]);

  boxes.w_rehab.choose('N');
  assert.deepEqual(asked(boxes), [false, false]);
});
