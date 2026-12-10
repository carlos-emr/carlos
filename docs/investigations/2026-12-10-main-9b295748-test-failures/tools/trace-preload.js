// Diagnostic tracer: logs page lifecycle, navigations, dialogs, downloads and POST/non-2xx responses (paths only).
const pw = require('playwright');
const t0 = Date.now();
const log = (...a) => process.stderr.write(`[trace +${((Date.now()-t0)/1000).toFixed(1)}s] ${a.join(' ')}\n`);
const short = u => { try { const x = new URL(u); const m = x.searchParams.get('method') || x.searchParams.get('parameterValue'); return x.pathname + (m ? `?method=${m}` : ''); } catch { return String(u).slice(0, 80); } };
let n = 0; const ids = new WeakMap(); const id = p => { if (!ids.has(p)) ids.set(p, 'P' + (++n)); return ids.get(p); };
let patched = false;
function patchLocator(p) { if (patched || !process.env.TRACE_INPUTVALUE) return; patched = true;
  const proto = Object.getPrototypeOf(p.locator('body')); const orig = proto.inputValue;
  proto.inputValue = async function (...a) { const v = await orig.apply(this, a); if (/caseNote|textarea/.test(String(this._selector || this)))
    log('INPUTVALUE', String(this._selector || '').slice(0, 80), JSON.stringify(String(v).slice(0, 400))); return v; }; }
let fpatched = false;
function patchFrame(p) { if (fpatched || !(process.env.TRACE_SENDFAX||process.env.TRACE_AUTOSAVE)) return; fpatched = true;
  const proto = Object.getPrototypeOf(p.mainFrame()); const orig = proto.evaluate;
  proto.evaluate = async function (fn, ...a) { if (process.env.TRACE_AUTOSAVE && /=>\s*autoSave\(\)/.test(String(fn))) {
      const st = await orig.call(this, () => { const f = document.forms.caseManagementEntryForm; const nid = f && f.noteId ? f.noteId.value : null;
        return { op: typeof autoSaveOperation !== 'undefined' ? !!autoSaveOperation : 'undef', lost: typeof lostNoteLock !== 'undefined' ? lostNoteLock : 'undef', nid,
          settlingFn: typeof noteLockIsSettling, settling: typeof noteLockIsSettling === 'function' ? noteLockIsSettling(nid) : 'n/a',
          late: typeof noteLockReleaseLate === 'function' ? noteLockReleaseLate(nid) : 'n/a',
          lateRec: typeof noteLockLateReleases !== 'undefined' ? JSON.stringify(noteLockLateReleases, (k, v) => typeof v === 'function' ? 'fn' : v).slice(0, 300) : 'undef' }; }).catch(e => String(e).slice(0, 120));
      log('AUTOSAVE-BEFORE', short(this.url()), JSON.stringify(st)); }
    if (String(fn).includes('sendFax')) {
      const flags = await orig.call(this, () => ({ faxSubmissionPending: typeof faxSubmissionPending !== 'undefined' && faxSubmissionPending, faxQueued: typeof faxQueued !== 'undefined' && faxQueued,
        faxSubmissionUncertain: typeof faxSubmissionUncertain !== 'undefined' && faxSubmissionUncertain, faxPreviewReloading: typeof faxPreviewReloading !== 'undefined' && faxPreviewReloading,
        sigPending: typeof signatureAssociationPending !== 'undefined' && signatureAssociationPending, sigFailed: typeof signatureAssociationFailed !== 'undefined' && signatureAssociationFailed,
        faxSel: !!document.getElementById('faxNumber'), opts: document.getElementById('faxNumber') ? document.getElementById('faxNumber').options.length : -1,
        previewHasFinalFax: (() => { try { return !!(frames['preview'] && frames['preview'].document && frames['preview'].document.getElementById('finalFax')); } catch (e) { return 'ERR ' + e.message; } })(),
        warningHidden: document.getElementById('rxPreviewLoading') ? document.getElementById('rxPreviewLoading').hidden : 'missing' })).catch(e => String(e));
      log('SENDFAX-BEFORE', JSON.stringify(flags)); const r = await orig.call(this, fn, ...a); log('SENDFAX-RESULT', JSON.stringify(r)); return r; }
    return orig.call(this, fn, ...a); }; }
function wirePage(p) { patchLocator(p); patchFrame(p);
  log(id(p), 'OPEN', short(p.url()));
  p.on('load', async () => { try { const u = new URL(p.url()); if (!u.pathname.endsWith('/providercontrol')) return;
    const shown = await p.evaluate(() => (document.getElementById('scheduleCurrentDate')||{}).value).catch(() => 'ERR');
    const links = await p.evaluate(() => document.querySelectorAll('a[onclick*="updateApptStatus"]').length).catch(() => -1);
    log(id(p), 'SCHED', 'q=' + ['year','month','day','weekView','view','displaymode'].map(k => k + ':' + u.searchParams.get(k)).join(','), 'shown=' + shown, 'statusLinks=' + links); } catch {} });
  p.on('domcontentloaded', async () => { if (!/ManageDocument/.test(p.url())) return; const t = await p.evaluate(() => ({len: document.body ? document.body.innerText.length : -1, html: document.documentElement.outerHTML.length, frames: document.querySelectorAll('iframe,embed,object').length, ct: document.contentType})).catch(e => String(e).slice(0,80)); log(id(p), 'DOC', JSON.stringify(t)); });
  p.on('close', () => log(id(p), 'CLOSE', short(p.url())));
  p.on('framenavigated', f => { if (f === p.mainFrame()) log(id(p), 'NAV', short(f.url())); });
  p.on('dialog', d => log(id(p), 'DIALOG', d.type(), JSON.stringify(d.message().slice(0, 100))));
  p.on('download', d => log(id(p), 'DOWNLOAD', d.suggestedFilename()));
  p.on('console', m => { if (m.type() === 'error') log(id(p), 'CONSOLE', m.text().slice(0, 140)); });
  p.on('pageerror', e => log(id(p), 'PAGEERROR', String(e.message).slice(0, 140)));
  p.on('response', r => { const q = r.request(); if (q.method() !== 'GET' || r.status() >= 300 || q.isNavigationRequest() || /ManageDocument/.test(r.url()))
    log(id(p), 'RESP', q.method(), r.status(), short(r.url()), (r.headers()['content-type']||'').split(';')[0], r.headers()['content-disposition'] ? 'disp=' + r.headers()['content-disposition'].split(';')[0] : ''); });
  p.on('requestfailed', q => log(id(p), 'REQFAIL', q.method(), short(q.url()), q.failure() && q.failure().errorText));
}
function wireContext(c) { c.on('page', wirePage); for (const p of c.pages()) wirePage(p); return c; }
for (const bt of [pw.chromium]) {
  const launch = bt.launch.bind(bt);
  bt.launch = async (...a) => { const b = await launch(...a); const nc = b.newContext.bind(b);
    b.newContext = async (...x) => wireContext(await nc(...x)); const np = b.newPage.bind(b);
    b.newPage = async (...x) => { const p = await np(...x); wireContext(p.context()); return p; }; return b; };
}
