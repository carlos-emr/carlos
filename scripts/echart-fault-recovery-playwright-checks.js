#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';
/*
 * Browser fault recovery and chart history section visibility checks (#6143, #6149, #6310).
 *
 * Verifies live against the installed application:
 * 1. (#6149) Administration panel hijacked form (`#addGroupForm` in Manage eForm Groups) receiving
 *    an HTTP 500 error displays `.carlos-admin-request-failed[role="alert"]`, preserves the typed
 *    group name, and keeps the submit control usable.
 * 2. A history section the role may not read (`_newCasemgmt.riskFactors`, `.familyHistory`,
 *    `.medicalHistory`) is answered with an empty page, as OSCAR 19 answered it, so the open E-Chart
 *    shows that box empty: no error text in it and no refused request. A section the role holds
 *    (`_newCasemgmt.otherMeds`) is listed. #6310 had made these refusals HTTP 403, which the chart
 *    printed as a load error in each box on every open.
 * 3. A login holding only the seeded nurse role opens a chart and sees Family History, Other Meds,
 *    Risk Factors and Medical History (common/V1.0.59.71 grants the nurse roles read on them).
 * 4. (#6143) In the live E-Chart, when an autosave POST to `CaseManagementEntry` is answered by a
 *    sign-in page HTML response, the clinician's typed draft stays intact in the editor textarea and
 *    autosave surfaces a failure state instead of silently claiming success.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { signIn, urlFor } = require('./lib/authz-read-probe');
const { sessionToken } = require('./lib/mutation-replay');
const { failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');
const { releaseChartLocks } = require('./lib/chart-lock-cleanup');
const { runWorkflow } = require('./lib/workflow-session');
const { waitForNavbars } = require('./echart-navbar-modules-playwright-checks');

// The four history sections OSCAR gates on their own _newCasemgmt objects: issue code and the
// E-Chart element its box loads into (Medical History sits in the middle column's default slot).
const HISTORY_SECTIONS = [
  { code: 'FamHistory', box: '#FamHistory', label: 'Family History' },
  { code: 'OMeds', box: '#OMeds', label: 'Other Meds' },
  { code: 'RiskFactors', box: '#RiskFactors', label: 'Risk Factors' },
  { code: 'MedHistory', box: '#divR1I2', label: 'Medical History' },
];

/**
 * Open the owned patient's E-Chart in a login's own browser context, straight through the chart's
 * entry route: the seeded nurse role has no patient search, so it cannot reach the Master Record.
 */
async function openChartAs(s, session, login, label) {
  const program = s.sql.value(`SELECT program_id FROM provider_default_program WHERE provider_no=?
    ORDER BY program_id LIMIT 1`, [login.providerNo]);
  h.assert(/^[1-9]\d*$/.test(program || ''), `The ${label} login has no default program to chart under`);
  const chart = await session.context.newPage();
  h.wireStrictPage(chart, label, s.recorder);
  // Medical History loads with the middle column's issue notes, which no load state tracks: wait for its answer.
  const medHistory = chart.waitForResponse(answer => {
    const url = new URL(answer.url());
    return url.pathname.endsWith('/CaseManagementView') && url.searchParams.get('issue_code') === 'MedHistory';
  }, { timeout: 40000 });
  const response = await h.gotoApp(chart, s.config.baseUrl, `/encounter/IncomingEncounter?${new URLSearchParams({
    demographicNo: s.patient, providerNo: login.providerNo, programId: program })}`);
  h.assert(response?.status() === 200, `The ${label} login's chart answered HTTP ${response?.status()}`);
  await waitForNavbars(chart, 30000);
  await (await medHistory).finished();
  // The section loader fills the box from that answer in its load handler, a task after the body arrives.
  await chart.evaluate(() => new Promise(resolve => requestAnimationFrame(() => setTimeout(resolve, 0))));
  return chart;
}

/** What each history box shows, and every load error the chart printed. */
async function historyBoxes(chart) {
  return chart.evaluate(sections => ({
    boxes: Object.fromEntries(sections.map(section => {
      const box = document.querySelector(section.box);
      return [section.code, box ? box.textContent.replace(/\s+/g, ' ').trim() : null];
    })),
    errors: [...document.querySelectorAll('[data-carlos-load-error]')].map(error => error.textContent.trim()),
  }), HISTORY_SECTIONS);
}

async function workflow(s) {
  const { sql, marker, patient, provider } = s;
  const fixture = authzReadFixture({ sql, marker, provider, testUser: s.config.testUser });
  s.cleanup(() => fixture.cleanup());

  const cppRestrictedRole = fixture.addRole({
    _demographic: 'r',
    _eChart: 'r',
    _appointment: 'r',
    '_casemgmt.notes': 'r',
    '_newCasemgmt.otherMeds': 'r',
  });
  const cppRestricted = fixture.addLogin(cppRestrictedRole);
  fixture.joinTestLoginPrograms(cppRestricted, { copyDefaults: true });

  let restrictedSession;
  try {
    await s.step('Administration panel failed form POST renders error alert and preserves typed input', async () => {
      const { page: admin } = await ui.clickOpensPopupOrNavigates(
        s.schedule,
        s.schedule.locator('#admin-panel,#admin2').first(),
        { context: s.context, recorder: s.recorder, label: 'fault-recovery-admin', timeout: 20000 },
      );
      try {
        const groupsToggle = admin.locator('button[data-bs-target="#collapseForms"]').first();
        await groupsToggle.waitFor({ state: 'visible', timeout: 15000 });
        await groupsToggle.click();
        const groupsLink = admin.locator('a.defaultFormsGroups, a[href*="efmmanageformgroups"]').first();
        await groupsLink.waitFor({ state: 'visible', timeout: 15000 });
        await groupsLink.click();
        await admin.locator('#addGroupForm input[name="groupName"]').waitFor({ state: 'visible', timeout: 15000 });

        const mark = failureMark(s.recorder);
        const routeHandler = async route => {
          await route.fulfill({
            status: 500,
            contentType: 'text/html; charset=UTF-8',
            body: '<html><body>Simulated upstream failure</body></html>',
          });
        };
        await admin.route('**/eform/addGroup*', routeHandler);
        try {
          const typedGroup = `${marker}Grp`;
          const groupInput = admin.locator('#addGroupForm input[name="groupName"]');
          const submitBtn = admin.locator('#addGroupForm input[type="submit"]').first();
          await groupInput.fill(typedGroup);
          await groupInput.dispatchEvent('keyup');
          await submitBtn.click();

          const alert = admin.locator('.carlos-admin-request-failed[role="alert"]').first();
          await alert.waitFor({ state: 'visible', timeout: 10000 });
          const alertText = await alert.innerText();
          h.assert(alertText.includes('HTTP 500'), `Admin failure banner omitted HTTP 500 status: "${alertText}"`);
          h.assert(await groupInput.inputValue() === typedGroup,
            'Admin failure discarded the typed group name');
          h.assert(!await submitBtn.isDisabled(),
            'Admin failure left the submit button disabled');
          consumeExpectedFailure(s.recorder, mark, { status: 500, method: 'POST', path: /\/eform\/addGroup/ });
        } finally {
          await admin.unroute('**/eform/addGroup*', routeHandler);
        }
      } finally {
        if (admin !== s.schedule) await admin.close();
      }
    });

    await s.step('a history section the role may not read answers an empty page, as in OSCAR 19', async () => {
      restrictedSession = await signIn(s, cppRestricted);
      const token = await sessionToken(restrictedSession.page, s.config.baseUrl);
      const postListNotes = issueCode => restrictedSession.context.request.post(
        urlFor(s.config, '/CaseManagementView'),
        {
          headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
            Origin: s.config.baseUrl.origin,
            Referer: urlFor(s.config, '/provider/providercontrol'),
            'X-Requested-With': 'XMLHttpRequest',
            'CSRF-TOKEN': token,
          },
          data: new URLSearchParams({
            method: 'listNotes',
            demographicNo: String(patient),
            issue_code: issueCode,
          }).toString(),
          maxRedirects: 0,
        },
      );

      // Positive control: user holds _casemgmt.notes + _newCasemgmt.otherMeds so OMeds is listed.
      const allowedResp = await postListNotes('OMeds');
      try {
        h.assert(allowedResp.status() === 200,
          `Expected HTTP 200 for permitted CPP section OMeds, got HTTP ${allowedResp.status()}`);
        h.assert((await allowedResp.body()).length > 0, 'The permitted Other Meds section answered an empty page');
      } finally {
        await allowedResp.dispose();
      }

      // OSCAR 19 answered a section the role may not read with no page at all. The application (not
      // the proxy or firewall) must answer, with nothing in the body: no notes, issue ids or counts.
      for (const issueCode of ['RiskFactors', 'FamHistory', 'MedHistory']) {
        const resp = await postListNotes(issueCode);
        try {
          h.assert(resp.status() === 200 && Object.hasOwn(resp.headers(), h.APPLICATION_HEADER),
            `Expected the application's HTTP 200 for hidden section ${issueCode}, got HTTP ${resp.status()}`);
          const body = await resp.body();
          h.assert(body.length === 0, `Hidden section ${issueCode} answered ${body.length} bytes, not an empty page`);
        } finally {
          await resp.dispose();
        }
      }
    });

    await s.step('the E-Chart shows a hidden history section as an empty box, without an error', async () => {
      const mark = failureMark(s.recorder);
      const chart = await openChartAs(s, restrictedSession, cppRestricted, 'echart-fault-recovery-restricted');
      try {
        const { boxes, errors } = await historyBoxes(chart);
        h.assert(errors.length === 0, `The restricted login's chart printed load errors: ${JSON.stringify(errors)}`);
        h.assert(boxes.OMeds, 'The restricted login holds Other Meds but its chart shows that box empty');
        for (const code of ['FamHistory', 'RiskFactors', 'MedHistory']) {
          h.assert(!boxes[code], `The chart shows ${code} to a login without its section read: "${boxes[code]}"`);
        }
        const refused = s.recorder.badResponses.slice(mark.responses)
          .filter(entry => /\/CaseManagementView\b/.test(entry.url || ''));
        h.assert(refused.length === 0,
          `The chart's history sections were refused: ${JSON.stringify(refused.map(entry => entry.status))}`);
      } finally {
        await releaseChartLocks(restrictedSession.context, s.config.baseUrl, [chart]);
        await chart.close();
      }
    });

    await s.step('a login with the seeded nurse role sees the four history sections in the E-Chart', async () => {
      const nurse = fixture.addLogin('nurse');
      fixture.joinTestLoginPrograms(nurse, { copyDefaults: true });
      const nurseSession = await signIn(s, nurse);
      try {
        const chart = await openChartAs(s, nurseSession, nurse, 'echart-fault-recovery-nurse');
        // Each box is filled by its own request; give the slowest one time before reporting an empty box.
        await chart.waitForFunction(sections => sections.every(section => {
          const box = document.querySelector(section.box);
          return box && box.textContent.trim();
        }), HISTORY_SECTIONS, { timeout: 20000 }).catch(() => {});
        const { boxes, errors } = await historyBoxes(chart);
        h.assert(errors.length === 0, `The nurse's chart printed load errors: ${JSON.stringify(errors)}`);
        for (const section of HISTORY_SECTIONS) {
          h.assert(boxes[section.code], `The nurse's chart shows ${section.label} empty`);
        }
      } finally {
        try {
          await releaseChartLocks(nurseSession.context, s.config.baseUrl);
        } finally {
          await nurseSession.context.close();
        }
      }
    });

    await s.step('E-Chart keeps typed draft text when a note save is answered by the sign-in page', async () => {
      const chart = await s.chart();
      const noteBox = chart.locator('#caseManagementEntryForm textarea[name="caseNote_note"]');
      await noteBox.waitFor({ state: 'visible', timeout: 20000 });
      const draftText = `${marker} unsaved draft kept across sign-in page response`;
      await noteBox.fill(draftText);

      const mark = failureMark(s.recorder);
      let intercepted = false;
      const loginHtml = '<!doctype html><html><head><title>CARLOS Login</title></head><body><form id="loginForm"><input id="username" name="username"><input id="password" name="password"></form></body></html>';
      const saveHandler = async route => {
        const postData = route.request().postData() || '';
        if (route.request().method() === 'POST' && /(?:^|&)method=autosave(?:&|$)/.test(postData)) {
          intercepted = true;
          await route.fulfill({
            status: 200,
            contentType: 'text/html; charset=UTF-8',
            body: loginHtml,
          });
          return;
        }
        await route.continue();
      };
      await chart.route('**/CaseManagementEntry*', saveHandler);
      try {
        await chart.evaluate(() => {
          if (typeof autoSave === 'function') autoSave();
        });
        const deadline = Date.now() + 10000;
        while (!intercepted && Date.now() < deadline) {
          await new Promise(resolve => setTimeout(resolve, 100));
        }
        h.assert(intercepted, 'E-Chart autoSave did not issue a CaseManagementEntry method=autosave POST');

        const statusEl = chart.locator('#autosaveTime');
        await statusEl.waitFor({ state: 'attached', timeout: 10000 });
        await chart.waitForFunction(
          () => document.getElementById('autosaveTime')?.getAttribute('data-autosave-state') === 'failed',
          null,
          { timeout: 10000 },
        );
        const state = await statusEl.getAttribute('data-autosave-state');
        h.assert(state === 'failed',
          `E-Chart expected data-autosave-state="failed" after sign-in page response, got "${state}"`);

        const currentText = await noteBox.inputValue();
        h.assert(currentText.includes(draftText),
          `E-Chart lost typed draft after sign-in HTML response: got "${currentText}"`);
      } finally {
        await chart.unroute('**/CaseManagementEntry*', saveHandler);
        // Excuse expected console error emitted when autoSave rejects the sign-in HTML response.
        for (let i = s.recorder.consoleIssues.length - 1; i >= mark.console; i--) {
          if (/CaseManagement autoSave failed/i.test(s.recorder.consoleIssues[i].text || '')) {
            s.recorder.consoleIssues.splice(i, 1);
          }
        }
      }
    });
  } finally {
    await releaseChartLocks(s.context, s.config.baseUrl).catch(() => {});
    if (restrictedSession) await restrictedSession.context.close();
  }
}

if (require.main === module) {
  runWorkflow('echart-fault-recovery', workflow, { openPatient: true, openMaster: true });
}
module.exports = { workflow };
