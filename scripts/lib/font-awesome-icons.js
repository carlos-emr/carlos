/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/*
 * Shared assertion for pages that draw buttons with Font Awesome 6 icons (issue #6945).
 *
 * A page that uses `fa-solid fa-...` classes but does not load css/fontawesome-all.min.css shows
 * nothing where the icon belongs: the class names match no rule, so the element has no glyph and
 * an icon-only button is an empty box. Nothing fails and nothing is logged, so the check has to look
 * at what is drawn: each icon's ::before must carry a glyph in the Font Awesome face, the face must
 * have loaded, and the icon must take up space.
 */
const h = require('./playwright-harness');

const FACE = 'Font Awesome 6 Free';

/**
 * Asserts that every element `icons` matches is drawn as a Font Awesome glyph.
 *
 * @param {import('playwright').Page} page the page the icons are on
 * @param {import('playwright').Locator} icons the icon elements (for example `.fa-solid`)
 * @param {string} what names the icons in a failure message
 * @param {number} [minimum=1] the fewest icons the page must have
 * @returns {Promise<number>} how many icons were checked
 */
async function assertFontAwesomeIcons(page, icons, what, minimum = 1) {
  const count = await icons.count();
  h.assert(count >= minimum, `${what}: expected at least ${minimum} icon(s), found ${count}`);
  // The face loads only once a glyph needs it; wait for the page's pending font loads.
  await page.evaluate(() => document.fonts.ready.then(() => undefined));
  const drawn = await icons.evaluateAll((nodes, face) => nodes.map(node => {
    const before = getComputedStyle(node, '::before');
    const box = node.getBoundingClientRect();
    return {
      classes: node.className,
      content: before.content,
      family: before.fontFamily,
      width: box.width,
      shown: box.width > 0 || box.height > 0 || node.offsetParent !== null,
      loaded: document.fonts.check(`900 16px "${face}"`),
    };
  }), FACE);
  for (const icon of drawn) {
    h.assert(icon.content && icon.content !== 'none' && icon.content !== 'normal',
      `${what}: the ${icon.classes} icon has no glyph (the Font Awesome stylesheet is not loaded)`);
    h.assert(icon.family.includes(FACE), `${what}: the ${icon.classes} icon is not in the ${FACE} face (${icon.family})`);
    h.assert(icon.loaded, `${what}: the ${FACE} face did not load`);
    if (icon.shown) h.assert(icon.width > 0, `${what}: the ${icon.classes} icon is drawn with no width`);
  }
  return drawn.length;
}

module.exports = { assertFontAwesomeIcons, FONT_AWESOME_FACE: FACE };
