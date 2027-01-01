/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const test = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const read = file => fs.readFileSync(path.join(__dirname, '../src/main/webapp', file), 'utf8');
const page = read('WEB-INF/jsp/carlosrx/SearchDrug.jsp');
const list = read('WEB-INF/jsp/carlosrx/ListDrugs.jsp');

test('moving a medication only refreshes the saved profile and leaves staged prescriptions intact', () => {
    for (const [source, route] of [[page, '/carlosrx'], [read('WEB-INF/jsp/rx/SearchDrug3.jsp'), '/rx']]) {
        const requests = [];
        let refreshes = 0;
        let refusals = 0;
        const context = {
            CarlosAjax: {request: (url, options) => requests.push({url, ...options})},
            resetStash() { assert.fail('reordering must not discard drafts'); },
            refreshDrugProfile() { refreshes++; },
            reportRefusedRequest() { refusals++; }
        };
        vm.runInNewContext(source.slice(source.indexOf('function moveDrug('), source.indexOf('function showPreviousPrints(')), context);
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
    for (const profile of [list, read('WEB-INF/jsp/rx/ListDrugs.jsp')]) {
        assert.doesNotMatch(profile, /START_DATE_COMPARATOR/);
        assert.match(profile, /SecurityInfoManager.UPDATE, rxDemoNo\)/);
        assert.match(profile, /x \+ 1 < prescriptDrugs.size\(\) && RxPatientData.canSwapPositions\(patient.getDemographicNo\(\), prescriptDrug, prescriptDrugs.get\(x \+ 1\)\)/);
        assert.match(profile, /x > 0 && RxPatientData.canSwapPositions\(patient.getDemographicNo\(\), prescriptDrug, prescriptDrugs.get\(x - 1\)\)/);
    }
    assert.match(list, /prescriptDrugs = RxPatientData\.getMedicationProfile\([\s\S]+?for \(int x = 0; x < prescriptDrugs\.size\(\)/);
    assert.match(list, /moveDrug\('down',.*prescriptDrugs\.get\(x\+1\)\.getId\(\)/);
    assert.match(list, /moveDrug\('up',.*prescriptDrugs\.get\(x-1\)\.getId\(\)/);
    assert.match(read('WEB-INF/jsp/rx/ListDrugs.jsp'), /:has\(\.sortarrow\[sortdir\]\) \.rx-reorder img \{ display: none/);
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
    for (const profile of [list, read('WEB-INF/jsp/rx/ListDrugs.jsp')]) {
        assert.match(profile, /UniqueMedicationList\.isActive\(/);
        assert.match(profile, /UniqueMedicationList\.displayText\(prescriptDrug\)/);
        assert.doesNotMatch(profile, /\.isCurrent\(\)/);
        assert.match(profile, /RxPatientData.getMedicationProfile\(\s*loggedInInfo, patient.getDemographicNo\(\), showall, request.getParameter\("status"\),\s*request.getParameter\("longTermOnly"\), request.getParameter\("drugLocation"\)\)/);
        assert.doesNotMatch(profile, /getCurrentPrescriptions\(/);
    }
});

test('profile sort keeps unknown expiry last and sorts prescriptions as text', () => {
    assert.match(list, /data-sort="number"><fmt:message key="carlosrx.daysToExpiry"/);
    const state = {};
    vm.runInNewContext(page.slice(page.indexOf('function ts_getInnerText('), page.indexOf('function addEvent(')), state);
    const sorted = (values, numeric, descending) => values.map(value => ({cells: [value]}))
        .sort(state.profileComparator(0, numeric, descending)).map(row => row.cells[0]);
    const days = ['—', '10', '0', '2'];
    assert.deepEqual(sorted(days, true, false), ['0', '2', '10', '—']);
    assert.deepEqual(sorted(days, true, true), ['10', '2', '0', '—']);
    assert.deepEqual(sorted(['URSODIOL 10', 'furosemide 20'], false, false), ['furosemide 20', 'URSODIOL 10']);
});

test('the profile uses the shared active state for colours and still explains imported status', () => {
    assert.match(list, /if \(UniqueMedicationList\.isActive\(drug\)\) \{[^]*?sb.append\("currentDrug /);
    const status = read('WEB-INF/jspf/rx-medication-status.jspf');
    assert.match(status, /rxMedicationStatus eq 'SUSPENDED'[\s\S]*?WriteScript\.msgRxStatus\.Suspended/);
    assert.match(status, /rxMedicationStatus eq 'NEW'[\s\S]*?WriteScript\.msgRxStatus\.New/);
    assert.match(status, /rxMedicationStatus eq 'CURRENT'[\s\S]*?SearchDrug\.msgShowCurrent/);
    const uniqueList = fs.readFileSync(path.join(__dirname, '../src/main/java/io/github/carlos_emr/carlos/prescript/data/UniqueMedicationList.java'), 'utf8');
    assert.match(uniqueList, /public static String statusKey\(Drug drug, boolean partial, boolean noteRow\)/);
    assert.match(uniqueList, /case "SUSPENDED", "NEW", "HISTORICAL", "CURRENT" -> importedStatus;/);
    assert.match(uniqueList, /uncertainStatus\(drug, partial\)[\s\S]*?"UNCERTAIN"[\s\S]*?!noteRow && !isActive\(drug\)[\s\S]*?"INACTIVE"/);
    for (const profile of [list, read('WEB-INF/jsp/rx/ListDrugs.jsp')]) {
        assert.ok(profile.includes('<%@ include file="/WEB-INF/jspf/rx-medication-status.jspf" %>'));
        assert.match(profile, /String importedStatus = prescriptDrug.getCdsCurrentness\(\)/);
        assert.match(profile, /pageContext\.setAttribute\("rxMedicationStatus", UniqueMedicationList\.statusKey\(prescriptDrug, partial, noteRow\)\);/);
        assert.match(profile, /type=CHECKBOX\s*<% if \(importedStatus != null && !"CURRENT".equals\(importedStatus\)\) \{ %>disabled/);
        assert.match(profile, /if \(RxPatientData.hasOutsideProvider\(drug\)\) \{\s*sb.append\("external /);
        assert.match(profile, /else if \(drug\.isArchived\(\)\)[^]*?else if \(showExpiry && drug\.isExpired\(\)\)/);
        assert.match(profile, /&& !UniqueMedicationList\.uncertainDuration\(prescriptDrug\)/);
    }
    assert.match(status, /rxMedicationStatus eq 'UNCERTAIN'[\s\S]*?WriteScript\.msgUnknown[\s\S]*?rxMedicationStatus eq 'INACTIVE'[\s\S]*?SearchDrug\.msgInactive/);
    const print = read('WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp');
    assert.match(print, /UniqueMedicationList\.uncertainStatus\(drug, partial\).*WriteScript\.msgUnknown/);
});

test('external grouping accepts either prescriber field without displaying an OHIP number', () => {
    for (const profile of [list, read('WEB-INF/jsp/rx/ListDrugs.jsp')]) {
        assert.match(profile, /else if \(RxPatientData.hasOutsideProvider\(prescriptDrug\)\)[^]*chartspace.chartSpace.medExternal/);
        assert.doesNotMatch(profile, /getOutsideProviderOhip\(/);
    }
});

test('merged profile rows direct edits to the owning chart and cannot be renewed or swapped locally', () => {
    assert.match(list, /localRow = Integer.valueOf\(patient.getDemographicNo\(\)\).equals\(prescriptDrug.getDemographicId\(\)\)/);
    assert.match(list, /canWriteRow = localRow && hasRxWriteAccess;/);
    assert.match(list, /canUpdateRow = localRow && hasRxUpdateAccess;/);
    assert.match(list, /!localRow && prescriptDrug.getDemographicId\(\) != null[^]*?\/carlosrx\/prescribe\?demographicNo=.*prescriptDrug.getDemographicId\(\).*carlosrx.reviewOwner/);
    assert.equal(list.match(/if \(localRow && !noteRow\)/g).length, 3);
    const cells = list.split('</td>');
    for (const control of ['reRxCheckBox_', 'popupRxReasonWindow(']) {
        const cell = cells.find(text => text.includes(control));
        assert.match(cell, /if\s*\(canWriteRow\)/, control);
        assert.ok(cell.indexOf('canWriteRow') < cell.indexOf(control), control);
    }
    assert.match(list, /if \(!canWriteRow\) \{%> disabled/);
    assert.equal(list.match(/if \(canUpdateRow && .*canSwapPositions/g).length, 2);
});

test('deleting and discontinuing require update access to an unarchived local row in both editors', () => {
    for (const profile of [list, read('WEB-INF/jsp/rx/ListDrugs.jsp')]) {
        assert.match(profile, /canRetireRow = (canWriteRow && canUpdateRow|hasRxWriteAccess && hasRxUpdateAccess) && !prescriptDrug\.isArchived\(\)/);
        for (const control of ['Delete2(this)', 'Discontinue(event,this)']) {
            const cell = profile.split('</td>').find(text => text.includes(control));
            assert.match(cell.slice(0, cell.indexOf(control)), /if\s*\(canRetireRow\)/);
        }
    }
});

test('update-only providers can reorder and hide medications without the prescribing form', () => {
    assert.match(list, /boolean hasRxUpdateAccess = [^;]+SecurityInfoManager.UPDATE, rxDemoNo\)/);
    assert.match(list, /if \(hasRxUpdateAccess\) \{ %>\s*<th [^>]+><span class="visually-hidden"><fmt:message key="carlosrx.moveUp"/);
    assert.match(list, /id="hidecpp_[^]*?if \(!canUpdateRow\) \{ %> disabled <% \} %>\/>\s*<\/td>\s*<% if \(hasRxUpdateAccess\) \{ %>\s*<td class="rx-extra rx-reorder">/);
    assert.match(list, /if \(hasRxWriteAccess\) \{ %>\s*<th [^>]+><fmt:message key="SearchDrug.msgReprescribe"/);
    const updateOnly = page.slice(page.indexOf('id="previewForm"'), page.indexOf('key="carlosrx.readOnly"'));
    assert.match(updateOnly, /else if [^;]+SecurityInfoManager.UPDATE[^;]+<csrf:tokenname\/>[^;]+<csrf:tokenvalue\/>/);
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
    const script = list.slice(list.lastIndexOf('(function() {', list.indexOf('RxHideCpp.save(')), list.indexOf('</script>', list.indexOf('RxHideCpp.save(')));
    for (const view of ['same', 'replaced', 'archived']) {
        let version = 1, checkbox, longTerm, posted;
        function render() {
            longTerm = view === 'archived' ? null : {checked: true, dataset: {version: String(version)}};
            checkbox = {checked: true, closest: () => ({querySelector: () => longTerm}),
                addEventListener(name, listener) { this[name] = listener; }};
            vm.runInNewContext(script, state);
        }
        const state = {
            RxHideCpp: cpp, rxProfileLoader: {refresh: render},
            document: {getElementById: () => checkbox, querySelector: () => null},
            fetch: async () => { version++; return {ok: true, text: async () => 'ok'}; },
            confirm: () => true, ctx: '', changeProfile(url, options) { posted = new URLSearchParams(options.parameters); }
        };
        render();
        checkbox.change();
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
        vm.runInNewContext(page.slice(page.indexOf('function changeLt('), page.indexOf('function checkboxRevertStatus(')), state);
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
    assert.match(list, /stagedMessage: .*msg_hideCppStaged/);
});

test('profile dates retain the known year or month without exposing an unknown storage anchor', () => {
    assert.match(list, /partialDateDao.getFormat\(PartialDate.DRUGS, prescriptIdInt, PartialDate.DRUGS_STARTDATE\)/);
    assert.match(list, /partialDateDao.getDatePartial\(prescriptDrug.getRxDate\(\), precision\)/);
    // The Java tests exercise missing dates, precision markers, unknown starts and stored placeholders.
    for (const editor of ['rx', 'carlosrx']) {
        const page = read(`WEB-INF/jsp/${editor}/ListDrugs.jsp`);
        assert.match(page, /boolean partial = UniqueMedicationList\.partialDate\(precision\)/);
        assert.match(page, /boolean startDateUnknown = UniqueMedicationList\.recordedStart\(prescriptDrug, partial\) == null/);
        assert.match(page, /if\s*\(startDateUnknown\)[^]*?WriteScript\.msgUnknown/);
    }
});

test('a redirect or truncated profile section cannot run scripts or reveal an incomplete list', () => {
    const loader = {window: {location: {href: 'https://example.test/carlosrx/prescribe'}}, URL};
    vm.runInNewContext(read('carlosrx/js/rx-profile-loader.js'), loader);
    const url = 'https://example.test/carlosrx/ViewListDrugs';
    const html = '<table></table><!-- carlosrx-profile-complete -->\n';
    assert.match(list, /sortables_init\(\);\s*<\/script>\s*<!-- carlosrx-profile-complete -->/);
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
    const source = read('WEB-INF/jsp/carlosrx/EditFavorites2.jsp');
    assert.match(source, /savedFrequency == null \|\| savedFrequency\.isBlank\(\)[^<]*<option value="" selected="selected">/);
    const form = {};
    const values = {FavoriteId: '13', FavoriteName: 'Renamed', CustomName: 'Drug', TakeMin: '1', TakeMax: '2',
        FrequencyCode: '', Duration: '7-10', DurationUnit: 'D', Quantity: '20', Repeat: '0', Special: ''};
    for (const [key, value] of Object.entries(values)) form['fld' + key + '1'] = {value, defaultValue: value};
    form.fldNosubs1 = form.fldPrn1 = form.customInstr1 = {checked: false};
    const success = {style: {}};
    let data;
    const state = {URLSearchParams, alert: assert.fail,
        document: {forms: {DispForm: form}, getElementById: id => form[id] || success, querySelector: () => null},
        fetch: async (url, options) => {
            data = new URLSearchParams(options.body);
            return {status: 204, text: async () => ''};
        }};
    vm.runInNewContext(source.slice(source.indexOf('function ajaxUpdateRow('), source.indexOf('function deleteRow(')), state);
    await state.ajaxUpdateRow(1);
    assert.equal(data.get('duration'), '7-10');
    assert.equal(data.get('frequencyCode'), '');
    assert.equal(success.style.display, 'block');
});
