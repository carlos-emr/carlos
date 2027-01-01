/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Exercise the shipped sidebar and its InboxHub hooks in Chromium. Deliberately allow the
// transport to deliver a successful response after abort, including after a second search.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {launchBrowser} = require('./lib/playwright-harness');
const web = path.resolve(__dirname, '../src/main/webapp');
const jsp = name => fs.readFileSync(path.join(web, 'WEB-INF/jsp/web/inboxhub', name + '.jsp'), 'utf8');
const form = fs.readFileSync(path.join(web, 'js/inboxhub/inboxhubForm.js'), 'utf8');
const bootstrapJs = fs.readFileSync(path.join(web, 'js/inboxhub/inboxhubBootstrap.js'), 'utf8');

function handler(name, source = form) {
    const jsStart = source.indexOf('    function ' + name + '(');
    const start = jsStart >= 0 ? jsStart : source.indexOf('function ' + name + '(');
    const end = jsStart >= 0 ? source.indexOf('\n    }', start) : source.indexOf('\n}', start);
    assert(start >= 0 && end > start, name);
    return source.slice(start, end + (jsStart >= 0 ? 6 : 2));
}

function result(number, patient, unmatched = 2) {
    return `<div class="category-list" id="inboxPatientCategories" data-patient-page="${number}">
        <a href="#" data-patient="0" data-type="all">Unmatched <span id="patientNumDocs0">${unmatched}</span></a>
        <button data-step="-1">Previous</button><button data-step="1">Next</button>
        <a id="patient${patient}hl7s" href="#" data-patient="${patient}" data-type="lab">Lab &amp; report</a>
    </div>`;
}

async function checkPatients() {
    const browser = await launchBrowser({chromePath: process.env.CHROME_PATH || process.env.CHROMIUM_PATH});
    try {
        const page = await browser.newPage();
        const errors = [];
        page.on('pageerror', error => errors.push(error.message));
        assert.doesNotMatch(form, /categoryData\.patientList/);
        assert.match(jsp('InboxhubPatients'), /items="\$\{requestScope\.patientRows\}"/);
        await page.setContent(`
            <button id="inbox-sidebar-toggle" onclick="toggleInboxSidebar()">Search</button>
            <div id="inbox-sidebar" style="display:none">
              <form id="inboxSearchForm" data-revoke-state='{"filter":"&demographicFilter=42&typeFilter=lab"}'>
                <input id="btnViewMode" name="viewMode" value="false">
                <input name="status" value="N">
                <button type="button" id="search" onclick="fetchInboxhubData()">Search</button>
              </form>
              <div id="inboxhubPatientSidebar">
                <button id="clearInboxhubPatient" hidden>Clear</button>
                <div id="patientPageError" hidden><button id="retryPatientPage">Retry</button></div>
                <span id="patientPageSpinner" hidden>Loading</span>
                <div id="inboxPatientCategories"><span id="patientNumDocs0">2</span></div>
              </div>
            </div>
            <button id="ack" onclick="dropAcknowledgedInboxhubItem('11', 'DOC', 1)">Acknowledge</button>
            <button id="zero" onclick="dropAcknowledgedInboxhubItem('12', 'DOC', 0)">No change</button>
            <button id="positive" onclick="dropAcknowledgedInboxhubItem('12', 'DOC', 1)">Committed</button>`);
        for (const asset of ['library/jquery/jquery-3.7.1.min.js', 'library/dompurify/purify.min.js',
            'library/bootstrap/5.3.8/js/bootstrap.bundle.min.js', 'js/carlosPage.js', 'js/inboxhubPatients.js']) {
            await page.addScriptTag({path: path.join(web, asset)});
        }
        await page.addScriptTag({content: `
            const requests = [], inboxSearchLabel = 'Search', inboxContextPath = '/carlos';
            jQuery.ajax = options => {
                const xhr = jQuery.Deferred();
                xhr.abort = () => { xhr.aborted = true; };
                requests.push({options, xhr});
                return xhr;
            };
            var filter = '', inboxSearchFormData = '', hasMoreData = false, rapidReviewState = false;
            function syncAcknowledgedTodayField() {}
            function resetDataPageCount() {}
            function fetchInboxhubListData() {}
            function inboxhubItemElement() { return []; }
            const countedAcknowledgedItems = Object.create(null), handledInboxhubItems = Object.create(null);
            function removeInboxhubRow(id, type) { markInboxhubItemHandled(id, type); }
            function decrementInboxhubStatFor() {}
            ${handler('markInboxhubItemHandled')}
            ${handler('countAcknowledgedInboxhubItem')}
            ${handler('clearedRowsFrom')}
            ${handler('isInboxhubItemHandled')}
            ${handler('inboxhubItemKey')}
            ${handler('isInboxhubItemToken')}
            ${handler('toggleInboxSidebar', bootstrapJs)}
            ${handler('restoreInboxhubAfterHrmRevoke')}
            ${handler('highlightClickedLink')}
            ${handler('filterView')}
            ${handler('fetchInboxhubData')}
            ${handler('dropAcknowledgedInboxhubItem')}
            restoreInboxhubAfterHrmRevoke();
            fetchInboxhubData();
        `});
        const toggle = () => page.click('#inbox-sidebar-toggle');
        const count = () => page.evaluate(() => requests.length);
        const resolve = (index, html) => page.evaluate(([i, body]) => {
            requests[i].xhr.resolve(body);
        }, [index, html]);
        const body = async index => new URLSearchParams(await page.evaluate(i => requests[i].options.data, index));
        assert.equal(await count(), 0);
        assert.equal(await page.textContent('#patientNumDocs0'), '2');
        await toggle();
        assert.equal(await count(), 1);
        assert.equal((await body(0)).get('patientPage'), '1');
        assert.equal((await body(0)).has('demographicFilter'), false);
        await resolve(0, result(1, 42));
        assert.equal(await page.isVisible('#patient42hl7s.selected'), true);
        await page.click('[data-step="1"]');
        assert.equal((await body(1)).get('patientPage'), '2');
        await resolve(1, result(2, 97));
        assert.equal(await page.locator('#patient42hl7s').count(), 0);
        await page.click('#clearInboxhubPatient');
        assert.equal(await page.evaluate(() => filter), '');
        await page.click('#patient97hl7s');
        assert.equal(await page.evaluate(() => filter), '&demographicFilter=97&typeFilter=lab');
        assert.equal(await count(), 2);

        await page.click('#ack');
        await page.click('#ack');
        assert.equal(await count(), 3, 'duplicate notification must not re-fetch');
        assert.equal((await body(2)).get('patientPage'), '2');
        assert.equal(await page.isVisible('#patientNumDocs0'), false);
        await resolve(2, '<p>Session expired</p>');
        assert.equal(await page.isVisible('#patientPageError'), true);
        await page.click('#retryPatientPage');
        await resolve(3, result(2, 97, 1));
        assert.equal(await page.isVisible('#patient97hl7s.selected'), true);
        assert.equal(await page.textContent('#patientNumDocs0'), '1');

        await page.click('[data-step="-1"]');
        await page.fill('[name="status"]', 'A');
        await page.click('#search');
        assert.equal(await page.evaluate(() => requests[4].xhr.aborted), true);
        assert.equal((await body(5)).get('status'), 'A');
        assert.equal((await body(5)).get('patientPage'), '1');
        await resolve(4, result(1, 200));
        assert.equal(await page.locator('#patient200hl7s').count(), 0);
        assert.equal(await page.isVisible('#patientPageSpinner'), true);
        await toggle();
        assert.equal(await page.evaluate(() => requests[5].xhr.aborted), true);
        await page.click('#zero');
        assert.equal(await count(), 6);
        await toggle();
        await resolve(6, result(1, 201));
        await resolve(5, result(1, 200));
        assert.equal(await page.isVisible('#patient201hl7s'), true);
        assert.equal(await page.locator('#patient200hl7s').count(), 0);
        assert.equal(await page.isVisible('#patientPageSpinner'), false);
        await page.click('#positive');
        assert.equal(await count(), 8, 'zero cleared rows cannot suppress a later committed change');
        await resolve(7, result(1, 202));
        assert.equal(await page.isVisible('#patient202hl7s'), true);
        assert.deepEqual(errors, []);
    } finally {
        await browser.close();
    }
}

checkPatients().catch(error => {
    console.error(error);
    process.exitCode = 1;
});
