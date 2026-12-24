#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Browser check for unified RBAC precedence, NORIGHTS enforcement, canonical patient IDs,
 * and live mid-session role revocation (#6859: #6601, #6609, #6610, #6611, #6636, #6816).
 *
 * Scenarios verified against a live CARLOS EMR deployment + MariaDB:
 *   1. Default clinician+admin account (doctor + admin) retains Administration access
 *      despite seeded doctor:o (priority 0) alongside admin:x (priority 0) on the _admin.*
 *      sections: at equal priority that "o" refuses the section object itself (#6955), but
 *      the gate also accepts _admin, which carries only admin:x.
 *   2. Per-provider NORIGHTS ("o") at default priority 0 overrides a doctor role grant on _tickler.
 *   3. Patient-specific priority-0 per-provider lockout overrides a priority-1 role grant on
 *      _demographic$<patient>, and non-canonical numeric aliases (00<id>, +<id>) fail closed.
 *   4. A mixed-case, space-padded role row (" Doctor ") on a patient-specific object is
 *      enforced exactly like the canonical "doctor" row, and stops applying once removed.
 *   5. Mid-session role revocation (secUserRole.activeyn = 0) immediately denies
 *      <security:oscarSec>-guarded Administration pages in the same browser session.
 *   6. An inactive role assignment (activeyn = 0) grants nothing; activating and then deleting
 *      it grants and withdraws Administration access in the same browser session.
 *
 * Fixtures: owned FAKE-PW synthetic patient plus throwaway doctor and admin logins from
 * authzReadFixture; temporary secObjPrivilege rows are scoped strictly to the throwaway
 * provider numbers and owned patient ID and deleted in cleanup with zero residual rows.
 * A row keyed by a throwaway login carries that login's provider number in provider_no, so
 * removing the login removes it too; rows on the owned patient are also swept by object name.
 * A run killed before any cleanup leaves rows that name only its own throwaway logins and
 * synthetic patient, which no later run reuses: each run draws fresh identities.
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
  const runLoginProviders = new Set();
  const patientId = String(s.patient);
  const patientObject = `_demographic$${patientId}`;

  // A row keyed by one of this run's throwaway logins is stamped with that login's own provider
  // number: fixture.cleanup() deletes exactly such rows (roleUserGroup = provider_no = login), so
  // removing the login also removes a row this list lost track of. Every other row is stamped
  // with the run's shared provider and names only the run's synthetic patient.
  const stampFor = role => (runLoginProviders.has(role) ? role : provider);
  const addRunLogin = role => {
    const login = fixture.addLogin(role);
    runLoginProviders.add(login.providerNo);
    return login;
  };

  const cleanupOwnedPrivileges = () => {
    const errors = [];
    for (let i = ownedPrivileges.length - 1; i >= 0; i -= 1) {
      const entry = ownedPrivileges[i];
      try {
        sql.execute(
          'DELETE FROM secObjPrivilege WHERE roleUserGroup=? AND objectName=? AND provider_no=?',
          [entry.role, entry.object, entry.stamp],
        );
        ownedPrivileges.splice(i, 1);
      } catch (err) {
        errors.push(err);
      }
    }
    // The synthetic patient exists only for this run, so a row naming it with this run's stamp is
    // this run's, even one whose INSERT committed after the client stopped waiting for it.
    try {
      sql.execute('DELETE FROM secObjPrivilege WHERE objectName=? AND provider_no=?', [patientObject, provider]);
    } catch (err) {
      errors.push(err);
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
    // Owned before the INSERT runs: an insert that commits but whose acknowledgement is lost
    // must still be deleted by cleanup, and deleting a row that never committed is harmless.
    const stamp = stampFor(role);
    ownedPrivileges.push({ role, object: objectName, stamp });
    sql.execute(
      'INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no) VALUES (?, ?, ?, ?, ?)',
      [role, objectName, privilege, Number(priority), stamp],
    );
  };

  const dropPrivilege = (role, objectName) => {
    sql.execute(
      'DELETE FROM secObjPrivilege WHERE roleUserGroup=? AND objectName=? AND provider_no=?',
      [role, objectName, stampFor(role)],
    );
    const index = ownedPrivileges.findIndex(entry => entry.role === role && entry.object === objectName);
    if (index >= 0) ownedPrivileges.splice(index, 1);
    h.assert(sql.value('SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup=? AND objectName=?',
      [role, objectName]) === '0', `temporary ${objectName} row for "${role}" was not deleted`);
  };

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
    docLogin = addRunLogin('doctor');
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

  await s.step('mixed-case padded role row on a patient object is enforced like the canonical role (#6636)', async () => {
    const demoUrl = urlFor(config, `demographic/DemographicEdit?demographic_no=${patientId}`);
    const objectName = `_demographic$${patientId}`;
    const before = await probe(docSession.context, demoUrl);
    h.assert(classify(before) === 'served',
      `Expected doctor control to open owned demographic before the padded role row, got ${before.status}/${classify(before)}`);

    // Stored the way an administrator's untrimmed input used to be saved; the evaluator must
    // normalize it to the login's "doctor" role.
    insertPrivilege(' Doctor ', objectName, 'o', 0);
    const locked = await probe(docSession.context, demoUrl);
    h.assert(forbiddenByApp(locked),
      `Expected padded mixed-case " Doctor " o row to lock the patient, got ${locked.status}/${classify(locked)}`);

    dropPrivilege(' Doctor ', objectName);
    const restored = await probe(docSession.context, demoUrl);
    h.assert(classify(restored) === 'served',
      `Expected the patient to open again once the padded row is gone, got ${restored.status}/${classify(restored)}`);
  });

  await s.step('priority-0 per-provider patient lockout overrides priority-1 role grant and rejects numeric aliases', async () => {
    const demoUrl = urlFor(config, `demographic/DemographicEdit?demographic_no=${patientId}`);
    const before = await probe(docSession.context, demoUrl);
    h.assert(classify(before) === 'served',
      `Expected doctor control to open owned demographic before lockout, got ${before.status}/${classify(before)}`);

    // Aliases are probed while the canonical ID is still served, so only their own rejection can
    // refuse them, and only a refusal CARLOS itself wrote counts: an application 403/oscarSec
    // redirect or an application 400. A proxy error or a 500 proves nothing about the alias.
    const rejectedByApp = (result) => refusedByApp(result) || (result.status === 400 && result.fromApp === true);
    const paddedAlias = await probe(docSession.context,
      urlFor(config, `demographic/DemographicEdit?demographic_no=00${patientId}`));
    h.assert(rejectedByApp(paddedAlias),
      `Expected CARLOS to reject leading-zero alias 00${patientId}, got ${paddedAlias.status}/${classify(paddedAlias)}`);

    const plusAlias = await probe(docSession.context,
      urlFor(config, `demographic/DemographicEdit?demographic_no=%2B${patientId}`));
    h.assert(rejectedByApp(plusAlias),
      `Expected CARLOS to reject plus-prefixed alias +${patientId}, got ${plusAlias.status}/${classify(plusAlias)}`);

    insertPrivilege('doctor', `_demographic$${patientId}`, 'x', 1);
    insertPrivilege(docLogin.providerNo, `_demographic$${patientId}`, 'o', 0);

    const locked = await probe(docSession.context, demoUrl);
    h.assert(forbiddenByApp(locked),
      `Expected priority-0 provider lockout to override priority-1 role grant, got ${locked.status}/${classify(locked)}`);

    await captureRefusedShot(docSession.context, config, demoUrl, '03-patient-lockout-denied');
  });

  await s.step('mid-session role revocation immediately denies oscarSec-guarded pages without logout', async () => {
    adminLogin = addRunLogin('admin');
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

  await s.step('inactive role assignment grants nothing until activated, without logout (#6611)', async () => {
    // receptionist holds no _admin* grant in the ON or BC seed, so Administration is refused
    // until an ACTIVE admin assignment exists for this throwaway login.
    const clerkLogin = addRunLogin('receptionist');
    const clerkSession = await signIn(s, clerkLogin);
    const adminUrl = urlFor(config, 'administration/index');
    try {
      const before = await probe(clerkSession.context, adminUrl);
      h.assert(refusedByApp(before),
        `Expected receptionist control to be refused administration/index, got ${before.status}/${classify(before)}`);

      sql.execute(
        "INSERT INTO secUserRole (provider_no, role_name, orgcd, activeyn, lastUpdateDate) VALUES (?, 'admin', 'R0000001', 0, NOW())",
        [clerkLogin.providerNo],
      );
      const inactive = await probe(clerkSession.context, adminUrl);
      h.assert(refusedByApp(inactive),
        `Expected an inactive admin assignment to grant nothing, got ${inactive.status}/${classify(inactive)}`);

      sql.execute("UPDATE secUserRole SET activeyn=1 WHERE provider_no=? AND role_name='admin'", [clerkLogin.providerNo]);
      const active = await probe(clerkSession.context, adminUrl);
      h.assert(classify(active) === 'served',
        `Expected the activated admin assignment to open administration/index without logout, got ${active.status}/${classify(active)}`);

      sql.execute("DELETE FROM secUserRole WHERE provider_no=? AND role_name='admin'", [clerkLogin.providerNo]);
      const withdrawn = await probe(clerkSession.context, adminUrl);
      h.assert(refusedByApp(withdrawn),
        `Expected deleting the admin assignment to withdraw access without logout, got ${withdrawn.status}/${classify(withdrawn)}`);
      h.assert(sql.value("SELECT COUNT(*) FROM secUserRole WHERE provider_no=? AND role_name='admin'",
        [clerkLogin.providerNo]) === '0', 'temporary admin assignment remains');
    } finally {
      await clerkSession.context.close();
    }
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
