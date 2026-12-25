/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * The head circumference chart of the original Rourke form (WEB-INF/jsp/form/graphHeadCirc.jsp).
 *
 * The page's own graphing functions run here with the values the server would write into it.
 *
 * Run with:
 *   node --test scripts/rourke-growth-chart.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const PAGE = fs.readFileSync(
  path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'form', 'graphHeadCirc.jsp'), 'utf8');

/** The points the page draws. `ages` maps a visit (birthDate, date1w) to the age the server writes for it. */
function headCircumferencePoints(ages, values) {
  const script = PAGE.match(/<script language="JavaScript" type="text\/javascript">\s*<!--([\s\S]*?)\/\/-->/i)[1]
    .replace(/<%=age\(props\.getProperty\("birthDate"\),props\.getProperty\("(\w+)"\)\)%>/g,
      (expression, visit) => ages[visit] ?? '-1.0')
    .replace(/<%=SafeEncode\.forJavaScript\(props\.getProperty\("(\w+)", ?""\)\)%>/g, (expression, name) => values[name] ?? '')
    .replace(/<%=\w+%>/g, 'mark.gif');
  assert.doesNotMatch(script, /<%/, 'the page writes a value this test does not model');
  const context = { document: { chart: { width: 1000, height: 1000 }, anchors: [{ innerHTML: '' }] } };
  vm.createContext(context);
  vm.runInContext(script, context);
  const points = [];
  context.fHeadCirc = (month, value) => points.push([month, value]);
  context.graphChart();
  return points;
}

test('shouldDrawTheBirthHeadCircumference_atAgeZero', () => {
  const points = headCircumferencePoints(
    { birthDate: '0.0', date1w: '0.22997946611909651' }, { headCirc: '34.5', hc1w: '36.1' });

  assert.deepEqual(points, [[0, '34.5'], [0.22997946611909651, '36.1']]);
});

test('shouldLeaveOutAPoint_whenItsDateOrValueIsMissing', () => {
  assert.deepEqual(headCircumferencePoints({ birthDate: '-1.0' }, { headCirc: '34.5', hc1w: '36.1' }), []);
  assert.deepEqual(headCircumferencePoints({ birthDate: '0.0', date1w: '0.22' }, {}), []);
});
