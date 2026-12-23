// node words.js <out.txt> : the visible words and control names of every scene, to compare texts with the mockup
// SPDX-FileCopyrightText: 2026 CARLOS Contributors
// SPDX-License-Identifier: AGPL-3.0-or-later
const { chromium } = require('playwright'); const fs=require('fs');
const PAGE = 'file://' + require('path').resolve(__dirname, '../rx-mockup.html');
(async()=>{ const b=await chromium.launch(); const p=await (await b.newContext({viewport:{width:1366,height:900}})).newPage(); await p.goto(PAGE+'?bare=1&full=1&s=open'); await p.waitForTimeout(400);
const ids=await p.evaluate(()=>__rx.SCENES.map(s=>[s[0],s[1],s[3]])); let out='';
for(const [id,t,n] of ids){ await p.evaluate(i=>__rx.go(i),id); await p.waitForTimeout(60); const w=await p.evaluate(()=>{const names=[...document.querySelectorAll('button,a,input,select,textarea,summary,[role=button],[role=switch]')].filter(e=>e.offsetParent&&!e.closest('.mk')).map(e=>{const l=e.labels&&e.labels[0]?e.labels[0].innerText:''; return (e.tagName.toLowerCase()+':'+(e.getAttribute('aria-label')||l||e.innerText||e.placeholder||e.title||'')).replace(/\s+/g,' ').trim().slice(0,110)}); return {text:(document.querySelector('.pgs')||document.body).innerText.replace(/\n{2,}/g,'\n'), names:[...new Set(names)]}}); out+=`\n\n######## scene ${id}: ${t}\n${n||''}\n--- words\n${w.text}\n--- controls\n${w.names.join(' | ')}`; }
fs.writeFileSync(process.argv[2],out); console.log(ids.length,'scenes',Math.round(out.length/1024),'KB'); await b.close(); })();
