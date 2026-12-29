/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * The answer to Print on an original form when its package is not installed. CARLOS holds no printed page of any
 * form: it travels with the package. CARLOS itself has to say so (HTTP 422 and error.refusal.formPrintedPageMissing);
 * an empty PDF, the front door's page or a bare 404 or 500 is a failure.
 */
const h = require('./playwright-harness');

const REFUSED = 422;
const WORDS = /No PDF was made/;

/** @param answer { status, headers, body }: the body as text or bytes */
function isPageNotInstalled({ status, headers = {}, body }) {
  return status === REFUSED && Object.hasOwn(headers, h.APPLICATION_HEADER) && WORDS.test(String(body || ''));
}

function assertPageNotInstalled(answer, what = 'Print') {
  h.assert(isPageNotInstalled(answer), `${what} answered HTTP ${answer.status} ${(answer.headers || {})['content-type'] || 'with no content type'}, `
    + 'not the page that says that the printed page of the form is not installed');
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
