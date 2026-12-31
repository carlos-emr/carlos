#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Download one owned patient's CDS chart with five clinical sections.
 * Each fixture carries a FAKE marker and is deleted after the run. The
 * appointment appears on the test provider's day sheet, so run exclusively.
 * The shared browser helper uses the managed password delivery and validates
 * the complete XML against the chart schema before these field checks.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { downloadChart, elements } = require('./cds-export-lab-documents-playwright-checks');

const SECTIONS = ['AllergiesAndAdverseReactions', 'MedicationsAndTreatments', 'Immunizations', 'Appointments', 'CareElements'];

/** The first text of `name` inside `xml` (any namespace prefix), trimmed. */
function textOf(xml, name) {
  const [value] = elements(xml, name);
  return value === undefined ? undefined : value.trim();
}

/** The one entry of `section` whose `field` reads `value`; fails naming the section when it is missing or doubled. */
function entryOf(xml, section, field, value) {
  const found = elements(xml, section).filter(entry => textOf(entry, field) === value);
  h.assert(found.length === 1, section + ' must contain a single matching ' + field);
  return found[0];
}

/** The calendar date written in a CDS date element (FullDate, or the date part of a FullDateTime). */
function fullDate(xml, name) {
  const [element] = elements(xml, name);
  if (element === undefined) return undefined;
  const value = textOf(element, 'FullDate') ?? textOf(element, 'FullDateTime');
  return value === undefined ? undefined : value.slice(0, 10);
}

/**
 * The Height readings in one CareElements block. CDS nests a Height value inside each Height reading (schema type
 * cdsd:height: Height, HeightUnit, Date), which elements() would cut at the inner close tag, so this reads the
 * schema's sequence as a whole.
 */
function heightsOf(careElements) {
  // Each tag takes its own prefix: the reading is declared in the main schema, its parts in the datatypes schema.
  const tag = (name, close = '') => `<${close}(?:[\\w.-]+:)?${name}>`;
  const part = name => `\\s*${tag(name)}([^<]*)${tag(name, '/')}`;
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp -- the element names are this file's own fixed literals
  const pattern = new RegExp(`${tag('Height')}${part('Height')}${part('HeightUnit')}${part('Date')}\\s*${tag('Height', '/')}`, 'g');
  return [...careElements.matchAll(pattern)].map(([, value, unit, date]) => ({ value: value.trim(), unit: unit.trim(), date: date.trim() }));
}

/** The element names in `xml`, in order and without their values: failure detail that carries no patient data. */
function tagNames(xml) {
  return [...xml.matchAll(/<([\w.-]+:)?([\w.-]+)[\s>]/g)].map(([, , name]) => name);
}

/**
 * One assertion per section, with its step label. Each check takes the patient XML and what the seeded rows must export
 * as; pure, so scripts/cds-export-patient-sections.test.js pins them against hand-built XML without a deployment.
 */
const SECTION_CHECKS = {
  allergy: {
    label: 'the allergy exports with its agent and reaction',
    check(xml, want) {
      const entry = entryOf(xml, 'AllergiesAndAdverseReactions', 'OffendingAgentDescription', want.allergy);
      h.assert(textOf(entry, 'Reaction') === want.reaction, 'The allergy reaction changed');
    },
  },
  medication: {
    label: 'the medication exports with its name and written date',
    check(xml, want) {
      const entry = entryOf(xml, 'MedicationsAndTreatments', 'DrugName', want.drug);
      const written = fullDate(entry, 'PrescriptionWrittenDate');
      h.assert(written === want.today, 'The medication written date changed');
    },
  },
  immunization: {
    label: 'the immunization exports with its name and date',
    check(xml, want) {
      const entry = entryOf(xml, 'Immunizations', 'ImmunizationName', want.immunization);
      const given = fullDate(entry, 'Date');
      h.assert(given === want.today, 'The immunization date changed');
    },
  },
  appointment: {
    label: 'the appointment exports with its date, time and purpose',
    check(xml, want) {
      const entry = entryOf(xml, 'Appointments', 'AppointmentPurpose', want.purpose);
      const day = fullDate(entry, 'AppointmentDate');
      h.assert(day === want.today, 'The appointment date changed');
      const time = textOf(entry, 'AppointmentTime');
      h.assert(/^10:30:00/.test(time || ''), 'The appointment time changed');
    },
  },
  height: {
    label: 'the height exports as a care element with its value, unit and date',
    check(xml, want) {
      const careElements = elements(xml, 'CareElements');
      const heights = careElements.flatMap(heightsOf).filter(height => height.value === want.height);
      h.assert(heights.length === 1, 'Expected exactly one matching Height in CareElements');

      h.assert(heights[0].unit === 'cm', 'The height unit changed');
      h.assert(heights[0].date.slice(0, 10) === want.today, 'The height date changed');
    },
  },
};

function checkIneligible(xml, want) {
  const event = entryOf(xml, 'Immunizations', 'ImmunizationName', want.withheldName);
  h.assert(textOf(textOf(event, 'RefusedFlag') || '', 'ynIndicatorsimple') === 'Y'
    && textOf(event, 'Notes') === 'Ineligible',
  'The vaccination must be marked as not given with its ineligibility reason');
}

/** One row per section, tied to the owned patient and tagged with the marker. Returns what each must export as. */
function seedSections(s) {
  const { sql, patient, provider, marker } = s;
  const q = h.sqlString;
  const tag = marker.slice(-8);
  const want = {
    allergy: `FAKE-ALLERGEN ${tag}`,
    reaction: `FAKE rash ${tag}`,
    drug: `FAKE-DRUG ${tag}`,
    immunization: `FAKE-TD ${tag}`,
    purpose: `FAKE visit ${tag}`,
    height: '170',
  };
  // Registered before any insert, so a partial fixture still has an ownership-scoped cleanup.
  s.cleanup(() => {
    sql.execute(`DELETE FROM preventionsExt WHERE prevention_id IN (SELECT id FROM preventions WHERE demographic_no=${patient});
      DELETE FROM preventions WHERE demographic_no=${patient}`);
    sql.execute(`DELETE FROM allergies WHERE demographic_no=${patient} AND DESCRIPTION=${q(want.allergy)};
      DELETE FROM drugs WHERE demographic_no=${patient} AND BN=${q(want.drug)};
      DELETE FROM appointment WHERE demographic_no=${patient} AND name=${q(marker)};
      DELETE FROM measurements WHERE demographicNo=${patient} AND type='HT' AND comments=${q(marker)}`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM allergies WHERE demographic_no=${patient} AND DESCRIPTION=${q(want.allergy)})
      + (SELECT COUNT(*) FROM drugs WHERE demographic_no=${patient} AND BN=${q(want.drug)})
      + (SELECT COUNT(*) FROM preventions WHERE demographic_no=${patient})
      + (SELECT COUNT(*) FROM appointment WHERE demographic_no=${patient} AND name=${q(marker)})
      + (SELECT COUNT(*) FROM measurements WHERE demographicNo=${patient} AND comments=${q(marker)})`) === '0',
    'Owned export section fixtures were not removed');
  });
  // The columns the Add Allergy page writes (RxAddAllergyController). No CARLOS screen sets
  // allergies.providerNo, and the exporter holds a chart whose allergy carries a recording
  // clinician it cannot name, so the seed leaves it NULL as the page does.
  sql.execute(`INSERT INTO allergies (demographic_no, entry_date, DESCRIPTION, TYPECODE, reaction, archived, position,
      lastUpdateDate, severity_of_reaction, onset_of_reaction)
    VALUES (${patient}, CURDATE(), ${q(want.allergy)}, 0, ${q(want.reaction)}, '0', 0, NOW(), '1', '1')`);
  // The column set export-content-chart-print-sections seeds, so every field the Drug entity maps reads back.
  sql.execute(`INSERT INTO drugs (provider_no, demographic_no, rx_date, end_date, written_date, BN, GCN_SEQNO, customName,
      dosage, unit, takemin, takemax, freqcode, duration, durunit, quantity, \`repeat\`, special, archived, archived_reason,
      archived_date, position, dispenseInternal, create_date, lastUpdateDate)
    VALUES (${q(provider)}, ${patient}, CURDATE(), DATE_ADD(CURDATE(), INTERVAL 30 DAY), CURDATE(), ${q(want.drug)}, 0,
      ${q(want.drug)}, '10', 'mg', 1, 1, 'OD', '30', 'D', '30', 0, ${q(`${want.drug} 10 mg once daily`)}, 0, '', NULL, 0, 0,
      NOW(), NOW())`);
  // Td is an "injection" item in PreventionItems.xml, so the export files it under Immunizations (type Td).
  const preventionId = h.insertId(sql, `INSERT INTO preventions (demographic_no, creation_date, prevention_date, provider_no,
      prevention_type, deleted, refused, never, creator, lastUpdateDate)
    VALUES (${patient}, NOW(), CURDATE(), ${q(provider)}, 'Td', '0', '0', '0', ${q(provider)}, NOW())`, 'immunization');
  sql.execute(`INSERT INTO preventionsExt (prevention_id, keyval, val) VALUES (${preventionId}, 'name', ${q(want.immunization)})`);
  const withheldId = h.insertId(sql, `INSERT INTO preventions (demographic_no, creation_date, prevention_date, provider_no,
      prevention_type, deleted, refused, never, creator, lastUpdateDate)
    VALUES (${patient}, NOW(), DATE_SUB(CURDATE(), INTERVAL 1 DAY), ${q(provider)}, 'Td', '0', '2', '0', ${q(provider)}, NOW())`,
  'ineligible vaccination');
  want.withheldName = `FAKE eligibility ${tag}`;
  sql.execute(`INSERT INTO preventionsExt (prevention_id, keyval, val) VALUES (${withheldId}, 'name', ${q(want.withheldName)})`);
  sql.execute(`INSERT INTO appointment (provider_no, appointment_date, start_time, end_time, name, demographic_no, notes,
      reason, location, resources, type, style, billing, status, createdatetime, creator)
    VALUES (${q(provider)}, CURDATE(), '10:30:00', '10:44:00', ${q(marker)}, ${patient}, '', ${q(want.purpose)}, '', '', '', '',
      '', 't', NOW(), ${q(s.config.testUser)})`);
  sql.execute(`INSERT INTO measurements (type, demographicNo, providerNo, dataField, measuringInstruction, comments,
      dateObserved, dateEntered)
    VALUES ('HT', ${patient}, ${q(provider)}, ${q(want.height)}, 'in cm', ${q(marker)}, CURDATE(), NOW())`);
  want.today = sql.value('SELECT CURDATE()');
  return want;
}

async function workflow(s) {
  const want = seedSections(s);

  const { xml } = await downloadChart(s, SECTIONS);
  await s.step('The ineligible dose carries its reason and is never marked as given', async () => {
    checkIneligible(xml, want);
  });
  for (const { label, check } of Object.values(SECTION_CHECKS)) {
    await s.step(label, async () => check(xml, want));
  }
}

if (require.main === module) runWorkflow('cds-export-patient-sections', workflow);
module.exports = { workflow, SECTION_CHECKS, checkIneligible, entryOf, fullDate, heightsOf, tagNames, textOf };
