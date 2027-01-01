/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/demographic/demographicsearch2apptresults.jsp'), 'utf8');
function loadPicker(kind, { dataset, opener, form, forms = { namedItem: name => (name === 'addform' ? form : null) } }) {
  const script = fs.readFileSync(path.join(__dirname,
    `../src/main/webapp/js/demographic/demographicsearch2${kind}results.js`), 'utf8');
  let starter;
  const clicks = {};
  let closed = false;
  const context = {
    window: {
      carlosPage: {
        opener: () => opener,
        start(_name, fn) { starter = fn; },
        on(type, map) { if (type === 'click') Object.assign(clicks, map); },
      },
    },
    document: { forms },
    self: { close() { closed = true; } },
  };
  vm.runInNewContext(script, context);
  assert.equal(typeof starter, 'function');
  starter({ dataset });
  return { clicks, wasClosed: () => closed };
}
function rowControl(dataset) {
  return { closest: () => ({ dataset }) };
}
for (const kind of ['appt', 'report']) {
  const picker = fs.readFileSync(path.join(__dirname,
    `../src/main/webapp/WEB-INF/jsp/demographic/demographicsearch2${kind}results.jsp`), 'utf8');
  const action = kind === 'appt' ? 'picker.select-row' : 'report-picker.select-row';
  assert.match(picker, new RegExp(`data-on-click="${action.replaceAll('.', '\\.')}"`));
  assert.match(picker, /data-caisi="\$\{picker\.caisi \? 'true' : 'false'\}"/);
  assert.match(picker, /data-form-name="\$\{carlos:forHtmlAttribute\(picker\.formName\)\}"/);
  assert.match(picker, /data-element-name="\$\{carlos:forHtmlAttribute\(picker\.elementName\)\}"/);
  assert.match(picker, /data-element-id="\$\{carlos:forHtmlAttribute\(picker\.elementId\)\}"/);
  for (const [last, first, expected] of [
    ['O%27Neil', 'Anne%20Marie', "O'Neil,Anne Marie"],
    ['A%26B', 'Fran%C3%A7ois', 'A&B,François'],
    ['Percent%2520', 'Plain', 'Percent%20,Plain'],
  ]) {
    test(`${kind} patient picker returns decoded display text for ${last}`, () => {
      const elements = {contactName: {value: ''}, contactId: {value: ''}};
      const { clicks, wasClosed } = loadPicker(kind, {
        dataset: { caisi: 'true', formName: 'contactForm', elementName: 'contactName', elementId: 'contactId' },
        opener: { document: { contactForm: { elements } } },
      });
      clicks[action](rowControl({ demographicNo: '123', lastName: last, firstName: first, chartNo: '', messageId: '', doctorNo: '' }), { target: null });
      assert.equal(elements.contactName.value, expected);
      assert.equal(elements.contactId.value, '123');
      assert.equal(wasClosed(), true);
    });
  }
}

test('clicking a patient row works without a demographic field on the search form', () => {
  assert.match(jsp, /data-on-click="picker\.select-row"/);
  assert.match(jsp, /data-demographic-no="\$\{carlos:forHtmlAttribute\(row\.demographicNo\)\}"/);
  assert.match(jsp, /data-last-name="\$\{carlos:forHtmlAttribute\(row\.encodedLastName\)\}"/);
  assert.match(jsp, /data-first-name="\$\{carlos:forHtmlAttribute\(row\.encodedFirstName\)\}"/);
  const elements = { contactName: { value: '' }, contactId: { value: '' } };
  const { clicks, wasClosed } = loadPicker('appt', {
    dataset: { caisi: 'true', formName: 'contactForm', elementName: 'contactName', elementId: 'contactId' },
    opener: { document: { contactForm: { elements } } },
    forms: [{}],
  });
  clicks['picker.select-row'](
    rowControl({ demographicNo: '123', lastName: 'O%27Neil', firstName: 'Anne', chartNo: '', messageId: '', doctorNo: '' }),
    { target: { closest: () => null } },
  );
  assert.equal(elements.contactId.value, '123');
  assert.equal(elements.contactName.value, "O'Neil,Anne");
  assert.equal(wasClosed(), true);
});

for (const kind of ['appt', 'report']) {
  const action = kind === 'appt' ? 'picker.select-row' : 'report-picker.select-row';
  for (const [last, first, chart] of [
    ["O'Neil & Son", 'François Anne', 'A&B + %20'],
    ['Percent%20', '雪', 'C/123'],
  ]) {
    test(`${kind} picker carries decoded names and chart numbers in form fields`, () => {
      const fields = new Map();
      let submitted = 0;
      const form = { action: '', elements: { namedItem(key) {
        if (!fields.has(key)) fields.set(key, { value: '' });
        return fields.get(key);
      } }, submit() { submitted++; } };
      const { clicks } = loadPicker(kind, {
        dataset: { originalPage: '/carlos/appointment/addappointment', caisi: 'false' },
        form,
      });
      clicks[action](rowControl({
        demographicNo: '123',
        lastName: encodeURIComponent(last),
        firstName: encodeURIComponent(first),
        chartNo: encodeURIComponent(chart),
        messageId: 'msg&1',
        doctorNo: '999998',
      }), { target: null });
      assert.equal(form.action, '/carlos/appointment/addappointment');
      assert.equal(submitted, 1);
      assert.equal(fields.get('demographic_no').value, '123');
      assert.equal(fields.get('chart_no').value, chart);
      if (kind === 'appt') {
        assert.equal(fields.get('name').value, `${last},${first}`);
        assert.equal(fields.get('messageID').value, 'msg&1');
        assert.equal(fields.get('doctor_no').value, '999998');
      } else {
        assert.equal(fields.get('lastNameParam').value, last);
        assert.equal(fields.get('firstNameParam').value, first);
        assert.equal(fields.get('demographicNoParam').value, '123');
      }
    });
  }
}

test('contact-lifecycle locates a result row by the pick button the picker actually renders', () => {
  // The browser check filters rows by the per-row button that carries the patient
  // number. When #3985 renamed that button, the check kept the old name and timed
  // out on a picker that worked (issue #3682). Pin the two to each other.
  const rowButton = jsp.match(/<td class="demoId">\s*<input type="button"[^>]*\bname="([^"]+)"\s+value="\$\{carlos:forHtmlAttribute\(row\.demographicNo\)\}"/);
  assert(rowButton, 'demographicsearch2apptresults.jsp no longer renders a per-row pick button with the patient number');
  const check = fs.readFileSync(path.join(__dirname, 'contact-lifecycle-playwright-checks.js'), 'utf8');
  const located = check.match(/patientSearch\.locator\(`input\[name="([^"]+)"\]\[value="\$\{related\}"\](?:,[^`]*)?`\)/);
  assert(located, 'contact-lifecycle no longer selects the related patient by its row button');
  assert.equal(located[1], rowButton[1]);
  assert.notEqual(rowButton[1], 'demographic_no',
    'a row control named demographic_no collides with the picker form\'s hidden demographic_no field');
});
