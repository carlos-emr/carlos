/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
// Unit tests for scripts/deb-server-log-audit.sh, driven through --input so no
// journal is needed, and the contract of its shipped baseline.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { spawnSync } = require('node:child_process');
const test = require('node:test');

const ROOT = path.join(__dirname, '..');
const SCRIPT = path.join(__dirname, 'deb-server-log-audit.sh');
const BASELINE = path.join(__dirname, 'lib', 'server-log-baseline.tsv');
const FINDINGS = path.join(ROOT, 'docs', 'ui-tests', 'app-findings-log.md');
const SIGNATURES = path.join(__dirname, 'fixtures', 'server-log-signatures-2026.08.txt');

function tmp(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'carlos-log-audit-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  return dir;
}

// A baseline entry's first column is a regular expression by contract: the audit script greps with it. These tests
// compile the checked-in baseline to prove what it explains. The pattern comes from the repository's own
// scripts/lib/server-log-baseline.tsv, never from a request or from a log line, so nobody can steer it into a
// catastrophic pattern; every other construction in this file goes through here so the exception is stated once.
function baselinePattern(source) {
  // nosemgrep: javascript.lang.security.audit.detect-non-literal-regexp.detect-non-literal-regexp
  return new RegExp(source);
}

function audit(t, lines, { baseline = '# none\n', args = [] } = {}) {
  const dir = tmp(t);
  const input = path.join(dir, 'app.log');
  const base = path.join(dir, 'baseline.tsv');
  fs.writeFileSync(input, lines.join('\n') + '\n');
  fs.writeFileSync(base, baseline);
  const result = spawnSync('bash', [SCRIPT, '--input', input, '--baseline', base, ...args], { encoding: 'utf8' });
  return { status: result.status, out: result.stdout, err: result.stderr };
}

test('qualification explicitly audits unbaselined warnings without publishing payload text', t => {
  const lines = ['2026-11-06 04:40:11,612 WARN example.Fake (Fake.java:17) - FAKE_PRIVATE_WARNING'];
  assert.equal(audit(t, lines).status, 0, 'ordinary error-only audit preserves its contract');
  const result = audit(t, lines, {args: ['--include-warn']});
  assert.equal(result.status, 1);
  assert.match(result.out, /WARN example.Fake/);
  assert.doesNotMatch(result.out + result.err, /FAKE_PRIVATE_WARNING/);
  assert.equal(audit(t, lines, {args: ['--include-warn'],
    baseline: '^WARN example\\.Fake \\(Fake\\.java:17\\)\tReviewed synthetic warning: docs/testing/release-2026.08-verification.md\n'}).status, 0);
});

// Fictitious content shaped like the packaged log4j layout.
const NPE_EVENT = [
  '2026-10-08 04:40:11,612 ERROR utility.DbConnectionFilter (DbConnectionFilter.java:96) - Unexpected error for FAKE-Doe, FAKE-Jane HIN 9876543210',
  'java.lang.NullPointerException: Cannot invoke "String.split(String, int)" because "s" is null',
  '\tat io.github.carlos_emr.carlos.utility.SomeFilter.doFilter(SomeFilter.java:10)',
  '\tat io.github.carlos_emr.carlos.form.pdfservlet.FrmCustomedPDFServlet.parseSCAddress(FrmCustomedPDFServlet.java:981)',
  '\tat io.github.carlos_emr.carlos.form.pdfservlet.FrmCustomedPDFServlet.service(FrmCustomedPDFServlet.java:254)',
];

test('should reduce an ERROR event to logger, location, first non-filter CARLOS frame and exception class', (t) => {
  const r = audit(t, NPE_EVENT);
  assert.equal(r.status, 1, r.out + r.err);
  assert.match(r.out, /UNKNOWN +1 +ERROR utility\.DbConnectionFilter \(DbConnectionFilter\.java:96\) @FrmCustomedPDFServlet\.parseSCAddress :: java\.lang\.NullPointerException\n/);
  assert.match(r.out, /^FAIL server log audit: 1 unexplained signature\(s\), 0 known, 1 event\(s\)/m);
});

test('should take the frame from a LogSafe.exceptionTrace line, which has no parentheses', (t) => {
  // LogSafe.exceptionTrace prints "  at pkg.Class.method:N"; the matcher once required "(", so every
  // LogSafe-logged event lost its @Frame and frame-pinned baseline entries explained nothing.
  const r = audit(t, [
    '2026-12-08 04:40:11,612 ERROR mailbox.Upload2Action (Upload2Action.java:371) - Delete failed:',
    'io.github.carlos_emr.carlos.utility.FileValidationException',
    '  at io.github.carlos_emr.carlos.utility.PathValidationUtils.validateStrictFileName:412',
    '  at io.github.carlos_emr.carlos.integration.mcedt.mailbox.Upload2Action.deleteUpload:371',
  ], { baseline: fs.readFileSync(BASELINE, 'utf8') });
  assert.match(r.out, /KNOWN +1 +ERROR mailbox\.Upload2Action \(Upload2Action\.java:371\) @PathValidationUtils\.validateStrictFileName :: io\.github\.carlos_emr\.carlos\.utility\.FileValidationException\n/);
  assert.equal(r.status, 0, r.out);
});

test('only the exact synthetic renderer probe is baselined at the AP lookup log site', (t) => {
  const prefix = '2026-11-04 03:00:00,000 ERROR eform.efmformapconfig_005flookup_jsp (efmformapconfig_005flookup_jsp.java:353) - ';
  const message = 'AP config lookup requested an unconfigured key=';
  const baseline = fs.readFileSync(BASELINE, 'utf8');
  const probe = audit(t, [prefix + message + 'renderer_missing_ap_1793762614845 fid=1'], {baseline});
  assert.equal(probe.status, 0, probe.out);
  assert.match(probe.out, /apcache-key=renderer_missing_ap_\{n\}/);
  for (const key of ['letterhead', '_ClosingSalutation', '_age', 'gender', 'ageGender', 'unknown',
    'renderer_missing_ap_1', 'renderer_missing_ap_123456', 'renderer_missing_ap_179376261484',
    'renderer_missing_ap_17937626148450', 'renderer_missing_ap_1793762614845suffix']) {
    const real = audit(t, [prefix + message + key + ' fid=1'], {baseline});
    assert.equal(real.status, 1, real.out);
    assert.doesNotMatch(real.out, /^KNOWN /m);
  }
  assert.equal(audit(t, [prefix + 'Some other error renderer_missing_ap_123 fid=1'], {baseline}).status, 1);
});

test('should keep message text out of the report by default', (t) => {
  const r = audit(t, NPE_EVENT);
  assert.doesNotMatch(r.out, /FAKE-Doe|9876543210|Unexpected error/);
  const shown = audit(t, NPE_EVENT, { args: ['--show-messages'] });
  assert.match(shown.out, /e\.g\. Unexpected error for FAKE-Doe/);
});

test('should report a recurring missing-patient prevention error as unexplained', (t) => {
  const r = audit(t, [
    '2026-10-30 04:40:11,612 ERROR prevention.PreventionDisplayConfig (PreventionDisplayConfig.java:406) - Error',
    'java.lang.NullPointerException: Cannot invoke "Demographic.getAgeInYears()" because "demograph" is null',
    '\tat io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig.display(PreventionDisplayConfig.java:352)',
  ], { baseline: fs.readFileSync(BASELINE, 'utf8') });
  assert.equal(r.status, 1, r.out + r.err);
  assert.match(r.out, /^UNKNOWN +1 +ERROR prevention\.PreventionDisplayConfig .*@PreventionDisplayConfig\.display :: java\.lang\.NullPointerException$/m);
});

test('the demographics route and persist frame do not explain a storage failure', (t) => {
  const lines = [
    '2026-11-19 01:01:00,000 ERROR exceptionMapping.RestErrorDiagnostics (RestErrorDiagnostics.java:54) - REST request failed (diagnostic payloads redacted)',
    'java.lang.Exception: REST failure type: org.hibernate.exception.JDBCConnectionException',
    '\tat io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl.persist(Unknown Source)',
    'Caused by: java.lang.Exception: REST failure type: java.sql.SQLTransientConnectionException',
    '2026-11-19 01:01:00,001 ERROR utility.ResponseSanitizationFilter (ResponseSanitizationFilter.java:460) - Replaced unsafe server error response (method=PUT, uri=/carlos/ws/rs/demographics, status=500)',
  ];
  const result = audit(t, lines, { baseline: fs.readFileSync(BASELINE, 'utf8') });
  assert.equal(result.status, 1, result.out + result.err);
  assert.match(result.out, /^UNKNOWN .*RestErrorDiagnostics .*@AbstractDaoImpl\.persist/m);
  assert.match(result.out, /^UNKNOWN .*ResponseSanitizationFilter .*uri=\/carlos\/ws\/rs\/demographics/m);
  assert.doesNotMatch(result.out, /^KNOWN /m);
});

test('should name the request path and status without the query string', (t) => {
  const r = audit(t, [
    '2026-10-08 04:43:27,461 ERROR utility.ErrorPageLogger (ErrorPageLogger.java:135) - errorpage.jsp captured exception (method=GET, uri=/carlos/demographic/DemographicEdit?demographic_no=4242, status=500)',
    'jakarta.servlet.ServletException: JSP file [x.jsp] not found',
  ]);
  assert.match(r.out, /uri=\/carlos\/demographic\/DemographicEdit status=500 :: jakarta\.servlet\.ServletException/);
  assert.doesNotMatch(r.out, /4242|demographic_no/);
});

test('should key a CSRF rejection on its method and reason, never on the user or address', (t) => {
  const r = audit(t, [
    '2026-10-08 04:41:40,319 ERROR action.Log (Log.java:73) - CSRF violation: (user:<anonymous>, ip:127.0.0.1, method:POST, error:Required Token is missing from the Request)',
    '2026-10-08 04:41:41,319 ERROR action.Log (Log.java:73) - CSRF violation: (user:clinician1, ip:10.0.0.7, method:POST, error:Required Token is missing from the Request)',
    '2026-10-08 04:41:42,319 ERROR action.Log (Log.java:73) - CSRF violation: (user:<anonymous>, ip:127.0.0.1, method:POST, error:Request Token does not match the Master Token)',
  ]);
  // CARLOS's session login is invisible to CSRFGuard (every packaged-install
  // violation reads user:<anonymous>), so the user cannot split probes from
  // a page that lost its token; the two "missing" events are one signature.
  assert.match(r.out, /^UNKNOWN +2 +ERROR action\.Log \(Log\.java:73\) csrf-method:POST csrf-error:Required Token is missing from the Request$/m);
  assert.match(r.out, /^UNKNOWN +1 +ERROR action\.Log \(Log\.java:73\) csrf-method:POST csrf-error:Request Token does not match the Master Token$/m);
  assert.doesNotMatch(r.out, /clinician1|10\.0\.0\.7|anonymous/);
});

test('should ignore WARN and INFO lines and pass an empty window', (t) => {
  const r = audit(t, [
    '2026-10-08 04:40:15,286 WARN  app.HttpMethodGuardFilter (HttpMethodGuardFilter.java:580) - Blocked HEAD request',
    '2026-10-08 04:40:15,287 INFO  app.Something (Something.java:1) - started',
  ]);
  assert.equal(r.status, 0, r.out);
  assert.match(r.out, /^PASS server log audit: no unexplained signature \(0 known, 0 event\(s\)/m);
});

test('should fail if the fixed prescription-text or lab-graph diagnostics recur', (t) => {
  const r = audit(t, [
    '2026-10-19 10:00:00,000 ERROR pageUtil.RxWriteScriptForm (RxWriteScriptForm.java:267) - drug special is either null or empty : 1 od',
    'java.lang.IllegalArgumentException: special is null or empty',
    '\tat io.github.carlos_emr.carlos.prescript.pageUtil.RxWriteScriptForm.setSpecial(RxWriteScriptForm.java:267)',
    '2026-10-19 10:00:01,000 ERROR ON.labValuesGraph_jsp (labValuesGraph_jsp.java:524) - ARR 2',
  ], { baseline: fs.readFileSync(BASELINE, 'utf8') });
  assert.equal(r.status, 1, r.out + r.err);
  assert.match(r.out, /^UNKNOWN +1 +ERROR pageUtil\.RxWriteScriptForm /m);
  assert.match(r.out, /^UNKNOWN +1 +ERROR ON\.labValuesGraph_jsp /m);
  assert.match(r.out, /^FAIL server log audit: 2 unexplained signature\(s\), 0 known, 2 event\(s\)/m);
  assert.doesNotMatch(r.out, /1 od/, 'the audit summary must not repeat prescription text');
});

test('should report a baselined signature as KNOWN with its reason and pass', (t) => {
  const r = audit(t, NPE_EVENT, {
    baseline: '^ERROR utility\\.DbConnectionFilter .*@FrmCustomedPDFServlet\\.parseSCAddress \tfixture reason #1\n',
  });
  assert.equal(r.status, 0, r.out);
  assert.match(r.out, /KNOWN +1 +ERROR utility\.DbConnectionFilter[^\n]*\n +\(fixture reason #1\)/);
});

test('should refuse an unknown argument or a --since that is not a date', (t) => {
  assert.equal(spawnSync('bash', [SCRIPT, '--bogus'], { encoding: 'utf8' }).status, 2);
  const r = spawnSync('bash', [SCRIPT, '--since', 'not a date', '--input', '/dev/null'], { encoding: 'utf8' });
  assert.equal(r.status, 2);
  assert.match(r.stderr, /--since is not a date/);
});

test('should explain every shipped baseline entry with an issue, a recorded finding or an existing file', () => {
  const findings = fs.readFileSync(FINDINGS, 'utf8');
  const recorded = new Set([...findings.matchAll(/^\| (\d+) \|/gm)].map((m) => Number(m[1])));
  const entries = fs.readFileSync(BASELINE, 'utf8').split('\n').filter((line) => line.trim() && !line.startsWith('#'));
  assert.ok(entries.length > 0, 'the shipped baseline is empty');
  for (const entry of entries) {
    const fields = entry.split('\t');
    assert.ok(fields.length === 2 || (fields.length === 3 && fields[2] === 'request'),
      `baseline entry needs a regex, reason and optional request scope: ${entry}`);
    const [regex, reason] = fields;
    assert.ok(regex.startsWith('^'), `baseline regex must be anchored: ${regex}`);
    assert.doesNotThrow(() => baselinePattern(regex), `baseline regex does not compile: ${regex}`);
    const finding = reason.match(/app-findings-log\.md finding (\d+)/);
    const file = reason.match(/\b((?:scripts|docs)\/[\w./-]+\.(?:js|sh|md))\b/);
    assert.ok(/#\d{3,}/.test(reason) || finding || file, `baseline reason cites nothing: ${reason}`);
    if (finding) assert.ok(recorded.has(Number(finding[1])), `reason cites finding ${finding[1]}, which is not in the findings log`);
    if (file) assert.ok(fs.existsSync(path.join(ROOT, file[1])), `reason cites ${file[1]}, which does not exist`);
  }
});

test('should match each shipped baseline entry against the event it was written for', (t) => {
  // PHI-free reconstructions of the events each entry explains, so a regex
  // that silently stopped matching (a typo, an escaped space) fails here.
  const lines = [
    '2026-10-08 04:41:40,319 ERROR action.Log (Log.java:73) - CSRF violation: (user:<anonymous>, ip:127.0.0.1, method:POST, error:Required Token is missing from the Request)',
    '2026-10-08 04:37:51,825 ERROR pageUtil.PrintAppointmentReceipt2Action (PrintAppointmentReceipt2Action.java:173) - user home: /var/lib/carlos-emr',
    '2026-10-08 04:43:26,812 ERROR dao.DemographicPharmacyDaoImpl (DemographicPharmacyDaoImpl.java:149) - UNKNOWN PHARMACY TO UNLINK',
  ];
  const r = audit(t, lines, { baseline: fs.readFileSync(BASELINE, 'utf8') });
  assert.equal(r.status, 0, r.out);
  assert.doesNotMatch(r.out, /^UNKNOWN /m);
  assert.equal((r.out.match(/^KNOWN /gm) || []).length, 3, 'each reconstructed event should be its own KNOWN signature');
});

test('fixed schedule validation errors are no longer allowlisted as deliberate server failures',t=>{
  const result=audit(t,[
    '2026-11-03 04:40:11,913 ERROR utility.ResponseSanitizationFilter (ResponseSanitizationFilter.java:393) - Sanitizing output-stream error response body [status=500 uri=/carlos/ws/rs/schedule/fetchProvidersApptsCount/not-a-date/not-a-date]',
    '2026-11-03 04:40:11,881 ERROR rest.ScheduleService (ScheduleService.java:657) - ScheduleService.listProviderAppointmentCounts error',
    'jakarta.ws.rs.WebApplicationException: HTTP 400 Bad Request',
    '\tat io.github.carlos_emr.carlos.managers.ScheduleManagerImpl.listProviderAppointmentCounts(ScheduleManagerImpl.java:351)',
  ],{baseline:fs.readFileSync(BASELINE,'utf8')});
  assert.equal(result.status,1,result.out);
  assert.equal((result.out.match(/^UNKNOWN /gm)||[]).length,2);
  assert.match(result.out, /@ScheduleManagerImpl\.listProviderAppointmentCounts/);
  assert.doesNotMatch(result.out,/^KNOWN /m);
});

test('should fail if the fixed satellite-address crash recurs', (t) => {
  const r = audit(t, [
    '2026-10-08 04:40:11,662 ERROR utility.ResponseSanitizationFilter (ResponseSanitizationFilter.java:341) - Uncaught exception escaped filter chain [uri=/carlos/form/createcustomedpdf correlationId=x]',
    'jakarta.servlet.ServletException: java.lang.NullPointerException: x',
    '\tat io.github.carlos_emr.carlos.form.pdfservlet.FrmCustomedPDFServlet.parseSCAddress(FrmCustomedPDFServlet.java:981)',
    'Caused by: java.lang.NullPointerException: x',
    ...NPE_EVENT,
  ], { baseline: fs.readFileSync(BASELINE, 'utf8') });
  assert.equal(r.status, 1, r.out);
  assert.equal((r.out.match(/^UNKNOWN /gm) || []).length, 2);
  assert.doesNotMatch(r.out, /^KNOWN /m);
});

test('should match every shipped baseline entry against a signature a packaged install produced', () => {
  // The signatures the audit printed for the 2026.08.0~alpha19 promotion run
  // (no message text). An entry that matches none of them explains nothing.
  const signatures = fs.readFileSync(SIGNATURES, 'utf8').split('\n').filter((line) => line.trim() && !line.startsWith('#'));
  const entries = fs.readFileSync(BASELINE, 'utf8').split('\n').filter((line) => line.trim() && !line.startsWith('#'));
  for (const entry of entries) {
    const regex = baselinePattern(entry.split('\t')[0]);
    assert.ok(signatures.some((signature) => regex.test(signature)), `baseline entry matches no recorded signature: ${entry.split('\t')[0]}`);
  }
  // Still unexplained on that run, recorded or not (the flowsheet one is finding
  // 176): the baseline must not grow to swallow them (report, don't encode).
  for (const open of [
    'ERROR app.CarlosExceptionMappingInterceptor (CarlosExceptionMappingInterceptor.java:197) @MeasurementTemplateFlowSheetConfig.getExportFlowsheet :: org.apache.jasper.JasperException java.lang.NullPointerException',
    'ERROR app.CarlosExceptionMappingInterceptor (CarlosExceptionMappingInterceptor.java:197) :: org.hibernate.exception.ConstraintViolationException java.sql.SQLIntegrityConstraintViolationException',
    'ERROR oscarMeasurements.HealthTrackerPage_jspf (HealthTrackerPage_jspf.java:652) @MeasurementFlowSheet.getMessages :: java.lang.IllegalStateException',
    'ERROR utility.ErrorPageLogger (ErrorPageLogger.java:135) uri=/carlos/eform/addEForm status=500 @CarlosExceptionMappingInterceptor.intercept :: org.apache.jasper.JasperException java.lang.NullPointerException',
  ]) {
    assert.ok(signatures.includes(open), `fixture lost an unexplained signature: ${open}`);
    assert.ok(!entries.some((entry) => baselinePattern(entry.split('\t')[0]).test(open)), `baseline swallows an unexplained defect: ${open}`);
  }
});

test('should mask every all-digit path segment so no record number reaches the output', (t) => {
  const r = audit(t, [
    '2026-10-08 04:54:01,000 ERROR utility.ResponseSanitizationFilter (ResponseSanitizationFilter.java:393) - Sanitizing output-stream error response body [status=401 uri=/carlos/ws/services/demographics/48213]',
    '2026-10-08 04:54:02,000 ERROR utility.ResponseSanitizationFilter (ResponseSanitizationFilter.java:393) - Sanitizing output-stream error response body [status=401 uri=/carlos/ws/services/demographics/7]',
    '2026-10-08 04:54:03,000 ERROR utility.ResponseSanitizationFilter (ResponseSanitizationFilter.java:393) - x [uri=/carlos/ws/rs/notes/12/history/34?demographicNo=48213]',
  ]);
  assert.match(r.out, /^UNKNOWN +2 +.*uri=\/carlos\/ws\/services\/demographics\/\{n\}$/m);
  assert.match(r.out, /uri=\/carlos\/ws\/rs\/notes\/\{n\}\/history\/\{n\}$/m);
  assert.doesNotMatch(r.out, /48213|demographics\/7\b/);
});

test('should exit 2, not 1, when an option is missing its value', (t) => {
  for (const option of ['--since', '--baseline', '--unit', '--catalina-dir', '--input']) {
    const r = spawnSync('bash', [SCRIPT, option], { encoding: 'utf8' });
    assert.equal(r.status, 2, `${option} without a value: ${r.stderr}`);
  }
});

test('should pin every shipped baseline entry that names no frame and no exception to one source line', () => {
  const entries = fs.readFileSync(BASELINE, 'utf8').split('\n').filter((line) => line.trim() && !line.startsWith('#'));
  for (const entry of entries) {
    const regex = entry.split('\t')[0];
    if (regex.includes(' @') || regex.includes('::') || regex.includes('uri=') || regex.includes('csrf-')) continue;
    // A class-only entry with any line number would also hide every other
    // failure that class logs by name alone.
    assert.doesNotMatch(regex, /\.java:\[0-9\]\+/, `class-only entry is not pinned to a line: ${regex}`);
  }
  // A JSP include failure the page swallows reaches only catalina's log.
  const catalinaInclude = 'SEVERE org.apache.catalina.core.ApplicationDispatcher.invoke';
  assert.ok(!entries.some((entry) => baselinePattern(entry.split('\t')[0]).test(catalinaInclude)),
    'the baseline must not explain catalina include failures wholesale');
});

// The journal side of the default window is `journalctl -b`; catalina's daily logs outlive a boot, so the
// catalina side needs the same lower bound or an earlier boot's SEVERE lines are reported as this boot's.
function auditWithStubJournal(t, { bootEpoch }) {
  const dir = tmp(t);
  const bin = path.join(dir, 'bin');
  const catalina = path.join(dir, 'catalina');
  fs.mkdirSync(bin);
  fs.mkdirSync(catalina);
  fs.writeFileSync(path.join(catalina, 'catalina.2026-10-07.log'),
    '07-Oct-2026 23:00:00.000 SEVERE [main] com.example.EarlierBootFailure.run an earlier boot failed\n');
  fs.writeFileSync(path.join(catalina, 'catalina.2026-10-08.log'),
    '08-Oct-2026 13:00:00.000 SEVERE [main] com.example.ThisBootFailure.run this boot failed\n');
  const first = bootEpoch === null ? '' : `${bootEpoch}.123456 host kernel: first entry of the boot`;
  fs.writeFileSync(path.join(bin, 'journalctl'), [
    '#!/bin/sh',
    'case "$*" in',
    `  *short-unix*) printf '%s\\n' '${first}' ;;`,
    // The unit's own journal: one line, so the audit has something to read (an empty journal is refused).
    "  *) printf '%s\\n' 'INFO started' ;;",
    'esac',
    '',
  ].join('\n'), { mode: 0o755 });
  const base = path.join(dir, 'baseline.tsv');
  fs.writeFileSync(base, '# none\n');
  const result = spawnSync('bash', [SCRIPT, '--baseline', base, '--catalina-dir', catalina],
    { encoding: 'utf8', env: { ...process.env, TZ: 'UTC', PATH: `${bin}:${process.env.PATH}`, CARLOS_LOG_AUDIT_SINCE: '' } });
  return { status: result.status, out: result.stdout, err: result.stderr };
}

test('should bound catalina SEVERE lines to the current boot when no window is given', (t) => {
  const bootEpoch = Date.UTC(2026, 9, 8, 12, 0, 0) / 1000;
  const r = auditWithStubJournal(t, { bootEpoch });
  assert.equal(r.status, 1, r.out + r.err);
  assert.match(r.out, /SEVERE com\.example\.ThisBootFailure\.run/);
  assert.doesNotMatch(r.out, /EarlierBootFailure/);
  assert.equal(r.err, '', 'a boot start the journal can state needs no warning');
});

test('should say so, and audit every catalina log, when the journal cannot name the start of the boot', (t) => {
  const r = auditWithStubJournal(t, { bootEpoch: null });
  assert.equal(r.status, 1, r.out + r.err);
  assert.match(r.err, /could not find the start of the current boot; catalina logs are not bounded/);
  assert.match(r.out, /EarlierBootFailure/);
  assert.match(r.out, /ThisBootFailure/);
});

// A journal that cannot be read is not a finding: status 2, kept apart from status 1 (an unexplained signature).
function auditWithJournalScript(t, journalctlBody) {
  const dir = tmp(t);
  const bin = path.join(dir, 'bin');
  fs.mkdirSync(bin);
  fs.writeFileSync(path.join(bin, 'journalctl'), `#!/bin/sh\n${journalctlBody}\n`, { mode: 0o755 });
  const base = path.join(dir, 'baseline.tsv');
  fs.writeFileSync(base, '# none\n');
  const result = spawnSync('bash', [SCRIPT, '--baseline', base, '--catalina-dir', path.join(dir, 'no-catalina')],
    { encoding: 'utf8', env: { ...process.env, PATH: `${bin}:${process.env.PATH}`, CARLOS_LOG_AUDIT_SINCE: '' } });
  return { status: result.status, out: result.stdout, err: result.stderr };
}

test('should exit 2, not 1, when journalctl fails', (t) => {
  const r = auditWithJournalScript(t, 'echo "Failed to open journal" >&2\nexit 1');
  assert.equal(r.status, 2, r.out + r.err);
  assert.match(r.err, /journalctl failed \(exit 1\): Failed to open journal/);
  assert.doesNotMatch(r.out, /PASS/);
});

test('should exit 2, not report PASS, when the journal holds no line for the unit', (t) => {
  const r = auditWithJournalScript(t, 'exit 0');
  assert.equal(r.status, 2, r.out + r.err);
  assert.match(r.err, /read no journal line for unit/);
  assert.doesNotMatch(r.out, /PASS/);
});


test('only exact disposable fault routes and their fixture stack are explained',t=>{
  const baseline=fs.readFileSync(BASELINE,'utf8');
  const token='a'.repeat(32);
  const route=`/carlos/__test-error-${token}.jsp`;
  // The route token and the fixture frame make these rules exact, so they must not depend on where
  // ResponseSanitizationFilter's log calls sit: #6905 moved them from 460/349 to 465/354.
  let bodyLine=460, thrownLine=349;
  const body=uri=>`2026-11-07 04:40:11,000 ERROR utility.ResponseSanitizationFilter (ResponseSanitizationFilter.java:${bodyLine}) - Sanitizing body [uri=${uri}]`;
  const thrown=(logger,uri,frame)=>[
    `2026-11-07 04:40:11,001 ERROR utility.${logger} (${logger}.java:${logger==='DbConnectionFilter'?87:thrownLine}) - Unexpected error ${uri?`[uri=${uri}]`:''}`,
    'jakarta.servlet.ServletException: FAKE-private-error-5794',
    `\tat ${frame}(ErrorSanitizationFaultServlet.java:28)`,
  ];
  const fixture='carlostest5794.ErrorSanitizationFaultServlet.doGet';
  for(const [b,th] of [[460,349],[465,354]]) {
    bodyLine=b; thrownLine=th;
    const good=audit(t,[body(route),body(`/carlos/ws/rs/__test-error-${token}`),
      ...thrown('ResponseSanitizationFilter',route,fixture),...thrown('DbConnectionFilter','',fixture)],{baseline});
    assert.equal(good.status,0,`lines ${b}/${th}: ${good.out}`);
  }
  for(const uri of ['/carlos/ordinary',route.replace(token,'A'.repeat(32)),route+'extra']) {
    const bad=audit(t,[body(uri)],{baseline});assert.equal(bad.status,1,bad.out);
  }
  for(const logger of ['ResponseSanitizationFilter','DbConnectionFilter']) {
    const bad=audit(t,thrown(logger,logger==='DbConnectionFilter'?'':route,'io.github.carlos_emr.example.RealServlet.doGet'),{baseline});
    assert.equal(bad.status,1,bad.out);
  }
});

const ownUpload = '00000000-0000-4000-8000-000000000001';
const anotherUpload = '00000000-0000-4000-8000-000000000002';

function observedFault(t, timing = {timeoutMs: 0, settleMs: 0}) {
  const directory = tmp(t);
  const log = path.join(directory, 'synthetic.log');
  const receipts = path.join(directory, 'receipts');
  fs.mkdirSync(receipts, {mode: 0o700});
  fs.writeFileSync(log, '');
  const {startFaultObservation} = require('./lib/installed-fault-events');
  return {
    receipts,
    mark(type) {
      const confirm = startFaultObservation(type, {CARLOS_PACKAGE_FAULT_RECEIPTS: receipts, LAB_UPLOAD_SERVER_LOG: log}, timing);
      return (evidence, reference = ownUpload) => confirm(evidence, reference);
    },
    append: (text) => fs.appendFileSync(log, text + '\n'),
    inspect: (lines, baseline) => audit(t, lines, {baseline, args: ['--fault-receipts', receipts]}),
  };
}

const invalidLabPair = [
  `2026-12-05 18:00:01,100 ERROR upload.PhsStarHandler (PhsStarHandler.java:103) - [lab-upload ${ownUpload}] Unexpected error.: `,
  'ca.uhn.hl7v2.HL7Exception',
  '  at ca.uhn.hl7v2.parser.XMLParser.parse:181',
  'Caused by: org.xml.sax.SAXParseException',
  `2026-12-05 18:00:01,101 ERROR pageUtil.InsideLabUpload2Action (InsideLabUpload2Action.java:205) - [lab-upload ${ownUpload}] Error occurred while processing uploaded lab file: `,
  'java.lang.RuntimeException',
  'Caused by: ca.uhn.hl7v2.HL7Exception',
  'Caused by: org.xml.sax.SAXParseException',
].join('\n');

function invalidCmlJournal(marker, minute = '00', reference = ownUpload) {
  const app = 'io.github.carlos_emr.carlos.lab.ca.all.';
  const at = (location) => '\tat ' + app + location;
  const time = '2026-12-05 18:' + minute + ':01,';
  return [
    time + `100 ERROR parsers.Factory (Factory.java:242) - [lab-upload ${reference}] Could not create message handler: ` + app + 'parsers.CMLHandler. Using default message handler instead.',
    'ca.uhn.hl7v2.parser.EncodingNotSupportedException: ' + marker + '\rend of synthetic segment\r', at('parsers.CMLHandler.init(CMLHandler.java:90)'),
    time + `101 ERROR parsers.Factory (Factory.java:251) - [lab-upload ${reference}] Could not create message handler`,
    'java.lang.StringIndexOutOfBoundsException: index 3', at('parsers.DefaultGenericHandler.init(DefaultGenericHandler.java:121)'),
    time + `102 ERROR handlers.CMLHandler (CMLHandler.java:96) - [lab-upload ${reference}] Could not upload message: `,
    'java.lang.Exception: Unabled to continue. No valid handler found.', at('upload.MessageUploader.routeReport(MessageUploader.java:105)'),
    time + `103 ERROR handlers.CMLHandler (CMLHandler.java:97) - [lab-upload ${reference}] Error`,
    'java.lang.Exception: Unabled to continue. No valid handler found.', at('upload.MessageUploader.routeReport(MessageUploader.java:105)'),
  ].join('\n');
}

function advanceJournalClock(t, milliseconds) {
  t.mock.timers.tick(milliseconds);
  return new Promise(resolve => setImmediate(resolve));
}

test('records a delayed four-part CML group only after its last event settles', async t => {
  t.mock.timers.enable({apis: ['Date', 'setTimeout']});
  const fixture = observedFault(t, {timeoutMs: 100, intervalMs: 10, settleMs: 20});
  const marker = 'SYNTHETIC INVALID LAB 123456AB';
  const block = invalidCmlJournal(marker);
  const events = block.split(/\n(?=2026-12-05 )/);
  const confirmation = fixture.mark('invalid-lab')(marker);
  await advanceJournalClock(t, 10);
  for (const event of events) {
    fixture.append(event);
    await advanceJournalClock(t, 10);
    assert.deepEqual(fs.readdirSync(fixture.receipts), []);
  }
  await advanceJournalClock(t, 20);
  await confirmation;
  assert.equal(fs.readdirSync(fixture.receipts).length, 1);
  const result = fixture.inspect([block]);
  assert.equal(result.status, 0, result.out + result.err);
});

test('a duplicate arriving during the journal settle interval prevents a receipt', async t => {
  t.mock.timers.enable({apis: ['Date', 'setTimeout']});
  const fixture = observedFault(t, {timeoutMs: 100, intervalMs: 10, settleMs: 20});
  const confirm = fixture.mark('invalid-lab');
  fixture.append(invalidLabPair);
  const rejected = assert.rejects(confirm(), /Multiple indistinguishable/);
  await advanceJournalClock(t, 10);
  fixture.append(invalidLabPair);
  await advanceJournalClock(t, 10);
  await rejected;
  assert.deepEqual(fs.readdirSync(fixture.receipts), []);
});

test('overlapping lab uploads cannot complete each other’s fault group', async t => {
  const baseline = fs.readFileSync(BASELINE, 'utf8');
  const marker = 'SYNTHETIC INVALID LAB 123456AB';
  for (const block of [invalidLabPair, invalidCmlJournal(marker)]) {
    const disjoint = observedFault(t);
    const confirm = disjoint.mark('invalid-lab');
    const [first, ...remaining] = block.split(/\n(?=2026-12-05 )/);
    disjoint.append([first, ...remaining.map(event => event.replace(ownUpload, anotherUpload))].join('\n'));
    await assert.rejects(confirm(marker), /could not be correlated/);
    assert.deepEqual(fs.readdirSync(disjoint.receipts), []);

    const complete = observedFault(t);
    const accepted = complete.mark('invalid-lab');
    const other = block.replaceAll(ownUpload, anotherUpload);
    complete.append(other + '\n' + block);
    await assert.rejects(accepted(marker, null), /did not identify its upload/);
    await accepted(marker, ownUpload);
    assert.equal(complete.inspect([block], baseline).status, 0);
    assert.equal(complete.inspect([other, block], baseline).status, 1);
  }
});

test('the installed CML audit requires the four journal events from the rejected synthetic file', async t => {
  const fixture = observedFault(t);
  const baseline = fs.readFileSync(BASELINE, 'utf8');
  const marker = 'SYNTHETIC INVALID LAB 0A234567';
  const block = invalidCmlJournal(marker);
  const confirm = fixture.mark('invalid-lab');
  fixture.append(block);
  await assert.rejects(confirm('SYNTHETIC INVALID LAB 89ABCDEF'), /could not be correlated/);
  await confirm(marker);
  const result = fixture.inspect([block], baseline);
  assert.equal(result.status, 0, result.out + result.err);
  for (const role of ['parser', 'fallback', 'upload', 'handler']) assert.match(result.out, new RegExp('owned request invalid-cml-' + role));
  const other = invalidCmlJournal('SYNTHETIC INVALID LAB 89ABCDEF', '01');
  const unobserved = fixture.inspect([block, other], baseline);
  assert.equal(unobserved.status, 1, unobserved.out);
  assert.match(unobserved.out, /UNKNOWN.*parsers\.Factory/);
  assert.match(unobserved.out, /UNKNOWN.*handlers\.CMLHandler/);
  assert.doesNotMatch(unobserved.out, /89ABCDEF/);
  const receipt = fs.readFileSync(path.join(fixture.receipts, fs.readdirSync(fixture.receipts)[0]), 'utf8');
  assert.doesNotMatch(receipt, /SYNTHETIC|0A234567|MessageUploader|Exception/);
  assert.equal(fixture.inspect([block, block], baseline).status, 2);
});

test('partial CML error groups and malformed receipt groups cannot qualify a package', async t => {
  const fixture = observedFault(t);
  const baseline = fs.readFileSync(BASELINE, 'utf8');
  const marker = 'SYNTHETIC INVALID LAB 123456AB';
  const block = invalidCmlJournal(marker);
  const confirm = fixture.mark('invalid-lab');
  fixture.append(block.split('2026-12-05 18:00:01,103')[0]);
  await assert.rejects(confirm(marker), /could not be correlated/);
  assert.equal(fixture.inspect([block], baseline).status, 1);
  fs.writeFileSync(path.join(fixture.receipts, '11111111-1111-4111-8111-111111111111.json'),
    JSON.stringify([{role: 'invalid-cml-parser', digest: 'a'.repeat(64)}]));
  assert.equal(fixture.inspect([block], baseline).status, 2);
  // Standalone diagnostics retain their original classification.
  assert.equal(audit(t, [block], {baseline}).status, 0);
});

test('qualifies only the two parser errors observed during one rejected lab upload', async t => {
  const fixture = observedFault(t);
  const confirm = fixture.mark('invalid-lab');
  fixture.append(invalidLabPair);
  await confirm();
  const owned = fixture.inspect([invalidLabPair]);
  assert.equal(owned.status, 0, owned.err);
  assert.match(owned.out, /owned request invalid-lab-parser/);
  assert.match(owned.out, /owned request invalid-lab-upload/);
  const elsewhere = invalidLabPair.replaceAll('18:00:01', '18:10:01');
  assert.equal(fixture.inspect([invalidLabPair, elsewhere]).status, 1);
  assert.equal(fixture.inspect([invalidLabPair, invalidLabPair]).status, 2);
  assert.equal(fixture.inspect([elsewhere]).status, 2);
  const receipt = fs.readFileSync(path.join(fixture.receipts, fs.readdirSync(fixture.receipts)[0]), 'utf8');
  assert.doesNotMatch(receipt, /HL7|SAX|18:00:01|Unexpected|processing/);
});

test('requires a unique owned response and keeps unrelated errors surfaced', async t => {
  const fixture = observedFault(t);
  const confirm = fixture.mark('invalid-lab');
  const other = '2026-12-05 18:00:01,101 ERROR independent.Workflow (Workflow.java:7) - synthetic secret';
  fixture.append(invalidLabPair + '\n' + other);
  await confirm();
  const result = fixture.inspect([invalidLabPair, other]);
  assert.equal(result.status, 1);
  assert.match(result.out, /UNKNOWN.*independent.Workflow/);
  assert.doesNotMatch(result.out, /synthetic secret/);
  const partial = fixture.mark('invalid-lab');
  fixture.append(invalidLabPair.split('2026-12-05 18:00:01,101')[0]);
  await assert.rejects(partial(), /could not be correlated/);
  const duplicate = fixture.mark('invalid-lab');
  fixture.append(invalidLabPair + '\n' + invalidLabPair);
  await assert.rejects(duplicate(), /Multiple/);
});

test('correlates a deliberate CPP rollback to the incident in its own HTTP response', async t => {
  t.mock.timers.enable({apis: ['Date', 'setTimeout']});
  const fixture = observedFault(t, {timeoutMs: 100, intervalMs: 10, settleMs: 20});
  const id = '00000000-0000-4500-8000-000000000001';
  const second = '00000000-0000-4500-8000-000000000002';
  const cpp = incident => [
    '2026-12-05 18:00:02,050 ERROR app.CarlosExceptionMappingInterceptor (CarlosExceptionMappingInterceptor.java:196) - '
      + 'Unhandled org.springframework.dao.DataAccessResourceFailureException [incident ' + incident + '] in action caseManagementEntry (POST) provider=synthetic',
    'org.springframework.dao.DataAccessResourceFailureException',
    'Caused by: org.hibernate.exception.JDBCConnectionException',
    'Caused by: java.sql.SQLTransientConnectionException',
  ].join('\n');
  const confirm = fixture.mark('cpp-rollback');
  await assert.rejects(confirm('<p>Generic error</p>'), /identify its incident/);
  const confirmation = confirm('<p id="incident-reference">Reference: <code>' + id + '</code><br/></p>');
  fixture.append(cpp(second));
  await advanceJournalClock(t, 10);
  assert.deepEqual(fs.readdirSync(fixture.receipts), []);
  fixture.append(cpp(id));
  await advanceJournalClock(t, 10);
  assert.deepEqual(fs.readdirSync(fixture.receipts), []);
  await advanceJournalClock(t, 20);
  await confirmation;
  assert.equal(fixture.inspect([cpp(id)]).status, 0);
  const result = fixture.inspect([cpp(id), cpp(second)]);
  assert.equal(result.status, 1);
  assert.match(result.out, /UNKNOWN.*CarlosExceptionMappingInterceptor/);
  assert.doesNotMatch(result.out, /provider=synthetic/);
});

test('an ordinary rejection without an error needs no exemption and a missing receipt directory fails', async t => {
  const fixture = observedFault(t);
  const confirm = fixture.mark('invalid-lab');
  fixture.append('2026-12-05 18:00:01,001 INFO test.Validation (Validation.java:3) - rejected');
  await confirm();
  assert.deepEqual(fs.readdirSync(fixture.receipts), []);
  assert.equal(fixture.inspect([]).status, 0);
  fs.rmdirSync(fixture.receipts);
  assert.equal(fixture.inspect([]).status, 2);
});

function refusedFaxEvent(id, milliseconds = '001') {
  return [
    `2026-12-05 18:00:01,${milliseconds} ERROR core.FaxSender (FaxSender.java:177) - Fax send failed for fax id ${id} using provider MIDDLEWARE `,
    'io.github.carlos_emr.carlos.fax.provider.FaxProviderException',
    '  at io.github.carlos_emr.carlos.fax.provider.MiddlewareFaxProviderClient.sendFax:119',
    '  at io.github.carlos_emr.carlos.fax.core.FaxSender.send:163',
  ].join('\n');
}

test('matches a refused test relay send only to the observed fax job and its middleware error', async t => {
  const fixture = observedFault(t);
  const other = refusedFaxEvent('317');
  const owned = refusedFaxEvent('924');
  const earlier = refusedFaxEvent('924', '000');
  fixture.append(earlier);
  const confirm = fixture.mark('fax-relay-refusal');
  fixture.append(other);
  fixture.append(owned);
  await confirm('924');
  const [receipt] = fs.readdirSync(fixture.receipts);
  const [record] = JSON.parse(fs.readFileSync(path.join(fixture.receipts, receipt)));
  assert.deepEqual(Object.keys(record).sort(), ['digest', 'role']);
  assert.equal(record.role, 'fax-relay-refusal');
  assert.equal(fixture.inspect([owned]).status, 0);
  const result = fixture.inspect([earlier, owned, other]);
  assert.equal(result.status, 1);
  assert.match(result.out, /UNKNOWN\s+2\s+ERROR core\.FaxSender/);
  assert.doesNotMatch(result.out, /fax id (317|924)/);
});

test('refuses missing, duplicate, or different fax failures even with the same job ID', async t => {
  const fixture = observedFault(t);
  const confirm = fixture.mark('fax-relay-refusal');
  await assert.rejects(confirm(''), /identify its owned fax job/);
  const expected = refusedFaxEvent('924');
  fixture.append(expected.replace('provider MIDDLEWARE', 'provider OTHER'));
  fixture.append(expected.replace('MiddlewareFaxProviderClient.sendFax', 'MiddlewareFaxProviderClient.checkStatus'));
  fixture.append(expected + '\nCaused by: java.io.IOException');
  await assert.rejects(confirm('924'), /No matching middleware refusal/);
  assert.deepEqual(fs.readdirSync(fixture.receipts), []);
  fixture.append(expected);
  fixture.append(refusedFaxEvent('924', '002'));
  await assert.rejects(confirm('924'), /Multiple indistinguishable errors/);
  assert.deepEqual(fs.readdirSync(fixture.receipts), []);
});

test('only the observed empty consultation sender refusal is explained by a request receipt', async t => {
  const prefix = '2026-12-05 18:00:01,001 ERROR pageUtil.EctConsultationFormFax2Action (EctConsultationFormFax2Action.java:242) - ';
  const empty = prefix + 'Consultation fax aborted: no active fax account configured for the sender fax number ';
  const missing = empty + 'null';
  const fixture = observedFault(t);
  const baseline = fs.readFileSync(BASELINE, 'utf8');
  const earlier = empty.replace(',001', ',000');
  fixture.append(earlier);
  const confirm = fixture.mark('consultation-no-sender');
  fixture.append(empty);
  await confirm('');
  assert.equal(fixture.inspect([empty], baseline).status, 0);
  const unknown = [earlier, missing, empty + '123', empty.replace(':242)', ':235)'), prefix + 'Different error'];
  const result = fixture.inspect([empty, ...unknown], baseline);
  assert.equal(result.status, 1);
  assert.equal([...result.out.matchAll(/^UNKNOWN\s+(\d+)/gm)].reduce((sum, match) => sum + Number(match[1]), 0), unknown.length);
  const omitted = fixture.mark('consultation-no-sender');
  fixture.append(missing);
  await omitted(null);
  assert.equal(fixture.inspect([empty, missing], baseline).status, 0);
});

test('consultation refusal receipts reject mismatched submissions, traces and ambiguous events', async t => {
  const line = '2026-12-05 18:00:01,003 ERROR pageUtil.EctConsultationFormFax2Action (EctConsultationFormFax2Action.java:242) - Consultation fax aborted: no active fax account configured for the sender fax number ';
  const fixture = observedFault(t);
  const confirm = fixture.mark('consultation-no-sender');
  fixture.append(line + 'null');
  fixture.append(line + '\nCaused by: java.io.IOException');
  await assert.rejects(confirm(''), /No matching consultation sender refusal/);
  await assert.rejects(confirm('123'), /included a sender account/);
  fixture.append(line);
  fixture.append(line.replace(',003', ',004'));
  await assert.rejects(confirm(''), /Multiple indistinguishable errors/);
  assert.deepEqual(fs.readdirSync(fixture.receipts), []);
});
