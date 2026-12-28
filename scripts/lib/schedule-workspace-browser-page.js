/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
'use strict';

// Opens the Schedule Workspace (#7452) in a browser with its own scripts, stylesheets and FullCalendar, and
// answers its requests with FAKE data: for what depends on real sizes, places and pointers, which the
// stand-in of schedule-workspace-calendar-sandbox.js does not have. No server is needed.

const fs = require('node:fs');
const path = require('node:path');

const webapp = path.resolve(__dirname, '../../src/main/webapp');
const TYPES = {'.js': 'text/javascript', '.css': 'text/css', '.png': 'image/png', '.gif': 'image/gif', '.woff2': 'font/woff2'};

/** The stylesheets and scripts workspace.jsp links, in its order; a locale is linked only for its language. */
function linkedFiles() {
  const jsp = fs.readFileSync(path.join(webapp, 'WEB-INF/jsp/schedule/workspace.jsp'), 'utf8');
  return Array.from(jsp.matchAll(/contextPath\)\}(\/(?:css|js|library)\/[^"?]+\.(?:css|js))/g), (link) => link[1])
    .filter((file) => !file.includes('/locales/'));
}

/** The page around the calendar, with the elements the scripts fill. */
function html(config) {
  const files = linkedFiles();
  const settings = JSON.stringify(config).replace(/&/g, '&amp;').replace(/"/g, '&quot;');
  return `<!DOCTYPE html><html lang="en"><head><meta charset="UTF-8"><title>FAKE schedule</title>
    ${files.filter((file) => file.endsWith('.css')).map((file) => `<link rel="stylesheet" href="/carlos${file}">`).join('')}</head>
    <body class="sw-page" data-sw-config="${settings}"><div id="sw-frame" class="sw-frame">
    <div id="sw-header" class="sw-header"><button id="sw-date"><span id="sw-date-label"></span></button><span id="sw-week-provider"></span>
      <select id="sw-week-select" hidden></select></div>
    <main id="sw-main" class="sw-main"><div id="sw-loading" class="sw-loading"></div><div id="sw-print-title" class="sw-print-title"></div>
      <div id="sw-print-note" class="sw-print-title"></div><div id="sw-print-day" class="sw-print-day" hidden></div>
      <div id="sw-calendar" class="sw-calendar"></div><div id="sw-mini-months" class="sw-mini-months" hidden></div></main>
    <div id="sw-notices" class="sw-notices noprint" role="status"></div></div><div id="sw-tooltip" class="sw-tooltip" hidden></div>
    <input type="hidden" name="CSRF-TOKEN" value="FAKE-token">
    ${files.filter((file) => file.endsWith('.js')).map((file) => `<script src="/carlos${file}"></script>`).join('')}</body></html>`;
}

/**
 * Opens the page. range answers each read of the schedule: an object, or a function of the read's
 * parameters. config is merged over the settings of a day view. answers holds the dialogs' answers, in
 * their order (yes when there are none left).
 *
 * @returns {Promise<Object>} the page (tab), the forms posted to the server (posts) and the questions asked
 */
async function openWorkspace(browser, {range, config = {}, answers = [], viewport = {width: 1200, height: 800}}) {
  const context = await browser.newContext({viewport});
  const posts = [];
  const questions = [];
  const errors = [];
  const settings = {
    contextPath: '/carlos', mode: 'day', date: '2026-12-21', today: '2026-12-21', providerNo: '101', canDay: true, canMonth: true,
    canEdit: true, everyMin: 15, startHour: 8, endHour: 17, weekends: false, displayTimeline: false, refreshSeconds: 0, licenseKey: 'AGPL-My-Frontend-And-Backend-Are-Open-Source',
    labels: {}, ...config
  };
  await context.route('**/*', (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const file = path.join(webapp, url.pathname.replace(/^\/carlos/, ''));
    if (request.method() === 'POST') {
      posts.push({path: url.pathname, fields: Object.fromEntries(new URLSearchParams(request.postData() || ''))});
      return route.fulfill({contentType: 'application/json', body: '{"editVersion":"FAKE-2"}'});
    }
    if (url.pathname === '/carlos/schedule/workspace/events') {
      const asked = Object.fromEntries(url.searchParams);
      return route.fulfill({contentType: 'application/json', body: JSON.stringify(typeof range === 'function' ? range(asked) : range)});
    }
    if (url.pathname === '/carlos/schedule/workspace') return route.fulfill({contentType: 'text/html', body: html(settings)});
    if (url.pathname.startsWith('/carlos/') && fs.existsSync(file) && fs.statSync(file).isFile()) {
      return route.fulfill({contentType: TYPES[path.extname(file)] || 'application/octet-stream', body: fs.readFileSync(file)});
    }
    return route.fulfill({status: 404, body: ''});
  });
  const tab = await context.newPage();
  tab.on('dialog', (dialog) => {
    questions.push(dialog.message());
    return answers.length && !answers.shift() ? dialog.dismiss() : dialog.accept();
  });
  tab.on('pageerror', (error) => errors.push(String(error)));
  await tab.goto('http://carlos.invalid/carlos/schedule/workspace?mode=' + settings.mode);
  await tab.waitForFunction(() => document.querySelector('#sw-loading').hidden);
  return {tab, posts, questions, errors, close: () => context.close()};
}

module.exports = {openWorkspace, webapp};
