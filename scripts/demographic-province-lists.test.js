/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Source tests for the two province lists of the master record edit page
 * (WEB-INF/jsp/demographic/edit.jsp, issue #6986) and of the registration page (add.jsp).
 *
 * With iso3166.2.enabled the lists hold ISO 3166-2 codes (CA-BC). A record can hold a bare
 * Canadian code (BC, as OSCAR 19 and the CDS import store it), OT, US or nothing. The page
 * started every such record on Ontario, and the save stores whatever the list shows, so saving
 * a record for any reason turned its province into CA-ON.
 *
 * The page script is taken from the JSP unchanged, with the three server-written values put in,
 * and run against a small model of the four selects and of the /demographicSupport answers.
 *
 * Run with:
 *   node --test scripts/demographic-province-lists.test.js
 */

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '..');
const PAGE = fs.readFileSync(path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'demographic', 'edit.jsp'), 'utf8');
const ADD_PAGE = fs.readFileSync(path.join(ROOT, 'src', 'main', 'webapp', 'WEB-INF', 'jsp', 'demographic', 'add.jsp'), 'utf8');
const ISO = JSON.parse(fs.readFileSync(path.join(ROOT, 'src', 'main', 'resources', 'iso-3166-2.json'), 'utf8'));

function pageScript() {
  return ['province-lists', 'record-provinces'].map(name => {
    assert.ok(PAGE.includes(`/js/demographic/${name}.js`));
    return fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/demographic', name + '.js'), 'utf8');
  }).join('\n');
}

/** The province scripts the registration page links, in its order. */
function registrationScript() {
  return [...ADD_PAGE.matchAll(/\/js\/demographic\/(province-lists|registration)\.js/g)]
    .map(([file]) => fs.readFileSync(path.join(ROOT, 'src/main/webapp', file), 'utf8')).join('\n');
}

/** A select as jQuery's val() treats it: no matching option leaves nothing selected. */
function select() {
  return { options: [], selected: null, handlers: {} };
}

/**
 * Opens the page for a record and runs its start-up.
 *
 * @param record the stored province values and the configured default
 * @param failing which /demographicSupport requests fail: 'countries', 'provinces' or neither
 * @param registration whether to run the registration page instead of the edit page
 */
function openPage(record, failing = '', registration = false) {
  const fields = {
    '#country': select(), '#province': select(),
    '#residentialCountry': select(), '#residentialProvince': select(),
  };
  const postal = { dataset: {} };
  const ready = [];

  const jQuery = (target) => {
    if (target === '<option>') {
      const option = { label: '', value: '' };
      return { option, text(label) { option.label = label; return this; }, attr(name, value) { option[name] = value; return this; } };
    }
    if (typeof target !== 'string') {
      return { ready(callback) { ready.push(callback); } };
    }
    const field = fields[target];
    assert.ok(field, `the page script used ${target}, which this test does not model`);
    return {
      on(event, handler) { field.handlers[event] = handler; return this; },
      empty() { field.options = []; field.selected = null; return this; },
      append(built) {
        field.options.push(built.option);
        // A browser shows the first option of a list that has no selected one.
        if (field.options.length === 1) { field.selected = built.option.value; }
        return this;
      },
      val(value) {
        if (value === undefined) { return field.selected; }
        field.selected = field.options.some((option) => option.value === value) ? value : null;
        return this;
      },
    };
  };
  jQuery.each = (items, callback) => items.forEach((item, index) => callback(index, item));
  jQuery.ajax = (request) => {
    assert.equal(request.url, '/carlos/demographicSupport');
    const data = typeof request.data === 'string' ? Object.fromEntries(new URLSearchParams(request.data)) : request.data;
    assert.equal(data.method, 'getCountryAndProvinceCodes');
    const country = data.country;
    if (country === '') { request.success([]); return; }
    if ((country === undefined && failing === 'countries') || (country !== undefined && failing === 'provinces')) {
      request.error({}, 'error', 'Service Unavailable');
      return;
    }
    if (country === undefined) {
      request.success(Object.keys(ISO).map((code) => ({ value: code, label: ISO[code].name })));
      return;
    }
    // The server answers an unknown country with an error page.
    if (!ISO[country]) { request.error({}, 'error', 'Internal Server Error'); return; }
    const divisions = ISO[country].divisions;
    request.success(Object.keys(divisions).map((code) => ({ value: code, label: divisions[code] })));
  };

  const context = {
    jQuery, document: {
      getElementById: id => ({dataset: {
        phonePostback: record.postback?.[id], labProvince: id === 'province' ? record.labProvince : undefined,
      }}),
      updatedelete: { postal }, currentScript: { dataset: {
      ...record, isoEnabled: 'true', defaultProvince: record.configuredDefault, contextPath: '/carlos',
    } } },
    console: { log() {}, error() {} },
  };
  vm.createContext(context);
  const script = registration ? registrationScript() : pageScript();
  vm.runInContext(script, context);
  ready.forEach((callback) => callback());

  /** What a save would post for a select: the value of its selected option. */
  const posted = (selector) => fields[selector].selected;
  return { fields, postal, context, posted };
}

const record = (province, residentialProvince = '', configuredDefault = '') =>
  ({ province, residentialProvince, configuredDefault });

test('phone error restores the submitted provinces even if a default is configured', () => {
  const stored = record('CA-ON', 'CA-QC', 'CA-ON');
  const postback = {country: 'CA', province: 'CA-BC', residentialCountry: 'CA', residentialProvince: 'CA-AB'};
  for (const registration of [false, true]) {
    const page = openPage({...stored, postback}, '', registration);
    assert.equal(page.posted('#province'), 'CA-BC');
    assert.equal(page.posted('#residentialProvince'), 'CA-AB');
    const cleared = openPage({...stored, postback: {...postback, province: '', residentialProvince: ''}}, '', registration);
    // A missing selection (null) would omit the parameter on resubmission.
    assert.equal(cleared.posted('#province'), '');
    assert.equal(cleared.posted('#residentialProvince'), '');
    page.fields['#country'].selected = '';
    page.fields['#country'].handlers.change();
    assert.equal(page.posted('#province'), '');
  }
});

for (const [stored, expected] of [['BC', 'CA-BC'], ['AB', 'CA-AB'], ['QC', 'CA-QC'], ['ON', 'CA-ON'], ['bc', 'CA-BC'], ['YT', 'CA-YT']]) {
  test(`shouldStartOnTheSameProvince_whenTheRecordHoldsTheBareCode ${stored}`, () => {
    const page = openPage(record(stored, stored));

    assert.equal(page.posted('#country'), 'CA');
    assert.equal(page.posted('#province'), expected);
    assert.equal(page.posted('#residentialCountry'), 'CA');
    assert.equal(page.posted('#residentialProvince'), expected);
    assert.equal(page.postal.dataset.originalProvince, expected);
  });
}

for (const stored of ['CA-BC', 'CA-NL', 'US-NY', 'GB-ENG']) {
  test(`shouldStartOnTheStoredCode_whenTheRecordHoldsTheIsoCode ${stored}`, () => {
    const page = openPage(record(stored, stored));

    assert.equal(page.posted('#country'), stored.split('-')[0]);
    assert.equal(page.posted('#province'), stored);
    assert.equal(page.posted('#residentialProvince'), stored);
  });
}

for (const stored of ['OT', 'US', 'PQ', 'Other', 'US-CZ', 'XX-YY']) {
  test(`shouldKeepTheStoredValue_whenNoListHasIt ${stored}`, () => {
    // OT and US come from the older list, PQ and US-CZ from older data, XX-YY names no country.
    const page = openPage(record(stored, stored));

    assert.equal(page.posted('#province'), stored);
    assert.equal(page.posted('#residentialProvince'), stored);
    assert.equal(page.postal.dataset.originalProvince, stored);
  });
}

test('shouldLeaveTheProvinceBlank_whenTheRecordHoldsNoneAndNoDefaultIsConfigured', () => {
  const page = openPage(record('', ''));

  // A blank option, so the save posts an empty province and not a missing one.
  assert.equal(page.posted('#province'), '');
  assert.equal(page.posted('#residentialProvince'), '');
  assert.equal(page.posted('#country'), '');
  assert.equal(page.postal.dataset.originalProvince, '');
});

test('shouldUseTheConfiguredDefault_whenTheRecordHoldsNoProvince', () => {
  const page = openPage(record('', '', 'BC'));

  assert.equal(page.posted('#province'), 'CA-BC');
  assert.equal(page.posted('#residentialProvince'), 'CA-BC');
});

for (const [site, country, expected] of [['BC', 'CA', 'CA-BC'], ['ON', 'CA', 'CA-ON'], ['CA-AB', 'CA', 'CA-AB'],
  ['US-WA', 'US', 'US-WA'], ['OT', '', ''], ['', '', '']]) {
  test(`shouldStartARegistrationOnTheClinicsProvince_whenTheServerSends "${site}"`, () => {
    const page = openPage(record('', '', site), '', true);

    assert.equal(page.posted('#country'), country);
    assert.equal(page.posted('#province'), expected);
    assert.equal(page.posted('#residentialCountry'), country);
    assert.equal(page.posted('#residentialProvince'), expected);
  });
}

for (const [reported, expected] of [['QC', 'CA-QC'], [' qc ', 'CA-QC'], ['CA-QC', 'CA-QC'], ['', 'CA-ON'], ['NY', 'CA-ON'],
  ['Quebec', 'CA-ON'], ['CA-ZZ', 'CA-ON'], ['OT', 'CA-ON']]) {
  test(`shouldStartTheMailingProvinceOnTheLaboratorysOne_whenItReports "${reported}"`, () => {
    const page = openPage({...record('', '', 'ON'), labProvince: reported}, '', true);

    assert.equal(page.posted('#country'), 'CA');
    assert.equal(page.posted('#province'), expected);
    // The laboratory reports one address; the residential one starts at the clinic's province.
    assert.equal(page.posted('#residentialProvince'), 'CA-ON');
  });
}

test('shouldKeepThePostedProvince_whenALaboratoryReportedAnother', () => {
  const page = openPage({...record('', '', 'ON'), labProvince: 'QC', postback: {country: 'CA', province: 'CA-BC'}}, '', true);

  assert.equal(page.posted('#province'), 'CA-BC');
});

test('shouldPreferTheStoredProvince_whenADefaultIsConfigured', () => {
  const page = openPage(record('AB', 'US-WA', 'CA-ON'));

  assert.equal(page.posted('#province'), 'CA-AB');
  assert.equal(page.posted('#residentialProvince'), 'US-WA');
});

test('shouldStartEachListOnItsOwnValue_whenMailingAndResidentialProvincesDiffer', () => {
  const page = openPage(record('BC', 'OT'));

  assert.equal(page.posted('#province'), 'CA-BC');
  assert.equal(page.posted('#residentialProvince'), 'OT');
  assert.equal(page.posted('#residentialCountry'), '');
});

for (const failing of ['countries', 'provinces']) {
  test(`shouldKeepTheStoredProvince_whenThe ${failing} requestFails`, () => {
    const page = openPage(record('BC', 'US-NY'), failing);

    // The value a save posts still means British Columbia and New York.
    assert.match(page.posted('#province'), /^(BC|CA-BC)$/);
    assert.equal(page.posted('#residentialProvince'), 'US-NY');
    assert.equal(page.postal.dataset.originalProvince, page.posted('#province'));
  });
}

test('shouldOfferTheNewCountrysProvinces_whenTheUserChoosesAnotherCountry', () => {
  const page = openPage(record('BC'));

  page.fields['#country'].selected = 'US';
  page.fields['#country'].handlers.change();

  const offered = page.fields['#province'].options.map((option) => option.value);
  assert.ok(offered.includes('US-NY') && !offered.includes('CA-BC') && !offered.includes('BC'));
  // The starting value stays remembered, so the postal code is checked against the new choice.
  assert.equal(page.postal.dataset.originalProvince, 'CA-BC');
});

test('shouldNeverNameOntario_inThePageScript', () => {
  // The defect was a literal fallback. Ontario may only come from the record or the configuration.
  assert.doesNotMatch(pageScript(), /['"]CA-ON['"]/);
  assert.doesNotMatch(registrationScript(), /['"]CA-ON['"]/);
  assert.doesNotMatch(PAGE, /=\s*'CA-ON'/);
});

test('shouldListEveryCanadianDivision_asABareCodeThePageMaps', () => {
  const page = openPage(record(''));
  const mapped = [...page.context.CANADIAN_PROVINCE_CODES].sort();
  const iso = Object.keys(ISO.CA.divisions).map((code) => code.slice(3)).sort();
  assert.deepEqual(mapped, iso);
});
