#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
// Issue #3966: run the shipping quick-pick functions and styles in Chromium.
// A real wheel event must chain from an exhausted nested scroller to the page.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { launchBrowser } = require('./lib/playwright-harness');
const web = path.resolve(__dirname, '../src/main/webapp');
const styles = [
  'css/encounterStyles.css', 'css/receptionistapptstyle.css', 'css/searchDrug3.css',
  'css/allergies.css', 'rx/styles.css', 'appointment/appointmentstyle.css',
  'WEB-INF/jsp/appointment/editappointment.jsp', 'WEB-INF/jsp/documentManager/documentReport.jsp',
  'WEB-INF/jsp/eform/efmformslistadd.jsp', 'WEB-INF/jsp/eform/efmpatientformlist.jsp',
  'WEB-INF/jsp/eform/efmpatientformlistdeleted.jsp',
  'WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf',
  'WEB-INF/jsp/rx/Preview2.jsp', 'WEB-INF/jsp/scratch/index.jsp', 'WEB-INF/jsp/scratch/version.jsp',
];

const hostPages = {
  'WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf':
    'WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheet.jsp',
};

/** Collect inline and linked overscroll stylesheets for a CSS, JSP, or JSPF entry. */
function readScrollStyles(file) {
  const source = fs.readFileSync(path.join(web, file), 'utf8');
  if (file.endsWith('.css')) return source;
  const sources = [source];
  if (Object.hasOwn(hostPages, file)) {
    const host = hostPages[file];
    const hostSource = fs.readFileSync(path.join(web, host), 'utf8');
    assert.ok(hostSource.includes(path.basename(file)), `${host} no longer includes ${file}`);
    sources.push(hostSource);
  }
  const inlineCss = sources.flatMap(text =>
    [...text.matchAll(/<style\b[^>]*>([\s\S]*?)<\/style>/gi)].map(match => match[1]));
  const linkedCss = sources.flatMap(text =>
    [...text.matchAll(/<carlos:stylesheet\b[^>]*\bhref=(["'])\/([^"']+)\1/gi)]
      .map(match => fs.readFileSync(path.join(web, match[2]), 'utf8')));
  return [...inlineCss, ...linkedCss].filter(style => style.includes('overscroll-behavior')).join('\n');
}

/** Exercise the production eChart flex layout and its actual scroll parent. */
async function checkEchartScrollParent(page) {
  await page.goto('http://127.0.0.1/fixture');
  await page.setContent('<!doctype html><html><body class="encounter-layout">' +
    '<div id="header">Synthetic eChart</div><div id="navigation-layout">' +
    '<div id="leftNavBar"><div id="nestedList"><div id="nestedContent">Nested sidebar list</div></div>' +
    '<div id="sidebarSpacer"></div></div>' +
    '<div id="content"><div id="notCPP"><div id="encMainDivWrapper">Notes</div></div></div>' +
    '<div id="rightNavBar"></div></div></body></html>');
  await page.addStyleTag({ content: fs.readFileSync(path.join(web, 'css/encounterStyles.css'), 'utf8') });
  await page.addStyleTag({ content: '#nestedList { height: 120px; overflow: auto; }' +
    '#nestedContent { height: 800px; } #sidebarSpacer { height: 1600px; }' });
  const parent = page.locator('#navigation-layout');
  assert.ok(await parent.evaluate(el => el.scrollHeight > el.clientHeight + 240),
    'The production eChart parent must have scrollable sidebar content');
  assert.equal(await page.locator('#encMainDivWrapper').evaluate(el => getComputedStyle(el).overscrollBehaviorY),
    'contain', 'Notes keep their intentional containment inside the eChart layout');
  const nested = page.locator('#nestedList');
  await nested.evaluate(el => { el.scrollTop = el.scrollHeight; });
  assert.ok(await nested.evaluate(el => el.scrollTop > 0 && el.scrollTop + el.clientHeight >= el.scrollHeight),
    'The nested sidebar must be exhausted before the wheel event');
  await nested.hover();
  await page.mouse.wheel(0, 240);
  await page.waitForFunction(() => document.getElementById('navigation-layout').scrollTop > 0, null, { timeout: 3000 });
  assert.equal(await page.evaluate(() => window.scrollY), 0,
    'The eChart scrolls its navigation container while the document stays fixed');
}

/** Run scroll-chaining and quick-pick regressions against shipping CSS and JS. */
async function main() {
  const browser = await launchBrowser({ headless: true,
    chromePath: process.env.CHROME_PATH || process.env.CHROMIUM_PATH || '' });
  try {
    const page = await browser.newPage({ viewport: { width: 900, height: 600 } });
    const errors = [];
    page.on('pageerror', error => errors.push(error.message));
    // Use a routed loopback origin so an accidental href="#" navigation is observable.
    await page.route('http://127.0.0.1/fixture', route => route.fulfill({
      contentType: 'text/html', body: '<!doctype html><html><body></body></html>',
    }));
    for (const file of styles) {
      await page.goto('http://127.0.0.1/fixture');
      const css = readScrollStyles(file);
      assert.ok(css.includes('overscroll-behavior'), `Missing shipping scroll styles: ${file}`);
      await page.addStyleTag({ content: css });
      await page.addStyleTag({ content: `html, body { height: auto !important; overflow: visible !important; }
        body { display: block !important; margin: 0 !important; }
        #scrollFixture { height: 160px; width: 300px; overflow: auto; margin: 20px; }
        #scrollContent { height: 800px; } #pageSpacer { height: 2000px; }` });
      await page.locator('body').evaluate(body => {
        const scroller = document.createElement('div');
        scroller.id = 'scrollFixture';
        const content = document.createElement('div');
        content.id = 'scrollContent';
        content.textContent = 'Nested list';
        scroller.append(content);
        const spacer = document.createElement('div');
        spacer.id = 'pageSpacer';
        body.append(scroller, spacer);
      });
      assert.equal(await page.locator('html').evaluate(el => getComputedStyle(el).overscrollBehaviorY), 'none', file);
      assert.equal(await page.locator('#scrollFixture').evaluate(el => getComputedStyle(el).overscrollBehaviorY), 'auto', file);
      await page.locator('#scrollFixture').evaluate(el => { el.scrollTop = el.scrollHeight; });
      await page.locator('#scrollFixture').hover();
      await page.mouse.wheel(0, 240);
      await page.waitForFunction(() => window.scrollY > 0, null, { timeout: 3000 });
      if (file === 'css/encounterStyles.css') {
        await page.locator('#scrollFixture').evaluate(el => { el.id = 'encMainDivWrapper'; });
        assert.equal(await page.locator('#encMainDivWrapper').evaluate(el => getComputedStyle(el).overscrollBehaviorY),
          'contain', 'The eChart notes container keeps its intentional scroll containment');
      }
    }
    await checkEchartScrollParent(page);
    await page.goto('http://127.0.0.1/fixture');
    await page.setContent('<div data-start="tickler.edit">' +
      '<form name="serviceform"><input name="xml_appointment_date"></form>' +
      '<div style="height:800px"></div><div id="quickPickDateOptions"></div><div style="height:1000px"></div>' +
      '</div>');
    const ticklerJsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/tickler/ticklerEdit.jsp'), 'utf8');
    assert.ok(ticklerJsp.includes('data-start="tickler.edit"'), 'Missing tickler.edit start hook');
    assert.ok(ticklerJsp.includes('<carlos:script src="/js/tickler/ticklerEdit.js"'), 'Missing ticklerEdit.js link');
    await page.clock.install({ time: new Date('2026-06-15T12:00:00Z') });
    for (const script of ['share/javascript/tickler-calendar.js', 'js/carlosPage.js', 'js/tickler/ticklerEdit.js']) {
      await page.addScriptTag({ path: path.join(web, script) });
    }
    assert.equal(await page.locator('#quickPickDateOptions a').count(), 40);
    for (const [label, expected] of [['1d', '2026-06-16'], ['10w', '2026-08-24'],
      ['2m', '2026-08-15'], ['3y', '2029-06-15']]) {
      await page.evaluate(() => window.scrollTo(0, 600));
      const before = await page.evaluate(() => ({ url: location.href, scroll: window.scrollY }));
      await page.getByRole('link', { name: label, exact: true }).click();
      // Flush the click's native default action before comparing scroll and URL.
      await page.evaluate(() => new Promise(resolve => requestAnimationFrame(resolve)));
      assert.equal(await page.locator('[name="xml_appointment_date"]').inputValue(), expected, label);
      assert.deepEqual(await page.evaluate(() => ({ url: location.href, scroll: window.scrollY })), before, label);
    }
    assert.deepEqual(errors, []);
    console.log(`PASS: ${styles.length} shipping scroll surfaces, eChart scroll parent and four tickler quick-pick ranges in Chromium`);
  } finally {
    await browser.close();
  }
}
if (require.main === module) main().catch(error => { console.error(error); process.exitCode = 1; });
module.exports = { main };
