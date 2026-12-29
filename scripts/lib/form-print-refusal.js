/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Print on an original form must return error.refusal.formPrintedPageMissing.
 * A local PDF and layout cannot take the place of the packaged form.
 */
const h = require('./playwright-harness');

const REFUSED = 422;
const PAGE_MESSAGE = 'The page it prints on comes with';
const NO_PDF = 'No PDF was made';

/** @param answer { status, headers, body }: the body as text or bytes */
function isPageNotInstalled({ status, headers = {}, body }) {
  if (status !== REFUSED || !Object.hasOwn(headers, h.APPLICATION_HEADER)) return false;
  const message = String(body || '');
  return message.includes(PAGE_MESSAGE) && message.includes(NO_PDF);
}

function assertPageNotInstalled(answer, what = 'Print') {
  h.assert(isPageNotInstalled(answer), `${what} answered HTTP ${answer.status} ${(answer.headers || {})['content-type'] || 'with no content type'}, `
    + 'expected the CARLOS message directing the user to the packaged form');
}

/**
 * Hands a fetched answer on to the browser. A browser logs every 422 as a failed load, which a strict recorder counts
 * as a fault of the page, so the expected refusal reaches it as a 200. The caller judges the real answer.
 */
async function passOn(route, response, body) {
  const expected = isPageNotInstalled({ status: response.status(), headers: response.headers(), body });
  await route.fulfill(expected ? { response, status: 200, body } : { response, body });
}

module.exports = { assertPageNotInstalled, isPageNotInstalled, passOn };
