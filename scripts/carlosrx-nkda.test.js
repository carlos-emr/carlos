/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const view = name => fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/carlosrx', name), 'utf8');
const reaction = view('AddReaction2.jsp');
const addReactionJs = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/rx/addReaction.js'), 'utf8');
const allergyAssembler = fs.readFileSync(path.join(__dirname,
    '../src/main/java/io/github/carlos_emr/carlos/prescript/web/RxAllergyPageViewModelAssembler.java'), 'utf8');
const handler = fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/rx-allergy-submit.js'), 'utf8');

function editor({type = 0, nonDrug, editing = '', count = 1, conflict = false, consent = true} = {}) {
    const messages = [];
    const form = {
        elements: {type: {value: String(type)}, nonDrug: nonDrug == null ? undefined : {value: nonDrug},
            allergyToArchive: {value: editing}},
        dataset: {editId: editing, nkdaId: count === 1 ? '77' : '0', nkdaCount: String(count), nkdaConflict: String(conflict),
            nkdaConflictMessage: 'NKDA conflict', replaceNkdaMessage: 'Replace NKDA?'}
    };
    const win = {};
    vm.runInNewContext(handler, {
        window: win,
        alert: text => messages.push(text),
        confirm: text => { messages.push(text); return consent; }
    });
    const submit = win.doSubmit;
    return {form, messages, save: () => submit(form), archiveId: () => form.elements.allergyToArchive.value};
}

test('CARLOS Rx checks active drug reactions before recording or reactivating NKDA', () => {
    const list = view('allergyRecords.jspf');
    const chooser = view('ChooseAllergy2.jsp');
    assert.match(allergyAssembler, /CarlosRxAllergyStatus\.from\(records\)/);
    assert.match(allergyAssembler, /status\.canRecordNkda\(null\)/);
    assert.match(allergyAssembler, /status\.canReactivate\(allergy\)/);
    assert.match(list, /<c:when test="\$\{page\.canRecordNkda\}">[\s\S]*?value="NKDA"[\s\S]*?<c:otherwise>[\s\S]*?value="NKDA" disabled="disabled"/);
    assert.match(list, /allergy\.archived and not allergy\.canReactivate/);
    assert.match(chooser, /data-on-click="rx\.addCustomNkda"/);
    assert.match(chooser, /page\.nkdaDisabled/);
    assert.match(allergyAssembler, /CarlosRxAllergyStatus\.from\(sidebar\.entries\(\)\)\.canRecordNkda\(null\)/);
    assert.match(addReactionJs, /document\.addEventListener\('submit'[\s\S]*?window\.doSubmit\(event\.target\)[\s\S]*?event\.preventDefault\(\)/);
    assert.match(reaction, /data-nkda-conflict="\$\{page\.nkdaConflict \? 'true' : 'false'\}"/);
    assert.match(allergyAssembler, /nkda && !allergyStatus\.canRecordNkda\(allergyToArchive\)/);
    const conflict = editor({count: 0, conflict: true});
    assert.equal(conflict.save(), false);
    assert.equal(conflict.messages.length, 1);
    assert.equal(editor({count: 0}).save(), true);
    const amended = editor({editing: '77'});
    assert.equal(amended.save(), true);
    assert.equal(amended.archiveId(), '77');
    assert.deepEqual(amended.messages, []);
});

test('both custom and coded reactions replace the active NKDA only with explicit consent', () => {
    for (const fields of [{nonDrug: 'off'}, {type: 8}, {type: 13}]) {
        const accepted = editor(fields);
        assert.equal(accepted.save(), true);
        assert.equal(accepted.archiveId(), '77');
        assert.equal(accepted.messages.length, 1);
        const declined = editor({...fields, consent: false});
        assert.equal(declined.save(), false);
        assert.equal(declined.archiveId(), '');
        const noNkda = editor({...fields, count: 0});
        assert.equal(noNkda.save(), true);
        assert.equal(noNkda.archiveId(), '');
        assert.deepEqual(noNkda.messages, []);
    }
});

test('a retry with a non-drug reaction leaves NKDA active and preserves the original amendment target', () => {
    const custom = editor({nonDrug: 'off'});
    assert.equal(custom.save(), true);
    custom.form.elements.nonDrug.value = 'on';
    assert.equal(custom.save(), true);
    assert.equal(custom.archiveId(), '');
    assert.equal(custom.messages.length, 1);
    assert.match(allergyAssembler, /hiddenNonDrugOn = !showNonDrugSelect && Boolean\.TRUE\.equals\(nonDrug\)/);
    for (const page of [reaction, view('../rx/AddReaction2.jsp')]) {
        assert.match(page, /<c:when test="\$\{page\.hiddenNonDrugOn\}">\s*<input type="hidden" name="nonDrug" value="on"\/>/);
    }
    const edit = editor({editing: '85', type: 14, nonDrug: 'on'});
    assert.equal(edit.save(), true);
    assert.equal(edit.archiveId(), '85');
    assert.deepEqual(edit.messages, []);
    edit.form.elements.nonDrug.value = 'off';
    assert.equal(edit.save(), false);
    assert.equal(edit.archiveId(), '85');
    assert.equal(editor({nonDrug: ''}).save(), false);
    assert.equal(editor({nonDrug: 'off', count: 2}).save(), false);
});

test('reaction-only amendments can retain an unknown classification on imported rows', () => {
    assert.match(allergyAssembler, /keepUnknownOption = editing && nonDrug == null && \(type == 0 \|\| type == 8\)/);
    assert.match(reaction, /<c:when test="\$\{page\.keepUnknownNonDrugOption\}">\s*<option value="unchanged">Keep unknown/);
    for (const type of [0, 8]) {
        const edit = editor({type, editing: '85', nonDrug: 'unchanged', count: 0});
        assert.equal(edit.save(), true);
        assert.equal(edit.archiveId(), '85');
    }
    assert.equal(editor({nonDrug: '', count: 0}).save(), false);
});

test('both reaction forms confirm a custom drug replacement only after classification', () => {
    for (const page of [reaction, view('../rx/AddReaction2.jsp')]) {
        assert.match(page, /include file="\/WEB-INF\/jsp\/common\/rxAllergySubmit\.jspf"/);
        assert.match(page, /\/js\/rx\/addReaction\.js/);
        assert.match(page, /data-nkda-id="\$\{carlos:forHtmlAttribute\(page\.localNkdaId\)\}"/);
        assert.match(page, /data-nkda-conflict-message="\$\{carlos:forHtmlAttribute\(nkdaConflict\)\}"/);
        assert.match(page, /data-replace-nkda-message="\$\{carlos:forHtmlAttribute\(replaceNkda\)\}"/);
        assert.doesNotMatch(page, /allergyToArchive = nkdaId/);
    }
    const refused = editor({nonDrug: 'off', consent: false});
    assert.equal(refused.save(), false);
    assert.equal(refused.archiveId(), '');
    const accepted = editor({nonDrug: 'off'});
    assert.equal(accepted.save(), true);
    assert.equal(accepted.archiveId(), '77');
    accepted.form.elements.nonDrug.value = 'on';
    assert.equal(accepted.save(), true);
    assert.equal(accepted.archiveId(), '');
});

test('linked NKDA entries are reviewed on their own chart without retargeting the current form', () => {
    assert.match(allergyAssembler, /filter\(entry -> entry\.getDemographicNo\(\) == ownerNo\)/);
    assert.match(allergyAssembler, /localStatus\.nkdaCount\(\)/);
    assert.match(allergyAssembler, /linked\.getDemographicNo\(\) != ownerNo && CarlosRxAllergyStatus\.isNkda\(linked\)/);
    for (const [form, records, route] of [
        [reaction, view('allergyRecords.jspf'), '/carlosrx/allergies'],
        [view('../rx/AddReaction2.jsp'), view('../rx/ShowAllergies2.jsp'), '/rx/showAllergy']
    ]) {
        assert.match(form, /data-nkda-count="\$\{carlos:forHtmlAttribute\(page\.localNkdaCount\)\}"/);
        assert.match(records, /<c:when test="\$\{not allergy\.ownRecord\}">[\s\S]*?<c:when test="\$\{page\.canChangeAllergyStatus\}">/);
        for (const page of [form, records]) {
            const lines = page.split('\n');
            const idx = lines.findIndex(line => line.includes('carlosrx.reviewOwner'));
            assert.ok(idx > 0);
            const link = lines[idx - 1] + ' ' + lines[idx];
            assert.ok(link.includes(route + '?demographicNo='));
            assert.match(link, /target="_blank".*(ownerId|ownerDemographicNo)/);
            assert.doesNotMatch(link, /chartContext/);
        }
    }
    const add = editor({type: 14, count: 0});
    assert.equal(add.save(), true);
    assert.equal(add.archiveId(), '');
});
