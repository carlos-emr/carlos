#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Master Record: a patient whose MRP, nurse, midwife, resident and "enrolled to" provider are no
 * longer active keeps them through a save (issue #7003).
 *
 * User path: Schedule > Search > Master Record > Edit > Update Record.
 *
 * The care-team lists offer active providers of one role. Before the fix a patient assigned to a
 * provider who had since been made inactive showed the blank option in each list, and the next save
 * of the form, made for any reason, cleared the assignment without telling anyone.
 *
 * Asserted: each list shows the assigned inactive provider selected and marked "(Inactive)"; saving
 * the form with an unrelated change keeps all five assignments in the database; choosing "rostered"
 * and accepting the "set Enrolled To to the MRP?" question selects the inactive MRP in Enrolled To
 * (that list did not offer them), and that save stores it.
 *
 * Fixtures: the owned FAKE- patient; two throwaway inactive provider records (a doctor and a nurse,
 * last name = the run marker) assigned by SQL; cleanup removes the provider rows, the patient's
 * extension and archive rows, and asserts they are gone.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { randomInt } = require('node:crypto');

const TIMEOUT = 20000;

function unusedProviderNo(sql, taken) {
  for (let attempt = 0; attempt < 50; attempt++) {
    const candidate = String(randomInt(700000, 999000));
    if (taken.includes(candidate)) continue;
    const quoted = h.sqlString(candidate);
    const used = sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=${quoted})
      + (SELECT COUNT(*) FROM demographic WHERE provider_no=${quoted} OR roster_enrolled_to=${quoted})
      + (SELECT COUNT(*) FROM demographiccust WHERE ${quoted} IN (cust1,cust2,cust4))`);
    if (used === '0') return candidate;
  }
  throw new Error('No unused provider number was found in the fixture range');
}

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

/** The value and visible text of a select's chosen option. */
const chosen = (page, selector) => page.locator(selector).evaluate(select => {
  const option = select.options[select.selectedIndex];
  return { value: select.value, text: option ? option.textContent.replace(/\s+/g, ' ').trim() : '' };
});

async function workflow(s) {
  const { sql, patient, marker, master, provider } = s;
  const q = h.sqlString;
  const doctor = unusedProviderNo(sql, []);
  const nurse = unusedProviderNo(sql, [doctor]);
  const both = [doctor, nurse].map(q).join(',');
  s.cleanup(() => {
    sql.execute(`DELETE FROM demographiccust WHERE demographic_no=${patient};
      DELETE FROM demographicExtArchive WHERE demographic_no=${patient};
      DELETE FROM demographicExt WHERE demographic_no=${patient};
      DELETE FROM demographicArchive WHERE demographic_no=${patient};
      DELETE FROM provider WHERE provider_no IN (${both}) AND last_name=${q(marker)}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no IN (${both}))
      + (SELECT COUNT(*) FROM demographiccust WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM demographicExt WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM demographicExtArchive WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM demographicArchive WHERE demographic_no=${patient})`) === '0',
    'The throwaway providers or the patient\'s care-team, extension and archive rows were not removed');
  });
  // status '0': the providers exist and are named, but no list offers them for a new assignment.
  for (const [number, first, type] of [[doctor, 'Retired', 'doctor'], [nurse, 'Former', 'nurse']]) {
    sql.execute(`INSERT INTO provider (provider_no,last_name,first_name,provider_type,specialty,sex,status,lastUpdateUser,lastUpdateDate)
      VALUES (${q(number)},${q(marker)},${q(first)},${q(type)},'GP','F','0',${q(provider)},NOW())`);
  }
  sql.execute(`UPDATE demographic SET provider_no=${q(doctor)}, roster_enrolled_to=${q(doctor)} WHERE demographic_no=${patient}`);
  // demographiccust holds the rest of the care team: cust1 nurse, cust2 resident, cust4 midwife.
  sql.execute(`INSERT INTO demographiccust (demographic_no,cust1,cust2,cust3,cust4,content)
    VALUES (${patient},${q(nurse)},${q(doctor)},'',${q(nurse)},'')`);
  const careTeam = () => sql.value(`SELECT CONCAT_WS('|', d.provider_no, COALESCE(d.roster_enrolled_to,''),
      COALESCE(c.cust1,''), COALESCE(c.cust4,''), COALESCE(c.cust2,''))
    FROM demographic d LEFT JOIN demographiccust c ON c.demographic_no=d.demographic_no
    WHERE d.demographic_no=${patient}`);
  const assigned = `${doctor}|${doctor}|${nurse}|${nurse}|${doctor}`;
  h.assert(careTeam() === assigned, 'The care-team fixture was not stored as intended');

  const lists = [
    ['#mrp', doctor, 'MRP'],
    ['select[name="nurse"]', nurse, 'nurse'],
    ['select[name="midwife"]', nurse, 'midwife'],
    ['select[name="resident"]', doctor, 'resident'],
    ['#enrolledTo', doctor, 'enrolled to'],
  ];

  await s.step('each care-team list shows the assigned inactive provider selected and marked inactive', async () => {
    await master.reload({ waitUntil: 'load' });
    await openEditForm(master);
    for (const [selector, number, label] of lists) {
      const shown = await chosen(master, selector);
      h.assert(shown.value === number, `The ${label} list does not show the provider the patient is assigned to`);
      h.assert(shown.text.startsWith(`${marker},`) && /\(Inactive\)$/.test(shown.text),
        `The ${label} list does not name the assigned provider as inactive: ${shown.text}`);
      // The provider is kept for this patient only: it appears once, as the assigned option.
      h.assert(await master.locator(`${selector} option[value="${number}"]`).count() === 1,
        `The ${label} list offers the inactive provider more than once`);
    }
  });

  await s.step('saving the form with an unrelated change keeps all five assignments', async () => {
    await master.locator('input[name="chart_no"]').fill(`${marker.slice(-8)}`);
    await updateRecord(master);
    await expectValue(sql, `SELECT chart_no FROM demographic WHERE demographic_no=${patient}`, marker.slice(-8),
      'The unrelated change was not stored, so the save did not happen');
    h.assert(careTeam() === assigned, `A save cleared or changed the care team: ${careTeam()}`);
  });

  await s.step('rostering the patient offers the inactive MRP in Enrolled To, and the save stores it', async () => {
    // Enrolled To is empty and its list no longer carries the MRP: the list is built from the
    // stored value, so only the script can offer the MRP there.
    sql.execute(`UPDATE demographic SET roster_enrolled_to=NULL WHERE demographic_no=${patient}`);
    await master.reload({ waitUntil: 'load' });
    await openEditForm(master);
    h.assert((await chosen(master, '#enrolledTo')).value === '', 'Enrolled To is not empty before the patient is rostered');
    h.assert(await master.locator(`#enrolledTo option[value="${doctor}"]`).count() === 0,
      'Enrolled To already offers the inactive MRP, so this step would prove nothing');
    const dialogs = await h.withExpectedDialogs(master, async () => {
      await master.locator('#roster_status').selectOption('RO');
    });
    h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm'
      && /Would you like to set the 'Enrolled To' to the MRP\?/.test(dialogs[0].text),
    `Rostering did not ask once whether to set Enrolled To to the MRP: ${JSON.stringify(dialogs)}`);
    const enrolled = await chosen(master, '#enrolledTo');
    const mrp = await chosen(master, '#mrp');
    h.assert(enrolled.value === doctor, 'Accepting the question did not select the MRP in Enrolled To');
    h.assert(enrolled.text === mrp.text, `Enrolled To names the provider differently from the MRP list: ${enrolled.text}`);
    const today = new Date();
    await master.locator('input[name="roster_date_year"]').fill(String(today.getFullYear()));
    await master.locator('input[name="roster_date_month"]').fill(String(today.getMonth() + 1).padStart(2, '0'));
    await master.locator('input[name="roster_date_day"]').fill(String(today.getDate()).padStart(2, '0'));
    await updateRecord(master);
    await expectValue(sql, `SELECT CONCAT(roster_status,'|',COALESCE(roster_enrolled_to,'')) FROM demographic WHERE demographic_no=${patient}`,
      `RO|${doctor}`, 'The rostered patient was not stored as enrolled to the inactive MRP');
    h.assert(careTeam() === assigned, `The rostering save changed the care team: ${careTeam()}`);
  });

  await s.step('a phone correction preserves an existing roster with no enrolling physician (#7507)', async () => {
    const rosterDate = sql.value(`SELECT DATE(roster_date) FROM demographic WHERE demographic_no=${patient}`);
    sql.execute(`UPDATE demographic SET roster_enrolled_to=NULL, phone='' WHERE demographic_no=${patient}`);
    await master.reload({ waitUntil: 'load' });
    await openEditForm(master);
    h.assert(await master.locator('#roster_status').inputValue() === 'RO'
      && await master.locator('#enrolledTo').inputValue() === '', 'Expected a rostered patient with no physician');
    await master.locator('#phone').fill('613-555-0142');
    await updateRecord(master);
    await expectValue(sql, `SELECT CONCAT(phone,'|',roster_status,'|',DATE(roster_date),'|',COALESCE(roster_enrolled_to,''))
      FROM demographic WHERE demographic_no=${patient}`, `+16135550142|RO|${rosterDate}|`,
      'The phone correction must save without changing the enrolment');
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('demographic-inactive-care-team', workflow, { openPatient: true });
