// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';

const assert = require('node:assert/strict');

/**
 * Every enforced policy of a response, one directive map each. The application sends its baseline
 * and the record view's own policy as separate headers, and nginx adds another; response.headers()
 * joins them into one string, so each header (and each comma-separated policy in it) is parsed alone.
 */
async function responsePolicies(response) {
  const headers = await response.headersArray();
  return headers
    .filter(header => header.name.toLowerCase() === 'content-security-policy')
    .flatMap(header => header.value.split(','))
    .map(policy => new Map(policy.split(';')
      .map(directive => directive.trim().split(/\s+/))
      .filter(([name]) => name)
      .map(([name, ...sources]) => [name.toLowerCase(), sources.join(' ')])));
}

/** Observe enforcement from document creation, including scripts loaded before DOMContentLoaded. */
async function monitorRecordScripts(context) {
  const policies = new Map();
  context.on('response', response => {
    if (response.request().isNavigationRequest()) {
      policies.set(response.url(), responsePolicies(response).catch(() => []));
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
    const enforced = await (policies.get(page.url().split('#')[0]) || []);
    // One policy must confine scripts to the application's own files and forbid inline handlers.
    assert.ok(enforced.some(policy => policy.get('script-src') === "'self'" && policy.get('script-src-attr') === "'none'"),
      `No Content-Security-Policy carries both script-src 'self' and script-src-attr 'none': ${
        JSON.stringify(enforced.map(policy => [...policy].map(entry => entry.join(' ')).join('; ')))}`);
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

module.exports = { monitorRecordScripts, responsePolicies };
