/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';

const assert = require('node:assert/strict');

/** Check actual accessible names and both toolbars. Never include patient data in failures. */
async function checkDemographicLayout(page, rootSelector) {
  const root = page.locator(rootSelector);
  for (const role of ['textbox', 'combobox', 'listbox', 'button', 'checkbox', 'radio']) {
    const unnamed = root.getByRole(role, { name: '', exact: true });
    assert.equal(await unnamed.count(), 0, 'Unnamed demographic control of type ' + role);
  }
  const viewport = page.viewportSize();
  if (!viewport) return;
  try {
    for (const width of [1280, 390, 320]) {
      await page.setViewportSize({ width, height: 850 });
      const fits = await root.evaluate(element => {
        const buttons = element.querySelectorAll(
          '.record-actions a, .demo-toolbar button, .toolbar-row button, input[type="submit"], input[type="button"]',
        );
        return [...buttons].every(control => {
          const rect = control.getBoundingClientRect();
          if (!rect.width || !rect.height) return true;
          return rect.left >= -1 && rect.right <= document.documentElement.clientWidth + 1
            && control.scrollWidth <= control.clientWidth + 1;
        });
      });
      assert(fits, 'A demographic action is clipped at ' + width + 'px');
    }
  } finally {
    await page.setViewportSize(viewport);
  }
}

module.exports = { checkDemographicLayout };
