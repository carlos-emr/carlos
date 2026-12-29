#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const {randomBytes} = require('node:crypto');
const h = require('./lib/playwright-harness');
const {csrfToken} = require('./lib/front-door-checks');
const {throwawayLoginFixture} = require('./lib/throwaway-login-fixture');
const {runWorkflow} = require('./lib/workflow-session');

const name = 'report-by-template-least-privilege';
const route = '/oscarReport/reportByTemplate';
const unclassified = 'Queries may only read tables the reporting account is granted';
const unavailable = 'Report by Template is unavailable';
const authoringControls = 'a[href*="ViewAddEditTemplate"], #xmltext, #uploadReportXml, '
  + '[onclick*="ViewAddEditTemplate"], a[onclick*="deleteTemplate"]';

function template(title, query, parameters = '') {
  return `<report title="${title}" description="Owned synthetic fixture" active="1"><query>${query}</query>`
    + `${parameters}</report>`;
}

async function workflow(s) {
  const {config, sql, marker, patient} = s;
  const q = h.sqlString;
  const titles = {
    valid: `${marker} reporting`,
    denied: `${marker} refused save`,
    stored: `${marker} refused stored query`,
    choices: `${marker} refused stored choices`,
  };
  const own = `templatetitle LIKE ${q(marker + '%')}`;
  const count = () => sql.value(`SELECT COUNT(*) FROM reportTemplates WHERE ${own}`);
  s.cleanup(() => {
    sql.execute(`DELETE FROM reportTemplates WHERE ${own}`);
    h.assert(count() === '0', 'Owned report templates were not removed');
  });
  const find = title => sql.value(`SELECT GROUP_CONCAT(templateid) FROM reportTemplates WHERE templatetitle=${q(title)}`);
  const storeFixture = (title, query, parameters = '') => {
    sql.execute(`INSERT INTO reportTemplates (templatetitle,templatedescription,templatesql,templatexml,active)
      VALUES (${q(title)},'Owned synthetic fixture',${q(query)},${q(template(title, query, parameters))},1)`);
    const id = find(title);
    h.assert(/^[1-9]\d*$/.test(id), 'Expected exactly one owned template');
    return id;
  };

  // A name outside the grant list exercises the policy without using a clinical or credential record.
  const refusedSql = 'SELECT 1 FROM unclassified_report_fixture';
  const validSql = "SELECT demographic_no, last_name FROM demographic WHERE last_name LIKE '%{surname}%'"
    + ' AND demographic_no IN ({patients}) UNION ALL SELECT demographic_no, last_name FROM demographic WHERE 1=0';
  const parameters = '<param id="surname" type="text" description="Surname"></param>'
    + '<param id="patients" type="textlist" description="Patient numbers"></param>'
    + '<param id="p" type="list" description="Reporting choice"><param-query>'
    + "SELECT 41, 'Available choice'</param-query></param>";

  const admin = await s.context.newPage();
  const go = (page, action) => h.gotoApp(page, config.baseUrl, `${route}/${action}`);
  const configuration = (page, id) => go(page, `ViewReportConfiguration?templateid=${id}`);
  const submit = async (page, button) => {
    await Promise.all([page.waitForNavigation({waitUntil: 'domcontentloaded'}), button.click()]);
    await h.assertNotErrorPage(page, 'Report by Template form submission');
  };
  const runButton = page => page.locator('input[value="Run Query"]');
  const fillReport = async page => {
    await page.locator('#surname').fill(marker);
    await page.locator('#patients').fill(`${patient},${patient}`);
    const choices = await page.locator('#p option').allTextContents();
    h.assert(choices.some(choice => choice.trim() === 'Available choice'),
      'The reporting parameter choice was missing');
  };
  const save = async xml => {
    await go(admin, 'ViewAddEditTemplate?opentext=1');
    await admin.locator('#xmltext').fill(xml);
    await submit(admin, admin.locator('input[value="Save"]'));
  };

  let validId;
  await s.step('an administrator can save and run a report using bound values, a UNION and parameter choices', async () => {
    await save(template(titles.valid, validSql, parameters));
    await admin.locator('.alert-success', {hasText: 'Saved Successfully'}).waitFor();
    validId = find(titles.valid);
    h.assert(/^[1-9]\d*$/.test(validId), 'The accepted report did not save exactly one row');
    await configuration(admin, validId);
    await fillReport(admin);
    await submit(admin, runButton(admin));
    await admin.locator('#report2 tbody tr', {hasText: marker}).waitFor();
  });
  await s.step('the save policy refuses an unclassified table before writing a template', async () => {
    const before = count();
    await save(template(titles.denied, refusedSql));
    await admin.locator('.alert-danger', {hasText: unclassified}).waitFor();
    h.assert(count() === before, 'Saving the refused template changed the database');
  });
  await s.step('the template library lists refusals and a stored template is checked when opened or run', async () => {
    const stored = storeFixture(titles.stored, refusedSql);
    const choices = storeFixture(titles.choices, 'SELECT 1',
      `<param id="p" type="list" description="Choice"><param-query>${refusedSql}</param-query></param>`);
    await go(admin, 'ViewHomePage');
    for (const title of [titles.stored, titles.choices]) {
      await admin.locator('#refusedReportTemplates').getByRole('link', {name: title, exact: true}).waitFor();
    }
    await configuration(admin, choices);
    await admin.locator('h3', {hasText: unclassified}).waitFor();
    h.assert(await admin.locator('#p').count() === 0, 'Refused parameter query produced a choice control');
    await configuration(admin, stored);
    await submit(admin, runButton(admin));
    await admin.locator('.alert-danger', {hasText: unclassified}).waitFor();
    h.assert(await admin.locator('#report2').count() === 0, 'A refused report produced a result table');
  });

  await s.step('a provider holding only doctor can run reports and cannot change templates', async () => {
    const doctor = throwawayLoginFixture({
      sql, marker: `FAKE-PW${randomBytes(8).toString('hex')}`, provider: s.provider, testUser: config.testUser,
    });
    s.cleanup(() => doctor.cleanup());
    doctor.create({roleNames: ['doctor']});
    const context = await h.newContext(s.context.browser(), config);
    try {
      const page = await h.login(context, {...config, testUser: doctor.username}, s.recorder, {label: 'rbt-doctor'});
      const token = await csrfToken(page, config.baseUrl);
      for (const action of ['ViewHomePage', 'ViewListTemplates', `ViewReportConfiguration?templateid=${validId}`,
        `ViewViewTemplate?templateid=${validId}`, `ViewAddEditTemplate?templateid=${validId}&opentext=1`]) {
        const response = await go(page, action);
        h.assert(response.ok(), `${action} failed with HTTP ${response.status()}`);
        await h.assertNotErrorPage(page, action);
        h.assert(await page.locator(authoringControls).count() === 0, `${action} offered template authoring controls`);
        h.assert(await page.locator('#refusedReportTemplates').count() === 0, 'A non-author saw the policy notice');
      }
      await configuration(page, validId);
      await fillReport(page);
      await submit(page, runButton(page));
      await page.locator('#report2 tbody tr', {hasText: marker}).waitFor();
      h.assert(await page.locator(authoringControls).count() === 0, 'The result offered template authoring controls');

      const snapshot = () => sql.rows(`SELECT templateid,templatedescription,templatesql,templatexml
        FROM reportTemplates WHERE ${own} ORDER BY templateid`);
      const before = snapshot();
      const xmltext = template(titles.valid, 'SELECT 2');
      for (const action of ['add', 'edit', 'delete', 'upload']) {
        const request = {action: action === 'upload' ? 'add' : action, templateid: validId, 'CSRF-TOKEN': token};
        const url = h.appUrl(config.baseUrl, `${route}/${action === 'upload' ? 'uploadTemplates' : 'addEditTemplatesAction'}`);
        const data = action === 'upload' ? {multipart: {...request,
          templateFile: {name: 'report.xml', mimeType: 'text/xml', buffer: Buffer.from(xmltext)}}}
          : {form: action === 'delete' ? request : {...request, xmltext}};
        const response = await context.request.post(url, {...data, maxRedirects: 0});
        try {
          await h.assertRefused(s, {response, table: 'reportTemplates', where: own, before: before.length, label: action});
          h.assert(JSON.stringify(snapshot()) === JSON.stringify(before), `${action} modified stored template data`);
        } finally {
          await response.dispose();
        }
      }
    } finally {
      await context.close();
    }
  });

  await s.step('reporting-account unavailability refuses both report and parameter queries', async () => {
    // Use synthetic fixtures on a disposable deployment. Keep the configured credentials intact.
    const users = sql.rows("SELECT Host, COALESCE(JSON_VALUE(Priv,'$.account_locked'),'false')"
      + " FROM mysql.global_priv WHERE User='carlos_report'");
    h.assert(users.length > 0 && users.every(([host, locked]) => (
      ['localhost', '127.0.0.1', '%'].includes(host) && ['0', 'false'].includes(String(locked).toLowerCase()))),
    'The dedicated fixture reporting account is missing, already locked, or has unexpected hosts');
    const restore = new Set();
    const restoreAccounts = () => {
      for (const account of restore) {
        sql.execute(`ALTER USER ${account} ACCOUNT UNLOCK`);
        restore.delete(account);
      }
    };
    s.cleanup(restoreAccounts);
    const noChoices = storeFixture(`${marker} reporting unavailable`, 'SELECT 1');
    try {
      for (const [host] of users) {
        const account = `'carlos_report'@${q(host)}`;
        restore.add(account);
        sql.execute(`ALTER USER ${account} ACCOUNT LOCK`);
      }
      await configuration(admin, noChoices);
      await submit(admin, runButton(admin));
      await admin.locator('.alert-danger', {hasText: unavailable}).waitFor();
      h.assert(await admin.locator('#report2').count() === 0, 'A report produced rows while the reporting account was locked');
      await configuration(admin, validId);
      await admin.locator('h3', {hasText: unavailable}).waitFor();
      h.assert(await admin.locator('#p').count() === 0, 'A parameter query produced choices while the reporting account was locked');
    } finally {
      restoreAccounts();
    }
    await configuration(admin, validId);
    await fillReport(admin);
    await submit(admin, runButton(admin));
    await admin.locator('#report2 tbody tr', {hasText: marker}).waitFor();
  });
}

if (require.main === module) {
  runWorkflow(name, workflow, {openMaster: false, preflightConfig() {
    h.assert(process.env.CARLOS_DISPOSABLE_HOST === 'true', 'Use CARLOS_DISPOSABLE_HOST=true on a disposable test installation');
  }});
}
