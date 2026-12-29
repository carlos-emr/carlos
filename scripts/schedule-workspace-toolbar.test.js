/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the toolbar's date arithmetic and the addresses it builds. The
 * quick-navigation buttons must land on the same day the legacy schedule's buttons do, and the
 * calendar popup must accept the address it is given (ViewShareCalendarPopupController).
 */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const toolbar = require('../src/main/webapp/js/schedule-workspace/workspace-toolbar');
const api = require('../src/main/webapp/js/schedule-workspace/workspace-api');

test('parseDate accepts only real calendar days', () => {
  assert.equal(toolbar.formatDate(toolbar.parseDate('2026-12-21')), '2026-12-21');
  assert.equal(toolbar.formatDate(toolbar.parseDate('2028-02-29')), '2028-02-29');
  for (const value of ['2026-02-29', '2026-13-01', '2026-1-1', '21/12/2026', '', null, '2026-12-21T09:00']) {
    assert.equal(toolbar.parseDate(value), null, String(value));
  }
});

test('jump moves by days, weeks and months, and a month without the day gives its last day', () => {
  assert.equal(toolbar.jump('2026-12-21', 'day', 1), '2026-12-22');
  assert.equal(toolbar.jump('2026-12-31', 'day', 1), '2027-01-01');
  assert.equal(toolbar.jump('2026-03-01', 'day', -1), '2026-02-28');
  assert.equal(toolbar.jump('2026-12-21', 'week', 2), '2027-01-04');
  assert.equal(toolbar.jump('2026-12-21', 'week', -4), '2026-11-23');
  assert.equal(toolbar.jump('2026-12-21', 'month', 3), '2027-03-21');
  assert.equal(toolbar.jump('2026-12-21', 'month', -6), '2026-06-21');
  // JavaScript's own month arithmetic runs over: 31 January and a month would be 3 March.
  assert.equal(toolbar.jump('2026-01-31', 'month', 1), '2026-02-28');
  assert.equal(toolbar.jump('2028-01-31', 'month', 1), '2028-02-29');
  assert.equal(toolbar.jump('2026-12-31', 'month', -1), '2026-11-30');
  assert.equal(toolbar.jump('2026-12-31', 'month', 2), '2027-02-28');
  assert.equal(toolbar.jump('2026-03-31', 'month', -13), '2025-02-28');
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
  assert.equal(new URL(toolbar.legacyUrl('/carlos', state({zoomProvider: '7', zoomName: 'FAKE & TWO'})), 'https://clinic.invalid')
    .searchParams.get('curProviderName'), 'FAKE & TWO', 'the legacy column is headed with it');
  assert.doesNotMatch(toolbar.workspaceUrl('/carlos', state({zoomProvider: '7', zoomName: 'FAKE TWO'})), /FAKE/);
});

test('scheduleUrl opens the same view without choosing a schedule, and names the timeline', () => {
  const url = (extra) => toolbar.scheduleUrl('/carlos', state(extra));
  assert.equal(url(), '/carlos/provider/providercontrol?displaymode=day&dboperation=searchappointmentday'
    + '&year=2026&month=12&day=21&view=0&viewall=0');
  assert.match(url({mode: 'week', weekProvider: '101'}), /&provider_no=101&weekView=true$/);
  assert.match(url({mode: 'timeline'}), /&mode=timeline$/);
});

// The calendar popup's own checks (ViewShareCalendarPopupController.isValidQueryTail).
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

/** A selector double: the value on screen and the attributes the queue reads and writes. */
function selector(value) {
  const attributes = {'data-sw-value': value};
  return {
    value,
    getAttribute: (name) => (name in attributes ? attributes[name] : null),
    setAttribute: (name, text) => { attributes[name] = String(text); }
  };
}

/** A post whose answers the test settles one at a time, in the order the queue sends them. */
function controlledPost() {
  const sent = [];
  const post = (fields) => new Promise((resolve, reject) => sent.push({fields, resolve, reject}));
  return {sent, post};
}

const settle = () => new Promise((resolve) => setImmediate(resolve));

test('contextQueue sends one choice at a time, in the order they were made', async () => {
  const {sent, post} = controlledPost();
  const submit = toolbar.contextQueue(post, api.unanswered);
  const accepted = [];
  submit({group: 'A'}, null, (answer) => accepted.push(answer), () => {});
  submit({site: 'FAKE Clinic'}, null, (answer) => accepted.push(answer), () => {});
  await settle();
  assert.deepEqual(sent.map((call) => call.fields), [{group: 'A'}], 'the second waits for the first');
  sent[0].resolve('first');
  await settle();
  assert.deepEqual(sent.map((call) => call.fields), [{group: 'A'}, {site: 'FAKE Clinic'}]);
  sent[1].resolve('second');
  await settle();
  assert.deepEqual(accepted, ['first', 'second']);
});

test('a refused choice is not rolled back over a later choice of the same value', async () => {
  // O, then A, B and A again before the first answer: the first A is refused, the rest accepted.
  const {sent, post} = controlledPost();
  const submit = toolbar.contextQueue(post, api.unanswered);
  const select = selector('O');
  const refused = [];
  for (const value of ['A', 'B', 'A']) {
    select.value = value;
    submit({group: value}, select, () => {}, (failure) => refused.push(failure));
  }
  await settle();
  sent[0].reject('FAKE refusal');
  await settle();
  assert.equal(select.value, 'A', 'a later choice was made, so the refusal leaves the selector alone');
  assert.deepEqual(refused, ['FAKE refusal']);
  sent[1].resolve({});
  await settle();
  sent[2].resolve({});
  await settle();
  assert.equal(select.value, 'A');
  assert.equal(select.getAttribute('data-sw-value'), 'A', 'the server and the selector agree');
});

test('the latest refused choice puts the selector back to the last accepted value', async () => {
  const {sent, post} = controlledPost();
  const submit = toolbar.contextQueue(post, api.unanswered);
  const select = selector('O');
  select.value = 'A';
  submit({group: 'A'}, select, () => {}, () => {});
  select.value = 'B';
  submit({group: 'B'}, select, () => {}, () => {});
  await settle();
  sent[0].resolve({});
  await settle();
  sent[1].reject('FAKE refusal');
  await settle();
  assert.equal(select.value, 'A');
  assert.equal(select.getAttribute('data-sw-value'), 'A');
});

test('every choice refused puts the selector back to the value it started with', async () => {
  const {sent, post} = controlledPost();
  const submit = toolbar.contextQueue(post, api.unanswered);
  const select = selector('O');
  for (const value of ['A', 'B']) {
    select.value = value;
    submit({site: value}, select, () => {}, () => {});
  }
  await settle();
  sent[0].reject('FAKE refusal');
  await settle();
  assert.equal(select.value, 'B', 'the later choice is still waiting');
  sent[1].reject('FAKE refusal');
  await settle();
  assert.equal(select.value, 'O');
  assert.equal(select.getAttribute('data-sw-value'), 'O');
});

test('choices on one selector do not hold back the rollback of another', async () => {
  const {sent, post} = controlledPost();
  const submit = toolbar.contextQueue(post, api.unanswered);
  const group = selector('G0');
  const site = selector('S0');
  group.value = 'G1';
  submit({group: 'G1'}, group, () => {}, () => {});
  site.value = 'S1';
  submit({site: 'S1'}, site, () => {}, () => {});
  await settle();
  sent[0].reject('FAKE refusal');
  await settle();
  assert.equal(group.value, 'G0', 'the group selector has no later choice of its own');
  sent[1].resolve({});
  await settle();
  assert.equal(site.getAttribute('data-sw-value'), 'S1');
});

test('a refused site goes back to the accepted site with that site\'s colour', async () => {
  // Choosing a site paints the selector at once (the change handler); setting the value back
  // fires no change event, so the rollback has to repaint it or the old colour stays.
  const {sent, post} = controlledPost();
  const submit = toolbar.contextQueue(post, api.unanswered);
  const site = selector('FAKE North');
  const options = [{value: 'FAKE North', colour: '#0000ff'}, {value: 'FAKE South', colour: '#00ff00'}]
    .map(({value, colour}) => ({value, getAttribute: (name) => (name === 'data-sw-colour' ? colour : null)}));
  Object.assign(site, {id: 'site', options, style: {backgroundColor: '#00ff00'}});
  Object.defineProperty(site, 'selectedIndex',
    {get() { return options.findIndex((option) => option.value === site.value); }});
  site.value = 'FAKE South';
  submit({site: 'FAKE South'}, site, () => {}, () => {});
  await settle();
  sent[0].reject('FAKE refusal');
  await settle();
  assert.equal(site.value, 'FAKE North');
  assert.equal(site.style.backgroundColor, '#0000ff');
});

test('a callback that throws does not stop the queue', async () => {
  const {sent, post} = controlledPost();
  const submit = toolbar.contextQueue(post, api.unanswered);
  const accepted = [];
  submit({group: 'A'}, null, () => { throw new Error('FAKE callback failure'); }, () => {});
  submit({group: 'B'}, null, (answer) => accepted.push(answer), () => {});
  await settle();
  sent[0].resolve('first');
  await settle();
  sent[1].resolve('second');
  await settle();
  assert.deepEqual(accepted, ['second']);
});

test('a choice refused while CARLOS takes no requests goes back, and the next is sent', async () => {
  for (const status of [503, 429]) {
    const {sent, post} = controlledPost();
    const submit = toolbar.contextQueue(post, api.unanswered);
    const select = selector('O');
    const outcomes = [];
    select.value = 'A';
    submit({group: 'A'}, select, () => {}, (failure, unknown) => outcomes.push([failure.status, unknown]));
    await settle();
    sent[0].reject({kind: 'failed', status});
    await settle();
    assert.deepEqual(outcomes, [[status, false]], 'nothing was stored');
    assert.equal(select.value, 'O');
    select.value = 'B';
    submit({group: 'B'}, select, () => {}, () => {});
    await settle();
    assert.deepEqual(sent.map((call) => call.fields), [{group: 'A'}, {group: 'B'}]);
  }
});

test('contextQueue keeps a choice whose answer was lost, and sends no other after it', async () => {
  for (const lost of [{kind: 'network', status: 0}, {kind: 'failed', status: 500}, {kind: 'failed', status: 200}]) {
    const {kind} = lost;
    const {sent, post} = controlledPost();
    const submit = toolbar.contextQueue(post, api.unanswered);
    const select = selector('O');
    const outcomes = [];
    const record = (failure, unknown) => outcomes.push([failure.kind, unknown]);
    for (const value of ['A', 'B']) {
      // B is chosen before A's answer is lost, so it is already waiting its turn.
      select.value = value;
      submit({group: value}, select, () => outcomes.push('accepted'), record);
    }
    await settle();
    sent[0].reject(lost);
    await settle();
    submit({group: 'C'}, select, () => outcomes.push('accepted'), record);
    await settle();
    assert.deepEqual(sent.map((call) => call.fields), [{group: 'A'}],
      'A may still reach the server and would undo a choice that overtook it');
    assert.deepEqual(outcomes, [[kind, true], [kind, true], [kind, true]]);
    assert.equal(select.value, 'B', 'the old value is not put back as if it were the server\'s');
  }
});

test('contextQueue takes a refusal as an answer and goes on', async () => {
  const {sent, post} = controlledPost();
  const submit = toolbar.contextQueue(post, api.unanswered);
  const select = selector('O');
  const outcomes = [];
  select.value = 'A';
  submit({group: 'A'}, select, () => {}, (failure, unknown) => outcomes.push([failure.kind, unknown]));
  await settle();
  sent[0].reject({kind: 'invalid'});
  await settle();
  assert.deepEqual(outcomes, [['invalid', false]]);
  assert.equal(select.value, 'O');
  submit({group: 'B'}, select, () => outcomes.push('accepted'), () => {});
  await settle();
  sent[1].resolve('stored');
  await settle();
  assert.equal(outcomes[1], 'accepted');
});

/** Just enough of a page for the clinic message banner: elements found by a class, an attribute or neither hidden. */
function bannerPage() {
  const node = (tag) => ({
    tag, className: '', hidden: false, attributes: {}, childNodes: [], textContent: '', listeners: {},
    get firstChild() { return this.childNodes[0] || null; },
    setAttribute(name, value) { this.attributes[name] = value; },
    getAttribute(name) { return name in this.attributes ? this.attributes[name] : null; },
    appendChild(child) { this.childNodes.push(child); return child; },
    removeChild(child) { this.childNodes.splice(this.childNodes.indexOf(child), 1); },
    addEventListener(type, run) { this.listeners[type] = run; },
    querySelectorAll(selector) {
      const [, name, rest] = /^\.([\w-]+)(.*)$/.exec(selector);
      return this.childNodes.flatMap((child) => [child, ...(child.querySelectorAll ? child.querySelectorAll(selector) : [])])
        .filter((child) => child.className && child.className.split(' ').includes(name)
          && (rest !== '[data-dismiss-key]' || child.getAttribute('data-dismiss-key') !== null)
          && (rest !== ':not([hidden])' || !child.hidden));
    },
    querySelector(selector) { return this.querySelectorAll(selector)[0] || null; }
  });
  const banner = node('div');
  return {banner, doc: {getElementById: () => banner, createElement: node, createTextNode: (text) => ({textContent: text})}};
}

test('a dismissed clinic message stays away when another arrives, in a browser that refuses session storage', (t) => {
  // Made here, not taken from the runtime: Node 22 has no session storage and Node 25 has one.
  const own = Object.getOwnPropertyDescriptor(globalThis, 'sessionStorage');
  Object.defineProperty(globalThis, 'sessionStorage', {configurable: true, get() { throw new Error('refused'); }});
  t.after(() => {
    if (own) Object.defineProperty(globalThis, 'sessionStorage', own);
    else delete globalThis.sessionStorage;
  });
  const {banner, doc} = bannerPage();
  const messages = toolbar.installClinicMessages(doc, (key, fallback) => fallback);
  const first = {dismissKey: 'one', text: 'FAKE flu clinic on Friday'};
  const second = {dismissKey: 'two', text: 'FAKE network work tonight'};
  const visible = () => banner.querySelectorAll('.clinic-message-item:not([hidden])').map((item) => item.getAttribute('data-dismiss-key'));

  messages.show({messages: [first], failed: false});
  assert.deepEqual([visible(), banner.hidden], [['one'], false]);
  banner.querySelector('.clinic-msg-dismiss-btn').listeners.click();
  assert.deepEqual([visible(), banner.hidden], [[], true]);
  messages.show({messages: [first, second], failed: false});
  assert.deepEqual([visible(), banner.hidden], [['two'], false]);
});
