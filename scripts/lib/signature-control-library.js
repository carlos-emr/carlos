/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
// The eForm signature library (signatureControl.jsp) as a browser receives it, for checks that run it
// without a server.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

const jsp = fs.readFileSync(path.join(__dirname,
  '../../src/main/webapp/WEB-INF/jsp/library/eforms/signatureControl.jsp'), 'utf8');

/** What the server's JavaScript-string encoder makes of text: a backslash, quotes, a slash and anything
 * outside printable ASCII are escaped, so a context path with a quote reaches the page as the same text.
 * The library is rendered through it so the encoding step is exercised, not bypassed. */
function forJavaScript(text) {
  return text.replace(/[\\'"\/&<>\u0000-\u001f\u007f-￿]/g, ch => {
    if ('\\\'"/'.includes(ch)) return `\\${ch}`;
    const code = ch.charCodeAt(0);
    return code < 256 ? `\\x${code.toString(16).padStart(2, '0')}` : `\\u${code.toString(16).padStart(4, '0')}`;
  });
}

/** The library as the server sends it, with eForm signatures on and the given texts for its two notes. */
function renderSignatureControl(contextPath, { notShown, notAdded }) {
  const script = jsp
    .replace(/<%--[\s\S]*?--%>/g, '')
    .replace(/<%@[\s\S]*?%>/g, '')
    .replaceAll('${carlos:forJavaScript(pageContext.request.contextPath)}',
      forJavaScript(contextPath))
    .replace(/<%[\s\S]*?%>/g, '')
    // Only the tags that print nothing: a message without var= would write text into the script.
    .replace(/<fmt:(?:setLocale|setBundle)\b[^>]*\/>/g, '')
    .replace(/<fmt:message\b[^>]*\bvar="[^"]+"[^>]*\/>/g, '')
    .replace(/<c:if\s+test="\$\{(?:not empty requestScope\.bundleLocale|requestScope\.eformSignatureEnabled)\}">/g, '')
    .replace(/<\/c:if>/g, '')
    .replaceAll('${carlos:forJavaScript(signatureNotShownNote)}', notShown)
    .replaceAll('${carlos:forJavaScript(signatureNotAddedNote)}', notAdded);
  assert.doesNotMatch(script, /<%|<fmt:|<c:|\$\{/, 'the library carries a server expression this does not render');
  return script;
}

module.exports = { renderSignatureControl };
