/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const test = require('node:test');

const jsp = fs.readFileSync(path.resolve(__dirname, '../src/main/webapp/WEB-INF/jsp/form/formchf.jsp'), 'utf8');
const check = jsp.match(/(^[ \t]*)function checkIt\(obj, pattern, message\) \{[\s\S]*?^\1\}/m);
const normalize = jsp.match(/(^[ \t]*)function normalizeChfSex\(raw\) \{[\s\S]*?^\1\}/m);
const estimate = jsp.match(/(^[ \t]*)function geteGFR\(cr\) \{[\s\S]*?^\1\}/m);
assert.ok(check && normalize && estimate, 'expected inline validation, sex normalization, and eGFR functions');

function change(visit, sex, creatinine, birthDate = '1966/01/02') {
  const input = [...jsp.matchAll(/<input[^<>]*name="creat([1-3])"[\s\S]*?\/>/g)]
    .find(match => match[1] === String(visit));
  assert.ok(input, 'expected creatinine control for visit ' + visit);
  const onchange = input[0].match(/onchange="([^"]+)"/);
  assert.ok(onchange, 'missing creatinine change handler');
  const form = { sex: {value: sex}, birthDate: {value: birthDate} };
  const results = [{value: '01'}, {value: '02'}, {value: '03'}];
  const context = {
    Date: class { getFullYear() { return 2026; } },
    field: {value: creatinine, focus() {}},
    document: {forms: [form]}, alert() {},
    eGFR1: results[0], eGFR2: results[1], eGFR3: results[2],
  };
  vm.runInNewContext([check[0], normalize[0], estimate[0], '(function () {', onchange[1], '}).call(field)'].join('\n'), context);
  assert.equal(form.sex.value, sex, 'the submitted sex must remain unchanged');
  return results.map(result => String(result.value));
}

test('the three live creatinine handlers use the matching sex coefficient without changing another visit', () => {
  // Legacy MDRD, age 60 by calendar year and serum creatinine 150 micromol/L.
  assert.deepEqual(change(1, 'M', '150'), ['44', '02', '03']);
  assert.deepEqual(change(2, 'F', '150'), ['01', '33', '03']);
  assert.deepEqual(change(3, 'm', '150'), ['01', '02', '44']);
});

test('the existing upper bound of 90 and age eligibility are unchanged', () => {
  assert.equal(change(1, 'M', '50')[0], '90');
  assert.equal(change(1, 'F', '50')[0], '90');
  for (const dob of ['2010/02/03', '1935/01/01', 'unknown']) {
    assert.equal(change(1, 'M', '150', dob)[0], '');
  }
});

test('missing inputs, an unsupported sex or zero do not generate a clinical estimate', () => {
  for (const sex of ['', 'U', 'X']) assert.equal(change(2, sex, '150')[1], '');
  for (const cr of ['', '00', '000']) assert.equal(change(3, 'F', cr)[2], '');
  assert.equal(change(2, 'M', 'not-a-number')[1], '02', 'invalid syntax leaves the existing value intact');
});

test('all creatinine inputs display the units used by the 88.4 conversion', () => {
  const labels = jsp.match(/SafeEncode\.forHtmlAttribute\(props\.getProperty\("creat[1-3]", ""\)\) %>"\/> &micro;mol\/L/g);
  assert.equal(labels?.length, 3);
});
