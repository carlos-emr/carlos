/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Expected text for the North American numbers in devcontainer fixtures.
// Keep the assertion independent of the application's input script.
// Clinic and provider rows may be converted or still contain legacy text.
function shownPhone(value) {
  return (value || '').split('|').map(entry => entry.replace(
    /^\+1(\d{3})(\d{3})(\d{4})(?:;ext=(\d+))?$/,
    (_, area, exchange, number, ext) => [area, exchange, number].join('-') + (ext ? ' ext. ' + ext : '')
  )).join('|');
}

module.exports = { shownPhone };
