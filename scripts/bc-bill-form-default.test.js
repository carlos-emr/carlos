/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The BC bill form chooses its billing form (the code table) from default_view, the clinic's Billing Settings and the
// provider's preference. The packaged default_view is the Ontario form code MFP, which no BC install has, so on a new
// BC install none of them named a form, the bill carried none, and the form's reload after choosing the billing
// physician answered HTTP 500 (bean.getBillForm() was null). The page now falls back to the form its list shows
// first, and compares the chosen form null-safely. The live half is every BC billing check that opens the bill form
// (billing-bc-wcb-form, billing-bc-wcb-code-pickers, billing-bc-bill-create-save, ...) on a fresh BC deb install.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const PAGE = path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'billing', 'CA', 'BC', 'billingBC.jsp');

test('the BC bill form falls back to an installed billing form when no setting names one', () => {
  const src = fs.readFileSync(PAGE, 'utf8');
  // Main already centralizes the same fallback in BillingFormData; keep that tested resolver.
  const selection = 'bean.setBillForm(billform.resolveBillingForm(defaultBillingForm));';
  assert.ok(src.includes(selection), 'the page must resolve its preference against installed billing forms');
  const at = src.indexOf(selection);
  assert.ok(at > src.indexOf('defaultBillingForm = bean.getBillForm();'), 'resolve after the bill overrides defaults');
  assert.ok(at < src.indexOf('bean.getBillRegion(), feeDay, privateBill), demo);'), 'the code table is read before the fallback');
});

test('the Billing form list compares the chosen form null-safely', () => {
  const src = fs.readFileSync(PAGE, 'utf8');
  assert.doesNotMatch(src, /bean\.getBillForm\(\)\.equalsIgnoreCase\(/);
  assert.match(src, /billformlist\[i\]\.getFormCode\(\)\.equalsIgnoreCase\(bean\.getBillForm\(\)\)/);
});

test('a PRI default sets the private billing type only when PRI is the form the bill form chose', () => {
  // When the clinic's default is PRI and this install has no PRI form, the fallback picks another form; setting the
  // private billing type before the form was resolved left that form billing privately.
  const src = fs.readFileSync(PAGE, 'utf8');
  const privateType = src.indexOf('bean.setBillType("Pri");');
  assert.ok(privateType > 0, 'the PRI default no longer sets the private billing type');
  assert.equal(src.indexOf('bean.setBillType("Pri");', privateType + 1), -1, 'the private billing type is set in more than one place');
  // It still reads the configured default, not the bill's own form that step 4 puts in its place on a reload.
  assert.match(src, /String configuredBillingForm = defaultBillingForm;\s*\/\/ 4\. logged in user is overriding/);
  assert.match(src, /if \(!billTypeChosen && "PRI"\.equals\(configuredBillingForm\) && "PRI"\.equals\(bean\.getBillForm\(\)\)\) \{\s*bean\.setBillType\("Pri"\);/);
  assert.ok(privateType > src.indexOf('bean.setBillForm(installedForms[0].getFormCode());'), 'the billing type is set before the fallback chose the form');
});

test('a bill type the page carries wins over a physician\'s PRI default; MSP does not count as a choice', () => {
  // Choosing the billing physician reloads the patient bar with the bill type shown. A WCB bill handed over by a WCB
  // form's Save and Bill (#6938) turned Private when the physician's default form was PRI: the default replaced the
  // carried type on the server, and the form change that follows the reload set Private again in the page.
  const src = fs.readFileSync(PAGE, 'utf8');
  assert.match(src, /boolean billTypeChosen = frmType != null && !frmType\.isBlank\(\) && !"MSP"\.equals\(frmType\);/);
  assert.ok(src.indexOf('String frmType = request.getParameter("billType");') < src.indexOf('boolean billTypeChosen'),
    'the carried bill type is read before the PRI default');
  // The physician reload carries the bill type the page marks as carried and tells the form change it came from
  // the reload.
  assert.match(src, /let carriedBillType = billTypeSelect && billTypeSelect\.dataset\.carry === 'true'\s*\? '&billType=' \+ encodeURIComponent\(billTypeSelect\.value\) : '';/);
  assert.match(src, /&xml_provider=' \+ encodeURIComponent\(this\.value\) \+ carriedBillType;/);
  assert.match(src, /jQuery\("#selectBillingForm"\)\.trigger\('change', \['physicianReload'\]\);/);
  assert.match(src, /on\('change', "#selectBillingForm", function \(event, origin\)/);
  assert.match(src, /if \(selectedValue === 'PRI' && origin !== 'physicianReload'\) \{/);
});

test('a Private type the page set itself is not carried to the next physician', () => {
  // A new MSP bill turns Private when a physician whose default form is PRI is chosen. Carrying that Private to the
  // next physician's reload made the server keep it as if the user had chosen it: choosing the right physician, one
  // who bills MSP, then left the bill Private. Only a type the user chose, handed over or resumed is carried.
  const src = fs.readFileSync(PAGE, 'utf8');
  assert.match(src, /bean\.setBillType\("Pri"\);\s*billTypeFromPhysicianDefault = true;/);
  assert.match(src, /boolean carryBillType = formBillType != null && !formBillType\.isBlank\(\)\s*&& !"MSP"\.equals\(formBillType\)\s*&& !\(billTypeFromPhysicianDefault && "Pri"\.equals\(formBillType\)\);/);
  assert.ok(src.indexOf('thisForm.setXml_billtype(wcbBillSeed.getXml_billtype());') < src.indexOf('boolean carryBillType'),
    'the carried flag is decided before the WCB hand-off sets the bill type');
  // The bill type list renders the flag, and choosing a type marks it as chosen.
  assert.match(src, /id="xml_billtype"\s*name="xml_billtype" data-carry="<%= SafeEncode\.forHtmlAttribute\(String\.valueOf\(carryBillType\)\) %>"\s*onchange="this\.dataset\.carry = 'true';CheckType\(\);gotoPrivate\(\);"/);
  // Private set because the PRI form was chosen from the form list is not carried either; a Private the user chose
  // first (the list's gotoPrivate opens the PRI form) stays carried.
  assert.match(src, /if \(billTypeSelect && billTypeSelect\.value !== 'Pri'\) \{[^}]*billTypeSelect\.value = 'Pri';\s*billTypeSelect\.dataset\.carry = 'false';/);
});
