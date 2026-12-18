/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later. */
'use strict';
const test=require('node:test'),assert=require('node:assert/strict');
const {nextEmailSenderId}=require('./lib/email-sender-fixture-id');
function runner({logical=[['emailLog','configId']],foreign=[['emailLog','configId','id']],allocation=[['4','8','5']],occupied='0'}={}) {
  return {queries:[],rows(query){this.queries.push(query);return query.includes('information_schema.COLUMNS')?logical:query.includes('KEY_COLUMN_USAGE')?foreign:allocation;},value(query){this.queries.push(query);return occupied;}};
}
test('sender allocation skips all orphan log identities without changing any row',()=>{
  const sql=runner();assert.equal(nextEmailSenderId(sql),'9');
  assert(sql.queries.every(query=>query.startsWith('SELECT ')));
  assert(sql.queries.at(-1).includes('emailConfig WHERE id=9')&&sql.queries.at(-1).includes('emailLog WHERE configId=9'));
});
test('sender allocation preserves a higher existing auto increment',()=>assert.equal(nextEmailSenderId(runner({allocation:[['4','8','100']]})),'100'));
test('empty tables allocate the first identity without a foreign key requirement',()=>assert.equal(nextEmailSenderId(runner({foreign:[],allocation:[['0','0','1']]})),'1'));
// The migrated schema has two: emailLog.configId and outboundEmailArchive.configId (V1.0.70), both foreign keys.
const ARCHIVE={logical:[['emailLog','configId'],['outboundEmailArchive','configId']],
  foreign:[['emailLog','configId','id'],['outboundEmailArchive','configId','id']]};
test('sender allocation skips identities held by the outbound email archive as well as the log',()=>{
  const sql=runner({...ARCHIVE,allocation:[['4','8','12','5']]});assert.equal(nextEmailSenderId(sql),'13');
  const allocation=sql.queries.find(query=>query.includes('AUTO_INCREMENT'));
  assert(allocation.includes('MAX(configId),0) FROM emailLog')&&allocation.includes('MAX(configId),0) FROM outboundEmailArchive'));
  assert(sql.queries.at(-1).includes('emailLog WHERE configId=13')&&sql.queries.at(-1).includes('outboundEmailArchive WHERE configId=13'));
});
test('sender allocation counts a reference found only by its foreign key',()=>{
  const sql=runner({foreign:[['emailLog','configId','id'],['outboundEmailArchive','senderConfig','id']],allocation:[['4','8','20','5']]});
  assert.equal(nextEmailSenderId(sql),'21');
  assert(sql.queries.at(-1).includes('outboundEmailArchive WHERE senderConfig=21'));
});
test('sender allocation counts a later table that records its sender',()=>
  assert.equal(nextEmailSenderId(runner({logical:[['emailLog','configId'],['futureLog','configId']],allocation:[['4','8','30','5']]})),'31'));
for(const [label,options,reason] of [
  ['a foreign key to another emailConfig column',{foreign:[['other','sender','senderEmail']]},/foreign reference/],
  ['an unreadable reference name',{logical:[['emailLog','configId'],['bad`name','configId']]},/reference name/],
  ['allocation evidence for fewer references than found',{...ARCHIVE,allocation:[['4','8','5']]},/allocation evidence/],
  ['missing allocation evidence',{allocation:[]},/allocation evidence/],
  ['unreadable allocation evidence',{allocation:[['4','not a count','5']]},/allocation evidence/],
  ['exhausted reference range',{allocation:[['4','2147483647','5']]},/range exhausted/],
  ['last usable identity exceeded',{allocation:[['4','2147483646','5']]},/range exhausted/],
  ['newly occupied identity',{occupied:'1'},/became referenced/],
])test('sender allocation refuses '+label,()=>assert.throws(()=>nextEmailSenderId(runner(options)),reason));
