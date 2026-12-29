#!/usr/bin/env node
// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';

const { createHash } = require('node:crypto');
const { readFileSync, writeFileSync } = require('node:fs');
const { resolve, join } = require('node:path');

const main = resolve(__dirname, '../src/main');
const web = join(main, 'webapp');
const pages = [
  'edit.jsp', 'add.jsp', 'edit-form-personal.jsp', 'edit-form-clinical.jsp',
  'edit-view.jsp', 'add-form-personal.jsp', 'add-form-clinical.jsp', 'record-labels.jspf',
  'displayHealthCareTeam.jsp', 'manageHealthCareTeam.jsp', 'manageFirstNationsModule.jsp',
  'displayFirstNationsModule.jsp', 'zdemographicfulltitlesearch.jsp', 'demographicswipe.jsp',
  'zdemographicswipe.jsp', 'addnewdemographicswipe.jsp', 'demographicaddarecord.jsp', 'footer.jsp',
  'demographicupdatearecord.jsp', 'addEditContact.jsp', 'addEditProfessionalContact.jsp', 'close.jsp',
  'record-calendar-language.jspf', 'record-policy.jspf', 'record-extension.jspf',
  '../includes/global-head.jspf', '../../jspf/carlos-phone-input.jspf',
  '../../jspf/demographic-field-length-limits.jspf',
];

function digest(asset) {
  return 'sha384-' + createHash('sha384').update(readFileSync(join(web, asset))).digest('base64');
}

// This build check only accepts empty, explicitly closed script elements in the checked-in JSPs.
// Skip embedded JSP expressions and output tags before looking for the end of the start tag.
function startTagEnd(file, source, offset) {
  const boundary = /<%|<carlos:encode\b|>/gi;
  boundary.lastIndex = offset;
  for (let match; (match = boundary.exec(source));) {
    if (match[0] === '>') return match.index;
    const end = source.indexOf(match[0] === '<%' ? '%>' : '/>', boundary.lastIndex);
    if (end < 0) break;
    boundary.lastIndex = end + 2;
  }
  throw new Error(file + ' contains an incomplete script tag');
}

function pinScript(file, tag, attributes) {
  const src = attributes.match(/\ssrc="([^"]+)"/)?.[1];
  if (!src) throw new Error(file + ' contains an inline script');
  const asset = src.replace(/^(?:\$\{[^}]+\}|<%=.*?%>)\//, '');
  if (asset === 'csrfguard') return tag; // Session-dependent servlet.
  if (asset === 'demographic/ViewDemographicEditDemographicJs?asset=extension'
      && attributes.includes('integrity="${carlos:forHtmlAttribute(recordScripts.extensionIntegrity)}"')) return tag;
  if (!/^[\w./-]+\.js$/.test(asset) || asset.includes('..')) throw new Error(file + ' has unknown asset ' + asset);
  return tag.replace(/\s+integrity="[^"]*"/, '')
    .replace('src="' + src + '"', 'src="' + src + '" integrity="' + digest(asset) + '"');
}

function checkView(file, source) {
  if (/\s+on(?:click|load|error|change|input|submit|blur|focus|key\w+|mouse\w+|pointer\w+)\s*=|(?:href|src)\s*=\s*["']?\s*javascript:/i.test(source)) {
    throw new Error(file + ' contains inline event code');
  }
  const start = /<script(?=[\s/>])/gi;
  const parts = [];
  let offset = 0;
  for (let match; (match = start.exec(source));) {
    const end = startTagEnd(file, source, start.lastIndex);
    const close = source.indexOf('>', end + 1);
    if (close < 0 || source.slice(end + 1, close).trim().toLowerCase() !== '</script') {
      throw new Error(file + ' contains an inline or unclosed script');
    }
    const tag = source.slice(match.index, end + 1);
    parts.push(source.slice(offset, match.index), pinScript(file, tag, source.slice(start.lastIndex, end)));
    offset = end + 1;
    start.lastIndex = close + 1;
  }
  parts.push(source.slice(offset));
  return parts.join('');
}

function synchronize(write = false) {
  const changed = [];
  function sync(file, transform) {
    const source = readFileSync(file, 'utf8');
    const result = transform(source);
    if (result === source) return;
    changed.push(file);
    if (write) writeFileSync(file, result);
  }
  for (const page of pages) {
    sync(join(web, 'WEB-INF/jsp/demographic', page), source => checkView(page, source));
  }
  const filter = join(main, 'java/io/github/carlos_emr/carlos/app/LogoutBroadcastFilter.java');
  sync(filter, source => {
    if (!source.includes('/share/javascript/logoutBroadcast.js') || !source.includes('integrity=\\"sha384-')) {
      throw new Error('Missing linked logout script or integrity attribute');
    }
    return source.replace(/sha384-[A-Za-z0-9+/=]+/, digest('share/javascript/logoutBroadcast.js'));
  });
  return changed;
}

if (require.main === module) {
  const write = process.argv.includes('--write');
  const changed = synchronize(write);
  if (!write && changed.length) {
    console.error('Run node scripts/sync-master-record-integrity.js --write to update', changed);
    process.exitCode = 1;
  }
}

module.exports = { synchronize, checkView };
