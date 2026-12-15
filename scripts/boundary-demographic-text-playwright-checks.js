#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
/*
 * Special characters and field lengths on the patient demographics forms (wave 6, boundary values).
 * User path: Schedule > Search > no-match search > Create Demographic > fill the form > Add Record >
 * Go to record > Edit > Update Record.
 * Asserts: names with an apostrophe, accents, CJK, an emoji, a literal "&amp;", quotes, backslash,
 * "%41", "+" and ";" are stored byte for byte (utf8mb4, no "?" substitution, no double encoding); the
 * Master Record and the Edit form redisplay them identically; an unchanged Update leaves every column
 * as it was; every text box carries its column limit (Unicode code points for names); the patient alert and the
 * waiting-list note carry their VARCHAR(255) limit in code points (#5869), the alert counting each line break as the CR LF
 * the browser submits, so an alert at the limit is saved whole and redisplayed by the Edit form while one more character
 * is refused in both forms without being cut or sent; a surname of exactly the column
 * length is stored whole and one more character is visibly limited; and, last, a Name Used longer than
 * pref_name is stored whole in the alias (pref_name keeps its first 30 characters by design, #5128) and a
 * pronoun / gender past their columns are refused or stored whole, never silently cut. (Patient search
 * by these characters is boundary-demographic-search.)
 * Fixtures: patients whose surname starts with the run tag; cleanup removes every row of those patients
 * and asserts none remain (the append-only audit log is not touched).
 * Implements the wave-6 "boundary values" pattern (special characters and field lengths), Part 1.
 */
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const b = require('./lib/boundary-values');
const { runWorkflow, expectValue } = require('./lib/workflow-session');
const { removeMarkedPatients } = require('./lib/gap-records-fixtures');
const { failureMark, consumeExpectedFailure } = require('./lib/concurrency-support');

const TIMEOUT = 30000;

// Name Used is stored whole in alias; pref_name holds its leading characters (#5128).
const FIELD_COLUMNS = [['last_name', 'last_name'], ['first_name', 'first_name'], ['middleNames', 'middleNames'],
  ['address', 'address'], ['city', 'city'], ['residentialAddress', 'residentialAddress'],
  ['residentialCity', 'residentialCity'], ['postal', 'postal'], ['residentialPostal', 'residentialPostal'],
  ['phone', 'phone'], ['phone2', 'phone2'], ['email', 'email'], ['hin', 'hin'], ['ver', 'ver'],
  ['sin', 'sin'], ['chart_no', 'chart_no'], ['nameUsed', 'alias'], ['pronouns', 'pronoun'], ['gender', 'gender']];

async function assertFormLimits(form, sql) {
  for (const [input, column] of FIELD_COLUMNS) {
    const box = form.locator(`[name="${input}"]`).first();
    const declared = b.columnLength(sql, 'demographic', column);
    if (input === 'phone' || input === 'phone2') {
      // The phone editor accepts formatted input before the server normalizes it for storage.
      h.assert(declared === 32 && await box.getAttribute('data-carlos-phone') === 'patient'
        && Number(await box.getAttribute('maxlength')) === 40, 'Patient phone input or storage limit changed');
      continue;
    }
    const codePoints = ['last_name', 'first_name', 'pronouns', 'gender'].includes(input);
    // HTML maxlength counts UTF-16 units; name validation counts the VARCHAR's Unicode code points.
    h.assert(Number(await box.getAttribute('maxlength')) === declared * (codePoints ? 2 : 1),
      `${input} maxlength disagrees with column ${column} (${declared} characters)`);
    if (codePoints) h.assert(Number(await box.getAttribute('data-max-codepoints')) === declared,
      `${input} Unicode character limit disagrees with column ${column}`);
  }
}

// The patient alert (cust3 on the Add form, alert on the Edit form) and the waiting-list note, which
// demographic-field-length-limits.jspf counts in Unicode code points like the names (#5869): maxlength is twice the
// column, data-max-codepoints the column itself.
const ALERT_AND_NOTE_COLUMNS = {
  add: [['cust3', 'demographiccust', 'cust3'], ['waiting_list_note', 'waitingList', 'note']],
  edit: [['alert', 'demographiccust', 'cust3'], ['waiting_list_note', 'waitingList', 'note']],
};
const ADD_RECORD = /\/demographic\/DemographicAddRecord$/;
const UPDATE_RECORD = /\/demographic\/DemographicUpdate$/;

async function assertAlertAndNoteLimits(page, formId, sql, fields) {
  for (const [input, table, column] of fields) {
    // The HTML parser can place a control outside the form element while preserving its form owner.
    const box = page.locator(`input[name="${input}"], textarea[name="${input}"]`);
    // edit-form-clinical.jsp draws its waiting-list section only while DEMOGRAPHIC_WAITING_LIST=true (the bundled
    // default); the Add form always draws the note, read-only until a waiting list exists.
    h.assert(await box.count() === 1, `Expected one ${input} control for ${formId}${input === 'waiting_list_note'
      ? ' (the Edit form draws it only while DEMOGRAPHIC_WAITING_LIST=true)' : ''}`);
    h.assert(await box.evaluate((field, id) => field.form?.id === id, formId), `${input} is detached from ${formId}`);
    const declared = b.columnLength(sql, table, column);
    h.assert(Number(await box.getAttribute('maxlength')) === declared * 2,
      `${input} maxlength disagrees with column ${table}.${column} (${declared} characters, two UTF-16 units each)`);
    h.assert(Number(await box.getAttribute('data-max-codepoints')) === declared,
      `${input} Unicode character limit disagrees with column ${table}.${column}`);
  }
}

/** `letters` letters over `breaks + 1` lines, as a textarea holds them: each line break is one LF. */
function multiline(letters, breaks) {
  const lines = Array.from({ length: breaks + 1 }, () => '');
  for (let i = 0; i < letters; i++) lines[i % lines.length] += 'x';
  return lines.join('\n');
}

/** A textarea value as the browser submits it, and the database stores it: each line break as CR LF. */
const submitted = (value) => value.replace(/\n/g, '\r\n');

async function assertAlertAccepted(box, value, label) {
  await box.fill(value);
  h.assert(await box.inputValue() === value, `${label}: the alert box cut what was typed`);
  h.assert(await box.evaluate(field => field.checkValidity()), `${label}: the alert box refuses an alert within the limit`);
}

async function assertAlertRefused(box, value, limit, label) {
  await box.fill(value);
  h.assert(await box.inputValue() === value, `${label}: the alert box cut what was typed`);
  h.assert(await box.evaluate((field, max) => !field.checkValidity() && field.validationMessage.includes(String(max)), limit),
    `${label}: the over-long alert has no visible validation error naming the ${limit}-character limit`);
}

async function assertNoRecordPost(page, path, submit, label) {
  let sent = false;
  const record = request => {
    if (request.method() === 'POST' && path.test(new URL(request.url()).pathname)) {
      sent = true;
    }
  };
  page.on('request', record);
  try {
    await submit(page);
  } finally {
    page.off('request', record);
  }
  h.assert(!sent, `${label} sent the form with an over-long alert`);
}

async function openAddForm(s, term) {
  const search = await ui.clickOpensPopup(s.schedule, s.schedule.locator('#search a, a:has-text("Search")').first(),
    { context: s.context, recorder: s.recorder, label: 'add-search', timeout: TIMEOUT });
  await search.locator('#keyword, input[name="keyword"]').first().fill(term);
  await search.locator("input[type='submit']").first().click();
  await search.waitForLoadState('networkidle').catch(() => {});
  await search.locator("form[action$='/demographic/ViewDemographicAddARecordHtm'] button[type='submit']").first().click();
  await search.locator('form[name="adddemographic"]').waitFor({ timeout: TIMEOUT });
  // The shared field-limit script applies its attributes during DOMContentLoaded.
  await search.waitForLoadState('domcontentloaded');
  return search;
}

async function fillBasics(add, last, first) {
  const form = add.locator('form[name="adddemographic"]');
  await form.locator('input[name="last_name"]').fill(last);
  await form.locator('input[name="first_name"]').fill(first);
  await form.locator('select[name="sex"]').selectOption('F');
  await form.locator('input[name="inputDOB"]').fill('1985-07-09');
  await form.locator('input[name="postal"]').fill('K1A0B1');
  return form;
}

async function submitAdd(add) {
  await h.withExpectedDialogs(add, () => add.locator('input[type="submit"][value="Add Record"]').first().click(), { accept: true });
  await add.waitForLoadState('networkidle', { timeout: TIMEOUT }).catch(() => {});
}

async function workflow(s) {
  const { sql, marker } = s;
  const tag = 'FAKE-PW' + marker.slice(-6);
  s.cleanup(() => b.removeTaggedPatients(sql, tag, marker, removeMarkedPatients));
  const where = (suffix) => `last_name LIKE ${h.sqlString(tag + suffix + '%')}`;
  const T = b.TOKENS;
  // The form upper-cases the name boxes on blur (upCaseCtrl), by design: expected values are upper-cased.
  const typed = {
    last: tag + T.apostrophe,
    first: T.latin,
    middle: `${T.cjk} ${T.emoji} ${T.entity} ${T.quotes} ${T.backslash} ${T.percent} ${T.plus} ${T.semicolon}`,
    address: `12 O'Neil St, Apt #5 & "B" ${T.backslash} ${T.percent} ${T.plus} ${T.semicolon} ${T.entity}`,
    city: `Zoë-Ålesund ${T.cjk}`,
    comment: `${T.cjk} ${T.emoji} ${T.entity} ${T.quotes} ${T.backslash} ${T.percent} ${T.plus} ${T.semicolon} ${T.latin}`,
  };
  const stored = {
    last_name: typed.last.toUpperCase(), first_name: typed.first.toUpperCase(), middleNames: typed.middle.toUpperCase(),
    address: typed.address, city: typed.city,
  };
  let add;
  let id;

  await s.step('Add Record stores names, address and comment with special characters byte for byte', async () => {
    add = await openAddForm(s, tag);
    const form = await fillBasics(add, typed.last, typed.first);
    await form.locator('input[name="middleNames"]').fill(typed.middle);
    await form.locator('input[name="address"]').fill(typed.address);
    await form.locator('input[name="city"]').fill(typed.city);
    await form.locator('textarea[name="phoneComment"]').fill(typed.comment);
    await form.locator('input[name="phone"]').fill('613-555-0188');
    await submitAdd(add);
    await expectValue(sql, `SELECT COUNT(*) FROM demographic WHERE ${where("O'")}`, '1', 'Add Record did not store the patient');
    id = sql.value(`SELECT demographic_no FROM demographic WHERE ${where('')}`);
    h.assert(/^[1-9]\d*$/.test(id), 'The stored patient was not found by its run tag');
    for (const [column, value] of Object.entries(stored)) {
      b.assertStored(sql, 'demographic', column, `demographic_no=${id}`, value, `Add form ${column}`);
    }
    b.assertStored(sql, 'demographicExt', 'value', `demographic_no=${id} AND key_val='phoneComment'`, typed.comment, 'Add form phone comment');
  });

  await s.step('the new Master Record shows the stored text unchanged (no entity or encoding damage)', async () => {
    await add.getByRole('link', { name: /Go to record/i }).first().click();
    await add.locator('#editBtn').waitFor({ timeout: TIMEOUT });
    const text = await add.locator('body').innerText();
    for (const [label, value] of [['address', typed.address], ['city', typed.city]]) {
      h.assert(text.includes(value), `The Master Record does not display the ${label} exactly as typed (a literal "&amp;" or an accent was altered)`);
    }
    h.assert(text.includes(stored.middleNames), 'The Master Record does not display the middle names exactly as stored');
  });

  await s.step('the Edit form redisplays every value identically and an unchanged Update changes no column', async () => {
    await add.locator('#editBtn').click();
    await add.locator('#editDemographic').waitFor({ state: 'visible', timeout: TIMEOUT });
    const shown = async (name) => add.locator(`#editDemographic [name="${name}"]`).first().inputValue();
    for (const [input, column] of [['nameUsed', 'pref_name'], ['pronouns', 'pronoun'], ['gender', 'gender']]) {
      const limit = await add.locator(`#editDemographic [name="${input}"]`).getAttribute('data-code-point-maxlength');
      h.assert(Number(limit) === b.columnLength(sql, 'demographic', column), `Edit form ${input} has an incorrect limit`);
    }
    const wrong = [];
    for (const [input, value] of [['last_name', stored.last_name], ['first_name', stored.first_name], ['middleNames', stored.middleNames],
      ['address', typed.address], ['city', typed.city], ['phoneComment', typed.comment]]) {
      if (await shown(input) !== value) wrong.push(input);
    }
    h.assert(wrong.length === 0, `The Edit form does not redisplay what was stored: ${wrong.join(', ')}`);
    const before = sql.rows(`SELECT HEX(last_name), HEX(first_name), HEX(middleNames), HEX(address), HEX(city) FROM demographic WHERE demographic_no=${id}`)[0].join('|');
    const beforeComment = sql.value(`SELECT HEX(value) FROM demographicExt WHERE demographic_no=${id} AND key_val='phoneComment'`);
    await ui.clickAndAwaitReload(add, add.locator('#updateButton input[type="submit"]').first(), { timeout: TIMEOUT, label: 'Update Record' });
    const after = sql.rows(`SELECT HEX(last_name), HEX(first_name), HEX(middleNames), HEX(address), HEX(city) FROM demographic WHERE demographic_no=${id}`)[0].join('|');
    h.assert(after === before, 'An Update Record with no edits altered the stored names or address (re-encoding on save)');
    h.assert(sql.value(`SELECT HEX(value) FROM demographicExt WHERE demographic_no=${id} AND key_val='phoneComment'`) === beforeComment,
      'An Update Record with no edits altered the stored phone comment (re-encoding on save)');
    await add.close();
  });

  const limitMismatches = [];
  await s.step('the add form declares each text limit from its database column', async () => {
    add = await openAddForm(s, tag + 'M');
    const mapping = [['last_name', 'last_name'], ['first_name', 'first_name'], ['middleNames', 'middleNames'], ['address', 'address'],
      ['city', 'city'], ['residentialAddress', 'residentialAddress'], ['residentialCity', 'residentialCity'], ['postal', 'postal'],
      ['phone', 'phone'], ['phone2', 'phone2'], ['email', 'email'], ['hin', 'hin'], ['sin', 'sin'], ['chart_no', 'chart_no'],
      // Name Used is stored whole in the alias; pref_name keeps only what fits (#5128).
      ['nameUsed', 'alias'], ['pronouns', 'pronoun'], ['gender', 'gender']];
    const mismatched = [];
    for (const [input, column] of mapping) {
      const box = add.locator(`form[name="adddemographic"] [name="${input}"]`).first();
      if (['nameUsed', 'pronouns', 'gender'].includes(input)) {
        h.assert(await box.evaluate(element => element.labels.length > 0), `The add ${input} field has no associated label`);
      }
      const attribute = ['nameUsed', 'pronouns', 'gender'].includes(input) ? 'data-code-point-maxlength' : 'maxlength';
      const limit = await box.getAttribute(attribute);
      const declared = b.columnLength(sql, 'demographic', column);
      if (limit === null) mismatched.push(`${input} has no ${attribute} (column ${column} holds ${declared})`);
      else if (Number(limit) !== declared) mismatched.push(`${input} ${attribute}=${limit} but column ${column} holds ${declared}`);
    }
    await add.close();
    // Reported in the last step, so the storage checks below still run when the form limits are wrong.
    limitMismatches.push(...mismatched);
  });

  // #5869: the alert is VARCHAR(255) counted in code points, and a textarea line break, one LF in the box, is
  // submitted and stored as CR LF. At the limit: max - 2 letters and one break (max as submitted). Over it: max - 1
  // letters and one break (max as LF, max + 1 as submitted, so only CR LF counting refuses it) and max - 1 letters
  // and two breaks.
  const alertMax = () => b.columnLength(sql, 'demographiccust', 'cust3');
  let alertPatient;

  await s.step('the add form counts an alert line break as CR LF: an alert at the limit is saved whole, one more is refused (#5869)', async () => {
    const max = alertMax();
    add = await openAddForm(s, tag + 'A');
    await fillBasics(add, tag + 'A', 'Alert');
    await assertAlertAndNoteLimits(add, 'adddemographic', sql, ALERT_AND_NOTE_COLUMNS.add);
    const alertBox = add.locator('textarea[name="cust3"]');
    await assertAlertRefused(alertBox, multiline(max - 1, 1), max, 'Add form alert one past the limit by a CR LF');
    const over = multiline(max - 1, 2);
    await assertAlertRefused(alertBox, over, max, 'Add form alert with two line breaks');
    await assertNoRecordPost(add, ADD_RECORD, submitAdd, 'Add Record');
    h.assert(sql.value('SELECT COUNT(*) FROM demographic WHERE last_name LIKE ?', [tag + 'A%']) === '0',
      'The patient was saved with an over-long alert');
    h.assert(await alertBox.inputValue() === over, 'The refused alert was cut');
    const atLimit = multiline(max - 2, 1);
    await assertAlertAccepted(alertBox, atLimit, 'Add form alert at the limit');
    await submitAdd(add);
    alertPatient = sql.value(`SELECT demographic_no FROM demographic WHERE ${where('A')}`);
    h.assert(/^[1-9]\d*$/.test(alertPatient), 'Add Record did not save the patient whose alert is at the limit');
    b.assertStored(sql, 'demographiccust', 'cust3', `demographic_no=${alertPatient}`, submitted(atLimit), 'Add form alert at the limit');
  });

  await s.step('the Edit form redisplays the alert at the limit whole and refuses one more without cutting or sending it (#5869)', async () => {
    const max = alertMax();
    const atLimit = multiline(max - 2, 1);
    await add.getByRole('link', { name: /Go to record/i }).first().click();
    await add.locator('#editBtn').click();
    const edit = add.locator('#editDemographic');
    await edit.waitFor({ state: 'visible', timeout: TIMEOUT });
    await add.waitForLoadState('domcontentloaded');
    await assertAlertAndNoteLimits(add, 'updatedelete', sql, ALERT_AND_NOTE_COLUMNS.edit);
    const alertBox = add.locator('textarea[name="alert"]');
    // The stored CR LF reads back as one LF in the box: the same value the Add form held.
    h.assert(await alertBox.inputValue() === atLimit, 'The Edit form does not redisplay the stored alert whole');
    h.assert(await alertBox.evaluate(field => field.checkValidity()), 'The Edit form refuses the alert it stored');
    await assertAlertRefused(alertBox, multiline(max - 1, 1), max, 'Edit form alert one past the limit by a CR LF');
    const over = multiline(max - 1, 2);
    await assertAlertRefused(alertBox, over, max, 'Edit form alert with two line breaks');
    await assertNoRecordPost(add, UPDATE_RECORD, submitEdit, 'Update Record');
    b.assertStored(sql, 'demographiccust', 'cust3', `demographic_no=${alertPatient}`, submitted(atLimit), 'Refused Edit form alert');
    h.assert(await alertBox.inputValue() === over, 'The refused edit was cut');
    await add.close();
  });

  await s.step('a surname of exactly the column length is stored whole and one more character is visibly limited', async () => {
    const max = b.columnLength(sql, 'demographic', 'last_name');
    const exact = b.exactly(max, tag + 'E');
    add = await openAddForm(s, tag + 'E');
    const form = await fillBasics(add, exact, 'Edge');
    await submitAdd(add);
    b.assertStored(sql, 'demographic', 'last_name', where('E'), exact.toUpperCase(), 'Surname at the column length');
    await add.close();
    const over = b.exactly(max + 1, tag + 'V');
    add = await openAddForm(s, tag + 'V');
    const overForm = await fillBasics(add, over, 'Over');
    const accepted = await overForm.locator('input[name="last_name"]').inputValue();
    h.assert(b.cpLength(accepted) <= max, 'The surname box accepted more characters than the column holds');
    await submitAdd(add);
    b.assertStored(sql, 'demographic', 'last_name', where('V'), accepted.toUpperCase(), 'Surname typed past the column');
    await add.close();
  });

  await s.step('preferred name, pronoun and gender accept supplementary characters up to their code-point limits', async () => {
    add = await openAddForm(s, tag + 'Q');
    const form = await fillBasics(add, tag + 'Q', 'Wide');
    const accepted = [];
    for (const [input, column] of [['nameUsed', 'pref_name'], ['pronouns', 'pronoun'], ['gender', 'gender']]) {
      const limit = b.columnLength(sql, 'demographic', column);
      const box = form.locator(`input[name="${input}"]`);
      await box.fill('😀'.repeat(limit + 1));
      // Name fields deliberately uppercase on blur; compare storage with that displayed value.
      await box.press('Tab');
      const value = await box.inputValue();
      h.assert(value === '😀'.repeat(limit), `${input} did not enforce its column limit in Unicode code points`);
      accepted.push([column, value]);
    }
    await submitAdd(add);
    for (const [column, value] of accepted) {
      b.assertStored(sql, 'demographic', column, where('Q'), value, `Displayed add form ${column}`);
    }
  });

  await s.step('an overlong update is refused without changing any submitted patient fields', async () => {
    const before = sql.value(`SELECT CONCAT(HEX(pref_name),'|',HEX(city)) FROM demographic WHERE ${where('Q')}`);
    await add.getByRole('link', { name: /Go to record/i }).first().click();
    await add.locator('#editBtn').click();
    await add.locator('#editDemographic').waitFor({ state: 'visible', timeout: TIMEOUT });
    for (const [input, column] of [['nameUsed', 'pref_name'], ['pronouns', 'pronoun'], ['gender', 'gender']]) {
      const box = add.locator(`#editDemographic [name="${input}"]`);
      const limit = b.columnLength(sql, 'demographic', column);
      h.assert(await box.inputValue() === '😀'.repeat(limit), `Edit redisplay damaged supplementary ${input}`);
      await box.fill('😀'.repeat(limit + 1));
      await box.press('Tab');
      h.assert(await box.inputValue() === '😀'.repeat(limit), `Edit ${input} used UTF-16 units instead of code points`);
    }
    const preferred = add.locator('#editDemographic [name="nameUsed"]');
    await preferred.evaluate(element => { element.removeAttribute('maxlength'); element.removeAttribute('data-code-point-maxlength'); });
    await preferred.fill('P'.repeat(31));
    await add.locator('#editDemographic [name="city"]').fill('MUST NOT BE SAVED');
    const mark = failureMark(s.recorder);
    const responsePromise = add.waitForResponse(response => response.request().method() === 'POST'
      && h.pathOnly(response.url()).endsWith('/demographic/DemographicUpdate'));
    await ui.clickAndAwaitReload(add, add.locator('#updateButton input[type="submit"]').first(), { timeout: TIMEOUT, label: 'Overlong Update Record' });
    const response = await responsePromise;
    h.assert(response.status() === 400, `Overlong update answered HTTP ${response.status()} instead of 400`);
    consumeExpectedFailure(s.recorder, mark, { status: 400, path: /\/demographic\/DemographicUpdate$/ });
    h.assert(sql.value(`SELECT CONCAT(HEX(pref_name),'|',HEX(city)) FROM demographic WHERE ${where('Q')}`) === before,
      'A refused update still changed the patient record');
    h.assert((await add.locator('body').innerText()).includes('maximum length'), 'The update refusal did not explain the field limit');
    await add.close();
  });

  for (const [input, column, suffix] of [['nameUsed', 'pref_name', 'P'], ['pronouns', 'pronoun', 'R'], ['gender', 'gender', 'G']]) {
    await s.step(`the server refuses overlong ${input} when its client limit is bypassed`, async () => {
      add = await openAddForm(s, tag + suffix);
      const form = await fillBasics(add, tag + suffix, 'Bypass');
      const box = form.locator(`input[name="${input}"]`);
      await box.evaluate(element => { element.removeAttribute('maxlength'); element.removeAttribute('data-code-point-maxlength'); });
      await box.fill(b.exactly(b.columnLength(sql, 'demographic', column) + 1, 'X'));
      const mark = failureMark(s.recorder);
      const responsePromise = add.waitForResponse(response => response.request().method() === 'POST'
        && h.pathOnly(response.url()).endsWith('/demographic/DemographicAddRecord'));
      await submitAdd(add);
      const response = await responsePromise;
      h.assert(response.status() === 400, `Overlong ${input} answered HTTP ${response.status()} instead of 400`);
      consumeExpectedFailure(s.recorder, mark, { status: 400, path: /\/demographic\/DemographicAddRecord$/ });
      h.assert(sql.value(`SELECT COUNT(*) FROM demographic WHERE ${where(suffix)}`) === '0',
        `A refused ${input} request still created a patient`);
      h.assert((await add.locator('body').innerText()).includes('maximum length'), 'The refusal did not explain the field limit');
      await add.close();
    });
  }

  await s.step('the add form limits agree with the database columns', async () => {
    h.assert(limitMismatches.length === 0, `Add form limits disagree with the database columns: ${limitMismatches.join('; ')}`);
  });
}

if (require.main === module) runWorkflow('boundary-demographic-text', workflow, { openPatient: false });
module.exports = { workflow };
