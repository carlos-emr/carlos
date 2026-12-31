#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Direct-response contract of the download servlets, the hidden-but-live admin download pages and the MOH
 * files download (coverage-plan area: direct responses outside the measurement of page addresses).
 *
 * WHY. /servlet/BackupDownload, /servlet/OscarDownload, billing/CA/ON/OhipFileDownload,
 * admin/ViewAdminBackupDownload and admin/ViewOscarLogging stream files from server directories (database and document backups, the OHIP
 * claim disk, the OBEC eligibility batch, server logs). Nothing proved them end to end: BackupDownloadUnitTest
 * and OscarDownloadUnitTest drive the servlets with mocks, so a wrong directory, a missing Content-Disposition,
 * a refusal that is really the front door's page, or a role the privilege check lets through are invisible.
 * The check seeds FAKE marker files where the application serves from and asserts what a recipient receives.
 *
 * THE GATES (read from the source, pinned here). BackupDownload checks the privilege itself (_admin r or
 * _admin.backup r) on every request. OscarDownload requires both a server-armed session directory attribute
 * and per-request authorization. Its one key, `homepath`, stands for `HOME_DIR` with the Teleplan files of a clinic in
 * BC, which `BcTeleplanAccessValidator` gives to those who may see them. The OHIP claim files of `HOME_DIR`
 * have an address of their own, billing/CA/ON/OhipFileDownload: it asks for `_billing` r on every request, whether or
 * not the session has opened a page, and `BillingOnFileAccessService` then asks whose bills are in the file. Since #7271 BackupDownload serves only the configured `backup_path`
 * (503 when it is not set); it no longer reads a session directory, so the MOH files page cannot point it at an
 * EDT folder. The MOH files page serves its own files instead (`billing/CA/ON/MOHFilesDownload?folder=&download=`,
 * `_admin.billing` w, INBOX and ARCHIVE only). The eligibility batch has an address of its own,
 * `oscarReport/ObecDownload?filename=`: `_report` r, and only a file that this session made with Create Report.
 *
 * Asserted:
 *   - the roles (doctor, nurse, receptionist, and two roles the check builds: `_report` r alone and
 *     `_admin.reporting` r alone) hold the objects this check assumes and sign in through the login form;
 *   - the administrator is listed and served the EXACT bytes of the seeded marker file (bytes that are not
 *     valid UTF-8) with `Content-Disposition: attachment;filename=...`, nosniff and a matching Content-Length,
 *     for the MOH files download (INBOX) and the OHIP claim file download; BackupDownload no longer
 *     serves that MOH file (the application's 404, or 503 when backup_path is unset); the backup page and the
 *     log viewer are asserted the same way where the installed configuration lets the service read the directory;
 *   - doctor, nurse and receptionist are refused by every route their role may not use with the application's own 403 (h.assertRefused:
 *     its response header or error page, never the front door's page) and nothing is served; OscarDownload
 *     refuses a session that no page has given its key, ObecDownload an eligibility file that the session did not
 *     make, and the OHIP download serves the roles that may see bills (doctor and receptionist) and refuses the
 *     nurse, with or without its page (the pages refuse too: nurse and receptionist on the OBEC page, nurse on the
 *     OHIP page);
 *   - a request without a session gets the application's 401 from both servlets and the OHIP download, and its
 *     redirect to the login from every page address, and nothing is served;
 *   - a traversal filename or homepath gets the application's 400 and no bytes. The front door blocks the
 *     literal `../x` forms before the application sees them: each is classified (isWafPage) and reported as
 *     "application not reached", never counted as the application's refusal, and the path-component shapes the
 *     front door lets through (a nested marker file reached by `/`, `%2f` and `%5c`, a drive prefix, an absolute
 *     prefix, a hidden or script file name, an unknown homepath key) must reach the application and be refused
 *     there with a nested marker file in place to prove nothing is read below the served directory;
 *   - the log viewer's gate is the intended OR: a login holding `_admin.reporting` r alone is served the viewer
 *     (HTTP 200, #logForm) and neither backup route admits it, while a login holding neither `_admin` nor
 *     `_admin.reporting` is refused. The handler (LogReportController#showServerLog) ignores SERVERLOGGING; only the
 *     Administration menu entry (admin.jsp:505) checks it, so the property does not hide the page;
 *   - every download body is the file and never an HTML page, and no error is sent as an attachment;
 *   - ObecDownload refuses a stored-document file to a login that holds `_report` r and nothing
 *     else, in particular no `_edoc` (finding 202). That login can open oscarReport/obec and nothing more; it
 *     cannot grant itself rights, which is why it, and not the seeded admin role (`_admin` x, which can grant
 *     itself `_edoc` through admin/ProviderPrivilege), pins the finding.
 *
 * CONFIGURATION. The application reads its properties once, at start, so this check cannot change them (and
 * must not restart the service). It seeds into the directories the installed configuration already uses:
 * DOCUMENT_DIR, OHIP_DISK_DIR and ONEDT_INBOX (suite-env.sh) and, from CARLOS_PROPERTIES_FILE (default
 * /etc/carlos-emr/carlos.properties), backup_path, LOGGING_PATH and billregion. A row whose directory the
 * installation does not give the service is recorded as SKIP with the reason and its refusals still run: the
 * packaged install ships backup_path=/home/mysql/ (hidden from the service by ProtectHome=yes) and no
 * LOGGING_PATH. A properties file this run cannot read is reported as unreadable (not as "not set"), and the
 * billing region is then unknown, so the Ontario rows skip rather than assume Ontario.
 *
 * The OBEC and OHIP marker files are named in the shape the application writes (OBECE + 13 digits + .TXT;
 * H + month letter + 6 digits + .999), so the "served exactly" control of the claim disk is a real one, and the OBEC
 * marker is refused because no session made it, not because of its name. report-obec-file checks the download of a
 * file that the session did make.
 *
 * Fixtures: five throwaway logins (own provider rows, lib/authz-read-fixture.js; two of them hold a custom
 * role the check creates) and FAKE marker files in those directories. Both are removed and asserted gone. A crash
 * between the seed and the cleanup leaves marker files behind, which is why the manifest asks for an exclusive run.
 */
const fs = require('node:fs');
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { signIn, urlFor } = require('./lib/authz-read-probe');
const D = require('./lib/download-contract');

const NAME = 'direct-response-contract';
const PROPERTIES_FILE = process.env.CARLOS_PROPERTIES_FILE || '/etc/carlos-emr/carlos.properties';
const LOG_DATE = '1999-12-31';

// Literal step labels, so the manifest's expectedFailure can name the step it fails at.
const STEP = {
  setup: 'the roles hold the objects this check assumes and their logins sign in',
  seed: 'the marker files are seeded where the application serves them, and the rows that cannot be seeded are recorded as skipped',
  mohBytes: 'billing/CA/ON/MOHFilesDownload: the administrator is served the exact bytes of the MOH inbox marker file with its Content-Disposition, and BackupDownload, which serves only backup_path, does not serve it',
  backupPage: 'admin/ViewAdminBackupDownload: the administrator\'s page lists the marker file and its link serves the exact bytes (skipped when the service cannot see backup_path)',
  logPage: 'admin/ViewOscarLogging: the administrator reads the marker log HTML-encoded in the viewer (skipped when LOGGING_PATH is not set)',
  oscarBytes: 'the administrator is served the exact bytes of the OHIP marker file, and refused an OBEC marker file that no session made, after opening their pages',
  refuseBackup: 'BackupDownload and the MOH files download refuse doctor, nurse and receptionist and serve nothing',
  refuseBackupPage: 'admin/ViewAdminBackupDownload refuses doctor, nurse and receptionist and lists nothing',
  refuseLog: 'admin/ViewOscarLogging refuses doctor, nurse and receptionist and shows nothing',
  leastPrivilege: 'two least-privilege logins, holding exactly _report r and exactly _admin.reporting r, sign in',
  logGate: 'admin/ViewOscarLogging admits a login holding only _admin.reporting (the intended OR gate) and refuses one holding neither _admin nor _admin.reporting',
  reportingOnlyBackup: 'a login holding only _admin.reporting is refused by BackupDownload, the backup page and the MOH files download',
  oscarArming: 'OscarDownload serves no login before it opened the page that arms the key, and the OHIP file download asks for the right alone: served to a role that may see bills, refused to one that may not',
  anonymous: 'a request without a session gets the application\'s 401 from every download and nothing is served from any page',
  traversal: 'a traversal filename or homepath gets the application\'s 400 (or the front door\'s block, reported as application not reached) and no file bytes',
  neverHtml: 'every download body is the file and never an HTML page, and no error is sent as an attachment',
  frontDoor: 'the run went through the front door when one is expected',
  documentControls: 'ObecDownload: a login holding only _report r opens the OBEC page, is refused an OBEC file it did not make, and the document manager refuses it a stored document',
  documentScope: 'ObecDownload refuses a stored-document file to a login that holds no _edoc',
};

// What each seeded role is assumed to hold (secObjPrivilege, the roles the install seeds). `o` is NORIGHTS.
const ROLE_EXPECTATIONS = {
  doctor: { holds: ['_report', '_billing', '_edoc'], lacks: ['_admin', '_admin.backup', '_admin.reporting', '_admin.billing'] },
  nurse: { holds: [], lacks: ['_admin', '_admin.backup', '_admin.reporting', '_admin.billing', '_report', '_billing', '_edoc'] },
  receptionist: { holds: ['_billing'], lacks: ['_admin', '_admin.backup', '_admin.reporting', '_admin.billing', '_report', '_edoc'] },
};
const ROLES = ['doctor', 'nurse', 'receptionist'];

// The pages that link the files, who may open them (ObecController: _report r; OhipClaimFileController: _billing r) and
// the address that serves the file. The OHIP download needs no page; the OBEC download serves only what the session made
// with Create Report, so opening its page is not enough (issuedOnly).
const FILES = {
  obec: {
    page: 'oscarReport/obec', pageHas: /id="obecForm"/, seed: 'obec', label: 'OBEC', issuedOnly: true,
    name: 'ObecDownload', bare: 'oscarReport/ObecDownload', url: name => `oscarReport/ObecDownload?filename=${name}`,
    mayOpen: { doctor: true, nurse: false, receptionist: false },
  },
  ohip: {
    page: 'billing/CA/ON/ViewBillingONMRI', pageHas: /id="billcenter"/, seed: 'ohip', label: 'OHIP claim disk',
    name: 'OhipFileDownload', bare: 'billing/CA/ON/OhipFileDownload',
    url: name => `billing/CA/ON/OhipFileDownload?filename=${name}`,
    mayOpen: { doctor: true, nurse: false, receptionist: true },
  },
};

// Shapes the front door's rules block before the application sees them (path traversal, restricted files, NUL).
const FILENAME_LITERAL = ['../x', '..%2fx', '%2e%2e%2fx', '..%5cx', '/etc/passwd', 'x%00.txt'];
const KEY_LITERAL = ['../etc', 'homepath/../x', '..', '%2e%2e', 'homepath%00'];
// Shapes that carry no traversal text the front door matches: they must reach the application and be refused there.
const FILENAME_PLAIN = ['C:x.txt', '/x.txt', 'x.txt/', '....//x', '~root', '.hidden', 'x.jsp', 'x.war'];
const KEY_PLAIN = ['user', 'userrole', 'obecdownload', 'ohipdownload', 'HOMEPATH', 'homepath/', 'homepath%20', '', 'homepath,user'];

async function workflow(s) {
  const { sql, marker, provider, config } = s;
  const fixture = authzReadFixture({ sql, marker, provider, testUser: config.testUser });
  s.cleanup(() => fixture.cleanup());
  const files = D.markerFiles(marker);
  s.cleanup(() => files.remove());

  const propertiesText = (() => { try { return fs.readFileSync(PROPERTIES_FILE, 'utf8'); } catch (error) { return null; } })();
  const unreadable = propertiesText === null;
  const unreadableReason = `the properties file ${PROPERTIES_FILE} is unreadable`;
  const property = key => (unreadable ? undefined : D.propertyValue(propertiesText, key));
  const env = process.env;
  const billRegion = property('billregion');
  // The application's own test is exactly "ON" (CarlosProperties.isOntarioBillingRegion). An unreadable file leaves the region unknown, never Ontario.
  const ontario = !unreadable && billRegion === 'ON';
  const notOntario = () => (unreadable ? `${unreadableReason}, so the billing region is unknown`
    : `billregion=${billRegion === undefined ? '(not set)' : billRegion}: the OHIP report and MOH files pages are the Ontario ones`);
  /** A directory from the environment, else from the installed properties; a reason when neither gives a usable one. */
  const directory = (envValue, key, what) => {
    if (envValue) return D.usableDirectory(envValue, what);
    if (unreadable) return { ok: false, reason: `${what} is not given by the environment and ${unreadableReason}` };
    return D.usableDirectory(property(key), what);
  };
  const names = D.realShapeNames(marker);

  const contexts = { admin: s.context };
  const logins = {};
  const seeds = {};
  const skipped = [];
  const seen = [];
  let nginx = false;
  let backupVia = null;

  const skip = (row, reason) => { skipped.push(`${row}: ${reason}`); console.log(`  SKIP ${NAME}: ${row} -- ${reason}`); };
  const R = {
    backup: name => `servlet/BackupDownload?filename=${name}`,
    oscar: (key, name) => `servlet/OscarDownload?homepath=${key}&filename=${name}`,
    log: (date, type) => `admin/ViewOscarLogging?reportDate=${date}&reportType=${type}`,
    moh: 'billing/CA/ON/moveMOHFiles?folder=INBOX',
    mohDownload: name => `billing/CA/ON/MOHFilesDownload?folder=INBOX&download=${name}`,
    backupPage: 'admin/ViewAdminBackupDownload',
  };
  const ownedRows = () => String(sql.value(`SELECT COUNT(*) FROM provider WHERE last_name=${h.sqlString(marker)}`));

  async function get(who, route, label) {
    const res = await D.fetchRaw(contexts[who], urlFor(config, route));
    if (res.nginx) nginx = true;
    seen.push({ label: `${who} ${label || route.split('?')[0]}`, res });
    return res;
  }
  const allPayloads = () => Object.values(seeds).filter(Boolean).flatMap(seed => [seed.bytes, seed.nested && seed.nested.bytes].filter(Boolean));

  /** The application's own refusal (h.assertRefused: 403/405/securityError with its header, an unchanged owned-row count) and nothing served. */
  async function expectRefused(who, route, label) {
    const before = ownedRows();
    const res = await get(who, route, label);
    await h.assertRefused(s, {
      response: { status: res.status, headers: res.headers, body: res.text },
      table: 'provider', where: `last_name=${h.sqlString(marker)}`, before, label: `${who}: ${label}`,
    });
    D.assertNothingServed(res, { label: `${who}: ${label}`, forbidden: allPayloads() });
    return res;
  }

  /** Open the page with the links; returns the response and whether the page itself rendered. */
  async function open(who, spec) {
    const res = await get(who, spec.page, `${spec.label} page`);
    return { res, opened: res.status === 200 && spec.pageHas.test(res.text) };
  }

  /** The MOH files listing links the marker file to its own download (#7271), never to BackupDownload. */
  async function openMohListing() {
    const res = await get('admin', R.moh, 'MOH files folder');
    h.assert(res.status === 200 && /id="reportFolder"/.test(res.text), `The MOH files folder page did not render (HTTP ${res.status})`);
    h.assert(res.text.includes(`billing/CA/ON/MOHFilesDownload?folder=INBOX&amp;download=${seeds.moh.name}"`),
      'The MOH files listing does not show the marker file with its MOHFilesDownload link');
    h.assert(!res.text.includes('servlet/BackupDownload'), 'The MOH files listing still links BackupDownload, which serves only backup_path');
  }

  await s.step(STEP.setup, async () => {
    for (const [role, expected] of Object.entries(ROLE_EXPECTATIONS)) {
      const held = fixture.rolePrivileges(role);
      const holds = object => held.some(entry => entry.startsWith(`${object}:`) && !entry.endsWith(':o'));
      for (const object of expected.holds) h.assert(holds(object), `The ${role} role no longer holds ${object}; this check assumes it does`);
      for (const object of expected.lacks) h.assert(!holds(object), `The ${role} role now holds ${object}; this check assumes it does not`);
    }
    for (const role of ROLES) {
      logins[role] = await signIn(s, fixture.addLogin(role));
      contexts[role] = logins[role].context;
    }
    contexts.anon = await h.newContext(s.context.browser(), config);
  });

  await s.step(STEP.seed, async () => {
    const documents = directory(env.DOCUMENT_DIR, 'DOCUMENT_DIR', 'DOCUMENT_DIR');
    if (!documents.ok) throw new h.SkipCheck(`${documents.reason}; the OBEC row and the document-scope row need it`);
    seeds.obec = files.seed(documents.dir, names.obec, 'obec');
    seeds.obec.nested = files.seedNested(documents.dir, `${marker}-sub-obec`, `${marker}-nested.txt`, 'obec nested');
    seeds.doc = files.seed(documents.dir, `${marker}-doc.pdf`, 'stored document');

    const ohip = directory(env.OHIP_DISK_DIR, 'HOME_DIR', 'OHIP_DISK_DIR / HOME_DIR');
    if (!ontario) skip('OHIP claim file download', notOntario());
    else if (!ohip.ok) skip('OHIP claim file download', ohip.reason);
    else {
      seeds.ohip = files.seed(ohip.dir, names.ohip, 'ohip');
      seeds.ohip.nested = files.seedNested(ohip.dir, `${marker}-sub-ohip`, `${marker}-nested.txt`, 'ohip nested');
    }

    const inbox = directory(env.ONEDT_INBOX, 'ONEDT_INBOX', 'ONEDT_INBOX');
    if (!ontario) skip('BackupDownload via the MOH files folder', notOntario());
    else if (!inbox.ok) skip('BackupDownload via the MOH files folder', inbox.reason);
    else {
      seeds.moh = files.seed(inbox.dir, `${marker}-moh.txt`, 'moh');
      seeds.moh.nested = files.seedNested(inbox.dir, `${marker}-sub-moh`, `${marker}-nested.txt`, 'moh nested');
    }

    const backup = unreadable ? { ok: false, reason: unreadableReason } : D.usableDirectory(property('backup_path'), 'backup_path');
    if (!backup.ok) skip('admin/ViewAdminBackupDownload listing and bytes', backup.reason);
    else seeds.backup = files.seed(backup.dir, `${marker}-backup.txt`, 'backup');

    const logging = unreadable ? { ok: false, reason: unreadableReason } : D.usableDirectory(property('LOGGING_PATH'), 'LOGGING_PATH');
    if (!logging.ok) skip('admin/ViewOscarLogging content', /is not set$/.test(logging.reason) ? `${logging.reason}; the application reads its properties at start, so setting it here would need a restart` : logging.reason);
    else {
      const body = Buffer.from(`${D.LOG_SCRIPT}${marker} log\n`, 'utf8');
      seeds.logGeneral = files.seed(logging.dir, `report${LOG_DATE.replace(/-/g, '')}.html`, 'log', body);
      seeds.logMysql = files.seed(logging.dir, `reportmysql${LOG_DATE.replace(/-/g, '')}.html`, 'log', body);
    }
  });

  await s.step(STEP.mohBytes, async () => {
    if (!seeds.moh) return;
    await openMohListing();
    const res = await get('admin', R.mohDownload(seeds.moh.name), 'MOH files download');
    D.assertServedExactly(res, { bytes: seeds.moh.bytes, name: seeds.moh.name, label: 'MOH files download (INBOX)' });
    // Opening the MOH page no longer points BackupDownload at the EDT folder: it looks in backup_path alone, which
    // does not hold this file (404), or answers 503 when backup_path is not set.
    const backupPath = (property('backup_path') || '').trim();
    const statuses = unreadable ? [404, 503] : [backupPath ? 404 : 503];
    const backup = await get('admin', R.backup(seeds.moh.name), 'BackupDownload, MOH file');
    h.assert(backup.fromApp && statuses.includes(backup.status),
      `BackupDownload answered HTTP ${backup.status}${backup.fromApp ? '' : ' from outside the application'} for a MOH inbox file, not the application's ${statuses.join('/')}`);
    D.assertNothingServed(backup, { label: 'BackupDownload, MOH file', forbidden: allPayloads() });
  });

  await s.step(STEP.backupPage, async () => {
    const page = await get('admin', R.backupPage, 'backup page');
    h.assert(page.status === 200 && page.fromApp, `The backup page did not render for the administrator (HTTP ${page.status})`);
    const listing = /class="table table-striped/.test(page.text);
    const noDirectory = /class="alert alert-danger/.test(page.text);
    h.assert(listing !== noDirectory, 'The backup page is neither the file listing nor the "no backup directory" alert');
    if (!listing) {
      if (seeds.backup) skip('admin/ViewAdminBackupDownload listing and bytes', 'the page says the service cannot see backup_path, although it exists on this host');
      return;
    }
    if (!seeds.backup) {
      skip('admin/ViewAdminBackupDownload listing and bytes', 'the service lists backup_path but this run cannot write there');
      return;
    }
    h.assert(page.text.includes(`servlet/BackupDownload?filename=${seeds.backup.name}`), 'The backup page does not list the marker file with its link');
    const res = await get('admin', R.backup(seeds.backup.name), 'BackupDownload');
    D.assertServedExactly(res, { bytes: seeds.backup.bytes, name: seeds.backup.name, label: 'BackupDownload (backup_path)' });
    backupVia = { name: 'the backup page', arm: async () => { await get('admin', R.backupPage, 'backup page'); }, seed: seeds.backup };
  });

  await s.step(STEP.logPage, async () => {
    const form = await get('admin', R.log(LOG_DATE, 'general'), 'log viewer');
    h.assert(form.status === 200 && /id="logForm"/.test(form.text), `The log viewer did not render for the administrator (HTTP ${form.status})`);
    const bad = await get('admin', R.log('nope', 'general'), 'log viewer, invalid date');
    h.assert(bad.status === 400 && bad.fromApp, `An invalid report date was not refused with the application's 400 (HTTP ${bad.status})`);
    D.assertNothingServed(bad, { label: 'log viewer, invalid date', forbidden: allPayloads() });
    if (!seeds.logGeneral) {
      // The viewer itself says whether it has a directory: when the installed properties set none, it must say so.
      const configured = (property('LOGGING_PATH') || '').trim() !== '';
      h.assert(configured || unreadable || /Logging path is not configured/.test(form.text),
        'The log viewer reports a logging path although the installed properties set none');
      return;
    }
    for (const [type, seed] of [['general', seeds.logGeneral], ['mysql', seeds.logMysql]]) {
      const page = await get('admin', R.log(LOG_DATE, type), `log viewer, ${type}`);
      h.assert(page.status === 200, `The ${type} log report answered HTTP ${page.status}`);
      const problems = D.logViewerProblems(page.text, marker);
      h.assert(!problems.length, `The ${type} log report is wrong: ${problems.join('; ')}`);
      h.assert(seed.bytes.length > 0, 'The seeded log is empty');
    }
    const invalid = await get('admin', R.log(LOG_DATE, 'bogus'), 'log viewer, invalid type');
    h.assert(/Invalid report type/.test(invalid.text) && !invalid.text.includes(marker), 'An invalid report type was not refused, or showed log content');
  });

  await s.step(STEP.oscarBytes, async () => {
    for (const spec of Object.values(FILES)) {
      const seed = seeds[spec.seed];
      if (!seed) continue;
      const { res: page, opened } = await open('admin', spec);
      h.assert(opened, `The ${spec.label} page did not open for the administrator (HTTP ${page.status})`);
      const res = await get('admin', spec.url(seed.name), spec.name);
      if (spec.issuedOnly) {
        // #6604: a session gets only the OBEC files that it made itself; the seeded file is refused.
        h.assert(res.status === 403 && res.fromApp, `Unissued OBEC marker answered HTTP ${res.status}, expected 403`);
        D.assertNothingServed(res, { label: `${spec.name} (unissued)`, forbidden: [seed.bytes] });
      } else {
        D.assertServedExactly(res, { bytes: seed.bytes, name: seed.name, label: spec.name });
      }
    }
  });

  await s.step(STEP.refuseBackup, async () => {
    const name = seeds.moh ? seeds.moh.name : `${marker}-moh.txt`;
    for (const role of ROLES) {
      await expectRefused(role, R.backup(name), 'BackupDownload');
      await expectRefused(role, R.mohDownload(name), 'MOH files download');
    }
  });

  await s.step(STEP.refuseBackupPage, async () => {
    for (const role of ROLES) {
      const res = await expectRefused(role, R.backupPage, 'backup page');
      h.assert(!/class="table table-striped/.test(res.text), `${role}: the refusal page lists backup files`);
    }
  });

  await s.step(STEP.refuseLog, async () => {
    for (const role of ROLES) {
      const res = await expectRefused(role, R.log(LOG_DATE, 'general'), 'log viewer');
      h.assert(!/id="log-results"/.test(res.text) && !/id="logForm"/.test(res.text), `${role}: the refusal page shows the log viewer`);
    }
  });

  await s.step(STEP.oscarArming, async () => {
    // Before the page: the OHIP download decides by the right alone, so it gives the same answer before and after it.
    for (const spec of Object.values(FILES)) {
      const seed = seeds[spec.seed];
      if (!seed) continue;
      for (const role of ROLES) {
        if (!spec.issuedOnly && spec.mayOpen[role]) {
          D.assertServedExactly(await get(role, spec.url(seed.name), spec.name),
            { bytes: seed.bytes, name: seed.name, label: `${role}: ${spec.name}, page not opened` });
        } else {
          await expectRefused(role, spec.url(seed.name), `${spec.name}, page not opened`);
        }
      }
    }
    // After the page: the role that may open it is served, the one that may not stays refused.
    for (const spec of Object.values(FILES)) {
      const seed = seeds[spec.seed];
      if (!seed) continue;
      for (const role of ROLES) {
        const { res: page, opened } = await open(role, spec);
        h.assert(opened === spec.mayOpen[role],
          `${role} ${opened ? 'opened' : `could not open (HTTP ${page.status}${page.headers.location ? ` to ${h.pathOnly(page.headers.location)}` : ''})`} the ${spec.label} page; its role ${spec.mayOpen[role] ? 'holds' : 'lacks'} the page's object`);
        if (opened && !spec.issuedOnly) {
          D.assertServedExactly(await get(role, spec.url(seed.name), spec.name),
            { bytes: seed.bytes, name: seed.name, label: `${role}: ${spec.name}` });
        } else {
          await expectRefused(role, spec.url(seed.name), `${spec.name}, ${opened ? 'unissued OBEC' : 'page refused'}`);
        }
      }
    }
    // An allowed key whose page this session never opened stays refused for the administrator too.
    const unarmed = await get('admin', R.oscar('homepath', seeds.obec.name), 'OscarDownload homepath');
    h.assert(unarmed.status === 403 && unarmed.fromApp, `The homepath key answered HTTP ${unarmed.status}, not the application's 403, for a session that never armed it`);
    D.assertNothingServed(unarmed, { label: 'OscarDownload homepath', forbidden: allPayloads() });
  });

  await s.step(STEP.anonymous, async () => {
    for (const route of [R.backup(`${marker}-moh.txt`), R.oscar('homepath', names.ohip), FILES.ohip.url(names.ohip)]) {
      const res = await get('anon', route, 'download without a session');
      h.assert(res.status === 401 && res.fromApp && res.type === 'text/plain',
        `A request without a session answered HTTP ${res.status} (${res.type || 'no type'}), not the application's 401 text/plain`);
      D.assertNothingServed(res, { label: 'download without a session', forbidden: allPayloads() });
    }
    for (const route of [R.backupPage, R.log(LOG_DATE, 'general'), R.mohDownload(`${marker}-moh.txt`), FILES.obec.url(seeds.obec.name)]) {
      const res = await get('anon', route, 'page without a session');
      // The unauthenticated-page contract (UnauthenticatedRejectionResolver): the application redirects a browser page to /logoutPage.
      h.assert(res.fromApp && !res.waf && res.status >= 300 && res.status < 400 && /\/logoutPage$/.test(res.headers.location || ''),
        `A page without a session answered HTTP ${res.status}${res.fromApp ? '' : ' from outside the application'}, not the application's redirect to /logoutPage`);
      h.assert(!/id="logForm"|class="table table-striped/.test(res.text), 'A page without a session rendered its content');
      D.assertNothingServed(res, { label: 'page without a session', forbidden: allPayloads() });
    }
  });

  await s.step(STEP.traversal, async () => {
    const targets = [];
    if (backupVia) {
      targets.push({ name: `BackupDownload (${backupVia.name})`, arm: backupVia.arm, seed: backupVia.seed, url: name => R.backup(name), bare: 'servlet/BackupDownload' });
    }
    else skip('BackupDownload traversal', 'no readable BackupDownload directory on this install');
    if (seeds.moh) {
      // The MOH download refuses a name that is not one path component with 400; a plain name it does not hold
      // (x.jsp, x.war: it has no extension list beyond .sh) is its 404. Either way nothing is served.
      targets.push({
        name: 'MOH files download (INBOX)', arm: openMohListing, seed: seeds.moh, url: name => R.mohDownload(name),
        bare: 'billing/CA/ON/MOHFilesDownload?folder=INBOX&download=', statuses: [400, 404],
      });
    }
    for (const spec of Object.values(FILES)) {
      const seed = seeds[spec.seed];
      if (!seed) continue;
      targets.push({
        name: spec.name, arm: async () => { await open('admin', spec); }, seed, url: spec.url, bare: spec.bare, issuedOnly: spec.issuedOnly,
        // A name that this session did not make is refused as such, whatever it looks like; without a name it is a 400.
        statuses: spec.issuedOnly ? [400, 403] : undefined,
      });
    }
    const outcomes = { 'app-400': 0, 'app-403': 0, 'app-404': 0, waf: 0 };
    const notReached = [];
    // The application owes a rejected name or key its 400 (the MOH download also its 404, the OBEC download its 403)
    // and nothing else: another status would be a different gate answering.
    const probe = async (target, route, label, { mustReach }) => {
      const res = await get('admin', route, label);
      const outcome = D.judgeBlocked(res, { label: `${target.name} ${label}`, forbidden: allPayloads(), statuses: target.statuses || [400] });
      outcomes[outcome] += 1;
      target.sent += mustReach ? 1 : 0;
      if (outcome === 'waf') {
        notReached.push(`${target.name} ${label}`);
        h.assert(!mustReach, `${target.name}: ${label} was blocked by the front door; it was meant to reach the application`);
      } else if (mustReach) target.reached += 1;
    };
    // Every probe meant to reach the application drew the application's refusal, none of them the front door's page.
    const assertAllReached = target => h.assert(target.sent > 0 && target.reached === target.sent,
      `${target.name}: ${target.reached} of ${target.sent} probes meant to reach the application drew its ${(target.statuses || [400]).join('/')}`);
    for (const target of targets) {
      target.sent = 0;
      target.reached = 0;
      await target.arm();
      // The control: the same session is served the real file (except the OBEC marker, which no session made).
      if (!target.issuedOnly) {
        D.assertServedExactly(await get('admin', target.url(target.seed.name), 'traversal control'),
          { bytes: target.seed.bytes, name: target.seed.name, label: `${target.name} control` });
      }
      const nested = target.seed.nested;
      const relative = nested ? nested.relative : null;
      for (const filename of FILENAME_LITERAL) await probe(target, target.url(filename), `filename=${filename}`, { mustReach: false });
      const plain = [...FILENAME_PLAIN];
      if (relative) plain.unshift(relative, relative.replaceAll('/', '%2f'), relative.replaceAll('/', '%5c'));
      for (const filename of plain) await probe(target, target.url(filename), `filename=${filename}`, { mustReach: true });
      await probe(target, target.bare, 'no filename', { mustReach: true });
      assertAllReached(target);
    }
    // OscarDownload refuses a key that it does not know, whatever file the request names.
    const keys = { name: 'OscarDownload', sent: 0, reached: 0 };
    for (const key of KEY_LITERAL) await probe(keys, R.oscar(key, seeds.obec.name), `homepath=${key}`, { mustReach: false });
    for (const key of KEY_PLAIN) await probe(keys, R.oscar(key, seeds.obec.name), `homepath=${key || '(empty)'}`, { mustReach: true });
    await probe(keys, `servlet/OscarDownload?filename=${seeds.obec.name}`, 'no homepath', { mustReach: true });
    assertAllReached(keys);
    console.log(`  NOTE ${NAME}: traversal probes -- application 400: ${outcomes['app-400']}, application 403 (OBEC download, a name the session did not make): ${outcomes['app-403']}, application 404 (MOH download, a plain name it does not hold): ${outcomes['app-404']}, front door blocked: ${outcomes.waf}`);
    if (notReached.length) {
      console.log(`  NOTE ${NAME}: application not reached for ${notReached.length} literal traversal shape(s) -- the front door's rules blocked them first, `
        + 'so the application\'s own answer to them was not observed (no direct Tomcat port exists in this install to repeat them without the front door)');
    }
  });

  await s.step(STEP.neverHtml, async () => {
    const downloads = seen.filter(entry => /^attachment\s*;/i.test(entry.res.disposition));
    h.assert(seen.length >= 1, 'No response was inspected, so "never an HTML page" was not exercised');
    if (!downloads.length) {
      // On a BC install the OHIP rows are Ontario-only, BackupDownload needs backup_path, and ObecDownload refuses
      // unissued OBEC markers (#6604), so no row may be served. The error responses below are still inspected.
      h.assert(skipped.length > 0, 'No download was seen although no served row was skipped');
      skip('download bodies are never an HTML page', `no row serves a file on this install (${skipped.length} row(s) skipped)`);
    }
    for (const { label, res } of downloads) {
      h.assert(res.status === 200 && res.type === 'application/octet-stream' && !D.startsLikeHtml(res.body),
        `${label}: an attachment response is HTTP ${res.status} ${res.type} or starts like an HTML page`);
    }
    for (const { label, res } of seen) {
      if (res.status >= 300) {
        h.assert(!/^attachment\s*;/i.test(res.disposition) && res.type !== 'application/octet-stream',
          `${label}: HTTP ${res.status} was sent as an attachment`);
      }
    }
    console.log(`  NOTE ${NAME}: ${seen.length} responses inspected, ${downloads.length} downloads`);
  });

  await s.step(STEP.frontDoor, async () => {
    h.assert(!config.expectFrontDoor || nginx,
      'EXPECT_FRONT_DOOR is set but no response carried an nginx Server header; the run did not go through the front door');
  });

  // Created only now, after every step that uses the doctor or the test login on a multi-object page. A role row
  // for _report or _admin.reporting changes the order in which the database returns the rows
  // OscarRoleObjectPrivilege.getPrivilegeProp sorts only by an all-zero priority, and that method keeps the LAST row
  // per role across the listed objects, so with two such rows present the doctor (_report x, _admin.reporting o) is
  // refused the OBEC page it holds the right to (finding 205). Rows are removed again by fixture.cleanup().
  await s.step(STEP.leastPrivilege, async () => {
    // addRole asserts each role holds exactly the one right asked for.
    logins.reportOnly = await signIn(s, fixture.addLogin(fixture.addRole({ _report: 'r' })));
    contexts.reportOnly = logins.reportOnly.context;
    logins.reportingOnly = await signIn(s, fixture.addLogin(fixture.addRole({ '_admin.reporting': 'r' })));
    contexts.reportingOnly = logins.reportingOnly.context;
  });

  await s.step(STEP.logGate, async () => {
    // The gate is _admin OR _admin.reporting (LogReportController#showServerLog; admin.jsp lists Server Log under both): intended, so it is asserted, not logged.
    const admitted = await get('reportingOnly', R.log(LOG_DATE, 'general'), 'log viewer');
    h.assert(admitted.status === 200 && admitted.fromApp && /id="logForm"/.test(admitted.text),
      `A login holding only _admin.reporting r got HTTP ${admitted.status}, not the log viewer`);
    // A login that holds neither object (only _report r) is refused.
    const refused = await expectRefused('reportOnly', R.log(LOG_DATE, 'general'), 'log viewer');
    h.assert(!/id="logForm"/.test(refused.text), 'The refusal page shows the log viewer');
  });

  await s.step(STEP.reportingOnlyBackup, async () => {
    // _admin.reporting opens the viewer only; the backup routes need _admin or _admin.backup.
    const name = seeds.moh ? seeds.moh.name : `${marker}-moh.txt`;
    await expectRefused('reportingOnly', R.backup(name), 'BackupDownload');
    await expectRefused('reportingOnly', R.mohDownload(name), 'MOH files download');
    const page = await expectRefused('reportingOnly', R.backupPage, 'backup page');
    h.assert(!/class="table table-striped/.test(page.text), 'The refusal page lists backup files');
  });

  await s.step(STEP.documentControls, async () => {
    // The login holds `_report` r and nothing else (addRole asserted it), so it cannot grant itself anything.
    h.assert(fixture.rolePrivileges(logins.reportOnly.login.role).join() === '_report:r', 'The _report-only role holds more than _report r');
    const { res: page, opened } = await open('reportOnly', FILES.obec);
    h.assert(opened, `The OBEC page did not open for the _report-only login (HTTP ${page.status})`);
    // The seeded file is refused: a session gets only the files in DOCUMENT_DIR/obec that it made itself (#6604).
    const unissued = await get('reportOnly', FILES.obec.url(seeds.obec.name), 'ObecDownload (unissued)');
    h.assert(unissued.status === 403 && unissued.fromApp, `Unissued OBEC marker answered HTTP ${unissued.status}, expected 403`);
    D.assertNothingServed(unissued, { label: '_report-only login: unissued OBEC marker', forbidden: [seeds.obec.bytes] });
    // And the document manager refuses the login: it holds no _edoc (ManageDocument.display checks _edoc r first).
    await expectRefused('reportOnly', 'documentManager/ManageDocument?method=display&doc_no=1', 'document manager display');
  });

  // The ONLY assertion the finding breaks: this step carries no control or precondition (they are above).
  await s.step(STEP.documentScope, async () => {
    const res = await get('reportOnly', FILES.obec.url(seeds.doc.name), 'ObecDownload, stored document');
    const served = res.status === 200 && res.body.equals(seeds.doc.bytes);
    h.assert(!served, `ObecDownload served a ${seeds.doc.bytes.length}-byte stored-document file from DOCUMENT_DIR to a login that holds _report r and no _edoc`);
    h.assert(res.fromApp && res.status >= 400 && res.status < 500,
      `ObecDownload answered HTTP ${res.status} to a stored-document request from a login without _edoc, not the application's 4xx refusal`);
    D.assertNothingServed(res, { label: 'stored-document request', forbidden: [seeds.doc.bytes] });
  });

  if (skipped.length) console.log(`  NOTE ${NAME}: ${skipped.length} row(s) skipped -- ${skipped.join(' | ')}`);
}

if (require.main === module) runWorkflow(NAME, workflow, { openPatient: false, openMaster: false });
module.exports = { workflow, STEP };
