// node full.js <width> <scene> <out.png> : the whole page, however long
// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: AGPL-3.0-or-later
const { chromium } = require('playwright'); const [w, s, out] = process.argv.slice(2);
const PAGE = 'file://' + require('path').resolve(__dirname, '../rx-mockup.html');
(async () => { const b = await chromium.launch(), p = await (await b.newContext({ viewport: { width: +w, height: 900 } })).newPage(); await p.goto(PAGE + '?bare=1&full=1&s=' + s); const h = await p.evaluate(() => { const g = document.querySelector('.pgs'); return Math.ceil(g.scrollHeight + 60); }); await p.setViewportSize({ width: +w, height: Math.min(h, 9000) }); await p.waitForTimeout(150); await p.screenshot({ path: out }); console.log(h); await b.close(); })();
