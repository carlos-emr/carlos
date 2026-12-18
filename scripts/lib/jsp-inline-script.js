/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const {parseFragment} = require('parse5');

function inlineScripts(node) {
  if (node.tagName === 'script') {
    if (node.attrs.some(attr => attr.name === 'src')) return [];
    return [node.childNodes.map(child => child.value).join('')];
  }
  return (node.childNodes || []).flatMap(inlineScripts);
}

// These JSP fixtures each own one inline script alongside any shared external scripts.
function singleInlineScript(jsp) {
  const scripts = inlineScripts(parseFragment(jsp));
  assert.equal(scripts.length, 1, 'expected one inline script in the JSP fixture');
  return scripts[0];
}

module.exports = {singleInlineScript};
