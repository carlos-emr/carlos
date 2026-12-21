/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const { providerPropertyRows } = require('./lib/echart-display-preferences');

test('preference cleanup preserves SQL NULL, empty strings and saved ChartSpace choices separately', () => {
  const rows = [
    ['10', 'provider_for_tickler_warning', 'NULL', '1'],
    ['11', 'chartspace_layout', '', '0'],
    ['12', 'echart_open_chartspace', '74727565', '0'],
  ];
  let restored;
  providerPropertyRows({ rows: () => rows, execute(sql) { restored = sql; } }, '123').restore();
  assert.match(restored, /10, 'provider_for_tickler_warning',\s+NULL, '123'/);
  assert.match(restored, /11, 'chartspace_layout',\s+UNHEX\(''\), '123'/);
  assert.match(restored, /12, 'echart_open_chartspace',\s+UNHEX\('74727565'\), '123'/);
});

test('invalid non-null preference data prevents cleanup from executing any statements', () => {
  const sql = {
    rows: () => [['10', 'chartspace_layout', 'NULL', '0']],
    execute() { assert.fail('unexpected cleanup'); },
  };
  assert.throws(() => providerPropertyRows(sql, '123').restore(), /Invalid property snapshot row/);
});
