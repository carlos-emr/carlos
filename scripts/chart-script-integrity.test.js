/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const {check, views, root, integrity, refresh} = require('./chart-script-integrity');

test('chart views and fragments contain no executable inline markup', () => {
  for (const view of views) {
    const markup = fs.readFileSync(path.join(root, view), 'utf8');
    assert.doesNotMatch(markup, /\son[a-z]+\s*=|(?:href|action|src)\s*=\s*["']?\s*javascript:/i, view);
    assert.doesNotThrow(() => refresh(view, markup), view);
  }
});

test('script checks accept whitespace in end tags and reject inline or incomplete tags', () => {
  const tag = '<script src="<%= request.getContextPath() %>/js/global.js"></SCRIPT  >';
  const pinned = refresh('example.jsp', tag);
  assert.ok(pinned.includes(integrity('src/main/webapp/js/global.js')));
  assert.equal(refresh('example.jsp', pinned), pinned);
  assert.throws(() => refresh('example.jsp', '<script>work()</script >'), /inline script/);
  assert.throws(() => refresh('example.jsp', tag.replace('></SCRIPT', '>work()</SCRIPT')), /inline script/);
  // A second, valid tag must not hide the malformed closing tag before it.
  const adjacent = '<script src="/js/global.js"></script\t\n extra><script src="/js/global.js"></script>';
  assert.throws(() => refresh('example.jsp', adjacent), /invalid closing tag/);
  assert.throws(() => refresh('example.jsp', '<script src="/js/global.js">'), /unrecognized script tag/);
});

test('an old pin is replaced whatever its form, and a JSP expression with quotes is read as one value', () => {
  const value = integrity('src/main/webapp/js/global.js');
  const src = 'src="<%= request.getContextPath() %>/js/global.js"';
  const data = 'data-mode="<%= "a".equals(mode) ? "on" : "off" %>"';
  for (const old of ['', ' integrity', " integrity='sha384-stale'", ' integrity=sha384-stale',
    ' INTEGRITY = "sha384-stale"']) {
    for (const tag of ['<script ' + data + old + ' ' + src + '></script>', '<script ' + src + ' ' + data + old + '></script>']) {
      const pinned = refresh('example.jsp', tag);
      assert.equal((pinned.match(/\sintegrity\b/gi) || []).length, 1, tag);
      assert.ok(pinned.includes(' integrity="' + value + '"'), tag);
      assert.ok(pinned.includes(data), 'the expression is kept: ' + tag);
      assert.equal(refresh('example.jsp', pinned), pinned);
    }
  }
  assert.throws(() => refresh('example.jsp', '<script integrity ' + src + ' integrity="x"></script>'),
    /more than one integrity attribute/);
});

test('chart and shared script integrity matches the shipped files, including deferred assets', () => {
  assert.deepEqual(check(), [], 'Run node scripts/chart-script-integrity.js --write after editing linked scripts');
  const jsp = fs.readFileSync(path.join(root, 'src/main/webapp/WEB-INF/jsp/chartspace/chartSpace.jsp'), 'utf8');
  for (const name of ['editor', 'jquery', 'loader']) {
    assert.ok(jsp.includes('data-' + name + '-integrity="sha384-'), name);
  }
  const filter = fs.readFileSync(path.join(root, 'src/main/java/io/github/carlos_emr/carlos/app/LogoutBroadcastFilter.java'), 'utf8');
  assert.ok(filter.includes(integrity('src/main/webapp/share/javascript/logoutBroadcast.js')));
});
