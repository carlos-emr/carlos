#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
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
 *
 * Fixtures: one inactive provider (status 0, the run marker as last name) and one tickler for the
 * patient assigned to it. Cleanup deletes the tickler with its comment and history rows, then the
 * provider, and asserts each is gone.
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

/** A tickler for the owned patient assigned to `assignee`, removed by cleanup with its comment and history rows. */
function seedTicklerFor(s, assignee) {
  const { sql, patient, marker, provider } = s;
  const message = `${marker} inactive assignee`;
  const id = sql.value(`INSERT INTO tickler (demographic_no,program_id,message,status,update_date,service_date,creator,priority,task_assigned_to)
    VALUES (${patient},0,${q(message)},'A',NOW(),NOW(),${q(provider)},'Normal',${q(assignee)}); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(id), 'Tickler fixture was not created');
  s.cleanup(() => {
    sql.execute(`DELETE FROM tickler_comments WHERE tickler_no=${id}; DELETE FROM tickler_update WHERE tickler_no=${id};
      DELETE FROM tickler WHERE tickler_no=${id} AND demographic_no=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE tickler_no=${id}`) === '0', 'Tickler fixture cleanup left the row behind');
  });
  return { id, message };
}

async function workflow(s) {
  const { sql, marker } = s;
  const assignee = seedInactiveProvider(s);
  const tickler = seedTicklerFor(s, assignee);
  let edit;

  await s.step('Edit Tickler shows the inactive assignee selected and marked inactive', async () => {
    const list = await openPatientTicklerList(s.context, s.master, s.recorder, 'tickler-list');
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
  });
}

if (require.main === module) runWorkflow('tickler-edit-inactive-assignee', workflow);
module.exports = { workflow };
