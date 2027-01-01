/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { pageRoute, pageRoutes } = require('./lib/page-routes');
const web = path.join(__dirname, '../src/main/webapp');
const views = path.join(web, 'WEB-INF/jsp/carlosrx');
const read = file => fs.readFileSync(file, 'utf8');
const mappings = pageRoutes();
const routes = mappings.filter(route => route.address.startsWith('/carlosrx/'));
const unavailablePage = '/WEB-INF/jsp/rx/PatientUnavailable.jsp';
const context = require(path.join(web, 'carlosrx/js/rx-patient-context.js'));

test('a read-only profile can verify DrugRef without a prescribing form', async () => {
    const header = read(path.join(views, 'TopLinks2.jspf'));
    const source = header.slice(header.indexOf('function getDrugRefStatus()'), header.indexOf('document.addEventListener("DOMContentLoaded"'));
    const nodes = {drugrefHeaderAlert: {}, drugrefHeaderMetadata: {}, dbDateTime: {}, drugDatabaseVersion: {}, drugDatabase: {}};
    let request;
    const state = {
        document: {getElementById: id => nodes[id]},
        fetch: async (url, options) => {
            request = {url, options};
            return {ok: true, json: async () => ({lastUpdate: '2026-01-05', version: 'test', drugDatabase: 'DPD'})};
        }
    };
    require('node:vm').runInNewContext(source, state);
    await state.getDrugRefStatus();
    assert.ok(request.url.endsWith('/carlosrx/drugrefVersion'));
    assert.equal(request.options.method ?? 'GET', 'GET');
    assert.equal(request.options.cache, 'no-store');
    assert.equal(nodes.drugrefHeaderAlert.hidden, true);
    assert.equal(nodes.drugDatabase.textContent, 'DPD');
});

test('prescribing actions resolve to their own pages, with a separate PDF endpoint', () => {
    const webXml = read(path.join(web, 'WEB-INF/web.xml'));
    assert.match(webXml, /<filter-name>CarlosRxFilter<\/filter-name>\s*<url-pattern>\/carlosrx\/\*/);
    const mapped = new Set(routes.map(route => route.address));
    assert.ok(mapped.size >= 72, mapped.size + ' addresses');
    for (const route of ['prescribe', 'allergies', 'writeScriptSaveAllDrugs', 'rePrescribeSelected', 'favoriteGroups',
        'ViewListDrugs', 'viewScript', 'viewScriptWithStamp', 'reprintPrescription', 'saveDigitalSignature',
        'managePharmacy', 'createcustomedpdf']) {
        assert.ok(mapped.has('/carlosrx/' + route), route);
    }
    // The unavailable-chart notice is the only shared Rx page (#7850).
    for (const address of ['/carlosrx/prescribe', '/rx/choosePatient']) {
        assert.ok(pageRoute(address, mappings).pages.includes(unavailablePage), address);
    }
    const shared = [];
    for (const page of routes.flatMap(route => route.pages)) {
        assert.ok(fs.existsSync(path.join(web, page)), page);
        if (page.includes('/jsp/rx/')) shared.push(page);
    }
    assert.deepEqual(shared, [unavailablePage]);
});

test('both workspaces initialise the print page size without rendering the preview', () => {
    for (const workspace of ['rx', 'carlosrx']) {
        const route = pageRoute('/' + workspace + '/GetRxPageSizeInfo', mappings);
        assert.match(route.controller, /\.PrescriberSettingController$/, workspace);
        assert.deepEqual(route.methods, ['POST'], workspace);
        assert.deepEqual(route.flags, ['right:_rx:r'], workspace);
        // No page and no other address: the handler writes the answer itself, a 204.
        assert.deepEqual([route.answers, route.outcomes], [[], {}], workspace);
    }
});

test('both workspaces load the same clinical checks', () => {
    for (const page of ['rx/SearchDrug3.jsp', 'carlosrx/SearchDrug.jsp']) {
        const source = read(path.join(web, 'WEB-INF/jsp', page));
        for (const script of ['allergy-alerts', 'rx-interaction-warnings', 'rx-save-checks', 'rx-input-validation', 'rx-sig-card', 'rx-card-runtime']) {
            assert.ok(source.includes('/share/javascript/' + script + '.js"'), page + ' ' + script);
            assert.ok(!fs.existsSync(path.join(web, 'carlosrx/js', script + '.js')), script);
        }
    }
});

test('module forms, redirects and asynchronous updates stay in the same workspace', () => {
    for (const dir of [views, path.join(web, 'carlosrx/js'), path.join(web, 'carlosrx/print')]) {
        for (const file of fs.readdirSync(dir).filter(name => /\.(js|jsp|jspf)$/.test(name))) {
            let source = read(path.join(dir, file));
            if (dir === views && file === 'SearchDrug.jsp') {
                const forward = `pageContext.forward("${unavailablePage}");`;
                assert.ok(source.includes(forward), file);
                source = source.replace(forward, '');
            }
            assert.doesNotMatch(source, /\brx\/|\\\/rx\\\/|\/form\/createcustomedpdf|\/share\/javascript\/rx[.-](?!(?:save-checks|interaction-warnings|input-validation|sig-card|card-runtime|allergy-dialog-messages|allergy-submit)\.js")/, file);
        }
    }
});

test('both prescribing pages open OntarioMD under the application context with one encoded search term', () => {
    for (const directory of ['carlosrx/js', 'share/javascript']) {
        const source = read(path.join(web, directory, 'rx.js'));
        for (const ctx of ['', '/carlos']) {
            let opened;
            const state = {ctx, document: {getElementById() { return {value: 'A&B + C'}; }},
                popupDrugOfChoice(height, width, url) { opened = new URL(url, 'https://clinic.example' + ctx + '/'); }};
            require('node:vm').runInNewContext(source.slice(source.indexOf('function goOMD('),
                source.indexOf('function popupWindow(')) + '\ngoOMD();', state);
            assert.equal(opened.pathname, ctx + '/common/OntarioMDRedirect');
            assert.deepEqual([...opened.searchParams], [['keyword', 'eCPS'], ['params', 'A&B + C']]);
        }
    }
});

test('module popups and requests carry just their own patient and originating chart', () => {
    const rx = context.create('42', 'chart-A');
    assert.equal(rx.withPatient('/clinic/carlosrx/writeScriptShowStash'),
        '/clinic/carlosrx/writeScriptShowStash?demographicNo=42&chartContext=chart-A');
    assert.equal(rx.withPatient('/clinic/carlosrx/allergies?demographicNo=42'),
        '/clinic/carlosrx/allergies?demographicNo=42&chartContext=chart-A');
    for (const target of ['/clinic/rx/writeScriptShowStash', '/clinic/carlosrx/prescribe?demographicNo=99',
        '/clinic/rx/showAllergy', 'https://other.example/carlosrx/prescribe']) {
        assert.equal(rx.withPatient(target), target);
    }
});

test('the allergy editor posts a separate reaction form and checks the current patient’s write permission', () => {
    const editor = read(path.join(views, 'ShowAllergies2.jsp'));
    const records = read(path.join(views, 'allergyRecords.jspf'));
    assert.match(editor, /hasPrivilege\(allergyLoggedInInfo, "_allergy", "w", patient.getDemographicNo\(\)\)/);
    assert.match(records, /if \(canAddAllergy\)[\s\S]*id="searchAllergy2"[\s\S]*<\/form>[\s\S]*id="addAllergyDialogue"/);
    assert.match(records, /if \(canChangeAllergyStatus\)[\s\S]*class="deleteAllergyLink"/);
});
