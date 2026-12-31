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
const VALUES = {
  'request.getContextPath()': '/carlos',
  curUser_no: '999998',
  startHour: '8',
  endHour: '18',
  everyMin: '15',
  'eformIds.toString()': '&eformId=3&eformId=4',
  'ectFormNames.toString()': '&encounterFormName=FAKE%20form',
};

function functionOfPage(source, name) {
  const start = source.indexOf(`function ${name}(`);
  assert.notEqual(start, -1, `${name} is not on the page`);
  let depth = 0;
  for (let i = source.indexOf('{', start); i < source.length; i++) {
    if (source[i] === '{') depth++;
    if (source[i] === '}' && --depth === 0) return source.slice(start, i + 1);
  }
  throw new Error(`${name} does not end`);
}

function choose(group) {
  const page = fs.readFileSync(PAGE, 'utf8')
    .replaceAll('${carlos:forJavaScript(pageContext.request.contextPath)}', '/carlos');
  const script = (functionOfPage(page, 'postViaFormPopup') + functionOfPage(page, 'selectprovider'))
    .replace(/<%=\s*(.*?)\s*%>/g, (tag, name) => VALUES[name] ?? assert.fail(`no value for ${tag}`));
  const sent = [];
  const popup = {};
  const sandbox = {
    window: { open: () => popup },
    carlosPostForm: (address, fields, options) => sent.push({ address, fields: [...fields].map(f => [...f]), options }),
  };
  vm.runInNewContext(`${script}\nglobalThis.choose = selectprovider;`, sandbox);
  sandbox.choose({ selectedIndex: 0, options: [{ value: `_grp_${group}` }] });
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
