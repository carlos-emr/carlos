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
const {existsSync} = require('node:fs');
const {chromium} = require('playwright');
const {installAgent} = require('./native-forms/acceptance/page-agent');

test('the native acceptance driver answers only routine prompts for the action it pressed', async t => {
    const executablePath = process.env.CHROMIUM || chromium.executablePath();
    if (!existsSync(executablePath)) return t.skip('Install Playwright Chromium or set CHROMIUM to its executable');
    const browser = await chromium.launch({executablePath});
    t.after(() => browser.close());
    const page = await browser.newPage();
    await page.setContent('<script id="native-form-data" type="application/json">{}</script><button id="save">Save</button><button id="print">Print</button>');
    // nosemgrep: javascript.playwright.security.audit.playwright-evaluate-code-injection.playwright-evaluate-code-injection -- repository-owned page agent
    await page.evaluate(installAgent, '^save$');
    await page.evaluate(() => {
        window.actions = [];
        window.promptFor = (choice, body = '', next = null) => {
            const modal = document.createElement('dialog');
            modal.className = 'nf-dialog';
            modal.innerHTML = '<div class="nf-dialog-body">' + body + '</div><div class="nf-dialog-buttons"><button>Cancel</button><button class="btn-primary"></button></div>';
            const primary = modal.querySelector('.btn-primary');
            primary.textContent = choice;
            primary.onclick = () => {
                window.actions.push([choice, modal.querySelectorAll('input:checked').length]);
                modal.close();
                modal.remove();
                if (next) setTimeout(next, 0);
            };
            document.body.append(modal);
            modal.showModal();
        };
        document.getElementById('save').onclick = () => window.promptFor('Continue', '', () => window.promptFor('Save anyway', '', () => window.promptFor('Save')));
        document.getElementById('print').onclick = () => window.promptFor('All pages', '<p>Which pages?</p>', () =>
            window.promptFor('Print', '<fieldset class="nf-entry-section"><legend>Which pages?</legend><input type="checkbox"><input type="checkbox" checked><input type="checkbox" disabled></fieldset>'));
    });
    for (const [button, expected] of [[0, 3], [1, 5]]) {
        await page.evaluate(index => window.nfAgent.press(index), button);
        await page.waitForFunction(count => window.actions.length === count, expected);
    }
    assert.deepEqual(await page.evaluate(() => window.actions), [['Continue', 0], ['Save anyway', 0], ['Save', 0], ['All pages', 0], ['Print', 2]]);

    for (const [index, choice, body] of [
        [0, 'Continue', 'Discard changes'], [0, 'Save', '<input>'], [0, 'Delete', ''], [0, 'Print', ''],
        [1, 'Print', '<input type="checkbox">'], [1, 'All pages', 'An unrelated choice'],
        [1, 'Print', '<fieldset class="nf-entry-section"><legend>Options</legend><input type="checkbox"></fieldset>']
    ]) {
        await page.evaluate(({index, choice, body}) => {
            document.querySelectorAll('body > button')[index].onclick = () => window.promptFor(choice, body);
            window.nfAgent.press(index);
        }, {index, choice, body});
        assert.equal(await page.locator('dialog[open]').count(), 1);
        assert.equal(await page.locator('dialog input:checked').count(), 0);
        // A refused prompt ends the observer, even if the next dialog uses a familiar label.
        await page.evaluate(index => {
            document.querySelector('dialog').remove();
            window.promptFor(index ? 'Print' : 'Save');
        }, index);
        assert.equal(await page.locator('dialog[open]').count(), 1);
        await page.evaluate(() => document.querySelector('dialog').remove());
    }
    await page.evaluate(() => {
        document.getElementById('native-form-data').remove();
        document.getElementById('save').onclick = () => window.promptFor('Save');
        window.nfAgent.press(0);
    });
    assert.equal(await page.locator('dialog[open]').count(), 1);
    assert.equal(await page.evaluate(() => window.actions.length), 5);
});
