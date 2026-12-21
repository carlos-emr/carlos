/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// Run with node --test scripts/form-controls.browser.js. No installed application is needed.
'use strict';
const {test, before, after} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright');

const web = file => path.join(__dirname, '../src/main/webapp', file);
const read = file => fs.readFileSync(web(file), 'utf8');
const jsp = file => read('WEB-INF/jsp/' + file + '.jsp');
function fragment(source, start, end) {
  const from = source.indexOf(start);
  const to = source.indexOf(end, from);
  assert(from >= 0 && to > from, 'Missing source fragment ' + start);
  return source.slice(from, to);
}

let browser;
before(async () => { browser = await chromium.launch({executablePath: process.env.CHROMIUM_PATH}); });
after(async () => { await browser?.close(); });
async function fixture(t, html, closeScript) {
  const page = await browser.newPage({serviceWorkers: 'block'});
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  t.after(async () => {
    await page.close();
    assert.deepEqual(errors, []);
  });
  page.setDefaultTimeout(5000);
  const url = 'https://forms.example.test/fixture';
  await page.route('**/*', route => {
    const request = route.request();
    if (closeScript && request.resourceType() === 'script' && request.url() === 'https://forms.example.test/close.js') {
      return route.fulfill({contentType: 'application/javascript', body: closeScript});
    }
    return request.url() === url && request.isNavigationRequest()
      ? route.fulfill({contentType: 'text/html', body: html})
      : route.abort();
  });
  await page.goto(url);
  await page.addScriptTag({path: web('library/jquery/jquery-3.7.1.min.js')});
  return page;
}

test('eForm ZIP selection can be cleared and reselected', async t => {
  const source = jsp('eform/partials/import');
  const page = await fixture(t, fragment(source, '<input type="file"', '</form>'));
  await page.addScriptTag({content: fragment(source, '$(document).ready(function ()', '</script>')});
  await page.evaluate(() => new Promise(resolve => $(function () { resolve(); })));
  const file = {name: 'form.zip', mimeType: 'application/zip', buffer: Buffer.from('fixture')};
  for (const selected of [true, false, true]) {
    await page.setInputFiles('#zippedForm', selected ? [file] : []);
    assert.equal(await page.isEnabled('.upload'), selected);
    assert.equal(await page.locator('.upload.btn-success').count(), Number(selected));
  }
});

test('each BC-AR print dialog selects and clears all pages and attachments', async t => {
  const printScript = fragment(read('js/formBCAR2020Record.js'), 'function printSelectAll()', 'function dialogs(');
  for (const name of ['pg1', 'pg2', 'pg3', 'pg4', 'pg5', 'Attachments']) {
    const source = jsp('form/formBCAR2020' + name);
    const boxes = source.match(/<input type="checkbox"[^>]*id="print_[^>]+>/g);
    assert.equal(boxes.length, 7, name);
    const page = await fixture(t, boxes.join(''));
    await page.addScriptTag({content: printScript});
    await page.click('#print_all');
    assert.equal(await page.locator(':checked').count(), 7, name);
    await page.click('#print_pr4');
    assert.equal(await page.locator(':checked').count(), 6, name);
    await page.click('#print_all');
    assert.equal(await page.locator(':checked').count(), 0, name);
  }
});

test('a second Messenger alert replaces the first without clearing a draft', async t => {
  const page = await fixture(t, '<div id="msg-alert-container"></div><textarea>Draft</textarea>');
  await page.addScriptTag({path: web('library/bootstrap/5.3.8/js/bootstrap.bundle.min.js')});
  await page.addScriptTag({content: fragment(jsp('messenger/CreateMessage'), 'function showAlert(', 'function checkGroup(')});
  await page.evaluate(() => { showAlert('First'); showAlert('Second', 'danger'); });
  assert.deepEqual(await page.locator('.alert').allTextContents(), ['Second']);
  await page.click('.btn-close');
  await page.waitForSelector('.alert', {state: 'detached'});
  assert.equal(await page.inputValue('textarea'), 'Draft');
});

test('Tickler Enter adds text locally and Save submits both complete lists', async t => {
  const source = jsp('tickler/ticklerSuggestedText');
  const form = fragment(source, '<form action=', '</form>').replace(/<fmt:message[^>]+\/>/g, 'label')
    .replace(/<select[^>]+name="(activeText|inactiveText)"[^>]*>[\s\S]*?<\/select>/g,
      '<select multiple name="$1"><option value="$1-old">Old</option></select>');
  const page = await fixture(t, form + '</form>');
  await page.addScriptTag({content: fragment(source, 'function addToList(', '</script>')});
  await page.evaluate(() => {
    window.saves = [];
    document.forms[0].addEventListener('submit', event => {
      event.preventDefault();
      const data = new FormData(event.target);
      saves.push([data.getAll('activeText'), data.getAll('inactiveText')]);
    });
  });
  await page.fill('#newTextSuggest', 'Review results');
  await page.press('#newTextSuggest', 'Enter');
  assert.deepEqual(await page.evaluate(() => saves), []);
  await page.click('[name="saveTextChanges"]');
  assert.deepEqual(await page.evaluate(() => saves), [[['activeText-old', 'text:Review results'], ['inactiveText-old']]]);
});

test('saving a Tickler suggestion lets shared scripts load before the popup closes', async t => {
  const openingTag = '<script type="text/javascript" language="javascript">';
  const script = fragment(jsp('common/closenreload'), openingTag, '</script>').slice(openingTag.length);
  const popupHtml = `<script>
    window.events = [];
    window.opener = {
      location: {reload() {events.push('reload');}},
      reloadNav(id) {events.push(id);},
      focus() {events.push('focus');}
    };
    window.close = () => events.push('close');
  </script>
  <script src="/close.js"></script>
  <script>events.push('shared');</script>`;
  for (const parent of ['', 'tickler']) {
    const closeScript = script.replace(/<carlos:encode [^>]+\/>/, parent);
    const page = await fixture(t, popupHtml, closeScript);
    assert.deepEqual(await page.evaluate(() => window.events), ['shared', parent || 'reload', 'focus', 'close']);
  }
});

test('an edited episode restores the code search and submitted system together', async t => {
  const source = jsp('episode/episodeForm');
  const page = await fixture(t, '<select id="search_coding_system"><option>ICD9</option><option>ICD10</option></select>' +
    '<input id="description"><input name="episode.codingSystem" type="hidden">');
  await page.addScriptTag({path: web('library/jquery/jquery-ui-1.14.2.min.js')});
  const init = fragment(source, '$("#description").autocomplete({', "$('input[name=\"episode.demographicNo\"]")
    .replace(/<%=SafeEncode\.forJavaScript\(episode\.getCodingSystem\(\)\)%>/g, 'ICD10')
    .replace(/<%.*?%>/g, '');
  await page.addScriptTag({content: "var ctx = '/clinic';\n" + init});
  for (const system of ['ICD10', 'ICD9']) {
    if (system === 'ICD9') await page.selectOption('#search_coding_system', system);
    assert.equal(await page.inputValue('#search_coding_system'), system);
    assert.equal(await page.inputValue('[name="episode.codingSystem"]'), system);
    assert.equal(await page.evaluate(() => $('#description').autocomplete('option', 'source')),
      '/clinic/CodeSearch?codingSystem=' + system);
  }
});

test('dashboard indicators wrap without horizontal overflow', async t => {
  const source = jsp('web/dashboard/display/DashboardDisplay');
  const parent = source.match(/<div class="([^"]+)">\s*<c:forEach items="[^"]+indicatorPanel\.indicatorIdList/)[1];
  const card = source.match(/<div class="([^"]+indicatorWrapper)"/)[1];
  const page = await fixture(t, '<div class="' + parent + '">' + ('<div class="' + card + '">Test</div>').repeat(5) + '</div>');
  await page.addStyleTag({path: web('library/bootstrap/5.3.8/css/bootstrap.min.css')});
  await page.addStyleTag({path: web('web/css/Dashboard.css')});
  for (const [width, columns] of [[1280, 4], [768, 2], [390, 1]]) {
    await page.setViewportSize({width, height: 700});
    const row = await page.locator('.indicatorWrapper').evaluateAll(cards => cards.map(c => c.offsetTop));
    assert.equal(row.filter(y => y === row[0]).length, columns);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), width);
  }
});

test('zoom leaves both edges reachable with a matching overlay and pending width', async t => {
  const page = await fixture(t, '<div class="pages"><div class="page" data-page="1"><img><svg class="overlay"></svg></div></div>');
  await page.addStyleTag({path: web('css/documentAnnotate.css')});
  await page.setViewportSize({width: 700, height: 600});
  const size = fragment(read('js/documentAnnotate.js'), 'function sizeOverlay(', 'function redrawPage(');
  await page.addScriptTag({content: size + 'function redrawPage() {}'});
  for (const width of [816, 1224, 1632, 816]) {
    const metrics = await page.evaluate(async w => {
      const image = document.querySelector('img');
      image.className = 'pending';
      image.style.setProperty('--page-placeholder-width', w + 'px');
      const pending = image.clientWidth;
      image.src = 'data:image/svg+xml,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="' + w + '" height="1056"/>');
      await image.decode();
      image.className = '';
      sizeOverlay(image.parentElement);
      const svg = document.querySelector('svg');
      const box = image.getBoundingClientRect();
      return [pending, image.clientWidth, svg.clientWidth, svg.getBoundingClientRect().left === box.left,
        box.left >= 0 && box.right <= document.documentElement.scrollWidth];
    }, width);
    assert.deepEqual(metrics, [width, width, width, true, true]);
  }
});

test('a failed or stale template preview cannot leave the previous selection on screen', async t => {
  const page = await fixture(t, '<div id="template">Old</div>');
  const js = fragment(jsp('schedule/scheduletemplateapplying'), 'var previewRequest =', 'function selectrschedule(')
    .replace(/<carlos:encode [^\n]+?\/>/g, 'fixture');
  await page.addScriptTag({content: js});
  const states = await page.evaluate(async () => {
    const current = () => document.getElementById('template').textContent;
    let resolveOld;
    window.fetch = () => new Promise(resolve => { resolveOld = resolve; });
    const older = displayTemplate({selectedIndex: 0, value: 'A'});
    window.fetch = async () => new Response('<table><tr><td>B</td></tr></table>');
    await displayTemplate({selectedIndex: 1, value: 'B'});
    resolveOld(new Response('A'));
    await older;
    const selected = current();
    window.fetch = async () => new Response('server error body', {status: 422});
    await displayTemplate({selectedIndex: 2, value: 'C'});
    return [selected, current()];
  });
  assert.deepEqual(states, ['B', 'fixture']);
});

test('lab letterhead uses lookup keys without changing the option submitted', async t => {
  const page = await fixture(t, '<form><select name="letterhead"><option>-1</option><option>123</option>' +
    '<option>prog_7</option></select><input name="clinicAddress"></form>');
  const js = fragment(jsp('form/formlabreq10'), 'function switchProvider(', '$(document).ready(')
    .replace(/<carlos:encode [^\n]+?\/>/g, 'Clinic');
  await page.addScriptTag({content: "var providerData = {prov_123: {address:'Doctor'}, prog_7: {address:'Program'}};\n" + js});
  for (const [value, expected] of [['123', 'Doctor'], ['prog_7', 'Program'], ['-1', 'Clinic']]) {
    const fields = await page.evaluate(selected => {
      switchProvider(selected);
      return Object.fromEntries(new FormData(document.forms[0]));
    }, value);
    assert.deepEqual(fields, {letterhead: value, clinicAddress: expected});
  }
});

test('the visual editor requests measurements from the current origin and context', async t => {
  const page = await fixture(t, '');
  const source = jsp('eform/visualEformEditor');
  const request = fragment(source, 'function getMeasures(measure)', 'async: true,');
  for (const origin of ['http://clinic.example.test', 'https://clinic.example.test:8443']) {
    for (const context of ['', '/one/two']) {
      const js = request.replace(/<carlos:encode value='<%= request.getContextPath\(\) %>' context="javaScriptBlock"\/>/g, context);
      await page.addScriptTag({content: js + '}); }'});
      const url = await page.evaluate(base => {
        let requested;
        $.ajax = options => { requested = new URL(options.url, base).href; };
        getMeasures();
        return requested;
      }, origin + context + '/eform/Editor');
      assert.equal(url, origin + context + '/encounter/oscarMeasurements/SetupDisplayMeasurementTypes');
    }
  }
});

test('Disease Registry empty state, filters and results remain in separate rows', async t => {
  const source = jsp('oscarReport/oscarReportDxReg');
  const markup = fragment(source, '<body>', '</body>')
    .replace(/<%[\s\S]*?%>/g, '')
    .replace(/<c:if test="\$\{not empty (?:codeSearch|listview)\}">[\s\S]*?<\/c:if>/g, '')
    .replace(/<c:if [^>]+>checked<\/c:if>/g, '')
    .replace(/<c:forEach[^>]*>[\s\S]*?<\/c:forEach>/g, '')
    .replace(/<(?:carlos|fmt):[^>]+\/>/g, 'Test');
  const page = await fixture(t, markup);
  await page.addStyleTag({path: web('library/bootstrap/5.3.8/css/bootstrap.min.css')});
  assert.equal(await page.locator('input[name="SearchBy"]').count(), 5);
  assert.equal(await page.locator('fieldset [onclick]').count(), 0);
  const statusChange = fragment(source, "$('input[name=\"SearchBy\"]').on", "$('#listview').DataTable");
  await page.addScriptTag({content: statusChange});
  for (const radio of await page.locator('input[name="SearchBy"]').all()) {
    await radio.check();
    const method = await radio.evaluate(input => new URL(input.form.action).searchParams.get('method'));
    assert.equal(method, await radio.inputValue());
  }
  for (const width of [390, 1240]) {
    await page.setViewportSize({width, height: 900});
    const [empty, filters, results, table] = await Promise.all(['output', 'fieldset', 'h2:has-text("Results")', '#listview']
      .map(selector => page.locator(selector).boundingBox()));
    assert(empty.y + empty.height <= filters.y);
    assert(filters.y + filters.height <= results.y);
    assert(results.y + results.height <= table.y);
    assert(table.width >= width - 40);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth), width);
  }
});
