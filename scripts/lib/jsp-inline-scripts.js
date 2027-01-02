/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const { parseFragment } = require('parse5');

// Read script bodies from the JSP fixtures in document order. External scripts run separately.
function inlineScripts(jsp) {
  function collect(node) {
    if (node.tagName === 'script') {
      return node.attrs.some(attr => attr.name === 'src') ? [] : [node.childNodes.map(child => child.value).join('')];
    }
    return (node.childNodes || []).flatMap(collect);
  }
  return collect(parseFragment(jsp));
}

module.exports = { inlineScripts };
