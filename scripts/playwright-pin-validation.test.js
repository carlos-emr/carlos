/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const path = require('node:path');
const test = require('node:test');
const { spawnSync } = require('node:child_process');

/*
 * Several checks run one script under several manifest entries and pick the finding a run pins with an
 * environment variable (ALLERGY_PIN, MCEDT_PIN, ECHART_VERIFY_PIN, ECHART_ISSUES_PIN, LAB_FLOWSHEET_PIN, BC_REPROCESS_PIN, and the claim lists
 * FORM_CATALOG_ONLY / FORM_CATALOG_EXCEPT, ROURKE_GROWTH_ONLY / ROURKE_GROWTH_EXCEPT, CLINICAL_FORMS_ONLY / CLINICAL_FORMS_EXCEPT and CONSULT_CONFIG_ONLY / CONSULT_CONFIG_EXCEPT). A bad value is an error of the RUN, so it is
 * judged when the check runs and never when the module is required: a stray pin variable in the shell of
 * whoever runs the meta-tests must not fail a test that only requires the module. Each case runs in a child process because the variable is read once, at load.
 *
 * Only the pin is deferred. A check's other environment variables keep their own validation: the allergy check still
 * validates BASE_URL and MYSQL_HOST when its module loads, so "requiring never throws" holds for a bad pin and for
 * nothing else.
 */
const CASES = [
  { script: 'allergy-add-penicillin-playwright-checks.js', variable: 'ALLERGY_PIN', label: 'Allergy', good: ['', 'shortcut-id'],
    run: 'main({ cancellation: { throwIfCancelled() {}, run: (body) => body() } })' },
  { script: 'mcedt-mailbox-outbox-playwright-checks.js', variable: 'MCEDT_PIN', label: 'Mcedt', good: ['', 'short-name', 'plaintext'],
    run: 'workflow({})' },
  { script: 'echart-note-verify-appointment-status-playwright-checks.js', variable: 'ECHART_VERIFY_PIN', label: 'EchartVerify', good: ['', 'archive', 'billing'],
    run: 'workflow({})' },
  { script: 'echart-issues-filter-playwright-checks.js', variable: 'ECHART_ISSUES_PIN', label: 'EchartIssues',
    good: ['', 'editor', 'heading', 'resolve', 'panel', 'radios'], run: 'workflow({})' },
  { script: 'lab-to-flowsheet-playwright-checks.js', variable: 'LAB_FLOWSHEET_PIN', label: 'LabFlowsheet',
    good: ['', 'value', 'fraction', 'time', 'seconds'], run: 'workflow({})' },
  { script: 'billing-bc-reprocess-bill-playwright-checks.js', variable: 'BC_REPROCESS_PIN', label: 'BcReprocess',
    good: ['', 'inactive'], run: 'workflow({})' },
  // The two table-driven form checks select the (form, concern) pairs a run asserts with a pair of variables
  // (lib/form-claims.js); each variable is judged on its own, so each has its own case.
  { script: 'form-catalog-smoke-playwright-checks.js', variable: 'FORM_CATALOG_ONLY', label: 'FormCatalogOnly',
    good: ['', 'alpha', 'cesd.restore,falls.restore'], run: 'workflow({})' },
  { script: 'form-catalog-smoke-playwright-checks.js', variable: 'FORM_CATALOG_EXCEPT', label: 'FormCatalogExcept',
    good: ['', 'alpha', 'cesd.restore,falls.restore'], run: 'workflow({})' },
  // form-rourke2020-growth selects its pairs the same way.
  { script: 'form-rourke2020-growth-playwright-checks.js', variable: 'ROURKE_GROWTH_ONLY', label: 'RourkeGrowthOnly',
    good: ['', 'rourke2020', 'rourke2020.printnull,growthchart.printbmi'], run: 'workflow({})' },
  { script: 'form-rourke2020-growth-playwright-checks.js', variable: 'ROURKE_GROWTH_EXCEPT', label: 'RourkeGrowthExcept',
    good: ['', 'growth036', 'rourke2020.measuredate,growth036.printdob'], run: 'workflow({})' },
  { script: 'clinical-forms-save-reopen-playwright-checks.js', variable: 'CLINICAL_FORMS_ONLY', label: 'ClinicalFormsOnly',
    good: ['', 'vt', 'mhc.problems,mh14.problems'], run: 'workflow({})' },
  { script: 'clinical-forms-save-reopen-playwright-checks.js', variable: 'CLINICAL_FORMS_EXCEPT', label: 'ClinicalFormsExcept',
    good: ['', 'vt', 'mhc.reopen,mhc.print'], run: 'workflow({})' },
  // get-reject-consult-config selects its (action, concern) pairs the same way.
  { script: 'get-reject-consult-config-playwright-checks.js', variable: 'CONSULT_CONFIG_ONLY', label: 'ConsultConfigOnly',
    good: ['', 'addservice', 'enablerequest.get,updateservice.restricted'], run: 'workflow({})' },
  { script: 'get-reject-consult-config-playwright-checks.js', variable: 'CONSULT_CONFIG_EXCEPT', label: 'ConsultConfigExcept',
    good: ['', 'delservice', 'enablerequest.get,updateinstitution.restricted'], run: 'workflow({})' },
];

const CHILD_TIMEOUT_MS = 30000;

function child(script, variable, value, body) {
  const env = { ...process.env, [variable]: value };
  return spawnSync(process.execPath, ['-e', `const m = require(${JSON.stringify(path.join(__dirname, script))}); ${body}`],
    { env, encoding: 'utf8', timeout: CHILD_TIMEOUT_MS });
}

/**
 * How a child ended, for an assertion message. A child that never got to exit has a null status: spawnSync
 * timed it out (error ETIMEDOUT, then SIGTERM) or something else killed it. A host that pauses busy
 * processes, as one CPU guard does, turns a one-second require into a timeout; without this the failure
 * read as "threw while being required" with an empty stderr.
 */
function ending(result) {
  if (result.error) return `${result.error.code || result.error.message} (limit ${CHILD_TIMEOUT_MS} ms), signal ${result.signal}`;
  if (result.signal) return `killed by ${result.signal}`;
  return `exit status ${result.status}`;
}

for (const { script, variable, label, good, run } of CASES) {
  test(`shouldLoadWithoutThrowing_when${label}PinIsInvalid`, () => {
    const result = child(script, variable, 'not-a-pin', "console.log('loaded', typeof m.validatePin);");
    assert.equal(result.status, 0, `${script} threw while being required (${ending(result)}): ${result.stderr}`);
    assert.match(result.stdout, /loaded function/);
  });

  test(`shouldRefuseToRun_when${label}PinIsInvalid`, () => {
    const result = child(script, variable, 'not-a-pin',
      `m.${run}.then(() => { console.log('RESOLVED'); }, (error) => { console.log('REJECTED ' + error.message); });`);
    assert.equal(result.status, 0, `${script} (${ending(result)}): ${result.stderr}`);
    assert.match(result.stdout, new RegExp(`REJECTED ${variable} must be unset`), `${script} did not refuse a bad ${variable} when it ran`);
  });

  test(`shouldAcceptEveryDocumentedValue_for${label}Pin`, () => {
    for (const value of good) {
      const result = child(script, variable, value, 'm.validatePin(); console.log("accepted");');
      assert.equal(result.status, 0, `${script} refused ${variable}=${JSON.stringify(value)} (${ending(result)}): ${result.stderr}`);
      assert.match(result.stdout, /accepted/);
    }
  });
}

/*
 * The authz-write-role-matrix script is the sixth shared script, but it selects with AUTHZ_WRITE_MODE and AUTHZ_WRITE_ONLY
 * (read through selection(), judged when the check runs) rather than a *_PIN. Four manifest entries run it; each must be
 * reported under its own name, or the runner's expectedFailure bookkeeping would look up the wrong entry.
 */
test('shouldReportUnderTheManifestName_forEveryAuthzWriteEntry', () => {
  const { selection } = require('./authz-write-role-matrix-playwright-checks.js');
  const manifest = require('./playwright-suite.json');
  const entries = manifest.checks.filter((check) => check.script === 'scripts/authz-write-role-matrix-playwright-checks.js');
  assert.deepEqual(entries.map((check) => check.name).sort(), [
    'authz-write-chart-bill', 'authz-write-issue-change', 'authz-write-role-matrix', 'authz-write-role-matrix-billing',
  ]);
  for (const check of entries) {
    assert.equal(selection(check.envSet || {}).name, check.name, `${check.name}: its envSet selects another entry's name`);
  }
});

test('shouldRefuseToRun_whenAuthzWriteSelectorIsInvalid', () => {
  const { selection } = require('./authz-write-role-matrix-playwright-checks.js');
  assert.throws(() => selection({ AUTHZ_WRITE_MODE: 'not-a-mode' }), /AUTHZ_WRITE_MODE must be one of matrix, chart-bill, issue-change/);
  assert.throws(() => selection({ AUTHZ_WRITE_ONLY: 'not-a-family' }), /AUTHZ_WRITE_ONLY names an unknown family/);
  assert.throws(() => selection({ AUTHZ_WRITE_MODE: 'issue-change', AUTHZ_WRITE_ONLY: 'billing-on-save' }), /cannot be combined/);
});
