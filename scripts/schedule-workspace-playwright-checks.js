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
 *   - both schedules disable a stored external HTTP health-number link and keep the HTTPS warning;
 *   - a document opens in a session that has only seen the workspace, with the names of its linked
 *     providers (the session's providerBean, which only the legacy day sheet used to fill);
 *   - a browser that prefers a language CARLOS has no words in, and then French, gets the whole page in
 *     French, like the top menu;
 *   - the E link of a visit on 5 January opens a chart whose new note is headed with that day, from the
 *     workspace and from the legacy day sheet (the chart takes no date without two-digit months and days);
 *   - with the keyboard, Enter on an appointment's M link opens the master record, not the edit form
 *     of the appointment around it, and Enter on a time of the time column books it;
 *   - the times that book are buttons a screen reader finds in the day and in the timeline, named with the
 *     time on the screen and the minutes they book; in the week, where they book nothing, the headings'
 *     day buttons are found instead;
 *   - with two providers on the screen the arrow keys choose whose time Enter books: the heading of the
 *     provider chosen is marked, and a pointer's click on the shared time column books nothing;
 *   - the status icon stores the next status (the row in MariaDB matches the answer), and the
 *     appointment is repainted in the new status's colour;
 *   - that click on an appointment moved to another time since it was drawn is answered 409: the status
 *     stays, and the schedule is read again and shows the new time with a notice;
 *   - dragging onto the other appointment is answered 428, the page asks, and declining leaves the
 *     row where it was; confirming sends back exactly the code the server asked about
 *     (acknowledged=overlap) and stores the move; dragging to a free slot stores the new time;
 *   - with the two appointments side by side and no room for their links, the pointer passing from one
 *     to the other is always on the one drawn under it, and "..." opens the rest of a line, also
 *     after a drag;
 *   - a notice that goes while an appointment is being dragged moves no row: it is stored at the row it
 *     was let go on;
 *   - while the button is down on the calendar a refresh reads nothing and a move answered 428 asks
 *     nothing; both follow the release, and the question names the appointment and its new time;
 *   - the keyboard shows an appointment's details, its time and whole name are there for a screen reader,
 *     and after a refresh the focus is still on the link it was on;
 *   - a click whose pointer slips a few pixels opens one booking form;
 *   - dragging over free time opens the booking form for the minutes selected (11:00 to 11:44,
 *     45 minutes), and nothing is booked until that form is saved;
 *   - the template strip has the code on every slot, beside the appointments, described on hover;
 *   - the provider header's * button and the * key hide and show the reasons; while they are hidden the
 *     address of the encounter link has no reason, but a tab opened from it with the middle button does;
 *   - reasons hidden while a move waits for its answer are gone from the page at once, before the answer;
 *   - a booking form that the browser blocks after quick search's Appt is offered under a button, which
 *     opens it;
 *   - in a narrow window the main menu goes on in a second row, so that Logout can be reached;
 *   - after a move whose answer is lost, the visit's encounter link stays away over the next read, and
 *     preferences saved meanwhile open the page again only from the notice that says so;
 *   - the week, month and timeline views load, and Alt+N (the legacy month shortcut) opens the month;
 *   - the month is the legacy sheet (ivory days, the date red on yellow) with last month and next
 *     month below it, whose buttons keep the keyboard while they step the month; a week of the strip
 *     opens the week view, and the strip leaves with the month;
 *   - with weekends left out of the week view, the month still starts on Sunday and a Monday's number
 *     opens that day (the week number once covered it);
 *   - with 45-minute slots from 08:00 to midnight, which do not divide those hours, a visit at 23:00 is
 *     drawn at 23:00, and a click far into the last cell, in the day and in the timeline, opens the
 *     booking form for 23:45 to 23:59;
 *   - a visit from 16:00 to 08:29 the next morning is drawn from 16:00 on its own day and up to 08:30 on
 *     the next, by the workspace and by the legacy day sheet, whose edit link keeps the date it starts;
 *   - a day opened on either schedule leaves one row in the audit log (who, which day, whose schedule,
 *     which patients by number, never by name); a refresh of the same day leaves none;
 *   - printing, in the browser's order (beforeprint, then print media), leaves the toolbar off the
 *     paper and prints the day, the timeline and the week as a table no wider than the paper, on white,
 *     headed with the date, with every appointment in the row it starts in and its status icon;
 *     afterprint takes the table out of the page; a day still being read prints a note saying so, and
 *     so does a schedule with a move that has not been answered;
 *   - the main menu, under the page's policy, still opens the Tickler popup;
 *   - Open legacy schedule opens the legacy day sheet, which shows the moved appointment and stays
 *     legacy (scheduleView=legacy), on its next day too, whose link does not say so; the bare
 *     schedule address then opens the workspace again; the link the server writes into a month opened
 *     without a date, for a page whose scripts did not load, opens the legacy month;
 *   - Preferences offers the clinic default beside Yes and No; each choice opens the right schedule
 *     when it is saved, and saving an older Preferences page changes no choice made since;
 *   - nothing in the throwaway's browser context asked another origin for anything, and the page
 *     reported no Content-Security-Policy violation, console error or failed request.
 *
 * Fixtures: the throwaway login (lib/gap-provider-fixture.js: a provider number owning no
 * appointment rows; its property rows, the workspace choice among them, are removed with it), the
 * owned FAKE- patient, two appointments, one document routed to the throwaway and a group of the
 * throwaway and the test login, seeded by SQL.
 * Cleanup deletes the document with its routing, the appointment and archive rows by the throwaway's
 * number, then the throwaway, and asserts they are gone.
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
const { submitAndClose } = require('./gap-provider-preferences-save-all-playwright-checks');

/** The step labels; one place, so the script and the manifest agree. */
const STEP = {
  legacy: 'a provider who never chose still opens the legacy schedule',
  routed: 'a provider who chose the workspace lands on it at login, under its own policy',
  day: 'the day view draws both owned appointments with a status button and their reasons',
  document: 'a document opens in a session that has only seen the workspace, naming its linked provider',
  language: 'a browser that prefers German and then French gets the whole page in French, as its top menu is',
  visitDate: 'the chart of a visit on 5 January heads its note with that day, opened from either schedule',
  keyboard: 'Enter opens the link or books the time that has the focus',
  heard: 'a screen reader finds the times that book in the day and the timeline, and the days that open in the week',
  status: 'the status icon stores the next status',
  elsewhere: 'a status click on a visit a colleague has moved since stores nothing, and the schedule shows the new time',
  conflict: 'a drag onto a booked slot asks first, and declining leaves the appointment where it was',
  confirmed: 'confirming the overlap sends back the code that was asked about and stores the move',
  crowded: 'pointing at one of two visits side by side never covers the other; its hidden links open from "..."',
  move: 'a drag to a free slot stores the new time',
  unread: 'a moved visit says its new time at once, and its E link opens nothing, the edit form included, until the schedule is read again',
  notice: 'a notice that goes during a drag moves no row: the appointment is stored where it was let go',
  held: 'while the button is down on the calendar no refresh replaces it and no question comes up; both follow the release',
  focus: 'a refresh leaves the keyboard on the link it was on, with the details of its visit shown',
  slipped: 'a click whose pointer slips opens one booking form',
  touch: 'after a finger opened or moved a visit, a click of the mouse on a free time still books',
  select: 'dragging over free time opens the booking form for the minutes selected',
  template: 'the template strip names the code of every slot, and its booking rule holds from the first slot to the last',
  reason: 'the * button and the * key hide and show the reasons',
  address: 'the address of a link pointed at has no reason while reasons are hidden, and a new tab opened by hand has it',
  concealed: 'reasons hidden while a move waits for its answer are gone at once, not after it',
  blocked: 'a booking form the browser blocks after a search opens from the button that says so',
  narrow: 'a menu too long for the window goes on in a second row, Logout included',
  lostChoice: 'a group choice the server does not confirm leaves the selector on the group shown, and Reload page opens the schedule',
  lostMove: 'a move without an answer keeps the links of the old time away, and saved preferences open the page again only once that is read',
  several: 'with two providers shown the arrow keys choose whose time Enter books, and a click on the shared time books none',
  views: 'the week, month and timeline views load, and Alt+N opens the month',
  month: 'the month is the legacy sheet, with last and next month below it whose weeks open the week view',
  weekends: 'without weekends in the week view the month still starts on Sunday, and a Monday opens its day',
  midnight: 'in 45-minute slots to midnight a late visit is drawn at its time, and the last slot books to the end of the day',
  overnight: 'a visit past midnight is drawn on both of its days by either schedule, and its link still names the day it starts',
  audit: 'each view opened on either schedule leaves one row in the audit log naming its patients, and reading it again leaves none',
  zone: 'in a browser whose own clocks skip 02:00 that night, a visit goes to 02:30 and free time at 02:00 books 02:00',
  print: 'the day, the timeline and the week print whole, as a table under their date, and a day not read yet says so',
  menu: 'the main menu follows the saved navigation mode: Alt-click opens a plain Tickler tab, a click opens it in place in the schedule shell',
  legacyLink: 'Open legacy schedule opens the legacy day sheet and stays there until the schedule is asked for afresh',
  preference: 'Preferences offers the clinic default beside Yes and No, and an older Preferences page undoes no newer choice',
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
    // The line's place is the address that was refused: another one's line stays, whatever its status.
    if (statuses.includes(status) && entry.location.url === response.url()) recorder.consoleIssues.splice(i, 1);
  }
}

/**
 * A wait that starts before the click it is for and is awaited after it. When something in between
 * fails, nothing awaits it any more, and its own failure (the browser closes) would end this process
 * before the fixtures are removed and the reason is reported. Awaited, it fails as before.
 */
function awaitedLater(wait) {
  wait.catch(() => {});
  return wait;
}

/**
 * The addresses that other windows ask for from now on, until stop(). A request is known at once; the
 * context's page event waits for the window's first answer, which a slow form gives too late to be counted.
 */
function windowsAsked(context, page) {
  const asked = [];
  const count = request => {
    if (!request.isNavigationRequest() || request.redirectedFrom()) return;
    let own = false;
    // A new window has no frame yet when it asks for its first page.
    try { own = request.frame().page() === page; } catch { own = false; }
    if (!own) asked.push(new URL(request.url()).pathname);
  };
  context.on('request', count);
  return { asked, stop: () => context.off('request', count) };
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

/** Whether the clinic opens the workspace for a provider who has made no choice of their own. */
function clinicOpens(sql) {
  return sql.value(`SELECT COUNT(*) FROM SystemPreferences
    WHERE name='schedule_workspace_default_enabled' AND value='true'`) !== '0';
}

/** A legacy link is still recognizable, but cannot carry patient details into a navigation. */
async function checkQuickLinks(scope) {
  const blocked = scope.locator('[role="link"][aria-disabled="true"]').filter({hasText: /^ZB$/}).first();
  await blocked.waitFor({state: 'attached'});
  h.assert((await blocked.getAttribute('title')).includes('HTTPS'), 'The disabled link does not explain why');
  h.assert(await blocked.evaluate(node => !node.closest('a, [href], [data-url], [onclick]')
    && !node.querySelector('a, [href], [data-url], [onclick]')), 'The disabled quick link still has a destination');
  const looksDisabled = () => blocked.evaluate(node => {
    const style = getComputedStyle(node);
    return style.cursor === 'not-allowed' && style.textDecorationLine === 'line-through';
  });

  // Reach the unavailable link from the previous control, and leave it without activating
  // the link or the appointment around it. The explanation must be readable without hover.
  const page = blocked.page();
  await blocked.focus();
  await page.keyboard.press('Shift+Tab');
  await page.keyboard.press('Tab');
  h.assert(await blocked.evaluate(node => node === document.activeElement), 'Tab skipped the disabled quick link');
  h.assert(await looksDisabled(), 'Keyboard focus made the disabled quick link look clickable');
  const reason = page.locator('.blocked-quick-link:focus + .blocked-quick-link-reason');
  h.assert(await reason.isVisible() && (await reason.innerText()).includes('HTTPS'),
    'Keyboard focus did not show the HTTPS explanation');
  const pageCount = page.context().pages().length;
  const address = page.url();
  await page.keyboard.press('Enter');
  await page.keyboard.press('Space');
  h.assert(await blocked.evaluate(node => node === document.activeElement)
    && page.url() === address && page.context().pages().length === pageCount, 'A disabled link handled an activation key');
  await page.keyboard.press('Tab');
  h.assert(await reason.count() === 0, 'Tab did not leave the disabled quick link');
  await blocked.hover();
  h.assert(await looksDisabled(), 'Hover made the disabled quick link look clickable');
  await page.mouse.move(0, 0);

  // A health-number link deliberately hides its address on hover. Observe the popup call
  // without sending the synthetic number to another site or leaving the schedule.
  const secure = scope.locator('a[title*="WARNING"]').filter({hasText: /^ZS$/}).first();
  h.assert(await secure.getAttribute('href') === '#', 'The HTTPS link should hide its destination on hover');
  for (const [link, expected] of [[blocked, []], [secure, ['https://example.invalid/?hin=0000007478']]]) {
    const opened = await link.evaluate(node => {
      const urls = [];
      const original = window.open;
      const popup = window.popupPage2;
      try {
        window.open = window.popupPage2 = url => { urls.push(url); return null; };
        node.click();
      } finally {
        window.open = original;
        window.popupPage2 = popup;
      }
      return urls;
    });
    h.assert(JSON.stringify(opened) === JSON.stringify(expected), 'Unexpected quick-link navigation');
  }
}

async function workflow(s) {
  const { sql, config, recorder, marker, patient } = s;
  const origin = new URL(config.baseUrl).origin;

  await s.step(STEP.legacy, async () => {
    // Without a choice of its own (only "true" and "false" are one: ScheduleWorkspacePreferenceResolver)
    // the login follows the clinic, which may have opted everyone in.
    const own = sql.value(`SELECT COALESCE(MAX(value),'') FROM property
      WHERE provider_no=${h.sqlString(s.provider)} AND name='schedule_open_workspace'`);
    const workspace = own === 'true' || (own !== 'false' && clinicOpens(sql));
    const path = new URL(s.schedule.url()).pathname;
    h.assert(path.endsWith('/schedule/workspace') === workspace,
      `The shared test login opened ${path}, not the ${workspace ? 'workspace' : 'legacy schedule'}`);
    h.assert(await s.schedule.locator('#sw-calendar').count() === (workspace ? 1 : 0),
      `The shared test login was ${workspace ? 'not ' : ''}shown the workspace`);
  });

  const fixture = createUnbookedThrowaway(s);
  registerAppointmentCleanup(s, fixture);
  const owner = h.sqlString(fixture.providerNo);
  sql.execute(`INSERT INTO property (name,value,provider_no) VALUES ('schedule_open_workspace','true',${owner})`);
  // The throwaway's cleanup owns both preference tables. Seed the old address before login.
  const suffix = h.sqlString('example.invalid/?hin=${demographicHin}');
  sql.execute(`UPDATE demographic SET hin='0000007478' WHERE demographic_no=${patient} AND last_name=${h.sqlString(marker)};
    INSERT INTO ProviderPreference (providerNo,startHour,endHour,everyMin,colourTemplate,
      printQrCodeOnPrescriptions,lastUpdated,appointmentScreenLinkNameDisplayLength,defaultDoNotDeleteBilling)
      VALUES (${owner},8,18,15,'deepblue',0,NOW(),3,0);
    INSERT INTO ProviderPreferenceAppointmentScreenQuickLink (providerNo,name,url) VALUES
      (${owner},'ZB',CONCAT('http://',${suffix})),(${owner},'ZS',CONCAT('https://',${suffix}))`);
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
  // The schedule opens on the application's today. Around midnight that can differ from the runner's and
  // from the database's CURDATE(), whose time zones need not be the application's.
  const { today } = await page.evaluate(() => JSON.parse(document.body.getAttribute('data-sw-config') || '{}'));
  h.assert(/^\d{4}-\d{2}-\d{2}$/.test(today), `The workspace says today is "${today}"`);
  const seeded = {};
  for (const [label, start, end] of [['first', '09:00:00', '09:14:00'], ['second', '09:30:00', '09:44:00']]) {
    seeded[label] = h.insertId(sql, `INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,
        demographic_no,reason,notes,status,createdatetime,updatedatetime,creator,lastupdateuser)
      VALUES (${owner},${h.sqlString(today)},${h.sqlString(start)},${h.sqlString(end)},${h.sqlString(`${marker},Workflow`)},
        ${patient},${h.sqlString(`${marker} ${label}`)},'','t',NOW(),NOW(),${h.sqlString(s.provider)},${h.sqlString(s.provider)})`,
    `${label} appointment`);
  }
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
      await checkQuickLinks(cell(seeded.first));
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-day');
    });

    await s.step(STEP.document, async () => {
      const document = h.insertId(sql, `INSERT INTO document (doctype,docdesc,docxml,docfilename,doccreator,responsible,source,
          status,contenttype,public1,observationdate,number_of_pages,restrictToProgram,abnormal,contentdatetime,updatedatetime)
        VALUES ('others',${h.sqlString(marker)},'',${h.sqlString(`${marker}.pdf`)},${owner},${owner},'','A','application/pdf',0,
          CURDATE(),1,0,0,NOW(),NOW())`, 'document');
      s.cleanup(() => {
        sql.execute(`DELETE FROM providerLabRouting WHERE lab_type='DOC' AND lab_no=${document};
          DELETE FROM ctl_document WHERE document_no=${document}; DELETE FROM document WHERE document_no=${document}`);
        h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM document WHERE document_no=${document})
          + (SELECT COUNT(*) FROM providerLabRouting WHERE lab_type='DOC' AND lab_no=${document})`) === '0',
        'The owned document remains');
      });
      sql.execute(`INSERT INTO ctl_document (module,module_id,document_no,status) VALUES ('demographic',-1,${document},'A');
        INSERT INTO providerLabRouting (provider_no,lab_no,status,lab_type,timestamp) VALUES (${owner},${document},'N','DOC',NOW())`);
      const name = sql.value(`SELECT CONCAT(last_name,', ',first_name) FROM provider WHERE provider_no=${owner}`);
      const response = await context.request.get(`${String(config.baseUrl).replace(/\/$/, '')}/documentManager/ViewShowDocument`
        + `?inWindow=true&segmentID=${document}&providerNo=${encodeURIComponent(fixture.providerNo)}&searchProviderNo=0&status=N`);
      h.assert(response.status() === 200, `The document was answered ${response.status()}`);
      // The active providers are cached for five minutes, so the throwaway of a moment ago can still
      // be listed by its number; either way the page read the names from the session.
      const list = ((await response.text()).split('removeLink(')[0] || '').slice(-600);
      h.assert(list.includes(name) || list.includes(fixture.providerNo), 'The document does not list its linked provider');
    });

    await s.step(STEP.language, async () => {
      const words = async accepted => {
        const response = await context.request.get(`${String(config.baseUrl).replace(/\/$/, '')}/schedule/workspace?mode=day`,
          { headers: { 'Accept-Language': accepted } });
        return page.evaluate(html => {
          const written = new DOMParser().parseFromString(html, 'text/html');
          return [written.documentElement.lang, written.querySelector('#firstMenu li').textContent.trim(),
            written.getElementById('sw-legacy').textContent.trim()].join(' | ');
        }, await response.text());
      };
      const french = await words('fr');
      h.assert(french.startsWith('fr | ') && french !== (await words('en')).replace('en', 'fr'), `The French page has ${french}`);
      const second = await words('de-DE,de;q=0.9,fr;q=0.8');
      h.assert(second === french, `With German first the page has ${second}, not ${french}`);
    });

    await s.step(STEP.visitDate, async () => {
      const year = Number(today.slice(0, 4)) + 1;
      const visit = h.insertId(sql, `INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,
          demographic_no,reason,notes,status,createdatetime,updatedatetime,creator,lastupdateuser)
        VALUES (${owner},'${year}-01-05','09:00:00','09:14:00',${h.sqlString(`${marker},Workflow`)},${patient},
          ${h.sqlString(`${marker} January`)},'','t',NOW(),NOW(),${h.sqlString(s.provider)},${h.sqlString(s.provider)})`,
      'January appointment');
      const root = String(config.baseUrl).replace(/\/$/, '');
      const answer = await (await context.request.get(`${root}/schedule/workspace/events?mode=day`
        + `&start=${year}-01-05&end=${year}-01-06`)).json();
      const drawn = answer.appointments.find(entry => String(entry.id) === String(visit));
      const sheet = await (await context.request.get(`${root}/provider/providercontrol?year=${year}&month=1&day=5&view=0`
        + '&displaymode=day&dboperation=searchappointmentday&scheduleView=legacy')).text();
      const urls = { workspace: drawn && drawn.links.find(link => link.kind === 'encounter').url,
        'the legacy day sheet': (sheet.match(new RegExp(`'([^']*/IncomingEncounter\\?[^']*&appointmentNo=${visit}&[^']*)'`)) || [])[1] };
      for (const [from, url] of Object.entries(urls)) {
        h.assert(url, `No encounter link from ${from}`);
        const chart = await context.newPage();
        await chart.goto(new URL(url, root).href, { waitUntil: 'domcontentloaded' });
        const note = chart.locator('textarea[name="caseNote_note"]').first();
        await note.waitFor({ state: 'attached' });
        const heading = (await note.inputValue()).trim().split('\n')[0];
        h.assert(heading.startsWith(`[05-Jan-${year} `), `From ${from} the note is headed "${heading}"`);
        await chart.close();
      }
    });

    await s.step(STEP.keyboard, async () => {
      const open = async (control, path) => {
        await control.focus();
        const opened = awaitedLater(context.waitForEvent('page', { timeout: 20000 }));
        await page.keyboard.press('Enter');
        const popup = await opened;
        try {
          await popup.waitForURL(url => new URL(String(url)).pathname.startsWith('/'), { timeout: 20000 });
          const url = new URL(popup.url());
          h.assert(url.pathname.endsWith(path), `Enter opened ${h.pathOnly(popup.url())}, not ${path}`);
          await popup.waitForLoadState('domcontentloaded');
          return url.searchParams;
        } finally {
          await popup.close().catch(() => {});
        }
      };
      await open(cell(seeded.first).locator('.sw-link-master'), '/demographic/DemographicEdit');
      const asked = await open(page.locator('[title^="11:15am - "]').first(), '/appointment/addappointment');
      h.assert(asked.get('provider_no') === fixture.providerNo && asked.get('start_time') === '11:15',
        `The time booked ${asked.get('start_time')} for ${asked.get('provider_no')}`);
    });

    await s.step(STEP.heard, async () => {
      const base = `${String(config.baseUrl).replace(/\/$/, '')}/schedule/workspace`;
      const drawn = page.locator('[data-sw-minute][title^="11:15am - "]');
      // By role, which sees what a screen reader is given: nothing inside an aria-hidden element.
      const heard = page.getByRole('button', { name: /^11:15 .*11:15am - / });
      for (const mode of ['timeline', 'week', 'day']) {
        await assertNoViolations(page, `the view before the ${mode}`);
        await page.goto(`${base}?mode=${mode}${mode === 'week' ? `&provider_no=${fixture.providerNo}` : ''}`,
          { waitUntil: 'domcontentloaded' });
        await settled(page);
        await drawn.first().waitFor({ state: 'attached' });
        const times = await heard.count();
        h.assert(times === (mode === 'week' ? 0 : 1), `A screen reader finds ${times} button(s) for 11:15 in the ${mode}`);
        if (mode === 'week') {
          const days = page.locator('.sw-week-day-link');
          const found = [await days.count(), await page.getByRole('button').and(days).count()];
          h.assert(found[0] > 0 && found[0] === found[1], `A screen reader finds ${found[1]} of the week's ${found[0]} day buttons`);
        }
      }
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    await s.step(STEP.status, async () => {
      // Listen for the reload before the click: it can follow the answer before a later wait starts.
      const reload = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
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

    await s.step(STEP.elsewhere, async () => {
      const mark = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      const [, start, end, status] = row(seeded.first);
      // Another time in the same column: the provider and the status stay what this page still shows.
      const colleagueMoves = (from, to) => sql.execute(`UPDATE appointment SET start_time=${h.sqlString(`${from}:00`)},
        end_time=${h.sqlString(`${to}:00`)},updatedatetime=updatedatetime + INTERVAL 60 SECOND
        WHERE appointment_no=${h.sqlString(seeded.first)}`);
      const top = async () => (await event(seeded.first).boundingBox()).y;
      const drawnAt = await top();
      colleagueMoves('10:30', '10:44');
      const reload = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      const [response] = await Promise.all([
        page.waitForResponse(r => isApi(r, '/schedule/workspace/status', 'POST')),
        cell(seeded.first).locator('.sw-status').click(),
      ]);
      h.assert(response.status() === 409, `The status of a visit moved meanwhile was answered ${response.status()}, not 409`);
      h.assert(row(seeded.first)[3] === status, 'The click changed the status of a visit no longer at the time it showed');
      await reload;
      await settled(page);
      await page.locator('#sw-notices .sw-notice').first().waitFor({ state: 'visible' });
      // The console names the refusal only some time after the answer is in.
      excuse(recorder, response, 409, mark);
      h.assert(await top() > drawnAt, 'The visit is still drawn at the time it was moved from');
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-changed-elsewhere');

      colleagueMoves(start, end);
      const back = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      await page.evaluate(() => window.refresh());
      await back;
      await settled(page);
      h.assert(await top() === drawnAt, 'The visit is not back where the steps after this one expect it');
      await page.locator('#sw-notices .sw-notice-close').first().click();
    });

    await s.step(STEP.conflict, async () => {
      const mark = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      let response;
      const dialogs = await h.withExpectedDialogs(page, async () => {
        // Wait for the confirm itself, not a fixed delay: the page opens it only after reading the
        // 428, and one that opened after this body returned would reach the strict handler instead.
        const asked = awaitedLater(page.waitForEvent('dialog', { timeout: 15000 }));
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
      const reload = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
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

    await s.step(STEP.crowded, async () => {
      // Both appointments are at 09:00 now. A narrow window leaves neither line room for its links.
      await page.setViewportSize({ width: 560, height: VIEWPORT.height });
      try {
        await page.waitForFunction(ids => ids.every(id => {
          const line = document.querySelector(`[data-sw-appointment="${id}"]`);
          return line && line.clientWidth > 0 && line.scrollWidth > line.clientWidth;
        }), Object.values(seeded));
        const boxes = await Promise.all(Object.values(seeded).map(async id => ({ id, box: await event(id).boundingBox() })));
        const [left, right] = boxes.sort((a, b) => a.box.x - b.box.x);
        h.assert(left.box.x + left.box.width <= right.box.x + 1, 'The two 09:00 appointments are not side by side');
        const y = left.box.y + left.box.height / 2;
        const over = x => page.evaluate(([at, height]) => {
          const hit = document.elementFromPoint(at, height)?.closest('.sw-event')?.querySelector('[data-sw-appointment]');
          return hit ? hit.getAttribute('data-sw-appointment') : 'nothing';
        }, [x, y]);
        await page.mouse.move(left.box.x + 30, y);
        for (let x = left.box.x + 30; x < right.box.x + 60; x += 6) {
          await page.mouse.move(x, y);
          const expected = x < left.box.x + left.box.width ? left.id : right.id;
          // One pixel either side of the edge belongs to whichever the browser says.
          if (Math.abs(x - right.box.x) < 2) continue;
          h.assert(await over(x) === expected, `At ${Math.round(x)} the pointer is on ${await over(x)}, not on ${expected}`);
        }
        await cell(left.id).locator('.sw-appt-more').click();
        const link = await cell(left.id).locator('.sw-link').last().boundingBox();
        h.assert(await page.evaluate(([x, height]) => !!document.elementFromPoint(x, height)?.closest('.sw-link'),
          [link.x + link.width / 2, link.y + link.height / 2]), 'The last link is still hidden after "..."');
        await h.screenshot(page, config.screenshotDir, 'schedule-workspace-side-by-side');
        await page.mouse.move(left.box.x + 30, left.box.y + 200);
        h.assert(await page.locator('.sw-appt-open').count() === 0, 'The line stayed open after the pointer left it');

        // A drag back to where it began moves nothing, but the calendar has drawn the line again.
        const drawn = await cell(left.id).elementHandle();
        const [x, top] = [left.box.x + 8, left.box.y + 5];
        await page.mouse.move(x, top);
        await page.mouse.down();
        await page.mouse.move(x, top + 60, { steps: 8 });
        await page.mouse.move(x, top, { steps: 8 });
        await page.mouse.up();
        // The copy that followed the pointer slides back first.
        await page.waitForFunction(id => document.querySelectorAll(`[data-sw-appointment="${id}"]`).length === 1, left.id);
        h.assert(await drawn.evaluate(node => !node.isConnected), 'The drag did not draw the line again');
        const windows = windowsAsked(context, page);
        await cell(left.id).locator('.sw-appt-more').click();
        await page.waitForTimeout(500);
        windows.stop();
        h.assert(await cell(left.id).evaluate(node => node.classList.contains('sw-appt-open')),
          '"..." does not open the line after a drag');
        h.assert(windows.asked.length === 0, `After a drag, "..." opened ${windows.asked}`);
        await page.mouse.move(left.box.x + 30, left.box.y + 200);
      } finally {
        await page.setViewportSize(VIEWPORT);
      }
      await settled(page);
    });

    await s.step(STEP.move, async () => {
      const reload = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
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

    await s.step(STEP.unread, async () => {
      const mark = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      const visit = cell(seeded.second);
      const encounter = visit.locator('.sw-link-encounter');
      const startTime = () => encounter.evaluate(link => link.href && new URL(link.href).searchParams.get('startTime'));
      h.assert(await startTime() === '10:00:00', `The E link says ${await startTime()}, not the 10:00:00 the visit is at`);
      const events = '**/schedule/workspace/events?**';
      await context.route(events, route => route.fulfill({ status: 500, contentType: 'text/plain', body: 'FAKE failure' }));
      const failed = [];
      const collect = r => { if (isApi(r, '/schedule/workspace/events', 'GET')) failed.push(r); };
      page.on('response', collect);
      try {
        await Promise.all([
          page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST') && r.status() === 200),
          dragTo(page, event(seeded.second), '10:15am'),
        ]);
        await page.locator('[data-sw-notice="loadFailed"]').waitFor({ state: 'visible' });
        await page.waitForFunction(id => document.querySelectorAll(`[data-sw-appointment="${id}"]`).length === 1, seeded.second);
        const spoken = await visit.locator('.sw-spoken').textContent();
        h.assert(spoken.startsWith('10:15-10:29 '), `A screen reader is told "${spoken.slice(0, 12)}", not 10:15-10:29`);
        // Read at once: the tooltip may be closing.
        const left = await page.evaluate(() => document.querySelector('#sw-tooltip .sw-tooltip-time')?.textContent || '');
        h.assert(left === '' || left === '10:15-10:29', `Where the visit was let go the tooltip still says ${left}`);
        await page.mouse.move(5, 5);
        await event(seeded.second).hover();
        await page.locator('#sw-tooltip .sw-tooltip-time', { hasText: '10:15-10:29' }).waitFor({ state: 'visible' });
        await h.screenshot(page, config.screenshotDir, 'schedule-workspace-moved-unread');
        h.assert(await encounter.getAttribute('aria-disabled') === 'true' && !await startTime(),
          `The E link of the moved visit still says ${await startTime()}`);
        const windows = windowsAsked(context, page);
        const box = await encounter.boundingBox();
        for (const button of ['left', 'middle']) {
          await page.mouse.click(box.x + box.width / 2, box.y + box.height / 2, { button });
        }
        await page.locator('[data-sw-notice="rangeLoading"]').waitFor({ state: 'visible' });
        await page.waitForTimeout(500);
        windows.stop();
        h.assert(windows.asked.length === 0, `A press on the E link of the moved visit opened ${windows.asked}`);
        const [chart] = await Promise.all([context.waitForEvent('page', { timeout: 15000 }), visit.locator('.sw-link-master').click()]);
        await chart.waitForURL(/\/demographic\/DemographicEdit\?/, { waitUntil: 'domcontentloaded' });
        await chart.close();
      } finally {
        page.off('response', collect);
        await context.unroute(events);
      }
      await settled(page);
      failed.forEach(response => excuse(recorder, response, 500, mark));
      const reload = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET') && r.status() === 200));
      await page.locator('[data-sw-notice="loadFailed"] .sw-notice-action').click();
      await reload;
      await settled(page);
      h.assert(await startTime() === '10:15:00', `Read again, the E link says ${await startTime()}, not 10:15:00`);
      const back = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      await Promise.all([
        page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST') && r.status() === 200),
        dragTo(page, event(seeded.second), '10:00am'),
      ]);
      await back;
      await settled(page);
      await page.mouse.move(5, 5);
    });

    await s.step(STEP.notice, async () => {
      const notice = page.locator('[data-sw-notice="moved"]');
      await notice.waitFor({ state: 'visible' });
      const from = await event(seeded.second).boundingBox();
      const x = from.x + from.width - 8;
      const calendar = () => page.locator('#sw-calendar').boundingBox();
      const top = (await calendar()).y;
      await page.mouse.move(x, from.y + 5);
      await page.mouse.down();
      await page.mouse.move(x, from.y + 11, { steps: 3 });
      await notice.waitFor({ state: 'detached' });
      h.assert((await calendar()).y === top, 'The schedule moved when the notice went');
      const slot = await page.locator('[title^="10:30am - "]').first().boundingBox();
      await page.mouse.move(x, slot.y + 5, { steps: 12 });
      const reload = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      const answered = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST')));
      await page.mouse.up();
      h.assert((await answered).status() === 200, `The move was answered ${(await answered).status()}`);
      h.assert(row(seeded.second)[1] === '10:30', `Let go on the 10:30 row, it is stored at ${row(seeded.second)[1]}`);
      await reload;
      await settled(page);
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-notice');
    });

    await s.step(STEP.held, async () => {
      const box = await event(seeded.first).boundingBox();
      const free = await page.locator('[title^="11:00am - "]').first().boundingBox();
      const toolbar = await page.locator('#ivoryBar').boundingBox();
      const press = async () => {
        await page.mouse.move(box.x + box.width / 2, free.y + 5);
        await page.mouse.down();
      };
      // Off the calendar, so that what the button was held for selects and books nothing.
      const release = async () => {
        await page.mouse.move(toolbar.x + toolbar.width / 2, toolbar.y + 3, { steps: 6 });
        await page.mouse.up();
      };
      const reads = [];
      const count = (request) => {
        if (new URL(request.url()).pathname.endsWith('/schedule/workspace/events')) reads.push(request);
      };
      page.on('request', count);
      try {
        await press();
        await page.evaluate(() => window.refresh());
        await page.waitForTimeout(300);
        h.assert(reads.length === 0, 'A refresh read the schedule while the button was down on it');
        const read = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
        await release();
        await read;
      } finally {
        page.off('request', count);
      }
      await settled(page);

      // The move of the second appointment onto the first is answered once the button is down again.
      const mark = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      let answer;
      const pressed = new Promise(resolve => { answer = resolve; });
      const route = '**/schedule/workspace/move';
      await page.route(route, async (request) => {
        const response = await request.fetch();
        await pressed;
        await request.fulfill({ response });
      });
      const before = row(seeded.second).join(' ');
      try {
        const answered = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST')));
        await dragTo(page, event(seeded.second), '09:00am');
        await press();
        const early = [];
        const note = dialog => early.push(dialog.type());
        page.on('dialog', note);
        const dialogs = await h.withExpectedDialogs(page, async () => {
          answer();
          const response = await answered;
          await response.finished();
          await page.waitForTimeout(300);
          h.assert(early.length === 0, 'The question came up while the button was down');
          const asked = awaitedLater(page.waitForEvent('dialog', { timeout: 15000 }));
          await release();
          await asked;
          excuse(recorder, response, 428, mark);
        }, { accept: false });
        page.off('dialog', note);
        h.assert(dialogs.length === 1 && dialogs[0].text.toLowerCase().startsWith(marker.toLowerCase())
          && dialogs[0].text.includes(`${today} 09:00`),
        `The question does not name the appointment and its new time: ${JSON.stringify(dialogs.map(d => d.text))}`);
      } finally {
        answer();
        await page.unroute(route);
      }
      h.assert(row(seeded.second).join(' ') === before, 'Declining moved the appointment');
      await settled(page);
    });

    await s.step(STEP.focus, async () => {
      const focused = () => page.evaluate(() => {
        const node = document.activeElement;
        const visit = node.closest('[data-sw-appointment]');
        return `${visit ? visit.getAttribute('data-sw-appointment') : 'nothing'} ${node.getAttribute('data-sw-control')}`;
      });
      const link = cell(seeded.first).locator('.sw-link-encounter');
      // From the status icon to the link with the keyboard: only then are the details shown.
      await cell(seeded.first).locator('.sw-status').focus();
      const reached = () => link.evaluate(node => document.activeElement === node);
      // A visit has far fewer controls than this. The link is looked up each time: a refresh replaces it.
      for (let presses = 0; presses < 20 && !await reached(); presses++) await page.keyboard.press('Tab');
      h.assert(await reached(), `Tab did not reach the visit's encounter link; the focus is on ${await focused()}`);
      const details = page.locator('#sw-tooltip');
      await details.waitFor({ state: 'visible' });
      h.assert((await details.textContent()).toLowerCase().includes(marker.toLowerCase()),
        'The details shown for the keyboard do not name the patient');
      const spoken = (await cell(seeded.first).locator('.sw-spoken').textContent()) || '';
      h.assert(/\b0?9:00\b/.test(spoken) && spoken.toLowerCase().includes(marker.toLowerCase()),
        `A screen reader hears "${spoken}", not the time and the whole name`);
      const before = await focused();
      const drawn = await link.elementHandle();
      const reload = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      await page.evaluate(() => window.refresh());
      await reload;
      await page.waitForFunction(node => !node.isConnected, drawn);
      await settled(page);
      h.assert(before.startsWith(`${seeded.first} `) && await focused() === before,
        `The keyboard was on "${before}" and is on "${await focused()}" after the refresh`);
    });

    await s.step(STEP.slipped, async () => {
      const column = await event(seeded.first).boundingBox();
      const slot = await page.locator('[title^="11:00am - "]').first().boundingBox();
      const windows = windowsAsked(context, page);
      const opened = awaitedLater(context.waitForEvent('page', { timeout: 20000 }));
      try {
        await page.mouse.move(column.x + column.width / 2, slot.y + 4);
        await page.mouse.down();
        await page.mouse.move(column.x + column.width / 2 + 14, slot.y + 8, { steps: 4 });
        await page.mouse.up();
        const form = await opened;
        try {
          await form.waitForURL(url => new URL(String(url)).pathname.endsWith('/appointment/addappointment'));
          h.assert(new URL(form.url()).searchParams.get('start_time') === '11:00', 'The form is not for 11:00');
          await form.waitForLoadState('domcontentloaded');
        } finally {
          await form.close().catch(() => {});
        }
        h.assert(windows.asked.length === 1, `The click opened ${windows.asked.length} windows: ${windows.asked}`);
      } finally {
        windows.stop();
      }
    });

    await s.step(STEP.touch, async () => {
      // A computer with a touch screen and a mouse: the page's own browser gets fingers for this step.
      const devtools = await context.newCDPSession(page);
      const finger = (type, at) => devtools.send('Input.dispatchTouchEvent', { type, touchPoints: at ? [at] : [] });
      const corner = async () => {
        const box = await event(seeded.first).boundingBox();
        h.assert(box, 'The visit has no box to touch');
        return { x: box.x + box.width - 6, y: box.y + 5 };
      };
      const top = async time => (await page.locator(`[title^="${time} - "]`).first().boundingBox()).y;
      const opens = async (path, act) => {
        const windows = windowsAsked(context, page);
        try {
          const opened = awaitedLater(context.waitForEvent('page', { timeout: 10000 }));
          await act();
          const form = await opened;
          try {
            await form.waitForURL(url => new URL(String(url)).pathname.endsWith(path), { waitUntil: 'domcontentloaded' });
            h.assert(windows.asked.length === 1, `${windows.asked} opened, not one ${path}`);
            return new URL(form.url()).searchParams;
          } finally {
            await form.close().catch(() => {});
          }
        } finally {
          windows.stop();
        }
      };
      const mouseBooks = async after => {
        // FullCalendar takes no click for half a second after a touch: the browser makes one of the touch itself.
        await page.waitForTimeout(700);
        const x = (await corner()).x - 20;
        const y = await top('11:00am') + 4;
        const query = await opens('/appointment/addappointment', () => page.mouse.click(x, y));
        h.assert(query.get('start_time') === '11:00', `After ${after} the form is for ${query.get('start_time')}`);
      };
      /** Holds the visit until FullCalendar lifts it, and lets it go on another time. */
      const dragByTouch = async (from, to) => {
        const at = await corner();
        const down = await top(to) - await top(from);
        const reload = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
        const move = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST')));
        await finger('touchStart', at);
        await page.waitForTimeout(1300);
        for (let part = 1; part <= 8; part++) {
          await finger('touchMove', { x: at.x, y: at.y + down * part / 8 });
          await page.waitForTimeout(60);
        }
        await finger('touchEnd');
        h.assert((await move).status() === 200, 'The visit moved by a finger was not stored');
        await reload;
        await settled(page);
      };
      await devtools.send('Emulation.setTouchEmulationEnabled', { enabled: true });
      try {
        const at = await corner();
        await opens('/appointment/editappointment', async () => {
          await finger('touchStart', at);
          await finger('touchEnd');
        });
        await mouseBooks('a tap on a visit');
        await dragByTouch('09:00am', '11:30am');
        h.assert(row(seeded.first)[1] === '11:30', `A finger moved the visit to ${row(seeded.first)[1]}, not 11:30`);
        await mouseBooks('a drag with a finger');
        await dragByTouch('11:30am', '09:00am');
        // Upwards, the browser would scroll the calendar under the finger if it were let.
        h.assert(row(seeded.first)[1] === '09:00', `A finger moved the visit back to ${row(seeded.first)[1]}, not 09:00`);
        await mouseBooks('the drag back');
      } finally {
        await devtools.send('Emulation.setTouchEmulationEnabled', { enabled: false });
        await devtools.detach();
      }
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
      const opened = awaitedLater(context.waitForEvent('page', { timeout: 20000 }));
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
      // The schedule goes by a code's last row (ScheduleTemplateCodeDaoImpl), so an older Wk row does not count.
      const weekly = sql.value(`SELECT BINARY code FROM scheduletemplatecode WHERE confirm='Wk'
        AND id IN (SELECT MAX(id) FROM scheduletemplatecode GROUP BY BINARY code) ORDER BY id LIMIT 1`);
      h.assert(/^[A-Za-z0-9]$/.test(weekly || ''), 'The database has no same-week (Wk) template code');
      const timecode = '_'.repeat(36) + weekly.repeat(4) + '_'.repeat(56);
      // This run's own name, so the cleanup removes the two rows added here and nothing else.
      const template = h.sqlString(marker.slice(-20));
      h.assert(sql.value(`SELECT (SELECT COUNT(*) FROM scheduletemplate WHERE provider_no=${owner} AND name=${template})
          + (SELECT COUNT(*) FROM scheduledate WHERE provider_no=${owner} AND hour=${template})`) === '0',
      'The throwaway provider already has this template');
      s.cleanup(() => sql.execute(`DELETE FROM scheduledate WHERE provider_no=${owner} AND hour=${template};
          DELETE FROM scheduletemplate WHERE provider_no=${owner} AND name=${template}`));
      const [year, month, day] = sql.value(`SELECT DATE_FORMAT(${h.sqlString(today)} + INTERVAL 10 DAY,'%Y-%m-%d')`).split('-');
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
      const strip = page.locator('.sw-template-code');
      const titles = await strip.evaluateAll(cells => cells.map(cell => `${cell.textContent} ${cell.title}`));
      h.assert(titles.length === 4 && titles.every(title => title.startsWith(`${weekly} `)) && titles[0].endsWith('09:00am - 09:14am'),
        `The strip shows ${titles.join(' | ')}, not ${weekly} on each of the four slots from 09:00`);
      h.assert(await strip.first().evaluate(cell => {
        const box = cell.getBoundingClientRect();
        return document.elementFromPoint(box.left + box.width / 2, box.top + box.height / 2) === cell;
      }), 'Something lies over the template strip: it cannot be pointed at');
      const column = await page.locator('.sw-resource-header').first().boundingBox();
      const clickSlot = async title => {
        const slot = page.locator(`[title^="${title} - "]`).first();
        await slot.scrollIntoViewIfNeeded();
        const box = await slot.boundingBox();
        await page.mouse.click(column.x + column.width / 2, box.y + box.height / 2);
      };
      const dialogs = await h.withExpectedDialogs(page, async () => {
        const refused = awaitedLater(page.waitForEvent('dialog', { timeout: 15000 }));
        await clickSlot('09:00am');
        await refused;
      }, { accept: true });
      h.assert(dialogs.length === 1 && dialogs[0].type === 'alert',
        `The first slot of a same-week block was not refused (${dialogs.length} dialog(s))`);
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-template');
      const opened = awaitedLater(context.waitForEvent('page', { timeout: 20000 }));
      await clickSlot('10:00am');
      const form = await opened;
      try {
        await form.waitForURL(url => new URL(String(url)).pathname.endsWith('/appointment/addappointment'), { timeout: 20000 });
        h.assert(new URL(form.url()).searchParams.get('start_time') === '10:00',
          `The slot after the block opened the booking form for ${new URL(form.url()).searchParams.get('start_time')}`);
      } finally {
        await form.close().catch(() => {});
      }
      const back = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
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

    await s.step(STEP.address, async () => {
      const toggle = page.locator('.sw-reason-toggle').first();
      const reason = cell(seeded.first).locator('.sw-appt-reason');
      const wasShown = await reason.isVisible();
      if (wasShown) await toggle.click();
      await reason.waitFor({ state: 'hidden' });
      const link = cell(seeded.first).locator('.sw-link-encounter');
      const given = async () => new URL(await link.evaluate(node => node.href)).searchParams.get('reason');
      await link.hover();
      h.assert(await given() === '', `The address shown for the link has the reason "${await given()}"`);
      // A tab opened by hand asks for the chart with the reason; only the request is looked at.
      const asked = awaitedLater(context.waitForEvent('request', { predicate: r => r.isNavigationRequest() && /reason=/.test(r.url()) }));
      const opened = awaitedLater(context.waitForEvent('page'));
      // The chart finds in the session which visit it was opened for, so that is stored before it is asked for.
      const order = [];
      const answered = r => { if (isApi(r, '/provider/ViewStoreApptInSession', 'POST')) order.push(`stored ${r.status()}`); };
      page.on('response', answered);
      asked.then(() => order.push('chart'), () => {});
      await link.click({ button: 'middle' });
      await opened;
      await asked;
      page.off('response', answered);
      h.assert(order.join() === 'stored 204,chart', `The visit and its chart went in the order "${order.join()}"`);
      h.assert((new URL((await asked).url()).searchParams.get('reason') || '').includes('first'),
        'The chart opened in a new tab by hand was not given the reason');
      const tab = await opened;
      await tab.waitForLoadState('domcontentloaded');
      await tab.close();
      h.assert(await given() === '', 'The reason stayed in the address after the tab was opened');
      if (wasShown) {
        await toggle.click();
        await reason.waitFor({ state: 'visible' });
        h.assert((await given()).includes('first'), 'With the reasons shown the address still leaves the reason out');
      }
    });

    await s.step(STEP.concealed, async () => {
      const reason = cell(seeded.first).locator('.sw-appt-reason');
      if (!await reason.isVisible()) await page.locator('.sw-reason-toggle').first().click();
      await reason.waitFor({ state: 'visible' });
      const mark = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      let answer;
      const waiting = new Promise(resolve => { answer = resolve; });
      const route = '**/schedule/workspace/move';
      await page.route(route, async (request) => {
        const response = await request.fetch();
        await waiting;
        await request.fulfill({ response });
      });
      const before = row(seeded.second).join(' ');
      try {
        const answered = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST')));
        await dragTo(page, event(seeded.second), '09:00am');
        await page.waitForTimeout(300);
        await page.keyboard.press('*');
        // Every place it can be read: the visits, the address of their links, and the tooltip.
        const left = await page.evaluate(() => Array.from(document.querySelectorAll('[data-sw-appointment]')).flatMap(visit => [
          ...Array.from(visit.querySelectorAll('.sw-appt-reason')).filter(node => node.offsetParent !== null).map(node => node.textContent),
          ...Array.from(visit.querySelectorAll('a')).filter(link => /[?&]reason=[^&]/.test(link.href)).map(link => link.className),
        ]).concat(document.querySelector('#sw-tooltip').textContent || []));
        h.assert(left.length === 0, `While the move waits, the page still shows ${left.length} thing(s) that were just hidden`);
        h.assert(await page.locator('.sw-reason-toggle').first().getAttribute('aria-pressed') === 'false',
          'The * button still says that the reasons are shown');
        await h.screenshot(page, config.screenshotDir, 'schedule-workspace-reasons-hidden-during-move');
        const dialogs = await h.withExpectedDialogs(page, async () => {
          const asked = awaitedLater(page.waitForEvent('dialog', { timeout: 15000 }));
          answer();
          await asked;
          excuse(recorder, await answered, 428, mark);
        }, { accept: false });
        h.assert(dialogs.length === 1, `Declining the overlap took ${dialogs.length} questions`);
      } finally {
        answer();
        await page.unroute(route);
      }
      h.assert(row(seeded.second).join(' ') === before, 'Declining moved the appointment');
      await settled(page);
      await page.waitForFunction(id => document.querySelectorAll(`[data-sw-appointment="${id}"]`).length === 1, seeded.second);
      h.assert(!await reason.isVisible(), 'The reasons came back with the answer');
    });

    await s.step(STEP.blocked, async () => {
      const [year, month, day] = today.split('-').map(Number);
      // The slot search has its own tests; here it is answered with the first free time of this sheet.
      const route = '**/demographic/FindNextAvailableSlot?**';
      await page.route(route, request => request.fulfill({ contentType: 'application/json',
        body: JSON.stringify({ found: true, providerNo: fixture.providerNo, startTime: '14:00', duration: 15, year, month, day }) }));
      const notice = page.locator('[data-sw-notice="bookingBlocked"]');
      try {
        await page.locator('#quickSearch').fill(marker);
        const book = page.locator('#quickSearchDropdown .qs-badge-appt').first();
        await book.waitFor({ state: 'visible' });
        // What window.open answers when a browser blocks a window.
        await page.evaluate(() => {
          window.swOpen = window.open;
          window.open = () => null;
        });
        await book.click();
        await notice.waitFor({ state: 'visible' });
        await h.screenshot(page, config.screenshotDir, 'schedule-workspace-booking-blocked');
      } finally {
        await page.evaluate(() => { window.open = window.swOpen || window.open; });
        await page.unroute(route);
      }
      const form = await ui.clickOpensPopup(page, notice.locator('.sw-notice-action'),
        { context, recorder, label: 'workspace-blocked-booking', timeout: 20000 });
      await form.waitForLoadState('domcontentloaded');
      const asked = new URL(form.url()).searchParams;
      h.assert(asked.get('start_time') === '14:00' && asked.get('demographic_no') === String(patient),
        `The button opened ${h.pathOnly(form.url())} at ${asked.get('start_time')}, not the booking that was blocked`);
      await form.close();
      await notice.waitFor({ state: 'detached' });
    });

    await s.step(STEP.narrow, async () => {
      await page.setViewportSize({ width: 700, height: VIEWPORT.height });
      try {
        const fits = await page.locator('#logoutButton').evaluate((node) => {
          const box = node.getBoundingClientRect();
          const hit = document.elementFromPoint(box.left + box.width / 2, box.top + box.height / 2);
          return box.width > 0 && box.right <= window.innerWidth && (hit === node || node.contains(hit));
        });
        h.assert(fits, 'Logout is cut off or covered in a 700-pixel window');
        await settled(page);
        h.assert((await page.locator('#sw-calendar').boundingBox()).height > 300, 'The menu leaves the calendar no room');
        await h.screenshot(page, config.screenshotDir, 'schedule-workspace-narrow');
      } finally {
        await page.setViewportSize(VIEWPORT);
      }
      await settled(page);
    });

    await s.step(STEP.lostChoice, async () => {
      const group = page.locator('#mygroup_no');
      const shown = await group.inputValue();
      const other = await group.locator('option').evaluateAll((options, value) => options.map(option => option.value)
        .find(candidate => candidate !== value), shown);
      h.assert(other, 'The group selector offers no other group to choose');
      const mark = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      const address = '**/schedule/workspace/context';
      // A server error may come after the choice was stored, so the page may not say either way.
      await context.route(address, route => route.fulfill({ status: 500, contentType: 'text/plain', body: 'FAKE failure' }));
      const refused = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/context', 'POST')));
      const reread = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      await group.selectOption(other);
      const response = await refused;
      h.assert((await reread).status() === 200, 'The schedule was not read again after the lost choice');
      await context.unroute(address);
      await settled(page);
      excuse(recorder, response, 500, mark);
      h.assert(await group.inputValue() === shown, 'The selector names a group that is not the one on the screen');
      h.assert(await group.isDisabled(), 'Another group can be chosen while the last choice is in doubt');
      const notice = page.locator('[data-sw-notice="contextUnknown"]');
      await notice.waitFor({ state: 'visible' });
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-lost-choice');
      await assertNoViolations(page, 'the workspace before its reload');
      await Promise.all([page.waitForNavigation({ waitUntil: 'domcontentloaded' }), notice.locator('.sw-notice-action').click()]);
      await settled(page);
      h.assert(new URL(page.url()).pathname.endsWith('/schedule/workspace') && await group.isEnabled(),
        `Reload page opened ${h.pathOnly(page.url())} with the selector still closed`);
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    await s.step(STEP.lostMove, async () => {
      const link = cell(seeded.second).locator('.sw-link-encounter');
      const before = row(seeded.second).join(' ');
      await link.waitFor({ state: 'visible' });
      const mark = { responses: recorder.badResponses.length, console: recorder.consoleIssues.length };
      let lose;
      const lost = new Promise(resolve => { lose = resolve; });
      const address = '**/schedule/workspace/move';
      await page.route(address, async (route) => {
        await lost;
        await route.fulfill({ status: 500, contentType: 'text/plain', body: 'FAKE failure' });
      });
      const notice = page.locator('[data-sw-notice="moveUnknown"]');
      const reload = notice.locator('.sw-notice-action');
      try {
        await page.evaluate(() => { window.__swSamePage = true; });
        const answered = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/move', 'POST')));
        const reread = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
        await dragTo(page, event(seeded.second), '11:30am');
        // As the preferences page does once it has saved.
        await page.evaluate(() => window.refresh1());
        await page.waitForTimeout(500);
        h.assert(await page.evaluate(() => window.__swSamePage === true), 'The page was opened again under an unanswered move');
        const note = await page.evaluate(() => {
          window.dispatchEvent(new Event('beforeprint'));
          const text = document.getElementById('sw-print-note').textContent;
          window.dispatchEvent(new Event('afterprint'));
          return text;
        });
        h.assert(note, 'The paper says nothing of a move that has not been answered');
        lose();
        const response = await answered;
        h.assert((await reread).status() === 200, 'The schedule was not read again after the lost answer');
        await settled(page);
        excuse(recorder, response, 500, mark);
      } finally {
        lose();
        await page.unroute(address);
      }
      await reload.waitFor({ state: 'visible' });
      h.assert(await page.evaluate(() => window.__swSamePage === true), 'The page was opened again before the notice was read');
      h.assert(await link.count() === 0, 'The visit offers a note at a time it may no longer have');
      h.assert(row(seeded.second).join(' ') === before, 'The refused request moved the appointment');
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-lost-move');
      await assertNoViolations(page, 'the workspace before it is opened again');
      await Promise.all([page.waitForNavigation({ waitUntil: 'domcontentloaded' }), reload.click()]);
      await settled(page);
      h.assert(new URL(page.url()).pathname.endsWith('/schedule/workspace'), `Reload page opened ${h.pathOnly(page.url())}`);
      await link.waitFor({ state: 'visible' });
    });

    await s.step(STEP.several, async () => {
      // This run's own group: the throwaway and the test login, whose column is there with View all.
      const name = `SW${fixture.providerNo}`.slice(0, 10);
      const members = `mygroup_no=${h.sqlString(name)}`;
      h.assert(sql.value(`SELECT COUNT(*) FROM mygroup WHERE ${members}`) === '0', `The group ${name} already exists`);
      s.cleanup(() => sql.execute(`DELETE FROM mygroup WHERE ${members}`));
      sql.execute(`INSERT INTO mygroup (mygroup_no,provider_no,last_name,first_name)
        VALUES (${h.sqlString(name)},${owner},'FAKE','One'),(${h.sqlString(name)},${h.sqlString(s.provider)},'FAKE','Two')`);
      await assertNoViolations(page, 'the workspace before its group is added');
      await page.reload({ waitUntil: 'domcontentloaded' });
      await settled(page);
      const group = page.locator('#mygroup_no');
      const before = await group.inputValue();
      const read = () => awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      const option = await group.locator('option').evaluateAll((options, wanted) => options.map(node => node.value)
        .find(value => value === wanted || value.endsWith(wanted)), name);
      h.assert(option, `The group selector does not offer ${name}`);
      const choose = async (value) => {
        const [answer] = await Promise.all([read(), group.selectOption(value)]);
        h.assert(answer.status() === 200, `The schedule of the group was answered ${answer.status()}`);
        await settled(page);
      };
      await choose(option);
      const headings = page.locator('.sw-resource-header');
      const viewAll = page.locator('#sw-viewall');
      const all = await headings.count() < 2;
      if (all) {
        await Promise.all([read(), viewAll.click()]);
        await settled(page);
      }
      h.assert(await headings.count() === 2, `The group shows ${await headings.count()} provider(s), not its two`);

      const time = page.locator('[title^="11:15am - "]').first();
      const windows = windowsAsked(context, page);
      await time.click();
      await page.waitForTimeout(500);
      windows.stop();
      h.assert(windows.asked.length === 0, `A click on the time beside two providers opened ${windows.asked}`);

      const marked = () => page.locator('.sw-heading-chosen').evaluateAll(nodes => nodes.map(node => node.textContent));
      const book = async () => {
        const [popup] = await Promise.all([context.waitForEvent('page', { timeout: 20000 }), page.keyboard.press('Enter')]);
        await popup.waitForURL(url => new URL(String(url)).pathname.endsWith('/appointment/addappointment'), { timeout: 20000 });
        const asked = new URL(popup.url()).searchParams;
        await popup.waitForLoadState('domcontentloaded');
        await popup.close();
        h.assert(asked.get('start_time') === '11:15', `The time booked ${asked.get('start_time')}`);
        return asked.get('provider_no');
      };
      // From the time before it, so that it is the keyboard that comes to this one.
      await page.locator('[title^="11:00am - "]').first().focus();
      await page.keyboard.press('Tab');
      h.assert(await time.evaluate(node => document.activeElement === node), 'Tab did not go from one time to the next');
      const first = await marked();
      const booked = [await book()];
      await time.focus();
      await page.keyboard.press('ArrowRight');
      const second = await marked();
      const label = await time.getAttribute('aria-label');
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-several-providers');
      booked.push(await book());
      h.assert(first.length === 1 && second.length === 1 && first[0] !== second[0],
        `The headings marked were "${first.join('|')}" and then "${second.join('|')}"`);
      h.assert(new Set(booked).size === 2 && booked.includes(fixture.providerNo) && booked.includes(s.provider),
        `The two providers' times booked for ${booked.join(' and ')}`);
      h.assert(/11:15am - .*, \S/.test(label || ''), `The time is called "${label}", which names no provider`);

      if (all) {
        await Promise.all([read(), viewAll.click()]);
        await settled(page);
      }
      await choose(before);
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    await s.step(STEP.views, async () => {
      const weekLoad = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'week'));
      await page.locator('.sw-resource-header .sw-header-button').first().click();
      h.assert((await weekLoad).status() === 200, 'The week view did not load');
      await settled(page);
      await cell(seeded.first).waitFor({ state: 'visible' });
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-week');

      const timelineLoad = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'timeline'));
      await page.locator('[data-sw-view="timeline"]').click();
      h.assert((await timelineLoad).status() === 200, 'The timeline view did not load');
      await settled(page);
      await cell(seeded.second).waitFor({ state: 'visible' });
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-timeline');

      // The month lists the providers ProviderDaoImpl.getActiveProviders() returns, which is cached
      // for five minutes, so a throwaway inserted moments ago may have no row yet (the legacy month
      // shows none either). The month must still load: an empty month is answered, not refused.
      const monthLoad = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'month'));
      await page.locator('#sw-calendar').click({ position: { x: 2, y: 2 } }).catch(() => {});
      await page.keyboard.press('Alt+KeyN');
      h.assert((await monthLoad).status() === 200, 'Alt+N did not load the month view');
      await settled(page);
      h.assert(await page.locator('[data-sw-view="month"]').getAttribute('aria-pressed') === 'true',
        'After Alt+N the month button is not pressed');
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-month');

      const dayLoad = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'day'));
      await page.locator('[data-sw-view="day"]').click();
      h.assert((await dayLoad).status() === 200, 'The day view did not load again');
      await settled(page);
    });

    await s.step(STEP.month, async () => {
      const [year, month] = today.split('-').map(Number);
      const monthLoad = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'month'));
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

      // With the keyboard: the button pressed keeps the focus while the months around it change.
      const last = strip.locator('.sw-mini-nav').first();
      const nextMonth = strip.locator('.sw-mini-nav').last();
      for (const [button, first] of [[last, new Date(year, month - 3, 1)], [nextMonth, prev]]) {
        const read = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
        await button.focus();
        await page.keyboard.press('Enter');
        h.assert((await read).status() === 200, 'The strip did not open its month');
        await settled(page);
        const caption = ((await strip.locator('.sw-mini-caption').first().textContent()) || '').trim();
        h.assert(caption.startsWith(`${first.getFullYear()}-${first.getMonth() + 1} `), `The strip begins with ${caption}`);
        h.assert(await button.evaluate(node => document.activeElement === node), 'The strip lost the keyboard when its month changed');
      }

      const weekLoad = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
        && new URL(r.url()).searchParams.get('mode') === 'week'));
      await strip.locator('.sw-mini-next .sw-mini-week .sw-mini-link').first().click();
      h.assert((await weekLoad).status() === 200, 'A week of the strip did not open the week view');
      await settled(page);
      // The week has no toolbar button; the address the page keeps (history.replaceState) says the view.
      await page.waitForFunction(() => new URLSearchParams(location.search).get('mode') === 'week');
      h.assert(await strip.isHidden(), 'The strip stayed after the month view left');

      // Back to today's day sheet, where the appointments are, for the steps that follow.
      const back = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      await page.locator('#sw-today').click();
      await back;
      await settled(page);
      h.assert(await page.locator('[data-sw-view="day"]').getAttribute('aria-pressed') === 'true',
        'Today from the week view did not open the day view');
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    await s.step(STEP.weekends, async () => {
      const property = `provider_no=${owner} AND name='schedule.week_view_weekends'`;
      sql.execute(`DELETE FROM property WHERE ${property};
        INSERT INTO property (name,value,provider_no) VALUES ('schedule.week_view_weekends','false',${owner})`);
      const [year, month] = today.split('-').map(Number);
      await assertNoViolations(page, 'the workspace before the month without weekends');
      try {
        await page.goto(`${String(config.baseUrl).replace(/\/$/, '')}/schedule/workspace?mode=month&year=${year}&month=${month}&day=1`,
          { waitUntil: 'domcontentloaded' });
        await settled(page);
        const [sunday, saturday] = [await page.locator('.sw-dow-sun').first().boundingBox(),
          await page.locator('.sw-dow-sat').first().boundingBox()];
        h.assert(sunday && saturday && sunday.x < saturday.x, 'The month sheet does not start on Sunday');
        // The second Monday of the month: in the first column, the week number would cover it.
        const first = new Date(year, month - 1, 1);
        const monday = new Date(year, month - 1, 1 + ((8 - first.getDay()) % 7) + 7);
        const date = `${year}-${String(month).padStart(2, '0')}-${String(monday.getDate()).padStart(2, '0')}`;
        await h.screenshot(page, config.screenshotDir, 'schedule-workspace-month-without-weekends');
        await page.locator('.sw-month-day .sw-month-date').filter({ hasText: new RegExp(`^\\s*0?${monday.getDate()}\\s*$`) })
          .first().click();
        await page.waitForFunction(() => new URLSearchParams(location.search).get('mode') === 'day');
        const opened = new URL(page.url()).searchParams;
        const asked = [opened.get('year'), opened.get('month').padStart(2, '0'), opened.get('day').padStart(2, '0')].join('-');
        h.assert(asked === date, `The Monday ${date} opened ${asked}`);
        await settled(page);
        await assertNoViolations(page, 'the month without weekends');
      } finally {
        sql.execute(`DELETE FROM property WHERE ${property}`);
      }
      await page.goto(`${String(config.baseUrl).replace(/\/$/, '')}/schedule/workspace`, { waitUntil: 'domcontentloaded' });
      await settled(page);
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    await s.step(STEP.midnight, async () => {
      // The row that saving the Preferences page added, in an earlier step.
      const stored = sql.rows(`SELECT startHour,endHour,everyMin FROM ProviderPreference WHERE providerNo=${owner}`)[0];
      h.assert(stored, 'The throwaway login has no preferences row');
      // 32 codes for the day are 45-minute slots too, for a clinic whose columns follow the template.
      const template = h.sqlString(`${marker.slice(-17)}-45`);
      const rows = `provider_no=${owner} AND hour=${template}`;
      const base = `${String(config.baseUrl).replace(/\/$/, '')}/schedule/workspace`;
      const [year, month, day] = today.split('-').map(Number);
      let late;
      await assertNoViolations(page, 'the workspace before the day to midnight');
      try {
        sql.execute(`UPDATE ProviderPreference SET startHour=8,endHour=23,everyMin=45 WHERE providerNo=${owner};
          INSERT INTO scheduletemplate (provider_no,name,summary,timecode) VALUES (${owner},${template},'FAKE day','${'_'.repeat(32)}');
          INSERT INTO scheduledate (sdate,provider_no,available,priority,hour,creator,status)
            VALUES (${h.sqlString(today)},${owner},'1','b',${template},${h.sqlString(s.provider)},'A')`);
        late = h.insertId(sql, `INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,
            demographic_no,reason,notes,status,createdatetime,updatedatetime,creator,lastupdateuser)
          VALUES (${owner},${h.sqlString(today)},'23:00:00','23:44:00',${h.sqlString(`${marker},Workflow`)},
            ${patient},${h.sqlString(`${marker} late`)},'','t',NOW(),NOW(),${h.sqlString(s.provider)},${h.sqlString(s.provider)})`,
        'late appointment');
        for (const mode of ['day', 'timeline']) {
          await page.goto(`${base}?mode=${mode}&year=${year}&month=${month}&day=${day}`, { waitUntil: 'domcontentloaded' });
          await settled(page);
          const last = page.locator('[data-sw-minute]').last();
          await cell(late).waitFor({ state: 'attached' });
          // The timeline goes to the time of day once it is drawn, and its rows follow the times a frame
          // later: a distance counts once it is the same twice, with the end of the day in the window.
          const distance = async () => {
            let before;
            for (let reads = 0; reads < 30; reads++) {
              await last.scrollIntoViewIfNeeded();
              const now = await event(late).evaluate((visit, [minute, edge]) => {
                const time = document.querySelector(`[data-sw-minute="${minute}"]`);
                return [visit, time].map(node => Math.round(node.getBoundingClientRect()[edge]));
              }, [23 * 60, mode === 'day' ? 'top' : 'left']);
              if (before && now.join() === before.join()) break;
              before = now;
              await page.waitForTimeout(100);
            }
            return before[0] - before[1];
          };
          const off = await distance();
          h.assert(Math.abs(off) <= 3, `In the ${mode} view the visit at 23:00 is drawn ${off} px from 23:00`);
          await h.screenshot(page, config.screenshotDir, `schedule-workspace-midnight-${mode}`);
          await distance();
          const end = await last.boundingBox();
          const row = await page.locator('.sw-resource-header').first().boundingBox();
          // Once in each view: a second form asks for the same window, which the browser may still be closing.
          const opened = awaitedLater(context.waitForEvent('page', { timeout: 20000 }));
          await page.mouse.click(mode === 'day' ? row.x + row.width / 2 : end.x + end.width * 0.75,
            mode === 'day' ? end.y + end.height * 0.75 : row.y + row.height / 2);
          const form = await opened;
          try {
            await form.waitForURL(url => new URL(String(url)).pathname.endsWith('/appointment/addappointment'), { timeout: 20000 });
            const asked = new URL(form.url()).searchParams;
            const booked = ['day', 'start_time', 'end_time', 'duration'].map(name => asked.get(name)).join(' ');
            h.assert(booked === `${day} 23:45 23:59 15`, `The end of the last ${mode} slot books ${booked}`);
            await form.waitForLoadState('domcontentloaded');
          } finally {
            await form.close().catch(() => {});
          }
          await assertNoViolations(page, `the ${mode} view to midnight`);
        }
      } finally {
        sql.execute(`UPDATE ProviderPreference SET startHour=${stored[0]},endHour=${stored[1]},everyMin=${stored[2]} WHERE providerNo=${owner};
          DELETE FROM scheduledate WHERE ${rows}; DELETE FROM scheduletemplate WHERE provider_no=${owner} AND name=${template}`);
        if (late) sql.execute(`DELETE FROM appointment WHERE appointment_no=${h.sqlString(late)}`);
      }
      await page.goto(base, { waitUntil: 'domcontentloaded' });
      await settled(page);
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    // The day after today, as the workspace and the legacy day sheet are asked for it.
    const tomorrow = sql.value(`SELECT DATE_FORMAT(${h.sqlString(today)} + INTERVAL 1 DAY,'%Y-%m-%d')`);
    const dated = date => date.split('-').map(Number).map((part, i) => `${['year', 'month', 'day'][i]}=${part}`).join('&');
    const address = (schedule, date) => String(config.baseUrl).replace(/\/$/, '') + (schedule === 'legacy'
      ? `/provider/providercontrol?${dated(date)}&view=0&displaymode=day&dboperation=searchappointmentday&scheduleView=legacy`
      : `/schedule/workspace?mode=day&${dated(date)}`);

    await s.step(STEP.overnight, async () => {
      const hours = sql.rows(`SELECT startHour,everyMin FROM ProviderPreference WHERE providerNo=${owner}`)[0].map(Number);
      h.assert(hours[0] <= 8 && 30 % hours[1] === 0, `The day starts at ${hours[0]}:00 in ${hours[1]}-minute slots, which this step cannot measure`);
      const night = h.insertId(sql, `INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,
          demographic_no,reason,notes,status,createdatetime,updatedatetime,creator,lastupdateuser)
        VALUES (${owner},${h.sqlString(today)},'16:00:00','08:29:00',${h.sqlString(`${marker},Workflow`)},
          ${patient},${h.sqlString(`${marker} night`)},'','t',NOW(),NOW(),${h.sqlString(s.provider)},${h.sqlString(s.provider)})`,
      'overnight appointment');
      // As an import or a repeated booking can store it: its end is earlier only by the seconds, and it
      // runs into no other day.
      const short = h.insertId(sql, `INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,
          demographic_no,reason,notes,status,createdatetime,updatedatetime,creator,lastupdateuser)
        VALUES (${owner},${h.sqlString(today)},'11:00:30','11:00:00',${h.sqlString(`${marker},Workflow`)},
          ${patient},${h.sqlString(`${marker} short`)},'','t',NOW(),NOW(),${h.sqlString(s.provider)},${h.sqlString(s.provider)})`,
      'appointment within a minute');
      try {
        for (const date of [today, tomorrow]) {
          await assertNoViolations(page, 'the workspace before a day of the overnight visit');
          await page.goto(address('workspace', date), { waitUntil: 'domcontentloaded' });
          await settled(page);
          await cell(night).waitFor({ state: 'attached' });
          h.assert(await event(night).count() === 1, `The workspace draws the overnight visit ${await event(night).count()} times on ${date}`);
          h.assert(await event(short).count() === (date === today ? 1 : 0), `The workspace draws a visit within a minute wrongly on ${date}`);
          // Its first minute on its own day and its last on the next, against the time beside it.
          const [edge, minute] = date === today ? ['top', 16 * 60] : ['bottom', 8 * 60 + 30];
          const off = await event(night).evaluate((visit, [side, at]) => Math.round(visit.getBoundingClientRect()[side]
            - document.querySelector(`[data-sw-minute="${at}"]`).getBoundingClientRect().top), [edge, minute]);
          h.assert(Math.abs(off) <= 3, `On ${date} the ${edge} of the overnight visit is ${off} px from ${minute / 60}:00`);
          await h.screenshot(page, config.screenshotDir, `schedule-workspace-overnight-${date === today ? 'evening' : 'morning'}`);
        }
        await assertNoViolations(page, 'the workspace with the overnight visit');
        for (const date of [today, tomorrow]) {
          await page.goto(address('legacy', date), { waitUntil: 'domcontentloaded' });
          const edit = page.locator(`a[onclick*="/appointment/editappointment?appointment_no=${night}&"]`);
          h.assert(await edit.count() > 0, `The legacy day sheet does not draw the overnight visit on ${date}`);
          const others = await page.locator(`a[onclick*="/appointment/editappointment?appointment_no=${short}&"]`).count();
          h.assert(others > 0 === (date === today), `The legacy day sheet draws a visit within a minute wrongly on ${date}`);
          const link = await edit.first().getAttribute('onclick');
          h.assert(link.includes(dated(today)), `On ${date} the legacy link of the overnight visit names another day than ${today}`);
          if (date === tomorrow) {
            const rows = await edit.first().evaluate(node => node.closest('td').rowSpan);
            const due = (8 * 60 + 30 - hours[0] * 60) / hours[1];
            h.assert(rows === due, `The legacy day sheet draws the night's end over ${rows} rows, not ${due}`);
          }
        }
      } finally {
        sql.execute(`DELETE FROM appointment WHERE appointment_no IN (${h.sqlString(night)},${h.sqlString(short)})`);
      }
    });

    await s.step(STEP.audit, async () => {
      const rows = () => sql.rows(`SELECT action,contentId,data FROM log WHERE provider_no=${owner} AND content='schedule' ORDER BY id`)
        .map(entry => entry.join(' | '));
      // Wait for the row that is due, then for any that is not.
      const added = async (from, due) => {
        for (let reads = 0; reads < 40 && rows().length < from + due; reads++) await page.waitForTimeout(100);
        await page.waitForTimeout(500);
        return rows().slice(from);
      };
      for (const schedule of ['workspace', 'legacy']) {
        const drawn = async () => {
          if (schedule === 'workspace') await settled(page);
          await page.locator(schedule === 'workspace' ? `[data-sw-appointment="${seeded.first}"]`
            : `a[onclick*="appointment_no=${seeded.first}&"]`).first().waitFor({ state: 'attached' });
        };
        await page.goto(address(schedule, tomorrow), { waitUntil: 'load' });
        if (schedule === 'workspace') {
          await settled(page);
          await assertNoViolations(page, `the workspace on ${tomorrow}`);
        }
        await page.waitForTimeout(500);
        let from = rows().length;
        await page.goto(address(schedule, today), { waitUntil: 'load' });
        await drawn();
        const opened = await added(from, 1);
        const expected = `read | day ${today} | schedule=${schedule}; providers=${fixture.providerNo}; demographicIds=${patient}`;
        h.assert(opened.length === 1 && opened[0] === expected, `Opening ${today} on the ${schedule} schedule recorded ${JSON.stringify(opened)}`);
        from = rows().length;
        if (schedule === 'workspace') {
          await Promise.all([
            page.waitForResponse(response => isApi(response, '/schedule/workspace/events', 'GET')
              || isApi(response, '/schedule/workspace/events/poll', 'GET')),
            page.locator('#sw-refresh').click(),
          ]);
        } else {
          await page.reload({ waitUntil: 'load' });
        }
        await drawn();
        const again = await added(from, 0);
        h.assert(again.length === 0, `Reading ${today} again on the ${schedule} schedule recorded ${JSON.stringify(again)}`);
        if (schedule === 'workspace') await assertNoViolations(page, `the workspace on ${today} and its refresh`);
      }
      await page.goto(`${String(config.baseUrl).replace(/\/$/, '')}/schedule/workspace`, { waitUntil: 'domcontentloaded' });
      await settled(page);
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    await s.step(STEP.zone, async () => {
      const stored = sql.rows(`SELECT startHour,endHour,everyMin FROM ProviderPreference WHERE providerNo=${owner}`)[0];
      const base = `${String(config.baseUrl).replace(/\/$/, '')}/schedule/workspace`;
      const browser = await context.newCDPSession(page);
      let early;
      await assertNoViolations(page, 'the workspace before the day the clocks change');
      try {
        sql.execute(`UPDATE ProviderPreference SET startHour=0,endHour=5,everyMin=15 WHERE providerNo=${owner}`);
        early = h.insertId(sql, `INSERT INTO appointment (provider_no,appointment_date,start_time,end_time,name,
            demographic_no,reason,notes,status,createdatetime,updatedatetime,creator,lastupdateuser)
          VALUES (${owner},'2026-03-08','03:30:00','03:44:00',${h.sqlString(`${marker},Workflow`)},
            ${patient},${h.sqlString(`${marker} early`)},'','t',NOW(),NOW(),${h.sqlString(s.provider)},${h.sqlString(s.provider)})`,
        'early appointment');
        await browser.send('Emulation.setTimezoneOverride', { timezoneId: 'America/New_York' });
        await page.goto(`${base}?mode=day&year=2026&month=3&day=8`, { waitUntil: 'domcontentloaded' });
        await settled(page);
        await cell(early).waitFor({ state: 'visible' });
        const skipped = await page.evaluate(() => new Date(2026, 2, 8, 2, 30).getHours());
        h.assert(skipped === 3, `The browser's own 02:30 that night is ${skipped}:30: it does not skip the hour`);
        for (const [slot, start, end] of [['02:30am', '02:30', '02:44'], ['01:45am', '01:45', '01:59']]) {
          const answered = awaitedLater(page.waitForResponse(response => isApi(response, '/schedule/workspace/move', 'POST')));
          const read = awaitedLater(page.waitForResponse(response => isApi(response, '/schedule/workspace/events', 'GET')));
          await dragTo(page, event(early), slot);
          const status = (await answered).status();
          h.assert(status === 200, `The move to ${slot} answered ${status}`);
          await read;
          await settled(page);
          const at = row(early).slice(0, 3).join(' ');
          h.assert(at === `2026-03-08 ${start} ${end}`, `Let go at ${slot}, the visit is stored at ${at}`);
          const off = await event(early).evaluate((visit, title) => Math.round(visit.getBoundingClientRect().top
            - document.querySelector(`[title^="${title} - "]`).getBoundingClientRect().top), slot);
          h.assert(Math.abs(off) <= 3, `The visit at ${start} is drawn ${off} px from its time`);
          if (start === '02:30') await h.screenshot(page, config.screenshotDir, 'schedule-workspace-clock-change');
        }
        const opened = awaitedLater(context.waitForEvent('page', { timeout: 20000 }));
        const time = await page.locator('[title^="02:00am - "]').first().boundingBox();
        const column = await page.locator('.sw-resource-header').first().boundingBox();
        await page.mouse.click(column.x + column.width / 2, time.y + time.height / 2);
        const form = await opened;
        try {
          await form.waitForURL(url => new URL(String(url)).pathname.endsWith('/appointment/addappointment'), { timeout: 20000 });
          const asked = new URL(form.url()).searchParams;
          const booked = ['year', 'month', 'day', 'start_time', 'end_time'].map(name => asked.get(name)).join(' ');
          h.assert(booked === '2026 3 8 02:00 02:14', `A click at 02:00 books ${booked}`);
          await form.waitForLoadState('domcontentloaded');
        } finally {
          await form.close().catch(() => {});
        }
        await assertNoViolations(page, 'the day the clocks change');
      } finally {
        sql.execute(`UPDATE ProviderPreference SET startHour=${stored[0]},endHour=${stored[1]},everyMin=${stored[2]} WHERE providerNo=${owner}`);
        if (early) sql.execute(`DELETE FROM appointment WHERE appointment_no=${h.sqlString(early)}`);
        await browser.send('Emulation.setTimezoneOverride', { timezoneId: '' });
        await browser.detach();
      }
      await page.goto(base, { waitUntil: 'domcontentloaded' });
      await settled(page);
      await cell(seeded.first).waitFor({ state: 'visible' });
    });

    await s.step(STEP.print, async () => {
      const height = () => page.evaluate(() => Math.round(document.getElementById('sw-calendar').getBoundingClientRect().height));
      const onScreen = await height();
      // A browser fires beforeprint and only then lays the page out for paper (the HTML printing steps).
      const onPaper = async look => {
        await page.evaluate(() => window.dispatchEvent(new Event('beforeprint')));
        await page.emulateMedia({ media: 'print' });
        try {
          return await look();
        } finally {
          await page.evaluate(() => window.dispatchEvent(new Event('afterprint')));
          await page.emulateMedia({ media: 'screen' });
        }
      };
      // The paper's rows with an appointment in them, by the time each row is of.
      const booked = () => page.locator('#sw-print-day tbody tr').evaluateAll(rows => rows
        .filter(node => node.offsetHeight && node.querySelector('[data-sw-appointment]'))
        .map(node => `${node.cells[0].textContent} ${Array.from(node.querySelectorAll('[data-sw-appointment]'),
          visit => visit.getAttribute('data-sw-appointment')).join('+')}`).join(', '));
      const expected = Object.values(seeded).map(id => `${row(id)[1]} ${id}`).sort().join(', ');
      const checkSheet = async view => onPaper(async () => {
        const paper = await page.evaluate(() => ({
          header: getComputedStyle(document.getElementById('sw-header')).display,
          grid: getComputedStyle(document.getElementById('sw-calendar')).display,
          body: getComputedStyle(document.body).backgroundColor,
          title: document.getElementById('sw-print-title').offsetHeight ? document.getElementById('sw-print-title').textContent : '',
          note: document.getElementById('sw-print-note').offsetHeight,
          wide: document.documentElement.scrollWidth - document.documentElement.clientWidth,
        }));
        h.assert(paper.header === 'none' && paper.grid === 'none', `The ${view} prints its toolbar or its screen grid too`);
        h.assert(paper.body === 'rgb(255, 255, 255)', `The page prints on ${paper.body}, not white`);
        h.assert(paper.note === 0, `The paper of the ${view} says that something is missing`);
        h.assert(paper.wide <= 0, `The ${view} is ${paper.wide}px wider than the paper, which cuts it off`);
        h.assert(await booked() === expected, `The paper of the ${view} has ${await booked()}, not ${expected}`);
        h.assert(await page.locator(`#sw-print-day [data-sw-appointment="${seeded.first}"] .sw-status-icon`).isVisible(),
          'The status icon does not print');
        await h.screenshot(page, config.screenshotDir, `schedule-workspace-print-${view}`);
        return paper.title;
      });
      const title = await checkSheet('day');
      h.assert(title.includes(today), `The paper is headed "${title}", not with its date ${today}`);
      h.assert(await page.locator('.sw-paper').count() === 0, 'The printed names stay in the page');
      await page.waitForFunction(before => Math.abs(document.getElementById('sw-calendar')
        .getBoundingClientRect().height - before) <= 2, onScreen);

      const open = async (mode, control) => {
        const loaded = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')
          && new URL(r.url()).searchParams.get('mode') === mode));
        await control.click();
        h.assert((await loaded).status() === 200, `The ${mode} view did not load`);
        await settled(page);
      };
      await open('timeline', page.locator('[data-sw-view="timeline"]'));
      await checkSheet('timeline');
      await open('day', page.locator('[data-sw-view="day"]'));
      await open('week', page.locator('.sw-resource-header .sw-header-button').first());
      await checkSheet('week');
      await open('day', page.locator('[data-sw-view="day"]'));

      // A day that is still being read prints as no free day, and not as the day before it.
      let release;
      const held = new Promise(resolve => { release = resolve; });
      const address = '**/schedule/workspace/events*';
      await page.route(address, async route => { await held; await route.continue(); });
      const next = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      await page.locator('#sw-next').click();
      const unread = await onPaper(async () => ({
        note: await page.locator('#sw-print-note').isVisible() && await page.locator('#sw-print-note').textContent(),
        rows: await page.locator('.sw-paper').count(),
      }));
      release();
      await next;
      await page.unroute(address);
      h.assert(unread.rows === 0 && unread.note, `A day not read yet printed ${unread.rows} table(s) and the note "${unread.note}"`);
      await settled(page);
      const back = awaitedLater(page.waitForResponse(r => isApi(r, '/schedule/workspace/events', 'GET')));
      await page.locator('#sw-prev').click();
      await back;
      await settled(page);
      await cell(seeded.first).waitFor({ state: 'visible' });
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
      // As the server writes it, before any script of the page has filled in the date.
      const root = String(config.baseUrl).replace(/\/$/, '');
      const undated = await context.request.get(`${root}/schedule/workspace?mode=month`);
      const written = await page.evaluate(html => new DOMParser().parseFromString(html, 'text/html')
        .getElementById('sw-legacy').getAttribute('href'), await undated.text());
      const legacyMonth = await context.request.get(new URL(written, root).href);
      h.assert(legacyMonth.status() === 200, `The month's own legacy link answered ${legacyMonth.status()}`);
      await Promise.all([
        page.waitForURL(url => new URL(String(url)).pathname.endsWith('/provider/providercontrol'), { timeout: 30000 }),
        page.locator('#sw-legacy').click(),
      ]);
      h.assert(new URL(page.url()).searchParams.get('scheduleView') === 'legacy', 'The legacy link lost scheduleView=legacy');
      await page.locator(`a[onclick*="appointment_no=${seeded.second}&"]`).first().waitFor({ state: 'attached' });
      await checkQuickLinks(page);
      await h.screenshot(page, config.screenshotDir, 'schedule-workspace-legacy-link');
      const [year, month, day] = sql.value(`SELECT DATE_FORMAT(${h.sqlString(today)} + INTERVAL 1 DAY,'%Y-%c-%e')`).split('-');
      // The legacy next-day link counts on from the day shown: month 12 day 32 is the first of January.
      const lenient = Number(today.split('-')[2]) + 1;
      await Promise.all([
        page.waitForURL(url => new URL(String(url)).searchParams.get('scheduleView') === null, { timeout: 30000 }),
        page.locator(`a[href*="&day=${lenient}&"]:has(img), a[href*="&day=${lenient}&"]`).first().click(),
      ]);
      h.assert(new URL(page.url()).pathname.endsWith('/provider/providercontrol'),
        `The legacy next day (${year}-${month}-${day}) opened ${h.pathOnly(page.url())}`);
      await page.goto(`${String(config.baseUrl).replace(/\/$/, '')}/provider/providercontrol`, { waitUntil: 'domcontentloaded' });
      h.assert(new URL(page.url()).pathname.endsWith('/schedule/workspace'),
        `The schedule asked for afresh opened ${h.pathOnly(page.url())}, not the workspace`);
      await settled(page);
      await assertNoViolations(page, 'the workspace after the legacy schedule');
    });

    await s.step(STEP.preference, async () => {
      const stored = () => ['schedule_open_workspace', 'schedule_confirm_risky_drag'].map(name => sql.value(
        `SELECT COALESCE(MAX(value),'(none)') FROM property WHERE provider_no=${owner} AND name=${h.sqlString(name)}`));
      const openPreferences = async () => {
        const [preferences] = await Promise.all([context.waitForEvent('page'),
          page.evaluate(address => { window.open(address, '_blank', 'width=1100,height=900'); },
            `${String(config.baseUrl).replace(/\/$/, '')}/provider/ViewProviderPreference?provider_no=${fixture.providerNo}`)]);
        await preferences.waitForLoadState('load');
        return preferences;
      };
      const chosen = preferences => preferences.locator('input[name="schedule_open_workspace"]:checked').inputValue();
      // The save closes the window and the schedule that opened it reads the new choice.
      const save = async preferences => {
        // Replaces the schedule: a workspace document's violations are read before it goes.
        if (new URL(page.url()).pathname.endsWith('/schedule/workspace')) {
          await assertNoViolations(page, 'the workspace before a Preferences save');
        }
        await page.evaluate(() => { window.__beforePreferenceSave = true; });
        await submitAndClose(recorder, preferences, preferences.locator('.footer-bar button[type="submit"]'));
        await page.waitForFunction(() => !window.__beforePreferenceSave && document.readyState === 'complete');
        return new URL(page.url()).pathname.endsWith('/schedule/workspace');
      };

      const first = await openPreferences();
      h.assert(await chosen(first) === 'true', 'Preferences does not show the provider\'s own Yes');
      await first.locator('#schedule_open_workspace-clinic').check();
      await first.locator('#schedule_confirm_risky_drag-false').check();
      await first.locator('#schedule_open_workspace-label').scrollIntoViewIfNeeded();
      await h.screenshot(first, config.screenshotDir, 'schedule-workspace-preferences');
      h.assert(await save(first) === clinicOpens(sql), `The clinic default did not decide which schedule opened: ${h.pathOnly(page.url())}`);
      h.assert(stored().join('|') === '|false', `Clinic default and No were stored as "${stored().join('|')}"`);

      const older = await openPreferences();
      h.assert(await chosen(older) === 'clinicDefault', 'Preferences does not show that the provider follows the clinic');
      const newer = await openPreferences();
      await newer.locator('#schedule_open_workspace-false').check();
      await newer.locator('#schedule_confirm_risky_drag-true').check();
      h.assert(await save(newer) === false, `The provider's own No opened ${h.pathOnly(page.url())}`);
      h.assert(stored().join('|') === 'false|true', `No and Yes were stored as "${stored().join('|')}"`);
      await save(older);
      h.assert(stored().join('|') === 'false|true', `An older Preferences page changed the choices to "${stored().join('|')}"`);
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
