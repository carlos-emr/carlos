/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The BC bill form chooses its billing form (the code table) from default_view, the clinic's Billing Settings and the
// provider's preference. The packaged default_view is the Ontario form code MFP, which no BC install has, so on a new
// BC install none of them named a form, the bill carried none, and the form's reload after choosing the billing
// physician answered HTTP 500 (bean.getBillForm() was null). The assembler now falls back to the form its list shows
// first, and compares the chosen form null-safely.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const PAGE = path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'billing', 'CA', 'BC', 'billingBC.jsp');
const SCRIPT = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'billing', 'CA', 'BC', 'billingBC.js');
const ASSEMBLER = path.join(__dirname, '..', 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
  'billings', 'ca', 'bc', 'pageUtil', 'BillingBcFormViewModelAssembler.java');

test('the BC bill form falls back to an installed billing form when no setting names one', () => {
  const src = fs.readFileSync(ASSEMBLER, 'utf8');
  const selection = 'bean.setBillForm(billform.resolveBillingForm(defaultBillingForm));';
  assert.ok(src.includes(selection), 'the assembler must resolve its preference against installed billing forms');
  const at = src.indexOf(selection);
  assert.ok(at > src.indexOf('defaultBillingForm = bean.getBillForm();'), 'resolve after the bill overrides defaults');
  assert.ok(at < src.indexOf('filterServices(billform, lgc, "Group1"'), 'the code table is read before the fallback');
});

test('the Billing form list compares the chosen form null-safely', () => {
  const src = fs.readFileSync(ASSEMBLER, 'utf8');
  assert.doesNotMatch(src, /bean\.getBillForm\(\)\.equalsIgnoreCase\(/);
  assert.match(src, /code\.equalsIgnoreCase\(selectedForm\)/);
});

test('a PRI default sets the private billing type only when PRI is the form the bill form chose', () => {
  const src = fs.readFileSync(ASSEMBLER, 'utf8');
  const privateType = src.indexOf('bean.setBillType("Pri");');
  assert.ok(privateType > 0, 'the PRI default no longer sets the private billing type');
  assert.equal(src.indexOf('bean.setBillType("Pri");', privateType + 1), -1, 'the private billing type is set in more than one place');
  assert.match(src, /String configuredBillingForm = defaultBillingForm;/);
  assert.match(src, /if \(!billTypeChosen && "PRI"\.equals\(configuredBillingForm\) && "PRI"\.equals\(bean\.getBillForm\(\)\)\) \{\s*bean\.setBillType\("Pri"\);/);
});

test('a bill type the page carries wins over a physician\'s PRI default; MSP does not count as a choice', () => {
  const assembler = fs.readFileSync(ASSEMBLER, 'utf8');
  const js = fs.readFileSync(SCRIPT, 'utf8');
  assert.match(assembler, /boolean billTypeChosen = frmType != null && !frmType\.isBlank\(\) && !"MSP"\.equals\(frmType\);/);
  assert.ok(assembler.indexOf('String frmType = request.getParameter("billType");') < assembler.indexOf('boolean billTypeChosen'),
    'the carried bill type is read before the PRI default');
  assert.match(js, /const carriedBillType = billTypeSelect && billTypeSelect\.dataset\.carry === 'true'\s*\? '&billType=' \+ encodeURIComponent\(billTypeSelect\.value\) : '';/);
  assert.match(js, /&xml_provider=' \+ encodeURIComponent\(this\.value\) \+ carriedBillType;/);
  assert.match(js, /\$\('#selectBillingForm'\)\.trigger\('change', \['physicianReload'\]\);/);
  assert.match(js, /on\('change', '#selectBillingForm', function \(_event, origin\)/);
  assert.match(js, /if \(selectedValue === 'PRI' && origin !== 'physicianReload'\) \{/);
});

test('a Private type the page set itself is not carried to the next physician', () => {
  const assembler = fs.readFileSync(ASSEMBLER, 'utf8');
  const page = fs.readFileSync(PAGE, 'utf8');
  const js = fs.readFileSync(SCRIPT, 'utf8');
  assert.match(assembler, /bean\.setBillType\("Pri"\);\s*billTypeFromPhysicianDefault = true;/);
  assert.match(assembler, /boolean carryBillType = formBillType != null && !formBillType\.isBlank\(\)\s*&& !"MSP"\.equals\(formBillType\)\s*&& !\(billTypeFromPhysicianDefault && "Pri"\.equals\(formBillType\)\);/);
  assert.ok(assembler.indexOf('populateFormDefaults(') < assembler.indexOf('boolean carryBillType'),
    'the carried flag is decided after populateFormDefaults applies the WCB hand-off');
  assert.match(page, /id="xml_billtype"\s*name="xml_billtype" data-carry="\$\{carlos:forHtmlAttribute\(bcForm\.carryBillType\)\}"/);
  assert.match(js, /\$\(document\)\.on\('change', '#xml_billtype', function \(\) \{\s*this\.dataset\.carry = 'true';\s*checkType\(\);\s*gotoPrivate\(\);/);
  assert.match(js, /if \(billTypeSelect && billTypeSelect\.value !== 'Pri'\) \{\s*billTypeSelect\.value = 'Pri';\s*billTypeSelect\.dataset\.carry = 'false';/);
});
