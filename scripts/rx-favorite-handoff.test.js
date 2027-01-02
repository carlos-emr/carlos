/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.join(__dirname, '..');
const jspRoot = path.join(root, 'src/main/webapp/WEB-INF/jsp/rx');
const jsp = require('./lib/read-rx-card-page')(path.join(jspRoot, 'SearchDrug3.jsp'), 'utf8');
const searchDrugJs = fs.readFileSync(path.join(root, 'src/main/webapp/js/rx/searchDrug.js'), 'utf8');
const patientContext = require('../src/main/webapp/share/javascript/rx-patient-context');
function slice(startMarker, endMarker) {
  const start = searchDrugJs.indexOf(startMarker);
  const end = searchDrugJs.indexOf(endMarker, start);
  assert.ok(start >= 0 && end > start);
  return searchDrugJs.slice(start, end);
}
function fixture() {
  const requests = [];
  const alerts = [];
  let restored = false;
  const context = {
    ctx: '/carlos', jsMsg: { requestRefused: 'Request refused' },
    alert(message) { alerts.push(message); }, renderRxStage() {}, beginInsertedCards() {},
    CarlosAjax: {
      updater(container, url, options) { requests.push({ container, url, options }); },
      request(url, options) { requests.push({ url, options }); },
    },
    checkFav() { assert.ok(restored, 'favorite started before existing cards were inserted'); context.useFav2('123'); },
    popForm2() { assert.fail('a refused reprint must not open a preview'); },
  };
  context.window = context;
  vm.runInNewContext([
    slice('    function iterateStash(', '    function rxPageSizeSelect('),
    slice('    function useFav2(', '    function calculateRxData('),
    slice('    function reportRefusedRequest(', '    function updateReRxStatusForPrescribedDrug('),
    slice('    function reprint2(', '    function deletePrescribe('),
  ].join('\n'), context);
  return { requests, alerts, context, restore() { restored = true; } };
}

function addFavoriteFixture(name, chartContext, drugName = 'Synthetic drug', cardName, pending = false) {
  const requests = [];
  const alerts = [];
  let suggestion;
  const scheduled = [];
  const card = { _rxCalculationPending: pending, querySelector() { return null; } };
  const revision = {value: 'reviewed-card'}, acknowledgement = {value: '1'};
  const rxPatientContext = patientContext.create('1001', chartContext);
  const ajax = { request(url, options) { requests.push({ url, options }); } };
  const context = {
    URLSearchParams,
    document: {getElementById(id) {
      if (id === 'set_42') return card;
      if (id === 'draftRevision_42') return revision;
      if (id === 'calculationAck_42') return acknowledgement;
      return id === 'drugName_42' && cardName !== undefined ? {dataset: {}, value: cardName} : null;
    }},
    jsMsg: {favoriteNameTooLong: 'Name is too long', requestRefused: 'Request refused'},
    alert(message) { alerts.push(message); },
    ctx: '/carlos', RxPatientContext: rxPatientContext,
    window: { CarlosAjax: ajax, RxPatientContext: rxPatientContext, setTimeout(callback) { scheduled.push(callback); }, prompt(message, proposed) { suggestion = proposed; return name; }, alert(value) { alerts.push(value); }, location: { href: '/carlos/rx/choosePatient?demographicNo=1001&rx2=true' } },
    CarlosAjax: ajax,
  };
  vm.runInNewContext(slice('    function reportRefusedRequest(', '    function reportRefusedDelete('), context);
  vm.runInNewContext(slice('    function addFav(', '    function setSearchedDrug('), context);
  context.addFav('42', drugName);
  return { requests, context, suggestion, alerts, card, revision, acknowledgement, scheduled };
}

test('adding a card favourite returns to the same patient prescribing page only after the save succeeds', () => {
  const f = addFavoriteFixture("O'Neil & favourite");
  assert.equal(f.requests.length, 1);
  const { url, options } = f.requests[0];
  assert.equal(url, '/carlos/rx/addFavorite');
  assert.equal(options.method, 'post');
  assert.equal(new URLSearchParams(options.parameters).get('favoriteName'), "O'Neil & favourite");
  assert.equal(new URLSearchParams(options.parameters).get('randomId'), '42');
  assert.equal(f.context.window.location.href, '/carlos/rx/choosePatient?demographicNo=1001&rx2=true');
  options.onSuccess({ status: 200 });
  assert.equal(f.context.window.location.href, '/carlos/rx/choosePatient?demographicNo=1001');
});

test('a staged favourite waits for the Min edit and sends the final acknowledged revision', () => {
  const f = addFavoriteFixture('Reviewed dose', null, 'Synthetic drug', null, true);
  assert.equal(f.requests.length, 0);
  f.card._rxCalculationPending = false;
  f.card._rxPendingPropertyEdits = {minimum_42() {}};
  f.scheduled.shift()();
  assert.equal(f.requests.length, 0);
  f.card._rxPendingPropertyEdits = {};
  f.acknowledgement.value = '3';
  f.scheduled.shift()();
  const body = new URLSearchParams(f.requests[0].options.parameters);
  assert.equal(body.get('draftRevision'), 'reviewed-card');
  assert.equal(body.get('calculationAck'), '3');
  const changed = addFavoriteFixture('Old draft', null, 'Synthetic drug', null, true);
  changed.card._rxCalculationPending = false;
  changed.revision.value = 'replaced-card';
  changed.scheduled.shift()();
  assert.equal(changed.requests.length, 0);
  assert.deepEqual(changed.alerts, ['Request refused']);
  assert.equal(changed.scheduled.length, 0);
});

test('adding a favourite returns to its prescribing page with the originating chart program context', () => {
  const f = addFavoriteFixture('Program favourite', 'originating-chart-context');
  f.requests[0].options.onSuccess({ status: 200 });
  const destination = new URL(f.context.window.location.href, 'https://emr.example');
  assert.equal(destination.origin, 'https://emr.example');
  assert.equal(destination.pathname, '/carlos/rx/choosePatient');
  assert.deepEqual(destination.searchParams.getAll('demographicNo'), ['1001']);
  assert.deepEqual(destination.searchParams.getAll('chartContext'), ['originating-chart-context']);
});

for (const name of [null, '']) {
  test(`a ${name === null ? 'cancelled' : 'blank'} favourite name sends no save and stays on the prescribing page`, () => {
    const f = addFavoriteFixture(name);
    assert.equal(f.requests.length, 0);
    assert.equal(f.context.window.location.href, '/carlos/rx/choosePatient?demographicNo=1001&rx2=true');
  });
}

test('the installed medication check observes the restore request actually issued by the prescribing page', () => {
  const { isStashRestore } = require('./rx-medication-preservation-playwright-checks');
  const f = fixture();
  f.context.iterateStash();
  const sent = f.requests[0];
  const response = (url, method = sent.options.method) => ({
    url: () => new URL(url, 'https://emr.example').href,
    request: () => ({ method: () => method, postData: () => sent.options.parameters }),
  });
  assert.equal(isStashRestore(response(sent.url)), true);
  assert.equal(isStashRestore(response('/carlos/rx/writeScript')), false);
  assert.equal(isStashRestore(response('/carlos/rx/writeScriptUpdateQuantity')), false);
  assert.equal(isStashRestore(response(sent.url, 'GET')), false);
});

test('favorite handoff waits until the initial stash response has been inserted', () => {
  const f = fixture();
  f.context.iterateStash();
  assert.equal(f.requests.length, 1);
  f.requests[0].options.onSuccess({ status: 200, responseText: 'existing cards' });
  assert.equal(f.requests.length, 1);
  f.restore();
  f.requests[0].options.onComplete({ status: 200 });
  assert.equal(f.requests.length, 2);
  assert.match(f.requests[1].url, /\/rx\/stageFavorite$/);
  assert.match(f.requests[1].options.parameters, /favoriteId=123&/);
  assert.doesNotMatch(jsp, /onload="checkFav\(\);/);
});

for (const status of [409, 500]) {
  test(`refused initial stash ${status} does not stage a favorite or append an error page`, () => {
    const f = fixture();
    f.context.iterateStash();
    const request = f.requests[0];
    assert.equal(request.container.success, 'rxText');
    assert.equal(request.container.failure, undefined);
    request.options.onFailure({ status });
    request.options.onComplete({ status });
    assert.equal(f.requests.length, 1);
    assert.deepEqual(f.alerts, ['Request refused']);
  });
}

test('favorite and reprint failures explain the refusal without changing the displayed draft', () => {
  const f = fixture();
  f.context.useFav2('123');
  assert.equal(f.requests[0].container.success, 'rxText');
  assert.equal(f.requests[0].container.failure, undefined);
  f.requests[0].options.onFailure({ status: 409 });
  f.context.reprint2('45');
  f.requests[1].options.onFailure({ status: 404 });
  assert.deepEqual(f.alerts, ['Request refused', 'Request refused']);
});

const sideMenuAssembler = fs.readFileSync(
  path.join(root, 'src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxSideMenuViewModelAssembler.java'), 'utf8');
for (const name of ['SideLinksEditFavorites2.jsp', 'SideLinksNoEditFavorites.jsp', 'SideLinksNoEditFavorites2.jsp']) {
  test(`${name} sends favorite handoff to the actual prescribing page`, () => {
    const source = fs.readFileSync(path.join(jspRoot, name), 'utf8');
    assert.match(source, /data-choose-favorite-base-url="\$\{carlos:forHtmlAttribute\(rxSideMenu\.chooseFavoriteBaseUrl\)\}"/);
    assert.match(sideMenuAssembler, /LocalAddress\.of\(carlosRx \? "\/carlosrx\/prescribe" : "\/rx\/choosePatient"\)\s*\.with\("demographicNo", demographicNo\)\s*\.with\("usefav", true\)\s*\+ "&favid=";/);
    assert.doesNotMatch(source, /\/rx\/searchDrug\?demographicNo=.*?&usefav=true/);
  });
}

// The controller has checked the right to the patient and loaded this one saved prescription.
test('the printed window shows only the prescription that the controller has loaded', () => {
  const assembler = fs.readFileSync(
    path.join(root, 'src/main/java/io/github/carlos_emr/carlos/prescript/web/RxViewScriptViewModelAssembler.java'), 'utf8');
  assert.match(assembler, /String scriptIdForFax = previewSnapshot == null \? "" : Objects\.toString\(previewSnapshot\.scriptId\(\), ""\);/);
  for (const edition of ['rx', 'carlosrx']) {
    const view = fs.readFileSync(path.join(jspRoot, '..', edition, 'ViewScript2.jsp'), 'utf8');
    assert.doesNotMatch(view, /getAttribute\("scriptId"\)|getParameter\("scriptId"\)/, edition);
  }
});

test('the favourite prompt uses the current card name after it has been edited', () => {
  const current = '💊'.repeat(50);
  const f = addFavoriteFixture(current, null, 'Old card name', current + ' more');
  assert.equal(f.suggestion, current);
  assert.equal(new URLSearchParams(f.requests[0].options.parameters).get('favoriteName'), current);
});

test('card favourites count Unicode characters and report a refused save on the current page', () => {
  const name = '💊'.repeat(50);
  const overlong = addFavoriteFixture(name + 'x', null, name + ' synthetic');
  assert.equal(overlong.suggestion, name);
  assert.equal(overlong.requests.length, 0);
  assert.deepEqual(overlong.alerts, ['Name is too long']);
  const valid = addFavoriteFixture(name, null, name);
  valid.requests[0].options.onFailure({status: 409});
  assert.deepEqual(valid.alerts, ['Request refused']);
  assert.match(valid.context.window.location.href, /rx2=true$/);
});
