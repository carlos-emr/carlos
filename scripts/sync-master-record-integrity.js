#!/usr/bin/env node
// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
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
  'zdemographicswipe.jsp', 'addnewdemographicswipe.jsp', 'demographicaddarecord.jsp',
  'demographicupdatearecord.jsp', 'addEditContact.jsp', 'addEditProfessionalContact.jsp',
  'record-calendar-language.jspf', 'record-policy.jspf', 'record-extension.jspf',
  '../includes/global-head.jspf', '../../jspf/carlos-phone-input.jspf',
  '../../jspf/demographic-field-length-limits.jspf',
];

function digest(asset) {
  return 'sha384-' + createHash('sha384').update(readFileSync(join(web, asset))).digest('base64');
}

function checkView(file, source) {
  if (/\s+on(?:click|load|error|change|input|submit|blur|focus|key\w+|mouse\w+|pointer\w+)\s*=|(?:href|src)\s*=\s*["']?\s*javascript:/i.test(source)) {
    throw new Error(file + ' contains inline event code');
  }
  return source.replace(/<script\b((?:<%[\s\S]*?%>|<carlos:encode[\s\S]*?\/>|[^>])*)>([\s\S]*?)<\/script\s*>/gi,
    (tag, attributes, body) => {
      const src = attributes.match(/\bsrc="([^"]+)"/)?.[1];
      if (!src || body.trim()) throw new Error(file + ' contains an inline script');
      const asset = src.replace(/^(?:\$\{[^}]+\}|<%=.*?%>)\//, '');
      if (asset === 'csrfguard') return tag; // Session-dependent servlet.
      if (asset === 'demographic/ViewDemographicEditDemographicJs?asset=extension'
          && attributes.includes('integrity="${carlos:forHtmlAttribute(recordScripts.extensionIntegrity)}"')) return tag;
      if (!/^[\w./-]+\.js$/.test(asset) || asset.includes('..')) throw new Error(file + ' has unknown asset ' + asset);
      return tag.replace(/\s+integrity="[^"]*"/, '')
        .replace('src="' + src + '"', 'src="' + src + '" integrity="' + digest(asset) + '"');
    });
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
    if (!source.includes('/js/carlos-logout.js') || !source.includes('integrity=\\"sha384-')) {
      throw new Error('Missing linked logout script or integrity attribute');
    }
    return source.replace(/sha384-[A-Za-z0-9+/=]+/, digest('js/carlos-logout.js'));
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
