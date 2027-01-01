/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';

// Runs the two functions of the month sheet that save the chosen group, and reads the form they send.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const PAGE = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp');
const SCRIPT = path.join(__dirname, '../src/main/webapp/js/provider/appointmentMonth.js');
const SETTINGS = {
  updatePreferenceUrl: '/carlos/provider/ViewProviderUpdatePreference',
  curUserNo: '999998',
  startHour: 8,
  endHour: 18,
  everyMin: 15,
  eformIds: ['3', '4'],
  encounterFormNames: ['FAKE form'],
};

function choose(group) {
  const page = fs.readFileSync(PAGE, 'utf8');
  assert.match(page, /<carlos:script src="\/js\/provider\/appointmentMonth\.js"/);
  assert.match(page, /data-start="provider\.appointmentMonth" data-settings="\$\{carlos:forJsonAttribute\(page\.settings\)\}"/);
  assert.match(page, /<select name="provider_no" data-on-change="month\.selectProvider"/);
  const script = fs.readFileSync(SCRIPT, 'utf8');
  const sent = [];
  const popup = {};
  const starters = {};
  const actions = {};
  const windowObj = {
    open: () => popup,
    setTimeout: () => 0,
  };
  const sandbox = {
    window: windowObj,
    self: { location: { href: '/carlos/provider/providercontrol?displaymode=month' } },
    document: { getElementById: () => null, addEventListener() {} },
    carlosPage: {
      start(name, fn) { starters[name] = fn; },
      on(event, map) { actions[event] = { ...(actions[event] || {}), ...map }; },
      get: () => Promise.resolve({ text: () => Promise.resolve('') }),
    },
    carlosPostForm: (address, fields, options) => sent.push({ address, fields: [...fields].map(f => [...f]), options }),
  };
  vm.runInNewContext(script, sandbox);
  starters['provider.appointmentMonth']({ dataset: { settings: JSON.stringify(SETTINGS) } });
  actions.change['month.selectProvider']({ selectedIndex: 0, options: [{ value: `_grp_${group}` }] });
  assert.equal(sent.length, 1);
  assert.equal(sent[0].options.popup, popup);
  return sent[0];
}

test('the chosen group is sent once, in the form alone', () => {
  const { address, fields } = choose('FAKE Group');

  assert.doesNotMatch(address, /\?/);
  assert.deepEqual(fields.filter(([name]) => name === 'mygroup_no'), [['mygroup_no', 'FAKE Group']]);
  assert.deepEqual(fields.filter(([name]) => name === 'eformId'), [['eformId', '3'], ['eformId', '4']]);
  assert.deepEqual(fields.filter(([name]) => name === 'encounterFormName'), [['encounterFormName', 'FAKE form']]);
});

for (const group of ['FAKE A&B', '100% FAKE', 'FAKE #1', 'FAKE+1']) {
  test(`a group can be chosen whose name is ${group}`, () => {
    const { fields } = choose(group);

    assert.deepEqual(fields.filter(([name]) => name === 'mygroup_no'), [['mygroup_no', group]]);
    assert.equal(fields.some(([name]) => name === 'B'), false);
  });
}
