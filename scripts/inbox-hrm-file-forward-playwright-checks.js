#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Inbox "Forward" and "File" on hospital reports (issue #6990), on a page that also lists a
 * hospital report with no result status (issue #7001).
 *
 * User path (the shared test login unless stated):
 *   Schedule > Inbox > list mode, filtered to the owned patient > tick a hospital report >
 *   Forward > provider search > Forward.
 *   A throwaway second provider signs in > Inbox: the forwarded report is listed.
 *   Inbox > list mode > tick another hospital report > File.
 *
 * inbox-file-forward drives the same two buttons for HL7 labs and documents. For a hospital
 * report both used to answer success and do nothing: the buttons wrote providerLabRouting, which
 * the hospital-report inbox never reads, so a forwarded report reached nobody and a filed one was
 * back in the list on the next refresh. And one report whose XML carries no ResultStatus element
 * emptied the whole list for everyone it was on the page of.
 *
 * Asserted, on owned rows only:
 *   1. The Inbox, filtered to the owned patient, lists the three owned reports, including the one
 *      with no result status.
 *   2. Forward posts exactly the ticked report and the chosen provider (200); the recipient gets
 *      one unsigned HRMDocumentToProvider row for it and none for the other two; the sender's own
 *      row is unchanged, and nothing is written to providerLabRouting.
 *   3. The recipient, signed in, finds that report, and only that report, in their own Inbox.
 *   4. File posts exactly the ticked report (200); the sender's row is signed off with a time, the
 *      report leaves the list and is still gone after a new search; the other two reports and the
 *      recipient's row are untouched, and the recipient still sees the report forwarded to them.
 *
 * Fixtures: the owned FAKE- patient (its NULL HIN set to the empty HIN the demographic form
 * stores, which the Inbox name search needs); a throwaway provider login that is the recipient
 * (lib/throwaway-login-fixture.js); three owned text HRM XML files in DOCUMENT_DIR (one rewritten
 * without its ResultStatus element) with their HRMDocument, HRMDocumentToDemographic and
 * HRMDocumentToProvider rows. Cleanup removes exactly those rows and files and the throwaway
 * login, and asserts them gone; a providerLabRouting row that already carried one of the new
 * report numbers (the pre-fix Forward wrote such rows) is left as it was. Requires DOCUMENT_DIR
 * (or RX_FAX_DOCUMENT_DIR); SKIPs without it, before any database setup.
 */
const fs = require('node:fs');
const h = require('./lib/playwright-harness');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');
const { openSecondSession } = require('./lib/concurrency-support');
const { captureRequest } = require('./lib/get-reject-probe');
const { createOwnedHrmReport } = require('./lib/gap-records-hrm-fixture');
const { openInbox, openSidebar, setMode, search, forwardTo } = require('./inbox-file-forward-playwright-checks');
const { shownRows } = require('./inboxhub-filters-playwright-checks');

const NAME = 'inbox-hrm-file-forward';
const TIMEOUT = 30000;
const q = h.sqlString;

async function workflow(s) {
  const { sql, marker, patient, provider, config, recorder } = s;
  sql.execute(`UPDATE demographic SET hin='' WHERE demographic_no=${patient} AND last_name=${q(marker)}`);

  const recipient = throwawayLoginFixture({ sql, marker, provider, testUser: config.testUser });
  s.cleanup(() => recipient.cleanup());
  recipient.create();
  const recipientNo = recipient.providerNo;

  // Three reports for the one patient, each unsigned in the test provider's inbox.
  const reports = {};
  for (const suffix of ['forward', 'file', 'nostatus']) {
    const report = createOwnedHrmReport({ sql, marker, suffix, description: `${marker} ${suffix}`,
      reportText: `${marker} HRM report to ${suffix}` });
    s.cleanup(() => report.remove());
    const id = report.create();
    if (suffix === 'nostatus') {
      // #7001: a report as some hospitals send it, with no ResultStatus element at all.
      const xml = fs.readFileSync(report.file, 'utf8');
      const without = xml.replace(/\s*<ResultStatus>[^<]*<\/ResultStatus>/, '');
      h.assert(without !== xml && !without.includes('ResultStatus'), 'The fixture report still carries a result status');
      fs.writeFileSync(report.file, without);
    }
    sql.execute(`INSERT INTO HRMDocumentToDemographic (demographicNo,hrmDocumentId,timeAssigned) VALUES (${patient},${q(id)},NOW());
      INSERT INTO HRMDocumentToProvider (providerNo,hrmDocumentId,signedOff,viewed) VALUES (${q(provider)},${q(id)},0,0)`);
    reports[suffix] = id;
  }
  const all = Object.values(reports);
  const identities = ids => ids.map(id => `HRM:${id}`).sort();
  /** One provider's routing rows for a report: "signedOff|has a sign-off time", one entry per row. */
  const routing = (id, providerNo) => sql.value(`SELECT IFNULL(GROUP_CONCAT(CONCAT(IFNULL(signedOff,'null'),'|',
      IF(signedOffTimestamp IS NULL,'no time','time')) ORDER BY id),'') FROM HRMDocumentToProvider
    WHERE hrmDocumentId=${q(id)} AND providerNo=${q(providerNo)}`);
  h.assert(all.every(id => /^[1-9]\d*$/.test(id)), 'An owned report has no numeric id');
  // providerLabRouting rows are not tied to an HRMDocument: one the pre-fix Forward wrote may
  // already carry a new report's number. Such rows are not this check's; it neither counts them as
  // written by Forward or File nor deletes them.
  const labRoutingIds = () => sql.value(`SELECT IFNULL(GROUP_CONCAT(id ORDER BY id),'') FROM providerLabRouting
    WHERE lab_type='HRM' AND lab_no IN (${all.join(',')})`);
  const preexisting = labRoutingIds();
  h.assert(/^(\d+(,\d+)*)?$/.test(preexisting), 'The existing lab routing rows could not be read');
  const labRoutingUnchanged = () => labRoutingIds() === preexisting;
  s.cleanup(() => sql.execute(`DELETE FROM providerLabRouting WHERE lab_type='HRM' AND lab_no IN (${all.join(',')})${
    preexisting ? ` AND id NOT IN (${preexisting})` : ''}`));

  let sender;
  let second;
  let recipientInbox;

  await s.step('the Inbox lists the three owned hospital reports, one of them with no result status', async () => {
    sender = await openInbox(s.schedule, s.context, recorder, `${NAME}-sender`);
    await setMode(sender, 'list');
    await openSidebar(sender);
    await sender.locator('#statusNew').check();
    await sender.locator('#specificPatients').check();
    await sender.locator('#inputLastName').fill(marker);
    await search(sender);
    h.assert(JSON.stringify(await shownRows(sender)) === JSON.stringify(identities(all)),
      `The filtered Inbox does not list exactly the owned hospital reports (${JSON.stringify(await shownRows(sender))})`);
  });

  await s.step('Forward routes the ticked hospital report to the chosen provider and leaves every other row alone', async () => {
    const before = routing(reports.forward, provider);
    await sender.locator(`input[name="flaggedLabs"][value="${reports.forward}:HRM"]`).check();
    h.assert(await sender.locator('#topFBtn').isVisible(), 'The Inbox list offers no Forward button');
    await sender.locator('#topFBtn').click();
    const forwarded = await forwardTo(sender, sender, recipientNo, `${marker}, Throwaway`);
    h.assert(forwarded.status === 200, `ReportReassign answered HTTP ${forwarded.status}`);
    h.assert(forwarded.params.get('flaggedLabs') === JSON.stringify({ files: [`${reports.forward}:HRM`] }),
      'Forward did not post exactly the ticked hospital report');
    h.assert(forwarded.params.get('selectedProviders') === JSON.stringify({ providers: [recipientNo] }),
      'Forward did not post exactly the chosen provider');
    await expectValue(sql, `SELECT COUNT(*) FROM HRMDocumentToProvider WHERE hrmDocumentId=${q(reports.forward)}
      AND providerNo=${q(recipientNo)}`, '1', 'Forwarding the hospital report gave the recipient no routing row');
    h.assert(routing(reports.forward, recipientNo) === '0|no time', `The recipient's row is not unsigned: ${routing(reports.forward, recipientNo)}`);
    h.assert(routing(reports.forward, provider) === before, 'Forwarding changed the sender\'s own row');
    h.assert(routing(reports.file, recipientNo) === '' && routing(reports.nostatus, recipientNo) === '',
      'Forwarding one report routed another one to the recipient');
    h.assert(labRoutingUnchanged(), 'Forwarding a hospital report wrote a lab routing row, which the hospital-report inbox never reads');
  });

  await s.step('the recipient finds the forwarded hospital report, and only that one, in their own Inbox', async () => {
    second = await openSecondSession(s, { label: `${NAME}-recipient`, openMaster: false,
      config: { ...config, testUser: recipient.username } });
    recipientInbox = await openInbox(second.schedule, second.context, recorder, `${NAME}-recipient-inbox`);
    await setMode(recipientInbox, 'list');
    await search(recipientInbox);
    h.assert(JSON.stringify(await shownRows(recipientInbox)) === JSON.stringify(identities([reports.forward])),
      `The recipient's Inbox does not list exactly the forwarded report (${JSON.stringify(await shownRows(recipientInbox))})`);
  });

  await s.step('File signs the ticked hospital report off for the sender, and it stays out of the list', async () => {
    const row = sender.locator(`tr[data-lab-type="HRM"][data-segment-id="${reports.file}"]`);
    await row.first().waitFor({ state: 'visible', timeout: TIMEOUT });
    await sender.locator(`input[name="flaggedLabs"][value="${reports.file}:HRM"]`).check();
    h.assert(await sender.locator('#topFileBtn').isVisible(), 'The Inbox list offers no File button');
    const filed = await captureRequest(sender, url => url.pathname.endsWith('/oscarMDS/FileLabs'),
      () => sender.locator('#topFileBtn').click());
    h.assert(filed.status === 200, `FileLabs answered HTTP ${filed.status}`);
    h.assert(JSON.stringify(JSON.parse(filed.params.get('flaggedLabs') || '{}').files) === JSON.stringify([`${reports.file}:HRM`]),
      'File did not post exactly the ticked hospital report');
    await expectValue(sql, `SELECT IFNULL(GROUP_CONCAT(signedOff),'') FROM HRMDocumentToProvider
      WHERE hrmDocumentId=${q(reports.file)} AND providerNo=${q(provider)}`, '1', 'File did not sign the report off for the sender');
    h.assert(routing(reports.file, provider) === '1|time', `The sign-off carries no time: ${routing(reports.file, provider)}`);
    await row.first().waitFor({ state: 'detached', timeout: TIMEOUT });
    // The defect was a report that came back: ask the server for the list again.
    await search(sender);
    h.assert(JSON.stringify(await shownRows(sender)) === JSON.stringify(identities([reports.forward, reports.nostatus])),
      `After filing, a new search does not list exactly the two unfiled reports (${JSON.stringify(await shownRows(sender))})`);
    h.assert(routing(reports.forward, provider) === '0|no time' && routing(reports.nostatus, provider) === '0|no time',
      'Filing one report signed off another one');
    h.assert(routing(reports.forward, recipientNo) === '0|no time', 'Filing changed the recipient\'s row');
    h.assert(labRoutingUnchanged(), 'Filing a hospital report wrote a lab routing row');
    await search(recipientInbox);
    h.assert(JSON.stringify(await shownRows(recipientInbox)) === JSON.stringify(identities([reports.forward])),
      'The recipient no longer sees the report forwarded to them');
  });
}

module.exports = { workflow };
/** The report files go to the installed document store: SKIP before any setup without one. */
function preflightConfig() {
  if (!process.env.DOCUMENT_DIR && !process.env.RX_FAX_DOCUMENT_DIR) {
    throw new h.SkipCheck('Set DOCUMENT_DIR to the installed document store');
  }
}

module.exports.preflightConfig = preflightConfig;
if (require.main === module) runWorkflow(NAME, workflow, { openPatient: true, preflightConfig });
