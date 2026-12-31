#!/usr/bin/env node
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * Browser regression check for static-asset paths on the legacy `form/*.jsp` pages.
 *
 * These pages emit `<base href="<context root>/">`, so a bare relative reference like
 * `src="formScripts.js"` resolves against the CONTEXT ROOT, not against `/form/` where
 * the file actually lives. Every such reference 404s, and for the script the browser
 * additionally refuses to execute the returned error page ("MIME type ('text/html') is
 * not executable"), so whatever formScripts.js provides silently never loads (#3727).
 *
 * The check drives each form in a real browser and fails on any request for a form
 * asset that does not come back 200 — which is what regressed, and what a re-introduced
 * bare relative path would do again. Asserting on the served markup alone would not
 * catch it, because the markup is only wrong relative to the <base> the browser applies.
 *
 * Defaults are for the local devcontainer:
 *   npm run test:form-asset-paths-playwright
 *
 * Optional environment:
 *   BASE_URL=http://127.0.0.1:8080/carlos
 *   CHROME_PATH=/path/to/chrome-or-chromium
 *   TEST_USER=carlosdoc TEST_PASSWORD=carlos2026 TEST_PIN=2026
 *   FORM_DEMOGRAPHIC_NO=1
 *   FORM_PROVIDER_NO=999998
 *   ALLOW_NON_LOCAL_BASE_URL=true only when intentionally targeting a non-local test app
 */


const legacyHarness=require('./lib/legacy-check');
const {
  assert,
  assertNotErrorPage,
  buildFailureDetails,
  createRecorder,
  gotoApp,
  launchBrowser,
  login,
  newContext,
  readConfig,
  wirePage,
} = require('./lib/playwright-harness');

const config = readConfig();
const demographicNo = process.env.FORM_DEMOGRAPHIC_NO || '1';
const providerNo = process.env.FORM_PROVIDER_NO || '999998';

// Forms that carry the assets this check is about. formcaregiver is the page reported in
// #3727; the others carry the same pattern, which is why the fix swept every form/*.jsp
// rather than only the reported one. formannualfemaleprint is here because its images were
// assembled inside a JSP declaration. Since #7661 the pictures come with the package of the form, and no
// form page builds a reference in a declaration any more; formmmse and formannualfemaleprint have their
// style sheets below /form/ left.
//
// This list is a sample and cannot prove the sweep was complete. scripts/form-asset-paths.test.js
// resolves every reference in every form JSP statically for that.
const FORMS = [
  { name: 'formcaregiver', path: '/form/formcaregiver' },
  { name: 'formmmse', path: '/form/formmmse' },
  { name: 'formSF36', path: '/form/formSF36' },
  { name: 'formannualfemaleprint', path: '/form/formannualfemaleprint' },
];

// A form asset is anything served out of the form module. A request for one of these that
// does not return 200 is the #3727 failure: the bare relative path resolved against the page's
// <base> (the context root), or it was rewritten somewhere that does not exist, or the
// extension is missing from the file types web.xml gives to the default servlet, so the page servlet
// answers 404 before the container can serve the packaged file. Only same-origin URLs are considered,
// so CDN stylesheets the forms have nothing to do with are never policed here.
const FORM_ASSET = /\/(formScripts\.js|form\/graphics\/|graphics\/|form\/[A-Za-z0-9_-]+\.css)/;

const failures = [];

function formPath(form) {
  const query = new URLSearchParams({
    demographic_no: demographicNo,
    formId: '0',
    provNo: providerNo,
    parentAjaxId: 'forms',
  });
  return `${form.path}?${query.toString()}`;
}

function watchAssets(page, formName) {
  page.on('response', (response) => {
    const url = response.url();
    if (url.startsWith(config.baseUrl) && FORM_ASSET.test(url) && response.status() !== 200) {
      failures.push(`${formName}: ${response.status()} ${url}`);
    }
  });
  page.on('console', (message) => {
    const text = message.text();
    if (/Refused to execute script|MIME type/i.test(text)) {
      failures.push(`${formName}: console refusal — ${text}`);
    }
  });
}

legacyHarness.runLegacyCheck('form-asset-paths',async({cancellation})=>{
  const recorder = createRecorder();
  const browser = await launchBrowser(config);
  try {
    // newContext applies isLocalTlsTarget, so certificate errors are waived only for a
    // loopback or RFC1918 target. An unconditional ignoreHTTPSErrors here would post
    // TEST_PASSWORD to a remote host with an invalid certificate under
    // ALLOW_NON_LOCAL_BASE_URL=true (issue #3598).
    const context = await newContext(browser, config);
    cancellation?.throwIfCancelled();
    const landingPage = await login(context, config, recorder);
    cancellation?.throwIfCancelled();
    await landingPage.close();
    cancellation?.throwIfCancelled();

    let assetsSeen = 0;

    for (const form of FORMS) {
      const page = await context.newPage();
    cancellation?.throwIfCancelled();
      wirePage(page, form.name, recorder);
      watchAssets(page, form.name);

      const response = await gotoApp(page, config.baseUrl, formPath(form), 'networkidle');
    cancellation?.throwIfCancelled();
      if (!response || response.status() !== 200) {
        failures.push(`${form.name}: page returned ${response ? response.status() : 'no response'}`);
        await page.close();
    cancellation?.throwIfCancelled();
        continue;
      }
      // A login or error page answers 200 too; the per-form asset count below is what
      // actually proves the form rendered, and this names the cause when it did not.
      await assertNotErrorPage(page, form.name);
    cancellation?.throwIfCancelled();

      // Every asset reference the page emits must be absolute from the context root and point
      // into /form/. A bare relative value here is the defect, regardless of whether this
      // particular run happened to request it.
      const bareRefs = await page.evaluate(() => {
        const bad = [];
        for (const el of document.querySelectorAll('script[src], img[src], link[href]')) {
          const raw = el.getAttribute('src') || el.getAttribute('href') || '';
          if (/^(formScripts\.js|graphics\/|[A-Za-z0-9_-]+\.css)/.test(raw)) {
            bad.push(raw);
          }
        }
        return bad;
      });
    cancellation?.throwIfCancelled();
      for (const raw of bareRefs) {
        failures.push(`${form.name}: bare relative asset reference "${raw}" resolves against <base>, not /form/`);
      }

      // The pictures of a form come only with its package now (#7661), so a form can have a style sheet as its only asset.
      const resolved = await page.evaluate(() => Array.from(
        document.querySelectorAll('script[src], img[src], link[href]'),
        (el) => el.src || el.href,
      ).filter((src) => /\/form\/(formScripts\.js|graphics\/|[A-Za-z0-9_-]+\.css)/.test(src)));
    cancellation?.throwIfCancelled();
      // Per form, not in aggregate. One form that renders contributes dozens of assets, so a
      // total would stay comfortably nonzero while another route quietly served a 200 login
      // or error page and contributed none -- and that route's assets would go unchecked.
      if (resolved.length === 0) {
        failures.push(`${form.name}: rendered no /form/ assets at all, so nothing about its `
          + 'asset paths was exercised; the route may have served a login or error page with status 200');
      }
      assetsSeen += resolved.length;

      await page.close();
    cancellation?.throwIfCancelled();
    }

    assert(assetsSeen > 0, 'No form assets were found on any page; the check would pass vacuously');
    await context.close();
    cancellation?.throwIfCancelled();

    if (failures.length > 0) {
      console.error('FAIL form asset path Playwright check');
      for (const failure of failures) {
        console.error(`  - ${failure}`);
      }
      process.exitCode = 1;
    } else {
      console.log(`PASS form asset paths resolve under /form/ (${assetsSeen} assets across ${FORMS.length} forms)`);
    }
  } catch (error) {
    console.error('FAIL form asset path Playwright check');
    console.error(error.stack || error.message);
    console.error(JSON.stringify(buildFailureDetails(recorder), null, 2));
    process.exitCode = 1;
  } finally {
    await browser.close();
  }
});
