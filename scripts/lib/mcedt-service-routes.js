/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
/*
 * Which addresses of the MCEDT pages may ask the service of the Ministry. A browser check stays away from them: on an
 * installed CARLOS it would act in the name of the clinic. An address counts as one of them unless
 * fixtures/mcedt-local-addresses.json says that it works without the service; McedtLocalAddressesUnitTest proves that
 * for every address on the list.
 */
const LOCAL = new Set(require('../fixtures/mcedt-local-addresses.json'));

/** @param {string} pathname the path of a request, with the context path of the application or without it */
function mayAskTheMinistry(pathname) {
  // The files of the pages are one level further down: /mcedt/mailbox/css/mcedt.css.
  const address = /\/mcedt\/[^/]+$/.exec(pathname);
  return address !== null && !LOCAL.has(address[0]);
}

module.exports = { mayAskTheMinistry };
