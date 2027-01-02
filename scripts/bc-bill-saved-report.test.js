/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

// The report to WorkSafeBC is saved in its own window. The bill then chooses it, as it did when that window called replaceWCB().
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const PAGES = path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/billing/CA/BC');
const SCRIPTS = path.join(__dirname, '../src/main/webapp/js/billing/CA/BC');

const PAGE_CONFIG = {
  'billingBC.jsp': {
    script: 'billingBC.js',
    startAction: 'billing.bc.form',
    dataset: {ctx: '/carlos', patientNo: '42'},
  },
  'adjustBill.jsp': {
    script: 'adjustBill.js',
    startAction: 'billing.bc.adjustBill.init',
    dataset: {contextPath: '/carlos', demoNo: '42'},
  },
};

function escapeRegExp(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/** The functions of the page itself, with the list of reports of patient 42 on the screen. */
function bill(name, reports = 1) {
  const cfg = PAGE_CONFIG[name];
  const jsp = fs.readFileSync(path.join(PAGES, name), 'utf8');
  assert.match(jsp, new RegExp(`<carlos:script\\s+src="/js/billing/CA/BC/${escapeRegExp(cfg.script)}"`),
    `${name} loads ${cfg.script}`);
  assert.ok(jsp.includes(`data-start="${cfg.startAction}"`),
    `${name} starts ${cfg.startAction}`);
  const script = fs.readFileSync(path.join(SCRIPTS, cfg.script), 'utf8');
  const calls = [], window = new EventTarget(), startHandlers = {};
  const jq = {attr: () => jq, on: () => jq, validate: () => jq};
  window.oscarLog = () => {};
  window.focus = () => {};
  window.close = () => {};
  window.jQuery = () => jq;
  window.CarlosAjax = {updater: (...call) => calls.push(call)};
  window.carlosPage = {
    load: (target, fullUrl) => {
      const cut = fullUrl.indexOf('&demographicNo=');
      assert.ok(cut > 0, `expected demographicNo parameter in ${fullUrl}`);
      calls.push([target.id, fullUrl.slice(0, cut), {parameters: fullUrl.slice(cut + 1)}]);
      return Promise.resolve();
    },
  };
  const carlosPage = {
    start: (action, fn) => { startHandlers[action] = fn; },
    on() {},
  };
  vm.runInNewContext(script, {
    window, carlosPage, console, String, Math, encodeURIComponent,
    document: {getElementById: id => ({id, childElementCount: id === 'wcbForms' ? reports : 0}), forms: {}},
  });
  assert.equal(typeof startHandlers[cfg.startAction], 'function', `${cfg.script} registers ${cfg.startAction}`);
  startHandlers[cfg.startAction]({dataset: cfg.dataset});
  return {calls, saved: detail => window.dispatchEvent(new CustomEvent('carlos:form-saved', {detail}))};
}

for (const name of ['billingBC.jsp', 'adjustBill.jsp']) {
  test(name + ' chooses the report that was saved in its own window', () => {
    const {calls, saved} = bill(name);
    saved({form: 'bc-wcb', record: '7', demographicNo: 42});
    assert.equal(calls.length, 1);
    assert.deepEqual(calls[0].slice(0, 2), ['wcbForms', '/carlos/billing/CA/BC/ViewWcbForms?wcbid=7']);
    assert.match(calls[0][2].parameters, /^demographicNo=42&/);
  });

  test(name + ' leaves the bill alone when the saved record is not a report for it', () => {
    const {calls, saved} = bill(name);
    for (const detail of [{form: 'bc-wcb', record: '7', demographicNo: 43}, {form: 'visit-check', record: '7', demographicNo: 42},
      {form: 'bc-wcb', record: '7&demographicNo=43', demographicNo: 42}, {form: 'bc-wcb', record: null, demographicNo: 42}, {form: 'bc-wcb', record: '0', demographicNo: 42}, undefined]) saved(detail);
    const other = bill(name, 0);
    other.saved({form: 'bc-wcb', record: '7', demographicNo: 42});
    assert.deepEqual([...calls, ...other.calls], []);
  });
}
