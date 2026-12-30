#!/usr/bin/env node
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

// #7405. Model the OSCAR 19 OPR-2017 v1.55 buttons, including the legacy draft
// handler that does NOT clear frm_signSaved. Use a unique catalog name so the
// test can coexist with installed copies and own all revisions of its fixture.
const {
  assert, assertNotErrorPage, assertStrictPage, createRecorder, createSqlRunner, gotoApp,
  insertId, launchBrowser, login, newContext, readConfig, runCheck, sqlString,
  wireStrictPage, withExpectedDialogs,
} = require('./lib/playwright-harness');
const { clickAndAwaitReload } = require('./lib/playwright-ui');

const formName = `PW7405 OPR ${Date.now()}_${process.pid}`;
const template = `<html><head><title>OPR-2017</title></head><body>
<form method="post" action="" name="OPR" id="OPR">
<input type="hidden" name="frm_signSaved" id="frm_signSaved">
<label for="physicalComments">Comments</label>
<textarea name="physicalComments" id="physicalComments"></textarea>
<input name="subject" id="subject" type="text">
<input type="submit" value="Save Draft" id="SaveDraft" onclick="draftSave()">
<input type="button" value="Sign &amp; Save" id="SubmitButton" onclick="signSave()">
</form>
<script>
function draftSave() {
  document.getElementById('subject').value = 'Draft copy';
}
function signSave() {
  if (!confirm('Sign and save?')) return;
  document.getElementById('subject').value = 'Provider:MRP';
  document.getElementById('frm_signSaved').value = 'Yes';
  document.getElementById('OPR').submit();
}
</script></body></html>`;

let sql;
let fid;

async function run(config) {
  const patient = process.env.EFORM_OPR_DEMOGRAPHIC_NO || '1';
  assert(/^[1-9]\d*$/.test(patient), 'EFORM_OPR_DEMOGRAPHIC_NO must be a positive synthetic patient ID');
  sql = createSqlRunner(config.mysql);
  fid = insertId(sql, `INSERT INTO eform (form_name, file_name, subject, form_date, form_time,
    form_creator, status, form_html, showLatestFormOnly, patient_independent)
    VALUES (${sqlString(formName)}, 'OPR v1.55', 'Ontario Antenatal', CURDATE(), CURTIME(),
      'pw7405', 1, ${sqlString(template)}, 1, 0)`, 'OPR template');

  const browser = await launchBrowser(config);
  const recorder = createRecorder();
  async function session() {
    const context = await newContext(browser, config);
    const landing = await login(context, config, recorder);
    await landing.close();
    return context;
  }

  async function open(context, fdid) {
    const page = await context.newPage();
    await page.addInitScript(() => { window.close = () => {}; });
    wireStrictPage(page, 'OPR', recorder);
    await gotoApp(page, config.baseUrl, fdid ? `/eform/efmshowform_data?fdid=${fdid}`
      : `/eform/efmformadd_data?fid=${fid}&demographic_no=${patient}`);
    await assertNotErrorPage(page, 'open OPR');
    await page.locator('#remote_eform_subject').waitFor({ state: 'attached' });
    return page;
  }

  async function save(page, button, count) {
    await clickAndAwaitReload(page, button);
    await assertNotErrorPage(page, 'save OPR');
    await page.close();
    const rows = sql.rows(`SELECT fdid FROM eform_data WHERE fid=${fid} ORDER BY fdid`);
    assert(rows.length === count, `expected ${count} OPR revisions, found ${rows.length}`);
    return Number(rows.at(-1)[0]);
  }

  async function reopen(context, fdid, signed, comments) {
    const subject = signed ? 'Provider:MRP' : 'Draft copy';
    assert(sql.value(`SELECT subject FROM eform_data WHERE fdid=${fdid}`) === subject, 'wrong stored subject');
    const flags = sql.rows(`SELECT var_value FROM eform_values WHERE fdid=${fdid} AND var_name='frm_signSaved'`);
    assert(signed ? flags.length === 1 && flags[0][0] === 'Yes' : flags.length === 0, 'wrong stored signature');
    const page = await open(context, fdid);
    assert(await page.locator('#remote_eform_subject').inputValue() === subject, 'wrong toolbar subject');
    assert(await page.locator('#frm_signSaved').inputValue() === (signed ? 'Yes' : ''), 'wrong reopened signature');
    assert(await page.locator('#physicalComments').inputValue() === comments, 'wrong reopened comments');
    return page;
  }

  try {
    const first = await session();
    const original = await open(first);
    await original.locator('#physicalComments').fill('Synthetic original');
    const draftId = await save(original, '#SaveDraft', 1);
    const draft = await reopen(first, draftId, false, 'Synthetic original');
    let signedId;
    const dialogs = await withExpectedDialogs(draft, async () => {
      signedId = await save(draft, '#SubmitButton', 2);
    });
    assert(dialogs.length === 1 && dialogs[0].type === 'confirm', 'expected one signature confirmation');
    await first.close();

    const second = await session();
    const signed = await reopen(second, signedId, true, 'Synthetic original');
    await signed.locator('#physicalComments').fill('Synthetic edit');
    const editedId = await save(signed, '#SaveDraft', 3);
    await (await reopen(second, editedId, false, 'Synthetic edit')).close();
    await (await reopen(second, signedId, true, 'Synthetic original')).close();
    assertStrictPage(recorder);
    await second.close();
  } finally {
    await browser.close();
  }
}

async function cleanup() {
  if (!sql) return;
  try {
    const owned = sql.value(`SELECT fid FROM eform WHERE form_name=${sqlString(formName)}`);
    if (!owned) return;
    assert(/^[1-9]\d*$/.test(owned) && (!fid || owned === fid), 'unexpected OPR fixture ID');
    const revisions = `SELECT fdid FROM eform_data WHERE fid=${owned}`;
    sql.execute(`START TRANSACTION;
      DELETE FROM EFormDocs WHERE fdid IN (${revisions});
      DELETE FROM eform_values WHERE fdid IN (${revisions});
      DELETE FROM eform_data WHERE fid=${owned};
      DELETE FROM eform WHERE fid=${owned};
      COMMIT`);
    assert(sql.value(`SELECT COUNT(*) FROM eform WHERE fid=${owned}`) === '0', 'OPR fixture remains');
  } finally {
    sql.dispose();
  }
}

if (require.main === module) {
  runCheck({ name: 'eform-opr-draft', run: () => run(readConfig({ require: ['MYSQL_PASSWORD'] })), cleanup });
}
