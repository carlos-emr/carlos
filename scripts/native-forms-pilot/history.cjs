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
const {createHash} = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright');

// Chromium loads the actual detached script under SRI enforcement, with no route to a chart or network.
assert.equal(process.argv.length, 3, 'Pass the detached rehearsal directory');
const app = path.join(fs.realpathSync(process.argv[2]), 'application/src/main/webapp');
const js = '/js/native-forms/view.js';
const source = fs.readFileSync(path.join(app, js));
const expected = 'sha384-' + createHash('sha384').update(source).digest('base64');
for (const name of ['native.jsp', 'specialized.jsp']) {
  const jsp = fs.readFileSync(path.join(app, 'WEB-INF/jsp/form/structured', name), 'utf8');
  assert(jsp.includes(js + '" integrity="' + expected + '"'));
}

async function main() {
  const browser = await chromium.launch({headless: true, executablePath: process.env.CHROMIUM});
  const failures = [];
  try {
    const page = await browser.newPage({serviceWorkers: 'block'});
    page.on('pageerror', error => failures.push(error.message));
    page.on('console', message => {
      if (message.type() === 'error') failures.push(message.text());
    });
    const origin = 'https://detached.invalid';
    await page.route('**/*', async route => {
      const request = route.request();
      if (request.url() === origin + js) {
        return route.fulfill({body: source, contentType: 'application/javascript'});
      }
      if (request.url() === origin + '/') {
        const body = '<!doctype html><meta charset="utf-8"><aside id="warnings" hidden></aside>' +
          '<script defer src="' + js + '" integrity="' + expected + '"></script>';
        return route.fulfill({body, contentType: 'text/html'});
      }
      failures.push('Unexpected request');
      return route.abort();
    });
    await page.goto(origin);
    const result = await page.evaluate(() => {
      const model = {context: {}};
      const view = new FormView(model, {});
      const render = () => view.warnings([], new Set());
      const panel = document.getElementById('warnings');
      render();
      const hidden = panel.hidden;
      const answers = Array.from({length: 288}, (_, index) => ({
        key: 'source_' + index,
        topic: index === 0 ? '<b>Original topic</b>' : '',
        value: ['No recorded value', 'Not selected (0)', 'Selected (1)'][index % 3]
      }));
      model.context.historicalAnswers = answers;
      render();
      const summary = panel.querySelector('summary');
      const visible = !panel.hidden;
      summary.click();
      render();
      const expanded = panel.querySelector('details').open;
      const all = [...panel.querySelectorAll('code')].map(node => node.textContent);
      const values = [...panel.querySelectorAll('dd')].map(node => node.textContent);
      const intact = all.length === answers.length && values.length === answers.length &&
        answers.every((entry, i) => entry.key === all[i] && entry.value === values[i]);
      const literal = panel.textContent.includes('<b>Original topic</b>') &&
        !panel.querySelector('b, input, textarea, select, button');
      let refused = 0;
      for (const bad of [null, [], [answers[0], answers[0]], [{key: 'missing'}]]) {
        model.context.historicalAnswers = bad;
        try {
          render();
        } catch (error) {
          if (!error.message.startsWith('Invalid historical answer')) throw error;
          refused++;
        }
      }
      delete model.context.historicalAnswers;
      render();
      return {hidden, visible, expanded, intact, literal, refused, reset: panel.hidden && !panel.childElementCount};
    });
    assert.deepEqual(result, {hidden: true, visible: true, expanded: true, intact: true, literal: true, refused: 4, reset: true});
    assert.deepEqual(failures, []);
    console.log('Passed detached history disclosure, 288 read-only flags, four refusal cases and both host integrity checks.');
  } finally {
    await browser.close();
  }
}

main().catch(error => {
  console.error(error.message);
  process.exitCode = 1;
});
