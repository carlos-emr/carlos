/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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

function change(visit, sex, creatinine, {birthDate = '1966/01/02', chartSex = sex, confirmResult = false} = {}) {
  const input = [...jsp.matchAll(/<input[^<>]*name="creat([1-3])"[\s\S]*?\/>/g)]
    .find(match => match[1] === String(visit));
  assert.ok(input, 'expected creatinine control for visit ' + visit);
  const onchange = input[0].match(/onchange="([^"]+)"/);
  assert.ok(onchange, 'missing creatinine change handler');
  const form = {
    sex: {value: sex},
    birthDate: {value: birthDate},
    getAttribute(name) {
      return name === 'data-chart-sex' ? chartSex : null;
    },
  };
  const results = [{value: '01'}, {value: '02'}, {value: '03'}];
  const prompts = [];
  const context = {
    Date: class { getFullYear() { return 2026; } },
    field: {value: creatinine, focus() {}},
    document: {forms: [form]},
    alert() {},
    confirm(message) {
      prompts.push(message);
      return confirmResult;
    },
    eGFR1: results[0], eGFR2: results[1], eGFR3: results[2],
  };
  vm.runInNewContext([check[0], normalize[0], estimate[0], '(function () {', onchange[1], '}).call(field)'].join('\n'), context);
  return {
    results: results.map(result => String(result.value)),
    finalSex: form.sex.value,
    prompts,
  };
}

test('the three live creatinine handlers use the matching sex coefficient without changing another visit', () => {
  // Legacy MDRD, age 60 by calendar year and serum creatinine 150 micromol/L.
  const male = change(1, 'M', '150');
  assert.deepEqual(male.results, ['44', '02', '03']);
  assert.equal(male.finalSex, 'M');
  assert.equal(male.prompts.length, 0);

  const female = change(2, 'F', '150');
  assert.deepEqual(female.results, ['01', '33', '03']);
  assert.equal(female.finalSex, 'F');
  assert.equal(female.prompts.length, 0);

  const lowercase = change(3, 'm', '150');
  assert.deepEqual(lowercase.results, ['01', '02', '44']);
  assert.equal(lowercase.finalSex, 'm');
  assert.equal(lowercase.prompts.length, 0);
});

test('reopened records with legacy-corrupted sex require clinician confirmation before recalculating eGFR', () => {
  const declined = change(2, 'F', '150', {chartSex: 'M', confirmResult: false});
  assert.equal(declined.prompts.length, 1);
  assert.match(declined.prompts[0], /does not match the patient's chart sex \(M\)/);
  assert.deepEqual(declined.results, ['01', '', '03'], 'declining withholds eGFR instead of computing the wrong female factor');
  assert.equal(declined.finalSex, 'F', 'declining does not mutate historical form sex');

  const confirmed = change(2, 'F', '150', {chartSex: 'M', confirmResult: true});
  assert.equal(confirmed.prompts.length, 1);
  assert.deepEqual(confirmed.results, ['01', '44', '03'], 'confirming calculates with the verified male chart sex');
  assert.equal(confirmed.finalSex, 'M', 'confirming updates the form sex for save');

  const missingConfirmed = change(3, '', '150', {chartSex: 'M', confirmResult: true});
  assert.equal(missingConfirmed.prompts.length, 1);
  assert.deepEqual(missingConfirmed.results, ['01', '02', '44']);
  assert.equal(missingConfirmed.finalSex, 'M');

  const missingDeclined = change(3, '', '150', {chartSex: 'M', confirmResult: false});
  assert.equal(missingDeclined.prompts.length, 1);
  assert.deepEqual(missingDeclined.results, ['01', '02', '']);
  assert.equal(missingDeclined.finalSex, '');

  const reverseConfirmed = change(1, 'M', '150', {chartSex: 'F', confirmResult: true});
  assert.equal(reverseConfirmed.prompts.length, 1);
  assert.deepEqual(reverseConfirmed.results, ['33', '02', '03']);
  assert.equal(reverseConfirmed.finalSex, 'F');

  const unrecognizedChart = change(2, 'F', '150', {chartSex: 'U', confirmResult: false});
  assert.equal(unrecognizedChart.prompts.length, 0);
  assert.deepEqual(unrecognizedChart.results, ['01', '33', '03']);
  assert.equal(unrecognizedChart.finalSex, 'F');
});

test('the existing upper bound of 90 and age eligibility are unchanged', () => {
  assert.equal(change(1, 'M', '50').results[0], '90');
  assert.equal(change(1, 'F', '50').results[0], '90');
  for (const birthDate of ['2010/02/03', '1935/01/01', 'unknown', '']) {
    assert.equal(change(1, 'M', '150', {birthDate}).results[0], '');
  }
});

test('missing inputs, an unsupported sex or zero do not generate a clinical estimate', () => {
  for (const sex of ['', 'U', 'X']) {
    assert.equal(change(2, sex, '150').results[1], '');
  }
  for (const cr of ['', '00', '000']) {
    assert.equal(change(3, 'F', cr).results[2], '');
  }
  assert.equal(change(2, 'M', 'not-a-number').results[1], '02', 'invalid syntax leaves the existing value intact');
});

test('all creatinine inputs display the units used by the 88.4 conversion', () => {
  const labels = jsp.match(/SafeEncode\.forHtmlAttribute\(props\.getProperty\("creat[1-3]", ""\)\) %>"\/> &micro;mol\/L/g);
  assert.equal(labels?.length, 3);
});
