#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Pages reached through a port-forward keep working relative links (2026.08.0-beta10 report).
 *
 * The packaged front door listens on 443 and forwards `X-Forwarded-Port: $server_port`. A clinic
 * that publishes it through a router port-forward (an external :8497 mapped to the host's :443)
 * therefore has Tomcat believing the origin is https://host:443 while the browser is on
 * https://host:8497. About 200 pages built <base href> from getScheme(), getServerName() and
 * getServerPort(), so they named the server's origin, not the browser's. The application and nginx
 * both enforce CSP `base-uri 'self'`, so the browser dropped that base and every relative link
 * resolved against the page's own directory: Administration > Customize Measurements > View
 * Mapping opened /carlos/encounter/oscarMeasurements/encounter/oscarMeasurements/
 * ViewViewMeasurementMap, a 404, and so did every other link on that page.
 *
 * This check puts an opaque TCP relay on an ephemeral loopback port in front of BASE_URL's front
 * door (IPv4 or IPv6 loopback). It neither terminates TLS nor touches a header, which is exactly
 * what a router port-forward does, so nginx still reports its own port to Tomcat. Through that
 * relay it:
 *   1. signs in;
 *   2. opens Administration > Customize Measurements in the admin frame and asserts the frame's
 *      document.baseURI is on the relay's origin;
 *   3. opens every link that page offers and asserts each popup answers 200 at
 *      <relay origin>/carlos/encounter/oscarMeasurements/<route>;
 *   4. opens a sample of formerly affected pages from other modules (measurements, Administration,
 *      provider preferences, reports, disease registry, workflow, immunization) and asserts each
 *      answers 200 with document.baseURI = <relay origin><context path>/;
 *   5. opens the two Administration pages that show an address to copy (the OAuth endpoints and the
 *      lab upload URL) and asserts each shows it on the relay's origin;
 * and, throughout, that no page logged a base-uri violation and that responses came from nginx.
 *
 * Front door only: through bare Tomcat the browser's Host header carries the relay's port, the
 * server and the browser agree, and the check would prove nothing, so it fails rather than
 * passing vacuously when no response carries `Server: nginx`. BASE_URL must be a loopback HTTPS
 * front door (the disposable validation install). Read-only: it GETs view pages and changes no
 * row, so it has no fixtures and nothing to clean up.
 *
 * The unit-level guard for the same rule is JspBaseHrefPolicyUnitTest (no page builds a URL from
 * the request's scheme, host or port).
 */
const net = require('node:net');
const h = require('./lib/playwright-harness');
const {clickOpensPopup, clickOpensPopupOrNavigates} = require('./lib/playwright-ui');
const {revealAuditLink} = require('./lib/playwright-link-audit');
const {LINKS} = require('./measurement-customization-routes-playwright-checks');

const NAME = 'forwarded-port-base-href';
const MEASUREMENT_ROUTE = '/encounter/oscarMeasurements/';

// Read-only view gates whose page carried the Host-derived base, need no request parameters and
// exist in every province. Measured against a packaged install: each answers 200 and renders.
// ViewNewMeasurementMap left the sample in #7156: its page dropped <base href> for context-path URLs.
const SAMPLE_PAGES = [
  'encounter/oscarMeasurements/ViewNewHistoryIndex',
  'admin/ViewJobTypes',
  'admin/ViewUpdateDrugref',
  'admin/ViewEformReportTool',
  'provider/ViewEditSignature',
  'report/ViewGenerateLetters',
  'oscarReport/oscarMeasurements/PatientsMetGuidelineCDMReport',
  'oscarResearch/oscarDxResearch/ViewDxResearchCustomization',
  'oscarWorkflow/WorkFlowList',
  'encounter/immunization/config/ViewCreateImmunizationSetInit',
];

const BASE_URI_VIOLATION = /base URI|base-uri/i;
// The harness's own loopback rule (validateBaseUrl), IPv6 included.
const LOOPBACK_HOSTS = new Set(['localhost', '127.0.0.1', '::1', '0:0:0:0:0:0:0:1']);

// Administration pages that show an address to copy into another system. They used to print Tomcat's
// idea of the origin, which behind a port-forward lacks the forwarded port; they now print the browser's.
const DISPLAYED_ADDRESSES = [
  {route: 'admin/ViewApiClients', selector: '[data-carlos-browser-origin]', path: '/ws/oauth/initiate'},
  {route: 'admin/ViewKeygenKeyManager', selector: '#labUploadUrl', path: '/lab/newLabUpload'},
];

/** A URL hostname as a socket wants it: WHATWG URLs keep IPv6 literals in brackets. */
function socketHost(url) {
  return url.hostname.replace(/^\[(.*)\]$/, '$1');
}

/**
 * An opaque byte relay on an ephemeral loopback port, standing in for a router port-forward.
 * It never decrypts or rewrites anything and connects only to the configured front door.
 */
function startPortForward(target) {
  const port = Number(target.port || 443);
  const host = socketHost(target);
  const sockets = new Set();
  const server = net.createServer(client => {
    const upstream = net.connect({host, port});
    for (const socket of [client, upstream]) {
      sockets.add(socket);
      socket.once('close', () => sockets.delete(socket));
    }
    client.on('error', () => upstream.destroy());
    upstream.on('error', () => client.destroy());
    client.pipe(upstream);
    upstream.pipe(client);
  });
  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, host, () => resolve({
      port: server.address().port,
      async close() {
        for (const socket of sockets) socket.destroy();
        await new Promise(done => server.close(done));
      },
    }));
  });
}

async function main() {
  let browser;
  let relay;
  const recorder = h.createRecorder();
  const result = await h.runCheck({
    name: NAME,
    async run({cancellation}) {
      const config = h.readConfig();
      const target = new URL(config.baseUrl);
      h.assert(target.protocol === 'https:' && LOOPBACK_HOSTS.has(socketHost(target)),
        `${NAME} needs a loopback HTTPS front door as BASE_URL (got ${target.origin})`);
      relay = await startPortForward(target);
      h.assert(String(relay.port) !== (target.port || '443'), 'The relay must listen on a port the front door does not');
      const contextPath = target.pathname.replace(/\/$/, '');
      const origin = `https://${target.hostname}:${relay.port}`;
      const expectedBase = `${origin}${contextPath}/`;
      // Every request below, the login included, goes through the forwarded port.
      config.baseUrl = new URL(`${origin}${target.pathname}`);

      browser = await h.launchBrowser(config);
      const context = await h.newContext(browser, config);
      context.setDefaultTimeout(20000);
      const baseViolations = [];
      const servers = new Set();
      context.on('page', page => {
        h.wireStrictPage(page, NAME, recorder);
        page.on('console', message => {
          if (BASE_URI_VIOLATION.test(message.text())) baseViolations.push(`${page.url()}: ${message.text()}`);
        });
      });
      context.on('response', response => {
        if (response.request().resourceType() === 'document' && response.url().startsWith(origin)) {
          servers.add(String(response.headers().server || ''));
        }
      });
      const assertNoBaseViolation = () => h.assert(baseViolations.length === 0,
        `The browser refused a <base href>: ${baseViolations.join(' | ')}`);

      const step = async (label, body) => {
        try {
          await cancellation.run(body);
          assertNoBaseViolation();
          h.assertStrictPage(recorder);
        } catch (error) {
          throw h.markFailedStep(error, label);
        }
        console.log(`  PASS ${NAME}: ${label}`);
      };

      let schedule;
      await step('signs in through the forwarded port', async () => {
        schedule = await h.login(context, config, recorder);
        h.assert(new URL(schedule.url()).origin === origin, `Login left the forwarded origin for ${new URL(schedule.url()).origin}`);
        h.assert([...servers].some(server => /nginx/i.test(server)),
          `No response through the relay came from nginx (Server: ${[...servers].join(', ') || 'none'}); `
          + 'this check proves nothing without the packaged front door');
      });

      let admin;
      let menu;
      await step('Customize Measurements keeps its base on the forwarded origin', async () => {
        ({page: admin} = await clickOpensPopupOrNavigates(schedule, schedule.locator('#admin-panel,#admin2').first(),
          {context, recorder, label: NAME, timeout: 20000}));
        const customize = admin.getByRole('link', {name: 'Customize Measurements', exact: true, includeHidden: true});
        await revealAuditLink(admin, customize, 20000);
        await customize.click();
        const iframe = admin.locator('#dynamic-content iframe').first();
        await iframe.waitFor();
        menu = await (await iframe.elementHandle()).contentFrame();
        h.assert(menu, 'Customize Measurements did not load in the administration frame');
        await menu.getByRole('link', {name: 'Add Measurement Group', exact: true}).waitFor();
        const baseUri = await menu.evaluate(() => document.baseURI);
        h.assert(baseUri === expectedBase, `Customize Measurements resolves links against ${baseUri}, not ${expectedBase}`);
      });

      for (const [link, route, form] of LINKS) {
        await step(`${link} opens ${route} on the forwarded origin`, async () => {
          const since = recorder.badResponses.length;
          // Every link targets one window name, so each popup is closed after use.
          const popup = await clickOpensPopup(admin, menu.getByRole('link', {name: link, exact: true}),
            {context, recorder, label: `${NAME}-${route}`, timeout: 20000});
          await popup.waitForLoadState('load');
          const refused = recorder.badResponses.slice(since).find(entry => entry.resourceType === 'document');
          h.assert(!refused, `${link} opened an HTTP ${refused && refused.status} page at `
            + `${refused && new URL(refused.url).pathname}`);
          const landed = new URL(popup.url());
          h.assert(landed.origin === origin && landed.pathname === `${contextPath}${MEASUREMENT_ROUTE}${route}`,
            `${link} landed on ${landed.origin}${landed.pathname}`);
          await h.assertNotErrorPage(popup, link);
          await popup.locator(form).first().waitFor({state: 'attached', timeout: 10000});
          await popup.close();
        });
      }

      for (const route of SAMPLE_PAGES) {
        await step(`${route} resolves relative URLs against the forwarded origin`, async () => {
          const page = await context.newPage();
          const response = await page.goto(`${origin}${contextPath}/${route}`, {waitUntil: 'load'});
          h.assert(response && response.status() === 200, `${route} answered ${response && response.status()}`);
          await h.assertNotErrorPage(page, route);
          const base = await page.evaluate(() => ({
            uri: document.baseURI,
            element: Boolean(document.querySelector('base[href]')),
          }));
          h.assert(base.element, `${route} no longer sets a <base href>; move it out of this sample`);
          h.assert(base.uri === expectedBase, `${route} resolves relative URLs against ${base.uri}, not ${expectedBase}`);
          await page.close();
        });
      }

      for (const {route, selector, path} of DISPLAYED_ADDRESSES) {
        await step(`${route} shows ${path} on the forwarded origin`, async () => {
          const page = await context.newPage();
          const response = await page.goto(`${origin}${contextPath}/${route}`, {waitUntil: 'load'});
          h.assert(response && response.status() === 200, `${route} answered ${response && response.status()}`);
          await h.assertNotErrorPage(page, route);
          const cell = page.locator(selector).first();
          h.assert(await cell.count() > 0, `${route} shows no address at ${selector}`);
          const shown = ((await cell.textContent()) || '').trim();
          h.assert(shown === `${origin}${contextPath}${path}`, `${route} shows ${shown}, not ${origin}${contextPath}${path}`);
          await page.close();
        });
      }
      assertNoBaseViolation();
      h.assertStrictPage(recorder);
    },
    async cleanup() {
      // The relay is closed even if the browser fails to: an open listener would keep a standalone run alive.
      try {
        if (browser) await browser.close();
      } finally {
        if (relay) await relay.close();
      }
    },
  });
  if (result.outcome === 'FAIL') console.error(JSON.stringify(h.buildFailureDetails(recorder), null, 2));
}

if (require.main === module) {
  main().catch(error => {
    console.error(error);
    process.exitCode = 1;
  });
}
module.exports = {startPortForward, socketHost, SAMPLE_PAGES, DISPLAYED_ADDRESSES};
