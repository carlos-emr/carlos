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
    assert.match(header, /<carlos:script src="\/js\/carlosrx\/topLinks2\.js" defer="defer"\/>/);
    assert.match(header, /data-settings="\$\{carlos:forJsonAttribute\(page\.statusSettings\)\}"/);
    const assembler = read(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/web/RxTopLinks2ViewModelAssembler.java'));
    assert.match(assembler, /request\.getContextPath\(\) \+ workspacePrefix \+ "\/drugrefVersion"/);
    const script = read(path.join(web, 'js/carlosrx/topLinks2.js'));
    const nodes = {drugrefHeaderAlert: {}, drugrefHeaderMetadata: {}, dbDateTime: {}, drugDatabaseVersion: {}, drugDatabase: {}};
    let request;
    let startFn;
    const window = {
        carlosPage: {
            start(_name, fn) { startFn = fn; },
            on() {},
        },
    };
    const state = {
        window,
        document: {getElementById: id => nodes[id]},
        fetch: async (url, options) => {
            request = {url, options};
            return {ok: true, json: async () => ({lastUpdate: '2026-01-05', version: 'test', drugDatabase: 'DPD'})};
        }
    };
    require('node:vm').runInNewContext(script, state);
    startFn({
        dataset: {settings: JSON.stringify({statusUrl: '/carlos/carlosrx/drugrefVersion', msgUpdating: 'updating', msgUnavailable: 'unavailable', msgUnavailableContact: 'contact'})},
        querySelectorAll: () => [],
    });
    await new Promise(resolve => setImmediate(resolve));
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
    // The unavailable-chart notice is the only shared Rx view rendered by /carlosrx/* routes (#7850);
    // static route extraction also lists the classic counterpart from shared helper ternaries.
    const unexpectedShared = [];
    for (const route of routes) {
        const pageSet = new Set(route.pages);
        for (const page of route.pages) {
            assert.ok(fs.existsSync(path.join(web, page)), page);
            if (!page.includes('/jsp/rx/') || page === unavailablePage) {
                continue;
            }
            const counterpart = page === '/WEB-INF/jsp/rx/SearchDrug3.jsp'
                ? '/WEB-INF/jsp/carlosrx/SearchDrug.jsp'
                : page.replace('/WEB-INF/jsp/rx/', '/WEB-INF/jsp/carlosrx/');
            if (!pageSet.has(counterpart)) {
                unexpectedShared.push(`${route.address}: ${page}`);
            }
        }
    }
    assert.deepEqual(unexpectedShared, []);
    // Confirm the shared controller handlers explicitly pass carlosRx = true.
    for (const [file, pattern] of [
        ['prescript/web/PrintedPrescriptionController.java', /showPreviewInCarlosRx[\s\S]{0,300}true\)/],
        ['prescript/pageUtil/RxAllergyController.java', /showReactionFormInCarlosRx[\s\S]{0,350}true\)/],
        ['prescript/pageUtil/RxAllergyController.java', /showAllergiesInCarlosRx[\s\S]{0,350}true\)/],
        ['prescript/pageUtil/RxAllergyController.java', /searchAllergensInCarlosRx[\s\S]{0,300}true\)/],
        ['prescript/pageUtil/RxSearchDrugController.java', /showResultsInCarlosRx[\s\S]{0,300}true\)/],
        ['prescript/pageUtil/RxStashController.java', /addChosenDrugInCarlosRx[\s\S]{0,300}true\)/],
        ['prescript/pageUtil/RxStashController.java', /deleteCardInCarlosRx[\s\S]{0,300}true\)/],
        ['prescript/web/PatientSelectionController.java', /openInCarlosRx[\s\S]{0,300}true\)/],
        ['prescript/web/PatientSelectionController.java', /showInCarlosRx[\s\S]{0,300}true\)/],
        ['prescript/pageUtil/RxSavePrescriptionController.java', /saveCardsInCarlosRx[\s\S]{0,300}true\)/],
    ]) {
        const javaSource = read(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos', file));
        assert.match(javaSource, pattern, file);
    }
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
            source = source.replace(/\/(?:css|js)\/rx\/[\w.-]+\.(?:css|js)/g, '');
            assert.doesNotMatch(source, /\brx\/|\\\/rx\\\/|\/form\/createcustomedpdf|\/share\/javascript\/rx[.-](?!(?:save-checks|interaction-warnings|input-validation|sig-card|card-runtime|profile-loader|hide-cpp|allergy-dialog-messages|allergy-submit)\.js")/, file);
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
    const assembler = read(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/web/RxAllergyPageViewModelAssembler.java'));
    const records = read(path.join(views, 'allergyRecords.jspf'));
    assert.match(assembler, /securityInfoManager\.hasPrivilege\(user,\s*"_allergy",\s*"w",\s*demographicNo\)/);
    assert.match(records, /test="\$\{page\.canAddAllergy\}"[\s\S]*id="searchAllergy2"[\s\S]*<\/form>[\s\S]*id="addAllergyDialogue"/);
    assert.match(records, /test="\$\{page\.canChangeAllergyStatus\}"[\s\S]*class="deleteAllergyLink"/);
});
