#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Special characters and field lengths in tickler text and Messenger subject/body (wave 6, boundary values).
 * User path: Master Record > Tickler > Add Tickler > text > Save, then Schedule > Msg > Compose > recipient >
 * subject + body > Send Message > the message in the inbox > Reply > read the reply.
 * Asserts: a tickler text with an apostrophe, accents, CJK, an emoji, "&amp;", quotes, backslash, "%41", "+"
 * and ";" is stored byte for byte and listed unchanged; a message subject that fills the 128-character column
 * and a body with the same characters are stored whole and shown unchanged in the viewer, print and reply.
 * A subject past the column and a tickler text past the former 65,535-byte TEXT limit must be refused,
 * visibly limited or stored whole.
 * Fixtures: the owned FAKE- patient (lib/workflow-session.js); ticklers and messages carry the run marker and
 * are deleted by cleanup, which asserts they are gone.
 * Implements the wave-6 "boundary values" pattern, Part 1 (tickler text, message subject/body).
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const b = require('./lib/boundary-values');
const { runWorkflow } = require('./lib/workflow-session');
const { clickAndLoad } = require('./messenger-demographic-link-playwright-checks');
const { masterRecordLink } = require('./lib/master-record-link');


function fillCodePoints(length, parts, pad = 'x') {
  let value = '';
  for (const part of parts) {
    const next = value + (value ? ' ' : '') + part;
    if (b.cpLength(next) <= length) value = next;
  }
  return value + pad.repeat(length - b.cpLength(value));
}

/** True when every part occurs in `text`, each after the end of the previous one (whitespace collapsed, as a page shows it). */
function inOrder(text, parts) {
  const flat = String(text).replace(/\s+/g, ' ');
  let from = 0;
  for (const part of parts) {
    const at = flat.indexOf(part.replace(/\s+/g, ' '), from);
    if (at < 0) return false;
    from = at + part.length;
  }
  return true;
}

async function pollFor(sql, query, predicate, message) {
  const deadline = Date.now() + 20000;
  let value;
  do {
    value = sql.value(query);
    if (predicate(value)) return value;
    await new Promise(resolve => setTimeout(resolve, 250));
  } while (Date.now() < deadline);
  h.assert(false, message);
  return value;
}

// Choose the login's existing, native clinic and assignee; never create a site or change a preference.
async function prepareTicklerAssignee(s, add) {
  const { patient, provider, sql } = s;
  h.assert(/^[1-9]\d*$/.test(String(patient)) && /^[1-9]\d{0,5}$/.test(String(provider)),
    'The tickler fixture identity is invalid');
  h.assert(await add.locator('form[name="serviceform"] input[name="demographic_no"]').last().inputValue() === String(patient),
    'The tickler form belongs to another patient');
  const site = add.locator('select[name="site"]');
  if (await site.count()) {
    if (!(await site.isVisible())) await add.locator('#nameWrapper a').click();
    const authorized = sql.rows(`SELECT s.name FROM site s JOIN providersite ps ON ps.site_id=s.site_id
      WHERE ps.provider_no=${h.sqlString(provider)} AND s.status<>0 ORDER BY s.site_id`).map(row => row[0]);
    const offered = await site.locator('option').evaluateAll(options => options
      .filter(option => !option.disabled && !option.closest('optgroup')?.disabled).map(option => option.value));
    const clinic = authorized.find(name => name && name !== 'none' && authorized.filter(value => value === name).length === 1
      && offered.filter(value => value === name).length === 1);
    h.assert(clinic, 'No unambiguous authorized clinic is offered by the native tickler form');
    await site.selectOption(clinic);
  }
  const assignee = add.locator('select[name="task_assigned_to"]').first();
  await assignee.locator('option').filter({ hasText: /./ }).first().waitFor({ state: 'attached', timeout: 20000 });
  h.assert(await assignee.locator('option').evaluateAll((options, value) => options.filter(option => option.value === value && !option.disabled && !option.closest('optgroup')?.disabled).length, String(provider)) === 1,
    'The native tickler form does not offer the configured login as an assignee');
  await assignee.selectOption(String(provider));
  await add.waitForFunction(({ patient, provider }) => {
    const form = document.forms.namedItem('serviceform');
    return form && form.elements.namedItem('demographic_no').value === patient
      && form.elements.namedItem('task_assigned_to').value === provider;
  }, { patient: String(patient), provider: String(provider) }, { timeout: 20000 });
}

async function workflow(s) {
  const { sql, marker, patient, provider } = s;
  const T = b.TOKENS;
  const parts = [T.apostrophe, T.latin, T.cjk, T.emoji, T.entity, T.quotes, T.backslash, T.percent, T.plus, T.semicolon];
  const ownedTicklers = `demographic_no=${patient} AND message LIKE ${h.sqlString(`${marker}%`)}`;
  const replySubject = h.sqlString(`Re:${marker}%`);
  const messageIds = () => sql.rows(`SELECT messageid FROM messagetbl
    WHERE thesubject LIKE ${h.sqlString(`${marker}%`)} OR thesubject LIKE ${replySubject}`).map(row => row[0]);
  s.cleanup(() => {
    const ids = sql.rows(`SELECT tickler_no FROM tickler WHERE ${ownedTicklers}`).map(row => row[0]);
    h.assert(ids.every(id => /^[1-9]\d*$/.test(id)), 'Owned tickler id is invalid');
    if (ids.length) {
      sql.execute(`DELETE FROM ticklerdocs WHERE tickler_id IN (${ids.join(',')});
        DELETE FROM tickler_comments WHERE tickler_no IN (${ids.join(',')});
        DELETE FROM tickler_update WHERE tickler_no IN (${ids.join(',')});
        DELETE FROM tickler WHERE ${ownedTicklers} AND tickler_no IN (${ids.join(',')})`);
    }
    h.assert(sql.value(`SELECT COUNT(*) FROM tickler WHERE ${ownedTicklers}`) === '0', 'Owned ticklers were not removed');
    const list = messageIds();
    list.forEach(id => h.assert(/^[1-9]\d*$/.test(id), 'Owned message id is invalid'));
    if (list.length) {
      sql.execute(`DELETE FROM messagelisttbl WHERE message IN (${list.join(',')});
        DELETE FROM msgDemoMap WHERE messageID IN (${list.join(',')});
        DELETE FROM messagetbl WHERE messageid IN (${list.join(',')})`);
    }
    h.assert(messageIds().length === 0, 'Owned messages were not removed');
  });

  // allowRefusal: a long text may be refused (the page alerts "could not be saved"); report that instead of waiting for a
  // success marker that will never come. Returns {list, refusal} with refusal the alert text or null.
  async function addTickler(text, { allowRefusal = false } = {}) {
    const list = await s.popup(s.master, masterRecordLink(s.master, '/tickler/ViewTicklerMain').first(), 'patient-tickler-list');
    const add = await s.popup(list, list.locator('input.btn-primary[onclick*="/tickler/ViewAddTickler"]').first(), 'tickler-add');
    await add.locator('form[name="serviceform"]').waitFor({ state: 'visible', timeout: 20000 });
    await prepareTicklerAssignee(s, add);
    await add.locator('textarea[name="ticklerMessage"]').fill(text);
    await add.locator('input[name="xml_appointment_date"]').fill(sql.value('SELECT CURDATE()'));
    const saved = () => add.waitForFunction(() => {
      const frame = document.getElementById('ticklerSubmitFrame');
      return frame && frame.contentDocument && frame.contentDocument.getElementById('tickler-save-ok');
    }, null, { timeout: 30000 });
    let refusal = null;
    if (allowRefusal) {
      await h.withExpectedDialogs(add, async () => {
        await add.locator('input.btn-primary[name="Button"]').first().click();
        const outcome = await Promise.race([
          saved().then(() => null, () => null),
          add.waitForEvent('dialog', { timeout: 30000 }).then(dialog => dialog.message(), () => null),
        ]);
        refusal = outcome;
      }, { accept: true });
    } else {
      await add.locator('input.btn-primary[name="Button"]').first().click();
      await saved();
    }
    await add.close().catch(() => {});
    return { list, refusal };
  }

  const tickler = `${marker} ${fillCodePoints(400, parts)}`;
  await s.step('a tickler text with special characters is stored byte for byte and listed unchanged', async () => {
    const { list } = await addTickler(tickler);
    const id = await pollFor(sql, `SELECT tickler_no FROM tickler WHERE ${ownedTicklers}`, v => /^\d+$/.test(v), 'The tickler was not saved');
    b.assertStored(sql, 'tickler', 'message', `tickler_no=${id}`, tickler, 'Tickler text');
    await list.waitForLoadState('networkidle', { timeout: 20000 }).catch(() => {});
    await list.locator('#ticklerResults').waitFor({ state: 'visible', timeout: 20000 });
    await list.locator('#ticklerResults_filter input[type="search"]').fill(marker);
    const row = list.locator('#ticklerResults tbody tr').filter({ hasText: marker }).first();
    await row.waitFor({ state: 'visible', timeout: 20000 });
    const shown = (await row.innerText()).replace(/\s+/g, ' ');
    h.assert(shown.includes(tickler.replace(/\s+/g, ' ')), 'The tickler list does not show the saved text exactly as typed');
    await list.close().catch(() => {});
  });

  const subject = `${marker} ${fillCodePoints(b.columnLength(sql, 'messagetbl', 'thesubject') - b.cpLength(marker) - 1, parts)}`;
  const body = `${marker} body ${parts.join(' ')}`;
  async function compose() {
    const { page: inbox, opened } = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('a:has(#oscar_new_msg)').first(),
      { context: s.context, recorder: s.recorder, label: 'messenger-inbox', timeout: 20000 });
    console.log(`    (messenger ${opened ? 'popup' : 'in-place navigation'})`);
    await inbox.waitForLoadState('domcontentloaded', { timeout: 20000 });
    await ui.clickAndAwaitReload(inbox, inbox.locator('a[href*="/messenger/ViewCreateMessage"]').first(), { required: false });
    await inbox.locator('#subject').waitFor({ state: 'visible', timeout: 20000 });
    await inbox.locator(`input[name="provider"][id^="0-"][value^="${provider}-"]`).first().check();
    inbox.__opened = opened;
    return inbox;
  }
  // The messenger is a popup or, in the focused schedule mode, the schedule tab itself: only a popup is closed.
  async function leave(page) {
    if (page.__opened === false || page === s.schedule) {
      await h.gotoApp(s.schedule, s.config.baseUrl, '/provider/providercontrol?displaymode=day&dboperation=searchappointmentday&viewall=1');
    } else await page.close().catch(() => {});
  }
  async function openInbox(label) {
    const { page, opened } = await ui.clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('a:has(#oscar_new_msg)').first(),
      { context: s.context, recorder: s.recorder, label, timeout: 20000 });
    page.__opened = opened;
    await page.waitForLoadState('domcontentloaded', { timeout: 20000 });
    return page;
  }
  // The message view prints #print_helper and hides the on-screen viewer; read it as print media lays it out.
  async function printedBody(page) {
    await page.emulateMedia({ media: 'print' });
    try {
      return (await page.locator('#print_helper').innerText()).replace(/\s+/g, ' ').trim();
    } finally {
      await page.emulateMedia({ media: null });
    }
  }
  async function send(inbox, subjectText, bodyText) {
    await inbox.locator('#subject').fill(subjectText);
    const editor = inbox.locator('.toastui-editor-ww-container .ProseMirror').first();
    await editor.waitFor({ state: 'visible', timeout: 15000 });
    await editor.click();
    await inbox.keyboard.type(bodyText);
    await inbox.locator('button[type="submit"]', { hasText: /Send Message/i }).click();
    await inbox.waitForLoadState('domcontentloaded', { timeout: 30000 }).catch(() => {});
  }

  const shown = body.replace(/\s+/g, ' ');
  const markdownParts = parts.map(part => part === T.entity ? '\\' + part : part.replace(/\\/g, '\\\\'));
  let box;
  await s.step('a message subject of exactly the column length and a body of special characters are stored and shown unchanged', async () => {
    const inbox = await compose();
    await send(inbox, subject, body);
    const id = await pollFor(sql, `SELECT messageid FROM messagetbl WHERE thesubject LIKE ${h.sqlString(`${marker}%`)} ORDER BY messageid DESC LIMIT 1`,
      v => /^\d+$/.test(v), 'The message was not sent');
    b.assertStored(sql, 'messagetbl', 'thesubject', `messageid=${id}`, subject, 'Message subject at the column length');
    const stored = b.readStored(sql, 'messagetbl', 'themessage', `messageid=${id}`);
    const storedBody = Buffer.from(stored.hex, 'hex').toString('utf8');
    // The body is stored as the editor's markdown, which writes one backslash as two, and the compose page escapes a typed
    // entity with one more (#7425): expect those, and nothing else, to differ.
    h.assert(inOrder(storedBody, [`${marker} body`, ...markdownParts]),
      'The stored message body lost, altered or re-ordered a typed token');
    // The inbox row, then the message view the recipient reads.
    await leave(inbox);
    box = await openInbox('messenger-inbox-2');
    const link = box.locator(`a[href*="/messenger/ViewMessage?messageID=${id}&"]`).first();
    await link.waitFor({ state: 'attached', timeout: 20000 });
    h.assert((await link.innerText()).replace(/\s+/g, ' ').trim() === subject, 'The inbox does not list the subject exactly as stored');
    await ui.clickAndAwaitReload(box, link, { required: false });
    // The subject carries the same tokens. Only the visible message body counts.
    h.assert((await box.locator('#viewer').innerText()).replace(/\s+/g, ' ').includes(shown),
      'The message viewer changed the typed body');
    // The printed copy must say what the screen says: not the stored Markdown, with its escapes (#7455 review).
    const printed = await printedBody(box);
    h.assert(printed.includes(shown), 'The printed message changed the typed body');
  });

  await s.step('Reply preserves literal entity text in the draft, stored reply and received quote', async () => {
    // Send the actual quote back to the same provider. A second Markdown round trip
    // must neither decode the five literal characters nor add a visible backslash.
    await clickAndLoad(box, box.locator('button[formaction$="/messenger/ReplyToSender"]'), '/messenger/ReplyToSender');
    const editor = box.locator('.toastui-editor-ww-container .ProseMirror').first();
    await editor.waitFor({ state: 'visible' });
    h.assert((await editor.innerText()).replace(/\s+/g, ' ').includes(shown), 'Reply changed the quoted body');
    const line = `${marker} reply ${T.entity}`;
    await editor.click();
    await box.keyboard.press('Control+Home');
    await box.keyboard.type(line);
    await box.keyboard.press('Enter');
    await clickAndLoad(box, box.locator('button[type="submit"]', { hasText: /Send Message/i }), '/messenger/CreateMessage');
    await leave(box);
    const replies = sql.rows(`SELECT messageid, HEX(themessage) FROM messagetbl WHERE thesubject LIKE ${replySubject}`);
    h.assert(replies.length === 1 && /^\d+$/.test(replies[0][0]), 'Expected one stored reply');
    const [[replyId, hex]] = replies;
    h.assert(inOrder(Buffer.from(hex, 'hex').toString('utf8'), [`${marker} reply \\${T.entity}`, `${marker} body`, ...markdownParts]),
      'The stored reply lost or changed the typed line or quote');
    const received = await openInbox('messenger-reply');
    await clickAndLoad(received, received.locator(`a[href*="/messenger/ViewMessage?messageID=${replyId}&"]`).first(), '/messenger/ViewMessage');
    h.assert(inOrder(await received.locator('#viewer').innerText(), [line, shown]),
      'The received reply changed the typed line or quote');
    await leave(received);
  });

  // In the editor's Markdown tab the provider writes Markdown, and its preview decodes an entity
  // exactly as the viewer does: that body is sent as written, not escaped (#7455 review). The paper
  // copy keeps a link's address, which the screen shows only on hover.
  await s.step('a message written in the Markdown tab is shown and printed as previewed', async () => {
    const mdSubject = `${marker} md`;
    const address = 'https://example.test/report?a=1&b=2';
    const inbox = await compose();
    await inbox.locator('#subject').fill(mdSubject);
    await inbox.locator('.toastui-editor-mode-switch .tab-item', { hasText: /markdown/i }).first().click();
    const source = inbox.locator('.toastui-editor-md-container .ProseMirror').first();
    await source.waitFor({ state: 'visible', timeout: 15000 });
    await source.click();
    await inbox.keyboard.press('ControlOrMeta+A');
    await inbox.keyboard.press('Delete');
    await inbox.keyboard.type(`${marker} md FAKE AT&amp;T and [FAKE report](${address})`);
    await inbox.locator('button[type="submit"]', { hasText: /Send Message/i }).click();
    await inbox.waitForLoadState('domcontentloaded', { timeout: 30000 }).catch(() => {});
    const id = await pollFor(sql, `SELECT messageid FROM messagetbl WHERE thesubject = ${h.sqlString(mdSubject)} ORDER BY messageid DESC LIMIT 1`,
      v => /^\d+$/.test(v), 'The Markdown-tab message was not sent');
    const stored = b.readStored(sql, 'messagetbl', 'themessage', `messageid=${id}`);
    const storedBody = Buffer.from(stored.hex, 'hex').toString('utf8');
    h.assert(storedBody.includes('FAKE AT&amp;T') && !storedBody.includes('\\&amp;'),
      `The Markdown tab's body was escaped before it was stored (stored: ${storedBody.slice(0, 160)})`);
    await leave(inbox);
    const box = await openInbox('messenger-inbox-md');
    const link = box.locator(`a[href*="/messenger/ViewMessage?messageID=${id}&"]`).first();
    await link.waitFor({ state: 'attached', timeout: 20000 });
    await ui.clickAndAwaitReload(box, link, { required: false });
    const view = (await box.locator('#viewer').innerText()).replace(/\s+/g, ' ').trim();
    h.assert(view.includes(`${marker} md FAKE AT&T and FAKE report`), `The message view does not show the Markdown tab's body as previewed (shown: ${view.slice(0, 160)})`);
    h.assert(await box.locator(`#viewer a[href="${address}"]`).count() === 1, 'The link in the message does not point where it was written');
    const printed = await printedBody(box);
    h.assert(printed.includes(`FAKE AT&T and FAKE report (${address})`), `The printed message does not show the body and the link's address (printed: ${printed.slice(0, 200)})`);
    await leave(box);
  });

  // An eForm's message is written by the server, not the editor, and stored HTML-encoded (EFormUtil
  // htmlContent: Encode.forHtml). The viewer must decode it: escaping entities belongs to the compose
  // page, which alone knows what the provider typed (#7425 review).
  await s.step('a message an eForm stored HTML-encoded is shown decoded', async () => {
    const location = sql.value('SELECT locationId FROM oscarcommlocations WHERE current1=1 LIMIT 1');
    h.assert(/^\d+$/.test(location), 'No current messenger location is configured');
    const shownText = `${marker} eform FAKE O'Brien & Sons <b>`;
    const storedText = `${marker} eform FAKE O&#39;Brien &amp; Sons &lt;b&gt;`;
    const id = sql.value(`INSERT INTO messagetbl(thedate,theime,themessage,thesubject,sentby,sentto,sentbyNo,sentByLocation,type)
      VALUES(CURDATE(),CURTIME(),${h.sqlString(storedText)},${h.sqlString(`${marker} eform`)},'FAKE-PW eForm','FAKE-PW recipient',${provider},${location},0);
      SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), 'eForm-style message fixture was not created');
    sql.execute(`INSERT INTO messagelisttbl(message,provider_no,status,remoteLocation,destinationFacilityId,sourceFacilityId)
      VALUES(${id},${provider},'new',${location},0,0)`);
    const box = await openInbox('messenger-inbox-eform');
    const link = box.locator(`a[href*="/messenger/ViewMessage?messageID=${id}&"]`).first();
    await link.waitFor({ state: 'attached', timeout: 20000 });
    await ui.clickAndAwaitReload(box, link, { required: false });
    const view = (await box.locator('#viewer').innerText()).replace(/\s+/g, ' ').trim();
    h.assert(view.includes(shownText), `The message view does not decode an eForm's HTML-encoded body (shown: ${view.slice(0, 120)})`);
    const printed = await printedBody(box);
    h.assert(printed.includes(shownText), `The printed message does not decode an eForm's HTML-encoded body (printed: ${printed.slice(0, 120)})`);
    await leave(box);
  });

  await s.step('a subject past the column and a tickler text past the TEXT column are refused or stored whole', async () => {
    const problems = [];
    const column = b.columnLength(sql, 'messagetbl', 'thesubject');
    const longSubject = `${marker} ${b.exactly(column + 1 - b.cpLength(marker) - 1, 'S')}`;
    const inbox = await compose();
    const seen = await h.withExpectedDialogs(inbox, () => send(inbox, longSubject, 'long subject body'), { accept: true });
    await new Promise(resolve => setTimeout(resolve, 1500));
    const rows = sql.rows(`SELECT HEX(thesubject), CHAR_LENGTH(thesubject) FROM messagetbl WHERE thesubject LIKE ${h.sqlString(`${marker}%`)} AND CHAR_LENGTH(thesubject) < ${column + 1} AND thesubject LIKE ${h.sqlString(`${marker} S%`)}`);
    if (rows.length && rows[0][0] !== b.hex(longSubject)) {
      problems.push(`subject: ${b.cpLength(longSubject)} characters were typed into a Subject box with no maxlength and the message was sent, but ${rows[0][1]} were stored (messagetbl.thesubject is ${column}); silent truncation`);
    } else if (!rows.length) {
      // Not stored is only acceptable when the user is told: an alert, or a refusal on the page.
      const pageText = (await inbox.locator('body').innerText().catch(() => '')).replace(/\s+/g, ' ');
      // An alert must name the length too, and an error page is a crash, not a refusal.
      const told = seen.some(dialog => b.lengthRefusal(dialog.text)) || b.lengthRefusal(pageText);
      if (!told) problems.push('subject: a subject past the column was not sent and the user was not told its length was the problem');
    }
    await leave(inbox);
    const textBytes = 65535;
    const longTickler = `${marker} ${'long tickler text '.repeat(Math.ceil(textBytes / 18) + 40)}`;
    h.assert(Buffer.byteLength(longTickler) > textBytes, 'Test bug: the long tickler text is not past the column');
    const { list, refusal } = await addTickler(longTickler, { allowRefusal: true });
    await list.close().catch(() => {});
    await new Promise(resolve => setTimeout(resolve, 1500));
    const stored = sql.rows(`SELECT LENGTH(message) FROM tickler WHERE ${ownedTicklers} AND message LIKE ${h.sqlString(`${marker} long tickler%`)}`);
    if (stored.length && Number(stored[0][0]) !== Buffer.byteLength(longTickler)) {
      problems.push(`tickler text: ${Buffer.byteLength(longTickler)} bytes were typed into a box with no maxlength and the tickler was saved, but ${stored[0][0]} bytes were stored (tickler.message is TEXT, 65,535 bytes); silent truncation`);
    } else if (!stored.length && !b.lengthRefusal(refusal)) {
      // As for the subject: the generic "could not be saved" alert does not tell the user the length was the problem.
      problems.push(`tickler text: a very long tickler was not saved and the user was not told its length was the problem${refusal ? ` (alert: ${refusal})` : ''}`);
    }
    h.assert(problems.length === 0, problems.join(' || '));
  });
}

if (require.main === module) runWorkflow('boundary-messaging-text', workflow, { openPatient: true });
module.exports = { workflow, prepareTicklerAssignee };
