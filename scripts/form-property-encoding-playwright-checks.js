#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Rendered-output check for FormPropertyEncoder (#6630, #6878). formInvoice.jsp and formGrowthChart.jsp
// write stored values into HTML attributes and a textarea. This check stores a hostile synthetic value where
// each page reads it, opens both pages through their real form routes, and asserts that the browser shows the
// exact stored text and that none of it became markup or ran.
//
//   formInvoice      a new invoice (formId=0) is prefilled from the patient: the run-owned synthetic patient's
//                    address carries a shorter value (demographic.address holds 60 characters) into the
//                    c_address attribute;
//   formGrowthChart  one saved formGrowthChart row of the owned patient carries the value in patientName,
//                    recordNo and the first row's comment.
//
// Fixtures: the run-owned synthetic patient (address only) and one formGrowthChart row, both removed after the run.

const { sqlString, assert, appUrl } = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

// Closes the attribute and the element, and opens a textarea-escaping, script-bearing element.
// `window.__carlosFormXss` is set only if any part of it runs.
const PAYLOAD_TAIL = `'"></textarea><svg onload="window.__carlosFormXss=1"></svg><img src=x onerror="window.__carlosFormXss=1">&amp;`;
// The same attack in the 60 characters demographic.address holds after the 23-character run marker.
const ADDRESS_TAIL = `&lt;"'><svg onload=__carlosFormXss=1>`;
const ADDRESS_LENGTH = 60;

async function openForm(s, view, formId) {
  const query = new URLSearchParams({ demographic_no: s.patient, formId: String(formId) });
  const page = await s.context.newPage();
  const response = await page.goto(appUrl(s.config.baseUrl, `/form/${view}?${query}`), { waitUntil: 'load' }); // nosemgrep // appUrl keeps the validated base and the path is a fixed form route.
  assert(response && response.status() === 200, `${view} answered HTTP ${response && response.status()}`);
  return page;
}

async function assertInert(page, view) {
  const state = await page.evaluate(() => ({
    ran: window.__carlosFormXss === 1,
    injected: document.querySelectorAll('svg[onload], img[onerror]').length,
  }));
  assert(!state.ran, `${view} executed script from a stored value`);
  assert(state.injected === 0, `${view} turned a stored value into ${state.injected} element(s)`);
}

async function fieldValue(page, name) {
  const field = page.locator(`[name="${name}"]`);
  assert(await field.count() === 1, `The form has no single ${name} field`);
  return field.inputValue();
}

if (require.main === module) {
  runWorkflow('form-property-encoding', async s => {
    const { sql, patient, marker } = s;
    const value = `${marker} O'Brien & "Co" ${PAYLOAD_TAIL}`;

    await s.step('formInvoice shows a stored address as literal text in its attribute', async () => {
      const address = `${marker}${ADDRESS_TAIL}`;
      assert(address.length <= ADDRESS_LENGTH, `The address payload is ${address.length} characters`);
      sql.execute(`UPDATE demographic SET address=${sqlString(address)} WHERE demographic_no=${patient}
        AND last_name=${sqlString(marker)}`);
      assert(sql.value(`SELECT address FROM demographic WHERE demographic_no=${patient}`) === address,
        'The synthetic patient address was not stored');
      const page = await openForm(s, 'formInvoice', 0);
      assert(await fieldValue(page, 'c_address') === address, 'formInvoice changed the stored address');
      await assertInert(page, 'formInvoice');
      await page.close();
    });

    await s.step('formGrowthChart shows stored text fields as literal text in their attributes', async () => {
      const formId = sql.value(`INSERT INTO formGrowthChart
        (demographic_no,provider_no,formCreated,patientName,recordNo,date_1,age_1,comment_1)
        VALUES (${patient},${sqlString(s.provider)},CURDATE(),${sqlString(value)},${sqlString(value)},CURDATE(),'2',
          ${sqlString(value)});
        SELECT LAST_INSERT_ID()`);
      assert(/^[1-9]\d*$/.test(formId), 'The formGrowthChart fixture was not created');
      s.cleanup(() => {
        sql.execute(`DELETE FROM formGrowthChart WHERE ID=${formId} AND demographic_no=${patient}`);
        assert(sql.value(`SELECT COUNT(*) FROM formGrowthChart WHERE ID=${formId}`) === '0',
          'The formGrowthChart fixture was not removed');
      });
      const page = await openForm(s, 'formGrowthChart', formId);
      for (const name of ['patientName', 'recordNo', 'comment_1']) {
        assert(await fieldValue(page, name) === value, `formGrowthChart changed the stored ${name}`);
      }
      await assertInert(page, 'formGrowthChart');
      await page.close();
    });
  }, { openMaster: false });
}

module.exports = { PAYLOAD_TAIL, ADDRESS_TAIL };
