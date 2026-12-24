#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Exercise the installed REST DOB search with an owned synthetic patient.
 * The workflow harness restricts the database to local targets, checks fixture
 * ownership and removes the patient on success or failure. Diagnostics contain
 * no patient identifiers, search terms or response bodies.
 * Environment: BASE_URL, CHROME_PATH, TEST_USER, TEST_PASSWORD, TEST_PIN, MYSQL_*.
 * Optional EXPECT_PROGRAM_DOMAIN_RESTRICTION=true/false verifies the configured
 * mode by removing only the fixture admission after the positive assertions.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { checkPatientSearchPrivacy } = require('./lib/patient-search-privacy');

async function workflow(session) {
  const { sql, patient, provider, marker, context, config } = session;
  // REST always enforces the program domain when Caisi is enabled, regardless
  // of the UI's outside-domain preference. Own the whole relationship so this
  // fixture works in both modes and never changes an existing enrolment.
  const programName = `${marker}-DOB`;
  session.cleanup(() => {
    const program = sql.value(`SELECT id FROM program WHERE name=${h.sqlString(programName)}`);
    if (!program) return;
    h.assert(/^[1-9]\d*$/.test(program), 'The owned program identity is invalid');
    sql.execute(`DELETE FROM admission WHERE client_id=${patient} AND program_id=${program};
      DELETE FROM program_provider WHERE program_id=${program} AND provider_no=${h.sqlString(provider)};
      DELETE FROM program WHERE id=${program} AND name=${h.sqlString(programName)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM program WHERE id=${program}`) === '0',
      'The owned program was not removed');
  });
  const program = sql.value(`INSERT INTO program
    (facilityId,name,type,maxAllowed,programStatus,transgender,firstNation,alcohol,
     physicalHealth,mentalHealth,housing,exclusiveView,ageMin,ageMax)
    SELECT id,${h.sqlString(programName)},'service',1,'active',0,0,0,0,0,0,'none',0,150
    FROM Facility ORDER BY id LIMIT 1;
    SELECT id FROM program WHERE name=${h.sqlString(programName)}`);
  h.assert(/^[1-9]\d*$/.test(program), 'The owned program could not be created');
  sql.execute(`INSERT INTO program_provider (program_id,provider_no)
    VALUES (${program},${h.sqlString(provider)});
    INSERT INTO admission (client_id,program_id,provider_no,admission_date,
      admission_from_transfer,discharge_from_transfer,admission_status,lastUpdateDate)
    VALUES (${patient},${program},${h.sqlString(provider)},NOW(),0,0,'current',NOW())`);
  h.assert(sql.value(`SELECT COUNT(*) FROM program_provider pp JOIN admission a ON pp.program_id=a.program_id
    WHERE pp.provider_no=${h.sqlString(provider)} AND a.client_id=${patient}`) === '1',
    'The REST fixture is not in the test provider program domain');
  const usedYears = new Set(sql.rows('SELECT DISTINCT year_of_birth FROM demographic')
    .map(row => row[0]));
  const year = Array.from({ length: 100 }, (_, index) => String(1700 + index))
    .find(candidate => !usedYears.has(candidate));
  h.assert(year, 'No unused synthetic birth year is available for the REST fixture');
  sql.execute(`UPDATE demographic SET year_of_birth=${h.sqlString(year)}, month_of_birth='03',
    date_of_birth='05' WHERE demographic_no=${patient}`);

  async function search(term, active = true, startIndex = 0) {
    const url = h.appUrl(config.baseUrl,
      `/ws/rs/demographics/search?startIndex=${startIndex}&itemsToReturn=10`);
    const response = await context.request.post(url, {
      data: { type: 'DOB', term, active, outofdomain: true },
      headers: { Accept: 'application/json', Origin: config.baseUrl.origin },
      timeout: 30000,
    });
    h.assert(response.status() === 200, `REST DOB search answered HTTP ${response.status()}`);
    let data;
    try { data = await response.json(); } catch { throw new Error('REST DOB search did not answer JSON'); }
    h.assert(Array.isArray(data.content), 'REST DOB search did not return a result list');
    return data;
  }

  async function rawSearch(payload, query = '') {
    return context.request.post(h.appUrl(config.baseUrl, `/ws/rs/demographics/search${query}`), {
      data: JSON.stringify(payload), headers: {
        Accept: 'application/json', 'Content-Type': 'application/json', Origin: config.baseUrl.origin,
      }, timeout: 30000,
    });
  }
  await session.step('REST rejects invalid request options before searching and defaults missing pagination', async () => {
    for (const payload of [null, { type: 'Unknown', term: year }, { type: {}, term: year },
      { type: 'DOB', term: {} }, { type: 'DOB', term: year, active: 'maybe' },
      { type: 'DOB', term: year, params: [] },
      { type: 'DOB', term: year, params: { 'sorting[Unknown]': 'asc' } },
      { type: 'DOB', term: year, params: { 'sorting[DOB]': 'sideways' } }]) {
      const response = await rawSearch(payload);
      h.assert(response.status() === 400, `Invalid REST options answered HTTP ${response.status()}`);
    }
    for (const query of ['?startIndex=-1', '?startIndex=abc', '?startIndex=2147483649',
      '?itemsToReturn=-1', '?itemsToReturn=0', '?itemsToReturn=501', '?itemsToReturn=abc']) {
      const response = await rawSearch({ type: 'DOB', term: year }, query);
      h.assert(response.status() === 400, `Invalid REST pagination answered HTTP ${response.status()}`);
    }
    const response = await rawSearch({ type: 'DOB', term: year, active: true, params: { 'sorting[DOB]': 'desc' } });
    h.assert(response.status() === 200, 'REST pagination defaults failed');
    const data = await response.json();
    h.assert(data.total === 1 && data.content.length === 1 && String(data.content[0].demographicNo) === patient,
      'REST pagination defaults or sorting returned the wrong result');
  });

  await session.step('partial, wildcard and padded DOB searches return the owned patient and matching count', async () => {
    for (const term of [year, `${year}-03`, `${year}-03-05`, `${year}-3-5`, `${year}-%-05`, `${year}-`]) {
      const data = await search(term);
      h.assert(data.total === 1 && data.content.length === 1, 'REST DOB count/results mismatch');
      h.assert(String(data.content[0].demographicNo) === patient, 'REST DOB search returned an unexpected patient');
    }
  });
  await session.step('malformed DOB searches return zero matches', async () => {
    for (const term of ['%', `${year}-13`, `${year}-03-32`, year.slice(0, 3), `${year}_03_05`]) {
      const data = await search(term);
      h.assert(data.total === 0 && data.content.length === 0, 'Invalid REST DOB input returned matches');
    }
  });
  await session.step('pagination preserves total count and active status remains enforced', async () => {
    const paged = await search(year, true, 1);
    h.assert(paged.total === 1 && paged.content.length === 0, 'REST DOB pagination lost the count or ignored the offset');
    sql.execute(`UPDATE demographic SET patient_status='IN' WHERE demographic_no=${patient}`);
    const active = await search(year);
    h.assert(active.total === 0 && active.content.length === 0, 'REST DOB active search included an inactive patient');
    const inactive = await search(year, false);
    h.assert(inactive.total === 1 && inactive.content.length === 1
      && String(inactive.content[0].demographicNo) === patient, 'REST DOB inactive search did not return its fixture');
  });
  const expectedDomain = process.env.EXPECT_PROGRAM_DOMAIN_RESTRICTION;
  if (expectedDomain !== undefined) {
    h.assert(['true', 'false'].includes(expectedDomain), 'Invalid expected program-domain mode');
    await session.step('configured program-domain restriction controls patient visibility', async () => {
      sql.execute(`DELETE FROM admission WHERE client_id=${patient} AND program_id=${program}`);
      const result = await search(year, false);
      const count = expectedDomain === 'true' ? 0 : 1;
      h.assert(result.total === count && result.content.length === count,
        'REST search did not enforce the expected program-domain mode');
    });
  }
  await checkPatientSearchPrivacy(session, program);
}

if (require.main === module) runWorkflow('patient-search-rest-dob', workflow, { openMaster: false });
module.exports = { workflow };
