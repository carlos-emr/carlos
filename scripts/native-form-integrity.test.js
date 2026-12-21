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
const {pinnedAssets} = require('./lib/native-form-browser-checks.cjs');

function verifyHost(name, expected) {
    const base = path.resolve(__dirname, '../src/main/webapp');
    const host = fs.readFileSync(path.join(base, 'WEB-INF/jsp/form/structured', name), 'utf8');
    const assets = [...host.matchAll(/<(?:script\b[^>]*?src|link\b[^>]*?href)="[^"]*?\}\/([^"]+)"([^>]*)>/g)];
    assert.deepEqual(assets.map(match => match[1]), expected, name);
    const fixture = pinnedAssets(host);
    assert.deepEqual([...fixture.keys()], expected.filter(url => url !== 'images/favicon.ico'));
    assert.throws(() => pinnedAssets(host.replace('tools.js?v=2', 'tools.js?v=2&extra=1')), /Invalid clinical asset/);
    assert.throws(() => pinnedAssets(host.replace('integrity="sha384-', 'integrity="invalid-')), /Stale clinical asset/);
    for (const [, url, attributes] of assets) {
        const [file] = url.split('?');
        // Browsers apply SRI to scripts and stylesheets. Check the application icon separately below.
        if (file === 'images/favicon.ico') continue;
        const sha = createHash('sha384').update(fs.readFileSync(path.join(base, file))).digest('base64');
        assert.ok(attributes.includes('integrity="sha384-' + sha + '"'), name + ' / ' + file);
        assert.equal(fixture.get(url).path, path.join(base, file));
        assert.equal(fixture.get(url).integrity, 'sha384-' + sha);
        if (url !== file) assert(!fixture.has(file), 'Unexpected unversioned fixture route');
    }
    const scripts = expected.filter(url => url.split('?')[0].endsWith('.js')).length;
    assert.equal((host.match(/<script\b/g) ?? []).length, scripts);
    assert.equal((host.match(/<link\b/g) ?? []).length, expected.length - scripts);
    assert.ok(host.includes('data-payload="${carlos:forHtmlAttribute(frame.scriptData())}"'));
    assert.doesNotMatch(host, /\son[a-z]+\s*=|javascript:/i);
}

const commonAssets = [
    'images/favicon.ico',
    'library/flatpickr/flatpickr.min.css',
    'library/flatpickr/flatpickr.min.js',
    'library/flatpickr/l10n/es.js',
    'library/flatpickr/l10n/fr.js',
    'library/flatpickr/l10n/pl.js',
    'library/flatpickr/l10n/pt.js',
    'css/native-forms/screen.css', 'css/native-forms/geometry.css',
    'css/native-forms/navigation.css', 'css/native-forms/rehab.css'
];
const formScripts = [
    'js/native-forms/definition.js', 'js/native-forms/geometry.js', 'js/native-forms/navigation.js',
    'js/native-forms/view.js', 'js/native-forms/rules.js', 'js/native-forms/changes.js', 'js/native-forms/rehab.js',
    'js/native-forms/calendar.js', 'js/native-forms/tools.js?v=2', 'js/native-forms/actions.js'
];

test('the form host pins every external script and the form stylesheet to the shipped bytes', () => {
    verifyHost('native.jsp', [...commonAssets, 'form/form-completion.js?v=3', ...formScripts, 'js/native-forms/native.js?v=5']);
});

test('the specialized host independently pins every shared and specialized asset to the shipped bytes', () => {
    verifyHost('specialized.jsp', [
        ...commonAssets, ...formScripts, 'js/native-forms/specialized.js?v=2',
        'js/native-forms/medication-review.js', 'css/native-forms/medication-review.css',
        'js/native-forms/pregnancy.js', 'css/native-forms/pregnancy.css',
        'js/native-forms/wcb.js', 'css/native-forms/wcb.css',
        'form/form-completion.js?v=3', 'js/native-forms/observations.js?v=2', 'css/native-forms/observations.css'
    ]);
});

test('modular forms use shared CARLOS assets and only reusable, non-executable definition data', () => {
    const base = path.resolve(__dirname, '../src/main/webapp');
    const host = fs.readFileSync(path.join(base, 'WEB-INF/jsp/form/structured/native.jsp'), 'utf8');
    assert.match(host, /<!doctype html>/i);
    assert.equal(host.match(/\/includes\/global-head\.jspf/g)?.length, 1);
    assert.doesNotMatch(host, /jquery|bootstrap\.min|calendar-setup|formScripts|timed-autosave/i);
    const dir = path.join(base, 'js/native-forms');
    for (const file of fs.readdirSync(dir).filter(name => name.endsWith('.js'))) {
        const source = fs.readFileSync(path.join(dir, file), 'utf8');
        assert.doesNotMatch(source,
            /\beval\s*\(|\bFunction\s*\(|\.innerHTML\s*=|\.outerHTML\s*=|insertAdjacentHTML|document\.write\s*\(|javascript:|createElement\(['"]script['"]\)/i, file);
        assert.doesNotMatch(source, /\b(?:formBCAR2020pg\d|rourke2017|formfalls|form2minwalk)\b/i, file);
    }
});

test('both hosts encode the window title and accessible heading as HTML content', () => {
    const base = path.resolve(__dirname, '../src/main/webapp/WEB-INF/jsp/form/structured');
    for (const file of ['native.jsp', 'specialized.jsp']) {
        const host = fs.readFileSync(path.join(base, file), 'utf8');
        const title = '<carlos:encode value="${frame.title()}"/>';
        assert.ok(host.includes('<title>' + title + '</title>'), file);
        assert.ok(host.includes('id="form-title">' + title + '</h1>'), file);
        assert.ok(host.includes('data-payload="${carlos:forHtmlAttribute(frame.scriptData())}"'), file);
    }
});

test('both form hosts resolve the packaged icon under the application context', () => {
    const base = path.resolve(__dirname, '../src/main/webapp');
    const prefix = '${carlos:forHtmlAttribute(ctx)}';
    for (const file of ['native.jsp', 'specialized.jsp']) {
        const host = fs.readFileSync(path.join(base, 'WEB-INF/jsp/form/structured', file), 'utf8');
        const icons = [...host.matchAll(/<link rel="icon" href="([^"]+)">/g)];
        assert.equal(icons.length, 1, file);
        assert.equal(icons[0][1], prefix + '/images/favicon.ico', file);
        const url = new URL(icons[0][1].replace(prefix, '/carlos'), 'https://example.invalid/carlos/form/view');
        assert.equal(url.pathname, '/carlos/images/favicon.ico', file);
    }
    const icon = fs.readFileSync(path.join(base, 'images/favicon.ico'));
    assert.deepEqual([...icon.subarray(0, 4)], [0, 0, 1, 0]);
});

function checkGraphPage(file, year) {
    const source = fs.readFileSync(file, 'utf8');
    const tags = source.match(/<guides:legacyGrowthGraphs\b[^>]*>/g) ?? [];
    assert.equal(tags.length, 2, file);
    const bindings = {
        patient: 'graphPatient', provider: 'graphProvider', revision: 'graphRevision',
        lengthConfig: 'growthCharts[0]', headConfig: 'growthCharts[1]'
    };
    for (const tag of tags) {
        assert.ok(tag.includes('formClass="Rourke' + year + '"'), file);
        for (const [field, value] of Object.entries(bindings)) {
            assert.ok(tag.includes(field + '="${pageScope.' + value + '}"'), file + ' / ' + field);
        }
    }
}

test('BC Newborn distinguishes gestational age by exam from history and keeps the stillbirth captions', () => {
    const file = path.resolve(__dirname, '../src/main/webapp/WEB-INF/jsp/form/formbcnewbornpg1.jsp');
    const page = fs.readFileSync(file, 'utf8').replace(/\s+/g, ' ');
    assert.ok(page.includes('GESTATIONAL AGE FROM<br> ANTENATAL HISTORY <input type="text" name="pg1_phyHistWk"'));
    assert.ok(page.includes('GESTATIONAL AGE<br> BY EXAM <i>(see reverse)</i> <input type="text" name="pg1_phyAgeWk"'));
    assert.ok(page.includes('OBVIOUS ANOMALY(describe below):</td> <td><input type="checkbox" name="pg1_stillObviN"'));
    assert.ok(page.includes('umbilical cord length <input type="text" name="pg1_stillUmbCordLen"'));
});

test('BC Newborn 2008 numbers routine procedures once and labels both gestational ages in every locale', () => {
    const main = path.resolve(__dirname, '../src/main');
    const file = path.join(main, 'webapp/WEB-INF/jsp/form/formBCNewBorn2008pg1.jsp');
    const page = fs.readFileSync(file, 'utf8').replace(/\s+/g, ' ');
    assert.ok(page.includes("<b>5. <fmt:message key='form.bcnewborn.routineProcedures'/></b>"));
    for (const suffix of ['AntenatalHistory', 'ByExam']) {
        const field = 'name="Section8GestationalAge' + suffix + '"';
        const index = page.indexOf(field);
        assert.ok(index >= 0 && index === page.lastIndexOf(field), field);
        const key = 'form.bcnewborn.gestationalAgeFrom' + (suffix === 'ByExam' ? 'Exam' : suffix);
        assert.ok(page.slice(page.lastIndexOf('<td', index), index).includes("key='" + key + "'"), field);
    }
    for (const locale of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
        const bundle = path.join(main, 'resources/oscarResources_' + locale + '.properties');
        const lines = fs.readFileSync(bundle, 'utf8').split(/\r?\n/);
        const value = key => {
            const prefix = 'form.bcnewborn.' + key + '=';
            const matches = lines.filter(line => line.startsWith(prefix));
            assert.equal(matches.length, 1, locale + ' ' + key);
            return matches[0].slice(prefix.length).trim();
        };
        assert.equal(value('gestationalAgeFromAntenatalHistory'), 'GESTATIONAL AGE FROM ANTENATAL HISTORY', locale);
        assert.equal(value('gestationalAgeFromExam'), 'GESTATIONAL AGE BY EXAM', locale);
        assert.match(value('routineProcedures'), /^[^\d\s]/, locale);
    }
});

test('BC Newborn 2008 shows one pair of parentheses around the transfer note in every locale', () => {
    const main = path.resolve(__dirname, '../src/main');
    const jsp = fs.readFileSync(path.join(main, 'webapp/WEB-INF/jsp/form/formBCNewBorn2008pg1.jsp'), 'utf8');
    const key = 'form.bcnewborn.ifApplicable';
    const uses = jsp.split('\n').filter(line => line.includes(key));
    assert.equal(uses.length, 1);
    assert.ok(uses[0].includes("(<fmt:message key='" + key + "'/>)"));
    for (const locale of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
        const file = path.join(main, 'resources/oscarResources_' + locale + '.properties');
        const lines = fs.readFileSync(file, 'utf8').split('\n');
        const entries = lines.filter(line => line.startsWith(key + '='));
        assert.equal(entries.length, 1, locale);
        const phrase = entries[0].slice(key.length + 1).trim();
        assert.ok(phrase, locale);
        assert.doesNotMatch(phrase, /[()]/, locale);
        if (locale === 'en') assert.equal(phrase, 'if applicable');
    }
});

test('both Rourke guides bind length and head graphs to the active chart and saved revision', () => {
    const web = path.resolve(__dirname, '../src/main/webapp/WEB-INF');
    const tag = fs.readFileSync(path.join(web, 'tags/legacyGrowthGraphs.tag'), 'utf8');
    assert.ok(tag.includes('value="${pageContext.request.contextPath}/form/formname?submit=graph&form_class=${formClass}"'));
    assert.ok(tag.includes('value="demographic_no=${patient}&formId=${revision}&provNo=${provider}"'));
    assert.ok(tag.includes("data-saved-graph ${revision le 0 ? 'hidden' : ''}"));
    const links = tag.match(/<a\b[^>]*>/g) ?? [];
    assert.equal(links.length, 2);
    for (const [index, kind] of ['length', 'head'].entries()) {
        const config = '__cfgfile=${' + kind + 'Config}&${identity}';
        const declaration = tag.split('\n').find(line => line.includes('var="' + kind + 'Url"'));
        assert.ok(declaration?.includes('value="${base}&') && declaration.includes(config), kind);
        assert.ok(links[index].includes('data-graph-name="growth' + (index + 1) + '${patient}"'));
        assert.ok(links[index].includes('data-graph-url="${carlos:forHtmlAttribute(' + kind + 'Url)}"'));
        assert.ok(links[index].includes('onGraph(this.dataset.graphUrl, this.dataset.graphName)'));
    }
    const forms = path.join(web, 'jsp/form');
    for (const year of [2017, 2020]) {
        const complete = fs.readFileSync(path.join(forms, 'formrourke' + year + 'complete.jsp'), 'utf8');
        assert.ok(complete.includes("graph.searchParams.set('formId', document.forms.frmP1.elements.namedItem('formId').value)"));
        const name = year === 2017 ? 'formrourke2017' : 'formRourke2020';
        for (let page = 1; page <= 4; page++) {
            checkGraphPage(path.join(forms, name + 'p' + page + '.jsp'), year);
        }
    }
});

test('newborn follow-up keeps the nurse labels of each edition on both discharge pages', () => {
    const main = path.resolve(__dirname, '../src/main');
    const form = path.join(main, 'webapp/WEB-INF/jsp/form');
    const check = (name, field, key) => {
        const source = fs.readFileSync(path.join(form, name), 'utf8');
        const parts = source.split('name="' + field + '"');
        assert.equal(parts.length, 2, name + ' / ' + field);
        const caption = parts[1].split('<input', 1)[0];
        assert.ok(caption.includes('props.getProperty("' + field + '"'), name);
        const labels = [...caption.matchAll(/<fmt:message\s+key=["']([^"']+)["']/g)];
        assert.deepEqual(labels.map(label => label[1]), ['form.bcnewborn.' + key], name);
    };
    for (const page of [2, 3]) {
        check('formbcnewbornpg' + page + '.jsp', 'ar2_16ComNurse', 'communityHealthNurse');
        const suffix = page === 2 ? '' : 'Pg3';
        check('formBCNewBorn2008pg' + page + '.jsp', 'Section18PublicHealthNurse' + suffix, 'publicHealthNurse');
    }
    for (const locale of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
        const file = path.join(main, 'resources/oscarResources_' + locale + '.properties');
        const lines = fs.readFileSync(file, 'utf8').split('\n');
        for (const key of ['publicHealthNurse', 'communityHealthNurse']) {
            const prefix = 'form.bcnewborn.' + key + '=';
            const line = lines.findLast(entry => entry.startsWith(prefix));
            assert.ok(line?.slice(prefix.length).trim(), locale + ' / ' + key);
        }
    }
});
