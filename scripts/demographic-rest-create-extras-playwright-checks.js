#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later. */
/*
 * Creates patients through the session REST endpoint (POST /ws/rs/demographics) with extras, as an
 * integrating client does for the cell phone (key demo_cell), and reads the result back from the
 * database and from the summary endpoint (issue #5119).
 *
 * Step 1: an extra sent with a client-chosen demographicNo is linked to the new patient anyway: the
 * extension row carries the new demographic_no, the client's number gets no row, and the summary
 * endpoint shows the value in the patient's cellPhone field. Before the fix the row was stored
 * under the number the client sent (or null), so the patient never showed it.
 * Step 2: an extra sent without a demographicNo is likewise stored under the new patient.
 * Step 3: an extra sent with the id of another patient's existing extension row is created as a new
 * row for the new patient; the other patient's row keeps its owner and value. Without the id being
 * discarded, saveEntity would merge into that row and re-point it at the new patient.
 * Step 4: two extras with the same key violate uk_demo_ext_single_value. The request fails and
 * no patient or extension row survives because creation is one transaction.
 * Step 5: creating a patient with a retired admission fails before either row is written.
 * Step 6: POST cannot use a patient number to change an existing patient or their extras.
 *
 * Use reserved telephone numbers with a run-specific numeric extension. The patient name carries
 * the full marker. This lets the check detect mislinked extras even after normalization.
 * Environment:
 * the common contract (BASE_URL, TEST_USER, TEST_PASSWORD, TEST_PIN, MYSQL_*).
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');

const CLIENT_CHOSEN_NO = 2147480000;

async function workflow(s) {
  const endpoint = `${s.config.baseUrl}/ws/rs/demographics`;

  // A seven- or ten-digit suffix can be a second telephone number. Always use nine
  // digits so the phone parser retains this run's marker as an extension.
  const extension = 100_000_000 + (Number.parseInt(s.marker.slice(-8), 16) % 900_000_000);
  const phones = Array.from({ length: 8 }, (_, i) => `+1416555010${i};ext=${extension}`);
  const [cellA, cellB, victimValue, claimed, dupA, dupB, retired, refused] = phones;
  const likeMarker = `${s.marker}%`;
  const patientIds = 'SELECT demographic_no FROM demographic WHERE last_name LIKE ? AND provider_no=?';
  const owners = [likeMarker, s.provider];
  const phoneRows = `key_val='demo_cell' AND value IN (${phones.map(() => '?').join(',')})`;
  // Phone values can reveal a misplaced extra. Only the marked patients establish ownership.
  const ownedExtras = `demographic_no IN (${patientIds})`;
  h.assert(s.sql.rows(patientIds, owners).length === 0
    && s.sql.value(`SELECT COUNT(*) FROM demographicExt WHERE ${phoneRows}`, phones) === '0',
    'The REST fixture marker or telephone numbers already exist');
  s.cleanup(() => {
    // Canonical numbers need no repair. Preserve any unexpected audit evidence and report it.
    const archived = s.sql.value(`SELECT COUNT(*) FROM phone_number_original
      WHERE route='rest' AND table_name='demographicExt'
      AND row_key IN (SELECT CAST(id AS CHAR) FROM demographicExt WHERE ${ownedExtras})`, owners);
    s.sql.execute(`DELETE FROM demographicExt WHERE ${ownedExtras}`, owners);
    s.sql.execute(`DELETE FROM admission WHERE client_id IN (${patientIds})`, owners);
    s.sql.execute('DELETE FROM demographic WHERE last_name LIKE ? AND provider_no=?', owners);
    h.assert(s.sql.rows(patientIds, owners).length === 0, 'Owned REST patients were not removed');
    h.assert(s.sql.value(`SELECT COUNT(*) FROM demographicExt WHERE ${phoneRows}`, phones) === '0',
      'A phone extension was left outside the owned patient rows');
    h.assert(archived === '0', 'Canonical fixture phones unexpectedly required repair or normalization');
  });

  const body = (lastName, extras) => ({
    firstName: 'Rest', lastName, sex: 'F', dobYear: '1980', dobMonth: '01', dobDay: '02',
    hcType: 'ON', providerNo: s.provider,
    address: { address: '1 Test Street', city: 'Toronto', province: 'ON', postal: 'M5V 2T6' },
    extras,
  });
  const extra = (key, value, demographicNo) => ({ key, value, demographicNo, providerNo: s.provider });
  const count = (sql, parameters) => Number(s.sql.value(sql, parameters));

  await s.step('an extra is linked to the new patient even when the client sent another number', async () => {
    const lastName = `${s.marker}-A`;
    const response = await s.context.request.post(endpoint, {
      data: body(lastName, [extra('demo_cell', cellA, CLIENT_CHOSEN_NO)]),
    });
    h.assert(response.status() === 200, `create expected HTTP 200, received ${response.status()}`);
    const saved = await response.json();
    await response.dispose();
    const patient = Number(saved.demographicNo);
    h.assert(Number.isSafeInteger(patient) && patient > 0 && patient !== CLIENT_CHOSEN_NO,
      'The create response carries no new demographic number');
    h.assert(count('SELECT COUNT(*) FROM demographic WHERE demographic_no=? AND last_name=?',
      [patient, lastName]) === 1, 'The patient row was not created');
    const linked = s.sql.rows('SELECT key_val,value FROM demographicExt WHERE demographic_no=?', [patient]);
    h.assert(linked.length === 1 && linked[0][0] === 'demo_cell' && linked[0][1] === cellA,
      `The new patient's extension rows are ${JSON.stringify(linked)}, expected one demo_cell row`);
    h.assert(count('SELECT COUNT(*) FROM demographicExt WHERE demographic_no=? AND value=?',
      [CLIENT_CHOSEN_NO, cellA]) === 0, 'An extension row was stored under the demographic number the client chose');
    const summary = await s.context.request.get(`${s.config.baseUrl}/ws/rs/demographics/summary/${patient}`);
    h.assert(summary.status() === 200, `summary expected HTTP 200, received ${summary.status()}`);
    h.assert((await summary.json()).cellPhone === `416-555-0100 ext. ${extension}`,
      'The summary endpoint does not show the saved cell phone in display format');
    await summary.dispose();
  });

  await s.step('an extra sent without a number is linked to the new patient', async () => {
    const lastName = `${s.marker}-B`;
    const response = await s.context.request.post(endpoint, {
      data: body(lastName, [extra('demo_cell', cellB, null)]),
    });
    h.assert(response.status() === 200, `create expected HTTP 200, received ${response.status()}`);
    const patient = Number((await response.json()).demographicNo);
    await response.dispose();
    h.assert(Number.isSafeInteger(patient) && patient > 0, 'The create response carries no new demographic number');
    const rows = s.sql.rows('SELECT demographic_no FROM demographicExt WHERE value=?', [cellB]);
    h.assert(rows.length === 1 && rows[0][0] === String(patient),
      `The extra was stored as ${JSON.stringify(rows)}, expected one row linked to the new patient ${patient}`);
  });

  await s.step('a client-supplied extension id never re-points another patient\'s extension', async () => {
    // This marked patient owns the extension row that the request tries to claim by id.
    const victimName = `${s.marker}-V`;
    s.sql.execute(`INSERT INTO demographic (last_name,first_name,year_of_birth,month_of_birth,date_of_birth,
      sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate)
      VALUES (?,'Victim','1975','05','06','M','AC',?,'ON','ON','NR',NOW())`, [victimName, s.provider]);
    const victim = s.sql.value('SELECT demographic_no FROM demographic WHERE last_name=? AND provider_no=?',
      [victimName, s.provider]);
    h.assert(/^[1-9]\d*$/.test(victim), 'The victim patient fixture was not created');
    s.sql.execute(`INSERT INTO demographicExt (demographic_no,provider_no,key_val,value,date_time)
      VALUES (?,?,'demo_cell',?,NOW())`, [Number(victim), s.provider, victimValue]);
    const victimExt = s.sql.value(
      "SELECT id FROM demographicExt WHERE demographic_no=? AND key_val='demo_cell' AND value=?",
      [Number(victim), victimValue]);
    h.assert(/^[1-9]\d*$/.test(victimExt), 'The victim extension fixture was not created');

    const response = await s.context.request.post(endpoint, {
      data: body(`${s.marker}-D`, [{ id: Number(victimExt), ...extra('demo_cell', claimed, null) }]),
    });
    h.assert(response.status() === 200, `create expected HTTP 200, received ${response.status()}`);
    const patient = Number((await response.json()).demographicNo);
    await response.dispose();
    h.assert(Number.isSafeInteger(patient) && patient > 0, 'The create response carries no new demographic number');
    const victimRow = s.sql.rows('SELECT demographic_no,value FROM demographicExt WHERE id=?', [Number(victimExt)]);
    h.assert(victimRow.length === 1 && victimRow[0][0] === victim && victimRow[0][1] === victimValue,
      'The victim patient\'s extension row was changed or re-pointed by the create');
    const own = s.sql.rows('SELECT demographic_no FROM demographicExt WHERE value=?', [claimed]);
    h.assert(own.length === 1 && own[0][0] === String(patient),
      `The new patient's extra was stored as ${JSON.stringify(own)}, expected one row linked to ${patient}`);
  });

  await s.step('colliding extras fail the request and keep no patient or extension', async () => {
    const lastName = `${s.marker}-C`;
    const response = await s.context.request.post(endpoint, {
      data: body(lastName, [extra('demo_cell', dupA, null), extra('demo_cell', dupB, null)]),
    });
    h.assert(response.status() === 409, `a duplicate-key create expected HTTP 409, received ${response.status()}`);
    const failure = await response.json().catch(() => null);
    h.assert(failure?.code === 'DUPLICATE_DEMOGRAPHIC_EXTENSION_KEY',
      'the response did not identify the duplicate demographic extension key');
    await response.dispose();
    const kept = s.sql.rows('SELECT demographic_no FROM demographic WHERE last_name=?', [lastName]);
    h.assert(kept.length === 0, `The failed create left the patient behind: ${JSON.stringify(kept)}`);
    // Found by value, not through a surviving demographic row: an extension orphaned by the rollback
    // (patient gone, extension kept) is exactly what this step must catch.
    h.assert(count('SELECT COUNT(*) FROM demographicExt WHERE value IN (?,?)', [dupA, dupB]) === 0,
      'The failed create left an extension behind');
  });

  await s.step('a retired admission request cannot create a patient or an extension', async () => {
    const lastName = `${s.marker}-R`;
    const response = await s.context.request.post(endpoint, {
      data: { ...body(lastName, [extra('demo_cell', retired, null)]), admissionProgramId: 10034 },
      maxRedirects: 0,
    });
    try {
      h.assert(response.status() === 410, `Retired admission expected HTTP 410, received ${response.status()}`);
    } finally {
      await response.dispose();
    }
    h.assert(count('SELECT COUNT(*) FROM demographic WHERE last_name=?', [lastName]) === 0,
      'A retired admission request created a patient');
    h.assert(count('SELECT COUNT(*) FROM demographicExt WHERE value=?', [retired]) === 0,
      'A retired admission request created an extension');
  });

  await s.step('a create request cannot overwrite an existing patient by number', async () => {
    const name = `${s.marker}-A`;
    const lookup = 'SELECT demographic_no FROM demographic WHERE last_name=? AND provider_no=?';
    const patient = Number(s.sql.value(lookup, [name, s.provider]));
    h.assert(Number.isSafeInteger(patient) && patient > 0, 'The marked patient is missing');
    const snapshot = () => JSON.stringify([
      s.sql.rows('SELECT * FROM demographic WHERE demographic_no=?', [patient]),
      s.sql.rows('SELECT * FROM demographicExt WHERE demographic_no=? ORDER BY id', [patient]),
    ]);
    const before = snapshot();
    const lastName = `${s.marker}-P`;
    const response = await s.context.request.post(endpoint, {
      data: { ...body(lastName, [extra('demo_cell', refused, null)]), demographicNo: patient },
      maxRedirects: 0,
    });
    try {
      h.assert(response.status() === 400, `Create with a patient number returned HTTP ${response.status()}`);
      const message = await response.text();
      h.assert(message.includes('demographicNo') && message.includes('PUT') && !message.includes(s.marker),
        'Expected create guidance without patient data');
    } finally {
      await response.dispose();
    }
    h.assert(snapshot() === before, 'The refused create changed the original patient or extensions');
    h.assert(s.sql.rows(lookup, [lastName, s.provider]).length === 0, 'The refused create inserted a patient');
    h.assert(count('SELECT COUNT(*) FROM demographicExt WHERE value=?', [refused]) === 0,
      'The refused create inserted an extension');
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('demographic-rest-create-extras', workflow, { openPatient: false });
