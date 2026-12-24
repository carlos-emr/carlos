#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Day Sheet acknowledgment write authorization (#6294).
 *
 * A user with `_report` read and `_appointment` read (but without `_appointment` write)
 * may preview the new-mode Day Sheet, must not be offered the acknowledgment submit form,
 * and must receive HTTP 403 on a direct POST attempt with zero status/archive mutation.
 * A user holding `_appointment` write acknowledges the rendered appointment cleanly.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { signIn } = require('./lib/authz-read-probe');
const { sessionToken } = require('./lib/mutation-replay');
const { runWorkflow } = require('./lib/workflow-session');

async function workflow(s) {
  const { sql, marker, patient, provider } = s;
  const fixture = authzReadFixture({ sql, marker, provider, testUser: s.config.testUser });
  s.cleanup(() => fixture.cleanup());

  const reason = `${marker} daysheet authz`;
  let apptOwner;
  s.cleanup(() => {
    if (!apptOwner) return;
    const ids = sql.rows(
      'SELECT appointment_no FROM appointment WHERE provider_no=? AND demographic_no=? AND reason=?',
      [apptOwner, Number(patient), reason],
    ).flat();
    h.assert(ids.every(id => /^[1-9]\d*$/.test(id)), 'Owned day-sheet appointment ID is invalid');
    for (const id of ids) {
      sql.execute('DELETE FROM appointmentArchive WHERE appointment_no=? AND demographic_no=?',
        [Number(id), Number(patient)]);
      sql.execute('DELETE FROM appointment WHERE appointment_no=? AND provider_no=? AND demographic_no=? AND reason=?',
        [Number(id), apptOwner, Number(patient), reason]);
    }
    h.assert(sql.value(
      'SELECT (SELECT COUNT(*) FROM appointment WHERE provider_no=? AND demographic_no=? AND reason=?)'
      + '+(SELECT COUNT(*) FROM appointmentArchive WHERE demographic_no=? AND reason=?)',
      [apptOwner, Number(patient), reason, Number(patient), reason],
    ) === '0', 'Owned day-sheet appointment or archive rows remain');
  });

  const readerRole = fixture.addRole({ _appointment: 'r', _demographic: 'r', _report: 'r', '_admin.reporting': 'r' });
  const writerRole = fixture.addRole({ _appointment: 'w', _demographic: 'r', _report: 'r', '_admin.reporting': 'r' });
  const reader = fixture.addLogin(readerRole);
  const writer = fixture.addLogin(writerRole);
  apptOwner = reader.providerNo;

  for (const login of [reader, writer]) {
    sql.execute(
      'INSERT INTO providersite (provider_no,site_id) SELECT ?,site_id FROM providersite WHERE provider_no=?',
      [login.providerNo, provider],
    );
  }

  const today = sql.value('SELECT CURDATE()');
  const apptId = Number(sql.insertId(
    `INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,
      demographic_no,reason,status,notes,type,creator,lastupdateuser,createdatetime,updatedatetime)
      VALUES (?,?,'10:00:00','10:15:00',?,?,?,'t','','',?,?,NOW(),NOW())`,
    [apptOwner, today, marker, Number(patient), reason, provider, provider],
  ));
  h.assert(Number.isInteger(apptId) && apptId > 0, 'Owned day-sheet appointment was not created');

  const apptState = () => sql.rows(
    'SELECT status,CAST(updatedatetime AS CHAR) FROM appointment WHERE appointment_no=? AND demographic_no=?',
    [apptId, Number(patient)],
  );
  const archiveCount = () => Number(sql.value(
    'SELECT COUNT(*) FROM appointmentArchive WHERE appointment_no=? AND demographic_no=?',
    [apptId, Number(patient)],
  ));

  let readerSession;
  let writerSession;
  try {
    let previewUrl;
    let writerSheet;
    let renderedDisplayedAppointment;

    await s.step('read-only user previews new Day Sheet without an acknowledgment form', async () => {
      readerSession = await signIn(s, reader);
      readerSession.context.on('page', page => h.wireStrictPage(page, 'daysheet-write-authz', s.recorder));
      const { page: index } = await ui.clickOpensPopupOrNavigates(
        readerSession.page,
        readerSession.page.locator("a[onclick*='/report/ViewReportindex']").first(),
        { context: readerSession.context, recorder: s.recorder, label: 'daysheet-authz-reader-index', timeout: 20000 },
      );
      await index.locator('#asdate').waitFor();
      await index.locator('select[name="provider_no"]').selectOption(apptOwner);
      await ui.pickDate(index, '#asdate', today);
      await ui.pickDate(index, '#aedate', today);
      await index.locator('select[name="sTime"]').selectOption('8');
      await index.locator('select[name="eTime"]').selectOption('20');
      const sheet = await ui.clickOpensPopup(index, index.getByRole('link', { name: 'All appointments' }),
        { context: readerSession.context, recorder: s.recorder, label: 'daysheet-authz-reader-preview', timeout: 20000 });
      const preview = new URL(sheet.url());
      h.assert(preview.pathname.endsWith('/report/ViewReportdaysheet'), 'Opener reached an unexpected route');
      preview.searchParams.set('dsmode', 'new');
      const response = await sheet.goto(preview.href, { waitUntil: 'domcontentloaded' });
      h.assert(response.status() === 200, `Reader new-mode Day Sheet preview returned HTTP ${response.status()}`);
      await h.assertNotErrorPage(sheet, 'reader day-sheet preview');
      const bodyText = await sheet.locator('tbody').innerText();
      h.assert(bodyText.includes(reason), 'Reader Day Sheet preview omitted the owned appointment');
      h.assert(await sheet.locator('form:has(input[name="acknowledge"][value="true"])').count() === 0,
        'Read-only user was offered the Day Sheet acknowledgment form');
      h.assert(apptState()[0][0] === 't' && archiveCount() === 0, 'Preview mutated the appointment or archive');
      previewUrl = preview;
    });

    await s.step('direct acknowledgment POST by read-only user is refused 403 without mutating appointment', async () => {
      // Open the writer's preview first (without acknowledging) to read the exact server-rendered
      // `displayedAppointment` editVersion token so DB/JVM timezone differences cannot cause drift.
      writerSession = await signIn(s, writer);
      writerSession.context.on('page', page => h.wireStrictPage(page, 'daysheet-write-authz', s.recorder));
      const { page: writerIndex } = await ui.clickOpensPopupOrNavigates(
        writerSession.page,
        writerSession.page.locator("a[onclick*='/report/ViewReportindex']").first(),
        { context: writerSession.context, recorder: s.recorder, label: 'daysheet-authz-writer-index', timeout: 20000 },
      );
      await writerIndex.locator('#asdate').waitFor();
      await writerIndex.locator('select[name="provider_no"]').selectOption(apptOwner);
      await ui.pickDate(writerIndex, '#asdate', today);
      await ui.pickDate(writerIndex, '#aedate', today);
      await writerIndex.locator('select[name="sTime"]').selectOption('8');
      await writerIndex.locator('select[name="eTime"]').selectOption('20');
      writerSheet = await ui.clickOpensPopup(writerIndex, writerIndex.getByRole('link', { name: 'All appointments' }),
        { context: writerSession.context, recorder: s.recorder, label: 'daysheet-authz-writer-preview', timeout: 20000 });
      const writerPreview = new URL(writerSheet.url());
      writerPreview.searchParams.set('dsmode', 'new');
      const writerPreviewResp = await writerSheet.goto(writerPreview.href, { waitUntil: 'domcontentloaded' });
      h.assert(writerPreviewResp.status() === 200, `Writer Day Sheet preview returned HTTP ${writerPreviewResp.status()}`);
      const tokenInputs = writerSheet.locator('form:has(input[name="acknowledge"][value="true"]) input[name="displayedAppointment"]');
      const renderedTokens = await tokenInputs.evaluateAll(nodes => nodes.map(n => n.value));
      renderedDisplayedAppointment = renderedTokens.find(val => val.startsWith(`${apptId}:`));
      h.assert(renderedDisplayedAppointment,
        `Writer Day Sheet preview did not render displayedAppointment token for ${apptId}: ${JSON.stringify(renderedTokens)}`);

      const before = apptState();
      const token = await sessionToken(readerSession.page, s.config.baseUrl);
      const form = new URLSearchParams({
        dsmode: 'new',
        provider_no: apptOwner,
        sdate: today,
        edate: today,
        sTime: '8',
        eTime: '20',
        acknowledge: 'true',
        displayedAppointmentCount: '1',
        displayedAppointment: renderedDisplayedAppointment,
      });
      const response = await readerSession.context.request.post(
        h.appUrl(s.config.baseUrl, '/report/ViewReportdaysheet'),
        {
          headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
            Origin: s.config.baseUrl.origin,
            Referer: previewUrl.href,
            'X-Requested-With': 'XMLHttpRequest',
            'CSRF-TOKEN': token,
          },
          data: form.toString(),
          maxRedirects: 0,
        },
      );
      try {
        h.assert(response.status() === 403 && Object.hasOwn(response.headers(), h.APPLICATION_HEADER),
          `Read-only Day Sheet acknowledge POST returned HTTP ${response.status()} instead of application 403`);
      } finally {
        await response.dispose();
      }
      h.assert(JSON.stringify(apptState()) === JSON.stringify(before) && archiveCount() === 0,
        'Refused read-only acknowledgment mutated the appointment or archive');
    });

    await s.step('user with _appointment write acknowledges the rendered Day Sheet appointment', async () => {
      const ackButton = writerSheet.locator('form:has(input[name="acknowledge"][value="true"]) button[type="submit"]');
      h.assert(await ackButton.count() === 1, 'Authorized writer has no Day Sheet acknowledgment button');
      await ui.clickAndAwaitReload(writerSheet, ackButton, { label: 'writer acknowledge day sheet', timeout: 20000 });
      h.assert(apptState()[0][0] === 'T' && archiveCount() === 1,
        'Authorized writer acknowledgment did not update status to T and write 1 archive row');
    });
  } finally {
    if (readerSession) await readerSession.context.close();
    if (writerSession) await writerSession.context.close();
  }
}

if (require.main === module) {
  runWorkflow('daysheet-write-authz', workflow, { openPatient: true, openMaster: false });
}
module.exports = { workflow };
