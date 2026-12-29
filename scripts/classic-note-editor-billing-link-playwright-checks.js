#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * The classic note editor's "add billing" button opens one billing window for its own patient
 * (issue #4677).
 *
 * Index2.jsp stores the application context path as the session's casemgmt_oscar_baseurl, and
 * CaseManagementEntryController.prepareBillingUrl used to append request.getContextPath() to it again,
 * so the button opened /carlos/carlos/billing?... . The doubled path is not a billing page.
 *
 * User path: Schedule > Search > Master Record > E-Chart (entering the chart through Index2.jsp is what
 * stores casemgmt_oscar_baseurl in the session), then the classic note editor
 * (CaseManagementEntry?method=edit&from=casemgmt), which the chart window opens as a popup with itself as
 * window.opener. The editor shows the "add billing" button (billing role, not a TORONTO_RFQ install);
 * the E-Chart's own inline editor does not. The check clicks the button and follows the window it opens.
 *
 * Steps: the editor's Sign and include-issues checkboxes and its issue-row selects each have a label
 * (SonarCloud Web:InputWithoutLabelCheck); the button opens an address whose path is the application's /billing with the context path
 * exactly once; the popup is a usable billing page (the strict-page harness refuses an error page)
 * that names the owned patient; the address carries the owned patient's demographic_no and no other.
 *
 * Fixtures: the owned FAKE- patient only. The check reads and writes no billing rows (it closes the
 * billing window without saving), so cleanup has nothing to remove.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

/**
 * Opening the editor reloads its opener (the editor's init() calls window.opener.location.reload), and
 * the chart sends its note-lock release as a beacon from pagehide, which Chromium reports as an aborted
 * "ping" once the document is gone. That is the browser abandoning a load, not an application failure.
 * Excuse exactly those entries recorded since `mark` (a ping to CaseManagementEntry, ERR_ABORTED), and
 * only after the caller saw the chart reload; every other failure stays a finding.
 */
function consumeUnloadBeacons(recorder, mark) {
  for (let i = recorder.requestFailures.length - 1; i >= mark; i--) {
    const entry = recorder.requestFailures[i];
    if (entry.resourceType === 'ping' && /ERR_ABORTED/.test(entry.errorText || '')
        && new URL(entry.url).pathname.endsWith('/CaseManagementEntry')) {
      recorder.requestFailures.splice(i, 1);
    }
  }
}

const ADD_BILLING = 'input[type="button"][value="add billing"]';

/**
 * Opens the classic note editor from the chart window, waits for the chart reload the editor's init()
 * starts, runs `use(editor)`, then closes the editor and lets the chart settle.
 */
async function withEditor(s, use) {
  const { patient, provider, context, config, recorder } = s;
  const chart = await s.chart();
  const mark = recorder.requestFailures.length;
  let chartReloads = 0;
  chart.on('load', () => { chartReloads++; });
  // Opened from the chart window, as the classic editor's own entry points do: its init and unload
  // handlers read window.opener, and a page opened by direct navigation raises uncaught TypeErrors.
  const editorUrl = h.appUrl(config.baseUrl, `/CaseManagementEntry?${new URLSearchParams({
    method: 'edit', note_edit: 'new', from: 'casemgmt', demographicNo: patient, providerNo: provider })}`);
  const [editor] = await Promise.all([
    context.waitForEvent('page', { timeout: 20000 }),
    chart.evaluate(url => { window.open(url, '_blank'); }, editorUrl),
  ]);
  try {
    await editor.waitForLoadState('load');
    // init() runs from the editor's body onload; nothing reloads the chart when the editor closes.
    for (let waited = 0; chartReloads === 0 && waited < 20000; waited += 250) await editor.waitForTimeout(250);
    h.assert(chartReloads > 0, 'Opening the classic editor did not reload the chart window that opened it');
    await chart.waitForLoadState('load');
    await use(editor);
  } finally {
    if (!editor.isClosed()) await editor.close().catch(() => {});
    await chart.waitForLoadState('load').catch(() => {});
    await chart.waitForTimeout(2000);
    if (chartReloads > 0) consumeUnloadBeacons(recorder, mark);
  }
}

async function workflow(s) {
  const { patient, context, config } = s;
  const contextPath = new URL(config.baseUrl).pathname.replace(/\/+$/, '');

  await s.step('The editor names its Sign, include-issues and issue-row controls by label', () => withEditor(s, async editor => {
    await editor.locator(ADD_BILLING).first().waitFor({ state: 'visible', timeout: 30000 });
    for (const [label, name] of [['Sign', 'sign'], ['include checked issues in note', 'includeIssue']]) {
      const control = editor.getByLabel(label, { exact: true });
      h.assert(await control.count() === 1, `No single control is labelled "${label}"`);
      h.assert(await control.getAttribute('name') === name, `The control labelled "${label}" is not ${name}`);
    }
    const unlabelled = await editor.locator('select[name^="issueCheckList["]').evaluateAll(
      selects => selects.filter(select => !select.labels || select.labels.length === 0).map(select => select.name));
    h.assert(unlabelled.length === 0, `Issue-row selects without a label: ${unlabelled.join(', ')}`);
  }));

  await s.step('The add billing button opens the billing route with the context path exactly once', () => withEditor(s, async editor => {
    const button = editor.locator(ADD_BILLING).first();
    await button.waitFor({ state: 'visible', timeout: 30000 });
    const billing = await s.popup(editor, button, 'classic add billing');
    try {
      await billing.waitForLoadState('domcontentloaded');
      const opened = new URL(billing.url());
      h.assert(opened.pathname === `${contextPath}/billing`,
        `The billing window opened ${opened.pathname}, not ${contextPath}/billing`);
      h.assert(opened.searchParams.get('demographic_no') === patient,
        'The billing window is not for the owned patient');
      h.assert(opened.searchParams.getAll('demographic_no').length === 1,
        'The billing window names more than one patient');
      // The route must also be served: the doubled address was an application 404.
      const served = await context.request.get(opened.href, { failOnStatusCode: false, maxRedirects: 5 });
      h.assert(served.status() === 200, `The billing address answered ${served.status()}, not 200`);
    } finally {
      if (!billing.isClosed()) await billing.close().catch(() => {});
    }
  }));
}

module.exports = { workflow };
if (require.main === module) runWorkflow('classic-note-editor-billing-link', workflow, { openPatient: true });
