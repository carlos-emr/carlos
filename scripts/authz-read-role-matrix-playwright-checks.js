#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Role matrix for read routes (coverage-plan area: authorization, "authz-read" sweep).
 *
 * User path: log in through the login form as a login holding ONE seeded role (er_clerk = no sec
 * objects, receptionist, nurse, doctor), then request read/view/search/list/report routes that
 * role does not hold the sec object for. The routes are the Struts gates reached from the schedule
 * top bar, the Administration panel, the Master Record and the E-Chart (scripts/lib/authz-read-routes.js).
 *
 * Asserted: for every pinned (role, route) pair the application refuses GET (403 "Security Exception")
 * and HEAD (the same 403, a redirect to the securityError / noRights denial pages, or 405 where the route is GET-only),
 * never content; a positive control per role proves the session is alive
 * and the 403 is an authorization decision. A route that starts serving a role lacking its object
 * fails the pinning step with the route name.
 *
 * Fixtures: four throwaway logins (own provider rows, copy of the test login's credential) and one
 * owned patient; removed and verified by authzReadFixture.cleanup(). Reads only; nothing mutates.
 * Implements the "authz-read" sweep of the wave-6 plan (role-matrix, denied-by-design pairs).
 */
const h = require('./lib/playwright-harness');
const {providerQuickListFixture}=require('./lib/provider-quick-list-fixture');
const { runWorkflow } = require('./lib/workflow-session');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { probe, classify, forbiddenByApp, refusedHead, urlFor, signIn } = require('./lib/authz-read-probe');
const { DENIED, ERROR_PAGE_REFUSALS, BC_BILLING_ERROR_PAGE_REFUSALS, patientQuery } = require('./lib/authz-read-routes');

// The objects ViewAdministrationIndex2Action.ADMIN_PRIVS accepts, and the index's two routes.
const ADMIN_INDEX_GATE = ['_admin', '_admin.userAdmin', '_admin.schedule', '_admin.billing', '_admin.resource',
  '_admin.reporting', '_admin.misc', '_admin.flowsheet', '_admin.oneid.recovery'];
const ADMIN_INDEX_ROUTES = ['administration', 'administration/index'];

// A route each role may open, proving the login is alive (a dead session would also "refuse").
// er_clerk holds no sec object; its old control, /location, was deleted with CAISI (#7238). The
// calendar popup needs only a login, and answers 500 without year, month and type.
const CONTROL = {
  er_clerk: 'calendar/oscarCalendarPopup?year=2026&month=1&type=admission',
  receptionist: 'demographic/DemographicEdit',
  nurse: 'demographic/DemographicEdit',
  doctor: 'tickler/ViewTicklerMain',
};

async function workflow(s) {
  const { sql, marker, provider, config } = s;
  const quickList=providerQuickListFixture(sql,provider);s.cleanup(()=>quickList.cleanup());
  const fixture = authzReadFixture({ sql, marker, provider, testUser: config.testUser });
  s.cleanup(() => fixture.cleanup());
  // ViewAdministrationIndex2Action serves the Administration index to a role holding read on any one
  // of its gate objects. The DENIED tables were recorded on Ontario data, where no seeded role holds
  // one; BC's seed gives doctor `_admin.flowsheet` r, so there the index is served by design and the
  // two pairs are left out for whichever role holds such a right in this database.
  const denied = {};
  for (const role of Object.keys(DENIED)) {
    const opensAdminIndex = fixture.rolePrivileges(role).some(entry => {
      const [object, right] = entry.split(':');
      return ADMIN_INDEX_GATE.includes(object) && /^[rwux]$/.test(right);
    });
    denied[role] = opensAdminIndex ? DENIED[role].filter(route => !ADMIN_INDEX_ROUTES.includes(route)) : DENIED[role];
  }
  const sessions = {};
  const query = patientQuery(s.patient);

  await s.step('four throwaway logins each hold exactly one seeded role and sign in through the login form', async () => {
    h.assert(fixture.roleHoldsNothing('er_clerk'), 'er_clerk is expected to hold no sec object');
    h.assert(fixture.rolePrivileges('receptionist').includes('_appointment:x')
      && !fixture.rolePrivileges('receptionist').some(entry => /^_(eChart|rx|lab|edoc)/.test(entry)),
    'receptionist no longer matches the seeded role matrix');
    for (const role of Object.keys(DENIED)) {
      const login = fixture.addLogin(role);
      sessions[role] = await signIn(s, login);
    }
  });

  await s.step('a positive control per role is served, so the refusals below are authorization decisions', async () => {
    for (const [role, route] of Object.entries(CONTROL)) {
      const result = await probe(sessions[role].context, urlFor(config, `${route}${route.includes('?') ? '&' : '?'}${query}`));
      h.assert(classify(result) === 'served', `${role} control route ${route} was not served (status ${result.status})`);
    }
  });

  for (const role of Object.keys(DENIED)) {
    await s.step(`${role}: ${denied[role].length} read routes outside its sec objects answer 403 (from the application) to GET`, async () => {
      const wrong = [];
      for (const route of denied[role]) {
        const result = await probe(sessions[role].context, urlFor(config, `${route}${route.includes('?') ? '&' : '?'}${query}`));
        if (!forbiddenByApp(result)) wrong.push(`${route} -> ${result.status}/${classify(result)}`);
      }
      h.assert(!wrong.length, `${role} was not refused on: ${wrong.join('; ')}`);
    });
  }

  await s.step('the same pairs are refused for HEAD too (the application 403, a redirect to its securityError/noRights page, or 405 where the route is GET-only; a container runs doGet for HEAD)', async () => {
    const wrong = [];
    for (const role of Object.keys(DENIED)) {
      for (const route of denied[role]) {
        const result = await probe(sessions[role].context, urlFor(config, `${route}?${query}`), { method: 'HEAD' });
        if (!refusedHead(result)) wrong.push(`${role} ${route} -> ${result.status}/${classify(result)}`);
      }
    }
    h.assert(!wrong.length, `HEAD was not refused on: ${wrong.join('; ')}`);
  });

  // Evidence gathered before the logins are torn down; asserted in the last step.
  const errorPages = [];
  let tested = 0;
  await s.step('controls for the error-page refusals: the full-privilege login is served the same URLs', async () => {
    const served = [];
    for (const route of ERROR_PAGE_REFUSALS) {
      const result = await probe(s.context, urlFor(config, `${route}?${query}`));
      // A route that answers the control login with an empty body (a logging endpoint) proves nothing.
      if (classify(result) === 'served') served.push(route);
    }
    h.assert(served.length >= ERROR_PAGE_REFUSALS.length * 0.8, `Only ${served.length} of ${ERROR_PAGE_REFUSALS.length} control routes were served`);
    // The BC billing views are added where this install serves them to the control login. Some
    // need the BC billing tables, so on an Ontario database they are skipped, not counted against the ratio.
    for (const route of BC_BILLING_ERROR_PAGE_REFUSALS) {
      const result = await probe(s.context, urlFor(config, `${route}?${query}`));
      if (classify(result) === 'served') served.push(route);
    }
    tested = served.length;
    for (const route of served) {
      const result = await probe(sessions.er_clerk.context, urlFor(config, `${route}?${query}`));
      if (!forbiddenByApp(result)) errorPages.push({ route, status: result.status });
    }
  });

  await s.step('every owned login and its audit rows are removed', async () => {
    for (const { context } of Object.values(sessions)) await context.close();
    fixture.cleanup();
    h.assert(sql.value(`SELECT COUNT(*) FROM provider WHERE last_name=${h.sqlString(marker)}`) === '0',
      'authz-read provider rows remain');
  });

  await s.step('a refusal is a 403, never an HTTP 500 "unexpected error" page (lists the packages whose gates fail that way)', async () => {
    const byPackage = {};
    for (const { route } of errorPages) byPackage[route.split('/')[0]] = (byPackage[route.split('/')[0]] || 0) + 1;
    h.assert(!errorPages.length, `${errorPages.length} of ${tested} routes answered a login with no sec object with HTTP 500 instead of 403 `
      + `(${Object.entries(byPackage).map(([name, count]) => `${name} x${count}`).join(', ')}); first: `
      + errorPages.slice(0, 4).map(entry => `${entry.route} -> ${entry.status}`).join(', '));
  });
}

if (require.main === module) runWorkflow('authz-read-role-matrix', workflow, { openMaster: false });
module.exports = { workflow };
