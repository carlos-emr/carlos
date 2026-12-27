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

const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const webInf = path.join(__dirname, '../src/main/webapp/WEB-INF');
const read = name => fs.readFileSync(path.join(webInf, name), 'utf8');
const tag = read('tags/legacyRourkeAge.tag');

const lowerTag = tag.toLowerCase();
const openIndex = lowerTag.indexOf('<script');
assert.notEqual(openIndex, -1, 'expected one age script in the shared tag');
assert.match(tag[openIndex + 7] || '', /[\s>]/, 'expected well-formed script start tag');
assert.equal(lowerTag.indexOf('<script', openIndex + 7), -1, 'expected one age script in the shared tag');
const attrEnd = tag.indexOf('>', openIndex + 7);
assert.notEqual(attrEnd, -1, 'expected closing bracket on age script start tag');
const closeIndex = lowerTag.indexOf('</script', attrEnd + 1);
assert.notEqual(closeIndex, -1, 'expected closing age script tag');
const closeEnd = tag.indexOf('>', closeIndex + 8);
assert.notEqual(closeEnd, -1, 'expected closing bracket on age script end tag');
assert.equal(tag.slice(closeIndex + 8, closeEnd).trim(), '', 'expected clean script end tag');
assert.equal(lowerTag.indexOf('</script', closeEnd + 1), -1, 'expected one age script in the shared tag');
assert.doesNotMatch(tag.slice(openIndex + 7, attrEnd), /\bsrc\s*=/i, 'the age script must be inline');
const cycle = tag.slice(attrEnd + 1, closeIndex);
const unitNames = ['day', 'week', 'month', 'year'];

function expectedAgeLabels(counts) {
    if (!counts) return null;
    return counts.map((value, index) => value + ' ' + unitNames[index] + (value === 1 ? '' : 's'));
}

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
    test('fallback ' + edition + ' displays the installed civil age and cycles from all four pages', () => {
        const jsp = read('jsp/form/formrourke' + edition + 'complete.jsp');
        const bind = jsp.match(/<guides:legacyRourkeAge\s+birthDate="\$\{frmProperties.c_birthDate}"\s+chooseByAge="(true|false)"\/>/);
        assert.equal(bind?.[1], String(edition === 2020));
        assert.match(jsp, /function init\(\)\s*\{[^}]*calcAge\(\);/);
        assert.doesNotMatch(jsp, /calcAgeIn|calcDefaultCurUnit/);
        for (const unit of unitNames) assert.ok(tag.includes('data-' + unit + '="${carlos:forHtmlAttribute(completed.' + unit + ')}"'));
        for (const [counts, start] of [
            [[0, 0, 0, 0], 0],
            [[1, 0, 0, 0], 0],
            [[7, 1, 0, 0], 0],
            [[29, 4, 1, 0], 2],
            [[365, 52, 12, 1], 2],
            [[729, 104, 23, 1], 2],
            [[730, 104, 24, 2], 3],
            [null, 0]
        ]) {
            checkCycle(edition, counts, expectedAgeLabels(counts), edition === 2017 ? 0 : start);
        }
    });

    test('fallback ' + edition + ' shows the whole gestation date and identifies its label', () => {
        const name = edition === 2020 ? 'formRourke2020p1' : 'formrourke2017p1';
        const page = read('jsp/form/' + name + '.jsp');
        assert.match(page, /id="c_startOfGestation" name="c_startOfGestation" size="10" maxlength="10" aria-labelledby="c_startOfGestationLabel"/);
        assert.match(page, /inputField: "c_startOfGestation",\s*ifFormat: "%d\/%m\/%Y"/);
    });
}
