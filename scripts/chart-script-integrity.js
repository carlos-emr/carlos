#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const {createHash} = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');

const root = path.resolve(__dirname, '..');
const web = 'src/main/webapp/';
const views = [
  'docs/chartspace/chartspace-mockup.html',
  ...[
    'admin/configureFax.jsp',
    'admin/faxStatusResults.jspf',
    'admin/manageFaxes.jsp',
    'admin/echartDisplaySettings.jsp',
    'casemgmt/ChartNotes.jsp',
    'casemgmt/ChartNotesAjax.jsp',
    'casemgmt/close.jsp',
    'casemgmt/displayNote.jsp',
    'casemgmt/forward.jsp',
    'casemgmt/newCaseManagementView.jsp',
    'casemgmt/newEncounterHeader.jsp',
    'casemgmt/newEncounterLayout.jsp',
    'casemgmt/newNavigation.jsp',
    'casemgmt/noteIssueList.jsp',
    'casemgmt/notePrintControl.jspf',
    'casemgmt/rightColumn.jsp',
    'chartspace/chartSpace.jsp',
    'encounter/Index2.jsp',
    'encounter/close.jsp',
    'encounter/oscarMeasurements/newMeasurementMap.jsp',
    'encounter/oscarMeasurements/remapMeasurementMap.jsp',
    'includes/global-head.jspf',
    'includes/spinner.jspf',
    'provider/cpp_preferences.jsp',
    'provider/mainMenu.jsp',
    'provider/providerpreference.jsp'
  ].map(name => web + 'WEB-INF/jsp/' + name),
  web + 'WEB-INF/jspf/carlos-phone-input.jspf',
  web + 'WEB-INF/jspf/csrf-token.jspf',
  web + 'js/newCaseManagementView.js.jsp'
];

// These three same-origin endpoints still generate a different program for each request.
const dynamic = new Set(['/csrfguard', '/casemgmt/ViewNewEncounterLayoutJs', '/js/newCaseManagementView.js.jsp']);

function integrity(file) {
  return 'sha384-' + createHash('sha384').update(fs.readFileSync(path.join(root, file))).digest('base64');
}

function asset(view, src) {
  const url = src.split('?')[0].replace(/^(?:\$\{[^}]+\}|<%=.*?%>)/, '');
  if (dynamic.has(url)) return null;
  if (view.endsWith('.html')) return path.join(path.dirname(view), url);
  if (!/^\/(?:library|js|share|form)\/[\w./-]+\.js$/.test(url)) throw Error(view + ' has an unknown script ' + src);
  return web + url.slice(1);
}

function refresh(view, markup) {
  // Only rewrite opening tags. Quoted JSP expressions in attributes may contain '>'.
  const scripts = /<script\b(?:[^<>"']|"[^"]*"|'[^']*')*>/gi;
  let remaining = (markup.match(/<script\b/gi) || []).length;
  const linked = markup.replace(scripts, (tag, offset) => {
    remaining--;
    // Require the next token to be the exact closing tag, even for dynamic sources.
    // Reject malformed markup instead of trying to repair it as a browser would.
    const start = offset + tag.length;
    const end = markup.indexOf('>', start);
    if (end < 0) throw Error(view + ' contains an unrecognized script tag');
    const match = tag.match(/\ssrc="([^"]+)"/);
    if (!match || markup.slice(start, end).trim().toLowerCase() !== '</script') {
      throw Error(view + ' contains an inline script or an invalid closing tag');
    }
    const file = asset(view, match[1]);
    if (!file) return tag;
    return tag.replace(/\s+integrity="[^"]*"/, '')
      .replace(match[0], match[0] + ' integrity="' + integrity(file) + '"');
  });
  if (remaining) throw Error(view + ' contains an unrecognized script tag');
  return linked.replace(/(data-(\w+)-src="([^"]+)"\s+data-\2-integrity=")[^"]*"/g,
    (_, prefix, name, src) => prefix + integrity(asset(view, src)) + '"');
}

function check(write = false) {
  const changed = [];
  const calendar = web + 'share/calendar/calendar.js';
  const loader = path.join(root, calendar);
  const current = fs.readFileSync(loader, 'utf8');
  const updated = current.replace(/"([^"]+\.js)": "sha384-[^"]*"/g,
    (_, file) => '"' + file + '": "' + integrity(web + 'library/flatpickr/' + file) + '"');
  if (current !== updated) {
    changed.push(calendar);
    if (write) fs.writeFileSync(loader, updated);
  }
  for (const view of views) {
    const filename = path.join(root, view);
    const source = fs.readFileSync(filename, 'utf8');
    const updated = refresh(view, source);
    if (updated !== source) {
      changed.push(view);
      if (write) fs.writeFileSync(filename, updated);
    }
  }
  return changed;
}

if (require.main === module) {
  const write = process.argv.includes('--write');
  const changed = check(write);
  if (changed.length) {
    console.log(changed.join('\n'));
    if (!write) process.exitCode = 1;
  }
}

module.exports = {check, views, root, integrity, refresh};
