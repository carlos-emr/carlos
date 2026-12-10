const pw = require('playwright'); const cp = require('child_process'); const fs = require('fs');
const out = process.env.BPMH_CAPTURE_OUT || 'bpmh-capture.json';
const origNew = pw.chromium.launch; 
pw.chromium.launch = async function (...a) { const b = await origNew.apply(this, a); const oc = b.newContext.bind(b);
  b.newContext = async (...x) => { const c = await oc(...x);
    c.on('response', async r => { const q = r.request(); if (q.method() !== 'POST' || !/\/formBPMH$/.test(new URL(r.url()).pathname)) return;
      const body = new URLSearchParams(q.postData() || ''); const loc = r.headers().location || ''; const id = (loc.match(/formId=(\d+)/) || [])[1];
      let stored = null; if (id) { try { stored = cp.execFileSync('mysql', ['-h', '127.0.0.1', '-u', process.env.MYSQL_USER, '-p' + process.env.MYSQL_PASSWORD, 'carlos', '-N', '-e', 'select hex(note) from formBPMH where id=' + id], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']}).trim(); } catch (e) { stored = 'ERR'; } }
      fs.writeFileSync(out, JSON.stringify({ sentHex: Buffer.from(body.get('form.note') || '', 'utf8').toString('hex'), storedHex: stored ? stored.toLowerCase() : null, keys: [...new Set(body.keys())] }));
    }); return c; }; return b; };
