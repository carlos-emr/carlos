// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
// #7277. Fixed, fully synthetic Ontario month. No external billing or claim generation.
'use strict';
const assert = require('node:assert/strict');
const { bulk, withFixtureLock } = require('./fixture-db');
const h = require('../lib/playwright-harness');
const { app, base, legacy, config, sql, login, field, compact } = require('./billing-pairs');
const provider = '727727',
  doctor = '960728';
const two = (n) => String(n).padStart(2, '0');
const time = (minute) => two(Math.floor(minute / 60)) + ':' + two(minute % 60);
const date = (d) => '2026-11-' + two(2 + (d % 5) + Math.floor(d / 5) * 7);
const patterns = [
  // Fixture labels describe operator inputs, not clinical or adjudication rules.
  ['minor-child', 5, 'A001A', '460'],
  ['bp-followup', 62, 'A007A', '401'],
  ['teen-check', 13, 'K017A', '916'],
  ['injection', 47, 'A007A G372A', '285'],
  ['adult-minor', 32, 'A001A', '463'],
  ['flu-visit', 70, 'A007A G590A', '496'],
  ['preschool', 4, 'K017A', '916'],
  ['asthma-followup', 16, 'A007A', '493'],
  ['work-injury', 39, 'A007A', '845', 'WCB'],
  ['private-assessment', 36, 'A001A', '724', 'PAT'],
  ['blood-draw', 53, 'A007A G489A', '272'],
  ['infant-visit', 0, 'A007A', '382'],
  ['mental-health', 28, 'K005A', '300'],
  ['diabetes-followup', 68, 'K030A', '250'],
  ['counselling', 44, 'K013A', '309'],
  ['screening', 42, 'A007A G365A', '917'],
  ['adult-general', 57, 'A003A', '917'],
  ['immunization', 10, 'A007A G538A', '896'],
  ['palliative-followup', 83, 'K023A', '162'],
  ['consultation', 74, 'A005A', '427'],
];
function schedule() {
  const jobs = [];
  const lengths = [15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 30, 29, 30];
  for (let d = 0; d < 20; d++) {
    let minute = 480;
    for (let slot = 0; slot < 20; slot++) {
      const j = (slot * 7 + d * 3) % 20;
      let [label, age, codes, dx, payer = 'ODP'] = patterns[j];
      // Vary the mix across days. The same input schedule drives both applications.
      if (d >= 3) {
        if (label === 'blood-draw' && d % 3 === 0) codes = 'A007A';
        if (label === 'adult-minor' && d % 4 === 0) codes = 'A007A';
        if (label === 'flu-visit' && d % 4 === 1) codes = 'A007A';
        if (label === 'minor-child' && d % 5 === 3) payer = 'PAT';
        if (label === 'bp-followup' && d % 3 === 1) codes = 'A007A G489A';
        if (label === 'injection' && d % 4 === 2) codes = 'A007A';
      }
      const returning = d >= 10 && label.endsWith('-followup');
      const index = (returning ? d - 10 : d) * 20 + j;
      const patient = 731000 + index;
      const years = age > 0 ? age + (index % 3) : 0;
      const sex = label === 'screening' ? 'F' : (index + Math.floor(index / 20)) % 2 ? 'M' : 'F';
      const length = lengths[j];
      jobs.push({
        appt: 732000 + jobs.length,
        patient,
        day: date(d),
        start: time(minute),
        end: time(minute + length),
        length,
        label,
        years,
        sex,
        returning,
        codes: codes.split(' '),
        dx,
        payer,
      });
      minute += length;
    }
    assert.equal(minute, 960);
  }
  assert.equal(jobs.length, 400);
  assert.equal(new Set(jobs.map((v) => v.patient)).size, 360);
  assert.equal(new Set(jobs.map((v) => v.day)).size, 20);
  for (const j of jobs) {
    assert.ok(j.length >= 15 && j.length <= 31);
    const weekday = new Date(j.day).getUTCDay();
    assert.ok(weekday >= 1 && weekday <= 5);
    if (j.returning) {
      const prior = jobs.find((v) => v.patient === j.patient);
      assert.equal(Date.parse(j.day) - Date.parse(prior.day), 14 * 86400000);
      assert.equal(prior.sex, j.sex);
      assert.equal(prior.years, j.years);
    }
  }
  return jobs;
}
const jobs = schedule();
function setup() {
  const patients = jobs.filter((j) => !j.returning);
  assert.deepEqual(
    sql(`SELECT provider_no FROM provider WHERE provider_no=? OR ohip_no=?`, [provider, doctor]),
    []
  );
  assert.deepEqual(
    sql('SELECT appointment_no FROM appointment WHERE appointment_no BETWEEN 732000 AND 732399'),
    []
  );
  assert.deepEqual(
    sql('SELECT demographic_no FROM demographic WHERE demographic_no BETWEEN 731000 AND 731399'),
    []
  );
  assert.deepEqual(
    sql(
      "SELECT id FROM billing_on_cheader1 WHERE appointment_no BETWEEN 732000 AND 732399 OR provider_no='727727'"
    ),
    []
  );
  sql.transaction([
    {
      query: `INSERT INTO provider(provider_no,last_name,first_name,provider_type,specialty,sex,ohip_no,billing_no,status,lastUpdateDate)
        VALUES(?,'FAKE-FAMILY','Demo','doctor','FAMILY','F',?,?,'1',NOW())`,
      parameters: [provider, doctor, doctor],
    },
    {
      query: "INSERT INTO providersite(provider_no,site_id) SELECT ?,site_id FROM providersite WHERE provider_no='999998'",
      parameters: [provider],
    },
    bulk(`INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,
        sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate,hin,ver,middleNames,pref_name,
        lastUpdateUser,address,city,postal,phone,phone2,email,chart_no,family_doctor,patient_status_date,date_joined)`,
      `(?,?,'Demo',?,'06','03',?,'AC',?,'ON','ON','NR',NOW(),?,'ZZ','','','999998','SYNTHETIC','Ottawa','K1A0B1',
        '','','',?,'',CURDATE(),CURDATE())`,
      patients.map((j) => [j.patient, 'FAKE-FP' + j.patient, String(2026 - j.years), j.sex, provider,
        '9000' + j.patient, 'QA' + j.patient])),
    bulk(`INSERT INTO appointment(appointment_no,provider_no,appointment_date,start_time,end_time,name,demographic_no,
        notes,reason,location,resources,type,style,billing,status,createdatetime,updatedatetime,creator,lastupdateuser)`,
      "(?,?,?,?,?,?,?,'QA7277',?,'','','','','','t',NOW(),NOW(),'999998','999998')",
      jobs.map((j) => [j.appt, provider, j.day, j.start, j.end, 'FAKE-FP' + j.patient + ',Demo', j.patient, j.label])),
  ]);
}
async function bill(c, j) {
  const p = await c.newPage();
  const alerts = [];
  p.on('dialog', async (d) => {
    alerts.push(compact(d.message()));
    await d.accept();
  });
  p.setDefaultTimeout(45000);
  try {
    const args = new URLSearchParams({
      billRegion: 'ON',
      billForm: 'MFP',
      hotclick: '',
      appointment_no: String(j.appt),
      demographic_name: 'FAKE-FP' + j.patient + ',Demo',
      status: 't',
      demographic_no: String(j.patient),
      providerview: provider,
      user_no: '999998',
      apptProvider_no: provider,
      appointment_date: j.day,
      start_time: j.start + ':00',
      bNewForm: '1',
    });
    const res = await p.goto(base + (legacy ? '/billing.do?' : '/billing?') + args, {
      waitUntil: 'domcontentloaded',
    });
    assert.equal(res.status(), 200);
    const choose = async (k, prefix) => {
      const el = field(p, k);
      if ((await el.inputValue()).startsWith(prefix)) return;
      const option = await el
        .locator('option')
        .evaluateAll((es, s) => es.find((e) => e.value.startsWith(s))?.value, prefix);
      assert.ok(option, k + ' missing ' + prefix);
      await el.selectOption(option);
    };
    if (j.payer === 'PAT') await Promise.all([p.waitForNavigation(), choose('xml_billtype', 'PAT')]);
    else await choose('xml_billtype', j.payer);
    await choose('xml_provider', provider);
    await choose('xml_visittype', '00');
    await choose('xml_location', '3866');
    await choose('xml_slicode', 'OFF');
    const formDay = await field(p, 'service_date').inputValue();
    assert.equal(formDay, j.day);
    for (const [i, code] of j.codes.entries()) {
      await field(p, 'serviceCode' + i).fill(code);
      await field(p, 'serviceUnit' + i).fill('1');
    }
    await field(p, 'dxCode').fill(j.dx);
    if (j.label === 'consultation') {
      await field(p, 'referralCode').fill('234567');
      await field(p, 'referralDocName').fill('FAKE-REF');
    }
    await p.keyboard.press('Escape');
    await Promise.all([p.waitForNavigation(), field(p, 'submit').click()]);
    const review = compact(await p.locator('body').innerText());
    if (process.env.PAIR_DEBUG) console.error('%s %s', j.appt, review.slice(0, 600));
    assert.ok(review.includes('FAKE-FP' + j.patient) && review.includes(j.day), 'Review patient or date mismatch');
    const save = p.getByRole('button', { name: 'Save', exact: true }).first();
    if (!(await save.isVisible())) {
      console.error('%s %s', j.appt, review.slice(-330));
      process.exitCode = 1;
      return { appt: j.appt, alerts, stop: 'no Save' };
    }
    const total = await field(p, 'total').inputValue();
    const [answer] = await Promise.all([
      p.waitForResponse((r) => r.request().isNavigationRequest() && r.request().method() === 'POST'),
      save.click(),
    ]);
    assert.equal(answer.status(), 200);
    return { appt: j.appt, alerts, total, http: answer.status() };
  } finally {
    await p.close().catch(() => {});
  }
}
async function main() {
  assert.equal(process.env.QA_7277_DISPOSABLE, 'yes');
  assert.equal(process.env.QA_7277_FAMILY_MONTH, 'yes');
  assert.equal(String(config.baseUrl), 'http://127.0.0.1:19081/carlos');
  return withFixtureLock(sql, runMonth);
}
async function runMonth() {
  if (process.env.MONTH_SETUP === 'yes') setup();
  assert.deepEqual(
    sql(
      "SELECT COUNT(*) FROM appointment WHERE appointment_no BETWEEN 732000 AND 732399 AND notes='QA7277' AND provider_no='727727'"
    ),
    [['400']]
  );
  const done = new Set(
    sql("SELECT appointment_no FROM billing_on_cheader1 WHERE provider_no='727727'").flat().map(Number)
  );
  const todo = jobs.filter((j) => !done.has(j.appt)).slice(0, Number(process.env.MONTH_LIMIT || 400));
  const browser = await h.launchBrowser(config);
  try {
    const c = await login(browser);
    let errors = 0;
    async function lane() {
      while (todo.length && errors < 5) {
        const j = todo.shift();
        try {
          console.log(JSON.stringify(await bill(c, j)));
        } catch (e) {
          ++errors;
          console.error('%s %s', j.appt, e.stack.slice(0, 360));
          process.exitCode = 1;
        }
      }
    }
    await Promise.all(Array.from({ length: Number(process.env.MONTH_LANES || 2) }, lane));
  } finally {
    await browser.close();
  }
}
if (require.main === module)
  main().catch((e) => {
    console.error(e.stack.slice(0, 500));
    process.exitCode = 1;
  });
module.exports = { jobs, provider };
