#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * Browser check for unified RBAC precedence, NORIGHTS enforcement, canonical patient IDs,
 * and live mid-session role revocation (#6859: #6601, #6609, #6610, #6611, #6636, #6816).
 *
 * Scenarios verified against a live CARLOS EMR deployment + MariaDB:
 *   1. Default clinician+admin account (doctor + admin) retains Administration access
 *      despite seeded doctor:o (priority 0) alongside admin:x (priority 0).
 *   2. Per-provider NORIGHTS ("o") at default priority 0 overrides a doctor role grant on _tickler.
 *   3. Patient-specific priority-0 per-provider lockout overrides a priority-1 role grant on
 *      _demographic$<patient>, and non-canonical numeric aliases (00<id>, +<id>) fail closed.
 *   4. Mid-session role revocation (secUserRole.activeyn = 0) immediately denies
 *      <security:oscarSec>-guarded Administration pages in the same browser session.
 *
 * Fixtures: owned FAKE-PW synthetic patient plus throwaway doctor and admin logins from
 * authzReadFixture; temporary secObjPrivilege rows are scoped strictly to the throwaway
 * provider numbers and owned patient ID and deleted in cleanup with zero residual rows.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { probe, classify, forbiddenByApp, refusedByApp, urlFor, signIn } = require('./lib/authz-read-probe');

async function captureRefusedShot(context, config, url, name) {
  if (!config.screenshotDir) return;
  const page = await context.newPage();
  try {
    await page.goto(url, { waitUntil: 'domcontentloaded' });
    await h.screenshot(page, config.screenshotDir, name);
  } finally {
    await page.close();
  }
}

async function workflow(s) {
  const { sql, marker, provider, config } = s;
  const fixture = authzReadFixture({ sql, marker, provider, testUser: config.testUser });
  const ownedPrivileges = [];

  const cleanupOwnedPrivileges = () => {
    const errors = [];
    for (let i = ownedPrivileges.length - 1; i >= 0; i -= 1) {
      const entry = ownedPrivileges[i];
      try {
        sql.execute(
          'DELETE FROM secObjPrivilege WHERE roleUserGroup=? AND objectName=? AND provider_no=?',
          [entry.role, entry.object, provider],
        );
        ownedPrivileges.splice(i, 1);
      } catch (err) {
        errors.push(err);
      }
    }
    if (errors.length > 0) {
      throw errors[0];
    }
  };

  s.cleanup(() => {
    try {
      cleanupOwnedPrivileges();
    } finally {
      fixture.cleanup();
    }
  });

  const insertPrivilege = (role, objectName, privilege, priority) => {
    sql.execute(
      'INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no) VALUES (?, ?, ?, ?, ?)',
      [role, objectName, privilege, Number(priority), provider],
    );
    ownedPrivileges.push({ role, object: objectName });
  };

  const patientId = String(s.patient);
  let docLogin;
  let docSession;
  let adminLogin;
  let adminSession;

  await s.step('default clinician+admin account retains Administration access despite seeded doctor:o rows', async () => {
    const adminUrl = urlFor(config, 'administration/index');
    const res = await probe(s.context, adminUrl);
    h.assert(classify(res) === 'served',
      `Expected default clinician+admin account to open administration/index, got ${res.status}/${classify(res)}`);
    await s.schedule.goto(adminUrl, { waitUntil: 'domcontentloaded' });
    const bodyText = await s.schedule.textContent('body');
    h.assert(bodyText && !/Security Exception|Access Denied/i.test(bodyText),
      'Default clinician+admin account should retain Administration access');
    await h.screenshot(s.schedule, config.screenshotDir, '01-admin-preserved');
  });

  await s.step('per-provider default priority-0 NORIGHTS denies _tickler despite doctor role grant', async () => {
    docLogin = fixture.addLogin('doctor');
    docSession = await signIn(s, docLogin);

    const ticklerUrl = urlFor(config, 'tickler/ViewTicklerMain');
    const before = await probe(docSession.context, ticklerUrl);
    h.assert(classify(before) === 'served',
      `Expected doctor control to open tickler before override, got ${before.status}/${classify(before)}`);

    insertPrivilege(docLogin.providerNo, '_tickler', 'o', 0);

    const after = await probe(docSession.context, ticklerUrl);
    h.assert(forbiddenByApp(after),
      `Expected priority-0 per-provider NORIGHTS to refuse _tickler, got ${after.status}/${classify(after)}`);

    await captureRefusedShot(docSession.context, config, ticklerUrl, '02-provider-norights-denied');
  });

  await s.step('priority-0 per-provider patient lockout overrides priority-1 role grant and rejects numeric aliases', async () => {
    const demoUrl = urlFor(config, `demographic/DemographicEdit?demographic_no=${patientId}`);
    const before = await probe(docSession.context, demoUrl);
    h.assert(classify(before) === 'served',
      `Expected doctor control to open owned demographic before lockout, got ${before.status}/${classify(before)}`);

    insertPrivilege('doctor', `_demographic$${patientId}`, 'x', 1);
    insertPrivilege(docLogin.providerNo, `_demographic$${patientId}`, 'o', 0);

    const locked = await probe(docSession.context, demoUrl);
    h.assert(forbiddenByApp(locked),
      `Expected priority-0 provider lockout to override priority-1 role grant, got ${locked.status}/${classify(locked)}`);

    const paddedAlias = await probe(docSession.context,
      urlFor(config, `demographic/DemographicEdit?demographic_no=00${patientId}`));
    h.assert(classify(paddedAlias) !== 'served',
      `Expected leading-zero alias 00${patientId} not to serve patient record, got ${paddedAlias.status}/${classify(paddedAlias)}`);

    const plusAlias = await probe(docSession.context,
      urlFor(config, `demographic/DemographicEdit?demographic_no=%2B${patientId}`));
    h.assert(classify(plusAlias) !== 'served',
      `Expected plus-prefixed alias +${patientId} not to serve patient record, got ${plusAlias.status}/${classify(plusAlias)}`);

    await captureRefusedShot(docSession.context, config, demoUrl, '03-patient-lockout-denied');
  });

  await s.step('mid-session role revocation immediately denies oscarSec-guarded pages without logout', async () => {
    adminLogin = fixture.addLogin('admin');
    adminSession = await signIn(s, adminLogin);

    const adminUrl = urlFor(config, 'administration/index');
    const before = await probe(adminSession.context, adminUrl);
    h.assert(classify(before) === 'served',
      `Expected active admin to open administration/index before revocation, got ${before.status}/${classify(before)}`);

    // Revoke admin role in DB while the browser session still carries stale session["userrole"]="admin".
    sql.execute(
      "UPDATE secUserRole SET activeyn=0 WHERE provider_no=? AND role_name='admin'",
      [adminLogin.providerNo],
    );

    const afterIndex = await probe(adminSession.context, adminUrl);
    h.assert(refusedByApp(afterIndex),
      `Expected mid-session revoked admin to be denied administration/index, got ${afterIndex.status}/${classify(afterIndex)}`);

    await captureRefusedShot(adminSession.context, config, adminUrl, '04-mid-session-role-revocation-denied');
  });

  await s.step('owned temporary privilege rows and throwaway logins are cleaned up completely', async () => {
    if (docSession) await docSession.context.close();
    if (adminSession) await adminSession.context.close();
    try {
      cleanupOwnedPrivileges();
    } finally {
      fixture.cleanup();
    }
    h.assert(sql.value('SELECT COUNT(*) FROM secObjPrivilege WHERE objectName=?', [`_demographic$${patientId}`]) === '0',
      'owned patient secObjPrivilege rows remain');
    h.assert(sql.value('SELECT COUNT(*) FROM provider WHERE last_name=?', [marker]) === '0',
      'authz-rbac-precedence throwaway provider rows remain');
  });
}

if (require.main === module) runWorkflow('authz-rbac-precedence', workflow, { openMaster: false });
module.exports = { workflow };
