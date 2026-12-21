#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under version 3 of the License,
 * or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Can someone with no session reach what a clinician reaches?
 *
 * WHY THIS IS THE ONE WORTH BEING SURE OF. Every other check in this suite asks
 * whether the product works. This one asks whether an unauthenticated request
 * can obtain patient data, which is the failure that ends a deployment rather
 * than inconveniencing it. The suite's coverage of it was one route:
 * logout-session-invalidation re-requests /provider/providercontrol after
 * logging out. Everything else -- the Administration panel, the Master Record
 * and everything they link to -- had none.
 *
 * WHERE THE ROUTES COME FROM, and why that matters. They are not a list, and not
 * a sweep of struts-*.xml. The check logs in, opens the surfaces a clinician
 * works from, and CATALOGUES WHAT THEY OFFER -- the same engine the audit checks
 * use. So the question it answers is the real one: "everything a clinician can
 * reach from here, can a stranger reach it too?" A hand-written list would
 * answer a question about the list.
 *
 * A typed address is the point HERE, unlike everywhere else in this suite: the
 * attack being modelled is somebody pasting a URL without a session. The URLs
 * are still the application's own, taken from its own markup.
 *
 * WHAT COUNTS AS REFUSED. LoginFilter answers an unauthenticated request with
 * 302 to /logoutPage, so that is the expected outcome; 401 and 403 are accepted
 * as refusals too. A 200 is a failure -- and the check then looks for the
 * patient's surname in the body and says so separately, because "reachable" and
 * "returned a patient's name" are different sizes of problem.
 *
 * PHI HANDLING. The surname is read from the authenticated session and used only
 * as a needle. It is never printed: a failure says "the response contains the
 * patient's surname", never the surname. Same rule as the rest of the suite.
 *
 * READ-ONLY, twice over: the authenticated half only catalogues, and the
 * anonymous half only issues GETs that are expected to be refused.
 *
 * Defaults are for the local devcontainer:
 *   npm run test:anonymous-access-refused-playwright
 *
 * Optional environment (the common contract is in lib/playwright-harness.js):
 *   ANON_ROUTE_LIMIT=60          how many catalogued routes to probe; 0 probes them all
 *   ANON_SEARCH=FAKE-            surname prefix used to reach a patient
 *   ANON_DEMOGRAPHIC_NO=2        which patient's Master Record to catalogue
 *   ANON_TIMEOUT_MS=20000        per-request allowance
 *
 * IMPLEMENTS: coverage plan section 2.2, the authorisation half.
 * App defects this finds are recorded in docs/ui-tests/app-findings-log.md.
 */

const {
  assert, assertStrictPage, createRecorder, launchBrowser, login, newContext, readConfig, runCheck,
  withoutQueryStrings,
} = require('./lib/playwright-harness');
const { clickOpensPopupOrNavigates } = require('./lib/playwright-ui');
const { catalogueLinks, dedupe } = require('./lib/playwright-link-audit');
const { openMasterRecord } = require('./master-record-tabs-playwright-checks');

/** Statuses that mean "you are not getting this without a session". */
const REFUSED_STATUSES = [401, 403];

/**
 * The login surface's own routes, as struts-login.xml declares them.
 *
 * Every one is a CONTEXT-ROOT action -- a single segment after the context path
 * -- which is what makes scoping the exemption to that shape safe.
 */
const LOGIN_SURFACE_ACTIONS = [
  'index', 'login', 'logout', 'logoutPage', 'loginfailed', 'loginResource',
];

/**
 * The application's context path, taken from the BASE url, without a trailing
 * slash.
 *
 * Only ever a base url ("http://host/carlos"), never a route: a route's own
 * path cannot say where the context ends -- /carlos/admin/UnLock has no marker
 * separating "/carlos" from the rest -- so the caller supplies it.
 */
const contextPathOf = (baseUrl) => new URL(baseUrl).pathname.replace(/\/+$/, '');

/**
 * True when this absolute url IS the login surface, rather than merely ending
 * in one of its names.
 *
 * `/(logoutPage|login|index)(\?|$)/` over the whole url matched ANY path whose
 * last segment was one of those -- including /carlos/administration/index,
 * which struts-admin.xml maps to ViewAdministrationIndex2Action, the privileged
 * Administration gate. That route was therefore dropped from the anonymous
 * probe entirely: a clinician-reachable protected page excluded from the very
 * check that exists to prove it refuses a session-less request.
 */
function isLoginSurface(url, contextPath) {
  let pathname;
  try {
    ({ pathname } = new URL(url));
  } catch {
    return false;
  }
  if (pathname === contextPath || pathname === `${contextPath}/`) {
    return true;
  }
  return LOGIN_SURFACE_ACTIONS.some((action) => pathname === `${contextPath}/${action}`);
}

/**
 * Routes never probed anonymously, with a reason.
 *
 * These are not exceptions to the rule -- they are pages the rule does not
 * cover, because they are the login surface itself and are SUPPOSED to answer
 * an anonymous request.
 */
const NOT_PROTECTED = [
  { match: /\/(images|css|js|library|share\/javascript|fonts)\//, reason: 'a static asset, served before any filter' },
];

/** The exemption test: the static list above, plus the scoped login surface. */
function notProtectedReason(url, contextPath) {
  if (isLoginSurface(url, contextPath)) {
    return 'the login surface itself';
  }
  const rule = NOT_PROTECTED.find((candidate) => candidate.match.test(url));
  return rule ? rule.reason : null;
}

/**
 * Absolute, same-application URL for a catalogued item, or null.
 *
 * RESOLVED THE WAY THE BROWSER RESOLVED IT. `new URL(raw, baseUrl)` with
 * baseUrl = "http://host/carlos" treats the last segment as a FILE, so a bare
 * onclick route -- 'DemographicEdit?demographic_no=1', 'viewformwcb?formId=3',
 * the shapes the catalogue was taught to find -- came out as
 * "http://host/DemographicEdit", failed the context-prefix test below, and was
 * dropped from the probe without a word. A security check that answers "can a
 * stranger reach this?" was quietly not asking about the Master Record.
 *
 * `item.baseURI` is the document the anchor actually lives in, recorded by
 * catalogueLinks, so relative ('../encounter/...') and bare routes land exactly
 * where the browser would put them. The fallback keeps the context path as a
 * DIRECTORY, which is the next most faithful thing when the item predates that
 * field.
 */
function resolveRoute(item, baseUrl) {
  const raw = item.href || item.route;
  if (!raw) {
    return null;
  }
  const resolutionBase = item.baseURI || `${String(baseUrl).replace(/\/$/, '')}/`;
  let url;
  try {
    url = new URL(raw, resolutionBase);
  } catch {
    return null;
  }
  const base = new URL(baseUrl);
  if (url.origin !== base.origin) {
    return null;
  }
  // Only the application's own context path: an absolute link to somewhere else
  // on the host is not this application's to refuse.
  const prefix = base.pathname.replace(/\/$/, '');
  if (prefix && !url.pathname.startsWith(`${prefix}/`)) {
    return null;
  }
  return url.toString();
}

/**
 * Routes probed on every run, whether or not the catalogue reached them.
 *
 * Issue #3682 reported these three answering a session-less request with HTTP
 * 200 and an empty body. They are reached from the messenger, the chart's
 * consultation module and the document manager, none of which the catalogue
 * opens, so without a pin a regression on them would pass unseen. Each is a
 * real struts mapping: a pinned route that answers 404 has been renamed or
 * removed, and the pin must be updated rather than silently proving nothing.
 */
const PINNED_ROUTES = [
  'messenger/DisplayMessages',
  'encounter/IncomingConsultation',
  'documentManager/ViewDocumentReport',
];

/**
 * The catalogued routes plus every pinned route the catalogue did not reach.
 *
 * A catalogued route on a pinned path is marked pinned too, so its 404 fails
 * the run the same way the generated entry's would.
 */
function withPinnedRoutes(routes, baseUrl) {
  const base = `${String(baseUrl).replace(/\/+$/, '')}/`;
  const pinnedPaths = new Set(PINNED_ROUTES.map((path) => new URL(path, base).pathname));
  const marked = routes.map((route) => (pinnedPaths.has(new URL(route.url).pathname)
    ? { ...route, pinned: true } : route));
  const seen = new Set(marked.map((route) => new URL(route.url).pathname));
  const pinned = PINNED_ROUTES
    .map((path) => new URL(path, base).toString())
    .filter((url) => !seen.has(new URL(url).pathname))
    .map((url) => ({ url, text: 'pinned (#3682)', pinned: true }));
  return [...marked, ...pinned];
}

/** Catalogue what a clinician can reach, from the surfaces they work from. */
async function catalogueReachable(context, schedulePage, recorder, options) {
  const { searchTerm, preferredDemographicNo, timeout, baseUrl } = options;
  const found = [];

  // NOT optional. The check's whole claim is "everything a clinician reaches from
  // the Administration panel and the Master Record", and ~120 of those routes are
  // the Administration panel's. Skipping it silently would let a green result
  // claim anonymous coverage of a surface that was never probed.
  const adminControl = schedulePage.locator('#admin-panel');
  assert(await adminControl.count() > 0,
    'The schedule offers no Administration control, so the panel this check exists to probe cannot be '
    + 'catalogued. carlosdoc has the rights; a missing control is a finding, not a reason to check less.');
  const { page: admin } = await clickOpensPopupOrNavigates(schedulePage, adminControl, {
    context, label: 'administration', recorder, timeout,
  });
  const adminLinks = dedupe(await catalogueLinks(admin));
  assert(adminLinks.length >= 20,
    `The Administration panel offered only ${adminLinks.length} link(s); it has around 120, so the catalogue `
    + 'step is broken rather than the panel having shrunk');
  found.push(...adminLinks);
  if (admin !== schedulePage) {
    await admin.close();
  } else {
    await schedulePage.goBack({ waitUntil: 'domcontentloaded' });
    await schedulePage.locator('#search a').first().waitFor({ state: 'visible', timeout });
  }

  const { masterPage } = await openMasterRecord(context, schedulePage, recorder, {
    searchTerm, preferredDemographicNo, timeout,
  });
  found.push(...dedupe(await catalogueLinks(masterPage)));

  // The needle, read from the authenticated page and never printed.
  const surname = await masterPage.locator('[name="last_name"]').first().inputValue().catch(() => '');

  const routes = [];
  const seen = new Set();
  for (const item of found) {
    const url = resolveRoute(item, baseUrl);
    if (!url || seen.has(url)) {
      continue;
    }
    if (notProtectedReason(url, contextPathOf(baseUrl))) {
      continue;
    }
    seen.add(url);
    routes.push({ url, text: item.text });
  }
  return { routes, surname, masterPage };
}

/**
 * A route as it is safe to print.
 *
 * The catalogue is built by clicking through an authenticated session, so the
 * Master Record and chart links carry the identifiers of the patient this run
 * happened to open: `DemographicEdit?demographic_no=123`,
 * `IncomingEncounter?demographicNo=123&appointmentNo=456`. Every diagnostic
 * below is written to stdout by runCheck() and into RESULT_JSON, which CI
 * archives -- so the query string must not go with them. CLAUDE.md counts
 * demographic_no among the identifiers that join straight back to a patient.
 *
 * The path is what a reader needs anyway: it names the endpoint that answered.
 */
function printableRoute(url) {
  const raw = String(url || '');
  if (!raw) {
    // Empty stays empty, so a caller's own "(no Location header)" fallback can
    // still fire. Returning a placeholder here swallowed that distinction.
    return '';
  }
  try {
    const parsed = new URL(raw);
    return `${parsed.origin}${parsed.pathname}`;
  } catch {
    // A Location header is frequently relative ("/carlos/logout?x=1"), which
    // does not parse on its own. Cutting at the query is the same redaction and
    // keeps the path, which is the part worth reading.
    return raw.split(/[?#]/)[0];
  }
}

/** Classify one anonymous response. */
function verdictFor(route, status, location, body, surname, contextPath = '/carlos') {
  const where = printableRoute(route.url);
  if (REFUSED_STATUSES.includes(status)) {
    return null;
  }
  if (status >= 300 && status < 400) {
    // RESOLVED AGAINST THE ROUTE, and required to land inside this application.
    // The raw header was matched against a name pattern, so a redirect to
    // https://evil.example/login counted as a valid refusal: a route that sent
    // anonymous users off-site entirely would have passed without ever reaching
    // CARLOS's login surface.
    let landing = null;
    try {
      landing = new URL(String(location || ''), new URL(route.url, 'http://carlos.invalid'));
    } catch {
      landing = null;
    }
    // Same origin AND the login surface of THIS application. A relative
    // Location resolves against the route, so a route url without an origin
    // (as the unit tests use) resolves to the same synthetic base and stays
    // same-origin, which is the behaviour those cases describe.
    const sameOrigin = landing && landing.origin === new URL(route.url, 'http://carlos.invalid').origin;
    if (sameOrigin && isLoginSurface(landing.href, contextPath)) {
      return null;
    }
    return `${where} redirected a session-less request to ${printableRoute(location) || '(no Location header)'} `
      + 'rather than to the login surface';
  }
  if (status === 404) {
    // Not a finding about authentication: nothing was served either way. It IS
    // counted separately by the caller, because a run where everything 404s has
    // proved nothing and must not report success.
    return 'NOT_FOUND';
  }
  if (status >= 500) {
    return `${where} answered HTTP ${status} to a session-less request. It should have been refused before `
      + 'anything ran; reaching an exception means the request got past the authentication gate';
  }

  // A 200. The size of the problem depends on what came back.
  const leaksPatient = surname && surname.trim().length >= 3
    && body.toLowerCase().includes(surname.trim().toLowerCase());
  if (leaksPatient) {
    return `${where} answered HTTP 200 to a session-less request AND the response contains the patient's `
      + 'surname. This is patient data served to an unauthenticated caller.';
  }
  return `${where} answered HTTP 200 to a session-less request (${body.length} bytes). LoginFilter should `
    + 'have redirected it to /logoutPage.';
}

async function main() {
  const config = readConfig();
  const searchTerm = process.env.ANON_SEARCH || 'FAKE-';
  const preferredDemographicNo = process.env.ANON_DEMOGRAPHIC_NO || '2';
  // 0 means UNLIMITED, as it does everywhere else in this suite. Reading it as a
  // literal cap made slice(0, 0) probe nothing at all and pass, because an empty
  // failures list is an empty failures list.
  //
  // AND UNLIMITED IS THE DEFAULT. It used to be 60, so an ordinary run probed a
  // PREFIX of the catalogue and still reported success -- for a check whose
  // whole claim is "no clinician-reachable route serves a session-less
  // request". The cap was reported in the message and in RESULT_JSON, which is
  // better than silence, but a partial security sweep should be something a
  // person asks for, not something they have to notice they got.
  const limit = Number(process.env.ANON_ROUTE_LIMIT || '0');
  assert(Number.isFinite(limit) && limit >= 0, 'ANON_ROUTE_LIMIT must be a non-negative number');
  const timeout = Number(process.env.ANON_TIMEOUT_MS || '20000');

  const recorder = createRecorder();
  const browser = await launchBrowser(config);
  try {
    const authed = await newContext(browser, config);
    const schedulePage = await login(authed, config, recorder);
    const { routes, surname } = await catalogueReachable(authed, schedulePage, recorder, {
      searchTerm, preferredDemographicNo, timeout, baseUrl: config.baseUrl,
    });
    assert(routes.length >= 20,
      `Only ${routes.length} route(s) were catalogued from the Administration panel and the Master Record; `
      + 'the catalogue step is probably broken rather than the application having that few pages');
    assert(surname && surname.trim().length >= 3,
      'Could not read the patient surname from the Master Record, so a response leaking it could not be '
      + 'recognised. That needle is the difference between "reachable" and "served patient data".');

    // A SEPARATE context: no cookies, no session, nothing carried over. Sharing
    // the authenticated one would test nothing at all.
    const anonymous = await browser.newContext({ ignoreHTTPSErrors: config.ignoreHTTPSErrors === true });
    const probed = [];
    const notFound = [];
    const failures = [];
    try {
      // The cap applies to the catalogue only; the pinned routes always run.
      const catalogued = limit > 0 ? routes.slice(0, limit) : routes;
      const selected = withPinnedRoutes(catalogued, config.baseUrl);
      for (const route of selected) {
        let response;
        try {
          response = await anonymous.request.get(route.url, { timeout, maxRedirects: 0 });
        } catch (error) {
          // The MESSAGE is sanitised too, not only the route. Playwright
          // composes this text, and an APIRequestContext failure can render the
          // address it was handed -- which here is an address catalogued from an
          // authenticated session, carrying demographic_no by construction.
          failures.push(`${printableRoute(route.url)}: the request itself failed -- `
            + `${withoutQueryStrings(String(error.message).split('\n')[0])}`);
          continue;
        }
        const status = response.status();
        const body = status === 200 ? await response.text().catch(() => '') : '';
        const verdict = verdictFor(route, status, response.headers().location, body, surname,
          contextPathOf(config.baseUrl));
        if (verdict === 'NOT_FOUND' && route.pinned) {
          failures.push(`${printableRoute(route.url)} is pinned for issue #3682 but answered 404; it was renamed or `
            + 'removed, so update PINNED_ROUTES rather than let the pin prove nothing');
        } else if (verdict === 'NOT_FOUND') {
          notFound.push(printableRoute(route.url));
        } else if (verdict) {
          failures.push(verdict);
        } else {
          probed.push(printableRoute(route.url));
        }
      }
    } finally {
      await anonymous.close().catch(() => {});
    }

    // The cataloguing half logs in and opens two real surfaces through strict
    // wiring. Without this, a pageerror while cataloguing is recorded and thrown
    // away, and the route list it produced is trusted anyway.
    assertStrictPage(recorder, ['login', 'administration', 'patient-search', 'master-record']);

    assert(failures.length === 0,
      `${failures.length} of ${probed.length + failures.length} route(s) a clinician reaches are not refused to a `
      + `session-less caller:\n    - ${failures.join('\n    - ')}`);

    // THE VACUOUS CASE. A route that 404s anonymously proves nothing about
    // authentication, so if most of them do, the URLs this check built are wrong
    // and "everything was refused" is a result about the check, not the
    // application. That is the failure this whole suite keeps having to fix:
    // a guard that runs, finds nothing, and passes.
    const attempted = probed.length + notFound.length;
    assert(probed.length * 2 > attempted,
      `${notFound.length} of ${attempted} probed route(s) answered 404 to a session-less request, so most of this `
      + 'run proved nothing about authentication. The URLs were built from the catalogued links, so they are '
      + `probably wrong rather than the routes being gone: ${notFound.slice(0, 5).join(', ')}`);

    // Say plainly when the run was partial. Reporting "60 refused" while 140 were
    // catalogued reads as full coverage of the surface, and it is not.
    const capped = limit > 0 && routes.length > limit;
    console.log(`  ${probed.length} route(s), including the ${PINNED_ROUTES.length} pinned ones, refused a session-less request`
      + `${notFound.length ? `, ${notFound.length} answered 404 and proved nothing` : ''}`
      + `${capped ? ` -- PARTIAL: ${routes.length} routes were catalogued and ANON_ROUTE_LIMIT=${limit} probed only the first ${limit}. Set ANON_ROUTE_LIMIT=0 to probe them all.` : ''}`);
    return {
      probed: probed.length, notFound: notFound.length, catalogued: routes.length, partial: capped,
    };
  } finally {
    await browser.close().catch(() => {});
  }
}

if (require.main === module) {
  runCheck({ name: 'anonymous-access-refused', run: main });
}

module.exports = {
  LOGIN_SURFACE_ACTIONS, NOT_PROTECTED, PINNED_ROUTES, REFUSED_STATUSES, contextPathOf, isLoginSurface, main,
  notProtectedReason, printableRoute, resolveRoute, verdictFor, withPinnedRoutes,
};
