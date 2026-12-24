/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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
    for (const width of [1920, 1440, 1280, 1150, 1149, 961, 960, 768, 576, 575, 390, 320]) {
      await page.setViewportSize({ width, height: 850 });
      const fits = await root.evaluate(element => {
        const buttons = element.querySelectorAll(
          '.record-actions a, .demo-toolbar button, .toolbar-row button, .record-address-open, input[type="submit"], input[type="button"]',
        );
        return [...buttons].every(control => {
          const rect = control.getBoundingClientRect();
          if (!rect.width || !rect.height) return true;
          return rect.left >= -1 && rect.right <= document.documentElement.clientWidth + 1
            && control.scrollWidth <= control.clientWidth + 1;
        });
      });
      assert(fits, 'A demographic action is clipped at ' + width + 'px');
      if (rootSelector === '#searchTable') continue;
      const problem = await root.evaluate(form => {
        const rect = name => form.elements.namedItem(name)?.getBoundingClientRect();
        // In read mode the update form is present, but its editable rows are hidden.
        if (!rect('city')?.width) return null;
        const add = form.id === 'adddemographic';
        const panel = form.querySelector(add ? '#addDemographicTbl' : '#editDemographic');
        const headers = form.querySelectorAll(add ? '.record-heading' : '.category_table_heading > :is(td, th)');
        if (!panel || getComputedStyle(panel).backgroundColor !== 'rgb(243, 243, 243)') return 'Panel colour';
        if (!headers.length || [...headers].some(header => header.getClientRects().length
          && getComputedStyle(header).backgroundColor !== 'rgb(185, 229, 250)')) return 'Heading colour';
        if (document.documentElement.scrollWidth > innerWidth + 1) return 'Horizontal document overflow';
        if (innerWidth >= 1440) {
          if (Number.parseFloat(getComputedStyle(form.elements.city).fontSize) < 15 || rect('city').height < 30) {
            return 'Desktop control size';
          }
          for (const group of [['address', 'city', 'province', 'postal'],
            ['residentialAddress', 'residentialCity', 'residentialProvince', 'residentialPostal']]) {
            const [street, city, province, postal] = group.map(rect);
            if (![street, city, province, postal].every(box => box?.width)) continue;
            if (Math.abs(street.top - city.top) > 1 || Math.abs(province.top - postal.top) > 1
              || postal.top - city.bottom > 6 || postal.top < city.bottom) return 'City and postal alignment';
          }
        }
        return null;
      });
      assert(!problem, problem + ' at ' + width + 'px');
    }
  } finally {
    await page.setViewportSize(viewport);
  }
}

module.exports = { checkDemographicLayout };
