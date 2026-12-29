#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const fs=require('node:fs');
const {runWorkflow}=require('./lib/workflow-session');
const {eachUiQualitySurface}=require('./lib/ui-quality-surfaces');
const h=require('./lib/playwright-harness');
function requireAxeCore(resolve=require.resolve) {
  try { return resolve('axe-core/axe.min.js'); }
  catch(error) {
    if(error.code==='MODULE_NOT_FOUND') throw new h.SkipCheck('accessibility-smoke requires axe-core@4.14.0; install the pinned dependency from the Debian validation runbook');
    throw error;
  }
}
function preflightConfig({resolve=require.resolve}={}) {
  return requireAxeCore(resolve);
}
async function workflow(s) {
  const axeSource=fs.readFileSync(requireAxeCore(),'utf8');
  await eachUiQualitySurface(s,async(label,page)=>s.step(`${label}: report accessibility rules`,async()=>{
    // The master record's policy is script-src 'self' (#7212), which refuses the inline <script>
    // that addScriptTag writes. Evaluating the source through the protocol leaves the page's
    // policy enforced for everything the page itself runs, unlike bypassCSP.
    await page.evaluate(axeSource);
    h.assert(await page.evaluate(()=>typeof window.axe?.run==='function'),`${label}: axe-core did not load`);
    const report=await page.evaluate(async()=>{
      const result=await window.axe.run(document,{resultTypes:['violations','incomplete'],preload:false});
      // Report rules and counts only. Axe's HTML and accessible-name fields can
      // contain patient data and must never enter the suite's logs.
      return {violations:result.violations.map(rule=>({id:rule.id,impact:rule.impact,count:rule.nodes.length})),
        incomplete:result.incomplete.map(rule=>({id:rule.id,count:rule.nodes.length}))};
    });
    console.log(JSON.stringify({surface:label,...report}));
  }));
}
if(require.main===module)runWorkflow('accessibility-smoke',workflow,{openPatient:true,preflightConfig});
module.exports={workflow,preflightConfig,requireAxeCore};
