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
const {readFileSync} = require('node:fs');
const {join} = require('node:path');
const {parseProperties} = require('./lib/java-properties');

const root = join(__dirname, '..', 'src', 'main');
const exam = ['generalAppearance', 'skin', 'head', 'eent', 'respiratory', 'cvs',
    'abdomen', 'umbilicalCord', 'genitorectal', 'musculoskeletal', 'neurological', 'examOther'];
const variants = ['formbcnewbornpg', 'formBCNewBorn2008pg'];
const form = (stem, page) => readFileSync(join(root, 'webapp', 'WEB-INF', 'jsp', 'form', stem + page + '.jsp'), 'utf8');
const message = /<fmt:message key=['"]form\.bcnewborn\.(\w+)['"]\s*\/>/g;
const labels = jsp => Array.from(jsp.matchAll(message), match => match[1]);

for (const stem of variants) {
    for (const page of [1, 2, 3]) {
        test(stem + page + ' distinguishes the twelve exam rows from other choices', () => {
            const jsp = form(stem, page);
            const keys = labels(jsp);
            assert.deepEqual(keys.filter(key => exam.includes(key)), exam);
            assert.equal(keys.filter(key => key === 'other').length, (stem === variants[0] ? [0, 1, 1] : [4, 2, 2])[page - 1]);
            assert.equal(keys.filter(key => key === 'otherHospital').length, page === 1 ? 0 : 1);
            const template = jsp.replaceAll(message, '@$1');
            for (const key of [...exam, 'apgarScore', 'resuscitationSummary', 'dateDone']) {
                assert.doesNotMatch(template, new RegExp(String.raw`\d+\.(?:</b>)?\s*@${key}\b`));
            }
            assert.doesNotMatch(template, /@(genitorectal|musculoskeletal|neurological)<br>/);
        });
    }
}

const translations = {
    en: ['OTHER', 'OTHER HOSPITAL'],
    es: ['Otro', 'Otro hospital'],
    fr: ['Autre', 'AUTRE HÔPITAL'],
    pl: ['Inne', 'INNY SZPITAL'],
    pt_BR: ['Outro', 'Outro hospital']
};

for (const [locale, [other, hospital]] of Object.entries(translations)) {
    test('BC Newborn resolves distinct labels in ' + locale, () => {
        const values = parseProperties(readFileSync(join(root, 'resources', 'oscarResources_' + locale + '.properties')));
        const label = key => values.get('form.bcnewborn.' + key);
        exam.forEach((key, i) => assert.ok(label(key).startsWith((i + 1) + '. '), key));
        assert.match(label('apgarScore'), /^2\. /);
        assert.match(label('resuscitationSummary'), /^3\. /);
        assert.match(label('dateDone'), /^9\. /);
        assert.equal(label('examOther'), '12. ' + other.toUpperCase());
        assert.equal(label('other'), other);
        assert.equal(label('otherHospital'), hospital);
        const suffix = locale === 'en' ? '' : '(' + label('stillbirths') + ')';
        assert.equal(label('stillbirthsSuffix'), suffix);
        assert.match(label('physicalExaminationAtBirth'), /\(INCLUDING STILLBIRTHS\)$/);
        assert.match(form(variants[1], 1).replaceAll(message, '@$1'), /@physicalExaminationAtBirth<\/b> @stillbirthsSuffix/);
    });
}

test('BC Newborn 2008 distinguishes both sheets of Part 2 in the editor', () => {
    for (const page of [1, 2, 3]) {
        const jsp = form(variants[1], page).replaceAll(message, '@$1');
        assert.doesNotMatch(jsp, /Part\s+@part1/);
        for (const sheet of [1, 2]) {
            const marker = '(pg.' + sheet + ')';
            const label = jsp.indexOf(marker);
            assert.ok(label > 0, marker);
            if (page !== sheet + 1) {
                const link = jsp.slice(jsp.lastIndexOf('<a', label), label);
                assert.ok(link.includes('href="form/formBCNewBorn2008pg' + (sheet + 1) + '?'));
                assert.ok(link.includes('@part2') && !link.includes('</a>'));
            }
        }
    }
});
