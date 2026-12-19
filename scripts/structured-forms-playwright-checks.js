#!/usr/bin/env node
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

// Local synthetic fixture. No running application, database, credentials or clinical content required.
const assert = require('node:assert/strict');
const {join, resolve} = require('node:path');
const {launchBrowser, runCheck} = require('./lib/playwright-harness');
const root = resolve(__dirname, '../src/main/webapp/js/native-forms');
const fixture = require('../src/test/resources/io/github/carlos_emr/carlos/form/structured/layout-features.json');
const Definition = require(join(root, 'definition.js'));
const png = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';

function parserChecks() {
  const model = Definition.load(fixture);
  assert.equal(model.fields.size, 10);
  assert.equal(model.mirrors.size, 2);
  assert.equal(model.resets.size, 1);
  assert.deepEqual([...model.imageKeys], ['assets/scale.png']);
  const bad = [
    d => {d.fields.date.dateFormat = 'MM/dd/yyyy';},
    d => {d.fields.date.minYear = 3101;},
    d => {delete d.fields.date.maxYear;},
    d => {delete d.fields.today.doubleClick;},
    d => {d.pages[1].completion.minimumTexts = 1;},
    d => {d.pages[1].completion.minimumChecks = 2;},
    d => {d.pages[1].completion.expectedTextKeys = ['note'];},
    d => {d.pages[1].items.push({...d.pages[1].items[0]});},
    d => {d.pages[1].items[0].readOnly = false;},
    d => {d.pages[1].items[0].rows = 0;},
    d => {d.pages[1].items[0].size = 7;},
    d => {d.pages[1].items[0] = {kind: 'mirror', key: 'a'};},
    d => {d.pages[0].items.unshift({kind: 'mirror', key: 'note'});},
    d => {d.pages[0].items.at(-1).keys = ['a', 'c'];},
    d => {d.pages[0].items.at(-1).keys = ['a', 'b', 'a'];},
    d => {d.pages[0].items.at(-1).keys = ['other'];},
    d => {d.pages[0].items.at(-1).keys = ['missing'];},
    d => {d.pages[0].items.at(-1).value = ' ';},
    d => {d.pages[0].items.at(-1).target = 'date';},
    d => {d.pages[2].items[0].asset = 'assets/../other.png';},
    d => {d.pages[2].items[0].asset = 'assets/scale.svg';},
    d => {d.pages[2].items[0].asset = 'https://example.invalid/scale.png';},
    d => {delete d.pages[2].items[0].alt;}
  ];
  for (const mutate of bad) {
    const copy = structuredClone(fixture);
    mutate(copy);
    assert.throws(() => Definition.load(copy), mutate.toString());
  }
  const withStatus = structuredClone(fixture);
  withStatus.fields.status = {type: 'select', page: 1, options: [['', ''], ['done', 'Done']]};
  withStatus.pages[0].items.push({kind: 'field', key: 'status'});
  assert.equal(Definition.load(withStatus).fields.get('status').options[0][0], '');
  for (const options of [[['', 'Done']], [['done', '']], [['done', 'Done'], ['', '']], [['', ''], ['', '']]]) {
    withStatus.fields.status.options = options;
    assert.throws(() => Definition.load(withStatus));
  }
  const {date} = fixture.fields;
  for (const [raw, iso] of [['1900/1/01', '1900-01-01'], ['2024/2/29', '2024-02-29'], ['3100/12/31', '3100-12-31']]) {
    assert.equal(Definition.calendarDate(raw, date), iso);
    assert.equal(Definition.formatDate(iso, date), iso.replaceAll('-', '/'));
  }
  for (const raw of ['1900/2/29', '2024/13/1', '0000/01/01', '2024-02-29', '29/02/2024', '1899/12/31', '3101/01/01']) {
    assert.equal(Definition.calendarDate(raw, date), '');
  }
  assert.equal(Definition.calendarDate('29/2/2024'), '2024-02-29');
  assert.equal(Definition.complete(model, {note: 'One', a: true, c: true}), false);
  assert.equal(Definition.complete(model, {note: 'One', a: true, b: true, other: true}), false);
  assert.equal(Definition.complete(model, {note: 'One', a: true, other: true}), true);
  console.log('PASS 23 malformed layouts, date bounds, field formats and independent completion checks');
}

const initial = {name: 'Synthetic', note: 'One', date: '2024/2/29', today: '29/02/2024', weight: '9',
  a: true, b: false, c: true, d: false, other: true};

async function viewChecks(browser) {
  const page = await browser.newPage();
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  page.on('request', request => errors.push('Unexpected network request ' + request.resourceType()));
  await page.setContent('<nav id="pages"></nav><div id="warnings"></div><form id="sheet"></form>');
  await page.addStyleTag({path: join(root, '../../css/native-forms/screen.css')});
  for (const name of ['definition', 'view', 'rehab']) await page.addScriptTag({path: join(root, name + '.js')});
  const numericCases = [
    ['0', 'integer', true], ['-2147483648', 'integer', true], ['2147483648', 'integer', false],
    ['1.00000000000000001', 'integer', false], ['2.5', 'integer', false],
    ['0.0000001', 'double', true], ['12.5000', 'double', true], ['1.0000000000000001', 'double', false]
  ];
  const actual = await page.evaluate(cases => cases.map(([value, type]) => NativeRehab.fitsStorage(value, type)), numericCases);
  assert.deepEqual(actual, numericCases.map(([, , valid]) => valid));
  await page.evaluate(({fixture, png, initial}) => {
    const model = {...Definition.load(fixture), images: {'assets/scale.png': png}};
    const changes = [];
    const view = new FormView(model, {
      change: key => changes.push([key, view.read(key)]),
      reset: keys => changes.push([...keys])
    });
    view.build(false);
    view.refresh(initial);
    view.warnings([], new Set());
    window.test = {view, model, initial, changes};
  }, {fixture, png, initial});
  await page.locator('.form-asset').evaluate(img => img.decode());
  assert.equal(await page.locator('.form-asset').getAttribute('alt'), 'Example scale');
  assert.equal(await page.locator('#sheet [name]').count(), 10);
  await page.getByRole('button', {name: 'All', exact: true}).click();
  const note = page.locator('#item-note');
  const copy = page.locator('#mirror-2-note');
  assert.equal(await note.getAttribute('rows'), '2');
  assert.equal(await copy.getAttribute('rows'), '3');
  assert.equal(await copy.getAttribute('maxlength'), '56');
  assert.equal(await page.locator('#mirror-2-name').isEditable(), false);
  assert.equal(await copy.inputValue(), 'One');
  const literal = "Two\n</textarea><img alt='inert'>";
  await copy.fill(literal);
  assert.equal(await note.inputValue(), literal);
  assert.deepEqual(await page.evaluate(() => new FormData(document.querySelector('#sheet')).getAll('note')), [literal]);
  assert.deepEqual(await page.evaluate(() => test.changes.at(-1)), ['note', literal]);
  await note.fill('Three');
  assert.equal(await copy.inputValue(), 'Three');
  assert.equal(await page.locator('img').count(), 1);
  await page.locator('.group-reset').click();
  assert.deepEqual(await page.evaluate(() => test.changes.slice(-2)), [['note', 'Three'], ['a', 'b', 'c', 'd']]);
  await page.evaluate(() => test.view.warnings([
    {keys: ['note'], reason: 'NULL', editable: true},
    {keys: ['c', 'd'], reason: 'Conflicting', editable: true}
  ], new Set()));
  assert(await note.isDisabled() && await copy.isDisabled());
  assert.equal(await copy.getAttribute('aria-describedby'), 'warning-note');
  assert(await page.locator('.group-reset').isDisabled());
  await page.evaluate(() => test.view.warnings([], new Set()));
  assert(await note.isEditable() && await copy.isEditable());
  assert(await page.locator('.group-reset').isEnabled());
  await page.emulateMedia({media: 'print'});
  assert(await page.locator('.group-reset').isHidden());
  await page.emulateMedia({media: 'screen'});
  await page.evaluate(() => {
    test.view.build(true);
    test.view.refresh(test.initial);
    test.view.warnings([], new Set());
  });
  assert(await note.isDisabled() && await copy.isDisabled());
  assert(await page.locator('.group-reset').isDisabled());
  assert.equal(await page.locator('[data-action="save"]').count(), 0);
  assert.equal(await page.locator('.date-tool:enabled').count(), 0);
  for (const source of [null, 'https://example.invalid/scale.png', 'data:text/html;base64,Zm9v']) {
    await assert.rejects(page.evaluate(source => {
      test.model.images['assets/scale.png'] = source;
      test.view.build(true);
    }, source), /image unavailable/);
  }
  // A corrupt PNG can be rejected asynchronously by the browser after build() succeeded.
  await page.evaluate(() => {
    test.model.images['assets/scale.png'] = 'data:image/png;base64,iVBORw0KGgo=';
    test.view.build(false);
  });
  const alert = page.getByRole('alert');
  await alert.waitFor({state: 'visible'});
  assert.match(await alert.textContent(), /Saving is blocked/);
  assert(await page.locator('#sheet').evaluate(sheet => sheet.inert));
  assert.deepEqual(errors, []);
  await page.close();
  console.log('PASS one submitted answer, synchronized repeated controls, button scope, historical locks, images and print');
}

// Inspect the centre of the rendered checkbox. Its border and PDF text alone
// cannot prove that a checked historical answer survives grayscale printing.
async function printMarkChecks(browser) {
  const page = await browser.newPage({deviceScaleFactor: 1});
  await page.setContent('<!doctype html><div class="legacy"><div class="cf-assessment">' +
    '<input type="checkbox" disabled checked><input type="checkbox" disabled>' +
    '<input type="checkbox" checked><input type="checkbox"></div></div>');
  await page.addStyleTag({path: join(root, '../../css/native-forms/screen.css')});
  await page.emulateMedia({media: 'print'});
  for (const box of await page.locator('input').all()) {
    const png = await box.screenshot();
    const dark = await page.evaluate(async encoded => {
      const image = new Image();
      image.src = 'data:image/png;base64,' + encoded;
      await image.decode();
      const canvas = document.createElement('canvas');
      canvas.width = image.width;
      canvas.height = image.height;
      const context = canvas.getContext('2d');
      context.drawImage(image, 0, 0);
      const pixels = context.getImageData(2, 2, image.width - 4, image.height - 4).data;
      let total = 0;
      for (let i = 0; i < pixels.length; i += 4) {
        if (pixels[i] + pixels[i + 1] + pixels[i + 2] < 300 && pixels[i + 3] > 200) total++;
      }
      return total;
    }, png.toString('base64'));
    if (await box.isChecked()) assert(dark >= 5, 'Printed checkmark is missing or faint');
    else assert.equal(dark, 0, 'Unchecked answer printed with a mark');
  }
  await page.close();
  console.log('PASS printed checked and blank answers in editable and historical modes');
}

// Exercise the original attachment window when a site still uses the legacy route.
async function legacyImportChecks(browser) {
  const web = resolve(root, '../..');
  const original = require('node:fs').readFileSync(join(web, 'WEB-INF/jsp/form/formBCAR2020Attachments.jsp'), 'utf8');
  assert.doesNotMatch(original, /listNotes\(|request\.getParameter\("provider_no"\)/);
  const imports = original.match(/function getClinicalData\([\s\S]*?(?=<\/script>)/)[0]
    .replace(/\$\{\s*pageContext\.request\.contextPath\s*}/, '');
  const sections = [...original.matchAll(/importFromEnct\('([A-Za-z]+)',document\.forms\[0\]/g)].map(m => m[1]);
  assert.equal(sections.length, 6);
  const page = await browser.newPage();
  const alerts = [], requests = [];
  page.on('dialog', async d => { alerts.push(d.message()); await d.accept(); });
  await page.route('**/*', async route => {
    if (route.request().url() === 'http://fixture.invalid/form') return route.fulfill({contentType: 'text/html',
      body: '<!doctype html><form><input id="demographicNo" value="42" data-single-line="true"><textarea>Original</textarea></form>'});
    assert.equal(route.request().url(), 'http://fixture.invalid/oscarConsultationRequest/consultationClinicalData');
    const params = new URLSearchParams(route.request().postData());
    assert.equal(params.get('demographicNo'), '42');
    assert.equal(params.get('method'), 'fetchIssueNote');
    const type = params.get('issueType');
    requests.push(type);
    if (requests.length === 7) return route.fulfill({status: 403});
    const note = requests.length === 8 ? 'é'.repeat(32768) : type + '\r\n  Detail';
    return route.fulfill({json: {noteType: type, note}});
  });
  await page.goto('http://fixture.invalid/form');
  await page.addScriptTag({path: join(web, 'library/jquery/jquery-3.7.1.min.js')});
  await page.addScriptTag({content: imports});
  const invoke = async section => {
    await page.evaluate(name => importFromEnct(name, document.querySelector('textarea')), section);
    await page.waitForFunction(() => window.jQuery.active === 0);
  };
  for (const section of sections) await invoke(section);
  assert.deepEqual(requests, ['OMEDS', 'SOCHISTORY', 'FAMHISTORY', 'MEDHISTORY', 'CONCERNS', 'REMINDERS']);
  const expected = ['Original', ...requests.map(type => type + ' Detail')].join('\n');
  assert.equal(await page.locator('textarea').inputValue(), expected);
  await invoke(sections[0]);
  await invoke(sections[1]);
  assert.equal(await page.locator('textarea').inputValue(), expected);
  assert.match(alerts[0], /could not be imported/);
  assert.match(alerts[1], /exceed the field size/);
  await page.close();
  console.log('PASS legacy attachment imports check the selected section and preserve earlier notes on errors');
}

if (require.main === module) {
  let browser;
  runCheck({
    name: 'structured-forms',
    async run({throwIfCancelled}) {
      parserChecks();
      throwIfCancelled();
      browser = await launchBrowser({chromePath: process.env.CHROME_PATH});
      for (const check of [viewChecks, printMarkChecks, legacyImportChecks, require('./lib/native-form-browser-checks.cjs')]) {
        throwIfCancelled();
        await check(browser);
      }
    },
    cleanup: () => browser?.close()
  });
}
