/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');

function readPages(xml) {
  return Array.from(xml.matchAll(/<page\b[^>]*>([\s\S]*?)<\/page>/g), ([, body]) =>
    Array.from(body.matchAll(/<word\b([^>]*)>([^<]*)<\/word>/g), match => {
      const coordinate = pattern => {
        const value = match[1].match(pattern);
        assert(value && value[1].trim(), 'PDF word is missing a coordinate');
        const number = Number(value[1]);
        assert(Number.isFinite(number), 'PDF word has an invalid coordinate');
        return number;
      };
      return { text: match[2], top: coordinate(/\byMin="([^"]+)"/), bottom: coordinate(/\byMax="([^"]+)"/) };
    }));
}

/**
 * Check trusted pdftotext -bbox output without exposing PDF content in diagnostics: the whole prescription, down to its
 * signature and page number, is on one page. The fax notice stands below the frame of that page. Only paper that is too
 * small for it (`narrow`) may have it on one sheet of its own (#7584).
 * Returns the words found where the notice belongs, so that the caller can compare them between papers.
 */
function assertOnePageRx(xml, { patientLastWord, pharmacyFax, drugWord }, narrow = false) {
  const pages = readPages(xml);
  assert(pages.length === 1 || (narrow && pages.length === 2), 'The single-drug fixture must fit one page');
  const [words, sheet] = pages;
  const uniqueWord = (text, label, from = words) => {
    const found = from.filter(word => word.text === text);
    assert.equal(found.length, 1, `Missing or ambiguous ${label} geometry marker`);
    return found[0];
  };
  const patient = uniqueWord(patientLastWord, 'patient');
  const pharmacyStart = uniqueWord('ATTENTION:', 'pharmacy heading');
  const pharmacyEnd = uniqueWord(pharmacyFax, 'pharmacy footer');
  const drug = uniqueWord(drugWord, 'drug');
  const signature = uniqueWord('Signature', 'signature');
  assert(signature.top > drug.bottom, 'The signature is not below the drug text');
  const pageNumber = uniqueWord('1', 'page number', words.filter(word => word.top > signature.top));
  const below = words.filter(word => word.top >= pageNumber.bottom);
  assert(!sheet || (below.length === 0 && sheet.length > 0), 'The fax notice is not in one place');
  return { patient, pharmacyStart, pharmacyEnd, drug, notice: (sheet || below).map(word => word.text).join(' ') };
}

/** The same on narrow paper, where the patient, the pharmacy and the drug stand below each other. */
function assertStackedRxPdf(xml, markers) {
  const { patient, pharmacyStart, pharmacyEnd, drug, notice } = assertOnePageRx(xml, markers, true);
  assert(pharmacyStart.top > patient.bottom, 'Pharmacy overlaps the patient header');
  assert(pharmacyEnd.bottom >= pharmacyStart.bottom, 'Pharmacy block ordering is invalid');
  assert(drug.top > pharmacyEnd.bottom, 'Drug text overlaps the pharmacy block');
  return { notice };
}
module.exports = { assertOnePageRx, assertStackedRxPdf };
