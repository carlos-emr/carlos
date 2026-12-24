// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Opt-in only on the isolated Ontario demo described in the report.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const demo = require('./demo-session');

for (const [i, lang] of ['French', 'Norwegian', 'Bokmål, Norwegian', 'Cree', 'French (Canada)', 'NOB'].entries()) {
  test('Preserve ' + lang + ' during an unrelated chart number edit', async t => {
    const {sql, patient, visit} = demo();
    sql.execute('UPDATE demographic SET spoken_lang=? WHERE demographic_no=?', [lang, patient]);
    const page = await visit(t, '/demographic/DemographicEdit?demographic_no=' + patient);
    assert.ok((await page.locator('body').innerText()).includes(lang), 'Check stored language in read view');
    await page.locator('#editBtn').click();
    const field = page.locator('select[name=spoken_lang]');
    await field.waitFor();
    const selected = await field.inputValue();
    const number = 'QA7277-' + i;
    await page.locator('[name=chart_no]').fill(number);
    await Promise.all([page.waitForNavigation(), page.locator('#updateButton input[type=submit]').first().click()]);
    const [[chartNo, stored]] = sql.rows('SELECT chart_no,spoken_lang FROM demographic WHERE demographic_no=?', [patient]);
    assert.equal(chartNo, number, 'The unrelated edit must persist');
    assert.equal(stored, lang, 'Stored language changed. Edit initially selected ' + JSON.stringify(selected));
  });
}

test('Registration offers the Norwegian Bokmål spelling from the UTF-8 resource', async t => {
  const {marker, visit} = demo();
  const page = await visit(t, '/demographic/ViewSearch');
  await page.locator('input[name=keyword]').first().fill(marker + 'Extra');
  await page.locator('input[type=submit]').first().click();
  await page.locator('form[action$="/demographic/ViewDemographicAddARecordHtm"] button[type=submit]').first().click();
  const lang = page.locator('select[name=spoken_lang]');
  await lang.waitFor();
  assert.deepEqual(await lang.locator('option').filter({hasText: 'Bokm'}).allTextContents(), ['Bokmål, Norwegian']);
});
