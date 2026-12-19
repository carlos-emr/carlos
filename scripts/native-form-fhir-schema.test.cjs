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

const assert = require('node:assert/strict');
const test = require('node:test');
const {checkOptions} = require('./native-form-fhir-schema.cjs');

test('validates every nested choice against its own code system and the FHIR choice constraint', () => {
    const valueCoding = {system: 'https://carlos-emr.github.io/native-forms/CodeSystem/form/key', code: '1', display: 'Yes'};
    const option = {valueCoding, initialSelected: true};
    const pages = [{item: [{item: [{linkId: 'key', answerOption: [option]}]}]}];
    checkOptions(pages, 'form');
    assert.throws(() => checkOptions(pages, 'other'), /local coded option/);
    option.valueString = 'extra';
    assert.throws(() => checkOptions(pages, 'form'), /one coded answer/);
    delete option.valueString;
    option._valueString = {id: 'a'};
    assert.throws(() => checkOptions(pages, 'form'), /one coded answer/);
});
