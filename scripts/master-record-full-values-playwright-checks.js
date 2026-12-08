#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';
/*
 * Master Record full-value preservation on read view, edit form, and unchanged Save (#6237, #6271, #6272).
 *
 * Legacy demographic values containing quotes and ampersands (in `phone`, `phone2`, `postal`, `hin`,
 * `address`, `city`, and `demographicExt` fields like `cytolNum` and `demo_cell`) must render whole
 * in both the Master Record read view and the edit form, and survive an unchanged Save byte-for-byte
 * without attribute truncation or double-encoding.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');

async function workflow(s) {
  const { sql, marker, patient, provider } = s;

  s.cleanup(() => {
    sql.execute('DELETE FROM demographicExtArchive WHERE demographic_no=?', [Number(patient)]);
    sql.execute('DELETE FROM demographiccust WHERE demographic_no=?', [Number(patient)]);
    h.assert(sql.value(
      'SELECT (SELECT COUNT(*) FROM demographicExtArchive WHERE demographic_no=?)'
      + '+(SELECT COUNT(*) FROM demographiccust WHERE demographic_no=?)',
      [Number(patient), Number(patient)],
    ) === '0', 'Owned demographicExtArchive or demographiccust rows remain');
  });

  // Values sized within MariaDB column widths (postal varchar(9), hin varchar(20), phone varchar(20))
  // and carrying HTML attribute-breaking double-quotes & ampersands, while staying WAF-benign.
  const stored = {
    phone: '416"555&0101',
    phone2: '905"555&0202',
    postal: 'M5V"1&2',
    hin: '1234"56&78',
    address: `100 "Main" & King ${marker.slice(-6)}`,
    city: 'St "John" & Bay',
    cytolNum: 'CYT"88&9',
    demoCell: '647"555&0303',
  };

  // Use hc_type='OT' so client-side ON 10-digit Mod10 HIN validation allows testing
  // quote/ampersand preservation on legacy non-ON HIN values as well.
  sql.execute(
    "UPDATE demographic SET hc_type='OT',phone=?,phone2=?,postal=?,hin=?,address=?,city=? WHERE demographic_no=? AND last_name=?",
    [stored.phone, stored.phone2, stored.postal, stored.hin, stored.address, stored.city, Number(patient), marker],
  );
  for (const [key, val] of [['cytolNum', stored.cytolNum], ['demo_cell', stored.demoCell]]) {
    sql.execute(
      'INSERT INTO demographicExt (demographic_no,provider_no,key_val,value,date_time,hidden) VALUES (?,?,?,?,NOW(),0)',
      [Number(patient), provider, key, val],
    );
  }

  await s.step('Master Record read view displays full legacy phone, postal, HIN, and address values', async () => {
    await s.master.reload({ waitUntil: 'domcontentloaded' });
    await h.assertNotErrorPage(s.master, 'Master Record read view reload');
    const viewText = await s.master.locator('body').innerText();
    for (const [field, expected] of [
      ['phone', stored.phone],
      ['phone2', stored.phone2],
      ['postal', stored.postal],
      ['hin', stored.hin],
      ['address', stored.address],
      ['city', stored.city],
      ['cytolNum', stored.cytolNum],
      ['demo_cell', stored.demoCell],
    ]) {
      h.assert(viewText.includes(expected),
        `Master Record read view truncated or dropped ${field} (expected "${expected}")`);
    }
  });

  await s.step('Master Record edit form populates every stored field whole without quote truncation', async () => {
    const editBtn = s.master.locator('#editBtn').first();
    await editBtn.waitFor({ state: 'visible' });
    await editBtn.click();
    await s.master.locator('input[name="postal"]').waitFor({ state: 'visible' });

    for (const [selector, expected, label] of [
      ['input[name="phone"]', stored.phone, 'phone'],
      ['input[name="phone2"]', stored.phone2, 'phone2'],
      ['input[name="postal"]', stored.postal, 'postal'],
      ['input[name="hin"]', stored.hin, 'hin'],
      ['input[name="address"]', stored.address, 'address'],
      ['input[name="city"]', stored.city, 'city'],
      ['input[name="cytolNum"]', stored.cytolNum, 'cytolNum'],
      ['input[name="demo_cell"]', stored.demoCell, 'demo_cell'],
    ]) {
      const locator = s.master.locator(selector);
      h.assert(await locator.count() > 0, `Master Record edit form is missing expected input ${label}`);
      const actual = await locator.first().inputValue();
      h.assert(actual === expected,
        `Master Record edit form ${label} expected "${expected}", got "${actual}"`);
    }
  });

  await s.step('saving the Master Record unchanged preserves every stored value byte-for-byte', async () => {
    const updateBtn = s.master.locator('#updateButton input[type="submit"]').first();
    await updateBtn.waitFor({ state: 'visible' });
    await ui.clickAndAwaitReload(s.master, updateBtn, { label: 'save unchanged Master Record', timeout: 20000 });
    await h.assertNotErrorPage(s.master, 'Master Record after unchanged save');

    const [row] = sql.rows(
      'SELECT phone,phone2,postal,hin,address,city FROM demographic WHERE demographic_no=? AND last_name=?',
      [Number(patient), marker],
    );
    h.assert(row, 'Owned patient row disappeared after save');
    const [phone, phone2, postal, hin, address, city] = row;
    h.assert(phone === stored.phone, `Saved phone changed: "${phone}" !== "${stored.phone}"`);
    h.assert(phone2 === stored.phone2, `Saved phone2 changed: "${phone2}" !== "${stored.phone2}"`);
    h.assert(postal === stored.postal, `Saved postal changed: "${postal}" !== "${stored.postal}"`);
    h.assert(hin === stored.hin, `Saved hin changed: "${hin}" !== "${stored.hin}"`);
    h.assert(address === stored.address, `Saved address changed: "${address}" !== "${stored.address}"`);
    h.assert(city === stored.city, `Saved city changed: "${city}" !== "${stored.city}"`);

    for (const [key, expected] of [['cytolNum', stored.cytolNum], ['demo_cell', stored.demoCell]]) {
      const actual = sql.value(
        'SELECT value FROM demographicExt WHERE demographic_no=? AND key_val=? ORDER BY id DESC LIMIT 1',
        [Number(patient), key],
      );
      h.assert(actual === expected, `Saved demographicExt ${key} changed: "${actual}" !== "${expected}"`);
    }
  });
}

if (require.main === module) {
  runWorkflow('master-record-full-values', workflow, { openPatient: true, openMaster: true });
}
module.exports = { workflow };
