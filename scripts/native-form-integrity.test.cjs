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
        ...commonAssets, ...formScripts, 'js/native-forms/specialized.js',
        'js/native-forms/medication-review.js', 'css/native-forms/medication-review.css',
        'js/native-forms/pregnancy.js', 'css/native-forms/pregnancy.css',
        'js/native-forms/wcb.js', 'css/native-forms/wcb.css',
        'js/native-forms/observations.js', 'css/native-forms/observations.css'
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
