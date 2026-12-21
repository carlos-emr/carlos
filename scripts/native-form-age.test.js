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

const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const {parseFragment} = require('parse5');

const webInf = path.join(__dirname, '../src/main/webapp/WEB-INF');
const read = name => fs.readFileSync(path.join(webInf, name), 'utf8');
const tag = read('tags/legacyRourkeAge.tag');

function scriptsIn(node) {
    if (node.tagName === 'script') return [node];
    return (node.childNodes ?? []).flatMap(scriptsIn);
}

const scripts = scriptsIn(parseFragment(tag));
assert.equal(scripts.length, 1, 'expected one age script in the shared tag');
assert.ok(!scripts[0].attrs.some(attr => attr.name === 'src'), 'the age script must be inline');
const cycle = scripts[0].childNodes.map(node => node.value).join('');
const unitNames = ['day', 'week', 'month', 'year'];

function agePages(edition) {
    const prefix = edition === 2020 ? 'formRourke' : 'formrourke';
    return [1, 2, 3, 4].map(n => {
        const jsp = read('jsp/form/' + prefix + edition + 'p' + n + '.jsp');
        const age = jsp.match(/<input type="text" id="currentAge\d?"[^>]+>/)[0];
        assert.match(age, /readonly="true"/);
        assert.doesNotMatch(age, /\bname=/);
        const id = age.match(/id="([^"]+)"/)[1];
        const changeUnit = age.match(/ondblclick="([^"]+)"/)[1];
        return {id, changeUnit, value: ''};
    });
}

function checkCycle(edition, counts, expected, initial) {
    const pages = agePages(edition);
    const dataset = Object.fromEntries(unitNames.map((unit, index) => [unit, String(counts?.[index] ?? '')]));
    dataset.adaptive = String(edition === 2020);
    const context = vm.createContext({
        document: {currentScript: {dataset}, getElementById: id => pages.find(page => page.id === id)}
    });
    context.window = context;
    vm.runInContext(cycle, context);
    context.document.currentScript = null;
    context.calcAge();
    // Each separate page must advance the same reading and refresh all other pages.
    for (let i = 0; i <= pages.length; ++i) {
        for (const page of pages) assert.equal(page.value, expected?.[(initial + i) % 4] ?? 'N/A');
        if (i < pages.length) vm.runInContext(pages[i].changeUnit, context);
    }
}

for (const edition of [2017, 2020]) {
    test('fallback ' + edition + ' displays the installed civil age and cycles from all four pages', t => {
        global.Definition = require('../src/main/webapp/js/native-forms/definition.js');
        t.after(() => { delete global.Definition; });
        const jsp = read('jsp/form/formrourke' + edition + 'complete.jsp');
        const bind = jsp.match(/<guides:legacyRourkeAge\s+birthDate="\$\{frmProperties.c_birthDate}"\s+chooseByAge="(true|false)"\/>/);
        assert.equal(bind?.[1], String(edition === 2020));
        assert.match(jsp, /function init\(\)\s*\{[^}]*calcAge\(\);/);
        assert.doesNotMatch(jsp, /calcAgeIn|calcDefaultCurUnit/);
        for (const unit of unitNames) assert.ok(tag.includes('data-' + unit + '="${carlos:forHtmlAttribute(completed.' + unit + ')}"'));
        for (const [birth, today, counts, start] of [
            ['2024-01-08', '2024-01-08', [0, 0, 0, 0], 0],
            ['2023-12-31', '2024-01-01', [1, 0, 0, 0], 0],
            ['2024-03-09', '2024-03-16', [7, 1, 0, 0], 0],
            ['2024-11-02', '2024-11-09', [7, 1, 0, 0], 0],
            ['2024-01-31', '2024-02-29', [29, 4, 1, 0], 2],
            ['2024-02-29', '2025-02-28', [365, 52, 12, 1], 2],
            ['2024-06-15', '2026-06-14', [729, 104, 23, 1], 2],
            ['2024-06-15', '2026-06-15', [730, 104, 24, 2], 3],
            ['', '2024-01-01', null, 0],
            ['2024-02-30', '2024-03-01', null, 0],
            ['2024-01-02', '2024-01-01', null, 0]
        ]) {
            checkCycle(edition, counts, NativeTools.age(birth, today), edition === 2017 ? 0 : start);
        }
    });

    test('fallback ' + edition + ' accepts a complete gestation date without widening the field', () => {
        const name = edition === 2020 ? 'formRourke2020p1' : 'formrourke2017p1';
        const page = read('jsp/form/' + name + '.jsp');
        assert.match(page, /id="c_startOfGestation" name="c_startOfGestation" size="6" maxlength="10"/);
        assert.match(page, /inputField: "c_startOfGestation",\s*ifFormat: "%d\/%m\/%Y"/);
    });
}
