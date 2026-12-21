/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

const {test} = require('node:test');
const assert = require('node:assert/strict');
const {singleChart, source, verifySaveReceipt} = require('./native-forms-pilot/single-chart.cjs');

test('manual receipt identifies the exact saved chart, revision and combined guide', () => {
  const receipt = {
    formId: 799990, patient: 555005, action: 'save',
    redirect: '/carlos/form/forwardname?form_link=formrourke2009complete.jsp&demographic_no=555005&formId=799990&saved=true'
  };
  verifySaveReceipt(receipt, 799990);
  for (const id of [source, '799990', 799991, null, 2147483648]) {
    assert.throws(() => verifySaveReceipt(receipt, id));
  }
  for (const change of [{formId: 799991}, {patient: 555006}, {action: 'exit'}, {unexpected: true},
      {redirect: undefined}, {redirect: receipt.redirect.replace('saved=true', 'saved=false')},
      {redirect: receipt.redirect.replace('555005', '555006')}, {redirect: receipt.redirect.replace('799990', '799991')}]) {
    assert.throws(() => verifySaveReceipt({...receipt, ...change}, 799990));
  }
});

test('guide aliases open only the imported history on the local combined guide origin', () => {
  const chart = singleChart(799990);
  const base = 'http://127.0.0.1:13657/carlos/form/';
  const combined = base + 'formrourke2009complete';
  const resolve = path => new URL('/carlos/form/' + path, combined).href;
  assert.equal(resolve(chart.location(0, false)), combined + chart.query(0, false));
  for (const guide of [1, 2, 3, 4]) {
    assert.equal(resolve(chart.location(source, true, guide)),
      base + 'formrourke2009p' + guide + '?demographic_no=555005&formId=734001&provNo=999998&view=1');
    assert.throws(() => chart.location(source, false, guide));
    assert.throws(() => chart.location(0, true, guide));
  }
  chart.confirmAppend(799990, [source, 799990]);
  assert.throws(() => chart.location(799990, true, 1));
  for (const panel of [-1, 5, 1.5, null, '1', 'formrourke2009p1']) {
    assert.throws(() => chart.location(source, true, panel));
  }
});

for (const first of [734002, 799990, 586675958]) {
  test('single-chart trial uses only confirmed saves from retained ID ' + first, () => {
    const chart = singleChart(first);
    const ids = [source];
    assert.throws(() => chart.query(first, true));
    assert.throws(() => chart.confirmAppend(first + 1, [source, first + 1]));
    for (const id of [first, first + 1, first + 2]) {
      assert.throws(() => chart.confirmAppend(id, [id]));
      ids.push(id);
      chart.confirmAppend(id, ids);
      assert.throws(() => chart.confirmAppend(id, [...ids, id]));
    }
    for (const id of [0, ...ids]) {
      for (const readOnly of [false, true]) {
        const allowed = readOnly ? ids : [0, source, first + 1, first + 2];
        if (allowed.includes(id)) {
          assert.equal(chart.location(id, readOnly), 'formrourke2009complete' + chart.query(id, readOnly));
          assert.equal(chart.query(id, readOnly),
              '?demographic_no=555005&formId=' + id + '&provNo=999998' + (readOnly ? '&view=1' : ''));
        } else {
          assert.throws(() => chart.query(id, readOnly));
        }
      }
    }
    assert.throws(() => chart.confirmAppend(first + 3, [...ids, first + 3]));
    for (const id of [first - 2, first + 3, undefined, -1, NaN, '0', String(first), '0&view=1']) {
      assert.throws(() => chart.query(id, true));
      assert.throws(() => chart.query(id, false));
    }
  });
}

test('single-chart trial rejects invalid or exhausted sequences and tracks allocated gaps', () => {
  for (const next of [source, 0, -1, NaN, '799990', null, 1.25, 2147483646, 2147483648]) {
    assert.throws(() => singleChart(next));
  }
  const chart = singleChart(799990);
  chart.confirmAppend(799990, [source, 799990]);
  chart.confirmAppend(799992, [source, 799990, 799992]);
  assert.throws(() => chart.query(799991, true));
  assert.throws(() => chart.confirmAppend(2147483648, [source, 799990, 799992, 2147483648]));
  assert.throws(() => chart.query(799992, 'false'));
  assert.equal(chart.query(799992, false), '?demographic_no=555005&formId=799992&provNo=999998');
});
