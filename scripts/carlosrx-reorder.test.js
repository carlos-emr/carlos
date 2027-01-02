/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const read = file => fs.readFileSync(path.join(__dirname, '../src/main/webapp', file), 'utf8');
const readJava = file => fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos', file), 'utf8');
const page = read('WEB-INF/jsp/carlosrx/SearchDrug.jsp');
const pageJs = read('js/carlosrx/searchDrug.js');
const rxPageJs = read('js/rx/searchDrug.js');
const list = read('WEB-INF/jsp/carlosrx/ListDrugs.jsp');
const listJs = read('js/carlosrx/listDrugs.js');
const listAssembler = readJava('prescript/web/MedicationListViewModelAssembler.java');

test('moving a medication only refreshes the saved profile and leaves staged prescriptions intact', () => {
    for (const [source, route] of [[pageJs, '/carlosrx'], [rxPageJs, '/rx']]) {
        const requests = [];
        let refreshes = 0;
        let refusals = 0;
        const context = {
            ctx: '',
            CarlosAjax: {request: (url, options) => requests.push({url, ...options})},
            resetStash() { assert.fail('reordering must not discard drafts'); },
            refreshDrugProfile() { refreshes++; },
            reportRefusedRequest() { refusals++; }
        };
        context.window = context;
        const start = source.indexOf('function moveDrug(');
        const end = source.indexOf('function showPreviousPrints(', start);
        assert.ok(start >= 0 && end > start, `moveDrug not found for ${route}`);
        vm.runInNewContext(source.slice(start, end), context);
        for (const direction of ['up', 'down']) {
            if (route === '/rx') {
                const move = direction === 'up' ? context.moveDrugUp : context.moveDrugDown;
                move(12, 42, 13);
            } else {
                context.moveDrug(direction, 12, 42, 13);
            }
            const request = requests.shift();
            assert.ok(request.url.endsWith(route + '/reorderDrug'));
            assert.equal(request.method, 'post');
            assert.deepEqual({...request.parameters}, {direction, drugId: 12, swapDrugId: 42, demographicNo: 13});
            request.onSuccess({responseText: 'ok\n'});
            assert.equal(requests.length, 0);
        }
        context.moveDrug('up', 12, 42, 13);
        requests.shift().onFailure({status: 409});
        context.moveDrug('down', 12, 42, 13);
        requests.shift().onSuccess({responseText: '<html>Expired session</html>'});
        assert.equal(refreshes, 2);
        assert.equal(refusals, 2);
    }
});

test('manual reordering uses neighboring rows in the filtered position order', () => {
    assert.doesNotMatch(listAssembler, /START_DATE_COMPARATOR/);
    assert.match(listAssembler, /SecurityInfoManager\.UPDATE, demoNo\)/);
    assert.match(listAssembler, /index \+ 1 < prescriptDrugs\.size\(\) \? prescriptDrugs\.get\(index \+ 1\) : null/);
    assert.match(listAssembler, /index > 0 \? prescriptDrugs\.get\(index - 1\) : null/);
    assert.match(listAssembler, /RxPatientData\.canSwapPositions\(patientDemoNo, prescriptDrug, next\)/);
    assert.match(listAssembler, /RxPatientData\.canSwapPositions\(patientDemoNo, prescriptDrug, previous\)/);
    for (const profile of [list, read('WEB-INF/jsp/rx/ListDrugs.jsp')]) {
        assert.doesNotMatch(profile, /START_DATE_COMPARATOR/);
    }
    assert.match(list, /data-on-click="carlosrx\.moveDrug"\s+data-direction="down"\s+data-drug-id="\$\{carlos:forHtmlAttribute\(row\.drugId\)\}"\s+data-neighbor-id="\$\{carlos:forHtmlAttribute\(row\.moveDownNeighborId\)\}"/);
    assert.match(list, /data-on-click="carlosrx\.moveDrug"\s+data-direction="up"\s+data-drug-id="\$\{carlos:forHtmlAttribute\(row\.drugId\)\}"\s+data-neighbor-id="\$\{carlos:forHtmlAttribute\(row\.moveUpNeighborId\)\}"/);
    assert.match(read('css/rx/listDrugs.css'), /:has\(\.sortarrow\[sortdir\]\) \.rx-reorder img,/);
    assert.match(read('css/rx/listDrugs.css'), /:has\(\.sortarrow\[sortdir\]\) \.rx-reorder button\s*\{\s*display:\s*none/);
    assert.match(read('carlosrx/workspace.css'), /:has\(\.sortarrow\[sortdir\]\) \.rx-reorder button \{ display: none/);
});

test('the combined profile renders external prescriptions only once so each Hide CPP control has one target', () => {
    for (const script of ['carlosrx/js', 'share/javascript']) {
        const loader = require('../src/main/webapp/' + script + '/rx-profile-loader.js');
        const sections = [];
        loader.create({
            url: '/clinic/ViewListDrugs', demographicNo: '13', loading() {},
            updater(container, url, options) {
                const params = new URL(url, 'https://example.test').searchParams;
                sections.push(['status', 'longTermOnly', 'drugLocation'].map(key => params.get(key)));
                options.onComplete({status: 200, updateSucceeded: true});
            }
        }).select('combined');
        assert.deepEqual(sections, [
            [null, 'true', 'internal'], ['active', 'acute', 'internal'],
            ['inactive', 'acute', 'internal'], [null, null, 'external']
        ]);
    }
});

test('both editors use the shared medication rules for Active, Inactive and the displayed regimen', () => {
    assert.match(listAssembler, /UniqueMedicationList\.isActive\(/);
    assert.match(listAssembler, /UniqueMedicationList\.displayText\(prescriptDrug\)/);
    assert.doesNotMatch(listAssembler, /\.isCurrent\(\)/);
    assert.match(listAssembler, /RxPatientData\.getMedicationProfile\(\s*user, patient\.getDemographicNo\(\), showAll, request\.getParameter\("status"\),\s*request\.getParameter\("longTermOnly"\), request\.getParameter\("drugLocation"\)\)/);
    assert.doesNotMatch(listAssembler, /getCurrentPrescriptions\(/);
});

test('profile sort keeps unknown expiry last and sorts prescriptions as text', () => {
    assert.match(list, /data-sort="number"><fmt:message key="carlosrx\.daysToExpiry"/);
    const state = {};
    const start = pageJs.indexOf('function tsGetInnerText(');
    const end = pageJs.indexOf('function getParent(', start);
    assert.ok(start >= 0 && end > start, 'profileComparator not found in js/carlosrx/searchDrug.js');
    vm.runInNewContext(pageJs.slice(start, end), state);
    const sorted = (values, numeric, descending) => values.map(value => ({cells: [value]}))
        .sort(state.profileComparator(0, numeric, descending)).map(row => row.cells[0]);
    const days = ['—', '10', '0', '2'];
    assert.deepEqual(sorted(days, true, false), ['0', '2', '10', '—']);
    assert.deepEqual(sorted(days, true, true), ['10', '2', '0', '—']);
    assert.deepEqual(sorted(['URSODIOL 10', 'furosemide 20'], false, false), ['furosemide 20', 'URSODIOL 10']);
});

test('the profile uses the shared active state for colours and still explains imported status', () => {
    assert.match(listAssembler, /if \(active\) \{[\s\S]*?sb\.append\("currentDrug "/);
    const status = read('WEB-INF/jspf/rx-medication-status.jspf');
    assert.match(status, /rxMedicationStatus eq 'SUSPENDED'[\s\S]*?WriteScript\.msgRxStatus\.Suspended/);
    assert.match(status, /rxMedicationStatus eq 'NEW'[\s\S]*?WriteScript\.msgRxStatus\.New/);
    assert.match(status, /rxMedicationStatus eq 'CURRENT'[\s\S]*?SearchDrug\.msgShowCurrent/);
    const uniqueList = readJava('prescript/data/UniqueMedicationList.java');
    assert.match(uniqueList, /public static String statusKey\(Drug drug, boolean partial, boolean noteRow\)/);
    assert.match(uniqueList, /case "SUSPENDED", "NEW", "HISTORICAL", "CURRENT" -> importedStatus;/);
    assert.match(uniqueList, /uncertainStatus\(drug, partial\)[\s\S]*?"UNCERTAIN"[\s\S]*?!noteRow && !isActive\(drug\)[\s\S]*?"INACTIVE"/);
    assert.match(listAssembler, /String importedStatus = prescriptDrug\.getCdsCurrentness\(\)/);
    assert.match(listAssembler, /String statusKey = UniqueMedicationList\.statusKey\(prescriptDrug, partial, noteRow\);/);
    assert.match(listAssembler, /reRxDisabled = \(importedStatus != null && !"CURRENT"\.equals\(importedStatus\)\)/);
    assert.match(listAssembler, /if \(RxPatientData\.hasOutsideProvider\(drug\)\) \{\s*sb\.append\("external /);
    assert.match(listAssembler, /else if \(drug\.isArchived\(\)\)[\s\S]*?else if \(showExpiry && drug\.isExpired\(\)\)/);
    assert.match(listAssembler, /&& !UniqueMedicationList\.uncertainDuration\(prescriptDrug\)/);
    for (const profile of [list, read('WEB-INF/jsp/rx/ListDrugs.jsp')]) {
        assert.ok(profile.includes('<%@ include file="/WEB-INF/jspf/rx-medication-status.jspf" %>'));
        assert.match(profile, /<c:set var="rxMedicationStatus" value="\$\{row\.statusKey\}" scope="page"\/>/);
        assert.match(profile, /id="reRxCheckBox_[\s\S]*?\$\{row\.reRxDisabled \? 'disabled="disabled"' : ''\}/);
    }
    assert.match(status, /rxMedicationStatus eq 'UNCERTAIN'[\s\S]*?WriteScript\.msgUnknown[\s\S]*?rxMedicationStatus eq 'INACTIVE'[\s\S]*?SearchDrug\.msgInactive/);
    const print = read('WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp');
    const printAssembler = readJava('prescript/web/DrugProfilePrintViewModelAssembler.java');
    assert.match(printAssembler, /UniqueMedicationList\.uncertainStatus\(drug, partial\)/);
    assert.match(print, /drug\.statusKind eq 'UNKNOWN'[\s\S]*?WriteScript\.msgUnknown/);
});

test('external grouping accepts either prescriber field without displaying an OHIP number', () => {
    for (const profile of [list, read('WEB-INF/jsp/rx/ListDrugs.jsp')]) {
        assert.match(profile, /<c:when test="\$\{row\.outsideProvider\}">[\s\S]*?chartspace\.chartSpace\.medExternal/);
        assert.doesNotMatch(profile, /getOutsideProviderOhip\(/);
    }
    assert.doesNotMatch(listAssembler, /getOutsideProviderOhip\(/);
});

test('merged profile rows direct edits to the owning chart and cannot be renewed or swapped locally', () => {
    assert.match(listAssembler, /localRow = Integer\.valueOf\(patientDemoNo\)\.equals\(prescriptDrug\.getDemographicId\(\)\)/);
    assert.match(listAssembler, /canWriteRow = localRow && hasRxWriteAccess;/);
    assert.match(listAssembler, /canUpdateRow = localRow && hasRxUpdateAccess;/);
    assert.match(listAssembler, /localRow && !noteRow,/);
    assert.match(list, /not row\.localRow and not empty row\.ownerDemographicNo[\s\S]*?\/carlosrx\/prescribe\?demographicNo=.*ownerDemographicNo.*carlosrx\.reviewOwner/);
    assert.equal(list.match(/<c:when test="\$\{row\.linkedToStaticScript\}">/g).length, 3);
    const cells = list.split('</td>');
    for (const control of ['reRxCheckBox_', 'carlosrx.popupReason']) {
        const cell = cells.find(text => text.includes(control));
        assert.match(cell, /row\.canWriteRow/, control);
        assert.ok(cell.indexOf('row.canWriteRow') < cell.indexOf(control), control);
    }
    assert.match(list, /not row\.canWriteRow \? 'disabled="disabled"' : ''/);
    assert.equal(listAssembler.match(/canUpdateRow && (?:next|previous) != null[\s\S]*?canSwapPositions/g).length, 2);
});

test('deleting and discontinuing require update access to an unarchived local row in both editors', () => {
    assert.match(listAssembler, /canRetireRow = canWriteRow && canUpdateRow && !prescriptDrug\.isArchived\(\);/);
    for (const profile of [list, read('WEB-INF/jsp/rx/ListDrugs.jsp')]) {
        for (const control of ['data-on-click="(?:carlos)?rx\\.deleteDrug"', 'data-on-click="(?:carlos)?rx\\.discontinueDrug"']) {
            const pattern = new RegExp(control);
            const cell = profile.split('</td>').find(text => pattern.test(text));
            assert.match(cell.slice(0, cell.search(pattern)), /row\.canRetireRow/);
        }
    }
});

test('update-only providers can reorder and hide medications without the prescribing form', () => {
    assert.match(listAssembler, /boolean hasRxUpdateAccess = [^;]+SecurityInfoManager\.UPDATE, demoNo\)/);
    assert.match(list, /<c:if test="\$\{page\.canUpdateRx\}">\s*<th [^>]+><span class="visually-hidden"><fmt:message key="carlosrx\.moveUp"/);
    assert.match(list, /id="hidecpp_[\s\S]*?not row\.canUpdateRow \? 'disabled="disabled"' : ''[\s\S]*?<\/td>\s*<c:if test="\$\{page\.canUpdateRx\}">\s*<td class="rx-extra rx-reorder">/);
    assert.match(list, /<c:if test="\$\{page\.canWriteRx\}">\s*<th [^>]+><fmt:message key="SearchDrug\.msgReprescribe"/);
    const searchAssembler = readJava('prescript/pageUtil/RxSearchDrugViewModelAssembler.java');
    assert.match(searchAssembler, /boolean hasRxUpdateAccess = [^;]+SecurityInfoManager\.UPDATE,\s*String\.valueOf\(demoNo\)\)/);
    const updateOnly = page.slice(page.indexOf('id="previewForm"'), page.indexOf('key="carlosrx.readOnly"'));
    assert.match(updateOnly, /<c:when test="\$\{searchDrugView\.hasRxUpdateAccess\}">[\s\S]*?<csrf:tokenname\/>[\s\S]*?<csrf:tokenvalue\/>[\s\S]*?key="carlosrx\.updateOnly"/);
});

test('a failed profile insertion clears partial results even on HTTP success and allows retry', () => {
    const loader = require('../src/main/webapp/carlosrx/js/rx-profile-loader.js');
    const requests = [];
    const events = [];
    const profile = loader.create({
        loading: value => events.push(value),
        failed: () => events.push('failed'),
        updater(target, url, options) { requests.push(options); }
    });
    profile.select('combined');
    requests[0].onComplete({status: 200, updateSucceeded: true});
    requests[1].onComplete({status: 200, updateSucceeded: false});
    assert.deepEqual(events, [true, 'failed', false]);
    assert.equal(requests.length, 2);
    profile.select('current');
    requests[2].onComplete({status: 200, updateSucceeded: true});
    assert.deepEqual(events, [true, 'failed', false, true, false]);
});

test('Hide from CPP reloads the Long Term row version even without a concurrent view change', async () => {
    const cpp = require('../src/main/webapp/carlosrx/js/rx-hide-cpp.js');
    for (const view of ['same', 'replaced', 'archived']) {
        let version = 1, checkbox, longTerm, posted, starter;
        const handlers = {};
        const state = {
            carlosPage: {
                start(_name, fn) { starter = fn; },
                on(type, map) { handlers[type] = map; },
            },
            RxHideCpp: cpp,
            rxProfileLoader: {refresh: render},
            document: {
                getElementById: () => checkbox,
                querySelector: () => null,
            },
            fetch: async () => { version++; return {ok: true, text: async () => 'ok'}; },
            confirm: () => true,
            ds: {},
            ctx: '',
            changeProfile(url, options) { posted = new URLSearchParams(options.parameters); },
        };
        state.window = state;
        vm.runInNewContext(listJs, state);
        function render() {
            longTerm = view === 'archived' ? null : {checked: true, dataset: {version: String(version)}};
            checkbox = {checked: true, disabled: false, dataset: {drugId: '12'},
                closest: () => ({querySelector: () => longTerm})};
            starter({
                dataset: {settings: JSON.stringify({hideCppUrl: '/carlosrx/hideCpp', failureMessage: 'failed', stagedMessage: 'staged'})},
                querySelectorAll: () => [checkbox],
            });
        }
        render();
        handlers.change['carlosrx.toggleHideCpp'](checkbox);
        if (longTerm) assert.equal(longTerm.disabled, true);
        if (view === 'replaced') {
            render();
            assert.equal(checkbox.disabled, true);
            assert.equal(longTerm.disabled, true);
        }
        await new Promise(resolve => setImmediate(resolve));
        if (view === 'archived') {
            assert.equal(version, 2);
            assert.ok(!checkbox.disabled);
            continue;
        }
        assert.ok(!longTerm.disabled);
        const start = pageJs.indexOf('function changeLt(');
        const end = pageJs.indexOf('function checkboxRevertStatus(', start);
        assert.ok(start >= 0 && end > start);
        vm.runInNewContext(pageJs.slice(start, end), state);
        state.changeLt(longTerm, '12');
        assert.equal(posted.get('originalVersion'), '2');
    }
});

test('Hide from CPP restores the checkbox and explains a staged renewal conflict', async () => {
    const cpp = require('../src/main/webapp/carlosrx/js/rx-hide-cpp.js');
    const checkbox = {checked: true};
    const events = [];
    const saved = await cpp.save({
        checkbox, prescriptId: '12', failureMessage: 'failed', stagedMessage: 'save renewal first',
        fetch: async () => ({ok: false, status: 409, headers: new Map([['X-Carlos-Rx-Review', 'staged-renewal']])}),
        alert: message => events.push(message), reload: () => events.push('refresh')
    });
    assert.equal(saved, false);
    assert.deepEqual(checkbox, {checked: false, disabled: false});
    assert.equal(cpp.isPending('12'), false);
    assert.deepEqual(events, ['save renewal first', 'refresh']);
    assert.match(listAssembler, /carlosrx\.hideCppStaged/);
    assert.match(listJs, /stagedMessage:\s*settings\.stagedMessage/);
});

test('profile dates retain the known year or month without exposing an unknown storage anchor', () => {
    assert.match(listAssembler, /partialDateDao\.getFormat\(PartialDate\.DRUGS, prescriptIdInt, PartialDate\.DRUGS_STARTDATE\)/);
    assert.match(listAssembler, /partialDateDao\.getDatePartial\(prescriptDrug\.getRxDate\(\), precision\)/);
    // The Java tests exercise missing dates, precision markers, unknown starts and stored placeholders.
    assert.match(listAssembler, /boolean partial = UniqueMedicationList\.partialDate\(precision\)/);
    assert.match(listAssembler, /boolean startDateUnknown = UniqueMedicationList\.recordedStart\(prescriptDrug, partial\) == null/);
    for (const editor of ['rx', 'carlosrx']) {
        const page = read(`WEB-INF/jsp/${editor}/ListDrugs.jsp`);
        assert.match(page, /<c:when test="\$\{row\.startDateUnknown\}">[\s\S]*?WriteScript\.msgUnknown/);
    }
});

test('a redirect or truncated profile section cannot run scripts or reveal an incomplete list', () => {
    const loader = {window: {location: {href: 'https://example.test/carlosrx/prescribe'}}, URL};
    vm.runInNewContext(read('carlosrx/js/rx-profile-loader.js'), loader);
    const url = 'https://example.test/carlosrx/ViewListDrugs';
    const html = '<table></table><!-- carlosrx-profile-complete -->\n';
    assert.match(list, /<\/div>\s*<!-- carlosrx-profile-complete -->/);
    assert.match(listJs, /window\.sortables_init\(\);/);
    for (const [responseURL, responseText] of [[url + '/error.html', html], [url, '<script>login()</script>']]) {
        const requests = [], events = [];
        const profile = loader.RxProfileLoader.create({
            url: '/carlosrx/ViewListDrugs', loading: value => events.push(value), failed: () => events.push('failed'),
            updater(target, path, options) { requests.push(options); }
        });
        profile.select('combined');
        function finish(index, transport) {
            requests[index].onSuccess(transport);
            transport.updateSucceeded = transport.responseText != null;
            requests[index].onComplete(transport);
            return transport.responseText;
        }
        assert.equal(finish(0, {status: 200, responseURL: url + '?view=first', responseText: html}), html);
        assert.equal(finish(1, {status: 200, responseURL, responseText}), null);
        assert.deepEqual(events, [true, 'failed', false]);
        assert.equal(requests.length, 2);
    }
});

test('editing a favorite retains a text duration and a blank frequency', async () => {
    const favAssembler = readJava('prescript/pageUtil/RxEditFavoritesViewModelAssembler.java');
    const favJs = read('js/rx/editFavorites.js');
    assert.match(favAssembler, /savedFrequency == null \|\| savedFrequency\.isBlank\(\)[\s\S]*?OptionItem\(""/);
    const elements = {};
    const values = {FavoriteId: '13', FavoriteName: 'Renamed', CustomName: 'Drug', TakeMin: '1', TakeMax: '2',
        FrequencyCode: '', Duration: '7-10', DurationUnit: 'D', Quantity: '20', Repeat: '0', Special: ''};
    for (const [key, value] of Object.entries(values)) elements['fld' + key + '1'] = {value, defaultValue: value};
    elements.fldNosubs1 = elements.fldPrn1 = elements.customInstr1 = {checked: false};
    const success = {style: {}};
    let data, starter;
    const handlers = {};
    const state = {
        URLSearchParams,
        alert: assert.fail,
        console,
        carlosPage: {
            start(_name, fn) { starter = fn; },
            on(type, map) { handlers[type] = map; },
        },
        document: {
            forms: {DispForm: {elements}},
            getElementById: id => elements[id] || success,
            querySelector: () => null,
        },
        fetch: async (_url, options) => {
            data = new URLSearchParams(options.body);
            return {status: 204, text: async () => ''};
        },
    };
    state.window = state;
    vm.runInNewContext(favJs, state);
    starter({dataset: {settings: JSON.stringify({saveUrl: '/carlosrx/saveFavorite', validateDuration: false})}});
    await handlers.click['rx.editFavorites.save']({dataset: {row: '1'}});
    assert.equal(data.get('duration'), '7-10');
    assert.equal(data.get('frequencyCode'), '');
    assert.equal(success.style.display, 'block');
});
