/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';
/*
 * The notices that CARLOS lays over an open eForm, in a real browser.
 *
 * Each of them is a fixed box, and a browser prints a fixed box on every page, over the letterhead or
 * a line of the form. The pages below load the styles and scripts that the two eForm renderers name
 * in their JSP, so a notice without a print rule on one of them is found here. Nothing is installed:
 * the assets come from the working tree, and the form is a FAKE one.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');

const ROOT = path.join(__dirname, '..');
const WEB = path.join(ROOT, 'src/main/webapp');
const JSP_DIR = path.join(WEB, 'WEB-INF/jsp/eform');
const ORIGIN = 'http://carlos.test';
const FAILED_SCRIPT = '#carlos-eform-timer-compat-error';

/** The toolbar as a browser set to French receives it: only the text of the close button matters here. */
const TOOLBAR = fs.readFileSync(path.join(JSP_DIR, 'eformFloatingToolbar/eform_floating_toolbar.jspf'), 'utf8')
  .replace(/<%--[\s\S]*?--%>/g, '')
  .replace(/<%[\s\S]*?%>/g, '')
  .replace(/<fmt:[^>]*\/>/g, '')
  .replace('${carlos:forHtmlAttribute(closeNotice)}', 'Fermer')
  .replace(/\$\{[^}]*\}/g, '');

/** The stand-in that CARLOS deploys for a lab decision-support script the clinic does not have. */
const LAB_STAND_IN = (() => {
  const java = fs.readFileSync(
    path.join(ROOT, 'src/main/java/io/github/carlos_emr/carlos/eform/EFormAssetDeployer.java'), 'utf8');
  const text = /String compatibilityScript = """\n([\s\S]*?)\n\s*""";/.exec(java);
  assert.ok(text, 'the lab decision-support stand-in was not found');
  return text[1].replaceAll('\\\\', '\\');
})();

const RENDERER_ASSEMBLER = path.join(ROOT, 'src/main/java/io/github/carlos_emr/carlos/eform/web/EFormRenderedPageAssembler.java');
const RENDERER_METHODS = {
  efmshowform_data: 'buildStoredFormHtml',
  efmformadd_data: 'buildNewFormHtml',
};

function rendererPage(renderer, head) {
  // nosemgrep: javascript.lang.security.audit.path-traversal.path-join-resolve-traversal.path-join-resolve-traversal -- renderer is one of two constants
  const jsp = fs.readFileSync(path.join(JSP_DIR, `${renderer}.jsp`), 'utf8');
  const method = RENDERER_METHODS[renderer];
  assert.match(jsp, new RegExp(`EFormRenderedPageAssembler\\([\\s\\S]*?\\)\\s*\\.${method}\\(request\\)`),
    `${renderer}.jsp no longer delegates to EFormRenderedPageAssembler.${method}(request)`);
  const assembler = fs.readFileSync(RENDERER_ASSEMBLER, 'utf8');
  const methodStart = assembler.indexOf(`public String ${method}(HttpServletRequest request)`);
  assert.ok(methodStart >= 0, `${method} not found in EFormRenderedPageAssembler.java`);
  const methodEnd = assembler.indexOf('\n    }\n', methodStart);
  assert.match(assembler.slice(methodStart, methodEnd), /attachSharedAssets\(/,
    `${method} no longer calls attachSharedAssets`);
  const sharedStart = assembler.indexOf('private void attachSharedAssets(');
  assert.ok(sharedStart >= 0, 'attachSharedAssets not found in EFormRenderedPageAssembler.java');
  const sharedEnd = assembler.indexOf('\n    }\n', sharedStart);
  const source = `${jsp}\n${assembler.slice(sharedStart, sharedEnd)}`;
  const tags = { addCSS: '', addHeadJavascript: '', addBodyJavascript: '' };
  for (const [, call, href] of source.matchAll(
    /\.(addHeadJavascript|addCSS|addBodyJavascript)\(\s*(?:request\.getContextPath\(\)|contextPath)\s*\+\s*"([^"]+)"/g)) {
    const tag = call === 'addCSS' ? `<link rel="stylesheet" href="${href}">` : `<script src="${href}"></script>`;
    // EForm.addHeadElement prepends head scripts and stylesheets ("First is last").
    tags[call] = call === 'addBodyJavascript' ? `${tags[call]}${tag}` : `${tag}${tags[call]}`;
  }
  assert.match(tags.addHeadJavascript, /eform-runtime-compat\.js/);
  return `<!DOCTYPE html><html><head><title>FAKE eForm</title>${tags.addCSS}${tags.addHeadJavascript}${head}</head>
    <body><form action="/eform/addEForm" method="POST"><p>FAKE Clinic letterhead</p>
      <input name="subject" value="FAKE subject">
      <input type="hidden" id="context" value=""><input type="hidden" id="fid" value="1">
      <input type="hidden" id="demographicNo" value="1">
      <input type="hidden" id="isDownloadEForm" value="true"><input type="hidden" id="advisoryIssues" value="2">
      <input type="hidden" id="eFormPDF" value=""><input type="hidden" id="eFormPDFName" value=""></form>
      ${tags.addBodyJavascript}</body></html>`;
}

async function openForm(browser, renderer, { head = '', toolbarReady = Promise.resolve() } = {}) {
  const page = await browser.newPage();
  page.setDefaultTimeout(10_000);
  await page.route('**/*', async (route) => {
    const { pathname } = new URL(route.request().url());
    if (pathname === `/eform/${renderer}`) {
      return route.fulfill({ contentType: 'text/html', body: rendererPage(renderer, head) });
    }
    if (pathname === '/eform/eformFloatingToolbar/eform_floating_toolbar') {
      await toolbarReady;
      return route.fulfill({ contentType: 'text/html', body: TOOLBAR });
    }
    // nosemgrep: javascript.lang.security.audit.path-traversal.path-join-resolve-traversal.path-join-resolve-traversal -- the page above names the paths
    const file = path.join(WEB, pathname);
    return fs.existsSync(file) && fs.statSync(file).isFile()
      ? route.fulfill({ path: file })
      : route.fulfill({ status: 404, body: '' });
  });
  await page.goto(`${ORIGIN}/eform/${renderer}`);
  return page;
}

const failOneTimer = (page) => page.evaluate(() => new Promise((resolve) => {
  window.addEventListener('carlos:eform-timer-compat-error', resolve, { once: true });
  window.setTimeout('functionThatTheFormLacks()', 0);
}));

for (const renderer of ['efmshowform_data', 'efmformadd_data']) {
  test(`${renderer} prints none of the notices that lie over the form`, async (t) => {
    const browser = await launchTestChromium();
    t.after(() => browser.close());
    const page = await openForm(browser, renderer);
    await failOneTimer(page);
    await page.addScriptTag({ content: LAB_STAND_IN });
    await page.evaluate(() => {
      window.decisionSupport();
      window.showWarningAlert('FAKE warning', undefined);
    });

    const notices = [FAILED_SCRIPT, '#carlos-render-advisory', '#carlos-lab-ds-unavailable', '#submit-warning-alert'];
    const shown = async () => {
      const visible = [];
      for (const notice of notices) if (await page.locator(notice).isVisible()) visible.push(notice);
      return visible;
    };
    assert.deepEqual(await shown(), notices, 'every notice is on the screen');
    await page.emulateMedia({ media: 'print' });
    assert.deepEqual(await shown(), [], 'no notice is on the paper');
    assert.equal(await page.getByText('FAKE Clinic letterhead').isVisible(), true);
  });
}

test('the notice that a form script failed can be closed and then stays closed', async (t) => {
  const browser = await launchTestChromium();
  t.after(() => browser.close());
  const page = await openForm(browser, 'efmshowform_data');
  await failOneTimer(page);
  await failOneTimer(page);
  const notice = page.locator(FAILED_SCRIPT);
  assert.equal(await notice.count(), 1);
  assert.match(await notice.innerText(), /could not run a legacy timer/);
  assert.equal(await notice.getByRole('button').count(), 1, 'the notice has a button to close it');

  // The button must stay in the window of a narrow popup, where the text needs several lines.
  await page.setViewportSize({ width: 420, height: 600 });
  const box = await notice.getByRole('button').boundingBox();
  assert.ok(box.x >= 0 && box.x + box.width <= 420, `the button ends at ${box.x + box.width} of 420`);

  await notice.getByRole('button').click();
  assert.equal(await notice.count(), 0);

  // A timer that repeats fails again and again, and a save asks for the notice once more.
  await failOneTimer(page);
  await page.evaluate(() => {
    document.addEventListener('submit', (event) => event.preventDefault());
    document.forms[0].requestSubmit();
    window.__carlosEformTimerCompat.warnBeforeSubmission();
  });
  assert.equal(await notice.count(), 0, 'a closed notice does not come back over the form');
});

test('the close button is in the language of the toolbar, whichever of the two comes first', async (t) => {
  const browser = await launchTestChromium();
  t.after(() => browser.close());

  let sendToolbar;
  const early = await openForm(browser, 'efmformadd_data', {
    head: '<script>setTimeout("functionThatTheFormLacks()", 0)</script>',
    toolbarReady: new Promise((resolve) => { sendToolbar = resolve; }),
  });
  const button = early.locator(FAILED_SCRIPT).getByRole('button');
  await early.locator(FAILED_SCRIPT).waitFor();
  assert.equal(await button.count(), 1, 'the notice has a button to close it');
  assert.equal(await button.innerText(), 'Close', 'without the toolbar the text is English');
  sendToolbar();
  await early.locator('#toolbarWrapper').waitFor();
  assert.equal(await button.innerText(), 'Fermer');

  const late = await openForm(browser, 'efmshowform_data');
  await late.locator('#toolbarWrapper').waitFor();
  await failOneTimer(late);
  assert.equal(await late.locator(FAILED_SCRIPT).getByRole('button').innerText(), 'Fermer');
});
