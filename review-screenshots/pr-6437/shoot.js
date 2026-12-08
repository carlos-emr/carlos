const { chromium } = require('playwright');
(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1400, height: 900 }, deviceScaleFactor: 2 });
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  await page.goto('http://127.0.0.1:8765/');
  for (const f of page.frames().slice(1)) {
    if (f.url().includes('encounter')) continue;
    await f.waitForFunction(() => window.__done === true, null, { timeout: 10000 });
  }
  await page.waitForTimeout(300);
  for (const f of page.frames().slice(1)) {
    const res = await f.evaluate(() => Array.from(document.querySelectorAll('#results tr')).map(r => r.className + ' | ' + r.innerText.replace(/\s+/g, ' ')));
    console.log('==', new URL(f.url()).search, '\n' + res.join('\n'));
  }
  await page.screenshot({ path: process.argv[2], fullPage: true });
  console.log('pageerrors(main frame):', errors);
  await browser.close();
})();
