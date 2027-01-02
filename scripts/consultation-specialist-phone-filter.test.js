/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const test = require('node:test');

const specialistsJs = fs.readFileSync(path.join(__dirname,
  '../src/main/webapp/js/encounter/carlosConsultationFormSpecialists.js'), 'utf8');
const start = specialistsJs.indexOf('function initSpecialistAutocomplete');
const source = specialistsJs.slice(specialistsJs.indexOf('function (request, response)', start),
  specialistsJs.indexOf(',\n            select:', start));
const search = vm.runInNewContext('(' + source + ')', {
  allSpecialistsData: [
    {phone: '604-555-0123', fax: '604-555-0124', name: 'Example', serviceIds: [1]},
    {phone: '604-555-0123', fax: '604-555-0124', name: 'Example', serviceIds: [2]}
  ],
  jQuery: () => ({ val: () => '1' })
});

for (const term of ['6045550123', '(604) 555-0123', '+16045550124', 'example', '---']) {
  test('specialist filter retains service restriction for ' + term, () => {
    let results;
    search({term}, matches => { results = matches; });
    assert.equal(results.length, term === '---' ? 0 : 1);
    if (results.length) assert.equal(results[0].serviceIds[0], 1);
  });
}
