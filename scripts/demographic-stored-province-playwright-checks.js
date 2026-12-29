#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Master Record: the mailing and residential province lists start on the province the record
 * holds, so a save made for any reason does not turn it into Ontario (issue #6986).
 *
 * User path: Schedule > Search > Master Record > Edit > Update Record.
 *
 * With iso3166.2.enabled (the default) the lists hold ISO codes (CA-BC). An OSCAR 19 database and
 * the CDS import hold bare codes (BC), and older records hold OT (other) or US. Before the fix
 * every value without a hyphen started the lists on CA-ON, and the save stored that.
 *
 * Asserted: a record holding BC / AB opens on CA-BC / CA-AB with Canada chosen beside them, and a
 * save with an unrelated change stores CA-BC / CA-AB; a record holding OT / US opens on those
 * values as their own options and the save stores them unchanged; a record holding CA-QC / CA-NS
 * opens and saves as it is. Ontario is never selected unless the record holds it.
 *
 * Requires: iso3166.2.enabled=true (the packaged default); SKIPs otherwise.
 * Fixtures: the owned FAKE- patient, whose provinces are set by SQL before each open; cleanup
 * removes the archive, extension and demographiccust rows the saves leave and asserts they are
 * gone. The owned-patient teardown does not remove demographiccust, which every save writes.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');

const TIMEOUT = 20000;

async function openEditForm(master) {
  await master.locator('#editBtn').click();
  await master.locator('#editDemographic').waitFor({ state: 'visible', timeout: TIMEOUT });
  await master.locator('#updateButton').waitFor({ state: 'visible', timeout: TIMEOUT });
}

async function updateRecord(master) {
  const save = master.locator('#updateButton input[type="submit"]').first();
  await ui.clickAndAwaitReload(master, save, { timeout: TIMEOUT, label: 'Update Record' });
  await master.waitForURL(/\/demographic\/DemographicEdit/, { timeout: TIMEOUT });
  await master.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
}

async function workflow(s) {
  const { sql, patient, master } = s;
  const q = h.sqlString;
  s.cleanup(() => {
    sql.execute(`DELETE FROM demographicExtArchive WHERE demographic_no=${patient};
      DELETE FROM demographicExt WHERE demographic_no=${patient};
      DELETE FROM demographicArchive WHERE demographic_no=${patient};
      DELETE FROM demographiccust WHERE demographic_no=${patient}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM demographicArchive WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM demographicExt WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM demographicExtArchive WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM demographiccust WHERE demographic_no=${patient})`) === '0',
    'The patient\'s archive, extension and demographiccust rows were not removed');
  });
  const stored = () => sql.value(`SELECT CONCAT(COALESCE(province,''),'|',COALESCE(residentialProvince,''))
    FROM demographic WHERE demographic_no=${patient}`);
  const lists = () => master.evaluate(() => ({
    province: document.getElementById('province').value,
    country: document.getElementById('country').value,
    residentialProvince: document.getElementById('residentialProvince').value,
    residentialCountry: document.getElementById('residentialCountry').value,
  }));
  let chart = 0;

  /** Opens the edit form on a record holding these provinces and waits for both lists to settle. */
  async function openHolding(mailing, residential, shownMailing, shownResidential) {
    sql.execute(`UPDATE demographic SET province=${q(mailing)}, residentialProvince=${q(residential)}
      WHERE demographic_no=${patient}`);
    await master.reload({ waitUntil: 'load' });
    if (!await master.locator('#country').count()) {
      throw new h.SkipCheck('Enable iso3166.2.enabled=true for the country and province lists');
    }
    await openEditForm(master);
    // The lists are filled by a request per country; wait for the value each must end on.
    await master.waitForFunction(([a, b]) => document.getElementById('province').value === a
      && document.getElementById('residentialProvince').value === b, [shownMailing, shownResidential],
    { timeout: TIMEOUT }).catch(() => {});
    return lists();
  }

  /** Saves with an unrelated change and returns what the record then holds. */
  async function saveUnrelatedChange() {
    const value = `PRV${++chart}`;
    await master.locator('input[name="chart_no"]').fill(value);
    await updateRecord(master);
    await expectValue(sql, `SELECT chart_no FROM demographic WHERE demographic_no=${patient}`, value,
      'The unrelated change was not stored, so the save did not happen');
    return stored();
  }

  await s.step('a record holding bare Canadian codes opens on their ISO options and the save keeps the provinces', async () => {
    const shown = await openHolding('BC', 'AB', 'CA-BC', 'CA-AB');
    h.assert(shown.province === 'CA-BC' && shown.country === 'CA',
      `A record holding BC opened on ${shown.country || 'no country'} / ${shown.province || 'no province'}`);
    h.assert(shown.residentialProvince === 'CA-AB' && shown.residentialCountry === 'CA',
      `A record residing in AB opened on ${shown.residentialCountry || 'no country'} / ${shown.residentialProvince || 'no province'}`);
    const after = await saveUnrelatedChange();
    h.assert(after === 'CA-BC|CA-AB', `The save stored ${after} for a record that held BC and AB`);
  });

  await s.step('a record holding a value no list has opens on that value and the save stores it unchanged', async () => {
    const shown = await openHolding('OT', 'US', 'OT', 'US');
    h.assert(shown.province === 'OT' && shown.residentialProvince === 'US',
      `A record holding OT and US opened on ${shown.province || 'nothing'} and ${shown.residentialProvince || 'nothing'}`);
    const after = await saveUnrelatedChange();
    h.assert(after === 'OT|US', `The save stored ${after} for a record that held OT and US`);
  });

  await s.step('a record holding ISO codes opens and saves as it is', async () => {
    const shown = await openHolding('CA-QC', 'CA-NS', 'CA-QC', 'CA-NS');
    h.assert(shown.province === 'CA-QC' && shown.country === 'CA'
      && shown.residentialProvince === 'CA-NS' && shown.residentialCountry === 'CA',
    `A record holding CA-QC and CA-NS opened on ${JSON.stringify(shown)}`);
    const after = await saveUnrelatedChange();
    h.assert(after === 'CA-QC|CA-NS', `The save stored ${after} for a record that held CA-QC and CA-NS`);
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('demographic-stored-province', workflow, { openPatient: true });
