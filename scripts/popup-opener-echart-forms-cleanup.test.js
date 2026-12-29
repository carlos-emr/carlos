/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const {test}=require('node:test');
const assert=require('node:assert/strict');
const {installOwnedFormCleanup,registrationOf,workflow}=require('./popup-opener-echart-forms-playwright-checks');
const MARK='FAKE-PW0123456789abcdef';
const OWN=registrationOf(MARK);
function model({patient='3333',existing=0,connected=false,marker=MARK}={}) {
 const state={forms:existing,registered:false,owner:true,connected,callbacks:[],writes:[],silentForms:false,silentRegistration:false,afterRegistration:null,afterForms:null};
 const ownRegistration=q=>q.includes(`form_name='${OWN.name}'`)&&q.includes(`form_value='${OWN.value}'`);
 const sql={value(q){
  if(q.includes('FROM demographic WHERE demographic_no='))return state.owner?'1':'0';
  if(q.includes('FROM formGrowth0_36 WHERE demographic_no='))return String(state.forms);
  if(q.includes('FROM encounterForm WHERE')){assert.ok(ownRegistration(q));return state.registered?'1':'0';}
  throw Error('Unexpected scalar query');
 },execute(q){
  state.writes.push(q);
  if(q.startsWith('INSERT INTO encounterForm')){assert.ok(q.includes(`'${OWN.name}'`)&&q.includes(`'${OWN.value}'`)&&q.includes("'formGrowth0_36'"));state.registered=true;}
  else if(q.startsWith('DELETE FROM encounterForm')){
   assert.ok(ownRegistration(q),'Only the entry of this run may be deleted');
   if(!state.silentRegistration)state.registered=false;
   if(state.afterRegistration)state.afterRegistration();
  }else if(q.startsWith('DELETE f FROM formGrowth0_36 f')){
   assert.ok(q.includes(`f.demographic_no=${patient}`)&&q.includes(`d.last_name='${MARK}'`)&&q.includes('INNER JOIN demographic d'),'Every form deletion must retain patient-marker ownership');
   if(!state.silentForms&&state.owner)state.forms=0;
   if(state.afterForms)state.afterForms();
  }else throw Error('Unexpected mutation');
 }};
 const s={sql,patient,marker,context:{on(){},browser:()=>({isConnected:()=>state.connected})},cleanup(fn){state.callbacks.push(fn);}};
 return {s,state,begin(){return installOwnedFormCleanup(s);},cleanup(){assert.equal(state.callbacks.length,1);state.callbacks[0]();}};
}
test('actual workflow registers scoped cleanup before first chart or form write',async()=>{
 const m=model();m.s.chart=async()=>{throw Error('chart boundary');};
 await assert.rejects(workflow(m.s),/chart boundary/);assert.equal(m.state.callbacks.length,1);
 m.state.forms=1;m.cleanup();assert.equal(m.state.forms,0);assert.equal(m.state.registered,false);
});
test('the entry fits the uncropped autocomplete label and names this run',()=>{
 assert.ok(OWN.name.length<=12);assert.ok(OWN.name<'Growth 0-36m');assert.ok(OWN.value.includes(MARK));assert.ok(OWN.value.endsWith('&demographic_no='));
});
test('cleanup removes the menu entry before the saved forms',()=>{
 const m=model();assert.deepEqual(m.begin(),OWN);m.state.forms=2;m.cleanup();
 assert.deepEqual(m.state.writes.map(q=>q.split(/\s+/).slice(0,3).join(' ')),['INSERT INTO encounterForm','DELETE FROM encounterForm','DELETE f FROM']);
 assert.equal(m.state.forms,0);
});
test('browser still connected retains the entry and the forms',()=>{const m=model({connected:true});m.begin();m.state.forms=1;assert.throws(()=>m.cleanup(),/browser closure/);assert.equal(m.state.writes.length,1);});
test('missing browser identity refuses cleanup',()=>{const m=model();m.begin();m.s.context.browser=()=>null;assert.throws(()=>m.cleanup(),/browser closure/);assert.equal(m.state.writes.length,1);});
test('changed fixture owner before cleanup retains all forms',()=>{const m=model();m.begin();m.state.forms=1;m.state.owner=false;assert.throws(()=>m.cleanup(),/ownership changed/);assert.equal(m.state.forms,1);});
test('ownership change after the entry is gone refuses form deletion',()=>{const m=model();m.begin();m.state.forms=1;m.state.afterRegistration=()=>{m.state.owner=false;};assert.throws(()=>m.cleanup(),/ownership changed/);assert.equal(m.state.forms,1);assert.equal(m.state.writes.length,2);});
test('forms saved before the run refuse before registration',()=>{const m=model({existing:1});assert.throws(()=>m.begin(),/already has/);assert.deepEqual(m.state.writes,[]);assert.deepEqual(m.state.callbacks,[]);});
test('silent entry DELETE failure is reported and retains the forms',()=>{const m=model();m.begin();m.state.forms=1;m.state.silentRegistration=true;assert.throws(()=>m.cleanup(),/entry remains/);assert.equal(m.state.forms,1);});
test('silent form DELETE failure is reported',()=>{const m=model();m.begin();m.state.forms=1;m.state.silentForms=true;assert.throws(()=>m.cleanup(),/remain/);});
test('a form saved after the deletion is reported',()=>{const m=model();m.begin();m.state.forms=1;m.state.afterForms=()=>{m.state.forms=1;};assert.throws(()=>m.cleanup(),/remain/);});
for(const patient of ['0','-1','2147483648','1 OR 1=1','01'])test(`invalid patient ${patient} refuses before writes`,()=>{const m=model({patient});assert.throws(()=>m.begin(),/identity is invalid/);assert.deepEqual(m.state.writes,[]);});
for(const marker of ['FAKE-PW','x%','FAKE-PW0123456789ABCDEF'])test(`invalid marker ${marker} refuses before writes`,()=>{const m=model({marker});assert.throws(()=>m.begin(),/marker is invalid/);assert.deepEqual(m.state.writes,[]);});
