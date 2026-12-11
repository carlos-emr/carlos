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

// Use the popup's actual controls for the two physical storage layouts it renders.
function professionalControls(contactType) {
    const jsp = fs.readFileSync(path.join(__dirname,
        '../src/main/webapp/WEB-INF/jsp/demographic/addEditProfessionalContact.jsp'), 'utf8');
    const controls = Array.from(jsp.matchAll(/<input\s[^>]*>/gi), match => match[0])
        .filter(tag => /\bname="pcontact\.workPhone(?:Extension)?"/.test(tag));
    assert.equal(controls.length, 2);
    const save = jsp.match(/name="submitbtn"[\s\S]*?(onpointerdown="[^"]*")/);
    assert.ok(save);
    return controls.join('').replace(/\bvalue="[^"]*"/g, 'value=""')
        .replace("${phoneContactType eq 3 ? 'pcontact.workPhone' : ''}", contactType === 3 ? 'pcontact.workPhone' : '')
        + '<div><button ' + save[1] + '>Save</button></div>';
}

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

        // The popup's type 3 specialist joins both controls in one physical column.
        // Independent patient and type 2 contact extensions may be saved on their own.
        const joined = page.locator('#specialist');
        const external = page.locator('#external');
        await page.evaluate(({specialist, contact}) => {
            for (const [id, markup] of [['specialist', specialist], ['external', contact]]) {
                const form = document.createElement('form');
                form.id = id;
                form.action = '/save';
                form.target = 'saved';
                form.innerHTML = markup;
                document.body.append(form);
            }
            window.confirmations = 0;
            document.addEventListener('submit', () => { window.confirmations++; });
        }, {specialist: professionalControls(3), contact: professionalControls(2)});
        const number = joined.locator('[name="pcontact.workPhone"]');
        const extension = joined.locator('[name="pcontact.workPhoneExtension"]');
        const check = form => form.evaluate(node => carlosPhoneInput.check(node));
        await extension.fill('ext. 002');
        await joined.locator('button').click();
        assert.equal(await extension.evaluate(input => input === document.activeElement), true);
        assert.equal(await check(joined), false);
        await joined.evaluate(form => HTMLFormElement.prototype.submit.call(form));
        assert.equal(await page.evaluate(() => window.confirmations), 0);
        assert.equal(await page.evaluate(() => window.scriptSaves), 1);
        assert.equal(saves, 3);
        assert.equal(await extension.evaluate(input => input === document.activeElement), true);
        assert.equal(await extension.inputValue(), 'ext. 002');
        assert.equal(await extension.getAttribute('aria-invalid'), 'true');
        const reason = await extension.getAttribute('aria-describedby');
        assert.equal(await page.locator('#' + reason).textContent(), 'Enter a phone number for this extension, or clear the Ext box.');
        await number.fill('6045550123');
        assert.equal(await extension.getAttribute('aria-invalid'), null);
        await number.press('Tab');
        assert.equal(await check(joined), true);
        assert.equal(await extension.getAttribute('aria-invalid'), null);
        assert.equal(await extension.inputValue(), '002');
        await Promise.all([page.waitForRequest(req => new URL(req.url()).pathname === '/save'),
            joined.locator('button').click()]);
        assert.equal(await page.evaluate(() => window.confirmations), 1);
        await number.fill('');
        assert.equal(await check(joined), false);
        await extension.fill('');
        assert.equal(await check(joined), true);
        assert.equal(await extension.getAttribute('aria-invalid'), null);

        // An orphan that was already displayed is unchanged, including equivalent digits.
        await extension.evaluate(input => carlosPhoneInput.setValue(input, '007'));
        assert.equal(await check(joined), true);
        await extension.fill('ext. 007');
        assert.equal(await check(joined), true);
        await number.evaluate(input => carlosPhoneInput.setValue(input, '604-555-0123'));
        await extension.evaluate(input => carlosPhoneInput.setValue(input, '007'));
        await number.fill('');
        assert.equal(await check(joined), true);
        assert.equal(await extension.inputValue(), '007');

        await extension.fill('loc 007');
        assert.equal(await check(joined), false);
        await extension.fill('');
        await number.fill('2505550100 ext. 009');
        await number.press('Tab');
        assert.equal(await extension.inputValue(), '009');
        await number.fill('');
        assert.equal(await check(joined), false);
        await extension.fill('');
        assert.equal(await check(joined), true);

        await external.locator('[name="pcontact.workPhoneExtension"]').fill('11');
        assert.equal(await check(external), true);
        await Promise.all([page.waitForRequest(req => new URL(req.url()).pathname === '/save'),
            external.locator('button').click()]);
        assert.equal(await page.evaluate(() => window.confirmations), 2);
        await dynamic.evaluate(input => carlosPhoneInput.setValue(input, ''));
        await home.evaluate(input => carlosPhoneInput.setValue(input, ''));
        await ext.evaluate(input => { input.disabled = false; });
        await ext.fill('12');
        assert.equal(await check(page.locator('form').first()), true);
        await Promise.all([page.waitForRequest(req => new URL(req.url()).pathname === '/save'),
            page.locator('#save').click()]);
        assert.equal(await page.evaluate(() => window.confirmations), 3);

        const contactPhone = external.locator('[name="pcontact.workPhone"]');
        const contactExt = external.locator('[name="pcontact.workPhoneExtension"]');
        await contactExt.evaluate(input => {
            const stored = input.cloneNode();
            stored.defaultValue = 'loc 007';
            stored.value = stored.defaultValue;
            input.replaceWith(stored);
        });
        await contactPhone.fill('6045550123 x007');
        assert.equal(await check(external), true);
        assert.equal(await contactPhone.inputValue(), '604-555-0123');
        assert.equal(await contactExt.inputValue(), 'loc 007');

        await contactExt.fill('33');
        await contactPhone.fill('+44 20 7946 0123 ext. 22');
        assert.equal(await check(external), false);
        assert.equal(await contactPhone.inputValue(), '+44 20 7946 0123 ext. 22');
        assert.equal(await contactExt.inputValue(), '33');
        const conflict = await contactPhone.getAttribute('aria-describedby');
        assert.equal(await page.locator('#' + conflict).textContent(), 'Extensions do not match.');
        await contactExt.fill('22');
        assert.equal(await check(external), true);
        assert.equal(await contactPhone.getAttribute('aria-invalid'), null);
        assert.equal(await contactPhone.inputValue(), '+44 20 7946 0123 ext. 22');
        await contactExt.fill('33');
        assert.equal(await check(external), false);
        await contactExt.fill('22');
        assert.equal(await check(external), true);
        await contactPhone.fill('+999 555 0123 ext. 22');
        assert.equal(await check(external), true);
        assert.equal(await contactPhone.inputValue(), '+999 555 0123 ext. 22');

        await contactExt.fill('');
        await contactPhone.fill('(6045550123-22');
        assert.equal(await check(external), true);
        assert.equal(await contactPhone.inputValue(), '604-555-0123');
        assert.equal(await contactExt.inputValue(), '22');
        await contactPhone.fill('1 (6045550123-22');
        assert.equal(await check(external), false);
        assert.equal(await contactPhone.inputValue(), '1 (6045550123-22');

        const longPhone = '6045550123' + '-'.repeat(241);
        await contactPhone.fill(longPhone);
        assert.equal(await check(external), false);
        assert.equal(await contactPhone.inputValue(), longPhone);
        assert.equal(await contactPhone.getAttribute('aria-invalid'), 'true');
        await contactPhone.fill(longPhone.slice(0, -1));
        assert.equal(await check(external), true);
        assert.equal(await contactPhone.inputValue(), '604-555-0123');

        for (const spelling of ['+44 0 20 7946 0123', '011 44 0 20 7946 0123']) {
            const typed = spelling.padEnd(251, '-');
            await contactPhone.fill(typed);
            assert.equal(await check(external), true);
            assert.equal(await contactPhone.inputValue(), typed);
        }
        const international = '+44 0 20 7946 0123';
        const inline = international.padEnd(251, '-') + ' x22';
        await contactExt.fill('33');
        await contactPhone.fill(inline);
        assert.equal(await check(external), false);
        assert.equal(await contactPhone.inputValue(), inline);
        assert.equal(await contactExt.inputValue(), '33');
        const longConflict = await contactPhone.getAttribute('aria-describedby');
        assert.equal(await page.locator('#' + longConflict).textContent(), 'Extensions do not match.');
        await contactExt.fill('22');
        assert.equal(await check(external), true);
        assert.equal(await contactPhone.inputValue(), inline);

        // The outer limit counts the folded value; pass-through keeps the original bytes.
        const withinLimit = international.padEnd(256, '-') + '\u200b';
        await contactPhone.fill(withinLimit);
        assert.equal(await check(external), true);
        assert.equal(await contactPhone.inputValue(), withinLimit);
        const overLimit = international.padEnd(257, '-') + '\u200b';
        await contactPhone.fill(overLimit);
        assert.equal(await check(external), false);
        assert.equal(await contactPhone.inputValue(), overLimit);
    } finally {
        await browser.close();
    }
}
main().catch(error => { console.error(error); process.exitCode = 1; });
