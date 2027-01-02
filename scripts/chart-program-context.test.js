/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const { chartActionUrlSource } = require('./lib/chart-action-url-source');

const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/newCaseManagementView.js'), 'utf8');
const chartSource = chartActionUrlSource(source, { includeInitialization: true });

function chart(token) {
    const sandbox = {window: {carlosChartContext: token}, encodeURIComponent};
    vm.createContext(sandbox);
    vm.runInContext(chartSource, sandbox);
    sandbox.ctx = '/carlos';
    return sandbox;
}

test('chart URLs keep the window program across another chart opening and fragment globals changing', () => {
    const first = chart('patient101.program11.signature');
    const second = chart('patient101.program22.signature');
    // The first page's captured token is independent of later fragments and the second page.
    first.window.carlosChartContext = second.window.carlosChartContext;
    first.case_program_id = '22';
    assert.equal(first.chartActionUrl('/CaseManagementEntry'),
        '/carlos/CaseManagementEntry?chartContext=patient101.program11.signature');
    assert.equal(second.chartActionUrl('/CaseManagementEntry'),
        '/carlos/CaseManagementEntry?chartContext=patient101.program22.signature');
});

test('chart context precedes partial query values without corrupting the completed request', () => {
    const page = chart('signed.context');
    const url = new URL(page.chartActionUrl('/CaseManagementViewListNotes?hc=996633&providerNo=')
        + '4249&demographicNo=101&issue_code=MedHistory', 'https://clinic.test');
    assert.equal(url.searchParams.get('chartContext'), 'signed.context');
    assert.equal(url.pathname, '/carlos/CaseManagementViewListNotes');
    assert.equal(url.searchParams.get('hc'), '996633');
    assert.equal(url.searchParams.get('providerNo'), '4249');
    assert.equal(url.searchParams.get('demographicNo'), '101');
    assert.equal(url.searchParams.get('issue_code'), 'MedHistory');
});

test('legacy standalone chart requests retain their URL when no window context was issued', () => {
    const page = chart(null);
    assert.equal(page.chartActionUrl('/CaseManagementView?tab=Notes'),
        '/carlos/CaseManagementView?tab=Notes');
    assert.equal(page.chartActionUrl('/CaseManagementEntry'), '/carlos/CaseManagementEntry');
});

test('standalone chart notes initialize the captured program before loading editor behavior', () => {
    const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/casemgmt/ChartNotes.jsp'), 'utf8');
    const bootstrap = jsp.indexOf('/js/encounterContext.js');
    assert.ok(bootstrap > 0 && bootstrap < jsp.indexOf('/casemgmt/caseManagementScript.jspf'));
    assert.match(jsp, /data-chart-context="\$\{carlos:forHtmlAttribute\(page\.chartContext\)\}"/);
    const viewModel = fs.readFileSync(path.join(__dirname,
        '../src/main/java/io/github/carlos_emr/carlos/casemgmt/web/ChartNotesViewModel.java'), 'utf8');
    assert.match(viewModel, /String chartContext = Objects\.toString\(ChartProgramContext\.token\(request\), ""\);/);
    const code = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/encounterContext.js'), 'utf8');
    const document = {currentScript: {dataset: {chartContext: 'patient101.program11.signature'}}};
    const initial = {window: {}, document};
    vm.runInNewContext(code, initial);
    assert.equal(initial.window.carlosChartContext, 'patient101.program11.signature');
    const fragment = {document, window: {carlosChartContext: 'patient101.program22.signature'}};
    vm.runInNewContext(code, fragment);
    assert.equal(fragment.window.carlosChartContext, 'patient101.program22.signature');
});

function legacyChart(token) {
    const js = fs.readFileSync(path.join(__dirname,
        '../src/main/webapp/js/casemgmt/classicChart.js'), 'utf8');
    const start = js.indexOf('    function chartPopupUrl(');
    const end = js.indexOf('    function openNoteWindow(', start);
    assert.ok(start >= 0 && end > start, 'legacy chart popup context helper exists');
    const code = js.slice(start, end);
    assert.doesNotMatch(code, /<%|%>/, 'all server-rendered popup values were supplied');
    const sandbox = {URL, chartContext: token,
        document: {baseURI: 'https://clinic.test/carlos/CaseManagementView?demographicNo=101'},
        window: {location: {origin: 'https://clinic.test'}}};
    vm.createContext(sandbox);
    vm.runInContext(code, sandbox);
    return sandbox;
}

for (const target of ['CaseManagementEntry?noteId=0&demographicNo=101#note',
    '/carlos/CaseManagementEntryHistory?demographicNo=101',
    'https://clinic.test/carlos/CaseManagementEntry?noteId=0&chartContext=other-window&demographicNo=101']) {
    test(`legacy popup retains its owner context and patient while opening ${target}`, () => {
        const token = 'patient101.program11.signature +&?#';
        const page = legacyChart(token);
        const actual = new URL(page.chartPopupUrl(target));
        const expected = new URL(target, page.document.baseURI);
        assert.equal(actual.origin, expected.origin);
        assert.equal(actual.pathname, expected.pathname);
        assert.equal(actual.hash, expected.hash);
        assert.equal(actual.searchParams.get('demographicNo'), '101');
        assert.equal(actual.searchParams.get('noteId'), expected.searchParams.get('noteId'));
        assert.deepEqual(actual.searchParams.getAll('chartContext'), [token],
            'the originating chart replaces another window token without duplicating it');
    });
}

for (const target of ['https://other-clinic.test/carlos/CaseManagementEntry?demographicNo=101',
    '//other-clinic.test/carlos/CaseManagementEntry', 'mailto:clinic@example.test',
    'https://clinic.test:8443/carlos/CaseManagementEntry']) {
    test(`legacy popup never discloses its signed chart context to ${target}`, () => {
        assert.equal(legacyChart('patient101.program11.signature').chartPopupUrl(target), target);
    });
}

test('a legacy popup without a signed context preserves the caller URL byte for byte', () => {
    const target = 'CaseManagementEntry?demographicNo=101&noteId=0#note';
    assert.equal(legacyChart('').chartPopupUrl(target), target);
});

for (const [description, brokenSource, expectedMarker] of [
    ['missing URL helper', '    var requireIssue', 'function chartActionUrl('],
    ['missing helper boundary', '    function chartActionUrl() {}', 'var requireIssue'],
    ['boundary before the URL helper', '    var requireIssue\n    function chartActionUrl() {}', 'var requireIssue'],
]) {
    test(`chart helper extraction reports its source marker when ${description}`, () => {
        assert.throws(() => chartActionUrlSource(brokenSource), error =>
            error instanceof assert.AssertionError && error.message.includes(expectedMarker));
    });
}

test('chart initialization extraction reports a missing initialization marker', () => {
    assert.throws(() => chartActionUrlSource(source.replace('    var ctx;', ''), { includeInitialization: true }),
        /var ctx;/);
});

test('the native Browse Notes button carries its containing chart context after another program opens', () => {
    const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/casemgmt/ChartNotes.jsp'), 'utf8');
    assert.match(jsp, /<button[^>]*data-note-action="browser" data-patient=/);
    for (const token of ['patient101.program7.signature +&?#', 'patient101.program8.signature']) {
        const page = chart(token);
        page.window.carlosChartContext = 'another-program-opened-later';
        let opened;
        page.popupPage = (...args) => { opened = args[3]; };
        require('./lib/chart-notes-test').install(page)('browser', {dataset: {noteAction: 'browser', patient: '101'}});
        const url = new URL(opened, 'https://clinic.test');
        assert.equal(url.pathname, '/carlos/casemgmt/ViewNoteBrowser');
        assert.equal(url.searchParams.get('demographic_no'), '101');
        assert.equal(url.searchParams.get('FirstTime'), '1');
        assert.deepEqual(url.searchParams.getAll('chartContext'), [token]);
    }
});

function noteBrowser(token) {
    const js = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/casemgmt/noteBrowser.js'), 'utf8');
    const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/casemgmt/noteBrowser.jsp'), 'utf8');
    assert.match(jsp, /data-chart-context="\$\{carlos:forHtmlAttribute\(page\.chartContext\(\)\)\}"/);
    assert.match(jsp, /data-patient="\$\{carlos:forHtmlAttribute\(page\.demographicId\(\)\)\}"/);
    const block = (from, to) => {
        const start = js.indexOf(from);
        const end = js.indexOf(to, start);
        assert.ok(start >= 0 && end > start, `note browser source markers exist: ${from} -> ${to}`);
        return js.slice(start, end);
    };
    const code = `const contextPath = '/carlos';\n`
        + `const noteBrowserPatient = ${JSON.stringify('101')};\n`
        + `const noteBrowserChartContext = ${JSON.stringify(token)};\n`
        + block('    function noteBrowserActionUrl(', '    function popup(')
        + block('    function reloadNoteBrowser(', '    function ReLoadDoc(')
        + block('    function showEncounter(', '    function getSelected(')
        + block('    function PrintEncounter(', '    function AddTickler(');
    const fields = {
        encounterlist: [{value: '501'}, {value: '502'}], doclist: {selectedIndex: 0},
        docdisp: {replaceChildren(iframe) { this.iframe = iframe; }},
        docinfo: {cleared: 0, replaceChildren(...nodes) { this.cleared += 1; this.nodes = nodes; }},
        docextrainfo: {cleared: 0, replaceChildren(...nodes) { this.cleared += 1; this.nodes = nodes; }},
        printnotesbutton: {style: {}},
    };
    const form = Object.fromEntries(Object.entries({demographic_no: '101', view: 'type + & /',
        viewstatus: 'active', sortorder: 'Observation', 'CSRF-TOKEN': 'must-not-enter-a-GET'})
        .map(([name, value]) => [name, {value}]));
    const page = {
        URLSearchParams, encodeURIComponent, window: {location: {href: ''}}, getWidth: () => 1024, getHeight: () => 768,
        document: {DisplayDoc: form, getElementById: id => fields[id],
            createElement: () => ({addEventListener() {}})},
        getSelected: options => options, getDoc() {},
    };
    page.popup = (...args) => { page.printed = args[2]; };
    vm.createContext(page);
    vm.runInContext(code, page);
    return {page, fields};
}

for (const token of ['', 'patient101.program7.signature +&?#', 'patient101.program8.signature']) {
    test(`native note browser preview print and filter reload retain the originating context ${JSON.stringify(token)}`, () => {
        const {page, fields} = noteBrowser(token);
        // A later chart may replace compatibility state; this popup owns its captured token.
        page.case_program_id = 'another-program-opened-later';
        page.showEncounter('&notes2print=501,502');
        assert.equal(fields.docinfo.cleared, 1);
        assert.deepEqual(fields.docinfo.nodes, []);
        assert.equal(fields.docextrainfo.cleared, 1);
        assert.deepEqual(fields.docextrainfo.nodes, []);
        page.PrintEncounter();
        page.reloadNoteBrowser();
        for (const [address, route] of [[fields.docdisp.iframe.src, 'CaseManagementEntryDisplayNotes'],
            [page.printed, 'CaseManagementEntryPrint'], [page.window.location.href, 'casemgmt/ViewNoteBrowser']]) {
            const url = new URL(address, 'https://clinic.test');
            assert.equal(url.pathname, `/carlos/${route}`);
            assert.deepEqual(url.searchParams.getAll('chartContext'), token ? [token] : []);
            const notes = route.startsWith('CaseManagementEntry');
            assert.equal(url.searchParams.has('method'), false);
            assert.equal(url.searchParams.get(notes ? 'demographicNo' : 'demographic_no'), '101');
            assert.equal(url.searchParams.has('CSRF-TOKEN'), false);
            if (notes) assert.equal(url.searchParams.get('notes2print'), '501,502');
            else assert.equal(url.searchParams.get('view'), 'type + & /');
        }
    });
}

for (const [handler, operation, documentField] of [
    ['DeleteDoc', 'Delete', 'delDocumentNo'],
    ['UnDeleteDoc', 'Undelete', 'undelDocumentNo'],
    ['RefileDoc', 'Refile', 'refileDocumentNo'],
]) {
    for (const token of [null, 'patient101.program7.signature']) {
        test(`native ${operation} submits its original optional chart context ${JSON.stringify(token)}`, () => {
            const jsp = fs.readFileSync(path.join(__dirname,
                '../src/main/webapp/WEB-INF/jsp/casemgmt/noteBrowser.jsp'), 'utf8');
            const js = fs.readFileSync(path.join(__dirname,
                '../src/main/webapp/js/casemgmt/noteBrowser.js'), 'utf8');
            const form = jsp.slice(jsp.indexOf('<form name="DisplayDoc"'), jsp.indexOf('</form>'));
            assert.match(form, /method="post"/);
            assert.match(form, /<c:if test="\$\{not empty page\.chartContext\(\)\}">\s*<input type="hidden" name="chartContext" value="\$\{carlos:forHtmlAttribute\(page\.chartContext\(\)\)\}">\s*<\/c:if>/,
                'only the validated nonempty server context becomes a form field');
            assert.equal((form.match(/name="chartContext"/g) || []).length, 1);
            const fields = {demographicNo: {value: '101'}, demographic_no: {value: '101'},
                viewstatus: {value: 'active'}, selviewstatus: {selectedIndex: 0, options: [{value: 'active'}]},
                delDocumentNo: {value: ''}, undelDocumentNo: {value: ''}, refileDocumentNo: {value: ''},
                queueId: {value: '7'}};
            if (token !== null) fields.chartContext = {value: token};
            let submitted;
            fields.submit = () => {
                submitted = new URLSearchParams(Object.entries(fields)
                    .filter(([, field]) => field && Object.hasOwn(field, 'value'))
                    .map(([name, field]) => [name, field.value]));
            };
            const start = js.indexOf('    function DeleteDoc(');
            const end = js.indexOf('    function setQueue(', start);
            assert.ok(start > 0 && end > start, 'native document mutation handlers exist');
            const page = {contextPath: '/carlos', deleteDocumentPrompt: 'Delete {0}?',
                document: {DisplayDoc: fields}, docid: '42',
                case_program_id: '8', window: {confirm: () => true, carlosChartContext: 'another-window-program8'},
                getSelected: () => [{title: 'Owned document'}]};
            page.document.getElementById = () => ({});
            vm.runInNewContext(js.slice(start, end), page);
            page[handler]();
            assert.equal(fields.action, `/carlos/casemgmt/NoteBrowserDocument${operation}`);
            assert.equal(submitted.get(documentField), '42');
            assert.equal(submitted.get('demographicNo'), '101');
            assert.equal(submitted.get('queueId'), '7');
            assert.deepEqual(submitted.getAll('chartContext'), token === null ? [] : [token]);
        });
    }
}

for (const accepted of [false, true]) {
    test(`Browse Notes Delete ${accepted ? 'accepts' : 'cancels'} confirmation before changing its form`, () => {
        const jsp = fs.readFileSync(path.join(__dirname,
            '../src/main/webapp/WEB-INF/jsp/casemgmt/noteBrowser.jsp'), 'utf8');
        const js = fs.readFileSync(path.join(__dirname,
            '../src/main/webapp/js/casemgmt/noteBrowser.js'), 'utf8');
        const assembler = fs.readFileSync(path.join(__dirname,
            '../src/main/java/io/github/carlos_emr/carlos/casemgmt/web/NoteBrowserViewModelAssembler.java'), 'utf8');
        const start = js.indexOf('    function DeleteDoc(');
        const end = js.indexOf('    function UnDeleteDoc(', start);
        let submissions = 0;
        const fields = {action: '/original', delDocumentNo: {value: ''}, viewstatus: {value: 'all'},
            selviewstatus: {selectedIndex: 0, options: [{value: 'active'}]},
            submit() { submissions++; }};
        const before = JSON.stringify(fields);
        const dialogs = [];
        assert.match(assembler, /LocaleUtils\.getMessage\(locale, "encounter\.noteBrowser\.confirmDeleteDocument"\)/);
        assert.match(jsp, /data-delete-prompt="\$\{carlos:forHtmlAttribute\(page\.deleteDocumentPrompt\(\)\)\}"/);
        const prompt = 'Czy na pewno chcesz usunąć {0}';
        const page = {contextPath: '/carlos', deleteDocumentPrompt: prompt,
            docid: '42', document: {DisplayDoc: fields, getElementById: () => ({})},
            window: {confirm(message) { dialogs.push(message); return accepted; }},
            getSelected: () => [{title: "Patient's document <2026>"}]};
        vm.runInNewContext(js.slice(start, end), page);
        page.DeleteDoc();
        assert.equal(dialogs.length, 1, 'Delete must offer exactly one cancellable confirmation');
        assert.equal(dialogs[0], "Czy na pewno chcesz usunąć Patient's document <2026>");
        assert.equal(submissions, accepted ? 1 : 0);
        if (accepted) {
            assert.equal(fields.action, '/carlos/casemgmt/NoteBrowserDocumentDelete');
            assert.equal(fields.delDocumentNo.value, '42');
        } else {
            assert.equal(JSON.stringify(fields), before, 'Cancel must leave every form value unchanged');
        }
    });
}
