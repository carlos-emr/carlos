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
const {startCalendar, rangeAnswer, appointment, all, element} = require('./lib/schedule-workspace-calendar-sandbox');

/** A drop the way FullCalendar reports it: the moved event and the revert it offers. */
function drop(page, dto, start = '2026-12-21T10:00:00') {
  const reverted = [];
  const begin = new Date(start + 'Z');
  const event = {start: begin, end: new Date(begin.getTime() + 15 * 60000), extendedProps: {kind: 'appointment', sw: dto},
    setDates(from, to) { Object.assign(this, {start: from, end: to}); }};
  page.dropped = event;
  page.calendar.options.eventDrop({
    event,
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
    event: {start: new Date('2026-12-21T10:00:00Z'), end: new Date('2026-12-21T10:15:00Z'),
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

test('reasons hidden during an unanswered move or a drag are gone from the page at once', async () => {
  const dto = () => appointment({
    badges: [{kind: 'alert', text: 'A', title: 'FAKE alert'}],
    links: [{kind: 'encounter', label: 'E', url: '/carlos/encounter?reason=FAKE+reason'}],
    tooltip: [{kind: 'name', text: 'FAKE-PATIENT'}, {kind: 'reason', text: 'FAKE reason'}]
  });
  const shortcuts = {install(options) { shortcuts.actions = options.actions; }};
  const stored = {reason_999998: 'true'};
  const storage = {getItem: (key) => (key in stored ? stored[key] : null), setItem: (key, value) => { stored[key] = value; }};
  const begin = async () => {
    stored.reason_999998 = 'true';
    const page = startCalendar({shortcuts, storage, config: {toggleReasonByProvider: true}});
    await page.answer(rangeAnswer({appointments: [dto()]}));
    const heading = page.calendar.options.resourceDayHeaderContent({resource: {extendedProps: {sw: rangeAnswer().resources[0]}}});
    page.toggle = all({childNodes: heading.domNodes}, (node) => node.classList.contains('sw-reason-toggle'))[0];
    return page;
  };
  /** All that can be read in a visit: on it, by pointing at a part of it, and at the foot of the window. */
  const readable = (node) => all(node, () => true).filter((part) => !part.hidden)
    .map((part) => [part.childNodes.length === 1 ? part.textContent : '', part.title || '', part.href || ''].join(' ')).join(' ');
  const secret = /FAKE reason|FAKE\+reason|FAKE alert/;

  for (const hold of ['move', 'drag']) {
    const page = await begin();
    const visit = page.visit('a' + dto().id);
    let copy = null;
    if (hold === 'move') {
      drop(page, page.calendar.drawn[0].event.extendedProps.sw);
    } else {
      page.calendar.options.eventDragStart();
      // FullCalendar's copy of the visit, under the pointer.
      copy = element('div');
      page.calendar.options.eventContent({event: page.calendar.drawn[0].event, isMirror: true}).domNodes
        .forEach((node) => copy.appendChild(node));
      page.byId('sw-calendar').appendChild(copy);
    }
    page.calendar.options.eventMouseEnter({event: page.calendar.drawn[0].event, el: visit});
    assert.match(readable(visit), secret);
    assert.match(page.byId('sw-tooltip').textContent, secret);
    const adds = page.calendar.sourceAdds;

    shortcuts.actions.toggleReasons();
    assert.doesNotMatch(readable(visit), secret, hold);
    assert.doesNotMatch(page.byId('sw-tooltip').textContent, secret, hold);
    if (copy) assert.doesNotMatch(readable(copy), secret);
    assert.equal(page.toggle.getAttribute('aria-pressed'), 'false');
    assert.equal(page.calendar.sourceAdds, adds, 'and nothing is rebuilt yet');

    shortcuts.actions.toggleReasons();
    assert.match(readable(visit), secret, 'nor does showing them wait');
    assert.equal(page.toggle.getAttribute('aria-pressed'), 'true');
  }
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
  const dragged = {extendedProps: {kind: 'appointment', sw: dto}};
  button.fire('click');
  assert.equal(page.calendar.options.eventAllow({}, dragged), false, 'nor is it dragged before the answer');
  button.fire('click');
  assert.equal(page.posts.length, 1, 'a double click sends one change');
  assert.equal(page.posts[0].fields.editVersion, dto.editVersion, 'for the visit as it was drawn, its time included');
  page.posts[0].resolve({providerNo: '999998', status: 'H'});
  await page.settle();
  button.fire('click');
  assert.equal(page.posts.length, 1, 'the cell on screen still has the old status: it waits for the new range');
  assert.equal(page.calendar.options.eventAllow({}, dragged), false, 'nor can it be dragged with its old version');

  const next = appointment({status: 'H', nextStatus: 'P', editVersion: '1766300060000'});
  await page.answer(rangeAnswer({appointments: [next]}));
  assert.equal(page.calendar.options.eventAllow({}, {extendedProps: {kind: 'appointment', sw: next}}), true);
  statusButton(page, next).fire('click');
  assert.equal(page.posts.length, 2, 'once the schedule has been read again, the next click is sent');
  assert.equal(page.posts[1].fields.currentStatus, 'H');
});

test('a login that may only see months is never sent to a day', async () => {
  const page = startCalendar({config: {mode: 'month', canDay: false}});
  await page.answer(rangeAnswer({mode: 'month', resources: []}));
  const options = page.calendar.options;
  assert.equal(options.views.dayGridMonth.navLinks, false, 'the day and week numbers are not links');

  options.dateClick({date: new Date(Date.UTC(2026, 11, 22))});
  options.navLinkDayClick(new Date(Date.UTC(2026, 11, 22)));
  options.navLinkWeekClick(new Date(Date.UTC(2026, 11, 20)));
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
  page.calendar.options.dateClick({date: new Date(Date.UTC(2026, 11, 22))});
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
  const cell = timeCell(page, 9);
  assert.equal(cell.title, '09:00am - 09:29am');
  page.controller.refresh();
  await page.answer(rangeAnswer({slotMinutes: 10}));
  assert.equal(cell.title, '09:00am - 09:09am', 'FullCalendar keeps the cell when the slots get another length');
});

test('the current-time line is at the clinic\'s time, whatever this computer\'s clock says', async () => {
  const page = startCalendar({config: {now: '2026-12-21T14:06:00'}});
  const shows = () => {
    const now = page.calendar.options.now();
    return [now.getUTCFullYear(), now.getUTCMonth() + 1, now.getUTCDate(), now.getUTCHours(), now.getUTCMinutes()].join(' ');
  };
  assert.equal(shows(), '2026 12 21 14 6');
  page.clock.now += 5 * 60000;
  assert.equal(shows(), '2026 12 21 14 11', 'it goes on with the time that passes');
  await page.answer(rangeAnswer({now: '2026-12-21T14:09:30'}));
  assert.equal(shows(), '2026 12 21 14 9', 'and each read sets it again');
  page.controller.refresh();
  await page.answer(rangeAnswer());
  assert.equal(shows(), '2026 12 21 14 9', 'an answer without the time leaves it');
});

/** A time of the time column, mounted as FullCalendar mounts it. */
function timeCell(page, hour) {
  const cell = element('div');
  page.byId('sw-calendar').appendChild(cell);
  page.calendar.options.slotHeaderDidMount({el: cell, time: {milliseconds: hour * 3600000}});
  return cell;
}

test('a time books with the mouse and the keyboard while one provider\'s day is shown, and never in a week', async () => {
  const page = await shown({config: {weekProvider: '999998'}});
  const cell = timeCell(page, 9);
  assert.deepEqual([cell.getAttribute('role'), cell.getAttribute('tabindex'), cell.getAttribute('aria-label')],
    ['button', '0', 'Book 09:00am - 09:14am']);
  cell.fire('click');
  cell.fire('keydown', {key: 'Enter'});
  cell.fire('keydown', {key: ' '});
  cell.fire('keydown', {key: 'Tab'});
  assert.deepEqual(page.popups.map((popup) => new URL(popup.url, 'https://clinic.invalid').searchParams.get('start_time')),
    ['09:00', '09:00', '09:00']);

  page.controller.changeMode('week');
  await page.answer(rangeAnswer({mode: 'week'}));
  cell.fire('click');
  cell.fire('keydown', {key: 'Enter'});
  assert.equal(page.popups.length, 3, 'a week has several days beside one column of times: which one is meant is not said');
  assert.equal(cell.getAttribute('role'), null, 'nor does it say it can be pressed');
});

/** Two providers' columns, whose headings FullCalendar has drawn. */
async function twoProviders(extra = {}, second = {}) {
  const answer = rangeAnswer(extra.mode ? {mode: extra.mode} : {});
  answer.resources.push({id: '101', title: 'FAKE-TWO', order: 1, self: false, days: [], ...second});
  const page = startCalendar(extra.mode ? {config: {mode: extra.mode}} : {});
  await page.answer(answer);
  page.headings = answer.resources.map((dto) => {
    const heading = page.calendar.options.resourceDayHeaderContent(
      {resource: {extendedProps: {sw: dto}}, date: new Date(Date.UTC(2026, 11, 21))}).domNodes[0];
    page.byId('sw-calendar').appendChild(heading);
    return heading;
  });
  page.chosen = () => page.headings.map((heading) => heading.classList.contains('sw-heading-chosen'));
  return page;
}

function booked(page) {
  return page.popups.map((popup) => {
    const query = new URL(popup.url, 'https://clinic.invalid').searchParams;
    return query.get('provider_no') + ' ' + query.get('start_time');
  });
}

/** The scale of times as FullCalendar draws it, hidden from a screen reader beside or inside its heading. */
function timeScale(page, role) {
  const table = page.byId('sw-calendar').appendChild(element('div'));
  const heading = element('div');
  heading.setAttribute('role', role);
  heading.appendChild(element('div')).textContent = 'FAKE heading';
  table.appendChild(heading);
  const scale = (role === 'rowheader' ? heading : table).appendChild(element('div'));
  scale.setAttribute('aria-hidden', 'true');
  const cell = scale.appendChild(element('div')).appendChild(element('div'));
  cell.textContent = '09:00';
  page.calendar.options.slotHeaderDidMount({el: cell, time: {milliseconds: 9 * 3600000}});
  return {scale, heading, cell};
}

test('a screen reader finds the times while they book, under a heading that keeps its own name', async () => {
  const page = await shown({config: {weekProvider: '999998'}});
  const {scale, heading, cell} = timeScale(page, 'rowheader');
  assert.equal(cell.getAttribute('role'), 'button');
  assert.equal(scale.getAttribute('aria-hidden'), null);
  assert.equal(heading.getAttribute('aria-label'), 'FAKE heading', 'not the whole list of times');
  assert.equal(heading.getAttribute('aria-owns'), null, 'it is around them already');

  page.controller.changeMode('week');
  await page.answer(rangeAnswer({mode: 'week', appointments: [appointment()]}));
  assert.equal(cell.getAttribute('role'), null);
  assert.equal(scale.getAttribute('aria-hidden'), 'true', 'nothing to press: the table names the times in words');

  page.controller.changeMode('timeline');
  await page.answer(rangeAnswer({mode: 'timeline', appointments: [appointment()]}));
  assert.equal(scale.getAttribute('aria-hidden'), null);
});

test('a time\'s name starts with the time on the screen', async () => {
  const page = await shown({config: {weekProvider: '999998'}});
  assert.equal(timeScale(page, 'rowheader').cell.getAttribute('aria-label'), '09:00 Book 09:00am - 09:14am');
});

test('the week\'s headings are read as drawn, and the month\'s stay as FullCalendar has them', async () => {
  const page = await shown({config: {mode: 'week', date: '2026-12-21', weekProvider: '999998'}});
  const heading = () => {
    const cell = element('div');
    cell.appendChild(element('div')).setAttribute('aria-hidden', 'true');
    page.calendar.options.dayHeaderDidMount({el: cell, date: headingDay()});
    return cell.childNodes[0].getAttribute('aria-hidden');
  };
  assert.equal(heading(), null);
  page.controller.changeMode('month');
  assert.equal(heading(), 'true');
  page.controller.changeMode('week');
  page.calendar.options.dayHeaderDidMount({el: element('div'), date: headingDay()});
});

test('the timeline\'s times belong to the heading beside them', async () => {
  const page = await shown();
  const {scale, heading} = timeScale(page, 'columnheader');
  assert.equal(scale.getAttribute('aria-hidden'), null);
  assert.ok(scale.id);
  assert.equal(heading.getAttribute('aria-owns'), scale.id);
  assert.equal(heading.getAttribute('aria-label'), 'FAKE heading');

  const reader = await shown({config: {canEdit: false}});
  assert.equal(timeScale(reader, 'columnheader').scale.getAttribute('aria-hidden'), 'true', 'without the right to book');
});

test('with several providers the arrow keys choose whose time the keyboard books', async () => {
  const page = await twoProviders();
  const cell = timeCell(page, 9);
  assert.deepEqual([cell.getAttribute('role'), cell.getAttribute('tabindex'), cell.getAttribute('aria-keyshortcuts')],
    ['button', '0', 'ArrowLeft ArrowRight']);
  assert.equal(cell.getAttribute('aria-label'), 'Book 09:00am - 09:14am, FAKE-DOCTOR', 'it says whose time it is');
  assert.deepEqual(page.chosen(), [false, false], 'no heading is marked until the keyboard is on a time');

  cell.focus();
  assert.deepEqual(page.chosen(), [true, false]);
  cell.fire('keydown', {key: 'Enter'});
  cell.fire('keydown', {key: 'ArrowRight'});
  assert.equal(page.doc.activeElement, cell, 'the keyboard stays on the time');
  assert.deepEqual(page.chosen(), [false, true]);
  assert.equal(cell.getAttribute('aria-label'), 'Book 09:00am - 09:14am, FAKE-TWO');
  cell.fire('keydown', {key: ' '});
  cell.fire('keydown', {key: 'ArrowRight'});
  cell.fire('keydown', {key: 'Enter'});
  cell.fire('keydown', {key: 'ArrowLeft'});
  cell.fire('keydown', {key: 'Enter'});
  assert.deepEqual(booked(page), ['999998 09:00', '101 09:00', '101 09:00', '999998 09:00'],
    'the last column stays chosen at the end, it does not wrap');
  cell.fire('focusout', {relatedTarget: null});
  assert.deepEqual(page.chosen(), [false, false]);
});

test('the chosen provider stays chosen from one time to the next and over a refresh, and gives way when gone', async () => {
  const page = await twoProviders();
  const nine = timeCell(page, 9);
  const ten = timeCell(page, 10);
  nine.focus();
  nine.fire('keydown', {key: 'ArrowRight'});
  assert.equal(ten.getAttribute('aria-label'), 'Book 10:00am - 10:14am, FAKE-TWO', 'every time names the provider chosen');
  page.controller.refresh();
  const again = rangeAnswer();
  again.resources.push({id: '101', title: 'FAKE-TWO', order: 1, self: false, days: []});
  await page.answer(again);
  assert.equal(page.doc.activeElement, nine, 'a refresh leaves the keyboard on its time');
  assert.deepEqual(page.chosen(), [false, true]);
  nine.fire('keydown', {key: 'Enter'});

  page.controller.refresh();
  const other = rangeAnswer();
  other.resources.push({id: '102', title: 'FAKE-THREE', order: 1, self: false, days: []});
  await page.answer(other);
  assert.equal(nine.getAttribute('aria-label'), 'Book 09:00am - 09:14am, FAKE-DOCTOR');
  nine.fire('keydown', {key: 'Enter'});
  assert.deepEqual(booked(page), ['101 09:00', '999998 09:00']);
});

test('in the timeline the providers are rows, so the up and down keys choose', async () => {
  const page = await twoProviders({mode: 'timeline'});
  const cell = timeCell(page, 9);
  cell.focus();
  assert.equal(cell.getAttribute('aria-keyshortcuts'), 'ArrowUp ArrowDown');
  cell.fire('keydown', {key: 'ArrowRight'});
  assert.deepEqual(page.chosen(), [true, false], 'right scrolls the timeline');
  cell.fire('keydown', {key: 'ArrowDown'});
  cell.fire('keydown', {key: 'Enter'});
  assert.deepEqual(booked(page), ['101 09:00']);
});

test('a time names the slot it books in a column with slots of its own', async () => {
  const page = await twoProviders({}, {days: [{date: '2026-12-21', count: 0, scheduled: true, slotMinutes: 60}]});
  const cell = element('div');
  page.byId('sw-calendar').appendChild(cell);
  page.calendar.options.slotHeaderDidMount({el: cell, time: {milliseconds: 9.5 * 3600000}});
  cell.focus();
  cell.fire('keydown', {key: 'ArrowRight'});
  assert.equal(cell.getAttribute('aria-label'), 'Book 09:00am - 09:59am, FAKE-TWO');
  cell.fire('keydown', {key: 'Enter'});
  assert.deepEqual(booked(page), ['101 09:00']);
});

test('the mouse books no time with several providers, but a screen reader\'s press does', async () => {
  const page = await twoProviders();
  const cell = timeCell(page, 9);
  cell.fire('click', {detail: 1});
  assert.deepEqual(page.popups, [], 'the pointer has the providers\' own columns to click');
  cell.fire('click', {detail: 0});
  assert.deepEqual(booked(page), ['999998 09:00']);
});

test('a time books nothing without the right to book', async () => {
  const page = await shown({config: {canEdit: false}});
  const cell = timeCell(page, 9);
  cell.focus();
  cell.fire('click');
  cell.fire('keydown', {key: 'Enter'});
  assert.equal(cell.getAttribute('tabindex'), null);
  assert.deepEqual(page.popups, []);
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
  // In the browser's own zone the day the clocks go back is 25 hours long, and a 24-hour step from its
  // midnight ends at 23:00 the same day.
  await inZone('America/Toronto', async () => {
    for (const [mode, date, start, end] of [
      ['day', '2026-11-01', '2026-11-01', '2026-11-02'],
      ['day', '2026-03-08', '2026-03-08', '2026-03-09'],
      ['week', '2026-11-04', '2026-11-01', '2026-11-08'],
      ['month', '2026-11-15', '2026-11-01', '2026-12-06']
    ]) {
      const page = startCalendar({config: {mode, date, today: date, weekProvider: '999998'}});
      const url = new URL(page.unanswered()[0].url, 'https://clinic.invalid');
      assert.deepEqual([url.searchParams.get('start'), url.searchParams.get('end')], [start, end], mode + ' ' + date);
    }
  });
});

/** Runs a check in a browser whose clocks follow a time zone. */
async function inZone(name, check) {
  const zone = process.env.TZ;
  process.env.TZ = name;
  try {
    await check();
  } finally {
    if (zone === undefined) {
      delete process.env.TZ;
    } else {
      process.env.TZ = zone;
    }
  }
}

test('a browser whose own clocks change that night leaves the clinic\'s times as they are', async () => {
  await inZone('America/New_York', async () => {
    const open = async (date, extra = {}) => {
      const page = startCalendar({config: {date, today: date}});
      await page.answer(rangeAnswer({resources: ['999998', '101'].map((id, order) => ({id, title: 'FAKE ' + id, order,
        days: [{date, count: 0, scheduled: true, slotMinutes: 15}], links: []})), ...extra}));
      // As FullCalendar 7.2 gives a time to its callbacks (DateEnv.toDate), by the zone the page asks for.
      page.at = (time) => new Date(date + 'T' + time + ':00' + (page.calendar.options.timeZone === 'UTC' ? 'Z' : ''));
      page.booked = () => {
        const query = new URL(page.popups.at(-1).url, 'https://clinic.invalid').searchParams;
        return ['start_time', 'end_time', 'duration'].map((name) => query.get(name)).join(' ');
      };
      return page;
    };

    // 02:00 to 03:00 does not exist there on 8 March 2026. It does at a clinic in Saskatchewan.
    const visit = appointment({start: '2026-03-08T02:30:00', end: '2026-03-08T02:45:00'});
    const spring = await open('2026-03-08', {appointments: [visit]});
    spring.calendar.options.eventDrop({
      event: {start: spring.at('02:30'), end: spring.at('02:45'), extendedProps: {kind: 'appointment', sw: visit}},
      newResource: {id: '101'}, revert() { throw new Error('not reverted'); }
    });
    const {start, end, providerNo} = spring.posts[0].fields;
    assert.deepEqual([start, end, providerNo], ['2026-03-08T02:30', '2026-03-08T02:45', '101'], 'only the provider changes');
    spring.posts[0].resolve({appointmentNo: 1, editVersion: '1766300099000'});
    await spring.settle();
    await spring.answer(rangeAnswer());
    spring.calendar.options.dateClick({date: spring.at('02:30'), resource: {id: '999998'}});
    assert.equal(spring.booked(), '02:30 02:44 ', 'the time clicked is the time booked');
    spring.calendar.options.select({start: spring.at('01:30'), end: spring.at('03:00'), resource: {id: '999998'}});
    assert.equal(spring.booked(), '01:30 02:59 90');

    // 01:00 to 02:00 comes twice there on 1 November 2026.
    const autumn = await open('2026-11-01');
    autumn.calendar.options.select({start: autumn.at('00:30'), end: autumn.at('02:30'), resource: {id: '999998'}});
    assert.equal(autumn.booked(), '00:30 02:29 120', 'two hours are two hours');
  });
});

/** A template interval of the FAKE provider's column. */
/** A template interval as the server sends it: its times carry seconds (ScheduleWallClock.iso). */
function template(start, end, confirm, extra = {}) {
  return Object.assign({resourceId: '999998', start: start + ':00', end: end + ':00', code: 'F', description: 'FAKE code', colour: '#cccccc',
    confirm, duration: 15, allowDay: false, allowWeek: false, periodMinutes: 15}, extra);
}

/** A drag selection the way FullCalendar reports it. */
function selection(start, end, resourceId = '999998') {
  return {start: new Date(start + 'Z'), end: new Date(end + 'Z'), allDay: false, resource: resourceId ? {id: resourceId} : null};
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
  onCall.calendar.options.select(selection('2026-12-21T10:30:00', '2026-12-21T11:00:00'));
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
  sameWeek.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:30:00'));
  assert.equal(sameWeek.popups.length, 0);
  assert.equal(sameWeek.alerts.length, 1);

  const allowed = await shownWithTemplates([template('2026-12-21T09:00', '2026-12-21T09:15', 'Wk', {allowWeek: true})]);
  allowed.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:30:00'));
  assert.equal(allowed.popups.length, 1, 'within the week, the slot books');
});

test('a selection that ends at midnight follows no rule of the next day', async () => {
  // Slots of 7 minutes from 08:00: the last one, from 23:59, is cut short by midnight.
  const page = startCalendar();
  await page.answer(rangeAnswer({slotMinutes: 7, axisMinutes: 7,
    resources: rangeAnswer().resources.map((resource) => Object.assign({}, resource,
      {days: resource.days.map((day) => Object.assign({}, day, {slotMinutes: 7}))})),
    templates: [template('2026-12-22T00:00', '2026-12-22T00:07', 'Day')]}));
  page.calendar.options.select(selection('2026-12-21T23:45:00', '2026-12-22T00:00:00'));
  assert.deepEqual(page.alerts, []);
  const query = new URL(page.popups[0].url, 'https://clinic.invalid').searchParams;
  assert.deepEqual(['day', 'start_time', 'end_time', 'duration'].map((name) => query.get(name)), ['21', '23:45', '23:59', '15']);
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

test('a click whose pointer slips books once, with its template\'s length', async () => {
  const page = await shownWithTemplates([template('2026-12-21T09:00', '2026-12-21T09:15', '', {duration: 30})]);
  // FullCalendar reports both for a pointer that travels a few pixels within one step of the grid.
  page.calendar.options.dateClick({date: new Date(Date.UTC(2026, 11, 21, 9, 0)), resource: {id: '999998'}});
  page.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:15:00'));
  assert.equal(page.popups.length, 1);
  assert.equal(new URL(page.popups[0].url, 'https://clinic.invalid').searchParams.get('duration'), '30');

  const mixed = await tenAndFifteen();
  const at = (minute) => new Date(Date.UTC(2026, 11, 21, 9, minute));
  mixed.calendar.options.select({start: at(15), end: at(25), resource: {id: '101'}});
  const query = new URL(mixed.popups[0].url, 'https://clinic.invalid').searchParams;
  assert.deepEqual(['start_time', 'end_time', 'duration'].map((name) => query.get(name)), ['09:15', '09:29', ''],
    'two five-minute steps of the axis within one slot of the column: the slot, as a click books it');
});

test('a click on the first minute of a template follows its rule, and one that has ended does not apply', async () => {
  const templates = [template('2026-12-21T09:00', '2026-12-21T09:15', 'Day')];
  const first = await shownWithTemplates(templates);
  first.calendar.options.dateClick({date: new Date(Date.UTC(2026, 11, 21, 9, 0)), resource: {id: '999998'}});
  assert.equal(first.popups.length, 0, 'the same-day slot is refused from its first minute');
  assert.equal(first.alerts.length, 1);

  const after = await shownWithTemplates(templates);
  after.calendar.options.dateClick({date: new Date(Date.UTC(2026, 11, 21, 9, 15)), resource: {id: '999998'}});
  after.calendar.options.select(selection('2026-12-21T09:15:00', '2026-12-21T09:45:00'));
  assert.equal(after.popups.length, 2, 'the slot after it is free: a click and a selection both book');
  assert.deepEqual(after.alerts, []);
});

test('a click still books one slot with its template\'s length', async () => {
  const page = await shownWithTemplates([template('2026-12-21T09:00', '2026-12-21T09:15', '', {duration: 30})]);
  page.calendar.options.dateClick({date: new Date(Date.UTC(2026, 11, 21, 9, 0)), resource: {id: '999998'}});
  const url = new URL(page.popups[0].url, 'https://clinic.invalid');
  assert.equal(url.searchParams.get('duration'), '30');
  assert.equal(url.searchParams.get('end_time'), '09:14', 'the end is the slot the click was in');
});

test('a selection keeps to one day, never in the month, and a login that may not book cannot select', async () => {
  const page = await shownWithTemplates([]);
  const allow = page.calendar.options.selectAllow;
  assert.equal(allow({start: new Date(Date.UTC(2026, 11, 21, 9)), end: new Date(Date.UTC(2026, 11, 21, 10)), allDay: false}), true);
  assert.equal(allow({start: new Date(Date.UTC(2026, 11, 21, 23)), end: new Date(Date.UTC(2026, 11, 22, 0)), allDay: false}), true,
    'a selection that ends at midnight stays in its day');
  assert.equal(allow({start: new Date(Date.UTC(2026, 11, 21, 9)), end: new Date(Date.UTC(2026, 11, 22, 10)), allDay: false}), false,
    'two days of a week are not one booking');
  assert.equal(allow({start: new Date(Date.UTC(2026, 11, 21)), end: new Date(Date.UTC(2026, 11, 22)), allDay: true}), false);

  const week = startCalendar({config: {mode: 'week', weekProvider: '999998'}});
  await week.answer(rangeAnswer({mode: 'week'}));
  week.calendar.options.select(selection('2026-12-22T14:00:00', '2026-12-22T14:30:00', null));
  const url = new URL(week.popups[0].url, 'https://clinic.invalid');
  assert.equal(url.searchParams.get('provider_no'), '999998', 'the week books for the provider it shows');
  assert.equal(url.searchParams.get('day'), '22');

  const month = startCalendar({config: {mode: 'month'}});
  await month.answer(rangeAnswer({mode: 'month'}));
  assert.equal(month.calendar.options.selectAllow({start: new Date(Date.UTC(2026, 11, 21, 9)), end: new Date(Date.UTC(2026, 11, 21, 10)),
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

test('the keyboard stays on the strip while it follows the month, and a read in the background leaves it alone', async () => {
  const page = startCalendar({config: {mode: 'month'}});
  await page.answer(rangeAnswer({mode: 'month'}));
  const focus = () => page.doc.activeElement;
  // Compared here, not by assert.equal, which would print the whole page to show a difference.
  const onIt = (node, message) => assert.ok(focus() === node, message);
  for (const side of [1, 0]) {
    strip(page).nav[side].focus();
    focus().fire('click');
    onIt(strip(page).nav[side], 'the same button, drawn again');
    await page.answer(rangeAnswer({mode: 'month'}));
    onIt(strip(page).nav[side]);
  }

  const day = strip(page).dayLinks[1][14];
  day.focus();
  page.controller.refresh();
  await page.answer(rangeAnswer({mode: 'month'}));
  onIt(day, 'nothing changed, so nothing is drawn again');
  const week = strip(page).weekLinks[0][1];
  week.focus();
  page.controller.navigate('2026-12-24');
  assert.ok(focus() !== week, 'the strip was drawn again');
  onIt(strip(page).weekLinks[0][1], 'another day of the month shown: the same week');
  page.controller.step(1);
  onIt(strip(page).nav[0], 'a week that is no longer in the strip gives way to its month\'s button');

  page.byId('elsewhere').focus();
  page.controller.step(1);
  onIt(page.byId('elsewhere'), 'the focus is not taken from the rest of the page');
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
  assert.equal(options.dayHeaderClass({view: week, dow: 0}), 'sw-column-head', 'only the hook the print rules size it by');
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

test('a move whose answer is lost says it may not have been saved, and goes on saying so once the schedule is read', async () => {
  for (const lost of [{kind: 'network', status: 0}, {kind: 'failed', status: 200}, {kind: 'failed', status: 504}]) {
    const page = await shown();
    drop(page, appointment());
    page.posts[0].reject(lost);
    await page.settle();
    await page.answer(rangeAnswer({appointments: [appointment()]}));
    assert.deepEqual(noticesShown(page), ['moveUnknown'],
      'the visit may have jumped back: the reason must not leave with the next read');
  }
});

test('a status change whose answer is lost reads the schedule again and says it may not have been saved', async () => {
  for (const lost of [{kind: 'network', status: 0}, {kind: 'failed', status: 500}]) {
    const page = await shown();
    const dto = appointment();
    const button = statusButton(page, dto);
    button.fire('click');
    page.posts[0].reject(lost);
    await page.settle();
    assert.equal(page.unanswered().length, 1, 'the server may have the new status');
    button.fire('click');
    assert.equal(page.posts.length, 1, 'the status drawn may be the old one: no other change is sent from it');
    await page.answer(rangeAnswer({appointments: [appointment({status: 'H'})]}));
    assert.deepEqual(noticesShown(page), ['statusUnknown'], lost.kind);
  }
});

test('a schedule read that is not found or stale is not asked again by itself', async () => {
  for (const kind of ['notFound', 'stale', 'failed', 'badRequest', 'invalid']) {
    const page = startCalendar();
    for (let turn = 0; turn < 3; turn++) {
      for (const read of page.unanswered()) {
        read.done = true;
        read.reject({kind, status: 404});
      }
      await page.settle();
    }
    assert.equal(page.requests.length, 1, kind + ': it would be asked without end while CARLOS starts up');
    assert.deepEqual(noticesShown(page), ['loadFailed'], kind);
    const retry = all(page.byId('sw-notices'), (node) => node.className === 'sw-notice-action')[0];
    retry.fire('click');
    assert.equal(page.requests.length, 2, 'Retry asks once more');
  }
});

test('a day opened while a move is unanswered says it is loading until it has been read', async () => {
  const page = await shown();
  const busy = () => page.byId('sw-main').getAttribute('aria-busy');
  drop(page, appointment());
  page.controller.refresh();
  assert.equal(busy(), 'false', 'the day on the screen is the one asked for');
  page.controller.step(1);
  page.controller.step(1);
  assert.equal(busy(), 'true', 'an empty column would look like a free day');
  assert.equal(page.byId('sw-loading').hidden, false);
  page.posts[0].reject({kind: 'invalid', status: 422, error: 'templateSameDay'});
  await page.settle();
  assert.equal(busy(), 'true', 'now it is being read');
  await page.answer(rangeAnswer({start: '2026-12-23', end: '2026-12-24'}));
  assert.equal(busy(), 'false');
  assert.equal(page.byId('sw-loading').hidden, true);
});

test('the menu\'s counts are read with the schedule, in the background too, and at once on a refresh', async () => {
  const page = startCalendar({config: {refreshSeconds: 60}});
  assert.equal(page.alertReads.length, 1, 'with the page');
  await page.answer(rangeAnswer());
  page.controller.step(1);
  assert.equal(page.alertReads.length, 1, 'not again within seconds');
  await page.answer(rangeAnswer());
  page.clock.now += 60000;
  page.poll();
  assert.equal(page.alertReads.length, 2, 'a page left open shows new labs and messages');
  await page.answer(rangeAnswer());
  page.sync().refresh();
  page.controller.refresh();
  assert.equal(page.alertReads.length, 4, 'a refresh was asked for');
});

test('the background refresh keeps the clinic\'s interval, never more often than every ten seconds', async () => {
  for (const [seconds, delays] of [[0, []], [1, [10000]], [9, [10000]], [10, [10000]], [60, [60000]]]) {
    assert.deepEqual(startCalendar({config: {refreshSeconds: seconds}}).pollDelays(), delays, seconds + ' seconds');
  }
});

test('a partly loaded schedule names what is missing and offers to read it again', async () => {
  const page = startCalendar();
  await page.answer(rangeAnswer({warnings: ['ticklers']}));
  assert.deepEqual(noticesShown(page), ['warning.ticklers']);
  all(page.byId('sw-notices'), (node) => node.className === 'sw-notice-action')[0].fire('click');
  assert.equal(page.unanswered().length, 1);
  await page.answer(rangeAnswer());
  assert.deepEqual(noticesShown(page), []);
});

test('prevention warnings hidden for lack of the right say so until closed, with nothing to try again', async () => {
  const page = startCalendar({config: {labels: {'warning.preventionsHidden': 'FAKE not shown to you'}}});
  const hidden = () => rangeAnswer({warnings: ['preventionsHidden', 'ticklers']});
  const close = () => all(page.byId('sw-notices'), (node) => node.className === 'sw-notice-close')
    .forEach((button) => button.fire('click'));
  await page.answer(hidden());
  assert.deepEqual(noticesShown(page), ['warning.preventionsHidden', 'warning.ticklers']);
  assert.match(page.byId('sw-notices').textContent, /FAKE not shown to you/);
  assert.equal(all(page.byId('sw-notices'), (node) => node.className === 'sw-notice-action').length, 1,
    'reading again brings back the ticklers, and no right');
  close();
  page.controller.refresh();
  await page.answer(hidden());
  assert.deepEqual(noticesShown(page), ['warning.ticklers'], 'the right is not news again with every read');
});

test('each read brings the clinic messages', async () => {
  const messages = {messages: [{dismissKey: 'FAKE-key', text: 'FAKE message'}], failed: false};
  const page = startCalendar();
  await page.answer(rangeAnswer({clinicMessages: messages}));
  assert.deepEqual(page.shownMessages, [messages]);
});

test('a group chosen in another tab becomes this page\'s choice, and one it does not list opens the page again', async () => {
  const groups = ['_grp_FAKE', '_grp_Other'];
  const page = startCalendar({groups});
  const here = page.sandbox.location.href;
  await page.answer(rangeAnswer({selection: {group: '_grp_Other', site: 'none'}}));
  assert.equal(page.byId('mygroup_no').value, '_grp_Other', 'the columns are that group\'s');
  assert.equal(page.sandbox.location.href, here);

  const added = startCalendar({groups});
  await added.answer(rangeAnswer({selection: {group: '_grp_New', site: 'none'}}));
  assert.match(added.sandbox.location.href, /\/schedule\/workspace\?year=2026/);
  assert.notEqual(added.sandbox.location.href, here);
});

test('a choice made here and not yet answered is not undone by an older read', async () => {
  const page = startCalendar({groups: ['_grp_FAKE', '_grp_Other']});
  page.byId('mygroup_no').value = '_grp_Other';
  page.controller.setGroup('_grp_Other');
  await page.answer(rangeAnswer({selection: {group: '_grp_FAKE', site: 'none'}}));
  assert.equal(page.byId('mygroup_no').value, '_grp_Other');
});

test('a site chosen in another tab opens the page again', async () => {
  const page = startCalendar({groups: ['.default'], config: {multisites: true, site: 'none'}});
  const here = page.sandbox.location.href;
  await page.answer(rangeAnswer({selection: {group: '.default', site: 'FAKE North'}}));
  assert.notEqual(page.sandbox.location.href, here, 'its groups, providers and messages are the site\'s');
});

test('the week view offers its providers, and another one\'s week is drawn only once it is read', async () => {
  const weekProviders = [{id: '999998', name: 'FAKE-DOCTOR'}, {id: '101', name: 'FAKE-TWO'}];
  const page = startCalendar({config: {mode: 'week', weekProvider: '999998'}});
  await page.answer(rangeAnswer({mode: 'week', appointments: [appointment()], selection: {group: '.default', site: 'none', weekProviders}}));
  assert.deepEqual(page.shownWeek, [{providers: weekProviders, selected: '999998'}]);
  page.controller.setWeekProvider('101');
  assert.equal(page.byId('sw-week-provider').textContent, 'FAKE-TWO');
  assert.deepEqual(page.calendar.events(), [], 'the first provider\'s visits are not shown under the other\'s name');
  assert.equal(page.unanswered().length, 1);
  assert.equal(new URL(page.unanswered()[0].url, 'https://clinic.invalid').searchParams.get('provider_no'), '101');
  page.controller.setWeekProvider('101');
  assert.equal(page.unanswered().length, 1, 'the one shown is not asked for again');
});

test('a move refused after another provider\'s week was chosen is not put back into that week', async () => {
  const page = startCalendar({config: {mode: 'week', weekProvider: '999998'}});
  await page.answer(rangeAnswer({mode: 'week', appointments: [appointment()]}));
  const reverted = drop(page, appointment());
  page.controller.setWeekProvider('101');
  assert.equal(page.unanswered().length, 0, 'the other week waits for the move');
  page.posts[0].reject({kind: 'invalid', status: 422, error: 'templateSameDay'});
  await page.settle();
  assert.deepEqual(reverted, []);
  assert.equal(page.unanswered().length, 1, 'the other week is read');
  assert.equal(new URL(page.unanswered()[0].url, 'https://clinic.invalid').searchParams.get('provider_no'), '101');
});

test('the printed heading names the day, the week with its provider, or the month', async () => {
  const page = await shown({config: {weekProvider: '999998'}});
  page.byId('sw-date-label').textContent = 'Mon, 2026-12-21';
  page.controller.refresh();
  await page.answer(rangeAnswer());
  const heading = () => page.byId('sw-print-title').textContent;
  assert.equal(heading(), 'Mon, 2026-12-21');
  page.controller.changeMode('week');
  await page.answer(rangeAnswer({mode: 'week'}));
  assert.equal(heading(), 'FAKE-DOCTOR \u2014 FAKE timeGridWeek');
  page.controller.changeMode('month');
  await page.answer(rangeAnswer({mode: 'month'}));
  assert.equal(heading(), 'FAKE dayGridMonth');
});

test('columns keep the width a visit\'s links need, and the month sheet none', async () => {
  const page = await shown({config: {weekProvider: '999998'}});
  const width = () => page.calendar.options.dayMinWidth;
  assert.equal(width(), 300);
  page.controller.changeMode('week');
  assert.equal(width(), 255);
  page.controller.changeMode('month');
  assert.equal(width(), undefined, 'it draws no visits');
});

/** Two providers side by side: one with 10-minute slots, one with 15, on a 10-minute axis. */
async function tenAndFifteen(appointments = []) {
  const page = startCalendar();
  const column = (id, order, slotMinutes) => ({id, title: 'FAKE-' + id, order, self: order === 0,
    days: [{date: '2026-12-21', count: 0, scheduled: true, slotMinutes}]});
  const template = (resourceId) => ({resourceId, start: '2026-12-21T09:00:00', end: '2026-12-21T10:00:00', code: '1'});
  await page.answer(rangeAnswer({slotMinutes: 10, resources: [column('999998', 0, 10), column('101', 1, 15)],
    templates: [template('999998'), template('101')], appointments}));
  return page;
}

test('providers with 10 and 15 minute slots side by side each book on their own', async () => {
  const page = await tenAndFifteen();
  assert.equal(page.calendar.options.slotDuration, '00:10:00');
  assert.equal(page.calendar.options.snapDuration, '00:05:00', 'fine enough for the slots of both');
  const at = (hour, minute) => new Date(Date.UTC(2026, 11, 21, hour, minute));
  const booked = () => {
    const query = new URL(page.popups.at(-1).url, 'https://clinic.invalid').searchParams;
    return ['provider_no', 'start_time', 'end_time', 'duration'].map((name) => query.get(name)).join(' ');
  };
  page.calendar.options.dateClick({date: at(9, 20), resource: {id: '101'}});
  assert.equal(booked(), '101 09:15 09:29 ', 'the 15-minute slot the click is in, which is no line of the shared axis');
  page.calendar.options.dateClick({date: at(9, 25), resource: {id: '999998'}});
  assert.equal(booked(), '999998 09:20 09:29 ');
  page.calendar.options.select({start: at(9, 20), end: at(9, 35), resource: {id: '101'}});
  assert.equal(booked(), '101 09:15 09:44 30', 'every slot the selection touches, whole');

  const strips = page.calendar.events().filter((event) => event.extendedProps.kind === 'template')
    .map((event) => page.calendar.options.backgroundEventContent({event: {extendedProps: event.extendedProps}}).domNodes[0]);
  assert.deepEqual(strips.map((strip) => strip.childNodes.length), [6, 4], 'a letter for each slot of its own');
  const times = page.calendar.events().filter((event) => event.extendedProps.kind === 'slots');
  assert.deepEqual(times.map((event) => [event.resourceId, event.extendedProps.sw.slotMinutes]), [['999998', 10], ['101', 15]]);
});

test('a visit dropped or resized beside slots of another length goes to the nearest slot of its column', async () => {
  const dto = appointment({resourceId: '101', end: '2026-12-21T09:15:00'});
  const page = await tenAndFifteen([dto]);
  const sent = () => [page.posts.at(-1).fields.start.slice(11), page.posts.at(-1).fields.end.slice(11)];
  drop(page, dto, '2026-12-21T09:50:00');
  assert.deepEqual(sent(), ['09:45', '10:00']);
  assert.deepEqual([page.dropped.start.getTime(), page.dropped.end.getTime()],
    [new Date('2026-12-21T09:45:00Z').getTime(), new Date('2026-12-21T10:00:00Z').getTime()],
    'and is drawn there at once: the read after the move may fail');

  const still = await tenAndFifteen([dto]);
  assert.deepEqual(drop(still, dto, '2026-12-21T09:05:00'), ['a-1'], 'the slot it was in: put back');
  assert.equal(still.posts.length, 0);

  const longer = await tenAndFifteen([dto]);
  let drawn = null;
  longer.calendar.options.eventResize({event: {start: new Date('2026-12-21T09:00:00Z'), end: new Date('2026-12-21T09:35:00Z'),
    extendedProps: {kind: 'appointment', sw: dto}, setDates(from, to) { drawn = to; }}, endDelta: {}, newResource: null, revert() {}});
  assert.equal(drawn.getTime(), new Date('2026-12-21T09:30:00Z').getTime());
  assert.deepEqual([longer.posts[0].fields.start.slice(11), longer.posts[0].fields.end.slice(11)], ['09:00', '09:30']);
});

test('providers with one slot length share the axis, with no times of their own', async () => {
  const page = await shown();
  assert.equal(page.calendar.options.snapDuration, '00:15:00');
  assert.deepEqual(page.calendar.events().filter((event) => event.extendedProps.kind === 'slots'), []);
  assert.equal(page.byId('sw-calendar').getAttribute('data-sw-own-slots'), 'false');
});

test('a template code without a colour takes the legacy sheet\'s, and its strip is drawn for the slots on the screen', async () => {
  const page = startCalendar();
  const template = {resourceId: '999998', start: '2026-12-21T07:00:00', end: '2026-12-21T09:00:00', code: 'm', description: 'Meeting'};
  await page.answer(rangeAnswer({slotMinutes: 30, templates: [template]}));
  const drawn = page.calendar.events()[0];
  assert.equal(drawn.color, '#486ebd');
  const strip = page.calendar.options.backgroundEventContent({event: {extendedProps: drawn.extendedProps}}).domNodes[0];
  assert.deepEqual(strip.childNodes.map((cell) => cell.title), ['Meeting, 08:00am - 08:29am', 'Meeting, 08:30am - 08:59am'],
    'the hour before the first slot is not on the screen');
});

test('a move answered with a server error reads the range again, so the appointment is drawn where the server has it', async () => {
  const page = await shown();
  drop(page, appointment());
  page.posts[0].reject({kind: 'failed', status: 500});
  await page.settle();
  assert.equal(page.unanswered().length, 1, 'a server error may come after the move was stored');
  assert.deepEqual(noticesShown(page), ['moveUnknown'], 'so the page does not say that it was not');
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
  page.calendar.options.dateClick({date: new Date(Date.UTC(2026, 11, 22, 9, 0)), resource: {id: '999998'}});
  page.calendar.options.select(selection('2026-12-22T09:00:00', '2026-12-22T09:30:00'));
  assert.equal(page.popups.length, 0, 'the previous day\'s templates are never used for this one');
  assert.ok(noticesShown(page).includes('rangeLoading'));

  const read = page.unanswered()[0];
  read.done = true;
  read.reject({kind: 'failed', status: 500});
  await page.settle();
  page.calendar.options.dateClick({date: new Date(Date.UTC(2026, 11, 22, 9, 0)), resource: {id: '999998'}});
  assert.equal(page.popups.length, 0, 'nor after the read failed');

  page.controller.refresh();
  await page.answer(rangeAnswer({start: '2026-12-22', end: '2026-12-23',
    templates: [template('2026-12-22T09:00', '2026-12-22T09:15', '', {duration: 30})]}));
  page.calendar.options.dateClick({date: new Date(Date.UTC(2026, 11, 22, 9, 0)), resource: {id: '999998'}});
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
    event: {start: new Date(Date.UTC(2026, 11, 21, 10, 0)), end: new Date(Date.UTC(2026, 11, 21, 10, 15)), extendedProps: {kind: 'appointment', sw: dto}},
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
  month.calendar.options.navLinkWeekClick(new Date(Date.UTC(2026, 11, 6)));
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

test('another site, or saved preferences, open the page again only once a move has been answered and its refusal read', async () => {
  const reload = (page) => all(page.byId('sw-notices'), (node) => node.textContent === 'Reload page');
  const ways = {
    async site(page) {
      page.controller.setSite('FAKE North');
      await page.settle();
      page.posts.at(-1).resolve({group: '.default', site: 'FAKE North', persisted: true});
      await page.settle();
    },
    async preferences(page) { page.sync().reloadPage(); }
  };
  for (const way of Object.keys(ways)) {
    const refused = await shown();
    const address = refused.sandbox.location.href;
    drop(refused, appointment());
    await ways[way](refused);
    assert.equal(refused.sandbox.location.href, address, way + ': the move is not answered yet');
    refused.posts[0].reject({kind: 'invalid', status: 422, error: 'templateSameDay'});
    await refused.settle();
    assert.deepEqual(noticesShown(refused), ['sameDay']);
    assert.equal(refused.sandbox.location.href, address, way + ': the refusal is read first');
    assert.equal(reload(refused).length, 1, 'with the way on beside it');
    reload(refused)[0].fire('click');
    assert.notEqual(refused.sandbox.location.href, address);

    const asked = await shown({confirm: [false]});
    drop(asked, appointment());
    await ways[way](asked);
    asked.posts[0].reject({kind: 'confirm', status: 409, confirm: ['overlap']});
    await asked.settle();
    assert.equal(asked.questions.length, 1, way + ': the question is asked');
    assert.notEqual(asked.sandbox.location.href, address, 'and answered, the page opens');

    const stored = await shown();
    drop(stored, appointment());
    await ways[way](stored);
    stored.posts[0].resolve({appointmentNo: 1, editVersion: '1766300099000'});
    await stored.settle();
    assert.notEqual(stored.sandbox.location.href, address);
  }
});

test('a refusal that came before another site was accepted is read first too, and closing it opens the page', async () => {
  const page = await shown();
  const address = page.sandbox.location.href;
  drop(page, appointment());
  page.controller.setSite('FAKE North');
  await page.settle();
  page.posts[0].reject({kind: 'invalid', status: 422, error: 'templateSameWeek'});
  await page.settle();
  page.posts[1].resolve({group: '.default', site: 'FAKE North', persisted: true});
  await page.settle();
  assert.equal(page.sandbox.location.href, address);
  // What is read meanwhile is of the new site, and does not open the page either.
  page.controller.refresh();
  await page.answer(rangeAnswer({selection: {group: '', site: 'FAKE North'}}));
  assert.equal(page.sandbox.location.href, address);
  all(page.byId('sw-notices'), (node) => node.className === 'sw-notice-close')[0].fire('click');
  assert.notEqual(page.sandbox.location.href, address);

  // Another group keeps the page: the refusal needs no way on, and holds nothing up.
  const group = await shown();
  drop(group, appointment());
  group.controller.setGroup('_grp_FAKE');
  await group.settle();
  group.posts[0].reject({kind: 'invalid', status: 422, error: 'templateSameWeek'});
  await group.settle();
  group.posts[1].resolve({persisted: true});
  await group.settle();
  assert.equal(all(group.byId('sw-notices'), (node) => node.textContent === 'Reload page').length, 0);
  assert.equal(group.sandbox.location.href, address);
  group.sync().reloadPage();
  assert.notEqual(group.sandbox.location.href, address);
});

test('preferences saved during a drag do not take the page away before the drop is stored', async () => {
  const page = await shown();
  const address = page.sandbox.location.href;
  page.calendar.options.eventDragStart();
  page.sync().reloadPage();
  // FullCalendar reports the drop right after the end of the drag.
  page.calendar.options.eventDragStop();
  assert.equal(page.sandbox.location.href, address);
  drop(page, appointment());
  await page.settle();
  assert.equal(page.sandbox.location.href, address, 'the drop is a move now, and is waited for');
  page.posts[0].resolve({appointmentNo: 1, editVersion: '1766300099000'});
  await page.settle();
  assert.notEqual(page.sandbox.location.href, address);

  const letGo = await shown();
  letGo.calendar.options.eventDragStart();
  letGo.sync().reloadPage();
  letGo.calendar.options.eventDragStop();
  await letGo.settle();
  assert.notEqual(letGo.sandbox.location.href, address, 'let go where it was');
});

test('the way on is on each refusal once, and never opens the page a session has ended for', async () => {
  const reload = (page, kind) => all(page.byId('sw-notices').childNodes.find((node) =>
    node.getAttribute('data-sw-notice') === kind), (node) => node.textContent === 'Reload page');
  const two = await shown();
  const address = two.sandbox.location.href;
  drop(two, appointment());
  drop(two, appointment({id: 'a-2', appointmentNo: 2}));
  two.sync().reloadPage();
  two.posts[0].reject({kind: 'invalid', status: 422, error: 'templateSameDay'});
  two.posts[1].reject({kind: 'invalid', status: 422, error: 'siteMismatch'});
  await two.settle();
  assert.deepEqual(noticesShown(two), ['sameDay', 'siteMismatch']);
  reload(two, 'sameDay')[0].fire('click');
  assert.notEqual(two.sandbox.location.href, address, 'the button of the first works as the last one\'s');

  const form = await shown();
  drop(form, appointment());
  form.sync().reloadPage();
  form.posts[0].reject({kind: 'csrf', status: 403});
  await form.settle();
  assert.equal(form.sandbox.location.href, address);
  assert.equal(reload(form, 'csrfFailed').length, 1, 'it has a reload button of its own');
  reload(form, 'csrfFailed')[0].fire('click');
  assert.notEqual(form.sandbox.location.href, address);
  assert.equal(form.reloads.length, 0, 'to the page that was to be opened, not this one again');

  const ended = await shown();
  drop(ended, appointment());
  ended.sync().reloadPage();
  ended.posts[0].reject({kind: 'session', status: 401});
  await ended.settle();
  assert.deepEqual(noticesShown(ended), ['sessionExpired']);
  assert.equal(ended.sandbox.location.href, '/carlos/logoutPage', 'to the sign-out page, not to the one that was to be opened');
});

test('a status change not answered yet holds the page open as a move does', async () => {
  const page = await shown();
  const address = page.sandbox.location.href;
  statusButton(page, appointment()).fire('click');
  page.sync().reloadPage();
  assert.equal(page.sandbox.location.href, address);
  page.posts[0].reject({kind: 'invalid', status: 422});
  await page.settle();
  assert.deepEqual(noticesShown(page), ['invalidTransition']);
  assert.equal(page.sandbox.location.href, address);
  all(page.byId('sw-notices'), (node) => node.className === 'sw-notice-close')[0].fire('click');
  assert.notEqual(page.sandbox.location.href, address);

  const stored = await shown();
  statusButton(stored, appointment()).fire('click');
  stored.sync().reloadPage();
  stored.posts[0].resolve({status: 'H'});
  await stored.settle();
  assert.notEqual(stored.sandbox.location.href, address);
  assert.equal(stored.unanswered().length, 0, 'the old page reads nothing more');
});

test('a group chosen in the month forgets the week\'s provider of the old view', async () => {
  const page = startCalendar({config: {mode: 'month', weekProvider: '999997'}});
  await page.answer(rangeAnswer({mode: 'month', resources: []}));
  page.controller.setGroup('_grp_FAKE');
  await page.settle();
  page.posts[0].resolve({persisted: true});
  await page.settle();
  await page.answer(rangeAnswer({mode: 'month', resources: []}));
  page.calendar.options.navLinkWeekClick(new Date(Date.UTC(2026, 11, 6)));
  assert.equal(page.controller.state().weekProvider, '999998', 'the caller\'s own week, which is always offered');
  await page.answer(rangeAnswer({mode: 'week', resources: [{id: '999998', title: 'FAKE-SELF', order: 0, self: true, days: []}]}));
  assert.equal(page.byId('sw-week-provider').textContent, 'FAKE-SELF', 'the toolbar names the week\'s provider');
});

test('the way back from a lost choice asks for no site and no other provider\'s week', async () => {
  const page = await shown({config: {mode: 'week', weekProvider: '999997'}});
  page.sandbox.location.href = 'https://clinic.invalid/carlos/schedule/workspace?mode=week&provider_no=999997&site=FAKE+North';
  page.controller.setSite('FAKE South');
  await page.settle();
  page.posts[0].reject({kind: 'network', status: 0});
  await page.settle();
  assert.deepEqual(noticesShown(page), ['contextUnknown']);
  page.byId('sw-notices').childNodes[0].childNodes.find((node) => node.className === 'sw-notice-action').fire('click');
  const opened = new URL(page.sandbox.location.href, 'https://clinic.invalid');
  assert.equal(opened.pathname, '/carlos/schedule/workspace');
  assert.equal(opened.searchParams.get('site'), null, 'the page\'s own address would put the old site back');
  assert.equal(opened.searchParams.get('provider_no'), null, 'and ask for a week the new site may refuse');
  assert.equal(opened.searchParams.get('mode'), 'day');
  assert.equal(opened.searchParams.get('day'), '21', 'the date stays');
});

test('a group choice refused with a 503 or a 429 leaves the selectors in use', async () => {
  for (const status of [503, 429]) {
    const page = startCalendar({groups: ['_grp_FAKE', '_grp_Other']});
    await page.answer(rangeAnswer({selection: {group: '_grp_FAKE', site: 'none'}}));
    const group = page.byId('mygroup_no');
    group.value = '_grp_Other';
    page.controller.setGroup('_grp_Other');
    await page.settle();
    page.posts[0].reject({kind: 'failed', status});
    await page.settle();
    assert.deepEqual(noticesShown(page), ['contextFailed']);
    assert.notEqual(group.disabled, true, 'the choice can be made again without loading the page');
  }
});

test('after a lost choice the schedule is read again and the selectors name the view it was read for', async () => {
  const page = startCalendar({groups: ['_grp_FAKE', '_grp_Other']});
  await page.answer(rangeAnswer({selection: {group: '_grp_FAKE', site: 'none'}}));
  const group = page.byId('mygroup_no');
  group.value = '_grp_Other';
  page.controller.setGroup('_grp_Other');
  await page.settle();
  page.posts[0].reject({kind: 'network', status: 0});
  await page.settle();
  assert.equal(page.unanswered().length, 1, 'the columns on screen may be either group\'s');
  await page.answer(rangeAnswer({selection: {group: '_grp_FAKE', site: 'none'}}));
  assert.equal(group.value, '_grp_FAKE', 'the columns are the old group\'s');
  assert.equal(group.disabled, true, 'the lost choice may still arrive');

  const sites = startCalendar({groups: ['.default'], config: {multisites: true, site: 'none'}});
  await sites.answer(rangeAnswer({selection: {group: '.default', site: 'none'}}));
  sites.byId('site').value = 'FAKE North';
  sites.controller.setSite('FAKE North');
  await sites.settle();
  sites.posts[0].reject({kind: 'network', status: 0});
  await sites.settle();
  await sites.answer(rangeAnswer({selection: {group: '.default', site: 'none'}}));
  assert.equal(sites.byId('site').value, 'none');
});

test('a week or a provider the server no longer offers gives way to the day, and a refused day stays', async () => {
  for (const config of [{mode: 'week', weekProvider: '999997'}, {zoomProvider: '999997', zoomProviderName: 'FAKE-GONE'}]) {
    const page = await shown({config});
    page.controller.refresh();
    await page.refuse({kind: 'forbidden', status: 403});
    assert.equal(page.controller.state().mode, 'day');
    assert.equal(page.controller.state().weekProvider, null);
    assert.equal(page.controller.state().zoomProvider, null);
    assert.deepEqual(noticesShown(page), ['forbidden']);
    assert.equal(page.unanswered().length, 1, 'the day is read');
    const asked = new URL(page.unanswered()[0].url, 'https://clinic.invalid').searchParams;
    assert.deepEqual(['mode', 'view', 'curProvider', 'provider_no'].map((name) => asked.get(name)), ['day', '0', null, null]);
    await page.refuse({kind: 'forbidden', status: 403});
    assert.equal(page.unanswered().length, 0, 'it is not asked for again without end');
  }
});

test('nothing of a refused week or provider stays on the screen when the day cannot be read either', async () => {
  for (const config of [{mode: 'week', weekProvider: '999997'}, {zoomProvider: '999997', zoomProviderName: 'FAKE-GONE'}]) {
    const page = await shown({config});
    assert.notEqual(page.calendar.events().length, 0);
    page.controller.refresh();
    await page.refuse({kind: 'forbidden', status: 403});
    assert.deepEqual(page.calendar.events(), [], 'the visits go when they are refused, not when the next read arrives');
    await page.refuse({kind: 'network', status: 0});
    assert.deepEqual(page.calendar.events(), []);
    assert.deepEqual(noticesShown(page).sort(), ['forbidden', 'networkError']);
  }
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

test('refresh1 leaves a zoomed provider and opens the schedule the saved preference names', async () => {
  for (const [config, view] of [[{zoomProvider: '999998'}, {displaymode: 'day', mode: null}],
    [{mode: 'timeline'}, {displaymode: 'day', mode: 'timeline'}], [{mode: 'month'}, {displaymode: 'month', mode: null}]]) {
    const page = await shown({config});
    page.sync().reloadPage();
    const opened = new URL(page.sandbox.location.href, 'https://clinic.invalid');
    assert.equal(opened.pathname, '/carlos/provider/providercontrol', 'the legacy schedule when the workspace was turned off');
    assert.equal(opened.searchParams.get('scheduleView'), null);
    assert.deepEqual(['view', 'curProvider', 'day'].map((name) => opened.searchParams.get(name)), ['0', null, '21']);
    assert.equal(opened.searchParams.get('displaymode'), view.displaymode);
    assert.equal(opened.searchParams.get('mode'), view.mode);
  }
});

test('zooming keeps the provider\'s name for the legacy schedule\'s link', async () => {
  const page = await shown({config: {zoomProvider: '101', zoomProviderName: 'FAKE TWO'}});
  assert.equal(page.controller.state().zoomName, 'FAKE TWO', 'known before the first read');
  const zoomed = await shown();
  const header = zoomed.calendar.options.resourceDayHeaderContent({date: new Date(Date.UTC(2026, 11, 21)),
    resource: {extendedProps: {sw: rangeAnswer().resources[0]}}}).domNodes;
  const name = all({childNodes: header}, (node) => node.classList.contains('sw-resource-name'))[0];
  name.fire('click');
  assert.equal(zoomed.controller.state().zoomName, 'FAKE-DOCTOR');
  name.fire('click');
  assert.equal(zoomed.controller.state().zoomName, '');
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

test('an unbilling whose window the browser blocks is said, not sent, and offered again', async () => {
  const page = await shown({config: {labels: {retry: 'FAKE try again'}}});
  const button = () => all(page.byId('sw-notices'), (node) => node.textContent === 'FAKE try again')[0];
  const open = page.sandbox.open;
  page.sandbox.open = () => null;
  unbill(page);
  await page.settle();
  assert.deepEqual(page.submitted, [], 'a form sent to a name that opens no window is lost without a word');
  assert.deepEqual(noticesShown(page), ['unbillBlocked']);
  button().fire('click');
  assert.deepEqual(noticesShown(page), ['unbillBlocked'], 'blocked again: still offered');
  page.sandbox.open = open;
  button().fire('click');
  await page.settle();
  assert.deepEqual(page.submitted.map((form) => form.target), ['unbilled']);
  assert.deepEqual(noticesShown(page), []);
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

test('a visit with no status colour gets an edge, so it is not taken for free time', async () => {
  const page = await shown();
  const classes = extra => page.calendar.options.eventClass(
    {event: {extendedProps: {kind: 'appointment', sw: Object.assign(appointment(), extra)}}}).split(' ');

  assert.ok(classes({status: '', background: '#FFFFFF'}).includes('sw-event-white'));
  assert.ok(classes({background: '#fff'}).includes('sw-event-white'), 'a status the clinic made white as well');
  for (const background of ['#FDFEC7', null, '#FFFFF0']) {
    assert.ok(!classes({background}).includes('sw-event-white'), String(background));
  }
});

test('a week without weekends starts on Monday, and the month sheet on Sunday whatever the week does', async () => {
  const month = startCalendar({config: {mode: 'month', weekends: false}});
  await month.answer(rangeAnswer({mode: 'month'}));
  assert.equal(month.calendar.view.activeStart.getUTCDay(), 0, 'opened as a month');
  month.calendar.options.navLinkWeekClick(new Date(Date.UTC(2026, 11, 6)));
  assert.equal(month.calendar.view.activeStart.getUTCDay(), 1, 'the week opened from it');
  month.controller.changeMode('month');
  assert.equal(month.calendar.view.activeStart.getUTCDay(), 0, 'the month opened from the week');

  const week = startCalendar({config: {mode: 'week', weekProvider: '999998'}});
  assert.equal(week.calendar.view.activeStart.getUTCDay(), 0, 'a week with weekends');
});

test('the focus stays on the same control of the same visit when the schedule is drawn again', async () => {
  const link = {kind: 'encounter', label: 'E', url: '/carlos/encounter/x'};
  const two = () => rangeAnswer({appointments: [appointment({id: 'a-9'}), appointment({links: [link]})]});
  const page = startCalendar();
  await page.answer(two());
  const control = (name) => all(page.visit('aa-1'), (node) => node.className.split(' ').includes(name))[0];
  for (const name of ['sw-link', 'sw-status']) {
    const before = control(name);
    before.focus();
    page.controller.refresh();
    await page.answer(two());
    assert.notEqual(control(name), before, 'the visit was drawn again');
    assert.equal(page.doc.activeElement, control(name), name);
  }
  page.visit('aa-1').focus();
  page.controller.refresh();
  await page.answer(two());
  assert.equal(page.doc.activeElement, page.visit('aa-1'), 'the visit itself');

  control('sw-status').focus();
  page.controller.refresh();
  await page.answer(rangeAnswer({appointments: [appointment({nextStatus: null})]}));
  assert.equal(page.doc.activeElement, page.visit('aa-1'), 'its visit, when the control has gone');

  page.controller.refresh();
  await page.answer(rangeAnswer({appointments: [appointment({id: 'a-9'})]}));
  assert.equal(page.doc.activeElement, page.doc.body, 'nothing else takes the focus of a visit that has gone');
});

/**
 * A heading's cell in the page, as FullCalendar keeps one: draw(nodes) puts new content in it in place
 * of the old, and gives back the content's button.
 */
function headingCell(page, buttonClass) {
  const cell = page.byId('sw-calendar').appendChild(element('th'));
  return {
    cell,
    draw({domNodes}) {
      cell.childNodes.slice().forEach((node) => cell.removeChild(node));
      domNodes.forEach((node) => cell.appendChild(node));
      return all(cell, (node) => node.className === buttonClass)[0];
    }
  };
}

test('a provider heading drawn again keeps the focus on the same button', async () => {
  const page = await shown();
  const {draw} = headingCell(page, 'sw-resource-name');
  const heading = () => draw(page.calendar.options.resourceDayHeaderContent(
    {resource: {extendedProps: {sw: rangeAnswer().resources[0]}}, date: new Date(Date.UTC(2026, 11, 21))}));
  const first = heading();
  first.focus();
  assert.equal(page.doc.activeElement, first);
  let again = null;
  // FullCalendar asks for the heading again within the batch, when the provider's count has changed.
  page.calendar.setOption = function (name, value) {
    this.options[name] = value;
    if (name === 'resources') again = heading();
  };
  page.controller.refresh();
  const answer = rangeAnswer({appointments: [appointment()]});
  answer.resources[0].days[0].count = 2;
  await page.answer(answer);
  assert.notEqual(again, first, 'the heading was drawn again');
  assert.equal(page.doc.activeElement, again);
});

test('a refresh leaves the focus alone when it is not on a visit', async () => {
  const page = await shown();
  const search = page.doc.body.appendChild(element('input'));
  search.focus();
  page.controller.refresh();
  await page.answer(rangeAnswer({appointments: [appointment()]}));
  assert.equal(page.doc.activeElement, search);
});

test('a visit whose line does not fit offers the rest, and shows it only when asked', async () => {
  const page = await shown();
  const visit = page.visit('aa-1');
  const cell = all(visit, (node) => node.className === 'sw-appt')[0];
  const shows = (name) => cell.className.split(' ').includes(name);
  Object.assign(cell, {scrollWidth: 300, clientWidth: 120});
  page.sized(cell);
  assert.ok(shows('sw-appt-cut'));
  visit.fire('mouseenter');
  assert.ok(!shows('sw-appt-open'), 'pointing at it covers no other visit');
  all(visit, (node) => node.className.split(' ').includes('sw-appt-more'))[0].fire('click');
  assert.ok(shows('sw-appt-open'));
  visit.fire('mouseleave');
  assert.ok(!shows('sw-appt-open'), 'closed once the pointer has left it');

  Object.assign(cell, {scrollWidth: 120, clientWidth: 120});
  page.sized(cell);
  assert.ok(!shows('sw-appt-cut'), 'a wider column has room for it');
});

test('a visit whose content a drag drew again still offers the rest of its line', async () => {
  const page = await shown();
  const visit = page.visit('aa-1');
  const old = all(visit, (node) => node.className === 'sw-appt')[0];
  page.calendar.redrawContent('aa-1');
  assert.equal(page.visit('aa-1'), visit, 'the visit itself is not mounted again');
  const cell = all(visit, (node) => node.className === 'sw-appt')[0];
  assert.notEqual(cell, old);
  const shows = (name) => cell.className.split(' ').includes(name);
  Object.assign(cell, {scrollWidth: 300, clientWidth: 120});
  page.sized(cell);
  assert.ok(shows('sw-appt-cut'), 'the new line is measured too');
  let stopped = false;
  all(visit, (node) => node.className.split(' ').includes('sw-appt-more'))[0]
    .fire('click', {stopPropagation: () => { stopped = true; }});
  assert.ok(shows('sw-appt-open'));
  assert.ok(stopped, 'the click does not go on to the visit, which would open its edit form');
  visit.fire('mouseleave');
  assert.ok(!shows('sw-appt-open'));
  page.keyboard(true);
  all(visit, (node) => node.className === 'sw-status')[0].focus();
  assert.ok(shows('sw-appt-open'), 'and the keyboard opens the line now shown');
  visit.fire('focusout', {relatedTarget: null});
  assert.ok(!shows('sw-appt-open'));
});

test('a refresh that shows a visit again measures its new line only', async () => {
  const page = await shown();
  const line = () => all(page.visit('aa-1'), (node) => node.className.split(' ').includes('sw-appt'))[0];
  const first = line();
  page.controller.refresh();
  await page.answer(rangeAnswer({appointments: [appointment()]}));
  assert.notEqual(line(), first);
  assert.deepEqual(page.watchedSizes(), [line()]);
});

test('the link of a day and of a week is announced in the language of the page', async () => {
  const french = await shown({config: {labels: {goTo: 'FAKE vers $0'}}});
  assert.equal(french.calendar.options.navLinkHint, 'FAKE vers $0');
  assert.equal((await shown()).calendar.options.navLinkHint, 'Go to $0');
});

test('the copy of a visit that follows the pointer is not measured', async () => {
  const page = await shown();
  const copy = page.calendar.options.eventContent({event: page.calendar.drawn[0].event, isMirror: true}).domNodes[0];
  Object.assign(copy, {scrollWidth: 300, clientWidth: 120});
  page.sized(copy);
  assert.ok(!copy.className.split(' ').includes('sw-appt-cut'));
});

test('the keyboard opens the line of the visit it is on, and a mouse click does not', async () => {
  const page = await shown();
  const visit = page.visit('aa-1');
  const cell = all(visit, (node) => node.className === 'sw-appt')[0];
  const button = all(visit, (node) => node.className === 'sw-status')[0];
  const open = () => cell.className.split(' ').includes('sw-appt-open');
  page.keyboard(false);
  button.focus();
  assert.equal(open(), false);
  page.doc.body.appendChild(element('input')).focus();
  page.keyboard(true);
  button.focus();
  assert.equal(open(), true);
  visit.fire('focusout', {relatedTarget: button});
  assert.equal(open(), true, 'the next control of the same visit');
  visit.fire('focusout', {relatedTarget: null});
  assert.equal(open(), false);
});

test('a drag passes under the notices until it is let go', async () => {
  const page = await shown();
  const under = () => page.byId('sw-notices').getAttribute('data-sw-under');
  assert.equal(under(), null);
  page.press();
  assert.equal(under(), 'true');
  page.pageEvent('pointerup');
  assert.equal(under(), null);
  page.press();
  page.pageEvent('pointercancel');
  assert.equal(under(), null);
});

test('nothing is replaced from the moment the button goes down on the calendar', async () => {
  const page = await shown();
  page.controller.refresh();
  const adds = page.calendar.sourceAdds;
  page.press();
  await page.answer(rangeAnswer({appointments: [appointment({start: '2026-12-21T11:00:00'})]}));
  assert.equal(page.calendar.sourceAdds, adds, 'FullCalendar has its undo copy by now, and says nothing of a drag yet');
  page.controller.refresh();
  assert.equal(page.unanswered().length, 0);
  page.pageEvent('pointerup');
  assert.equal(page.unanswered().length, 0, 'the drop, if there is one, comes first');
  page.soon();
  assert.equal(page.unanswered().length, 1);
});

test('a button let go where the page did not see it holds nothing up', async () => {
  const page = await shown();
  page.press();
  page.controller.refresh();
  page.pageEvent('pointermove', {pointerType: 'mouse', buttons: 1});
  page.soon();
  assert.equal(page.unanswered().length, 0, 'still down');
  page.pageEvent('pointermove', {pointerType: 'mouse', buttons: 0});
  page.soon();
  assert.equal(page.unanswered().length, 1);

  page.byId('sw-calendar').fire('pointerdown', {isPrimary: true, button: 2});
  await page.answer(rangeAnswer());
  page.controller.refresh();
  assert.equal(page.unanswered().length, 1, 'the right button drags nothing');
});

test('a move\'s question names the visit and its new time, and waits for the drag under way', async () => {
  const page = await shown({confirm: [true]});
  const dto = appointment({tooltip: [{kind: 'name', text: 'FAKE-PATIENT, Whole Name - 40 years'}]});
  drop(page, dto, '2026-12-21T10:15:00');
  page.press();
  page.posts[0].reject({kind: 'confirm', status: 428, confirm: ['overlap']});
  await page.settle();
  assert.deepEqual(page.questions, [], 'a question would take the release of the button for itself');
  page.calendar.options.eventDragStart();
  page.letGo();
  assert.deepEqual(page.questions, [], 'nor before FullCalendar has ended the drag');
  page.calendar.options.eventDragStop(letGoAt(page, 0, 5));
  assert.deepEqual(page.questions, [], 'nor while it is ending it');
  page.soon();
  assert.equal(page.questions.length, 1);
  assert.match(page.questions[0], /^FAKE-PATIENT, Whole Name - 40 years \u2014 FAKE-DOCTOR, 2026-12-21 10:15\u201310:30\n\n/);
  assert.equal(page.posts.length, 2);
  assert.equal(page.posts[1].fields.acknowledged, 'overlap');
});

test('a move to a day at another site is asked about in words, and sent again once confirmed', async () => {
  const page = await shown({config: {labels: {otherSite: 'FAKE other site?'}}, confirm: [true]});
  drop(page, appointment(), '2026-12-21T10:15:00');
  page.posts[0].reject({kind: 'confirm', status: 428, confirm: ['otherSite']});
  await page.settle();
  page.soon();
  assert.match(page.questions[0], /\n\nFAKE other site\?$/);
  assert.equal(page.posts[1].fields.acknowledged, 'otherSite');
});

test('a move is asked about by name before it is sent, too', async () => {
  const page = await shown({config: {confirmRiskyDrag: true, labels: {confirmMoveBilled: 'FAKE billed?'}}, confirm: [false]});
  assert.deepEqual(drop(page, appointment({billed: true}), '2026-12-21T10:15:00'), ['a-1']);
  assert.deepEqual(page.questions, ['FAKE-PATIENT \u2014 FAKE-DOCTOR, 2026-12-21 10:15\u201310:30\n\nFAKE billed?']);
  assert.equal(page.posts.length, 0);
});

/** What FullCalendar tells of the end of a drag: the visit, and where the pointer let it go. */
function letGoAt(page, clientX, clientY, touch = false) {
  const point = {clientX, clientY};
  return {event: page.calendar.drawn[0].event, jsEvent: touch ? {changedTouches: [point]} : point};
}

test('a drag that ends in no move says so, unless the visit was let go where it is', async () => {
  for (const touch of [false, true]) {
    const page = await shown();
    const {options} = page.calendar;
    options.eventDragStart();
    options.eventDragStop(letGoAt(page, 0, 5, touch));
    page.soon();
    assert.deepEqual(noticesShown(page), [], 'held, or put back');

    options.eventDragStart();
    options.eventDragStop(letGoAt(page, 300, 5, touch));
    page.soon();
    assert.deepEqual(noticesShown(page), ['notMoved']);
    options.eventDragStart();
    assert.deepEqual(noticesShown(page), [], 'the next drag starts afresh');
    options.eventDragStop(letGoAt(page, 300, 50, touch));
    drop(page, appointment());
    page.soon();
    assert.deepEqual(noticesShown(page), [], 'a move has a message of its own');
  }
});

test('a visit that takes no change yet says why it was put back', async () => {
  const page = await shown();
  const dto = page.calendar.drawn[0].event.extendedProps.sw;
  statusButton(page, dto).fire('click');
  page.calendar.options.eventDragStart();
  assert.equal(page.calendar.options.eventAllow({}, page.calendar.drawn[0].event), false);
  page.calendar.options.eventDragStop(letGoAt(page, 300, 50));
  page.soon();
  assert.deepEqual(noticesShown(page), ['rangeLoading']);
});

test('a late answer changes neither the date nor the view, and says nothing, under a drag', async () => {
  let search = null;
  const shortcuts = {install(options) { shortcuts.actions = options.actions; }};
  const page = await shown({shortcuts, groups: ['999998', '_grp_FAKE'],
    quickSearch: {install: (options) => { search = options; }, openPending() {}}});
  const state = page.controller.state;
  page.press();
  search.gotoDate('2026-12-28');
  search.tell('FAKE no slot is free');
  assert.equal(state().date, '2026-12-21', 'the visit in hand would be stored on the other day');
  assert.deepEqual(page.alerts, []);
  page.letGo();
  assert.equal(state().date, '2026-12-28');
  assert.deepEqual(page.alerts, ['FAKE no slot is free']);
  await page.answer(rangeAnswer({start: '2026-12-28', end: '2026-12-29'}));

  page.press();
  shortcuts.actions.month();
  page.sandbox.review('0');
  assert.equal(state().mode, 'day');
  page.letGo();
  assert.equal(state().mode, 'day', 'both in the order they were asked for: the month, then the day sheet');
  assert.match(page.unanswered().at(-1).url, /mode=day/);
  await page.answer(rangeAnswer({start: '2026-12-28', end: '2026-12-29'}));

  page.press();
  shortcuts.actions.today();
  assert.equal(state().date, '2026-12-28');
  page.letGo();
  assert.equal(state().date, '2026-12-21');
});

test('a booking form the browser blocks is offered again under a button, until one has opened', async () => {
  let search = null;
  let pending = null;
  const page = await shown({config: {labels: {openBooking: 'FAKE open the form'}}, quickSearch: {
    install: (options) => { search = options; }, openPending: (config, openBooking) => { pending = openBooking; }}});
  const button = () => all(page.byId('sw-notices'), (node) => node.textContent === 'FAKE open the form')[0];
  search.openBooking('/carlos/FAKE-first');
  assert.deepEqual(page.popups, [{kind: 'own', url: '/carlos/FAKE-first'}]);
  assert.equal(button(), undefined);

  page.blockPopups(true);
  pending('/carlos/FAKE-second');
  assert.equal(page.popups.length, 1);
  assert.match(page.byId('sw-notices').textContent, /bookingBlocked/);
  button().fire('click');
  assert.ok(button(), 'blocked again: still offered');
  page.blockPopups(false);
  button().fire('click');
  assert.equal(page.popups.at(-1).url, '/carlos/FAKE-second');
  assert.equal(button(), undefined);

  page.blockPopups(true);
  search.openBooking('/carlos/FAKE-third');
  page.blockPopups(false);
  search.openBooking('/carlos/FAKE-fourth');
  assert.equal(button(), undefined, 'the form of the patient before would replace this one');
});

test('a slot whose question took long to answer is offered again under a button when its form is blocked', async () => {
  for (const [rule, kind] of [['Yes', 'own'], ['', 'appointment']]) {
    const page = await shownWithTemplates([template('2026-12-21T09:00', '2026-12-21T10:00', rule)],
      {confirm: [true], config: {labels: {openBooking: 'FAKE open the form'}}});
    const button = () => all(page.byId('sw-notices'), (node) => node.textContent === 'FAKE open the form')[0];
    page.blockPopups(true);
    page.calendar.options.select(selection('2026-12-21T09:00:00', '2026-12-21T09:30:00'));
    assert.deepEqual(page.popups, []);
    assert.match(page.byId('sw-notices').textContent, /bookingBlocked/);
    page.blockPopups(false);
    button().fire('click');
    assert.equal(page.popups.length, 1);
    assert.equal(page.popups[0].kind, kind, 'in the window it would have had');
    assert.match(page.popups[0].url, /start_time=09%3A00/);
    assert.equal(button(), undefined);
    assert.equal(page.questions.length, rule ? 1 : 0, 'and it is not asked again');
  }
});

test('another group or site takes the week away once the drag under way is over', async () => {
  for (const choose of ['setGroup', 'setSite']) {
    const page = await shown({config: {mode: 'week', weekProvider: '999998'}, groups: ['999998', '_grp_FAKE']});
    page.controller[choose]('_grp_FAKE');
    await page.settle();
    page.press();
    page.posts[0].resolve({persisted: true});
    await page.settle();
    assert.equal(page.controller.state().mode, 'week', choose);
    const address = page.sandbox.location.href;
    page.letGo();
    await page.settle();
    assert.equal(page.controller.state().mode, 'day', choose);
    assert.equal(page.sandbox.location.href !== address, choose === 'setSite', 'another site opens the page again');
  }
});

test('a status click waits for the move of the same visit, as the move does for the click', async () => {
  const page = await shown();
  const dto = appointment();
  const button = statusButton(page, dto);
  drop(page, dto);
  button.fire('click');
  assert.equal(page.posts.length, 1, 'sent now, it would name the old provider and time and be refused as stale');
  page.posts[0].reject({kind: 'network', status: 0});
  await page.settle();
  button.fire('click');
  assert.equal(page.posts.length, 1, 'nor while it is not known where the visit is');
  await page.answer(rangeAnswer({appointments: [dto]}));
  button.fire('click');
  assert.equal(page.posts.length, 2);
});

test('a session that has ended takes the patients off the screen, whoever finds out: the timer, a click or a change', async () => {
  const finds = {
    'the refresh timer': async (page) => {
      page.poll();
      await page.refuse({kind: 'session', status: 200});
    },
    'the Refresh button': async (page) => {
      page.controller.refresh();
      await page.refuse({kind: 'session', status: 401});
    },
    'a status click': async (page) => {
      statusButton(page, appointment()).fire('click');
      page.posts[0].reject({kind: 'session', status: 401});
      await page.settle();
    },
    'the quick search': async (page) => { page.quickSearch.sessionEnded(); }
  };
  for (const [who, find] of Object.entries(finds)) {
    const quickSearch = {install(options) { quickSearch.options = options; }, openPending() {}};
    const page = await shown({config: {refreshSeconds: 180}, quickSearch});
    page.quickSearch = quickSearch.options;
    await find(page);
    // That page signs out the chart windows too, as the legacy schedule's refresh does.
    assert.equal(page.sandbox.location.href, '/carlos/logoutPage', who);
    assert.deepEqual(noticesShown(page), ['sessionExpired'], 'said until the sign-out page is there');
    page.sandbox.location.href = 'about:blank';
    page.controller.step(1);
    assert.equal(page.sandbox.location.href, '/carlos/logoutPage', 'an unread day must not pass for a free one');
    assert.equal(page.unanswered().length, 0);
  }
});

test('a refused day takes its patients off the screen and still says why', async () => {
  const page = await shown();
  page.controller.refresh();
  await page.refuse({kind: 'forbidden', status: 403});
  assert.deepEqual(page.calendar.events(), []);
  assert.deepEqual(noticesShown(page), ['forbidden']);
  assert.equal(page.unanswered().length, 0);
});

test('the keyboard shows a visit\'s details as the mouse does, and a mouse click on its controls does not', async () => {
  const dto = appointment({tooltip: [{kind: 'name', text: 'FAKE-PATIENT, Whole Name'}, {kind: 'time', text: '09:00 - 09:15'}]});
  const page = startCalendar();
  await page.answer(rangeAnswer({appointments: [dto]}));
  const visit = page.visit('aa-1');
  const button = all(visit, (node) => node.className === 'sw-status')[0];
  const tooltip = page.byId('sw-tooltip');
  tooltip.hidden = true;
  page.keyboard(false);
  button.focus();
  assert.equal(tooltip.hidden, true);
  page.doc.body.appendChild(element('input')).focus();
  page.keyboard(true);
  button.focus();
  assert.equal(tooltip.hidden, false);
  assert.match(tooltip.textContent, /FAKE-PATIENT, Whole Name.*09:00 - 09:15/);
  assert.equal(visit.getAttribute('aria-describedby'), 'sw-tooltip');
  visit.fire('focusout', {relatedTarget: null});
  assert.equal(tooltip.hidden, true);
  assert.equal(visit.getAttribute('aria-describedby'), null);
});

test('the group\'s session-only note does not move the schedule under a drag', async () => {
  const page = await shown({groups: ['999998', '_grp_FAKE']});
  page.byId('sw-session-only').hidden = true;
  page.controller.setGroup('_grp_FAKE');
  await page.settle();
  page.calendar.options.eventDragStart();
  page.posts[0].resolve({persisted: false});
  await page.settle();
  assert.equal(page.byId('sw-session-only').hidden, true, 'it is above the schedule: showing it moves every row');
  page.calendar.options.eventDragStop();
  assert.equal(page.byId('sw-session-only').hidden, false);
});

test('an appointment whose move may have been stored is held until the schedule is read', async () => {
  for (const lost of [{kind: 'network', status: 0}, {kind: 'failed', status: 500}]) {
    const page = await shown();
    const dto = appointment();
    const allowed = () => page.calendar.options.eventAllow({}, {extendedProps: {kind: 'appointment', sw: dto}});
    drop(page, dto);
    page.posts[0].reject(lost);
    await page.settle();
    assert.equal(allowed(), false, 'the place it was put back to may no longer be its own');
    await page.refuse({kind: 'network', status: 0});
    assert.equal(allowed(), false, 'and the read that would tell has failed');
    page.controller.refresh();
    await page.answer(rangeAnswer({appointments: [dto]}));
    assert.equal(allowed(), true);
  }
});

test('a week refused during a drag or a move leaves the screen once that is over, though nothing more can be read', async () => {
  const config = {mode: 'week', weekProvider: '999997'};
  const forbidden = {kind: 'forbidden', status: 403};
  const dragged = await shown({config});
  dragged.controller.refresh();
  dragged.calendar.options.eventDragStart();
  await dragged.refuse(forbidden);
  assert.notEqual(dragged.calendar.events().length, 0, 'not from under the drag');
  dragged.calendar.options.eventDragStop();
  await dragged.settle();
  assert.deepEqual(dragged.calendar.events(), []);
  await dragged.refuse({kind: 'network', status: 0});
  assert.deepEqual(dragged.calendar.events(), []);

  const moved = await shown({config});
  moved.controller.refresh();
  moved.calendar.options.eventDragStart();
  await moved.refuse(forbidden);
  moved.calendar.options.eventDragStop();
  drop(moved, appointment());
  await moved.settle();
  assert.notEqual(moved.calendar.events().length, 0, 'the drop that ended the drag is still to be answered');
  moved.posts[0].reject(forbidden);
  await moved.settle();
  assert.deepEqual(moved.calendar.events(), []);
});

test('a week that can be read again after a refusal during a drag is drawn', async () => {
  const page = await shown({config: {mode: 'week', weekProvider: '999997'}});
  page.controller.refresh();
  page.calendar.options.eventDragStart();
  await page.refuse({kind: 'forbidden', status: 403});
  page.calendar.options.eventDragStop();
  await page.settle();
  await page.answer(rangeAnswer({appointments: [appointment()]}));
  assert.notEqual(page.calendar.events().length, 0);
  assert.equal(page.controller.state().mode, 'week');
});

test('a visit the login may not change cannot be dragged, to another provider either', async () => {
  const movable = async (dto, config = {}) => {
    const page = startCalendar({config});
    await page.answer(rangeAnswer({appointments: [appointment(dto)]}));
    const drawn = page.calendar.events().find((event) => event.extendedProps.kind === 'appointment');
    return [drawn.editable, drawn.resourceEditable];
  };
  assert.deepEqual(await movable({}), [true, true]);
  // FullCalendar asks for the two separately: false for the first alone still lets a visit change provider.
  assert.deepEqual(await movable({editable: false}), [false, false]);
  assert.deepEqual(await movable({restricted: true, name: ''}), [false, false]);
  assert.deepEqual(await movable({}, {canEdit: false}), [false, false]);
});

/** A day of providers, each with a slot length of its own, on the axis of the shortest. */
async function slotted(lengths, hours, appointments = []) {
  const page = startCalendar();
  const resources = lengths.map((slotMinutes, order) => ({id: order ? '101' : '999998', title: 'FAKE-' + order, order,
    days: [{date: '2026-12-21', count: 0, scheduled: true, slotMinutes}]}));
  await page.answer(rangeAnswer(Object.assign({slotMinutes: Math.min(...lengths), resources, appointments}, hours)));
  return page;
}

test('the hours shown are whole slots of the time axis, so visits are drawn at their times and all of the last slot can be booked', async () => {
  const axis = async (lengths, hours) => {
    const {options} = (await slotted(lengths, hours)).calendar;
    return [options.slotDuration, options.slotHeaderInterval, options.snapDuration, options.slotMaxTime];
  };
  const midnight = {slotMaxTime: '24:00:00'};
  assert.deepEqual(await axis([45, 60]), ['00:45:00', '00:45:00', '00:15:00', '19:15:00'], '18:30 to 19:15, not half a slot');
  assert.deepEqual(await axis([45, 45]), ['00:45:00', '00:45:00', '00:45:00', '19:15:00'], 'one length too');
  assert.deepEqual(await axis([15, 60]), ['00:15:00', '00:15:00', '00:15:00', '19:00:00'], 'already whole');
  assert.deepEqual(await axis([40, 40], midnight), ['00:40:00', '00:40:00', '00:40:00', '24:00:00'], 'whole up to midnight');
  // The day has no more minutes to give: a shorter step that divides the hours, never one past midnight.
  assert.deepEqual(await axis([45, 60], midnight), ['00:30:00', '00:30:00', '00:15:00', '24:00:00']);
  assert.deepEqual(await axis([45, 45], midnight), ['00:30:00', '00:30:00', '00:15:00', '24:00:00']);
  assert.deepEqual(await axis([7, 14], midnight), ['00:06:00', '00:06:00', '00:01:00', '24:00:00']);
  assert.deepEqual(await axis([110, 110], {slotMaxTime: '23:00:00'}), ['01:00:00', '01:00:00', '00:10:00', '23:00:00']);
  assert.deepEqual(await axis([360, 360]), ['04:00:00', '04:00:00', '02:00:00', '20:00:00'], 'the longest step there is');
});

test('a day of one slot length that midnight cuts short keeps that length, and its last slot ends with the day', async () => {
  const page = await slotted([45], {slotMaxTime: '24:00:00'});
  const at = (hour, minute) => new Date(Date.UTC(2026, 11, 21, hour, minute));
  const own = page.calendar.events().filter((event) => event.extendedProps.kind === 'slots');
  assert.deepEqual(own.map((event) => event.extendedProps.sw.slotMinutes), [45], 'its own lines, not those of the shorter step');
  const booked = () => {
    const query = new URL(page.popups.at(-1).url, 'https://clinic.invalid').searchParams;
    return ['day', 'start_time', 'end_time', 'duration'].map((name) => query.get(name)).join(' ');
  };
  page.calendar.options.dateClick({date: at(8, 30), resource: {id: '999998'}});
  assert.equal(booked(), '21 08:00 08:44 ', 'a click in the first slot, below the second line of the axis');
  for (const minute of [45, 50, 55]) {
    page.calendar.options.dateClick({date: at(23, minute), resource: {id: '999998'}});
    assert.equal(booked(), '21 23:45 23:59 15', 'the form refuses a booking that ends on the next day');
  }
  page.calendar.options.select({start: at(23, 0), end: new Date(Date.UTC(2026, 11, 22)), resource: {id: '999998'}});
  assert.equal(booked(), '21 23:00 23:59 60', 'a drag to the end of the day');

  const cell = timeCell(page, 8.5);
  assert.equal(cell.title, '08:30am - 08:59am');
  assert.equal(cell.getAttribute('aria-label'), 'Book 08:00am - 08:44am', 'the slot the time books, not the step of the axis');
  assert.equal(timeCell(page, 23.75).getAttribute('aria-label'), 'Book 11:45pm - 11:59pm');
});

test('a visit let go or drawn out near midnight stays on its day', async () => {
  const dto = appointment({resourceId: '101', start: '2026-12-21T22:00:00', end: '2026-12-21T22:15:00'});
  const sent = (page) => [page.posts.at(-1).fields.start, page.posts.at(-1).fields.end].map((time) => time.slice(8));
  const dropped = await slotted([15, 60], {slotMaxTime: '24:00:00'}, [dto]);
  drop(dropped, dto, '2026-12-21T23:45:00');
  assert.deepEqual(sent(dropped), ['21T23:00', '21T23:15'], 'the nearest slot of that day, not midnight of the next');

  const drawnOut = async (lengths, visit, end) => {
    const page = await slotted(lengths, {slotMaxTime: '24:00:00'}, [visit]);
    page.calendar.options.eventResize({event: {start: new Date(visit.start + 'Z'), end: new Date(end + 'Z'),
      extendedProps: {kind: 'appointment', sw: visit}, setDates() {}}, endDelta: {}, newResource: null, revert() {}});
    return sent(page);
  };
  const late = appointment({resourceId: '101', start: '2026-12-21T23:00:00', end: '2026-12-21T23:15:00'});
  assert.deepEqual(await drawnOut([45, 45], late, '2026-12-22T00:00:00'), ['21T23:00', '22T00:00'], 'to the end of the last slot');
  assert.deepEqual(await drawnOut([45, 45], late, '2026-12-21T23:50:00'), ['21T23:00', '21T23:45']);
  const last = appointment({resourceId: '101', start: '2026-12-21T23:45:00', end: '2026-12-21T23:50:00'});
  assert.deepEqual(await drawnOut([45, 45], last, '2026-12-21T23:50:00'), ['21T23:45', '22T00:00'], 'one slot is what is left of the day');
});

/** What the paper has: the note above the schedule, and the rows with something in them. */
function onPaper(page) {
  page.windowEvent('beforeprint');
  const sheet = page.byId('sw-print-day');
  const printed = {note: page.byId('sw-print-note').textContent, table: !sheet.hidden,
    rows: all(sheet, (node) => node.tagName === 'TR').slice(1).map((row) => row.childNodes.map((cell) => cell.textContent))
      .filter((cells) => cells.slice(1).some(Boolean)).map((cells) => cells[0])};
  page.windowEvent('afterprint');
  assert.equal(sheet.hidden, true);
  assert.equal(all(sheet, () => true).length, 0, 'no patient stays in the page once it is printed');
  return printed;
}

test('the day, the timeline and the week print as a table with every visit, and the month as its sheet', async () => {
  const answer = (mode) => rangeAnswer({mode, slotMinTime: '08:00:00', slotMaxTime: '19:00:00', appointments: [appointment({id: '1'}),
    appointment({id: '2', start: '2026-12-21T16:00:00', end: '2026-12-21T16:15:00'})]});
  const page = startCalendar({config: {weekProvider: '999998'}});
  await page.answer(answer('day'));
  const first = appointment().start.slice(11, 16);
  assert.deepEqual(onPaper(page), {note: '', table: true, rows: [first, '16:00']});
  for (const mode of ['timeline', 'week']) {
    page.controller.changeMode(mode);
    await page.answer(answer(mode));
    assert.deepEqual(onPaper(page), {note: '', table: true, rows: [first, '16:00']}, mode);
  }
  page.controller.changeMode('month');
  await page.answer(rangeAnswer({mode: 'month'}));
  assert.deepEqual(onPaper(page), {note: '', table: false, rows: []});
});

test('a hidden cancelled visit stays off the paper, and a restricted one names nobody', async () => {
  const page = startCalendar();
  await page.answer(rangeAnswer({appointments: [
    appointment({id: '1', cancelled: true}),
    appointment({id: '2', start: '2026-12-21T10:00:00', end: '2026-12-21T10:30:00', restricted: true, name: ''})]}));
  assert.deepEqual(onPaper(page).rows, ['09:00', '10:00', '10:15']);
  page.windowEvent('beforeprint');
  assert.match(page.byId('sw-print-day').textContent, /Occupied \(Restricted\)/);
  page.windowEvent('afterprint');
  page.controller.setHideCancelled(true);
  assert.deepEqual(onPaper(page).rows, ['10:00', '10:15']);
});

test('a visit of the night before is on paper up to its end, and only while it goes on into the hours', async () => {
  const night = appointment({id: '1', start: '2026-12-20T22:00:00', end: '2026-12-21T09:30:00', name: 'FAKE night'});
  const answer = rangeAnswer({slotMinTime: '08:00:00', slotMaxTime: '19:00:00', appointments: [night]});
  const page = startCalendar();
  await page.answer(answer);
  assert.deepEqual(onPaper(page).rows, ['08:00', '08:15', '08:30', '08:45', '09:00', '09:15']);
  page.windowEvent('beforeprint');
  assert.match(page.byId('sw-print-day').textContent, /00:00\u201309:30/);
  page.windowEvent('afterprint');
  page.controller.refresh();
  await page.answer(rangeAnswer({slotMinTime: '08:00:00', slotMaxTime: '19:00:00',
    appointments: [appointment({id: '1', start: '2026-12-20T22:00:00', end: '2026-12-21T08:00:00'})]}));
  assert.deepEqual(onPaper(page).rows, [], 'over before the first hour of this day');
  page.controller.refresh();
  await page.answer(rangeAnswer({slotMinTime: '08:00:00', slotMaxTime: '24:00:00',
    appointments: [appointment({id: '1', start: '2026-12-21T23:30:00', end: '2026-12-22T01:00:00'})]}));
  assert.deepEqual(onPaper(page).rows, ['23:30', '23:45'], 'its own day has it to midnight');
});

test('a day that has not been read, or could not be, says so on paper and prints no other day', async () => {
  const page = await shown({config: {labels: {loadFailed: 'The schedule could not be loaded.'}}});
  page.byId('sw-loading').textContent = 'FAKE loading';
  page.controller.step(1);
  assert.deepEqual(onPaper(page), {note: 'FAKE loading', table: false, rows: []});
  await page.refuse({kind: 'failed', status: 500});
  assert.deepEqual(onPaper(page), {note: 'The schedule could not be loaded.', table: false, rows: []});
  const close = all(page.byId('sw-notices'), (node) => node.className === 'sw-notice-close')[0];
  close.fire('click');
  assert.deepEqual(onPaper(page), {note: 'The schedule could not be loaded.', table: false, rows: []},
    'nor once the message has been closed');
});

test('paper says what the schedule on the screen lacks, and nothing of a move that went well', async () => {
  const page = await shown();
  drop(page, appointment());
  page.posts[0].resolve({version: 'FAKE-2'});
  await page.settle();
  assert.equal(onPaper(page).note, '');
  const lacking = startCalendar();
  await lacking.answer(rangeAnswer({appointments: [appointment()], warnings: ['other']}));
  assert.deepEqual(onPaper(lacking), {note: 'Some schedule details could not be loaded.', table: true, rows: ['09:00']});
});

test('paper says so when a move or a status change has not been answered yet', async () => {
  const waiting = {note: 'FAKE unconfirmed', table: true, rows: ['09:00']};
  const page = await shown({config: {labels: {changeWaiting: 'FAKE unconfirmed'}}});
  const dto = page.calendar.drawn[0].event.extendedProps.sw;
  drop(page, dto);
  assert.deepEqual(onPaper(page), waiting, 'the visit is on paper at the time it had');
  page.posts[0].resolve({appointmentNo: 1, editVersion: 'FAKE-2'});
  await page.settle();
  assert.deepEqual(onPaper(page), {note: '', table: true, rows: ['10:00']});
  await page.answer(rangeAnswer({appointments: [appointment()]}));
  statusButton(page, appointment()).fire('click');
  assert.deepEqual(onPaper(page), waiting);
  page.posts[1].reject({kind: 'http', status: 403});
  await page.settle();
  assert.equal(onPaper(page).note.includes('FAKE unconfirmed'), false, 'refused: nothing is open any more');
});

test('paper says so when a visit has its new status and still its old colour', async () => {
  const page = await shown({config: {labels: {changeUnread: 'FAKE unread'}}});
  assert.equal(onPaper(page).note, '');
  statusButton(page, appointment()).fire('click');
  page.posts[0].resolve({status: 'H'});
  await page.settle();
  assert.equal(page.unanswered().length, 1, 'the schedule is being read again');
  assert.deepEqual(onPaper(page), {note: 'FAKE unread', table: true, rows: ['09:00']});
  await page.answer(rangeAnswer({appointments: [appointment({status: 'H'})]}));
  assert.equal(onPaper(page).note, '');
});

test('paper goes on saying so after an unanswered move until the schedule has been read again', async () => {
  const page = await shown({config: {labels: {changeWaiting: 'FAKE unconfirmed', moveUnknown: 'FAKE unknown'}}});
  const closeAll = () => all(page.byId('sw-notices'), (node) => node.className === 'sw-notice-close')
    .forEach((close) => close.fire('click'));
  drop(page, page.calendar.drawn[0].event.extendedProps.sw);
  page.posts[0].reject({kind: 'network', status: 0});
  await page.settle();
  await page.refuse({kind: 'network', status: 0});
  closeAll();
  assert.match(onPaper(page).note, /FAKE unconfirmed/, 'the read after the move failed, and the messages are closed');
  await page.answer(rangeAnswer({appointments: [appointment()]}));
  assert.equal(onPaper(page).note.includes('FAKE unconfirmed'), false, 'what is on the screen is what the server has');
});

test('an accepted move updates the tooltip and spoken time even when the range reload fails', async () => {
  const dto = appointment({
    tooltip: [
      {kind: 'name', text: 'FAKE-PATIENT, Whole Name'},
      {kind: 'time', text: '9:00-9:14'}
    ]
  });
  const page = startCalendar();
  await page.answer(rangeAnswer({appointments: [dto]}));
  const visit = page.visit('aa-1');
  page.calendar.options.eventDrop({
    event: {start: new Date(Date.UTC(2026, 11, 21, 10, 0)), end: new Date(Date.UTC(2026, 11, 21, 10, 15)), extendedProps: {kind: 'appointment', sw: dto}},
    newResource: {id: '999998'}, revert() { throw new Error('not reverted'); }
  });
  page.calendar.options.eventMouseEnter({event: {extendedProps: {kind: 'appointment', sw: dto}}, el: visit});
  page.posts[0].resolve({appointmentNo: 1, editVersion: '1766300099000'});
  await page.settle();
  assert.equal(page.byId('sw-tooltip').hidden, true, 'opened before the answer, it says the old time');
  await page.refuse({kind: 'network', status: 0});

  assert.equal(dto.tooltip.find((line) => line.kind === 'time').text, '10:00-10:14');
  assert.match(visit.querySelectorAll('[data-sw-spoken]')[0].textContent, /^10:00-10:14 FAKE-PATIENT, Whole Name/);
  page.calendar.options.eventMouseEnter({event: {extendedProps: {kind: 'appointment', sw: dto}}, el: visit});
  assert.match(page.byId('sw-tooltip').textContent, /10:00-10:14/);
  assert.doesNotMatch(page.byId('sw-tooltip').textContent, /9:00-9:14/);
});

test('cancelled visits hidden during a move leave the screen even when the read after it fails', async () => {
  const cancelled = appointment({id: 'a-2', appointmentNo: 2, cancelled: true});
  const dto = appointment();
  const page = startCalendar();
  await page.answer(rangeAnswer({appointments: [dto, cancelled]}));
  const shownIds = () => page.calendar.drawn.map((entry) => entry.event.id).filter((id) => id.charAt(0) === 'a');
  assert.deepEqual(shownIds(), ['aa-1', 'aa-2']);
  page.calendar.options.eventDrop({
    event: {start: new Date(Date.UTC(2026, 11, 21, 10, 0)), end: new Date(Date.UTC(2026, 11, 21, 10, 15)), extendedProps: {kind: 'appointment', sw: dto}},
    newResource: {id: '999998'}, revert() { throw new Error('not reverted'); }
  });
  page.controller.setHideCancelled(true);
  assert.deepEqual(shownIds(), ['aa-1', 'aa-2'], 'nothing is replaced during the move');
  page.posts[0].resolve({appointmentNo: 1, editVersion: '1766300099000'});
  await page.settle();
  await page.refuse({kind: 'network', status: 0});
  assert.deepEqual(shownIds(), ['aa-1']);
  assert.equal(page.calendar.drawn.find((entry) => entry.event.id === 'aa-1').event.start, '2026-12-21T10:00:00',
    'and the moved visit stays where it was moved to');
});

test('a visit moved to a provider whose reasons are hidden stops showing its own at once', async () => {
  const stored = {reason_999998: 'true', reason_101: 'false'};
  const storage = {getItem: (key) => (key in stored ? stored[key] : null), setItem: (key, value) => { stored[key] = value; }};
  const dto = appointment({
    badges: [{kind: 'alert', text: 'A', title: 'FAKE alert'}],
    links: [{kind: 'encounter', label: 'E', url: '/carlos/encounter?reason=FAKE+reason'},
      {kind: 'eformLibrary', label: 'F', url: '/carlos/eforms?reason=FAKE+reason'}],
    tooltip: [{kind: 'name', text: 'FAKE-PATIENT'}, {kind: 'reason', text: 'FAKE reason'}]
  });
  const page = startCalendar({storage});
  await page.answer(rangeAnswer({appointments: [dto]}));
  const visit = page.visit('aa-1');
  const readable = () => all(visit, () => true).filter((part) => !part.hidden)
    .map((part) => [part.childNodes.length === 1 ? part.textContent : '', part.title || '', part.href || ''].join(' ')).join(' ');
  assert.match(readable(), /FAKE reason/);
  page.calendar.options.eventDrop({
    event: {start: new Date(Date.UTC(2026, 11, 21, 9, 0)), end: new Date(Date.UTC(2026, 11, 21, 9, 15)), extendedProps: {kind: 'appointment', sw: dto}},
    newResource: {id: '101'}, revert() { throw new Error('not reverted'); }
  });
  page.posts[0].resolve({appointmentNo: 1, editVersion: '1766300099000'});
  await page.settle();
  assert.equal(page.unanswered().length, 1, 'the range is not read again yet');
  assert.doesNotMatch(readable(), /FAKE reason|FAKE\+reason|FAKE alert/);
  page.calendar.options.eventMouseEnter({event: {extendedProps: {kind: 'appointment', sw: dto}}, el: visit});
  assert.doesNotMatch(page.byId('sw-tooltip').textContent, /FAKE reason/);
});

/** A visit at nine whose links say so, moved by `change`, once the move is answered by `outcome`. */
async function movedVisit(change, outcome) {
  const link = (kind, label) => ({kind, label, url: '/carlos/' + kind + '?startTime=09:00:00', window: 'FAKE-' + kind});
  const dto = appointment({
    links: [link('encounter', 'E'), link('billing', 'B'), link('master', 'M'), link('form', 'F'), link('rx', 'Rx')]
  });
  const page = startCalendar();
  await page.answer(rangeAnswer({appointments: [dto]}));
  const move = (to) => page.calendar.options.eventDrop({
    event: {start: new Date(Date.UTC(2026, 11, 21, to.hour, 0)), end: new Date(Date.UTC(2026, 11, 21, to.hour, 15)),
      extendedProps: {kind: 'appointment', sw: dto}},
    newResource: {id: to.provider || dto.resourceId}, revert() {}
  });
  move(change);
  /** The kinds of links that open something, from the visit as it is drawn now. */
  const kinds = dto.links.map((entry) => entry.kind);
  const opening = async () => {
    const opened = [];
    for (const kind of kinds) {
      const before = page.popups.length;
      all(page.visit('aa-1'), (node) => node.classList.contains('sw-link-' + kind)).forEach((node) => node.fire('click'));
      await page.settle();
      if (page.popups.length > before) opened.push(kind);
    }
    return opened;
  };
  const unanswered = await opening();
  if (outcome) page.posts[0].reject(outcome);
  else page.posts[0].resolve({appointmentNo: 1, editVersion: '1766300099000'});
  await page.settle();
  return {page, move, unanswered, opening};
}

test('a moved visit keeps every link that says neither its old time nor its old provider', async () => {
  const sameProvider = await movedVisit({hour: 10});
  assert.deepEqual(sameProvider.unanswered, ['master', 'form', 'rx'], 'the server may put it at its new time any moment');
  assert.deepEqual(await sameProvider.opening(), ['master', 'form', 'rx']);
  const otherProvider = await movedVisit({hour: 10, provider: '999997'});
  assert.deepEqual(otherProvider.unanswered, ['rx']);
  assert.deepEqual(await otherProvider.opening(), ['rx'], 'the master record and the forms name the provider too');

  // Moved on within the new column before any range was read, it still names the first provider there.
  await otherProvider.page.refuse({kind: 'network', status: 0});
  otherProvider.move({hour: 11, provider: '999997'});
  otherProvider.page.posts[1].resolve({appointmentNo: 1, editVersion: '1766300100000'});
  await otherProvider.page.settle();
  assert.deepEqual(await otherProvider.opening(), ['rx']);
});

test('a click on a link that waits for the schedule says so, and asks for the schedule if nothing has', async () => {
  const {page, opening} = await movedVisit({hour: 10});
  await page.refuse({kind: 'network', status: 0});
  assert.equal(page.unanswered().length, 0);
  assert.deepEqual(await opening(), ['master', 'form', 'rx']);
  assert.match(page.byId('sw-notices').textContent, /rangeLoading/);
  assert.equal(page.unanswered().length, 1);
});

test('the links wait after a move whose answer was lost, and not after a refused one', async () => {
  const lost = await movedVisit({hour: 10}, {kind: 'network', status: 0});
  assert.deepEqual(await lost.opening(), ['master', 'form', 'rx'], 'it may have been moved');
  const refused = await movedVisit({hour: 10}, {kind: 'invalid', status: 422, error: 'siteMismatch'});
  assert.deepEqual(await refused.opening(), ['encounter', 'billing', 'master', 'form', 'rx']);
});

test('after a lost answer the time and provider links wait for the move to be seen, not only for a read', async () => {
  const link = (kind) => ({kind, label: kind, url: '/carlos/' + kind + '?startTime=09:00:00', window: 'FAKE-' + kind});
  const read = (extra) => rangeAnswer({appointments: [appointment(Object.assign({links: ['encounter', 'billing', 'rx'].map(link)}, extra))]});
  const drawn = (page) => ['encounter', 'billing', 'rx'].filter((kind) =>
    all(page.visit('aa-1'), (node) => node.classList.contains('sw-link-' + kind)).length > 0);

  const early = (await movedVisit({hour: 10}, {kind: 'network', status: 0})).page;
  await early.answer(read());
  assert.deepEqual(drawn(early), ['rx'], 'the server may still be about to store it');
  early.controller.refresh();
  await early.answer(read());
  assert.deepEqual(drawn(early), ['rx']);
  assert.deepEqual(noticesShown(early), ['moveUnknown']);
  early.controller.refresh();
  await early.answer(read({editVersion: '1766300099000', start: '2026-12-21T10:00:00', end: '2026-12-21T10:15:00'}));
  assert.deepEqual(drawn(early), ['encounter', 'billing', 'rx'], 'a new version: the move is what was read');

  const never = (await movedVisit({hour: 10}, {kind: 'failed', status: 504})).page;
  await never.answer(read());
  all(never.byId('sw-notices'), (node) => node.className === 'sw-notice-close')[0].fire('click');
  assert.equal(never.unanswered().length, 1, 'closed once the visit was looked at: read once more');
  await never.answer(read());
  assert.deepEqual(drawn(never), ['encounter', 'billing', 'rx']);

  // The link of a visit drawn before the read says why it opens nothing.
  const waiting = await movedVisit({hour: 10}, {kind: 'network', status: 0});
  waiting.page.byId('sw-notices').childNodes.slice().forEach((node) => waiting.page.byId('sw-notices').removeChild(node));
  assert.deepEqual(await waiting.opening(), ['master', 'form', 'rx']);
  assert.deepEqual(noticesShown(waiting.page), ['moveUnknown']);
});

test('an accepted move disables encounter and billing links until reload while edit keeps working', async () => {
  const oldEncounter = '/carlos/encounter/IncomingEncounter?appointmentNo=1&appointmentDate=2026-12-21&startTime=09:00:00';
  const oldBilling = '/carlos/billing?appointment_no=1&appointment_date=2026-12-21&start_time=09:00:00';
  const editUrl = '/carlos/appointment/editappointment?appointment_no=1';
  const dto = appointment({
    links: [
      {kind: 'edit', url: editUrl, label: 'Edit', window: 'edit'},
      {kind: 'encounter', url: oldEncounter, label: 'E', window: 'encounter'},
      {kind: 'billing', url: oldBilling, label: 'B', window: 'billing'}
    ]
  });
  const page = startCalendar();
  await page.answer(rangeAnswer({appointments: [dto]}));
  const visit = page.visit('aa-1');
  const encounter = visit.querySelectorAll('[data-sw-control]').find((n) => n.getAttribute('data-sw-control') === 'encounter E');
  const billing = visit.querySelectorAll('[data-sw-control]').find((n) => n.getAttribute('data-sw-control') === 'billing B');
  assert.equal(encounter.href, oldEncounter);
  assert.equal(billing.href, oldBilling);

  page.calendar.options.eventDrop({
    event: {start: new Date(Date.UTC(2026, 11, 21, 10, 0)), end: new Date(Date.UTC(2026, 11, 21, 10, 15)), extendedProps: {kind: 'appointment', sw: dto}},
    newResource: {id: '999997'}, revert() { throw new Error('not reverted'); }
  });
  page.posts[0].resolve({appointmentNo: 1, editVersion: '1766300099000'});
  await page.settle();
  await page.refuse({kind: 'network', status: 0});

  assert.equal(encounter.getAttribute('aria-disabled'), 'true');
  assert.equal(billing.getAttribute('aria-disabled'), 'true');
  assert.equal(encounter.href, undefined);
  assert.equal(billing.href, undefined);
  encounter.fire('click');
  billing.fire('click');
  await page.settle();
  assert.deepEqual(page.popups, [], 'stale encounter and billing links must not open before reload succeeds');

  // Edit reads from the stored appointment by appointment_no and remains openable.
  page.calendar.options.eventClick({event: {extendedProps: {kind: 'appointment', sw: dto}}, jsEvent: {preventDefault() {}}});
  assert.equal(page.popups.length, 1);
  assert.equal(page.popups[0].url, editUrl);

  // Once the range reload the clicks asked for succeeds, refreshed server links are active again.
  const freshEncounter = '/carlos/encounter/IncomingEncounter?appointmentNo=1&appointmentDate=2026-12-21&startTime=10:00:00';
  const freshBilling = '/carlos/billing?appointment_no=1&appointment_date=2026-12-21&start_time=10:00:00';
  await page.answer(rangeAnswer({appointments: [appointment({
    resourceId: '999997', start: '2026-12-21T10:00:00', end: '2026-12-21T10:15:00',
    links: [
      {kind: 'edit', url: editUrl, label: 'Edit', window: 'edit'},
      {kind: 'encounter', url: freshEncounter, label: 'E', window: 'encounter'},
      {kind: 'billing', url: freshBilling, label: 'B', window: 'billing'}
    ]
  })]}));
  const refreshedVisit = page.visit('aa-1');
  const refreshedEncounter = refreshedVisit.querySelectorAll('[data-sw-control]').find((n) => n.getAttribute('data-sw-control') === 'encounter E');
  refreshedEncounter.fire('click');
  await page.settle();
  assert.equal(page.popups.at(-1).url, freshEncounter);
});

test('a move refused with a 503 or a 429 reverts without stripping links, locking the visit or reloading', async () => {
  for (const status of [503, 429]) {
    const encounterUrl = '/carlos/encounter/IncomingEncounter?appointmentNo=1&appointmentDate=2026-12-21&startTime=09:00:00';
    const dto = appointment({links: [{kind: 'encounter', url: encounterUrl, label: 'E', window: 'encounter'}]});
    const page = startCalendar();
    await page.answer(rangeAnswer({appointments: [dto]}));
    const reverted = drop(page, dto);
    page.posts[0].reject({kind: 'failed', status});
    await page.settle();

    assert.deepEqual(reverted, ['a-1'], `status ${status} reverts the drag`);
    assert.deepEqual(noticesShown(page), ['moveFailed'], `status ${status} reports a clean refusal, not an unknown outcome`);
    assert.equal(page.unanswered().length, 0, `status ${status} does not fire an immediate reload`);
    const encounter = page.visit('aa-1').querySelectorAll('[data-sw-control]')
      .find((node) => node.getAttribute('data-sw-control') === 'encounter E');
    assert.equal(encounter.href, encounterUrl, `status ${status} keeps encounter link intact`);
    assert.equal(encounter.getAttribute('aria-disabled'), null);
    assert.equal(page.calendar.options.eventAllow(null, {extendedProps: {sw: dto}}), true,
      `status ${status} leaves the visit draggable`);
  }
});

test('a visit line is unobserved from ResizeObserver when replaced or unmounted', async () => {
  const page = await shown();
  const visit = page.visit('aa-1');
  const oldCell = all(visit, (node) => node.className === 'sw-appt')[0];
  assert.equal(page.watchedSizes().includes(oldCell), true, 'mounted visit line is observed');

  page.calendar.redrawContent('aa-1');
  const newCell = all(visit, (node) => node.className === 'sw-appt')[0];
  assert.equal(page.watchedSizes().includes(oldCell), false, 'replaced line is unobserved');
  assert.equal(page.watchedSizes().includes(newCell), true, 'replacement line is observed');

  page.controller.refresh();
  await page.answer(rangeAnswer({appointments: []}));
  assert.deepEqual(page.watchedSizes(), [], 'unmounted visit line is unobserved');
});

test('the two parts of a visit across midnight are measured and found again on their own', async () => {
  const page = await shown();
  const line = (part) => all(part, (node) => node.className.split(' ').includes('sw-appt'))[0];
  const evening = page.visit('aa-1');
  const morning = page.calendar.drawAfterMidnight('aa-1');
  assert.deepEqual(page.watchedSizes(), [line(evening), line(morning)]);

  page.calendar.redrawContent('aa-1');
  assert.deepEqual(new Set(page.watchedSizes()), new Set([line(evening), line(morning)]), 'each gives up its own line only');

  drop(page, page.calendar.drawn[0].event.extendedProps.sw);
  page.posts[0].resolve({appointmentNo: 1, editVersion: 'FAKE-2'});
  await page.settle();
  for (const part of [evening, morning]) {
    assert.match(all(part, (node) => node.hasAttribute('data-sw-spoken'))[0].textContent, /10:00/, 'both say the new time');
  }

  page.calendar.options.eventWillUnmount({event: page.calendar.drawn[0].event, el: morning, isStart: false});
  assert.deepEqual(page.watchedSizes(), [line(evening)]);
});

const chartLinks = () => ['encounter', 'master', 'rx', 'billing']
  .map((kind) => ({kind, label: kind, url: '/carlos/' + kind, window: 'FAKE-' + kind}));
const clickLink = (page, kind, id = 'aa-1') => all(page.visit(id), (node) => node.classList.contains('sw-link-' + kind))[0].fire('click');

test('a chart opens once the server knows which visit it is for, and a double click opens it once', async () => {
  const stores = [];
  const page = startCalendar({visitStore: () => new Promise((resolve, reject) => stores.push({resolve, reject}))});
  await page.answer(rangeAnswer({appointments: [appointment({appointmentNo: 41, links: chartLinks()})]}));
  for (const [index, kind] of ['encounter', 'master', 'rx'].entries()) {
    clickLink(page, kind);
    clickLink(page, kind);
    await page.settle();
    assert.equal(page.popups.length, index, kind + ' waits: it would find the visit the patient was opened for before');
    assert.equal(stores.length, index + 1);
    stores[index].resolve(null);
    await page.settle();
    assert.deepEqual(page.popups.at(-1), {kind: 'FAKE-' + kind, url: '/carlos/' + kind});
  }
  assert.deepEqual(page.visitsStored, [41, 41, 41]);
  clickLink(page, 'billing');
  assert.equal(page.popups.length, 4, 'billing names its own visit and does not wait');
  assert.equal(page.visitsStored.length, 3);
});

test('a chart whose visit could not be stored does not open, says why, and opens on the next click', async () => {
  for (const [failure, said] of [[{kind: 'network', status: 0}, 'networkError'], [{kind: 'failed', status: 500}, 'networkError'],
    [{kind: 'csrf', status: 403}, 'csrfFailed'], [{kind: 'session', status: 401}, 'sessionExpired']]) {
    const answers = [() => Promise.reject(failure), () => Promise.resolve(null)];
    const page = startCalendar({visitStore: () => answers.shift()()});
    await page.answer(rangeAnswer({appointments: [appointment({links: chartLinks()})]}));
    clickLink(page, 'rx');
    await page.settle();
    assert.deepEqual(page.popups, [], failure.kind);
    assert.deepEqual(noticesShown(page), [said]);
    clickLink(page, 'rx');
    await page.settle();
    assert.equal(page.popups.length, 1, failure.kind);
  }
});

/** Two visits whose charts open in the same windows, the server's answer to each click, and the kinds that say they are opening. */
async function twoCharts(extra, samePatient = false) {
  const answers = [];
  const page = startCalendar({visitStore: (no, fields) => new Promise((resolve, reject) => answers.push({fields, resolve, reject})), ...extra});
  await page.answer(rangeAnswer({appointments: [1, 2].map((no) => appointment({id: 'a-' + no, appointmentNo: 40 + no,
    demographicNo: samePatient ? 101 : 100 + no, name: 'FAKE-Patient-' + (samePatient ? 1 : no),
    links: chartLinks().map((link) => ({...link, url: link.url + '/' + no}))}))}));
  const answer = async (index, failure) => {
    if (failure) answers[index].reject(failure);
    else answers[index].resolve(null);
    await page.settle();
  };
  const opening = (id) => all(page.visit(id), (node) => node.getAttribute('aria-label') === 'Opening')
    .map((node) => node.parentNode.getAttribute('data-sw-control').split(' ')[0]);
  return {page, answer, opening, requests: () => answers.map((entry) => entry.fields)};
}

test('clicking back to a pending visit issues a fresh store for the same patient', async () => {
  const {page, answer, opening, requests} = await twoCharts({}, true);
  clickLink(page, 'rx', 'aa-1');
  clickLink(page, 'rx', 'aa-2');
  clickLink(page, 'rx', 'aa-1');
  assert.deepEqual(page.visitsStored, [41, 42, 41]);
  assert.deepEqual(requests().map((fields) => fields.visitSequence), [1, 2, 3]);
  assert.match(requests()[0].visitPage, /^[0-9a-f]{32}$/);
  assert.equal(new Set(requests().map((fields) => fields.visitPage)).size, 1);
  await answer(0);
  assert.deepEqual(page.popups, []);
  assert.deepEqual(opening('aa-1'), ['rx'], 'the first answer cannot clear the third click');
  await answer(2);
  assert.deepEqual(page.popups.map((popup) => popup.url), ['/carlos/rx/1'], 'a stalled request does not hold up the last click');
  await answer(1, {kind: 'stale', status: 409});
  assert.deepEqual(noticesShown(page), []);
  assert.deepEqual(opening('aa-1'), []);
});

test('a failed newer store never reopens the superseded visit and can be retried', async () => {
  const {page, answer} = await twoCharts({}, true);
  clickLink(page, 'encounter', 'aa-1');
  clickLink(page, 'rx', 'aa-2');
  await answer(1, {kind: 'network', status: 0});
  await answer(0);
  assert.deepEqual(page.popups, []);
  assert.deepEqual(noticesShown(page), ['networkError']);
  clickLink(page, 'rx', 'aa-2');
  await answer(2);
  assert.deepEqual(page.popups.map((popup) => popup.url), ['/carlos/rx/2']);
});

test('of two charts clicked for one window the later one is shown, whichever answer comes last', async () => {
  for (const order of [[0, 1], [1, 0]]) {
    const {page, answer} = await twoCharts();
    clickLink(page, 'rx', 'aa-1');
    clickLink(page, 'rx', 'aa-2');
    for (const index of order) await answer(index);
    assert.deepEqual(page.popups, [{kind: 'FAKE-rx', url: '/carlos/rx/2'}], 'the first patient\'s would lie over the second\'s');
    assert.deepEqual(noticesShown(page), []);
  }

  const {page, answer} = await twoCharts();
  clickLink(page, 'rx', 'aa-1');
  clickLink(page, 'rx', 'aa-2');
  clickLink(page, 'rx', 'aa-1');
  assert.deepEqual(page.visitsStored, [41, 42], 'the first is still on its way');
  await answer(0);
  await answer(1);
  assert.deepEqual(page.popups.map((popup) => popup.url), ['/carlos/rx/1'], 'back to the first patient');
  clickLink(page, 'rx', 'aa-2');
  await answer(2);
  assert.deepEqual(page.popups.map((popup) => popup.url), ['/carlos/rx/1', '/carlos/rx/2']);
});

test('charts that open in windows or tabs of their own do not wait for each other', async () => {
  const windows = await twoCharts();
  clickLink(windows.page, 'rx', 'aa-1');
  clickLink(windows.page, 'master', 'aa-2');
  await windows.answer(1);
  await windows.answer(0);
  assert.deepEqual(windows.page.popups.map((popup) => popup.url), ['/carlos/master/2', '/carlos/rx/1']);

  const tabs = await twoCharts({navigationMode: 'tab'});
  clickLink(tabs.page, 'rx', 'aa-1');
  clickLink(tabs.page, 'rx', 'aa-2');
  await tabs.answer(1);
  await tabs.answer(0);
  assert.deepEqual(tabs.page.popups.map((popup) => popup.url), ['/carlos/rx/2', '/carlos/rx/1']);
});

test('a chart that gave way says nothing of its failure, but a session that has ended is always said', async () => {
  for (const [failure, said] of [[{kind: 'network', status: 0}, []], [{kind: 'session', status: 401}, ['sessionExpired']]]) {
    const {page, answer} = await twoCharts();
    clickLink(page, 'encounter', 'aa-1');
    clickLink(page, 'encounter', 'aa-2');
    await answer(0, failure);
    assert.deepEqual(noticesShown(page), said);
  }
});

test('the link of a chart on its way says that it is opening, also when the visit is drawn again', async () => {
  const {page, answer, opening} = await twoCharts();
  clickLink(page, 'rx', 'aa-1');
  assert.deepEqual([opening('aa-1'), opening('aa-2')], [['rx'], []]);
  page.calendar.redrawContent('aa-1');
  assert.deepEqual(opening('aa-1'), ['rx']);
  clickLink(page, 'encounter', 'aa-1');
  clickLink(page, 'rx', 'aa-2');
  assert.deepEqual([opening('aa-1'), opening('aa-2')], [['encounter'], ['rx']], 'the first Rx gave way');
  await answer(1);
  await answer(2, {kind: 'network', status: 0});
  assert.deepEqual([opening('aa-1'), opening('aa-2')], [[], []]);
});

test('a chart opened by hand gets its visit too: a middle click waits, the browser\'s menu stores it first', async () => {
  const page = startCalendar();
  await page.answer(rangeAnswer({appointments: [appointment({appointmentNo: 41, links: chartLinks()})]}));
  const byHand = (kind, type, button) => {
    let prevented = false;
    all(page.visit('aa-1'), (node) => node.classList.contains('sw-link-' + kind))[0]
      .fire(type, {type, button, preventDefault: () => { prevented = true; }});
    return prevented;
  };
  assert.equal(byHand('rx', 'auxclick', 1), true, 'the page opens it, not the browser');
  assert.deepEqual(page.popups, []);
  await page.settle();
  assert.deepEqual(page.popups, [{kind: 'tab', url: '/carlos/rx'}]);
  assert.deepEqual(page.visitsStored, [41]);

  assert.equal(byHand('master', 'auxclick', 2), false, 'the right button also opens the menu');
  assert.equal(byHand('master', 'contextmenu', 2), false, 'which stays the browser\'s');
  await page.settle();
  assert.deepEqual(page.visitsStored, [41, 41]);
  assert.equal(byHand('billing', 'auxclick', 1), false);
  assert.equal(byHand('billing', 'contextmenu', 2), false);
  await page.settle();
  assert.equal(page.visitsStored.length, 2);
  assert.equal(page.popups.length, 1);

  const lost = startCalendar({visitStore: () => Promise.reject({kind: 'network', status: 0})});
  await lost.answer(rangeAnswer({appointments: [appointment({links: chartLinks()})]}));
  all(lost.visit('aa-1'), (node) => node.classList.contains('sw-link-rx'))[0].fire('contextmenu', {type: 'contextmenu', button: 2});
  await lost.settle();
  assert.deepEqual(noticesShown(lost), ['networkError']);
});

test('a chart the browser blocks after the wait is offered under a button', async () => {
  for (const navigationMode of ['popup', 'tab']) {
    const page = startCalendar({navigationMode});
    await page.answer(rangeAnswer({appointments: [appointment({links: chartLinks()})]}));
    page.blockPopups(true);
    clickLink(page, 'encounter');
    await page.settle();
    assert.deepEqual(noticesShown(page), ['windowBlocked']);
    const retry = () => all(page.byId('sw-notices'), (node) => node.tagName === 'BUTTON' && node.className !== 'sw-notice-close')[0];
    retry().fire('click');
    assert.deepEqual(noticesShown(page), ['windowBlocked'], 'still blocked');
    page.blockPopups(false);
    retry().fire('click');
    assert.deepEqual(page.popups, [{kind: navigationMode === 'tab' ? 'tab' : 'FAKE-encounter', url: '/carlos/encounter'}]);
    assert.deepEqual(noticesShown(page), []);
    assert.equal(page.visitsStored.length, 1);
  }
});

test('a blocked chart offered under a button is stored again when another chart was opened meanwhile', async () => {
  // The other chart's visit is stored after this one's answer, or before it.
  for (const answerFirst of [true, false]) {
    const answers = [];
    const page = startCalendar({visitStore: () => new Promise((resolve) => answers.push(resolve))});
    await page.answer(rangeAnswer({appointments: [appointment({id: 'a-1', appointmentNo: 41, links: chartLinks()}),
      appointment({id: 'a-2', appointmentNo: 42, links: chartLinks()})]}));
    const answer = async (index) => { answers[index](null); await page.settle(); };
    page.blockPopups(true);
    clickLink(page, 'encounter', 'aa-1');
    if (answerFirst) await answer(0);
    all(page.visit('aa-2'), (node) => node.classList.contains('sw-link-rx'))[0].fire('contextmenu', {type: 'contextmenu', button: 2});
    await answer(1);
    if (!answerFirst) await answer(0);
    page.blockPopups(false);
    all(page.byId('sw-notices'), (node) => node.tagName === 'BUTTON' && node.className !== 'sw-notice-close')[0].fire('click');
    assert.deepEqual(page.popups, [], 'the server has the other visit now');
    await answer(2);
    assert.deepEqual(page.visitsStored, [41, 42, 41]);
    assert.deepEqual(page.popups, [{kind: 'FAKE-encounter', url: '/carlos/encounter'}]);
    assert.deepEqual(noticesShown(page), []);
  }
});

test('a chart that waited while its visit was moved, read again or lost its link opens for the visit as it is now', async () => {
  const waiting = async () => {
    let answer;
    const page = startCalendar({visitStore: () => new Promise((resolve) => { answer = resolve; })});
    await page.answer(rangeAnswer({appointments: [appointment({links: chartLinks()})]}));
    clickLink(page, 'encounter');
    return {page, stored: async () => { answer(null); await page.settle(); }};
  };
  const again = (page, links) => {
    page.controller.refresh();
    return page.answer(rangeAnswer({appointments: [appointment({editVersion: 'FAKE-9', links})]}));
  };

  const moved = await waiting();
  drop(moved.page, moved.page.calendar.drawn[0].event.extendedProps.sw);
  await moved.stored();
  assert.deepEqual(moved.page.popups, [], 'its address has the time before the move');
  assert.deepEqual(noticesShown(moved.page), ['rangeLoading']);

  const read = await waiting();
  await again(read.page, [{kind: 'encounter', label: 'E', url: '/carlos/encounter?startTime=10:00', window: 'FAKE-encounter'}]);
  await read.stored();
  assert.deepEqual(read.page.popups, [{kind: 'FAKE-encounter', url: '/carlos/encounter?startTime=10:00'}]);

  const gone = await waiting();
  await again(gone.page, []);
  await gone.stored();
  assert.deepEqual(gone.page.popups, []);
  assert.deepEqual(noticesShown(gone.page), ['stale']);

  const elsewhere = await waiting();
  elsewhere.page.controller.refresh();
  await elsewhere.page.answer(rangeAnswer({appointments: []}));
  await elsewhere.stored();
  assert.equal(elsewhere.page.popups.length, 1, 'another day is on the screen; the visit is what it was');
});

/** A visit in its column on the calendar, and the touches a finger makes on it or on what lies under it. */
function touchable(page) {
  const host = page.byId('sw-calendar');
  const column = host.appendChild(element('div'));
  const lane = column.appendChild(element('div'));
  const visit = lane.appendChild(element('div'));
  visit.classList.add('sw-event-appointment');
  const name = visit.appendChild(element('span'));
  const pathOf = (node) => (node ? [node, ...pathOf(node.parentNode)] : []);
  const touch = (type, fingers, target = name, extra = {}) => {
    const event = {target, touches: Array(fingers).fill({pageX: 30, pageY: 40}), composedPath: () => pathOf(target), ...extra};
    if (type === 'touchstart') page.windowEvent(type, event);
    else target.fire(type, event);
  };
  return {host, column, lane, visit, name, touch};
}

test('a touch that ends on a visit is followed by one that scrolls, which stays in the calendar', async () => {
  const {host, column, lane, touch} = touchable(startCalendar());
  const heard = [];
  for (const [name, node] of Object.entries({column, lane})) {
    node.dispatchEvent = (event) => {
      heard.push([name, event.type, event.pageX, event.pageY]);
      if (!event.bubbles) return;
      let left = true;
      host.fire(event.type, {target: node, stopPropagation: () => { left = false; }});
      assert.equal(left, false, 'the page around the calendar does not hear of it');
    };
  }
  const second = (name) => [[name, 'touchstart', 30, 40], [name, 'scroll', 30, 40], [name, 'touchend', 30, 40]];

  touch('touchstart', 1);
  touch('touchend', 0);
  assert.deepEqual(heard.splice(0), second('lane'), 'where the finger was, under the visit');
  touch('touchend', 0);
  assert.deepEqual(heard, [], 'once for each touch');

  touch('touchstart', 1);
  touch('touchstart', 2, lane);
  touch('touchend', 1);
  assert.deepEqual(heard, [], 'not while a finger is left');
  touch('touchcancel', 0, lane);
  assert.deepEqual(heard.splice(0), second('lane'));

  touch('touchstart', 1, lane);
  touch('touchend', 0, lane);
  assert.deepEqual(heard, [], 'a touch on a free time books as before');

  touch('touchstart', 1);
  column.removeChild(lane);
  touch('touchend', 0);
  assert.deepEqual(heard.splice(0), second('column'), 'a drag has drawn the visit and its lane again');

  column.appendChild(lane);
  touch('touchstart', 1);
  host.removeChild(column);
  touch('touchend', 0);
  assert.deepEqual(heard, [], 'another view is shown');
});

test('the calendar does not scroll under a visit a finger drags, and does under one it has not lifted', async () => {
  const page = await shown();
  const {lane, visit, name, touch} = touchable(page);
  lane.dispatchEvent = () => {};
  const scrolls = (cancelable = true) => {
    let scrolled = true;
    touch('touchmove', 1, name, {cancelable, preventDefault: () => { scrolled = false; }});
    return scrolled;
  };
  const {eventDragStart, eventDragStop, eventResizeStart, eventResizeStop} = page.calendar.options;
  touch('touchstart', 1);
  page.press();
  assert.equal(scrolls(), true, 'a finger that is not held long enough scrolls');
  for (const [start, stop] of [[eventDragStart, eventDragStop], [eventResizeStart, eventResizeStop]]) {
    start();
    assert.equal(scrolls(), false);
    assert.equal(scrolls(false), true, 'a scroll already under way cannot be stopped');
    stop();
    assert.equal(scrolls(), true);
  }

  // Selected by an earlier touch, a visit is lifted at once: it is drawn again before the window hears.
  const path = [name, visit, lane, lane.parentNode, page.byId('sw-calendar')];
  const other = element('span');
  eventDragStart();
  lane.removeChild(visit);
  let scrolled = true;
  touch('touchstart', 1, other, {composedPath: () => [other, ...path.slice(1)]});
  touch('touchmove', 1, other, {cancelable: true, preventDefault: () => { scrolled = false; }});
  assert.equal(scrolled, false);
});

test('the weeks and days below the month are announced with their month and what they open', async () => {
  const page = startCalendar({config: {mode: 'month', labels: {goTo: 'FAKE vers $0', miniWeek: 'FAKE semaine'}}});
  await page.answer(rangeAnswer({mode: 'month'}));
  const {weekLinks, dayLinks} = strip(page);
  const name = (link) => link.getAttribute('aria-label');
  assert.deepEqual([name(weekLinks[0][1]), name(dayLinks[0][0]), name(dayLinks[1][0])],
    ['FAKE vers FAKE semaine 2, November 8, 2026', 'FAKE vers Sunday, November 1, 2026', 'FAKE vers Friday, January 1, 2027']);
  const names = weekLinks.concat(dayLinks).flat().map(name);
  assert.equal(new Set(names).size, names.length, 'no two sound the same');
  assert.equal(weekLinks[0][1].textContent, '2');
});

test('focusin on a visit whose content is momentarily absent does not fail', async () => {
  const page = await shown();
  const visit = page.visit('aa-1');
  // Simulate FullCalendar replacing inner content when focusin arrives.
  visit.childNodes.slice().forEach((child) => visit.removeChild(child));
  page.keyboard(true);
  assert.doesNotThrow(() => {
    visit.focus();
  });
});

/** The day the headings of these tests are for. */
const headingDay = () => new Date(Date.UTC(2026, 11, 21));

test('a heading takes the focus back only while its provider is shown', async () => {
  const page = await shown();
  const drawHeading = (cell, resource) => cell.draw(page.calendar.options.resourceDayHeaderContent(
    {resource: {extendedProps: {sw: resource}}, date: headingDay()}));
  const first = headingCell(page, 'sw-resource-name');
  const firstButton = drawHeading(first, rangeAnswer().resources[0]);
  firstButton.focus();
  const setOption = page.calendar.setOption;
  let redrawn = null;
  page.calendar.setOption = function (name, value) {
    setOption.call(this, name, value);
    if (name !== 'resources') return;
    const still = value.filter((resource) => resource.id === '999998')[0];
    if (still) redrawn = drawHeading(first, still.extendedProps.sw);
    // The heading of a provider who has gone loses the focus, and its cell may leave the page a little later.
    else page.doc.body.focus();
  };
  page.controller.refresh();
  await page.answer(rangeAnswer({
    resources: rangeAnswer().resources.map((resource) => Object.assign({}, resource, {title: 'FAKE-RENAMED'}))
  }));
  assert.notEqual(redrawn, firstButton, 'the heading was drawn again');
  assert.equal(page.doc.activeElement, redrawn, 'a provider still shown gets the focus back');

  page.controller.refresh();
  await page.answer(rangeAnswer({
    resources: [{id: '101', title: 'FAKE-OTHER', order: 0, self: false, days: [{date: '2026-12-21', count: 0, scheduled: true}]}],
    appointments: []
  }));
  assert.equal(page.doc.activeElement, page.doc.body, 'a provider no longer shown does not');
});

// Which site a provider is at that day, in each kind of heading.
for (const [mode, content] of [['day', 'resourceDayHeaderContent'], ['timeline', 'resourceCellContent'],
  ['week', 'dayHeaderContent']]) {
  test(`a ${mode} heading names the site of the provider's day`, async () => {
    const page = startCalendar({config: {mode, date: '2026-12-21', weekProvider: '999998'}});
    const doctor = rangeAnswer().resources[0];
    const heading = async (day) => {
      const resource = Object.assign({}, doctor, {days: [Object.assign({}, doctor.days[0], day)]});
      page.controller.refresh();
      await page.answer(rangeAnswer({mode, start: '2026-12-21', end: mode === 'week' ? '2026-12-28' : '2026-12-22',
        resources: [resource]}));
      const drawn = page.calendar.options[content]({resource: {id: resource.id, extendedProps: {sw: resource}},
        date: headingDay(), text: 'Mon 21'});
      return all({childNodes: drawn.domNodes}, (node) => node.className === 'sw-day-site')
        .map((node) => [node.textContent, node.title, node.style.backgroundColor]);
    };
    await page.answer(rangeAnswer({mode}));
    assert.deepEqual(await heading({site: 'FAKE North', siteShort: 'N', siteColour: '#ffcccc'}),
      [['N', 'FAKE North', '#ffcccc']]);
    assert.deepEqual(await heading({site: 'FAKE South', siteShort: '', siteColour: 'url(x)'}),
      [['FAKE South', 'FAKE South', undefined]], 'a site without a short name has its whole one, and no unsafe colour');
    assert.deepEqual(await heading({}), [], 'a clinic with one site has none');
  });
}

// The day sheet's headings, the timeline's and those of the week's days: each kind tells its own unmounting.
for (const [kind, mode, content, unmount, buttonClass] of [
  ['day sheet', 'day', 'resourceDayHeaderContent', 'resourceDayHeaderWillUnmount', 'sw-resource-name'],
  ['timeline', 'timeline', 'resourceCellContent', 'resourceCellWillUnmount', 'sw-resource-name'],
  ['week day', 'week', 'dayHeaderContent', 'dayHeaderWillUnmount', 'sw-week-day-link']
]) {
  test(`a ${kind} heading that was unmounted no longer holds the focus for the next one`, async () => {
    const held = async (told) => {
      const page = startCalendar({config: {mode, date: '2026-12-21'}});
      const range = () => rangeAnswer({mode, start: '2026-12-21', end: mode === 'week' ? '2026-12-28' : '2026-12-22'});
      await page.answer(range());
      const arg = {resource: {id: '999998', extendedProps: {sw: rangeAnswer().resources[0]}}, date: headingDay(), text: 'Mon 21'};
      const old = headingCell(page, buttonClass);
      const button = old.draw(page.calendar.options[content](arg));
      button.focus();
      assert.equal(page.doc.activeElement, button);
      if (told) page.calendar.options[unmount](Object.assign({el: old.cell}, arg));
      let next = null;
      const removeAll = page.calendar.removeAllEventSources;
      page.calendar.removeAllEventSources = function () {
        removeAll.call(this);
        next = headingCell(page, buttonClass).draw(page.calendar.options[content](arg));
      };
      page.controller.refresh();
      await page.answer(range());
      assert.ok(next, 'the heading was drawn again');
      return page.doc.activeElement === next;
    };
    assert.equal(await held(false), true, 'while it is mounted, the focus follows it');
    assert.equal(await held(true), false, 'once it is unmounted, it does not');
  });
}
