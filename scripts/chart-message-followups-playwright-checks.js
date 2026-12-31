#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/* Issue #4811: legacy chart tabs, independent inbox filters and private attachments on a packaged install.
 * Owns FAKE patients, an orphaned appointment and two messages. Cleanup deletes only the owned fixtures.
 * The older chart page is exercised before entering the modern chart, which selects its layout.
 */
const { authenticatedProbe } = require('./lib/authenticated-probe');
const h = require('./lib/playwright-harness');
const {runWorkflow} = require('./lib/workflow-session');
const {textPdf} = require('./lib/stored-pdf-documents');
const {csrfToken} = require('./lib/front-door-checks');
const {waitForNavbars} = require('./echart-navbar-modules-playwright-checks');
const q = h.sqlString;

async function workflow(s) {
  const {context, sql, patient, marker, provider, config} = s;
  const url = path => h.appUrl(config.baseUrl, path);
  const ids = [];
  s.cleanup(() => {
    sql.execute(`DELETE FROM casemgmt_cpp WHERE demographic_no=${patient}`);
    sql.execute(`DELETE FROM eChart WHERE demographicNo=${patient}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM casemgmt_cpp WHERE demographic_no=${patient}`) === '0',
      'Owned CPP remains after cleanup');
    h.assert(sql.value(`SELECT COUNT(*) FROM eChart WHERE demographicNo=${patient}`) === '0',
      'Owned legacy chart remains after cleanup');
  });
  s.cleanup(() => {
    if (!ids.length) return;
    sql.execute(`DELETE FROM messagelisttbl WHERE message IN (${ids.join(',')});
      DELETE FROM msgDemoMap WHERE messageID IN (${ids.join(',')});
      DELETE FROM messagetbl WHERE messageid IN (${ids.join(',')}) AND thesubject LIKE ${q(marker + '%')}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM messagetbl WHERE messageid IN (${ids.join(',')})`) === '0',
      'Owned follow-up messages remain after cleanup');
  });

  // This must precede every inbox/compose visit: a fresh login has no messaging bean.
  await s.step('document transfer works before the inbox has initialized messaging', async () => {
    const page = await context.newPage();
    await page.goto(url(`/messenger/Transfer/SelectItems?val1=spoofed-provider&val2=${patient}`));
    await h.assertNotErrorPage(page, 'fresh-login document transfer');
    const encoded = await page.locator('input[name="xmlDoc"]').inputValue();
    h.assert(Buffer.from(encoded, 'base64').toString('utf8').includes(marker),
      'The real transfer form did not contain the selected patient');
    await Promise.all([page.waitForNavigation(), page.getByRole('button', {name: 'Send These eDocs'}).click()]);
    await page.locator('#subject').waitFor();
    h.assert(new URL(page.url()).pathname.endsWith('/messenger/ViewCreateMessage'),
      'Submitting a first-use transfer lost its selection in an inbox redirect');
    h.assert((await page.locator('body').innerText()).includes('Message has attachments!'),
      'The first-use compose window has no staged patient attachment');
    await page.close();
  });

  await s.step('the report index renders provider choices without privacy filters', async () => {
    const page = await context.newPage();
    const response = await page.goto(url('/report/ViewReportindex'));
    h.assert(response.status() === 200, `Report index returned HTTP ${response.status()}`);
    await h.assertNotErrorPage(page, 'report index');
    h.assert(await page.locator(`select[name="provider_no"] option[value="${provider}"]`).count() > 0,
      'The report index did not render the logged-in provider');
    await page.close();
  });

  await s.step('an orphaned appointment does not prevent the day sheet from rendering', async () => {
    const missingPatient = Number(sql.value('SELECT MAX(demographic_no) FROM demographic')) + 100;
    const date = sql.value('SELECT CURDATE()');
    const [year, month, day] = date.split('-');
    const appointment = h.insertId(sql, `INSERT INTO appointment(provider_no,appointment_date,start_time,end_time,
        name,demographic_no,notes,reason,location,resources,type,style,billing,status,createdatetime,creator)
      VALUES(${q(provider)},${q(date)},'09:00:00','09:15:00',${q(marker + ' orphan')},${missingPatient},
        '','','','',NULL,'','','t',NOW(),${q(provider)})`, 'orphan appointment');
    s.cleanup(() => {
      sql.execute(`DELETE FROM appointment WHERE appointment_no=${appointment} AND name=${q(marker + ' orphan')}`);
      h.assert(sql.value(`SELECT COUNT(*) FROM appointment WHERE appointment_no=${appointment}`) === '0',
        'Owned orphan appointment remains after cleanup');
    });
    const response = await s.schedule.goto(url(`/provider/providercontrol?year=${year}&month=${month}&day=${day}`
      + `&view=1&curProvider=${encodeURIComponent(provider)}&displaymode=day&dboperation=searchappointmentday`));
    const appointmentLink = s.schedule.locator(`a[onclick*="/appointment/editappointment?appointment_no=${appointment}&"]`).first();
    h.assert(response.status() === 200, `The orphan appointment day sheet returned HTTP ${response.status()}`);
    h.assert(await appointmentLink.count() === 1,
      'The orphan appointment is absent from its provider and date on the day sheet');
    h.assert((await appointmentLink.getAttribute('data-title-full') || '').includes(marker + ' orphan'),
      'The orphan appointment lost its saved name in the full appointment tooltip');
  });

  await s.step('the legacy chart owner renders its current issues and populated client history tabs', async () => {
    const originalReminder = `${marker} original reminder`;
    sql.execute(`INSERT INTO casemgmt_cpp(demographic_no,provider_no,reminders,ongoingConcerns)
      VALUES(${patient},${q(provider)},${q(originalReminder)},'FAKE-PW concern')`);
    const page = await context.newPage();
    for (const [tab, text] of [['Current Issues', 'Issue Filter'], ['Client History', 'Social History']]) {
      const response = tab === 'Current Issues'
        ? await page.goto(url(`/CaseManagementView?method=view&demographicNo=${patient}&tab=${encodeURIComponent(tab)}`))
        : (await Promise.all([page.waitForNavigation(), page.getByText(tab, {exact: true}).click()]))[0];
      h.assert(response.status() === 200, `${tab} returned HTTP ${response.status()}`);
      await h.assertNotErrorPage(page, tab);
      h.assert((await page.locator('body').innerText()).includes(text), `${tab} failed to render its fragment`);
      h.assert(await page.locator('input[name="demographicNo"]').first().inputValue() === patient,
        `${tab} lost its patient context`);
    }
    const history = `${marker} patient history`;
    await page.getByLabel('Social History', {exact: true}).fill(history);
    await page.getByLabel('Other Support Systems', {exact: true}).fill(`${marker} support`);
    await Promise.all([page.waitForNavigation(), page.locator('input[type="submit"][value="Save"]').click()]);
    h.assert(sql.value(`SELECT socialHistory FROM casemgmt_cpp WHERE demographic_no=${patient}`) === history,
      'The legacy CPP form did not save the named patient history');
    h.assert(await page.getByLabel('Social History', {exact: true}).inputValue() === history,
      'The saved history was lost on redisplay');
    h.assert(sql.value(`SELECT reminders FROM casemgmt_cpp WHERE demographic_no=${patient}`) === originalReminder,
      'Saving history erased the reminder from another tab');
    await Promise.all([page.waitForNavigation(), page.getByText('Reminders', {exact: true}).first().click()]);
    h.assert(await page.getByLabel('Reminders', {exact: true}).inputValue() === originalReminder,
      'The reminder tab lost its saved text');
    await page.getByLabel('Reminders', {exact: true}).fill(`${marker} updated reminder`);
    await Promise.all([page.waitForNavigation(), page.locator('input[type="submit"][value="Save"]').click()]);
    h.assert(sql.value(`SELECT COUNT(*) FROM casemgmt_cpp WHERE demographic_no=${patient}
      AND socialHistory=${q(history)} AND otherSupportSystems=${q(marker + ' support')}
      AND reminders=${q(marker + ' updated reminder')}
      AND ongoingConcerns='FAKE-PW concern'`) === '1',
    'Saving the reminder lost history or other patient fields');
    await page.close();
  });

  await s.step('chart notes accept the patient alias and reject malformed identifiers', async () => {
    await s.chart();
    for (const parameter of ['demographicNo', 'demographic_no']) {
      const response = await context.request.get(url(`/casemgmt/ViewChartNotes?${parameter}=${patient}`));
      try {
        h.assert(response.status() === 200, `Chart notes with ${parameter} returned HTTP ${response.status()}`);
        const body = await response.text();
        h.assert(new RegExp(`name="demographicNo"[^>]*value="${patient}"`).test(body),
          `Chart notes with ${parameter} lost its canonical form patient`);
      } finally { await response.dispose(); }
    }
    for (const query of ['', '?demographic_no=invalid', '?demographicNo=0',
      '?demographicNo=-1', '?demographicNo=9999999999', '?demographicNo=']) {
      const response = await context.request.get(url('/casemgmt/ViewChartNotes' + query));
      try { h.assert(response.status() === 400,
        `Chart notes with ${query || 'no patient parameter'} returned HTTP ${response.status()}, expected 400`); }
      finally { await response.dispose(); }
    }
  });

  const location = sql.value('SELECT locationId FROM oscarcommlocations WHERE current1=1 LIMIT 1');
  h.assert(/^\d+$/.test(location), 'The installed clinic has no messenger location');
  for (const label of ['alpha', 'bravo']) {
    const id = h.insertId(sql, `INSERT INTO messagetbl(thedate, theime, themessage, thesubject,
        sentby, sentto, sentbyNo, sentByLocation, type, attachment)
      VALUES(CURDATE(),CURTIME(),'FAKE-PW content',${q(marker + ' ' + label)},'FAKE-PW sender','FAKE-PW recipient',
        ${q(provider)},${location},0,'<root/>')`, 'follow-up message');
    ids.push(id);
    sql.execute(`INSERT INTO messagelisttbl(message,provider_no,status,remoteLocation,destinationFacilityId,sourceFacilityId)
      VALUES(${id},${q(provider)},'new',${location},0,0);
      INSERT INTO msgDemoMap(messageID,demographic_no) VALUES(${id},${patient})`);
  }

  await s.step('the message E link opens its linked patient chart through the native href', async () => {
    const page = await context.newPage();
    try {
      await page.goto(url(`/messenger/ViewMessage?messageID=${ids[1]}`));
      await h.assertNotErrorPage(page, 'message with linked patient chart');
      const link = page.locator('a[href*="/encounter/IncomingEncounter"]');
      h.assert(await link.count() === 1, 'The owned message does not render one linked-patient E link');
      const expected = new URL(url('/encounter/IncomingEncounter'));
      const href = new URL(await link.getAttribute('href'), page.url());
      h.assert(href.origin === expected.origin && href.pathname === expected.pathname,
        'The message E href has an incorrect application context or encounter path');
      h.assert(JSON.stringify(href.searchParams.getAll('demographicNo')) === JSON.stringify([patient])
        && JSON.stringify(href.searchParams.getAll('curProviderNo')) === JSON.stringify([provider]),
      'The message E href does not identify the owned patient and provider exactly once');

      // A related opener may reuse the named chart; an unrelated messenger tab
      // opens a new one. Observe both real outcomes without changing window names.
      const named = [];
      for (const candidate of context.pages()) {
        if (candidate !== page && await candidate.evaluate(() => window.name).catch(() => '') === 'encounter') {
          named.push(candidate);
        }
      }
      const listeners = [];
      let timer;
      const opened = new Promise((resolve, reject) => {
        const popup = candidate => resolve(candidate);
        context.on('page', popup);
        listeners.push(() => context.off('page', popup));
        for (const candidate of named) {
          const navigate = frame => { if (frame === candidate.mainFrame()) resolve(candidate); };
          candidate.on('framenavigated', navigate);
          listeners.push(() => candidate.off('framenavigated', navigate));
        }
        timer = setTimeout(() => reject(new Error('The message E link opened no chart window')), 20000);
      });
      opened.catch(() => {});
      let chart;
      try {
        await link.click();
        chart = await opened;
      } finally {
        clearTimeout(timer);
        for (const detach of listeners) detach();
      }
      const entryPath = new URL(url('/CaseManagementEntry'));
      const viewPath = new URL(url('/CaseManagementView'));
      const isChartDestination = destination => destination.origin === entryPath.origin
        && (destination.pathname === viewPath.pathname || (destination.pathname === entryPath.pathname
          && destination.searchParams.get('method') === 'setUpMainEncounter'
          && destination.searchParams.get('chain') === 'list'));
      await chart.waitForURL(isChartDestination, {waitUntil: 'domcontentloaded'});
      await waitForNavbars(chart, 20000);
      const destination = new URL(chart.url());
      h.assert(isChartDestination(destination)
        && JSON.stringify(destination.searchParams.getAll('demographicNo')) === JSON.stringify([patient]),
      'The message E link opened an incorrect application path or patient chart');
      h.assert(destination.searchParams.getAll('chartContext').length === 1
        && Boolean(destination.searchParams.get('chartContext')),
      'The message E link did not establish exactly one signed chart context');
      h.assert(await chart.locator('#caseManagementEntryForm input[name="demographicNo"]').inputValue() === patient
        && await chart.evaluate(() => String(globalThis.demographicNo)) === patient,
        'The message E link rendered another patient in the chart editor');
    } finally { await page.close(); }
  });

  await s.step('two inbox windows retain their own searches after the other window changes its filter', async () => {
    const first = await context.newPage();
    const second = await context.newPage();
    for (const [page, label, order] of [[first, 'alpha', 'subject'], [second, 'bravo', 'from']]) {
      await page.goto(url('/messenger/DisplayMessages'));
      await page.locator('.page-header-search-form input[name="searchString"]').fill(marker + ' ' + label);
      await Promise.all([page.waitForNavigation(), page.locator('button[name="btnSearch"]').click()]);
      await Promise.all([page.waitForNavigation(), page.locator(`a[href*="?orderby=${order}&"]`).first().click()]);
    }
    await first.reload();
    h.assert(await first.locator('input[name="orderby"]').inputValue() === 'subject',
      "Reloading the first inbox adopted or toggled another window's sort");
    h.assert(await first.locator('.page-header-search-form input[name="searchString"]').inputValue() === marker + ' alpha',
      'Reloading the first inbox adopted the second inbox filter');
    h.assert((await first.locator('body').innerText()).includes(marker + ' alpha')
      && !(await first.locator('body').innerText()).includes(marker + ' bravo'),
    'The first inbox did not show only its own search results');
    await first.close();
    await second.close();
  });

  await s.step('Inbox and Sent return links retain their mailbox search and sort', async () => {
    for (const [box, button] of [['0', 'Back To Inbox'], ['1', 'Back to Sent']]) {
      const page = await context.newPage();
      await page.goto(url(`/messenger/DisplayMessages?boxType=${box}&orderby=subject&searchString=`
        + encodeURIComponent(marker + ' bravo')));
      await Promise.all([page.waitForNavigation(),
        page.locator(`a[href*="/messenger/ViewMessage?messageID=${ids[1]}&"]`).first().click()]);
      await h.assertNotErrorPage(page, `${button} message`);
      await Promise.all([page.waitForNavigation(), page.getByRole('link', {name: button, exact: true}).click()]);
      h.assert(await page.locator('.page-header-search-form input[name="searchString"]').inputValue() === marker + ' bravo',
        `${button} return lost the mailbox search`);
      h.assert(await page.locator('input[name="orderby"]').inputValue() === 'subject',
        `${button} return lost the mailbox sort`);
      h.assert(new URL(page.url()).searchParams.get('boxType') === box,
        `${button} return selected a different mailbox`);
      const body = await page.locator('body').innerText();
      h.assert(body.includes(marker + ' bravo') && !body.includes(marker + ' alpha'),
        `${button} return did not preserve the filtered results`);
      await page.close();
    }
  });

  await s.step('position navigation redirects to its resolved message and refuses a missing position', async () => {
    const route = `/messenger/ViewMessageByPosition?demographic_no=${patient}&orderBy=subject`;
    const found = await context.request.get(url(`${route}&messagePosition=0`), {maxRedirects: 0});
    try {
      h.assert(found.status() === 302, `Position navigation returned HTTP ${found.status()}`);
      const destination = new URL(found.headers().location, config.baseUrl);
      h.assert(destination.pathname.endsWith('/messenger/ViewMessage')
        && destination.searchParams.get('messageID') === ids[0]
        && destination.searchParams.get('demographic_no') === patient,
      'Position navigation lost its resolved message or patient on redirect');
    } finally { await found.dispose(); }
    const missing = await context.request.get(url(`${route}&messagePosition=99&messageID=${ids[1]}`),
      {maxRedirects: 0});
    try {
      h.assert(missing.status() === 404, 'A missing position accepted a caller-supplied message ID');
    } finally { await missing.dispose(); }
  });

  await s.step('shared chart messages require their linked patient and preserve that patient through quotes and attachments', async () => {
    let otherPatient;
    // demographic.last_name is VARCHAR(30); retain the full ownership marker and
    // a short suffix so both the privacy assertion and cleanup compare stored text.
    const otherName = `${marker} other`;
    h.assert(otherName.length <= 30, 'The other shared-message patient name exceeds its schema limit');
    s.cleanup(() => {
      if (!otherPatient) return;
      h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${otherPatient}
        AND last_name=${q(otherName)}`) === '1', 'The other shared-message patient ownership changed');
      sql.execute(`DELETE FROM msgDemoMap WHERE messageID=${ids[0]} AND demographic_no=${otherPatient};
        DELETE FROM demographic WHERE demographic_no=${otherPatient} AND last_name=${q(otherName)}`);
      h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${otherPatient}`) === '0',
        'The other shared-message patient remains after cleanup');
    });
    otherPatient = h.insertId(sql, `INSERT INTO demographic
        (last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,
         provider_no,hc_type,province,roster_status,lastUpdateDate)
      VALUES(${q(otherName)},'Workflow','1980','01','02','F','AC',${q(provider)},'ON','ON','NR',NOW())`,
    'other shared-message patient');
    h.assert(sql.value(`SELECT last_name FROM demographic WHERE demographic_no=${otherPatient}`) === otherName,
      'The other shared-message patient name was not stored intact');
    const pdf = textPdf(`${marker} shared chart attachment`);
    const pdfXml = `<PDF><FILE_ID>0</FILE_ID><STATUS>OK</STATUS><TITLE>${marker} shared chart attachment</TITLE>`
      + `<CONTENT>${pdf.toString('base64')}</CONTENT></PDF>`;
    sql.execute(`UPDATE messagetbl SET sentbyNo='0',pdfattachment=${q(pdfXml)} WHERE messageid=${ids[0]};
      DELETE FROM messagelisttbl WHERE message=${ids[0]}`);

    for (const route of [
      `/messenger/ViewMessage?messageID=${ids[0]}&from=encounter&demographic_no=${otherPatient}`,
      ...['ReplyToSender', 'ReplyToAll', 'ForwardMessage'].map(operation =>
        `/messenger/${operation}?messageNo=${ids[0]}&chartPatientNo=${otherPatient}`),
      `/messenger/ViewAttach?attachId=${ids[0]}&chartPatientNo=${otherPatient}`,
      `/messenger/ViewPDFAttach?attachId=${ids[0]}&chartPatientNo=${otherPatient}`,
      `/messenger/ViewPDFFile?attId=${ids[0]}&file_id=0&chartPatientNo=${otherPatient}`,
    ]) {
      const response = await context.request.get(url(route), {maxRedirects: 0});
      try {
        h.assert(response.status() === 404,
          `${route.split('?')[0]} accepted a patient not linked to the message (HTTP ${response.status()})`);
      } finally { await response.dispose(); }
    }

    // A message may be linked to several charts. The selected chart grants no access to
    // the other patient's name and must not select that patient for the resulting quote.
    sql.execute(`INSERT INTO msgDemoMap(messageID,demographic_no) VALUES(${ids[0]},${otherPatient})`);
    const page = await context.newPage();
    try {
      const detail = `/messenger/ViewMessage?messageID=${ids[0]}&from=encounter&demographic_no=${patient}`;
      for (const operation of ['ReplyToSender', 'ReplyToAll', 'ForwardMessage']) {
        const response = await page.goto(url(detail));
        h.assert(response.status() === 200, `Shared chart detail returned HTTP ${response.status()}`);
        await h.assertNotErrorPage(page, 'shared chart message detail');
        const body = await page.locator('body').innerText();
        h.assert(body.includes(marker + ' alpha') && !body.includes(otherName),
          'Shared chart detail lost the message or disclosed another linked patient');
        h.assert(await page.locator('form[action$="/messenger/ReplyToSender"] input[name="chartPatientNo"]').inputValue() === patient,
          'Shared chart detail lost the selected patient in its action form');
        for (const attachment of ['ViewAttach', 'ViewPDFAttach']) {
          const href = await page.locator(`a[href*="${attachment}?attachId="]`).first().getAttribute('href');
          h.assert(href.includes(`chartPatientNo=${patient}`), `${attachment} link lost the shared chart patient`);
        }
        // The legacy encounter detail does not display reply buttons. Open the same
        // read-only route that a reconstructed quote uses, retaining its explicit chart.
        const quote = await page.goto(url(`/messenger/${operation}?messageNo=${ids[0]}`
          + `&chartPatientNo=${patient}`));
        h.assert(quote.status() === 200, `${operation} from a shared chart returned HTTP ${quote.status()}`);
        await page.locator('#subject').waitFor();
        const expectedSubject = `${operation === 'ForwardMessage' ? 'Fwd:' : 'Re:'}${marker} alpha`;
        h.assert(await page.locator('#subject').inputValue() === expectedSubject,
          `${operation} from a shared chart lost its subject`);
        h.assert((await page.locator('textarea[name="message"]').inputValue()).includes('FAKE-PW content'),
          `${operation} from a shared chart lost its quote`);
        h.assert(await page.locator('input[name="demographic_no"]').inputValue() === patient,
          `${operation} from a shared chart selected another linked patient`);
        h.assert(new URL(page.url()).searchParams.get('chartPatientNo') === patient,
          `${operation} reload URL lost the shared chart patient`);
        await page.reload();
        h.assert(await page.locator('#subject').inputValue() === expectedSubject
          && await page.locator('input[name="demographic_no"]').inputValue() === patient,
        `${operation} reload lost the shared message or its selected patient`);
      }
    } finally { await page.close(); }

    for (const route of [`/messenger/ViewAttach?attachId=${ids[0]}`,
      `/messenger/ViewPDFAttach?attachId=${ids[0]}`,
      `/messenger/ViewPDFFile?attId=${ids[0]}&file_id=0`]) {
      const response = await context.request.get(url(`${route}&chartPatientNo=${patient}`), {maxRedirects: 0});
      try {
        h.assert(response.status() === 200, `${route.split('?')[0]} refused the linked chart (HTTP ${response.status()})`);
        if (route.includes('/ViewPDFFile?')) {
          h.assert((await response.body()).equals(pdf), 'Shared chart download returned another attachment');
        } else if (route.includes('/ViewPDFAttach?')) {
          const body = await response.text();
          h.assert(body.includes(`${marker} shared chart attachment`)
            && body.includes(`name="chartPatientNo" value="${patient}"`),
          'Shared PDF list lost its attachment or selected-patient download field');
        }
      } finally { await response.dispose(); }
    }
  });

  await s.step('unrelated providers cannot read, quote or download a saved message', async () => {
    // Remove this login's sender/recipient relationship while retaining the owned message.
    sql.execute(`UPDATE messagetbl SET sentbyNo='0' WHERE messageid=${ids[0]};
      DELETE FROM messagelisttbl WHERE message=${ids[0]}`);
    for (const route of [`/messenger/ViewMessage?messageID=${ids[0]}`,
      ...['ReplyToSender', 'ReplyToAll', 'ForwardMessage'].map(operation =>
        `/messenger/${operation}?messageNo=${ids[0]}`),
      `/messenger/ViewAttach?attachId=${ids[0]}`,
      `/messenger/ViewPDFAttach?attachId=${ids[0]}`,
      `/messenger/ViewPDFFile?attId=${ids[0]}&file_id=0`]) {
      const response = await context.request.get(url(route), {maxRedirects: 0});
      try {
        h.assert(response.status() === 404,
          `${route.split('?')[0]} disclosed an unrelated message (HTTP ${response.status()})`);
        const body = await response.text();
        h.assert(!body.includes(marker + ' alpha') && !body.includes('FAKE-PW content'),
          `${route.split('?')[0]} included the denied message in its error response`);
      } finally { await response.dispose(); }
    }
  });

  const post = async (path, fields) => {
    const token = await csrfToken(s.schedule, config.baseUrl);
    return context.request.post(url(path), {
      data: new URLSearchParams([...fields, ['CSRF-TOKEN', token]]).toString(),
      headers: {'Content-Type': 'application/x-www-form-urlencoded', 'CSRF-TOKEN': token},
      maxRedirects: 0,
    });
  };
  const messageState = () => JSON.stringify({
    recipients: sql.rows(`SELECT id,message,provider_no,status,remoteLocation,destinationFacilityId,sourceFacilityId
      FROM messagelisttbl WHERE message IN (${ids.join(',')}) ORDER BY id`),
    links: sql.rows(`SELECT messageID,demographic_no FROM msgDemoMap
      WHERE messageID IN (${ids.join(',')}) ORDER BY messageID,demographic_no`),
  });

  await s.step('shared chart reads preserve remote recipients and refuse message deletion and relinking', async () => {
    const remoteLocation = Number(sql.value('SELECT COALESCE(MAX(locationId),0) FROM oscarcommlocations')) + 1;
    h.assert(Number.isSafeInteger(remoteLocation) && remoteLocation > 0 && remoteLocation <= 2147483647,
      'The remote message location is invalid');
    sql.execute(`INSERT INTO messagelisttbl(message,provider_no,status,remoteLocation,destinationFacilityId,sourceFacilityId)
      VALUES(${ids[0]},${q(provider)},'new',${remoteLocation},0,0),
        (${ids[0]},${q(provider)},'new',${location},123456,0)`);
    const before = messageState();
    const page = await context.newPage();
    try {
      const response = await page.goto(url(`/messenger/ViewMessage?messageID=${ids[0]}`
        + `&from=encounter&demographic_no=${patient}`));
      h.assert(response.status() === 200, `Shared detail returned HTTP ${response.status()}`);
      await h.assertNotErrorPage(page, 'read-only shared chart message');
      h.assert((await page.locator('body').innerText()).includes(marker + ' alpha'),
        'The shared read positive control lost its message');
      h.assert(await page.locator('button[formaction$="/messenger/DeleteMessage"],input[name="linkDemo"]').count() === 0,
        'A shared chart message offered participant-only mutation controls');
      h.assert(messageState() === before, 'Reading a shared chart marked a remote recipient read or changed links');
    } finally { await page.close(); }
    for (const [path, fields] of [
      ['/messenger/DeleteMessage', [['messageNo', ids[0]], ['chartPatientNo', patient]]],
      ['/messenger/LinkMessageToDemographic', [['messageID', ids[0]], ['demographic_no', patient]]],
    ]) {
      const response = await post(path, fields);
      try {
        h.assert(response.status() === 404, `${path} allowed a shared reader to mutate a message (HTTP ${response.status()})`);
        h.assert(messageState() === before, `${path} changed a shared message after refusing its mutation`);
      } finally { await response.dispose(); }
    }
  });

  await s.step('patient-message unlink validates the complete selection before changing any association', async () => {
    const before = messageState();
    const route = `/messenger/DisplayDemographicMessages?demographic_no=${patient}`;
    const unlink = '/messenger/UnlinkDemographicMessages';
    const get = await authenticatedProbe({context, config},
      url(`${unlink}?demographic_no=${patient}&messageNo=${ids[1]}`), {maxRedirects: 0});
    try {
      h.assert(get.status() === 405 && get.headers().allow === 'POST',
        `An unlink GET did not require POST (HTTP ${get.status()})`);
      h.assert(messageState() === before, 'An unlink GET changed message associations');
    } finally { await get.dispose(); }
    // Put the authorized message first: a per-item authorize-then-remove loop would
    // silently unlink it before discovering that the second message is read-only.
    const mixed = await post(unlink, [
      ['demographic_no', patient], ['messageNo', ids[1]], ['messageNo', ids[0]],
    ]);
    try {
      h.assert(mixed.status() === 404, `A mixed-participation unlink returned HTTP ${mixed.status()}`);
      h.assert(messageState() === before, 'A refused mixed unlink partially removed an authorized association');
    } finally { await mixed.dispose(); }

    const page = await context.newPage();
    try {
      await page.goto(url(route));
      await h.assertNotErrorPage(page, 'linked-patient message list');
      await page.locator(`input[name="messageNo"][value="${ids[1]}"]`).check();
      const [response] = await Promise.all([page.waitForNavigation(),
        page.getByRole('button', {name: 'Unlink Messages', exact: true}).click()]);
      h.assert(response.status() === 200, `Authorized unlink returned HTTP ${response.status()}`);
      await h.assertNotErrorPage(page, 'authorized patient-message unlink');
      h.assert(sql.value(`SELECT COUNT(*) FROM msgDemoMap WHERE messageID=${ids[1]} AND demographic_no=${patient}`) === '0'
        && sql.value(`SELECT COUNT(*) FROM msgDemoMap WHERE messageID=${ids[0]} AND demographic_no=${patient}`) === '1',
      'Authorized unlink removed the wrong message association');
      h.assert(await page.locator(`input[name="messageNo"][value="${ids[1]}"]`).count() === 0
        && await page.locator(`input[name="messageNo"][value="${ids[0]}"]`).count() === 1,
      'The linked-patient message list did not reflect the authorized unlink');
    } finally { await page.close(); }
  });

  await s.step('mailbox and message-detail read archive and restore preserve every remote recipient', async () => {
    const remoteLocation = Number(sql.value('SELECT COALESCE(MAX(locationId),0) FROM oscarcommlocations')) + 1;
    const localLocations = [...new Set(['0', location])];
    sql.execute(`UPDATE messagetbl SET sentbyNo='0' WHERE messageid=${ids[1]};
      DELETE FROM messagelisttbl WHERE message=${ids[1]};
      INSERT INTO messagelisttbl(message,provider_no,status,remoteLocation,destinationFacilityId,sourceFacilityId)
      VALUES ${localLocations.map(local => `(${ids[1]},${q(provider)},'new',${local},0,0)`).join(',')},
        (${ids[1]},${q(provider)},'new',${remoteLocation},0,0),
        (${ids[1]},${q(provider)},'new',${location},123456,0)`);
    const remoteRows = () => JSON.stringify(sql.rows(`SELECT id,status,remoteLocation,destinationFacilityId,sourceFacilityId
      FROM messagelisttbl WHERE message=${ids[1]} AND (remoteLocation=${remoteLocation} OR destinationFacilityId=123456)
      ORDER BY id`));
    const remoteBefore = remoteRows();
    const page = await context.newPage();
    try {
      for (const [button, status, box] of [
        ['MarkMessagesRead', 'read', '0'], ['MarkMessagesUnread', 'new', '0'],
        ['ArchiveMessages', 'del', '0'], ['ReDisplayMessages', 'read', '2'],
      ]) {
        await page.goto(url(`/messenger/DisplayMessages?boxType=${box}&searchString=`
          + encodeURIComponent(marker + ' bravo')));
        await h.assertNotErrorPage(page, `mailbox before ${button}`);
        await page.locator(`input[name="messageNo"][value="${ids[1]}"]`).first().check();
        const [response] = await Promise.all([page.waitForNavigation(),
          page.locator(`button[formaction*="/messenger/${button}?"]`).filter({visible: true}).first().click()]);
        h.assert(response.status() === 200, `${button} returned HTTP ${response.status()}`);
        await h.assertNotErrorPage(page, button);
        h.assert(sql.value(`SELECT COUNT(*) FROM messagelisttbl WHERE message=${ids[1]}
          AND remoteLocation IN (${localLocations.join(',')}) AND destinationFacilityId=0 AND status=${q(status)}`)
          === String(localLocations.length), `${button} did not update every configured and legacy local recipient`);
        h.assert(remoteRows() === remoteBefore, `${button} changed a remote recipient with the same provider number`);
      }

      sql.execute(`UPDATE messagelisttbl SET status='new' WHERE message=${ids[1]}
        AND remoteLocation IN (${localLocations.join(',')}) AND destinationFacilityId=0`);
      await page.goto(url(`/messenger/ViewMessage?messageID=${ids[1]}&boxType=1`));
      await h.assertNotErrorPage(page, 'sent-mode message detail');
      h.assert(sql.value(`SELECT COUNT(*) FROM messagelisttbl WHERE message=${ids[1]}
        AND remoteLocation IN (${localLocations.join(',')}) AND destinationFacilityId=0 AND status='new'`)
        === String(localLocations.length), 'Sent-mode detail changed an unread recipient');
      await page.goto(url(`/messenger/ViewMessage?messageID=${ids[1]}`));
      await h.assertNotErrorPage(page, 'local recipient message detail');
      h.assert(sql.value(`SELECT COUNT(*) FROM messagelisttbl WHERE message=${ids[1]}
        AND remoteLocation IN (${localLocations.join(',')}) AND destinationFacilityId=0 AND status='read'`)
        === String(localLocations.length), 'Opening a message did not mark every local recipient read');
      h.assert(remoteRows() === remoteBefore, 'Opening a local message marked a remote recipient read');
      const refused = await authenticatedProbe({context, config}, url(`/messenger/DeleteMessage?messageNo=${ids[1]}`), {maxRedirects: 0});
      try {
        h.assert(refused.status() === 405 && refused.headers().allow === 'POST',
          `Message deletion did not require POST (HTTP ${refused.status()})`);
      } finally { await refused.dispose(); }
      const [deleted] = await Promise.all([page.waitForNavigation(), page.locator('button[formaction$="/messenger/DeleteMessage"]').click()]);
      h.assert(deleted.status() === 200, `Native message deletion returned HTTP ${deleted.status()}`);
      await h.assertNotErrorPage(page, 'native message deletion');
      h.assert(sql.value(`SELECT COUNT(*) FROM messagelisttbl WHERE message=${ids[1]}
        AND remoteLocation IN (${localLocations.join(',')}) AND destinationFacilityId=0 AND status='del'`)
        === String(localLocations.length), 'Native message deletion did not archive every local recipient');
      h.assert(remoteRows() === remoteBefore, 'Native message deletion archived a remote recipient');
    } finally { await page.close(); }
  });
}
if (require.main === module) runWorkflow('chart-message-followups', workflow);
module.exports = {workflow};
