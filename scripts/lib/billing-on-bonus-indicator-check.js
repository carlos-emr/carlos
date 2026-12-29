/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * Installed Ontario bonus indicator fixtures and browser checks for #7154 D8.
 * @since 2026-12-10
 */
'use strict';

const fs = require('node:fs');
const path = require('node:path');
const h = require('./playwright-harness');
const ui = require('./playwright-ui');
const { check } = require('./billing-on-step-runner');
const { throwawayLoginFixture } = require('./throwaway-login-fixture');

const TEMPLATE_DIR = '/usr/share/carlos-emr/webapp/carlos/WEB-INF/classes/indicatorXMLTemplates';
const GRANTS = [['_dashboardDisplay', 'x'], ['_dashboardDrilldown', 'x'], ['_dashboardManager', 'w'], ['_dashboardChgUser', 'r']];
const TEMPLATES = [
  ['breast', 'breast_cancer_bonus.xml'],
  ['colorectal', 'colorectal_cancer_bonus.xml'],
  ['childhood', 'childhood_immunization_bonus.xml'],
];

function idOf(value) {
  check(/^[1-9]\d*$/.test(value), 'The installed dashboard fixture could not be created');
  return value;
}

function createRoster(s, provider) {
  const { sql, marker } = s;
  const year = Number(sql.value('SELECT YEAR(CURDATE())'));
  check(Number.isInteger(year) && year >= 2000 && year <= 2100, 'Could not establish the installed reporting year');
  const roster = {};
  for (const [key, sex, age] of [['breast', 'F', 65], ['colorectal', 'M', 64], ['colonoscopy', 'M', 63], ['childhood', 'F', 3]]) {
    const id = idOf(sql.insertId(`INSERT INTO demographic (last_name, first_name, year_of_birth, month_of_birth, date_of_birth,
      sex, patient_status, provider_no, hc_type, province, roster_status, lastUpdateDate)
      VALUES (?, ?, ?, '01', '02', ?, 'AC', ?, 'ON', 'ON', 'RO', NOW())`,
    [marker, key, String(year - age), sex, provider]));
    roster[key] = id;
    s.cleanup(() => {
      check(sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no=? AND provider_no=? AND last_name=?',
        [id, provider, marker]) === '1', 'Dashboard fixture patient ownership changed');
      sql.execute('DELETE FROM demographic WHERE demographic_no=? AND provider_no=? AND last_name=?', [id, provider, marker]);
      check(sql.value('SELECT COUNT(*) FROM demographic WHERE demographic_no=?', [id]) === '0', 'Dashboard fixture patient remained');
    });
  }
  return { roster, year };
}

function seedScreening(s, provider, roster, year) {
  const { sql } = s;
  const date = (year - 1) + '-06-15';
  for (const [patient, type, diagnosis] of [
    [roster.breast, 'MAM', 'V4571'],
    [roster.colorectal, 'FOBT', '5551'],
    [roster.colonoscopy, 'COLONOSCOPY', null],
  ]) {
    const prevention = idOf(sql.insertId(`INSERT INTO preventions (demographic_no, provider_no, creation_date, prevention_date,
      prevention_type, deleted, refused, lastUpdateDate) VALUES (?, ?, NOW(), ?, ?, '0', '0', NOW())`,
    [patient, provider, date, type]));
    s.cleanup(() => {
      sql.execute('DELETE FROM preventions WHERE id=? AND demographic_no=? AND provider_no=?', [prevention, patient, provider]);
      check(sql.value('SELECT COUNT(*) FROM preventions WHERE id=?', [prevention]) === '0', 'An owned screening row remained');
    });
    if (diagnosis) {
      const dx = idOf(sql.insertId(`INSERT INTO dxresearch (demographic_no, start_date, update_date, status, dxresearch_code,
        coding_system, association, providerNo) VALUES (?, ?, NOW(), 'A', ?, 'icd9', 0, ?)`, [patient, date, diagnosis, provider]));
      s.cleanup(() => {
        sql.execute('DELETE FROM dxresearch WHERE dxresearch_no=? AND demographic_no=? AND providerNo=?', [dx, patient, provider]);
        check(sql.value('SELECT COUNT(*) FROM dxresearch WHERE dxresearch_no=?', [dx]) === '0', 'An owned registry screening row remained');
      });
      check(sql.value(`SELECT COUNT(*) FROM dxresearch WHERE dxresearch_no=? AND demographic_no=?
        AND dxresearch_code=? AND coding_system='icd9' AND status='A' AND providerNo=?`, [dx, patient, diagnosis, provider]) === '1',
        'The owned screening diagnosis was not assigned to the intended patient');
    }
  }
  return date;
}

function seedBonusBill(s, provider, patient, date, code) {
  const { sql, marker } = s;
  const id = idOf(sql.insertId(`INSERT INTO billing_on_cheader1
    (header_id, transc_id, rec_id, hin, ver, dob, pay_program, payee, ref_num, demographic_no, provider_no,
      appointment_no, demographic_name, sex, province, billing_date, billing_time, total, paid, status, comment1,
      visittype, provider_ohip_no, provider_rma_no, apptProvider_no, asstProvider_no, creator)
    VALUES (0, 'HE', 'H', '0000000000', '', '00000000', 'HCP', '', '', ?, ?, 0, ?, '1', 'ON', ?,
      '09:00:00', 10.00, 0.00, 'B', ?, '00', '000000', '', '', '', ?)`, [patient, provider, marker, date, marker, provider]));
  s.cleanup(() => {
    check(sql.value('SELECT COUNT(*) FROM billing_on_cheader1 WHERE id=? AND demographic_no=? AND comment1=?', [id, patient, marker]) === '1',
      'Dashboard fixture claim ownership changed');
    sql.transaction([
      { query: 'DELETE FROM billing_on_item WHERE ch1_id=?', parameters: [id] },
      { query: 'DELETE FROM billing_on_cheader1 WHERE id=? AND demographic_no=? AND comment1=?', parameters: [id, patient, marker] },
    ]);
    check(sql.value(`SELECT (SELECT COUNT(*) FROM billing_on_item WHERE ch1_id=?) +
      (SELECT COUNT(*) FROM billing_on_cheader1 WHERE id=?)`, [id, id]) === '0', 'Dashboard fixture claim rows remained');
  });
  const item = idOf(sql.insertId(`INSERT INTO billing_on_item
    (ch1_id, transc_id, rec_id, service_code, fee, ser_num, service_date, dx, dx1, dx2, status)
    VALUES (?, 'HE', 'T', ?, '10.00', '1', ?, '', '', '', 'B')`, [id, code, date]));
  return { id, item };
}

function seedDashboard(s, provider) {
  const { sql, marker } = s;
  const xml = TEMPLATES.map(([key, file]) => [key, fs.readFileSync(path.join(TEMPLATE_DIR, file), 'utf8')]);
  check(xml.every(([, source]) => source.includes('<indicatorTemplateXML>')), 'The three templates were not found in the installed WAR');
  for (const [object, right] of GRANTS) {
    sql.execute(`INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no)
      VALUES (?, ?, ?, 0, ?)`, [provider, object, right, s.provider]);
    s.cleanup(() => {
      sql.execute('DELETE FROM secObjPrivilege WHERE roleUserGroup=? AND objectName=? AND privilege=? AND provider_no=?',
        [provider, object, right, s.provider]);
    });
  }
  const dashboardId = idOf(sql.insertId(`INSERT INTO dashboard (name, description, creator, edited, active, locked)
    VALUES (?, 'Synthetic Ontario billing indicator check', ?, NOW(), 1, 0)`, [marker, provider]));
  s.cleanup(() => {
    sql.execute('DELETE FROM dashboard WHERE id=? AND name=? AND creator=?', [dashboardId, marker, provider]);
    check(sql.value('SELECT COUNT(*) FROM dashboard WHERE id=?', [dashboardId]) === '0', 'The owned dashboard remained');
  });
  const definitions = {};
  for (const [key, source] of xml) {
    const name = marker + ' ' + key;
    const id = idOf(sql.insertId(`INSERT INTO indicatorTemplate (dashboardId, name, category, subCategory, framework, frameworkVersion,
      definition, notes, template, active, locked, shared)
      VALUES (?, ?, ?, ?, 'CARLOS EMR', '2026-01-01', 'Synthetic', 'Synthetic', ?, 1, 0, 0)`,
    [dashboardId, name, marker, name, source]));
    s.cleanup(() => {
      sql.execute('DELETE FROM indicatorTemplate WHERE id=? AND dashboardId=? AND name=?', [id, dashboardId, name]);
      check(sql.value('SELECT COUNT(*) FROM indicatorTemplate WHERE id=?', [id]) === '0', 'An installed template copy remained');
    });
    definitions[key] = id;
  }
  return definitions;
}

async function openIndicatorDashboard(s, context, schedule) {
  await schedule.locator('#dashboardList .dashboardBtn').hover();
  const link = schedule.locator('#dashboardList .dashboardDropdown a', { hasText: s.marker });
  check(await link.count() === 1, 'The synthetic dashboard is not listed for its provider');
  const dashboard = await ui.clickOpensPopup(schedule, link, {
    context, recorder: s.recorder, label: '7154-D8 dashboard', timeout: 20000,
  });
  await dashboard.locator('.dashboardHeading').waitFor();
  return dashboard;
}

async function readDrilldown(page, id) {
  await page.locator(`#indicatorId_${id} .dropdown-toggle`).click();
  const [response] = await Promise.all([
    page.waitForResponse(candidate => candidate.request().method() === 'POST'
      && new URL(candidate.url()).pathname.endsWith('/web/dashboard/display/DrilldownDisplay')),
    page.locator(`#getDrilldown_${id}`).click(),
  ]);
  check(response.ok(), 'An Ontario bonus indicator drill-down request failed');
  const table = page.locator('#drilldownTable');
  await table.waitFor();
  return table.evaluate(data => {
    const headings = Array.from(data.querySelectorAll('thead th'), column => column.textContent.trim());
    return Array.from(data.querySelectorAll('tbody tr'), row => {
      const cells = Array.from(row.cells, cell => cell.textContent.trim());
      const at = title => cells[headings.indexOf(title)];
      return {
        id: row.querySelector('input.patientChecked')?.id,
        status: at('Status'),
        grace: at('Sept 30'),
        code: at('Service Code'),
      };
    });
  });
}

function plotCounts(plots) {
  const pairs = plots?.[0];
  if (!Array.isArray(pairs)) return null;
  const counts = Object.fromEntries(pairs.filter(pair => Array.isArray(pair) && pair.length === 2));
  if (!Number.isFinite(counts['% Eligible']) || !Number.isFinite(counts['% Ineligible'])) return null;
  return [counts['% Eligible'], counts['% Ineligible']];
}

async function stepD8(s) {
  const login = throwawayLoginFixture({
    sql: s.sql, marker: s.marker, provider: s.provider, testUser: s.config.testUser,
  });
  s.cleanup(() => login.cleanup());
  login.create();
  const provider = login.providerNo;
  const { roster, year } = createRoster(s, provider);
  const date = seedScreening(s, provider, roster, year);
  seedBonusBill(s, provider, roster.colonoscopy, year + '-07-15', 'L181A');
  const old = seedBonusBill(s, provider, roster.childhood, (year - 1) + '-07-01', 'G848A');
  let latest = seedBonusBill(s, provider, roster.childhood, year + '-02-15', 'G538A');
  if (latest.id === latest.item || latest.id === old.item) {
    // Ensure the historical id=item join cannot accidentally pick the right
    // service code for this fixture.
    for (let attempt = 0; attempt < 3 && (latest.id === latest.item || latest.id === old.item); attempt++) {
      s.sql.execute(`INSERT INTO billing_on_item (ch1_id, transc_id, rec_id, service_code, fee, ser_num, service_date, dx, dx1, dx2, status)
        VALUES (?, 'HE', 'T', 'A007A', '10.00', '1', ?, '', '', '', 'B')`, [old.id, (year - 1) + '-07-01']);
      latest = seedBonusBill(s, provider, roster.childhood, year + '-02-15', 'G538A');
    }
  }
  const conflicting = s.sql.value(`SELECT COUNT(*) FROM billing_on_item
      WHERE id=? AND service_code='G538A'`, [latest.id]);
  check(conflicting === '0', 'The child fixture does not distinguish header and service item IDs');
  const grace = s.sql.value('SELECT ROUND(DATEDIFF(?, ?) / 365.25 * 12, 1)', [year + '-09-30', date]);
  const definitions = seedDashboard(s, provider);
  const context = await h.newContext(s.context.browser(), s.config);
  context.on('page', page => h.wireStrictPage(page, '7154-D8 indicator', s.recorder));
  try {
    const schedule = await h.login(context, { ...s.config, testUser: login.username }, s.recorder);
    const failures = [];
    // An excluded patient is on the list but in neither count: the bonus rate leaves her out.
    const expected = [
      ['breast', [0, 0], [roster.breast]],
      ['colorectal', [1, 1], [roster.breast, roster.colorectal, roster.colonoscopy]],
      ['childhood', [0, 1], [roster.childhood]],
    ];
    let dashboard = await openIndicatorDashboard(s, context, schedule);
    for (const [key, counts, ids] of expected) {
      const id = definitions[key];
      const graph = dashboard.locator(`#graphPlots_${id}`);
      await graph.waitFor({ state: 'attached' });
      const plotted = plotCounts(JSON.parse(await graph.inputValue()));
      if (JSON.stringify(plotted) !== JSON.stringify(counts)) {
        failures.push(key + ' Eligible/Ineligible counts ' + (plotted ? plotted.join('/') : 'missing'));
      }
      const rows = await readDrilldown(dashboard, id);
      if (JSON.stringify(rows.map(row => row.id).sort()) !== JSON.stringify([...ids].sort())) failures.push(key + ' drill-down has the wrong roster');
      // An in-window, non-refused prevention with a registry exclusion: since ac53d625886 the drill-down's status
      // checks exclusions first, so it reads Ineligible.
      if (key === 'breast' && !rows.some(row => row.id === roster.breast && row.status === 'Ineligible')) {
        failures.push('breast drill-down does not show the excluded patient as Ineligible');
      }
      if (key === 'colorectal') {
        if (!rows.some(row => row.id === roster.colorectal && row.status === 'Ineligible')) failures.push('colorectal drill-down does not show the excluded patient as Ineligible');
        if (!rows.some(row => row.id === roster.colonoscopy && Number(row.grace) === Number(grace))) failures.push('colonoscopy Sept 30 omitted the six-month grace interval');
      }
      if (key === 'childhood' && !rows.some(row => row.id === roster.childhood && row.code === 'G538A')) {
        failures.push('childhood drill-down omitted the latest claimed service code');
      }
      if (key !== 'childhood') {
        await dashboard.close();
        dashboard = await openIndicatorDashboard(s, context, schedule);
      }
    }
    check(failures.length === 0, failures.join(' / '));
  } finally {
    await context.close();
  }
}

module.exports = { stepD8 };
