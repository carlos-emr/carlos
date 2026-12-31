#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * BC Teleplan Send uploads a batch to MSP at most once, against a fake Teleplan broker on this runner
 * (issue #7011). No check pressed Send before: it would have uploaded claims to MSP.
 * User path: the Teleplan submission page (Administration ▸ Billing ▸ the Teleplan file item, opened here
 * by its route) ▸ the Activity List's Send for the run's batch, in two windows of one login. The run's claim
 * file is a group's: two batches name it, as a BC group export writes them, and sending either uploads the file.
 * The batches are dated last year and the page is opened at that year's list (Show Archive), so every page a Send
 * returns must show that year's list again, the batch and its warning or Send again on it (CodeRabbit on #7019).
 * Asserted, step by step, with the broker counting every login and upload:
 *  - a refused login sends nothing and shows the broker's reason; the batch keeps a plain Send;
 *  - an upload whose reply never comes (the broker drops the connection after reading it) leaves both batches
 *    unsent, says to check with MSP, and the page shows that warning beside each batch with Send again; the
 *    upload is kept in the database, ended (one property row per batch, teleplan.unconfirmedSend.<batch id>,
 *    holding number@started@ended, the number Send again posts), so the warning outlives a restart of CARLOS
 *    (CodeRabbit on #7019);
 *  - the second window, opened before that upload, presses the other batch's plain Send: nothing is uploaded
 *    and nothing logs in, and the page says an earlier upload could not be confirmed (CodeRabbit on #7019: that
 *    window never saw the warning, and the other batch's Send uploads the same file);
 *  - Send again asks first, and a dismissed question posts nothing;
 *  - while one window's Send again is uploading (the broker holds the reply), that upload is already
 *    recorded in the database for both batches, not ended; a page opened meanwhile shows the upload as under
 *    way beside both batches, with no warning, Send or Send again (its outcome is not unknown yet); the other
 *    window's Send again of the other batch is refused at once without logging in, and the page it returns shows
 *    the same (CodeRabbit on #7019: Send again is offered only once an upload has ended); the first then marks
 *    both batches sent;
 *  - the page then shows both batches Sent, with no warning and no upload record left.
 * With TELEPLAN_SLOW_SEND_CHECK=1 the unconfirmed upload is the slowest Send can be, not a dropped connection
 * (CodeRabbit on #7019): the login is answered only after LOGIN_SLOW_MS, and the upload never is, so the server
 * cancels it at its two-minute deadline (TeleplanAPI.SEND_EXCHANGE_DEADLINE). The broker keeps each request alive
 * meanwhile with an interim 102 reply every KEEP_ALIVE_MS, as a reply that trickles in would, so the server's
 * 30-second wait between bytes does not end it first. The Send's page must still reach the browser, through the
 * packaged nginx (proxy_read_timeout 300 s) when the check runs on an install, as the unknown-outcome page, not a
 * gateway timeout. The step then takes about four minutes; without the variable it takes seconds.
 * Needs TELEPLAN_FAKE_BROKER_PORT: the broker listens on 127.0.0.1 at that port, and the server's
 * TELEPLAN_URL must be http://127.0.0.1:<port>/TeleplanBroker (SKIP without the variable; FAIL when the
 * server does not call the broker). SKIP when a Teleplan account is configured (property teleplan_username):
 * this check never sends with a real account. Its first Send uses a fake account and a login the broker
 * refuses, so a server pointed at the real Teleplan uploads nothing before the check fails.
 * Needs HOME_DIR, the server's Teleplan output directory, writable by this runner (SKIP without it).
 * Fixtures: one billing physician (bc.createBillingPhysician) at the login's sites, two unsent batches naming it
 * and one synthetic claim file in HOME_DIR, and the fake Teleplan account. Cleanup deletes the physician's site
 * memberships, the batches, their file, the Teleplan
 * response log rows the run wrote, the account's two property rows, the batches' upload records, and (when
 * DOCUMENT_DIR is set) the response files the run's Sends left there. The broker names every reply with a marker
 * unique to the run (Filename=), so the server renames each response file it writes to teleplan<marker><number>
 * and logs both: cleanup deletes only the log rows and files that carry the marker, and the temporary name
 * (teleplan.msp<number>) a failed rename would leave, read from the run's own log rows. Each part runs whatever
 * happened to the others, and each is asserted gone. A step that fails while the broker holds an
 * upload's reply lets that Send finish before cleanup, and keeps the fixtures if its answer never comes. The
 * broker is closed when the checks end, whether or not the fixtures are kept. The claim file is created only when
 * no file has its name, and only a file this run created is deleted.
 * BC installs only.
 * EXCLUSIVE: the Teleplan account and the response log are clinic-wide.
 */
const crypto = require('node:crypto');
const fs = require('node:fs');
const uncertainWrites = require('./lib/uncertain-server-writes');
const http = require('node:http');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const bc = require('./lib/bc-billing-fixture');
const { runWorkflow } = require('./lib/workflow-session');

const TIMEOUT = 60000;
/** With TELEPLAN_SLOW_SEND_CHECK=1, the unconfirmed upload reaches the server's deadline instead of being dropped. */
const SLOW_SEND = process.env.TELEPLAN_SLOW_SEND_CHECK === '1';
/** The server cancels each Teleplan request of a Send after this long (TeleplanAPI.SEND_EXCHANGE_DEADLINE). */
const SEND_EXCHANGE_DEADLINE_MS = 120000;
/** A slow login is answered after this long: inside its own deadline, so the upload still goes. */
const LOGIN_SLOW_MS = 110000;
/** An interim reply this often keeps a slow request inside the server's 30-second wait between bytes. */
const KEEP_ALIVE_MS = 15000;
/**
 * How long the slow Send's page may take to arrive. Longer than the packaged nginx waits (300 s), so a gateway timeout
 * is seen and reported as one rather than as this check giving up first.
 */
const SLOW_SEND_TIMEOUT = 330000;
const GEN_ROUTE = 'billing/CA/BC/GenerateTeleplanFile';
const SEND_ROUTE = '/billing/CA/BC/ManageTeleplanSendFile';
const ACCOUNT = ['teleplan_username', 'teleplan_password'];
// TeleplanResponse writes a reply to teleplan.msp followed by Math.random(), then renames it to teleplan, the reply's
// Filename and the same number. What follows the marker in a renamed file's name: that number, never a path.
const RESPONSE_NUMBER = /^\d\.\d+(E-\d+)?$/;

const MESSAGE = {
  login: 'Synthetic logon refused',
  unknown: 'CARLOS could not confirm that Teleplan received this batch',
  earlier: 'CARLOS could not confirm an earlier upload of this batch, so this Send sent nothing.',
  busy: 'Another Send of this batch, or of a batch sharing its claim file, is still under way, so this one sent nothing.',
};
/** Beside a batch whose upload may still be on its way, in place of any Send. */
const UNDER_WAY = 'Being sent to Teleplan now.';
// Statuses a gateway in front of CARLOS (the packaged nginx) answers with while CARLOS may still be working on the
// request. Any other answer comes from CARLOS and shows the request has finished there.
const GATEWAY_STATUSES = new Set([502, 503, 504]);
const settledBy = response => !GATEWAY_STATUSES.has(response.status());

/** The step labels; one place, so the script and the manifest agree. */
const STEP = {
  open: 'two windows open the Teleplan submission page, and each offers Send for the run\'s batch',
  login: 'a refused login shows the broker reason, uploads nothing and keeps a plain Send',
  unknown: 'an upload with no reply leaves both batches of the claim file unsent, says to check with MSP, keeps the ended upload in the database and shows the warning with Send again beside each',
  stale: 'the other batch\'s Send from the window opened before that upload uploads nothing and says an earlier upload is unconfirmed',
  dismissed: 'Send again asks first, and a dismissed question posts nothing',
  busy: 'while one window\'s Send again uploads, already recorded and shown as under way with no Send, the other batch\'s Send again is refused at once and shows the same; the first marks both batches sent',
  sent: 'the page then shows both batches Sent, with no warning and no upload record left',
};

function homeDir() {
  return process.env.HOME_DIR ? path.resolve(process.env.HOME_DIR) : '';
}

function brokerPort() {
  const port = Number(process.env.TELEPLAN_FAKE_BROKER_PORT || '');
  return Number.isInteger(port) && port > 0 && port < 65536 ? port : 0;
}

/**
 * A fake TeleplanBroker on 127.0.0.1. It answers the logon (ExternalAction=AsignOn) and the claim upload
 * (ExternalAction=AputRemit) in the line format TeleplanResponse reads, and counts both. It never keeps what
 * it is sent. `mode.login` is 'accept', 'refuse' or 'slow' (accept after LOGIN_SLOW_MS); `mode.upload` is
 * 'accept', 'drop' (read the upload, then close the connection without a reply), 'hold' (answer only when
 * released) or 'stall' (never answer; the server must give up). A slow or stalled request is sent an interim
 * 102 Processing every KEEP_ALIVE_MS until it is answered or the server closes it; `slow` records, for each, how
 * long after it was read it was answered or closed, and whether it was answered.
 */
function startBroker(port) {
  // fileMarker: named as each reply's Filename, so the response file the server writes for it, and its log row, are
  // known to be this run's (the server reads a reply's Filename only on the remittance and eligibility pages).
  const broker = { logins: 0, uploads: 0, other: 0, mode: { login: 'accept', upload: 'accept' }, held: [], slow: [],
    fileMarker: `sendoncecheck${crypto.randomBytes(8).toString('hex')}` };
  const reply = (res, result, msgs) => {
    res.writeHead(200, { 'Content-Type': 'text/plain' });
    res.end(`#TID=1;Result=${result};Filename=${broker.fileMarker};Msgs=${msgs};\n`);
  };
  // Keeps `res` waiting with interim replies, then calls `answer` after `answerAfter` ms (never when Infinity).
  // Stops when the server closes the connection, and records what happened to the request.
  const keepWaiting = (kind, res, answerAfter, answer) => {
    const started = Date.now();
    const entry = { kind, answered: false, after: null };
    broker.slow.push(entry);
    const timer = setInterval(() => {
      if (Date.now() - started + KEEP_ALIVE_MS > answerAfter) {
        clearInterval(timer);
        setTimeout(() => {
          if (res.destroyed || res.writableEnded) return;
          entry.answered = true;
          entry.after = Date.now() - started;
          answer();
        }, Math.max(0, answerAfter - (Date.now() - started)));
        return;
      }
      if (!res.destroyed) res.writeProcessing();
    }, KEEP_ALIVE_MS);
    res.on('close', () => {
      clearInterval(timer);
      if (!entry.answered && entry.after === null) entry.after = Date.now() - started;
    });
  };
  broker.server = http.createServer((req, res) => {
    const chunks = [];
    req.on('data', chunk => chunks.push(chunk));
    req.on('end', () => {
      const body = Buffer.concat(chunks).toString('latin1');
      if (/(^|&)ExternalAction=AsignOn(&|$)/.test(body)) {
        broker.logins++;
        if (broker.mode.login === 'refuse') reply(res, 'FAILURE', MESSAGE.login);
        else if (broker.mode.login === 'slow') {
          keepWaiting('login', res, LOGIN_SLOW_MS, () => reply(res, 'SUCCESS', 'Synthetic slow logon'));
        } else reply(res, 'SUCCESS', 'Synthetic logon');
      } else if (body.includes('AputRemit') && body.includes('name="submitFile"')) {
        broker.uploads++;
        if (broker.mode.upload === 'drop') req.socket.destroy();
        else if (broker.mode.upload === 'hold') broker.held.push(() => reply(res, 'SUCCESS', 'Synthetic upload accepted'));
        else if (broker.mode.upload === 'stall') keepWaiting('upload', res, Infinity, () => {});
        else reply(res, 'SUCCESS', 'Synthetic upload accepted');
      } else {
        broker.other++;
        reply(res, 'FAILURE', 'Unexpected request');
      }
    });
  });
  return new Promise((resolve, reject) => {
    broker.server.once('error', reject);
    broker.server.listen(port, '127.0.0.1', () => resolve(broker));
  });
}

async function preflight({ sql }) {
  bc.requireBcBillingSchema(sql);
  if (!brokerPort()) {
    throw new h.SkipCheck('TELEPLAN_FAKE_BROKER_PORT is required, with the server\'s TELEPLAN_URL at '
      + 'http://127.0.0.1:<port>/TeleplanBroker');
  }
  const dir = homeDir();
  if (!dir || !fs.existsSync(dir) || !fs.statSync(dir).isDirectory()) {
    throw new h.SkipCheck('HOME_DIR (the server\'s Teleplan output directory, reachable from this runner) is required');
  }
  const account = sql.value(`SELECT COUNT(*) FROM property WHERE name IN (${ACCOUNT.map(h.sqlString).join(',')})`);
  if (account !== '0') {
    throw new h.SkipCheck('A Teleplan account is configured; this check never sends with a real account');
  }
}

/**
 * Runs the checks and closes the fake broker when they end, whatever happened. Not in a cleanup callback: the
 * harness skips those when it keeps the fixtures for reconciliation, and a broker left listening would keep this
 * check running after it has reported.
 */
async function workflow(s) {
  let closeBroker = async () => {};
  try {
    await sendOnceChecks(s, close => { closeBroker = close; });
  } finally {
    await closeBroker();
  }
}

async function sendOnceChecks(s, onBrokerStarted) {
  const { sql } = s;
  const q = h.sqlString;
  const base = `${s.config.baseUrl.href.replace(/\/$/, '')}/`;
  const dir = homeDir();
  const documentDir = process.env.DOCUMENT_DIR ? path.resolve(process.env.DOCUMENT_DIR) : '';
  const physician = bc.createBillingPhysician(s);
  // A clinic's billing physician works at the clinic's sites. A login restricted to its own sites (the packaged
  // admin holds _site_access_privacy) may send only the claims of physicians at those sites, so without this
  // the page rightly offers no Send for the batch. Cleanup runs first in reverse order, before the physician goes.
  const sites = sql.rows(`SELECT site_id FROM providersite WHERE provider_no=${q(s.provider)} ORDER BY site_id`)
    .map(([site]) => site);
  h.assert(sites.every(site => /^\d+$/.test(site)), 'The login\'s site list is malformed');
  s.cleanup(() => {
    sql.execute(`DELETE FROM providersite WHERE provider_no=${q(physician.providerNo)}`);
    h.assert(sql.value(`SELECT COUNT(*) FROM providersite WHERE provider_no=${q(physician.providerNo)}`) === '0',
      'The owned billing physician\'s site memberships were not removed');
  });
  if (sites.length) {
    sql.execute(`INSERT INTO providersite (provider_no, site_id) VALUES ${sites.map(site => `(${q(physician.providerNo)},${site})`).join(',')}`);
  }

  const broker = await startBroker(brokerPort());
  onBrokerStarted(() => new Promise(resolve => {
    for (const release of broker.held.splice(0)) release();
    broker.server.close(() => resolve());
    broker.server.closeAllConnections();
  }));

  // The fake account: the first login posts these to the broker on 127.0.0.1 only.
  const before = {
    property: sql.value('SELECT IFNULL(MAX(id),0) FROM property'),
    responses: sql.value('SELECT IFNULL(MAX(id),0) FROM teleplan_response_log'),
  };
  // The response log rows of this run's broker replies: written after it started, naming its marker.
  const runResponses = () => `id > ${before.responses} AND filename = ${q(broker.fileMarker)}`;
  let batch;
  const recordNames = () => batch.ids.map(id => q(`teleplan.unconfirmedSend.${id}`)).join(',');
  /**
   * The batches' upload records (TeleplanUnconfirmedSendDao), oldest first: one property row per batch for each
   * upload, number@started while it may be on its way and number@started@ended once it has ended.
   */
  const records = () => sql.rows(`SELECT name, value FROM property WHERE name IN (${recordNames()}) ORDER BY id`)
    .map(([name, value]) => ({ batch: name.slice('teleplan.unconfirmedSend.'.length), value }));
  // Each part of the cleanup runs whatever happened to the others, so a batch insert that failed (no batch ids) or a
  // failed statement never leaves the claim file or the fake account behind; the account's presence would make the
  // next run SKIP. The first failure is reported once every part has run.
  s.cleanup(() => {
    const failures = [];
    const part = run => {
      try {
        run();
      } catch (error) {
        failures.push(error);
      }
    };
    if (batch && batch.ids.length) {
      part(() => {
        sql.execute(`DELETE FROM property WHERE name IN (${recordNames()})`);
        h.assert(records().length === 0, 'The batches\' upload records were not removed');
        sql.execute(`DELETE FROM billactivity WHERE id IN (${batch.ids.join(',')}) AND ohipfilename=${q(batch.msp)}`);
        h.assert(sql.value(`SELECT COUNT(*) FROM billactivity WHERE id IN (${batch.ids.join(',')})`) === '0',
          'The run\'s batches were not removed');
      });
    }
    if (batch && batch.fileOwned) {
      part(() => {
        const file = path.join(dir, batch.msp);
        if (fs.existsSync(file)) fs.unlinkSync(file);
        h.assert(!fs.existsSync(file), 'The run\'s claim file was not removed');
      });
    }
    part(() => {
      const written = Number(sql.value(`SELECT COUNT(*) FROM teleplan_response_log WHERE ${runResponses()}`));
      h.assert(written <= broker.logins + broker.uploads,
        `${written} Teleplan response log rows were written for ${broker.logins + broker.uploads} broker exchanges`);
    });
    // Only files that carry this run's marker, and the temporary name each of the run's log rows shares a number
    // with (left by a rename that failed). Any other file there, whoever wrote it and whenever, is left alone.
    part(() => {
      if (!documentDir || !fs.existsSync(documentDir)) return;
      const renamed = `teleplan${broker.fileMarker}`;
      const numbers = sql.rows(`SELECT real_filename FROM teleplan_response_log WHERE ${runResponses()}`)
        .map(([name]) => name || '').filter(name => name.startsWith(renamed)).map(name => name.slice(renamed.length));
      const owned = () => [
        ...fs.readdirSync(documentDir).filter(name => name.startsWith(renamed)),
        ...numbers.filter(number => RESPONSE_NUMBER.test(number)).map(number => `teleplan.msp${number}`)
          .filter(name => fs.existsSync(path.join(documentDir, name))),
      ];
      for (const name of owned()) fs.unlinkSync(path.join(documentDir, name));
      h.assert(owned().length === 0, 'The Teleplan response files the run wrote were not removed');
    });
    part(() => {
      sql.execute(`DELETE FROM teleplan_response_log WHERE ${runResponses()}`);
      h.assert(sql.value(`SELECT COUNT(*) FROM teleplan_response_log WHERE ${runResponses()}`) === '0',
        'The Teleplan response log rows were not removed');
    });
    part(() => {
      sql.execute(`DELETE FROM property WHERE id > ${before.property} AND name IN (${ACCOUNT.map(q).join(',')})`);
      h.assert(sql.value(`SELECT COUNT(*) FROM property WHERE name IN (${ACCOUNT.map(q).join(',')})`) === '0',
        'The fake Teleplan account was not removed');
    });
    if (failures.length) throw failures[0];
  });
  sql.execute(ACCOUNT.map((name, i) => `INSERT INTO property (name, value) VALUES (${q(name)}, ${q(i ? 'fake-teleplan-password' : 'FAKE-TELEPLAN')})`).join(';'));

  // Two unsent batches for the owned physician naming one synthetic claim file, as a group export writes one
  // batch per provider for the file it shares; the name is the generator's pattern (H, month code,
  // yyMMdd_HHmmss, batch number) and in no other batch. Each batch has its own report name.
  const stamp = String(Date.now()).slice(-6);
  const msp = `HZ991231_${stamp}_997`;
  h.assert(sql.value(`SELECT COUNT(*) FROM billactivity WHERE ohipfilename=${q(msp)}`) === '0', `A batch already names ${msp}`);
  const content = `VS1SYNTHETIC CLAIM FILE ${stamp}\n`;
  batch = { ids: [], msp, fileOwned: false };
  // Created only when no file has the name, and removed in cleanup only once this run has created it: a file left
  // by a run that stopped before it inserted its batches is neither overwritten nor deleted.
  let claimFile;
  try {
    claimFile = fs.openSync(path.join(dir, msp), 'wx');
  } catch (error) {
    throw new Error(`Could not create the claim file ${msp} without replacing a file: ${error.code || error.message}`,
      { cause: error });
  }
  batch.fileOwned = true;
  try {
    fs.writeSync(claimFile, content, null, 'latin1');
  } finally {
    fs.closeSync(claimFile);
  }
  const reports = [`${msp}.html`, `${msp}B.html`];
  for (const report of reports) {
    batch.ids.push(sql.value(`INSERT INTO billactivity (monthCode, batchcount, htmlfilename, ohipfilename,
        providerohipno, groupno, creator, htmlcontext, ohipcontext, claimrecord, updatedatetime, status, total,
        teleplan_msp_practitioners, teleplan_html_practitioners)
      VALUES ('Z', 997, ${q(report)}, ${q(msp)}, ${q(physician.ohipNo)}, '', ${q(s.provider)}, '',
        ${q(content)}, '1', MAKEDATE(YEAR(NOW()) - 1, 182), 'A', '23.00', ${q(physician.ohipNo)}, ${q(physician.ohipNo)});
      SELECT LAST_INSERT_ID()`));
  }
  const [id, otherId] = batch.ids;
  // Last year, as the database dates the batches; the page is opened at that year's Activity List.
  const archiveYear = sql.value('SELECT YEAR(NOW()) - 1');
  const statusOf = batchId => sql.value(`SELECT CONCAT(status, '|', IF(sentdate IS NULL, '-', 'dated'))
    FROM billactivity WHERE id=${batchId}`);
  /** Both batches' status, which always agree: the clicked batch's, or 'differ' with both. */
  const status = () => {
    const both = [statusOf(id), statusOf(otherId)];
    return both[0] === both[1] ? both[0] : `differ ${JSON.stringify(both)}`;
  };

  const openPage = async page => {
    const url = new URL(GEN_ROUTE, base);
    url.searchParams.set('year', archiveYear);
    const response = await page.goto(url.toString(), { waitUntil: 'domcontentloaded', timeout: TIMEOUT });
    h.assert(response && response.status() === 200, `The Teleplan submission page answered HTTP ${response && response.status()}`);
    await h.assertNotErrorPage(page, 'The Teleplan submission page');
    await expectArchiveYear(page, 'The Teleplan submission page');
  };
  /** The page shows last year's Activity List, the one the run's batches are on. */
  const expectArchiveYear = async (page, label) => {
    const heading = (await page.locator('h4').filter({ hasText: 'Teleplan Report' }).first().innerText()).trim();
    h.assert(heading.endsWith(`- ${archiveYear}`), `${label} shows ${JSON.stringify(heading)}, not the ${archiveYear} list`);
  };
  /** The clicked batch's row, or with `other` the other batch's; each is found by its own report's name. */
  const row = (page, other) => page.locator('tbody tr').filter({ hasText: reports[other ? 1 : 0] });
  const sendLink = (page, other) => row(page, other).locator('button').filter({ hasText: /^\s*Send\s*$/ });
  const sendAgainLink = (page, other) => row(page, other).locator('button.teleplan-send-again');
  const warning = (page, other) => row(page, other).locator('.teleplan-unconfirmed');
  const underWay = (page, other) => row(page, other).locator('.teleplan-in-progress');
  /** The upload number a row's Send again posts. */
  const sendAgainNumber = async (page, other) => {
    const onclick = await sendAgainLink(page, other).getAttribute('onclick');
    const match = /sendTeleplanFile\('\d+', this, '(\d+)'\)/.exec(onclick || '');
    h.assert(match, `Send again does not post an upload number: ${JSON.stringify(onclick)}`);
    return match[1];
  };
  /**
   * Resolves when `page` has a new document. The POST's response arrives before the page it returns replaces the
   * one that sent it, and waitForLoadState answers at once for the old page, which is already loaded; reading the
   * body then reads the page from before the Send (seen on the installed server, behind its proxy).
   */
  const nextDocument = (page, timeout = TIMEOUT) => {
    const navigated = page.waitForEvent('framenavigated',
      { predicate: frame => frame === page.mainFrame(), timeout });
    navigated.catch(() => {});
    return navigated;
  };
  /**
   * Press a Send link and wait for the page the POST returns. A slow Send waits up to `timeout`, and its click does
   * not wait for the navigation it starts, which ends only when the page comes.
   */
  const send = async (page, link, label, timeout = TIMEOUT) => {
    const slow = timeout > TIMEOUT;
    const navigated = nextDocument(page, timeout);
    const [response] = await Promise.all([
      page.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith(SEND_ROUTE),
        { timeout }),
      link.click(slow ? { noWaitAfter: true } : {}),
    ]);
    h.assert(!GATEWAY_STATUSES.has(response.status()),
      `${label} answered HTTP ${response.status()}: the proxy in front of CARLOS stopped waiting for the Send's page`);
    h.assert(response.status() === 200, `${label} answered HTTP ${response.status()}`);
    await navigated;
    await page.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(page, label);
    // The Send was pressed on last year's list: the page it returns shows that list again.
    await expectArchiveYear(page, label);
    return (await page.locator('body').innerText());
  };
  const counts = () => `${broker.logins} login(s), ${broker.uploads} upload(s)`;

  const first = await s.context.newPage();
  const second = await s.context.newPage();
  s.cleanup(async () => {
    for (const page of [first, second]) if (!page.isClosed()) await page.close().catch(() => {});
  });

  await s.step(STEP.open, async () => {
    await openPage(first);
    await openPage(second);
    for (const page of [first, second]) {
      for (const other of [false, true]) {
        h.assert(await row(page, other).count() === 1, 'The Activity List does not list each of the run\'s batches once');
        h.assert(await sendLink(page, other).count() === 1, 'A batch of the run\'s claim file is not offered Send');
        h.assert(await warning(page, other).count() === 0 && await underWay(page, other).count() === 0,
          'A batch of the run\'s claim file shows an upload warning before any Send');
      }
    }
  });

  await s.step(STEP.login, async () => {
    broker.mode.login = 'refuse';
    const text = await send(first, sendLink(first), 'Send with a refused login');
    h.assert(broker.logins === 1, `The server did not log in to the fake broker (${counts()}): its TELEPLAN_URL must be `
      + `http://127.0.0.1:${brokerPort()}/TeleplanBroker`);
    h.assert(broker.uploads === 0, `A Send whose login was refused uploaded (${counts()})`);
    h.assert(text.includes(MESSAGE.login), 'The page does not show the login refusal returned by the broker');
    h.assert(status() === 'A|-', `The batch is ${status()} after a refused login, not unsent`);
    h.assert(await sendLink(first).count() === 1 && await warning(first).count() === 0,
      'After a refused login the batch is not offered a plain Send');
  });

  await s.step(STEP.unknown, async () => {
    broker.mode.login = SLOW_SEND ? 'slow' : 'accept';
    broker.mode.upload = SLOW_SEND ? 'stall' : 'drop';
    const started = Date.now();
    let text;
    try {
      text = await send(first, sendLink(first), SLOW_SEND ? 'Send with a slow login and an upload that reaches its deadline'
        : 'Send with no reply to the upload', SLOW_SEND ? SLOW_SEND_TIMEOUT : TIMEOUT);
    } catch (error) {
      // The server may still be writing the batches' upload records when the browser stops waiting (a gateway's
      // answer, or this check's own timeout). Cleanup would delete what it writes, so the fixtures are kept.
      if (SLOW_SEND) uncertainWrites.retainFixtures(s.context);
      throw error;
    }
    h.assert(broker.logins === 2 && broker.uploads === 1, `Expected one more login and one upload; got ${counts()}`);
    if (SLOW_SEND) {
      // The slow path was the one taken: the login answered late, and the server held the upload until its deadline
      // and then gave up on it, rather than ending it early.
      const [login, upload] = broker.slow;
      h.assert(broker.slow.length === 2 && login.kind === 'login' && login.answered && upload.kind === 'upload'
          && !upload.answered, `The slow login and stalled upload did not both happen: ${JSON.stringify(broker.slow)}`);
      h.assert(upload.after >= SEND_EXCHANGE_DEADLINE_MS - 5000 && upload.after <= SEND_EXCHANGE_DEADLINE_MS + 15000,
        `The server closed the stalled upload after ${upload.after} ms, not at its two-minute deadline`);
      const took = Date.now() - started;
      h.assert(took >= LOGIN_SLOW_MS + SEND_EXCHANGE_DEADLINE_MS - 5000,
        `The slow Send's page came after ${took} ms, too soon for its login and upload to have run their course`);
    }
    h.assert(text.includes(MESSAGE.unknown), 'The page does not say the upload could not be confirmed');
    h.assert(status() === 'A|-', `The batches are ${status()} after an unconfirmed upload, not unsent`);
    for (const other of [false, true]) {
      h.assert(await warning(first, other).count() === 1 && await underWay(first, other).count() === 0,
        'A batch of the claim file does not show the unconfirmed-upload warning');
      h.assert(await sendAgainLink(first, other).count() === 1 && await sendLink(first, other).count() === 0,
        'A batch of the claim file does not offer Send again (and only Send again)');
    }
    // Kept in the database, not in the server's memory, so a restart of CARLOS keeps the warning: one ended
    // record per batch of the file, under the one number both rows' Send again posts.
    const kept = records();
    h.assert(kept.length === 2 && kept.every(record => /^\d+@\d+@\d+$/.test(record.value))
        && kept.map(record => record.batch).sort().join() === [...batch.ids].sort().join(),
      `Expected one ended upload record for each batch; got ${JSON.stringify(kept)}`);
    const number = kept[0].value.split('@')[0];
    h.assert(kept[1].value.split('@')[0] === number && number === await sendAgainNumber(first)
        && number === await sendAgainNumber(first, true),
      'Send again does not post the number of the upload kept in the database, beside both batches');
  });

  await s.step(STEP.stale, async () => {
    // A slow login (TELEPLAN_SLOW_SEND_CHECK) is for the unconfirmed upload only.
    broker.mode.login = 'accept';
    broker.mode.upload = 'accept';
    // The other batch's Send uploads the same claim file, so it is refused like the clicked batch's would be.
    h.assert(await sendLink(second, true).count() === 1,
      'The window opened before the upload no longer offers the other batch\'s plain Send');
    const text = await send(second, sendLink(second, true), 'The other batch\'s Send from the earlier window');
    h.assert(broker.logins === 2 && broker.uploads === 1, `The earlier window's Send reached Teleplan (${counts()})`);
    h.assert(text.includes(MESSAGE.earlier), 'The page does not say an earlier upload could not be confirmed');
    h.assert(status() === 'A|-', `The batches are ${status()} after a refused Send, not unsent`);
    for (const other of [false, true]) {
      h.assert(await warning(second, other).count() === 1 && await sendAgainLink(second, other).count() === 1,
        'The refused window does not now show the warning with Send again beside each batch');
    }
  });

  await s.step(STEP.dismissed, async () => {
    let posted = 0;
    const onRequest = request => {
      if (request.method() === 'POST' && new URL(request.url()).pathname.endsWith(SEND_ROUTE)) posted++;
    };
    second.on('request', onRequest);
    const dialogs = await h.withExpectedDialogs(second, async () => {
      await sendAgainLink(second).click();
      await second.waitForTimeout(1000);
    }, { accept: false });
    second.off('request', onRequest);
    h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm' && /MSP/.test(dialogs[0].text),
      `Send again did not ask once about MSP first: ${JSON.stringify(dialogs)}`);
    h.assert(posted === 0 && broker.logins === 2 && broker.uploads === 1, `A dismissed Send again posted (${counts()})`);
    h.assert(await sendAgainLink(second).count() === 1, 'Send again is not offered again after the question was dismissed');
  });

  await s.step(STEP.busy, async () => {
    broker.mode.upload = 'hold';
    // The second window's Send again uploads and waits for the broker's reply.
    const held = second.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith(SEND_ROUTE),
      { timeout: TIMEOUT });
    held.catch(() => {});
    const heldNavigated = nextDocument(second);
    let pressed = false;
    let answered = false;
    try {
      await h.withExpectedDialogs(second, async () => {
        // The broker holds this upload's reply until the step releases it, so the click must not wait for the
        // navigation it starts.
        pressed = true;
        await sendAgainLink(second).click({ noWaitAfter: true });
        const deadline = Date.now() + 30000;
        while (broker.held.length === 0 && Date.now() < deadline) await second.waitForTimeout(200);
      });
      h.assert(broker.held.length === 1 && broker.logins === 3 && broker.uploads === 2,
        `The Send again did not reach its upload (${counts()})`);
      // The committed claim guards the file without holding either batch lock during Teleplan I/O (#7129).
      const locked = sql.rows(`START TRANSACTION;
        SELECT id FROM billactivity WHERE id IN (${q(id)}, ${q(otherId)}) FOR UPDATE NOWAIT;
        ROLLBACK`);
      h.assert(locked.length === 2, 'Both batch rows must be lockable while waiting for Teleplan');
      // Recorded and committed before it was sent, for each batch, beside the ended ones it reconciles; not ended.
      const during = records();
      h.assert(during.length === 4 && during.slice(0, 2).every(record => /^\d+@\d+@\d+$/.test(record.value))
          && during.slice(2).every(record => /^\d+@\d+$/.test(record.value))
          && during[2].value.split('@')[0] === during[3].value.split('@')[0]
          && during[2].value.split('@')[0] !== during[0].value.split('@')[0],
      `The upload on its way is not recorded in the database for each batch: ${JSON.stringify(during)}`);

      // A page opened meanwhile shows the upload under way beside both batches: its outcome is not unknown yet, so
      // no warning to check with MSP, and no Send or Send again (before, the record on its way read as an unconfirmed
      // upload and offered Send again).
      const third = await s.context.newPage();
      try {
        await openPage(third);
        for (const other of [false, true]) {
          h.assert(await underWay(third, other).count() === 1
              && (await underWay(third, other).innerText()).includes(UNDER_WAY),
            'A page opened during the upload does not show it under way beside each batch of the claim file');
          h.assert(await warning(third, other).count() === 0 && await sendAgainLink(third, other).count() === 0
              && await sendLink(third, other).count() === 0,
            'A page opened during the upload shows the unconfirmed-upload warning, Send or Send again');
        }
      } finally {
        await third.close().catch(() => {});
      }
      h.assert(broker.logins === 3 && broker.uploads === 2, `Opening the page reached Teleplan (${counts()})`);

      // The first window's Send again of the other batch, meanwhile, is refused at once and does not log in; the
      // page it returns shows the upload under way beside both batches and offers no Send at all.
      let text;
      const dialogs = await h.withExpectedDialogs(first, async () => {
        text = await send(first, sendAgainLink(first, true), 'The other batch\'s Send again while the file uploads');
      });
      h.assert(dialogs.length === 1, 'Send again did not ask first');
      h.assert(broker.logins === 3 && broker.uploads === 2, `A Send refused for a busy batch reached Teleplan (${counts()})`);
      h.assert(text.includes(MESSAGE.busy), 'The page does not say another Send of the batch is under way');
      for (const other of [false, true]) {
        h.assert(await underWay(first, other).count() === 1 && (await underWay(first, other).innerText()).includes(UNDER_WAY),
          'A batch whose upload is on its way is not shown as under way');
        h.assert(await sendLink(first, other).count() === 0 && await sendAgainLink(first, other).count() === 0
            && await warning(first, other).count() === 0,
          'A batch whose upload is on its way still offers Send or Send again');
      }

      broker.held.shift()();
      const response = await held;
      // Only an answer from CARLOS shows the Send has finished; a gateway's (nginx's 502 to 504) does not.
      answered = settledBy(response);
      h.assert(response.status() === 200, `The held Send again answered HTTP ${response.status()}`);
      await heldNavigated;
      await second.waitForLoadState('domcontentloaded');
      await h.assertNotErrorPage(second, 'The held Send again');
      h.assert(status() === 'S|dated', `The batches are ${status()} after Teleplan accepted the file, not sent with a date`);
      const body = await second.locator('body').innerText();
      for (const message of [...Object.values(MESSAGE), UNDER_WAY]) {
        h.assert(!body.includes(message), `The accepted Send's page still says: ${message}`);
      }
    } finally {
      if (pressed && !answered) {
        // Let the server settle the upload before deleting the fixtures. If the answer never comes,
        // nothing confirms the server stopped, so the fixtures are kept for reconciliation.
        for (const release of broker.held.splice(0)) release();
        if (!(await held.then(settledBy, () => false))) uncertainWrites.retainFixtures(s.context);
      }
    }
  });

  await s.step(STEP.sent, async () => {
    await openPage(first);
    for (const other of [false, true]) {
      const cell = (await row(first, other).locator('td').nth(4).innerText()).trim();
      h.assert(cell === 'Sent', `A batch's Teleplan cell reads ${JSON.stringify(cell)}, not Sent`);
      h.assert(await warning(first, other).count() === 0 && await sendAgainLink(first, other).count() === 0
          && await underWay(first, other).count() === 0,
        'A sent batch still shows an upload warning or Send again');
    }
    h.assert(records().length === 0, `The sent batches still have upload records: ${JSON.stringify(records())}`);
    h.assert(broker.logins === 3 && broker.uploads === 2 && broker.other === 0,
      `The run made ${counts()} and ${broker.other} other request(s); expected 3 logins and 2 uploads`);
  });
}

if (require.main === module) runWorkflow('billing-bc-teleplan-send-once', workflow, { openMaster: false, preflight });
module.exports = { workflow, preflight, STEP, startBroker };
