#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Messenger Reply ▸ Send and Archive to a colleague who stopped being an active provider while the compose page was
 * open (#6934). A ticked recipient with no active provider record cannot receive a message and is left out; the reply
 * goes to the others. Before #6934 such a send failed with HTTP 500. It must not now reach fewer people than were chosen
 * without saying so, and Send and Archive must not archive the message replied to when the reply did not reach everyone
 * it was addressed to (review of #7415).
 *
 * User path: Schedule ▸ Msg ▸ a message from another provider ▸ Reply ▸ tick an owned colleague too ▸ (an
 * administrator deactivates the colleague meanwhile) ▸ Send and Archive.
 * Asserted:
 *   1. Reply ticks the sender, and the compose page lists the owned colleague as a local contact while active.
 *   2. With the colleague deactivated, Send and Archive posts once with archiveAfterSend=1 and both recipients; one reply
 *      is stored from the test login, delivered to the sender only, and nothing is delivered to the colleague. The sent
 *      page names the sender only, says that not everyone chosen received the message, and says how to archive the
 *      message replied to, which keeps its status for the test login.
 * Fixtures: one owned provider (a throwaway login fixture that never signs in) registered as a local Messenger contact;
 * one message seeded by SQL the way a local send writes it, from messenger contact 1 to the test login, with the run
 * marker in its subject. SKIP when contact 1 is not an active local member. Cleanup deletes every message whose subject
 * carries the marker with its delivery and patient-link rows, the owned contact registration and the owned provider.
 */
const fs = require('node:fs');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');

const TIMEOUT = 20000;
const SENDER = '1';
const q = h.sqlString;

/** English text of a bundle key from the source tree; null on a packaged host without src/. */
function englishMessage(key) {
  try {
    const bundle = path.join(__dirname, '..', 'src', 'main', 'resources', 'oscarResources_en.properties');
    const line = fs.readFileSync(bundle, 'utf8').split('\n').find(candidate => candidate.startsWith(`${key}=`));
    return line ? line.slice(key.length + 1).trim() : null;
  } catch {
    return null;
  }
}

async function settle(page) {
  await page.waitForLoadState('domcontentloaded', { timeout: TIMEOUT });
  await page.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
  await h.assertNotErrorPage(page, 'messenger page');
}

// A click that submits a form or follows a link in the same window.
async function clickAndLoad(page, locator, pathname) {
  await Promise.all([
    page.waitForResponse(r => r.request().isNavigationRequest() && r.frame() === page.mainFrame()
      && new URL(r.url()).pathname.endsWith(pathname), { timeout: TIMEOUT }),
    locator.click(),
  ]);
  await settle(page);
}

async function workflow(s) {
  const { sql, marker, config } = s;
  const self = s.provider;
  const subject = `${marker} partial delivery`;
  const owned = () => sql.rows(`SELECT messageid FROM messagetbl WHERE thesubject LIKE ${q(`%${marker}%`)}`).map(row => row[0]);

  const contacts = sql.rows(`SELECT DISTINCT g.provider_No FROM groupMembers_tbl g JOIN provider p ON p.provider_no=g.provider_No
    WHERE g.facilityId=0 AND p.status='1' ORDER BY g.provider_No`).map(row => row[0]);
  for (const needed of [SENDER, self]) {
    if (!contacts.includes(needed)) throw new h.SkipCheck(`Messenger contact ${needed} is not an active local member (contacts: ${contacts.join(', ')})`);
  }
  const location = sql.value('SELECT locationId FROM oscarcommlocations WHERE current1=1 LIMIT 1');
  h.assert(/^\d+$/.test(location), 'No current messenger location is configured');

  // The owned colleague: registered for cleanup before anything is written (cleanups run last-registered first).
  const colleague = throwawayLoginFixture({ sql, marker, provider: self, testUser: config.testUser });
  s.cleanup(() => colleague.cleanup());
  let contactOwned = false;
  s.cleanup(() => {
    const ids = owned();
    h.assert(ids.every(id => /^[1-9]\d*$/.test(id)), 'Invalid owned message identity');
    if (ids.length) {
      const list = ids.join(',');
      sql.execute(`DELETE FROM msgDemoMap WHERE messageID IN (${list});
        DELETE FROM messagelisttbl WHERE message IN (${list});
        DELETE FROM messagetbl WHERE messageid IN (${list}) AND thesubject LIKE ${q(`%${marker}%`)}`);
      h.assert(owned().length === 0 && sql.value(`SELECT COUNT(*) FROM messagelisttbl WHERE message IN (${list})`) === '0',
        'Owned messages or their deliveries remain');
    }
    if (contactOwned && colleague.providerNo) {
      const no = q(colleague.providerNo);
      h.assert(sql.value(`SELECT COUNT(*) FROM groupMembers_tbl WHERE provider_No=${no} AND (groupID<>0 OR facilityId<>0)`) === '0',
        'The owned colleague acquired a foreign Messenger membership; retaining it');
      h.assert(sql.value(`SELECT COUNT(*) FROM messagelisttbl WHERE provider_no=${no}`) === '0',
        'A message was delivered to the owned colleague outside this run; retaining it');
      sql.execute(`DELETE FROM groupMembers_tbl WHERE provider_No=${no} AND groupID=0 AND facilityId=0`);
      h.assert(sql.value(`SELECT COUNT(*) FROM groupMembers_tbl WHERE provider_No=${no}`) === '0', 'Owned contact registration remains');
    }
  });
  colleague.create({ roleNames: ['doctor'] });
  const colleagueNo = colleague.providerNo;
  h.assert(sql.value(`SELECT COUNT(*) FROM groupMembers_tbl WHERE provider_No=${q(colleagueNo)}`) === '0',
    'The owned colleague already has a Messenger membership');
  contactOwned = true;
  sql.execute(`INSERT INTO groupMembers_tbl(groupID,provider_No,facilityId) VALUES(0,${q(colleagueNo)},0)`);

  // Written the way MsgMessageData.sendMessage2 writes a local message.
  const messageId = sql.value(`INSERT INTO messagetbl(thedate,theime,themessage,thesubject,sentby,sentto,sentbyNo,sentByLocation,type)
    VALUES(CURDATE(),CURTIME(),${q(`${marker} please reply`)},${q(subject)},'FAKE-PW sender','FAKE-PW recipient',
      ${q(SENDER)},${location},0); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(messageId), 'Message fixture was not created');
  sql.execute(`INSERT INTO messagelisttbl(message,provider_no,status,remoteLocation,destinationFacilityId,sourceFacilityId)
    VALUES(${messageId},${q(self)},'new',${location},0,0)`);
  const statusOf = who => sql.value(`SELECT IFNULL(GROUP_CONCAT(status),'') FROM messagelisttbl WHERE message=${messageId}
    AND provider_no=${q(who)}`);

  let inbox;
  const colleagueBox = () => inbox.locator(`input[name="provider"][id^="0-"][value^="${colleagueNo}-"]`);

  await s.step('Reply ticks the sender and lists the active owned colleague as a local contact', async () => {
    ({ page: inbox } = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('a:has(#oscar_new_msg)').first(),
      { context: s.context, recorder: s.recorder, label: 'messenger-inbox', timeout: TIMEOUT }));
    await settle(inbox);
    await clickAndLoad(inbox, inbox.locator(`a[href*="/messenger/ViewMessage?messageID=${messageId}&"]`).first(), '/messenger/ViewMessage');
    await inbox.locator('#msgSubject').waitFor();
    await clickAndLoad(inbox, inbox.locator('button[formaction$="/messenger/ReplyToSender"]'), '/messenger/ReplyToSender');
    await inbox.locator('#subject').waitFor();
    const ticked = (await inbox.locator('input[name="provider"][id^="0-"]:checked').evaluateAll(boxes => boxes.map(box => box.value)))
      .map(value => value.split('-')[0]);
    h.assert(JSON.stringify(ticked) === JSON.stringify([SENDER]), `Reply ticked ${JSON.stringify(ticked)}, not the sender ${SENDER} alone`);
    h.assert(await colleagueBox().count() === 1, 'The compose page does not list the owned colleague as a local contact');
    await colleagueBox().check();
    await inbox.locator('#sendArchive').waitFor({ state: 'visible' });
  });

  await s.step('Send and Archive to a colleague deactivated meanwhile reaches the sender only, says so and keeps the message', async () => {
    // An administrator deactivates the colleague while the compose page is open.
    sql.execute(`UPDATE provider SET status='0' WHERE provider_no=${q(colleagueNo)} AND last_name=${q(marker)}`);
    h.assert(sql.value(`SELECT status FROM provider WHERE provider_no=${q(colleagueNo)}`) === '0', 'The owned colleague was not deactivated');
    const statusBefore = statusOf(self);
    const [reply] = await Promise.all([
      inbox.waitForResponse(r => r.request().method() === 'POST' && r.request().isNavigationRequest()
        && new URL(r.url()).pathname.endsWith('/messenger/CreateMessage'), { timeout: 30000 }),
      inbox.locator('#sendArchive').click(),
    ]);
    await settle(inbox);
    h.assert(reply.status() === 200 && Object.hasOwn(reply.headers(), h.APPLICATION_HEADER),
      `The partial Send and Archive answered HTTP ${reply.status()}, not the application's sent page`);
    const posted = new URLSearchParams(reply.request().postData() || '');
    h.assert(posted.get('archiveAfterSend') === '1' && posted.get('archiveMessageId') === messageId,
      'Send and Archive did not ask for the message replied to to be archived');
    const postedRecipients = posted.getAll('provider').map(value => value.split('-')[0]).sort();
    h.assert(JSON.stringify(postedRecipients) === JSON.stringify([SENDER, colleagueNo].sort()),
      `Send and Archive posted recipients ${JSON.stringify(postedRecipients)}, not the sender and the colleague`);

    const replies = sql.rows(`SELECT messageid, sentbyNo FROM messagetbl WHERE thesubject=${q(`Re:${subject}`)}`);
    h.assert(replies.length === 1 && replies[0][1] === self, `Send and Archive stored ${replies.length} replies, not one from ${self}`);
    const delivered = sql.rows(`SELECT provider_no FROM messagelisttbl WHERE message=${replies[0][0]} ORDER BY provider_no`).map(row => row[0]);
    h.assert(JSON.stringify(delivered) === JSON.stringify([SENDER]), `The reply was delivered to ${JSON.stringify(delivered)}, not to ${SENDER} alone`);
    h.assert(sql.value(`SELECT COUNT(*) FROM messagelisttbl WHERE provider_no=${q(colleagueNo)}`) === '0',
      'A message was delivered to the deactivated colleague');

    const confirmation = (await inbox.locator('div.alert-success[role="alert"]').innerText()).trim();
    h.assert(!confirmation.includes(marker), 'The sent page names the deactivated colleague among the recipients');
    const notReached = inbox.locator('[data-carlos-recipients-not-reached]');
    h.assert(await notReached.count() === 1 && await notReached.getAttribute('role') === 'alert',
      'The sent page does not say that not everyone chosen received the message');
    const expected = englishMessage('messenger.SentMessage.recipientsNotReached');
    if (expected) h.assert((await notReached.innerText()).trim() === expected, 'The not-reached warning shows other text');
    h.assert(await inbox.locator('[data-carlos-archive-after-send-failed]').count() === 1,
      'The sent page does not say how to archive the message replied to');
    h.assert(statusOf(self) === statusBefore && statusOf(self) !== 'del',
      `The message replied to changed to "${statusOf(self)}" for the test login after a reply that did not reach everyone`);
  });
}

if (require.main === module) runWorkflow('messenger-partial-delivery', workflow, { openPatient: false });
module.exports = { workflow };
