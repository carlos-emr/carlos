// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// Optional diagnostic after measure.js. Read the visible validation copy
// independently of the save outcome. Excluded from the 500-case ledger.
'use strict';
const { run, assert, owned, check } = require('./local');
const { cases } = require('./measure');
function plan({ sql }) {
  const tasks = cases().filter((t) => t.key.endsWith('-early'));
  owned(
    sql,
    tasks.map((t) => t.id)
  );
  return tasks;
}
async function visit({ p, base, sql }, t) {
  const {
    id,
    sheet,
    fields: [row],
  } = t;
  const counts = () =>
    sql.rows(
      'SELECT (SELECT COUNT(*) FROM measurements WHERE demographicNo=?),(SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=?)',
      [id, id]
    )[0];
  assert.deepEqual(counts(), ['2', '1']);
  await p.goto(
    base + '/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=' + id + '&template=' + sheet
  );
  const [entry] = await Promise.all([
    p.waitForEvent('popup'),
    p.getByText('Add All', { exact: true }).first().click(),
  ]);
  try {
    await entry.locator('#measurementForm').waitFor();
    const types = await entry.locator('[name^="inputType-"]').evaluateAll((nodes) => nodes.map((x) => x.value));
    const pos = types.indexOf(row.type);
    assert.ok(pos >= 0);
    await entry.locator('[name="inputValue-' + pos + '"]').fill(row.value);
    await entry.locator('[name="comments-' + pos + '"]').fill(row.comment);
    await entry.locator('#saveMeasurement').click();
    const message = await entry.locator('#errorList li').first().innerText();
    assert.match(message, /255/);
    assert.deepEqual(counts(), ['2', '1']);
    check(
      { key: 'copy-' + t.sheet },
      'visible length warning',
      [message.replace(/<\/?li>/g, '')],
      [message],
      row.type
    );
  } finally {
    await entry.close();
  }
}
if (require.main === module) run({ plan, visit });
