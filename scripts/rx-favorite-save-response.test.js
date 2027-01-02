/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const vm = require('node:vm');
const jsp = fs.readFileSync('src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp', 'utf8');
const assembler = fs.readFileSync('src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxEditFavoritesViewModelAssembler.java', 'utf8');
const script = fs.readFileSync('src/main/webapp/js/rx/editFavorites.js', 'utf8');

function harness(fetchResponse) {
  const values = { FavoriteId: '42', FavoriteName: "O'Neil & favorite", CustomName: 'Synthetic drug',
    TakeMin: '1', TakeMax: '1', FrequencyCode: 'OD', Duration: '7', DurationUnit: 'W',
    Quantity: '7', Repeat: '0', Nosubs: '', Prn: '', Special: 'Synthetic instructions' };
  const form = Object.fromEntries(Object.entries(values).map(([name, value]) => [`fld${name}3`, { value, checked: false }]));
  form.fldRepeat3.defaultValue = values.Repeat;
  form.customInstr3 = { checked: false };
  const banner = { style: { display: 'block' } }, requests = [], alerts = [], errors = [];
  const handlers = {};
  let startFn;
  const settings = {
    saveUrl: '/carlos/rx/saveFavorite',
    validateDuration: true,
    nameRequired: 'Please enter a favorite name.',
    takeMinInvalid: 'Incorrect entry in field Take Min.',
    takeMaxInvalid: 'Incorrect entry in field Take Max.',
    durationInvalid: 'Incorrect entry in field Duration.',
    quantityInvalid: 'Incorrect entry in field Quantity.',
    repeatInvalid: 'Incorrect entry in field Repeat.',
    serverErrorPrefix: 'Server Error ',
    saveFailed: 'An error occurred while saving. Please refresh and try again.',
  };
  const context = {
    URLSearchParams, alert: message => alerts.push(message), console: { error: message => errors.push(message) },
    window: {},
    carlosPage: {
      start(_name, fn) { startFn = fn; },
      on(type, map) { handlers[type] = map; },
    },
    document: { forms: { DispForm: form }, getElementById: id => {
      if (id === 'fldRepeat3') return form.fldRepeat3;
      assert.equal(id, 'saveSuccess_3');
      return banner;
    },
      querySelector: () => ({ value: 'synthetic-csrf' }) },
    fetch: (url, options) => { requests.push({ url, options }); return fetchResponse(); },
  };
  vm.runInNewContext(script, context);
  startFn({ dataset: { settings: JSON.stringify(settings) } });
  const formWithElements = form;
  formWithElements.elements = form;
  return {
    save: async () => {
      handlers.click['rx.editFavorites.save']({ dataset: { row: '3' } });
      await new Promise(resolve => setImmediate(resolve));
      await new Promise(resolve => setImmediate(resolve));
    },
    startSave: () => handlers.click['rx.editFavorites.save']({ dataset: { row: '3' } }),
    banner, requests, alerts, errors, form,
  };
}

test('renaming a favorite submits the selected frequency recorded outside the catalog', async () => {
  assert.match(jsp, /<c:forEach var="opt" items="\$\{fav\.frequencyOptions\}">\s*<option value="\$\{carlos:forHtmlAttribute\(opt\.value\)\}" \$\{opt\.selected \? 'selected="selected"' : ''\}><carlos:encode value="\$\{opt\.label\}"\/><\/option>/);
  assert.match(assembler, /boolean blank = savedFrequency == null \|\| savedFrequency\.isBlank\(\);\s*boolean catalogued = !blank && Arrays\.stream\(catalog\)[\s\S]*?else if \(!catalogued\)\s*\{\s*options\.add\(new RxEditFavoritesViewModel\.OptionItem\(savedFrequency, savedFrequency, true\)\);/);
  const s = harness(async () => ({status: 204, redirected: false, text: async () => ''}));
  s.form.fldFrequencyCode3.value = 'every other Tuesday';
  s.form.fldFavoriteName3.value = 'Renamed favorite';
  await s.save();
  assert.equal(new URLSearchParams(s.requests[0].options.body).get('frequencyCode'), 'every other Tuesday');
});

test('favorite save hides stale success and waits for response completion before showing saved', async () => {
  let finishBody, bodyReads = 0;
  const body = new Promise(resolve => { finishBody = resolve; });
  const s = harness(async () => ({ status: 204, redirected: false, text: () => { bodyReads++; return body; } }));
  s.startSave();
  assert.equal(s.banner.style.display, 'none');
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(bodyReads, 1);
  assert.equal(s.banner.style.display, 'none', 'headers alone do not establish completed success');
  const request = s.requests[0];
  assert.equal(request.options.method, 'post');
  assert.equal(request.options.headers['CSRF-TOKEN'], 'synthetic-csrf');
  assert.equal(new URLSearchParams(request.options.body).get('favoriteName'), "O'Neil & favorite");
  finishBody('');
  await new Promise(resolve => setImmediate(resolve));
  assert.equal(s.banner.style.display, 'block');
  assert.deepEqual(s.alerts, []);
});

for (const [status, redirected] of [[200, true], [200, false], [204, true], [400, false], [403, false], [404, false], [409, false], [500, false]]) {
  test(`favorite save rejects HTTP ${status}, redirected=${redirected}, without retaining prior success`, async () => {
    let consumed = false;
    const s = harness(async () => ({ status, redirected, text: async () => { consumed = true; return '<html>Not a save confirmation</html>'; } }));
    await s.save();
    assert.equal(consumed, true);
    assert.equal(s.banner.style.display, 'none');
    assert.deepEqual(s.alerts, [`Server Error ${status}`]);
  });
}

for (const failure of ['network', 'response body']) {
  test(`favorite ${failure} failure leaves a visible error and no stale saved banner`, async () => {
    const rejected = () => Promise.reject(new Error('synthetic transfer interruption'));
    const s = harness(failure === 'network' ? rejected : async () => ({ status: 204, redirected: false, text: rejected }));
    await s.save();
    assert.equal(s.banner.style.display, 'none');
    assert.equal(s.errors.length, 1);
    assert.deepEqual(s.alerts, ['An error occurred while saving. Please refresh and try again.']);
  });
}

test('invalid editing values hide prior saved confirmation without sending a request', async () => {
  const s = harness(() => { throw new Error('must not send'); });
  s.form.fldFavoriteName3.value = '';
  await s.save();
  assert.equal(s.banner.style.display, 'none');
  assert.equal(s.requests.length, 0);
  assert.deepEqual(s.alerts, ['Please enter a favorite name.']);
});

test('favorite editor refuses a new negative dose and will echo a recorded unspecified bound', async () => {
  const s = harness(async () => ({status: 204, redirected: false, text: async () => ''}));
  const min = s.form.fldTakeMin3;
  const max = s.form.fldTakeMax3;
  min.defaultValue = '1';
  max.defaultValue = '1';
  min.value = '-1';
  await s.save();
  assert.equal(s.requests.length, 0);

  min.defaultValue = '-1';
  min.value = '-5';
  await s.save();
  assert.equal(s.requests.length, 0);

  min.value = '-1.0';
  max.value = '2';
  await s.save();
  assert.equal(s.requests.length, 1);
  const body = new URLSearchParams(s.requests[0].options.body);
  assert.equal(body.get('takeMin'), '-1.0');
  assert.equal(body.get('takeMax'), '2');
  assert.equal(max.defaultValue, '2');

  await s.save();
  assert.equal(s.requests.length, 2, 'the saved spelling still represents the unspecified minimum');

  min.value = '1';
  await s.save();
  assert.equal(s.requests.length, 3);
  assert.equal(min.defaultValue, '1');

  min.value = '-1';
  await s.save();
  assert.equal(s.requests.length, 3, 'a later edit cannot restore the unspecified bound');
});

test('a package favourite can retain an unspecified duration for scheduled use', async () => {
  const page = harness(async () => ({status: 204, redirected: false, text: async () => ''}));
  page.form.fldDuration3.value = '';
  page.form.fldQuantity3.value = '1 inhaler';
  await page.save();
  assert.equal(page.requests.length, 1);
  const body = new URLSearchParams(page.requests[0].options.body);
  assert.equal(body.get('quantity'), '1 inhaler');
  assert.equal(body.get('quantityIncludesUnit'), 'true');
  assert.equal(body.get('duration'), '');
  assert.equal(body.get('durationUnit'), '');
  assert.deepEqual(page.alerts, []);
});

test('favorite editor submits a time-based supply with its unit and an empty course', async () => {
  const s = harness(async () => ({ status: 204, redirected: false, text: async () => '' }));
  s.form.fldDuration3.value = '';
  s.form.fldQuantity3.value = '1.5 weeks';
  await s.save();
  assert.deepEqual(s.alerts, []);
  const body = new URLSearchParams(s.requests[0].options.body);
  assert.equal(body.get('quantity'), '1.5 weeks');
  assert.equal(body.get('quantityIncludesUnit'), 'true');
  assert.equal(body.get('duration'), '');
  assert.equal(body.get('durationUnit'), '');
  assert.equal(s.banner.style.display, 'block');
  assert.ok(jsp.includes('value="${carlos:forHtmlAttribute(fav.quantityWithUnit)}"'));
  assert.ok(assembler.includes('fav.getQuantityWithUnit()'));
});

test('favorite editor refuses a nonnumeric supplied course', async () => {
  const s = harness(() => { throw new Error('must not send'); });
  s.form.fldDuration3.value = 'several';
  await s.save();
  assert.deepEqual(s.alerts, ['Incorrect entry in field Duration.']);
  assert.equal(s.requests.length, 0);
});

test('favorite editor distinguishes an absent repeat count from clearing a saved count', async () => {
  const s = harness(async () => ({ status: 204, redirected: false, text: async () => '' }));
  const repeat = s.form.fldRepeat3;
  repeat.value = '';
  await s.save();
  assert.equal(s.requests.length, 0);
  assert.deepEqual(s.alerts, ['Incorrect entry in field Repeat.']);

  repeat.defaultValue = '';
  await s.save();
  assert.equal(new URLSearchParams(s.requests.at(-1).options.body).get('repeat'), '');

  repeat.value = '0';
  await s.save();
  assert.equal(new URLSearchParams(s.requests.at(-1).options.body).get('repeat'), '0');
  assert.equal(repeat.defaultValue, '0');
  repeat.value = '';
  await s.save();
  assert.equal(s.requests.length, 2);
});
