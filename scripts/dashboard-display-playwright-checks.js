#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * User path: Schedule > Dashboard (#dashboardList) > <owned dashboard> > indicator
 * refresh > "options" > Indicator Info / Drill Down > Master Record > E-Chart,
 * Export, Actions > Assign Tickler and
 * Add To Disease Registry > Dashboard (back).
 *
 * Asserts the indicator panel's plotted counts (DisplayIndicator) equal the same
 * counts computed by SQL for the owned scope, the drilldown table (DrilldownDisplay)
 * lists exactly the owned patients with their stored status, the Export
 * (ExportResults) downloads CSV bytes equal to the SQL rows, the drilldown bulk
 * actions (AssignTickler, BulkPatientAction) write tickler/dxresearch rows only for
 * the checked owned patients, and the mutators refuse GET. Checks each loading
 * spinner during refresh and the list after saving. The print overlap assertion
 * (#6932) runs last, separately from all other dashboard checks.
 *
 * Fixtures: no dashboard ships with the demo data, so this display check seeds
 * its dashboard and indicator template by SQL. Dashboard administration is covered
 * by dashboard-manager-playwright-checks.js. A throwaway login (lib/throwaway-login-fixture.js)
 * holds per-provider _dashboardDisplay/_dashboardDrilldown/_dashboardManager grants
 * (no role holds them on the demo data); its three FAKE- patients are the
 * indicator's whole "loggedInProvider" scope. Cleanup removes the grants, the
 * dashboard, the template, the ticklers/dxresearch/messages written for the owned
 * patients, the patients and the login, and asserts they are gone.
 *
 * Coverage plan: dashboard-display (Schedule top bar > Dashboard).
 */
const fs = require('node:fs');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');
const { openChart, waitForNavbars } = require('./echart-navbar-modules-playwright-checks');
const { releaseChartLocks } = require('./lib/chart-lock-cleanup');

const TIMEOUT = 20000;
const GRANTS = [['_dashboardDisplay', 'x'], ['_dashboardDrilldown', 'x'], ['_dashboardManager', 'w'], ['_dashboardChgUser', 'r']];
const DX_CODE = '250';

/** Bootstrap focuses the dialog after its transition; type only after that native event. */
async function openTicklerModal(page, trigger) {
  await page.locator('#assignTickler').evaluate(modal => {
    modal.dataset.playwrightTicklerShown = 'false';
    modal.addEventListener('shown.bs.modal', () => { modal.dataset.playwrightTicklerShown = 'true'; }, { once: true });
  });
  const result = await trigger();
  await page.waitForFunction(() => document.getElementById('assignTickler').dataset.playwrightTicklerShown === 'true',
    null, { timeout: TIMEOUT });
  return result;
}

/** Build an indicator scoped to the current owned provider, with the run marker identifying its UI and stored metadata. */
function templateXml(marker) {
  const scope = "FROM demographic d WHERE d.provider_no = '${provider}'";
  return `<?xml version="1.0" encoding="UTF-8"?>
<indicatorTemplateXML>
  <author>CARLOS EMR Playwright</author>
  <uid></uid>
  <heading>
    <category>${marker} Category</category>
    <subCategory>${marker} Owned patients</subCategory>
    <name>${marker} Patient status</name>
    <definition>${marker} patients of the logged-in provider by status</definition>
    <framework>CARLOS EMR</framework>
    <frameworkVersion>01-01-2026</frameworkVersion>
    <notes>Synthetic indicator owned by one check run</notes>
  </heading>
  <indicatorQuery>
    <version>01-01-2026</version>
    <params><parameter id="provider" name="provider_no" value="loggedInProvider" /></params>
    <query>SELECT SUM(IF(d.patient_status = 'AC', 1, 0)) AS "Active", SUM(IF(d.patient_status = 'AC', 0, 1)) AS "Not active" ${scope}</query>
  </indicatorQuery>
  <drillDownQuery>
    <version>01-01-2026</version>
    <params><parameter id="provider" name="provider_no" value="loggedInProvider" /></params>
    <displayColumns>
      <column id="demographic" name="d.demographic_no" title="Patient Id" primary="true" />
      <column id="lastName" name="d.last_name" title="Last Name" primary="false" />
      <column id="status" name="d.patient_status" title="Status" primary="false" />
    </displayColumns>
    <exportColumns>
      <column id="demographic" name="d.demographic_no" title="Patient Id" primary="true" />
      <column id="lastName" name="d.last_name" title="Last Name" primary="false" />
      <column id="status" name="d.patient_status" title="Status" primary="false" />
    </exportColumns>
    <drillDownActions>
      <action id="tickler" name="Assign Tickler" />
      <action id="dxUpdate" name="Add To Disease Registry" value="${DX_CODE}" />
      <action id="demoExcl" name="Exclude Patients" />
    </drillDownActions>
    <query>SELECT d.* ${scope} ORDER BY d.demographic_no</query>
  </drillDownQuery>
</indicatorTemplateXML>`;
}

/** Qualify native dashboard reads and Tickler saves using owned indicators/patients, retaining deferred failures until cleanup. */
async function workflow(s) {
  const { sql, marker, recorder } = s;
  const M = h.sqlString(marker);
  const fixture = throwawayLoginFixture({ sql, marker, provider: s.provider, testUser: s.config.testUser });
  s.cleanup(() => fixture.cleanup());
  // Keep the fixture's exact sixteen-hex marker grammar while giving window B a distinct owner.
  const otherMarker = marker.slice(0, -1) + (parseInt(marker.slice(-1), 16) ^ 1).toString(16);
  const otherFixture = throwawayLoginFixture({ sql, marker: otherMarker, provider: s.provider, testUser: s.config.testUser });
  s.cleanup(() => otherFixture.cleanup());
  const patients = [];
  let dashboardId;
  let indicatorId;
  s.cleanup(() => {
    // fixture.create() failed before choosing a provider number: nothing below
    // was created, and an empty provider_no/roleUserGroup would match shared rows.
    if (!fixture.providerNo) return;
    const P = h.sqlString(fixture.providerNo);
    const owned = patients.length ? patients.join(',') : '0';
    // A bulk change made in window B also reports to the provider shown there, the second login, so
    // the run's messages are those addressed to either login.
    const recipients = [fixture.providerNo, otherFixture.providerNo].filter(Boolean).map(h.sqlString).join(',');
    const ownedMessages = `SELECT message FROM messagelisttbl WHERE provider_no IN (${recipients})`;
    // Child rows are verified by the parent ids captured before the parents are deleted;
    // a subquery through the deleted tickler/messagelisttbl rows would always count zero.
    const ticklerIds = sql.value(`SELECT GROUP_CONCAT(tickler_no) FROM tickler WHERE demographic_no IN (${owned})`) || '0';
    const messageIds = sql.value(`SELECT GROUP_CONCAT(message) FROM messagelisttbl WHERE provider_no IN (${recipients})`) || '0';
    sql.execute([
      `DELETE FROM tickler_update WHERE tickler_no IN (SELECT tickler_no FROM tickler WHERE demographic_no IN (${owned}))`,
      `DELETE FROM tickler_comments WHERE tickler_no IN (SELECT tickler_no FROM tickler WHERE demographic_no IN (${owned}))`,
      `DELETE FROM tickler_link WHERE tickler_no IN (SELECT tickler_no FROM tickler WHERE demographic_no IN (${owned}))`,
      `DELETE FROM tickler WHERE demographic_no IN (${owned})`,
      `DELETE FROM casemgmt_note_lock WHERE demographic_no IN (${owned})`,
      `DELETE FROM casemgmt_tmpsave WHERE demographic_no IN (${owned})`,
      `DELETE FROM dxresearch WHERE demographic_no IN (${owned})`,
      `DELETE FROM msgDemoMap WHERE messageID IN (SELECT * FROM (${ownedMessages}) m)`,
      `DELETE FROM messagetbl WHERE messageid IN (SELECT * FROM (${ownedMessages}) m)`,
      `DELETE FROM messagelisttbl WHERE provider_no IN (${recipients})`,
      `DELETE FROM indicatorTemplate WHERE name LIKE ${h.sqlString(marker + '%')}`,
      `DELETE FROM dashboard WHERE name=${M}`,
      `DELETE FROM secObjPrivilege WHERE roleUserGroup=${P} AND objectName IN (${GRANTS.map(g => h.sqlString(g[0])).join(',')})`,
      `DELETE FROM demographicExt WHERE demographic_no IN (${owned})`,
      `DELETE FROM demographicArchive WHERE demographic_no IN (${owned})`,
      `DELETE FROM demographic WHERE demographic_no IN (${owned}) AND last_name=${M}`,
    ].join(';'));
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM tickler_update WHERE tickler_no IN (${ticklerIds}))
      + (SELECT COUNT(*) FROM tickler_comments WHERE tickler_no IN (${ticklerIds}))
      + (SELECT COUNT(*) FROM tickler_link WHERE tickler_no IN (${ticklerIds}))
      + (SELECT COUNT(*) FROM tickler WHERE demographic_no IN (${owned}) OR tickler_no IN (${ticklerIds}))
      + (SELECT COUNT(*) FROM casemgmt_note_lock WHERE demographic_no IN (${owned}))
      + (SELECT COUNT(*) FROM casemgmt_tmpsave WHERE demographic_no IN (${owned}))
      + (SELECT COUNT(*) FROM dxresearch WHERE demographic_no IN (${owned}))
      + (SELECT COUNT(*) FROM msgDemoMap WHERE messageID IN (${messageIds}))
      + (SELECT COUNT(*) FROM messagetbl WHERE messageid IN (${messageIds}))
      + (SELECT COUNT(*) FROM messagelisttbl WHERE provider_no IN (${recipients}))
      + (SELECT COUNT(*) FROM indicatorTemplate WHERE name LIKE ${h.sqlString(marker + '%')})
      + (SELECT COUNT(*) FROM dashboard WHERE name=${M})
      + (SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup=${P})
      + (SELECT COUNT(*) FROM demographicExt WHERE demographic_no IN (${owned}))
      + (SELECT COUNT(*) FROM demographicArchive WHERE demographic_no IN (${owned}))
      + (SELECT COUNT(*) FROM demographic WHERE demographic_no IN (${owned}))`) === '0',
    'Owned dashboard fixtures were not all removed');
  });

  fixture.create();
  const P = h.sqlString(fixture.providerNo);
  for (const [object, right] of GRANTS) {
    sql.execute(`INSERT INTO secObjPrivilege (roleUserGroup,objectName,privilege,priority,provider_no)
      VALUES (${P},${h.sqlString(object)},${h.sqlString(right)},0,${h.sqlString(s.provider)})`);
  }
  for (const [first, status] of [['Alpha', 'AC'], ['Bravo', 'AC'], ['Charlie', 'IN']]) {
    const id = sql.value(`INSERT INTO demographic (last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,
      patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate)
      VALUES (${M},${h.sqlString(first)},'1980','01','02','F',${h.sqlString(status)},${P},'ON','ON','NR',NOW()); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), 'A synthetic dashboard patient was not created');
    patients.push(id);
  }
  otherFixture.create();
  const otherPatients = [];
  for (const [first, status] of [['Window B active', 'AC'], ['Window B inactive', 'IN']]) {
    const id = sql.value(`INSERT INTO demographic (last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,
      patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate)
      VALUES (${M},${h.sqlString(first)},'1980','01','02','F',${h.sqlString(status)},${h.sqlString(otherFixture.providerNo)},'ON','ON','NR',NOW()); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), 'A second-window synthetic patient was not created');
    patients.push(id); otherPatients.push(id);
  }
  dashboardId = sql.value(`INSERT INTO dashboard (name,description,creator,edited,active,locked)
    VALUES (${M},'Synthetic dashboard',${P},NOW(),1,0); SELECT LAST_INSERT_ID()`);
  indicatorId = sql.value(`INSERT INTO indicatorTemplate (dashboardId,name,category,subCategory,framework,frameworkVersion,
      definition,notes,template,active,locked,shared)
    VALUES (${dashboardId},${h.sqlString(marker + ' Patient status')},${h.sqlString(marker + ' Category')},
      ${h.sqlString(marker + ' Owned patients')},'CARLOS EMR','2026-01-01','Synthetic','Synthetic',
      ${h.sqlString(templateXml(marker))},1,0,0); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(dashboardId) && /^[1-9]\d*$/.test(indicatorId), 'The dashboard fixture was not created');
  const clinicIndicators = ['all', '%'].map(alias => {
    const name = `${marker} Clinic ${alias}`;
    // Even the clinic-wide default is restricted to this run's five owned IDs.
    const template = templateXml(marker)
      .replaceAll('value="loggedInProvider"', `value="${alias}"`)
      .replaceAll("WHERE d.provider_no = '${provider}'",
        "WHERE d.provider_no LIKE '${provider}' AND d.demographic_no IN (" + patients.join(',') + ')')
      .replaceAll(`${marker} Patient status`, name)
      // In the places IndicatorXMLTemplateSchema.xsd gives them: the label after the heading's name,
      // the shared set name after the drilldown query.
      .replace('</name>', `</name><metricLabel>${marker} Shared ${alias}</metricLabel>`)
      .replace('</indicatorTemplateXML>',
        `<sharedMetricSetName>${marker} Shared ${alias}</sharedMetricSetName></indicatorTemplateXML>`);
    const id = sql.value(`INSERT INTO indicatorTemplate (dashboardId,name,category,subCategory,framework,frameworkVersion,
        definition,notes,template,active,locked,shared)
      VALUES (${dashboardId},${h.sqlString(name)},${h.sqlString(marker + ' Category')},
        ${h.sqlString(marker + ' Owned patients')},'CARLOS EMR','2026-01-01','Synthetic','Synthetic',
        ${h.sqlString(template)},1,0,${alias === 'all' ? 1 : 0}); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), 'A clinic-default indicator was not created');
    return {id, alias};
  });

  const ctx = await h.newContext(s.context.browser(), s.config);
  ctx.setDefaultTimeout(TIMEOUT);
  ctx.on('page', page => h.wireStrictPage(page, 'dashboard-user', recorder));
  const schedule = await h.login(ctx, { ...s.config, testUser: fixture.username }, recorder, { label: 'dashboard-schedule' });
  const [alpha, bravo, charlie] = patients;
  let dashboard;
  let plotted;
  let bulkToken;
  const missingPatient = '2147483647';
  h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${missingPatient}`) === '0',
    'The nonexistent-patient test ID is already in use');

  // Keep earlier dashboard failures separate from the final print regression.
  const defects = [];
  function deferFailure(label, urlPattern, status, description) {
    const index = recorder.badResponses.findIndex(entry => entry.label === label && entry.status === status && urlPattern.test(entry.url));
    if (index < 0) return false;
    recorder.badResponses.splice(index, 1);
    for (let i = recorder.consoleIssues.length - 1; i >= 0; i--) {
      const entry = recorder.consoleIssues[i];
      if (entry.label === label && urlPattern.test(entry.location.url || '') && entry.text.includes(`status of ${status} (`)) {
        recorder.consoleIssues.splice(i, 1);
      }
    }
    if (description) defects.push(description);
    return true;
  }
  function deferConsole(label, pattern, description) {
    const matched = recorder.consoleIssues.filter(entry => entry.label === label && pattern.test(entry.text));
    if (!matched.length) return false;
    recorder.consoleIssues.splice(0, recorder.consoleIssues.length, ...recorder.consoleIssues.filter(entry => !matched.includes(entry)));
    if (description) defects.push(description);
    return true;
  }
  async function eventually(query, expected, timeout = 8000) {
    const deadline = Date.now() + timeout;
    do {
      if (sql.value(query) === expected) return true;
      await new Promise(resolve => setTimeout(resolve, 200));
    } while (Date.now() < deadline);
    return false;
  }
  async function openDashboard(label) {
    await schedule.locator('#dashboardList .dashboardBtn').hover();
    const link = schedule.locator('#dashboardList .dashboardDropdown a', { hasText: marker });
    h.assert(await link.count() === 1, 'The Dashboard menu does not list the owned dashboard exactly once');
    const page = await ui.clickOpensPopup(schedule, link, { context: ctx, recorder, label, timeout: TIMEOUT });
    await page.waitForLoadState('load');
    h.assert((await page.locator('.dashboardHeading h2').innerText()).trim() === marker, 'The dashboard window shows another dashboard');
    return page;
  }
  // The Dashboard menu opens every dashboard into one named window, newWindow(url, 'dashboard'):
  // while that window is open, choosing a dashboard again loads it there and opens no other. The
  // first window comes from the menu; a step that needs another window beside it opens the address
  // the menu opens in a new window of the same login, as a user's second window would be.
  async function openAnotherDashboardWindow(label) {
    const link = schedule.locator('#dashboardList .dashboardDropdown a', { hasText: marker });
    const target = /^newWindow\('([^']+)','dashboard'\)$/.exec((await link.getAttribute('onclick')) || '');
    h.assert(target, 'The Dashboard menu no longer opens the owned dashboard in its named window');
    const page = await ctx.newPage();
    h.wireStrictPage(page, label, recorder);
    const response = await page.goto(new URL(target[1], schedule.url()).href, { waitUntil: 'load' });
    h.assert(response && response.status() === 200, 'The dashboard address the menu opens was refused');
    await h.assertNotErrorPage(page, label);
    h.assert((await page.locator('.dashboardHeading h2').innerText()).trim() === marker, 'The dashboard window shows another dashboard');
    return page;
  }
  // The panel writes each count as the database returns it (a SUM is a decimal, so 3 arrives as 3.0):
  // compare the plotted values, not their spelling.
  async function plotsOn(page, id) {
    return JSON.stringify(JSON.parse(await page.locator(`#graphPlots_${id}`).inputValue()));
  }
  async function drillDown(page, targetId = indicatorId) {
    await page.locator(`#indicatorId_${targetId} .indicatorPanelContainer`).waitFor();
    await page.locator(`#indicatorId_${targetId} .dropdown-toggle`).click();
    const [response] = await Promise.all([
      page.waitForResponse(r => /\/web\/dashboard\/display\/DrilldownDisplay$/.test(new URL(r.url()).pathname)
        && r.request().method() === 'POST' && r.request().resourceType() === 'document'),
      page.locator(`#getDrilldown_${targetId}`).click(),
    ]);
    await page.waitForLoadState('load');
    return response;
  }
  const ownedRows = () => sql.rows(`SELECT demographic_no,last_name,patient_status FROM demographic WHERE provider_no=${P} ORDER BY demographic_no`);
  async function assertDrilldownRows() {
    const rows = dashboard.locator('#drilldownTable tbody tr');
    await rows.first().waitFor();
    const shown = await rows.evaluateAll(items => items.map(row => {
      const link = row.querySelector('a[title="Open Patient File"]');
      return [row.querySelector('input.patientChecked').id, row.cells[3].textContent.trim(),
        row.cells[4].textContent.trim(), link && new URL(link.href).searchParams.get('demographic_no')];
    }));
    const expected = ownedRows().map(row => [...row, row[0]]);
    h.assert(JSON.stringify(shown.sort()) === JSON.stringify(expected.sort()),
      'The drilldown patients, statuses or Master Record links differ from the owned SQL rows');
  }

  await s.step('the Dashboard menu lists the owned dashboard and opens it in a window', async () => {
    dashboard = await openDashboard('dashboard-display');
    h.assert(await dashboard.locator('.categoryPanel .card-header', { hasText: `${marker} Category` }).count() === 1,
      'The owned indicator category panel is missing');
  });

  await s.step('the indicator panel plots the owned-scope counts SQL computes', async () => {
    const panel = dashboard.locator(`#indicatorId_${indicatorId} .indicatorPanelContainer`);
    await panel.waitFor();
    h.assert((await panel.locator('.indicatorHeading').innerText()).trim() === `${marker} Patient status`, 'The indicator heading is wrong');
    plotted = await dashboard.locator(`#graphPlots_${indicatorId}`).inputValue();
    const plots = JSON.parse(plotted);
    const [[active, inactive]] = sql.rows(`SELECT SUM(patient_status='AC'),SUM(patient_status<>'AC') FROM demographic WHERE provider_no=${P}`);
    h.assert(JSON.stringify(plots) === JSON.stringify([[['Active', Number(active)], ['Not active', Number(inactive)]]]),
      'Indicator counts differ from the owned-scope SQL counts');
    h.assert(await dashboard.locator(`#graphCanvas_${indicatorId}`).evaluate(c => c.width > 0 && c.height > 0), 'The indicator chart was not drawn');
  });

  await s.step('Refresh shows a loading spinner for each pending indicator and restores its chart', async () => {
    const ids = [indicatorId, ...clinicIndicators.map(item => item.id)];
    const wrappers = ids.map(id => dashboard.locator(`#indicatorId_${id}`));
    const waitForPanels = () => Promise.all(wrappers.map(wrapper => wrapper.locator('.indicatorPanelContainer').waitFor()));
    await waitForPanels();
    // Refresh submits the page again. Read the server-rendered placeholders before the
    // panel requests can complete, without delaying or intercepting the real responses.
    await dashboard.addInitScript(() => {
      document.addEventListener('DOMContentLoaded', () => {
        window.loadingIndicators = Array.from(document.querySelectorAll('.indicatorWrapper'))
          .filter(wrapper => wrapper.querySelector('.fa-spin')?.getClientRects().length
            && wrapper.innerText.includes('Loading...'))
          .map(wrapper => wrapper.id);
      }, { once: true });
    });
    await ui.clickAndAwaitReload(dashboard, dashboard.locator('.reloadDashboardBtn'));
    const loading = await dashboard.evaluate(() => window.loadingIndicators);
    h.assert(ids.every(id => loading.includes('indicatorId_' + id)),
      'An indicator did not show its spinner and loading text on refresh');
    await waitForPanels();
    for (const wrapper of wrappers) {
      h.assert(await wrapper.locator('.fa-spin').count() === 0 && !(await wrapper.innerText()).includes('Loading...'),
        'A loading placeholder remained after its indicator arrived');
    }
    h.assert(await dashboard.locator(`#graphPlots_${indicatorId}`).inputValue() === plotted,
      'Refreshing changed the owned indicator counts');
  });

  await s.step('all and wildcard template defaults survive native drilldown and CSV until a provider is explicitly chosen', async () => {
    for (const {id, alias} of clinicIndicators) {
      const page = await openAnotherDashboardWindow('dashboard-clinic-default-' + alias);
      try {
        await page.locator(`#graphPlots_${id}`).waitFor({ state: 'attached' });
        h.assert(await page.locator('#dashboardProviderNo').inputValue() === '', 'A heading became an explicit provider override');
        h.assert(await plotsOn(page, id) === JSON.stringify([[['Active', 3], ['Not active', 2]]]),
          'A clinic-wide template default was narrowed to the logged-in provider');
        h.assert((await drillDown(page, id)).status() === 200, 'Clinic-default drilldown was refused');
        h.assert(await page.locator('#dashboardProviderNo').inputValue() === '', 'Drilldown replaced the template default');
        const shown = await page.locator('#drilldownTable input.patientChecked').evaluateAll(inputs => inputs.map(input => input.id).sort());
        h.assert(JSON.stringify(shown) === JSON.stringify([...patients].sort()), 'Clinic-default drilldown lost owned patients');
        const outcome = await ui.clickDownloadsOrOpens(page, page.locator(`#exportResults_${id}`),
          { context: ctx, recorder, label: 'dashboard-clinic-export-' + alias, timeout: TIMEOUT });
        h.assert(outcome.kind === 'download', 'Clinic-default CSV did not download');
        const expected = sql.rows(`SELECT demographic_no,last_name,patient_status FROM demographic
          WHERE demographic_no IN (${patients.join(',')}) ORDER BY demographic_no`);
        h.assert(fs.readFileSync(await outcome.download.path(), 'utf8') ===
          ['Patient Id,Last Name,Status', ...expected.map(row => row.join(','))].join('\n') + '\n',
          'Clinic-default CSV narrowed the template scope');
        await ui.clickAndAwaitReload(page, page.locator('.backtoDashboardBtn'),
          { label: 'return to clinic-default dashboard', timeout: TIMEOUT });
        await page.locator('#providerNo').selectOption(otherFixture.providerNo);
        await ui.clickAndAwaitReload(page, page.locator('input[type="submit"][value="Change Dashboard Provider"]'),
          { label: 'explicitly override clinic-default provider', timeout: TIMEOUT });
        await page.locator(`#graphPlots_${id}`).waitFor({ state: 'attached' });
        h.assert(await page.locator('#dashboardProviderNo').inputValue() === otherFixture.providerNo, 'The explicit selection was lost');
        h.assert(await plotsOn(page, id) === JSON.stringify([[['Active', 1], ['Not active', 1]]]),
          'The explicit provider selection did not override the clinic-wide default');
      } finally { await page.close(); }
    }
  });

  await s.step('two windows of one login keep their provider-specific lists, exports and exclusions after switching the second window', async () => {
    const other = await openAnotherDashboardWindow('dashboard-window-b');
    const shownRows = async page => page.locator('#drilldownTable tbody tr').evaluateAll(rows => rows.map(row =>
      [row.querySelector('input.patientChecked').id, row.cells[3].textContent.trim(), row.cells[4].textContent.trim()]));
    async function verifyExport(page, expectedRows, label) {
      const outcome = await ui.clickDownloadsOrOpens(page, page.locator(`#exportResults_${indicatorId}`),
        { context: ctx, recorder, label, timeout: TIMEOUT });
      h.assert(outcome.kind === 'download', 'The window export did not download a file');
      const expected = ['Patient Id,Last Name,Status', ...expectedRows.map(row => row.join(','))].join('\n') + '\n';
      h.assert(fs.readFileSync(await outcome.download.path(), 'utf8') === expected, 'A window exported another provider scope');
    }
    try {
      await other.locator('#providerNo').selectOption(otherFixture.providerNo);
      await ui.clickAndAwaitReload(other, other.locator('input[type="submit"][value="Change Dashboard Provider"]'),
        { label: 'select second dashboard provider', timeout: TIMEOUT });
      await other.locator(`#graphPlots_${indicatorId}`).waitFor({ state: 'attached' });
      h.assert((await other.locator(`#graphPlots_${indicatorId}`).inputValue()) !== plotted,
        'The second window did not render its distinct owned provider counts');
      h.assert((await drillDown(dashboard)).status() === 200, 'The first window drilldown was refused');
      h.assert(JSON.stringify((await shownRows(dashboard)).sort()) === JSON.stringify(ownedRows().sort()),
        'Changing the second window mixed its patients into the first window');
      await verifyExport(dashboard, ownedRows(), 'dashboard-window-a-export');
      h.assert((await drillDown(other)).status() === 200, 'The second window drilldown was refused');
      const expectedOther = sql.rows(`SELECT demographic_no,last_name,patient_status FROM demographic
        WHERE demographic_no IN (${otherPatients.join(',')}) ORDER BY demographic_no`);
      h.assert(JSON.stringify((await shownRows(other)).sort()) === JSON.stringify([...expectedOther].sort()),
        'The second window did not retain its own patient list');
      await verifyExport(other, expectedOther, 'dashboard-window-b-export');
      await other.locator(`input.patientChecked[id="${otherPatients[0]}"]`).check();
      await other.locator('#actionMenuLink').click();
      await other.locator('#excludePatientsChecked').click();
      await other.locator('#modalConfirmPatientExclusion').waitFor({ state: 'visible' });
      const excluded = other.waitForResponse(response => /\/web\/dashboard\/display\/BulkPatientAction$/.test(new URL(response.url()).pathname)
        && response.request().method() === 'POST');
      await other.locator('#confirmPatientExclusion').click();
      h.assert((await excluded).status() === 200, 'The second window exclusion was refused');
      const identifier = `${marker} Patient status|${marker} Category|${marker} Owned patients`;
      const exclusion = `SELECT COUNT(*) FROM demographicExt WHERE demographic_no=${otherPatients[0]}
        AND key_val='excludeIndicator' AND value=${h.sqlString(identifier)}`;
      h.assert(sql.value(exclusion + ` AND provider_no=${h.sqlString(otherFixture.providerNo)}`) === '1',
        'The second window exclusion did not retain its selected provider');
      h.assert(sql.value(exclusion + ` AND provider_no=${P}`) === '0',
        'The second window exclusion was filed under the first window provider');
    } finally { await other.close(); }
    await ui.clickAndAwaitReload(dashboard, dashboard.locator('.backtoDashboardBtn'),
      { label: 'return first window to its dashboard', timeout: TIMEOUT });
    await dashboard.locator(`#graphPlots_${indicatorId}`).waitFor({ state: 'attached' });
    h.assert(await dashboard.locator(`#graphPlots_${indicatorId}`).inputValue() === plotted,
      'Returning to the first dashboard inherited another window provider');
  });

  await s.step('shared whole metrics and slices retain their displayed provider in the native export form and return navigation', async () => {
    const expectedRows = sql.rows(`SELECT demographic_no,last_name,patient_status FROM demographic
      WHERE demographic_no IN (${otherPatients.join(',')}) ORDER BY demographic_no`);
    for (const {id, alias} of clinicIndicators) {
      const page = await openAnotherDashboardWindow('dashboard-shared-' + alias);
      try {
        // This is the supported callback/bookmark from the external shared dashboard. All
        // metric templates, providers and patients belong to this run; the external service
        // is not contacted. Export and Dashboard use the page's real controls afterwards.
        const params = new URLSearchParams({method: 'getDrilldownBySharedMetricSetName',
          sharedMetricSetName: `${marker} Shared ${alias}`, providerNo: otherFixture.providerNo});
        if (alias === '%') params.set('sharedMetricSetLable', `${marker} Shared ${alias}`);
        const response = await page.goto(h.appUrl(s.config.baseUrl,
          '/web/dashboard/display/DrilldownDisplay?' + params), {waitUntil: 'domcontentloaded'});
        h.assert(response.status() === 200, 'The owned shared drilldown was refused');
        await h.assertNotErrorPage(page, 'owned shared drilldown');
        h.assert(await page.locator('#dashboardProviderNo').inputValue() === otherFixture.providerNo,
          'The shared drilldown did not retain its validated provider');
        const shown = await page.locator('#drilldownTable input.patientChecked').evaluateAll(inputs => inputs.map(input => input.id).sort());
        h.assert(JSON.stringify(shown) === JSON.stringify([...otherPatients].sort()), 'The shared drilldown lists another provider scope');
        const outcome = await ui.clickDownloadsOrOpens(page, page.locator(`#exportResults_${id}`),
          {context: ctx, recorder, label: 'dashboard-shared-export-' + alias, timeout: TIMEOUT});
        h.assert(outcome.kind === 'download', 'The shared export did not download a file');
        const expected = ['Patient Id,Last Name,Status', ...expectedRows.map(row => row.join(','))].join('\n') + '\n';
        h.assert(fs.readFileSync(await outcome.download.path(), 'utf8') === expected,
          'The shared export fell back to the template default instead of the displayed provider');
        await ui.clickAndAwaitReload(page, page.locator('.backtoDashboardBtn'),
          {label: 'return from the shared drilldown', timeout: TIMEOUT});
        h.assert(await page.locator('#dashboardProviderNo').inputValue() === otherFixture.providerNo,
          'Returning from the shared drilldown lost the selected provider');
      } finally {await page.close();}
    }
  });

  await s.step('Indicator Info shows the stored definition', async () => {
    await dashboard.locator(`#indicatorId_${indicatorId} .dropdown-toggle`).click();
    await dashboard.locator(`#indicatorId_${indicatorId} .dropdown-menu a`, { hasText: 'Indicator Info' }).click();
    const modal = dashboard.locator(`#indicatorInfo_${indicatorId}`);
    await modal.waitFor({ state: 'visible' });
    h.assert((await modal.locator('.modal-body').innerText()).includes(`${marker} patients of the logged-in provider by status`),
      'Indicator Info does not show the stored definition');
    await modal.locator('.modal-footer button', { hasText: 'Close' }).click();
    await modal.waitFor({ state: 'hidden' });
  });

  await s.step('Drill Down lists exactly the owned patients with their stored status', async () => {
    const response = await drillDown(dashboard);
    h.assert(response.status() === 200, `Drill Down answered HTTP ${response.status()}`);
    await assertDrilldownRows();
  });

  let printOverlap;
  await s.step('the owned drilldown report heading is present in print media', async () => {
    const heading = dashboard.locator('.content h3', { hasText: `${marker} Patient status` });
    const nav = dashboard.locator('nav.navbar');
    await nav.waitFor();
    await dashboard.emulateMedia({ media: 'print' });
    try {
      await dashboard.evaluate(() => document.fonts.ready);
      const title = await heading.boundingBox();
      h.assert(title && title.width > 0 && title.height > 0, 'The print layout lost the drilldown report heading');
      // A print stylesheet may hide the navigation entirely. Otherwise its visible area must clear the title.
      const bar = await nav.boundingBox();
      const across = bar && bar.x < title.x + title.width && title.x < bar.x + bar.width;
      printOverlap = across ? Math.max(0, Math.min(bar.y + bar.height, title.y + title.height)
        - Math.max(bar.y, title.y)) : 0;
    } finally {
      await dashboard.emulateMedia({ media: 'screen' });
    }
  });

  await s.step('Open Patient File opens the selected Master Record and its E-Chart', async () => {
    const row = dashboard.locator('#drilldownTable tbody tr').filter({
      has: dashboard.locator(`input.patientChecked[id="${alpha}"]`),
    });
    const master = await ui.clickOpensPopup(dashboard, row.locator('a[title="Open Patient File"]'),
      { context: ctx, recorder, label: 'dashboard-master', timeout: TIMEOUT });
    let chart;
    try {
      h.assert(new URL(master.url()).searchParams.get('demographic_no') === alpha,
        'Open Patient File opened the wrong Master Record');
      chart = await openChart(ctx, master, recorder, TIMEOUT);
      await waitForNavbars(chart, TIMEOUT);
      const text = await chart.locator('body').innerText();
      h.assert(new URL(chart.url()).searchParams.get('demographicNo') === alpha
        && text.includes(marker) && /\bAlpha\b/i.test(text), 'The E-Chart does not identify the selected patient');
    } finally {
      if (chart && !chart.isClosed()) {
        await releaseChartLocks(ctx, s.config.baseUrl, [chart]);
        await chart.close();
      }
      if (!master.isClosed()) await master.close();
    }
  });

  await s.step('Export downloads CSV bytes equal to the owned SQL rows', async () => {
    const outcome = await ui.clickDownloadsOrOpens(dashboard, dashboard.locator(`#exportResults_${indicatorId}`),
      { context: ctx, recorder, label: 'dashboard-export', timeout: TIMEOUT });
    h.assert(outcome.kind === 'download', 'Export did not download a file');
    const csv = fs.readFileSync(await outcome.download.path(), 'utf8');
    const expected = ['Patient Id,Last Name,Status', ...ownedRows().map(row => row.join(','))].join('\n') + '\n';
    h.assert(csv === expected, 'The exported CSV differs from the owned SQL rows');
    h.assert(/\.csv$/.test(outcome.download.suggestedFilename()), 'The export is not offered as a .csv file');
  });

  const ticklers = id => `SELECT COUNT(*) FROM tickler WHERE demographic_no=${id} AND message LIKE ${h.sqlString(`%${marker} recall%`)}
    AND status='A' AND priority='High' AND task_assigned_to=${P} AND creator=${P}`;
  let ticklerForm = null;
  await s.step('Actions > Assign Tickler requests the tickler form for exactly the checked owned patients', async () => {
    for (const id of [alpha, bravo]) await dashboard.locator(`input.patientChecked[id="${id}"]`).check();
    await dashboard.locator('#actionMenuLink').click();
    const [request] = await openTicklerModal(dashboard, () => Promise.all([
      dashboard.waitForRequest(r => /\/web\/dashboard\/display\/AssignTickler$/.test(new URL(r.url()).pathname) && r.method() === 'POST'),
      dashboard.locator('#assignTicklerChecked').click(),
    ]));
    h.assert(new URLSearchParams(request.postData() || '').get('demographics') === `${alpha},${bravo}`,
      'The tickler form request does not carry exactly the checked patients');
    const modal = dashboard.locator('#assignTickler');
    await modal.waitFor({ state: 'visible' });
    const form = modal.locator('#ticklerAddForm');
    if (await form.waitFor({ timeout: 5000 }).then(() => true, () => false)) {
      ticklerForm = form;
      return;
    }
    // Each cause seen is recorded; at least one must explain the missing form.
    const doubled = deferFailure('dashboard-display', /\/carlos\/carlos\/web\/dashboard\/display\/AssignTickler/, 404,
      'Drilldown > Actions > Assign Tickler answers HTTP 404 and shows "Request failed": the link href already carries the context path and drilldownDisplayController.js sendData() prepends ctx again');
    if (doubled) deferConsole('dashboard-display', /^Drilldown request failed/, null);
    const purify = deferConsole('dashboard-display', /DOMPurify is required/,
      'Drilldown > Actions > Assign Tickler shows "Unable to display content safely": DrilldownDisplay.jsp does not load DOMPurify');
    h.assert(doubled || purify, 'The Assign Tickler dialog showed no tickler form');
    await modal.locator('.modal-footer button', { hasText: 'Close' }).click();
    await modal.waitFor({ state: 'hidden' });
  });

  if (ticklerForm) {
    await s.step('Assign Tickler saves one tickler per checked owned patient and none for the unchecked one', async () => {
      const form = ticklerForm;
      h.assert(await form.locator('input[name="demographics"]').inputValue() === `${alpha},${bravo}`,
        'The tickler form does not carry exactly the checked patients');
      await form.locator('select[name="ticklerCategoryId"]').selectOption({ index: 0 });
      await form.locator('select[name="taskAssignedTo"]').selectOption(fixture.providerNo);
      await form.locator('select[name="priority"]').selectOption('High');
      // #4423: the pickers must start inside the sanitized modal (DOMPurify strips inline scripts), and
      // the format they produce must be the format the server accepts.
      h.assert(await form.locator('input[name="serviceDate"].flatpickr-input').count() === 1
        && await form.locator('input[name="serviceTime"].flatpickr-input').count() === 1,
        'The Service Date / Time pickers did not start in the Assign Tickler modal');
      await form.locator('textarea[name="messageAppend"]').fill(`${marker} recall`);
      // #4457: use keyboard input, then blur/Enter: setting .value bypasses flatpickr's parser.
      const dateInput = form.locator('input[name="serviceDate"]');
      const timeInput = form.locator('input[name="serviceTime"]');
      const saveRequests = [];
      const trackSave = request => {
        if (/\/web\/dashboard\/display\/AssignTickler$/.test(new URL(request.url()).pathname)
            && new URLSearchParams(request.postData() || '').get('method') === 'saveTickler') saveRequests.push(request);
      };
      dashboard.on('request', trackSave);
      try {
        for (const [field, value, commit] of [
          [dateInput, '31/12/2030', 'Tab'], [dateInput, '12/11/2030', 'Enter'],
          [dateInput, '2030-02-30', 'Tab'], [dateInput, '2030-12-31junk', 'Enter'],
          [dateInput, 'today', 'Tab'], [timeInput, 'today', 'Enter'],
          [timeInput, '25:90', 'Tab'], [timeInput, '10:30garbage', 'Enter'],
        ]) {
          await dateInput.fill('2030-12-31');
          await timeInput.fill('10:30 AM');
          await field.fill('');
          await field.pressSequentially(value);
          await field.press(commit);
          await form.locator('textarea[name="messageAppend"]').click();
          h.assert(await field.inputValue() === value, `Invalid typed value ${value} became ${JSON.stringify(await field.inputValue())}`);
          h.assert((field === dateInput ? /Invalid service date/ : /Invalid service time/)
            .test(await field.evaluate(input => input.validationMessage)),
            `Invalid typed value ${value} has no validation explanation`);
          await dashboard.locator('#saveTicklerBtn').click();
          await dashboard.waitForTimeout(500);
          h.assert(saveRequests.length === 0, `Invalid typed value ${value} reached Save`);
          h.assert(sql.value('SELECT COUNT(*) FROM tickler WHERE demographic_no IN (?, ?)', [alpha, bravo]) === '0',
            'An invalid typed date/time wrote ticklers');
        }
      } finally {
        dashboard.off('request', trackSave);
      }
      // Correct the date through the actual picker and the time by typing; assert
      // their submitted AND stored values below. Keep the calendar walk bounded.
      await dateInput.fill('31/12/2030');
      await dateInput.press('Tab');
      await form.locator('textarea[name="messageAppend"]').click();
      h.assert(await dateInput.inputValue() === '31/12/2030', 'Calendar correction lost the refused date before selection');
      await ui.pickDate(dashboard, dateInput, '2030-12-31',
        { timeout: TIMEOUT, maxMonthSteps: 120 });
      await timeInput.fill('');
      await timeInput.pressSequentially('10:30 AM');
      await timeInput.press('Tab');
      await form.locator('textarea[name="messageAppend"]').fill(`${marker} recall`);
      const invalid = await form.evaluate(element => Object.fromEntries(new FormData(element)));
      // Match the save controller: DOMPurify removes the hidden name="method" field.
      invalid.method = 'saveTickler';
      invalid.serviceDate = '02-30-2030';
      const csrf = await dashboard.locator('input[name="CSRF-TOKEN"]').first().inputValue();
      const rejected = await ctx.request.post(h.appUrl(s.config.baseUrl, '/web/dashboard/display/AssignTickler'),
        {form: invalid, headers: {'CSRF-TOKEN': csrf}, maxRedirects: 0});
      h.assert(rejected.status() === 400 && (await rejected.json()).success === 'false',
        `An impossible service date was not rejected before saving (HTTP ${rejected.status()})`);
      await rejected.dispose();
      h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE demographic_no IN (${alpha},${bravo})`) === '0',
        'An invalid submission wrote ticklers');
      // The valid form below reuses this same receipt after correcting the rejected field.
      const [response] = await Promise.all([
        dashboard.waitForResponse(r => /\/web\/dashboard\/display\/AssignTickler$/.test(new URL(r.url()).pathname) && r.request().method() === 'POST'),
        dashboard.locator('#saveTicklerBtn').click(),
      ]);
      const request = response.request();
      h.assert(Boolean((await request.allHeaders())['csrf-token']
        || new URLSearchParams(request.postData() || '').get('CSRF-TOKEN')), 'The successful tickler save carried no CSRF token');
      h.assert((await response.json()).success === 'true', 'Assign Tickler did not acknowledge the save');
      const submitted = new URLSearchParams(request.postData() || '');
      h.assert(submitted.get('serviceDate') === '2030-12-31' && submitted.get('serviceTime') === '10:30 AM',
        'The selected date/typed time changed before submission');
      h.assert(Boolean(submitted.get('ticklerSubmission')), 'The save has no server-issued operation key');
      const replay = async (body) => ctx.request.post(request.url(), {
        data: body.toString(), headers: {'Content-Type': 'application/x-www-form-urlencoded',
          'CSRF-TOKEN': (await request.allHeaders())['csrf-token'] || submitted.get('CSRF-TOKEN')},
      });
      // Repeat the exact operation concurrently as copied tabs/lost-response retries would.
      const retries = await Promise.all([replay(submitted), replay(submitted)]);
      for (const retry of retries) {
        h.assert(retry.status() === 200 && (await retry.json()).success === 'true', 'An identical retry lost its cached success');
        await retry.dispose();
      }
      const changed = new URLSearchParams(submitted);
      changed.set('messageAppend', `${marker} altered retry`);
      const refused = await replay(changed);
      h.assert(refused.status() === 409, 'An operation key accepted a changed tickler payload');
      await refused.dispose();

      for (const id of [alpha, bravo]) await expectValue(sql, ticklers(id), '1', 'A checked patient did not receive exactly one tickler');
      h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE demographic_no=${charlie}`) === '0', 'The unchecked patient received a tickler');
      h.assert(sql.value(`SELECT DATE_FORMAT(service_date,'%Y-%m-%d %H:%i') FROM tickler WHERE demographic_no=${alpha}`) === '2030-12-31 10:30',
        'The tickler service date/time was not stored as entered');
    });
    await s.step('saving the selected ticklers closes the dialog and returns to the same drilldown list', async () => {
      await dashboard.locator('#assignTickler').waitFor({ state: 'hidden' });
      await assertDrilldownRows();
    });
  }

  if (ticklerForm) await s.step('supported 24-hour and mixed-case AM/PM inputs save their exact intended times', async () => {
    const control=JSON.stringify(sql.rows(`SELECT * FROM tickler WHERE demographic_no IN (${alpha},${bravo}) ORDER BY tickler_no`));
    const controlIds=sql.rows(`SELECT tickler_no FROM tickler WHERE demographic_no IN (${alpha},${bravo}) ORDER BY tickler_no`).flat().join(',');
    for (const [index, [typed, display, stored]] of [
      ['14:30','2:30 PM','14:30'],['10:30 am','10:30 AM','10:30'],['2:30 Pm','2:30 PM','14:30'],
      ['00:00','12:00 AM','00:00'],['23:59','11:59 PM','23:59'],
    ].entries()) {
      await dashboard.locator('#actionMenuLink').click();
      await openTicklerModal(dashboard, () => dashboard.locator('#assignTicklerChecked').click());
      const modal=dashboard.locator('#assignTickler'),form=modal.locator('#ticklerAddForm');await form.waitFor({state:'visible'});
      await form.locator('select[name="ticklerCategoryId"]').selectOption({index:0});
      await form.locator('select[name="taskAssignedTo"]').selectOption(fixture.providerNo);
      await form.locator('select[name="priority"]').selectOption('High');
      await form.locator('input[name="serviceDate"]').fill('2030-12-31');
      const time=form.locator('input[name="serviceTime"]');await time.fill(typed);await time.press('Tab');
      await modal.locator('.modal-header').click();
      h.assert(await time.inputValue()===display,'Supported typed service time was changed incorrectly');
      const stamp=`${marker} supported time ${index}`;
      await form.locator('textarea[name="messageAppend"]').fill(stamp);
      const [response]=await Promise.all([
        dashboard.waitForResponse(r=>r.request().method()==='POST'&&new URL(r.url()).pathname.endsWith('/web/dashboard/display/AssignTickler')),
        dashboard.locator('#saveTicklerBtn').click(),
      ]);
      h.assert(response.status()===200&&(await response.json()).success==='true','A supported time did not receive a complete save acknowledgement');
      await modal.waitFor({state:'hidden'});
      for(const id of [alpha,bravo]) h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE demographic_no=${id}
        AND message=${h.sqlString(' '+stamp)} AND DATE_FORMAT(service_date,'%Y-%m-%d %H:%i')=${h.sqlString('2030-12-31 '+stored)}
        AND creator=${P} AND task_assigned_to=${P} AND priority='High' AND status='A'`)==='1','A supported time stored another patient, recipient, date or time');
      h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE demographic_no=${charlie}`)==='0','A supported time save changed the unchecked patient');
    }
    h.assert(JSON.stringify(sql.rows(`SELECT * FROM tickler WHERE tickler_no IN (${controlIds}) ORDER BY tickler_no`))===control,'Supported time saves changed the original control tasks');
  });

  if (ticklerForm && process.env.TICKLER_DST_GAP_ZONE) await s.step('the configured daylight-saving gap is refused without writes and correction saves the retained draft', async () => {
    const zone=process.env.TICKLER_DST_GAP_ZONE;
    // BC observes permanent daylight time after March 2026. Use its real last
    // spring gap rather than inventing a Vancouver transition in a later year.
    const gapDate=zone==='America/Vancouver'?'2026-03-08':'2030-03-10';
    h.assert(['America/Toronto','America/Vancouver'].includes(zone),'Unsupported DST qualification zone');
    const config=fs.readFileSync('/etc/carlos-emr/carlos-emr.env','utf8');
    h.assert(config.split('\n').filter(line=>line===`CARLOS_TZ="${zone}"`).length===1,'The installed clinic is not configured for the requested DST gap');
    await dashboard.locator('#actionMenuLink').click();
    await openTicklerModal(dashboard, () => dashboard.locator('#assignTicklerChecked').click());
    const modal=dashboard.locator('#assignTickler'),form=modal.locator('#ticklerAddForm');await form.waitFor({state:'visible'});
    await form.locator('select[name="ticklerCategoryId"]').selectOption({index:0});
    await form.locator('select[name="taskAssignedTo"]').selectOption(fixture.providerNo);
    await form.locator('select[name="priority"]').selectOption('High');
    await form.locator('input[name="serviceDate"]').fill(gapDate);
    const time=form.locator('input[name="serviceTime"]');await time.fill('02:30 AM');await time.press('Tab');await modal.locator('.modal-header').click();
    const stamp=`${marker} DST recovered`;await form.locator('textarea[name="messageAppend"]').fill(stamp);
    const snapshot=()=>JSON.stringify(sql.rows(`SELECT * FROM tickler WHERE demographic_no IN (${alpha},${bravo},${charlie}) ORDER BY tickler_no`));
    const initial=snapshot(),mark=failureMark(recorder);
    const dialogs=await h.withExpectedDialogs(dashboard,async()=>{
      const [response]=await Promise.all([
        dashboard.waitForResponse(r=>r.request().method()==='POST'&&new URL(r.url()).pathname.endsWith('/web/dashboard/display/AssignTickler')),
        dashboard.locator('#saveTicklerBtn').click(),
      ]);
      const submitted=new URLSearchParams(response.request().postData());
      h.assert(submitted.get('serviceDate')===gapDate&&submitted.get('serviceTime')==='2:30 AM','DST request did not carry the chosen date and time');
      const body=await response.json();
      h.assert(response.status()===400&&body.success==='false'&&/daylight saving/i.test(body.message),'The nonexistent clinic time was not explicitly refused');
      await dashboard.waitForFunction(()=>document.getElementById('saveTicklerBtn').disabled===false);
    });
    h.assert(dialogs.length===1&&dialogs[0].type==='alert'&&/Nothing was saved.*daylight saving/i.test(dialogs[0].text),'DST refusal was not shown to the user');
    h.assert(await modal.isVisible()&&await form.locator('textarea[name="messageAppend"]').inputValue()===stamp&&await time.inputValue()==='2:30 AM'&&snapshot()===initial,'DST refusal changed tasks or discarded the draft');
    consumeExpectedFailure(recorder,mark,{status:400,path:/\/web\/dashboard\/display\/AssignTickler$/});
    await time.fill('03:30 AM');await time.press('Tab');await modal.locator('.modal-header').click();
    const [saved]=await Promise.all([
      dashboard.waitForResponse(r=>r.request().method()==='POST'&&new URL(r.url()).pathname.endsWith('/web/dashboard/display/AssignTickler')),
      dashboard.locator('#saveTicklerBtn').click(),
    ]);
    h.assert(saved.status()===200&&(await saved.json()).success==='true','Correcting the refused time did not save');await modal.waitFor({state:'hidden'});
    for(const id of [alpha,bravo])h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE demographic_no=${id} AND message=${h.sqlString(' '+stamp)}
      AND DATE_FORMAT(service_date,'%Y-%m-%d %H:%i')=${h.sqlString(gapDate+' 03:30')} AND creator=${P} AND task_assigned_to=${P}`)==='1','Corrected DST time was not saved exactly once for the intended recipient and patient');
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE demographic_no=${charlie}`)==='0','DST recovery changed the unchecked patient');
  });

  const dxRows = id => `SELECT COUNT(*) FROM dxresearch WHERE demographic_no=${id} AND dxresearch_code='${DX_CODE}'
    AND coding_system='icd9' AND status='A' AND providerNo=${P}`;
  await s.step('Add To Disease Registry confirms ICD9 250 and its stored description; the unchecked patient stays unregistered', async () => {
    await dashboard.locator('#actionMenuLink').click();
    await dashboard.locator('#addToDiseaseRegistryChecked').click();
    const modal = dashboard.locator('#modalConfirmAddToDiseaseRegistry');
    await modal.waitFor({ state: 'visible' });
    await modal.locator('#icd9code').filter({ hasText: DX_CODE }).waitFor();
    h.assert((await modal.locator('#icd9description').innerText()).trim()
      === sql.value(`SELECT description FROM icd9 WHERE icd9='${DX_CODE}'`), 'The confirmation shows the wrong ICD9 description');
    const [registryRequest] = await Promise.all([
      dashboard.waitForRequest(r => r.method() === 'POST' && /BulkPatientAction$/.test(new URL(r.url()).pathname)),
      modal.locator('#confirmAddToDiseaseRegistry').click(),
    ]);
    h.assert(Boolean((await registryRequest.allHeaders())['csrf-token']
      || new URLSearchParams(registryRequest.postData() || '').get('CSRF-TOKEN')), 'The registry confirmation carried no CSRF token');
    if (!await eventually(`SELECT (${dxRows(alpha)})=1 AND (${dxRows(bravo)})=1`, '1')) {
      const misrouted = deferFailure('dashboard-display', /\/web\/dashboard\/display\/DrilldownDisplay$/, 500, null);
      const counts = [alpha, bravo].map(id => sql.value(dxRows(id)));
      defects.push(misrouted && counts.every(count => count === '0')
        ? 'Drilldown > Actions > Add To Disease Registry > Confirm writes no dxresearch rows: drilldownDisplayController.js posts to $(this).attr("href"), which the <button> lacks, so the XHR goes to DrilldownDisplay (HTTP 500)'
        : `Drilldown > Actions > Add To Disease Registry > Confirm did not write exactly one ICD9 ${DX_CODE} row per checked patient (found ${counts.join(' and ')})`);
      if (await modal.isVisible()) await modal.locator('.modal-footer button', { hasText: 'Cancel' }).click();
      await modal.waitFor({ state: 'hidden' });
    }
    h.assert(sql.value(`SELECT COUNT(*) FROM dxresearch WHERE demographic_no=${charlie}`) === '0', 'The unchecked patient was registered');
  });

  await s.step('Concurrent registry and exclusion requests create one current entry and audit only inserted diagnoses', async () => {
    const token = await dashboard.locator('input[name="CSRF-TOKEN"]').first().inputValue();
    h.assert(token.length > 0, 'The drilldown has no CSRF token for the concurrency check');
    bulkToken = token;
    const post = async form => {
      const response = await ctx.request.post(h.appUrl(s.config.baseUrl, '/web/dashboard/display/BulkPatientAction'),
        {form: {'CSRF-TOKEN': token, ...form}, maxRedirects: 0});
      h.assert(response.status() === 200, `Concurrent ${form.method} returned HTTP ${response.status()}`);
      await response.dispose();
    };
    // Remove only the synthetic diagnosis created above, then race two fresh additions.
    sql.execute(`DELETE FROM dxresearch WHERE demographic_no=${alpha} AND dxresearch_code='${DX_CODE}'
      AND coding_system='icd9' AND providerNo=${P}`);
    const audits = `SELECT COUNT(*) FROM log WHERE provider_no=${P} AND action='add' AND content='DX'`;
    const before = Number(sql.value(audits));
    const diagnosis = {method: 'addToDiseaseRegistry', patientIds: `${missingPatient},${alpha}`, dxUpdateICD9Code: DX_CODE};
    await Promise.all([post(diagnosis), post(diagnosis)]);
    h.assert(sql.value(dxRows(alpha)) === '1', 'Concurrent requests created duplicate active diagnoses');
    h.assert(await eventually(audits, String(before + 1)), 'The inserted diagnosis has no unique ADD audit entry');
    await post(diagnosis);
    h.assert(sql.value(audits) === String(before + 1), 'Skipping an existing diagnosis created a false ADD audit entry');
    h.assert(sql.value(`SELECT COUNT(*) FROM log WHERE provider_no=${P} AND action='add' AND content='DX' AND contentId='null'`) === '0',
      'A skipped diagnosis was audited with a null content ID');
    const messages = `SELECT COUNT(*) FROM messagelisttbl WHERE provider_no=${P}`;
    const messagesBefore = Number(sql.value(messages));
    // Both the bulk handler and indicator reader use name|category|subcategory.
    const identifier = `${marker} Patient status|${marker} Category|${marker} Owned patients`;
    sql.execute(`INSERT INTO demographicExt (demographic_no,provider_no,key_val,value,date_time)
      VALUES (${alpha},${P},'excludeIndicator',${h.sqlString(identifier)},'2000-01-01 00:00:00')`);
    const exclusion = {method: 'excludePatients', patientIds: `${missingPatient},${alpha}`, indicatorId};
    await Promise.all([post(exclusion), post(exclusion)]);
    await post(exclusion);
    const exclusions = `FROM demographicExt WHERE demographic_no=${alpha} AND provider_no=${P}
      AND key_val='excludeIndicator' AND value=${h.sqlString(identifier)}`;
    const current = sql.value(`SELECT COUNT(*) ${exclusions} AND date_time >= DATE_SUB(NOW(), INTERVAL 365 DAY)`);
    h.assert(current === '1', `Repeated or concurrent exclusions created ${current} current rows, expected one`);
    h.assert(sql.value(`SELECT COUNT(*) ${exclusions} AND date_time='2000-01-01 00:00:00'`) === '1',
      'Adding a current exclusion rewrote or removed its history');
    h.assert(sql.value(messages) === String(messagesBefore + 1),
      'Skipped exclusions sent a false success notification');
  });

  await s.step('the Dashboard button returns to the dashboard with the same counts', async () => {
    await Promise.all([dashboard.waitForURL(/DashboardDisplay/), dashboard.locator('.backtoDashboardBtn').click()]);
    await dashboard.locator(`#indicatorId_${indicatorId} .indicatorPanelContainer`).waitFor();
    h.assert((await dashboard.locator('.dashboardHeading h2').innerText()).trim() === marker, 'Back did not return to the owned dashboard');
    h.assert(await dashboard.locator(`#graphPlots_${indicatorId}`).inputValue() === plotted, 'The reloaded dashboard plots different counts');
  });

  await s.step('A partial inactive update reports failure and audits only the patient it changed', async () => {
    const audits = id => `SELECT COUNT(*) FROM log WHERE provider_no=${P} AND action='update'
      AND demographic_no=${id} AND data='patient_status: IN'`;
    const before = Number(sql.value(audits(alpha)));
    const messages = `SELECT COUNT(*) FROM messagelisttbl WHERE provider_no=${P}`;
    const messagesBefore = Number(sql.value(messages));
    const response = await ctx.request.post(h.appUrl(s.config.baseUrl, '/web/dashboard/display/BulkPatientAction'),
      {form: {'CSRF-TOKEN': bulkToken, method: 'setPatientsInactive', patientIds: `${missingPatient},${alpha}`}, maxRedirects: 0});
    h.assert(response.status() === 400, `Partial inactive update answered HTTP ${response.status()}, expected 400`);
    await response.dispose();
    h.assert(sql.value(`SELECT patient_status FROM demographic WHERE demographic_no=${alpha}`) === 'IN',
      'The valid patient after the missing ID was not updated');
    h.assert(await eventually(audits(alpha), String(before + 1)), 'The successful inactive update has no audit entry');
    h.assert(sql.value(audits(missingPatient)) === '0', 'The nonexistent patient has a false update audit');
    h.assert(sql.value(messages) === String(messagesBefore + 1), 'The successful subset was not notified once');
  });

  await s.step('AssignTickler refuses a GET save with 405 and writes no tickler', async () => {
    const response = await ctx.request.get(h.appUrl(s.config.baseUrl, `/web/dashboard/display/AssignTickler?method=saveTickler`
      + `&demographics=${charlie}&ticklerCategoryId=1&taskAssignedTo=${fixture.providerNo}&priority=High&serviceDate=12-31-2030`
      + `&serviceTime=10:30%20AM&message=&messageAppend=${encodeURIComponent(marker)}%20recall`), { maxRedirects: 0 });
    h.assert(response.status() === 405, `GET AssignTickler saveTickler answered HTTP ${response.status()}, expected 405`);
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE demographic_no=${charlie}`) === '0', 'A GET save created a tickler');
  });

  await s.step('Missing-CSRF POSTs are refused before tickler or bulk patient mutations', async () => {
    const snapshot = () => JSON.stringify([ownedRows(), sql.rows(`SELECT
      (SELECT COUNT(*) FROM tickler WHERE demographic_no IN (${patients.join(',')})),
      (SELECT COUNT(*) FROM dxresearch WHERE demographic_no IN (${patients.join(',')})),
      (SELECT COUNT(*) FROM demographicExt WHERE demographic_no IN (${patients.join(',')}))`)]);
    const before = snapshot();
    const requests = [
      ['BulkPatientAction', {method: 'addToDiseaseRegistry', patientIds: charlie, dxUpdateICD9Code: DX_CODE}],
      ['BulkPatientAction', {method: 'excludePatients', patientIds: charlie, indicatorId}],
      ['BulkPatientAction', {method: 'setPatientsInactive', patientIds: alpha}],
      ['AssignTickler', {method: 'saveTickler', demographics: charlie, ticklerCategoryId: '1',
        taskAssignedTo: fixture.providerNo, priority: 'High', serviceDate: '12-31-2030',
        serviceTime: '10:30 AM', messageAppend: `${marker} recall`}],
    ];
    for (const [route, form] of requests) {
      const response = await ctx.request.post(h.appUrl(s.config.baseUrl, `/web/dashboard/display/${route}`),
        {form, maxRedirects: 0});
      h.assert(response.status() === 403, `Missing-CSRF ${form.method} answered HTTP ${response.status()}`);
      await response.dispose();
      h.assert(snapshot() === before, `Missing-CSRF ${form.method} changed owned patient data`);
    }
  });

  await s.step('no deferred dashboard defect remains (plain-user drill down, GET-refusing BulkPatientAction)', async () => {
    const dx = await ctx.request.get(h.appUrl(s.config.baseUrl,
      `/web/dashboard/display/BulkPatientAction?method=addToDiseaseRegistry&dxUpdateICD9Code=${DX_CODE}&patientIds=${charlie}`), { maxRedirects: 0 });
    const written = sql.value(`SELECT COUNT(*) FROM dxresearch WHERE demographic_no=${charlie}`);
    if (dx.status() !== 405 || written !== '0') {
      defects.push(`GET web/dashboard/display/BulkPatientAction?method=addToDiseaseRegistry answered HTTP ${dx.status()} and wrote ${written} dxresearch row(s); a mutator must refuse GET with 405 and write nothing`);
    }
    await dashboard.close();
    sql.execute(`DELETE FROM secObjPrivilege WHERE roleUserGroup=${P} AND objectName='_dashboardChgUser'`);
    const plain = await openDashboard('dashboard-plain');
    h.assert(await plain.locator('#providerNo').count() === 0, 'The provider switcher is still offered without _dashboardChgUser');
    const response = await drillDown(plain);
    if (response.status() === 403) {
      h.assert(deferFailure('dashboard-plain', /DrilldownDisplay/, 403,
        'Dashboard > options > Drill Down answers HTTP 403 (CSRF token missing) for a user without _dashboardChgUser: DashboardDisplay.jsp renders no form, so sendData() finds no CSRF-TOKEN input'),
      'The refused drill down was not recorded');
    } else {
      h.assert(response.status() === 200, `Drill Down answered HTTP ${response.status()}`);
      await plain.locator('#drilldownTable tbody tr').first().waitFor();
    }
    h.assert(defects.length === 0, `Application defects: ${defects.join(' | ')}`);
  });

  // #6932: only the measured overlap belongs to the expected failure. The print setup and all
  // other application assertions above must fail independently if their behaviour changes.
  await s.step('print navigation does not overlap the drilldown report heading', async () => {
    h.assert(printOverlap === 0, `The printed navigation covers ${printOverlap} CSS pixels of the report heading`);
  });
}

if (require.main === module) runWorkflow('dashboard-display', workflow, { openPatient: false });
module.exports = { workflow, openTicklerModal };
