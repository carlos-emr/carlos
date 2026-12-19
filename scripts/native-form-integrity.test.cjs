/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
const {test} = require('node:test');
const {createHash} = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');

test('the form host pins every external script and the form stylesheet to the shipped bytes', () => {
    const base = path.resolve(__dirname, '../src/main/webapp');
    const host = fs.readFileSync(path.join(base, 'WEB-INF/jsp/form/structured/native.jsp'), 'utf8');
    const assets = [...host.matchAll(/<(?:script\b[^>]*?src|link\b[^>]*?href)="[^"]*?\}\/([^"]+)"([^>]*)>/g)];
    assert.deepEqual(assets.map(match => match[1]), [
        'css/native-forms/screen.css', 'js/native-forms/definition.js',
        'js/native-forms/view.js', 'js/native-forms/native.js'
    ]);
    for (const [, file, attributes] of assets) {
        const sha = createHash('sha384').update(fs.readFileSync(path.join(base, file))).digest('base64');
        assert.ok(attributes.includes('integrity="sha384-' + sha + '"'), file);
    }
    assert.equal((host.match(/<script\b/g) ?? []).length, 3);
    assert.ok(host.includes('data-payload="${carlos:forHtmlAttribute(frame.scriptData())}"'));
    assert.doesNotMatch(host, /\son[a-z]+\s*=|javascript:/i);
});
