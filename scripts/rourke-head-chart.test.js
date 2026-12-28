/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
/* The head circumference chart of the oldest original Rourke record: a measurement stands at its age, and birth is an age too. */
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const page = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/form/graphHeadCirc.jsp'), 'utf8');

/** Runs the functions of the page itself and returns the points that they draw. */
function drawn(...calls) {
    const points = [];
    const source = ['graphHC', 'graphWeight', 'isInteger'].map(name => {
        const start = page.indexOf('function ' + name + '(');
        assert.ok(start > 0, name);
        return page.slice(start, page.indexOf('\n        }\n', start) + 11);
    }).join('\n').replace(/<%=(red|blue)%>/g, '$1');
    const box = vm.createContext({fHeadCirc: (age, value) => points.push([age, value]), fWeight: (length, value) => points.push([length, value])});
    vm.runInContext(source, box);
    for (const call of calls) vm.runInContext(call, box);
    return points;
}

test('draws the head circumference at birth and at every later age', () => {
    assert.deepEqual(drawn('graphHC(0, "35.5")', 'graphHC(0.25, "36")', 'graphHC(24, "48")'), [[0, '35.5'], [0.25, '36'], [24, '48']]);
});

test('draws nothing without an age, without a value or outside of the chart', () => {
    assert.deepEqual(drawn('graphHC(NaN, "35")', 'graphHC(Infinity, "35")', 'graphHC(0, "")', 'graphHC(3, "abc")',
        'graphHC(-1, "35")', 'graphHC(38, "50")', 'graphHC(3, "27")', 'graphHC(3, "54")'), []);
});

test('gives the age to the chart as a number', () => {
    const calls = page.match(/^ *graphHC\(.*$/gm);
    assert.equal(calls.length, 11);
    for (const call of calls) assert.match(call, /^ *graphHC\(<%=age\(props\.getProperty\("birthDate"\),props\.getProperty\("\w+"\)\)%>, "<%=SafeEncode\.forJavaScript\(props\.getProperty\("\w+", ""\)\)%>"\);$/);
});
