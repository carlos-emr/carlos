/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const {check, views, root, integrity} = require('./chart-script-integrity');

test('chart views and fragments contain no executable inline markup', () => {
  for (const view of views) {
    const markup = fs.readFileSync(path.join(root, view), 'utf8')
      .replace(/<%--[\s\S]*?--%>|<!--[\s\S]*?-->/g, '');
    assert.doesNotMatch(markup, /\son[a-z]+\s*=|(?:href|action|src)\s*=\s*["']\s*javascript:/i, view);
    for (const [tag] of markup.matchAll(/<script\b[\s\S]*?<\/script>/gi)) {
      assert.match(tag, /\ssrc="[^"]+"/, view);
      assert.match(tag, /(?<!%)>\s*<\/script>$/i, view);
    }
  }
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
