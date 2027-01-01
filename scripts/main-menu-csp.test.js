/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';

// The shared top menu (WEB-INF/jsp/provider/mainMenu.jsp) runs under a Content-Security-Policy of
// "script-src 'self'; script-src-attr 'none'" (issue #7452): it has no inline script, no inline
// event handler and no javascript: address, and share/javascript/mainMenu.js binds every entry
// from its data-menu-* attributes. These tests hold the page to that, and hold each entry to the
// exact helper call its old inline handler made, so the move changed nothing a user sees.

const assert = require('node:assert/strict');
const fs = require('node:fs');
const test = require('node:test');
const {loadMainMenu, menuFile} = require('./lib/main-menu-sandbox');
const {check: chartScriptIntegrity, views: pinnedViews} = require('./chart-script-integrity');

const jsp = fs.readFileSync(menuFile, 'utf8');
const bodyJsp = fs.readFileSync(require('node:path').join(__dirname, '../src/main/webapp/WEB-INF/jsp/provider/mainMenuBody.jsp'), 'utf8');
const itemsTag = fs.readFileSync(require('node:path').join(__dirname, '../src/main/webapp/WEB-INF/tags/provider/mainMenuItems.tag'), 'utf8');
const assembler = fs.readFileSync(require('node:path').join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/provider/web/MainMenuViewModelAssembler.java'), 'utf8');
const withoutComments = jsp.replace(/<%--[\s\S]*?--%>/g, '');
const bodyWithoutComments = (bodyJsp + '\n' + itemsTag).replace(/<%--[\s\S]*?--%>/g, '');
const markup = bodyWithoutComments;

// What each entry did before the move: [destination path, schedule-section, legacy call].
// A new menu entry needs a row here, which is the point: its behaviour is then pinned too.
const LEGACY = {
  searchUrl: ['/demographic/ViewSearch', false, u => ['popupPage2', [u]]],
  inboxUrl: ['/web/inboxhub/Inboxhub?method=displayInboxForm', true, u => ['popupInboxManager', [u, 800]]],
  unclaimedLabUrl: [null, true, u => ['popupInboxManager', [u, 800]]],
  ticklerUrl: ['/tickler/ViewTicklerMain', true, u => ['popupPage2', [u, 'ticklerPage']]],
  messengerUrl: ['/messenger/DisplayMessages?providerNo=', true, u => ['popupOscarRx', [600, 1024, u]]],
  consultationUrl: ['/encounter/IncomingConsultation?providerNo=', true, u => ['popupOscarRx', [625, 1024, u]]],
  documentReportUrl: ['/documentManager/ViewDocumentReport?function=providers&functionid=', true,
    u => ['popup', [700, 1024, u, 'edocView']]],
  reportIndexUrl: ['/report/ViewReportindex', true, u => ['popupPage2', [u, 'reportPage']]],
  referralsUrl: ['/admin/ManageBillingReferral', false, u => ['popupPage', [550, 800, u]]],
  workflowUrl: ['/oscarWorkflow/WorkFlowList', false, (u, name) => ['popup', [700, 1024, u, name]]],
  programsUrl: ['/programs/ProgramWaitlist', false, u => ['popup', [750, 1150, u, 'programsWaitlist']]],
  administrationUrl: ['/administration', true, u => ['newWindow', [u, 'admin']]],
  dashboardUrl: ['/web/dashboard/display/DashboardDisplay?dashboardId=', false,
    u => ['newWindow', [u, 'dashboard']]],
  sharedDashboardUrl: ['/web/dashboard/display/sharedOutcomesDashboard', false,
    u => ['newWindow', [u, 'shared_dashboard']]],
  scratchUrl: ['/Scratch', false, u => ['popup', [700, 1024, u, 'scratch']]],
  preferencesUrl: ['/provider/ViewProviderPreference?provider_no=', false, u => ['popupPage', [800, 1000, u]]],
};

/** Every anchor in the menu that names a destination, with its data-menu-* attributes. */
function menuEntries() {
  const anchors = markup.match(/<a\b(?:\$\{[^}]*\}|\$(?!\{)|[^>$])*>/gi) || [];
  return anchors.filter(tag => /\sdata-menu-url=/.test(tag)).map(tag => {
    const attributes = {};
    for (const [, name, value] of tag.matchAll(/\s(data-menu-[\w-]+)(?:="([^"]*)")?/g)) {
      attributes[name] = value === undefined ? '' : value;
    }
    const expr = /carlos:forHtmlAttribute\((?:menu|mainMenu|dashboard)\.(\w+)\)/.exec(attributes['data-menu-url']);
    assert.ok(expr, 'menu URL is not an encoded EL property: ' + attributes['data-menu-url']);
    const variable = expr[1] === 'url' ? 'dashboardUrl' : expr[1];
    return {variable, attributes, tag};
  });
}

test('the menu has no inline event handler, javascript: address or inline script', () => {
  assert.doesNotMatch(withoutComments, /\son[a-z]+\s*=/i, 'inline event handlers are refused by script-src-attr');
  assert.doesNotMatch(markup, /\son[a-z]+\s*=/i, 'inline event handlers are refused by script-src-attr');
  assert.doesNotMatch(withoutComments, /javascript:/i, 'javascript: addresses are refused by script-src');
  assert.doesNotMatch(markup, /javascript:/i, 'javascript: addresses are refused by script-src');
  const scripts = withoutComments.match(/<script\b[^>]*>[\s\S]*?<\/script\b[^>]*>/gi) || [];
  assert.equal(scripts.length, 1, 'the menu links exactly one script');
  assert.match(scripts[0], /^<script src="\$\{carlos:forHtmlAttribute\(pageContext\.request\.contextPath\)\}\/share\/javascript\/mainMenu\.js\?v=\$\{carlos:forUriComponent\(carlos:assetVersion\(\)\)\}" integrity="sha384-[A-Za-z0-9+/=]+"/);
  assert.match(scripts[0], />\s*<\/script>$/, 'the menu script has no inline body');
  assert.match(scripts[0], /\sdata-schedule-nav="\$\{param\.scheduleNav eq '1' \? 'true' : 'false'\}"/);
  assert.match(scripts[0], /\sdata-schedule-root="\$\{requestScope\.mainMenuScheduleRoot eq true\}"/);
  assert.match(scripts[0], /\snonce="\$\{carlos:forHtmlAttribute\(requestScope\.cspNonce\)\}"/);
  assert.equal((withoutComments.match(/<script\b/gi) || []).length, 1);
  assert.match(withoutComments, /<jsp:include page="\/provider\/MainMenuFragment"\/>/);
  assert.match(markup, /<table id="firstTable"[^>]*\sdata-carlos-main-menu[\s>]/);
});

test('the menu script is pinned by chart-script-integrity', () => {
  assert.ok(pinnedViews.includes('src/main/webapp/WEB-INF/jsp/provider/mainMenu.jsp'));
  assert.deepEqual(chartScriptIntegrity(), [], 'Run node scripts/chart-script-integrity.js --write');
});

test('every menu destination keeps the address and helper it had before the move', () => {
  const entries = menuEntries();
  assert.deepEqual(entries.map(entry => entry.variable).sort(), Object.keys(LEGACY).sort(),
    'every data-menu-url entry needs a LEGACY row, and every LEGACY row an entry');
  for (const {variable, attributes} of entries) {
    const [destination, section, legacyCall] = LEGACY[variable];
    if (destination) {
      const varName = variable === 'dashboardUrl' ? 'dashboardUrlPrefix' : variable;
      const declaration = new RegExp('String ' + varName + ' = ctx \\+ "'
        + destination.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'));
      assert.match(assembler, declaration, variable + ' still goes to ' + destination);
    }
    assert.equal(Object.hasOwn(attributes, 'data-menu-section'), section,
      variable + (section ? ' follows' : ' does not follow') + ' the schedule navigation mode');

    const menu = loadMainMenu();
    const url = '/carlos/destination/' + variable;
    const event = menu.click({...attributes, 'data-menu-url': url});
    assert.equal(event.defaultPrevented, true, variable + ' never follows its placeholder href');
    assert.deepEqual(menu.calls, [legacyCall(url, attributes['data-menu-window'])], variable);
  }
});

test('the unclaimed lab entry goes to the inbox with the unclaimed filter', () => {
  assert.match(assembler, /String unclaimedLabUrl = inboxUrl \+ "&unclaimed=1";/);
});

test('every data-menu-popup names a helper the script knows', () => {
  const known = new Set(['page2', 'page', 'rx', 'popup', 'window', 'inbox']);
  for (const {variable, attributes} of menuEntries()) {
    assert.ok(known.has(attributes['data-menu-popup']), variable + ' has an unknown data-menu-popup');
  }
});

test('a schedule-section entry navigates in place when the schedule shell is on', () => {
  const menu = loadMainMenu({scheduleNav: true});
  menu.click({'data-menu-url': '/carlos/tickler/ViewTicklerMain', 'data-menu-section': '',
    'data-menu-popup': 'page2', 'data-menu-window': 'ticklerPage'});
  assert.equal(menu.sandbox.location.href, 'https://clinic.invalid/carlos/tickler/ViewTicklerMain?scheduleNav=1');
  assert.deepEqual(menu.calls, []);

  menu.click({'data-menu-url': '/carlos/web/inboxhub/Inboxhub?method=displayInboxForm#top',
    'data-menu-section': '', 'data-menu-popup': 'inbox', 'data-menu-size': '800'});
  assert.equal(menu.sandbox.location.href,
    'https://clinic.invalid/carlos/web/inboxhub/Inboxhub?method=displayInboxForm&scheduleNav=1#top');
});

test('Alt-click escapes the schedule shell to a new tab', () => {
  const tabs = [];
  const withTab = loadMainMenu({scheduleNav: true, globals: {popupTab: url => tabs.push(url)}});
  withTab.click({'data-menu-url': '/carlos/report/ViewReportindex', 'data-menu-section': '',
    'data-menu-popup': 'page2'}, {altKey: true});
  assert.deepEqual(tabs, ['/carlos/report/ViewReportindex']);

  const withoutTab = loadMainMenu({scheduleNav: true});
  withoutTab.click({'data-menu-url': '/carlos/report/ViewReportindex', 'data-menu-section': '',
    'data-menu-popup': 'page2'}, {altKey: true});
  assert.deepEqual(withoutTab.opened, [['/carlos/report/ViewReportindex', '_blank', 'noopener']]);
  assert.deepEqual(withoutTab.calls, []);
});

test('a saved navigation mode switches the menu between popups and the schedule shell', () => {
  const earlier = [];
  const menu = loadMainMenu({globals: {applyScheduleNavigationPreference: mode => earlier.push(mode)}});
  const tickler = {'data-menu-url': '/carlos/tickler/ViewTicklerMain', 'data-menu-section': '',
    'data-menu-popup': 'page2', 'data-menu-window': 'ticklerPage'};

  menu.sandbox.applyScheduleNavigationPreference('focused');
  assert.deepEqual(earlier, ['focused'], 'the page\'s own hook still runs');
  menu.click(tickler);
  assert.equal(menu.sandbox.location.href, 'https://clinic.invalid/carlos/tickler/ViewTicklerMain?scheduleNav=1');

  menu.sandbox.applyScheduleNavigationPreference('popup');
  menu.click(tickler);
  assert.deepEqual(menu.calls, [['popupPage2', ['/carlos/tickler/ViewTicklerMain', 'ticklerPage']]]);
});

test('on the schedule itself, sections open as the legacy day page opens them in each mode', () => {
  const tickler = {'data-menu-url': '/carlos/tickler/ViewTicklerMain', 'data-menu-section': '',
    'data-menu-popup': 'page2', 'data-menu-window': 'ticklerPage'};
  const shell = 'https://clinic.invalid/carlos/tickler/ViewTicklerMain?scheduleNav=1';
  const href = 'https://clinic.invalid/carlos/schedule/workspace?mode=day';

  const popup = loadMainMenu({scheduleRoot: true, href});
  popup.click(tickler);
  assert.deepEqual(popup.calls, [['popupPage2', ['/carlos/tickler/ViewTicklerMain', 'ticklerPage']]],
    'popup mode (the default until the page says otherwise) opens the popup without the shell');
  assert.equal(popup.sandbox.location.href, href);

  const tab = loadMainMenu({scheduleRoot: true, href});
  tab.sandbox.applyScheduleNavigationPreference('tab');
  tab.click(tickler);
  assert.deepEqual(tab.calls, [['popupPage2', [shell, 'ticklerPage']]],
    'tab mode hands the shell address to the page helper, which opens the tab');
  assert.equal(tab.sandbox.location.href, href, 'the schedule stays where it is');

  const focused = loadMainMenu({scheduleRoot: true, href});
  focused.sandbox.applyScheduleNavigationPreference('focused');
  focused.click(tickler);
  assert.equal(focused.sandbox.location.href, shell);
  assert.deepEqual(focused.calls, []);
});

test('on the schedule itself, Alt-click in focused mode opens a plain tab and leaves the page', () => {
  const href = 'https://clinic.invalid/carlos/schedule/workspace';
  const menu = loadMainMenu({scheduleRoot: true, href});
  menu.sandbox.applyScheduleNavigationPreference('focused');
  menu.click({'data-menu-url': '/carlos/report/ViewReportindex', 'data-menu-section': '',
    'data-menu-popup': 'page2'}, {altKey: true});
  assert.deepEqual(menu.opened, [['/carlos/report/ViewReportindex', '_blank', 'noopener']]);
  assert.equal(menu.sandbox.location.href, href);
});

test('a mode saved in another tab reaches the page hook, not only the menu', () => {
  const seen = [];
  const menu = loadMainMenu({scheduleRoot: true, href: 'https://clinic.invalid/carlos/schedule/workspace'});
  const menuHook = menu.sandbox.applyScheduleNavigationPreference;
  // The Schedule Workspace wraps the hook after the menu loads, as workspace-sync.js does.
  menu.sandbox.applyScheduleNavigationPreference = mode => {
    seen.push(mode);
    menuHook(mode);
  };
  menu.sandbox.handleScheduleMenuNavigationPreferenceMessage({mode: 'tab'});
  assert.deepEqual(seen, ['tab']);
  menu.click({'data-menu-url': '/carlos/administration', 'data-menu-section': '', 'data-menu-popup': 'window',
    'data-menu-window': 'admin'});
  assert.deepEqual(menu.calls, [['newWindow', ['https://clinic.invalid/carlos/administration?scheduleNav=1', 'admin']]]);
  menu.sandbox.handleScheduleMenuNavigationPreferenceMessage({});
  assert.deepEqual(seen, ['tab'], 'a message without a mode changes nothing');
});

test('without page helpers the menu opens its own popups', () => {
  const menu = loadMainMenu({helpers: false});
  menu.click({'data-menu-url': '/carlos/demographic/ViewSearch', 'data-menu-popup': 'page2'});
  menu.click({'data-menu-url': '/carlos/messenger/DisplayMessages', 'data-menu-popup': 'rx',
    'data-menu-size': '600x1024'});
  menu.click({'data-menu-url': '/carlos/web/inboxhub/Inboxhub', 'data-menu-popup': 'inbox',
    'data-menu-size': '800'});
  menu.click({'data-menu-url': '/carlos/administration', 'data-menu-popup': 'window',
    'data-menu-window': 'admin'});
  const props = (height, width) => 'height=' + height + ',width=' + width
    + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0';
  assert.deepEqual(menu.opened, [
    ['/carlos/demographic/ViewSearch', 'apptProviderSearch', props(700, 1024)],
    ['/carlos/messenger/DisplayMessages', 'oscarRx_appt', props(600, 1024)],
    ['/carlos/web/inboxhub/Inboxhub', 'apptProviderInbox', props(800, 1215)],
    ['/carlos/administration', 'admin', props(900, 1400)],
  ]);
  assert.equal(menu.sandbox.popup.scheduleMenuFallback, true);
});

test('the Schedule tab under view-all calls the page review() or reloads with viewall set', () => {
  const reviewed = [];
  const withReview = loadMainMenu({globals: {review: key => reviewed.push(key)}});
  withReview.click({'data-menu-action': 'review', 'data-review-key': '0'});
  assert.deepEqual(reviewed, ['0']);

  const month = 'https://clinic.invalid/carlos/provider/providercontrol?year=2026&month=12&day=1'
    + '&view=0&displaymode=month&dboperation=searchappointmentmonth&viewall=1&site=FAKE%20North';
  const withoutReview = loadMainMenu({href: month});
  const event = withoutReview.click({'data-menu-action': 'review', 'data-review-key': '0'});
  assert.equal(event.defaultPrevented, true);
  const reloaded = new URL(withoutReview.sandbox.location.href);
  assert.equal(reloaded.searchParams.get('viewall'), '0');
  assert.equal(reloaded.searchParams.get('displaymode'), 'month');
  assert.equal(reloaded.searchParams.get('site'), 'FAKE North');
});

test('the mobile Menu button shows and hides the menu list', () => {
  const toggled = [];
  loadMainMenu({globals: {showHideItem: id => toggled.push(id)}})
    .click({'data-menu-action': 'toggle', 'data-menu-target': 'navlistcontents'});
  assert.deepEqual(toggled, ['navlistcontents']);

  const list = {style: {display: 'none'}};
  const menu = loadMainMenu({elements: {navlistcontents: list}});
  menu.click({'data-menu-action': 'toggle', 'data-menu-target': 'navlistcontents'});
  assert.equal(list.style.display, '');
  menu.click({'data-menu-action': 'toggle', 'data-menu-target': 'navlistcontents'});
  assert.equal(list.style.display, 'none');
});

test('the clinic help panel opens and closes', () => {
  const panel = {style: {display: 'none', right: '-280px'}};
  const menu = loadMainMenu({elements: {helpHtml: panel}});
  menu.click({'data-menu-action': 'help-show'});
  assert.deepEqual(panel.style, {display: 'block', right: '0px'});
  menu.click({'data-menu-action': 'help-hide'});
  assert.deepEqual(panel.style, {display: 'none', right: '-280px'});
  assert.match(markup, /<a href="#" data-menu-action="help-show">/);
  assert.match(markup, /<a href="#" class="help-close" data-menu-action="help-hide">\(X\)<\/a>/);
});

test('clicks that are not on a menu entry are left alone', () => {
  const menu = loadMainMenu();
  assert.equal(menu.click({'class': 'tabalert'}).defaultPrevented, false);
  assert.equal(menu.click({'data-menu-url': '/carlos/x', 'data-menu-popup': 'page2'}, {inMenu: false})
    .defaultPrevented, false);
  assert.deepEqual(menu.calls, []);
});

test('an entry whose address leaves this site is neither followed nor opened', () => {
  const pages = [{scheduleNav: true}, {scheduleNav: false},
    ...['popup', 'tab', 'focused'].map((mode) => ({scheduleRoot: true, mode,
      href: 'https://clinic.invalid/carlos/schedule/workspace'}))];
  for (const page of pages) {
    const menu = loadMainMenu(page);
    if (page.mode) {
      menu.sandbox.applyScheduleNavigationPreference(page.mode);
    }
    const before = menu.sandbox.location.href;
    for (const url of ['javascript:alert(1)', 'https://elsewhere.invalid/carlos/tickler/ViewTicklerMain',
      '//elsewhere.invalid/carlos/x', 'data:text/html,<p>x</p>', '']) {
      const event = menu.click({'data-menu-url': url, 'data-menu-section': '', 'data-menu-popup': 'page2',
        'data-menu-window': 'ticklerPage'});
      assert.equal(event.defaultPrevented, true, 'the placeholder href is still not followed: ' + url);
    }
    assert.equal(menu.sandbox.location.href, before);
    assert.deepEqual(menu.calls, []);
    assert.deepEqual(menu.opened, []);
  }
});

test('an entry on this site whose path starts with // stays on this site', () => {
  for (const url of ['/.//elsewhere.invalid/carlos/x?y=1#z', 'https://clinic.invalid//elsewhere.invalid/x']) {
    const menu = loadMainMenu({scheduleNav: true});
    menu.click({'data-menu-url': url, 'data-menu-section': '', 'data-menu-popup': 'page2',
      'data-menu-window': 'ticklerPage'});
    assert.ok(menu.sandbox.location.href.startsWith('https://clinic.invalid/elsewhere.invalid/'),
      'followed as a path on this site, not a protocol-relative address: ' + menu.sandbox.location.href);
  }
});

test('the menu binds its click handler once', () => {
  const menu = loadMainMenu();
  assert.equal(menu.bindings(), 1);
  assert.equal(menu.menu.attributes.get('data-carlos-main-menu-bound'), 'true');
});
