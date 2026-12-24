/** Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const {EventEmitter}=require('node:events');
const source = fs.readFileSync(path.join(__dirname, 'prescription-signature-playwright-checks.js'), 'utf8');

for (const launchFails of [false, true]) {
  test(`signature check owns signal handling and releases it when ${launchFails ? 'launch' : 'context setup'} fails`, async () => {
    const events = [];
    let options;
    const signalProcess=Object.assign(new EventEmitter(),{env:{PRESCRIPTION_SCRIPT_ID:'45'},exitCode:0});
    await vm.runInNewContext(source, {
      URL,
      process: signalProcess,
      console: { error() {}, log() {}, warn() {} },
      require(name) {
        if (name === './lib/legacy-check') return {runLegacyCheck:(id,operation,options)=>require('./lib/legacy-check').runLegacyCheck(id,operation,{...options,processRef:signalProcess})};
    if (name === './lib/authenticated-probe') return require('./lib/authenticated-probe');
        if (name === 'playwright') return { chromium: { async launch(value) {
          events.push('launch');
          options = value;
          if (launchFails) throw new Error('simulated launch failure');
          return {
            async newContext() { throw new Error('simulated context failure'); },
            async close() { events.push('close'); },
          };
        } } };
        if (name === './lib/playwright-harness') return { shouldIgnoreHttpsErrors: () => true,
          validateBaseUrl: raw => require('./lib/playwright-harness').validateBaseUrl(raw, {}),
        };
        if (name === './graceful-signal-cancellation') return { createGracefulSignalCancellation() {
          events.push('register');
          return { throwIfCancelled() { events.push('check'); }, dispose() { events.push('dispose'); } };
        } };
        if (name === './local-fixture-cleanup') return {};
        if (name === './lib/demo-timestamp-restore') return {};
        if (name === './browser-error-class') return require(name);
        throw new Error('unexpected dependency');
      },
    });
    assert.equal(options.handleSIGINT, false);
    assert.equal(options.handleSIGTERM, false);
    assert.equal(events[0], 'register');
    assert.equal(events[1], 'launch');
    assert.equal(events.at(-1), 'dispose');
    assert.equal(events.includes('close'), !launchFails);
  });
}

const reprintHelper = source.slice(source.indexOf('async function postReprintSession('),
  source.indexOf('async function checkEmptyPrescriptionPrint('));
for (const status of [200, 409]) {
  test(`signature reprint setup binds its configured patient and preserves CSRF for HTTP ${status}`, async () => {
    const requests = [];
    const context = {
      prescriptionScriptId: '45', prescriptionDemographicNo: '42', URLSearchParams,
      document: { querySelector() { return { value: 'fixture-csrf-token' }; } },
      window: { location: { pathname: '/carlos/rx/choosePatient', search: '?demographicNo=99' } },
      async fetch(url, options) { requests.push({ url, options }); return { status }; },
    };
    vm.runInNewContext(reprintHelper, context);
    const page = { async evaluate(body, parameters) { return body(parameters); } };
    if (status === 200) await context.postReprintSession(page);
    else await assert.rejects(context.postReprintSession(page), /HTTP 409/);
    assert.equal(requests.length, 1);
    const { url, options } = requests[0];
    assert.equal(url, '/carlos/rx/rePrescribe2?method=reprint2');
    assert.equal(options.method, 'POST');
    assert.equal(options.credentials, 'same-origin');
    assert.equal(options.body.get('scriptNo'), '45');
    assert.equal(options.body.get('demographicNo'), '42');
    assert.equal(options.body.get('CSRF-TOKEN'), 'fixture-csrf-token');
    assert.equal(options.headers['CSRF-TOKEN'], 'fixture-csrf-token');
  });
}

test('the demo prescription audit write-back is attempted on its own, so a failed signature delete cannot skip it', () => {
  const finallyBlock = source.slice(source.indexOf('  } finally {\n    if (associationCleared || uploadedSignatureId) {'),
    source.indexOf('    await page.close();\n  }\n}\n\n(async () => {'));
  assert.ok(finallyBlock.includes('deleteOwnedPrescriptionSignature(') && finallyBlock.includes('demoAudit.restore('));
  // The part of the cleanup that can throw on the signature delete, up to its catch.
  const deleteTry = finallyBlock.slice(finallyBlock.indexOf('try {'), finallyBlock.indexOf('} catch (error) {'));
  assert.ok(deleteTry.includes('deleteOwnedPrescriptionSignature('));
  assert.ok(!deleteTry.includes('demoAudit.restore('), 'the write-back may not share a try with the delete');
  assert.match(finallyBlock, /if \(auditBefore\) \{\n\s+try \{\n\s+demoAudit\.restore\(auditSql, auditBefore\);/,
    'the write-back has a try of its own');
  assert.match(finallyBlock, /prescription-signature:audit-restore/, 'its failure is reported as a finding that fails the run');
});

test('signature preview request retains the configured patient and rejects a refused view before waiting for a frame',async()=>{
  const start=source.indexOf('async function openPrescriptionView('),body=source.slice(start,source.indexOf('\n}',start)+2);
  for(const status of [200,409]){
    let requested,previewCalls=0;
    const context={URLSearchParams,prescriptionScriptId:'45',prescriptionDemographicNo:'42',prescriptionPharmacyId:'',visited:[],
      choosePrescriptionPatient:async()=>{},postReprintSession:async()=>{},gotoApp:async(page,url)=>{requested=new URL(url,'https://127.0.0.1');return{status:()=>status};},
      assertNoErrorPage:async()=>{},waitForPreviewOrExplain:async()=>{previewCalls++;},previewFrame:async()=>{}};
    vm.runInNewContext(body,context);const page={waitForLoadState:async()=>{}};
    if(status===200)await context.openPrescriptionView(page,'preview');else await assert.rejects(context.openPrescriptionView(page,'preview'),/HTTP 409/);
    assert.equal(requested.searchParams.get('demographicNo'),'42');assert.equal(requested.searchParams.get('scriptId'),'45');assert.equal(previewCalls,status===200?1:0);
  }
});
