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
  const field = () => ({ value: '', dataset: {} });
  const form = {
    service: codes.map((value) => ({ value, checked: false })),
    xml_other1: field(), xml_other2: field(), xml_other3: field(),
    xml_other1_unit: field(), xml_other2_unit: field(), xml_other3_unit: field(),
    xml_diagnostic_detail1: field(), xml_diagnostic_detail2: field(), xml_diagnostic_detail3: field(),
  };
  const alerts = [];
  const context = {
    document: { forms: [form] }, jsAssocCodes: [], trayAssocCodes: [], alert(text) { alerts.push(text); }, oscarLog() {},
  };
  vm.createContext(context);
  vm.runInContext(favouriteFunctions(), context);
  /** Ticks or unticks a favourite as the browser does: the box changes first, then its handler runs. */
  const click = (index, checked) => {
    form.service[index].checked = checked;
    context.addSvcCode(form.service[index].value, form.service[index]);
  };
  /** Editing the text box fires its actual input handler. Setting a prefilled value does not. */
  const edit = (row, code) => {
    const name = 'xml_other' + row;
    const tag = SOURCE.slice(SOURCE.indexOf('name="' + name + '"')).split('/>', 1)[0];
    const handler = /oninput="([^"]+)"/.exec(tag);
    assert.ok(handler, name + ' has an input handler');
    form[name].value = code;
    vm.runInContext('(function () { ' + handler[1] + ' })', context).call(form[name]);
    context.checkSelectedCodes();
  };
  const billed = () => [form.xml_other1.value, form.xml_other2.value, form.xml_other3.value];
  /** Run the Populate handler called by wcbForms.jsp, including its favourite checkbox updates. */
  const populate = (diagnosis, fee, extraFee) => {
    const start = SOURCE.indexOf('function addCodeToList(svcCode)');
    const end = SOURCE.indexOf('jQuery(document).ready(', start);
    assert.ok(start > 0 && end > start);
    vm.runInContext(SOURCE.slice(start, end), context);
    context.checkifSet(diagnosis, fee, extraFee);
  };
  return { form, context, alerts, click, edit, billed, populate };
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

test('shouldKeepTheSecondCode_whenTheCodeInTheFirstFieldIsUnticked', () => {
  const { form, context, click, billed } = billForm();
  context.jsAssocCodes = [['00100', '401'], ['00200', '250']];
  click(0, true);
  click(1, true);

  click(0, false);

  assert.deepEqual(billed(), ['', '00200', '']);
  assert.equal(form.xml_diagnostic_detail1.value, '');
  assert.equal(form.xml_diagnostic_detail2.value, '250');
  context.checkSelectedCodes();
  assert.equal(form.service[1].checked, true);
});

test('shouldRemoveTheTrayCodeWithItsService_whenTheServiceIsUnticked', () => {
  // A tray fee is only billed with the service it belongs to, whichever field holds that service.
  const first = billForm();
  first.context.trayAssocCodes = [['00100', 'T0100']];
  first.click(0, true);
  assert.deepEqual(first.billed(), ['00100', 'T0100', '']);
  first.click(0, false);
  assert.deepEqual(first.billed(), ['', '', '']);

  const second = billForm();
  second.context.trayAssocCodes = [['00200', 'T0200']];
  second.click(0, true);
  second.click(1, true);
  assert.deepEqual(second.billed(), ['00100', '00200', 'T0200']);
  second.click(1, false);
  assert.deepEqual(second.billed(), ['00100', '', '']);
});

test('shouldKeepTheThirdCode_whenATrayCodeHasNoFreeField', () => {
  const { form, context, alerts, click, billed } = billForm(['00100', '00200', '00300', '00400']);
  context.trayAssocCodes = [['00400', 'T0400']];
  click(0, true);
  click(1, true);
  click(2, true);
  click(1, false);

  click(3, true);

  assert.deepEqual(billed(), ['00100', '00400', '00300']);
  assert.deepEqual(alerts, ['There are already three service codes entered']);
  context.checkSelectedCodes();
  assert.deepEqual(form.service.map((box) => box.checked), [true, false, true, true]);
});

test('shouldWarnThatTheTrayCodeWasLeftOff_whenItsServiceTakesTheLastField', () => {
  const { context, alerts, click, billed } = billForm();
  context.trayAssocCodes = [['00300', 'T0300']];
  click(0, true);
  click(1, true);

  click(2, true);

  assert.deepEqual(billed(), ['00100', '00200', '00300']);
  assert.deepEqual(alerts, ['There are already three service codes entered']);
});

test('shouldUseTheFreeField_whenTheFieldAfterTheServiceIsTaken', () => {
  const { context, alerts, click, billed } = billForm();
  context.trayAssocCodes = [['00300', 'T0300']];
  click(0, true);
  click(1, true);
  click(0, false);

  click(2, true);
  assert.deepEqual(billed(), ['00300', '00200', 'T0300']);
  assert.deepEqual(alerts, []);

  click(2, false);
  assert.deepEqual(billed(), ['', '00200', '']);
});

test('shouldKeepTheTrayCodeOfAnotherService_whenBothShareOneTrayCode', () => {
  const { context, click, billed } = billForm();
  context.trayAssocCodes = [['00100', 'T0100'], ['00300', 'T0100']];
  click(0, true);
  click(2, true);
  assert.deepEqual(billed(), ['00100', 'T0100', '00300']);

  click(2, false);
  assert.deepEqual(billed(), ['00100', 'T0100', '']);
});

test('shouldKeepATickedTrayCode_whenAServiceWithThatTrayCodeIsUnticked', () => {
  // The tray code can be a favourite itself; its own tick keeps it on the bill.
  const { context, click, billed } = billForm(['T0100', '00100']);
  context.trayAssocCodes = [['00100', 'T0100']];
  click(0, true);
  click(1, true);
  assert.deepEqual(billed(), ['T0100', '00100', 'T0100']);

  click(1, false);
  assert.deepEqual(billed(), ['T0100', '', '']);
});

test('shouldRemoveEachTrayChargeWithItsOwnFavourite_inAnyRowAndUntickOrder', () => {
  for (const trayRow of [1, 2, 3]) {
    for (const trayFirst of [true, false]) {
      const { form, context, click, billed } = billForm(['00044', '00100', '00200', '00300']);
      context.trayAssocCodes = [['00100', '00044']];
      context.jsAssocCodes = [['00044', '250']];
      // Leave the independently selected tray in place after clearing the rows before it.
      const earlier = [2, 3].slice(0, trayRow - 1);
      earlier.forEach(index => click(index, true));
      click(0, true);
      earlier.forEach(index => click(index, false));
      const units = form['xml_other' + trayRow + '_unit'];
      const diagnosis = form['xml_diagnostic_detail' + trayRow];
      units.value = '2';
      const independent = billed();
      click(1, true);
      const automatic = billed();
      automatic[trayRow - 1] = '';
      assert.deepEqual(automatic.filter(Boolean), ['00100', '00044']);

      click(trayFirst ? 0 : 1, false);

      assert.deepEqual(billed(), trayFirst ? automatic : independent);
      assert.equal(units.value, trayFirst ? '' : '2');
      assert.equal(diagnosis.value, trayFirst ? '' : '250');
      click(trayFirst ? 1 : 0, false);
      assert.deepEqual(billed(), ['', '', '']);
      assert.equal(units.value, '');
    }
  }
});

test('shouldKeepASharedTrayUntilBothFavouritesAreUnticked_whenTheServiceWasTickedFirst', () => {
  for (const trayFirst of [true, false]) {
    const { context, click, billed } = billForm(['00044', '00100']);
    context.trayAssocCodes = [['00100', '00044']];
    click(1, true);
    click(0, true);
    assert.deepEqual(billed(), ['00100', '00044', '']);

    click(trayFirst ? 0 : 1, false);
    assert.deepEqual(billed(), [trayFirst ? '00100' : '', '00044', '']);
    click(trayFirst ? 1 : 0, false);
    assert.deepEqual(billed(), ['', '', '']);
  }
});

test('shouldRemoveTheSeparateTrayCharge_whenTheServiceWasClearedAndTickedAgain', () => {
  for (const byHand of [false, true]) {
    const { form, context, click, edit, billed } = billForm(['00044', '00100']);
    context.trayAssocCodes = [['00100', '00044']];
    click(1, true);
    click(0, true);
    form.xml_other2_unit.value = '2';
    if (byHand) edit(1, '');
    else click(1, false);
    click(1, true);
    assert.deepEqual(billed(), ['00100', '00044', '00044']);
    assert.equal(form.xml_other2_unit.value, '2');

    click(0, false);
    assert.deepEqual(billed(), ['00100', '', '00044']);
    assert.equal(form.xml_other2_unit.value, '');
    click(1, false);
    assert.deepEqual(billed(), ['', '', '']);
  }
});

test('shouldBillOneTrayUnit_whenReplacingAMultiUnitService', () => {
  const { form, context, click, billed } = billForm(['00100', '00200', '00300', '00400']);
  context.trayAssocCodes = [['00400', 'T0400']];
  click(0, true);
  click(1, true);
  click(2, true);
  form.xml_other3_unit.value = '3';
  click(0, false);
  click(2, false);
  click(3, true);
  assert.deepEqual(billed(), ['00400', '00200', 'T0400']);
  assert.equal(Number(form.xml_other3_unit.value || '1'), 1);
});

test('shouldClearOnlyTheRemovedUnits_whenAServiceAndItsTrayLeaveTheBill', () => {
  const { form, context, click, billed } = billForm();
  context.trayAssocCodes = [['00200', 'T0200']];
  click(0, true);
  click(1, true);
  form.xml_other1_unit.value = '2';
  form.xml_other2_unit.value = '3';
  form.xml_other3_unit.value = '4';

  click(1, false);
  assert.deepEqual(billed(), ['00100', '', '']);
  assert.equal(form.xml_other1_unit.value, '2');
  assert.equal(form.xml_other2_unit.value, '');
  assert.equal(form.xml_other3_unit.value, '');

  // A row can also have been emptied by hand, leaving a quantity behind.
  form.xml_other2_unit.value = '5';
  click(2, true);
  assert.deepEqual(billed(), ['00100', '00300', '']);
  assert.equal(form.xml_other2_unit.value, '');
});

test('shouldReuseTheTrayFee_whenReplacingAServiceClearedByHand', () => {
  for (const thirdCode of ['', '00200']) {
    const { form, context, alerts, click, billed } = billForm();
    context.trayAssocCodes = [['00100', '00044'], ['00300', '00044']];
    click(0, true);
    if (thirdCode) click(1, true);
    // Clearing the text box unticks its favourite on blur but leaves the associated tray.
    form.xml_other1.value = '';
    context.checkSelectedCodes();
    assert.deepEqual(billed(), ['', '00044', thirdCode]);

    click(2, true);

    // BillingBillingManager.getDups2 sums the units of repeated codes.
    assert.deepEqual(billed(), ['00300', '00044', thirdCode]);
    assert.deepEqual(alerts, []);
    click(2, false);
    assert.deepEqual(billed(), ['', '', thirdCode]);
  }
});

test('shouldKeepManualAndPrefilledTrayUnits_whenAFavouriteUsesTheSameFee', () => {
  for (const [row, code] of [[1, '00044'], [2, '00044'], [3, ' 00044 ']]) {
    const { form, context, alerts, click, edit, billed } = billForm();
    context.trayAssocCodes = [['00100', '00044']];
    if (row === 2) form.xml_other2.value = code; // Prefilled by the JSP.
    else edit(row, code);
    const units = form['xml_other' + row + '_unit'];
    units.value = '2';
    const before = billed();

    click(0, true);
    assert.deepEqual(billed().filter(Boolean).map(value => value.trim()).sort(), ['00044', '00100']);
    assert.equal(units.value, '2');
    assert.deepEqual(alerts, []);
    click(0, false);
    assert.deepEqual(billed(), before);
    assert.equal(units.value, '2');
  }
});

test('shouldKeepAFormerAutomaticTray_whenItsCodeWasReenteredByHand', () => {
  const { form, context, click, edit, billed } = billForm();
  context.trayAssocCodes = [['00100', '00044']];
  click(0, true);
  assert.deepEqual(billed(), ['00100', '00044', '']);
  edit(2, '');
  edit(2, '00044');
  form.xml_other2_unit.value = '3';

  click(0, false);
  assert.deepEqual(billed(), ['', '00044', '']);
  assert.equal(form.xml_other2_unit.value, '3');
});

test('shouldKeepAManualTrayInUse_whenItsFavouriteIsTickedAndUntickedAfterTheService', () => {
  for (const row of [1, 2, 3]) {
    const { form, context, alerts, click, edit, billed } = billForm(['00044', '00100']);
    context.trayAssocCodes = [['00100', '00044']];
    if (row === 2) form.xml_other2.value = '00044'; // prefilled
    else edit(row, row === 3 ? ' 00044 ' : '00044');
    const units = form['xml_other' + row + '_unit'];
    units.value = '2';
    const before = billed();
    for (let i = 0; i < 2; i++) {
      click(1, true);
      const shared = billed();
      assert.deepEqual(shared.filter(Boolean).map(code => code.trim()).sort(), ['00044', '00100']);
      click(0, true);
      click(0, false);
      assert.deepEqual(billed(), shared);
      assert.equal(units.value, '2');
      click(1, false);
      assert.deepEqual(billed(), before);
      assert.equal(units.value, '2');
    }
    assert.deepEqual(alerts, []);
  }
});

test('shouldRemoveAnIndependentlyTickedTray_whenTheBillWasTooFullForAnAutomaticOne', () => {
  const { context, alerts, click, billed } = billForm(['00044', '00100', '00200']);
  context.trayAssocCodes = [['00100', '00044']];
  click(0, true);
  click(2, true);
  click(1, true);
  assert.equal(alerts.length, 1);
  click(0, false);
  click(1, false);
  assert.deepEqual(billed(), ['', '00200', '']);
});

test('shouldRemoveTheTrayTickedByWcbPopulate_whenBothFavouritesAreUntickedInEitherOrder', () => {
  for (const trayFirst of [true, false]) {
    const { form, context, alerts, click, billed, populate } = billForm(['19940', '00044', '00100']);
    context.trayAssocCodes = [['00100', '00044']];
    populate('250', '19940', '00044');
    assert.deepEqual(billed(), ['19940', '00044', '']);
    assert.deepEqual(form.service.map(box => box.checked), [true, true, false]);
    form.xml_other2_unit.value = '2';
    click(2, true);
    assert.equal(alerts.length, 1, 'the automatic tray needs a fourth row');
    click(trayFirst ? 1 : 2, false);
    assert.deepEqual(billed(), trayFirst ? ['19940', '', '00100'] : ['19940', '00044', '']);
    assert.equal(form.xml_other2_unit.value, trayFirst ? '' : '2');
    click(trayFirst ? 2 : 1, false);
    assert.deepEqual(billed(), ['19940', '', '']);
    assert.deepEqual(form.service.map(box => box.checked), [true, false, false]);
    assert.equal(form.xml_diagnostic_detail1.value, '250');
    assert.equal(form.xml_other2_unit.value, '');
  }
});

test('shouldKeepTheTrayPopulatedWithoutACheckbox_whenItsServiceIsUnticked', () => {
  const { form, context, alerts, click, billed, populate } = billForm(['19940', '00100']);
  context.trayAssocCodes = [['00100', '00044']];
  populate('250', '19940', '00044');
  form.xml_other2_unit.value = '2';
  click(1, true);
  assert.deepEqual(alerts, []);
  click(1, false);
  assert.deepEqual(billed(), ['19940', '00044', '']);
  assert.equal(form.xml_other2_unit.value, '2');
});

test('shouldRecogniseTheExistingFee_whenTheTypedTrayHasSurroundingSpaces', () => {
  const { form, context, click, edit, billed } = billForm(['00044', '00100']);
  context.trayAssocCodes = [['00100', '00044']];
  edit(1, ' 00044 ');
  form.xml_other1_unit.value = '2';
  click(0, true);
  assert.deepEqual(billed(), [' 00044 ', '', '']);
  click(1, true);
  click(1, false);
  assert.deepEqual(billed(), [' 00044 ', '', '']);
  assert.equal(form.xml_other1_unit.value, '2');
  click(0, false);
  assert.deepEqual(billed(), ['', '', '']);
});

test('shouldKeepTheReplacementFee_whenAnotherFavouriteUsesTheEditedTrayRow', () => {
  for (const byHand of [true, false]) {
    const { form, context, alerts, click, edit, billed } = billForm();
    context.trayAssocCodes = [['00100', '00044'], ['00300', '00045']];
    click(0, true);
    if (byHand) edit(2, '00045');
    else form.xml_other2.value = '00045'; // The code search popup sets value without an input event.
    form.xml_other2_unit.value = '2';
    click(2, true);
    assert.deepEqual(billed(), ['00100', '00045', '00300']);
    assert.deepEqual(alerts, []);

    click(0, false);
    click(2, false);
    assert.deepEqual(billed(), ['', '00045', '']);
    assert.equal(form.xml_other2_unit.value, '2');
  }
});

test('shouldRemoveOnlyTheAutomaticTray_whenAnotherRowHasTheSameFee', () => {
  const { form, context, click, edit, billed } = billForm();
  context.trayAssocCodes = [['00100', '00044']];
  click(0, true);
  edit(3, '00044');
  form.xml_other3_unit.value = '2';

  click(0, false);
  assert.deepEqual(billed(), ['', '', '00044']);
  assert.equal(form.xml_other3_unit.value, '2');
});
