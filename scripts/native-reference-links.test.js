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
const assert = require('node:assert/strict');
const NativeTools = require('../src/main/webapp/js/native-forms/tools.js');

test('reference captions send no form details, opener or referrer and remain usable without configuration', t => {
    const calls = [], alerts = [];
    global.window = {open: (...args) => calls.push(args), alert: message => alerts.push(message)};
    t.after(() => { delete global.window; });
    const tools = Object.create(NativeTools.prototype);
    tools.context = {referenceLinks: {}, patient: 17};
    tools.help({reference: 'pain'});
    assert.match(alerts[0], /unavailable/);
    assert.equal(calls.length, 0);
    const site = 'https://clinic.example/resources/PalliativeCare/pain';
    tools.context.referenceLinks = {pain: site};
    tools.help({reference: 'pain'});
    assert.deepEqual(calls, [[site, '_blank', 'noopener,noreferrer']]);
    for (const url of ['http://clinic.example/help', 'https://clinic.example/?id=17', 'https://clinic.example/#visit']) {
        tools.context.referenceLinks = {pain: url};
        assert.throws(() => tools.help({reference: 'pain'}), /Invalid clinical reference/);
    }
    assert.equal(calls.length, 1);
});

test('the CHF Tips reference supplies the same chart number as the guarded form route', () => {
    const jsp = require('node:fs').readFileSync(require('node:path').resolve(
        __dirname, '../src/main/webapp/WEB-INF/jsp/form/formchf.jsp'), 'utf8');
    const chart = `<carlos:encode value='<%= Integer.toString(demoNo) %>' context="javaScriptAttribute"/>`;
    assert.ok(jsp.includes(`popupFixedPage(700,960,'form/chf?demographic_no=${chart}')`));
});
