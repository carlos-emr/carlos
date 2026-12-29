#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Manage Code Styles colour picker check (replaces the retired Tigra colour
 * picker popup admin/picker.html + share/javascript/picker.js with native
 * HTML5 <input type="color"> swatches).
 *
 * User path: Schedule ▸ Administration ▸ Billing ▸ Manage Code Styles
 * (admin/manageCSSStyles, administration iframe) ▸ Text Colour and Background
 * Colour native swatches (#colorSwatch, #backgroundColorSwatch).
 * Read-only: nothing is saved, so there are no fixtures and no cleanup.
 */
const h = require('./lib/playwright-harness');
const { openAdmin, adminFrame } = require('./billing-on-admin-config-playwright-checks');
const { runWorkflow } = require('./lib/workflow-session');

const STYLE_ROUTE = '/admin/manageCSSStyles';

function hasCssDeclaration(styleText, property, expectedValue) {
  const targetProp = property.trim().toLowerCase();
  const targetVal = expectedValue.trim().toLowerCase();
  return String(styleText || '')
    .split(';')
    .some((decl) => {
      const idx = decl.indexOf(':');
      if (idx < 0) return false;
      return decl.slice(0, idx).trim().toLowerCase() === targetProp
        && decl.slice(idx + 1).trim().toLowerCase() === targetVal;
    });
}

async function workflow(s) {
  let frame;

  await s.step('Manage Code Styles loads in Administration with an empty Text Colour field and native colour swatches', async () => {
    const admin = await openAdmin(s);
    frame = await adminFrame(admin, STYLE_ROUTE, '#color');
    h.assert(await frame.locator('#color').inputValue() === '', 'The Text Colour field is not empty on a fresh page');
    h.assert(await frame.locator('#colorSwatch[type="color"]').count() === 1,
      'The Text Colour native swatch is missing');
    h.assert(await frame.locator('#backgroundColorSwatch[type="color"]').count() === 1,
      'The Background Colour native swatch is missing');
  });

  await s.step('choosing colours with the native swatches fills Text Colour and Background Colour and updates Style Text', async () => {
    await frame.locator('#colorSwatch').fill('#1248ab');
    h.assert(await frame.locator('#color').inputValue() === '#1248AB',
      'The Text Colour swatch did not write #1248AB into Text Colour');
    h.assert(hasCssDeclaration(await frame.locator('#styleText').inputValue(), 'color', '#1248AB'),
      'Style Text does not reflect the chosen Text Colour');
    await frame.locator('#backgroundColorSwatch').fill('#f0e8d0');
    h.assert(await frame.locator('#background-color').inputValue() === '#F0E8D0',
      'The Background Colour swatch did not write #F0E8D0 into Background Colour');
    h.assert(hasCssDeclaration(await frame.locator('#styleText').inputValue(), 'background-color', '#F0E8D0'),
      'Style Text does not reflect the chosen Background Colour');
    const retired = await s.context.request.get(h.appUrl(s.config.baseUrl, '/admin/picker.html'), { maxRedirects: 0 });
    h.assert(retired.status() === 404, `Retired /admin/picker.html answered HTTP ${retired.status()} instead of 404`);
  });
}

if (require.main === module) runWorkflow('popup-opener-colour-picker', workflow, { openPatient: false });
module.exports = { workflow, hasCssDeclaration };
