/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {captureRequest}=require('./lib/get-reject-probe');
const { noteAddress, noteOperation } = require('./lib/chart-note-addresses');
test('mutation capture excludes background lock/autosave calls and drains the actual save response',async()=>{
  let predicate,resolve,finished=false;
  const page={waitForRequest(filter){predicate=filter;return new Promise(done=>{resolve=done;});}};
  const request=operation=>({method:()=> 'POST',url:()=> 'https://localhost/carlos'+noteAddress(operation),postData:()=>new URLSearchParams({caseNote_note:'FAKE note'}).toString(),allHeaders:async()=>({'content-type':'application/x-www-form-urlencoded'}),frame:()=>({url:()=> 'https://localhost/carlos/encounter/IncomingEncounter'}),response:async()=>({status:()=>200,finished:async()=>{finished=true;}})});
  const captured=await captureRequest(page,url=>noteOperation(url.href)==='save',async()=>{
    assert.equal(predicate(request('takeNoteLock')),false);assert.equal(predicate(request('saveDraft')),false);
    const saved=request('save');assert.equal(predicate(saved),true);resolve(saved);
  });
  assert.equal(captured.path,'/carlos/CaseManagementEntrySave');assert.equal(captured.status,200);assert.equal(finished,true);
});
