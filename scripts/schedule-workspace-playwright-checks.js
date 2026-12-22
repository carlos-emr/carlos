#!/usr/bin/env node
/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * The Schedule Workspace (#7452) in a real browser.
 *
 * User path: a provider who never chose keeps the legacy schedule; a throwaway login that chose the
 * workspace (UserProperty schedule_open_workspace=true) lands on /schedule/workspace at login and
 * works its own day sheet there.
 *
 * Asserted, on owned FAKE appointments for today:
 *   - the shared test login still opens the legacy schedule (the default is unchanged);
 *   - the throwaway lands on the workspace, whose answer carries its own Content-Security-Policy
 *     (a nonce, connect-src 'self', no inline script) and no-store;
 *   - the day view draws both appointments with a status button and their reasons, each painted in
 *     its status colour from appointment_status (FullCalendar v7 drops v6's backgroundColor without
 *     a word, which once left every appointment in the theme's blue);
 *   - the status icon stores the next status (the row in MariaDB matches the answer), and the
 *     appointment is repainted in the new status's colour;
 *   - dragging onto the other appointment is answered 428, the page asks, and declining leaves the
 *     row where it was; confirming sends back exactly the code the server asked about
 *     (acknowledged=overlap) and stores the move; dragging to a free slot stores the new time;
 *   - dragging over free time opens the booking form for the minutes selected (11:00 to 11:44,
 *     45 minutes), and nothing is booked until that form is saved;
 *   - the provider header's * button and the * key hide and show the reasons;
 *   - the week, month and timeline views load, and Alt+N (the legacy month shortcut) opens the month;
 *   - the month is the legacy sheet (ivory days, the date red on yellow) with last month and next
 *     month below it; a week of the strip opens the week view, and the strip leaves with the month;
 *   - printing, in the browser's order (beforeprint while the page still has its screen layout,
 *     then print media), leaves the toolbar off the paper and prints the whole day at its natural
 *     height, on white; afterprint gives the window its height back;
 *   - the main menu, under the page's policy, still opens the Tickler popup;
 *   - Open legacy schedule opens the legacy day sheet, which shows the moved appointment and stays
 *     legacy (scheduleView=legacy);
 *   - nothing in the throwaway's browser context asked another origin for anything, and the page
 *     reported no Content-Security-Policy violation, console error or failed request.
 *
 * Fixtures: the throwaway login (lib/gap-provider-fixture.js: a provider number owning no
 * appointment rows; its property rows, the workspace choice among them, are removed with it), the
 * owned FAKE- patient, and two appointments seeded by SQL. Cleanup deletes the appointment and
 * archive rows by the throwaway's number, then the throwaway, and asserts they are gone.
 *
 * SCREENSHOT_DIR, when set, receives one full-page screenshot per view.
 *
 *   node scripts/schedule-workspace-playwright-checks.js
 */
'use strict';
const h = require('./lib/playwright-harness');
const ui = require('./lib/playwright-ui');
const { runWorkflow } = require('./lib/workflow-session');
const { createUnbookedThrowaway, registerAppointmentCleanup } = require('./lib/gap-provider-fixture');

/** The step labels; one place, so the script and the manifest agree. */
const STEP = {
  legacy: 'a provider who never chose still opens the legacy schedule',
  routed: 'a provider who chose the workspace lands on it at login, under its own policy',
  day: 'the day view draws both owned appointments with a status button and their reasons',
  status: 'the status icon stores the next status',
  conflict: 'a drag onto a booked slot asks first, and declining leaves the appointment where it was',
  confirmed: 'confirming the overlap sends back the code that was asked about and stores the move',
  move: 'a drag to a free slot stores the new time',
  select: 'dragging over free time opens the booking form for the minutes selected',
  template: 'a template\'s first slot follows its booking rule, and the slot after the template does not',
  reason: 'the * button and the * key hide and show the reasons',
  views: 'the week, month and timeline views load, and Alt+N opens the month',
  month: 'the month is the legacy sheet, with last and next month below it whose weeks open the week view',
  print: 'printing leaves the toolbar off and prints the whole day',
  menu: 'the main menu follows the saved navigation mode: Alt-click opens a plain Tickler tab, a click opens it in place in the schedule shell',
  legacyLink: 'Open legacy schedule opens the legacy day sheet and stays there',
  origin: 'nothing left the CARLOS origin and no policy was violated',
};

const VIEWPORT = { width: 1440, height: 1100 };

/**
 * Collects every violation of an enforced Content-Security-Policy the document reports, before any
 * page script runs. The report-only policy Struts' csp interceptor adds to every action (its own
 * nonce, 'strict-dynamic'; staged in struts.xml) blocks nothing and is not the page's to satisfy,
 * so, as in lib/master-record-scripts.js, only an enforced violation counts.
 */
function collectViolations() {
  window.__swViolations = [];
  document.addEventListener('securitypolicyviolation', (event) => {
    if (event.disposition !== 'enforce') return;
    window.__swViolations.push(`${event.effectiveDirective || event.violatedDirective} ${event.blockedURI || ''}`.trim());
  });
}

/** Drops the recorder entries an expected refusal leaves behind (the response and its console line). */
function excuse(recorder, response, status, mark) {
  for (let i = recorder.badResponses.length - 1; i >= mark.responses; i--) {
    const entry = recorder.badResponses[i];
    if (entry.status === status && entry.url === response.url()) recorder.badResponses.splice(i, 1);
  }
  for (let i = recorder.consoleIssues.length - 1; i >= mark.console; i--) {
    const entry = recorder.consoleIssues[i];
    const statuses = Array.from(entry.text.matchAll(/status of (\d{3})\b/g), match => Number(match[1]));
    if (statuses.includes(status)) recorder.consoleIssues.splice(i, 1);
  }
}

function isApi(response, route, method) {
  return response.request().method() === method && new URL(response.url()).pathname.endsWith(route);
}

/** A #RGB or #RRGGBB colour as the rgb(r, g, b) string getComputedStyle reports. */
function rgb(hex) {
  const value = String(hex || '').trim().replace(/^#/, '');
  const full = value.length === 3 ? value.split('').map(c => c + c).join('') : value;
  h.assert(/^[0-9a-fA-F]{6}$/.test(full), `"${hex}" is not a #RGB or #RRGGBB status colour`);
  const [r, g, b] = [0, 2, 4].map(i => parseInt(full.slice(i, i + 2), 16));
  return `rgb(${r}, ${g}, ${b})`;
}

async function settled(page) {
  await page.waitForFunction(() => {
    const main = document.getElementById('sw-main');
    return main && main.getAttribute('aria-busy') !== 'true';
  }, null, { timeout: 20000 });
}

/**
 * Drags an event so that its top lands on the slot whose time-axis cell has the given title prefix
 * (slotRangeTitle, e.g. "09:00am"). The pointer starts near the event's right edge, clear of the
 * status button and the links.
 */
async function dragTo(page, event, slotTitle) {
  await event.scrollIntoViewIfNeeded();
  const slot = page.locator(`[title^="${slotTitle} - "]`).first();
  const from = await event.boundingBox();
  const to = await slot.boundingBox();
  h.assert(from && to, `The event or the ${slotTitle} slot has no box to drag between`);
  const x = from.x + from.width - 8;
  const y = from.y + Math.min(5, from.height / 2);
  await page.mouse.move(x, y);
  await page.mouse.down();
  await page.mouse.move(x, y + 6, { steps: 3 });
  await page.mouse.move(x, y + (to.y - from.y), { steps: 12 });
  await page.mouse.up();
}

/**
 * Policy violations are read from every workspace document before it goes away: the listener in
 * collectViolations keeps them per document, so they are read before the document is replaced.
 */
/**
 * Fails on any Content-Security-Policy violation the page reported, and when the collector did
 * not run or the page could not be read: neither may pass for a clean page.
 */
async function assertNoViolations(page, label) {
  const violations = await page.evaluate(() => window.__swViolations);
  h.assert(Array.isArray(violations), `${label}: the Content-Security-Policy violation collector did not run`);
  h.assert(violations.length === 0, `${label}: ${violations.length} Content-Security-Policy violation(s): ${violations.join(' | ')}`);
}

async function workflow(s) {
  const { sql, config, recorder, marker, patient } = s;
  const origin = new URL(config.baseUrl).origin;

  await s.step(STEP.legacy, async () => {
    const path = new URL(s.schedule.url()).pathname;
    h.assert(!path.endsWith('/schedule/workspace'), `The shared test login opened ${path}, not the legacy schedule`);
    h.assert(await s.schedule.locator('#sw-calendar').count() === 0, 'The shared test login was shown the workspace');
  });

  const fixture = createUnbookedThrowaway(s);
  registerAppointmentCleanup(s, fixture);
  const owner = h.sqlString(fixture.providerNo);
  sql.execute(`INSERT INTO property (name,value,provider_no) VALUES ('schedule_open_workspace','true',${owner})`);
  // The schedule opens on the server's today, which can differ from the runner's clock around midnight.
  const today = sql.value("SELECT DATE_FORMAT(CURDATE(),'%Y-%m-%d')");
  const seeded = {};
  for (const [label, start, end] of [['first', '09:00:00', '09:14:00'], ['second', '09:30:00', '09:44:00']]) {
    seeded[label] = h.insertId(sql, `INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,
        demographic_no,reason,notes,status,createdatetime,updatedatetime,creator,lastupdateuser)
      VALUES (${owner},${h.sqlString(today)},${h.sqlString(start)},${h.sqlString(end)},${h.sqlString(`${marker},Workflow`)},
        ${patient},${h.sqlString(`${marker} ${label}`)},'','t',NOW(),NOW(),${h.sqlString(s.provider)},${h.sqlString(s.provider)})`,
    `${label} appointment`);
  }
  const row = id => sql.rows(`SELECT DATE_FORMAT(appointment_date,'%Y-%m-%d'),TIME_FORMAT(start_time,'%H:%i'),
      TIME_FORMAT(end_time,'%H:%i'),status FROM appointment WHERE appointment_no=${h.sqlString(id)}`)[0];
  // The colour the legacy day sheet paints a status in, as the browser reports a computed colour.
  const statusColour = status => rgb(sql.value(`SELECT color FROM appointment_status
      WHERE BINARY status=${h.sqlString(status)}`));

  const context = await h.newContext(s.context.browser(), config);
  context.setDefaultTimeout(20000);
  const requested = [];
  context.on('request', request => requested.push(request.url()));
  context.on('page', page => h.wireStrictPage(page, 'workspace', recorder));
  await context.addInitScript(collectViolations);
  const page = await h.login(context, { ...config, testUser: fixture.username }, recorder, { label: 'workspace-login' });
  await page.setViewportSize(VIEWPORT);
  const cell = id => page.locator(`[data-sw-appointment="${id}"]`);
  const event = id => page.locator('.sw-event').filter({ has: cell(id) });
  const painted = id => event(id).evaluate(node => getComputedStyle(node).backgroundColor);

  try {
    await s.step(STEP.routed, async () => {
      h.assert(new URL(page.url()).pathname.endsWith('/schedule/workspace'),
        `The workspace login landed on ${h.pathOnly(page.url())}, not /schedule/workspace`);
      await settled(page);
      await assertNoViolations(page, 'the workspace after login');
      const response = await page.reload({ waitUntil: 'domcontentloaded' });
      const policy = response.headers()['content-security-policy'] || '';
      h.assert(/script-src 'self' 'nonce-[A-Za-z0-9_-]{20,}'/.test(policy), 'The workspace policy has no script nonce');
      for (const directive of ["script-src-attr 'none'", "connect-src 'self'", "style-src-elem 'self'"]) {
        h.assert(policy.includes(directive), `The workspace policy lacks ${directive}`);
      }
      h.assert(/no-store/.test(response.headers()['cache-control'] || ''), 'The workspace page may be cached');
      const inline = await page.evaluate(() => Array.from(document.scripts)
        .filter(script => !script.src && !script.nonce).length);
      h.assert(inline === 0, `${inline} inline script(s) without the page nonce`);
    });

    await s.step(STEP.day, async () => {
      await settled(page);
      for (const id of Object.values(seeded)) await cell(id).waitFor({ state: 'visible' });
      for (const [label, id] of Object.entries(seeded)) {
        const name = ((await cell(id).locator('.sw-appt-name').first().textContent()) || '').trim();
        // The patient's name, title-cased as the legacy day sheet shows it (UtilMisc.toUpperLowerCase)
        // and cut at the clinic's name length (11 characters, or 25 with APPT_SHOW_FULL_NAME).
        const shared = Math.min(name.length, marker.length);
        h.assert(name.length > 0 && name.slice(0, shared).toLowerCase() === marker.slice(0, shared).toLowerCase(),
          `The ${label} appointment shows "${name}" as its name`);
        h.assert(await cell(id).locator('.sw-status').count() === 1, `The ${label} appointment has no status button`);
        const reason = (await cell(id).locator('.sw-appt-reason').textContent()) || '';
        h.assert(reason.includes(label), `The ${label} appointment's reason is "${reason}"`);
        const colour = await painted(id);
        h.assert(colour === statusColour('t'), `The ${label} appointment is painted ${colour}, not its status colour ${statusColour('t')}`);
      }
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-day');
    });

    await s.step(STEP.status, async () => {
      // Listen for the reload before the click: it can follow the answer before a later wait starts.
      const reload = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET'));
      const [response] = await Promise.all([
        page.waitForResponse(r => isApi(r, '/schedule/workspace/status', 'POST')),
        cell(seeded.first).locator('.sw-status').click(),
      ]);
      h.assert(response.status() === 200, `The status change was answered ${response.status()}`);
      const answer = await response.json();
      h.assert(answer.status && answer.status !== 't', `The status change answered "${answer.status}"`);
      h.assert(row(seeded.first)[3] === answer.status, 'The stored status is not the one the page was told');
      await reload;
      await settled(page);
      await cell(seeded.first).waitFor({ state: 'visible' });
      const colour = await painted(seeded.first);
      h.assert(colour === statusColour(answer.status),
        `After the status change the appointment is painted ${colour}, not ${statusColour(answer.status)}`);
    });

    await s.step(STEP.conflict, async () => {
      const mark = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      let response;
      const dialogs = await h.withExpectedDialogs(page, async () => {
        // Wait for the confirm itself, not a fixed delay: the page opens it only after reading the
        // 428, and one that opened after this body returned would reach the strict handler instead.
        const asked = page.waitForEvent('dialog', { timeout: 15000 });
        [response] = await Promise.all([
          page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST')),
          dragTo(page, event(seeded.second), '09:00am'),
        ]);
        await asked;
      }, { accept: false });
      h.assert(response.status() === 428, `A move onto a booked slot was answered ${response.status()}, not 428`);
      excuse(recorder, response, 428, mark);
      h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm', `Expected one confirm, saw ${dialogs.length} dialog(s)`);
      h.assert(row(seeded.second)[1] === '09:30', 'Declining the overlap still moved the appointment');
    });

    await s.step(STEP.confirmed, async () => {
      const mark = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      const moves = [];
      const collect = r => { if (isApi(r, '/schedule/workspace/move', 'POST')) moves.push(r); };
      page.on('response', collect);
      const reload = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET'));
      let dialogs;
      try {
        dialogs = await h.withExpectedDialogs(page, async () => {
          await Promise.all([
            page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST') && r.status() === 200),
            dragTo(page, event(seeded.second), '09:00am'),
          ]);
        }, { accept: true });
      } finally {
        page.off('response', collect);
      }
      h.assert(moves.length === 2 && moves[0].status() === 428 && moves[1].status() === 200,
        `Confirming the overlap was answered ${moves.map(r => r.status()).join(', ')}, not 428 then 200`);
      excuse(recorder, moves[0], 428, mark);
      h.assert(dialogs.length === 1 && dialogs[0].type === 'confirm', `Expected one confirm, saw ${dialogs.length} dialog(s)`);
      const sent = moves.map(r => new URLSearchParams(r.request().postData() || '').get('acknowledged'));
      h.assert(sent[0] === null && sent[1] === 'overlap',
        `The move sent acknowledged=${sent[0]} then acknowledged=${sent[1]}, not nothing then "overlap"`);
      const stored = row(seeded.second);
      h.assert(stored[0] === today && stored[1] === '09:00' && stored[2] === '09:14',
        `The confirmed move is stored at ${stored.slice(0, 3).join(' ')}, not ${today} 09:00 to 09:14`);
      await reload;
      await settled(page);
      await cell(seeded.second).waitFor({ state: 'visible' });
    });

    await s.step(STEP.move, async () => {
      const reload = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET'));
      const [response] = await Promise.all([
        page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST')),
        dragTo(page, event(seeded.second), '10:00am'),
      ]);
      h.assert(response.status() === 200, `The move was answered ${response.status()}`);
      const stored = row(seeded.second);
      h.assert(stored[0] === today && stored[1] === '10:00' && stored[2] === '10:14',
        `The moved appointment is stored at ${stored.slice(0, 3).join(' ')}, not ${today} 10:00 to 10:14`);
      await reload;
      await settled(page);
      await cell(seeded.second).waitFor({ state: 'visible' });
    });

    await s.step(STEP.select, async () => {
      // The pointer goes down in the 11:00 row of the provider's column and up in the 11:30 row:
      // three 15-minute slots. A click stays a click (selectMinDistance), so the drag moves well past it.
      const column = await event(seeded.first).boundingBox();
      const from = await page.locator('[title^="11:00am - "]').first().boundingBox();
      const to = await page.locator('[title^="11:30am - "]').first().boundingBox();
      h.assert(column && from && to, 'The provider column or the 11:00 and 11:30 rows have no box to drag over');
      const x = column.x + column.width / 2;
      const before = sql.value(`SELECT COUNT(*) FROM appointment WHERE provider_no=${owner}`);
      const opened = context.waitForEvent('page', { timeout: 20000 });
      await page.mouse.move(x, from.y + from.height / 2);
      await page.mouse.down();
      await page.mouse.move(x, from.y + from.height / 2 + 12, { steps: 3 });
      await page.mouse.move(x, to.y + to.height / 2, { steps: 12 });
      await page.mouse.up();
      const form = await opened;
      try {
        await form.waitForURL(url => new URL(String(url)).pathname.endsWith('/appointment/addappointment'), { timeout: 20000 });
        const query = new URL(form.url()).searchParams;
        const asked = ['provider_no', 'start_time', 'end_time', 'duration'].map(name => query.get(name));
        h.assert(asked.join(' ') === `${fixture.providerNo} 11:00 11:44 45`,
          `The selection opened the booking form for ${asked.join(' ')}, not ${fixture.providerNo} 11:00 11:44 45`);
        await form.waitForLoadState('domcontentloaded');
        const duration = await form.locator('[name="duration"]').first().inputValue();
        h.assert(duration === '45', `The booking form offers ${duration} minutes, not the 45 selected`);
      } finally {
        await form.close().catch(() => {});
      }
      h.assert(sql.value(`SELECT COUNT(*) FROM appointment WHERE provider_no=${owner}`) === before,
        'Selecting time booked an appointment before the form was saved');
    });

    await s.step(STEP.template, async () => {
      // A same-week (Wk) block from 09:00 to 10:00, ten days from now: outside the week it may be booked in.
      const weekly = sql.value(`SELECT BINARY code FROM scheduletemplatecode WHERE confirm='Wk' ORDER BY id LIMIT 1`);
      h.assert(/^[A-Za-z0-9]$/.test(weekly || ''), 'The database has no same-week (Wk) template code');
      const timecode = '_'.repeat(36) + weekly.repeat(4) + '_'.repeat(56);
      // This run's own name, so the cleanup removes the two rows added here and nothing else.
      const template = h.sqlString(marker.slice(-20));
      h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM scheduletemplate WHERE provider_no=${owner} AND name=${template})
          + (SELECT COUNT(*) FROM scheduledate WHERE provider_no=${owner} AND hour=${template})`) === '0',
      'The throwaway provider already has this template');
      s.cleanup(() => sql.execute(`DELETE FROM scheduledate WHERE provider_no=${owner} AND hour=${template};
          DELETE FROM scheduletemplate WHERE provider_no=${owner} AND name=${template}`));
      const [year, month, day] = sql.value("SELECT DATE_FORMAT(CURDATE() + INTERVAL 10 DAY,'%Y-%m-%d')").split('-');
      sql.execute(`INSERT INTO scheduletemplate (provider_no,name,summary,timecode)
          VALUES (${owner},${template},'FAKE week',${h.sqlString(timecode)});
        INSERT INTO scheduledate (sdate,provider_no,available,priority,hour,creator,status)
          VALUES (${h.sqlString(`${year}-${month}-${day}`)},${owner},'1','b',${template},${h.sqlString(s.provider)},'A')`);
      await assertNoViolations(page, 'the workspace before the template day');
      const address = new URL(page.url());
      address.search = `?mode=day&year=${Number(year)}&month=${Number(month)}&day=${Number(day)}`;
      await page.goto(address.href, { waitUntil: 'domcontentloaded' });
      await settled(page);
      await page.locator('.sw-bg-template').first().waitFor({ state: 'attached' });
      const column = await page.locator('.sw-resource-header').first().boundingBox();
      const clickSlot = async title => {
        const slot = page.locator(`[title^="${title} - "]`).first();
        await slot.scrollIntoViewIfNeeded();
        const box = await slot.boundingBox();
        await page.mouse.click(column.x + column.width / 2, box.y + box.height / 2);
      };
      const dialogs = await h.withExpectedDialogs(page, async () => {
        const refused = page.waitForEvent('dialog', { timeout: 15000 });
        await clickSlot('09:00am');
        await refused;
      }, { accept: true });
      h.assert(dialogs.length === 1 && dialogs[0].type === 'alert',
        `The first slot of a same-week block was not refused (${dialogs.length} dialog(s))`);
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-template');
      const opened = context.waitForEvent('page', { timeout: 20000 });
      await clickSlot('10:00am');
      const form = await opened;
      try {
        await form.waitForURL(url => new URL(String(url)).pathname.endsWith('/appointment/addappointment'), { timeout: 20000 });
        h.assert(new URL(form.url()).searchParams.get('start_time') === '10:00',
          `The slot after the block opened the booking form for ${new URL(form.url()).searchParams.get('start_time')}`);
      } finally {
        await form.close().catch(() => {});
      }
      const back = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET'));
      await page.locator('#sw-today').click();
      await back;
      await settled(page);
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    await s.step(STEP.reason, async () => {
      const toggle = page.locator('.sw-reason-toggle').first();
      const reason = cell(seeded.first).locator('.sw-appt-reason');
      const before = await reason.isVisible();
      await toggle.click();
      await page.waitForFunction(([id, shown]) => {
        const node = document.querySelector(`[data-sw-appointment="${id}"] .sw-appt-reason`);
        return node && (node.offsetParent !== null) !== shown;
      }, [seeded.first, before]);
      h.assert(await page.locator('.sw-reason-toggle').first().getAttribute('aria-pressed') === String(!before),
        'The * button does not say the reasons changed');
      await page.locator('#sw-calendar').click({ position: { x: 2, y: 2 } }).catch(() => {});
      await page.keyboard.press('*');
      await page.waitForFunction(([id, shown]) => {
        const node = document.querySelector(`[data-sw-appointment="${id}"] .sw-appt-reason`);
        return node && (node.offsetParent !== null) === shown;
      }, [seeded.first, before]);
    });

    await s.step(STEP.views, async () => {
      const weekLoad = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'week');
      await page.locator('.sw-resource-header .sw-header-button').first().click();
      h.assert((await weekLoad).status() === 200, 'The week view did not load');
      await settled(page);
      await cell(seeded.first).waitFor({ state: 'visible' });
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-week');

      const timelineLoad = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'timeline');
      await page.locator('[data-sw-view="timeline"]').click();
      h.assert((await timelineLoad).status() === 200, 'The timeline view did not load');
      await settled(page);
      await cell(seeded.second).waitFor({ state: 'visible' });
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-timeline');

      // The month lists the providers ProviderDaoImpl.getActiveProviders() returns, which is cached
      // for five minutes, so a throwaway inserted moments ago may have no row yet (the legacy month
      // shows none either). The month must still load: an empty month is answered, not refused.
      const monthLoad = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'month');
      await page.locator('#sw-calendar').click({ position: { x: 2, y: 2 } }).catch(() => {});
      await page.keyboard.press('Alt+KeyN');
      h.assert((await monthLoad).status() === 200, 'Alt+N did not load the month view');
      await settled(page);
      h.assert(await page.locator('[data-sw-view="month"]').getAttribute('aria-pressed') === 'true',
        'After Alt+N the month button is not pressed');
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-month');

      const dayLoad = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'day');
      await page.locator('[data-sw-view="day"]').click();
      h.assert((await dayLoad).status() === 200, 'The day view did not load again');
      await settled(page);
    });

    await s.step(STEP.month, async () => {
      const [year, month] = today.split('-').map(Number);
      const monthLoad = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'month');
      await page.locator('[data-sw-view="month"]').click();
      h.assert((await monthLoad).status() === 200, 'The month view did not load');
      await settled(page);
      const sheet = await page.evaluate(() => {
        const day = document.querySelector('.sw-month-day');
        const date = day && day.querySelector('.sw-month-date');
        return day && date && [getComputedStyle(day).backgroundColor, getComputedStyle(date).color,
          getComputedStyle(date).backgroundColor].join(' / ');
      });
      h.assert(sheet === 'rgb(255, 255, 240) / rgb(255, 0, 0) / rgb(255, 255, 0)',
        `The month's days are ${sheet}, not the legacy ivory with the date red on yellow`);
      const strip = page.locator('#sw-mini-months');
      h.assert(await strip.isVisible(), 'The month view has no last-month and next-month strip');
      const captions = (await strip.locator('.sw-mini-caption').allTextContents()).map(text => text.trim());
      const prev = new Date(year, month - 2, 1);
      const next = new Date(year, month, 1);
      const expected = [prev, next].map(date => `${date.getFullYear()}-${date.getMonth() + 1} `);
      h.assert(captions.length === 2 && captions.every((caption, i) => caption.startsWith(expected[i])),
        `The strip shows ${captions.join(' and ')}, not ${expected.join('... and ')}...`);
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-month-strip');

      const weekLoad = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'week');
      await strip.locator('.sw-mini-next .sw-mini-week .sw-mini-link').first().click();
      h.assert((await weekLoad).status() === 200, 'A week of the strip did not open the week view');
      await settled(page);
      // The week has no toolbar button; the address the page keeps (history.replaceState) says the view.
      await page.waitForFunction(() => new URLSearchParams(location.search).get('mode') === 'week');
      h.assert(await strip.isHidden(), 'The strip stayed after the month view left');

      // Back to today's day sheet, where the appointments are, for the steps that follow.
      const back = page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET'));
      await page.locator('#sw-today').click();
      await back;
      await settled(page);
      h.assert(await page.locator('[data-sw-view="day"]').getAttribute('aria-pressed') === 'true',
        'Today from the week view did not open the day view');
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    await s.step(STEP.print, async () => {
      const height = () => page.evaluate(() => Math.round(document.getElementById('sw-calendar').getBoundingClientRect().height));
      const onScreen = await height();
      try {
        // A browser fires beforeprint and only then lays the page out for paper (the HTML
        // printing steps); FullCalendar's adaptive plugin measures the calendar during that event.
        await page.evaluate(() => window.dispatchEvent(new Event('beforeprint')));
        await page.emulateMedia({ media: 'print' });
        await page.waitForFunction(() => document.getElementById('sw-calendar').getBoundingClientRect().height > 300);
        const paper = await page.evaluate(() => ({
          header: getComputedStyle(document.getElementById('sw-header')).display,
          body: getComputedStyle(document.body).backgroundColor,
          calendar: Math.round(document.getElementById('sw-calendar').getBoundingClientRect().height),
          grid: Math.round(document.getElementById('sw-calendar').scrollHeight),
        }));
        h.assert(paper.header === 'none', `The toolbar prints (display ${paper.header})`);
        h.assert(paper.body === 'rgb(255, 255, 255)', `The page prints on ${paper.body}, not white`);
        h.assert(paper.calendar >= paper.grid - 2,
          `The calendar prints ${paper.calendar}px tall around a ${paper.grid}px day: the rest would only overflow`);
        h.assert(await cell(seeded.first).isVisible() && await cell(seeded.second).isVisible(),
          'An appointment is missing from the printed day');
        await h.screenshot(page, config.screenshotDir, 'schedule-workspace-print-day');
      } finally {
        await page.evaluate(() => window.dispatchEvent(new Event('afterprint')));
        await page.emulateMedia({ media: 'screen' });
      }
      await page.waitForFunction(expected => Math.abs(document.getElementById('sw-calendar')
        .getBoundingClientRect().height - expected) <= 2, onScreen);
    });

    await s.step(STEP.menu, async () => {
      // The throwaway never chose a navigation mode, so it has focused mode
      // (UserProperty.resolveScheduleNavigationMode), and the workspace hands that mode to the top
      // menu as the legacy day page's openScheduleSection uses it.
      const workspaceUrl = page.url();
      const tickler = page.locator('a:has(#oscar_new_tickler)');
      // Alt-click escapes the shell: a plain tab, without scheduleNav, and the workspace stays put.
      await page.keyboard.down('Alt');
      let plain;
      try {
        plain = await ui.clickOpensPopup(page, tickler, { context, recorder, label: 'workspace-tickler-tab', timeout: 20000 });
      } finally {
        await page.keyboard.up('Alt');
      }
      await plain.waitForLoadState('domcontentloaded');
      const plainUrl = new URL(plain.url());
      h.assert(plainUrl.pathname.includes('/tickler/'), `Alt-click on Tickler opened ${h.pathOnly(plain.url())}`);
      h.assert(plainUrl.searchParams.get('scheduleNav') === null, 'Alt-click on Tickler kept the schedule shell');
      await plain.close();
      h.assert(page.url() === workspaceUrl, 'Alt-click on Tickler moved the workspace page');

      // This document's collector goes with it on the navigation below, and Back may load a new one,
      // so check what every step so far may have reported before leaving it.
      await assertNoViolations(page, 'the workspace before Tickler navigation');
      // A click opens the section in place inside the schedule shell, its top menu and all.
      await Promise.all([
        page.waitForURL(url => new URL(String(url)).pathname.includes('/tickler/'), { timeout: 30000 }),
        tickler.click(),
      ]);
      h.assert(new URL(page.url()).searchParams.get('scheduleNav') === '1', 'The Tickler opened outside the schedule shell');
      await page.locator('#oscar_new_tickler').waitFor({ state: 'attached' });
      // Only so the screenshot shows the loaded list; the step does not depend on it.
      await page.waitForLoadState('networkidle', { timeout: 10000 }).catch(() => {});
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-menu-focused');

      await page.goBack({ waitUntil: 'domcontentloaded' });
      h.assert(new URL(page.url()).pathname.endsWith('/schedule/workspace'),
        `Back from the Tickler landed on ${h.pathOnly(page.url())}, not the workspace`);
      await settled(page);
    });

    await s.step(STEP.legacyLink, async () => {
      await assertNoViolations(page, 'the workspace');
      await Promise.all([
        page.waitForURL(url => new URL(String(url)).pathname.endsWith('/provider/providercontrol'), { timeout: 30000 }),
        page.locator('#sw-legacy').click(),
      ]);
      h.assert(new URL(page.url()).searchParams.get('scheduleView') === 'legacy', 'The legacy link lost scheduleView=legacy');
      await page.locator(`a[onclick*="appointment_no=${seeded.second}&"]`).first().waitFor({ state: 'attached' });
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-legacy-link');
    });

    await s.step(STEP.origin, async () => {
      const foreign = requested.filter(url => !/^(data|blob|about):/.test(url) && new URL(url).origin !== origin);
      h.assert(foreign.length === 0, `${foreign.length} request(s) left the CARLOS origin: ${foreign.map(h.pathOnly).join(', ')}`);
    });
  } finally {
    await context.close().catch(() => {});
  }
}

if (require.main === module) runWorkflow('schedule-workspace', workflow, { openPatient: true, openMaster: false });
module.exports = { workflow, STEP };
