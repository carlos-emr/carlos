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
const {checkWrappedAnswers, checkCombinedGuide} = require('./presentation.cjs');

// Chromium loads the actual detached script under SRI enforcement, with no route to a chart or network.
assert.equal(process.argv.length, 3, 'Pass the detached rehearsal directory');
const run = fs.realpathSync(process.argv[2]);
const app = path.join(run, 'application/src/main/webapp');
const sources = new Map();
const versions = new Map([['native', '?v=5'], ['tools', '?v=2']]);
for (const file of ['view', 'navigation', 'changes', 'tools', 'native']) {
  const js = '/js/native-forms/' + file + '.js';
  const url = js + (versions.get(file) ?? '');
  const source = fs.readFileSync(path.join(app, js));
  const expected = 'sha384-' + createHash('sha384').update(source).digest('base64');
  for (const name of (file === 'native' ? ['native.jsp'] : ['native.jsp', 'specialized.jsp'])) {
    const jsp = fs.readFileSync(path.join(app, 'WEB-INF/jsp/form/structured', name), 'utf8');
    assert.equal(jsp.split(js).length, 2, 'Expected one ' + js + ' in ' + name);
    assert(jsp.includes(url + '" integrity="' + expected + '"'), 'Unexpected URL or pin for ' + js + ' in ' + name);
  }
  // The full entry point requires the installed editor. Check its pin here, run it in acceptance.cjs.
  if (file !== 'native') sources.set(url, {source, expected});
}

// Derive the historical order independently from the licensed inventory. Never copy its wording into CARLOS.
function bcFlags() {
  const folder = path.join(run, 'stage/rourke-2009');
  const manifest = fs.readFileSync(path.join(folder, 'manifest.json'));
  const catalog = JSON.parse(fs.readFileSync(path.join(run, 'catalog.json')));
  assert.equal(createHash('sha256').update(manifest).digest('hex'), catalog.releases[0].active);
  const hashes = JSON.parse(manifest).sha256;
  function asset(name) {
    const bytes = fs.readFileSync(path.join(folder, name));
    assert.equal(createHash('sha256').update(bytes).digest('hex'), hashes[name]);
    return JSON.parse(bytes);
  }
  const storage = asset('assets/storage.json');
  const headings = asset('assets/continuation-labels.json');
  const fields = profile => storage.variants[storage.profiles[profile].formRourke2009].columns.map(row => row[0]);
  const current = new Set(fields('carlos-on'));
  const original = fields('oscar19-5040-bc');
  const fieldsOnlyInBc = original.filter(key => !current.has(key));
  assert.equal(current.size, 1227);
  assert.equal(original.length, 813);
  assert.equal(fieldsOnlyInBc.length, 288);
  const entries = fieldsOnlyInBc.map(key => {
    if (!key.endsWith('No')) return {key, topic: ''};
    const stem = key.slice(0, -2);
    assert(current.has(stem + 'Ok') && original.includes(stem + 'Ok'));
    const topic = headings[stem + 'NotDiscussed'];
    assert(typeof topic === 'string' && topic.trim());
    return {key, topic};
  });
  assert.equal(entries.filter(entry => !entry.topic).length, 9);
  return entries;
}

async function checkBcDisclosure(page) {
  const intact = await page.evaluate(entries => {
    const model = {context: {}};
    const view = new FormView(model, {});
    const panel = document.getElementById('warnings');
    const states = ['No recorded value', 'Not selected (0)', 'Selected (1)', 'Unrecognized stored value (7)'];
    const positions = new Map(entries.map(row => row.key).sort().map((key, i) => [key, i]));
    for (let shift = 0; shift < states.length; ++shift) {
      const rows = entries.map(entry => ({...entry, value: states[(positions.get(entry.key) + shift) % states.length]}));
      model.context.historicalAnswers = rows;
      view.warnings([], new Set());
      const headers = panel.querySelectorAll('dt');
      const values = panel.querySelectorAll('dd');
      if (headers.length !== rows.length || values.length !== rows.length ||
          panel.querySelector('input, textarea, select, button, [contenteditable]')) return false;
      if (!rows.every((entry, i) => headers[i].textContent === entry.topic + entry.key &&
          headers[i].querySelector('code')?.textContent === entry.key && values[i].textContent === entry.value)) {
        return false;
      }
    }
    delete model.context.historicalAnswers;
    view.warnings([], new Set());
    return panel.hidden && !panel.childElementCount;
  }, bcFlags());
  assert(intact, 'Mismatch between source-only keys, topics, or read-only states');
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
      const {pathname, search} = new URL(request.url());
      const js = pathname + search;
      if (request.url() === origin + js && sources.has(js)) {
        const {source} = sources.get(js);
        return route.fulfill({body: source, contentType: 'application/javascript'});
      }
      if (request.url() === origin + '/') {
        const body = '<!doctype html><meta charset="utf-8"><aside id="warnings" hidden></aside>' +
          [...sources].map(([url, {expected}]) =>
            '<script defer src="' + url + '" integrity="' + expected + '"></script>').join('');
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
    await checkBcDisclosure(page);
    const form = JSON.parse(fs.readFileSync(path.join(run, 'stage/rourke-2009/form.json'), 'utf8'));
    await checkWrappedAnswers(page, form.fields);
    await checkCombinedGuide(page);
    assert.deepEqual(failures, []);
    console.log('Passed 288 BC flags in four states, nine unresolved topics, four refusal cases and both host integrity checks.');
    console.log('Passed 24 physical wrap comparisons, anonymous sparse controls, eight conditional shortcuts and four panel aliases.');
  } finally {
    await browser.close();
  }
}

main().catch(error => {
  console.error(error.message);
  process.exitCode = 1;
});
