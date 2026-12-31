// Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
// SPDX-License-Identifier: AGPL-3.0-or-later
'use strict';

// Browser half of the opt-in F40 rehearsal. The Java half verifies the installed digest, SQL and PDF content.
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {join} = require('node:path');
const {chromium} = require('playwright');
const {start, pageData} = require('../../native-form-browser/server');

async function run() {
    const directory = process.argv[2];
    const browser = await chromium.launch({executablePath: process.env.CHROMIUM});
    const {backend, origin, stop} = await start();
    try {
        const page = await browser.newPage();
        const faults = [];
        page.on('pageerror', error => faults.push(error.message));
        page.setDefaultTimeout(10000);
        assert.match(origin, /^http:\/\/127\.0\.0\.1:\d+$/);
        async function visit(address, parameters = {}) {
            const url = new URL(address, origin);
            assert.equal(url.origin, origin);
            assert.equal(url.pathname, '/carlos/form/native');
            for (const [key, value] of Object.entries(parameters)) url.searchParams.set(key, value);
            // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- only the fixture's checked loopback origin and form path, with URL-encoded parameters
            await page.goto(url.href);
        }
        const aliases = JSON.parse(readFileSync(join(directory, 'registration.json'), 'utf8')).aliases.paths;
        for (const region of ['ON', 'BC']) {
            const facts = {'patient.province': region, 'patient.rosterStatus': 'TE'};
            const data = pageData(directory, {facts});
            const address = backend.add(data);
            await visit(address);
            await page.waitForSelector('#native-form[data-state="open"]');
            const button = name => page.getByRole('button', {name, exact: true}).first();
            const field = id => page.locator('[data-item="' + id + '"]').first();
            assert.ok(await page.getByText('Only rostered patients can be referred to Social Worker.').isVisible());
            await button('30. communication problem').click();
            await button('31. communication problem').press('Enter');
            assert.equal(await field('r_rpi1').inputValue(), '30');
            assert.equal(await field('r_rpi2').inputValue(), '31');
            const by = 'Dr "Sam" O\'Neil & <Co>';
            await field('c_referredBy').fill(by);
            for (const [index, id] of ['r_refComments', 'a_assComments', 'o_outComments'].entries()) {
                if (index) await button(index === 1 ? 'Assessment' : 'Outcome').click();
                await field(id).fill('FAKE ' + id);
                const saved = page.waitForResponse(response => response.url().includes('/nativeSave?'));
                await button('Save').click();
                await page.locator('dialog[open] button').last().click();
                assert.equal((await saved).status(), 200);
            }
            await visit(address, {formId: 'latest'});
            assert.equal(await field('o_outComments').inputValue(), 'FAKE o_outComments');
            await button('Assessment').click();
            assert.equal(await field('a_assComments').inputValue(), 'FAKE a_assComments');
            await button('Referral').click();
            assert.equal(await field('r_refComments').inputValue(), 'FAKE r_refComments');
            assert.equal(await field('c_referredBy').inputValue(), by);
            assert.equal(await field('r_rpi2').inputValue(), '31');
            const rostered = pageData(directory, {facts: {...facts, 'patient.rosterStatus': 'RO'}});
            await visit(backend.add(rostered));
            await page.waitForSelector('#native-form[data-state="open"]');
            assert.equal(await page.getByText('Only rostered patients can be referred to Social Worker.').isVisible(), false);
            const prints = aliases.filter(alias => alias.view === 'print');
            assert.equal(prints.length, 3);
            for (const [index, alias] of prints.entries()) {
                assert.equal(alias.page, 'page-' + (index + 1));
                const saved = pageData(directory, {facts, view: 'print', editor: {token: null},
                    record: {id: '41', isNew: false, isReadOnly: true, page: alias.page}});
                const printed = page.waitForResponse(response => response.url().includes('/nativeReport?'));
                await visit(backend.add(saved), {page: alias.page, view: 'print'});
                const response = await printed;
                assert.equal(response.status(), 200);
                const request = response.request().postDataJSON();
                assert.equal(request.record, '41');
                assert.equal(request.selection, 'page' + (index + 1));
                console.log(region, alias.path, request.selection);
            }
        }
        assert.deepEqual(faults, []);
        assert.deepEqual(backend.faults, []);
    } finally {
        await browser.close();
        await stop();
    }
}

run().catch(error => { console.error(error); process.exitCode = 1; });
