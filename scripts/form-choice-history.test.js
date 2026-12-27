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

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const web = path.join(__dirname, '../src/main/webapp');
const source = fs.readFileSync(path.join(web, 'share/javascript/forms/form-choice-history.js'), 'utf8');
const {bindFormChoiceHistory: bind, showFormChoiceHint} = vm.runInNewContext(
    source + '\n({bindFormChoiceHistory, showFormChoiceHint})');

function field(name, type, handler) {
    const attributes = new Map([['onclick', handler]]);
    return {name, type, style: {}, defaultChecked: false, disabled: false, checked: false,
        setAttribute: (key, value) => attributes.set(key, value), getAttribute: key => attributes.get(key)};
}

function open(elements, warning) {
    let submit;
    elements.namedItem = name => elements.find(e => e.name === name);
    bind({elements, addEventListener(event, listener) {
        if (event === 'formdata') submit = listener;
    }}, warning);
    return () => {
        const formData = new FormData();
        submit({formData});
        return formData.get('__clearedChoices');
    };
}

test('full post names deliberate clears and retains the opening revision across autosaves', () => {
    const prior = field('questionNo', 'radio');
    const replacement = field('questionYes', 'radio');
    const extra = field('second', 'checkbox');
    const inactive = field('hidden', 'checkbox');
    prior.defaultChecked = prior.checked = extra.defaultChecked = extra.checked = inactive.defaultChecked = true;
    inactive.disabled = true;
    const submit = open([prior, replacement, extra, inactive, field('notes', 'text')]);
    assert.equal(submit(), '');
    prior.checked = extra.checked = false;
    replacement.checked = true;
    assert.equal(submit(), 'questionNo second');
    assert.equal(submit(), 'questionNo second');
    extra.checked = true;
    assert.equal(submit(), 'questionNo');
    prior.checked = true;
    replacement.checked = false;
    assert.equal(submit(), '');
});

test('an unsupported original code identifies the control and preserves readable answers and print', () => {
    const unsupported = field('review', 'radio');
    const answer = field('answer', 'checkbox');
    answer.checked = true;
    const notes = field('notes', 'textarea');
    const save = field('', 'button', 'return onSaveExit();');
    const print = field('', 'button', 'return onPrintAll();');
    const submit = open([unsupported, answer, notes, save, print],
        {id: 'warning', dataset: {fields: 'review'}});
    assert.equal(submit(), '');
    assert.equal(unsupported.getAttribute('aria-invalid'), 'true');
    assert.equal(unsupported.getAttribute('aria-describedby'), 'warning');
    assert.equal(unsupported.disabled, true);
    assert.equal(answer.getAttribute('aria-invalid'), undefined);
    assert.equal(answer.checked, true);
    assert.equal(answer.disabled, true);
    assert.equal(notes.readOnly, true);
    assert.equal(save.disabled, true);
    assert.equal(print.disabled, false);
});

test('legacy aliases use the stored name for explicit empty groups', () => {
    const hint = field('p2_eyesNotDiscussed', 'radio');
    hint.id = 'p2_eyesMoveNotDiscussed';
    assert.equal(showFormChoiceHint(hint, new Set(['p2_eyes'])), false);
    assert.equal(showFormChoiceHint(hint, new Set()), true);
    assert.equal(showFormChoiceHint(null, new Set()), false);
    assert.equal(showFormChoiceHint(field(hint.name, 'text'), new Set()), false);
});

test('absent groups on saved records remain display hints until explicitly confirmed', () => {
    for (const id of ['0', '-1', '', '42']) {
        const hint = field('p2_eyesNotDiscussed', 'radio');
        hint.id = 'p2_eyesMoveNotDiscussed';
        const recorded = field('p1_cribNotDiscussed', 'radio');
        recorded.defaultChecked = recorded.checked = true;
        const elements = [hint, recorded];
        elements.namedItem = name => name === 'formId' ? {value: id} : null;
        const handlers = {};
        let confirmations = 0;
        bind({elements, addEventListener(event, listener) { handlers[event] = listener; }},
            null, () => { confirmations += 1; });
        hint.checked = true;
        function submit() {
            const formData = new FormData();
            for (const el of elements) if (el.checked) formData.set(el.name, 'on');
            handlers.formdata({formData});
            return formData;
        }
        assert.equal(submit().get('__choiceHistoryVersion'), '2');
        assert.equal(submit().has(recorded.name), true);
        assert.equal(submit().has(hint.name), id !== '42');
        assert.equal(hint.checked, true);
        handlers.click({target: recorded});
        assert.equal(confirmations, 0);
        handlers.click({target: hint});
        handlers.click({target: hint});
        assert.equal(confirmations, id === '42' ? 1 : 0);
        assert.equal(submit().has(hint.name), true);
        assert.equal(submit().has(hint.name), true);
        hint.checked = recorded.checked = false;
        const cleared = submit();
        assert.equal(cleared.has(hint.name), false);
        assert.equal(cleared.get('__clearedChoices'), recorded.name);
    }
});

test('2009 combined guides submit first-visit defaults and keep saved empty groups unrecorded', () => {
    const guides = path.join(web, 'WEB-INF/jsp/form');
    const first = fs.readFileSync(path.join(guides, 'formrourke2009p1.jsp'), 'utf8');
    const editor = fs.readFileSync(path.join(guides, 'formrourke2009complete.jsp'), 'utf8');
    assert.match(first, /name="ID"\s+value="<%= SafeEncode\.forHtmlAttribute\(props\.getProperty\("ID", "0"\)\) %>"/);
    assert.match(first, /name="formId" value="<%=formId%>"/);
    assert.match(editor, /\/share\/javascript\/forms\/form-choice-history\.js/);
    assert.match(editor, /bindFormChoiceHistory\(document\.getElementById\('frmP1'\)\)/);
    const initialize = editor.slice(editor.indexOf('function setDefaultValues()'), editor.indexOf('function initTextAreas()'));
    for (const id of ['-1', '0', '42']) {
        const saved = id === '42';
        const handlers = {};
        const elements = ['p1_breastFeeding1w', 'p1_formulaFeeding1w'].flatMap(group =>
            ['Ok', 'OkConcerns', 'No', 'NotDiscussed'].map(suffix => {
                const input = field(group + suffix, 'radio');
                assert.ok(first.includes('name="' + input.name + '"'));
                input.getAttributeNode = () => ({value: "onCheck(this,'" + group + "')"});
                return input;
            }));
        elements.namedItem = key => key === 'formId' ? {value: id} : null;
        const form = {elements, addEventListener(event, listener) { handlers[event] = listener; }};
        const answer = elements[0];
        const hint = elements.at(-1);
        answer.checked = answer.defaultChecked = saved;
        bind(form);
        const document = {forms: [form], getElementById: key => elements.find(item => item.name === key)};
        vm.runInNewContext(initialize + '\nsetDefaultValues();', {document, setColour() {}});
        function post() {
            const formData = new FormData();
            for (const input of elements) if (input.checked) formData.set(input.name, 'on');
            handlers.formdata({formData});
            return formData;
        }
        assert.equal(hint.checked, true);
        assert.equal(post().has(hint.name), !saved);
        assert.equal(post().has(answer.name), saved);
        assert.equal(post().get('__choiceHistoryVersion'), '2');
        assert.equal(post().get('__clearedChoices'), '');
        handlers.click({target: hint});
        assert.equal(post().has(hint.name), true);
        answer.checked = false;
        assert.equal(post().get('__clearedChoices'), saved ? answer.name : '');
    }
});
test('all four 2009 guides restore each choice from the column the input actually posts', () => {
    const bindings = new Map();
    for (let page = 1; page <= 4; page++) {
        const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/form/formrourke2009p' + page + '.jsp'), 'utf8');
        const inputs = jsp.matchAll(/<input\s+type="(?:radio|checkbox)"[^>]*?\bname="(\w+)"[^>]*?props\.getProperty\("(\w+)"/g);
        for (const [, name, column] of inputs) {
            assert.equal(name, column, 'Guide ' + page + ' should populate ' + name + ' from its own column');
            assert.equal(bindings.has(name), false);
            bindings.set(name, column);
        }
    }
    assert.equal(bindings.size, 1075);
    const stored = new Set(['p3_cereal9mOk', 'p3_introCowMilk9mOkConcerns']);
    const rendered = [...bindings].filter(([, column]) => stored.has(column)).map(([name]) => name);
    assert.deepEqual(new Set(rendered), stored);
});

test('each 2009 choice clears only its own group, including hepatitis vaccine at one month', () => {
    const directory = path.join(web, 'WEB-INF/jsp/form');
    const complete = fs.readFileSync(path.join(directory, 'formrourke2009complete.jsp'), 'utf8');
    const controls = [];
    for (let page = 1; page <= 4; page++) {
        const guide = fs.readFileSync(path.join(directory, 'formrourke2009p' + page + '.jsp'), 'utf8');
        const input = /<input\s+type="radio"\s+id="(\w+)"\s+name="(\w+)"\s+onclick="onCheck\(this,\s*'(\w+)'\)"/g;
        for (const [, id, name, group] of guide.matchAll(input)) controls.push({id, name, group, checked: false});
    }
    assert.equal(controls.length, 1072);
    const groups = new Set(controls.map(control => control.group));
    assert.equal(groups.size, 351);
    for (const control of controls) {
        const matches = [...groups].filter(group => control.id.startsWith(group));
        assert.deepEqual(matches, [control.group], control.id);
    }
    const start = complete.indexOf('function onCheck(');
    const end = complete.indexOf('function reset()', start);
    assert.ok(start >= 0 && end > start);
    const invoke = vm.runInNewContext(complete.slice(start, end) + '\nonCheck', {
        document: {forms: [{elements: controls}]}, setColour() {}
    });
    const pair = controls.filter(control => control.group === 'p1_hepatitisVaccine1m');
    assert.equal(pair.length, 2);
    const unrelated = controls.find(control => control.name === 'p3_cereal9mOk');
    unrelated.checked = true;
    for (const selected of [...pair, pair[0]]) {
        selected.checked = true;
        invoke(selected, selected.group);
        assert.deepEqual(pair.filter(control => control.checked), [selected]);
        assert.equal(unrelated.checked, true);
    }
});
