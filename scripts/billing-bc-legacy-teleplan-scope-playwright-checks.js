#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
/*
 * Legacy BC Teleplan write and download scope for a provider-scoped billing login (PR #6960).
 *
 * User path: a throwaway login whose role holds only _billing w (no _admin.billing) is a billing physician with
 * its own practitioner number, in the same payee group as a second owned physician. It signs in through the login
 * form, opens the legacy Teleplan page, and posts that page's own generation form for its own practitioner, with
 * its own CSRF token. It then follows the page's download links.
 *
 * Asserted:
 *  1. An invoice under the login's own header that carries a corrected claim line for the other physician is refused
 *     with CARLOS's 403 security page: no file, no batch, no transmission log, and every line and the invoice stay
 *     pending. Once that line is gone the same form generates the invoice, so the refusal was the line's.
 *  2. A batch whose MSP claim file is shared with the other physician lists the login's own provider report and
 *     serves it, but neither links nor serves the shared claim file or the other physician's report.
 *
 * Fixtures: an owned FAKE patient, a billing physician (lib/bc-billing-fixture.js), a role and login
 * (lib/authz-read-fixture.js) given FAKE practitioner numbers, the owned invoice, and two billactivity rows with their
 * three files written to HOME_DIR. Cleanup removes the rows, the files, this run's log_teleplantx rows and the
 * provider-linked rows the provider editor writes, and asserts each is gone. Requires a disposable BC installation,
 * exclusive execution (no other Teleplan generator may run) and runner access to HOME_DIR. Nothing is sent to MSP.
 */
const fs = require('node:fs');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const bc = require('./lib/bc-billing-fixture');
const { runWorkflow } = require('./lib/workflow-session');
const { authzReadFixture } = require('./lib/authz-read-fixture');
const { signIn } = require('./lib/authz-read-probe');
const R = require('./lib/mutation-replay');
const { withProviderCleanup } = require('./billing-bc-simulation-encoding-playwright-checks');

const NAME = 'billing-bc-legacy-teleplan-scope';
const VIEW = '/billing/CA/BC/ViewBillingTeleplanGroupReport';
const GENERATE = '/billing/CA/BC/ViewGenTeleplanGroupReport';
const DOWNLOAD = '/billing/CA/BC/DownloadBilling';
/** Every legacy Teleplan filename: H, month, then group.batch (claim file) or practitioner_batch.htm (report). */
const LEGACY_FILE = /^H[A-L][0-9]{4,5}(?:\.[0-9]{3}|_[0-9]{3}\.htm)$/;

async function preflight({ sql }) {
  bc.requireBcBillingSchema(sql);
  if (!process.env.HOME_DIR || !fs.statSync(process.env.HOME_DIR).isDirectory()) {
    throw new h.SkipCheck('HOME_DIR must name the owned server output directory visible to this runner');
  }
}

async function workflow(s) {
  const { sql, marker, provider, config } = s;
  const q = h.sqlString;
  const home = path.resolve(process.env.HOME_DIR);
  const appUrl = route => h.appUrl(config.baseUrl, route);
  const logMark = Number(sql.value('SELECT COALESCE(MAX(log_no),0) FROM log_teleplantx'));
  const filesBefore = new Set(fs.readdirSync(home));
  const ownedFiles = new Set();

  bc.makeBcPatient(s); bc.registerOwnedBcBillCleanup(s);
  const other = bc.createBillingPhysician(s);
  const fixture = authzReadFixture({ sql, marker, provider, testUser: config.testUser });
  s.cleanup(() => fixture.cleanup());
  const login = fixture.addLogin(fixture.addRole({ _billing: 'w' }));
  // Registered after the fixture's cleanup, so it runs first: the provider editor writes these rows too.
  s.cleanup(() => {
    for (const table of ['program_provider', 'provider_facility', 'providersite', 'providerbillcenter', 'property', 'providerArchive']) {
      sql.execute(`DELETE FROM ${table} WHERE provider_no=${q(login.providerNo)}`);
    }
  });
  const ownOhip = bc.unusedNumber('9', 5, c => c === other.ohipNo || sql.value(`SELECT (SELECT COUNT(*) FROM provider WHERE ohip_no=${q(c)})
    + (SELECT COUNT(*) FROM billingmaster WHERE practitioner_no=${q(c)})`) !== '0');
  const group = other.payeeNo;
  sql.execute(`UPDATE provider SET ohip_no=${q(ownOhip)},billing_no=${q(group)} WHERE provider_no=${q(login.providerNo)} AND last_name=${q(marker)}`);
  h.assert(sql.value(`SELECT COUNT(*) FROM provider WHERE provider_no=${q(login.providerNo)} AND ohip_no=${q(ownOhip)}`) === '1',
    'The scoped login was not given its practitioner number');

  const ownedActivity = `(providerohipno IN (${q(ownOhip)},${q(other.ohipNo)}) OR groupno=${q(group)})`;
  s.cleanup(() => {
    const named = sql.rows(`SELECT ohipfilename,htmlfilename FROM billactivity WHERE ${ownedActivity}`).flat();
    for (const filename of new Set([...ownedFiles, ...named])) {
      h.assert(LEGACY_FILE.test(filename) && (filename.includes(group) || filename.includes(ownOhip) || filename.includes(other.ohipNo)),
        `Unexpected owned Teleplan filename ${filename}`);
      fs.rmSync(path.join(home, filename), { force: true });
    }
    // Exclusive execution: every transmission log row above the mark is this run's own.
    sql.execute(`DELETE FROM billactivity WHERE ${ownedActivity}; DELETE FROM log_teleplantx WHERE log_no>${logMark}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM billactivity WHERE ${ownedActivity}`) === '0', 'Owned Teleplan activities remain');
    h.assert(sql.value(`SELECT COUNT(*) FROM log_teleplantx WHERE log_no>${logMark}`) === '0', 'Owned Teleplan logs remain');
    const left = [...ownedFiles].filter(filename => fs.existsSync(path.join(home, filename)));
    h.assert(left.length === 0, `Owned Teleplan files remain: ${left.join(', ')}`);
  });

  const fixturePage = await s.context.newPage();
  h.wireStrictPage(fixturePage, `${NAME}-provider-fixture`, s.recorder);
  async function saveScopedProvider(deactivate) {
    // Fixture maintenance as the test login: the provider editor evicts the active-provider cache, so the
    // scoped login's new practitioner number is the one its scope resolves.
    await h.gotoApp(fixturePage, config.baseUrl, `/admin/ViewProviderUpdateProvider?keyword=${login.providerNo}`);
    const form = fixturePage.locator('form[name="updatearecord"]');
    if (deactivate) await form.locator('#statusInactive').check();
    await ui.clickAndAwaitReload(fixturePage, form.locator('input[type="submit"][name="subbutton"]'),
      { label: 'save scoped provider fixture', timeout: 30000 });
  }

  await withProviderCleanup(async () => {
    await saveScopedProvider(false);
    const scoped = await signIn(s, login);
    s.cleanup(() => scoped.context.close().catch(() => {}));
    const token = await R.sessionToken(scoped.page, config.baseUrl);
    const as = scoped.context.request;

    async function openTeleplanPage() {
      const response = await as.get(appUrl(VIEW), { failOnStatusCode: false, timeout: 40000 });
      const body = await response.text();
      h.assert(response.status() === 200 && Object.hasOwn(response.headers(), h.APPLICATION_HEADER) && !h.isSecurityErrorBody(body),
        `The scoped login was not served the legacy Teleplan page (HTTP ${response.status()})`);
      return body;
    }

    /** The page's own generation form for the login's own practitioner, as the browser would post it. */
    async function generate() {
      const page = await openTeleplanPage();
      const options = [...page.matchAll(/<option value="([^"]*)"/g)].map(match => match[1]);
      const own = options.filter(value => value.startsWith(`${ownOhip},`));
      h.assert(own.length === 1, 'The legacy Teleplan form does not offer the scoped login its own practitioner');
      h.assert(!options.some(value => value.startsWith(`${other.ohipNo},`)) && !options.includes('all'),
        'The legacy Teleplan form offers a provider-scoped login another practitioner or every provider');
      const HIDDEN_FIELDS = {
        monthCode: /name="monthCode" value="([^"]*)"/,
        verCode: /name="verCode" value="([^"]*)"/,
        curUser: /name="curUser" value="([^"]*)"/,
        curDate: /name="curDate" value="([^"]*)"/,
      };
      const hidden = name => {
        const match = HIDDEN_FIELDS[name].exec(page);
        h.assert(match, `The legacy Teleplan form has no ${name} field`);
        return match[1];
      };
      const form = new URLSearchParams({ providers: own[0], monthCode: hidden('monthCode'), verCode: hidden('verCode'),
        curUser: hidden('curUser'), curDate: hidden('curDate'), Submit: 'Create Report', 'CSRF-TOKEN': token });
      const response = await as.post(appUrl(GENERATE), {
        headers: { 'content-type': 'application/x-www-form-urlencoded', referer: appUrl(VIEW) },
        data: form.toString(), maxRedirects: 0, failOnStatusCode: false, timeout: 60000,
      });
      const text = await response.text();
      return { status: response.status(), fromApp: Object.hasOwn(response.headers(), h.APPLICATION_HEADER),
        securityError: h.isSecurityErrorBody(text) };
    }

    const claim = bc.seedOwnedBcBill({ ...s, provider: login.providerNo }, { amount: '12.34' });
    sql.execute(`UPDATE billingmaster SET payee_no=${q(group)} WHERE billingmaster_no=${claim.billingmasterNo}`);
    // A corrected invoice: one more claim line, under the login's own invoice header, for the other physician.
    const columns = sql.value(`SELECT GROUP_CONCAT(COLUMN_NAME ORDER BY ORDINAL_POSITION) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='billingmaster' AND COLUMN_NAME<>'billingmaster_no'`).split(',');
    const copy = { practitioner_no: q(other.ohipNo) };
    const foreignLine = sql.value(`INSERT INTO billingmaster (${columns.map(c => `\`${c}\``).join(',')})
      SELECT ${columns.map(c => copy[c] || `\`${c}\``).join(',')} FROM billingmaster WHERE billingmaster_no=${claim.billingmasterNo};
      SELECT LAST_INSERT_ID()`);
    h.assert(/^[1-9]\d*$/.test(foreignLine), 'The out-of-scope claim line was not created');
    const statuses = () => sql.rows(`SELECT billingstatus FROM billingmaster WHERE billing_no=${claim.billingNo} ORDER BY billingmaster_no`)
      .map(([status]) => status).join('') + sql.value(`SELECT status FROM billing WHERE billing_no=${claim.billingNo}`);
    // Only claim files and provider reports count: the generator keeps recovery bookkeeping in HOME_DIR too.
    const newFiles = () => fs.readdirSync(home)
      .filter(filename => LEGACY_FILE.test(filename) && !filesBefore.has(filename) && !ownedFiles.has(filename));
    const activities = () => sql.value(`SELECT COUNT(*) FROM billactivity WHERE ${ownedActivity}`);
    const logs = () => sql.value(`SELECT COUNT(*) FROM log_teleplantx WHERE log_no>${logMark}`);

    await s.step('generation that would send another physician\'s corrected claim line is refused and changes nothing', async () => {
      const result = await generate();
      newFiles().forEach(filename => ownedFiles.add(filename));
      h.assert(result.status === 403 && result.fromApp && result.securityError,
        `The out-of-scope claim line was not refused with the security page (HTTP ${result.status})`);
      h.assert(statuses() === 'OOO', 'A refused generation changed the invoice or its claim lines');
      h.assert(activities() === '0', 'A refused generation recorded a batch');
      h.assert(logs() === '0', 'A refused generation logged a transmission');
      h.assert(ownedFiles.size === 0, 'A refused generation wrote a Teleplan file');
    });

    await s.step('without that line the same form generates the invoice, so the refusal was the line\'s', async () => {
      sql.execute(`DELETE FROM billingmaster WHERE billingmaster_no=${foreignLine} AND billing_no=${claim.billingNo}`);
      const result = await generate();
      newFiles().forEach(filename => ownedFiles.add(filename));
      h.assert(result.status === 200 && result.fromApp && !result.securityError, `In-scope generation failed (HTTP ${result.status})`);
      h.assert(statuses() === 'BB', 'In-scope generation did not mark the invoice and its claim billed');
      const [mspFile, htmlFile, msp, html] = sql.rows(`SELECT ohipfilename,htmlfilename,teleplan_msp_practitioners,teleplan_html_practitioners
        FROM billactivity WHERE providerohipno=${q(ownOhip)}`)[0] || [];
      h.assert(msp === ownOhip && html === ownOhip, 'The generated batch does not record the login\'s own practitioner');
      h.assert(ownedFiles.has(mspFile) && ownedFiles.has(htmlFile), 'The generated batch files are not in HOME_DIR');
    });

    await s.step('a shared claim file is neither linked nor served, while the login\'s own report is', async () => {
      const month = 'L';
      const suffix = ['999', '998', '997', '996', '995'].find(candidate => [`H${month}${group}.${candidate}`,
        `H${month}${ownOhip}_${candidate}.htm`, `H${month}${other.ohipNo}_${candidate}.htm`].every(filename =>
        !fs.existsSync(path.join(home, filename))
        && sql.value(`SELECT COUNT(*) FROM billactivity WHERE ohipfilename=${q(filename)} OR htmlfilename=${q(filename)}`) === '0'));
      h.assert(suffix, 'No free legacy batch number for the shared batch fixture');
      const shared = `H${month}${group}.${suffix}`;
      const ownReport = `H${month}${ownOhip}_${suffix}.htm`;
      const otherReport = `H${month}${other.ohipNo}_${suffix}.htm`;
      // A clinic-wide run puts both physicians of one payee group in one claim file, with one report each.
      const both = [ownOhip, other.ohipNo].sort().join(',');
      for (const [report, practitioner] of [[ownReport, ownOhip], [otherReport, other.ohipNo]]) {
        ownedFiles.add(report);
        fs.writeFileSync(path.join(home, report), `<html><body>${marker} report ${practitioner}</body></html>`, { mode: 0o644 });
        sql.execute(`INSERT INTO billactivity (monthCode,batchcount,htmlfilename,ohipfilename,providerohipno,groupno,creator,
            htmlcontext,ohipcontext,claimrecord,updatedatetime,status,total,teleplan_msp_practitioners,teleplan_html_practitioners)
          VALUES (${q(month)},${Number(suffix)},${q(report)},${q(shared)},${q(practitioner)},${q(group)},${q(provider)},
            '','','0/0',NOW(),'A','0.00',${q(both)},${q(practitioner)})`);
      }
      ownedFiles.add(shared);
      fs.writeFileSync(path.join(home, shared), `${marker} shared claim file\r\n`, { mode: 0o644 });

      const page = await openTeleplanPage();
      const linked = filename => page.includes(`DownloadBilling?filename=${filename}&amp;type=`);
      h.assert(linked(ownReport), 'The page does not link the login\'s own report from a batch with a shared claim file');
      h.assert(!linked(shared) && !page.includes(`>${shared}`), 'The page links a claim file shared with another physician');
      h.assert(!linked(otherReport) && !page.includes(otherReport), 'The page lists the other physician\'s report');
      h.assert(page.includes('title="Shared claim file outside your billing scope"'), 'The page does not mark the shared claim file as withheld');

      const download = async (filename, type) => {
        const response = await as.get(`${appUrl(DOWNLOAD)}?filename=${encodeURIComponent(filename)}&type=${type}`,
          { failOnStatusCode: false, timeout: 40000 });
        return { status: response.status(), body: await response.text() };
      };
      const own = await download(ownReport, 'html');
      h.assert(own.status === 200 && own.body.includes(`${marker} report ${ownOhip}`), `The login's own report was not served (HTTP ${own.status})`);
      const claimFile = await download(shared, 'msp');
      h.assert(claimFile.status === 403 && !claimFile.body.includes(marker), `The shared claim file was not refused (HTTP ${claimFile.status})`);
      const theirs = await download(otherReport, 'html');
      h.assert(theirs.status === 403 && !theirs.body.includes(marker), `The other physician's report was not refused (HTTP ${theirs.status})`);
    });
  }, () => saveScopedProvider(true), () => fixturePage.close());
}

if (require.main === module) runWorkflow(NAME, workflow, { openMaster: false, preflight });
module.exports = { workflow, preflight };
