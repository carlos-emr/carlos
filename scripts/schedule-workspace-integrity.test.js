/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';

const assert = require('node:assert/strict');
const { createHash } = require('node:crypto');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const test = require('node:test');
const { assetOf, included, integrity, refresh, synchronize, web } = require('./schedule-workspace-integrity');

const CONTEXT = '${carlos:forHtmlAttribute(pageContext.request.contextPath)}';
const CORE = 'library/fullcalendar/7.2.0/fullcalendar.global.js';

test('Schedule Workspace views pin the SHA-384 of every linked script and stylesheet', () => {
  assert.deepEqual(synchronize(), [], 'Run node scripts/schedule-workspace-integrity.js --write');
});

test('the vendored FullCalendar 7.2.0 files are the published bytes', () => {
  // The sha256 of each file as unpacked from fullcalendar-7.2.0.tgz and
  // fullcalendar-scheduler-7.2.0.tgz (see library/fullcalendar/7.2.0/README.md).
  const published = {
    'fullcalendar.global.js': 'aa5f9e0d',
    'fullcalendar-scheduler.global.js': 'e820d4fd',
  };
  for (const [file, prefix] of Object.entries(published)) {
    const digest = createHash('sha256')
      .update(readFileSync(join(web, 'library/fullcalendar/7.2.0', file))).digest('hex');
    assert.ok(digest.startsWith(prefix), file + ' differs from the published 7.2.0 file');
  }
});

test('a pinned link resolves to the served asset, without context path or query string', () => {
  assert.equal(assetOf('view', CONTEXT + '/' + CORE + '?v=1'), CORE);
  assert.equal(assetOf('view', CONTEXT + '/js/schedule-workspace/workspace-api.js'),
    'js/schedule-workspace/workspace-api.js');
  assert.equal(assetOf('view', CONTEXT + '/library/fullcalendar/7.2.0/locales/pt-br/global.js'),
    'library/fullcalendar/7.2.0/locales/pt-br/global.js');
});

test('a view may not link a file outside the workspace and FullCalendar assets', () => {
  for (const url of [
    CONTEXT + '/js/jquery.js',
    CONTEXT + '/js/schedule-workspace/../../WEB-INF/web.xml',
    'https://cdn.example.test/fullcalendar.js',
    CONTEXT + '/library/fullcalendar/7.1.0/fullcalendar.global.js',
    CONTEXT + '/csrfguard',
  ]) {
    assert.throws(() => assetOf('view', url), /unknown asset/, url);
  }
});

test('refresh adds and corrects SRI values and leaves a pinned view unchanged', () => {
  const link = '<script src="' + CONTEXT + '/' + CORE + '"></script>';
  const pinned = refresh('view', link);
  // The pin is the file's digest, added right after the address; nothing else in the tag changes.
  // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- 'pinned' is the SRI tool's output for the fixed tag built above; the test compares strings and never renders or serves them.
  assert.equal(pinned.replace(/ integrity="[^"]*"/, ''), link);
  assert.equal(/ integrity="([^"]*)"/.exec(pinned)[1], integrity(CORE));
  // nosemgrep: javascript.lang.security.audit.unknown-value-with-script-tag.unknown-value-with-script-tag -- 'pinned' is the SRI tool's output for the fixed tag built above; the test compares strings and never renders or serves them.
  assert.equal(pinned.indexOf(' integrity='), link.indexOf('></script>'));
  assert.match(pinned, /integrity="sha384-[A-Za-z0-9+/]{64}"/);
  assert.equal(refresh('view', pinned), pinned);
  const stale = pinned.replace(/sha384-[^"]+/, 'sha384-stale');
  assert.equal(refresh('view', stale), pinned);

  const sheet = '<link rel="stylesheet" href="' + CONTEXT + '/library/fullcalendar/7.2.0/skeleton.css">';
  assert.match(refresh('view', sheet), /href="[^"]+skeleton\.css" integrity="sha384-/);
});

test('refresh replaces an existing integrity attribute whatever its quoting, and refuses two', () => {
  const address = 'src="' + CONTEXT + '/' + CORE + '"';
  for (const old of [" integrity='sha384-stale'", ' integrity=sha384-stale', ' integrity = "sha384-stale"',
    ' INTEGRITY="sha384-stale"']) {
    const tag = '<script' + old + ' ' + address + '></script>';
    const pinned = refresh('view', tag);
    assert.equal((pinned.match(/\sintegrity\s*=/gi) || []).length, 1, 'one integrity attribute: ' + old);
    assert.equal(/ integrity="([^"]*)"/.exec(pinned)[1], integrity(CORE), old);
    assert.equal(refresh('view', pinned), pinned);
  }
  const sheet = "<link rel=\"stylesheet\" integrity='sha384-stale' href=\"" + CONTEXT
    + '/library/fullcalendar/7.2.0/skeleton.css">';
  assert.equal((refresh('view', sheet).match(/\sintegrity\s*=/gi) || []).length, 1);
  assert.throws(() => refresh('view', '<script integrity="a" ' + address + " integrity='b'></script>"),
    /more than one integrity attribute/);
});

test('refresh replaces a valueless integrity attribute on a script or a stylesheet', () => {
  const address = 'src="' + CONTEXT + '/' + CORE + '"';
  for (const tag of ['<script integrity ' + address + '></script>', '<script INTEGRITY ' + address + '></script>',
    '<script ' + address + ' integrity></script>', '<script ' + address + ' integrity\n></script>']) {
    const pinned = refresh('view', tag);
    assert.equal((pinned.match(/\sintegrity\b/gi) || []).length, 1, 'one integrity attribute: ' + tag);
    assert.equal(/ integrity="([^"]*)"/.exec(pinned)[1], integrity(CORE), tag);
    assert.equal(refresh('view', pinned), pinned);
  }
  const href = 'href="' + CONTEXT + '/library/fullcalendar/7.2.0/skeleton.css"';
  for (const sheet of ['<link rel="stylesheet" integrity ' + href + '>', '<link rel="stylesheet" ' + href + ' integrity>',
    '<link rel="stylesheet" ' + href + ' integrity />']) {
    const pinned = refresh('view', sheet);
    assert.equal((pinned.match(/\sintegrity\b/gi) || []).length, 1, 'one integrity attribute: ' + sheet);
    assert.equal(/ integrity="([^"]*)"/.exec(pinned)[1],
      integrity('library/fullcalendar/7.2.0/skeleton.css'), sheet);
  }
  assert.throws(() => refresh('view', '<script integrity ' + address + ' integrity="b"></script>'),
    /more than one integrity attribute/);
  // An address or a rel inside another attribute's value is not the tag's own.
  const decoy = refresh('view', '<script data-note=\' src="' + CONTEXT + '/' + CORE + '"\' src="' + CONTEXT
    + '/js/schedule-workspace/workspace-api.js"></script>');
  assert.equal(/ integrity="([^"]*)"/.exec(decoy)[1], integrity('js/schedule-workspace/workspace-api.js'));
  assert.match(decoy, /workspace-api\.js" integrity="[^"]+"><\/script>$/, 'the pin follows the real address');
  const sheetDecoy = refresh('view', '<link data-note=\' rel="icon"\' rel="stylesheet" ' + href + '>');
  assert.equal(/ integrity="([^"]*)"/.exec(sheetDecoy)[1], integrity('library/fullcalendar/7.2.0/skeleton.css'));
  assert.throws(() => refresh('view', '<script ' + address + ' ' + address + '></script>'), /more than one src attribute/);
  assert.throws(() => refresh('view', '<link rel="icon" rel="stylesheet" ' + href + '>'), /rel="stylesheet" exactly/);
  // The word inside another attribute's value is not an attribute.
  const noted = refresh('view', '<script data-note=" integrity" ' + address + '></script>');
  assert.match(noted, /data-note=" integrity" src="[^"]+" integrity="sha384-/);
});

test('the check covers the shared menu and CSRF bootstrap the workspace includes', () => {
  assert.deepEqual(included, ['WEB-INF/jsp/provider/mainMenu.jsp', 'WEB-INF/jspf/csrf-token.jspf']);
  const menu = readFileSync(join(web, included[0]), 'utf8');
  assert.match(menu, /\/share\/javascript\/mainMenu\.js\?v=\$\{carlos:forUriComponent\(carlos:assetVersion\(\)\)\}" integrity="sha384-/);
  // The workspace page includes it, so a stale menu pin would block the menu there.
  const page = readFileSync(join(web, 'WEB-INF/jsp/schedule/workspace.jsp'), 'utf8');
  assert.match(page, /<jsp:include page="\/WEB-INF\/jsp\/provider\/mainMenu\.jsp"\/>/);
  assert.match(page, /<%@ include file="\/WEB-INF\/jspf\/csrf-token\.jspf" %>/);
  // The menu can hold the clinic's own help panel, which only this sheet keeps closed until asked for.
  assert.match(page, /\/css\/helpdetails\.css\?v=\$\{carlos:forUriComponent\(schedulePage\.assetVersion\)\}" integrity="sha384-/);
});

test('refresh refuses executable markup the workspace policy would block or that bypasses it', () => {
  const pinned = refresh('view', '<script src="' + CONTEXT + '/' + CORE + '"></script>');
  for (const markup of [
    '<script>start()</script>',
    '<button onclick="save()">Save</button>',
    '<form onsubmit="return check()"></form>',
    '<a href="javascript:popup()">x</a>',
    '<% out.print(1); %>',
    '<%= request.getParameter("x") %>',
    '<style>.x{color:red}</style>',
    pinned.replace('</script>', 'start()</script>'),
  ]) {
    assert.throws(() => refresh('view', markup), undefined, markup);
  }
  assert.throws(() => refresh('view', pinned.replace('</script>', '')), /unclosed/);
  assert.throws(() => refresh('view', '<script src="' + CONTEXT + '/js/schedule-workspace/missing.js"></script>'),
    /does not exist/);
});

test('refresh refuses a stylesheet link it would not pin, and leaves other links alone', () => {
  const href = ' href="' + CONTEXT + '/library/fullcalendar/7.2.0/skeleton.css"';
  for (const rel of ["rel='stylesheet'", 'rel = "stylesheet"', 'rel=stylesheet', 'rel="alternate stylesheet"',
    'rel="stylesheet preload"', 'rel="style&#115;heet"', 'rel="&#x73;tylesheet"', 'rel="${relation}"']) {
    assert.throws(() => refresh('view', '<link ' + rel + href + '>'), /rel="stylesheet" exactly/, rel);
  }
  assert.match(refresh('view', '<link REL="stylesheet"' + href + '>'), /integrity="sha384-/);
  const icon = '<link rel="icon" href="' + CONTEXT + '/images/FAKE.ico">';
  assert.equal(refresh('view', icon), icon);
});

test('directives and JSP comments are not scriptlets', () => {
  const markup = '<%@ page contentType="text/html; charset=UTF-8" %>\n<%-- comment --%>\n<p>x</p>';
  assert.equal(refresh('view', markup), markup);
});

test('the served FullCalendar files exist below the web root', () => {
  for (const asset of [CORE,
    'library/fullcalendar/7.2.0/fullcalendar-scheduler.global.js',
    'library/fullcalendar/7.2.0/skeleton.css',
    'library/fullcalendar/7.2.0/themes/classic/global.js',
    'library/fullcalendar/7.2.0/themes/classic/theme.css',
    'library/fullcalendar/7.2.0/themes/classic/palette.css',
    'library/fullcalendar/7.2.0/locales/fr/global.js',
    'library/fullcalendar/7.2.0/locales/es/global.js',
    'library/fullcalendar/7.2.0/locales/pl/global.js',
    'library/fullcalendar/7.2.0/locales/pt-br/global.js']) {
    assert.match(integrity(asset), /^sha384-/, asset);
  }
});
