// SPDX-License-Identifier: GPL-2.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Only on a disposable Ontario demo. See docs/ui-tests/ontario-7277.md.
'use strict';

const assert = require('node:assert/strict');
const {test} = require('node:test');
const {before, after} = require('node:test');
const {execFileSync} = require('node:child_process');
const {createHash} = require('node:crypto');
const {readFileSync} = require('node:fs');
const {resolve} = require('node:path');
const h = require('../lib/playwright-harness');

function pages(path, expected) {
  const file = resolve(__dirname,'../../docs/billing',path);
  assert.equal(createHash('sha256').update(readFileSync(file)).digest('hex'), expected);
  return execFileSync('pdftotext',['-layout',file,'-'],{encoding:'utf8'}).split('\f');
}
const manual = pages('moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf',
  '549033700d20e3a5c083d5652fc4fe87580371bac8646f8617d9a355bb73f8a7');
const source = pages('external/diagnostic_codes.pdf',
  'f59c6f03e10f4684d8a2c259c6d126488e426183843e01aac6017bbbca1e7e59');
const dx = new Set([...source.join('\n').matchAll(/^\s*([0-9A-Z]{3,4})\s+/gm)].map(m=>m[1]));
const professional = new Set(manual.slice(69,74).join('\n').match(/\b[A-Z]\d{3}[ABC]\b/g));
const technical = new Set(manual.slice(74,77).join('\n').match(/\b[A-Z]\d{3}[ABC]\b/g));
let sql, rows, active;
before(() => {
  assert.equal(process.env.QA_7277_DISPOSABLE,'yes');
  assert.deepEqual([dx.size,professional.size,technical.size],[635,722,472]);
  sql = h.createSqlRunner(h.readConfig().mysql);
  rows = sql.rows(`SELECT service_code,value,sliFlag,billingservice_date FROM billingservice WHERE region='ON'
      AND billingservice_date <= CURDATE() AND termination_date >= CURDATE()
      AND COALESCE(description,'') NOT LIKE 'QA7277%' ORDER BY service_code,billingservice_date`);
  active = new Set(sql.rows("SELECT diagnostic_code FROM diagnosticcode WHERE region='ON' AND status='A'").flat());
  assert.ok(rows.length && active.size);
  console.log('Reference counts', {fees: rows.length, diagnoses:active.size});
});
after(()=>sql?.dispose());

function audit(name, collect) {
  test(name, () => {
    const differences = collect();
    // Limit output to public schedule codes. No patient or provider tables are read.
    console.log(name, 'differences', differences.length,'sample', differences.slice(0,10).join(','));
    assert.equal(differences.length,0);
  });
}
audit('4.7 service code shape',()=>rows.filter(([code])=>!/^[A-Z]\d{3}[ABC]$/.test(code)).map(r=>r[0]));
audit('4.7 non-laboratory unit fee above 500000 cents',()=>rows.filter(([code,value])=>
  !code.startsWith('L') && Number(value)>5000).map(r=>r[0]));
audit('4.7 finite nonnegative cents',()=>rows.filter(([,value])=>!/^\d*\.?\d{1,2}$/.test(value)
  || !Number.isFinite(Number(value)) || Number(value)<0).map(r=>r[0]));
audit('duplicate effective service rows',()=>rows.filter(([code,,,date],i)=>
  i>0 && rows[i-1][0]===code && rows[i-1][3]===date).map(r=>r[0]));
audit('duplicate active diagnoses',()=>sql.rows(`SELECT diagnostic_code FROM diagnosticcode WHERE region='ON'
  AND status='A' GROUP BY diagnostic_code HAVING COUNT(*)>1`).flat());
audit('diagnoses with empty display names',()=>sql.rows(`SELECT diagnostic_code FROM diagnosticcode WHERE region='ON'
  AND status='A' AND TRIM(COALESCE(description,''))=''`).flat());
audit('diagnoses absent from active demo list',()=>[...dx].filter(d=>!active.has(d)));
audit('active diagnoses absent from archived list',()=>[...active].filter(d=>!dx.has(d)));
for (const [label,set] of [['professional A1-A6',professional],['technical A7',technical]]) {
  audit('4.13 '+label+' listed in demo without SLI flag',()=>{
    const matched = rows.filter(([code])=>set.has(code));
    console.log(label,'matched',matched.length,'of',set.size);
    assert.ok(matched.length);
    return matched.filter(([, ,sli])=>sli!=='1').map(r=>r[0]);
  });
}
