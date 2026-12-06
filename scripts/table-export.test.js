/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
function exportCsv(values, tagName = 'TD') {
  const table = {rows: [{cells: values.map(textContent => ({textContent, tagName}))}]};
  const context = {document: {getElementById: () => table}, btoa: s => Buffer.from(s, 'binary').toString('base64')};
  vm.runInNewContext(fs.readFileSync('src/main/webapp/js/table-export.js', 'utf8'), context);
  const anchor = {};
  assert.equal(context.TableExport.csv(anchor, 'report'), true);
  return Buffer.from(anchor.href.split(',')[1], 'base64').toString('utf8');
}
test('includes a UTF-8 BOM and preserves quotes, commas, line breaks and accents', () => {
  assert.equal(exportCsv(['Zoë', 'a,b', 'a"b', 'a\nb']), '\uFEFFZoë,"a,b","a""b","a\nb"\r\n');
});
test('normalizes header whitespace without changing line breaks in data', () => {
  assert.equal(exportCsv([' SERVICE\n  DATE '], 'TH'), '\uFEFFSERVICE DATE\r\n');
  assert.equal(exportCsv(['line one\nline two']), '\uFEFF"line one\nline two"\r\n');
});
test('keeps leading control characters for the export cell guard', () => {
  for (const prefix of ['\t', '\r', '\n', '\r\n']) {
    assert.equal(exportCsv([prefix + '-12.5']), `\uFEFF"\t${prefix}-12.5"\r\n`);
    assert.equal(exportCsv([prefix + '  SERVICE\n  DATE  '], 'TH'), `\uFEFF"\t${prefix}SERVICE DATE"\r\n`);
  }
});

test('exports negative adjustments as numeric CSV values', () => {
  assert.equal(exportCsv(['-12.50', '-0.01', '-123']), '\uFEFF-12.50,-0.01,-123\r\n');
});
for (const value of ['=1+1', '+SUM(A1)', '-1+2', '-1E3+2', '@SUM(A1)', '-cmd|x']) {
  test(`neutralizes formula ${value}`, () => assert.equal(exportCsv([value]), `\uFEFF"\t${value}"\r\n`));
}
// Issue #5846: the browser export and the server's SpreadsheetCsv.sanitizeCell guard the same
// cells. SpreadsheetCsvUnitTest reads this fixture too, so the two policies cannot drift apart.
const sharedCases = JSON.parse(fs.readFileSync('scripts/fixtures/spreadsheet-csv-cell-cases.json', 'utf8')).cases;
function cellPolicy() {
  const context = {document: {getElementById: () => null}, btoa: s => Buffer.from(s, 'binary').toString('base64')};
  vm.runInNewContext(fs.readFileSync('src/main/webapp/js/table-export.js', 'utf8'), context);
  return context.TableExport.sanitizeCell;
}
test('applies the shared spreadsheet cell policy to every fixture case', () => {
  const sanitizeCell = cellPolicy();
  assert.ok(sharedCases.length > 0);
  for (const {input, expected} of sharedCases) {
    assert.equal(sanitizeCell(input), expected, JSON.stringify(input));
  }
});
for (const value of ['＝1+1', '＋SUM(A1)', '＠SUM(A1)']) {
  test(`neutralizes full-width formula ${JSON.stringify(value)} in an exported cell`, () =>
    assert.equal(exportCsv([value]), `﻿"\t${value}"\r\n`));
}

function exportExcel(rows, sheetName = 'CARLOS Invoices') {
  const table = {
    innerHTML: '<script>alert("raw-innerHTML-must-not-be-used")</script>',
    rows: rows.map(cells => ({
      cells: cells.map(cell => (typeof cell === 'string' ? {textContent: cell, tagName: 'TD'} : cell)),
    })),
  };
  const context = {document: {getElementById: () => table}, btoa: s => Buffer.from(s, 'binary').toString('base64')};
  vm.runInNewContext(fs.readFileSync('src/main/webapp/js/table-export.js', 'utf8'), context);
  const anchor = {};
  assert.equal(context.TableExport.excel(anchor, 'report', sheetName), true);
  assert.ok(anchor.href.startsWith('data:application/vnd.ms-excel;base64,'));
  return Buffer.from(anchor.href.split(',')[1], 'base64').toString('utf8');
}

test('excel export preserves fixed worksheet name and declares UTF-8 and text format CSS', () => {
  const html = exportExcel([
    [{textContent: ' SERVICE\n DATE ', tagName: 'TH'}, {textContent: 'ADJ', tagName: 'TH'}],
    ['2026-12-06', '-120.00'],
  ], 'CARLOS Invoices');
  assert.match(html, /charset=UTF-8/i);
  assert.match(html, /<x:Name>CARLOS Invoices<\/x:Name>/);
  assert.ok(html.includes('.carlos-text { mso-number-format:"\\@"; }'));
  assert.ok(!html.includes('raw-innerHTML-must-not-be-used'));
  assert.ok(html.includes('<th class="carlos-text" x:str>SERVICE DATE</th>'));
  assert.ok(html.includes('<td x:num>-120.00</td>'));
});

test('excel export serializes formula-like billing text as guarded literal text while keeping numeric cells numeric', () => {
  const html = exportExcel([
    ['=1+1', '+SUM(A1)', '-1+5', '@SUM(1,2)', '＝1+1', '30.00', '-0.01', '0123456789'],
  ]);
  for (const formula of ['=1+1', '+SUM(A1)', '-1+5', '@SUM(1,2)', '＝1+1']) {
    assert.ok(html.includes(`<td class="carlos-text" x:str>&#65279;${formula}</td>`), `missing guard for ${formula}`);
  }
  assert.ok(html.includes('<td x:num>30.00</td>'));
  assert.ok(html.includes('<td x:num>-0.01</td>'));
  // Leading-zero identifiers must remain text so spreadsheets do not drop leading zeros.
  assert.ok(html.includes('<td class="carlos-text" x:str>0123456789</td>'));
});

test('excel export escapes HTML markup, template replacement tokens, and hostile worksheet names', () => {
  const html = exportExcel(
    [['<img src=x onerror=alert(1)> & "$&" O\'Neil', 'Zoë']],
    'Bad</x:Name><script>[]:*?/\\Name',
  );
  assert.ok(!html.includes('<img'));
  assert.ok(!html.includes('<script>'));
  assert.ok(html.includes('&lt;img src=x onerror=alert(1)&gt; &amp; &quot;$&amp;&quot; O&#39;Neil'));
  assert.ok(html.includes('<td class="carlos-text" x:str>Zoë</td>'));
  assert.match(html, /<x:Name>Bad&lt;xName&gt;&lt;script&gt;Name<\/x:Name>/);
});

