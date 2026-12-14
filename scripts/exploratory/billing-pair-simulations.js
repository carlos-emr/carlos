// SPDX-License-Identifier: GPL-2.0-or-later
// Two claims / three services per fixture. Local simulation only, no disk creation.
'use strict';
const assert = require('node:assert/strict');
const h = require('../lib/playwright-harness');
const { app, base, legacy, config, sql, seed, login, field, compact } = require('./billing-pairs');
const cases = [
  ['control', {}],
  ['second line zero units', { units: '0' }],
  ['second line blank units', { units: '' }],
  ['second line 99', { units: '99', fee: '99.00' }],
  ['second line 100', { units: '100', fee: '100.00' }],
  ['second line 3 units indivisible', { units: '3', fee: '5.00' }],
  ['second line zero fee', { fee: '0.00' }],
  ['second line negative fee', { fee: '-1.00' }],
  ['second line 5000', { fee: '5000.00' }],
  ['second line over 5000', { fee: '5000.01' }],
  ['second line missing dx', { dx: '' }],
  ['second line short dx', { dx: '25' }],
  ['second line invalid dx', { dx: 'XYZ' }],
  ['second line repeated service', { code: 'A007A' }],
  ['second line invalid service', { code: 'X734A' }],
  ['second line date before header', { offset: -1 }],
  ['second line date after header', { offset: 1 }],
  ['header total too high', { total: '50.00' }],
  ['header total too low', { total: '0.00' }],
  ['second header missing referral', { code: 'A005A', ref: '' }],
  ['short referral', { ref: '12345' }],
  ['short health number', { hin: '987654321' }],
  ['invalid version', { ver: '##' }],
  ['missing master hospital', { visit: '02', location: 'HIP', facility: '', code: 'C002A' }],
  ['master hospital control', { visit: '02', location: 'HIP', code: 'C002A' }],
  ['missing admission hospital', { visit: '02', location: 'HIP', admission: null, code: 'C002A' }],
  ['future admission hospital', { visit: '02', location: 'HIP', admission: '2026-10-01', code: 'C002A' }],
  ['unknown location hospital', { visit: '02', location: 'XYZ', code: 'C002A' }],
  ['institution missing facility', { visit: '04', location: 'RTF', facility: '', code: 'W001A' }],
  ['missing location clinic', { location: '' }],
  ['manual review flag', { review: 'Y' }],
  ['second line marked deleted', { item: 'D' }],
  ['second line marked billed', { item: 'B' }],
  ...['S', 'B', 'D', 'P', 'W', 'N'].map((status) => ['second header and lines status ' + status, { status }]),
  ['private patient', { payer: 'PAT', status: 'P' }],
  ['workers compensation', { payer: 'WCB', status: 'W' }],
  ['do not bill', { payer: 'NOT', status: 'N' }],
  ['IFH', { payer: 'IFH' }],
  ['two omissions', { units: '0', ref: '12345' }],
];
const day = '2026-09-16';
const value = (s) => (s === null ? 'NULL' : "'" + String(s).replaceAll("'", "''") + "'");
function fixture(patient) {
  const ids = [];
  for (const offset of [0, 1]) {
    const dayOfMonth = 15 + offset;
    const [[id]] =
      sql(`INSERT INTO billing_on_cheader1(header_id,hin,ver,dob,pay_program,payee,ref_num,facilty_num,
      admission_date,location,demographic_no,provider_no,appointment_no,demographic_name,sex,billing_date,billing_time,
      total,paid,status,comment1,visittype,provider_ohip_no,creator,ref_lab_num,man_review,provider_rma_no,apptProvider_no,asstProvider_no)
      VALUES(0,'9876543217','ZZ','19800102','HCP','P','123456','3866','2026-09-01','OFF',${patient},'999998',0,
      'FAKE-PAIR${patient},Control','2','2026-09-${dayOfMonth}','09:00:00',${offset ? 39.8 : 77.2},0,'O','FAKE-SIM7277',
      '00','960727','999998','','','','none',''); SELECT LAST_INSERT_ID()`);
    assert.match(id, /^\d+$/);
    sql(`INSERT INTO billing_on_item(ch1_id,service_code,fee,ser_num,service_date,dx,status,dx1,dx2)
      VALUES(${id},'${offset ? 'A007A' : 'A005A'}',${offset ? 34.7 : 77.2},'1','2026-09-${dayOfMonth}','250','O','','')`);
    if (offset)
      sql(`INSERT INTO billing_on_item(ch1_id,service_code,fee,ser_num,service_date,dx,status,dx1,dx2)
      VALUES(${id},'G700A',5.10,'1','${day}','250','O','','')`);
    ids.push(id);
  }
  return ids;
}
function patch(id, patient, overrides) {
  const v = {
    code: 'G700A',
    units: 1,
    fee: '5.10',
    dx: '250',
    ref: '123456',
    hin: '9876543217',
    ver: 'ZZ',
    visit: '00',
    location: 'OFF',
    facility: '3866',
    admission: '2026-09-01',
    status: 'O',
    review: '',
    payer: 'HCP',
    offset: 0,
    ...overrides,
  };
  return sql(
    `START TRANSACTION;
    UPDATE billing_on_cheader1 SET hin=${value(v.hin)},ver=${value(v.ver)},pay_program=${value(v.payer)},status=${value(v.status)},
    ref_num=${value(v.ref)},facilty_num=${value(v.facility)},admission_date=${value(v.admission)},visittype=${value(v.visit)},
    man_review=${value(v.review)},location=${value(v.location)},total=${v.total || (34.7 + Number(v.fee)).toFixed(2)}
    WHERE id=${id} AND demographic_no=${patient} AND comment1='FAKE-SIM7277';
    UPDATE billing_on_item SET status=${value(v.status)} WHERE ch1_id=${id};
    UPDATE billing_on_item SET service_code=${value(v.code)},ser_num=${value(v.units)},fee=${v.fee},dx=${value(v.dx)},
    service_date=DATE_ADD('${day}',INTERVAL ${v.offset} DAY),status=${value(v.item || v.status)}
    WHERE ch1_id=${id} ORDER BY id DESC LIMIT 1;COMMIT;` + snapshot(patient)
  );
}
function snapshot(patient) {
  return `SELECT h.id,h.status,h.total,i.id,i.status,i.service_code,i.ser_num,i.fee,i.service_date,i.dx
    FROM billing_on_cheader1 h JOIN billing_on_item i ON i.ch1_id=h.id
    WHERE h.demographic_no=${patient} ORDER BY h.id,i.id`;
}
async function run() {
  assert.equal(process.env.QA_7277_DISPOSABLE, 'yes');
  assert.equal(process.env.QA_7277_BILLING_PAIRS, 'yes');
  assert.equal(String(config.baseUrl), 'http://127.0.0.1:19081/carlos');
  const patient = Number(process.env.PAIR_SIM_ID || 729450);
  assert.deepEqual(
    sql(
      "SELECT id FROM billing_on_cheader1 WHERE provider_no='999998' AND billing_date BETWEEN '2026-09-14' AND '2026-09-17'"
    ),
    []
  );
  seed(patient);
  const [, id] = fixture(patient);
  const browser = await h.launchBrowser(config);
  try {
    const context = await login(browser);
    const p = await context.newPage();
    const open = async (start, end) => {
      await p.goto(
        base + '/billing/CA/ON/' + (legacy ? 'billingOHIPsimulation.jsp' : 'ViewBillingOHIPsimulation')
      );
      await field(p, legacy ? 'provider' : 'providers').selectOption('999998');
      for (const [name, d] of [
        ['xml_vdate', start],
        ['xml_appointment_date', end],
      ]) {
        const input = legacy ? field(p, name) : p.locator('#' + name);
        await input.fill('2026-09-' + d);
        await p.locator('body').click({ position: { x: 2, y: 2 } });
        assert.equal(await input.inputValue(), '2026-09-' + d);
      }
      return (
        await Promise.all([
          p.waitForNavigation(),
          p
            .locator(legacy ? '[type=submit]' : '#serviceform button[type=submit]')
            .first()
            .click(),
        ])
      )[0];
    };
    const tasks = [
      ...cases,
      ...[
        [15, 15],
        [16, 16],
        [15, 16],
        [14, 15],
        [16, 17],
        [17, 17],
      ].map(([a, b]) => ['window ' + a + '-' + b, {}, a, b]),
    ];
    for (const [i, [name, overrides, start, end]] of tasks.entries()) {
      const before = patch(id, patient, overrides);
      assert.equal(before.length, 3);
      const res = i === 0 || start ? await open(start || 14, end || 16) : await p.reload();
      const text = compact(await p.locator('body').innerText());
      assert.deepEqual(sql(snapshot(patient)), before);
      const count = text.match(/(\d+) RECORDS? PROCESSED/i)?.[1];
      const errors = text.match(/(\d+) ERROR/i)?.[1];
      const codes = [...new Set(['A005A', 'A007A', overrides.code || 'G700A'])].filter((code) =>
        text.includes(code)
      );
      const verdict = /Billing information could not be validated/i.test(text)
        ? 'rejected'
        : /FAIL|please correct the errors/i.test(text)
          ? 'flag'
          : /\bPass\b/i.test(text)
            ? 'pass'
            : 'other';
      if (i === 0 || !count || verdict === 'other') console.error(name, text.slice(-510));
      console.log(JSON.stringify({ app, name, http: res.status(), count, errors, codes, verdict }));
    }
  } finally {
    await browser.close();
  }
}
run().catch((e) => {
  console.error(e.stack.slice(0, 500));
  process.exitCode = 1;
});
