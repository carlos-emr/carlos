/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const source=fs.readFileSync(path.join(__dirname,'eform-page-exclusion-playwright-checks.js'),'utf8');
test('a cancellation while geometry-check browser shutdown settles prevents a passing run',async()=>{
  const cancelled=new Error('injected cancellation');let interrupted=false;
  // The check asks for a cancellation before it judges any case, so the stand-in page takes every call and its
  // answers do not matter: a new case in the check needs no change here.
  const page=new Proxy({},{get:(target,name)=>name==='then'?undefined:async()=>[]});
  await assert.rejects(vm.runInNewContext(source,{Buffer,__dirname:path.join(__dirname),process:{env:{}},console:{log(){},error(){}},require(name){
    if(name==='playwright')return {chromium:{launch:async()=>({newPage:async()=>page,close:async()=>{interrupted=true;}})}};
    if(name==='./lib/playwright-harness')return {NO_PLAYWRIGHT_SIGNAL_HANDLING:{},runCheck:({run})=>run({cancellation:{throwIfCancelled(){if(interrupted)throw cancelled;}}})};
    return require(name);
  }}),error=>error===cancelled);
});
