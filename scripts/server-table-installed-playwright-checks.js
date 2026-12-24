#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Installed BC regression: BC tray pagination preserving draft fee codes.
// Owns and removes its tray associations and authorization identities.
const h=require('./lib/playwright-harness');
const {runWorkflow}=require('./lib/workflow-session');
const {authzReadFixture}=require('./lib/authz-read-fixture');
async function workflow(s) {
 const {sql,marker,provider,config}=s;
 const identities=authzReadFixture({sql,marker,provider,testUser:config.testUser});s.cleanup(()=>identities.cleanup());
 const role=identities.addRole({_appointment:'r',_demographic:'w',_admin:'w',_billing:'w',_eChart:'w','_casemgmt.notes':'w'});
 const login=identities.addLogin(role);const context=await h.newContext(s.context.browser(),config);
 context.on('page',page=>h.wireStrictPage(page,'bounded-tables',s.recorder));await h.login(context,{...config,testUser:login.username},s.recorder);
 async function navigate(page,button){const old=await page.locator('[data-server-page-region]').elementHandle();await button.click();await page.waitForFunction(element=>!element.isConnected,old);}
 const fees=[];s.cleanup(()=>{if(fees.length){const marks=fees.map(()=>'?').join(',');sql.execute(`DELETE FROM billing_trayfees WHERE id IN (${marks})`,fees);h.assert(sql.value(`SELECT COUNT(*) FROM billing_trayfees WHERE id IN (${marks})`,fees)==='0','Tray cleanup failed');}});
 for(let i=0;i<121;i++)fees.push(h.insertId(sql,"INSERT INTO billing_trayfees(billingServiceNo,billingServiceTrayNo) VALUES('0','0')",'tray association'));
 await s.step('BC tray sends 50 rows per page and paging retains both unsaved fee codes',async()=>{
  const page=await context.newPage();await h.gotoApp(page,config.baseUrl,'/billing/CA/BC/supServiceCodeAssocAction?actionMode=view');
  h.assert(await page.locator('table.displayGrid tbody tr').count()===50,'BC tray did not render a bounded 50-row page');
  await page.locator('#primaryCode').fill('FAKE-DRAFT');await page.locator('#secondaryCode').fill('FAKE-TRAY');
  await navigate(page,page.locator('[data-server-page-form] button[name="tablePage"]').nth(2));
  h.assert(await page.locator('table.displayGrid tbody tr').count()<=50,'BC tray second page exceeded the limit');
  h.assert(await page.locator('#primaryCode').inputValue()==='FAKE-DRAFT'&&await page.locator('#secondaryCode').inputValue()==='FAKE-TRAY','BC tray paging erased draft fee codes');
 });
}
if (require.main === module) runWorkflow('server-table-installed', workflow, {openMaster:false});
module.exports={workflow};
