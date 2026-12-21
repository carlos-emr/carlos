/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the toolbar's date arithmetic and the addresses it builds. The
 * quick-navigation buttons must land on the same day the legacy schedule's buttons do, and the
 * calendar popup must accept the address it is given (ViewShareCalendarPopup2Action).
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const toolbar = require('../src/main/webapp/js/schedule-workspace/workspace-toolbar');

test('parseDate accepts only real calendar days', () => {
  assert.equal(toolbar.formatDate(toolbar.parseDate('2026-12-21')), '2026-12-21');
  assert.equal(toolbar.formatDate(toolbar.parseDate('2028-02-29')), '2028-02-29');
  for (const value of ['2026-02-29', '2026-13-01', '2026-1-1', '21/12/2026', '', null, '2026-12-21T09:00']) {
    assert.equal(toolbar.parseDate(value), null, String(value));
  }
});

test('jump moves by days, weeks and months as the legacy buttons do', () => {
  assert.equal(toolbar.jump('2026-12-21', 'day', 1), '2026-12-22');
  assert.equal(toolbar.jump('2026-12-31', 'day', 1), '2027-01-01');
  assert.equal(toolbar.jump('2026-03-01', 'day', -1), '2026-02-28');
  assert.equal(toolbar.jump('2026-12-21', 'week', 2), '2027-01-04');
  assert.equal(toolbar.jump('2026-12-21', 'week', -4), '2026-11-23');
  assert.equal(toolbar.jump('2026-12-21', 'month', 3), '2027-03-21');
  assert.equal(toolbar.jump('2026-12-21', 'month', -6), '2026-06-21');
  // JavaScript's month arithmetic, which the legacy page uses: 31 January plus a month rolls over.
  assert.equal(toolbar.jump('2026-01-31', 'month', 1), '2026-03-03');
  // Across the autumn clock change the day is still a whole day.
  assert.equal(toolbar.jump('2026-11-01', 'day', 1), '2026-11-02');
  assert.throws(() => toolbar.jump('2026-02-30', 'day', 1), /Not a date/);
  assert.throws(() => toolbar.jump('2026-02-01', 'year', 1), /Not a unit/);
});

test('multiplier accepts a whole number from 1 to 99', () => {
  assert.equal(toolbar.multiplier('1'), 1);
  assert.equal(toolbar.multiplier(' 12 '), 12);
  assert.equal(toolbar.multiplier('99'), 99);
  for (const value of ['0', '00', '100', '-1', '1.5', 'a', '', '1e1']) {
    assert.equal(toolbar.multiplier(value), null, value);
  }
});

test('weekOfYear numbers weeks as the legacy header does (Sunday first, 1 January in week 1)', () => {
  const cases = {
    '2026-01-01': 1, '2026-01-03': 1, '2026-01-04': 2, '2026-03-08': 11, '2026-11-01': 45,
    '2026-12-20': 52, '2026-12-26': 52, '2026-12-27': 1, '2026-12-31': 1, '2027-01-02': 1, '2027-01-03': 2,
    '2028-12-31': 1, '2028-12-30': 53
  };
  for (const [date, week] of Object.entries(cases)) {
    assert.equal(toolbar.weekOfYear(date), week, date);
  }
});

const state = extra => Object.assign({mode: 'day', date: '2026-12-21', zoomProvider: null, weekProvider: null,
  viewAll: false, allProviders: false, extra: []}, extra);

test('viewParameters carries the date, the mode and the context of the view', () => {
  assert.deepEqual(toolbar.viewParameters(state()), [['year', '2026'], ['month', '12'], ['day', '21'],
    ['mode', 'day'], ['view', '0'], ['viewall', '0']]);
  assert.deepEqual(toolbar.viewParameters(state({zoomProvider: '101', viewAll: true})).slice(4),
    [['view', '1'], ['viewall', '1'], ['curProvider', '101']]);
  assert.deepEqual(toolbar.viewParameters(state({mode: 'week', weekProvider: '102'})).slice(-1), [['provider_no', '102']]);
  assert.equal(toolbar.viewParameters(state({mode: 'day', weekProvider: '102'})).some(pair => pair[0] === 'provider_no'), false);
  assert.deepEqual(toolbar.viewParameters(state({mode: 'month', allProviders: true})).slice(-1), [['providerview', 'all']]);
  assert.deepEqual(toolbar.viewParameters(state({extra: [['scheduleNav', 'popup']]})).slice(-1), [['scheduleNav', 'popup']]);
});

test('workspaceUrl and legacyUrl open the same view in each schedule', () => {
  assert.equal(toolbar.workspaceUrl('/carlos', state({mode: 'week', weekProvider: '101'})),
    '/carlos/schedule/workspace?year=2026&month=12&day=21&mode=week&view=0&viewall=0&provider_no=101');
  assert.equal(toolbar.legacyUrl('/carlos', state()),
    '/carlos/provider/providercontrol?scheduleView=legacy&displaymode=day&dboperation=searchappointmentday'
    + '&year=2026&month=12&day=21&view=0&viewall=0');
  assert.equal(toolbar.legacyUrl('/carlos', state({mode: 'month', allProviders: true})),
    '/carlos/provider/providercontrol?scheduleView=legacy&displaymode=month&dboperation=searchappointmentmonth'
    + '&year=2026&month=12&day=21&view=0&viewall=0&providerview=all');
  assert.equal(toolbar.legacyUrl('/carlos', state({mode: 'week', weekProvider: '101'})),
    '/carlos/provider/providercontrol?scheduleView=legacy&displaymode=day&dboperation=searchappointmentday'
    + '&year=2026&month=12&day=21&view=0&viewall=0&provider_no=101&weekView=true');
  assert.equal(toolbar.legacyUrl('/carlos', state({mode: 'timeline', zoomProvider: '7'})),
    '/carlos/provider/providercontrol?scheduleView=legacy&displaymode=day&dboperation=searchappointmentday'
    + '&year=2026&month=12&day=21&view=1&viewall=0&curProvider=7');
});

// The calendar popup's own checks (ViewShareCalendarPopup2Action.isValidQueryTail).
const SAFE_KEY = /^[A-Za-z0-9_.-]+$/;
const SAFE_VALUE = /^[A-Za-z0-9_.,:+/%-]*$/;
function acceptedTail(tail) {
  if (tail === '') return true;
  if (tail[0] !== '&') return false;
  return tail.slice(1).split('&').every(pair => {
    const eq = pair.indexOf('=');
    return eq > 0 && SAFE_KEY.test(pair.slice(0, eq)) && SAFE_VALUE.test(pair.slice(eq + 1));
  });
}

test('queryTail percent-encodes everything the calendar popup would refuse', () => {
  const tail = toolbar.queryTail([['mode', 'week'], ['curProvider', "a b!'()*~&=?#<"], ['x', '\u00e9']]);
  assert.equal(tail, '&mode=week&curProvider=a%20b%21%27%28%29%2A%7E%26%3D%3F%23%3C&x=%C3%A9');
  assert.equal(acceptedTail(tail), true);
  assert.equal(toolbar.queryTail([]), '');
});

test('calendarPopupUrl returns to the workspace in the same view and passes the popup checks', () => {
  const url = toolbar.calendarPopupUrl('/carlos', state({mode: 'week', weekProvider: '1 01', zoomProvider: '7'}));
  const parsed = new URL(url, 'https://clinic.example');
  assert.equal(parsed.pathname, '/carlos/share/CalendarPopup');
  assert.equal(parsed.searchParams.get('urlfrom'), '/carlos/schedule/workspace');
  assert.equal(parsed.searchParams.get('year'), '2026');
  assert.equal(parsed.searchParams.get('month'), '12');
  const tail = parsed.searchParams.get('param');
  assert.equal(tail, '&mode=week&view=1&viewall=0&curProvider=7&provider_no=1%2001');
  assert.equal(acceptedTail(tail), true);
  assert.equal(/[?&](?:year|month|day)=/.test(tail), false, 'the popup supplies the chosen date');
});

test('the modes are the four the server knows', () => {
  assert.deepEqual(toolbar.MODES, ['day', 'week', 'month', 'timeline']);
});
