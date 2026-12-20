/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

const assert = require('node:assert/strict');

// Exercise actual DOM measurements. Column counts alone do not determine where a browser wraps.
async function checkWrappedAnswers(page, fields) {
  const result = await page.evaluate(spec => {
    const keys = ['c_birthRemarks', 'p1_pConcern2w'];
    const other = 'p1_pConcern1w';
    const form = document.createElement('form');
    document.body.append(form);
    const context = {sparse: true, physicalWrap: keys};
    const model = {context, fields: new Map(Object.entries(spec)), groups: new Map()};
    const view = new FormView(model, {});
    for (const key of [...keys, other]) form.append(view.control(key));
    const state = new NativeChanges(view, {}, () => {});
    const input = view.inputs.get(keys[0]);
    input.value = 'Stored\noriginal';
    const initial = Object.keys(state.snapshot().patch);
    const soft = view.inputs.get(other);
    soft.value = 'A long unwrapped line '.repeat(3);
    state.mark(other);
    const unrelated = state.snapshot().patch;
    const results = [];
    for (const key of keys) {
      const item = view.inputs.get(key);
      const reference = document.createElement('form');
      const original = item.cloneNode();
      original.removeAttribute('id');
      original.name = key;
      original.setAttribute('wrap', 'physical');
      reference.append(original);
      document.body.append(reference);
      for (const width of ['', '140px', '265px']) {
        original.style.width = item.style.width = width;
        for (const line of ['Reviewed after import', 'Already\nseparate', 'Été and measured text '.repeat(3), '']) {
          item.value = original.value = line;
          state.mark(key);
          const expected = new FormData(reference).get(key).replaceAll('\n', '\r\n');
          const saved = state.snapshot().patch[key];
          results.push({key, width, line, saved, expected, unchanged: item.value === line});
        }
      }
      reference.remove();
    }
    const refused = [];
    for (const invalid of [[], [keys[0], keys[0]], ['missing']]) {
      context.physicalWrap = invalid;
      try {
        new NativeChanges(view, {}, () => {});
      } catch (error) {
        refused.push(error.message);
      }
    }
    input.disabled = true;
    try {
      state.snapshot();
    } catch (error) {
      refused.push(error.message);
    }
    const names = [...new FormData(form).keys()];
    const anonymous = [...view.inputs.values()].every(node => !node.hasAttribute('name'));
    form.remove();
    return {initial, unrelated, results, names, anonymous, refused};
  }, fields);
  assert.deepEqual(result.initial, []);
  assert.deepEqual(result.unrelated, {p1_pConcern1w: 'A long unwrapped line '.repeat(3)});
  assert.equal(result.results.length, 24);
  assert.equal(result.results[0].saved, 'Reviewed after \r\nimport');
  for (const test of result.results) {
    assert.equal(test.saved, test.expected, test.key + ' at ' + test.width);
    assert(test.unchanged);
  }
  assert.deepEqual(result.names, []);
  assert(result.anonymous);
  assert.deepEqual(result.refused, ['Invalid wrapped answer configuration', 'Invalid wrapped answer',
    'Invalid wrapped answer', 'Cannot read the changed answer']);
}

async function checkCombinedGuide(page) {
  const result = await page.evaluate(() => {
    const labels = ['Growth Chart Available', 'Growth Chart Avail', 'Growth Chart Avail', 'Growth Chart Avail'];
    const context = {graphs: [{label: 'Graph', urlKey: 'lengthUrl'}]};
    const spec = {mode: 'spread', graphLinks: ['Graph'], graphSides: labels.map(() => ['top', 'bottom']),
      bannerWidth: '820', bannerHeight: '53', trailingNodes: 0};
    context.geometry = {navigation: spec};
    let clicks = 0;
    const view = new FormView({context, banner: true, definition: {actions: []}}, {linkedChart: () => clicks++});
    view.geometry = {layout: context.geometry};
    view.image = () => document.createElement('img');
    const sheet = document.createElement('main');
    sheet.style.display = 'flex';
    document.body.append(sheet);
    for (const label of labels) {
      const panel = document.createElement('section');
      panel.style.minWidth = '820px';
      sheet.append(panel);
      view.panels.push(panel);
    }
    const tabs = document.createElement('nav');
    NativeNavigation.guideLinks(view, sheet, tabs, spec);
    const unlinked = [...sheet.querySelectorAll('tr')].every(row =>
      row.cells.length === 2 && !row.cells[1].classList.contains('text-nowrap'));
    for (const panel of view.panels) panel.replaceChildren();
    context.linkedChartUrl = '/carlos/form/forwardshortcutname?formname=Growth%200-36m&demographic_no=555005';
    context.linkedChartLabels = labels;
    NativeNavigation.guideLinks(view, sheet, tabs, spec);
    const landed = [];
    for (const [index, panel] of view.panels.entries()) {
      NativeNavigation.openSpreadPanel(view, index + 1);
      const left = panel.getBoundingClientRect().left;
      landed.push(left >= -1 && left < innerWidth && panel.getBoundingClientRect().right <= innerWidth + 1);
    }
    const shortcuts = [...sheet.querySelectorAll('tr')].map(row => {
      const button = row.cells[1].querySelector('button');
      button.click();
      const nowrap = [row.cells[1], row.cells[2]].every(cell => cell.classList.contains('text-nowrap'));
      return [button.textContent, row.cells[2].textContent, nowrap];
    });
    const refused = [];
    for (const invalid of [0, 5, '2']) {
      try {
        NativeNavigation.openSpreadPanel(view, invalid);
      } catch (error) {
        refused.push(error.message);
      }
    }
    sheet.remove();
    return {clicks, shortcuts, unlinked, landed, refused};
  });
  assert(result.unlinked);
  assert.deepEqual(result.landed, [true, true, true, true]);
  assert.deepEqual(result.refused, Array(3).fill('Invalid combined guide panel'));
  assert.equal(result.clicks, 8);
  assert.deepEqual(result.shortcuts, Array.from({length: 8}, (_, i) =>
    [i < 2 ? 'Growth Chart Available' : 'Growth Chart Avail', 'Graph', true]));
}

module.exports = {checkWrappedAnswers, checkCombinedGuide};
