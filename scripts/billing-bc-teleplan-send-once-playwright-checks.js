#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
/*
 * BC Teleplan Send uploads a batch to MSP at most once, against a fake Teleplan broker on this runner
 * (issue #7011). No check pressed Send before: it would have uploaded claims to MSP.
 * User path: the Teleplan submission page (Administration ▸ Billing ▸ the Teleplan file item, opened here
 * by its route) ▸ the Activity List's Send for the run's batch, in two windows of one login.
 * Asserted, step by step, with the broker counting every login and upload:
 *  - a refused login sends nothing and says so; the batch keeps a plain Send;
 *  - an upload whose reply never comes (the broker drops the connection after reading it) leaves the batch
 *    unsent, says to check with MSP, and the page shows that warning beside the batch with Send again; the
 *    upload is kept in the database (one property row, teleplan.unconfirmedSend.<batch id>, holding the number
 *    Send again posts), so the warning outlives a restart of CARLOS (CodeRabbit on #7019);
 *  - the second window, opened before that upload, presses its plain Send: nothing is uploaded and nothing
 *    logs in, and the page says an earlier upload could not be confirmed (CodeRabbit on #7019: that window
 *    never saw the first one's warning);
 *  - Send again asks first, and a dismissed question posts nothing;
 *  - while one window's Send again is uploading (the broker holds the reply), that upload is already
 *    recorded in the database, a page opened meanwhile shows the batch as being sent (no warning, no Send
 *    or Send again: the upload's outcome is not unknown yet), the other's Send again is refused at once
 *    without logging in, and the first then marks the batch sent;
 *  - the page then shows the batch Sent, with no warning and no upload record left.
 * Needs TELEPLAN_FAKE_BROKER_PORT: the broker listens on 127.0.0.1 at that port, and the server's
 * TELEPLAN_URL must be http://127.0.0.1:<port>/TeleplanBroker (SKIP without the variable; FAIL when the
 * server does not call the broker). SKIP when a Teleplan account is configured (property teleplan_username):
 * this check never sends with a real account. Its first Send uses a fake account and a login the broker
 * refuses, so a server pointed at the real Teleplan uploads nothing before the check fails.
 * Needs HOME_DIR, the server's Teleplan output directory, writable by this runner (SKIP without it).
 * Fixtures: one billing physician (bc.createBillingPhysician), one unsent batch naming it with a synthetic
 * claim file in HOME_DIR, and the fake Teleplan account. Cleanup deletes the batch, its file, the Teleplan
 * response log rows the run wrote, the account's two property rows, the batch's upload records, and (when
 * DOCUMENT_DIR is set) the response files TeleplanResponse leaves there, and asserts each is gone. BC installs only.
 * EXCLUSIVE: the Teleplan account and the response log are clinic-wide.
 */
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const h = require('./lib/playwright-harness');
const bc = require('./lib/bc-billing-fixture');
const { runWorkflow } = require('./lib/workflow-session');

const TIMEOUT = 60000;
const GEN_ROUTE = 'billing/CA/BC/GenerateTeleplanFile';
const SEND_ROUTE = '/billing/CA/BC/ManageTeleplan';
const ACCOUNT = ['teleplan_username', 'teleplan_password'];
// TeleplanResponse names its response files teleplan.msp followed by Math.random().
const RESPONSE_FILE = /^teleplan\.msp0\.\d+(E-\d+)?$/;

const MESSAGE = {
  login: 'CARLOS could not log in to Teleplan, so nothing was sent.',
  unknown: 'CARLOS could not confirm that Teleplan received this batch',
  earlier: 'CARLOS could not confirm an earlier upload of this batch, so this Send sent nothing.',
  busy: 'Another Send of this batch is still under way, so this one sent nothing.',
  sending: 'Being sent to Teleplan now.',
};

/** The step labels; one place, so the script and the manifest agree. */
const STEP = {
  open: 'two windows open the Teleplan submission page, and each offers Send for the run\'s batch',
  login: 'a Send whose Teleplan login is refused uploads nothing, says so and keeps a plain Send',
  unknown: 'an upload with no reply leaves the batch unsent, says to check with MSP, keeps the upload in the database and shows the warning with Send again',
  stale: 'Send from the window opened before that upload uploads nothing and says an earlier upload is unconfirmed',
  dismissed: 'Send again asks first, and a dismissed question posts nothing',
  busy: 'while one window\'s Send again uploads, already recorded and shown as being sent, the other\'s is refused at once, and the first marks the batch sent',
  sent: 'the page then shows the batch Sent, with no warning and no upload record left',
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
 * it is sent. `mode.login` is 'accept' or 'refuse'; `mode.upload` is 'accept', 'drop' (read the upload, then
 * close the connection without a reply) or 'hold' (answer only when released).
 */
function startBroker(port) {
  const broker = { logins: 0, uploads: 0, other: 0, mode: { login: 'accept', upload: 'accept' }, held: [] };
  const reply = (res, result, msgs) => {
    res.writeHead(200, { 'Content-Type': 'text/plain' });
    res.end(`#TID=1;Result=${result};Filename=;Msgs=${msgs};\n`);
  };
  broker.server = http.createServer((req, res) => {
    const chunks = [];
    req.on('data', chunk => chunks.push(chunk));
    req.on('end', () => {
      const body = Buffer.concat(chunks).toString('latin1');
      if (/(^|&)ExternalAction=AsignOn(&|$)/.test(body)) {
        broker.logins++;
        if (broker.mode.login === 'refuse') reply(res, 'FAILURE', 'Synthetic logon refused');
        else reply(res, 'SUCCESS', 'Synthetic logon');
      } else if (body.includes('AputRemit') && body.includes('name="submitFile"')) {
        broker.uploads++;
        if (broker.mode.upload === 'drop') req.socket.destroy();
        else if (broker.mode.upload === 'hold') broker.held.push(() => reply(res, 'SUCCESS', 'Synthetic upload accepted'));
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

async function workflow(s) {
  const { sql } = s;
  const q = h.sqlString;
  const base = `${s.config.baseUrl.href.replace(/\/$/, '')}/`;
  const dir = homeDir();
  const documentDir = process.env.DOCUMENT_DIR ? path.resolve(process.env.DOCUMENT_DIR) : '';
  const started = Date.now();
  const physician = bc.createBillingPhysician(s);

  const broker = await startBroker(brokerPort());
  s.cleanup(() => new Promise(resolve => {
    for (const release of broker.held.splice(0)) release();
    broker.server.close(() => resolve());
    broker.server.closeAllConnections();
  }));

  // The fake account: the first login posts these to the broker on 127.0.0.1 only.
  const before = {
    property: sql.value('SELECT IFNULL(MAX(id),0) FROM property'),
    responses: sql.value('SELECT IFNULL(MAX(id),0) FROM teleplan_response_log'),
  };
  let batch;
  /** The batch's upload records (TeleplanUnconfirmedSendDao): one property row each, number@epoch-millis. */
  const records = () => sql.rows(`SELECT value FROM property WHERE name=${q(`teleplan.unconfirmedSend.${batch.id}`)}
    ORDER BY id`).map(row => row[0]);
  s.cleanup(() => {
    if (batch) {
      sql.execute(`DELETE FROM property WHERE name=${q(`teleplan.unconfirmedSend.${batch.id}`)}`);
      h.assert(records().length === 0, 'The batch\'s upload records were not removed');
      sql.execute(`DELETE FROM billactivity WHERE id=${batch.id} AND ohipfilename=${q(batch.msp)}`);
      const file = path.join(dir, batch.msp);
      if (fs.existsSync(file)) fs.unlinkSync(file);
      h.assert(!fs.existsSync(file), 'The run\'s claim file was not removed');
      h.assert(sql.value(`SELECT COUNT(*) FROM billactivity WHERE id=${batch.id}`) === '0', 'The run\'s batch was not removed');
    }
    const written = Number(sql.value(`SELECT COUNT(*) FROM teleplan_response_log WHERE id > ${before.responses}`));
    h.assert(written <= broker.logins + broker.uploads,
      `${written} Teleplan response log rows were written for ${broker.logins + broker.uploads} broker exchanges`);
    sql.execute(`DELETE FROM teleplan_response_log WHERE id > ${before.responses};
      DELETE FROM property WHERE id > ${before.property} AND name IN (${ACCOUNT.map(q).join(',')})`);
    h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM teleplan_response_log WHERE id > ${before.responses})
      + (SELECT COUNT(*) FROM property WHERE name IN (${ACCOUNT.map(q).join(',')}))`) === '0',
    'The Teleplan response log rows or the fake account were not removed');
    if (documentDir && fs.existsSync(documentDir)) {
      for (const name of fs.readdirSync(documentDir)) {
        const file = path.join(documentDir, name);
        if (RESPONSE_FILE.test(name) && fs.statSync(file).mtimeMs >= started - 1000) fs.unlinkSync(file);
      }
    }
  });
  sql.execute(ACCOUNT.map((name, i) => `INSERT INTO property (name, value) VALUES (${q(name)}, ${q(i ? 'fake-teleplan-password' : 'FAKE-TELEPLAN')})`).join(';'));

  // One unsent batch for the owned physician, with a synthetic claim file; the name is the generator's
  // pattern (H, month code, yyMMdd_HHmmss, batch number) and in no other batch.
  const stamp = String(Date.now()).slice(-6);
  const msp = `HZ991231_${stamp}_997`;
  h.assert(sql.value(`SELECT COUNT(*) FROM billactivity WHERE ohipfilename=${q(msp)}`) === '0', `A batch already names ${msp}`);
  const content = `VS1SYNTHETIC CLAIM FILE ${stamp}\n`;
  fs.writeFileSync(path.join(dir, msp), content, 'latin1');
  const id = sql.value(`INSERT INTO billactivity (monthCode, batchcount, htmlfilename, ohipfilename, providerohipno,
      groupno, creator, htmlcontext, ohipcontext, claimrecord, updatedatetime, status, total,
      teleplan_msp_practitioners, teleplan_html_practitioners)
    VALUES ('Z', 997, ${q(`${msp}.html`)}, ${q(msp)}, ${q(physician.ohipNo)}, '', ${q(s.provider)}, '',
      ${q(content)}, '1', NOW(), 'A', '23.00', ${q(physician.ohipNo)}, ${q(physician.ohipNo)}); SELECT LAST_INSERT_ID()`);
  batch = { id, msp };
  const status = () => sql.value(`SELECT CONCAT(status, '|', IF(sentdate IS NULL, '-', 'dated')) FROM billactivity WHERE id=${id}`);

  const openPage = async page => {
    const response = await page.goto(new URL(GEN_ROUTE, base).toString(), { waitUntil: 'domcontentloaded', timeout: TIMEOUT });
    h.assert(response && response.status() === 200, `The Teleplan submission page answered HTTP ${response && response.status()}`);
    await h.assertNotErrorPage(page, 'The Teleplan submission page');
  };
  const row = page => page.locator('tbody tr').filter({ hasText: msp });
  const sendLink = page => row(page).locator('button').filter({ hasText: /^\s*Send\s*$/ });
  const sendAgainLink = page => row(page).locator('button.teleplan-send-again');
  const warning = page => row(page).locator('.teleplan-unconfirmed');
  const beingSent = page => row(page).locator('.teleplan-being-sent');
  /** The upload number the row's Send again posts. */
  const sendAgainNumber = async page => {
    const onclick = await sendAgainLink(page).getAttribute('onclick');
    const match = /sendTeleplanFile\('\d+', this, '(\d+)'\)/.exec(onclick || '');
    h.assert(match, `Send again does not post an upload number: ${JSON.stringify(onclick)}`);
    return match[1];
  };
  /** Press a Send link and wait for the page the POST returns. */
  const send = async (page, link, label) => {
    const [response] = await Promise.all([
      page.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith(SEND_ROUTE),
        { timeout: TIMEOUT }),
      link.click(),
    ]);
    h.assert(response.status() === 200, `${label} answered HTTP ${response.status()}`);
    await page.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(page, label);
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
      h.assert(await row(page).count() === 1, 'The Activity List does not list the run\'s batch once');
      h.assert(await sendLink(page).count() === 1, 'The run\'s batch is not offered Send');
      h.assert(await warning(page).count() === 0, 'The run\'s batch shows an unconfirmed-upload warning before any Send');
      h.assert(await beingSent(page).count() === 0, 'The run\'s batch shows as being sent before any Send');
    }
  });

  await s.step(STEP.login, async () => {
    broker.mode.login = 'refuse';
    const text = await send(first, sendLink(first), 'Send with a refused login');
    h.assert(broker.logins === 1, `The server did not log in to the fake broker (${counts()}): its TELEPLAN_URL must be `
      + `http://127.0.0.1:${brokerPort()}/TeleplanBroker`);
    h.assert(broker.uploads === 0, `A Send whose login was refused uploaded (${counts()})`);
    h.assert(text.includes(MESSAGE.login), 'The page does not say the login failed and nothing was sent');
    h.assert(status() === 'A|-', `The batch is ${status()} after a refused login, not unsent`);
    h.assert(await sendLink(first).count() === 1 && await warning(first).count() === 0,
      'After a refused login the batch is not offered a plain Send');
  });

  await s.step(STEP.unknown, async () => {
    broker.mode.login = 'accept';
    broker.mode.upload = 'drop';
    const text = await send(first, sendLink(first), 'Send with no reply to the upload');
    h.assert(broker.logins === 2 && broker.uploads === 1, `Expected one more login and one upload; got ${counts()}`);
    h.assert(text.includes(MESSAGE.unknown), 'The page does not say the upload could not be confirmed');
    h.assert(status() === 'A|-', `The batch is ${status()} after an unconfirmed upload, not unsent`);
    h.assert(await warning(first).count() === 1, 'The batch does not show the unconfirmed-upload warning');
    h.assert(await sendAgainLink(first).count() === 1 && await sendLink(first).count() === 0,
      'The batch does not offer Send again (and only Send again)');
    // Kept in the database, not in the server's memory, so a restart of CARLOS keeps the warning.
    const kept = records();
    h.assert(kept.length === 1 && /^\d+@\d+$/.test(kept[0]),
      `Expected one upload record for the batch; got ${JSON.stringify(kept)}`);
    h.assert(kept[0].split('@')[0] === await sendAgainNumber(first),
      'Send again does not post the number of the upload kept in the database');
  });

  await s.step(STEP.stale, async () => {
    broker.mode.upload = 'accept';
    h.assert(await sendLink(second).count() === 1, 'The window opened before the upload no longer offers its plain Send');
    const text = await send(second, sendLink(second), 'Send from the earlier window');
    h.assert(broker.logins === 2 && broker.uploads === 1, `The earlier window's Send reached Teleplan (${counts()})`);
    h.assert(text.includes(MESSAGE.earlier), 'The page does not say an earlier upload could not be confirmed');
    h.assert(status() === 'A|-', `The batch is ${status()} after a refused Send, not unsent`);
    h.assert(await warning(second).count() === 1 && await sendAgainLink(second).count() === 1,
      'The refused window does not now show the warning with Send again');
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
    // The second window's Send again uploads and waits for the broker's reply, holding the batch.
    const held = second.waitForResponse(r => r.request().method() === 'POST' && new URL(r.url()).pathname.endsWith(SEND_ROUTE),
      { timeout: TIMEOUT });
    held.catch(() => {});
    await h.withExpectedDialogs(second, async () => {
      await sendAgainLink(second).click();
      const deadline = Date.now() + 30000;
      while (broker.held.length === 0 && Date.now() < deadline) await second.waitForTimeout(200);
    });
    h.assert(broker.held.length === 1 && broker.logins === 3 && broker.uploads === 2,
      `The Send again did not reach its upload (${counts()})`);
    // Recorded and committed before it was sent, beside the earlier one it reconciles.
    const during = records();
    h.assert(during.length === 2 && during[0] !== during[1],
      `The upload on its way is not recorded in the database: ${JSON.stringify(during)}`);

    // A page opened meanwhile shows the batch as being sent: its outcome is not unknown yet, so no warning to check
    // with MSP and no Send again (before, the record on its way read as an unconfirmed upload).
    const third = await s.context.newPage();
    try {
      await openPage(third);
      h.assert(await beingSent(third).count() === 1 && (await beingSent(third).innerText()).includes(MESSAGE.sending),
        'A page opened during the upload does not show the batch as being sent');
      h.assert(await warning(third).count() === 0 && await sendAgainLink(third).count() === 0
        && await sendLink(third).count() === 0,
        'A page opened during the upload shows the unconfirmed-upload warning, Send or Send again');
    } finally {
      await third.close().catch(() => {});
    }
    h.assert(broker.logins === 3 && broker.uploads === 2, `Opening the page reached Teleplan (${counts()})`);

    // The first window's Send again, meanwhile, is refused at once and does not log in.
    let text;
    const dialogs = await h.withExpectedDialogs(first, async () => {
      text = await send(first, sendAgainLink(first), 'Send again while another uploads');
    });
    h.assert(dialogs.length === 1, 'Send again did not ask first');
    h.assert(broker.logins === 3 && broker.uploads === 2, `A Send refused for a busy batch reached Teleplan (${counts()})`);
    h.assert(text.includes(MESSAGE.busy), 'The page does not say another Send of the batch is under way');

    broker.held.shift()();
    const response = await held;
    h.assert(response.status() === 200, `The held Send again answered HTTP ${response.status()}`);
    await second.waitForLoadState('domcontentloaded');
    await h.assertNotErrorPage(second, 'The held Send again');
    h.assert(status() === 'S|dated', `The batch is ${status()} after Teleplan accepted it, not sent with a date`);
    const body = await second.locator('body').innerText();
    for (const message of Object.values(MESSAGE)) {
      h.assert(!body.includes(message), `The accepted Send's page still says: ${message}`);
    }
  });

  await s.step(STEP.sent, async () => {
    await openPage(first);
    const cell = (await row(first).locator('td').nth(4).innerText()).trim();
    h.assert(cell === 'Sent', `The batch's Teleplan cell reads ${JSON.stringify(cell)}, not Sent`);
    h.assert(await warning(first).count() === 0 && await sendAgainLink(first).count() === 0
      && await beingSent(first).count() === 0,
      'The sent batch still shows the unconfirmed-upload warning, Send again or being sent');
    h.assert(records().length === 0, `The sent batch still has upload records: ${JSON.stringify(records())}`);
    h.assert(broker.logins === 3 && broker.uploads === 2 && broker.other === 0,
      `The run made ${counts()} and ${broker.other} other request(s); expected 3 logins and 2 uploads`);
  });
}

if (require.main === module) runWorkflow('billing-bc-teleplan-send-once', workflow, { openMaster: false, preflight });
module.exports = { workflow, preflight, STEP };
