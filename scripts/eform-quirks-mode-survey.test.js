/* Copyright (c) 2026 CARLOS Contributors. GPL version 3 or later. */
'use strict';
// The eForm quirks-mode survey (scripts/eform-quirks-mode-survey.js, docs/eform-corpus-soak-method.md)
// imitates the rule by which CARLOS gives a stored eForm a doctype. These tests pin that imitation to
// the Java it copies, so a change to ConvertToEdoc.parseDocument fails here before the survey quietly
// measures a rule CARLOS no longer applies. They also pin the compatibility layer's unitless-length
// rewrite, whose mistakes would read as "emulation does not help".
const assert = require('node:assert/strict');
const { spawnSync } = require('node:child_process');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');

const { readForm, carlosDocumentString, addPxToUnitlessLengths, quirksEmulation, bucket, publicSummary } =
  require('./eform-quirks-mode-survey');

const ROOT = path.join(__dirname, '..');
const read = (relative) => fs.readFileSync(path.join(ROOT, relative), 'utf8');

test('the survey copies the doctype rule ConvertToEdoc.parseDocument applies', () => {
  const java = read('src/main/java/io/github/carlos_emr/carlos/documentManager/ConvertToEdoc.java');
  assert.match(java, /html\.trim\(\)\.regionMatches\(true, 0, "<!doctype", 0, 9\)/);
  assert.match(java, /if \(!startsWithDoctype\(documentString\)\) \{\s*documentString = "<!DOCTYPE html>\\n" \+ documentString;/,
    'ConvertToEdoc.parseDocument changed how it supplies a doctype: update carlosDocumentString and re-run the survey');
  // The release pipeline replaced EFormRenderPdfHtmlComposer's duplicate prepend rule.
  const util = 'src/main/java/io/github/carlos_emr/carlos/eform/util/';
  const pipeline = read(util + 'EFormPdfHtmlPipeline.java');
  assert.match(pipeline, /if \(template == null && !hasDoctypeDeclaration\(initialHtml\)\) \{[^{}]*removeSynthesizedDoctype\(document\);/);
  assert.match(pipeline, /if \(EFormLegacyLayout\.needsLayer\(template\)\) \{\s*EFormLegacyLayout\.apply\(document\);/);
  assert.match(read(util + 'EFormLegacyLayout.java'), /!ConvertToEdoc\.startsWithDoctype\(template\)/);
});

test('a form without a doctype gets the HTML5 one, and a declared doctype is kept', () => {
  assert.equal(carlosDocumentString('<html><body></body></html>'), '<!DOCTYPE html>\n<html><body></body></html>');
  const transitional = '<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">\n<html></html>';
  assert.equal(carlosDocumentString(transitional), transitional);
  assert.equal(carlosDocumentString(' \r\n\t<!doctype html><p>'), ' \r\n\t<!doctype html><p>');
});

test('a comment before the authored doctype is enough for CARLOS to add its own', () => {
  // The browser would honour the authored doctype after a comment; the trimmed-prefix check does not
  // see it, and jsoup keeps the first doctype it reads.
  const commented = '<!-- version 4 -->\n<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"><html></html>';
  assert.ok(carlosDocumentString(commented).startsWith('<!DOCTYPE html>\n<!-- version 4 -->'));
});

test('a UTF-8 byte order mark survives file decoding and triggers the Java prepend rule', (t) => {
  const dir = fs.mkdtempSync(path.join(require('node:os').tmpdir(), 'eform-quirks-'));
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }));
  const file = path.join(dir, 'bom.html');
  fs.writeFileSync(file, '\ufeff<!DOCTYPE html><html></html>');
  assert.ok(carlosDocumentString(readForm(file)).startsWith('<!DOCTYPE html>\n\ufeff'));
});

test('unitless lengths gain px, and zero, line-height, units and colours are left alone', () => {
  assert.equal(addPxToUnitlessLengths('position:absolute; left:300; top: 12 ; width:120'),
    'position:absolute; left:300px; top: 12px ; width:120px');
  assert.equal(addPxToUnitlessLengths('margin: 0 5; padding:0'), 'margin: 0 5px; padding:0');
  assert.equal(addPxToUnitlessLengths('line-height:1.2; left:10px; width:50%; color:000000'),
    'line-height:1.2; left:10px; width:50%; color:000000');
  assert.equal(addPxToUnitlessLengths('td{height:30}'), 'td{height:30px}');
  assert.equal(addPxToUnitlessLengths('max-width:700'), 'max-width:700px');
  assert.equal(addPxToUnitlessLengths('-webkit-width:5'), '-webkit-width:5', 'a vendor-prefixed name is a different property');
});

test('the compatibility layer rewrites style attributes and style elements and puts its rules first', () => {
  const out = quirksEmulation('<html><head><style>.f{top:7}</style></head><body><input style="left:3"></body></html>');
  assert.ok(out.startsWith('<!DOCTYPE html><style id="carlos-quirks-emulation">@layer carlos-quirks {'));
  assert.ok(out.includes('.f{top:7px}'));
  assert.ok(out.includes('style="left:3px"'));
});

test('results are bucketed by how far and how many controls moved', () => {
  assert.equal(bucket({ controls: 10, moved: 0, far: 0 }), 'aligned (<= 2 px)');
  assert.equal(bucket({ controls: 10, moved: 4, far: 0 }), 'off by 2-10 px');
  assert.equal(bucket({ controls: 10, moved: 4, far: 1 }), '> 10 px, under a quarter of controls');
  assert.equal(bucket({ controls: 10, moved: 9, far: 8 }), '> 10 px, three quarters or more');
  assert.equal(bucket({ domMismatch: true }), 'not comparable');
});

test('the public survey counts repeat movement once per form and keeps per-form details private', () => {
  const aligned = { controls: 4, moved: 0, far: 0 };
  const mismatch = { domMismatch: true };
  const results = [
    { path: 'FAKE-clinic/form.html', changed: true, repeat: { moved: 3 },
      carlos: { ...aligned, overlay: true }, emulated: aligned },
    { path: 'FAKE-stable.html', changed: false, repeat: { moved: 0 }, carlos: aligned,
      emulated: { controls: 4, moved: 2, far: 0 } },
    { path: 'FAKE-incomparable.html', changed: false, carlos: mismatch, emulated: mismatch },
    { path: 'FAKE-error.html', changed: false, error: 'FAKE private rendering error' },
  ];
  const detailedReport = JSON.stringify(results);
  assert.deepEqual(publicSummary(5, results), {
    distinct: 5, rendered: 4, errors: 1,
    declaredDoctype: { controls: 4, moved: 2, incomparable: 1 },
    unstableRepeatRenders: 1,
    forms: {
      overlay: {
        'unstable between two authored renders': { 'Doctype alone (B)': 1, 'Compatibility layer (C)': 1 },
      },
      other: {
        'aligned (<= 2 px)': { 'Doctype alone (B)': 1, 'Compatibility layer (C)': 0 },
        'off by 2-10 px': { 'Doctype alone (B)': 0, 'Compatibility layer (C)': 1 },
        'not comparable': { 'Doctype alone (B)': 1, 'Compatibility layer (C)': 1 },
      },
    },
  });
  assert.equal(JSON.stringify(results), detailedReport);
});

test('the survey CLI reports invalid arguments without echoing private form paths', () => {
  const script = path.join(__dirname, 'eform-quirks-mode-survey.js');
  const result = spawnSync(process.execPath, [script, 'corpus', 'FAKE-clinic/form.html'], { encoding: 'utf8' });
  assert.ifError(result.error);
  assert.equal(result.status, 1);
  assert.equal(result.stdout, '');
  assert.match(result.stderr, /survey/i);
  assert.doesNotMatch(result.stderr, /FAKE-clinic/);
});
