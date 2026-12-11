/* SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';
const test=require('node:test'),assert=require('node:assert/strict'),h=require('./lib/playwright-harness'),{consumeOwnedConflict, assertSavedNoteText, chartEntryMatcher}=require('./double-submit-chart-note-playwright-checks');

test('slow chart saves match the installed chart action with or without a chart context', () => {
  const base = new URL('https://127.0.0.1/carlos');
  const matches = chartEntryMatcher(base);
  assert.equal(matches(new URL('/carlos/CaseManagementEntry', base)), true);
  assert.equal(matches(new URL('/carlos/CaseManagementEntry?chartContext=owned', base)), true);
  assert.equal(matches(new URL('/carlos/other?next=/carlos/CaseManagementEntry', base)), false);
  assert.equal(matches(new URL('/other/CaseManagementEntry', base)), false);
  assert.equal(matches(new URL('https://other.example/carlos/CaseManagementEntry')), false);
});
function fixture(patient='42',application=true){const url='https://127.0.0.1/carlos/CaseManagementEntry',text='FAKE-PW0123456789abcdef-GSR double submit\nExam and plan',error={status:409,method:'POST',url},unrelated={type:'error',text:'unrelated',location:{url:'https://127.0.0.1/carlos/other'}};return{text,s:{patient:'42',config:{baseUrl:new URL('https://127.0.0.1/carlos')},recorder:{badResponses:[error],consoleIssues:[{type:'error',text:'Failed to load resource: the server responded with a status of 409 (Conflict)',location:{url}},unrelated],requestFailures:[]}},mark:{responses:0,console:0,failures:0},response:{status:()=>409,url:()=>url,request:()=>({method:()=> 'POST',postData:()=>new URLSearchParams({method:'save',demographicNo:patient,caseNote_note:text.replace(/\n/g,'\r\n')}).toString()}),headers:()=>application?{[h.APPLICATION_HEADER]:'1'}:{},text:async()=>'<html><body>Conflict</body></html>'},unrelated};}
test('only the proven owned native conflict is consumed and unrelated browser diagnostics remain strict',async()=>{const f=fixture();await consumeOwnedConflict(f.s,f.mark,[f.response],f.text,1);assert.deepEqual(f.s.recorder.badResponses,[]);assert.deepEqual(f.s.recorder.consoleIssues,[f.unrelated]);});
for(const [label,patient,application,count] of [['foreign patient','43',true,1],['front door response','42',false,1],['duplicate durable notes','42',true,2]])test('note conflict accounting rejects '+label,async()=>{const f=fixture(patient,application);await assert.rejects(consumeOwnedConflict(f.s,f.mark,[f.response],f.text,count));assert.equal(f.s.recorder.badResponses.length,1);assert.equal(f.s.recorder.consoleIssues.length,2);});

test('an autosave 409 cannot stand in for the rapid native Save refusal',async()=>{
  const f=fixture();f.response.request=()=>({method:()=> 'POST',postData:()=>new URLSearchParams({method:'autosave',demographicNo:'42',caseNote_note:f.text}).toString()});
  await assert.rejects(consumeOwnedConflict(f.s,f.mark,[f.response],f.text,1));assert.equal(f.s.recorder.badResponses.length,1);
});

test('rapid saves preserve exact stored and reopened text including accents and line breaks', () => {
  const entered = 'Mesuré\nSecond line';
  const hex = text => Buffer.from(text, 'utf8').toString('hex').toUpperCase();
  assert.doesNotThrow(() => assertSavedNoteText(entered, hex(entered), entered));
  for (const corrupted of [entered + entered, entered + ' ', entered.slice(0, -1)]) {
    assert.throws(() => assertSavedNoteText(entered, hex(corrupted), entered), /stored rapid-save note/);
    assert.throws(() => assertSavedNoteText(entered, hex(entered), corrupted), /reopened note/);
  }
  const signer = 'Dr. Hébert (test)';
  const stamp = `\n[Signed on 06-Dec-2026 2:15 by ${signer}]\n`;
  const signed = entered + stamp;
  assert.doesNotThrow(() => assertSavedNoteText(entered, hex(signed), signed, signer));
  for (const corrupted of [entered, entered + signed, signed + stamp, signed.trimEnd(),
    signed.replace('06-Dec', '99-Dec'), signed.replace(signer, 'Other provider'),
    signed.replace('Second line', 'Second Line')]) {
    assert.throws(() => assertSavedNoteText(entered, hex(corrupted), corrupted, signer), /stored rapid-save note/);
  }
  assert.throws(() => assertSavedNoteText(entered, hex(signed), entered, signer), /reopened note/);
  assert.throws(() => assertSavedNoteText(entered, hex(signed), signed), /stored rapid-save note/);
});
