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
const {checkOptions, checkIdentity, checkSpecification, layoutSources} = require('./native-form-fhir-schema.cjs');
const {guideVariants, projectGeometry} = require('./lib/native-form-browser-checks.cjs');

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

const v1 = 'https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire|1.0.0';

test('the CARLOS v1 specification is independent of the Questionnaire release and layout format', () => {
    for (const suffix of ['', '-numeric', '-unmarked']) {
        const resource = questionnaire(suffix, primary);
        checkIdentity(resource, manifest, suffix);
        checkSpecification(resource);
        assert.throws(() => checkIdentity({...resource, version: '1.0.0'}, manifest, suffix), /URL or version/);
    }
});

test('release checks refuse missing, ambiguous or unsupported CARLOS profiles without downgrade', () => {
    const resource = questionnaire('', primary);
    const url = v1.split('|')[0];
    const invalid = [undefined, null, {}, {profile: v1}, {profile: [v1], versionId: '1'},
        ...[[], [null], [url], [v1, v1], [v1, url + '|2.0.0'], [url + '|2.0.0'], [url + '|1.0.1'],
            [url + '|1'], [v1 + ' '], ['https://example.org/other|1.0.0']].map(profile => ({profile}))];
    for (const meta of invalid) {
        assert.throws(() => checkSpecification({...resource, meta}), /supported CARLOS Questionnaire profile/);
    }
});

const manifest = {id: 'example', edition: 'current', release: '1.2.3'};
const primary = {id: manifest.id, edition: manifest.edition, pages: [{}]};
const history = 'assets/history-local_1.json';
const workflow = {current: 'form.json', selection: 'verified-origin-only', sourceSpecificHistory: {imported: history}};

function questionnaire(suffix, template, components = {}) {
    const data = Buffer.from(JSON.stringify({format: 1, template, ...components})).toString('base64');
    return {
        resourceType: 'Questionnaire', meta: {profile: [v1]}, version: manifest.release,
        url: 'https://carlos-emr.github.io/native-forms/Questionnaire/' + manifest.id + suffix,
        extension: [{url: 'https://carlos-emr.github.io/native-forms/StructureDefinition/native-layout',
            valueAttachment: {contentType: 'application/json', data}}]
    };
}

test('requires the exact per-package historical inventory and rejects reserved suffixes', () => {
    const files = new Set(['form.json', 'assets/questionnaire.json', history]);
    assert.throws(() => layoutSources(workflow, files), /Missing assets\/questionnaire-local_1/);
    files.add('assets/questionnaire-local_1.json');
    assert.equal(layoutSources(workflow, files).get(history), '-local_1');
    for (const part of ['history', 'geometry', 'presentation', 'questionnaire']) {
        assert.throws(() => layoutSources(workflow, new Set([...files, 'assets/' + part + '-extra.json'])), /Unbound/);
    }
    assert.throws(() => layoutSources({...workflow,
        sourceSpecificHistory: {imported: 'assets/history-numeric.json'}}, files), /Invalid or repeated/);
});

test('uses the declared historical identity and layout, with only geometry inherited when absent', () => {
    const prior = {id: 'example-old', edition: 'former'};
    const assets = new Map([['form.json', primary], [history, prior], ['assets/workflow.json', workflow],
        ['assets/presentation.json', {format: 1}]]);
    // Original digest-pinned forms may have no capability contract or Questionnaires.
    const legacy = guideVariants(assets, manifest).get(history);
    assert.equal(legacy.get('form.json'), prior);
    assert(!legacy.has('assets/presentation.json'));
    const shared = {format: 1, pages: ['current']};
    assets.set('assets/geometry.json', shared);
    assets.set('assets/questionnaire.json', questionnaire('', primary));
    assets.set('assets/questionnaire-local_1.json', questionnaire('-local_1', prior, {geometry: shared}));
    assert.deepEqual(projectGeometry(guideVariants(assets, manifest).get(history)), shared);
    const geometry = {format: 1, pages: ['earlier']};
    const presentation = {format: 1, layout: {subjectHeight: 20}};
    assets.set('assets/geometry-local_1.json', geometry);
    assets.set('assets/presentation-local_1.json', presentation);
    assert.throws(() => projectGeometry(guideVariants(assets, manifest).get(history)), /Questionnaire drift/);
    assets.set('assets/questionnaire-local_1.json', questionnaire('-local_1', prior, {geometry, presentation}));
    assert.deepEqual(projectGeometry(guideVariants(assets, manifest).get(history)), geometry);
    assert.equal(assets.get('assets/geometry.json'), shared);
    assets.set('assets/questionnaire-local_1.json', assets.get('assets/questionnaire.json'));
    assert.throws(() => guideVariants(assets, manifest), /URL or version/);
});

test('requires numeric page geometry and keeps numeric presentation separate', () => {
    const name = 'assets/numeric-pages.json';
    const geometry = {format: 1, navigation: {mode: 'links'}};
    const assets = new Map([['form.json', primary], [name, primary], ['assets/geometry.json', geometry],
        ['assets/workflow.json', {storedPages: {1: name, p1: 'form.json'}}],
        ['assets/presentation.json', {format: 1}], ['assets/questionnaire.json', questionnaire('', primary)],
        ['assets/questionnaire-numeric.json', questionnaire('-numeric', primary, {geometry})]]);
    assert.throws(() => guideVariants(assets, manifest), /Missing numeric page geometry/);
    assets.set('assets/geometry-numeric.json', geometry);
    const selected = guideVariants(assets, manifest).get(name);
    assert(!selected.has('assets/presentation.json'));
    assert.deepEqual(projectGeometry(selected), geometry);
    assets.set(name, {...primary, id: 'wrong'});
    assert.throws(() => guideVariants(assets, manifest), /wrong/);
});
