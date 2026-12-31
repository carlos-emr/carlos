#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Provider groups ("My Group") end to end. Implements coverage plan §2.3 `my-groups`.
 *
 * User path: Schedule ▸ Administration ▸ Schedule Management ▸ Add a Group (admin shell
 * #myFrame: admin/AdminNewGroup → admin/AdminSaveMyGroup) ▸ Search/Edit/Delete Groups
 * (admin/ViewAdminDisplayMyGroup); day sheet ▸ Group dropdown (providercontrol
 * updatepreference → ProviderPreference.myGroupNo) ▸ All; Preferences popup ▸ My Group
 * field ▸ View groups (provider/ViewProviderDisplayMyGroup ▸ New Group/Add a Member ▸
 * provider/SaveMyGroup ▸ Delete); Ontario only: Add/Edit Group Preferences
 * (admin/GroupPreference); finally Search/Edit/Delete Groups ▸ Delete.
 *
 * Asserts: the `mygroup` rows after every create/add/delete (names copied from
 * `provider`), the day sheet's group dropdown and provider columns for the selected
 * group, `ProviderPreference.myGroupNo` after each selection, the empty-name validation
 * alert, that View groups ▸ Save and ▸ Delete land back on the group list (#4515: both
 * used to leave a blank providercontrol page), that Search/Edit/Delete Groups ▸ Delete
 * removes the ticked rows and shows its notice (#4515: it answered 500 on the CSRF
 * token), and that GET cannot reach AdminSaveMyGroup / SaveMyGroup / DeleteMyGroupMembers
 * / the AdminNewGroup delete branch. Fixtures: one group named from the run marker (10-char limit) holding
 * the test provider and one or two active demo providers; the group preference is
 * snapshotted and restored through the UI and again by cleanup SQL; cleanup deletes only
 * rows carrying the group name and asserts they are gone.
 */
const { authenticatedProbe } = require('./lib/authenticated-probe');
const h = require('./lib/playwright-harness');
const {clickAndAwaitReload, clickOpensPopupOrNavigates} = require('./lib/playwright-ui');
const {revealAuditLink} = require('./lib/playwright-link-audit');
const {runWorkflow, expectValue} = require('./lib/workflow-session');
const {captureRequest} = require('./lib/get-reject-probe');
const {bundleMessage} = require('./lib/throwaway-login-fixture');

/** Wait for the admin shell's #myFrame to navigate because of `action`. */
async function frameNavigation(admin, frame, action) {
  const navigated = admin.waitForEvent('framenavigated', {predicate: candidate => candidate === frame, timeout: 20000});
  navigated.catch(() => {});
  await action();
  await navigated;
  await frame.waitForLoadState('domcontentloaded', {timeout: 20000}).catch(() => {});
  await frame.waitForLoadState('networkidle', {timeout: 20000}).catch(() => {});
}

/** Open a left-nav admin section through its .xlink into the shell's iframe. */
async function openAdminSection(admin, relSuffix, readySelector) {
  const link = admin.locator(`a.xlink[rel$="${relSuffix}"]`).first();
  await revealAuditLink(admin, link, 20000);
  await link.click({timeout: 20000});
  const iframe = admin.locator('#dynamic-content iframe').first();
  await iframe.waitFor({timeout: 20000});
  const frame = await (await iframe.elementHandle()).contentFrame();
  h.assert(frame, `${relSuffix} did not load inside the administration iframe`);
  await frame.locator(readySelector).first().waitFor({timeout: 20000});
  await h.assertNotErrorPage(frame, relSuffix);
  return frame;
}

/**
 * Change the day sheet's Group dropdown. changeGroup() posts the preference into a
 * window named "attachment"; the save page calls opener.refresh1() and closes itself,
 * so the proof is the opener's reload, not the popup.
 */
async function selectScheduleGroup(s, value) {
  const select = s.schedule.locator('#mygroup_no');
  await select.waitFor({timeout: 20000});
  h.assert(await select.locator(`option[value="${value}"]`).count() === 1, 'The day sheet group dropdown does not offer the expected option');
  const popup = s.context.waitForEvent('page', {timeout: 20000});
  popup.catch(() => {});
  const reloaded = s.schedule.waitForEvent('framenavigated', {predicate: frame => frame === s.schedule.mainFrame(), timeout: 20000});
  reloaded.catch(() => {});
  await select.selectOption(value);
  await popup;
  await reloaded;
  await s.schedule.waitForLoadState('domcontentloaded', {timeout: 20000}).catch(() => {});
  await s.schedule.waitForLoadState('networkidle', {timeout: 20000}).catch(() => {});
  await h.assertNotErrorPage(s.schedule, 'day sheet after a group change');
}

async function workflow(s) {
  const {sql, provider, marker} = s;
  const groupName = 'PW' + marker.slice(-8); // mygroup_no is varchar(10)
  const group = h.sqlString(groupName);
  /** The provider-side list a Save or Delete must land back on (not the blank page of #4515). */
  async function assertOnProviderGroupList(list, after) {
    h.assert(new URL(list.url()).pathname.endsWith('/provider/ViewProviderDisplayMyGroup'),
      `${after} did not return to the group list (left on ${new URL(list.url()).pathname})`);
    await h.assertNotErrorPage(list, `group list after ${after}`);
    await list.locator('input[type="submit"].btn-danger').waitFor({timeout: 20000});
  }
  /** Preferences ▸ View groups ▸ tick one member ▸ Delete (confirm) and prove the row is gone. */
  async function deleteMemberFromProviderList(list, member) {
    await list.locator(`input[name="${groupName}${member}"]`).check();
    const seen = await h.withExpectedDialogs(list, async () => {
      await clickAndAwaitReload(list, list.locator('input[type="submit"].btn-danger'), {label: 'Delete group member'});
    });
    h.assert(seen.length === 1 && seen[0].type === 'confirm', 'Deleting a member did not ask for confirmation');
    await expectValue(sql, `SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group} AND provider_no=${h.sqlString(member)}`, '0',
      'Deleting the member did not remove its row');
    await assertOnProviderGroupList(list, 'Delete');
    h.assert(await list.locator(`input[name="${groupName}${member}"]`).count() === 0, 'The group list still shows the deleted member');
  }
  const providerKey = h.sqlString(provider);
  h.assert(sql.value(`SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group}`) === '0', 'The marker group name already exists');
  const demos = sql.rows(`SELECT provider_no FROM provider WHERE status='1' AND provider_no<>${providerKey}
    AND provider_no NOT LIKE '-%' AND last_name NOT LIKE '%''%' AND first_name NOT LIKE '%''%' ORDER BY provider_no LIMIT 2`)
    .map(([providerNo]) => providerNo);
  if (demos.length < 2) throw new h.SkipCheck('Fewer than two active demo providers are available for a group');
  const [demo1, demo2] = demos;
  const preferenceQuery = `SELECT COUNT(*),COALESCE(MAX(myGroupNo),''),COALESCE(MAX(myGroupNo IS NULL),1) FROM ProviderPreference WHERE providerNo=${providerKey}`;
  const [[hadRow, originalGroup, originalNull]] = sql.rows(preferenceQuery);
  const groupRows = () => sql.value(`SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group}`);
  s.cleanup(() => {
    sql.execute(`DELETE FROM mygroup WHERE mygroup_no=${group}`);
    h.assert(groupRows() === '0', 'Owned group rows were not removed');
    if (hadRow === '0') sql.execute(`DELETE FROM ProviderPreference WHERE providerNo=${providerKey}`);
    else sql.execute(`UPDATE ProviderPreference SET myGroupNo=${originalNull === '1' ? 'NULL' : h.sqlString(originalGroup)} WHERE providerNo=${providerKey}`);
    h.assert(JSON.stringify(sql.rows(preferenceQuery)) === JSON.stringify([[hadRow, originalGroup, originalNull]]),
      'The group preference was not restored to its snapshot');
  });
  const memberCheckbox = (frame, providerNo, box = 'input[name="data"]') =>
    frame.locator(`tr:has(input[name^="provider_no"][value="${providerNo}"]) ${box}`);
  const {page: admin, isPopup} = await clickOpensPopupOrNavigates(s.schedule, s.schedule.locator('#admin-panel,#admin2').first(),
    {context: s.context, recorder: s.recorder, label: 'administration', timeout: 20000});
  if (!isPopup) {
    // The schedule navigation preference opened Administration in this tab; the day
    // sheet is the login landing route, so reopen it in a tab of its own.
    s.schedule = await s.context.newPage();
    await h.gotoApp(s.schedule, s.config.baseUrl, '/provider/providercontrol');
    await h.assertNotErrorPage(s.schedule, 'day sheet');
  }
  let frame;
  await s.step('Add a Group refuses an empty name, then saves the marker group with two members', async () => {
    frame = await openAdminSection(admin, '/admin/AdminNewGroup', 'input[name="mygroup_no"]');
    await memberCheckbox(frame, provider).check();
    const seen = await h.withExpectedDialogs(admin, async () => {
      await frame.locator('input[name="Submit"]').click();
    });
    h.assert(seen.length === 1 && seen[0].text === bundleMessage('admin.adminNewGroup.msgGroupIsRequired', "Please, put the name's group!"),
      'An empty group name did not raise exactly the bundle validation alert');
    h.assert(groupRows() === '0', 'A rejected empty-name save wrote group rows');
    await frame.locator('input[name="mygroup_no"]').fill(groupName);
    await memberCheckbox(frame, demo1).check();
    await frameNavigation(admin, frame, () => frame.locator('input[name="Submit"]').click());
    h.assert(/\/admin\/AdminSaveMyGroup$/.test(new URL(frame.url()).pathname), 'Save did not reach AdminSaveMyGroup');
    await frame.locator('.alert-success').waitFor({timeout: 20000});
    await expectValue(sql, `SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group}`, '2', 'The group save did not write two member rows');
    h.assert(sql.value(`SELECT COUNT(*) FROM mygroup m JOIN provider p ON p.provider_no=m.provider_no
      WHERE m.mygroup_no=${group} AND m.provider_no IN (${providerKey},${h.sqlString(demo1)})
      AND BINARY m.last_name=BINARY p.last_name AND BINARY m.first_name=BINARY p.first_name`) === '2',
    'Group rows do not carry the exact provider names');
  });
  await s.step('Search/Edit/Delete Groups lists the signed-in provider in the new group', async () => {
    await frameNavigation(admin, frame, () => frame.locator('a[href$="/admin/ViewAdminDisplayMyGroup"]').click());
    const row = frame.locator(`tr:has(input[name="${groupName}${provider}"][value="${groupName}"])`);
    h.assert(await row.count() === 1 && (await row.innerText()).includes(groupName), 'The group list does not show the saved membership');
    if (await s.schedule.locator('select#site').count() === 0) {
      h.assert(await frame.locator(`input[name="${groupName}${demo1}"]`).count() === 1,
        'Single-site schedule administration does not show the other group member');
    }
  });
  let originalOption = '.default';
  await s.step('day sheet Group dropdown selects the group and saves ProviderPreference.myGroupNo', async () => {
    await s.schedule.reload({waitUntil: 'domcontentloaded'});
    await s.schedule.waitForLoadState('networkidle', {timeout: 20000}).catch(() => {});
    const select = s.schedule.locator('#mygroup_no');
    await select.waitFor({timeout: 20000});
    const current = await select.inputValue();
    if (current && await select.locator(`option[value="${current}"]`).count() === 1) originalOption = current;
    await selectScheduleGroup(s, `_grp_${groupName}`);
    await expectValue(sql, `SELECT myGroupNo FROM ProviderPreference WHERE providerNo=${providerKey}`, groupName,
      'Selecting the group did not persist the preference');
    h.assert(await s.schedule.locator('#mygroup_no').inputValue() === `_grp_${groupName}`, 'The reloaded day sheet does not show the group selected');
    await s.schedule.locator(`input[name="weekview"][onclick*="goWeekView('${provider}')"]`).waitFor({timeout: 20000});
    // The login landing may already show every provider; "All" only exists otherwise.
    if (new URL(s.schedule.url()).searchParams.get('viewall') !== '1') {
      await clickAndAwaitReload(s.schedule, s.schedule.locator('a[onclick="review(\'1\')"]').first(), {label: 'View All'});
    }
    h.assert(new URL(s.schedule.url()).searchParams.get('viewall') === '1', 'View All did not request every group provider');
    for (const member of [provider, demo1]) {
      h.assert(await s.schedule.locator(`input[name="weekview"][onclick*="goWeekView('${member}')"]`).count() === 1,
        'The group day sheet does not render a column for every group member');
    }
  });
  let prefs;
  let groups;
  await s.step('Preferences shows the group; View groups adds a member through provider/SaveMyGroup and deletes it, landing on the list each time', async () => {
    prefs = await s.popup(s.schedule, s.schedule.getByTitle(/Edit your personal setting/i).first(), 'preferences');
    h.assert(await prefs.locator('input[name="mygroup_no"]').inputValue() === groupName, 'The preference form does not show the selected group');
    groups = await s.popup(prefs, prefs.locator('a[href$="/provider/ViewProviderDisplayMyGroup"]'), 'my-group-list');
    h.assert(await groups.locator(`input[name="${groupName}${provider}"]`).count() === 1, 'View groups does not list the admin-created group');
    await clickAndAwaitReload(groups, groups.locator('a.btn-primary[href$="/provider/ViewProviderNewGroup"]'), {label: 'New Group/Add a Member'});
    await groups.locator('input[name="mygroup_no"]').fill(groupName);
    await memberCheckbox(groups, demo2, 'input.provider-check').check();
    await clickAndAwaitReload(groups, groups.locator('input[type="submit"].btn-primary'), {label: 'Save group member'});
    await expectValue(sql, `SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group} AND provider_no=${h.sqlString(demo2)}`, '1',
      'provider/SaveMyGroup did not add the member');
    h.assert(groupRows() === '3', 'Adding a member changed other group rows');
    // #4515: Save ran inside providercontrol.jsp's include, which ignored its redirect and
    // left a blank page. It now posts to provider/SaveMyGroup and redirects to the list.
    await assertOnProviderGroupList(groups, 'Save');
    h.assert(await groups.locator(`input[name="${groupName}${demo2}"]`).count() === 1, 'The group list does not show the new member');
    const rejected = await authenticatedProbe(s, h.appUrl(s.config.baseUrl, '/provider/SaveMyGroup'), {maxRedirects: 0});
    h.assert(rejected.status() === 405, 'GET on provider/SaveMyGroup was not rejected');
    const rejectedDelete = await authenticatedProbe(s, h.appUrl(s.config.baseUrl, '/provider/DeleteMyGroupMembers'),
      {params: {[`${groupName}${demo2}`]: groupName}, maxRedirects: 0});
    h.assert(rejectedDelete.status() === 405, 'GET on provider/DeleteMyGroupMembers was not rejected');
    h.assert(groupRows() === '3', 'A rejected GET delete changed group rows');
    await deleteMemberFromProviderList(groups, demo2);
    h.assert(groupRows() === '2', 'Deleting one member removed other rows');
    await groups.close();
    await prefs.close();
  });
  await s.step('Group Preferences (Ontario) assigns a default billing form to the group', async () => {
    const link = admin.locator('a.xlink[rel$="/admin/GroupPreference"]');
    if (await link.count() === 0) { console.log('  Group Preferences link absent (not an Ontario install): billing-form step not applicable'); return; }
    const pref = await openAdminSection(admin, '/admin/GroupPreference', '#chosenForm');
    const forms = await pref.locator('#chosenForm option').evaluateAll(options => options.map(option => option.value).filter(Boolean));
    h.assert(forms.length > 0, 'No billing form is offered');
    await frameNavigation(admin, pref, () => pref.locator('#chosenForm').selectOption(forms[0]));
    await pref.locator(`input[name="data"][value="${groupName}"]`).check();
    await frameNavigation(admin, pref, () => pref.locator('input[name="Submit"]').click());
    h.assert(sql.value(`SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group} AND default_billing_form=${h.sqlString(forms[0])}`) === '2',
      'The default billing form did not reach every group row');
    const box = pref.locator(`input[name="data"][value="${groupName}"]`);
    h.assert(await box.isChecked(), 'The page after Save does not show the group as assigned');
    await box.uncheck();
    await frameNavigation(admin, pref, () => pref.locator('input[name="Submit"]').click());
    h.assert(sql.value(`SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group} AND default_billing_form IS NULL`) === '2',
      'Taking the tick away did not take the default billing form away from every group row');
  });
  await s.step('day sheet restores the previous group selection', async () => {
    await selectScheduleGroup(s, originalOption);
    const expected = originalOption.startsWith('_grp_') ? originalOption.slice(5) : originalOption;
    await expectValue(sql, `SELECT myGroupNo FROM ProviderPreference WHERE providerNo=${providerKey}`, expected,
      'Restoring the group selection did not persist');
    h.assert(await s.schedule.locator('#mygroup_no').inputValue() === originalOption, 'The day sheet did not return to the previous selection');
  });
  await s.step('GET cannot delete or save a group; Search/Edit/Delete Groups ▸ Delete removes the ticked members', async () => {
    const getSave = await authenticatedProbe(s, h.appUrl(s.config.baseUrl, '/admin/AdminSaveMyGroup'), {maxRedirects: 0});
    h.assert(getSave.status() === 405, 'GET on admin/AdminSaveMyGroup was not rejected');
    const getDelete = await authenticatedProbe(s, h.appUrl(s.config.baseUrl, '/admin/AdminNewGroup'),
      {params: {submit: 'Delete', [`${groupName}${provider}`]: groupName}, maxRedirects: 0});
    h.assert(getDelete.status() === 405, 'GET on the AdminNewGroup delete branch was not rejected');
    h.assert(groupRows() === '2', 'A rejected GET changed group rows');
    // #4515: this Delete answered HTTP 500. adminnewgroup.jsp read every posted parameter
    // as "<group><provider>", so the CSRFGuard token CSRFGuard injects into this form hit
    // String.substring() on "CSRF-TOKEN". The page posts that token here, so this is the
    // regression check for it.
    const list = await openAdminSection(admin, '/admin/ViewAdminDisplayMyGroup', `input[name="${groupName}${provider}"]`);
    const memberBox = member => list.locator(`input[name="${groupName}${member}"][value="${groupName}"]`);
    // A site-restricted multisite operator can remove only memberships shown in this list.
    const listed = [];
    for (const member of [provider, demo1]) {
      if (await memberBox(member).count() === 1) listed.push(member);
    }
    h.assert(listed.includes(provider), 'Search/Edit/Delete Groups does not list the signed-in provider in the group');
    for (const member of listed) await memberBox(member).check();
    // The list lives in the shell's iframe; the shell page sees its requests.
    const deleted = await captureRequest(admin, url => url.pathname.endsWith('/admin/AdminNewGroup'),
      () => frameNavigation(admin, list, () => list.locator('input[name="submit"].btn-danger').click()));
    h.assert(deleted.params.has('CSRF-TOKEN'), 'The Delete post carried no CSRF token, so it does not exercise #4515');
    h.assert(deleted.status === 200, `Search/Edit/Delete Groups ▸ Delete answered HTTP ${deleted.status}`);
    await h.assertNotErrorPage(list, 'Search/Edit/Delete Groups ▸ Delete');
    await list.locator('.alert-success').waitFor({timeout: 20000});
    for (const member of listed) {
      await expectValue(sql, `SELECT COUNT(*) FROM mygroup WHERE mygroup_no=${group} AND provider_no=${h.sqlString(member)}`, '0',
        'Search/Edit/Delete Groups ▸ Delete did not remove a ticked member');
    }
    h.assert(groupRows() === String(2 - listed.length), 'Search/Edit/Delete Groups ▸ Delete removed rows that were not ticked');
    // Whatever the admin list could not show goes through Preferences ▸ View groups.
    const hidden = [demo1].filter(member => !listed.includes(member));
    if (hidden.length) {
      const prefsAgain = await s.popup(s.schedule, s.schedule.getByTitle(/Edit your personal setting/i).first(), 'preferences-cleanup');
      const remaining = await s.popup(prefsAgain, prefsAgain.locator('a[href$="/provider/ViewProviderDisplayMyGroup"]'), 'my-group-list-delete');
      for (const member of hidden) await deleteMemberFromProviderList(remaining, member);
      await remaining.close();
      await prefsAgain.close();
    }
    h.assert(groupRows() === '0', 'Deleting the group left rows behind');
  });
}
if (require.main === module) runWorkflow('my-groups', workflow, {openPatient: false});
module.exports = {workflow};
