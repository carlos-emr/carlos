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
    assert.throws(() => pinnedAssets(host.replace('tools.js?v=3', 'tools.js?v=3&extra=1')), /Invalid clinical asset/);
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
    'library/flatpickr/flatpickr.min.css?v=2',
    'library/flatpickr/flatpickr.min.js?v=2',
    'library/flatpickr/l10n/es.js?v=2',
    'library/flatpickr/l10n/fr.js?v=2',
    'library/flatpickr/l10n/pl.js?v=2',
    'library/flatpickr/l10n/pt.js?v=2',
    'css/native-forms/screen.css', 'css/native-forms/geometry.css',
    'css/native-forms/navigation.css', 'css/native-forms/rehab.css'
];
const formScripts = [
    'js/native-forms/definition.js', 'js/native-forms/geometry.js', 'js/native-forms/navigation.js',
    'js/native-forms/view.js', 'js/native-forms/rules.js', 'js/native-forms/changes.js', 'js/native-forms/rehab.js',
    'js/native-forms/calendar.js', 'js/native-forms/tools.js?v=3', 'js/native-forms/actions.js'
];

test('the form host pins every external script and the form stylesheet to the shipped bytes', () => {
    verifyHost('native.jsp', [...commonAssets, 'form/form-completion.js?v=3', ...formScripts, 'js/native-forms/native.js?v=6']);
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
        assert.equal(value('gestationalAgeFromExam'), {
            fr: "\\u00c2GE GESTATIONNEL SELON L'EXAMEN",
            pl: 'WIEK CI\\u0104\\u017bOWY WED\\u0141UG BADANIA',
        }[locale] || 'GESTATIONAL AGE BY EXAM', locale);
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

function newbornPage(stem, number = 1) {
    const directory = path.resolve(__dirname, '../src/main/webapp/WEB-INF/jsp/form');
    return fs.readFileSync(path.join(directory, stem + 'pg' + number + '.jsp'), 'utf8').replace(/\s+/g, ' ');
}

function newborn2008Labels(locale) {
    const file = path.resolve(__dirname, '../src/main/resources/oscarResources_' + locale + '.properties');
    const rows = fs.readFileSync(file, 'utf8').split(/\r?\n/);
    const entries = rows.filter(row => row.startsWith('form.bcnewborn.2008.'));
    const labels = new Map();
    for (const entry of entries) {
        const separator = entry.indexOf('=');
        assert.ok(separator > 0 && entry.slice(separator + 1).trim(), locale + ' / ' + entry);
        labels.set(entry.slice('form.bcnewborn.2008.'.length, separator), entry.slice(separator + 1));
    }
    assert.equal(labels.size, entries.length, locale + ' duplicate translation');
    return labels;
}

test('BC Newborn 2008 includes 100 in both heart rate legends and keeps the pulse, minutes and seconds distinct', () => {
    const jsp = newbornPage('formBCNewBorn2008');
    assert.ok(jsp.includes('<td>&lt; 100</td> <td>&#8805; 100</td> <td align="center"><input size="1" name="HeartRate1min"'));
    const pulse = jsp.indexOf('name="Section3HeartRate"');
    const time = jsp.indexOf("<fmt:message key='form.bcnewborn.2008.timeToHr'/> &#8805;100");
    const minutes = jsp.indexOf('name="Section3HeartRateMin"');
    const seconds = jsp.indexOf('name="Section3HeartRateSec"');
    assert.ok(pulse >= 0 && pulse < time && time < minutes && minutes < seconds);
    const labels = newborn2008Labels('en');
    assert.equal(labels.get('timeToHr'), 'Time to HR');
    assert.equal(labels.get('transitionToOneHour'), '3. Transition to One Hour of Age');
    assert.ok(jsp.includes("key='form.bcnewborn.2008.transitionToOneHour'"));
});

test('BC Newborn 2008 keeps the printed Apgar rubric next to each score and reads the split words intact', () => {
    const jsp = newbornPage('formBCNewBorn2008');
    const english = newborn2008Labels('en');
    assert.equal(english.get('respEffort'), 'Resp.\\nEffort');
    assert.equal(english.get('weakCryHypoventilationLabel'), 'Weak Cry Hypoventilation');
    assert.equal(english.get('activeWithdrawalLabel'), 'Active Withdrawal');
    for (const [key, field] of [['weakCryHypoventilation', 'Resp'], ['activeWithdrawal', 'ResptoStim']]) {
        const legend = jsp.indexOf("key='form.bcnewborn.2008." + key + "'");
        const end = jsp.indexOf('</tr>', legend);
        assert.ok(legend >= 0 && end > legend);
        const row = jsp.slice(jsp.lastIndexOf('<tr', legend), end);
        assert.ok(row.includes("key='form.bcnewborn.2008." + key + "Label'"));
        for (const minute of [1, 5, 10]) {
            assert.ok(row.includes('name="' + field + minute + 'min" type="text"'));
        }
    }
    for (const locale of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
        const labels = newborn2008Labels(locale);
        for (const key of ['respEffort', 'transitionToOneHour', 'timeToHr', 'rmRn']) {
            assert.ok(labels.has(key), locale + ' ' + key);
        }
        for (const key of ['weakCryHypoventilation', 'activeWithdrawal']) {
            const spoken = labels.get(key).replaceAll('-\\n', '').replaceAll('\\n', ' ');
            assert.equal(spoken, labels.get(key + 'Label'), locale + ' ' + key);
        }
    }
});

test('BC Newborn 2008 transition signatures identify RM/RN, RM/RN and MD without relabelling discharge', () => {
    const jsp = newbornPage('formBCNewBorn2008');
    const labels = newborn2008Labels('en');
    assert.equal(labels.get('rmRn'), 'RM/RN');
    for (const field of ['Section3SigRMRN1', 'Section3SigRMRN2', 'Section3SigMD']) {
        const start = jsp.indexOf('name="' + field + '"');
        assert.ok(start >= 0);
        const cell = jsp.slice(start, jsp.indexOf('</td>', start)).trim();
        const expected = field === 'Section3SigMD' ? 'MD' : "<fmt:message key='form.bcnewborn.2008.rmRn'/>";
        assert.ok(cell.endsWith(expected), field);
    }
    for (const stem of ['formbcnewborn', 'formBCNewBorn2008']) {
        for (const page of [2, 3]) {
            const discharge = newbornPage(stem, page);
            assert.ok(discharge.includes("key='form.bcnewborn.mdRm'"));
            assert.ok(!discharge.includes('form.bcnewborn.2008.rmRn'));
        }
    }
});

test('earlier BC Newborn corrects MEC on the existing suction checkbox and retains its own rubric', () => {
    const jsp = newbornPage('formbcnewborn');
    const start = jsp.indexOf('type="checkbox" name="pg1_ResMegCord"');
    assert.ok(start >= 0);
    const cell = jsp.slice(start, jsp.indexOf('</td>', start));
    assert.ok(cell.includes('props.getProperty("pg1_ResMegCord", "")'));
    assert.ok(cell.trim().endsWith('MEC. BELOW CORDS'));
    for (const key of ['below100', 'above100', 'timeToHr100', 'slowIrregular', 'coughOrSneeze', 'resuscitationSummary']) {
        assert.ok(jsp.includes("key='form.bcnewborn." + key + "'"), key);
    }
    assert.ok(!jsp.includes('form.bcnewborn.2008.'));
});
