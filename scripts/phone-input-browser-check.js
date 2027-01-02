/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
        .filter(tag => /\bname="workPhone(?:Extension)?"/.test(tag));
    assert.equal(controls.length, 2);
    const save = jsp.match(/name="submitbtn"[\s\S]*?(data-record-pointerdown="check-phone")/);
    assert.ok(save);
    // The page joins the extension to the number only for a type 3 specialist; stand in for that EL.
    const joinedBase = "${contactType eq 3 ? 'workPhone' : ''}";
    assert.ok(controls.join('').includes(joinedBase), 'the extension control no longer names its joined base this way');
    return controls.join('').replace(/\bvalue="[^"]*"/g, 'value=""')
        .replace(joinedBase, contactType === 3 ? 'workPhone' : '')
        + '<div><button ' + save[1] + '>Save</button></div>';
}

// Run the cover's own handlers with the same jQuery and validation plug-in as the JSP.
async function checkCoverValidation(browser, readerLoaded) {
    const web = path.join(__dirname, '../src/main/webapp');
    const jsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/fax/CoverPage.jsp'), 'utf8');
    const formTag = jsp.match(/<form id="coverPageForm"[^>]*>/);
    assert.ok(formTag, 'expected #coverPageForm in CoverPage.jsp');
    assert.ok(jsp.includes('data-start="fax.cover-page"'), 'expected data-start="fax.cover-page" in CoverPage.jsp');
    assert.ok(jsp.includes('<carlos:script src="/js/carlosPage.js"'), 'expected carlosPage.js in CoverPage.jsp');
    assert.ok(jsp.includes('<carlos:script src="/js/fax/coverPage.js"'), 'expected coverPage.js in CoverPage.jsp');
    // The waiting overlay as the page includes it, without its server parts.
    const spinnerJspf = fs.readFileSync(path.join(web, 'WEB-INF/jsp/includes/spinner.jspf'), 'utf8');
    const styleStart = spinnerJspf.indexOf('<style>');
    const styleEnd = spinnerJspf.indexOf('</style>', styleStart);
    const markupStart = spinnerJspf.indexOf('<div id="oscar-spinner-screen"', styleEnd);
    assert.ok(styleStart >= 0 && styleEnd > styleStart && markupStart > styleEnd,
        'expected <style> and #oscar-spinner-screen in spinner.jspf');
    const overlay = (spinnerJspf.slice(styleStart, styleEnd + '</style>'.length)
        + '\n' + spinnerJspf.slice(markupStart))
        .replace(/<%=[\s\S]*?%>/g, '')
        .replace(/\$\{pageContext\.request\.contextPath\}/g, '');
    const page = await browser.newPage();
    const posts = [];
    await page.route('**/*', async route => {
        if (route.request().method() === 'POST') posts.push(new URLSearchParams(route.request().postData()));
        await route.fulfill({contentType: 'text/html', body: 'Fixture'});
    });
    await page.goto('http://phone.test/cover');
    await page.setContent(`<div id="carlosPhoneMessages" data-area-code-needed="Include the area code."></div>${overlay}
        <div id="bodyrow" data-start="fax.cover-page" data-context-path="" data-slide-up="false">
        ${formTag[0].replace(/action=(["'])[^"']*\1/, 'action="/save" target="receipt"')}
        <input name="recipient" value="Test Clinic" required>
        <input name="recipientFaxNumber" data-carlos-phone="fax" id="primary" required>
        <input name="additionalRecipient_name" id="additionalRecipient_name">
        <input name="additionalRecipient_fax" data-carlos-phone="fax" id="additionalRecipient_fax">
        <button type="button" id="additionalRecipient_fax_btn">Add</button>
        <div id="fax-additional-recipients"></div><button type="submit" id="btnSend" name="method" value="queue">Send</button>
        <button type="submit" id="btnCancel" name="method" value="cancel" formnovalidate>Cancel</button>
        </form></div><iframe name="receipt"></iframe>`); // nosemgrep: javascript.playwright.security.audit.playwright-setcontent-injection.playwright-setcontent-injection -- static synthetic controls
    for (const script of ['library/jquery/jquery-3.7.1.min.js', 'library/jquery/jquery.validate-1.21.0.min.js', 'js/spinner.js', 'js/carlosPage.js']) {
        await page.addScriptTag({path: path.join(web, script)});
    }
    if (readerLoaded) await page.addScriptTag({path: path.join(web, 'share/javascript/carlosPhoneInput.js')});
    await page.addScriptTag({path: path.join(web, 'js/fax/coverPage.js')});
    const primary = page.locator('#primary'), copy = page.locator('#additionalRecipient_fax');
    const send = page.locator('#btnSend'), add = page.locator('#additionalRecipient_fax_btn');
    const waiting = page.locator('#oscar-spinner-screen'), copyName = page.locator('#additionalRecipient_name');
    async function assertCopyNumberAsked() {
        assert.equal(await page.locator('label[for="additionalRecipient_fax"]').innerText(), 'Recipient fax number required');
        assert.equal(posts.length, 0);
        assert.equal(await waiting.isVisible(), false, 'A fax that is not sent must not be covered by the waiting screen');
    }
    // Cancel leaves an unfinished form and does not say that a fax is being sent.
    await Promise.all([page.waitForResponse(r => r.request().method() === 'POST'), page.locator('#btnCancel').click()]);
    assert.deepEqual(posts.splice(0).map(post => post.getAll('method')), [['cancel']]);
    assert.equal(await waiting.isVisible(), false);
    await send.click();
    assert.equal(await page.locator('label[for="primary"]').innerText(), 'Recipient fax number required');
    assert.equal(posts.length, 0);
    assert.equal(await waiting.isVisible(), false);
    await primary.fill('555-0177');
    if (readerLoaded) {
        async function assertRefused(field) {
            assert.equal(await field.getAttribute('aria-invalid'), 'true');
            assert.equal(await field.evaluate(el => jQuery(el).valid()), false);
            const message = await field.getAttribute('aria-describedby');
            assert.equal(await page.locator('#' + message + '[role=alert]').innerText(), 'Include the area code.');
            assert.equal(await field.evaluate(el => document.activeElement === el), true);
            assert.equal(posts.length, 0);
        }
        await primary.press('Tab');
        await send.click();
        await assertRefused(primary);
        await primary.fill('');
        await primary.pressSequentially('4165550177');
        assert.equal(await primary.inputValue(), '4165550177');
        await copyName.fill('Test Copy');
        await send.click();
        await assertCopyNumberAsked();
        await copy.fill('555-0178');
        await copy.press('Tab');
        await add.click();
        await assertRefused(copy);
        await copy.fill('(416) 555-0178');
        await copy.press('Tab');
        await add.click();
        assert.equal(await page.locator('[name=copyToRecipients]').count(), 1);
        assert.equal(await page.locator('[role=alert]').count(), 0);
        assert.notEqual(await primary.getAttribute('aria-invalid'), 'true');
        assert.notEqual(await copy.getAttribute('aria-invalid'), 'true');
    } else {
        await copyName.fill('Test Copy');
        await send.click();
        await assertCopyNumberAsked();
        await copyName.fill('');
    }
    await Promise.all([page.waitForResponse(r => r.request().method() === 'POST'), send.click()]);
    assert.equal(posts.length, 1);
    assert.deepEqual(posts[0].getAll('method'), ['queue']);
    assert.equal(await waiting.isVisible(), true);
    assert.equal(posts[0].get('recipientFaxNumber'), readerLoaded ? '416-555-0177' : '555-0177');
    if (readerLoaded) assert.equal(JSON.parse('{' + posts[0].get('copyToRecipients') + '}').fax, '416-555-0178');
    await page.close();
}

async function main() {
    const browser = await chromium.launch(getLaunchOptions(process.env.CHROME_PATH || process.env.CHROME_BIN || process.env.CARLOS_SMOKE_CHROMIUM));
    try {
        await checkCoverValidation(browser, false);
        await checkCoverValidation(browser, true);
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
        const homeExt = page.locator('[name=ext]');
        await home.evaluate(input => { input.defaultValue = '604-555-0123 ext. 22'; });
        await homeExt.fill('33');
        await homeExt.press('Tab');
        assert.equal(await page.evaluate(() => carlosPhoneInput.check(document)), false);
        assert.equal(await homeExt.getAttribute('aria-invalid'), 'true');
        assert.equal(await home.inputValue(), '604-555-0123 ext. 22');
        await homeExt.fill('');
        await home.fill('6045550123 x22');
        await home.press('Tab');
        assert.equal(await page.evaluate(() => carlosPhoneInput.check(document)), true);
        assert.equal(await home.inputValue(), '604-555-0123 ext. 22');
        assert.equal(await homeExt.inputValue(), '');
        await home.fill('6045550123 x23');
        await home.press('Tab');
        assert.equal(await home.inputValue(), '604-555-0123');
        assert.equal(await homeExt.inputValue(), '23');
        await homeExt.fill('');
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
        await home.fill('+44 20 7946 0100*');
        await home.press('Tab');
        assert.equal(await home.inputValue(), '+44 20 7946 0100');
        assert.equal(await page.locator('[name=homePreferred]').isChecked(), true);
        const cell = page.locator('[name=cell]');
        await cell.fill('416-555-0101*');
        await cell.press('Tab');
        await page.evaluate(() => document.forms[0].addEventListener('submit', event => {
            event.preventDefault();
            window.postedPreference = Object.fromEntries(new FormData(event.target));
        }, {once: true}));
        await page.locator('#save').click();
        const preferred = await page.evaluate(() => window.postedPreference);
        assert.equal(preferred.home, '+44 20 7946 0100');
        assert.equal(preferred.homePreferred, undefined);
        assert.equal(preferred.cell, '416-555-0101');
        assert.equal(preferred.cellPreferred, 'on');
        // A user can change their mind after a marked number was formatted. Rechecking
        // the form must not resurrect the mark or select another phone on their behalf.
        await page.locator('[name=cellPreferred]').uncheck();
        assert.equal(await page.evaluate(() => carlosPhoneInput.check(document)), true);
        const cleared = await page.evaluate(() => Object.fromEntries(new FormData(document.forms[0])));
        assert.equal(cleared.cell, '416-555-0101');
        assert.equal(cleared.homePreferred, undefined);
        assert.equal(cleared.workPreferred, undefined);
        assert.equal(cleared.cellPreferred, undefined);
        await page.evaluate(() => {
            const input = document.createElement('input');
            input.dataset.carlosPhone = 'phone';
            input.id = 'dynamic';
            document.forms[0].appendChild(input);
            carlosPhoneInput.setValue(input, '(250) 555-0101');
        });
        const dynamic = page.locator('#dynamic');
        assert.equal(await dynamic.inputValue(), '250-555-0101');
        await dynamic.fill('000-000-0000');
        await dynamic.blur();
        assert.equal(await dynamic.inputValue(), '');
        assert.equal(await page.evaluate(() => carlosPhoneInput.check(document.forms[0])), true);
        assert.equal(await dynamic.inputValue(), '');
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
        // Install the same pointer listener after both controls exist, as the deferred JSP script does.
        await page.addScriptTag({path: path.join(__dirname, '../src/main/webapp/js/demographic/record-actions.js')});
        const number = joined.locator('[name="workPhone"]');
        const extension = joined.locator('[name="workPhoneExtension"]');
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

        await external.locator('[name="workPhoneExtension"]').fill('11');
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

        const contactPhone = external.locator('[name="workPhone"]');
        const contactExt = external.locator('[name="workPhoneExtension"]');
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

        for (const spelling of ['+44 0 20 7946 0123', '011 44 0 20 7946 0123',
            '+49 0 5555555550123', '011 49 0 5555555550123']) {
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
