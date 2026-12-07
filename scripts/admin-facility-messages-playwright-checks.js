#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * Facility message banner on the day sheet (coverage plan §3.7 admin-facility-messages).
 *
 * User path: Schedule (the day sheet fetches FacilityMessage?method=view and injects it
 * into #facility_message) ▸ reload. The authoring side, Administration ▸ CAISI ▸
 * Facility Messages, is rendered only when carlos.properties sets caisi=on; on an
 * install without it the route has no menu entry, so the messages are seeded as rows
 * shaped exactly like the editor's save (facility id + name, creation/expiry dates).
 *
 * Asserted: an active message for the login's facility is shown once, as literal text
 * prefixed by the facility name, with its markup and <script> inert; an expired message,
 * a message for another facility and one for a program outside the login's domain are
 * not shown; after the active message expires, the next day-sheet load no longer shows it.
 * The editor (FacilityMessage?method=edit, opened by URL) shows an all-facilities message,
 * saves it in place still for every facility, and answers a malformed expiry day with 400
 * and no change (#6860).
 *
 * Fixtures: facility_message rows inserted with the run marker (the all-facilities one
 * already expired, so it never shows on a day sheet); cleanup deletes only
 * those ids and asserts they are gone. Rows are visible to other sessions of the same
 * facility for the few seconds they are active.
 */
const h = require('./lib/playwright-harness');
const {runWorkflow} = require('./lib/workflow-session');

const TIMEOUT = 20000;

function isBannerView(response) {
  const url = new URL(response.url());
  return url.pathname.endsWith('/FacilityMessage') && url.searchParams.get('method') === 'view';
}

async function workflow(s) {
  const {sql, marker, provider} = s;
  const facilities = sql.rows(`SELECT f.id,f.name FROM provider_facility pf JOIN Facility f ON f.id=pf.facility_id
    WHERE pf.provider_no=${h.sqlString(provider)} AND f.disabled=0`);
  if (facilities.length !== 1) throw new h.SkipCheck('The test login is not linked to exactly one active facility');
  const [[facilityId, fullFacilityName]] = facilities;
  // facility_message.facility_name is varchar(32) (FacilityMessage @Column length=32) while
  // Facility.name allows 50, so seed and expect the display name bounded to the column.
  const facilityName = fullFacilityName.slice(0, 32);
  const text = `${marker} O'Neil & "A<b>B</b>" 100% <script>window.__pwFacilityMessage=1</script> done`;
  const ids = [];
  s.cleanup(() => {
    if (!ids.length) return;
    const predicate = `id IN (${ids.join(',')}) AND message LIKE ${h.sqlString(marker + '%')}`;
    sql.execute(`DELETE FROM facility_message WHERE ${predicate}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM facility_message WHERE id IN (${ids.join(',')})`) === '0',
      'Owned facility messages were not removed');
  });
  const otherFacility = Number(sql.value('SELECT COALESCE(MAX(id),0)+1000 FROM Facility'));
  const foreignProgram = Number(sql.value('SELECT COALESCE(MAX(id),0)+1000 FROM program'));
  function seed(suffix, expiry, facility, name, program) {
    const id = sql.value(`INSERT INTO facility_message(message,creation_date,expiry_date,facility_id,facility_name,programId)
      VALUES(${h.sqlString(text + suffix)},NOW(),${expiry},${facility},${h.sqlString(name)},${program}); SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(id), 'A facility message fixture was not created');
    ids.push(id);
    return id;
  }
  const active = seed('', 'DATE_ADD(NOW(), INTERVAL 1 DAY)', facilityId, facilityName, 'NULL');
  seed(' expired', 'DATE_SUB(NOW(), INTERVAL 1 DAY)', facilityId, facilityName, 'NULL');
  seed(' other facility', 'DATE_ADD(NOW(), INTERVAL 1 DAY)', otherFacility, 'FAKE-PW other', 'NULL');
  seed(' other program', 'DATE_ADD(NOW(), INTERVAL 1 DAY)', facilityId, facilityName, foreignProgram);

  async function reloadDaySheet() {
    const banner = s.schedule.waitForResponse(isBannerView, {timeout: TIMEOUT});
    await s.schedule.reload();
    const response = await banner;
    h.assert(response.status() === 200, `The facility message request answered HTTP ${response.status()}`);
    await s.schedule.locator('#scheduleTable').waitFor({timeout: TIMEOUT});
    await s.schedule.waitForFunction(() => window.jQuery && window.jQuery.active === 0, null, {timeout: TIMEOUT});
    const lines = (await s.schedule.locator('#facility_message td').allInnerTexts())
      .map(line => line.replace(/ /g, ' ').trim()).filter(line => line.includes(marker));
    return lines;
  }

  await s.step('the day sheet shows only the in-scope active message, once, as literal text', async () => {
    // The expired, other-facility and other-program rows also carry the marker, so
    // exactly one marked line proves the facility, program and expiry filters.
    const lines = await reloadDaySheet();
    h.assert(lines.length === 1 && lines[0] === `${facilityName} Message - ${text}`,
      'The day sheet does not show exactly the active owned message with its facility name');
    h.assert(await s.schedule.locator('#facility_message script, #facility_message b').count() === 0,
      'The facility message markup was rendered as elements');
    h.assert(await s.schedule.evaluate(() => window.__pwFacilityMessage === undefined), 'The facility message script executed');
  });
  await s.step('once the active message expires the next day sheet no longer shows it', async () => {
    sql.execute(`UPDATE facility_message SET expiry_date=DATE_SUB(NOW(), INTERVAL 1 MINUTE) WHERE id=${active}`);
    h.assert(sql.value(`SELECT expiry_date<NOW() FROM facility_message WHERE id=${active}`) === '1', 'The owned message did not expire');
    const lines = await reloadDaySheet();
    h.assert(lines.length === 0, 'An expired facility message is still shown on the day sheet');
  });

  // An all-facilities message (facility id 0, blank name) is listed beside the current facility's
  // own messages, so the editor must open and save it in place (#6860 review): it used to refuse
  // the edit as out of scope, and a malformed expiry reached the user as a 500, not a 400.
  // The row is seeded already expired so no other session's day sheet ever shows it.
  const globalText = `${marker} all facilities O'Neil & co`;
  const editedText = `${marker} all facilities edited`;
  const globalId = sql.value(`INSERT INTO facility_message(message,creation_date,expiry_date,facility_id,facility_name,programId)
    VALUES(${h.sqlString(globalText)},NOW(),DATE_SUB(NOW(), INTERVAL 1 DAY),0,'',NULL); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(globalId), 'The all-facilities message fixture was not created');
  ids.push(globalId);
  const owned = () => sql.value(`SELECT COUNT(*) FROM facility_message WHERE message LIKE ${h.sqlString(marker + '%')}`);
  const stored = () => sql.rows(`SELECT message,facility_id,COALESCE(facility_name,'') FROM facility_message WHERE id=${globalId}`)[0];
  const ownedBefore = owned();
  const editor = await s.context.newPage();
  const form = editor.locator('form[name="facilityMessageForm"]');

  async function openEditor() {
    await h.gotoApp(editor, s.config.baseUrl, `/FacilityMessage?method=edit&id=${globalId}`);
    await h.assertNotErrorPage(editor, 'facility message editor');
    await form.waitFor({timeout: TIMEOUT});
    await editor.waitForFunction(() => Boolean(document.querySelector('form[name="facilityMessageForm"] input[name="CSRF-TOKEN"]')?.value),
      null, {timeout: TIMEOUT});
  }

  async function save() {
    const [response] = await Promise.all([
      editor.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith('/FacilityMessage'),
        {timeout: TIMEOUT}),
      form.locator('input[type="submit"][value="Save"]').click(),
    ]);
    await editor.waitForLoadState('domcontentloaded').catch(() => {});
    return response;
  }

  await s.step('an all-facilities message opens in the editor and saves in place, still for every facility', async () => {
    await openEditor();
    h.assert(await editor.locator('#facilityMessageText').inputValue() === globalText,
      'The editor does not show the stored all-facilities message');
    h.assert(await editor.locator('#facilityId').inputValue() === '0', 'The editor does not select the all-facilities option');
    await editor.locator('#facilityMessageText').fill(editedText);
    const response = await save();
    h.assert(response.status() === 200, `Saving the all-facilities message was answered HTTP ${response.status()}`);
    await h.assertNotErrorPage(editor, 'facility message list after save');
    h.assert(JSON.stringify(stored()) === JSON.stringify([editedText, '0', '']),
      'The save did not update the all-facilities message in place with facility 0 and a blank name');
    h.assert(owned() === ownedBefore, 'Saving the all-facilities message created or removed a message row');
  });

  await s.step('a malformed expiry day is answered 400 and changes nothing', async () => {
    // The editor's own fields and CSRF token, posted with the free-text expiry day set to a
    // date that does not exist. Sent outside the page so the intended 400 is not a browser finding.
    await openEditor();
    await editor.locator('#expiryDay').fill('2027-13-45');
    await editor.locator('#facilityMessageText').fill(`${marker} must not be stored`);
    const fields = await form.evaluate(f => Array.from(new FormData(f).entries()));
    h.assert(fields.some(([name, value]) => name === 'CSRF-TOKEN' && value), 'The editor form carries no CSRF token');
    const response = await s.context.request.post(h.appUrl(s.config.baseUrl, '/FacilityMessage'),
      {form: Object.fromEntries(fields), maxRedirects: 0});
    h.assert(response.status() === 400, `A malformed expiry day was answered HTTP ${response.status()}, not 400`);
    h.assert(JSON.stringify(stored()) === JSON.stringify([editedText, '0', '']), 'A refused save changed the stored message');
    h.assert(owned() === ownedBefore, 'A refused save created a message row');
  });
  await editor.close();
}

if (require.main === module) runWorkflow('admin-facility-messages', workflow, {openPatient: false});
module.exports = {workflow};
