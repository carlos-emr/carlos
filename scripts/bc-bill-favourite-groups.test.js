/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Source tests for the three groups of favourite service codes on the BC bill form
 * (WEB-INF/jsp/billing/CA/BC/billingBC.jsp, issue #6996).
 *
 * A favourite is billed through the "other service" fields: ticking its box calls addSvcCode(),
 * which copies the code into the first free field. The server does not read the `service`
 * checkboxes themselves, and checkSelectedCodes() unticks any box whose code is not in those
 * fields. The Group 3 box had no click handler, so its tick vanished and the code was not billed.
 *
 * Run with:
 *   node --test scripts/bc-bill-favourite-groups.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const PAGE = path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'billing', 'CA', 'BC', 'billingBC.jsp');
const SOURCE = fs.readFileSync(PAGE, 'utf8');

/** Every favourite checkbox tag of the page, with the JSP expressions inside it left in place. */
function favouriteCheckboxes() {
  // A JSP expression and an encode tag are each written so that they can be matched in one way
  // only (up to the first "%>" or "/>", with no lazy wildcard): inside a repeated group a lazy
  // wildcard lets a run of expressions be split in exponentially many ways.
  const tag = /<input\b(?:[^<>]|<%(?:[^%]|%+[^%>])*%+>|<carlos:encode(?:[^/]|\/+[^/>])*\/+>)*?\/?>/g;
  return [...SOURCE.matchAll(tag)].map((match) => match[0]).filter((html) => /\bname="service"/.test(html));
}

/** The page functions that move a favourite's code into the bill, taken from the JSP unchanged. */
function favouriteFunctions() {
  const start = SOURCE.indexOf('function codeEntered(svcCode)');
  const end = SOURCE.indexOf('function HideElementById(ele)');
  assert.ok(start > 0 && end > start, 'billingBC.jsp no longer has the favourite-code functions in one block');
  const script = SOURCE.slice(start, end);
  assert.ok(!script.includes('<%'), 'the favourite-code functions must stay free of JSP scriptlets');
  return script;
}

/**
 * A bill form with one favourite per group and empty "other service" fields. The codes can be
 * given: the form editor lets one code be a favourite in more than one group.
 */
function billForm(codes = ['00100', '00200', '00300']) {
  const field = () => ({ value: '' });
  const form = {
    service: codes.map((value) => ({ value, checked: false })),
    xml_other1: field(), xml_other2: field(), xml_other3: field(),
    xml_diagnostic_detail1: field(), xml_diagnostic_detail2: field(), xml_diagnostic_detail3: field(),
  };
  const context = { document: { forms: [form] }, jsAssocCodes: [], trayAssocCodes: [], alert() {} };
  vm.createContext(context);
  vm.runInContext(favouriteFunctions(), context);
  return { form, context };
}

test('shouldCallAddSvcCode_whenAFavouriteIsTickedInAnyGroup', () => {
  const boxes = favouriteCheckboxes();
  assert.equal(boxes.length, 3, 'expected one favourite checkbox per group');
  for (const [index, html] of boxes.entries()) {
    const list = `billlist${index + 1}`;
    assert.ok(html.includes(`${list}[i].getServiceCode()`), `checkbox ${index + 1} is not the ${list} one`);
    assert.match(html, /\bonclick="(?:<%=\s*svcCall\s*%>|addSvcCode\('<carlos:encode\b(?:[^<>]|<%(?:[^%]|%+[^%>])*%+>)*context="javaScriptAttribute"\/>', this\))"/,
      `the Group ${index + 1} favourite does not add its code to the bill when ticked`);
  }
});

test('shouldEncodeTheCodeForAScriptAttribute_whenAGroupWritesItsHandlerInline', () => {
  // A handler written in the markup carries the code inside a quoted script string in an attribute.
  let inlineHandlers = 0;
  for (const html of favouriteCheckboxes()) {
    const inline = /onclick="addSvcCode\('(<carlos:encode\b(?:[^<>]|<%(?:[^%]|%+[^%>])*%+>)*\/>)', this\)"/.exec(html);
    if (!inline) { continue; }
    inlineHandlers += 1;
    assert.match(inline[1], /context="javaScriptAttribute"/);
    assert.doesNotMatch(inline[1], /context="html/);
  }
  assert.ok(inlineHandlers >= 1, 'expected the Group 3 favourite to write its handler inline');
});

test('shouldKeepATickedFavouriteOnTheBill_whenTheFormChecksItsSelectedCodes', () => {
  for (const index of [0, 1, 2]) {
    const { form, context } = billForm();
    const box = form.service[index];

    box.checked = true;              // the browser ticks the box,
    context.addSvcCode(box.value);   // then runs the handler the markup names

    assert.equal(form.xml_other1.value, box.value);
    context.checkSelectedCodes();
    assert.equal(box.checked, true, `the Group ${index + 1} tick was removed`);
  }
});

test('shouldUntickAFavourite_whenItsCodeNeverReachedTheBill', () => {
  // The behaviour that hid the defect: without the handler the code is not entered, so the form
  // unticks the box. Pinned so the handler stays the one way a favourite is billed.
  const { form, context } = billForm();
  form.service[2].checked = true;

  context.checkSelectedCodes();

  assert.equal(form.service[2].checked, false);
  assert.equal(form.xml_other1.value, '');
});

test('shouldCallAddSvcCodeWithTheClickedBox_whenAFavouriteIsTickedInAnyGroup', () => {
  // A code can sit in two groups; only the clicked box says whether it was ticked or unticked.
  const groups = favouriteCheckboxes();
  assert.ok(SOURCE.includes(`"addSvcCode('" + SafeEncode.forJavaScriptAttribute(billlist1[i].getServiceCode()) + "', this)"`));
  assert.ok(SOURCE.includes(`"addSvcCode('" + SafeEncode.forJavaScriptAttribute(billlist2[i].getServiceCode()) + "', this)"`));
  assert.match(groups[2], /', this\)"/);
});

test('shouldBillTheCode_whenItsGroup3BoxIsTickedAndGroup1HasTheSameCodeUnticked', () => {
  const { form, context } = billForm(['00100', '00200', '00100']);
  const group3 = form.service[2];

  group3.checked = true;
  context.addSvcCode(group3.value, group3);

  assert.equal(form.xml_other1.value, '00100');
  context.checkSelectedCodes();
  assert.equal(group3.checked, true);
});

test('shouldKeepTheOtherEntries_whenATickedCodeIsAlreadyOnTheBill', () => {
  // Typed into the first field by hand, with a tray code and a diagnosis beside it.
  const { form, context } = billForm(['00100', '00200', '00100']);
  form.xml_other1.value = '00100';
  form.xml_other2.value = '00044';
  form.xml_diagnostic_detail1.value = '250';
  const group3 = form.service[2];

  group3.checked = true;
  context.addSvcCode(group3.value, group3);

  assert.equal(form.xml_other1.value, '00100');
  assert.equal(form.xml_other2.value, '00044');
  assert.equal(form.xml_other3.value, '');
  assert.equal(form.xml_diagnostic_detail1.value, '250');
});

test('shouldKeepTheCodeOnTheBill_whenOneOfTwoTickedBoxesForItIsUnticked', () => {
  const { form, context } = billForm(['00100', '00200', '00100']);
  const [group1, , group3] = form.service;
  group1.checked = true;
  context.addSvcCode(group1.value, group1);
  group3.checked = true;
  context.addSvcCode(group3.value, group3);

  group3.checked = false;
  context.addSvcCode(group3.value, group3);

  assert.equal(form.xml_other1.value, '00100');
  group1.checked = false;
  context.addSvcCode(group1.value, group1);
  assert.equal(form.xml_other1.value, '');
});
