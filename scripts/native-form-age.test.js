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

test('a missing age preference retains days, while unknown preferences fail', () => {
    assert.equal(NativeTools.ageUnitIndex(), 0);
    ['day', 'week', 'month', 'year'].forEach((unit, index) =>
        assert.equal(NativeTools.ageUnitIndex(unit), index));
    for (const invalid of [null, '', 'months', 'Month', 'week ', true, 0, 1, ['day']]) {
        assert.throws(() => NativeTools.ageUnitIndex(invalid), /Invalid age unit/);
    }
});

test('the initial age preference only changes the starting point of the cycle', t => {
    global.Definition = require('../src/main/webapp/js/native-forms/definition.js');
    t.after(() => { delete global.Definition; });
    const displays = [{tagName: 'INPUT'}, {tagName: 'SPAN'}];
    const view = {
        form: {querySelectorAll: () => displays},
        context: {birthDate: '2024-01-31', today: '2024-02-29'},
        ageIndex: NativeTools.ageUnitIndex('month')
    };
    for (const label of ['1 month', '0 years', '29 days', '4 weeks', '1 month']) {
        NativeTools.prototype.showAge.call(view);
        assert.equal(displays[0].value, label);
        assert.equal(displays[1].textContent, label);
    }
    view.context.birthDate = '';
    NativeTools.prototype.showAge.call(view);
    assert.equal(displays[0].value, 'N/A');
});
