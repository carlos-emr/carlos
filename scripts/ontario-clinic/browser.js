// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: AGPL-3.0-or-later
// Run only against the local Ontario training profile. Read through CARLOS.
'use strict';
const assert = require('node:assert/strict');
const h = require('../lib/playwright-harness');
const { releaseChartLocks, closeBrowserWithChartCleanup } = require('../lib/chart-lock-cleanup');

async function main() {
  const config = h.readConfig();
  assert(['localhost', '127.0.0.1'].includes(new URL(config.baseUrl).hostname));
  const browser = await h.launchBrowser(config);
  try {
    const context = await h.newContext(browser, config);
    await h.login(context, config, h.createRecorder());
    const page = await context.newPage();
    page.on('response', r => {
      if (r.status() === 404 && r.url().includes('displayImage.do')) {
        const asset = new URL(r.url()).searchParams.get('imagefile');
        console.warn('Missing eForm asset', asset);
      }
    });
    for (const n of [1, 2, 3, 5, 17, 21, 23, 3000]) {
      const patient = 'FAKE-Patient' + String(n).padStart(4, '0');
      await h.gotoApp(page, config.baseUrl,
        '/encounter/IncomingEncounter?demographicNo=' + n + '&providerNo=999998&curProviderNo=');
      await page.getByText(patient, { exact: false }).first().waitFor();
      await page.locator('div[id^="nc"]').filter({ hasText: '[FAKE |' }).first().waitFor();
      if ([1, 2, 5, 3000].includes(n)) {
        const title = n === 2 ? 'Birth discharge summary' : 'Transferred chart summary';
        const link = page.locator('a[onclick*="ViewShowDocument"]').filter({hasText: title}).first();
        const [doc] = await Promise.all([page.waitForEvent('popup'), link.click()]);
        await doc.waitForFunction(() => Array.from(document.images).some(img =>
          img.src.startsWith('blob:') && img.naturalHeight > 600));
        assert((await doc.innerText('body')).includes(patient));
        await doc.close();
      }
      if (n === 1) {
        await page.getByText('Father has high cholesterol.', {exact: false}).first().waitFor();
        const [lab] = await Promise.all([
          page.waitForEvent('popup'), page.locator('a[onclick*="ViewLabDisplay"]').filter({hasText: 'LDL'}).first().click(),
        ]);
        await lab.waitForLoadState('load');
        await lab.getByText('END OF REPORT', {exact: false}).first().waitFor();
        const report = await lab.innerText('body');
        for (const marker of [patient, '2.6', 'mmol/L', 'FAKE-ON-1-2026-06-05']) assert(report.includes(marker), marker);
        await lab.close();
      }
      await releaseChartLocks(context, config.baseUrl, [page]);
      if ([1, 2, 5, 17, 21].includes(n)) {
        await h.gotoApp(page, config.baseUrl, '/encounter/ViewRequest?de=' + n + '&requestId=' + n);
        const attached = page.locator('#attachedEFormsTable #entry_eFormNo' + n);
        const expected = [1, 5, 21].includes(n) ? 'Rich Text Letter' : 'FAKE focused specialist referral';
        assert((await attached.innerText()).includes(expected));
        await h.gotoApp(page, config.baseUrl, '/eform/efmshowform_data?fdid=' + n);
        if ([1, 5, 21].includes(n)) {
          const editor = page.frameLocator('#edit').locator('body');
          await editor.getByText(patient, {exact: false}).first().waitFor();
          const text = await editor.innerText();
          assert(text.includes('FAKE-Consult') && text.includes('Allergies:'));
          assert(text.includes('Medications:') && text.includes('Do not transmit.'));
          assert(!text.includes('<p>'));
        } else {
          assert((await page.inputValue('[name=patient]')).startsWith(patient));
          assert((await page.inputValue('[name=consultant]')).startsWith('FAKE-'));
          assert((await page.inputValue('[name=sender]')).startsWith('FAKE-'));
          assert((await page.inputValue('textarea[name=reason]')).length > 30);
        }
      }
      await h.gotoApp(page, config.baseUrl, '/prevention/ViewPreventionIndex?demographic_no=' + n);
      const list = await page.innerText('body');
      assert(list.includes(patient) && /Date: 20\d\d-/.test(list));
      if (n === 2) assert.equal(list.match(/Date: 2026-/g).length, 7);
      console.log('Verified chart', n);
    }
  } finally {
    await closeBrowserWithChartCleanup(browser, config.baseUrl);
  }
}

main().catch(error => { console.error(error); process.exitCode = 1; });
