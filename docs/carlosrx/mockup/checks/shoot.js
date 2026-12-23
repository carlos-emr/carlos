// node shoot.js <w>x<h> <scene,scene|all> [dsf] [outdir] : one picture for each scene. Reports overflow, cut-off words, small targets, missing icons, bad words, double ids, script errors.
// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: AGPL-3.0-or-later
const { chromium } = require('playwright'); const fs = require('fs');
const PAGE = 'file://' + require('path').resolve(__dirname, '../rx-mockup.html');
const [size, which = 'all', dsf = '1', dir = 'target/rx-mockup'] = process.argv.slice(2); const [w, h] = size.split('x').map(Number); fs.mkdirSync(dir, { recursive: true });
(async () => {
  const b = await chromium.launch(); const all = await (async () => { const p = await b.newPage(); await p.goto(PAGE + '?bare=1'); const a = await p.evaluate(() => window.__rx.SCENES.map(s => s[0])); await p.close(); return a; })();
  const list = which === 'all' ? all : which.split(','), errs = [], out = {}; let i = 0, bad = 0;
  const work = async () => {
    const c = await b.newContext({ viewport: { width: w, height: h }, deviceScaleFactor: Number(dsf) }); const p = await c.newPage(); let now = ''; p.on('pageerror', e => errs.push(now + ': ' + e.message)); p.on('console', m => m.type() === 'error' && errs.push(now + ': ' + m.text())); await p.goto(PAGE + '?bare=1');
    while (i < list.length) {
      const s = list[i++]; now = s; try { await p.evaluate(x => { window.__rx.go(x); }, s); } catch (e) { errs.push(s + ': ' + e.message.split('\n')[0]); out[s] = s + ' FAILED'; continue; } await p.waitForTimeout(80);
      const m = await p.evaluate(() => { const r = document.querySelector('.rx'), g = r.querySelector('.pgs'), W = r.clientWidth, vis = e => e.offsetParent && getComputedStyle(e).visibility !== 'hidden';
        const over = [...r.querySelectorAll('*')].filter(e => vis(e) && !e.closest('.sr') && !e.closest('.scrollx[tabindex]') && e.getBoundingClientRect().right > W + 1).slice(0, 4).map(e => e.tagName + '.' + e.className + ':' + (e.innerText || '').slice(0, 24));
        const clip = [...r.querySelectorAll('button,.badge,h1,h2,h3,label,.form-control,.form-select')].filter(e => vis(e) && !e.closest('.sr') && !e.closest('.rowmenu') && e.scrollWidth > e.clientWidth + 1 && getComputedStyle(e).overflow !== 'visible').slice(0, 4).map(e => (e.innerText || e.value || '').slice(0, 40));
        const small = [...r.querySelectorAll('button,input,select,textarea,a')].filter(e => vis(e) && !e.closest('.sr')).map(e => { const l = e.matches('input[type=checkbox],input[type=radio]') && e.closest('label') || e; const q = l.getBoundingClientRect(); return [Math.round(q.width), Math.round(q.height), (e.innerText || e.getAttribute('aria-label') || e.type || '').slice(0, 22)]; }).filter(q => q[0] < 24 || q[1] < 24);
        const noicon = [...r.querySelectorAll('.fa-solid')].filter(e => vis(e) && !/^"./.test(getComputedStyle(e, '::before').content)).map(e => e.className); const words = (r.innerText.match(/undefined|\bNaN\b|\[object|\bnull\b/g) || []);
        const ids = [...r.querySelectorAll('[id]')].map(e => e.id), dbl = ids.filter((x, k) => ids.indexOf(x) !== k); const raw = [...r.querySelectorAll('input,select,textarea')].filter(e => !e.className).length;
        return { sw: g.scrollWidth, W: g.clientWidth, sh: g.scrollHeight, over, clip, small: small.length, ex: small.slice(0, 5), noicon, words, dbl, raw }; });
      await p.screenshot({ path: `${dir}/${s}-${w}x${h}.png` }); const x = [m.sw > m.W ? 'WIDER' : '', m.over.length ? 'OVER ' + m.over.join(' | ') : '', m.clip.length ? 'CUT ' + m.clip.join(' | ') : '', m.small ? 'SMALL ' + m.small + ' ' + JSON.stringify(m.ex) : '', m.noicon.length ? 'NO ICON ' + m.noicon : '', m.words.length ? 'WORDS ' + m.words : '', m.dbl.length ? 'DOUBLE ID ' + m.dbl : '', m.raw ? 'UNSTYLED ' + m.raw : ''].filter(Boolean); if (x.length) bad++;
      out[s] = s.padEnd(11) + ' ' + m.sw + 'x' + m.sh + ' ' + (x.join('  ') || 'ok');
    } await c.close();
  };
  await Promise.all([1, 2, 3].map(work)); list.forEach(s => console.log(out[s])); console.log('scenes', list.length, 'with remarks', bad, 'script errors', errs.length, [...new Set(errs)].slice(0, 8)); await b.close();
})();
