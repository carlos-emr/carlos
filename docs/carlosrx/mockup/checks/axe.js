// AXE=<path of axe.min.js> node axe.js <w>x<h> [scene,scene|all] : accessibility rules on every scene of the mockup. PART=0/3 takes a third of the scenes.
// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: AGPL-3.0-or-later
const { chromium } = require('playwright'); const fs = require('fs');
const PAGE = 'file://' + require('path').resolve(__dirname, '../rx-mockup.html');
const [size = '1366x768', which = 'all'] = process.argv.slice(2); const [w, h] = size.split('x').map(Number);
(async () => {
  const b = await chromium.launch(); const p = await (await b.newContext({ viewport: { width: w, height: h } })).newPage();
  await p.goto(PAGE + '?bare=1'); await p.addScriptTag({ path: process.env.AXE });
  const all = await p.evaluate(() => window.__rx.SCENES.map(s => s[0])); const [ci, cn] = (process.env.PART || '0/1').split('/').map(Number); const list = (which === 'all' ? all : which.split(',')).filter((x, i) => i % cn === ci); const seen = new Map(); let n = 0;
  for (const s of list) {
    await p.evaluate(x => { window.__rx.go(x); }, s); await p.waitForTimeout(80);
    const r = await p.evaluate(() => axe.run(document, { runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'] }, rules: { 'target-size': { enabled: true } } }));
    for (const v of r.violations) for (const x of v.nodes) { const k = v.id + ' | ' + x.target.join(' ') ; if (!seen.has(k)) { seen.set(k, [v.impact, s, x.html.slice(0, 130), (x.failureSummary || '').replace(/\s+/g, ' ').slice(0, 220)]); } n++; }
    const inc = r.incomplete.map(v => v.id + 'x' + v.nodes.length).join(' ');
    console.log(s.padEnd(10), 'rules passed', r.passes.length, 'violations', r.violations.map(v => v.id + 'x' + v.nodes.length).join(' ') || 'none', inc ? 'to look at: ' + inc : '');
  }
  for (const [k, v] of seen) console.log('-', k, '\n    ', v.join(' :: ')); console.log('total', n); await b.close();
})();
