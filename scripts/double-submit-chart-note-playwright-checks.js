#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * Double-submit check: E-Chart progress note Sign & Save and Save (HIGH severity if it duplicates).
 *
 * User path: Schedule > Search > Master Record > E-Chart > type into the note > Sign & Save
 * (#signSaveImg) or Save (#saveImg). For each rapid activation (dblclick(), two back-to-back clicks,
 * slow-response re-click) the check types ONE note with its own marker text and asserts the owned
 * patient has EXACTLY ONE logical note (distinct casemgmt_note.uuid) carrying that marker and, for Sign
 * & Save, that it is signed. (A textarea swallows Enter as a newline, so there is no double-Enter mode.)
 *
 * Fixtures: the owned FAKE- patient; every casemgmt_note row for that patient carrying the run marker
 * (plus issue links, ext rows, drafts, locks) is deleted and asserted gone. Wave-6 pattern sweep
 * "double-submit".
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { MODES, rapid, settledCount, watchPosts, verdicts, armSlowServer, sleep } = require('./lib/double-submit-helpers');

const {failureMark,consumeExpectedFailure}=require('./lib/concurrency-support');

const NOTE = 'textarea[name="caseNote_note"]';

function assertSavedNoteText(entered, storedHex, reopened, signatureName = null) {
  let expected = entered;
  if (signatureName !== null) {
    h.assert(signatureName.length > 0, 'The signing provider has no display signature');
    // The packaged English ECHART_SIGN_LINE includes a final line feed.
    const stored = Buffer.from(storedHex, 'hex').toString('utf8');
    const stamp = stored.slice(entered.length);
    const date = /^\n\[Signed on ((?:0[1-9]|[12]\d|3[01])-(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)-\d{4} (?:[01]?\d|2[0-3]):[0-5]\d) by /.exec(stamp);
    h.assert(date, 'The stored rapid-save note has no native signing timestamp');
    expected += `\n[Signed on ${date[1]} by ${signatureName}]\n`;
  }
  h.assert(storedHex === Buffer.from(expected, 'utf8').toString('hex').toUpperCase(),
    'The stored rapid-save note differs from the entered text');
  h.assert(reopened === expected, 'The reopened note differs from the stored note');
}


function chartEntryMatcher(baseUrl) {
  const endpoint = new URL(h.appUrl(baseUrl, '/CaseManagementEntry'));
  return url => url.origin === endpoint.origin && url.pathname === endpoint.pathname;
}

function submittedSaveChecks(request, patient, text) {
  const body = new URLSearchParams(request.postData() || '');
  // Native HTML forms serialize textarea line endings as CRLF. The editor uses LF.
  const note = (body.get('caseNote_note') || '').replace(/\r\n/g, '\n');
  return {
    method: request.method() === 'POST' && ['save', 'saveAndExit'].includes(body.get('method')),
    patient: body.get('demographicNo') === String(patient),
    note: note.includes(text),
  };
}

async function consumeOwnedConflict(s,mark,responses,text,count) {
  const conflicts=responses.filter(response=>response.status()===409);
  if(!conflicts.length)return false;
  h.assert(conflicts.length===1&&count===1,'A rapid save has unexplained conflicts or duplicate durable notes');
  const response = conflicts[0];
  const request = response.request();
  const matchesEntry = chartEntryMatcher(s.config.baseUrl);
  const checks = {
    route: matchesEntry(new URL(response.url())),
    ...submittedSaveChecks(request, s.patient, text),
    application: Object.hasOwn(response.headers(), h.APPLICATION_HEADER),
    response: !h.isWafPage(response.status(), await response.text()),
  };
  const unmatched = Object.keys(checks).filter(check => !checks[check]);
  h.assert(unmatched.length === 0, 'The conflict did not match the owned native note submission (' + unmatched.join(', ') + ')');
  consumeExpectedFailure(s.recorder,mark,{status:409,path:/\/CaseManagementEntry$/});
  return true;
}
async function workflow(s) {
  const { sql, patient, marker, provider } = s;
  const signatureHex = sql.value(`SELECT HEX(CASE WHEN TRIM(COALESCE(e.signature, '')) = ''
    THEN CONCAT(p.first_name, ' ', p.last_name) ELSE e.signature END)
    FROM provider p LEFT JOIN providerExt e ON e.provider_no = p.provider_no
    WHERE p.provider_no = ${h.sqlString(provider)}`);
  h.assert(/^(?:[0-9A-F]{2})+$/.test(signatureHex), 'The test provider has no configured name or signature');
  const signatureName = Buffer.from(signatureHex, 'hex').toString('utf8');
  const likeAll = h.sqlString(`%${marker}-%`);
  const noteIds = () => sql.rows(`SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient} AND note LIKE ${likeAll}`).map(([id]) => id);
  const wipe = () => {
    const ids = noteIds();
    for (const id of ids) h.assert(/^[1-9]\d*$/.test(id), 'Owned note id is invalid');
    if (ids.length) {
      const list = ids.join(',');
      sql.execute(`DELETE FROM casemgmt_issue_notes WHERE note_id IN (${list})`);
      sql.execute(`DELETE FROM casemgmt_note_ext WHERE note_id IN (${list})`);
      sql.execute(`DELETE FROM casemgmt_note_link WHERE note_id IN (${list})`);
      sql.execute(`DELETE FROM casemgmt_note WHERE note_id IN (${list}) AND demographic_no=${patient}`);
    }
    sql.execute(`DELETE FROM eChart WHERE demographicNo=${patient};DELETE FROM casemgmt_tmpsave WHERE demographic_no=${patient}`);
    sql.execute(`DELETE FROM casemgmt_note_lock WHERE demographic_no=${patient}`);
  };
  s.cleanup(() => {
    wipe();
    h.assert(noteIds().length === 0&&sql.value(`SELECT COUNT(*) FROM eChart WHERE demographicNo=${patient}`)==='0', 'Owned chart notes or legacy chart rows were not removed');
  });

  const v = verdicts('chart-note');
  const modes = MODES.filter((mode) => mode.key !== 'doubleEnter');
  const chartEntry = chartEntryMatcher(s.config.baseUrl);
  const isOwnedSave = (request, text) => chartEntry(new URL(request.url()))
    && Object.values(submittedSaveChecks(request, patient, text)).every(Boolean);

  for (const [verb, button, route] of [
    ['Sign & Save', '#signSaveImg', /\/CaseManagementEntry$/],
    ['Save', '#saveImg', /\/CaseManagementEntry$/],
  ]) {
    for (const mode of modes) {
      await s.step(`${verb} via ${mode.label} writes one note`, async () => {
        wipe();
        const chart = await s.chart();
        const note = chart.locator(NOTE).first();
        await note.waitFor({ state: 'visible', timeout: 30000 });
        await note.click();
        const lookup = `${marker}-${verb === 'Save' ? 'S' : 'G'}${mode.tag} double submit`;
        const text = lookup + (mode.key === 'slowResubmit'
          ? '\n' + 'Synthetic follow-up findings. '.repeat(30) + '\nFinal plan <review> & café'
          : '\nExam <record> & café\nPlan reviewed');
        await note.fill(text);
        const posts = watchPosts(chart.context(), route),mark=failureMark(s.recorder),responses=[];
        const observed=response=>{if(response.request().method()==='POST'&&new URL(response.url()).pathname.endsWith('/CaseManagementEntry')&&response.request().frame()===chart.mainFrame())responses.push(response);};
        chart.on('response',observed);
        const disarm = mode.key === 'slowResubmit' ? await armSlowServer(s.context, chartEntry) : null;
        try {
        const {savingMessage,lockLost,saveError}=await chart.evaluate(()=>({savingMessage:window.noteSavingMessage,lockLost:window.noteLockLostError,saveError:window.savingNoteError}));
        h.assert(typeof savingMessage==='string'&&savingMessage.length>0,'Native saving-state message is unavailable');
        const dialogs=await h.withExpectedDialogs(chart,()=>rapid(mode.key,chart.locator(button).first()));
        if (disarm) {
          h.assert(!responses.some(response => isOwnedSave(response.request(), text)),
            'The owned note save had already answered when the second click finished');
        }
        const like = h.sqlString(`%${lookup}%`);
        const count = await settledCount(sql,
          `SELECT COUNT(DISTINCT uuid) FROM casemgmt_note WHERE demographic_no=${patient} AND note LIKE ${like}`, { min: 1, quietMs: 3500 });
        if (disarm) {
          const held = await disarm();
          h.assert([...held].some(request => isOwnedSave(request, text)),
            'The slow-response check did not hold an owned note save');
        }
        posts.stop();
        const rows = sql.value(`SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient} AND note LIKE ${like}`);
        const signed = sql.value(`SELECT COUNT(*) FROM casemgmt_note WHERE demographic_no=${patient} AND note LIKE ${like} AND signed=1`);
        console.log(`    (${posts.seen.length} CaseManagementEntry POST(s); ${rows} row(s); ${signed} signed)`);
        v.record(`${verb} ${mode.label}`, count, { exactly: 1 });
        // Sign & Save must leave its one logical note signed (distinct UUIDs, so revisions of one note are not duplicates).
        if (verb === 'Sign & Save') {
          const signedNotes = Number(sql.value(`SELECT COUNT(DISTINCT uuid) FROM casemgmt_note WHERE demographic_no=${patient} AND note LIKE ${like} AND signed=1`));
          v.record(`${verb} ${mode.label} (signed notes)`, signedNotes, { exactly: 1 });
        }
        const conflict=await consumeOwnedConflict(s,mark,responses,text,count);
        h.assert(dialogs.length<=1&&dialogs.every(dialog=>dialog.type==='alert'&&(dialog.text===savingMessage||(conflict&&[lockLost,saveError+' 409'].filter(value=>typeof value==='string'&&value.length>0).includes(dialog.text)))),'Rapid activation raised an unrelated dialog');
        if (!chart.isClosed()) {
          if (verb === 'Save') await chart.waitForFunction(() => !window.noteSwitchSavePending);
          await chart.waitForLoadState('networkidle');
          await chart.close();
        }
        const reopened=await s.chart(),id=sql.value(`SELECT note_id FROM casemgmt_note WHERE demographic_no=${patient} AND note LIKE ${like} ORDER BY note_id DESC LIMIT 1`);
        h.assert(/^[1-9]\d*$/.test(id),'Saved rapid note has no identity');
        const card=reopened.locator(`#encMainDiv #n${id}`);await card.waitFor({state:'visible'});
        const editor=card.locator(NOTE);
        if(!(await editor.isVisible())){
          const [edit]=await Promise.all([reopened.waitForResponse(response=>response.request().method()==='POST'&&new URL(response.url()).pathname.endsWith('/CaseManagementEntry')&&new URLSearchParams(response.request().postData()||'').get('method')==='edit'),card.locator('a[id^="edit"]').first().click()]);
          h.assert(edit.status()===200,'Native Edit refused the saved rapid note');
        }
        await editor.waitFor({state: 'visible'});
        const [[storedHex, signedFlag, signer]] = sql.rows(`SELECT HEX(note), signed, COALESCE(signing_provider_no,'')
          FROM casemgmt_note WHERE note_id=${id} AND demographic_no=${patient}`);
        const shouldSign = verb === 'Sign & Save';
        h.assert(signedFlag === (shouldSign ? '1' : '0'), 'The reopened revision has the wrong signed flag');
        if (shouldSign) h.assert(signer === provider, 'The rapid-save note was signed by a different provider');
        assertSavedNoteText(text, storedHex, await editor.inputValue(), shouldSign ? signatureName : null);
        if (!shouldSign && mode.key === 'slowResubmit') {
          const amendment = text + '\nFollow-up booked';
          await editor.fill(amendment);
          const resume = await armSlowServer(s.context, chartEntry);
          const isSave = r => isOwnedSave(r, amendment)
            && new URLSearchParams(r.postData() || '').get('method') === 'save';
          let held;
          try {
            const [request] = await Promise.all([
              reopened.waitForRequest(isSave),
              reopened.locator('#saveImg').click(),
            ]);
            const protectedDuringSave = await reopened.evaluate(() => {
              const leave = new Event('beforeunload', {cancelable: true});
              window.dispatchEvent(leave);
              return leave.defaultPrevented;
            });
            h.assert(protectedDuringSave, 'Closing the chart would abandon an unconfirmed amendment');
            const saved = await request.response();
            h.assert(saved && saved.ok() && await saved.finished() === null, 'The amendment save did not finish');
            await reopened.waitForFunction(() => !window.noteSwitchSavePending);
          } finally {
            held = await resume();
          }
          h.assert([...held].some(isSave), 'The slow-response check did not hold the amendment save');
          const revised = sql.rows(`SELECT HEX(note) FROM casemgmt_note
            WHERE demographic_no=${patient} AND uuid=(SELECT uuid FROM casemgmt_note WHERE note_id=${id})
            ORDER BY note_id DESC LIMIT 1`);
          h.assert(revised.length === 1 && Buffer.from(revised[0][0], 'hex').toString('utf8') === amendment,
            'Editing a reopened note did not preserve the complete original and amendment');
        }
        // Finish the native requests before test teardown closes this editor. Clearing
        // the timer and checking its in-flight request must happen in the same turn.
        await reopened.waitForFunction(() => {
          if (window.noteSwitchSavePending || window.autoSaveXhr || window.autoSaveOperation) return false;
          window.clearTimeout(window.autoSaveTimer);
          return true;
        });
        await reopened.waitForLoadState('networkidle');
        await reopened.close();await sleep(500);
        }finally{chart.off('response',observed);posts.stop();if(disarm)await disarm();}
      });
    }
  }
  wipe();
  v.finish();
}

module.exports = { workflow,consumeOwnedConflict, assertSavedNoteText, chartEntryMatcher };
if (require.main === module) runWorkflow('double-submit-chart-note', workflow, {
  openPatient: true, contextOptions: { locale: 'en-US' },
});
