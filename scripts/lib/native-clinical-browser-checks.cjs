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
const {mount} = require('./native-form-browser-checks.cjs');

const item = (page, key) => page.locator('#item-' + key);
const change = async (node, value) => {
    await node.fill(value);
    await node.blur();
};
const patch = async submit => JSON.parse((await submit()).nativePatch);

async function retainDoseCheck(browser, data, conflict, original, action) {
    const record = {bb2: original, bbtargetN2: true};
    let cancel = true;
    const prompt = 'No disputed dose was applied.';
    const {page, close, dialogs, submit} = await mount(browser, {...data, record}, {
        dismiss: text => cancel && text.includes(prompt)
    });
    const save = () => submit('[data-action=' + action + ']');
    let delta;
    try {
        await page.locator('[data-picker=bb2]').selectOption(String(conflict + 1));
        await change(item(page, 'bb1'), 'Unrelated edit');
        assert.equal(await save(), undefined, 'Cancelling dose review must prevent submission');
        assert(dialogs.at(-1).includes(prompt));
        assert(dialogs.at(-1).includes(original || '(blank)'));
        assert.equal(await item(page, 'bb2').inputValue(), original);
        assert(await item(page, 'bb2').evaluate(node => document.activeElement === node));
        assert(await page.locator('.dose-review').isVisible());
        cancel = false;
        delta = await patch(save);
        assert.deepEqual(delta, {bb1: 'Unrelated edit'});
        // Delivery is intercepted. A failed save must leave the review in force for another attempt.
        cancel = true;
        assert.equal(await save(), undefined);
        assert(dialogs.at(-1).includes(prompt));
    } finally {
        await close();
    }
    const reopened = await mount(browser, {...data, record: {...record, ...delta}});
    try {
        assert.equal(await item(reopened.page, 'bb2').inputValue(), original);
        assert(await item(reopened.page, 'bbtargetN2').isChecked());
        assert.equal(await item(reopened.page, 'bb1').inputValue(), 'Unrelated edit');
        assert.equal(await reopened.page.locator('.dose-review').count(), 0);
    } finally {
        await reopened.close();
    }
}

async function doseReviewChecks(browser, data) {
    const choices = data.context.observations.menus.bb.choices;
    const conflict = choices.findIndex(choice => choice.conflict);
    const replacement = choices.findIndex(choice => choice.target);
    assert(conflict >= 0 && replacement >= 0);
    const record = {bb2: choices[conflict].conflict, bbtargetN2: true};
    await retainDoseCheck(browser, data, conflict, record.bb2, 'save');
    await retainDoseCheck(browser, data, conflict, '', 'saveExit');
    const {page, close, dialogs, submit} = await mount(browser, {...data, record});
    try {
        const pick = (key, index) => page.locator('[data-picker=' + key + ']').selectOption(String(index + 1));
        const notice = page.locator('.dose-review');
        const dose = item(page, 'bb2');
        await pick('bb2', conflict);
        assert.match(dialogs.at(-1), /6\.125mg.*6\.25mg.*manually/);
        assert.equal(await dose.inputValue(), record.bb2);
        assert.deepEqual(await patch(submit), {});
        // The simulated submit cancellation sets a newer, unrelated status.
        const status = page.locator('#status');
        const cancellation = await status.innerText();
        assert.match(cancellation, /Submission cancelled/);
        await page.emulateMedia({media: 'print'});
        assert(await notice.isVisible());
        assert.match(await notice.innerText(), /unresolved/);
        assert.doesNotMatch(await notice.innerText(), /6\.125|6\.25/);
        await page.emulateMedia({media: 'screen'});

        await dose.press('End');
        await dose.press('x');
        assert.equal(await notice.count(), 0);
        await dose.press('Backspace');
        assert.equal(await dose.inputValue(), record.bb2);
        await page.emulateMedia({media: 'print'});
        assert(await notice.isVisible(), 'Restoring the original dose restores the unresolved warning on paper');
        assert.doesNotMatch(await notice.innerText(), /6\.125|6\.25/);
        await page.emulateMedia({media: 'screen'});
        await change(dose, 'Temporary edit');
        assert.equal(await notice.count(), 0);
        await change(dose, '');
        assert(await notice.isVisible(), 'Blanking a temporary dose does not resolve the choice');
        await change(item(page, 'bb1'), 'Another entry');
        await dose.dispatchEvent('input');
        await change(dose, '   ');
        assert(await notice.isVisible());
        await change(dose, 'Manual entry');
        assert.equal(await notice.count(), 0);
        assert(await item(page, 'bbtargetN2').isChecked());
        assert.equal(await status.innerText(), cancellation);
        const start = dialogs.length;
        assert.deepEqual(await patch(submit), {bb1: 'Another entry', bb2: 'Manual entry'});
        assert(!dialogs.slice(start).some(text => text.includes('No disputed dose was applied.')));

        await pick('bb1', conflict);
        await pick('bb2', conflict);
        await pick('bb1', replacement);
        assert(await notice.isVisible());
        await pick('bb2', replacement);
        assert.equal(await notice.count(), 0);
        assert.equal(await dose.inputValue(), choices[replacement].label);
        assert(await item(page, 'bbtargetY2').isChecked());
        await change(dose, 'Manual entry');
        assert.equal(await notice.count(), 0, 'An explicit replacement ends the earlier conflict');
        assert.equal(await status.innerText(), cancellation);
    } finally {
        await close();
    }
}

async function visitChecks(browser, data) {
    await doseReviewChecks(browser, data);
    // Start from an imported row, including a manual result which differs from a recalculation.
    const context = {...data.context, clinicTimeZone: 'America/Toronto',
        rowDetails: {...data.context.rowDetails, clientSex: 'M', clientDOB: '1966/04/30'}};
    const record = {creat1: '155', eGFR1: '73', creat3: 'old', eGFR3: '51',
        NYHAI1: true, bb2: ' Existing dose ', bbtargetY2: true};
    const {page, close, dialogs, submit} = await mount(browser, {...data, context, record});
    try {
        await page.clock.setFixedTime(new Date('2026-07-01T12:00:00Z'));
        assert.deepEqual(await patch(submit), {});
        const second = page.locator('[data-picker=bb2]');
        const disputed = context.observations.menus.bb.choices.findIndex(choice => choice.conflict);
        assert.notEqual(disputed, -1);
        await second.selectOption(String(disputed + 1));
        assert.match(dialogs.at(-1), /6\.125mg.*6\.25mg.*manually/);
        assert.equal(await second.inputValue(), '');
        assert.equal(await item(page, 'bb2').inputValue(), record.bb2);
        assert(await item(page, 'bbtargetY2').isChecked());
        assert.deepEqual(await patch(submit), {});

        await change(item(page, 'creat1'), '150');
        assert.equal(await item(page, 'eGFR1').inputValue(), '44');
        await change(item(page, 'creat1'), record.creat1);
        assert.equal(await item(page, 'eGFR1').inputValue(), record.eGFR1);
        assert.deepEqual(await patch(submit), {});

        await change(item(page, 'creat2'), '150');
        assert.equal(await item(page, 'eGFR2').inputValue(), '44');
        await change(item(page, 'eGFR2'), '39');
        await change(page.locator('[data-conversion=weight2]'), '100');
        assert.equal(await item(page, 'weight2').inputValue(), '45.4');
        await change(page.locator('[data-conversion=weight2]'), '1e2');
        assert.match(dialogs.at(-1), /not changed/);
        assert.deepEqual(await patch(submit), {creat2: '150', eGFR2: '39', weight2: '45.4'});
        for (const [symptom, rank] of [['fatigue', 'II'], ['SOBOE', 'III'], ['SOBresting', 'IV'],
            ['SOBresting', 'III'], ['SOBOE', 'II'], ['fatigue', 'I']]) {
            await item(page, symptom + '2').click();
            for (const level of ['I', 'II', 'III', 'IV'])
                assert.equal(await item(page, 'NYHA' + level + '2').isChecked(), rank === level);
        }
        assert(await item(page, 'NYHAI1').isChecked());
        // Check every option in every visit against the verified package data, including its target flag.
        const count = await page.evaluate(({pickers, menus}) => {
            const field = key => document.getElementById('item-' + key);
            let tested = 0;
            for (const {menu, key, yes, no} of pickers) {
                const picker = document.querySelector('[data-picker="' + key + '"]');
                const choices = menus[menu].choices;
                if (picker.options.length !== choices.length + 1) throw new Error('Dose list size ' + key);
                for (const [i, choice] of choices.entries()) {
                    const before = [field(key).value, field(yes).checked, field(no).checked];
                    picker.selectedIndex = i + 1;
                    if (picker.selectedOptions[0].text !== choice.label) throw new Error('Dose label ' + key);
                    picker.dispatchEvent(new Event('change', {bubbles: true}));
                    const after = [field(key).value, field(yes).checked, field(no).checked];
                    const expected = choice.conflict ? before : [choice.label, choice.target, !choice.target];
                    if (picker.value || expected.some((value, index) => value !== after[index]))
                        throw new Error('Dose or target ' + key + ' choice ' + (i + 1));
                    tested++;
                }
            }
            return tested;
        }, context.observations);
        assert.equal(count, 96);
        const edited = await patch(submit);
        assert.equal(edited.eGFR2, '39');
        for (const key of ['creat1', 'creat3', 'eGFR1', 'eGFR3', 'sex', 'birthDate'])
            assert(!Object.hasOwn(edited, key), key);
        await change(item(page, 'creat3'), '00');
        assert.equal(await submit(), undefined);
        assert.match(dialogs.at(-1), /positive creatinine/);
        await change(item(page, 'creat3'), '');
        assert.equal((await patch(submit)).eGFR3, '');
    } finally {
        await close();
    }
    const history = await mount(browser, {...data, context, record, readOnly: true});
    try {
        assert.equal(await history.page.locator('[data-picker]:disabled').count(), 9);
        assert.equal(await history.page.locator('[data-conversion]:disabled').count(), 3);
        assert.equal(await item(history.page, 'creat3').inputValue(), 'old');
        assert.equal(await item(history.page, 'eGFR3').inputValue(), '51');
    } finally {
        await history.close();
    }
}

async function gripChecks(browser, data) {
    const record = {dom1: '5', dom2: '35', dom3: '30', domAvg: '23.3',
        nonDom1: '1', nonDom2: '2', nonDom3: '3', nonDomAvg: '2'};
    const {page, submit, close} = await mount(browser, {...data, context: {...data.context, studyID: '960005'}, record});
    try {
        const imported = await submit();
        assert.equal(imported.studyID, '960005');
        assert.equal(imported.domAvg, '23.3');
        await change(item(page, 'nonDom3'), '4');
        let posted = await submit();
        assert.equal(posted.nonDomAvg, '2.33');
        assert.equal(posted.domAvg, '23.3');
        await change(item(page, 'dom1'), '0');
        assert.equal((await submit()).domAvg, '21.67');
        await change(item(page, 'dom1'), '5');
        const restored = await submit();
        assert.equal(restored.studyID, '960005');
        assert.equal(restored.domAvg, '23.3');
        await change(item(page, 'dom2'), 'bad');
        assert.equal(await submit(), undefined);
        assert.equal(await item(page, 'domAvg').inputValue(), '');
        await change(item(page, 'dom2'), '');
        posted = await submit();
        assert.equal(posted.domAvg, '');
        assert.equal(posted.nonDomAvg, '2.33');
    } finally {
        await close();
    }
}

async function coverageChecks(browser, data) {
    const tests = ['psa'];
    if (data.definition.id === 'lab-req-2010') tests.push('vitd');
    const exclusiveGroups = tests.map(key => [key + '_insured', key + '_uninsured']);
    const context = {...data.context, exclusiveGroups, initialPatchKeys: ['b_vitaminB12'],
        launchWarnings: ['Verify eligibility and choose coverage manually.']};
    const record = {...data.record, b_vitaminB12: true};
    const {page, submit, close} = await mount(browser, {...data, context, record});
    try {
        assert.match(await page.locator('#warnings').innerText(), /coverage manually/);
        const expected = {b_vitaminB12: true};
        assert.deepEqual(await patch(submit), expected);
        for (const [insured, selfPay] of exclusiveGroups) {
            assert(!await item(page, insured).isChecked());
            assert(!await item(page, selfPay).isChecked());
            for (const key of [insured, selfPay, insured]) {
                await item(page, key).check();
                expected[insured] = key === insured;
                expected[selfPay] = key === selfPay;
                assert.deepEqual(await patch(submit), expected);
            }
            await item(page, insured).uncheck();
            expected[insured] = false;
            assert.deepEqual(await patch(submit), expected);
        }
    } finally {
        await close();
    }
    const conflict = {...data.record, psa_insured: true, psa_uninsured: true};
    const imported = await mount(browser, {...data, context: {...data.context, exclusiveGroups}, record: conflict});
    try {
        for (const key of exclusiveGroups[0]) assert(await item(imported.page, key).isChecked());
        await item(imported.page, 'aci').fill('Another clinical observation');
        assert.deepEqual(await patch(imported.submit), {aci: 'Another clinical observation'});
        await item(imported.page, 'psa_uninsured').uncheck();
        assert.deepEqual(await patch(imported.submit), {aci: 'Another clinical observation', psa_uninsured: false});
    } finally {
        await imported.close();
    }
}

/** Exercise the installed package and host POST together with synthetic saved data. */
module.exports = async function clinicalChecks(browser, data) {
    switch (data.definition.id) {
        case 'chf': return visitChecks(browser, data);
        case 'grip-strength': return gripChecks(browser, data);
        case 'lab-req-2007':
        case 'lab-req-2010': return coverageChecks(browser, data);
    }
};
