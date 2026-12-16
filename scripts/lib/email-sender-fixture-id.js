/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later. */
'use strict';
const {assert}=require('./playwright-harness');

// Names read back from information_schema are put into the allocation queries, so only plain identifiers pass.
const IDENTIFIER=/^[A-Za-z][A-Za-z0-9_]{0,63}$/;

/**
 * Every column that may hold a sender identity: each column named configId (a logical reference, such as
 * emailLog.configId) and each foreign key to emailConfig.id (such as outboundEmailArchive.configId, V1.0.70).
 * They are read from the schema rather than listed here, so a later table that records its sender is covered
 * without a change to this helper. A foreign key to any other emailConfig column is refused: it would hold
 * something other than an identity.
 */
function senderReferences(sql) {
  const logical=sql.rows("SELECT TABLE_NAME,COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND LOWER(COLUMN_NAME)='configid' ORDER BY TABLE_NAME,COLUMN_NAME");
  const foreign=sql.rows("SELECT TABLE_NAME,COLUMN_NAME,REFERENCED_COLUMN_NAME FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA=DATABASE() AND REFERENCED_TABLE_NAME='emailConfig' ORDER BY TABLE_NAME,COLUMN_NAME");
  assert(Array.isArray(logical)&&logical.every(row=>Array.isArray(row)&&row.length===2),'Unreadable email sender logical reference inventory');
  assert(Array.isArray(foreign)&&foreign.every(row=>Array.isArray(row)&&row.length===3&&row[2]==='id'),'Unreviewed email sender foreign reference inventory');
  const references=new Map();
  for (const [table,column] of [...logical,...foreign]) {
    assert(IDENTIFIER.test(table)&&IDENTIFIER.test(column),'Unreadable email sender reference name');
    // emailConfig's own columns hold the identity's details, not a reference to it.
    if (table!=='emailConfig') references.set(`${table}.${column}`,[table,column]);
  }
  return [...references.values()];
}

/** Reserve an unused sender identity above every existing reference, without changing any of them. */
function nextEmailSenderId(sql) {
  const references=senderReferences(sql);
  const row=sql.rows(`SELECT (SELECT COALESCE(MAX(id),0) FROM emailConfig),
    ${references.map(([table,column])=>`(SELECT COALESCE(MAX(${column}),0) FROM ${table}),`).join('\n    ')}
    (SELECT AUTO_INCREMENT FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='emailConfig')`);
  assert(row.length===1&&row[0].length===references.length+2&&row[0].every(value=>/^[0-9]+$/.test(value)),'Invalid sender identity allocation evidence');
  const values=row[0].map(Number);
  const autoIncrement=values.at(-1);
  assert(values.every(value=>Number.isSafeInteger(value)&&value>=0&&value<2147483647)&&autoIncrement>0,'Sender identity range exhausted');
  const id=Math.max(...values.slice(0,-1).map(value=>value+1),autoIncrement);
  assert(id<2147483647,'Sender identity range exhausted');
  const occupied=[`(SELECT COUNT(*) FROM emailConfig WHERE id=${id})`,
    ...references.map(([table,column])=>`(SELECT COUNT(*) FROM ${table} WHERE ${column}=${id})`)].join('+');
  assert(sql.value(`SELECT ${occupied}`)==='0','Sender identity became referenced before allocation');
  return String(id);
}
module.exports={nextEmailSenderId};
