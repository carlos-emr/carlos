/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * resolveLaunchReferral, the consultation form's rule for which service and specialist a new
 * consultation opens with when the link that opened it names them.
 *
 * OSCAR's consultation page took `serviceId`, or `service` (a description) with `specialist`, and
 * installed eForms still send them: the Rourke Baby Record's "Community Resources" links are the
 * known caller. The function is plain JavaScript inside ConsultationFormRequest.jsp, so it is cut
 * out of the page and run here against directory data shaped like the page's two lookups.
 *
 * Run: node --test scripts/consultation-launch-referral.test.js
 */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const PAGE = path.join(__dirname, '..', 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'encounter',
  'oscarConsultationRequest', 'ConsultationFormRequest.jsp');
const SPECIALISTS_JS = path.join(__dirname, '..', 'src', 'main', 'webapp', 'js', 'encounter',
  'carlosConsultationFormSpecialists.js');
const ASSEMBLER = path.join(__dirname, '..', 'src', 'main', 'java', 'io', 'github', 'carlos_emr', 'carlos',
  'encounter', 'oscarConsultationRequest', 'pageUtil', 'CarlosConsultationFormRequestViewModelAssembler.java');
const page = fs.readFileSync(PAGE, 'utf8');
const specialistsJs = fs.readFileSync(SPECIALISTS_JS, 'utf8');
const assembler = fs.readFileSync(ASSEMBLER, 'utf8');

function sliceFunction(name, nextMarker) {
  const start = specialistsJs.indexOf(`function ${name}(`);
  const end = specialistsJs.indexOf(nextMarker, start);
  assert.ok(start >= 0 && end > start, `${name} must be present in carlosConsultationFormSpecialists.js`);
  const source = specialistsJs.slice(start, end);
  assert.doesNotMatch(source, /<%|\$\{/, `${name} must stay free of JSP so it can be tested here`);
  return source;
}

const resolveLaunchReferral = vm.runInNewContext(
  `${sliceFunction('resolveLaunchReferral', 'function preselectLaunchReferral(')}; resolveLaunchReferral`);

// The shapes that ConsultationLookupServices and ConsultationLookupAllSpecialists answer.
const services = [
  { serviceId: 53, serviceDesc: 'Cardiology' },
  { serviceId: 54, serviceDesc: 'Speech & Language' },
  { serviceId: 5, serviceDesc: 'Dermatology' },
];
const specialists = [
  { specId: 9001, name: 'FAKE-One, Ann', serviceIds: [53], serviceNames: ['Cardiology'] },
  { specId: 9002, name: 'FAKE-Two, Bo', serviceIds: [54, 5], serviceNames: ['Speech & Language', 'Dermatology'] },
  { specId: 9003, name: 'FAKE-Three, Cy', serviceIds: [], serviceNames: [] },
];

function resolve(launch) {
  const chosen = resolveLaunchReferral(launch, services, specialists);
  return {
    service: chosen.service ? chosen.service.serviceId : null,
    specialist: chosen.specialist ? chosen.specialist.specId : null,
  };
}

test('serviceId selects that service and no specialist', () => {
  assert.deepEqual(resolve({ serviceId: '54', serviceName: '', specialistId: '' }),
    { service: 54, specialist: null });
});

test('serviceId is matched whole, not as a prefix or a number-like string', () => {
  assert.deepEqual(resolve({ serviceId: '5', serviceName: '', specialistId: '' }),
    { service: 5, specialist: null });
  for (const serviceId of ['530', '05', '5.0', '5 OR 1=1', '-5']) {
    assert.deepEqual(resolve({ serviceId, serviceName: '', specialistId: '' }),
      { service: null, specialist: null }, serviceId);
  }
});

test('service description with specialist selects both, as the Rourke referral link sends them', () => {
  assert.deepEqual(resolve({ serviceId: '', serviceName: 'Speech & Language', specialistId: '9002' }),
    { service: 54, specialist: 9002 });
});

test('service description is matched whole, ignoring case and surrounding space', () => {
  assert.deepEqual(resolve({ serviceId: '', serviceName: '  speech & LANGUAGE ', specialistId: '' }),
    { service: 54, specialist: null });
  assert.deepEqual(resolve({ serviceId: '', serviceName: 'Speech', specialistId: '' }),
    { service: null, specialist: null });
});

test('serviceId wins over a description when a link sends both', () => {
  assert.deepEqual(resolve({ serviceId: '53', serviceName: 'Dermatology', specialistId: '' }),
    { service: 53, specialist: null });
});

test('a specialist who does not offer the named service is dropped, the service is kept', () => {
  assert.deepEqual(resolve({ serviceId: '', serviceName: 'Cardiology', specialistId: '9002' }),
    { service: 53, specialist: null });
});

test('a specialist is dropped with a named service that is not offered here', () => {
  assert.deepEqual(resolve({ serviceId: '', serviceName: 'Neurosurgery', specialistId: '9001' }),
    { service: null, specialist: null });
  assert.deepEqual(resolve({ serviceId: '999', serviceName: '', specialistId: '9001' }),
    { service: null, specialist: null });
});

test('a specialist named alone is selected when in the directory', () => {
  assert.deepEqual(resolve({ serviceId: '', serviceName: '', specialistId: '9003' }),
    { service: null, specialist: 9003 });
  assert.deepEqual(resolve({ serviceId: '', serviceName: '', specialistId: '4242' }),
    { service: null, specialist: null });
});

test('a link that names nothing selects nothing', () => {
  for (const launch of [
    { serviceId: '', serviceName: '', specialistId: '' },
    { serviceId: null, serviceName: undefined, specialistId: null },
    { serviceId: '   ', serviceName: '   ', specialistId: '  ' },
    {},
  ]) {
    assert.deepEqual(resolve(launch), { service: null, specialist: null });
  }
});

test('empty directories select nothing', () => {
  const chosen = resolveLaunchReferral({ serviceId: '54', serviceName: 'Cardiology', specialistId: '9001' }, [], []);
  assert.equal(chosen.service, null);
  assert.equal(chosen.specialist, null);
});

test('the page applies the launch values only to a new consultation opened by GET', () => {
  const start = assembler.indexOf('LaunchReferral launchReferral = null;');
  const end = assembler.indexOf('RetryLetterhead retryLetterhead', start);
  assert.ok(start > 0 && end > start, 'the assembler must build launchReferral');
  const block = assembler.slice(start, end);
  assert.match(block, /effectiveRequestId == null/);
  assert.match(block, /canWriteConsult/);
  assert.match(block, /"GET"\.equals\(request\.getMethod\(\)\)/);
  for (const parameter of ['serviceId', 'service', 'specialist']) {
    assert.match(block, new RegExp(`StringUtils\\.noNull\\(request\\.getParameter\\("${parameter}"\\)\\)`));
  }
  assert.equal((block.match(/request\.getParameter/g) || []).length, 3);
  assert.match(page, /data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/,
    'launchReferral reaches the script through JSON attribute encoding, never raw');
  assert.match(specialistsJs, /if \(settings\.launchReferral\) \{\s*preselectLaunchReferral\(settings\.launchReferral\);\s*\}/,
    'the consultation script must apply launchReferral when present');
});

// applySpecialistDetails with stand-ins for the page's pageJQuery, document and updateEFormLink.
function specialistDetailsPage(selectedSpecId) {
  const state = { selected: selectedSpecId, annotation: 'unchanged', eformLinks: [] };
  const context = {
    pageJQuery: (selector) => {
      assert.equal(selector, '#specialist');
      return { val: () => state.selected };
    },
    document: {
      getElementById: (id) => {
        assert.equal(id, 'annotation');
        return { set value(text) { state.annotation = text; } };
      },
    },
    updateEFormLink: (eformId) => state.eformLinks.push(eformId),
  };
  const apply = vm.runInNewContext(
    `${sliceFunction('applySpecialistDetails', 'function fetchSpecialistDetails(')}; applySpecialistDetails`, context);
  return { state, apply };
}

test('a specialist detail answer fills the instructions and eForm link of the chosen specialist', () => {
  const { state, apply } = specialistDetailsPage('9001');
  apply(9001, { annotation: 'Fax the referral', eformId: 12 });
  assert.equal(state.annotation, 'Fax the referral');
  assert.deepEqual(state.eformLinks, [12]);
});

test('a late answer for a specialist no longer chosen changes nothing', () => {
  for (const selected of ['9002', '']) {
    const { state, apply } = specialistDetailsPage(selected);
    apply(9001, { annotation: 'Stale instructions', eformId: 12 });
    assert.equal(state.annotation, 'unchanged');
    assert.deepEqual(state.eformLinks, []);
  }
});

test('the specialist detail request applies its answer through the selection check', () => {
  const fetchBody = sliceFunction('fetchSpecialistDetails', 'function onServiceSelected(');
  assert.match(fetchBody, /carlosPage\.send\(settings\.specialistDetailsUrl,\s*\{\s*id:\s*specId\s*\}\)[\s\S]*\.then\(\(xml\)\s*=>\s*applySpecialistDetails\(specId,\s*xml\)\)/);
  assert.doesNotMatch(fetchBody, /getElementById\('annotation'\)/);
  const selectedBody = sliceFunction('onSpecialistSelected', 'function resolveLaunchReferral(');
  assert.match(selectedBody, /fetchSpecialistDetails\(specData\.specId\);/);
  assert.doesNotMatch(selectedBody, /getElementById\('annotation'\)/);
});

test('a conflict restores the draft consultant and clears stale recipient details when unavailable', () => {
  const values = {'#service': '53'};
  const fields = {};
  const form = {
    allSpecialistsData: [{specId: 9012, name: 'Draft consultant', phone: 'phone B', fax: 'fax B', address: 'address B'}],
    pageJQuery: key => ({val(value) { if (value !== undefined) values[key] = value; return values[key]; }}),
    onServiceSelected() {
      for (const name of ['phone', 'fax', 'address']) fields[name] = '';
      values['#specialist'] = ''; values['#specialistInput'] = '';
    },
    onSpecialistSelected: choice => Object.assign(fields, {phone: choice.phone, fax: choice.fax, address: choice.address})
  };
  const restore = vm.runInNewContext(sliceFunction('restoreDraftConsultant', 'function initializeConsultation') + '; restoreDraftConsultant', form);
  Object.assign(fields, {phone: 'phone A', fax: 'fax A', address: 'address A'});
  restore('9012', 'Draft consultant unavailable');
  assert.equal(values['#specialist'], '9012');
  assert.equal(values['#specialistInput'], 'Draft consultant');
  assert.deepEqual(fields, {phone: 'phone B', fax: 'fax B', address: 'address B'});
  restore('9013', 'Draft consultant unavailable');
  assert.equal(values['#specialist'], '9013');
  assert.equal(values['#specialistInput'], 'Draft consultant unavailable (9013)');
  assert.deepEqual(fields, {phone: '', fax: '', address: ''});
});
