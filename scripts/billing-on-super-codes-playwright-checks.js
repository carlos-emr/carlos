#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

/*
 * #7765. Master Record > Billing > Super Codes. Save three diagnoses with three
 * and nine through twelve services, then apply each saved favourite to a fresh bill.
 * The nine-service control fits all three diagnoses in the old twelve-iteration
 * loop. Longer lists used to lose a diagnosis for each additional service.
 *
 * ON only. Run exclusively: favourites are shared across providers. No claim
 * is submitted. The patient and all five favourite names belong to this run.
 */
const assert = require('node:assert/strict');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { masterRecordLink } = require('./lib/master-record-link');
const { runWorkflow } = require('./lib/workflow-session');

const DIAGNOSES = ['401', '250', '493'];

async function billFields(bill) {
  return bill.locator('#cutlist').evaluate(select => {
    const value = name => select.form.elements.namedItem(name).value;
    return {
      services: Array.from({ length: 12 }, (_, i) => [
        value('serviceCode' + i), value('serviceUnit' + i), value('serviceAt' + i),
      ]),
      diagnoses: ['dxCode', 'dxCode1', 'dxCode2'].map(value),
    };
  });
}

async function workflow(s) {
  const { sql, provider, patient, marker } = s;
  const codes = sql.rows(`SELECT DISTINCT service_code FROM billingservice
    WHERE region='ON' AND service_code REGEXP '^A[0-9]{3}A$' ORDER BY service_code LIMIT 12`).map(([code]) => code);
  if (codes.length !== 12) throw new h.SkipCheck('Super Codes needs twelve distinct Ontario service codes');
  let bill, editor;
  await s.step('open Ontario billing and the Super Codes editor for the owned patient', async () => {
    bill = await s.popup(s.master, masterRecordLink(s.master, '/billing?billRegion=ON').first(), 'super-codes-bill');
    await bill.locator('#cutlist').waitFor({ state: 'visible' });
    assert.equal(new URL(bill.url()).searchParams.get('demographic_no'), patient);
    editor = await s.popup(bill, bill.locator('a[onclick*="/billing/CA/ON/ViewBillingONFavourite"]').first(), 'super-codes-editor');
  });

  const form = editor.locator('#baseurl');
  for (const size of [3, 9, 10, 11, 12]) {
    const name = marker + 'T' + size;
    const services = codes.slice(0, size).map(code => [code, '1', '1']);
    const stored = () => sql.rows('SELECT provider_no, deleted, service_dx FROM billing_on_favourite WHERE name=?', [name]);
    await s.step(`save ${size} services and three diagnoses in one new favourite`, async () => {
      assert.equal(stored().length, 0, 'The fixture name is already in use');
      s.cleanup(() => {
        sql.execute('DELETE FROM billing_on_favourite WHERE name=? AND provider_no=?', [name, provider]);
        assert.equal(stored().length, 0, 'The owned favourite survived cleanup');
      });
      await form.locator('#favName').fill(name);
      await ui.clickAndAwaitReload(editor, form.getByRole('button', { name: 'Search', exact: true }));
      assert.equal(await form.locator('input[name="searchedName"]').inputValue(), name);
      assert.match(await form.locator('#btnSave').getAttribute('formaction'), /\/billing\/CA\/ON\/BillingONFavouriteAdd$/,
        'Searching an unused name did not offer to add it');
      const codeBoxes = form.locator('input[name="serviceCode"]');
      assert.equal(await codeBoxes.count(), 12, 'The editor must offer twelve service rows');
      for (const [i, [code]] of services.entries()) {
        await codeBoxes.nth(i).fill(code);
      }
      for (const [i, dx] of DIAGNOSES.entries()) {
        await form.locator(`input[name="dx${i || ''}"]`).fill(dx);
      }
      await form.locator('#favName').focus();
      const dialogs = await h.withExpectedDialogs(editor, () => ui.clickAndAwaitReload(editor, form.locator('#btnSave')));
      assert.deepEqual(dialogs.map(dialog => dialog.type), ['confirm']);
      assert.deepEqual(stored(), [[provider, '0', [...services.flat(), ...DIAGNOSES, ''].join('|')]],
        'The favourite must persist all services, units, percentages and diagnoses before it can be applied');
    });

    await s.step(`apply ${size} services to a fresh bill and check services and diagnoses`, async () => {
      await bill.reload({ waitUntil: 'domcontentloaded' });
      await bill.locator('#cutlist').waitFor({ state: 'visible' });
      assert.deepEqual((await billFields(bill)).diagnoses, ['', '', ''], 'The bill already has diagnoses');
      await bill.locator('#cutlist').selectOption({ label: name });
      const fields = await billFields(bill);
      assert.deepEqual(fields.services.slice(0, size), services);
      assert.ok(fields.services.slice(size).every(row => row.every(value => value === '')), 'Unused service rows must be empty');
      assert.deepEqual(fields.diagnoses, DIAGNOSES, 'The bill must retain all three stored diagnoses');

      await bill.locator('input[name="serviceCode0"]').fill('G315A');
      fields.services[0][0] = 'G315A';
      assert.deepEqual(await billFields(bill), fields, 'Editing the first service must leave the remaining fields intact');
    });
  }
  await editor.close();
  await bill.close();
}

if (require.main === module) runWorkflow('billing-on-super-codes', workflow);
