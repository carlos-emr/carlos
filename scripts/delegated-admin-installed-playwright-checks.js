#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Installed-deployment companion to delegated-admin-boundaries (#6860). That check reads the
 * sources and drives a loopback fixture; this one signs in to a real installation as a delegated
 * user administrator and proves, request by request, that the server refuses what it must and
 * writes nothing, while the same administrator can still do the ordinary work the delegation is for.
 *
 * Run only on a disposable deployment:
 *   CARLOS_DISPOSABLE_HOST=true npm run test:delegated-admin-installed-playwright
 *
 * Fixtures (all named by the run marker, all removed and proven gone by cleanup):
 *   - a role granting `_admin.userAdmin` all rights and nothing on `_admin` (the delegation);
 *   - a role granting `_admin.unlockAccount` read only;
 *   - a role granting `_admin.reporting` read, a protected right the delegated login does not hold;
 *   - a delegated login holding doctor plus the delegation role;
 *   - a target login holding doctor plus the unlock-read role (an ordinary, administrable account).
 * The shared test login (an `admin` holder) is the privileged target the delegation must not reach
 * and the super-administrator whose behaviour must not change.
 *
 * Asserted (#6546, #6602, #6603, #6570, #6649):
 *   1. The delegated administrator's role editor offers no `admin` role, and adding `admin` to the
 *      target, or any role to the admin-holding test login, is refused with nothing written.
 *   2. The delegated administrator can still add an ordinary role to the target (positive control).
 *   2a. The role ceiling: the editor offers neither the `_admin.reporting` role nor the delegation
 *      role itself, and adding either to the target is refused with nothing written.
 *   2b. The delegated administrator's own account is not listed, adding a role to it is refused, and
 *      its own security record does not open.
 *   3. The security-record editor opens for the target and is refused for the admin-holding login;
 *      a save that rebinds the target login to the admin's provider number is refused and the
 *      security row keeps its provider number.
 *   4. A Provider Privilege add by the delegated administrator (which holds `_admin.userAdmin` write)
 *      is refused: secObjPrivilege writes need full `_admin` write.
 *   5. Account unlock with only `_admin.unlockAccount` read lists the lock list but refuses the POST.
 *   6. A GET carrying `method=update` to Manage Clinic is refused with 405 and changes nothing.
 *   7. The super-administrator still opens the admin-holding login's security record and is
 *      offered the `admin` role.
 */
'use strict';

const { randomBytes } = require('node:crypto');
const h = require('./lib/playwright-harness');
const { csrfToken } = require('./lib/front-door-checks');
const { throwawayLoginFixture } = require('./lib/throwaway-login-fixture');
const { runWorkflow } = require('./lib/workflow-session');

const name = 'delegated-admin-installed';

async function workflow(s) {
  const { sql, config, context, recorder, marker } = s;
  const q = h.sqlString;
  const hex = marker.replace(/^FAKE-PW/, '');
  const delegationRole = `FAKEdeleg${hex}`;
  const unlockRole = `FAKEunlk${hex}`;
  const reportingRole = `FAKErept${hex}`;
  const D = q(delegationRole);
  const U = q(unlockRole);
  const R = q(reportingRole);
  const ownedRoles = `${D},${U},${R}`;
  const adminProvider = s.provider;

  h.assert(sql.value(`SELECT COUNT(*) FROM secUserRole WHERE provider_no=${q(adminProvider)}
      AND role_name='admin' AND activeyn=1`) === '1',
  'The shared test login must hold the admin role: it is the privileged target of this check');
  h.assert(sql.value(`SELECT COUNT(*) FROM secRole WHERE role_name IN (${ownedRoles})`) === '0',
    'The run marker already names a role');

  const delegated = throwawayLoginFixture({ sql, marker, provider: adminProvider, testUser: config.testUser });
  const targetMarker = `FAKE-PW${randomBytes(8).toString('hex')}`;
  const target = throwawayLoginFixture({ sql, marker: targetMarker, provider: adminProvider, testUser: config.testUser });
  // Registered first so it runs last: roles go only after every login holding them is gone.
  s.cleanup(() => {
    sql.execute([
      `DELETE FROM secUserRole WHERE role_name IN (${ownedRoles})`,
      `DELETE FROM secObjPrivilege WHERE roleUserGroup IN (${ownedRoles})`,
      `DELETE FROM secRole WHERE role_name IN (${ownedRoles})`,
    ].join(';'));
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM secRole WHERE role_name IN (${ownedRoles}))
      + (SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup IN (${ownedRoles}))
      + (SELECT COUNT(*) FROM secUserRole WHERE role_name IN (${ownedRoles}))`) === '0',
    'Owned roles or grants were not removed');
  });
  s.cleanup(() => delegated.cleanup());
  s.cleanup(() => target.cleanup());

  // Each role copies doctor's sign-in rights minus any _admin grant, then adds its own. The seeded
  // doctor role holds a bare `o` on _admin.unlockAccount, and since #6958 a bare `o` beats any grant
  // of the same priority, so the unlock grant sits at priority 1 to outrank it.
  for (const [role, object, right, priority] of [[D, '_admin.userAdmin', 'x', 0],
    [U, '_admin.unlockAccount', 'r', 1], [R, '_admin.reporting', 'r', 0]]) {
    sql.execute(`INSERT INTO secRole (role_name,description) VALUES (${role},${role});
      INSERT INTO secObjPrivilege (roleUserGroup,objectName,privilege,priority,provider_no)
        SELECT ${role},objectName,privilege,priority,provider_no FROM secObjPrivilege
        WHERE roleUserGroup='doctor' AND LEFT(objectName,6)<>'_admin' AND objectName<>'_all';
      INSERT INTO secObjPrivilege (roleUserGroup,objectName,privilege,priority,provider_no)
        VALUES (${role},${q(object)},${q(right)},${priority},${q(adminProvider)})`);
  }
  // The boundary treats only the _admin and _all objects themselves as full authority (the seed
  // doctor role legitimately holds sub-objects such as _admin.document), so check exactly those.
  h.assert(sql.value(`SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup='doctor'
      AND objectName IN ('_admin','_all') AND privilege<>'o'`) === '0',
  'The doctor role grants _admin or _all: the fixtures would not isolate the delegation');
  delegated.create({ roleNames: ['doctor', delegationRole] });
  target.create({ roleNames: ['doctor', unlockRole] });
  const targetNo = target.providerNo;

  // An ordinary role the delegation may assign: configured, not admin, granting neither _admin nor _all.
  const ordinaryRole = sql.value(`SELECT r.role_name FROM secRole r
    WHERE r.role_name NOT IN ('admin','doctor',${ownedRoles})
      AND r.role_name NOT IN (SELECT roleUserGroup FROM secObjPrivilege
        WHERE (LEFT(objectName,6)='_admin' OR objectName='_all') AND privilege<>'o')
    ORDER BY r.role_name LIMIT 1`);
  h.assert(ordinaryRole, 'No ordinary role is configured for the positive control');

  const roleRows = provider => `provider_no=${q(provider)}`;
  const securityNo = user => sql.value(`SELECT security_no FROM security WHERE user_name=${q(user)}`);
  const targetSecurityNo = securityNo(target.username);
  const adminSecurityNo = securityNo(config.testUser);
  const ownSecurityNo = securityNo(delegated.username);
  h.assert(/^[1-9]\d*$/.test(targetSecurityNo) && /^[1-9]\d*$/.test(adminSecurityNo)
    && /^[1-9]\d*$/.test(ownSecurityNo), 'Security rows are missing');

  async function session(username, label) {
    const ctx = await h.newContext(context.browser(), config);
    ctx.on('page', page => h.wireStrictPage(page, label, recorder));
    const page = await h.login(ctx, { ...config, testUser: username }, recorder, { label });
    return { ctx, page, token: await csrfToken(page, config.baseUrl) };
  }
  const post = (ctx, route, form) => ctx.request.post(h.appUrl(config.baseUrl, route), { form, maxRedirects: 0 });
  const get = (ctx, route) => ctx.request.get(h.appUrl(config.baseUrl, route), { maxRedirects: 0 });
  async function refused(response, table, where, before, label) {
    try {
      await h.assertRefused(s, { response, table, where, before, label });
    } finally {
      await response.dispose();
    }
  }
  async function served(response, label) {
    try {
      const body = await response.text();
      h.assert(response.status() === 200, `${label} answered HTTP ${response.status()}`);
      h.assert(!/Security Exception/i.test(body), `${label} was refused`);
      return body;
    } finally {
      await response.dispose();
    }
  }
  const rolePage = lastName => `/admin/ProviderRole?keyword=${encodeURIComponent(lastName)}`;
  const adminLastName = sql.value(`SELECT last_name FROM provider WHERE provider_no=${q(adminProvider)}`);
  h.assert(adminLastName, 'The admin-holding provider has no last name to search by');
  const roleOptions = body => [...body.matchAll(/<option[^>]*value="([^"]*)"/g)].map(match => match[1]);

  const admin = await session(delegated.username, 'delegated-admin');
  try {
    await s.step('the delegated role editor withholds admin and refuses privileged role changes', async () => {
      const page = await served(await get(admin.ctx, rolePage(targetMarker)), 'Delegated ProviderRole list');
      h.assert(page.includes(`value="${targetNo}"`), 'The delegated role editor did not list the ordinary account');
      h.assert(!roleOptions(page).includes('admin'), 'The delegated role editor offered the admin role');
      h.assert(roleOptions(page).includes(ordinaryRole), `The delegated role editor did not offer ${ordinaryRole}`);
      const adminRows = await served(await get(admin.ctx, rolePage(adminLastName)), 'Delegated admin-name search');
      h.assert(!adminRows.includes(`value="${adminProvider}"`), 'The delegated role editor listed the admin-holding account');

      let before = sql.value(`SELECT COUNT(*) FROM secUserRole WHERE ${roleRows(targetNo)}`);
      await refused(await post(admin.ctx, '/admin/ProviderRoleAdd', {
        providerId: targetNo, roleNew: 'admin', 'CSRF-TOKEN': admin.token,
      }), 'secUserRole', roleRows(targetNo), before, 'add admin to an ordinary account');

      before = sql.value(`SELECT COUNT(*) FROM secUserRole WHERE ${roleRows(adminProvider)}`);
      await refused(await post(admin.ctx, '/admin/ProviderRoleAdd', {
        providerId: adminProvider, roleNew: ordinaryRole, 'CSRF-TOKEN': admin.token,
      }), 'secUserRole', roleRows(adminProvider), before, 'add a role to the admin-holding account');
    });

    await s.step('the delegated administrator can still add an ordinary role to an ordinary account', async () => {
      const where = `${roleRows(targetNo)} AND role_name=${q(ordinaryRole)}`;
      h.assert(sql.value(`SELECT COUNT(*) FROM secUserRole WHERE ${where}`) === '0', 'The target already holds the role');
      const added = await post(admin.ctx, '/admin/ProviderRoleAdd', {
        providerId: targetNo, roleNew: ordinaryRole, keyword: targetMarker, 'CSRF-TOKEN': admin.token,
      });
      const next = added.headers().location || '';
      h.assert(added.status() === 302 && next.includes('/admin/ProviderRole?'),
        `Delegated ordinary role add answered HTTP ${added.status()} ${next}`);
      await added.dispose();
      const list = await served(await admin.ctx.request.get(new URL(next, config.baseUrl).href, { maxRedirects: 0 }),
        'Delegated ProviderRole list after the add');
      h.assert(list.includes(`Role ${ordinaryRole} is added.`), 'The list did not report the added role');
      h.assert(sql.value(`SELECT COUNT(*) FROM secUserRole WHERE ${where} AND activeyn=1`) === '1',
        'The delegated administrator could not add an ordinary role');
    });

    await s.step('the role ceiling withholds unheld _admin rights and the delegation itself', async () => {
      const offered = roleOptions(await served(await get(admin.ctx, rolePage(targetMarker)), 'Delegated ProviderRole list'));
      h.assert(!offered.includes(reportingRole), 'The delegated role editor offered a role granting _admin.reporting');
      h.assert(!offered.includes(delegationRole), 'The delegated role editor offered the delegation role itself');
      for (const [role, label] of [[reportingRole, 'add a role granting an unheld _admin right'],
        [delegationRole, 'add the delegation role (re-delegation)']]) {
        const before = sql.value(`SELECT COUNT(*) FROM secUserRole WHERE ${roleRows(targetNo)}`);
        await refused(await post(admin.ctx, '/admin/ProviderRoleAdd', {
          providerId: targetNo, roleNew: role, 'CSRF-TOKEN': admin.token,
        }), 'secUserRole', roleRows(targetNo), before, label);
      }
    });

    await s.step('the delegated administrator cannot administer their own account', async () => {
      const ownNo = delegated.providerNo;
      const page = await served(await get(admin.ctx, rolePage(marker)), 'Delegated own-name search');
      h.assert(!page.includes(`value="${ownNo}"`), "The delegated role editor listed the administrator's own account");
      const before = sql.value(`SELECT COUNT(*) FROM secUserRole WHERE ${roleRows(ownNo)}`);
      await refused(await post(admin.ctx, '/admin/ProviderRoleAdd', {
        providerId: ownNo, roleNew: ordinaryRole, 'CSRF-TOKEN': admin.token,
      }), 'secUserRole', roleRows(ownNo), before, 'add a role to the own account');
      await refused(await get(admin.ctx, `/admin/ViewSecurityUpdateSecurity?keyword=${ownSecurityNo}`),
        'security', `security_no=${ownSecurityNo} AND provider_no=${q(ownNo)}`, '1', 'view the own login record');
    });

    await s.step('security records: the target opens, the admin login and a rebinding save are refused', async () => {
      await served(await get(admin.ctx, `/admin/ViewSecurityUpdateSecurity?keyword=${targetSecurityNo}`),
        'Delegated view of the ordinary login');
      const ownedLogin = `security_no=${targetSecurityNo} AND provider_no=${q(targetNo)}`;
      await refused(await get(admin.ctx, `/admin/ViewSecurityUpdateSecurity?keyword=${adminSecurityNo}`),
        'security', ownedLogin, '1', 'view the admin-holding login');
      await refused(await post(admin.ctx, '/admin/SecurityUpdate', {
        security_no: targetSecurityNo, user_name: target.username, provider_no: adminProvider,
        password: '*********', conPassword: '*********', b_ExpireSet: '0', 'CSRF-TOKEN': admin.token,
      }), 'security', ownedLogin, '1', 'rebind the ordinary login to the admin provider');
    });

    await s.step('Provider Privilege writes need full _admin write', async () => {
      const where = `roleUserGroup=${U}`;
      const before = sql.value(`SELECT COUNT(*) FROM secObjPrivilege WHERE ${where}`);
      await refused(await post(admin.ctx, '/admin/ProviderPrivilege', {
        submit: 'Add', roleUserGroup: unlockRole, 'object$_report': 'on', 'privilege$_report$r': 'on',
        'priority$_report': '0', 'CSRF-TOKEN': admin.token,
      }), 'secObjPrivilege', where, before, 'delegated secObjPrivilege add');
    });
  } finally {
    await admin.ctx.close();
  }

  await s.step('unlock with read-only delegation lists accounts and refuses the POST', async () => {
    const reader = await session(target.username, 'unlock-reader');
    try {
      await served(await get(reader.ctx, '/admin/UnLock'), 'Read-only unlock list');
      const own = `user_name=${q(target.username)}`;
      await refused(await post(reader.ctx, '/admin/UnLockAccount', {
        userName: target.username, 'CSRF-TOKEN': reader.token,
      }), 'security', own, '1', 'read-only unlock POST');
    } finally {
      await reader.ctx.close();
    }
  });

  await s.step('the super-administrator keeps full reach and Manage Clinic refuses a GET update', async () => {
    const response = await context.request.get(
      h.appUrl(config.baseUrl, `/admin/ViewSecurityUpdateSecurity?keyword=${adminSecurityNo}`), { maxRedirects: 0 });
    await served(response, 'Super-administrator view of its own login');
    const roles = await served(await context.request.get(h.appUrl(config.baseUrl, rolePage(adminLastName)),
      { maxRedirects: 0 }), 'Super-administrator ProviderRole list');
    h.assert(roleOptions(roles).includes('admin'), 'The super-administrator was not offered the admin role');
    h.assert(roles.includes(`value="${adminProvider}"`), 'The super-administrator no longer sees the admin-holding account');

    const clinic = 'SELECT COUNT(*) FROM clinic';
    const snapshot = () => JSON.stringify(sql.rows('SELECT * FROM clinic ORDER BY clinic_no'));
    const before = snapshot();
    const response405 = await context.request.get(h.appUrl(config.baseUrl,
      `/admin/ManageClinic?method=update&clinic.clinicName=${encodeURIComponent(marker)}`), { maxRedirects: 0 });
    await refused(response405, 'clinic', '1=1', sql.value(clinic), 'GET Manage Clinic update');
    h.assert(snapshot() === before, 'A GET Manage Clinic update changed the clinic record');
  });
}

if (require.main === module) {
  runWorkflow(name, workflow, { openPatient: false, openMaster: false, preflightConfig() {
    h.assert(process.env.CARLOS_DISPOSABLE_HOST === 'true',
      'Use CARLOS_DISPOSABLE_HOST=true on a disposable test installation');
  } });
}

module.exports = { workflow };
