#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * tickler-edit-inactive-assignee — BUG-D16-05: editing a tickler reassigned it when its assignee
 * had been made inactive.
 *
 * WHY THIS CHECK EXISTS. The Edit Tickler popup lists only active providers in "Assigned to". A
 * tickler assigned to a provider made inactive since had no option of its own, so the first active
 * provider showed selected, and the next save, made for any reason (a priority, a comment), quietly
 * reassigned the tickler to that provider. The popup now offers the assignee first, selected and
 * marked inactive, so a save keeps the assignment unless the user picks someone else.
 *
 * User path: Schedule ▸ Search ▸ Master Record ▸ Tickler (the patient's tickler list, popup) ▸ the
 * tickler's edit link ▸ Edit Tickler (popup) ▸ Priority High ▸ Save.
 *
 * Asserted, on the harness's owned FAKE patient:
 *   1. "Assigned to" shows the inactive assignee selected, once, marked "(Inactive)".
 *   2. Saving a priority change keeps the tickler assigned to that provider and stores the priority.
 *   3. A tickler assigned to, and created by, a provider number with no provider row (one removed
 *      or never imported) opens: "Assigned to" shows that number selected, "Added by" shows the
 *      number, and a save keeps the assignment. The page used to read both through lazy
 *      references that fail when the row is missing.
 *
 * Fixtures: one inactive provider (status 0, the run marker as last name), one tickler for the
 * patient assigned to it, and one tickler assigned to and created by an unused provider number.
 * Cleanup deletes the ticklers with their comment and history rows, then the provider, and asserts
 * each is gone.
 *
 * Expected: PASS. Without the fix step 1 fails: the first active provider is selected.
 */
const crypto = require('node:crypto');
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { openPatientTicklerList, openTicklerEdit, saveTicklerEdit } = require('./lib/concurrency-tickler');

const q = h.sqlString;

/** An inactive provider owned by this run. */
function seedInactiveProvider(s) {
  const { sql, marker } = s;
  let id;
  for (let attempt = 0; attempt < 40 && !id; attempt++) {
    const candidate = String(crypto.randomInt(870000, 879999));
    if (sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=${q(candidate)})
      + (SELECT COUNT(*) FROM tickler WHERE task_assigned_to=${q(candidate)})`) === '0') id = candidate;
  }
  h.assert(id, 'No free provider number for the inactive assignee');
  s.cleanup(() => {
    sql.execute(`DELETE FROM provider WHERE provider_no=${q(id)} AND last_name=${q(marker)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM provider WHERE provider_no=${q(id)}`) === '0', 'The inactive provider was not removed');
  });
  sql.execute(`INSERT INTO provider(provider_no,last_name,first_name,provider_type,specialty,sex,status,ohip_no,lastUpdateUser,lastUpdateDate)
    VALUES(${q(id)},${q(marker)},'Inactive','doctor','','F','0','',${q(s.provider)},NOW())`);
  return id;
}

/** A provider number with no provider row and no tickler naming it. */
function unusedProviderNumber(s) {
  const { sql } = s;
  for (let attempt = 0; attempt < 40; attempt++) {
    const candidate = String(crypto.randomInt(880000, 889999));
    if (sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE provider_no=${q(candidate)})
      + (SELECT COUNT(*) FROM tickler WHERE task_assigned_to=${q(candidate)} OR creator=${q(candidate)})`) === '0') return candidate;
  }
  throw new Error('No unused provider number');
}

/**
 * A tickler for the owned patient assigned to `assignee` (created by `creator`, else the signed-in
 * provider), removed by cleanup with its comment and history rows.
 */
function seedTicklerFor(s, assignee, { creator = s.provider, label = 'inactive assignee' } = {}) {
  const { sql, patient, marker } = s;
  const message = `${marker} ${label}`;
  const id = sql.value(`INSERT INTO tickler (demographic_no,program_id,message,status,update_date,service_date,creator,priority,task_assigned_to)
    VALUES (${patient},0,${q(message)},'A',NOW(),NOW(),${q(creator)},'Normal',${q(assignee)}); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(id), 'Tickler fixture was not created');
  s.cleanup(() => {
    sql.execute(`DELETE FROM tickler_comments WHERE tickler_no=${id}; DELETE FROM tickler_update WHERE tickler_no=${id};
      DELETE FROM tickler WHERE tickler_no=${id} AND demographic_no=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE tickler_no=${id}`) === '0', 'Tickler fixture cleanup left the row behind');
  });
  return { id, message };
}

/**
 * Shows Active ticklers. ticklerMain.jsp restores the provider's saved status view, even on a patient's list, so a
 * saved Completed or Deleted view would hide the Active fixtures. The change is not saved.
 */
async function showActive(list) {
  const view = list.locator('#ticklerview');
  if (await view.inputValue() === 'A') return;
  await Promise.all([
    list.waitForResponse(r => new URL(r.url()).pathname.endsWith('/tickler/ListTicklers'), { timeout: 20000 }),
    view.selectOption('A'),
  ]);
}

async function workflow(s) {
  const { sql, marker } = s;
  const assignee = seedInactiveProvider(s);
  const tickler = seedTicklerFor(s, assignee);
  let list;
  let edit;

  await s.step('Edit Tickler shows the inactive assignee selected and marked inactive', async () => {
    list = await openPatientTicklerList(s.context, s.master, s.recorder, 'tickler-list');
    await showActive(list);
    edit = await openTicklerEdit(s.context, s.recorder, list, tickler.message, 'tickler-edit');
    const select = edit.locator('#assignedToProviders');
    h.assert(await select.inputValue() === assignee,
      `"Assigned to" shows ${await select.inputValue()} selected, not the tickler's inactive assignee`);
    const options = select.locator(`option[value="${assignee}"]`);
    h.assert(await options.count() === 1, `The assignee is offered ${await options.count()} times`);
    const text = (await options.first().innerText()).trim();
    h.assert(text === `${marker}, Inactive (Inactive)`, `The assignee's option reads "${text}"`);
  });

  await s.step('saving a priority change keeps the inactive assignee', async () => {
    await edit.locator('select[name="priority"]').selectOption('High');
    await saveTicklerEdit(edit);
    await expectValue(sql, `SELECT CONCAT(task_assigned_to,'|',priority) FROM tickler WHERE tickler_no=${tickler.id}`,
      `${assignee}|High`, 'The save reassigned the tickler or did not store the priority');
    await edit.close().catch(() => {});
  });

  await s.step('a tickler whose assignee and creator have no provider row opens and keeps its assignment', async () => {
    const missing = unusedProviderNumber(s);
    const orphan = seedTicklerFor(s, missing, { creator: missing, label: 'missing provider' });
    // The patient's tickler list is still open from the first step; show it again with the new tickler.
    await list.reload();
    await h.assertNotErrorPage(list, 'tickler list with a missing provider');
    await showActive(list);
    edit = await openTicklerEdit(s.context, s.recorder, list, orphan.message, 'tickler-edit-missing');
    await h.assertNotErrorPage(edit, 'Edit Tickler for a missing provider');
    const select = edit.locator('#assignedToProviders');
    h.assert(await select.inputValue() === missing,
      `"Assigned to" shows ${await select.inputValue()} selected, not the tickler's assignee number`);
    const option = select.locator(`option[value="${missing}"]`);
    h.assert(await option.count() === 1, `The assignee number is offered ${await option.count()} times`);
    h.assert((await option.innerText()).trim() === missing, `The assignee's option reads "${(await option.innerText()).trim()}"`);
    const addedBy = (await edit.locator('tr.msg-original td').nth(1).innerText()).trim();
    h.assert(addedBy === missing, `"Added by" reads "${addedBy}", not the creator's number`);
    await edit.locator('select[name="priority"]').selectOption('High');
    await saveTicklerEdit(edit);
    await expectValue(sql, `SELECT CONCAT(task_assigned_to,'|',priority) FROM tickler WHERE tickler_no=${orphan.id}`,
      `${missing}|High`, 'The save reassigned the tickler or did not store the priority');
  });
}

if (require.main === module) runWorkflow('tickler-edit-inactive-assignee', workflow);
module.exports = { workflow };
