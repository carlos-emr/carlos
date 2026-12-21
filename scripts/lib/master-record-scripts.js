// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';

const assert = require('node:assert/strict');

/** Observe enforcement from document creation, including scripts loaded before DOMContentLoaded. */
async function monitorRecordScripts(context) {
  const policies = new Map();
  context.on('response', response => {
    if (response.request().isNavigationRequest()) {
      policies.set(response.url(), response.headers()['content-security-policy'] || '');
    }
  });
  await context.addInitScript(() => {
    const problems = [];
    window.recordScriptProblems = problems;
    document.addEventListener('securitypolicyviolation', event => {
      if (event.disposition === 'enforce') problems.push(event.effectiveDirective);
    });
    window.addEventListener('error', event => {
      if (event.target instanceof HTMLScriptElement) problems.push('script load failure');
      if (event.error) problems.push('uncaught script exception');
    }, true);
  });
  return async page => {
    await page.waitForLoadState('load');
    const policy = policies.get(page.url().split('#')[0]);
    assert.match(policy, /script-src 'self'(?:;|$)/);
    assert.match(policy, /script-src-attr 'none'(?:;|$)/);
    const problems = await page.evaluate(() => {
      const issues = [...window.recordScriptProblems];
      for (const script of document.scripts) {
        if (!script.src || script.textContent.trim()) issues.push('inline script');
        const url = new URL(script.src || location.href);
        if (url.origin !== location.origin) issues.push('unexpected script origin');
        if (!url.pathname.endsWith('/csrfguard') && !/^sha384-[A-Za-z0-9+/]{64}$/.test(script.integrity)) {
          issues.push('missing digest');
        }
      }
      for (const control of document.querySelectorAll('*')) {
        for (const name of control.getAttributeNames()) {
          if (/^on/i.test(name) || /^javascript:/i.test(control.getAttribute(name).trim())) {
            issues.push('executable attribute on ' + control.tagName);
          }
        }
      }
      return issues;
    });
    assert.deepEqual(problems, []);
  };
}

module.exports = { monitorRecordScripts };
