/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
'use strict';
// The production oscarMDS/Split.jsp with its own script and style files, used in Chromium with the keyboard only.
// Only the server is a fixture: one FAKE document of three pages.
//
// Run: node --test scripts/document-split-keyboard-browser-checks.js
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const {test, before, after} = require('node:test');
const {chromium} = require('playwright');

const ROOT = path.join(__dirname, '..');
const WEBAPP = path.join(ROOT, 'src/main/webapp');
const SPLIT_JSP = path.join(WEBAPP, 'WEB-INF/jsp/oscarMDS/Split.jsp');
const LABELS = Object.fromEntries(fs.readFileSync(path.join(ROOT, 'src/main/resources/oscarResources_en.properties'), 'utf8')
    .split(/\r?\n/).map(line => /^([\w.-]+)\s*[=:]\s*(.*)$/.exec(line)).filter(Boolean).map(([, key, value]) => [key, value]));
const TYPES = {'.js': 'application/javascript', '.css': 'text/css', '.png': 'image/png'};
const PAGE_IMAGE = fs.readFileSync(path.join(WEBAPP, 'images/notepad.gif'));

let browser;
before(async () => {
    const executablePath = process.env.PLAYWRIGHT_BROWSER_PATH || process.env.CHROME_PATH;
    browser = await chromium.launch({headless: true,
        ...(executablePath ? {executablePath} : {})});
});
after(async () => { if (browser) await browser.close(); });

function splitHtml() {
    const values = {
        'pageContext.response.locale.language': 'en', 'pageContext.request.contextPath': '', 'splitViewModel.documentId()': '77',
        'splitViewModel.queueID()': '1', 'splitViewModel.demoName()': 'FAKE-Pat, FAKE-Sample',
        'selectPageLabel': LABELS['oscarMDS.split.selectPage'], 'unsavedPagesLabel': LABELS['oscarMDS.split.unsavedPages'],
        'splitViewModel.splitSourceRevision()': 'a'.repeat(64), 'carlos:forUriComponent(splitViewModel.documentId())': '77'
    };
    const html = fs.readFileSync(SPLIT_JSP, 'utf8')
        .replace(/<%--[\s\S]*?--%>/g, '')
        .replace(/<%@ include file="[^"]*documentMutationScripts\.jspf" %>/, '<script src="/js/documentMutation.js"></script>')
        .replace(/<%@[\s\S]*?%>/g, '')
        .replace(/<carlos:scriptPolicy\s*\/>/g, '')
        .replace(/<carlos:stylesheet\s+href="([^"]+)"\s*\/>/g, '<link rel="stylesheet" href="$1"/>')
        .replace(/<carlos:script\s+src="([^"]+)"([^>]*)\/>/g, (_, src, attrs) =>
            `<script src="${src}"${/\bdefer=/.test(attrs) ? ' defer' : ''}></script>`)
        .replace(/<csrf:tokenname\/>/g, 'CSRF-TOKEN').replace(/<csrf:tokenvalue\/>/g, 'FAKE-TOKEN')
        .replace(/<fmt:message key="[^"]+" var="[^"]+"\/>/g, '')
        .replace(/<fmt:message\s+key=(["'])([^"']+)\1\s*\/>/g, (_, quote, key) => {
            assert.ok(Object.hasOwn(LABELS, key), 'No English text for ' + key);
            return LABELS[key];
        })
        .replace(/<c:if test="\$\{empty splitViewModel[\s\S]*?<\/c:if>/, '')
        .replace(/<c:forEach begin="1" end="\$\{splitViewModel\.pageCount\(\)\}" varStatus="pageStatus">([\s\S]*?)<\/c:forEach>/,
            (_, item) => [1, 2, 3].map(n => item.replace(/\$\{pageStatus\.index\}/g, n)).join(''))
        .replace(/<\/?c:if[^>]*>|<fmt:setBundle [^>]*\/>/g, '')
        .replace(/\$\{([^{}]*)\}/g, (_, expression) => {
            const inner = (/^carlos:\w+\((.*)\)$/.exec(expression.trim()) || [null, expression.trim()])[1];
            assert.ok(Object.hasOwn(values, inner), 'No fixture value for ${' + expression + '}');
            return values[inner];
        });
    assert.ok(!/<%|\$\{|<\/?(?:c|fmt|csrf|carlos):/.test(html), 'Unrendered JSP in the browser fixture');
    return html;
}

/**
 * With holdPictures, the page pictures stay unanswered until the test calls state.showPictures().
 * With realClose, window.close() is left to the browser, which obeys it in a window that a script has opened.
 */
async function withSplitter(body, {holdPictures = false, realClose = false} = {}) {
    const state = {saves: [], errors: [], answer: null, showPictures: null};
    const picturesShown = holdPictures ? new Promise(resolve => { state.showPictures = resolve; }) : null;
    const server = http.createServer((req, res) => {
        const url = new URL(req.url, 'http://fixture');
        const send = (content, type, status = 200) => { res.writeHead(status, {'Content-Type': type}); res.end(content); };
        if (url.pathname === '/oscarMDS/ViewSplit') return send(splitHtml(), 'text/html; charset=UTF-8');
        if (url.pathname === '/documentManager/ManageDocumentViewPage') {
            Promise.resolve(picturesShown).then(() => send(PAGE_IMAGE, 'image/gif'));
            return;
        }
        if (url.pathname === '/documentManager/SplitDocumentPages') {
            let data = '';
            req.on('data', chunk => { data += chunk; });
            req.on('end', () => {
                state.saves.push(new URLSearchParams(data).getAll('page'));
                state.answer = () => send(JSON.stringify({success: true, accepted: true, newDocNum: 78}), 'application/json');
            });
            return;
        }
        const file = path.join(WEBAPP, path.normalize(url.pathname));
        if (!file.startsWith(WEBAPP + path.sep) || file.includes('WEB-INF') || !fs.existsSync(file)) return send('', 'text/plain', 404);
        send(fs.readFileSync(file), TYPES[path.extname(file)] || 'application/octet-stream');
    });
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    const context = await browser.newContext({baseURL: `http://127.0.0.1:${server.address().port}`});
    let page = await context.newPage();
    if (realClose) {
        [page] = await Promise.all([context.waitForEvent('page'), page.evaluate(() => { window.open('about:blank'); })]);
    }
    page.setDefaultTimeout(5000);
    page.on('pageerror', error => state.errors.push(error.message));
    await page.addInitScript(stubClose => {
        window.FAKE_CLOSED = 0;
        if (stubClose) window.close = () => { window.FAKE_CLOSED++; };
        window.open = () => null;
    }, !realClose);
    try {
        await page.goto('/oscarMDS/ViewSplit');
        if (!holdPictures) await picturesLoaded(page);
        await body(page, state);
        assert.deepEqual(state.errors, []);
    } finally {
        await context.close();
        server.closeAllConnections();
        await new Promise(resolve => server.close(resolve));
    }
}

const picturesLoaded = page => page.waitForFunction(() => Array.from(document.querySelectorAll('img.page')).every(img => img.complete && img.naturalWidth > 0));

/** Moves the focus with the Tab key to the control of that name and presses a key on it. */
async function pressOn(page, name, key) {
    for (let i = 0; i < 60; i++) {
        await page.keyboard.press('Tab');
        const focused = await page.evaluate(() => {
            const el = document.activeElement;
            return el.getAttribute('aria-label') || el.textContent.replace(/\s+/g, ' ').trim();
        });
        if (focused === name) {
            await page.keyboard.press(key);
            return;
        }
    }
    assert.fail('The Tab key does not reach "' + name + '"');
}

const pagesIn = (page, list) => page.evaluate(id => Array.from(document.querySelectorAll('#' + id + ' span.num'), el => el.textContent), list);
const pressed = page => page.evaluate(() => Array.from(document.querySelectorAll('[aria-pressed="true"]'), el => el.getAttribute('aria-label')));

for (const key of ['Enter', 'Space']) {
    test(`shouldChooseAndAddPages_with${key}`, async () => withSplitter(async page => {
        await pressOn(page, 'Select page 3', key);
        await pressOn(page, 'Select page 1', key);
        assert.deepEqual(await pressed(page), ['Select page 1', 'Select page 3']);
        assert.equal(await page.locator('div[rotate].selected').count(), 2, 'the marked pages look selected as well');
        await pressOn(page, 'Select page 1', key);
        assert.deepEqual(await pressed(page), ['Select page 3']);

        await pressOn(page, LABELS['global.btnAdd'], key);
        assert.deepEqual(await pagesIn(page, 'builder'), ['3']);
        assert.deepEqual(await pagesIn(page, 'picker'), ['1', '2']);
        assert.deepEqual(await pressed(page), []);
    }));
}

test('shouldAnnounceTheSelection_whenAPageIsClicked', async () => withSplitter(async page => {
    await page.locator('#picker div[rotate]').nth(1).click({position: {x: 5, y: 5}});
    assert.deepEqual(await pressed(page), ['Select page 2']);
    await page.locator('#picker div[rotate]').nth(0).click({position: {x: 5, y: 5}});
    assert.deepEqual(await pressed(page), ['Select page 1']);
}));

test('shouldRotateRemoveAndOrderPages_withTheKeyboard', async () => withSplitter(async page => {
    await pressOn(page, 'Select page 1', 'Space');
    await pressOn(page, 'Select page 2', 'Space');
    await pressOn(page, LABELS['global.btnAdd'], 'Enter');
    await pressOn(page, 'Select page 2', 'Space');
    await pressOn(page, 'Rotate', 'Enter');
    assert.deepEqual(await page.locator('#builder div[rotate]').evaluateAll(all => all.map(el => el.getAttribute('rotate'))), ['0', '90']);

    await page.locator('#builder li').nth(1).getByRole('button', {name: 'Move page earlier'}).focus();
    await page.keyboard.press('Enter');
    assert.deepEqual(await pagesIn(page, 'builder'), ['2', '1']);
    assert.equal(await page.evaluate(() => document.activeElement.getAttribute('aria-label')), 'Move page earlier', 'the focus stays on the page being moved');

    await pressOn(page, LABELS.REMOVE, 'Enter');
    assert.deepEqual(await pagesIn(page, 'builder'), ['1']);
}));

test('shouldSaveOnceAndLockTheToolbar_withTheKeyboard', async () => withSplitter(async (page, state) => {
    await pressOn(page, 'Select page 2', 'Space');
    await pressOn(page, LABELS['global.btnAdd'], 'Enter');
    const save = LABELS['global.btnSave'] + ' & ' + LABELS['global.btnContinue'];
    await pressOn(page, save, 'Enter');
    await page.waitForFunction(() => document.querySelectorAll('#carlos-split-toolbar-list [aria-disabled="true"]').length === 4);
    await page.keyboard.press('Enter');
    await pressOn(page, 'Select page 1', 'Space');
    assert.deepEqual(await pressed(page), [], 'the selection is locked while the document is saved');
    for (let i = 0; !state.answer && i < 250; i++) await page.waitForTimeout(20);
    state.answer();
    await page.waitForFunction(() => document.querySelectorAll('[aria-disabled="true"]').length === 0);
    assert.deepEqual(state.saves, [['2,0']]);
}));

test('shouldCloseTheWindow_withTheKeyboard', async () => withSplitter(async page => {
    await pressOn(page, LABELS['global.btnClose'], 'Space');
    assert.equal(await page.evaluate(() => window.FAKE_CLOSED), 1);
}));

test('shouldShowThePageRotated_whenRotatedBeforeItsPictureHasLoaded', async () => withSplitter(async (page, state) => {
    await pressOn(page, 'Select page 1', 'Space');
    await pressOn(page, 'Rotate', 'Enter');
    assert.equal(await page.locator('#picker canvas').count(), 0);
    state.showPictures();
    await page.waitForSelector('#picker canvas');
    await picturesLoaded(page);
    const [size, painted] = await page.locator('#picker canvas').evaluate(canvas => [[canvas.width, canvas.height],
        canvas.getContext('2d').getImageData(0, 0, canvas.width, canvas.height).data.some((value, i) => i % 4 === 3 && value > 0)]);
    const natural = await page.locator('#picker img.page').first().evaluate(img => [img.naturalHeight, img.naturalWidth]);
    assert.deepEqual(size, natural, 'a quarter turn of the whole picture');
    assert.ok(painted, 'the page is not blank');
    assert.equal(await page.locator('#picker div[rotate]').first().getAttribute('rotate'), '90');
    assert.equal(await page.locator('#picker .document-image-status').filter({hasText: /./}).count(), 0, 'nothing says that a page is still loading');
}, {holdPictures: true}));

test('shouldAskBeforeClosing_whenArrangedPagesAreNotSaved', async () => withSplitter(async page => {
    const questions = [];
    let answer = false;
    page.on('dialog', dialog => {
        questions.push(dialog.type() + ': ' + dialog.message());
        return answer ? dialog.accept() : dialog.dismiss();
    });
    await pressOn(page, 'Select page 2', 'Space');
    await pressOn(page, LABELS['global.btnAdd'], 'Enter');
    const close = LABELS['global.btnClose'];
    await pressOn(page, close, 'Enter');
    assert.deepEqual(questions, ['confirm: The pages you arranged have not been saved. Close this window anyway?']);
    assert.equal(await page.evaluate(() => window.FAKE_CLOSED), 0);
    assert.deepEqual(await pagesIn(page, 'builder'), ['2']);

    answer = true;
    await page.close({runBeforeUnload: true});
    for (let i = 0; questions.length < 2 && i < 100; i++) await new Promise(resolve => { setTimeout(resolve, 20); });
    assert.match(questions[1], /^beforeunload:/, 'closing the window another way asks as well');
}));

test('shouldAskOnlyOnce_whenTheUserConfirmsTheClosing', async () => withSplitter(async page => {
    const questions = [];
    page.on('dialog', dialog => { questions.push(dialog.type()); return dialog.accept(); });
    await pressOn(page, 'Select page 2', 'Space');
    await pressOn(page, LABELS['global.btnAdd'], 'Enter');
    const closed = page.waitForEvent('close');
    await pressOn(page, LABELS['global.btnClose'], 'Enter').catch(error => { if (!page.isClosed()) throw error; });
    await closed;
    assert.deepEqual(questions, ['confirm']);
}, {realClose: true}));
