/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

// Execute the actual external script constructor calls. The live browser regression separately
// uses the bundled Toast UI implementation and intercepts every off-host request.
for (const [sourceFile, mount, linkedFromJsp] of [
  ['src/main/webapp/js/admin/helpLink.js', 'resource_helpHtml_editor', 'src/main/webapp/WEB-INF/jsp/admin/helpLink.jsp'],
  ['src/main/webapp/js/messenger/createMessage.js', 'messagediv', 'src/main/webapp/WEB-INF/jsp/messenger/CreateMessage.jsp'],
  ['src/main/webapp/js/messenger/viewMessage.js', 'viewer', 'src/main/webapp/WEB-INF/jsp/messenger/ViewMessage.jsp'],
]) {
  test(`${sourceFile} disables editor telemetry and retains HTML sanitization`, () => {
    const source = fs.readFileSync(path.join(__dirname, '..', sourceFile), 'utf8');
    if (linkedFromJsp) {
      const jsp = fs.readFileSync(path.join(__dirname, '..', linkedFromJsp), 'utf8');
      const scriptPath = sourceFile.replace(/^src\/main\/webapp/, '').replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
      assert.match(jsp, new RegExp(`<carlos:script\\s+src="${scriptPath}"`));
      assert.doesNotMatch(jsp, /new\s+(?:window\.)?(?:toastui\.)?Editor\b/);
    }
    const constructors = [...source.matchAll(/new (?:Editor|(?:window\.)?toastui\.Editor\.factory)\(\{[\s\S]*?\n\s*\}\);/g)];
    assert.equal(constructors.length, 1, 'Expected the page editor initialization');
    const options = [];
    function Editor(configuration) { options.push(configuration); }
    Editor.factory = Editor;
    const sanitized = [];
    vm.runInNewContext(constructors[0][0], {
      Editor, toastui: { Editor }, window: { toastui: { Editor } },
      content: 'Synthetic message',
      container: { id: mount }, viewerEl: { id: mount },
      settings: { editorLanguage: 'en' },
      document: {
        getElementById: id => ({ id }),
        querySelector: selector => ({ id: selector.slice(1) }),
      },
      carlosPage: { clean: html => { sanitized.push(html); return 'sanitized HTML'; } },
    });
    assert.equal(options.length, 1);
    assert.equal(options[0].usageStatistics, false, 'Usage beacons must be explicitly disabled');
    assert.equal(options[0].el.id, mount);
    assert.equal(options[0].customHTMLSanitizer('synthetic HTML'), 'sanitized HTML');
    assert.deepEqual(sanitized, ['synthetic HTML']);
  });
}
