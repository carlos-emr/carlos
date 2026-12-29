#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Login: an account whose PIN is five or six digits long can sign in (issue #6993).
 *
 * User path: the login page > user name, password, PIN > Sign in.
 *
 * The administration screens let a PIN be up to six digits and OSCAR 19 accounts arrive with five
 * and six digit PINs. Login used to pass on a PIN only when it was exactly four digits long and
 * blanked every other one, so those providers could never sign in where a PIN is required.
 *
 * Asserted, with a throwaway account whose stored PIN is set to each length: the right five digit
 * and six digit PINs reach the schedule; the four digit PIN still works afterwards; a six digit
 * PIN one digit off, and the right PIN followed by a seventh digit, are refused as a wrong PIN is.
 *
 * Requires: the PIN stored as typed (ENCRYPT_PIN off, the packaged default) and required for this
 * address; SKIPs otherwise, because the fixture could not then set a PIN by SQL.
 * Fixtures: a throwaway login (lib/throwaway-login-fixture.js); only its security.pin is changed,
 * and cleanup removes every row it owns. The two refused attempts come last, after every sign-in
 * that must succeed. They stay below the shipped lockout (login_max_failed_times=3); where the
 * threshold, with failures already counted against this address, leaves less room, a refusal
 * answered with the lockout message cannot be told from a wrong PIN and the check SKIPs.
 */
const h = require('./lib/playwright-harness');
const { runWorkflow } = require('./lib/workflow-session');
const { throwawayLoginFixture, submitLoginForm } = require('./lib/throwaway-login-fixture');

async function workflow(s) {
  const { sql, marker, provider, config, recorder } = s;
  const fixture = throwawayLoginFixture({ sql, marker, provider, testUser: config.testUser });
  s.cleanup(() => fixture.cleanup());
  fixture.create();
  const security = `security_no=${fixture.securityNo}`;
  h.assert(/^[1-9]\d*$/.test(String(fixture.securityNo)), 'The throwaway login has no security row');
  const [storedPin, local, remote] = sql.rows(`SELECT pin, b_LocalLockSet, b_RemoteLockSet FROM security WHERE ${security}`)[0];
  if (storedPin !== config.testPin) throw new h.SkipCheck('The PIN is not stored as typed here, so a PIN cannot be set by SQL');
  if (local !== '1' || remote !== '1') throw new h.SkipCheck('The test login is not asked for a PIN at this address');

  const setPin = pin => {
    sql.execute(`UPDATE security SET pin=${h.sqlString(pin)} WHERE ${security}`);
    h.assert(sql.value(`SELECT pin FROM security WHERE ${security}`) === pin, 'The fixture PIN was not stored');
  };
  /** One sign-in attempt in a browser of its own; the session it opens, if any, is ended. */
  async function attempt(pin, label) {
    const context = await h.newContext(s.context.browser(), config);
    context.on('page', page => h.wireStrictPage(page, `pin-${label}`, recorder, { baseline: [] }));
    try {
      const result = await submitLoginForm(context, config, { username: fixture.username, password: config.testPassword, pin });
      return result.outcome;
    } finally {
      await context.close();
    }
  }

  for (const [pin, digits] of [['48291', 'five'], ['482913', 'six']]) {
    await s.step(`an account with a ${digits} digit PIN signs in with it`, async () => {
      setPin(pin);
      const outcome = await attempt(pin, digits);
      h.assert(outcome === 'schedule', `The right ${digits} digit PIN did not reach the schedule (${outcome})`);
    });
  }

  await s.step('the four digit PIN the account started with still signs in', async () => {
    setPin(config.testPin);
    const outcome = await attempt(config.testPin, 'four');
    h.assert(outcome === 'schedule', `The four digit PIN did not reach the schedule (${outcome})`);
  });

  // Last, so that a lockout they trip cannot refuse a sign-in this check needs to succeed.
  await s.step('a six digit PIN one digit off, or with a seventh digit after it, is refused as a wrong PIN is', async () => {
    setPin('482913');
    const refused = async (pin, label, what) => {
      const outcome = await attempt(pin, label);
      if (outcome === 'locked') {
        throw new h.SkipCheck(`${what} was answered with the lockout message: login_max_failed_times, with the`
          + ' failures already counted for this address, leaves no room for two refused attempts');
      }
      h.assert(outcome === 'failed', `${what} was not refused (${outcome})`);
    };
    await refused('482914', 'wrong', 'A six digit PIN one digit off');
    await refused('4829130', 'seven', 'The right PIN followed by a seventh digit');
  });
}

module.exports = { workflow };
if (require.main === module) runWorkflow('login-pin-length', workflow, { openPatient: false });
