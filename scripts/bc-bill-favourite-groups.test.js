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

/** A bill form with one favourite per group and empty "other service" fields. */
function billForm() {
  const field = () => ({ value: '' });
  const form = {
    service: [
      { value: '00100', checked: false },
      { value: '00200', checked: false },
      { value: '00300', checked: false },
    ],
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
    assert.match(html, /\bonclick="(?:<%=\s*svcCall\s*%>|addSvcCode\('<carlos:encode\b(?:[^<>]|<%(?:[^%]|%+[^%>])*%+>)*context="javaScriptAttribute"\/>'\))"/,
      `the Group ${index + 1} favourite does not add its code to the bill when ticked`);
  }
});

test('shouldEncodeTheCodeForAScriptAttribute_whenAGroupWritesItsHandlerInline', () => {
  // A handler written in the markup carries the code inside a quoted script string in an attribute.
  let inlineHandlers = 0;
  for (const html of favouriteCheckboxes()) {
    const inline = /onclick="addSvcCode\('(<carlos:encode\b(?:[^<>]|<%(?:[^%]|%+[^%>])*%+>)*\/>)'\)"/.exec(html);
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
