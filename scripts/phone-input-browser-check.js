/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright');
const {getLaunchOptions} = require('./lib/playwright-harness');

async function main() {
    const browser = await chromium.launch(getLaunchOptions(process.env.CHROME_PATH || process.env.CHROME_BIN || process.env.CARLOS_SMOKE_CHROMIUM));
    try {
        const page = await browser.newPage();
        const fixture = fs.readFileSync(path.join(__dirname, 'fixtures/phone/phone-input-fixture.html'), 'utf8');
        let saves = 0;
        await page.route('http://phone.test/**', async route => {
            const saving = new URL(route.request().url()).pathname === '/save';
            if (saving) saves++;
            await route.fulfill({contentType: 'text/html', body: saving ? 'Saved' : ''});
        });
        await page.goto('http://phone.test/');
        await page.setContent(fixture); // nosemgrep: javascript.playwright.security.audit.playwright-setcontent-injection.playwright-setcontent-injection -- checked-in synthetic page; the test intercepts all requests
        await page.evaluate(() => {
            const submit = HTMLFormElement.prototype.submit;
            window.scriptSaves = 0;
            HTMLFormElement.prototype.submit = function () {
                window.scriptSaves++;
                return submit.apply(this, arguments);
            };
        });
        const script = {path: path.join(__dirname, '../src/main/webapp/share/javascript/carlosPhoneInput.js')};
        await page.addScriptTag(script);
        await page.evaluate(() => { window.firstPhoneSubmit = HTMLFormElement.prototype.submit; });
        await page.addScriptTag(script);
        assert.equal(await page.evaluate(() => window.firstPhoneSubmit === HTMLFormElement.prototype.submit), true);
        const home = page.locator('[name=home]');
        const legacy = page.locator('[name=legacy]');
        await legacy.focus();
        await home.focus();
        assert.equal(await legacy.inputValue(), 'old text');
        assert.equal(await legacy.getAttribute('aria-invalid'), null);
        await legacy.evaluate(input => {
            input.value = 'other legacy';
            input.dispatchEvent(new Event('change', {bubbles: true}));
        });
        assert.equal(await page.evaluate(() => carlosPhoneInput.check(document)), true);
        await home.fill('6045550123*');
        await home.press('Tab');
        assert.equal(await home.inputValue(), '604-555-0123');
        assert.equal(await page.locator('[name=homePreferred]').isChecked(), true);
        assert.equal(await page.locator('[name=workPreferred]').isChecked(), false);
        assert.equal(await page.locator('[name=cellPreferred]').isChecked(), false);
        await page.locator('[name=workPreferred]').check();
        assert.equal(await page.locator('[name=homePreferred]').isChecked(), false);
        assert.equal(await page.locator('[name=workPreferred]').isChecked(), true);
        await page.locator('[name=workPreferred]').uncheck();
        assert.equal(await page.locator('input[type=checkbox]:checked').count(), 0);
        await page.evaluate(() => {
            const input = document.createElement('input');
            input.dataset.carlosPhone = 'phone';
            input.id = 'dynamic';
            document.forms[0].appendChild(input);
            carlosPhoneInput.setValue(input, '(250) 555-0101');
        });
        const dynamic = page.locator('#dynamic');
        assert.equal(await dynamic.inputValue(), '250-555-0101');
        await dynamic.fill('555-0101');
        await page.locator('#save').click();
        assert.equal(await dynamic.evaluate(input => document.activeElement === input), true);
        assert.equal(await dynamic.getAttribute('aria-invalid'), 'true');
        const described = await dynamic.getAttribute('aria-describedby');
        assert.equal(await page.locator('#' + described).textContent(), 'Area code needed.');
        assert.equal(await page.evaluate(() => carlosPhoneInput.check(document.forms[0])), false);
        await page.evaluate(() => HTMLFormElement.prototype.submit.call(document.forms[0]));
        assert.equal(await page.evaluate(() => window.scriptSaves), 0);
        for (const skip of ['#cancel', '#search']) {
            await Promise.all([page.waitForResponse(response => response.url().includes('/save')), page.locator(skip).click()]);
        }
        assert.equal(saves, 2);
        await dynamic.fill('2505550199');
        assert.equal(await dynamic.getAttribute('aria-invalid'), null);
        assert.equal(await page.locator('#' + described).count(), 0);
        await Promise.all([page.waitForResponse(response => response.url().includes('/save')),
            page.evaluate(() => HTMLFormElement.prototype.submit.call(document.forms[0]))]);
        assert.equal(await dynamic.inputValue(), '250-555-0199');
        assert.equal(saves, 3);
        assert.equal(await page.evaluate(() => window.scriptSaves), 1);
        await dynamic.fill('604=555-0142');
        await dynamic.press('Tab');
        assert.equal(await dynamic.inputValue(), '604-555-0142');
        assert.equal(await page.getByRole('status').textContent(), 'Changed from 604=555-0142');
        await dynamic.evaluate(input => {
            input.value = 'untouched assignment';
            input.dispatchEvent(new Event('change', {bubbles: true}));
        });
        assert.equal(await page.evaluate(() => carlosPhoneInput.check(document)), true);
        assert.equal(await dynamic.inputValue(), 'untouched assignment');
        await dynamic.evaluate(input => {
            input.dataset.carlosPhone = 'phone-list';
            carlosPhoneInput.setValue(input, 'legacy comment|604-555-0123||');
        });
        await dynamic.fill('legacy comment|(250) 555-0150||n/a');
        await dynamic.press('Tab');
        assert.equal(await dynamic.inputValue(), 'legacy comment|250-555-0150||');
        assert.equal(await page.evaluate(() => carlosPhoneInput.check(document)), true);
        await dynamic.fill('legacy comment|555-0150||');
        await dynamic.press('Tab');
        assert.equal(await dynamic.getAttribute('aria-invalid'), 'true');
        assert.equal(await dynamic.inputValue(), 'legacy comment|555-0150||');
        const ext = page.locator('[name=ext]');
        await ext.evaluate(input => { input.disabled = true; input.value = '77'; });
        await home.fill('2505550111 x02');
        await home.press('Tab');
        assert.equal(await home.getAttribute('aria-invalid'), 'true');
        assert.equal(await ext.inputValue(), '77');
        await ext.evaluate(input => { input.value = ''; });
        await home.fill('2505550112 x02');
        await home.press('Tab');
        assert.equal(await home.inputValue(), '250-555-0112 ext. 02');
        assert.equal(await ext.inputValue(), '');
    } finally {
        await browser.close();
    }
}
main().catch(error => { console.error(error); process.exitCode = 1; });
