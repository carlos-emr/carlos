/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the calendar's own state. A load never replaces the events while a
 * drag or a move is under way, a status click is sent once, a login only opens the views it may
 * see, a group or site change leaves a week it may no longer show, a reason choice holds when the
 * browser will not store it, and the calendar follows the clinic's time line and slot settings.
 * A drag over empty time books what it selected, with the template prompts a click has; the month
 * view is the legacy sheet with its last-month and next-month strip. All names and values below
 * are FAKE.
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

  page.posts[0].reject({kind: 'invalid', status: 422, error: 'overlap'});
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

  page.posts[0].reject({kind: 'invalid', status: 422, error: 'overlap'});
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

/** The status button of an appointment's cell. */
function statusButton(page, dto) {
  const cell = page.calendar.options.eventContent({event: {extendedProps: {kind: 'appointment', sw: dto}}});
  return all({childNodes: cell.domNodes}, (node) => node.classList.contains('sw-status'))[0];
}

test('a status click is sent once while the first is unanswered', async () => {
  const page = await shown();
  const dto = appointment();
  const button = statusButton(page, dto);
  button.fire('click');
  button.fire('click');
  assert.equal(page.posts.length, 1, 'a double click sends one change');
  page.posts[0].resolve({providerNo: '999998', status: 'H'});
  await page.settle();
  button.fire('click');
  assert.equal(page.posts.length, 1, 'the cell on screen still has the old status: it waits for the new range');
  const dragged = {extendedProps: {kind: 'appointment', sw: dto}};
  assert.equal(page.calendar.options.eventAllow({}, dragged), false, 'nor can it be dragged with its old version');

  const next = appointment({status: 'H', nextStatus: 'P', editVersion: '1766300060000'});
  await page.answer(rangeAnswer({appointments: [next]}));
  statusButton(page, next).fire('click');
  assert.equal(page.posts.length, 2, 'once the schedule has been read again, the next click is sent');
  assert.equal(page.posts[1].fields.currentStatus, 'H');
  assert.equal(page.calendar.options.eventAllow({}, {extendedProps: {kind: 'appointment', sw: next}}), true);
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

/** A template interval of the FAKE provider's column. */
/** A template interval as the server sends it: its times carry seconds (ScheduleWallClock.iso). */
function template(start, end, confirm, extra = {}) {
  return Object.assign({resourceId: '999998', start: start + ':00', end: end + ':00', code: 'F', description: 'FAKE code', colour: '#cccccc',
    confirm, duration: 15, allowDay: false, allowWeek: false, periodMinutes: 15}, extra);
}

/** A drag selection the way FullCalendar reports it. */
function selection(start, end, resourceId = '999998') {
  return {start: new Date(start), end: new Date(end), allDay: false, resource: resourceId ? {id: resourceId} : null};
}

async function shownWithTemplates(templates, extra = {}) {
  const page = startCalendar(extra);
  await page.answer(rangeAnswer({templates}));
  return page;
}

test('dragging over empty time books the minutes selected in that column', async () => {
  const page = await shownWithTemplates([]);
  const options = page.calendar.options;
  assert.equal(options.selectable, true, 'a login that may book can select');
  assert.ok(options.selectMinDistance > 0, 'a click stays a click, never a one-slot selection');
  options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:45:00'));
  assert.equal(page.calendar.unselects, 1, 'the selection is cleared once the form opens');
  assert.equal(page.popups.length, 1);
  const url = new URL(page.popups[0].url, 'https://clinic.invalid');
  assert.equal(url.pathname, '/carlos/appointment/addappointment');
  assert.equal(url.searchParams.get('provider_no'), '999998');
  assert.equal(url.searchParams.get('start_time'), '09:00');
  assert.equal(url.searchParams.get('end_time'), '09:44', 'the inclusive last minute, as the legacy form keeps it');
  assert.equal(url.searchParams.get('duration'), '45');
  assert.equal(page.popups[0].kind, 'appointment', 'an open slot shares the booking window, as a click does');
});

test('a selection that reaches a reserved or on-call slot asks first, and a refused question books nothing', async () => {
  const templates = [
    template('2026-12-21T09:00', '2026-12-21T09:15', ''),
    template('2026-12-21T09:15', '2026-12-21T09:30', 'Yes')
  ];
  const declined = await shownWithTemplates(templates, {confirm: [false]});
  declined.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:30:00'));
  assert.equal(declined.popups.length, 0, 'the reserved slot inside the selection was not booked');

  const accepted = await shownWithTemplates(templates, {confirm: [true]});
  accepted.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:30:00'));
  assert.equal(accepted.popups.length, 1);
  assert.equal(accepted.popups[0].kind, 'own', 'a reserved booking opens in a window of its own, as a click does');

  const onCall = await shownWithTemplates([template('2026-12-21T10:00', '2026-12-21T11:00', 'Onc')], {confirm: [false]});
  onCall.calendar.options.select(selection('2026-12-21T10:30:00', '2026-12-21T10:45:00'));
  assert.equal(onCall.popups.length, 0, 'an on-call slot not for today asks, and no means no');

  const clear = await shownWithTemplates(templates);
  clear.calendar.options.select(selection('2026-12-21T08:30:00', '2026-12-21T09:00:00'));
  assert.equal(clear.popups.length, 1, 'a selection that ends where the reserved slot begins does not touch it');
  assert.equal(clear.popups[0].kind, 'appointment');
});

test('a selection that reaches a same-day or same-week slot it may not book is refused', async () => {
  const sameDay = await shownWithTemplates([template('2026-12-21T09:30', '2026-12-21T10:00', 'Day')],
    {confirm: [true]});
  sameDay.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:45:00'));
  assert.equal(sameDay.popups.length, 0);
  assert.equal(sameDay.alerts.length, 1, 'the refusal is said, not silent');

  const sameWeek = await shownWithTemplates([template('2026-12-21T09:00', '2026-12-21T09:15', 'Wk')]);
  sameWeek.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:15:00'));
  assert.equal(sameWeek.popups.length, 0);
  assert.equal(sameWeek.alerts.length, 1);

  const allowed = await shownWithTemplates([template('2026-12-21T09:00', '2026-12-21T09:15', 'Wk', {allowWeek: true})]);
  allowed.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:15:00'));
  assert.equal(allowed.popups.length, 1, 'within the week, the slot books');
});

test('a selection over a reserved and an on-call slot names both reasons in one question', async () => {
  const page = await shownWithTemplates([
    template('2026-12-21T09:00', '2026-12-21T09:15', 'Yes'),
    template('2026-12-21T09:15', '2026-12-21T09:30', 'Onc'),
    template('2026-12-21T09:30', '2026-12-21T09:45', 'Yes')
  ], {confirm: [true]});
  page.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:45:00'));
  assert.deepEqual(page.questions, ['This time slot is reserved. Book it anyway?\n\nThis is an on-call slot. Book it anyway?']);
  assert.equal(page.popups.length, 1);
});

test('a click on the first minute of a template follows its rule, and one that has ended does not apply', async () => {
  const templates = [template('2026-12-21T09:00', '2026-12-21T09:15', 'Day')];
  const first = await shownWithTemplates(templates);
  first.calendar.options.dateClick({date: new Date(2026, 11, 21, 9, 0), resource: {id: '999998'}});
  assert.equal(first.popups.length, 0, 'the same-day slot is refused from its first minute');
  assert.equal(first.alerts.length, 1);

  const after = await shownWithTemplates(templates);
  after.calendar.options.dateClick({date: new Date(2026, 11, 21, 9, 15), resource: {id: '999998'}});
  after.calendar.options.select(selection('2026-12-21T09:15:00', '2026-12-21T09:45:00'));
  assert.equal(after.popups.length, 2, 'the slot after it is free: a click and a selection both book');
  assert.deepEqual(after.alerts, []);
});

test('a click still books one slot with its template\'s length', async () => {
  const page = await shownWithTemplates([template('2026-12-21T09:00', '2026-12-21T09:15', '', {duration: 30})]);
  page.calendar.options.dateClick({date: new Date(2026, 11, 21, 9, 0), resource: {id: '999998'}});
  const url = new URL(page.popups[0].url, 'https://clinic.invalid');
  assert.equal(url.searchParams.get('duration'), '30');
  assert.equal(url.searchParams.get('end_time'), '09:14', 'the end is the slot the click was in');
});

test('a selection keeps to one day, never in the month, and a login that may not book cannot select', async () => {
  const page = await shownWithTemplates([]);
  const allow = page.calendar.options.selectAllow;
  assert.equal(allow({start: new Date(2026, 11, 21, 9), end: new Date(2026, 11, 21, 10), allDay: false}), true);
  assert.equal(allow({start: new Date(2026, 11, 21, 23), end: new Date(2026, 11, 22, 0), allDay: false}), true,
    'a selection that ends at midnight stays in its day');
  assert.equal(allow({start: new Date(2026, 11, 21, 9), end: new Date(2026, 11, 22, 10), allDay: false}), false,
    'two days of a week are not one booking');
  assert.equal(allow({start: new Date(2026, 11, 21), end: new Date(2026, 11, 22), allDay: true}), false);

  const week = startCalendar({config: {mode: 'week', weekProvider: '999998'}});
  await week.answer(rangeAnswer({mode: 'week'}));
  week.calendar.options.select(selection('2026-12-22T14:00:00', '2026-12-22T14:30:00', null));
  const url = new URL(week.popups[0].url, 'https://clinic.invalid');
  assert.equal(url.searchParams.get('provider_no'), '999998', 'the week books for the provider it shows');
  assert.equal(url.searchParams.get('day'), '22');

  const month = startCalendar({config: {mode: 'month'}});
  await month.answer(rangeAnswer({mode: 'month'}));
  assert.equal(month.calendar.options.selectAllow({start: new Date(2026, 11, 21, 9), end: new Date(2026, 11, 21, 10),
    allDay: false}), false);
  month.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T10:00:00'));
  assert.equal(month.popups.length, 0);

  const readOnly = startCalendar({config: {canEdit: false}});
  await readOnly.answer(rangeAnswer());
  assert.equal(readOnly.calendar.options.selectable, false);
  readOnly.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:30:00'));
  assert.equal(readOnly.popups.length, 0, 'the server would refuse it; the page never offers it');
});

/** The strip's sections, each with its caption and its links. */
function strip(page) {
  const holder = page.byId('sw-mini-months');
  const sections = all(holder, (node) => /\bsw-mini-month\b/.test(node.className));
  const one = (section, name) => all(section, (node) => node.className.split(/\s+/).includes(name));
  return {
    holder,
    captions: sections.map((section) => one(section, 'sw-mini-caption')[0].textContent),
    nav: sections.map((section) => one(section, 'sw-mini-nav')[0]),
    weekLinks: sections.map((section) => one(section, 'sw-mini-week').map((cell) => cell.childNodes[0])),
    dayLinks: sections.map((section) => one(section, 'sw-mini-day').map((cell) => cell.childNodes[0])),
    links: all(holder, (node) => node.className === 'sw-mini-link').length
  };
}

test('the month view draws last and next month below it; their weeks and days open those views', async () => {
  const page = startCalendar({config: {mode: 'month'}});
  await page.answer(rangeAnswer({mode: 'month'}));
  const shown = strip(page);
  assert.equal(shown.holder.hidden, false);
  assert.deepEqual(shown.captions, ['2026-11 November', '2027-1 January']);
  assert.equal(shown.nav[0].textContent, 'Last Month');
  assert.equal(shown.nav[1].textContent, 'Next Month');
  assert.equal(shown.weekLinks[0].length, 5, 'November 2026 spans five weeks');
  assert.equal(shown.weekLinks[1].length, 6, 'January 2027 spans six');

  shown.weekLinks[1][1].fire('click');
  assert.equal(page.controller.state().mode, 'week');
  assert.equal(page.controller.state().date, '2027-01-03', 'the second row of January starts on Sunday the 3rd');
  assert.equal(page.calendar.view.type, 'timeGridWeek');
  assert.equal(page.byId('sw-mini-months').hidden, true, 'the strip belongs to the month view');
  assert.equal(page.byId('sw-mini-months').childNodes.length, 0);

  const days = startCalendar({config: {mode: 'month'}});
  await days.answer(rangeAnswer({mode: 'month'}));
  strip(days).dayLinks[0][14].fire('click');
  assert.equal(days.controller.state().mode, 'day');
  assert.equal(days.controller.state().date, '2026-11-15');
});

test('Last Month and Next Month in the strip step the month, and the strip follows it', async () => {
  const page = startCalendar({config: {mode: 'month'}});
  await page.answer(rangeAnswer({mode: 'month'}));
  strip(page).nav[0].fire('click');
  assert.equal(page.controller.state().mode, 'month');
  assert.equal(page.controller.state().date.substring(0, 7), '2026-11');
  await page.answer(rangeAnswer({mode: 'month', start: '2026-11-01', end: '2026-12-01'}));
  assert.deepEqual(strip(page).captions, ['2026-10 October', '2026-12 December']);

  strip(page).nav[1].fire('click');
  assert.equal(page.controller.state().date.substring(0, 7), '2026-12');
});

test('the strip is plain numbers for a login that may only see months, and absent from other views', async () => {
  const months = startCalendar({config: {mode: 'month', canDay: false}});
  await months.answer(rangeAnswer({mode: 'month', resources: []}));
  const shown = strip(months);
  assert.equal(shown.holder.hidden, false);
  assert.equal(shown.links, 0, 'no week or day of the strip opens a view this login may not see');

  const day = startCalendar();
  await day.answer(rangeAnswer());
  assert.equal(day.byId('sw-mini-months').hidden, true);
  assert.equal(day.byId('sw-mini-months').childNodes.length, 0);
});

test('the month sheet is coloured as the legacy one, and the other views are left alone', async () => {
  const page = startCalendar({config: {mode: 'month'}});
  await page.answer(rangeAnswer({mode: 'month'}));
  const options = page.calendar.options;
  const month = {type: 'dayGridMonth'};
  assert.equal(options.dayCellClass({view: month, isOther: false}), 'sw-month-day');
  assert.equal(options.dayCellClass({view: month, isOther: true}), 'sw-month-other');
  assert.equal(options.dayCellTopClass({view: month, dow: 0}), 'sw-month-top sw-month-top-first',
    'the week number has room before Sunday\'s date');
  assert.equal(options.dayCellTopClass({view: month, dow: 3}), 'sw-month-top');
  assert.equal(options.dayCellTopInnerClass({view: month}), 'sw-month-date');
  assert.deepEqual([0, 1, 6].map((dow) => options.dayHeaderClass({view: month, dow})), ['sw-dow-sun', '', 'sw-dow-sat']);

  const week = {type: 'resourceTimeGridWeek'};
  assert.equal(options.dayCellClass({view: week, isOther: false}), '');
  assert.equal(options.dayCellTopClass({view: week, dow: 0}), '');
  assert.equal(options.dayCellTopInnerClass({view: week}), '');
  assert.equal(options.dayHeaderClass({view: week, dow: 0}), '');
});

test('a shift is text in its own month\'s cells and never in the grey days either side', async () => {
  const page = startCalendar({config: {mode: 'month'}});
  await page.answer(rangeAnswer({mode: 'month', start: '2026-11-29', end: '2027-01-03', shifts: [
    {date: '2026-11-30', title: 'FAKE-SHIFT-NOV'},
    {date: '2026-12-01', title: 'FAKE-SHIFT-DEC'},
    {date: '2027-01-02', title: 'FAKE-SHIFT-JAN'}
  ]}));
  const shifts = page.calendar.events().filter((event) => event.extendedProps.kind === 'shift');
  assert.deepEqual(shifts.map((event) => event.title), ['FAKE-SHIFT-DEC']);
  assert.equal(shifts[0].color, 'transparent', 'FullCalendar 7 colours an event from color alone');
  assert.equal(shifts[0].contrastColor, '#00283c');
});

/** The notice kinds the page shows now. */
function noticesShown(page) {
  return page.byId('sw-notices').childNodes.map((node) => node.getAttribute('data-sw-notice'));
}

test('a move without an answer reads the range again, even with polling off, and says so if that fails too', async () => {
  const page = await shown();
  const reverted = drop(page, appointment());
  page.posts[0].reject({kind: 'network', status: 0});
  await page.settle();
  assert.deepEqual(reverted, ['a-1'], 'the drag is put back where it started');
  assert.equal(page.unanswered().length, 1, 'the server may have stored the move: its range is read once');

  const read = page.unanswered()[0];
  read.done = true;
  read.reject({kind: 'network', status: 0});
  await page.settle();
  assert.ok(noticesShown(page).includes('networkError'), 'a failed read is shown, with its Retry');
});

test('a move answered with a server error reads the range again, so the appointment is drawn where the server has it', async () => {
  const page = await shown();
  drop(page, appointment());
  page.posts[0].reject({kind: 'failed', status: 500});
  await page.settle();
  assert.equal(page.unanswered().length, 1, 'a server error may come after the move was stored');
  await page.answer(rangeAnswer({appointments: [appointment({start: '2026-12-21T09:30:00', end: '2026-12-21T09:45:00'})]}));
  const drawn = page.calendar.events().find((event) => event.extendedProps.kind === 'appointment');
  assert.equal(drawn.start, '2026-12-21T09:30:00');
});

test('a move refused for a reason reads nothing again: the server stored nothing', async () => {
  for (const refusal of [
    {kind: 'invalid', status: 422, error: 'templateSameDay'},
    {kind: 'forbidden', status: 403},
    {kind: 'badRequest', status: 400}
  ]) {
    const page = await shown();
    const reverted = drop(page, appointment());
    page.posts[0].reject(refusal);
    await page.settle();
    assert.deepEqual(reverted, ['a-1'], refusal.kind + ': the drag is put back');
    assert.equal(page.unanswered().length, 0, refusal.kind + ': nothing is loaded');
  }
});

test('a stale move is read again once, not twice', async () => {
  const page = await shown();
  drop(page, appointment());
  page.posts[0].reject({kind: 'stale', status: 409});
  await page.settle();
  assert.equal(page.unanswered().length, 1);
});

test('an appointment whose move is unanswered cannot be dragged or resized again until it is', async () => {
  const page = await shown();
  const first = appointment();
  const other = appointment({id: 'a-2', appointmentNo: 2});
  const allow = page.calendar.options.eventAllow;
  const dragged = (dto) => ({extendedProps: {kind: 'appointment', sw: dto}});
  assert.equal(allow({}, dragged(first)), true);
  drop(page, first);
  assert.equal(allow({}, dragged(first)), false, 'the dropped appointment waits for its answer');
  assert.equal(allow({}, dragged(other)), true, 'every other appointment can still be moved');
  page.posts[0].reject({kind: 'invalid', status: 422, error: 'templateSameDay'});
  await page.settle();
  assert.equal(allow({}, dragged(first)), true, 'once answered it can be moved again');
});

test('a slot of a view whose range has not arrived, or failed, books nothing until it has', async () => {
  const page = await shownWithTemplates([template('2026-12-21T09:00', '2026-12-21T09:15', 'Day')]);
  page.controller.step(1);
  assert.equal(page.unanswered().length, 1, 'the next day is being read');
  page.calendar.options.dateClick({date: new Date(2026, 11, 22, 9, 0), resource: {id: '999998'}});
  page.calendar.options.select(selection('2026-12-22T09:00:00', '2026-12-22T09:30:00'));
  assert.equal(page.popups.length, 0, 'the previous day\'s templates are never used for this one');
  assert.ok(noticesShown(page).includes('rangeLoading'));

  const read = page.unanswered()[0];
  read.done = true;
  read.reject({kind: 'failed', status: 500});
  await page.settle();
  page.calendar.options.dateClick({date: new Date(2026, 11, 22, 9, 0), resource: {id: '999998'}});
  assert.equal(page.popups.length, 0, 'nor after the read failed');

  page.controller.refresh();
  await page.answer(rangeAnswer({start: '2026-12-22', end: '2026-12-23',
    templates: [template('2026-12-22T09:00', '2026-12-22T09:15', '', {duration: 30})]}));
  page.calendar.options.dateClick({date: new Date(2026, 11, 22, 9, 0), resource: {id: '999998'}});
  assert.equal(page.popups.length, 1, 'once this day\'s range is in, the slot books');
  assert.equal(new URL(page.popups[0].url, 'https://clinic.invalid').searchParams.get('duration'), '30');
});

test('Today on a page left open past midnight reads the range and goes to the clinic\'s new day', async () => {
  const page = startCalendar({config: {date: '2026-12-21', today: '2026-12-21'}});
  await page.answer(rangeAnswer({today: '2026-12-21'}));
  page.controller.today();
  assert.equal(page.unanswered().length, 1, 'the day shown is the page\'s today, so the range is read for the server\'s');
  await page.answer(rangeAnswer({today: '2026-12-22'}));
  assert.equal(page.controller.state().date, '2026-12-22');
  assert.equal(page.unanswered().length, 1, 'and the new day is read');
});

test('Today does not pull the page back when another date was chosen before its answer came', async () => {
  const page = startCalendar({config: {date: '2026-12-21', today: '2026-12-21'}});
  await page.answer(rangeAnswer({today: '2026-12-21'}));
  page.controller.today();
  page.controller.step(3);
  await page.answer(rangeAnswer({start: '2026-12-24', end: '2026-12-25', today: '2026-12-22'}));
  assert.equal(page.controller.state().date, '2026-12-24');
});

test('the date label follows a step to another day before its range arrives', async () => {
  const toolbarRenders = [];
  const page = await shown({toolbarRenders});
  page.controller.step(1);
  assert.equal(page.unanswered().length, 1, 'the next day is being read');
  assert.equal(toolbarRenders[toolbarRenders.length - 1], '2026-12-22', 'the label names the day the grid shows');
  await page.answer(rangeAnswer({start: '2026-12-22', end: '2026-12-23', today: '2026-12-21'}));
  assert.equal(toolbarRenders[toolbarRenders.length - 1], '2026-12-22');
});

test('Today does not override a date chosen inside the month already shown before its answer came', async () => {
  // A login that may only see months: Today opens the month, and a week forward stays inside it.
  const page = startCalendar({config: {mode: 'month', canDay: false, date: '2026-12-21', today: '2026-12-21'}});
  const month = {mode: 'month', start: '2026-11-29', end: '2027-01-10'};
  await page.answer(rangeAnswer(Object.assign({today: '2026-12-21'}, month)));
  page.controller.today();
  assert.equal(page.unanswered().length, 1, 'Today reads the range for the clinic\'s date');
  page.controller.navigate('2026-12-28');
  assert.equal(page.unanswered().length, 2, 'the calendar reads the range again for the date chosen');
  await page.answer(rangeAnswer(Object.assign({today: '2026-12-22'}, month)));
  await page.answer(rangeAnswer(Object.assign({today: '2026-12-22'}, month)));
  assert.equal(page.controller.state().date, '2026-12-28', 'the date chosen after Today stays');
  assert.equal(page.unanswered().length, 0, 'and nothing more is read');
});

test('Today from a zoomed provider reads the range once', async () => {
  const page = startCalendar({config: {zoomProvider: '999998', date: '2026-12-21', today: '2026-12-21'}});
  await page.answer(rangeAnswer());
  page.controller.today();
  assert.equal(page.unanswered().length, 1, 'the all-provider range is read once, not also from Today');
  assert.equal(page.controller.state().zoomProvider, null);
  assert.match(page.unanswered()[0].url, /view=0/);
});

test('after a move the appointment is moved again from its new column and version, before the range is read', async () => {
  const page = await shown();
  const dto = appointment();
  page.calendar.options.eventDrop({
    event: {start: new Date(2026, 11, 21, 10, 0), end: new Date(2026, 11, 21, 10, 15), extendedProps: {kind: 'appointment', sw: dto}},
    newResource: {id: '999997'}, revert() { throw new Error('not reverted'); }
  });
  page.posts[0].resolve({appointmentNo: 1, editVersion: '1766300099000'});
  await page.settle();
  assert.equal(page.unanswered().length, 1, 'the new range has not arrived');

  drop(page, dto, '2026-12-21T10:30:00');
  assert.equal(page.posts[1].fields.providerNo, '999997', 'a move in the same column keeps the new column');
  assert.equal(page.posts[1].fields.editVersion, '1766300099000');
});

test('a move refused after another view was opened is not undone in that view, which is read instead', async () => {
  for (const settle of [
    (page) => page.posts[0].reject({kind: 'invalid', status: 422, error: 'siteMismatch'}),
    (page) => page.posts[0].reject({kind: 'confirm', status: 428, confirm: ['overlap']})
  ]) {
    const page = await shown({confirm: [false]});
    const reverted = drop(page, appointment());
    page.controller.changeMode('month');
    assert.equal(page.unanswered().length, 0, 'the month waits for the move');
    settle(page);
    await page.settle();
    assert.deepEqual(reverted, [], 'the day\'s appointment is not put into the month');
    assert.equal(page.unanswered().length, 1, 'the month is read once');
    assert.match(page.unanswered()[0].url, /mode=month/);
  }
});

test('a move to a provider who does not work at the appointment\'s site says so', async () => {
  const page = await shown();
  drop(page, appointment());
  page.posts[0].reject({kind: 'invalid', status: 422, error: 'siteMismatch'});
  await page.settle();
  assert.deepEqual(noticesShown(page), ['siteMismatch']);
});

test('stepping months from a month\'s last day goes to the next and the last month, never past or back to the same one', async () => {
  for (const [date, sign, expected] of [
    ['2026-01-31', 1, '2026-02-28'], ['2026-12-31', -1, '2026-11-30'], ['2026-03-31', -1, '2026-02-28'],
    ['2026-10-31', 1, '2026-11-30']
  ]) {
    const page = startCalendar({config: {mode: 'month', date}});
    page.controller.step(sign);
    assert.equal(page.controller.state().date, expected, date);
  }
});

test('without weekends a Sunday means the week after it, from the month, the day and the address', async () => {
  const config = {weekends: false};
  const month = startCalendar({config: Object.assign({mode: 'month'}, config)});
  await month.answer(rangeAnswer({mode: 'month'}));
  month.calendar.options.navLinkWeekClick(new Date(2026, 11, 6));
  assert.equal(month.controller.state().date, '2026-12-07', 'the second week of December starts on Monday the 7th');
  assert.equal(month.controller.state().mode, 'week');

  const day = startCalendar({config: Object.assign({date: '2026-12-20'}, config)});
  day.controller.changeMode('week');
  assert.equal(day.controller.state().date, '2026-12-21');

  const address = startCalendar({config: Object.assign({mode: 'week', weekProvider: '999998', date: '2026-12-20'}, config)});
  assert.equal(address.controller.state().date, '2026-12-21');

  const withWeekends = startCalendar({config: {date: '2026-12-20'}});
  withWeekends.controller.changeMode('week');
  assert.equal(withWeekends.controller.state().date, '2026-12-20', 'a week with weekends starts on that Sunday');
});

test('another site opens the page again for the site\'s own groups and messages, once every choice is answered', async () => {
  const page = await shown({config: {mode: 'week', weekProvider: '999997'}});
  const address = page.sandbox.location.href;
  page.controller.setSite('FAKE North');
  page.controller.setGroup('_grp_FAKE');
  await page.settle();
  page.posts[0].resolve({group: '.default', site: 'FAKE North', persisted: true});
  await page.settle();
  assert.equal(page.sandbox.location.href, address, 'the group choice made after it is not cut off');
  page.posts[1].resolve({group: 'FAKE', site: 'FAKE North', persisted: true});
  await page.settle();
  const opened = new URL(page.sandbox.location.href, 'https://clinic.invalid');
  assert.equal(opened.pathname, '/carlos/schedule/workspace');
  assert.equal(opened.searchParams.get('mode'), 'day', 'the week\'s provider may not work at the new site');
  assert.equal(opened.searchParams.get('provider_no'), null);
  assert.equal(page.unanswered().length, 0, 'the old page reads nothing more');
});

test('a group chosen in the month forgets the week\'s provider of the old view', async () => {
  const page = startCalendar({config: {mode: 'month', weekProvider: '999997'}});
  await page.answer(rangeAnswer({mode: 'month', resources: []}));
  page.controller.setGroup('_grp_FAKE');
  await page.settle();
  page.posts[0].resolve({persisted: true});
  await page.settle();
  await page.answer(rangeAnswer({mode: 'month', resources: []}));
  page.calendar.options.navLinkWeekClick(new Date(2026, 11, 6));
  assert.equal(page.controller.state().weekProvider, '999998', 'the caller\'s own week, which is always offered');
  await page.answer(rangeAnswer({mode: 'week', resources: [{id: '999998', title: 'FAKE-SELF', order: 0, self: true, days: []}]}));
  assert.equal(page.byId('sw-week-provider').textContent, 'FAKE-SELF', 'the toolbar names the week\'s provider');
});

test('a view choice whose answer is lost says the outcome is unknown and offers a reload', async () => {
  const page = await shown();
  page.controller.setGroup('_grp_FAKE');
  await page.settle();
  page.posts[0].reject({kind: 'network', status: 0});
  await page.settle();
  assert.equal(page.posts.length, 1, 'it is not sent again: a newer choice in another tab may stand by now');
  assert.deepEqual(noticesShown(page), ['contextUnknown']);
  assert.equal(page.byId('mygroup_no').disabled, true, 'no later choice is made here until the page is loaded again');
  assert.equal(page.byId('site').disabled, true);
});

test('refresh1 leaves a zoomed provider and opens the page again for its saved settings', async () => {
  const page = await shown({config: {zoomProvider: '999998'}});
  page.sync().reloadPage();
  const opened = new URL(page.sandbox.location.href, 'https://clinic.invalid');
  assert.equal(opened.searchParams.get('view'), '0');
  assert.equal(opened.searchParams.get('curProvider'), null);
  assert.equal(page.reloads.length, 0);

  const plain = await shown();
  plain.sync().reloadPage();
  assert.equal(plain.reloads.length, 1, 'an unzoomed page is reloaded as it is');
});

test('the Schedule tab goes back to the day sheet, and on it switches between every provider and the scheduled ones', async () => {
  const attributes = {};
  const reviewTab = {setAttribute: (name, value) => { attributes[name] = value; }};
  const page = await shown({config: {viewAll: true}, reviewTab});
  assert.equal(attributes['data-review-key'], '0');

  page.controller.changeMode('month');
  page.sandbox.review(attributes['data-review-key']);
  assert.equal(page.controller.state().mode, 'day');
  assert.equal(page.controller.state().viewAll, true, 'coming back changes nothing else');

  page.sandbox.review(attributes['data-review-key']);
  assert.equal(page.controller.state().viewAll, false);
  await page.answer(rangeAnswer());
  assert.equal(attributes['data-review-key'], '1');
  page.sandbox.review(attributes['data-review-key']);
  assert.equal(page.controller.state().viewAll, true, 'a second click shows every provider again');
});

/** Opens an appointment's unbill link, as a click on it does. */
function unbill(page) {
  const dto = appointment({links: [{kind: 'unbill', label: '-B', url: '/carlos/billing/FakeUnbill?appointment_no=1',
    window: 'unbilled'}]});
  const cell = page.calendar.options.eventContent({event: {extendedProps: {kind: 'appointment', sw: dto}}});
  all({childNodes: cell.domNodes}, (node) => node.classList.contains('sw-link'))[0].fire('click');
}

test('unbilling opens its window inside the click, a new tab for a login that opens tabs', async () => {
  const popup = await shown();
  unbill(popup);
  assert.deepEqual(popup.opened.map((entry) => entry.name), ['unbilled'], 'before the token has been waited for');
  await popup.settle();
  assert.deepEqual(popup.submitted.map((form) => form.target), ['unbilled']);

  const tab = await shown({navigationMode: 'tab'});
  unbill(tab);
  await tab.settle();
  assert.match(tab.opened[0].name, /^unbilled-\d+$/, 'a tab of its own, never one already open');
  assert.equal(tab.opened[0].features, undefined);
  assert.equal(tab.submitted[0].target, tab.opened[0].name);
});

test('unbilling without a token closes the window it opened and says why', async () => {
  const page = await shown({token: () => Promise.reject({kind: 'csrf', status: 0})});
  unbill(page);
  await page.settle();
  assert.equal(page.opened[0].closed, true);
  assert.deepEqual(page.submitted, []);
  assert.deepEqual(noticesShown(page), ['csrfFailed']);
});

test('a hidden tooltip keeps no patient text in the page', async () => {
  const page = await shown();
  const dto = appointment({tooltip: [{kind: 'name', text: 'FAKE-PATIENT'}]});
  page.calendar.options.eventMouseEnter({event: {extendedProps: {kind: 'appointment', sw: dto}},
    el: {getBoundingClientRect: () => ({top: 0, bottom: 10, left: 0})}});
  assert.equal(page.byId('sw-tooltip').textContent, 'FAKE-PATIENT');
  page.calendar.options.eventMouseLeave({});
  assert.equal(page.byId('sw-tooltip').hidden, true);
  assert.equal(page.byId('sw-tooltip').childNodes.length, 0);
});

test('a refused move takes down the tooltip of the appointment it puts back', async () => {
  const page = await shown();
  const dto = appointment({tooltip: [{kind: 'name', text: 'FAKE-PATIENT'}]});
  drop(page, dto);
  page.calendar.options.eventMouseEnter({event: {extendedProps: {kind: 'appointment', sw: dto}},
    el: {getBoundingClientRect: () => ({top: 0, bottom: 10, left: 0})}});
  assert.equal(page.byId('sw-tooltip').hidden, false, 'the dropped appointment is under the pointer');
  page.posts[0].reject({kind: 'invalid', status: 422, error: 'siteMismatch'});
  await page.settle();
  assert.equal(page.byId('sw-tooltip').hidden, true);
  assert.equal(page.byId('sw-tooltip').childNodes.length, 0);
});
