/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * Schedule Workspace (#7452) in a browser, with its own FullCalendar and stylesheets: what depends on where
 * things are drawn and where the pointer is. All names and values are FAKE.
 */
'use strict';
const assert = require('node:assert/strict');
const {after, before, test} = require('node:test');
const { launchTestChromium } = require('./lib/test-chromium');
const {openWorkspace} = require('./lib/schedule-workspace-browser-page');
const {rangeAnswer, appointment} = require('./lib/schedule-workspace-calendar-sandbox');

let browser;
before(async () => { browser = await launchTestChromium(); });
after(async () => { await browser?.close(); });

const provider = (id, title, order, dates = ['2026-12-21']) =>
  ({id, title, order, self: order === 0, links: [], days: dates.map((date) => ({date, count: 1, scheduled: true}))});
const THREE = [provider('101', 'FAKE-ONE', 0), provider('102', 'FAKE-TWO', 1), provider('103', 'FAKE-THREE', 2)];
const WEEK = ['2026-12-21', '2026-12-22', '2026-12-23', '2026-12-24', '2026-12-25'];
const visit = (extra) => appointment({resourceId: '101', background: '#ffcc99', tooltip: [{kind: 'name', text: 'FAKE-PATIENT, Whole Name'}], ...extra});

/** What a visit has in its chart, billing, record and prescription, and its forms, as the calendar gets them. */
const LINKS = [['encounter', 'E'], ['billing', 'B'], ['master', 'M'], ['rx', 'R']]
  .map(([kind, label]) => ({kind, label, url: `/carlos/${kind}/FAKE`, window: kind}))
  .concat(['Annual', 'Consult', 'Rourke', 'ALPHA'].map((name) => ({kind: 'form', label: name, title: `FAKE ${name}`, url: `/carlos/form/${name}`})));

/** Runs the steps in a workspace of a view, and closes it. */
async function inView(mode, appointments, steps, options = {}) {
  const week = mode === 'week';
  const range = rangeAnswer({mode, start: '2026-12-21', end: week ? '2026-12-26' : '2026-12-22', slotMaxTime: '18:00:00', appointments,
    resources: week ? [provider('101', 'FAKE-ONE', 0, WEEK)] : THREE, ...options.range});
  const page = await openWorkspace(browser, {range, ...options, config: {mode, weekProvider: week ? '101' : undefined, ...options.config}});
  try {
    assert.deepEqual(page.errors, []);
    await steps(page);
  } finally {
    await page.close();
  }
}

const boxOf = (page, id = 'a-1') => page.tab.locator(`.sw-event-appointment:has([data-sw-appointment="${id}"])`).first().boundingBox();

/** Drags with the mouse from one place on the page to another, as a hand does: with places in between. */
async function drag({tab}, from, to) {
  await tab.mouse.move(from.x, from.y);
  await tab.mouse.down();
  await tab.mouse.move((from.x + to.x) / 2, (from.y + to.y) / 2, {steps: 5});
  await tab.mouse.move(to.x, to.y, {steps: 5});
  await tab.mouse.up();
}

/** The one move that was sent: where it went. */
async function sentMove({tab, posts}) {
  for (let waited = 0; !posts.length && waited < 40; waited++) await tab.waitForTimeout(50);
  const moves = posts.filter((post) => post.path.endsWith('/move'));
  assert.equal(moves.length, 1, 'one move is sent');
  return [moves[0].fields.providerNo, moves[0].fields.start];
}

/** The left edge of a column (a provider's or a day's) and of the one after it. */
async function columnEdges({tab}, index) {
  const lefts = await tab.locator('.sw-lane').evaluateAll((lanes) => lanes.map((lane) => lane.getBoundingClientRect().left));
  return [lefts[index], lefts[index + 1]];
}

test('a visit goes to the provider under the pointer, wherever it was held', async () => {
  await inView('day', [visit()], async (page) => {
    const box = await boxOf(page);
    const [, second] = await columnEdges(page, 0);
    // Held near its left edge, its middle is far into the next column when the pointer is still in this one.
    await drag(page, {x: box.x + 30, y: box.y + 12}, {x: second - 40, y: box.y + 12 + 4 * 25});
    assert.deepEqual(await sentMove(page), ['101', '2026-12-21T10:00']);
  });
  await inView('day', [visit()], async (page) => {
    const box = await boxOf(page);
    const [, second] = await columnEdges(page, 0);
    await drag(page, {x: box.x + box.width - 5, y: box.y + 12}, {x: second + 40, y: box.y + 12});
    assert.deepEqual(await sentMove(page), ['102', '2026-12-21T09:00']);
  });
});

const noticeOf = async ({tab}, kind) => {
  const notice = tab.locator(`[data-sw-notice="${kind}"] .sw-notice-text`);
  await notice.waitFor({state: 'visible', timeout: 5000});
  return notice.innerText();
};

test('the question before a move and the message after it name the provider and the day', async () => {
  await inView('day', [visit()], async (page) => {
    const box = await boxOf(page);
    const [, second] = await columnEdges(page, 0);
    await drag(page, {x: box.x + 30, y: box.y + 12}, {x: second + 40, y: box.y + 12 + 25});
    assert.deepEqual(await sentMove(page), ['102', '2026-12-21T09:15']);
    assert.deepEqual(page.questions, ['FAKE-PATIENT, Whole Name \u2014 FAKE-TWO, 2026-12-21 09:15\u201309:30\n\n'
      + 'Move this appointment to another provider?']);
    assert.equal(await noticeOf(page, 'moved'), 'Appointment moved: FAKE-TWO, 2026-12-21 09:15\u201309:30');
  }, {config: {confirmRiskyDrag: true}});
  await inView('week', [visit()], async (page) => {
    const box = await boxOf(page);
    const [, tuesday] = await columnEdges(page, 0);
    await drag(page, {x: box.x + 30, y: box.y + 12}, {x: tuesday + 10, y: box.y + 12});
    assert.equal(await noticeOf(page, 'moved'), 'Appointment moved: FAKE-ONE, 2026-12-22 09:00\u201309:15');
  });
});

test('a visit let go where it cannot be put says that it was not moved, and one put back says nothing', async () => {
  await inView('day', [visit()], async (page) => {
    const box = await boxOf(page);
    const held = {x: box.x + 30, y: box.y + 12};
    await drag(page, held, {x: 20, y: box.y + 80});
    assert.equal(await noticeOf(page, 'notMoved'), 'The appointment was not moved. Let it go over a time on the schedule.');
    await page.tab.click('.sw-notice-close');
    await drag(page, held, {x: held.x + 60, y: held.y + 4});
    // The visit has gone back by then: FullCalendar shows it flying there first.
    await page.tab.waitForTimeout(900);
    assert.deepEqual(await page.tab.locator('[data-sw-notice]').count(), 0);
    assert.deepEqual(page.posts, []);
  });
});

test('a visit that the keyboard opens stays where it is from one of its links to the next', async () => {
  const last = {resourceId: '103', links: LINKS, reason: 'FAKE reason that needs some lines of its own '.repeat(3)};
  const visits = ['a-1', 'a-2'].map((id) => visit({...last, id, start: '2026-12-21T17:30:00', end: '2026-12-21T18:00:00'}));
  await inView('day', visits, async ({tab}) => {
    const cell = tab.locator('[data-sw-appointment="a-2"]');
    const line = () => cell.locator('.sw-appt-line').boundingBox();
    await cell.scrollIntoViewIfNeeded();
    await tab.keyboard.press('Shift');
    await cell.locator('.sw-link').first().focus();
    assert.equal(await cell.evaluate((node) => node.classList.contains('sw-appt-open')), true);
    const first = await line();
    await tab.keyboard.press('Tab');
    assert.equal(await cell.locator('.sw-link').nth(1).evaluate((node) => node === document.activeElement), true);
    assert.deepEqual(await line(), first);
    const calendar = await tab.locator('#sw-calendar').boundingBox();
    assert.ok(first.x + first.width <= calendar.x + calendar.width, 'inside at the right');
    assert.ok(first.y + first.height <= calendar.y + calendar.height, 'and below');
  }, {config: {showReasonDefault: true}});
});

test('in the week a visit goes to the day under the pointer', async () => {
  await inView('week', [visit()], async (page) => {
    const box = await boxOf(page);
    const [, tuesday] = await columnEdges(page, 0);
    await drag(page, {x: box.x + 30, y: box.y + 12}, {x: tuesday - 10, y: box.y + 12 + 25});
    assert.deepEqual(await sentMove(page), ['101', '2026-12-21T09:15']);
  });
  await inView('week', [visit()], async (page) => {
    const box = await boxOf(page);
    const [, tuesday] = await columnEdges(page, 0);
    await drag(page, {x: box.x + box.width - 5, y: box.y + 12}, {x: tuesday + 10, y: box.y + 12});
    assert.deepEqual(await sentMove(page), ['101', '2026-12-22T09:00']);
  });
});

test('in the timeline a visit goes to the provider whose row is under the pointer', async () => {
  const long = () => visit({end: '2026-12-21T10:00:00'});
  const rowEdge = ({tab}) => tab.locator('.sw-lane-top').nth(1).evaluate((lane) => lane.getBoundingClientRect().top);
  await inView('timeline', [long()], async (page) => {
    const box = await boxOf(page);
    await drag(page, {x: box.x + 60, y: box.y + 3}, {x: box.x + 60 + box.width, y: await rowEdge(page) - 3});
    assert.deepEqual(await sentMove(page), ['101', '2026-12-21T10:00']);
  });
  await inView('timeline', [long()], async (page) => {
    const box = await boxOf(page);
    await drag(page, {x: box.x + 60, y: box.y + box.height - 2}, {x: box.x + 60, y: await rowEdge(page) + 3});
    assert.deepEqual(await sentMove(page), ['102', '2026-12-21T09:00']);
  });
});

const half = (id, hour, extra) => visit({id, appointmentNo: Number(id.slice(2)), links: LINKS, end: `2026-12-21T${hour}:30:00`,
  start: `2026-12-21T${hour}:00:00`, ...extra});

/** For each visit: whether it offers "…", and whether its last link can be seen where it is. */
const cutOff = ({tab}) => tab.evaluate(() => {
  const seen = (node) => {
    const box = node.getBoundingClientRect();
    return node.contains(document.elementFromPoint(box.left + box.width / 2, box.top + box.height / 2));
  };
  return Object.fromEntries(Array.from(document.querySelectorAll('[data-sw-appointment]'), (cell) => [cell.dataset.swAppointment,
    [getComputedStyle(cell.querySelector('.sw-appt-more')).display !== 'none', seen(Array.from(cell.querySelectorAll('.sw-link')).pop())]]));
});

test('a visit of two slots whose links do not all fit offers the rest, as one of a single line does', async () => {
  const last = {start: '2026-12-21T17:30:00', end: '2026-12-21T18:00:00', reason: 'FAKE reason that needs some lines of its own '.repeat(3)};
  const beside = [half('a-1', '09'), half('a-2', '09'), half('a-3', '11', {reason: ''}), half('a-4', '17', last), half('a-5', '17', last)];
  await inView('week', beside, async (page) => {
    const {tab} = page;
    await tab.waitForFunction(() => document.querySelector('.sw-appt-cut'), null, {timeout: 3000}).catch(() => {});
    assert.deepEqual(await cutOff(page), {'a-1': [true, false], 'a-2': [true, false], 'a-3': [false, true],
      'a-4': [true, false], 'a-5': [true, false]});
    for (const id of ['a-1', 'a-2', 'a-4', 'a-5']) {
      await tab.locator(`[data-sw-appointment="${id}"] .sw-appt-more`).click();
      assert.deepEqual((await cutOff(page))[id], [false, true], `${id}: every link is there after "…"`);
      const inside = await tab.locator(`[data-sw-appointment="${id}"] .sw-appt-line`).evaluate((line) =>
        line.getBoundingClientRect().bottom <= document.getElementById('sw-calendar').getBoundingClientRect().bottom);
      assert.ok(inside, `${id}: also the last lines, at the end of the day`);
      await tab.mouse.move(5, 5);
      await tab.waitForFunction((visit) => document.querySelector(`[data-sw-appointment="${visit}"].sw-appt-cut:not(.sw-appt-open)`), id,
        {timeout: 3000});
      assert.deepEqual((await cutOff(page))[id], [true, false], `${id}: and closed again once the pointer has left it`);
    }
  }, {config: {showReasonDefault: true}});
  await inView('timeline', beside, async (page) => {
    const {'a-1': first, 'a-2': second} = await cutOff(page);
    assert.deepEqual([first, second], [[false, true], [false, true]], 'a row of the timeline is as high as its visits need');
  });
});

test('a column says how many of its visits the hours shown leave out, before them and after them', async () => {
  const at = (id, from, to, extra) => visit({id, appointmentNo: Number(id.slice(2)), name: `FAKE-${id}`, start: `2026-12-21T${from}:00`,
    end: `2026-12-21T${to}:00`, ...extra});
  const early = [at('a-1', '06:00', '06:15'), at('a-2', '07:45', '08:00')];
  const drawn = [at('a-3', '07:50', '08:05'), at('a-4', '17:45', '18:15')];
  const late = [at('a-5', '18:00', '18:15'), at('a-6', '19:00', '19:15', {cancelled: true})];
  const lines = ({tab}) => tab.locator('#sw-calendar .sw-outside-hours').allInnerTexts();
  for (const mode of ['day', 'week', 'timeline']) {
    let visits = [...early, ...drawn, ...late];
    const dates = mode === 'week' ? WEEK : undefined;
    const answer = () => rangeAnswer({mode, start: '2026-12-21', end: mode === 'week' ? '2026-12-26' : '2026-12-22', slotMinTime: '08:00:00',
      slotMaxTime: '18:00:00', appointments: visits, resources: mode === 'week' ? [provider('101', 'FAKE-ONE', 0, dates)] : THREE});
    const page = await openWorkspace(browser, {range: answer, config: {mode, weekProvider: mode === 'week' ? '101' : undefined}});
    try {
      assert.deepEqual(await lines(page), ['2 visits before 08:00', '1 visit after 18:00'], mode);
      // Moved into the hours by someone else: the number of the day's visits is the same as before.
      visits = [early[0], at('a-2', '09:00', '09:15'), ...drawn, at('a-5', '10:00', '10:15')];
      await page.tab.evaluate(() => window.CarlosScheduleWorkspace.controller.refresh());
      await page.tab.locator('[data-sw-appointment="a-5"]').waitFor({timeout: 3000});
      assert.deepEqual(await lines(page), ['1 visit before 08:00'], mode + ', after a refresh');
    } finally {
      await page.close();
    }
  }
});
