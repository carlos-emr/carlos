/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * The eForm APCache lookup page (efmformapconfig_lookup) answers configured keys with chart data
 * for the patient its request names, directly or through a saved form's fdid. It used to check
 * only the general _eform read right, so a login locked out of one patient could read that
 * patient's name, address and history through it. It now asks what the chart asks first: the
 * patient-level _eform read right and the patient-record lockout (_demographic$N, _eChart$N).
 *
 * Three owned patients: Open (no lock), Record (|o| on _demographic$N) and Eform (|o| on
 * _eform$N), each with one saved form row. One throwaway doctor login holds the locks. For each
 * patient the lookup is asked by demographic_no and by fdid; Open must be served its own name
 * and the other two refused by CARLOS (403) without the name. An fdid that names no saved form must
 * be refused the same way, so the answer does not say whether a saved form exists for an fdid the
 * login may not read. A lookup that names no patient (the provider and date keys a blank form uses)
 * must still be served.
 */
const h = require('./playwright-harness');
const { signIn, classify, forbiddenByApp, probe } = require('./authz-read-probe');
const q = h.sqlString;

const LOOKUP = '/eform/efmformapconfig_lookup';

/** Where two refusals' texts first differ, briefly: neither carries patient data (see the step that compares them). */
function refusalDifference(a = '', b = '') {
  if (!a) return 'the missing form\'s refusal has no text';
  let at = 0;
  while (at < a.length && at < b.length && a[at] === b[at]) at++;
  const around = text => JSON.stringify(text.slice(Math.max(0, at - 20), at + 40));
  return `at character ${at}: ${around(a)} against ${around(b)}`;
}

async function checkApCacheLookupRecordAccess(s, { fixture }) {
  const { sql, provider, marker, config } = s;
  const owner = `${marker}-AP`;
  const patients = {};
  // Registered before the first INSERT; deletes only rows of these exact owned patients.
  s.cleanup(() => {
    for (const patient of Object.values(patients)) {
      h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE demographic_no=${patient}
        AND last_name=${q(owner)}`) === '1', 'APCache lookup fixture ownership changed');
      sql.execute(`DELETE FROM eform_values WHERE demographic_no=${patient};
        DELETE FROM eform_data WHERE demographic_no=${patient} AND subject=${q(owner)};
        DELETE FROM log WHERE demographic_no=${patient};
        DELETE FROM demographicExt WHERE demographic_no=${patient};
        DELETE FROM demographicArchive WHERE demographic_no=${patient};
        DELETE FROM demographic WHERE demographic_no=${patient} AND last_name=${q(owner)}`);
      h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM demographic WHERE demographic_no=${patient})
        + (SELECT COUNT(*) FROM eform_data WHERE demographic_no=${patient})`) === '0',
      'APCache lookup fixture rows survived cleanup');
    }
  });
  const fid = sql.value('SELECT MIN(fid) FROM eform WHERE status=1');
  h.assert(/^[1-9]\d*$/.test(fid || ''), 'The lookup checks need one active eForm template');
  const fdids = {};
  for (const label of ['Open', 'Record', 'Eform']) {
    const patient = h.insertId(sql, `INSERT INTO demographic
      (last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,
       provider_no,hc_type,province,roster_status,lastUpdateDate)
      VALUES (${q(owner)},${q(label)},'1980','01','02','F','AC',${q(provider)},'ON','ON','NR',NOW())`,
    'APCache lookup patient');
    h.assert(/^[1-9]\d*$/.test(patient), 'APCache lookup patient key is invalid');
    patients[label] = patient;
    fdids[label] = h.insertId(sql, `INSERT INTO eform_data
      (fid,form_name,subject,demographic_no,status,form_date,form_time,form_provider,form_data,showLatestFormOnly,patient_independent)
      VALUES (${fid},${q(owner)},${q(owner)},${patient},1,CURDATE(),CURTIME(),${q(provider)},'<html></html>',0,0)`,
    'APCache lookup saved form');
  }
  const login = fixture.addLogin('doctor');
  h.assert(fixture.lockPatient(login, patients.Record, ['_demographic']).length === 1,
    'The record lockout row was not written');
  h.assert(fixture.lockPatient(login, patients.Eform, ['_eform']).length === 1,
    'The patient-level eForm lockout row was not written');
  // The name key answers "<First> <Last>", each capitalised and the rest lower-cased (apconfig.xml).
  const cap = text => text[0].toUpperCase() + text.slice(1).toLowerCase();
  const needle = label => `${cap(label)} ${cap(owner)}`;
  const address = params => h.appUrl(config.baseUrl, `${LOOKUP}?${new URLSearchParams({ key: 'first_last_name', ...params })}`);

  await s.step('the APCache lookup refuses a patient the login is locked out of, and serves one it may read', async () => {
    const open = [];
    for (const [label, expectServed] of [['Open', true], ['Record', false], ['Eform', false]]) {
      for (const [how, params] of [
        ['demographic_no', { fid, demographic_no: patients[label] }],
        ['fdid', { fdid: fdids[label] }],
      ]) {
        // A patient-level refusal may mark the session; a fresh real login keeps each answer its own.
        const reader = await signIn(s, login);
        try {
          const result = await probe(reader.context, address(params), { needles: [needle(label), cap(owner)] });
          if (expectServed) {
            h.assert(result.status === 200 && result.fromApp && result.found.includes(needle(label)),
              `${label} by ${how}: the lookup did not serve a patient the login may read (HTTP ${result.status})`);
          } else if (result.found.length || !forbiddenByApp(result) || classify(result) !== 'refused') {
            open.push(`${label} by ${how}: HTTP ${result.status}${result.found.length ? ', with the patient\'s name' : ''}`);
          }
        } finally { await reader.context.close(); }
      }
    }
    h.assert(open.length === 0, `The APCache lookup answered for a locked-out patient: ${open.join('; ')}`);
  });

  await s.step('an fdid that names no saved form is refused as a locked-out patient\'s is', async () => {
    // Told apart (it used to be 400 "Invalid fid" against 403), the answers would say which fdids name a saved
    // form, for patients the login may not open.
    const missing = Number(sql.value('SELECT COALESCE(MAX(fdid), 0) FROM eform_data')) + 1000;
    const answers = {};
    for (const [label, fdid] of [['locked', fdids.Record], ['missing', missing]]) {
      const reader = await signIn(s, login);
      try {
        // With the refusal's readable text: the two answers must read alike, not only share a status and a page
        // title (the error page renders its message apart from its title). The error page shows no value from
        // the request, so the texts are compared as they are; a refusal carries no patient data, so its text may
        // be quoted.
        answers[label] = await probe(reader.context, address({ fdid }), { needles: [cap(owner)], keepText: true });
      } finally { await reader.context.close(); }
    }
    const { locked, missing: absent } = answers;
    h.assert(forbiddenByApp(absent) && classify(absent) === 'refused' && absent.found.length === 0,
      `An fdid that names no saved form was not refused by CARLOS (HTTP ${absent.status})`);
    h.assert(absent.status === locked.status && absent.lead === locked.lead,
      `A missing saved form can be told from a locked-out patient: HTTP ${absent.status} "${absent.lead}" against HTTP ${locked.status} "${locked.lead}"`);
    h.assert(absent.text && absent.text === locked.text, `A missing saved form's refusal reads differently from a `
      + `locked-out patient's: ${refusalDifference(absent.text, locked.text)}`);
  });

  await s.step('an APCache lookup that names no patient is still served, with its keys resolved', async () => {
    // APCache.js sends a page with no patient as demographic_no=null (encodeURIComponent(null)); that must run as
    // an omitted patient does. It once passed the access check and then blanked every key, `today` included,
    // and reported each as unresolved (CodeRabbit on #7019).
    const field = 'name="today"';
    const blank = 'name="today" value=""';
    const failures = 'name="oscarAPCacheLookupFailures"';
    for (const [how, params] of [
      ['with no demographic_no', { fid, key: 'today' }],
      ['with demographic_no=null, as APCache.js sends it', { fid, key: 'today', demographic_no: 'null' }],
    ]) {
      const reader = await signIn(s, login);
      try {
        const result = await probe(reader.context, h.appUrl(config.baseUrl, `${LOOKUP}?${new URLSearchParams(params)}`),
          { needles: [field, blank, failures] });
        h.assert(result.status === 200 && result.fromApp && result.found.includes(field),
          `A lookup ${how} was not served (HTTP ${result.status})`);
        h.assert(!result.found.includes(blank) && !result.found.includes(failures),
          `A lookup ${how} left the today key blank or reported it unresolved`);
      } finally { await reader.context.close(); }
    }
  });
}

module.exports = { checkApCacheLookupRecordAccess };
