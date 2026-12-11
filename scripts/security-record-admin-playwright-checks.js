#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * Security (login) record administration: coverage plan §2.2 security-record-admin.
 *
 * User path: Schedule ▸ Administration ▸ User Management ▸ Search/Edit/Delete
 * Security Records (admin/ViewSecuritySearchRecordsHtm in the #myFrame iframe)
 * ▸ search by user name ▸ click the user name ▸ Update Record (admin/SecurityUpdate)
 * ▸ search again ▸ Delete Record (admin/SecurityDelete).
 *
 * Asserted: the search lists exactly the owned login; the edit page reflects the
 * row; saving a rename plus two flag changes writes exactly those columns (the
 * password/PIN sentinels leave the credentials untouched) and archives the pre-edit
 * row once in SecurityArchive; the renamed login can still sign in; where the legacy
 * PIN controls are offered, a new PIN is stored only as a salted hash, archived the
 * same way, and signs in; both mutators refuse GET without writing; the delete
 * removes the row, the search no longer lists it, and the deleted login is refused
 * at the front door (lands on /loginfailed, never on the schedule).
 *
 * The delegated staff login edits an ordinary account. A second, protected clinic
 * administrator is visible to the full administrator only.
 * Fixtures: one marker-named provider row, its security row (password hash and PIN
 * copied from the configured test login so config.testPassword/testPin sign it in)
 * and one doctor role, all seeded by SQL and removed by cleanup together with the
 * SecurityArchive rows the edits write, which asserts they are gone. No demo row is
 * touched.
 */
const { authenticatedProbe } = require('./lib/authenticated-probe');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { signIn } = require('./lib/authz-read-probe');
const h = require('./lib/playwright-harness');
const { clickOpensPopupOrNavigates, dataTableRows } = require('./lib/playwright-ui');
const { revealAuditLink } = require('./lib/playwright-link-audit');
const { failedLoginText } = require('./lib/throwaway-login-fixture');
const { runWorkflow } = require('./lib/workflow-session');
const { randomInt } = require('node:crypto');

const TIMEOUT = 20000;
const LINK = 'Search/Edit/Delete Security Records';
// Logging in creates a ProviderPreference row (keyed providerNo, not provider_no) and the
// preferences popup can add its children; mirrors lib/throwaway-login-fixture.js.
const PROVIDER_PREFERENCE_TABLES = ['ProviderPreferenceAppointmentScreenEForm', 'ProviderPreferenceAppointmentScreenForm',
  'ProviderPreferenceAppointmentScreenQuickLink', 'ProviderPreference'];
// provider_no-keyed tables cleanup deletes from wholesale; the picker checks them too.
const PROVIDER_LINKED_TABLES = ['secUserRole', 'program_provider', 'provider_facility', 'providersite', 'property'];

// provider_no is varchar(6); choose a high value nobody holds anywhere cleanup deletes by
// provider number, so leftovers of a deleted provider (audit log, preferences) are never swept up.
function pickUnusedProviderNo(sql) {
  for (let attempt = 0; attempt < 50; attempt++) {
    const candidate = String(randomInt(700000, 999000));
    const c = h.sqlString(candidate);
    const used = sql.value(`SELECT ${[
      `(SELECT COUNT(*) FROM provider WHERE provider_no=${c})`,
      `(SELECT COUNT(*) FROM security WHERE provider_no=${c})`,
      // Edits archive rows under the provider number; cleanup counts them by it too.
      `(SELECT COUNT(*) FROM SecurityArchive WHERE provider_no=${c})`,
      `(SELECT COUNT(*) FROM log WHERE provider_no=${c})`,
      ...PROVIDER_LINKED_TABLES.map(table => `(SELECT COUNT(*) FROM ${table} WHERE provider_no=${c})`),
      ...PROVIDER_PREFERENCE_TABLES.map(table => `(SELECT COUNT(*) FROM ${table} WHERE providerNo=${c})`),
    ].join(' + ')}`);
    if (used === '0') return candidate;
  }
  h.assert(false, 'No unused provider number was found in the fixture range');
  return null;
}

// Open a User Management section through the Administration left nav and hand back
// the frame the shell injected for it (.xlink replaces #myFrame on every click).
async function openSection(admin, selector) {
  const link = admin.locator('#adminNav').getByRole('link', { name: LINK, exact: true, includeHidden: true });
  await revealAuditLink(admin, link, TIMEOUT);
  await link.click();
  const iframe = admin.locator('#dynamic-content iframe').first();
  await iframe.waitFor();
  const frame = await (await iframe.elementHandle()).contentFrame();
  h.assert(frame, 'The security search iframe did not load');
  await frame.locator(selector).waitFor();
  return frame;
}

// Submit or click inside the frame and wait for the frame's own navigation.
async function navigateFrame(admin, frame, locator) {
  const navigated = admin.waitForEvent('framenavigated', { predicate: f => f === frame, timeout: TIMEOUT });
  navigated.catch(() => {});
  await locator.click();
  await navigated;
  await frame.waitForLoadState('networkidle', { timeout: TIMEOUT });
}

async function searchByUserName(admin, frame, userName) {
  await frame.locator('input[name="search_mode"][value="search_username"]').check();
  await frame.locator('input[name="keyword"]').fill(userName);
  // securitysearchrecordshtm.jsp nests the form inside a <table>, so the parser
  // foster-parents it and its controls are not DOM descendants of the form.
  await navigateFrame(admin, frame, frame.locator('input[name="button"], button[name="button"]').first());
  return dataTableRows(frame, '#tblResults', { timeout: TIMEOUT });
}

async function workflow(s) {
  const { sql, context, config, recorder } = s;
  // user_name must match [a-zA-Z0-9]{1,30}; the marker's hex tail keeps it per-run.
  const userName = 'pw' + s.marker.slice(-16);
  const renamed = userName + 'r';
  const providerNo = pickUnusedProviderNo(sql);
  let securityNo;
  s.cleanup(() => {
    const no = h.sqlString(providerNo);
    // The run's logins write audit rows under the fixture provider, and refused logins
    // (no provider yet) write 'failed'/'unlock' rows keyed by the attempted user name;
    // the same predicate as throwawayLoginFixture's ownedLogPredicate.
    const ownedLog = `(provider_no=${no} OR (contentId IN (${h.sqlString(userName)},${h.sqlString(renamed)})
      AND action IN ('failed','unlock')))`;
    sql.execute(`DELETE FROM log WHERE ${ownedLog}`);
    // The edits archive the pre-edit row (SecurityManager.updateSecurityRecord).
    if (securityNo) sql.execute(`DELETE FROM SecurityArchive WHERE security_no=${securityNo} AND provider_no=${no}`);
    sql.execute(`DELETE FROM security WHERE provider_no=${no} AND user_name IN (${h.sqlString(userName)},${h.sqlString(renamed)})`);
    for (const table of PROVIDER_LINKED_TABLES) sql.execute(`DELETE FROM ${table} WHERE provider_no=${no}`);
    // Logging in creates ProviderPreference (keyed providerNo) and may add its children.
    for (const table of PROVIDER_PREFERENCE_TABLES) sql.execute(`DELETE FROM ${table} WHERE providerNo=${no}`);
    sql.execute(`DELETE FROM provider WHERE provider_no=${no} AND last_name=${h.sqlString(s.marker)}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM security WHERE provider_no=${no})
      + (SELECT COUNT(*) FROM secUserRole WHERE provider_no=${no}) + (SELECT COUNT(*) FROM provider WHERE provider_no=${no})
      + (SELECT COUNT(*) FROM log WHERE ${ownedLog})
      + (SELECT COUNT(*) FROM SecurityArchive WHERE provider_no=${no})
      + ${PROVIDER_PREFERENCE_TABLES.map(table => `(SELECT COUNT(*) FROM ${table} WHERE providerNo=${no})`).join(' + ')}`) === '0',
    'Owned security/provider fixtures were not removed');
  });
  const [[hash, pin]] = sql.rows(`SELECT password,pin FROM security WHERE user_name=${h.sqlString(config.testUser)}`);
  h.assert(hash && pin, 'The configured test login has no stored password hash and PIN to copy');
  sql.execute(`INSERT INTO provider (provider_no,last_name,first_name,provider_type,specialty,team,sex,status,lastUpdateUser,lastUpdateDate)
    VALUES (${h.sqlString(providerNo)},${h.sqlString(s.marker)},'Login','doctor','','','M','1',${h.sqlString(s.provider)},NOW())`);
  sql.execute(`INSERT INTO secUserRole (provider_no,role_name,orgcd,activeyn,lastUpdateDate)
    VALUES (${h.sqlString(providerNo)},'doctor','R0000001',1,NOW())`);
  securityNo = sql.value(`INSERT INTO security (user_name,password,provider_no,pin,b_ExpireSet,date_ExpireDate,b_LocalLockSet,
    b_RemoteLockSet,forcePasswordReset,lastUpdateUser,usingMfa)
    VALUES (${h.sqlString(userName)},${h.sqlString(hash)},${h.sqlString(providerNo)},${h.sqlString(pin)},0,'2100-01-01',1,1,0,
    ${h.sqlString(s.provider)},0); SELECT LAST_INSERT_ID()`);
  h.assert(/^[1-9]\d*$/.test(securityNo), 'The security fixture was not created');
  // Every column the update page can touch except the audit timestamp.
  const snapshotQuery = `SELECT user_name,password,provider_no,pin,b_ExpireSet,date_ExpireDate,b_LocalLockSet,b_RemoteLockSet,
    COALESCE(forcePasswordReset,'NULL'),COALESCE(passwordUpdateDate,'NULL'),COALESCE(pinUpdateDate,'NULL'),COALESCE(lastUpdateUser,'NULL'),
    COALESCE(oneIdKey,'NULL'),COALESCE(oneIdEmail,'NULL'),COALESCE(delegateOneIdEmail,'NULL'),usingMfa,COALESCE(mfaSecret,'NULL')
    FROM security WHERE security_no=${securityNo}`;
  const snapshot = () => sql.rows(snapshotQuery)[0];
  const before = snapshot();
  h.assert(before && before[0] === userName, 'The security fixture snapshot is incomplete');

  const accounts = authzReadFixture({ sql, marker: s.marker, provider: s.provider, testUser: config.testUser });
  s.cleanup(() => accounts.cleanup());
  const delegated = accounts.addLogin(accounts.addRole({ _appointment: 'r', '_admin.userAdmin': 'w' }));
  const clinicAdmin = accounts.addLogin('admin');
  const { page: fullAdmin } = await clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel,#admin2').first(),
    { context, recorder, label: 'security-full-admin', timeout: TIMEOUT });
  const delegate = await signIn(s, delegated);
  s.cleanup(() => delegate.context.close());
  const { page: admin } = await clickOpensPopupOrNavigates(delegate.page, delegate.page.locator('#admin-panel,#admin2').first(),
    { context: delegate.context, recorder, label: 'security-delegated-admin', timeout: TIMEOUT });
  await s.step('the full administrator can find the protected login and delegated staff see no matching account', async () => {
    const fullSearch = await openSection(fullAdmin, 'input[name="keyword"]');
    const fullResults = await searchByUserName(fullAdmin, fullSearch, clinicAdmin.username);
    h.assert(await fullResults.rows.getByRole('link', { name: clinicAdmin.username, exact: true }).count() === 1,
      'The protected login did not appear for the full clinic administrator');
    const staffSearch = await openSection(admin, 'input[name="keyword"]');
    const staffResults = await searchByUserName(admin, staffSearch, clinicAdmin.username);
    h.assert(await staffResults.rows.getByRole('link', { name: clinicAdmin.username, exact: true }).count() === 0,
      'The protected login appeared in the delegated staff list');
  });
  let frame;
  await s.step('search by user name lists exactly the owned login with its provider number', async () => {
    frame = await openSection(admin, 'input[name="keyword"]');
    const { rows } = await searchByUserName(admin, frame, userName);
    const row = rows.filter({ has: frame.getByRole('link', { name: userName, exact: true }) });
    h.assert(await row.count() === 1, 'Search did not list exactly the owned login');
    h.assert((await row.locator('td').nth(2).innerText()).trim() === providerNo, 'The listed login shows the wrong provider number');
    h.assert(JSON.stringify(snapshot()) === JSON.stringify(before), 'Searching modified the security record');
  });
  await s.step('the edit page opens the owned record and reflects its stored flags', async () => {
    await navigateFrame(admin, frame, frame.getByRole('link', { name: userName, exact: true }));
    h.assert(new URL(frame.url()).searchParams.get('keyword') === securityNo, 'The edit page opened a record other than the owned login');
    // The update form is also table-nested, so its inputs are located from the frame.
    const form = frame;
    for (const name of ['user_name', 'password', 'conPassword', 'b_ExpireSet', 'date_ExpireDate',
      'pin', 'conPin', 'forcePasswordReset', 'b_LocalLockSet', 'b_RemoteLockSet']) {
      const control = frame.locator(`[name="${name}"]`);
      if (await control.count()) h.assert(await control.evaluate(element => element.labels.length > 0),
        `Security control ${name} has no associated label`);
    }
    h.assert(await form.locator('input[name="user_name"]').inputValue() === userName, 'The edit page shows the wrong user name');
    h.assert(await form.locator('input[name="provider_no"]').inputValue() === providerNo, 'The edit page shows the wrong provider number');
    h.assert(await form.locator('input[name="security_no"]').inputValue() === securityNo, 'The edit page carries the wrong security_no');
    h.assert(!(await form.locator('input[name="b_ExpireSet"]').isChecked()), 'The expiry flag was shown set for an unexpiring login');
    h.assert(await form.locator('input[name="b_RemoteLockSet"]').isChecked() && await form.locator('input[name="b_LocalLockSet"]').isChecked(),
      'The PIN lock flags were not shown as stored');
    h.assert(await form.locator('input[name="date_ExpireDate"]').inputValue() === '2100-01-01', 'The expiry date was not shown as stored');
  });
  await s.step('Update Record saves the rename and flag changes and nothing else', async () => {
    const form = frame;
    await form.locator('input[name="user_name"]').fill(renamed);
    await form.locator('input[name="b_ExpireSet"]').check();
    await form.locator('input[name="b_RemoteLockSet"]').uncheck();
    await navigateFrame(admin, frame, form.locator('input[name="subbutton"]'));
    h.assert(/Security Record Updated Successfully/.test(await frame.locator('h2').first().innerText())
      && new URL(frame.url()).pathname.endsWith('/admin/SecurityUpdate'), 'The update did not report success');
    const expected = [...before];
    expected[0] = renamed; expected[4] = '1'; expected[7] = '0';
    h.assert(JSON.stringify(snapshot()) === JSON.stringify(expected),
      'The security row did not change exactly as submitted (credentials, expiry date or other flags moved)');
    h.assert(sql.value(`SELECT lastUpdateDate >= NOW() - INTERVAL 5 MINUTE FROM security WHERE security_no=${securityNo}`) === '1',
      'The update did not stamp lastUpdateDate');
    // The pre-edit row is archived once: the original name, flags and credentials, not the edit.
    const archived = sql.rows(`SELECT user_name,password,provider_no,pin,b_ExpireSet,b_LocalLockSet,b_RemoteLockSet
      FROM SecurityArchive WHERE security_no=${securityNo}`);
    h.assert(archived.length === 1, `The update wrote ${archived.length} SecurityArchive rows instead of one`);
    h.assert(JSON.stringify(archived[0]) === JSON.stringify([userName, before[1], providerNo, before[3], '0', '1', '1']),
      'SecurityArchive did not keep the pre-edit state of the record');
  });
  await s.step('the renamed login still signs in with the unchanged password and PIN', async () => {
    const ctx2 = await h.newContext(context.browser(), config);
    ctx2.on('page', p => h.wireStrictPage(p, 'security-renamed-login', recorder));
    try {
      const schedule = await h.login(ctx2, { ...config, testUser: renamed }, recorder, { label: 'security-renamed-login' });
      h.assert(/providercontrol|appointment/i.test(schedule.url()), 'The renamed login did not reach the schedule');
    } finally { await ctx2.close(); }
  });
  await s.step('a new PIN is stored only as a salted hash, archived, and signs in', async () => {
    frame = await openSection(admin, 'input[name="keyword"]');
    await searchByUserName(admin, frame, renamed);
    await navigateFrame(admin, frame, frame.getByRole('link', { name: renamed, exact: true }));
    const pinBox = frame.locator('input[name="pin"]');
    if (await pinBox.count() === 0 || await pinBox.isDisabled()) {
      // The installation hides legacy PINs (MFA only): there is no PIN to change.
      console.log('security-record-admin: legacy PIN controls are not offered; PIN storage step not applicable');
      return;
    }
    const pinBefore = sql.value(`SELECT pin FROM security WHERE security_no=${securityNo}`);
    const newPin = String(randomInt(1000, 10000));
    await pinBox.fill(newPin);
    await frame.locator('input[name="conPin"]').fill(newPin);
    await navigateFrame(admin, frame, frame.locator('input[name="subbutton"]'));
    h.assert(/Security Record Updated Successfully/.test(await frame.locator('h2').first().innerText()), 'The PIN change did not report success');
    const [storedPin, pinDated] = sql.rows(`SELECT pin, pinUpdateDate >= NOW() - INTERVAL 5 MINUTE FROM security WHERE security_no=${securityNo}`)[0];
    h.assert(storedPin && storedPin !== newPin && storedPin !== pinBefore && !storedPin.includes(newPin) && storedPin.length >= 40,
      'The new PIN was not stored as a salted hash');
    h.assert(pinDated === '1', 'The PIN change did not stamp pinUpdateDate');
    const archivedPins = sql.rows(`SELECT pin FROM SecurityArchive WHERE security_no=${securityNo} ORDER BY id`).map(row => row[0]);
    h.assert(archivedPins.length === 2 && archivedPins[1] === pinBefore, 'The PIN change did not archive the previous PIN once');
    const ctx2 = await h.newContext(context.browser(), config);
    ctx2.on('page', p => h.wireStrictPage(p, 'security-new-pin-login', recorder));
    try {
      const schedule = await h.login(ctx2, { ...config, testUser: renamed, testPin: newPin }, recorder, { label: 'security-new-pin-login' });
      h.assert(/providercontrol|appointment/i.test(schedule.url()), 'The login with the new PIN did not reach the schedule');
    } finally { await ctx2.close(); }
  });
  await s.step('SecurityUpdate and SecurityDelete refuse GET without writing', async () => {
    const after = snapshot();
    const update = await authenticatedProbe({context, config}, h.appUrl(config.baseUrl, '/admin/SecurityUpdate'), {
      params: { security_no: securityNo, user_name: userName + 'g', provider_no: providerNo, password: 'Rejected1!', conPassword: 'Rejected1!',
        pin: '0000', conPin: '0000', b_ExpireSet: '1', date_ExpireDate: '2000-01-01' }, maxRedirects: 0 });
    h.assert(update.status() === 405, `SecurityUpdate answered GET with HTTP ${update.status()}, expected 405`);
    const remove = await authenticatedProbe({context, config}, h.appUrl(config.baseUrl, '/admin/SecurityDelete'), { params: { keyword: securityNo }, maxRedirects: 0 });
    h.assert(remove.status() === 405 && remove.headers().allow === 'POST', 'SecurityDelete must reject GET with Allow: POST');
    h.assert(JSON.stringify(snapshot()) === JSON.stringify(after), 'A rejected GET changed the security record');
  });
  await s.step('Delete Record removes the security row and leaves the provider', async () => {
    frame = await openSection(admin, 'input[name="keyword"]');
    await searchByUserName(admin, frame, renamed);
    await navigateFrame(admin, frame, frame.getByRole('link', { name: renamed, exact: true }));
    h.assert(await frame.locator('form#deleteSecurityForm').count() === 1
      && await frame.locator('input[name="keyword"]').inputValue() === securityNo,
      'The delete form targets a record other than the owned login');
    // securityupdatesecurity.jsp submits #deleteSecurityForm directly: no confirm() is raised.
    await navigateFrame(admin, frame, frame.locator('input[type="button"][value="Delete Record"]'));
    const landed = h.pathOnly(frame.url());
    const reported = (await frame.locator('h2').first().innerText().catch(() => '')).trim();
    h.assert(landed.endsWith('/admin/SecurityDelete') && reported === `Security entry deleted for user: ${renamed}`,
      `The delete did not report the deleted login (landed on ${landed}, heading "${reported}")`);
    h.assert(sql.value(`SELECT COUNT(*) FROM security WHERE security_no=${securityNo} OR user_name IN (${h.sqlString(userName)},${h.sqlString(renamed)})`) === '0',
      'The security row was not deleted');
    h.assert(sql.value(`SELECT COUNT(*) FROM provider WHERE provider_no=${h.sqlString(providerNo)}`) === '1', 'Deleting the login removed the provider');
  });
  await s.step('search no longer lists the deleted login', async () => {
    frame = await openSection(admin, 'input[name="keyword"]');
    await searchByUserName(admin, frame, renamed);
    h.assert(await frame.locator('#tblResults a[href*="ViewSecurityUpdateSecurity"]').count() === 0, 'The deleted login is still listed');
  });
  await s.step('the deleted login is refused at the front door', async () => {
    const ctx3 = await h.newContext(context.browser(), config);
    ctx3.on('page', p => h.wireStrictPage(p, 'security-deleted-login', recorder));
    try {
      const page = await ctx3.newPage();
      await h.gotoApp(page, config.baseUrl, '/');
      await page.locator('#username').fill(renamed);
      await page.locator('#password').fill(config.testPassword);
      await page.locator('#pin').fill(config.testPin);
      // Login2Action sends an unknown login back to /index?login=failed (expired or
      // locked ones to /loginfailed); either is the front door, never the schedule.
      await Promise.all([
        page.waitForURL(/login=failed|loginfailed|providercontrol|appointment|forcepasswordreset|loginMfa|select_facility/i, { timeout: TIMEOUT }),
        page.locator('input[type="submit"], button[type="submit"]').first().click(),
      ]);
      await page.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
      const url = new URL(page.url());
      const refused = url.searchParams.get('login') === 'failed' || url.pathname.endsWith('/loginfailed');
      h.assert(refused, `The deleted login reached ${h.pathOnly(page.url())} instead of the failed-login page`);
      const body = await page.locator('body').innerText();
      // The form above offered the PIN box (the fill would have thrown otherwise), so a
      // /index?login=failed refusal names the PIN; /loginfailed shows its own hint instead.
      h.assert((body.includes(failedLoginText(true)) || /Please correct and try again/.test(body))
        && await page.locator('a.adhour').count() === 0, 'The deleted login was not refused');
      if (url.searchParams.get('login') === 'failed') h.assert(await page.locator('#username').isVisible(), 'The login form was not offered again');
    } finally { await ctx3.close(); }
  });
}
if (require.main === module) runWorkflow('security-record-admin', workflow, { openPatient: false });
module.exports = { workflow, openSection, navigateFrame, searchByUserName };
