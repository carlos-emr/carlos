// SPDX-License-Identifier: GPL-2.0-or-later
// Supplemental, independent OSCAR 19 controls, excluded from case growth.
'use strict';
const { execFileSync } = require('node:child_process');
const { h, assert, env, quote } = require('./local');
const { base, config, legacy, login } = require('../../billing-pairs');
const births = require('./birth').cases();
const fracture = require('./fracture');
const routes = {
  master: '/demographic/demographiceditdemographic.jsp?demographic_no=',
  consult: '/oscarEncounter/oscarConsultationRequest/DisplayDemographicConsultationRequests.jsp?proNo=999998&de=',
  chart: '/oscarEncounter/IncomingEncounter.do?providerNo=999998&appointmentNo=&demographicNo=',
  rx: '/oscarRx/choosePatient.do?providerNo=999998&demographicNo=',
};
function query(input) {
  return execFileSync(
    'docker',
    [
      'exec',
      '-i',
      'round19db',
      'mysql',
      '--defaults-extra-file=/opt/demo/client.cnf',
      '--default-character-set=utf8',
      '-NB',
      'oscarround',
    ],
    { input: input + ';\n', encoding: 'utf8' }
  ).trim();
}
function plan() {
  return [...births, ...fracture.cases()];
}
async function screen(p, t) {
  const r = await p.goto(base + routes[t.view] + t.id, { waitUntil: 'domcontentloaded' });
  const body = (await p.locator('body').innerText()).replace(/\s+/g, ' ');
  const first = body.indexOf('751');
  const chart = await p
    .locator('#age,#dob')
    .evaluateAll((els) => els.map((el) => [el.id, el.innerText, el.title]));
  if (env.ROUND_DEBUG)
    console.error(t.key, r.status(), body.slice(Math.max(first - 60, 0), Math.max(first, 0) + 155), chart);
  const patient = body.toUpperCase().includes('FAKE-FU' + t.id);
  const found = {
    master: body.match(/(\d+\s*years)/i)?.[1],
    consult: body.match(/Sample F\s*(\d+)/)?.[1],
    chart: chart[0]?.[0] === 'age' ? chart[0][2] : chart[0]?.[1],
    rx: body.match(/DOB:\s*(.*?)\s*PREFERRED PHARMACY:/i)?.[1],
  };
  return [r.status(), patient, patient ? (found[t.view] ?? 'unread') : 'unavailable'];
}
async function calculator(p, t) {
  if (!p.url().endsWith('/OsteoporoticFracture.jsp')) {
    const r = await p.goto(base + '/oscarEncounter/calculators/OsteoporoticFracture.jsp');
    assert.equal(r.status(), 200);
  }
  const options = ['1', '0', '-1', '-2', '< -2.5'];
  await fracture.calculate(p, t.sex === 'F' ? 'M' : 'F', t.i === 0 ? 86 : 51, options[(t.j + 2) % 5]);
  await fracture.calculate(p, t.sex, t.age, t.label);
  return p.evaluate(({ i, j }) => {
    const cell = document.getElementById('cell[' + (i + 1) + '][' + (j + 1) + ']');
    const label = document.querySelector('[name=tScore]').selectedOptions[0].textContent;
    const header =
      document.getElementById('cell[1][0]').parentElement.previousElementSibling.cells[j + 1].innerText;
    const text = document.querySelector('[name=prediction]').value;
    const value = text.match(/10 Year Probability:\s*([\d.]+)\s*%/i)?.[1];
    return [
      200,
      label.replace(/\s/g, ''),
      header.replace(/\s/g, ''),
      Number(cell.innerText),
      value ? Number(value) : null,
    ];
  }, t);
}
async function main() {
  for (const k of ['QA_7277_DISPOSABLE', 'QA_7277_SCALE', 'QA_7277_ROUND', 'QA_7277_OSCAR19'])
    assert.equal(env[k], 'yes', k);
  assert.ok(legacy);
  assert.equal(String(base), 'http://127.0.0.1:19083/oscar');
  const patients = births.filter((t) => t.view === 'master');
  if (env.SCALE_SEED === 'yes') {
    assert.equal(query('SELECT COUNT(*) FROM demographic'), '0', 'Use a fresh OSCAR Ontario demo');
    const values = patients.map(
      (t) =>
        '(' +
        [t.id, 'FAKE-FU' + t.id, 'Sample', ...t.dob, 'F', 'AC', '999998', 'ON', 'ON', 'NR', '2026-06-01', '', '']
          .map((v) => (v === null ? 'NULL' : quote(v)))
          .join(',') +
        ')'
    );
    query(
      'INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,date_of_birth,sex,patient_status,provider_no,hc_type,province,roster_status,lastUpdateDate,hin,ver) VALUES ' +
        values.join(',')
    );
    query(
      "UPDATE demographic SET middleNames='',pref_name='',lastUpdateUser='999998',address='FAKE-ROAD',city='Ottawa',postal='K1A0B1',phone='',phone2='',email='',chart_no=CONCAT('FU',demographic_no),family_doctor='',patient_status_date=CURDATE(),date_joined=CURDATE() WHERE demographic_no BETWEEN 751860 AND 751889 AND last_name=CONCAT('FAKE-FU',demographic_no)"
    );
    query(
      "INSERT INTO admission(client_id,program_id,provider_no,admission_date,admission_notes,admission_status,lastUpdateDate,temporary_admission_flag,automatic_discharge,admission_from_transfer,discharge_from_transfer) SELECT d.demographic_no,p.id,'999998',CURDATE(),'Synthetic QA 7277','current',NOW(),0,0,0,0 FROM demographic d JOIN program p ON p.name='OSCAR' WHERE d.demographic_no BETWEEN 751860 AND 751889 AND d.last_name=CONCAT('FAKE-FU',d.demographic_no) AND NOT EXISTS (SELECT 1 FROM admission a WHERE a.client_id=d.demographic_no)"
    );
  }
  assert.equal(
    query("SELECT COUNT(*) FROM demographic WHERE last_name=CONCAT('FAKE-FU',demographic_no)"),
    String(patients.length)
  );
  const browser = await h.launchBrowser(config);
  try {
    const ctx = await login(browser);
    const p = await ctx.newPage();
    for (const t of plan().filter((t) => new RegExp(env.SCALE_CASE || '.').test(t.key))) {
      const observed = t.view ? await screen(p, t) : await calculator(p, t);
      console.log(JSON.stringify({ id: t.key, app: 'OSCAR19', observed }));
    }
  } finally {
    await browser.close();
  }
}
if (require.main === module)
  main().catch((e) => {
    console.error(e.stack.slice(0, 520));
    process.exitCode = 2;
  });
module.exports = { plan };
