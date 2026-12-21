/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the calendar's own state. A load never replaces the events while a
 * drag or a move is under way, a status click is sent once, a login only opens the views it may
 * see, a group or site change leaves a week it may no longer show, a reason choice holds when the
 * browser will not store it, and the calendar follows the clinic's time line and slot settings.
 * All names and values below are FAKE.
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const {startCalendar, rangeAnswer, appointment, all} = require('./lib/schedule-workspace-calendar-sandbox');

/** A drop the way FullCalendar reports it: the moved event and the revert it offers. */
function drop(page, dto, start = '2026-12-21T10:00:00') {
  const reverted = [];
  const begin = new Date(start);
  page.calendar.options.eventDrop({
    event: {start: begin, end: new Date(begin.getTime() + 15 * 60000), extendedProps: {kind: 'appointment', sw: dto}},
    newResource: null,
    revert: () => reverted.push(dto.id)
  });
  return reverted;
}

async function shown(extra = {}) {
  const page = startCalendar(extra);
  await page.answer(rangeAnswer({appointments: [appointment()]}));
  return page;
}

test('a refresh asked for during a drag waits for the drag to end', async () => {
  const page = await shown();
  page.calendar.options.eventDragStart();
  page.controller.refresh();
  assert.equal(page.unanswered().length, 0, 'nothing is loaded while the event is held');
  page.calendar.options.eventDragStop();
  assert.equal(page.unanswered().length, 1, 'the refresh runs once the drag ends');
});

test('a range that was already loading is not drawn over a drag', async () => {
  const page = await shown();
  page.controller.refresh();
  const adds = page.calendar.sourceAdds;
  page.calendar.options.eventDragStart();
  await page.answer(rangeAnswer({appointments: [appointment({start: '2026-12-21T11:00:00'})]}));
  assert.equal(page.calendar.sourceAdds, adds, 'the answer started before the drag replaces nothing');
  page.calendar.options.eventDragStop();
  assert.equal(page.unanswered().length, 1, 'the range is asked for again once the drag ends');
});

test('nothing is reloaded until every move in flight is answered', async () => {
  const page = await shown();
  const first = appointment();
  const second = appointment({id: 'a-2', appointmentNo: 2});
  page.calendar.options.eventDragStart();
  page.calendar.options.eventDragStop();
  drop(page, first);
  page.calendar.options.eventDragStart();
  page.calendar.options.eventDragStop();
  const revertedSecond = drop(page, second);
  assert.equal(page.posts.length, 2);

  page.posts[0].resolve({appointmentNo: 1});
  await page.settle();
  assert.equal(page.unanswered().length, 0, 'the second move is still unanswered: its events stay as they are');

  page.controller.refresh();
  assert.equal(page.unanswered().length, 0, 'a refresh from a popup waits too');

  page.posts[1].reject({kind: 'failed', status: 500});
  await page.settle();
  assert.deepEqual(revertedSecond, ['a-2'], 'the refused move is put back on the events it was dragged from');
  assert.equal(page.unanswered().length, 1, 'then the schedule is loaded once');
});

test('a declined confirmation puts the appointment back and runs the load that waited', async () => {
  const page = await shown({confirm: [false]});
  const reverted = drop(page, appointment());
  page.controller.refresh();
  page.posts[0].reject({kind: 'confirm', status: 428, confirm: ['overlap']});
  await page.settle();
  assert.deepEqual(reverted, ['a-1']);
  assert.equal(page.unanswered().length, 1);
});

/** The calendar of shown(), with the shortcut actions and a count of resource redraws. */
async function shownWithActions() {
  const shortcuts = {install(options) { shortcuts.actions = options.actions; }};
  const stored = {};
  const storage = {getItem: (key) => (key in stored ? stored[key] : null), setItem: (key, value) => { stored[key] = value; }};
  const page = await shown({shortcuts, storage});
  const setOption = page.calendar.setOption.bind(page.calendar);
  page.resourceSets = 0;
  page.calendar.setOption = (name, value) => {
    if (name === 'resources') page.resourceSets++;
    setOption(name, value);
  };
  page.actions = shortcuts.actions;
  page.reasonHidden = () => {
    const cell = page.calendar.options.eventContent({event: {extendedProps: {kind: 'appointment', sw: appointment()}}});
    return all({childNodes: cell.domNodes}, (node) => node.classList.contains('sw-appt-reason'))[0].hidden;
  };
  return page;
}

test('a reason or cancelled change during a refused move is drawn after the revert, never under it', async () => {
  const page = await shownWithActions();
  page.calendar.options.eventDragStart();
  page.calendar.options.eventDragStop();
  const adds = page.calendar.sourceAdds;
  let addsAtRevert = null;
  page.calendar.options.eventDrop({
    event: {start: new Date('2026-12-21T10:00:00'), end: new Date('2026-12-21T10:15:00'),
      extendedProps: {kind: 'appointment', sw: appointment()}},
    newResource: null,
    revert: () => { addsAtRevert = page.calendar.sourceAdds; }
  });
  page.actions.toggleReasons();
  page.controller.setHideCancelled(true);
  await page.settle();
  assert.equal(page.calendar.sourceAdds, adds, 'the events being moved are not rebuilt while the move is unanswered');

  page.posts[0].reject({kind: 'failed', status: 409});
  await page.settle();
  assert.equal(addsAtRevert, adds, 'the revert restores the events it was dropped from, not a rebuilt copy');
  assert.equal(page.calendar.sourceAdds, adds + 1, 'then both changes are drawn, in one rebuild');
  assert.equal(page.reasonHidden(), false, 'with the reason shown');
  assert.equal(page.unanswered().length, 0, 'nothing else is loaded');
});

test('a reason change during an accepted move is drawn with the range loaded after it', async () => {
  const page = await shownWithActions();
  drop(page, appointment());
  const adds = page.calendar.sourceAdds;
  page.actions.toggleReasons();
  await page.settle();
  assert.equal(page.calendar.sourceAdds, adds);

  page.posts[0].resolve({appointmentNo: 1});
  await page.settle();
  const sets = page.resourceSets;
  await page.answer(rangeAnswer({appointments: [appointment({start: '2026-12-21T10:00:00'})]}));
  assert.equal(page.calendar.sourceAdds, adds + 1, 'the loaded range is drawn once');
  assert.equal(page.resourceSets, sets + 1, 'with the provider headings redrawn for the reason change');
  assert.equal(page.reasonHidden(), false);
});

test('a reason change during a drag waits past the drop that ends it', async () => {
  const page = await shownWithActions();
  const adds = page.calendar.sourceAdds;
  page.calendar.options.eventDragStart();
  page.actions.toggleReasons();
  page.calendar.options.eventDragStop();
  // FullCalendar reports the drop straight after the stop, before any queued work runs.
  drop(page, appointment());
  await page.settle();
  assert.equal(page.calendar.sourceAdds, adds, 'nothing is rebuilt between the stop and the drop, nor under the move');

  page.posts[0].reject({kind: 'failed', status: 409});
  await page.settle();
  assert.equal(page.calendar.sourceAdds, adds + 1);
});

test('a reason change during a drag that is let go without a drop is drawn when it ends', async () => {
  const page = await shownWithActions();
  const adds = page.calendar.sourceAdds;
  page.calendar.options.eventDragStart();
  page.actions.toggleReasons();
  assert.equal(page.calendar.sourceAdds, adds);
  page.calendar.options.eventDragStop();
  await page.settle();
  assert.equal(page.calendar.sourceAdds, adds + 1);
  assert.equal(page.reasonHidden(), false);
});

test('a status click is sent once while the first is unanswered', async () => {
  const page = await shown();
  const cell = page.calendar.options.eventContent({event: {extendedProps: {kind: 'appointment', sw: appointment()}}});
  const holder = {childNodes: cell.domNodes};
  const button = all(holder, (node) => node.classList.contains('sw-status'))[0];
  button.fire('click');
  button.fire('click');
  assert.equal(page.posts.length, 1, 'a double click sends one change');
  page.posts[0].resolve({});
  await page.settle();
  button.fire('click');
  assert.equal(page.posts.length, 2, 'once answered, the next click is sent');
});

test('a login that may only see months is never sent to a day', async () => {
  const page = startCalendar({config: {mode: 'month', canDay: false}});
  await page.answer(rangeAnswer({mode: 'month', resources: []}));
  const options = page.calendar.options;
  assert.equal(options.views.dayGridMonth.navLinks, false, 'the day and week numbers are not links');

  options.dateClick({date: new Date(2026, 11, 22)});
  options.navLinkDayClick(new Date(2026, 11, 22));
  options.navLinkWeekClick(new Date(2026, 11, 20));
  options.eventClick({event: {extendedProps: {kind: 'shift', sw: {date: '2026-12-22'}}}, jsEvent: {preventDefault() {}}});
  assert.equal(page.calendar.view.type, 'dayGridMonth');
  assert.equal(page.controller.state().mode, 'month');
  assert.equal(page.controller.state().date, '2026-12-21', 'no click moved the date it shows');

  page.controller.today();
  assert.equal(page.calendar.view.type, 'dayGridMonth', 'Today opens this month');
  assert.ok(page.requests.every((request) => !/mode=day/.test(request.url)), 'no day range is ever asked for');
});

test('a login that may see days still opens a day from the month', async () => {
  const page = startCalendar({config: {mode: 'month'}});
  await page.answer(rangeAnswer({mode: 'month'}));
  assert.equal(page.calendar.options.views.dayGridMonth.navLinks, true);
  page.calendar.options.dateClick({date: new Date(2026, 11, 22)});
  assert.equal(page.calendar.view.type, 'resourceTimeGridDay');
  assert.equal(page.controller.state().date, '2026-12-22');
});

test('another group or site leaves a week for the day of the new view', async () => {
  const page = startCalendar({config: {mode: 'week', weekProvider: '999998'}});
  await page.answer(rangeAnswer({mode: 'week'}));
  const group = page.byId('mygroup_no');
  group.value = 'FAKE-GROUP';
  page.controller.setGroup('FAKE-GROUP');
  await page.settle();
  page.posts[0].resolve({persisted: true});
  await page.settle();
  assert.equal(page.controller.state().mode, 'day');
  assert.equal(page.controller.state().weekProvider, null);
  const last = page.unanswered().pop();
  assert.match(last.url, /mode=day/);
  assert.doesNotMatch(last.url, /provider_no=/, 'the old week\'s provider is not asked for');
});

test('a day view stays a day after another group', async () => {
  const page = await shown();
  page.controller.setGroup('FAKE-GROUP');
  await page.settle();
  page.posts[0].resolve({persisted: true});
  await page.settle();
  assert.equal(page.controller.state().mode, 'day');
  assert.equal(page.unanswered().length, 1, 'the new view is loaded');
});

test('a reason choice holds for the page when the browser will not store it', async () => {
  const shortcuts = {install(options) { shortcuts.actions = options.actions; }};
  const storage = {getItem: () => null, setItem() { throw new Error('FAKE QuotaExceededError'); }};
  const page = startCalendar({storage, shortcuts});
  await page.answer(rangeAnswer({appointments: [appointment()]}));
  const reasonHidden = () => {
    const cell = page.calendar.options.eventContent({event: {extendedProps: {kind: 'appointment', sw: appointment()}}});
    return all({childNodes: cell.domNodes}, (node) => node.classList.contains('sw-appt-reason'))[0].hidden;
  };
  assert.equal(reasonHidden(), true);
  shortcuts.actions.toggleReasons();
  assert.equal(reasonHidden(), false, 'the reasons are shown although nothing was stored');
  shortcuts.actions.toggleReasons();
  assert.equal(reasonHidden(), true);
});

test('a stored reason choice is read back from the browser, so another tab\'s change shows', async () => {
  const shortcuts = {install(options) { shortcuts.actions = options.actions; }};
  const stored = {};
  const storage = {getItem: (key) => (key in stored ? stored[key] : null), setItem: (key, value) => { stored[key] = value; }};
  const page = startCalendar({storage, shortcuts});
  await page.answer(rangeAnswer({appointments: [appointment()]}));
  shortcuts.actions.toggleReasons();
  assert.equal(stored.reason_999998, 'true');
  stored.reason_999998 = 'false';
  const cell = page.calendar.options.eventContent({event: {extendedProps: {kind: 'appointment', sw: appointment()}}});
  assert.equal(all({childNodes: cell.domNodes}, (node) => node.classList.contains('sw-appt-reason'))[0].hidden, true);
});

test('the time line follows the clinic setting and the slot title the range\'s slot length', async () => {
  assert.equal(startCalendar({config: {displayTimeline: false}}).calendar.options.nowIndicator, false);
  const page = startCalendar({config: {displayTimeline: true, everyMin: 15}});
  assert.equal(page.calendar.options.nowIndicator, true);
  await page.answer(rangeAnswer({slotMinutes: 30}));
  const slot = {el: {title: '', addEventListener() {}}, time: {milliseconds: 9 * 3600000}};
  page.calendar.options.slotHeaderDidMount(slot);
  assert.equal(slot.el.title, '09:00am - 09:29am');
});

test('Today goes to the server\'s today, which moves past midnight', async () => {
  const page = startCalendar({config: {date: '2026-12-18', today: '2026-12-21'}});
  await page.answer(rangeAnswer({start: '2026-12-18', end: '2026-12-19', today: '2026-12-22'}));
  page.controller.today();
  assert.equal(page.controller.state().date, '2026-12-22');
});

test('a redraw hides a tooltip whose cell it replaces', async () => {
  const page = await shown();
  const tooltip = page.byId('sw-tooltip');
  tooltip.hidden = false;
  page.controller.refresh();
  await page.answer(rangeAnswer({appointments: [appointment()]}));
  assert.equal(tooltip.hidden, true);
});

test('a range that crosses a clock change runs from midnight to midnight', async () => {
  // The stand-in FullCalendar counts calendar days, as the real one does: the day the clocks go
  // back is 25 hours long, and a 24-hour step from its midnight ends at 23:00 the same day.
  const zone = process.env.TZ;
  process.env.TZ = 'America/Toronto';
  try {
    for (const [mode, date, start, end] of [
      ['day', '2026-11-01', '2026-11-01', '2026-11-02'],
      ['day', '2026-03-08', '2026-03-08', '2026-03-09'],
      ['week', '2026-11-04', '2026-11-01', '2026-11-08'],
      ['month', '2026-11-15', '2026-11-01', '2026-12-13']
    ]) {
      const page = startCalendar({config: {mode, date, today: date, weekProvider: '999998'}});
      const url = new URL(page.unanswered()[0].url, 'https://clinic.invalid');
      assert.deepEqual([url.searchParams.get('start'), url.searchParams.get('end')], [start, end], mode + ' ' + date);
    }
  } finally {
    if (zone === undefined) {
      delete process.env.TZ;
    } else {
      process.env.TZ = zone;
    }
  }
});
