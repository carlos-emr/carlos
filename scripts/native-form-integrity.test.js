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
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');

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
