/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const source=fs.readFileSync(path.join(__dirname,'eform-page-exclusion-playwright-checks.js'),'utf8');
test('a cancellation while geometry-check browser shutdown settles prevents a passing run',async()=>{
  const cancelled=new Error('injected cancellation');let interrupted=false,html='';
  // The stand-in page answers from the content it was given, so a new case in the check needs no change here.
  const page={route:async()=>{},setContent:async content=>{html=content;},evaluate:async script=>
    typeof script==='function'?['carlos-interstitial']:{
      excludedCount:html.includes('carlos-interstitial')?1:0,signatureBroken:html.includes('digitalSignatureId=6')}};
  await assert.rejects(vm.runInNewContext(source,{Buffer,__dirname:path.join(__dirname),process:{env:{}},console:{log(){},error(){}},require(name){
    if(name==='playwright')return {chromium:{launch:async()=>({newPage:async()=>page,close:async()=>{interrupted=true;}})}};
    if(name==='./lib/playwright-harness')return {NO_PLAYWRIGHT_SIGNAL_HANDLING:{},runCheck:({run})=>run({cancellation:{throwIfCancelled(){if(interrupted)throw cancelled;}}})};
    return require(name);
  }}),error=>error===cancelled);
});
