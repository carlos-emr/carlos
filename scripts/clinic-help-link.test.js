/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {loadMainMenu} = require('./lib/main-menu-sandbox');

// The Help entry of the shared menu (mainMenuItems.tag) carries the clinic's saved help address in
// data-help-url; share/javascript/mainMenu.js opens it (issue #7452 moved this out of an inline
// onclick so the menu runs under a script-src 'self' policy).
const menuItemsTag = fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/WEB-INF/tags/provider/mainMenuItems.tag'),
  'utf8',
);

function openHelp(value) {
  const menu = loadMainMenu({href: 'https://clinic.invalid/carlos/administration'});
  const event = menu.click({'data-menu-action': 'help-url', 'data-help-url': value});
  assert.equal(event.defaultPrevented, true);
  return menu.calls.map(([name, [height, width, url]]) => {
    assert.equal(name, 'popupPage');
    return {height, width, url};
  });
}

test('Help carries the encoded clinic address for the menu script', () => {
  assert.match(menuItemsTag, /<a href="#" data-menu-action="help-url"\s+data-help-url="\$\{carlos:forHtmlAttribute\(menu\.clinicHelpUrl\)\}">/);
});

for (const value of ['https://help.invalid/clinic?a=1&b=2', 'http://help.invalid/', '/help/clinic', "https://help.invalid/?q='\"><img src=x>"]) {
  test(`Help opens the literal HTTP(S) destination: ${value}`, () => {
    assert.deepEqual(openHelp(value), [{height: 600, width: 750,
      url: new URL(value, 'https://clinic.invalid/carlos/administration').href}]);
  });
}

for (const value of ['', '   ', 'javascript:alert(1)', 'JaVaScRiPt:alert(1)', 'data:text/html,hello', 'file:///tmp/help', 'http://[']) {
  test(`Help refuses empty, malformed or executable destinations: ${value}`, () => {
    assert.deepEqual(openHelp(value), []);
  });
}
