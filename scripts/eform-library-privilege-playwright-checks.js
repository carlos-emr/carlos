#!/usr/bin/env node
/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
// EFormContentSecurityPolicy.RENDERED_FORM (form-action 'self' since #6903).
const renderedPolicy = "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; "
  + "img-src 'self' data:; font-src 'self' data:; connect-src 'self'; object-src 'none'; "
  + "frame-src 'self' blob:; base-uri 'none'; form-action 'self'; frame-ancestors 'self'";
const storedPolicy = "default-src 'none'; script-src 'none'; style-src 'self' 'unsafe-inline'; "
  + "img-src 'self' data:; font-src 'self' data:; base-uri 'none'; form-action 'none'; frame-ancestors 'self'";

// The packaged nginx front door adds its own independent policy alongside Tomcat's.
function headerValues(headers, headerName) {
  return headers.filter(({ name }) => name.toLowerCase() === headerName)
    .flatMap(({ value }) => value.split(/[,\r\n]+/).map(policy => policy.trim()));
}

function assertPolicy(status, headers, expected, label) {
  const policies = headerValues(headers, 'content-security-policy');
  h.assert(status === 200 && policies.includes(expected),
    `${label} expected HTTP 200 and the application policy, got HTTP ${status}: ${JSON.stringify(policies)}`);
  return policies;
}

async function workflow(s) {
  const { config, marker, patient, provider, sql } = s;
  const fixture = authzReadFixture({ sql, marker, provider, testUser: config.testUser });
  s.cleanup(() => fixture.cleanup());
  const scheduleAccess = { _appointment: 'r' };
  const clinician = await signIn(s, fixture.addLogin(fixture.addRole({
    ...scheduleAccess, _demographic: 'r', _eChart: 'r', _eform: 'w', '_admin.eform': 'r',
  })));
  async function signInLibraryWriter(writeObject, readObject) {
    const role = fixture.addRole({ ...scheduleAccess, [writeObject]: 'w', [readObject]: 'r' });
    sql.execute('UPDATE secObjPrivilege SET priority=10 WHERE roleUserGroup=? AND objectName=?', [role, writeObject]);
    return signIn(s, fixture.addLogin(role));
  }
  const broadAdmin = await signInLibraryWriter('_admin', '_admin.eform');
  const libraryAdmin = await signInLibraryWriter('_admin.eform', '_admin');
  const narrowWriter = await signIn(s, fixture.addLogin(fixture.addRole({
    ...scheduleAccess, '_admin.eform': 'w',
  })));

  await s.step('clinical write and library read do not open management pages', async () => {
    for (const name of libraryPages) {
      const route = `eform/${name}`;
      const result = await probe(clinician.context, urlFor(config, route));
      h.assert(result.fromApp && result.status === 403, `${route} expected application 403, got ${result.status}`);
    }
  });

  await s.step('either library write grant opens the manager, both editors and modern administration links', async () => {
    for (const [label, admin] of [['_admin', broadAdmin], ['_admin.eform', libraryAdmin]]) {
      for (const name of ['efmformmanager', 'eformGenerator', 'visualEformEditor']) {
        const route = `eform/${name}`;
        const result = await probe(admin.context, urlFor(config, route));
        h.assert(result.fromApp && result.status === 200,
          `${label} write expected HTTP 200 on ${route}, got ${result.status}`);
      }

      const page = await admin.context.newPage();
      h.wireStrictPage(page, `${label} library links`, s.recorder);
      const administration = await h.gotoApp(page, config.baseUrl, '/administration');
      h.assert(administration.status() === 200, `${label} could not open Administration`);
      h.assert(await page.locator('.quick-links a.defaultForms').count() === 1,
        `${label} could not see the library quick link`);
      h.assert(await page.locator('#adminNav a.defaultForms').count() === 1,
        `${label} could not see the library navigation link`);
      await page.close();
    }
  });

  await s.step('both write grants reach the library from legacy Administration', async () => {
    for (const admin of [broadAdmin, narrowWriter]) {
      const page = await admin.context.newPage();
      const administration = await h.gotoApp(page, config.baseUrl, '/admin/ViewAdmin');
      h.assert(administration.status() === 200, 'Could not open legacy Administration');
      const managementLink = page.locator('a[href$="/eform/efmformmanager"]');
      h.assert(await managementLink.count() === 1, 'Expected one legacy Administration library link');
      await managementLink.click();
      await page.waitForURL('**/eform/efmformmanager');
      h.assert(await page.locator('#eformTbl').count() === 1, 'Administration library link did not reach the manager');
      await page.close();
    }
  });

  const formName = `${marker} Library Authorization`;
  const html = '<html><head><title>Library authorization fixture</title></head><body>'
    + '<form name="FormName" id="FormName" method="post"><input name="subject" id="subject">'
    + '<label for="note">Test text</label><input name="note" id="note"><input type="submit" id="SubmitButton"></form></body></html>';
  s.cleanup(() => {
    const instances = sql.rows('SELECT fdid FROM eform_data WHERE demographic_no=? AND form_name=?', [patient, formName]);
    for (const [fdid] of instances) {
      h.assert(/^[1-9]\d*$/.test(fdid), 'Invalid owned eForm instance ID');
      sql.execute('DELETE FROM eform_values WHERE fdid=?', [fdid]);
      sql.execute('DELETE FROM eform_data WHERE fdid=? AND demographic_no=? AND form_name=?', [fdid, patient, formName]);
    }
    sql.execute('DELETE FROM eform WHERE form_name=?', [formName]);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM eform WHERE form_name=?)
      + (SELECT COUNT(*) FROM eform_data WHERE form_name=?)`, [formName, formName]) === '0', 'Owned eForm rows remain');
  });
  const fid = sql.insertId(`INSERT INTO eform (form_name,file_name,subject,form_date,form_time,form_creator,status,form_html,
    showLatestFormOnly,patient_independent,roleType,restrictToProgram,stable)
    VALUES(?,'','',CURDATE(),CURTIME(),?,1,?,0,0,'',0,1)`, [formName, provider, html]);
  h.assert(/^[1-9]\d*$/.test(fid), 'Invalid owned eForm template ID');

  await s.step('library management and clinical read determine which template controls are offered', async () => {
    const reader = await signIn(s, fixture.addLogin(fixture.addRole({
      ...scheduleAccess, '_admin.eform': 'w', _eform: 'r',
    })));
    for (const [admin, clinicalRead] of [[narrowWriter, false], [reader, true]]) {
      const page = await admin.context.newPage();
      const manager = await h.gotoApp(page, config.baseUrl, '/eform/efmformmanager');
      h.assert(manager.status() === 200, 'Library writer could not open the manager');
      const row = page.locator('#eformTbl tbody tr').filter({ hasText: formName });
      h.assert(await row.count() === 1, 'Expected one owned library template');
      h.assert(await row.locator('a[data-editor="html"]').count() === 1, 'Library writer could not edit HTML source');
      h.assert(await row.getByRole('link', { name: formName, exact: true }).count() === Number(clinicalRead),
        'Template preview visibility did not match clinical read');
      h.assert(await row.locator('a[href*="method=exportEForm"]').count() === Number(clinicalRead),
        'Template export visibility did not match clinical read');
      await page.close();
    }
  });

  await s.step('a library read grant does not show management links on patient form pages', async () => {
    const page = await clinician.context.newPage();
    for (const [name, selector] of [['efmformslistadd', '[onclick*="editGroups"]'],
      ['efmpatientformlistdeleted', '[onclick*="manageeforms"]']]) {
      const response = await h.gotoApp(page, config.baseUrl, `/eform/${name}?demographic_no=${patient}`);
      h.assert(response.status() === 200, `Clinician could not open ${name}`);
      h.assert(await page.locator(selector).count() === 0, `Unexpected management link on ${name}`);
    }
    await page.close();
  });

  await s.step('clinician lists, fills and saves a patient form with the same policy before and after saving', async () => {
    const listPath = `eform/efmformslistadd?demographic_no=${patient}`;
    const list = await probe(clinician.context, urlFor(config, listPath), { needles: [formName] });
    h.assert(list.fromApp && list.status === 200 && list.found.includes(formName), 'Clinician could not list the template');

    const page = await clinician.context.newPage();
    h.wireStrictPage(page, 'clinical eForm', s.recorder);
    await page.addInitScript(() => { window.close = () => {}; });
    const add = await h.gotoApp(page, config.baseUrl, `/eform/efmformadd_data?fid=${fid}&demographic_no=${patient}`);
    const addPolicies = assertPolicy(add.status(), await add.headersArray(), renderedPolicy, 'New form');
    await page.locator('#note').fill('Synthetic test entry');
    const fdid = await saveCurrentEform(page, marker);
    h.assert(sql.value(`SELECT COUNT(*) FROM eform_data WHERE fdid=? AND fid=?
      AND demographic_no=? AND subject=?`, [fdid, fid, patient, marker]) === '1', 'Clinical save did not persist one owned form');

    const saved = await h.gotoApp(page, config.baseUrl, `/eform/efmshowform_data?fdid=${fdid}`);
    const savedPolicies = assertPolicy(saved.status(), await saved.headersArray(), renderedPolicy, 'Saved form');
    h.assert(JSON.stringify(addPolicies.sort()) === JSON.stringify(savedPolicies.sort()),
      'New and saved forms returned different policies');
    h.assert(await page.locator('#note').inputValue() === 'Synthetic test entry', 'Saved field did not round-trip');
  });

  await s.step('disk-served letterhead and editor help carry the no-script policy', async () => {
    for (const name of ['blank.rtl', 'editor_help.html']) {
      const response = await clinician.context.request.get(urlFor(config, `eform/displayImage?imagefile=${name}`),
        { maxRedirects: 0 });
      try {
        const headers = response.headersArray();
        assertPolicy(response.status(), headers, storedPolicy, name);
        h.assert(headerValues(headers, 'x-content-type-options').includes('nosniff'), `${name} did not return nosniff`);
      } finally {
        await response.dispose();
      }
    }
  });
}

if (require.main === module) runWorkflow('eform-library-privilege', workflow, { openMaster: false });
module.exports = { workflow };
