#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Contact directory editor: navigate from the owned patient's Contacts manager, create a contact,
 * then edit the returned persisted record. Real Save clicks must run without script errors, preserve
 * the contact ID and round-trip quoted text. The existing get-reject-contact-directory workflow
 * independently retains its GET/HEAD write probes. Cleanup removes only marker-owned contacts and
 * this patient's type-2 links to them.
 */
const h = require('./lib/playwright-harness');
const { clickAndAwaitReload } = require('./lib/playwright-ui');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { masterRecordLink } = require('./lib/master-record-link');

const { failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');

async function workflow(s, checkRemoval = false) {
  const { sql, marker, patient } = s;
  const q = h.sqlString;
  const lastName = `${marker} Contact`;
  const owned = `SELECT id FROM Contact WHERE lastName=${q(lastName)}`;
  s.cleanup(() => {
    sql.execute(`DELETE FROM DemographicContact WHERE type=2 AND demographicNo=${patient}
      AND contactId IN (SELECT id FROM (${owned}) t);
      DELETE FROM Contact WHERE lastName=${q(lastName)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM Contact WHERE lastName=${q(lastName)}`) === '0',
      'Owned directory contacts were not removed');
  });
  h.assert(sql.value(`SELECT COUNT(*) FROM Contact WHERE lastName=${q(lastName)}`) === '0',
    'The owned contact already exists');
  let contact;
  let contactId;

  async function save(expectedStatus = 200) {
    const [response] = await Promise.all([
      contact.waitForResponse(r => r.request().method() === 'POST'
        && new URL(r.url()).pathname.endsWith('/demographic/Contact')),
      clickAndAwaitReload(contact, contact.locator('input[type="submit"][name="submit"]'), { label: 'Save contact' }),
    ]);
    h.assert(response.status() === expectedStatus, `Expected contact save status ${expectedStatus}, got ${response.status()}`);
    h.assert(new URLSearchParams(response.request().postData()).get('method') === 'saveContact',
      'Contact Save did not submit the expected action');
  }

  await s.step('Contacts manager opens Add/Edit Contact and Save creates one directory record without script errors', async () => {
    const manager = await s.popup(s.master, masterRecordLink(s.master, 'Contact?method=manage').first(), 'contacts');
    await manager.locator('a[onclick="addContact();"]').click();
    await manager.locator('[name="contact_1.type"]').selectOption('2');
    contact = await s.popup(manager, manager.locator('a[onclick*="doPersonalSearch"]').first(), 'contact-search');
    await clickAndAwaitReload(contact, contact.locator('a[href*="/demographic/Contact?method=addContact"]').first());
    await contact.locator('input[name="contact.lastName"]').fill(lastName);
    await contact.locator('input[name="contact.firstName"]').fill('Directory');
    await contact.locator('select[name="contact.province"]').selectOption('BC');
    await save();
    await expectValue(sql, `SELECT COUNT(*) FROM Contact WHERE lastName=${q(lastName)} AND firstName='Directory'`, '1',
      'Save did not create exactly one directory contact');
    contactId = sql.value(owned);
    h.assert(/^[1-9]\d*$/.test(contactId), 'The saved contact has no valid identifier');
  });

  await s.step('the saved editor focuses the real name field and updates the same contact with quoted text', async () => {
    h.assert(await contact.locator('input[name="contact.id"]').inputValue() === contactId,
      'The saved editor did not retain its contact identifier');
    h.assert(await contact.evaluate(() => document.activeElement?.name) === 'contact.lastName',
      'The editor did not focus its last-name field');
    h.assert(await contact.locator('select[name="contact.province"]').inputValue() === 'BC',
      'A saved contact was returned with a different province');
    const firstName = 'Directory "quoted"';
    const note = 'Synthetic O\'Brien & "quoted" note';
    await contact.locator('input[name="contact.firstName"]').fill(firstName);
    await contact.locator('input[name="contact.note"]').fill(note);
    await save();
    await expectValue(sql, `SELECT CONCAT(firstName,'|',note,'|',province) FROM Contact WHERE id=${contactId}`,
      `${firstName}|${note}|BC`, 'The contact edit did not persist literal quoted text');
    h.assert(sql.value(`SELECT COUNT(*) FROM Contact WHERE lastName=${q(lastName)}`) === '1',
      'Editing the contact created a duplicate record');
    h.assert(await contact.locator('input[name="contact.id"]').inputValue() === contactId,
      'The contact edit changed its identifier');
    h.assert(await contact.locator('input[name="contact.firstName"]').inputValue() === firstName
      && await contact.locator('input[name="contact.note"]').inputValue() === note,
    'The returned editor did not preserve the saved text');
  });

  // Shared-directory tests continue to use this live contact after the common steps.
  if (!checkRemoval) return;
  await s.step('an edit left open during directory removal keeps the draft and cannot restore the contact', async () => {
    const owner = `id=${contactId} AND lastName=${q(lastName)}`;
    sql.execute(`UPDATE Contact SET deleted=1 WHERE ${owner}`);
    const draft = 'New note in stale editor';
    await contact.locator('input[name="contact.note"]').fill(draft);
    const mark = failureMark(s.recorder);
    await save(409);
    consumeExpectedFailure(s.recorder, mark, {status: 409, path: /\/demographic\/Contact$/});
    h.assert(await contact.getByRole('alert').filter({hasText: /no longer available/i}).isVisible(),
      'A removed contact must produce a visible warning');
    h.assert(await contact.locator('input[name="contact.note"]').inputValue() === draft,
      'The contact warning lost the submitted note');
    h.assert(sql.value(`SELECT COUNT(*) FROM Contact WHERE ${owner} AND deleted=1 AND note<>${q(draft)}`) === '1',
      'The stale contact edit restored or updated a removed contact');
  });
}

if (require.main === module) runWorkflow('contact-editor', s => workflow(s, true), { openPatient: true });
module.exports = { workflow };
