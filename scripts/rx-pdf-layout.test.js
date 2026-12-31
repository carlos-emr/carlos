/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { assertOnePageRx, assertStackedRxPdf } = require('./lib/rx-pdf-layout');
const markers = { patientLastWord: '0000000000', pharmacyFax: '5550100100', drugWord: 'PW' };
const word = (text, top, bottom) => `<word xMin="15" yMin="${top}" xMax="100" yMax="${bottom}">${text}</word>`;
const page = (patientBottom = 180, pharmacyTop = 195, drugTop = 280) => `<page width="297" height="420">${
  word(markers.patientLastWord, patientBottom - 10, patientBottom) + word('ATTENTION:', pharmacyTop, pharmacyTop + 10)
  + word(markers.pharmacyFax, 250, 260) + word('PW', drugTop, drugTop + 10) + word('Signature', 370, 380) + word('1', 400, 410)}</page>`;
const notice = `${word('Confidential', 412, 419)}${word('fax', 412, 419)}`;
const sheet = `<page width="297" height="420">${notice}</page>`;
const withNotice = page().replace('</page>', `${notice}</page>`);
test('complete measured blocks in one page pass', () => assert.doesNotThrow(() => assertStackedRxPdf(page(), markers)));
test('the original fixed pharmacy coordinate overlaps a wrapped patient header', () => {
  assert.throws(() => assertStackedRxPdf(page(186, 175), markers), /Pharmacy overlaps the patient header/);
});
test('an unreserved pharmacy block overlaps the drug text', () => {
  assert.throws(() => assertStackedRxPdf(page(180, 195, 255), markers), /Drug text overlaps the pharmacy block/);
});
test('missing geometry and an overflow to another page cannot pass', () => {
  assert.throws(() => assertStackedRxPdf(page().replace('ATTENTION:', 'MISSING'), markers), /pharmacy heading geometry marker/);
  assert.throws(() => assertStackedRxPdf(page() + sheet + sheet, markers), /must fit one page/);
  assert.throws(() => assertStackedRxPdf(page().replace('yMin="170"', 'yMin="NaN"'), markers), /invalid coordinate/);
});
test('the fax notice may stand on a sheet of its own on narrow paper only, and is found in either place', () => {
  assert.equal(assertStackedRxPdf(page() + sheet, markers).notice, 'Confidential fax');
  assert.equal(assertStackedRxPdf(withNotice, markers).notice, 'Confidential fax');
  assert.equal(assertOnePageRx(withNotice, markers).notice, 'Confidential fax');
  assert.throws(() => assertOnePageRx(page() + sheet, markers), /must fit one page/);
  assert.throws(() => assertStackedRxPdf(withNotice + sheet, markers), /not in one place/);
});
test('a part of the prescription on the second sheet is not taken for the notice', () => {
  const signature = word('Signature', 370, 380) + word('1', 400, 410);
  assert.throws(() => assertStackedRxPdf(page().replace(signature, '') + sheet.replace(notice, signature + notice), markers), /signature geometry marker/);
  assert.notEqual(assertStackedRxPdf(page() + sheet.replace(notice, word('Repeats:0', 20, 30) + notice), markers).notice, 'Confidential fax');
});
