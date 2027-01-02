/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp'), 'utf8');
const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/waitinglist/displayWaitingList.js'), 'utf8');

for (const patients of [1, 2]) {
  test(`waiting-list scheduling keeps patient, date and window arguments aligned for ${patients} patient rows`, () => {
    const linkMatch = /<a href="#" data-on-click="waitinglist\.makeAppointment"([\s\S]*?)>/.exec(jsp);
    assert.ok(linkMatch, 'the actual appointment link must use data-on-click="waitinglist.makeAppointment"');
    assert.ok(!linkMatch[1].includes('patientName'), 'the appointment handler must omit the unused patient name');
    assert.match(jsp, /data-flip-view-url="\$\{pageContext\.request\.contextPath\}\/schedule\/FlipView"/);
    assert.match(jsp, /data-original-page="\$\{pageContext\.request\.contextPath\}\/waitinglist\/SetupDisplayWaitingList"/);

    const provider = { selectedIndex: 0, options: [{ value: 'provider&42' }] };
    let opened;
    let starter;
    let clickHandlers;
    vm.runInNewContext(js, {
      carlosPage: {
        start: (name, fn) => { if (name === 'waitinglist.display') starter = fn; },
        on: (type, handlers) => { if (type === 'click') clickHandlers = handlers; },
      },
      document: { forms: [{ selectedProvider: patients > 1 ? [provider] : provider }] },
      window: { open: (url, title, properties) => { opened = { url, properties }; return null; } },
      encodeURIComponent,
    });
    starter({
      dataset: {
        flipViewUrl: '/carlos/schedule/FlipView',
        originalPage: '/carlos/waitinglist/SetupDisplayWaitingList',
        rowCount: String(patients),
      },
      querySelectorAll: () => [],
    });
    clickHandlers['waitinglist.makeAppointment'](
      { dataset: { rowIndex: '0', patient: '17', today: '2026-11-09' } },
      { preventDefault: () => {} },
    );
    const url = new URL(opened.url, 'http://localhost');
    assert.equal(url.pathname, '/carlos/schedule/FlipView');
    assert.equal(url.searchParams.get('provider_no'), 'provider&42');
    assert.equal(url.searchParams.get('demographic_no'), '17');
    assert.equal(url.searchParams.get('startDate'), '2026-11-09');
    assert.equal(url.searchParams.get('originalpage'), '/carlos/waitinglist/SetupDisplayWaitingList');
    assert.match(opened.properties, /^height=400,width=780,/);
  });
}
