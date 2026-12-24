#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Medication graph `_rx` privilege gating (#6325, #6322).
 *
 * A user with `_lab` and `_measurement` read (and `_demographic` read) but WITHOUT `_rx`:
 * - opens `lab/CA/ON/ViewLabValuesGraph` cleanly, sees the lab graph, and has NO medication picker
 *   and NO `drug=` parameter forwarded to the graph image;
 * - receives HTTP 403 on `encounter/GraphMeasurements` for `method=ChartMeds`, `method=rxincl`,
 *   and `method=actualLab` with `drug=...`.
 * A user who ALSO holds `_rx` read sees the patient's active prescription in the medication picker
 * and receives HTTP 200 PNG responses for `ChartMeds` and `actualLab` with `drug=...`.
 */
const h = require('./lib/playwright-harness');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { signIn, urlFor } = require('./lib/authz-read-probe');
const { runWorkflow } = require('./lib/workflow-session');

async function workflow(s) {
  const { sql, marker, patient, provider } = s;
  const fixture = authzReadFixture({ sql, marker, provider, testUser: s.config.testUser });
  s.cleanup(() => fixture.cleanup());

  const drugName = `${marker}MedGraph`;
  const regionalId = '02242968';
  let drugId;
  let measId;

  s.cleanup(() => {
    if (drugId) {
      sql.execute('DELETE FROM drugs WHERE drugid=? AND demographic_no=?', [drugId, Number(patient)]);
      h.assert(sql.value('SELECT COUNT(*) FROM drugs WHERE drugid=?', [drugId]) === '0',
        'Owned drug row was not removed');
    }
    if (measId) {
      sql.execute('DELETE FROM measurements WHERE id=? AND demographicNo=?', [measId, Number(patient)]);
      h.assert(sql.value('SELECT COUNT(*) FROM measurements WHERE id=?', [measId]) === '0',
        'Owned measurement row was not removed');
    }
  });

  drugId = Number(sql.insertId(
    `INSERT INTO drugs
      (provider_no,demographic_no,rx_date,end_date,written_date,BN,customName,special,
       regional_identifier,archived,position,lastUpdateDate,dispenseInternal,script_no)
      VALUES (?,?,CURDATE(),DATE_ADD(CURDATE(),INTERVAL 30 DAY),CURDATE(),?,?,?,
              ?,0,0,NOW(),0,0)`,
    [provider, Number(patient), drugName, drugName, `${drugName} 1 tab daily`, regionalId],
  ));
  measId = Number(sql.insertId(
    `INSERT INTO measurements
      (type,demographicNo,providerNo,dataField,measuringInstruction,comments,dateObserved,dateEntered)
      VALUES ('WT',?,?,'72','kg',?,NOW(),NOW())`,
    [Number(patient), provider, marker],
  ));

  const labOnlyRole = fixture.addRole({ _demographic: 'r', _lab: 'r', _measurement: 'r', _appointment: 'r' });
  const labAndRxRole = fixture.addRole({ _demographic: 'r', _lab: 'r', _measurement: 'r', _rx: 'r', _appointment: 'r' });
  const labOnly = fixture.addLogin(labOnlyRole);
  const labAndRx = fixture.addLogin(labAndRxRole);

  let labOnlySession;
  let labAndRxSession;
  try {
    await s.step('user without _rx sees ViewLabValuesGraph without medication picker or drug overlay', async () => {
      labOnlySession = await signIn(s, labOnly);
      const page = await labOnlySession.context.newPage();
      h.wireStrictPage(page, 'medication-graph-rx-privilege', s.recorder);
      const target = urlFor(s.config,
        `/lab/CA/ON/ViewLabValuesGraph?demographic_no=${patient}&labType=HL7&identifier=NULL&testName=WT&drug=${regionalId}`);
      const resp = await page.goto(target, { waitUntil: 'domcontentloaded' });
      h.assert(resp.status() === 200, `Lab-only user ViewLabValuesGraph returned HTTP ${resp.status()}`);
      await h.assertNotErrorPage(page, 'lab-only ViewLabValuesGraph');

      const imgSrc = await page.locator('#measurementGraph').getAttribute('src');
      h.assert(imgSrc && !imgSrc.includes('drug='),
        `Lab-only ViewLabValuesGraph forwarded drug parameter to graph image: ${imgSrc}`);
      h.assert(await page.locator('input[name="drug"]').count() === 0,
        'Lab-only ViewLabValuesGraph rendered medication picker checkboxes');
      const bodyText = await page.locator('body').innerText();
      h.assert(!bodyText.includes(drugName), 'Lab-only ViewLabValuesGraph leaked the patient prescription name');
    });

    await s.step('user without _rx is refused 403 on medication graph endpoints while non-med graph remains allowed', async () => {
      const deniedRoutes = [
        `/encounter/GraphMeasurements?method=ChartMeds&demographic_no=${patient}&drug=${regionalId}`,
        `/encounter/GraphMeasurements?method=rxincl&demographic_no=${patient}&type=WT`,
        `/encounter/GraphMeasurements?method=actualLab&demographic_no=${patient}&labType=HL7&identifier=NULL&testName=WT&drug=${regionalId}`,
      ];
      for (const route of deniedRoutes) {
        const resp = await labOnlySession.context.request.get(urlFor(s.config, route), { maxRedirects: 0 });
        try {
          h.assert(resp.status() === 403 && Object.hasOwn(resp.headers(), h.APPLICATION_HEADER),
            `Expected application 403 for lab-only user on ${route}, got HTTP ${resp.status()}`);
        } finally {
          await resp.dispose();
        }
      }

      const plainLab = await labOnlySession.context.request.get(
        urlFor(s.config, `/encounter/GraphMeasurements?method=actualLab&demographic_no=${patient}&labType=HL7&identifier=NULL&testName=WT`),
        { maxRedirects: 0 },
      );
      try {
        h.assert(plainLab.status() === 200 && /image\/png/i.test(plainLab.headers()['content-type'] || ''),
          `Plain actualLab graph without drug failed for lab-only user: HTTP ${plainLab.status()}`);
      } finally {
        await plainLab.dispose();
      }
    });

    await s.step('user with _lab + _rx sees medication picker and loads medication overlay graphs', async () => {
      labAndRxSession = await signIn(s, labAndRx);
      const page = await labAndRxSession.context.newPage();
      h.wireStrictPage(page, 'medication-graph-rx-privilege', s.recorder);
      const target = urlFor(s.config,
        `/lab/CA/ON/ViewLabValuesGraph?demographic_no=${patient}&labType=HL7&identifier=NULL&testName=WT&drug=${regionalId}`);
      const resp = await page.goto(target, { waitUntil: 'domcontentloaded' });
      h.assert(resp.status() === 200, `Authorized user ViewLabValuesGraph returned HTTP ${resp.status()}`);
      await h.assertNotErrorPage(page, 'authorized ViewLabValuesGraph');

      h.assert(await page.locator(`input[name="drug"][value="${regionalId}"]`).count() >= 1,
        'Authorized user did not see the active prescription checkbox in ViewLabValuesGraph');
      const imgSrc = await page.locator('#measurementGraph').getAttribute('src');
      h.assert(imgSrc && imgSrc.includes(`drug=${regionalId}`),
        `Authorized ViewLabValuesGraph omitted selected drug in graph image src: ${imgSrc}`);

      for (const route of [
        `/encounter/GraphMeasurements?method=ChartMeds&demographic_no=${patient}&drug=${regionalId}`,
        `/encounter/GraphMeasurements?method=actualLab&demographic_no=${patient}&labType=HL7&identifier=NULL&testName=WT&drug=${regionalId}`,
      ]) {
        const medGraph = await labAndRxSession.context.request.get(urlFor(s.config, route), { maxRedirects: 0 });
        try {
          h.assert(medGraph.status() === 200 && /image\/png/i.test(medGraph.headers()['content-type'] || ''),
            `Authorized medication overlay graph failed on ${route}: HTTP ${medGraph.status()}`);
        } finally {
          await medGraph.dispose();
        }
      }
    });
  } finally {
    if (labOnlySession) await labOnlySession.context.close();
    if (labAndRxSession) await labAndRxSession.context.close();
  }
}

if (require.main === module) {
  runWorkflow('medication-graph-rx-privilege', workflow, { openPatient: true, openMaster: false });
}
module.exports = { workflow };
