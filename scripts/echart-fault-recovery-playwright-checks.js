#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Browser fault recovery and denied CPP list HTTP 403 checks (#6143, #6149, #6310).
 *
 * Verifies live against the installed application:
 * 1. (#6149) Administration panel hijacked form (`#addGroupForm` in Manage eForm Groups) receiving
 *    an HTTP 500 error displays `.carlos-admin-request-failed[role="alert"]`, preserves the typed
 *    group name, and keeps the submit control usable.
 * 2. (#6310) A user lacking `_newCasemgmt.otherMeds` / `_newCasemgmt.riskFactors` receives HTTP 403
 *    (not empty HTTP 200) on `CaseManagementView?method=listNotes` for those CPP sections.
 * 3. (#6143) In the live E-Chart, when an autosave POST to `CaseManagementEntry` is answered by a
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

    await s.step('denied CPP list POST returns HTTP 403 instead of empty HTTP 200', async () => {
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

      // Positive control: user holds _casemgmt.notes + _newCasemgmt.otherMeds so OMeds succeeds.
      const allowedResp = await postListNotes('OMeds');
      try {
        h.assert(allowedResp.status() === 200,
          `Expected HTTP 200 for permitted CPP section OMeds, got HTTP ${allowedResp.status()}`);
      } finally {
        await allowedResp.dispose();
      }

      // Denied CPP sections must fail with application HTTP 403 (not empty HTTP 200).
      for (const issueCode of ['RiskFactors', 'FamHistory', 'MedHistory']) {
        const resp = await postListNotes(issueCode);
        try {
          h.assert(resp.status() === 403 && Object.hasOwn(resp.headers(), h.APPLICATION_HEADER),
            `Expected application HTTP 403 for denied CPP section ${issueCode}, got HTTP ${resp.status()}`);
        } finally {
          await resp.dispose();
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
