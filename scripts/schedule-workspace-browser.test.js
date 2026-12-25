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
const {chromium} = require('playwright');
const {openWorkspace} = require('./lib/schedule-workspace-browser-page');
const {rangeAnswer, appointment} = require('./lib/schedule-workspace-calendar-sandbox');

let browser;
before(async () => { browser = await chromium.launch(); });
after(async () => { await browser?.close(); });

const provider = (id, title, order, dates = ['2026-12-21']) =>
  ({id, title, order, self: order === 0, links: [], days: dates.map((date) => ({date, count: 1, scheduled: true}))});
const THREE = [provider('101', 'FAKE-ONE', 0), provider('102', 'FAKE-TWO', 1), provider('103', 'FAKE-THREE', 2)];
const WEEK = ['2026-12-21', '2026-12-22', '2026-12-23', '2026-12-24', '2026-12-25'];
const visit = (extra) => appointment({resourceId: '101', background: '#ffcc99', tooltip: [{kind: 'name', text: 'FAKE-PATIENT, Whole Name'}], ...extra});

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
