#!/usr/bin/env node
/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Chromium regression for the eForm library roles and document policies.
 * Run on a disposable CARLOS install with the demo dataset and MYSQL_* access.
 * BASE_URL, TEST_USER, TEST_PASSWORD, TEST_PIN and CHROME_PATH follow the shared harness.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { probe, signIn, urlFor } = require('./lib/authz-read-probe');
const { saveCurrentEform } = require('./eform-local-playwright-utils');

const libraryPages = [
  'efmformmanager', 'efmformmanagerdeleted', 'efmformmanageredit', 'efmimagemanager',
  'efmmanageformgroups', 'Eform_dbtags', 'partials/upload', 'partials/import',
  'partials/upload_image', 'eformGenerator', 'visualEformEditor',
];
const renderedPolicy = "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
  + "img-src 'self' data:; font-src 'self' data:; connect-src 'self'; object-src 'none'; "
  + "frame-src 'self' blob:; base-uri 'none'; frame-ancestors 'self'";
const storedPolicy = "default-src 'none'; script-src 'none'; style-src 'self' 'unsafe-inline'; "
  + "img-src 'self' data:; font-src 'self' data:; base-uri 'none'; form-action 'none'; frame-ancestors 'self'";

async function workflow(s) {
  const { config, marker, patient, provider, sql } = s;
  const q = h.sqlString;
  const fixture = authzReadFixture({ sql, marker, provider, testUser: config.testUser });
  s.cleanup(() => fixture.cleanup());
  const scheduleAccess = { _appointment: 'r' };
  const clinician = await signIn(s, fixture.addLogin(fixture.addRole({
    ...scheduleAccess, _demographic: 'r', _eChart: 'r', _eform: 'w', '_admin.eform': 'r',
  })));
  const broadAdmin = await signIn(s, fixture.addLogin(fixture.addRole({ ...scheduleAccess, _admin: 'w' })));

  await s.step('clinical write and library read do not open management pages', async () => {
    for (const name of libraryPages) {
      const route = `eform/${name}`;
      const result = await probe(clinician.context, urlFor(config, route));
      h.assert(result.fromApp && result.status === 403, `${route} expected application 403, got ${result.status}`);
    }
  });

  await s.step('broad administrator sees the manager and both editors', async () => {
    for (const name of ['efmformmanager', 'eformGenerator', 'visualEformEditor']) {
      const route = `eform/${name}`;
      const result = await probe(broadAdmin.context, urlFor(config, route));
      h.assert(result.fromApp && result.status === 200, `${route} expected application 200, got ${result.status}`);
    }
  });

  const formName = `${marker} Library Authorization`;
  const html = '<html><head><title>Library authorization fixture</title></head><body>'
    + '<form name="FormName" id="FormName" method="post"><input name="subject" id="subject">'
    + '<label for="note">Test text</label><input name="note" id="note"><input type="submit" id="SubmitButton"></form></body></html>';
  s.cleanup(() => {
    const instances = sql.rows(`SELECT fdid FROM eform_data WHERE demographic_no=${patient} AND form_name=${q(formName)}`);
    for (const [fdid] of instances) {
      h.assert(/^[1-9]\d*$/.test(fdid), 'Invalid owned eForm instance ID');
      sql.execute(`DELETE FROM eform_values WHERE fdid=${fdid};
        DELETE FROM eform_data WHERE fdid=${fdid} AND demographic_no=${patient} AND form_name=${q(formName)}`);
    }
    sql.execute(`DELETE FROM eform WHERE form_name=${q(formName)}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM eform WHERE form_name=${q(formName)})
      + (SELECT COUNT(*) FROM eform_data WHERE form_name=${q(formName)})`) === '0', 'Owned eForm rows remain');
  });
  const fid = sql.value(`INSERT INTO eform (form_name,file_name,subject,form_date,form_time,form_creator,status,form_html,
    showLatestFormOnly,patient_independent,roleType,restrictToProgram,stable)
    VALUES(${q(formName)},'','',CURDATE(),CURTIME(),${q(provider)},1,${q(html)},0,0,'',0,1); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(fid), 'Invalid owned eForm template ID');

  await s.step('clinician lists, fills and saves a patient form with the same policy before and after saving', async () => {
    const listPath = `eform/efmformslistadd?demographic_no=${patient}`;
    const list = await probe(clinician.context, urlFor(config, listPath), { needles: [formName] });
    h.assert(list.fromApp && list.status === 200 && list.found.includes(formName), 'Clinician could not list the template');

    const page = await clinician.context.newPage();
    h.wireStrictPage(page, 'clinical eForm', s.recorder);
    await page.addInitScript(() => { window.close = () => {}; });
    const add = await h.gotoApp(page, config.baseUrl, `/eform/efmformadd_data?fid=${fid}&demographic_no=${patient}`);
    h.assert(add.status() === 200 && await add.headerValue('content-security-policy') === renderedPolicy,
      'New form did not return the rendered-form policy');
    await page.locator('#note').fill('Synthetic test entry');
    const fdid = await saveCurrentEform(page, marker);
    h.assert(sql.value(`SELECT COUNT(*) FROM eform_data WHERE fdid=${fdid} AND fid=${fid}
      AND demographic_no=${patient} AND subject=${q(marker)}`) === '1', 'Clinical save did not persist one owned form');

    const saved = await h.gotoApp(page, config.baseUrl, `/eform/efmshowform_data?fdid=${fdid}`);
    h.assert(saved.status() === 200 && await saved.headerValue('content-security-policy') === renderedPolicy,
      'Saved form did not return the rendered-form policy');
    h.assert(await page.locator('#note').inputValue() === 'Synthetic test entry', 'Saved field did not round-trip');
  });

  await s.step('disk-served letterhead and editor help carry the no-script policy', async () => {
    for (const name of ['blank.rtl', 'editor_help.html']) {
      const response = await clinician.context.request.get(urlFor(config, `eform/displayImage?imagefile=${name}`),
        { maxRedirects: 0 });
      try {
        const headers = response.headers();
        h.assert(response.status() === 200 && headers['content-security-policy'] === storedPolicy
          && headers['x-content-type-options'] === 'nosniff', `${name} did not return the stored-document policy`);
      } finally {
        await response.dispose();
      }
    }
  });
}

if (require.main === module) runWorkflow('eform-library-privilege', workflow, { openMaster: false });
module.exports = { workflow };
