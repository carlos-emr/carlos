/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
'use strict';
// The production oscarMDS/Index.jsp (markup, styles and script) with its own script and style files, in Chromium.
// Only the server is a fixture: it pages FAKE documents and labs by offset, each kind on its own, as the inbox does.
//
// Run: node --test scripts/inbox-classic-list-browser-checks.js
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const http = require('node:http');
const {test, before, after} = require('node:test');
const {chromium} = require('playwright');

const ROOT = path.join(__dirname, '..');
const WEBAPP = path.join(ROOT, 'src/main/webapp');
const INDEX_JSP = path.join(WEBAPP, 'WEB-INF/jsp/oscarMDS/Index.jsp');
const LABELS = Object.fromEntries(fs.readFileSync(path.join(ROOT, 'src/main/resources/oscarResources_en.properties'), 'utf8')
    .split(/\r?\n/).map(line => /^([\w.-]+)\s*[=:]\s*(.*)$/.exec(line)).filter(Boolean)
    .map(([, key, value]) => [key, value.replace(/\\u([0-9a-fA-F]{4})/g, (_, hex) => String.fromCharCode(parseInt(hex, 16)))]));
const TYPES = {'.js': 'application/javascript', '.css': 'text/css', '.png': 'image/png', '.gif': 'image/gif'};
const PAGE_SIZE = 20;

let browser;
before(async () => { browser = await chromium.launch({headless: true,
    ...(process.env.PLAYWRIGHT_BROWSER_PATH ? {executablePath: process.env.PLAYWRIGHT_BROWSER_PATH} : {})}); });
after(async () => { if (browser) await browser.close(); });

function label(key) {
    assert.ok(Object.hasOwn(LABELS, key), 'No English text for ' + key);
    return LABELS[key];
}

/** Index.jsp for an inbox opened as a list or as previews, with the page's own expressions filled in. */
function indexHtml(listView) {
    const values = {
        'ctxPath': '', 'calLang': 'en', 'calScript': 'calendar-en.js',
        'pageContext.request.locale.language': 'en', 'pageContext.response.locale.language': 'en',
        'initialListView ? \'true\' : \'false\'': String(listView), 'initialListView ? "true" : "false"': String(listView),
        'vm != null ? vm.selectedCategory() : 1': '1', 'vm != null ? vm.categoryDigest() : 0': '7',
        "vm != null ? vm.activeCategoryKind() : 'all'": 'all', "vm != null ? vm.abnormalStatus() : 'all'": 'all',
        "vm != null ? vm.providerNo() : ''": '999998', "vm != null ? vm.searchProviderNo() : ''": '999998',
        "vm != null ? vm.ackStatus() : ''": 'N', "vm != null ? vm.activePatientId() : ''": '',
        "vm != null ? vm.startDate() : ''": '', "vm != null ? vm.endDate() : ''": '',
        "vm != null ? vm.patientFirstName() : ''": '', "vm != null ? vm.patientLastName() : ''": '',
        "vm != null ? vm.patientHealthNumber() : ''": '',
        'vm.providerNo()': '999998', 'vm.searchProviderNo()': '999998', 'vm.ackStatus()': 'N'
    };
    const html = fs.readFileSync(INDEX_JSP, 'utf8')
        .replace(/<%--[\s\S]*?--%>/g, '').replace(/<%@[\s\S]*?%>/g, '')
        .replace(/<fmt:message\s+key=(["'])([^"']+)\1\s*\/>/g, (_, quote, key) => label(key))
        .replace(/<c:if test="\$\{initialListView\}">([^<]*)<\/c:if>/g, listView ? '$1' : '')
        .replace(/<c:if test="\$\{!initialListView\}">([^<]*)<\/c:if>/g, listView ? '' : '$1')
        .replace(/<c:if test="\$\{(?:!isBcInbox|not isBcInbox)\}">([\s\S]*?)<\/c:if>/g, '$1')
        .replace(/<c:forEach[\s\S]*?<\/c:forEach>/g, '')
        .replace(/<oscar:oscarPropertiesCheck[\s\S]*?<\/oscar:oscarPropertiesCheck>/g, '')
        .replace(/<c:if [\s\S]*?<\/c:if>/g, '').replace(/<c:when [\s\S]*?<\/c:when>/g, '')
        .replace(/<carlos:encode\s+value="([^"]*)"\/>/g, '$1')
        .replace(/<carlos:scriptPolicy\/>/g, '')
        .replace(/<carlos:stylesheet href="([^"]+)"\/>/g, '<link rel="stylesheet" href="$1"/>')
        .replace(/<carlos:script src="([^"]+)"(?:\s+defer="defer")?\/>/g, (_, src) =>
            '<script src="' + src + '" defer></script>')
        .replace(/<c:set [^>]*\/>|<\/?c:(?:choose|otherwise)>|<fmt:setBundle [^>]*\/>/g, '')
        .replace(/\$\{([^{}]*)\}/g, (_, expression) => {
            const inner = (/^carlos:\w+\((.*)\)$/.exec(expression.trim()) || [null, expression.trim()])[1];
            if (/ : 0$|\) : 0$/.test(inner) && !Object.hasOwn(values, inner)) return '0';
            assert.ok(Object.hasOwn(values, inner), 'No fixture value for ${' + expression + '}');
            return values[inner];
        });
    assert.ok(!/<%|\$\{|<\/?(?:c|fmt|oscar|carlos):/.test(html), 'Unrendered JSP in the browser fixture');
    return html;
}

const keyOf = item => item.type + ':' + item.id;
const items = (type, from, count) => Array.from({length: count}, (_, i) => ({id: String(from + i), type}));

/** What oscarMDS/Page.jsp answers: the same ids and data attributes the page script reads. */
function contentHtml(rows, {page, listView, end}) {
    let html = `<div hidden data-carlos-inbox-page="${page + 1}"></div>`;
    if (listView) {
        html += page === 0
            ? '<div id="scrollNumber1"><input id="topFBtn" type="button" value="Forward" onclick="submitForward(\'999998\', \'N\')"/>'
                + '<input id="topFileBtn" type="button" value="File" onclick="submitFile(\'999998\', \'N\')"/></div>'
                + '<div id="listViewDocs"><table id="summaryView" class="tablesorter"><thead><tr><th>'
                + '<input type="checkbox" name="checkA" onclick="checkAllLabs(\'lab_form\')"/></th><th>Patient</th></tr></thead>'
                + '<tbody id="carlos-inbox-summary-body">'
            : '<table hidden><tbody id="carlos-inbox-summary-body">';
        for (const {id, type} of rows) {
            html += `<tr id="labdoc_${id}" data-lab-type="${type}" data-segment-id="${id}"><td>`
                + `<input type="checkbox" name="flaggedLabs" value="${id}:${type}"/></td><td>FAKE-Pat, FAKE-${type}${id}</td></tr>`;
        }
        html += '</tbody></table>' + (page === 0 ? '</div>' : '');
    } else {
        for (const {id, type} of rows) {
            // The document viewer brings its own labdoc_ element, which is what filing it hides.
            html += `<div id="${type === 'DOC' ? 'document_' : 'labdoc_'}${id}" data-lab-type="${type}" data-segment-id="${id}">`
                + `<div${type === 'DOC' ? ` id="labdoc_${id}"` : ''} style="height:120px">FAKE preview ${type} ${id} <input type="text" id="comment_${type}_${id}"/></div></div>`;
        }
    }
    if (end) {
        html += '<div class="text-center text-muted py-2" data-carlos-inbox-end="true">'
            + `${label(page === 0 ? 'oscarMDS.index.msgNoReports' : 'oscarMDS.index.msgNoMoreReports')}</div>`;
    }
    return html;
}

/**
 * Opens the inbox over a fixture server and hands the page and the server's state to a check.
 * state.answer(page) may take over a list request: return nothing to let the normal answer go out.
 */
async function withInbox({listView = true, docs = [], labs = [], height = 700, hidden = new Set(), answer = null}, body) {
    const state = {docs, labs, hidden, answer, pages: [], errors: [], alerts: [], filed: []};
    const sources = ['docs', 'labs'];
    const contentFor = (query) => {
        const page = Number(query.get('page')) - 1;
        const size = Number(query.get('pageSize'));
        const view = query.get('view');
        const raw = sources.filter(source => view === 'all' || (view === 'documents') === (source === 'docs'))
            .flatMap(source => state[source].slice(page * size, (page + 1) * size));
        // Rows this user may not see are taken out after paging; the server then does not call it the end.
        const rows = raw.filter(item => !state.hidden.has(keyOf(item)));
        return contentHtml(rows, {page, listView: query.get('isListView') === 'true', end: raw.length === 0});
    };
    // Before the server starts: a page that this fixture cannot draw fails the check at once instead of leaving it waiting.
    const index = indexHtml(listView);
    const server = http.createServer((req, res) => {
        const url = new URL(req.url, 'http://fixture');
        const send = (text, type = 'text/html; charset=UTF-8', status = 200) => {
            res.writeHead(status, {'Content-Type': type});
            res.end(text);
        };
        if (url.pathname === '/documentManager/InboxManageContent') {
            const page = Number(url.searchParams.get('page'));
            state.pages.push(page);
            const normal = () => send(contentFor(url.searchParams));
            const taken = state.answer && state.answer({page, query: url.searchParams, res, send, normal});
            if (!taken) normal();
            return;
        }
        if (url.pathname === '/documentManager/InboxManageIndex' || url.pathname === '/oscarMDS/Index') return send(index);
        if (url.pathname === '/csrfguard') return send('var masterTokenValue = "FAKE-TOKEN";', 'application/javascript');
        if (url.pathname === '/oscarMDS/FileLabs') {
            let data = '';
            req.on('data', chunk => { data += chunk; });
            req.on('end', () => {
                const {files} = JSON.parse(new URLSearchParams(data).get('flaggedLabs'));
                state.filed.push(...files);
                const gone = new Set(files.map(value => value.split(':').reverse().join(':')));
                for (const source of sources) state[source] = state[source].filter(item => !gone.has(keyOf(item)));
                send(JSON.stringify({success: true, files}), 'application/json');
            });
            return;
        }
        const file = path.join(WEBAPP, path.normalize(url.pathname));
        if (!file.startsWith(WEBAPP + path.sep) || file.includes('WEB-INF') || !fs.existsSync(file)) return send('', 'text/plain', 404);
        send(fs.readFileSync(file), TYPES[path.extname(file)] || 'application/octet-stream');
    });
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    const context = await browser.newContext({baseURL: `http://127.0.0.1:${server.address().port}`, viewport: {width: 1000, height}});
    const page = await context.newPage();
    page.setDefaultTimeout(8000);
    // A copy loop that never ends would hang the browser and this check with it. The largest inbox here needs a few hundred copies.
    await page.addInitScript(() => {
        const importNode = Document.prototype.importNode;
        let copies = 0;
        Document.prototype.importNode = function (...args) {
            if (++copies > 5000) throw new Error('FAKE guard: the page is copying nodes without end');
            return importNode.apply(this, args);
        };
    });
    // #dialog is opened for Forward only; closing it after File is a known harmless complaint of jQuery UI.
    page.on('pageerror', error => { if (!/methods on dialog prior to initialization/.test(error.message)) state.errors.push(error.message); });
    page.on('dialog', dialog => { state.alerts.push(dialog.message()); void dialog.dismiss(); });
    try {
        await page.goto('/oscarMDS/Index');
        await body(page, state);
        assert.deepEqual(state.errors, []);
        assert.deepEqual(state.alerts, []);
    } finally {
        await context.close();
        server.closeAllConnections();
        await new Promise(resolve => server.close(resolve));
    }
}

const shownItems = page => page.evaluate(() => Array.from(document.querySelectorAll('#docViews [data-segment-id]'))
    .filter(el => el.offsetHeight > 0).map(el => el.dataset.labType + ':' + el.dataset.segmentId));
const loadError = page => page.locator('#docViewsCell [role="alert"]');
const retry = page => loadError(page).getByRole('button', {name: 'Retry loading'});
const scrollToEnd = page => page.evaluate(() => { const list = document.getElementById('docViews'); list.scrollTop = list.scrollHeight; });
/** Waits long enough for a request the page should not make. */
const pause = page => page.waitForTimeout(300);
const settled = page => page.waitForFunction(() => !window.carlosInboxState.loading);

for (const listView of [true, false]) {
    const view = listView ? 'List' : 'Preview';

    test(`shouldShowEachItemOnce_whenThe${view}PageArrives`, async () => withInbox(
        {listView, docs: items('DOC', 100, 3), labs: items('HL7', 100, 2)}, async page => {
            await settled(page);
            assert.deepEqual(await shownItems(page), ['DOC:100', 'DOC:101', 'DOC:102', 'HL7:100', 'HL7:101']);
        }));
}

test('shouldOpenTheToolbarActions_forTheCurrentProvider', async () => withInbox({}, async page => {
    await page.evaluate(() => {
        window.openedUrls = [];
        window.open = url => window.openedUrls.push(url);
    });
    const actions = {
        'inboxmanager.document.incomingDocs': '/documentManager/ViewIncomingDocs',
        'inboxmanager.document.pendingDocs': '/documentManager/InboxManageDocumentsInQueues',
        'inboxmanager.document.uploadDoc': '/documentManager/ViewDocumentUploader',
        'admin.admin.hl7LabUpload': '/lab/CA/ALL/ViewInsideLabUpload',
        'global.createLab': '/oscarMDS/ViewCreateLab',
        'inboxhub.topbar.forwardingRules': '/oscarMDS/ForwardingRules?providerNo=999998'
    };
    for (const key of Object.keys(actions)) {
        await page.getByRole('button', {name: label(key), exact: true}).click();
    }
    assert.deepEqual(await page.evaluate(() => window.openedUrls), Object.values(actions));
}));

test('shouldLoadTheRemainingPagesOnce_whenLoadAllIsClicked', async () => withInbox(
    {docs: items('DOC', 100, 45), height: 400}, async (page, state) => {
        await settled(page);
        assert.deepEqual(state.pages, [1]);
        const loadAll = page.getByRole('button', {name: label('oscarMDS.index.btnLoadAll')});
        await loadAll.click();
        await endText(page).waitFor({state: 'attached'});
        assert.equal(await loadAll.isDisabled(), true);
        assert.deepEqual(state.pages, [1, 2, 3, 4]);
        assert.deepEqual(await shownItems(page), state.docs.map(keyOf));
        await page.locator('#carlos-cat-docs').click();
        await settled(page);
        assert.equal(await loadAll.isEnabled(), true);
        assert.deepEqual(state.pages, [1, 2, 3, 4, 1], 'a new category returns to scrolling');
    }));

test('shouldRestoreTheSearch_whenReturningFromAPatientToAll', async () => withInbox({}, async (page, state) => {
    await settled(page);
    const search = {fname: 'FAKE Pat', lname: "FAKE-O'Name", hnum: '123'};
    await page.evaluate(values => {
        Object.assign(window.carlosInboxState, values);
        document.getElementById('patient0all').dataset.inboxPatient = '42';
    }, search);
    const queries = [];
    state.answer = ({query}) => { queries.push(query); };
    await page.locator('#patient0all').click();
    await settled(page);
    await page.locator('#carlos-cat-all').click();
    await settled(page);
    assert.equal(queries[0].get('demographicNo'), '42');
    assert.equal(queries[1].has('demographicNo'), false);
    for (const [key, value] of Object.entries(search)) {
        assert.equal(queries[0].has(key), false);
        assert.equal(queries[1].get(key), value);
    }
}));

test('shouldRefreshTheSidebarOnce_afterAnItemIsRemoved', async () => withInbox(
    {docs: items('DOC', 100, 2)}, async (page, state) => {
        await settled(page);
        await page.evaluate(() => window.refreshCategoryList());
        assert.equal(await page.locator('#categoryList #carlos-cat-all').count(), 1);
        assert.equal(await page.locator('#categoryList .documentSummaryList').count(), 1);
    }));

test('shouldFileTheTickedRows_fromTheCopiedButtons', async () => withInbox(
    {docs: items('DOC', 100, 3), labs: items('HL7', 100, 1)}, async (page, state) => {
        await settled(page);
        await page.locator('input[name="flaggedLabs"][value="100:DOC"]').check();
        await page.locator('#topFileBtn').click();
        await page.waitForFunction(() => !document.querySelector('[data-lab-type="DOC"][data-segment-id="100"]'));
        assert.deepEqual(state.filed, ['100:DOC']);
        assert.ok((await shownItems(page)).includes('HL7:100'), 'the lab with the same number stays');
    }));

test('shouldEmptyTheList_whileAnotherSelectionLoads', async () => withInbox(
    {docs: items('DOC', 100, 2), labs: items('HL7', 200, 1)}, async (page, state) => {
        await settled(page);
        let release;
        state.answer = ({normal}) => { release = normal; return true; };
        await page.locator('#carlos-cat-hl7').click();
        await page.waitForFunction(() => window.carlosInboxState.loading);
        assert.deepEqual(await shownItems(page), []);
        assert.equal(await page.locator('#loader').isVisible(), true);
        await assert.doesNotReject(async () => { while (!release) await page.waitForTimeout(20); });
        state.answer = null;
        release();
        await settled(page);
        assert.deepEqual(await shownItems(page), ['HL7:200']);
        assert.equal(await page.locator('#loader').isVisible(), false);
        assert.equal(await loadError(page).isVisible(), false);
    }));

for (const [name, fail] of [
    ['TheServerFails', ({send}) => { send('FAKE failure', 'text/plain', 500); return true; }],
    ['TheConnectionDrops', ({res}) => { res.destroy(); return true; }],
    ['TheAnswerIsNotAnInboxPage', ({send}) => { send('<!DOCTYPE html><html><body><form action="/login">FAKE sign in</form></body></html>'); return true; }],
    ['TheAnswerIsEmpty', ({send}) => { send(''); return true; }]
]) {
    test(`shouldOfferARetry_when${name}ForAnotherSelection`, async () => withInbox(
        {docs: items('DOC', 100, 2), labs: items('HL7', 200, 1)}, async (page, state) => {
            await settled(page);
            state.answer = fail;
            await page.locator('#carlos-cat-hl7').click();
            await settled(page);
            assert.deepEqual(await shownItems(page), [], 'the rows of the other selection are gone');
            assert.equal(await page.locator('#docViews form').count(), 0);
            assert.equal(await loadError(page).isVisible(), true);
            assert.match(await loadError(page).innerText(), /could not be loaded/);
            const asked = state.pages.length;
            await page.evaluate(() => window.dispatchEvent(new Event('scroll')));
            await pause(page);
            assert.equal(state.pages.length, asked, 'scrolling must not load into a list that never arrived');
            state.answer = null;
            await retry(page).click();
            await page.waitForSelector('[data-segment-id="200"]');
            assert.equal(state.pages[asked], 1);
            assert.equal(await loadError(page).isVisible(), false);
            assert.deepEqual(await shownItems(page), ['HL7:200']);
        }));
}

test('shouldRetryTheSamePage_whenALaterPageFails', async () => withInbox(
    {docs: items('DOC', 100, 60), height: 400}, async (page, state) => {
        await settled(page);
        state.answer = ({send}) => { send('FAKE failure', 'text/plain', 503); return true; };
        await scrollToEnd(page);
        await loadError(page).waitFor({state: 'visible'});
        assert.equal((await shownItems(page)).length, 20, 'the rows already read stay');
        assert.equal(state.pages.at(-1), 2);
        const asked = state.pages.length;
        await page.evaluate(() => { document.getElementById('docViews').scrollTop = 0; });
        await scrollToEnd(page);
        await pause(page);
        assert.equal(state.pages.length, asked);
        state.answer = null;
        await retry(page).click();
        await page.waitForSelector('[data-segment-id="139"]', {state: 'attached'});
        assert.equal(state.pages[asked], 2);
        assert.deepEqual(await shownItems(page), items('DOC', 100, 40).map(keyOf));
        assert.equal(await loadError(page).isVisible(), false);
    }));

test('shouldReportNoFailure_whenANewerSelectionReplacesARequest', async () => withInbox(
    {docs: items('DOC', 100, 2), labs: items('HL7', 200, 1)}, async (page, state) => {
        await settled(page);
        state.answer = () => true;
        await page.locator('#carlos-cat-docs').click();
        await page.waitForFunction(() => window.carlosInboxState.loading);
        state.answer = null;
        await page.locator('#carlos-cat-hl7').click();
        await settled(page);
        assert.deepEqual(await shownItems(page), ['HL7:200']);
        assert.equal(await loadError(page).isVisible(), false);
    }));

const endText = page => page.locator('#docViews [data-carlos-inbox-end="true"]');

for (const listView of [true, false]) {
    const view = listView ? 'List' : 'Preview';

    test(`shouldLoadEveryItem_whenThe${view}IsShorterThanTheWindow`, async () => withInbox(
        {listView, docs: items('DOC', 100, 45), height: listView ? 3000 : 8000}, async (page, state) => {
            await endText(page).waitFor({state: 'visible'});
            assert.deepEqual(await shownItems(page), items('DOC', 100, 45).map(keyOf));
            assert.equal(await endText(page).count(), 1);
            assert.equal(await endText(page).innerText(), label('oscarMDS.index.msgNoMoreReports'));
            await pause(page);
            assert.deepEqual(state.pages, [1, 2, 3, 4], 'nothing is asked for beyond the end');
        }));

    test(`shouldLoadOn_whenTheFirst${view}PageHoldsNothingThisUserMaySee`, async () => withInbox(
        {listView, docs: items('DOC', 100, 25), hidden: new Set(items('DOC', 100, 20).map(keyOf))}, async page => {
            await endText(page).waitFor({state: 'visible'});
            assert.deepEqual(await shownItems(page), items('DOC', 120, 5).map(keyOf));
        }));

    test(`shouldAskForOnePage_whenThe${view}IsLongerThanTheWindow`, async () => withInbox(
        {listView, docs: items('DOC', 100, 60), height: 400}, async (page, state) => {
            await settled(page);
            await pause(page);
            assert.deepEqual(state.pages, [1]);
        }));
}

test('shouldLoadOn_whenTheWindowIsMadeLarger', async () => withInbox(
    {docs: items('DOC', 100, 45), height: 400}, async page => {
        await settled(page);
        await page.setViewportSize({width: 1000, height: 3000});
        await endText(page).waitFor({state: 'visible'});
        assert.equal((await shownItems(page)).length, 45);
    }));

test('shouldSayThereAreNoReports_whenTheInboxIsEmpty', async () => withInbox({}, async (page, state) => {
    await endText(page).waitFor({state: 'visible'});
    assert.equal(await endText(page).innerText(), label('oscarMDS.index.msgNoReports'));
    await pause(page);
    assert.deepEqual(state.pages, [1]);
}));

/** Scrolls until the end of the inbox is reached; every page must arrive on the way. */
async function readToTheEnd(page) {
    for (let i = 0; i < 40 && await endText(page).count() === 0; i++) {
        await scrollToEnd(page);
        await page.waitForTimeout(50);
        await settled(page);
    }
    assert.equal(await endText(page).count(), 1, 'the end of the inbox is reached');
}
const leave = (state, key) => { for (const source of ['docs', 'labs']) state[source] = state[source].filter(item => keyOf(item) !== key); };
const sorted = list => list.slice().sort();

test('shouldListEveryResult_afterFilingInBulk', async () => withInbox(
    {docs: items('DOC', 100, 60), labs: items('HL7', 100, 50), height: 400}, async (page, state) => {
        await settled(page);
        await page.evaluate(() => { document.getElementById('docViews').scrollTop = 150; });
        for (let i = 100; i < 115; i++) await page.locator(`input[value="${i}:DOC"]`).check();
        await page.locator('input[value="103:HL7"]').check();
        await page.locator('input[value="118:DOC"]').evaluate(box => { box.checked = false; });
        await page.locator('#topFileBtn').click();
        await page.waitForFunction(() => !document.querySelector('[data-lab-type="DOC"][data-segment-id="100"]'));
        await page.locator('input[value="118:DOC"]').check();
        await readToTheEnd(page);
        const left = [...items('DOC', 115, 45), ...items('HL7', 100, 50).filter(item => item.id !== '103')].map(keyOf);
        assert.deepEqual(sorted(await shownItems(page)), sorted(left), 'nothing is skipped and nothing is shown twice');
        assert.equal(await page.locator('input[value="118:DOC"]').isChecked(), true, 'a tick set meanwhile stays');
    }));

test('shouldListEveryResult_afterReportsAreRemovedByTheirWindows', async () => withInbox(
    {docs: items('DOC', 100, 60), height: 400}, async (page, state) => {
        await settled(page);
        await scrollToEnd(page);
        await page.waitForSelector('[data-segment-id="139"]', {state: 'attached'});
        for (const id of ['101', '105', '122']) {
            leave(state, 'DOC:' + id);
            await page.evaluate(number => window.removeReport(number, 'DOC'), id);
        }
        await readToTheEnd(page);
        assert.deepEqual(sorted(await shownItems(page)), sorted(state.docs.map(keyOf)));
    }));

test('shouldFillAShortListAgain_afterFilingInBulk', async () => withInbox(
    {docs: items('DOC', 100, 60), height: 500}, async page => {
        await settled(page);
        await page.locator('input[name="checkA"]').evaluate(box => box.click());
        await page.locator('#topFileBtn').click();
        await page.waitForSelector('[data-segment-id="120"]', {state: 'attached'});
        await settled(page);
        assert.deepEqual(await shownItems(page), items('DOC', 120, 20).map(keyOf));
    }));

test('shouldListEveryResult_afterADocumentIsFiledInItsPreview', async () => withInbox(
    {listView: false, docs: items('DOC', 100, 60), height: 600}, async (page, state) => {
        await settled(page);
        await page.locator('#comment_DOC_103').fill('FAKE comment not saved yet');
        await page.evaluate(() => {
            window.confirm = () => true;
            window.CarlosDocumentMetadata = {file: (id, done) => done()};
        });
        for (const id of ['100', '101', '102']) {
            leave(state, 'DOC:' + id);
            await page.evaluate(number => window.fileDoc(number), id);
        }
        await page.waitForFunction(() => document.getElementById('document_102').offsetHeight === 0);
        await readToTheEnd(page);
        assert.deepEqual(sorted(await shownItems(page)), sorted(items('DOC', 103, 57).map(keyOf)));
        assert.equal(await page.locator('#comment_DOC_103').inputValue(), 'FAKE comment not saved yet');
    }));

test('shouldRemoveOnlyTheSelectedProvidersPreview_afterUnlinkingADocument', async () => withInbox(
    {listView: false, docs: items('DOC', 100, 2), labs: items('HL7', 100, 1)}, async (page, state) => {
        await endText(page).waitFor({state: 'visible'});
        // The JSP include that supplies the mutation helper and the document viewer's provider links.
        await page.addScriptTag({url: '/js/documentMetadataSave.js'});
        await page.evaluate(() => {
            window.CarlosDocumentMetadataContext = '';
            // The signed-in provider is viewing another provider's New documents.
            window.carlosInboxState.providerNo = '999997';
            const form = document.createElement('form');
            form.id = 'forms_100';
            form.innerHTML = '<input type="hidden" name="documentId" value="100">'
                + '<input type="hidden" name="CSRF-TOKEN" value="FAKE-TOKEN">'
                + `<ul><li><a href="#" id="unlink-other" onclick="return removeLink('DOC', '100', '999997', this)">Remove other</a></li>`
                + `<li><a href="#" id="unlink-selected" onclick="return removeLink('DOC', '100', '999998', this)">Remove selected</a></li></ul>`;
            document.querySelector('#document_100 #labdoc_100').appendChild(form);
        });
        const requests = [];
        await page.route('**/documentManager/ManageDocumentRemoveProviderLink', route => {
            const data = new URLSearchParams(route.request().postData());
            const provider = data.get('providerNo');
            requests.push([route.request().method(), data.get('docType'), data.get('docId'), provider]);
            if (provider === '999998') leave(state, 'DOC:100');
            return route.fulfill({json: {success: true, accepted: true, document: 100,
                linkedProviders: provider === '999998' ? [] : [{providerNo: '999998', status: 'N'}]}});
        });
        const unlink = async selector => {
            await page.locator(selector).click();
            await page.locator(selector).waitFor({state: 'detached'});
            await page.waitForFunction(() => !window.jQuery('#docViews :animated').length);
            await settled(page);
        };
        assert.deepEqual(await shownItems(page), ['DOC:100', 'DOC:101', 'HL7:100']);
        await page.locator('#comment_DOC_101').fill('FAKE unsaved comment');
        await unlink('#unlink-other');
        assert.deepEqual(await shownItems(page), ['DOC:100', 'DOC:101', 'HL7:100']);
        const replay = [];
        state.answer = ({page, query}) => { replay.push([page, query.get('searchProviderNo'), query.get('status')]); };
        await unlink('#unlink-selected');
        assert.deepEqual(requests, [
            ['POST', 'DOC', '100', '999997'],
            ['POST', 'DOC', '100', '999998']
        ]);
        assert.deepEqual(replay[0], [1, '999998', 'N']);
        assert.deepEqual(await shownItems(page), ['DOC:101', 'HL7:100']);
        assert.equal(await page.locator('#comment_DOC_101').inputValue(), 'FAKE unsaved comment');
    }));

for (const [order, sequence] of [['InOrder', [0, 1]], ['InReverseOrder', [1, 0]]]) {
    test(`shouldKeepTheLatestSidebar_whenTwoRemovalRepliesArrive${order}`, async () => withInbox(
        {listView: false, docs: items('DOC', 100, 2), labs: items('HL7', 100, 1)}, async (page, state) => {
            await endText(page).waitFor({state: 'visible'});
            // Hold only the two sidebar replies. Page replays still come from the fixture server.
            await page.evaluate(() => {
                const fetchPage = window.fetch;
                const refresh = window.refreshCategoryList;
                window.replies = [];
                window.refreshes = [];
                window.fetch = (url, options) => {
                    if (!new URL(url, location.href).pathname.endsWith('/documentManager/InboxManageIndex')) {
                        return fetchPage(url, options);
                    }
                    return new Promise(resolve => window.replies.push(resolve));
                };
                window.refreshCategoryList = () => {
                    const pending = refresh();
                    window.refreshes.push(pending);
                    return pending;
                };
            });
            for (const id of ['100', '101']) {
                leave(state, 'DOC:' + id);
                await page.evaluate(number => window.removeReport(number, 'DOC'), id);
                await settled(page);
            }
            for (const index of sequence) {
                await page.evaluate(i => {
                    window.replies[i](new Response(
                        `<div id="categoryList"><span id="totalDocsNum">${1 - i}</span></div>`
                        + `<input id="carlos-inbox-category-digest" value="${8 + i}">`));
                    return window.refreshes[i];
                }, index);
            }
            assert.deepEqual(await shownItems(page), ['HL7:100']);
            assert.equal(await page.locator('#totalDocsNum').textContent(), '0');
            assert.equal(await page.locator('#carlos-inbox-category-digest').inputValue(), '9');
        }));
}

test('shouldLoadOn_afterEveryPreviewOnTheScreenIsFiled', async () => withInbox(
    {listView: false, docs: items('DOC', 100, 25), height: 600}, async (page, state) => {
        await settled(page);
        state.docs = items('DOC', 120, 5);
        await page.evaluate(() => {
            window.confirm = () => true;
            window.CarlosDocumentMetadata = {file: (id, done) => done()};
            const previews = Array.from(document.querySelectorAll('#docViews [data-segment-id]'));
            // Tall previews: the list is short only once they have finished folding away.
            previews.forEach(preview => { preview.firstElementChild.style.height = '900px'; });
            previews.forEach(preview => window.fileDoc(preview.dataset.segmentId));
        });
        // Without a scroll: an empty list cannot be scrolled. The new previews may then reach past the window.
        await page.waitForFunction(() => document.querySelector('#docViews [data-segment-id="120"]'));
        await readToTheEnd(page);
        assert.deepEqual(await shownItems(page), items('DOC', 120, 5).map(keyOf));
    }));

test('shouldListEveryResult_whenAnItemIsRemovedWhileAPageLoads', async () => withInbox(
    {docs: items('DOC', 100, 60), height: 400}, async (page, state) => {
        await settled(page);
        let late;
        state.answer = ({normal}) => { late = normal; return true; };
        await scrollToEnd(page);
        await page.waitForFunction(() => window.carlosInboxState.loading);
        for (let i = 0; !late && i < 250; i++) await page.waitForTimeout(20);
        state.answer = null;
        for (const id of ['100', '101']) {
            leave(state, 'DOC:' + id);
            await page.evaluate(number => window.removeReport(number, 'DOC'), id);
        }
        late();
        await readToTheEnd(page);
        assert.deepEqual(sorted(await shownItems(page)), sorted(items('DOC', 102, 58).map(keyOf)));
    }));

test('shouldListEveryResult_whenAnItemIsRemovedWhileTheListLoads', async () => withInbox(
    {docs: items('DOC', 100, 60), height: 400, answer: () => true}, async (page, state) => {
        await page.waitForFunction(() => window.carlosInboxState.loading);
        state.answer = null;
        leave(state, 'DOC:101');
        await page.evaluate(() => window.removeReport('101', 'DOC'));
        await readToTheEnd(page);
        assert.deepEqual(sorted(await shownItems(page)), sorted(state.docs.map(keyOf)));
    }));

test('shouldKeepTheRowsAndOfferARetry_whenTheListCannotBeReadAgain', async () => withInbox(
    {docs: items('DOC', 100, 60), height: 400}, async (page, state) => {
        await settled(page);
        leave(state, 'DOC:101');
        await page.evaluate(() => window.removeReport('101', 'DOC'));
        state.answer = ({send}) => { send('FAKE failure', 'text/plain', 500); return true; };
        await scrollToEnd(page);
        await loadError(page).waitFor({state: 'visible'});
        assert.equal((await shownItems(page)).length, 19);
        state.answer = null;
        await retry(page).click();
        await readToTheEnd(page);
        assert.deepEqual(sorted(await shownItems(page)), sorted(state.docs.map(keyOf)));
    }));
