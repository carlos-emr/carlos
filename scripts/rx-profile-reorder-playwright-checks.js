#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The configured Rx module posts reorderDrug method=update to swap two drugs and refresh the profile.
// User path: Schedule ▸ Search ▸ Master Record ▸ Prescriptions ▸ the drug profile's arrows.
// The three drugs start in descending position order. Sorting hides the arrows until Current reloads the list.
// Down and Up swap the same two drugs. Check both sortable lists before and after the profile refresh.
// Fixtures: the owned FAKE- patient and three marker-named current custom drugs inserted for it with positions 1, 2
// and 3, and two Other Medications notes. Cleanup verifies that the drugs, notes and issue are removed.
const h = require('./lib/playwright-harness');
const { checkTableAssets } = require('./lib/results-table');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { masterRecordLink } = require('./lib/master-record-link');

const isPost = route => response => response.request().method() === 'POST' && h.pathOnly(response.url()).endsWith(route);
/** Waits for the response the predicate names; a timeout says which request never answered. */
const answered = (page, predicate, what) => page.waitForResponse(predicate, { timeout: 60000 })
  .catch(error => { throw new Error(`${what} never answered: ${error.message.split('\n')[0]}`); });

async function workflow(s) {
  const { sql, patient, provider, marker } = s;
  s.cleanup(() => {
    sql.execute('DELETE FROM drugs WHERE demographic_no=?', [patient]);
    h.assert(sql.value('SELECT COUNT(*) FROM drugs WHERE demographic_no=?', [patient]) === '0', 'Owned drugs remain');
  });
  // The other sortable Rx table gets its rows from Other Medications notes.
  s.cleanup(() => {
    sql.transaction([
      { query: 'DELETE FROM casemgmt_issue_notes WHERE note_id IN (SELECT note_id FROM casemgmt_note WHERE demographic_no=?)',
        parameters: [patient] },
      { query: 'DELETE FROM casemgmt_note WHERE demographic_no=?', parameters: [patient] },
      { query: 'DELETE FROM casemgmt_issue WHERE demographic_no=?', parameters: [patient] },
    ]);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM casemgmt_issue WHERE demographic_no=?)
      + (SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=?)`, [patient, patient]) === '0', 'Owned medication notes remain');
  });
  const issue = sql.value("SELECT issue_id FROM issue WHERE code='OMeds' LIMIT 1");
  const program = sql.value("SELECT id FROM program WHERE name='OSCAR' ORDER BY id LIMIT 1");
  h.assert(issue && program, 'Missing Other Medications issue or OSCAR program');
  const chartIssue = h.insertId(sql, `INSERT INTO casemgmt_issue (demographic_no,issue_id,program_id,type,update_date)
    VALUES (?,?,?,'doctor',NOW())`, 'Other Medications issue', [patient, issue, program]);
  for (const suffix of ['Y', 'X']) {
    const note = h.insertId(sql, `INSERT INTO casemgmt_note
      (update_date,observation_date,demographic_no,provider_no,note,signed,program_no,history,uuid,locked,archived)
      VALUES (NOW(),NOW(),?,?,?,1,?,'',UUID(),0,0)`, 'Other Medications note', [patient, provider, marker + suffix, program]);
    sql.execute('INSERT INTO casemgmt_issue_notes (id,note_id) VALUES (?,?)', [chartIssue, note]);
  }

  // low, middle, high: positions 1, 2 and 3.
  const [low, middle, high] = ['A', 'B', 'C'].map((suffix, index) => {
    const name = `${marker}-${suffix}`;
    return h.insertId(sql, `INSERT INTO drugs(provider_no,demographic_no,rx_date,end_date,written_date,
      BN,GCN_SEQNO,customName,takemin,takemax,freqcode,duration,durunit,quantity,\`repeat\`,
      special,archived,archived_reason,position,dispenseInternal,create_date,lastUpdateDate,long_term)
      VALUES(?,?,CURDATE(),DATE_ADD(CURDATE(),INTERVAL 30 DAY),CURDATE(),
      ?,0,?,1,1,'OD','30','D','30',0,?,0,'',?,0,NOW(),NOW(),0)`, `drug ${suffix}`,
      [provider, patient, name, name, `${name} one tablet daily`, index + 1]);
  });
  const positions = () => JSON.stringify(sql.rows('SELECT drugid, position FROM drugs WHERE demographic_no=? ORDER BY drugid', [patient]));
  const expected = (lowAt, middleAt, highAt) => JSON.stringify([[low, String(lowAt)], [middle, String(middleAt)], [high, String(highAt)]]);

  // The Master Record's Prescriptions link, by the URL it opens (an onclick on older pages, a .patient-nav href since #4468).
  const entry = masterRecordLink(s.master, '/rx/choosePatient').or(masterRecordLink(s.master, '/carlosrx/prescribe'));
  const rx = await s.popup(s.master, entry.first(), 'rx-module');
  h.assert(new URL(rx.url()).searchParams.get('demographicNo') === patient, 'The Rx module opened for another patient');
  const carlosRx = new URL(rx.url()).pathname.includes('/carlosrx/');
  await rx.locator('#searchString').waitFor({ state: 'visible' });
  await rx.waitForLoadState('networkidle');
  if (carlosRx) await rx.locator('#rxColumns').check();
  const down = id => rx.locator(carlosRx ? `button[onclick^="moveDrug('down',${id},"]` : `img[onclick^="moveDrugDown(${id},"]`);
  const up = id => rx.locator(carlosRx ? `button[onclick^="moveDrug('up',${id},"]` : `img[onclick^="moveDrugUp(${id},"]`);

  /** The profile's drug order, top first, once it lists the owned drugs in that order. */
  async function expectOrder(ids, label) {
    let order = [];
    for (let attempt = 0; attempt < 40; attempt += 1) {
      order = await rx.locator('[id^="prescrip_"]').evaluateAll(els => els.map(el => el.id.replace('prescrip_', '')));
      if (JSON.stringify(order) === JSON.stringify(ids)) return;
      await rx.waitForTimeout(250);
    }
    throw new Error(`${label}: the profile lists ${JSON.stringify(order)}, not ${JSON.stringify(ids)}`);
  }
  /** Which arrows the profile offers each row, top first. */
  async function arrows(ids) {
    const offered = [];
    for (const id of ids) offered.push(`${await up(id).count()}${await down(id).count()}`);
    return offered.join(' ');
  }
  async function checkRxSorting() {
    const other = rx.locator('#OMedsTabls');
    const profile = rx.locator('table.list-drugs').filter({ has: rx.locator(`#prescrip_${high}`) });
    await checkTableAssets(rx, 0);
    const otherHeader = other.locator('th').nth(1).locator('a.sortheader');
    const prescription = profile.locator('th').nth(4).locator('a.sortheader');
    for (const [suffixes, ids] of [[['X', 'Y'], [low, middle, high]], [['Y', 'X'], [high, middle, low]]]) {
      await otherHeader.click();
      const notes = await other.locator('td:last-child').evaluateAll(cells => cells.map(cell => cell.textContent.trim()));
      h.assert(JSON.stringify(notes) === JSON.stringify(suffixes.map(suffix => marker + suffix)), 'Other Medications sort failed');
      await prescription.click();
      await expectOrder(ids, 'After sorting prescriptions');
      h.assert(await arrows([high, middle, low]) === '01 11 10', 'Sorting moved the reorder controls to different drugs');
      h.assert(await profile.locator('.rx-reorder :is(img, button):visible').count() === 0,
        'Manual reordering was offered in a sorted profile');
    }
  }

  /** Presses an arrow and waits for its swap to be answered. */
  async function press(arrow, what) {
    const path = carlosRx ? '/carlosrx/reorderDrug' : '/rx/reorderDrug';
    const [response] = await Promise.all([answered(rx, isPost(path), `${what} (${path})`), arrow.click()]);
    h.assert(response.status() === 200, `${what} answered HTTP ${response.status()}`);
  }

  await s.step('the profile lists the drugs highest position first, with the arrows each row should offer', async () => {
    await rx.locator(`#prescrip_${high}`).waitFor({ state: 'visible', timeout: 20000 });
    await expectOrder([high, middle, low], 'At first');
    // Each entry is "up down": the top row offers only Down, the middle both, the bottom only Up.
    h.assert(await arrows([high, middle, low]) === '01 11 10', `The rows offer the arrows ${await arrows([high, middle, low])}`);
  });

  await s.step(`${carlosRx ? 'CARLOS Rx' : 'Legacy Rx'} sorts both lists independently and Current restores manual order`, async () => {
    await checkRxSorting();
    await rx.locator('#selected_default').click();
    await down(high).waitFor({ state: 'visible' });
    await expectOrder([high, middle, low], 'After refreshing the current profile');
  });

  await s.step('Down on the top drug swaps it with the drug below it and leaves the third alone', async () => {
    await press(down(high), 'Down on the top drug');
    await expectValue(sql, 'SELECT position FROM drugs WHERE drugid=?', '2', 'Down did not move the top drug to position 2', [high]);
    h.assert(positions() === expected(1, 3, 2), `After Down the positions are ${positions()}`);
    await expectOrder([middle, high, low], 'After Down');
    h.assert(await arrows([middle, high, low]) === '01 11 10', `After Down the rows offer the arrows ${await arrows([middle, high, low])}`);
  });

  await s.step('Up on the same drug swaps them back, and the order holds after a reload', async () => {
    await press(up(high), 'Up on the moved drug');
    await expectValue(sql, 'SELECT position FROM drugs WHERE drugid=?', '3', 'Up did not move the drug back to position 3', [high]);
    h.assert(positions() === expected(1, 2, 3), `After Up the positions are ${positions()}`);
    await expectOrder([high, middle, low], 'After Up');
    await checkRxSorting();
    await rx.reload({ waitUntil: 'domcontentloaded' });
    await rx.locator(`#prescrip_${high}`).waitFor({ state: 'visible', timeout: 20000 });
    await expectOrder([high, middle, low], 'After a reload');
  });
}

if (require.main === module) runWorkflow('rx-profile-reorder', workflow, { openPatient: true });
module.exports = { workflow };
