/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const base = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/billing/CA/ON');
const form = fs.readFileSync(path.join(base, 'billingON.jsp'), 'utf8');
const review = fs.readFileSync(path.join(base, 'billingONReview.jsp'), 'utf8');

// Execute the actual JSP functions; replace localized text with inert test labels.
function functionSource(source, name) {
  const start = source.indexOf(`function ${name}(`);
  assert.ok(start >= 0, `Missing function ${name}`);
  const end = source.indexOf('\n        function ', start + 1);
  const endAtFourSpaces = source.indexOf('\n    function ', start + 1);
  const bounds = [end, endAtFourSpaces].filter(value => value > start);
  assert.ok(bounds.length, `No boundary after ${name}`);
  return source.slice(start, Math.min(...bounds)).trim()
    .replace(/\$\{carlos:forJavaScript\([^}]+\)\}/g, 'Validation message');
}
function load(source, names, context) {
  vm.createContext(context);
  for (const name of names) vm.runInContext(functionSource(source, name), context);
  return context;
}

test('service percent validates live named inputs, including previously empty boxes', () => {
  const fields = [{ value: '' }, { value: '' }];
  const context = load(form, ['checkServicePercent'], {
    jQuery(selector) {
      // The rendered inputs have names and no serviceAt IDs.
      assert.equal(selector, "input[name^='serviceAt']");
      return { each(fn) { for (const field of fields) if (fn.call(field) === false) break; } };
    },
  });
  for (const value of ['', '1', '0.5', '-0.5', '2.25']) {
    fields[1].value = value;
    assert.equal(context.checkServicePercent(), true, value);
  }
  for (const value of ['abc', 'NaN', '1.2.3', '0.5oops', '12345', '1E999999999']) {
    fields[1].value = value;
    assert.equal(context.checkServicePercent(), false, value);
  }
});

test('visit changes preserve hospital and nursing-home admission dates independent of option order', () => {
  const admission = { value: '2026-01-15' };
  const visit = { value: '02| Hospital' };
  const context = load(form.replaceAll('${carlos:forJavaScript(formModel.multisite.rmaEnabled)}', 'false'), ['updateDate'], {
    document: { forms: [{ xml_visittype: visit }], getElementById: () => admission },
  });
  for (const value of ['02| Hospital', '04| Nursing home']) {
    visit.value = value;
    context.updateDate();
    assert.equal(admission.value, '2026-01-15');
  }
  visit.value = '01| Outpatient';
  context.updateDate();
  assert.equal(admission.value, '');
});

test('RMA clinic numbers never retain a hospital or nursing-home admission date', () => {
  const admission = { value: '' };
  const clinic = { value: '' };
  const context = load(form.replaceAll('${carlos:forJavaScript(formModel.multisite.rmaEnabled)}', 'true'), ['updateDate'], {
    document: { forms: [{ xml_visittype: clinic }], getElementById: () => admission },
  });
  for (const value of ['02| Clinic A', '04| Clinic B', '01| Clinic C']) {
    admission.value = '2026-01-15';
    clinic.value = value;
    context.updateDate();
    assert.equal(admission.value, '', value);
  }
});

test('invalid reviews load and allow Back to Edit without a total field', () => {
  const context = load(review, ['showtotal', 'checkTotal'], {
    bClick: false, document: { getElementById: () => null }, alert: () => assert.fail('Unexpected alert'),
  });
  assert.doesNotThrow(() => context.showtotal());
  assert.equal(context.checkTotal(), true);
  context.bClick = true;
  assert.equal(context.checkTotal(), false, 'Missing totals must not authorize Save');
});

test('OHIP line edits preserve cents without private-payer total fields', () => {
  const fields = { total: { value: '0.00' } };
  const context = load(review, ['updateElement', 'calculateTotal', 'onTotalChanged'], {
    document: {
      getElementById: id => fields[id] || null,
      querySelectorAll: () => [{ value: '12.34' }, { value: '1.25' }],
    },
    alert: () => assert.fail('Unexpected alert'),
  });
  context.calculateTotal();
  assert.equal(fields.total.value, '13.59');
  fields.total.value = '12.34';
  assert.doesNotThrow(() => context.onTotalChanged());
  assert.equal(fields.total.value, '12.34');
});

test('private totals remain synchronized when their fields are present', () => {
  const fields = { total: { value: '0.00' }, gstBilledTotal: { value: '' }, stotal: { value: '' } };
  const context = load(review, ['updateElement', 'calculateTotal'], {
    document: { getElementById: id => fields[id], querySelectorAll: () => [{ value: '12.34' }] },
  });
  context.calculateTotal();
  for (const field of Object.values(fields)) assert.equal(field.value, '12.34');
});

test('percentage premium subtotal rounds half-cents up like the server', () => {
  const context = load(review, ['percentSubtotal'], {});
  const cases = [
    [['1.0050'], '1.01'], [['0.5025', '0.5025'], '1.01'], [['0.5750'], '0.58'], [['2.1350'], '2.14'],
    [['1.0049'], '1.00'], [['1.0051'], '1.01'], [['12'], '12.00'], [['-1.0050'], '-1.01'], [['abc'], null],
    [[], '0.00'], [['1.0050', 'x'], null], [['1.00501'], null],
  ];
  for (const [values, expected] of cases) {
    assert.equal(context.percentSubtotal(values), expected, JSON.stringify(values));
  }
});

test('percentage subtotal inputs are found by the total', () => {
  assert.ok(review.includes('id="percCodeSubtotal_${prow.rowIndex}" name="percCodeSubtotal_${prow.rowIndex}"'));
  assert.match(review, /id="percCodeSubtotal_\$\{prow\.rowIndex\}"[^>]*onBlur="calculateTotal\(\);"/);
  const fields = { total: { value: '0.00' }, gstBilledTotal: { value: '' }, stotal: { value: '' } };
  const context = load(review, ['updateElement', 'calculateTotal'], {
    document: {
      getElementById: id => fields[id],
      querySelectorAll: selector => {
        assert.equal(selector, "input[id^='percCodeSubtotal_']");
        return [{ value: '30.00' }, { value: '15.01' }];
      },
    },
  });
  context.calculateTotal();
  for (const field of Object.values(fields)) assert.equal(field.value, '45.01');
});

test('premium checkboxes total through calculateTotal', () => {
  const start = review.indexOf('function onCheckMaster');
  const end = review.indexOf('var ntotal', start);
  assert.ok(start >= 0 && end > start);
  const body = review.slice(start, end);
  assert.ok(body.includes('percentSubtotal('));
  assert.ok(body.includes('calculateTotal();'));
  assert.ok(!body.includes('Math.round'));
});

// Renders the JSP's onCheckMaster for the given handlers (the c:forEach over percJsHandlers) and
// runs it against fake form controls named as the page names them.
function premiumHandlerHarness(handlers, boxes, extraSubtotals = []) {
  const start = review.indexOf('function onCheckMaster() {');
  const end = review.indexOf('var ntotal', start);
  assert.ok(start >= 0 && end > start);
  const template = review.slice(start, end);
  const loop = /<c:forEach var="ph" items="\$\{reviewModel\.percJsHandlers\}">([\s\S]*?)<\/c:forEach>/.exec(template);
  assert.ok(loop, 'percJsHandlers loop not found');
  const rendered = handlers.map(h => loop[1]
    .replaceAll('${ph.iCheckNo}', String(h.n))
    .replaceAll('${carlos:forJavaScript(ph.min)}', h.min)
    .replaceAll('${carlos:forJavaScript(ph.max)}', h.max)).join('\n');
  const fn = template.replace(loop[0], rendered).trim().replace(/\}\s*$/, '}');
  const form = { total: { value: '0.00' } };
  const subtotals = [];
  for (const h of handlers) {
    form['percCode_' + h.n] = boxes[h.n];
    form['percCodeSubtotal_' + h.n] = { value: '0.00' };
    subtotals.push(form['percCodeSubtotal_' + h.n]);
  }
  const context = {
    document: {
      forms: [form],
      getElementById: id => (id === 'total' ? form.total : null),
      querySelectorAll: () => subtotals.concat(extraSubtotals),
    },
  };
  load(review, ['percentSubtotal', 'updateElement', 'calculateTotal'], context);
  vm.runInContext(fn, context);
  return { context, form };
}

test('premium checkbox handler sums only checked boxes and totals through the page', () => {
  // (a) a single checkbox is a bare element, not a list, and must not be counted twice
  let h = premiumHandlerHarness([{ n: 1, min: '0', max: '100' }], { 1: { checked: true, value: '1.0050' } });
  h.context.onCheckMaster();
  assert.equal(h.form.percCodeSubtotal_1.value, '1.01');
  assert.equal(h.form.total.value, '1.01');

  // (b) several boxes, only the checked ones are summed
  const list = [{ checked: true, value: '0.5025' }, { checked: false, value: '9.99' }, { checked: true, value: '0.5025' }];
  h = premiumHandlerHarness([{ n: 2, min: '0', max: '100' }], { 2: list });
  h.context.onCheckMaster();
  assert.equal(h.form.percCodeSubtotal_2.value, '1.01');
  list[0].checked = false;
  list[2].checked = false;
  h.context.onCheckMaster();
  assert.equal(h.form.percCodeSubtotal_2.value, '0.00');

  // (c) min and max clamp
  h = premiumHandlerHarness([{ n: 3, min: '5', max: '8' }], { 3: [{ checked: true, value: '2.00' }, { checked: false, value: '1' }] });
  h.context.onCheckMaster();
  assert.equal(Number(h.form.percCodeSubtotal_3.value), 5);
  h = premiumHandlerHarness([{ n: 3, min: '5', max: '8' }], { 3: [{ checked: true, value: '20.00' }, { checked: false, value: '1' }] });
  h.context.onCheckMaster();
  assert.equal(Number(h.form.percCodeSubtotal_3.value), 8);

  // (d) an unparseable fee gives 0.00 instead of NaN
  h = premiumHandlerHarness([{ n: 4, min: '0', max: '100' }], { 4: { checked: true, value: 'abc' } });
  h.context.onCheckMaster();
  assert.equal(h.form.percCodeSubtotal_4.value, '0.00');
  assert.equal(h.form.total.value, '0.00');

  // (e) the total includes the premium subtotal and an edited service subtotal
  h = premiumHandlerHarness([{ n: 5, min: '0', max: '100' }], { 5: { checked: true, value: '2.1350' } }, [{ value: '30.00' }]);
  h.context.onCheckMaster();
  assert.equal(h.form.percCodeSubtotal_5.value, '2.14');
  assert.equal(h.form.total.value, '32.14');
});

// ---- Task 8: bill entry checks, SLI echo, grid click, favourites header ----
function dateChecks(fields, alerts) {
  const formNoCif = form.replace(/<\/?c:if[^>]*>/g, '');
  const f = {
    xml_provider: { value: '999998' },
    xml_visittype: { options: [{ selected: false }, { selected: false }, { selected: false }] },
    xml_vdate: { value: '' }, service_date: { value: '' }, referralCode: { value: '' },
  };
  for (const [name, value] of Object.entries(fields)) f[name].value = value;
  return load(formNoCif, ['checkAllDates', 'checkServiceDate', 'isInteger'], {
    document: { forms: [f] }, alert: message => alerts.push(message),
  });
}

test('referral code is checked when a service date is set', () => {
  for (const [referral, expected] of [['12', false], ['123456', true], ['', true], ['12345a', false]]) {
    const alerts = [];
    const context = dateChecks({ service_date: '2026-01-15', referralCode: referral }, alerts);
    assert.equal(context.checkAllDates(), expected, referral);
    assert.deepEqual(alerts, expected ? [] : ['Wrong referral code!'], referral);
  }
});

test('service date is checked even when an admission date is set', () => {
  const alerts = [];
  const context = dateChecks({ xml_vdate: '2026-01-10', service_date: '2999-01-01' }, alerts);
  assert.equal(context.checkAllDates(), false);
  assert.match(alerts.join('|'), /Wrong year/);
});

test('an unselected provider and a missing admission date are still refused with their alerts', () => {
  let alerts = [];
  assert.equal(dateChecks({ xml_provider: '000000' }, alerts).checkAllDates(), false);
  assert.deepEqual(alerts, ['Please select a provider.']);
  alerts = [];
  const context = dateChecks({}, alerts);
  context.document.forms[0].xml_visittype.options[2].selected = true;
  assert.equal(context.checkAllDates(), false);
  assert.deepEqual(alerts, ['Need an admission date.']);
});

// ---- Hospital billing page 1 (billingShortcutPg1.js): the checks Next runs before it posts ----
const hospitalPage1 = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/billing/CA/ON/billingShortcutPg1.js'), 'utf8');
function hospitalChecks(fields, alerts) {
  const f = {
    billDate: { value: '2026-01-15\n' }, xml_vdate: { value: '2026-01-10' },
    serviceDate0: { value: 'A007A' }, serviceDate1: { value: '' }, serviceDate2: { value: '' },
    serviceDate3: { value: '' }, serviceDate4: { value: '' },
    dxCode: { value: '250' }, referralCode: { value: '' }, xml_provider: { value: '999998' },
    // The page opens on a hospital visit (option 2), which needs the admission date above.
    xml_visittype: { options: [{ selected: false }, { selected: false }, { selected: true }] },
    elements: [],
  };
  for (const [name, value] of Object.entries(fields)) f[name].value = value;
  const context = load(hospitalPage1, ['checkAllDates', 'checkServiceDate', 'isInteger', 'isServiceCode', 'isChecked'], {
    document: { forms: [f] }, alert: message => alerts.push(message),
  });
  return { context, form: f };
}
const FUTURE_DATE = 'Warning - Service/Admission Date is future dated!';

test('hospital billing page 1 checks every service date, beside an admission date or not', () => {
  for (const [admission, days, expected] of [
    ['2026-01-10', '2026-01-15\n2999-01-01\n', false],
    ['', '2026-01-15\n2999-01-01\n', false],
    ['2026-01-10', '2999-01-01\n2026-01-15\n', false],
    ['2999-01-01', '2026-01-15\n', false],
    ['2026-01-10', '2026-01-15\n2026-01-16\n', true],
  ]) {
    const alerts = [];
    const { context, form: f } = hospitalChecks({ xml_vdate: admission, billDate: days }, alerts);
    if (!admission) f.xml_visittype.options[2].selected = false;
    assert.equal(context.checkAllDates(), expected, `${admission} ${JSON.stringify(days)}`);
    assert.deepEqual(alerts, expected ? [] : [FUTURE_DATE], `${admission} ${JSON.stringify(days)}`);
  }
});

test('hospital billing page 1 checks the dx code and the referral number after the dates', () => {
  let alerts = [];
  assert.equal(hospitalChecks({ dxCode: '25A' }, alerts).context.checkAllDates(), false);
  assert.deepEqual(alerts, ['Wrong dx code!']);
  for (const [referral, expected] of [['12', false], ['12345', false], ['12345a', false], ['123456', true], ['', true]]) {
    alerts = [];
    assert.equal(hospitalChecks({ referralCode: referral }, alerts).context.checkAllDates(), expected, referral);
    assert.deepEqual(alerts, expected ? [] : ['Wrong referral code!'], referral);
  }
});

test('hospital billing page 1 reads every service code row in capitals', () => {
  const alerts = [];
  const { context, form: f } = hospitalChecks({ serviceDate0: 'a007a', serviceDate3: 'q123q', serviceDate4: 'e409a' }, alerts);
  assert.equal(context.checkAllDates(), true);
  assert.deepEqual(alerts, []);
  assert.deepEqual([0, 3, 4].map(row => f[`serviceDate${row}`].value), ['A007A', 'Q123Q', 'E409A']);
  for (const [row, message] of [[3, 'Wrong service code 4!'], [4, 'Wrong service code 5!']]) {
    const refused = [];
    assert.equal(hospitalChecks({ [`serviceDate${row}`]: 'a07a' }, refused).context.checkAllDates(), false, row);
    assert.deepEqual(refused, [message], row);
  }
});

test('service grid checkboxes keep their posted keys and use the guarded native click handler', () => {
  const blocks = form.match(/<input[^>]*name="xml_\$\{carlos:forHtmlAttribute\(entry\.serviceCode\)\}"[\s\S]*?\/>/g) || [];
  assert.equal(blocks.length, 3);
  for (const block of blocks) {
    assert.equal((block.match(/\bonclick\s*=/gi) || []).length, 1);
    assert.ok(block.includes('onclick="return activateGridCheckbox(event, this);"'));
    assert.match(block, /aria-label="\$\{carlos:forHtmlAttribute\(entry\.serviceCode\)\}"/);
  }
});

test('every service grid uses native non-submit buttons for its code and description', () => {
  const codes = form.match(/<button type="button" class="service-grid-button" data-service-code=[\s\S]*?<\/button>/g) || [];
  const descriptions = form.match(/<button type="button" class="service-grid-button service-grid-description"[\s\S]*?<\/button>/g) || [];
  assert.equal(codes.length, 3);
  assert.equal(descriptions.length, 3);
  for (const button of [...codes, ...descriptions]) {
    assert.doesNotMatch(button, /\bid\s*=/i);
    assert.ok(button.includes('onclick="activateGridButton(event, this);"'));
  }
  for (const button of codes) {
    assert.ok(button.includes('not formModel.visit.singleClickEnabled}">ondblclick="doubleClickGridCode(event, this);"'));
    assert.match(button, /data-service-code="\$\{carlos:forHtmlAttribute\(entry\.serviceCode\)\}"/);
  }
});

test('a repeated native checkbox click is cancelled before changing the grid counter or code slots', () => {
  const fields = { serviceCode0: { value: '' }, serviceCode1: { value: '' } };
  const grid = { dataset: { singleClick: 'true' }, elements: fields };
  const box = { form: grid, name: 'xml_A007A', checked: true };
  const updates = [];
  const context = load(form, ['activateGridCheckbox', 'addGridServiceCode', 'isRepeatedGridClick'], {
    refreshServicesChecked: item => updates.push(item.checked),
  });
  context.activateGridCheckbox({ detail: 1 }, box);
  box.checked = false; // Browsers tentatively toggle before the click callback.
  assert.equal(context.activateGridCheckbox({ detail: 2 }, box), false);
  assert.deepEqual(updates, [true]);
  assert.equal(fields.serviceCode0.value, 'A007A');
  assert.equal(fields.serviceCode1.value, '');
  context.activateGridCheckbox({ detail: 2 }, { form: grid, name: 'xml_A008A', checked: true });
  assert.deepEqual(updates, [true, true]);
  assert.equal(fields.serviceCode1.value, 'A008A');
});

test('every SLI option re-selects from the echoed value', () => {
  for (const code of ['HDS', 'HED', 'HIP', 'HOP', 'HRP', 'IHF', 'OFF', 'OTN', 'PDF', 'RTF']) {
    assert.ok(form.includes(`__sliEcho eq '${code}' ? 'selected' : ''`), code);
  }
});

test('favourites header has no inert help icon and the pen labels the Edit link', () => {
  assert.ok(!form.includes('fa-circle-question'));
  assert.match(form, /<a href="\$\{carlos:forHtmlAttribute\(pageContext\.request\.contextPath\)\}\/billing\/CA\/ON\/ViewBillingONFavourite"[^>]*>\s*<i class="fa-solid fa-pen-to-square" aria-hidden="true"><\/i>/);
});

test('Super Codes restore saved diagnoses independently of the twelve service rows', () => {
  const services = Array.from({ length: 12 }, (_, i) => [
    'A' + String(i + 1).padStart(3, '0') + 'A', String(i + 1), i % 2 ? '0.5' : '1',
  ]);
  const defaults = ['001', '002', '003'];
  const diagnoses = ['dxCode', 'dxCode1', 'dxCode2'];
  const columns = ['serviceCode', 'serviceUnit', 'serviceAt'];
  const elements = {};
  diagnoses.forEach((name, i) => { elements[name] = { defaultValue: defaults[i] }; });
  services.forEach((_, i) => {
    for (const column of columns) elements[column + i] = { value: '' };
  });
  const { changeCut } = load(form, ['changeCut'], {});
  const cases = [
    { saved: ['401', '250', '493'], expected: ['401', '250', '493'] },
    { saved: ['401'], expected: ['401', '', ''] },
    { saved: [], expected: defaults },
  ];
  for (const count of [12, 11, 10, 9]) {
    for (const { saved, expected } of cases) {
      const rows = services.slice(0, count);
      const value = [...rows.flat(), ...saved, ''].join('|');
      changeCut({ form: { elements }, value });
      assert.deepEqual(diagnoses.map(name => elements[name].value), expected,
        count + ' services with ' + saved.length + ' saved diagnoses');
      for (const i of services.keys()) {
        assert.deepEqual(columns.map(column => elements[column + i].value), rows[i] || ['', '', '']);
      }
    }
  }
});

test('the search for a referral doctor gets the whole name that was typed', () => {
  const consultant = fs.readFileSync(path.join(base, '../../../form/formConsultant.jsp'), 'utf8');
  const name = 'FAKE Smith & Jones #2 50%+é';
  const opened = [];
  const context = {
    billingContextPath: '/carlos',
    escape,
    document: { forms: [{ elements: { doctor: { value: name } } }] },
    rs: (window, address) => opened.push(new URL(address, 'http://carlos.invalid')),
  };
  load(form, ['referralScriptAttach2'], context);
  context.referralScriptAttach2('number', 'doctor');
  const start = consultant.indexOf('function search(');
  vm.runInContext(consultant.slice(start, consultant.indexOf('function start()', start))
    .replaceAll('<%= request.getContextPath() %>', '/carlos'), context);
  context.search('number', 'doctor', 'address', 'phone', 'fax');

  assert.equal(opened.length, 2);
  for (const address of opened) {
    assert.equal(address.pathname, '/carlos/billing/CA/ON/ViewSearchRefDoc');
    assert.equal(address.searchParams.get('keyword'), name);
    assert.equal(address.hash, '');
  }
});

test('the box above the changed fees ticks all of them, also when there is only one', () => {
  const upload = fs.readFileSync(path.join(base, 'ScheduleOfBenefitsUpload.jsp'), 'utf8');
  const start = upload.indexOf('function checkAll(');
  for (const count of [0, 1, 3]) {
    const boxes = Array.from({ length: count }, () => ({ name: 'change', checked: false }));
    // A form gives a single field of a name itself, and several of them as a list.
    const list = {
      checkA: { checked: true },
      ...(count > 0 && { change: count === 1 ? boxes[0] : boxes }),
      querySelectorAll: selector => (selector === 'input[name="change"]' ? boxes : []),
    };
    const context = vm.createContext({ document: { getElementById: id => (id === 'sbForm' ? list : null) } });
    vm.runInContext(upload.slice(start, upload.indexOf('</script>', start)), context);

    context.checkAll('sbForm');
    assert.deepEqual(boxes.map(box => box.checked), Array(count).fill(true));
    list.checkA.checked = false;
    context.checkAll('sbForm');
    assert.deepEqual(boxes.map(box => box.checked), Array(count).fill(false));
  }
});
