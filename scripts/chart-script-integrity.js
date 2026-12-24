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

// One attribute of an opening tag, read as the HTML parser reads it: a name, then optionally '='
// and a double-quoted, single-quoted or unquoted value. Sticky, so a scan walks the attributes in
// order and never matches text inside a quoted value.
const ATTRIBUTE = /\s+([^\s"'<>\/=]+)(?:\s*=\s*(?:"[^"]*"|'[^']*'|[^\s"'<>]+))?/y;

/**
 * The attributes of an opening tag, in order, as the HTML parser reads them: what looks like an
 * attribute inside another one's quoted value is not one. A tag whose attributes cannot be read to
 * its end is refused.
 *
 * @param view the file the tag is in, for the error message
 * @param tag the opening tag, from '<' to its '>'
 * @returns {{name: string, text: string, start: number, end: number}[]} each attribute's name in
 *     lower case, its source without the space before it, and where that source lies in the tag
 */
function attributesOf(view, tag) {
  // A JSP expression or EL inside an attribute may hold quotes of its own; read the attributes
  // with each one blanked to the same length, so positions still point into the real tag.
  const masked = tag.replace(/<%[\s\S]*?%>|\$\{[^}]*\}/g, server => '_'.repeat(server.length));
  const name = /^<[a-z][\w:-]*/i.exec(masked);
  if (!name) throw Error(view + ' has a tag this tool cannot read: ' + tag);
  const attributes = [];
  let end = name[0].length;
  ATTRIBUTE.lastIndex = end;
  for (let attribute; (attribute = ATTRIBUTE.exec(masked));) {
    end = ATTRIBUTE.lastIndex;
    const start = attribute.index + attribute[0].search(/\S/);
    attributes.push({name: attribute[1].toLowerCase(), text: tag.slice(start, end), start, end});
  }
  if (!/^\s*\/?>$/.test(masked.slice(end))) throw Error(view + ' has a tag this tool cannot read: ' + tag);
  return attributes;
}

/**
 * The one attribute of a tag that carries an address, written {@code name="address"}.
 *
 * @param view the file the tag is in, for the error message
 * @param tag the opening tag, from '<' to its '>'
 * @param name the attribute, {@code src} or {@code href}
 * @returns {string | null} the address; null when the tag has none in that form
 */
function addressOf(view, tag, name) {
  const found = attributesOf(view, tag).filter(attribute => attribute.name === name);
  // The browser keeps the first of two, so a second one would hide which file the pin is of.
  if (found.length > 1) throw Error(view + ' has more than one ' + name + ' attribute: ' + tag);
  return found.length ? /^[a-z]+="([^"]+)"$/.exec(found[0].text)?.[1] ?? null : null;
}

/**
 * Gives an opening tag exactly one integrity attribute, {@code integrity="<value>"}.
 *
 * <p>An existing integrity attribute is replaced in place whatever its form: quoted either way,
 * unquoted, spaced around '=', in any case, or with no value at all. The browser keeps the first
 * of two, so a second one would never be enforced: a tag that already has two is refused.
 *
 * @param view the file the tag is in, for the error message
 * @param tag the opening tag, from '<' to its '>'
 * @param address the attribute that carries the address ({@code src} or {@code href}); a new pin is
 *     added after it
 * @param value the SHA-384 value to pin
 * @returns the tag with its one pin
 */
function setIntegrity(view, tag, address, value) {
  const attributes = attributesOf(view, tag);
  const existing = attributes.filter(attribute => attribute.name === 'integrity');
  if (existing.length > 1) throw Error(view + ' has more than one integrity attribute: ' + tag);
  const pin = ' integrity="' + value + '"';
  if (existing.length === 1) {
    // The space before the attribute goes with it; the pin brings its own.
    return tag.slice(0, existing[0].start).trimEnd() + pin + tag.slice(existing[0].end);
  }
  const at = attributes.find(attribute => attribute.name === address);
  if (!at) throw Error(view + ' has a tag without its address: ' + tag);
  return tag.slice(0, at.end) + pin + tag.slice(at.end);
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
    const src = addressOf(view, tag, 'src');
    if (!src || markup.slice(start, end).trim().toLowerCase() !== '</script') {
      throw Error(view + ' contains an inline script or an invalid closing tag');
    }
    const file = asset(view, src);
    if (!file) return tag;
    return setIntegrity(view, tag, 'src', integrity(file));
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

module.exports = {check, views, root, integrity, refresh, setIntegrity, attributesOf, addressOf};
