/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
/**
 * Installed Ontario saved indicator fixtures and browser checks for #7154 D8.
 * @since 2026-12-10
 */
'use strict';

const h = require('./playwright-harness');
const ui = require('./playwright-ui');
const { check } = require('./billing-on-step-runner');
const { throwawayLoginFixture } = require('./throwaway-login-fixture');

const GRANTS = [['_dashboardDisplay', 'x'], ['_dashboardDrilldown', 'x'], ['_dashboardManager', 'w'], ['_dashboardChgUser', 'r']];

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

// Each owned patient has at most one prevention and one diagnosis. Any active diagnosis
// excludes that row from both counts. These fixture rules have no clinical meaning.
function indicatorXml(key, patients, year) {
  const scope = `FROM demographic d
    LEFT JOIN preventions p ON p.demographic_no = d.demographic_no
    LEFT JOIN dxresearch x ON x.demographic_no = d.demographic_no AND x.status = 'A'
    WHERE d.provider_no = '\${provider}' AND d.demographic_no IN (${patients.map(idOf).join(',')})`;
  const params = '<params><parameter id="provider" name="provider_no" value="loggedInProvider" /></params>';
  const eligible = 'x.dxresearch_no IS NULL AND p.id IS NOT NULL';
  return `<?xml version="1.0" encoding="UTF-8"?>
<indicatorTemplateXML>
  <heading>
    <category>Test</category>
    <subCategory>Billing</subCategory>
    <name>Synthetic ${key}</name>
    <definition>Owned patients by screening status</definition>
    <framework>CARLOS EMR</framework>
    <frameworkVersion>01-01-2026</frameworkVersion>
    <notes>Disposable Ontario billing fixture</notes>
  </heading>
  <indicatorQuery>
    <version>01-01-2026</version>
    ${params}
    <query>SELECT SUM(IF(${eligible}, 1, 0)) AS "Eligible",
      SUM(IF(x.dxresearch_no IS NULL AND p.id IS NULL, 1, 0)) AS "Ineligible" ${scope}</query>
  </indicatorQuery>
  <drillDownQuery>
    <version>01-01-2026</version>
    ${params}
    <displayColumns>
      <column id="demographic" name="d.demographic_no" title="Patient Id" primary="true" />
      <column id="status" name="IF(${eligible}, 'Eligible', 'Ineligible')" title="Status" />
      <column id="months" name="ROUND(DATEDIFF('${year}-09-30', p.prevention_date) * 12 / 365.25, 1)" title="Sept 30" />
      <column id="service" name="(SELECT i.service_code FROM billing_on_item i JOIN billing_on_cheader1 b ON b.id = i.ch1_id
        WHERE b.demographic_no = d.demographic_no ORDER BY i.service_date DESC, i.id DESC LIMIT 1)" title="Service Code" />
    </displayColumns>
    <query>SELECT d.demographic_no ${scope} ORDER BY d.demographic_no</query>
  </drillDownQuery>
</indicatorTemplateXML>`;
}

function seedDashboard(s, provider, roster, year) {
  const { sql, marker } = s;
  const cohorts = { excluded: [roster.breast], mixed: Object.values(roster), unscreened: [roster.childhood] };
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
  for (const [key, patients] of Object.entries(cohorts)) {
    const name = marker + ' ' + key;
    const id = idOf(sql.insertId(`INSERT INTO indicatorTemplate (dashboardId, name, category, subCategory, framework, frameworkVersion,
      definition, notes, template, active, locked, shared)
      VALUES (?, ?, ?, ?, 'CARLOS EMR', '2026-01-01', 'Synthetic', 'Synthetic', ?, 1, 0, 0)`,
    [dashboardId, name, marker, name, indicatorXml(key, patients, year)]));
    s.cleanup(() => {
      sql.execute('DELETE FROM indicatorTemplate WHERE id=? AND dashboardId=? AND name=?', [id, dashboardId, name]);
      check(sql.value('SELECT COUNT(*) FROM indicatorTemplate WHERE id=?', [id]) === '0', 'An owned indicator remained');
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
  check(response.ok(), 'An Ontario billing indicator drill-down request failed');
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
  if (!Number.isFinite(counts.Eligible) || !Number.isFinite(counts.Ineligible)) return null;
  return [counts.Eligible, counts.Ineligible];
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
  const definitions = seedDashboard(s, provider, roster, year);
  const context = await h.newContext(s.context.browser(), s.config);
  context.on('page', page => h.wireStrictPage(page, '7154-D8 indicator', s.recorder));
  try {
    const schedule = await h.login(context, { ...s.config, testUser: login.username }, s.recorder);
    const failures = [];
    // Excluded patients still appear in the drill-down.
    const expected = [
      ['excluded', [0, 0], [roster.breast]],
      ['mixed', [1, 1], [roster.breast, roster.colorectal, roster.colonoscopy, roster.childhood]],
      ['unscreened', [0, 1], [roster.childhood]],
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
      if (key === 'excluded' && !rows.some(row => row.id === roster.breast && row.status === 'Ineligible')) {
        failures.push('excluded patient missing or incorrectly shown as Eligible');
      }
      if (key === 'mixed') {
        if (!rows.some(row => row.id === roster.colorectal && row.status === 'Ineligible')) failures.push('mixed drill-down lost a registry exclusion');
        if (!rows.some(row => row.id === roster.colonoscopy && row.status === 'Eligible' && Number(row.grace) === Number(grace))) {
          failures.push('mixed drill-down lost the eligible patient or the Sept 30 interval');
        }
      }
      if (key === 'unscreened' && !rows.some(row => row.id === roster.childhood && row.code === 'G538A')) {
        failures.push('unscreened drill-down omitted the latest claimed service code');
      }
      if (key !== 'unscreened') {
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
