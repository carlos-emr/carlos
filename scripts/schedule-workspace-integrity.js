#!/usr/bin/env node
/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Pins the Subresource Integrity (SHA-384) of every script and stylesheet the opt-in Schedule
 * Workspace links (issue #7452), and refuses executable markup in its views.
 *
 *   node scripts/schedule-workspace-integrity.js           # check; exit 1 when a pin is stale
 *   node scripts/schedule-workspace-integrity.js --write   # rewrite the integrity attributes
 *
 * The workspace runs under an enforcing `script-src 'self'; script-src-attr 'none'` policy, so a
 * view may only link same-origin files. Each link must name a known asset (first-party workspace
 * code, the shared CSRF bootstrap or the vendored FullCalendar 7.2.0 files) and carry the digest
 * of the exact bytes the WAR serves. CSRFGuard's `/csrfguard` servlet is session-specific and is
 * never linked by these views (the CSRFGuard filter injects it).
 */
'use strict';

const { createHash } = require('node:crypto');
const { existsSync, readFileSync, writeFileSync } = require('node:fs');
const { join, resolve } = require('node:path');
const chartScripts = require('./chart-script-integrity');

const root = resolve(__dirname, '..');
const web = join(root, 'src/main/webapp');

/** The views of the workspace, relative to the web root. */
const views = [
  'WEB-INF/jsp/schedule/workspace.jsp',
];

/**
 * Views the workspace includes whose scripts are pinned by chart-script-integrity.js (the shared
 * top menu, which holds JSP expressions this tool refuses). Their pins are checked and rewritten
 * here too, so a change to mainMenu.js cannot pass the workspace's check while the menu's stale
 * pin blocks the script on the workspace page.
 */
const included = [
  'WEB-INF/jsp/provider/mainMenu.jsp',
];

/** Assets a workspace view may link: first-party code, shared CSRF bootstrap, vendored FullCalendar. */
const allowedAsset = /^(?:js\/schedule-workspace\/[\w-]+\.js|css\/schedule-workspace\.css|share\/javascript\/csrfToken(?:Fetch|Ready)\.js|library\/fullcalendar\/7\.2\.0\/(?:[\w-]+\.global\.js|skeleton\.css|themes\/classic\/(?:global\.js|theme\.css|palette\.css)|locales\/[a-z]{2}(?:-[a-z]{2})?\/global\.js)|css\/(?:fontawesome-all\.min|topnav|receptionistapptstyle)\.css|library\/bootstrap\/5\.3\.8\/css\/bootstrap\.min\.css)$/;

/** @returns {string} the SRI value of an asset below the web root */
function integrity(asset) {
  const file = join(web, asset);
  if (!existsSync(file)) {
    throw new Error('Linked asset does not exist: ' + asset);
  }
  return 'sha384-' + createHash('sha384').update(readFileSync(file)).digest('base64');
}

/**
 * Resolves a link's served asset from its attribute value: the context-path prefix (an EL
 * expression) and the cache-busting query string are not part of the file name.
 */
function assetOf(view, url) {
  const path = url.replace(/^\$\{[^}]*\}\//, '').replace(/\?.*$/, '');
  if (!allowedAsset.test(path) || path.includes('..')) {
    throw new Error(view + ' links an unknown asset ' + path);
  }
  return path;
}

/** The address attribute each pinned tag carries; a fixed pattern per attribute. */
const ADDRESS = {src: /\ssrc="([^"]+)"/, href: /\shref="([^"]+)"/};

function pin(view, tag, attribute) {
  if (!Object.hasOwn(ADDRESS, attribute)) {
    throw new Error('unknown address attribute ' + attribute);
  }
  const url = tag.match(ADDRESS[attribute])?.[1];
  if (!url) {
    throw new Error(view + ' contains an inline script or a link without ' + attribute);
  }
  const value = integrity(assetOf(view, url));
  // Whatever its quoting, spacing or case: a second attribute would be ignored by the browser,
  // which keeps the first, so an old one is replaced and two are refused.
  const existing = tag.match(/\sintegrity\s*=\s*(?:"[^"]*"|'[^']*'|[^\s"'>]+)/gi) || [];
  if (existing.length > 1) {
    throw new Error(view + ' has more than one integrity attribute: ' + tag);
  }
  if (existing.length === 1) {
    return tag.replace(existing[0], ' integrity="' + value + '"');
  }
  return tag.replace(attribute + '="' + url + '"', attribute + '="' + url + '" integrity="' + value + '"');
}

/** Rewrites every pin in one view's markup and refuses executable markup. */
function refresh(view, source) {
  if (/\son[a-z]+\s*=|(?:href|action|src|formaction)\s*=\s*["']?\s*javascript:/i.test(source)) {
    throw new Error(view + ' contains inline event code');
  }
  if (/<%(?![@-])/.test(source)) {
    throw new Error(view + ' contains a scriptlet');
  }
  // An end tag may carry anything up to its '>' (</script foo>): the HTML parser still ends there.
  let result = source.replace(/<script\b[^>]*>([\s\S]*?)<\/script\b[^>]*>/gi, (tag, body) => {
    if (body.trim() !== '') {
      throw new Error(view + ' contains an inline script');
    }
    const open = tag.slice(0, tag.indexOf('>') + 1);
    return pin(view, open, 'src') + tag.slice(open.length);
  });
  if (/<script\b(?![^>]*>[\s\S]*?<\/script\b[^>]*>)/i.test(result)) {
    throw new Error(view + ' contains an unclosed script tag');
  }
  // Every stylesheet link is pinned, so one written in a form this tool does not rewrite (a
  // single-quoted or unquoted rel, spaces around '=', another rel token beside it) is refused
  // rather than left unpinned.
  result = result.replace(/<link\b[^>]*>/gi, tag => {
    const rel = /\srel\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))/i.exec(tag);
    const tokens = rel ? (rel[1] ?? rel[2] ?? rel[3]).toLowerCase().split(/\s+/) : [];
    if (!tokens.includes('stylesheet')) {
      return tag;
    }
    if (!/\srel="stylesheet"/i.test(tag)) {
      throw new Error(view + ' links a stylesheet without rel="stylesheet" exactly: ' + tag);
    }
    return pin(view, tag, 'href');
  });
  if (/<style\b/i.test(result)) {
    throw new Error(view + ' contains an inline style element');
  }
  return result;
}

/**
 * Checks (or with {@code write} rewrites) every workspace view.
 *
 * @returns {string[]} the views whose pins were stale
 */
function synchronize(write = false) {
  const stale = [];
  const check = (view, rewrite) => {
    const file = join(web, view);
    const source = readFileSync(file, 'utf8');
    const result = rewrite(view, source);
    if (result !== source) {
      stale.push(view);
      if (write) writeFileSync(file, result);
    }
  };
  for (const view of views) {
    check(view, refresh);
  }
  for (const view of included) {
    check(view, (name, source) => chartScripts.refresh('src/main/webapp/' + name, source));
  }
  return stale;
}

if (require.main === module) {
  const write = process.argv.includes('--write');
  const stale = synchronize(write);
  if (!write && stale.length) {
    console.error('Run node scripts/schedule-workspace-integrity.js --write to update', stale);
    process.exitCode = 1;
  }
}

module.exports = { synchronize, refresh, integrity, assetOf, views, included, web };
