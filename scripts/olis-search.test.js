/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// OLIS search. The result list has to say when each test was collected, by whom it was ordered and
// whether it is this patient's, and has to sort and filter by that: an old value looks like a new one
// without its date. The answer of Ontario Health's consent window decides what the user is told and
// whether the search runs again with the override; its messages are those of the developer guide.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const WEBAPP = path.join(__dirname, '../src/main/webapp');
const SOURCE = fs.readFileSync(path.join(WEBAPP, 'share/javascript/olis-search.js'), 'utf8');
const PAGE = fs.readFileSync(path.join(WEBAPP, 'WEB-INF/jsp/olis/search.jsp'), 'utf8');
const VIEWLET = 'https://viewlet.example.test';
const LANGUAGES = ['en', 'es', 'fr', 'pl', 'pt_BR'];
const WORDS = ['collected', 'issued', 'discipline', 'status', 'specimen', 'ordered-by', 'attending', 'admitting',
    'copied-to', 'all', 'patient', 'matched', 'unmatched', 'not-stated', 'shown', 'none-match', 'searching',
    'from-laboratory',
    ...['a', 'c', 'e', 'f', 'i', 'o', 'p', 'x'].map((code) => `status-${code}`),
    ...['n', 'w', 'x', 'z'].map((code) => `result-${code}`)];
const PAGE_TEXTS = ['no-answer', 'import-unknown'];
const TEXTS = ['cancelled', 'failed', 'partly', 'none', 'not-recorded'];

class FakeElement {
    constructor(attributes = {}, value = '') {
        this.attributes = {...attributes};
        this.value = value;
        this.src = '';
        this.className = '';
        this.options = [];
        this.children = [];
        this.listeners = {};
        const classes = new Set(['d-none']);
        this.classList = {add: (name) => classes.add(name), remove: (name) => classes.delete(name),
            contains: (name) => classes.has(name)};
    }
    get textContent() { return this.children.map((child) => child.textContent).join(''); }
    set textContent(text) { this.children = text === '' ? [] : [{textContent: text, text: () => [text]}]; }
    get firstChild() { return this.children[0] || null; }
    removeChild(child) { this.children = this.children.filter((kept) => kept !== child); }
    appendChild(child) { this.children.push(child); return child; }
    scrollIntoView() { this.broughtIntoView = true; }
    checkValidity() { return this.valid !== false; }
    reportValidity() { this.reported = true; return this.checkValidity(); }
    getAttribute(name) { return this.attributes[name] ?? null; }
    addEventListener(type, listener) { (this.listeners[type] ||= []).push(listener); }
    fire(type, event = {}) {
        (this.listeners[type] || []).forEach((listener) => listener({preventDefault() {}, ...event}));
    }
    text() { return this.children.flatMap((child) => child.text()); }
}

/** The search page as far as the script needs it; answers maps an action to its replies, the last one repeated. */
function searchPage(answers = {}) {
    const elements = {
        olisSearchApp: new FakeElement({
            'data-query-url': '/carlos/olis/query',
            'data-consent-decision-url': '/carlos/olis/consentDecision',
            'data-consent-context-url': '/carlos/olis/consentContext',
            'data-viewlet-attempt-url': '/carlos/olis/viewletAttempt',
            'data-viewlet-outcome-url': '/carlos/olis/viewletOutcome',
            'data-import-url': '/carlos/olis/import',
            ...Object.fromEntries(TEXTS.map((name) => [`data-consent-${name}`, `FAKE ${name}`])),
            ...Object.fromEntries(PAGE_TEXTS.map((name) => [`data-${name}`, `FAKE ${name}`])),
        }),
        olisTransport: new FakeElement({}, 'FHIR_R4'),
        olisDemographicNo: new FakeElement({}, '1001'),
    };
    elements.olisResultWords = new FakeElement(Object.fromEntries(
        WORDS.map((name) => [`data-${name}`, name === 'shown' ? 'FAKE {0} of {1}' : `[${name}]`])));
    for (const id of ['olisSortBy', 'olisFilterFrom', 'olisFilterTo', 'olisFilterDiscipline', 'olisFilterStatus',
        'olisFilterPractitioner', 'olisFilterLab', 'olisFilterPatient', 'olisFilterText', 'olisFilterFlag',
        'olisFilterResultStatus', 'olisResultTools', 'olisShownCount', 'olisIncompleteNotice',
        'olisQueryForm', 'olisConsentPanel', 'olisConsentNotice', 'olisStatusBanner',
        'olisConsentContinueBtn', 'olisConsentRefuseBtn', 'olisConsentCancelBtn', 'olisPcoiFrameContainer',
        'olisPcoiFrame', 'olisResultsContainer', 'olisImportBtn', 'olisPrintPdfBtn', 'olisReauthBanner',
        'olisPdfPostForm', 'olisPdfDemographicNo', 'olisPdfResultHandle', 'olisPdfFormat', 'olisConsentBasis',
        'olisConsentReason', 'olisConsentSdm', 'olisConsentSdmFirstName', 'olisConsentSdmLastName', 'olisConsentRisk',
        'olisConsentRiskOf']) {
        elements[id] = new FakeElement();
    }
    elements.olisResultsContainer.textContent = 'FAKE search first';
    elements.olisPdfPostForm.printed = [];
    elements.olisPdfPostForm.submit = () => elements.olisPdfPostForm.printed.push(elements.olisPdfResultHandle.value);
    elements.olisPcoiFrame.contentWindow = {name: 'the consent window'};
    const document = {readyState: 'complete', getElementById: (id) => elements[id] || null,
        querySelector: () => null, createElement: () => new FakeElement()};
    const sent = [];
    const window = new FakeElement();
    Object.assign(window, {document, URL, location: {search: ''}, fetch(url, options) {
        const action = url.replace('/carlos/olis/', '');
        const replies = answers[action] ?? [{ok: true}];
        const reply = replies.length > 1 ? replies.shift() : replies[0];
        sent.push({action, params: new URLSearchParams(options.body), keepalive: options.keepalive === true});
        return Promise.resolve(reply).then((body) => {
            if (body instanceof Error) {
                throw body;
            }
            if (body.errorPage) {
                return {status: body.errorPage, json: () => Promise.reject(new SyntaxError('FAKE page, not JSON'))};
            }
            return {status: 200, json: () => Promise.resolve(body)};
        });
    }});
    vm.runInNewContext(SOURCE, {window, document, URLSearchParams});
    return {
        elements, window,
        // As in a browser, a button that is switched off gets no click.
        press: (id) => (elements[id].disabled
            ? undefined : elements[id].fire(id === 'olisQueryForm' ? 'submit' : 'click')),
        sentTo: (action) => sent.filter((request) => request.action === action),
        settled: () => new Promise((resolve) => setImmediate(resolve)),
        shown: () => elements.olisResultsContainer.text(),
        choose(id, value) {
            elements[id].value = value;
            elements[id].fire(id === 'olisFilterText' ? 'input' : 'change');
        },
    };
}

const request = (requestName, discipline, specimenCollectedAt, resultStatus = 'F') => (
    {requestName, discipline, specimenCollectedAt, resultStatus, specimenType: 'FAKE serum', observations: []});
const HEMATOLOGY = {placerGroupNumber: 'FAKE-1', issuedTimestamp: '2026-12-18 08:00:00',
    reportingLab: {name: 'FAKE Lab North'}, orderingProvider: 'Dr. FAKE-Anna Order',
    copiedToProviders: ['Dr. FAKE-Carl Copy'],
    patient: {name: 'FAKE-Jane FAKE-Doe', birthDate: '1980-05-06', sex: 'F', hin: '9999999999', matched: true},
    testRequests: [request('FAKE CBC', 'Hematology', '2026-12-17 21:15:00'),
        request('FAKE ESR', 'Hematology', '2026-12-19 07:05:30', 'P')]};
const CHEMISTRY = {placerGroupNumber: 'FAKE-2', reportingLab: {name: 'FAKE Lab South'},
    orderingProvider: 'Dr. FAKE-Bob Second', attendingProvider: 'Dr. FAKE-Alma Attend',
    admittingProvider: 'Dr. FAKE-Ada Admit',
    patient: {name: 'FAKE-Jane FAKE-Smith', birthDate: '1980-05-06', sex: 'F', hin: '9999999999', matched: false},
    testRequests: [request('FAKE Potassium', 'Chemistry', '2021-03-03 09:30:00'),
        request('FAKE Sodium', 'Chemistry', '2026-12-18', 'X'), request('FAKE Urea', 'Chemistry', '')]};

/** The search page after a search with these reports, in the order in which OLIS returned them. */
async function pageWith(...reports) {
    const page = searchPage({query: [{ok: true, reports}]});
    page.press('olisQueryForm');
    await page.settled();
    page.tests = () => page.shown().filter((line) => /^FAKE (CBC|ESR|Potassium|Sodium|Urea)$/.test(line));
    return page;
}

test('every test shows its collection time, status, specimen, discipline, practitioners and laboratory', async () => {
    const page = await pageWith(HEMATOLOGY, CHEMISTRY);
    const shown = page.shown().join('|');

    for (const line of ['FAKE CBC|[collected]: |2026-12-17 21:15|[status]: |[status-f]|[discipline]: |Hematology|'
            + '[specimen]: |FAKE serum',
        'FAKE ESR|[collected]: |2026-12-19 07:05|[status]: |[status-p]',
        'FAKE Sodium|[collected]: |2026-12-18|[status]: |[status-x]',
        'FAKE Urea|[collected]: |[not-stated]|',
        '[discipline]: |Chemistry|[specimen]: |FAKE serum',
        '[ordered-by]: |Dr. FAKE-Anna Order|[copied-to]: |Dr. FAKE-Carl Copy|'
            + '[issued]: |2026-12-18 08:00',
        '[ordered-by]: |Dr. FAKE-Bob Second|[attending]: |Dr. FAKE-Alma Attend|'
            + '[admitting]: |Dr. FAKE-Ada Admit',
        'Reporting Lab: FAKE Lab South']) {
        assert.ok(shown.includes(line), `${line}\n${shown}`);
    }
});

test('each report names its patient and says whether it is the one of the chart', async () => {
    const shown = (await pageWith(HEMATOLOGY, CHEMISTRY)).shown().join('|');

    assert.ok(shown.includes('[patient]: |FAKE-Jane FAKE-Doe, 1980-05-06, F, 9999999999|[matched]'), shown);
    assert.ok(shown.includes('[patient]: |FAKE-Jane FAKE-Smith, 1980-05-06, F, 9999999999|[unmatched]'), shown);
});

test('a report that the laboratory has sent to the chart itself says so', async () => {
    const shown = (await pageWith({...HEMATOLOGY, receivedFromLaboratory: true}, CHEMISTRY)).shown().join('|');

    assert.ok(shown.includes('FAKE-1 (FINAL)|[from-laboratory]'), shown);
    assert.ok(!shown.includes('FAKE-2 (FINAL)|[from-laboratory]'), shown);
});

test('the newest collection comes first, and a test without a date comes last', async () => {
    const page = await pageWith(CHEMISTRY, HEMATOLOGY);

    // The tests of one report are not all collected at once, so its card is repeated where another comes between.
    assert.deepEqual(page.tests(), ['FAKE ESR', 'FAKE Sodium', 'FAKE CBC', 'FAKE Potassium', 'FAKE Urea']);
    assert.deepEqual(page.shown().filter((line) => line.endsWith('(FINAL)')),
        ['FAKE-1 (FINAL)', 'FAKE-2 (FINAL)', 'FAKE-1 (FINAL)', 'FAKE-2 (FINAL)']);
    assert.ok(!page.elements.olisResultTools.classList.contains('d-none'));
    assert.equal(page.elements.olisShownCount.textContent, 'FAKE 5 of 5');
});

test('tests collected together keep the laboratory\'s order', async () => {
    const page = await pageWith({...CHEMISTRY, testRequests: ['FAKE Urea', 'FAKE Potassium', 'FAKE Sodium']
        .map((name) => request(name, 'Chemistry', '2026-12-17 21:15:00'))});

    assert.deepEqual(page.tests(), ['FAKE Urea', 'FAKE Potassium', 'FAKE Sodium']);
});

for (const [order, ...tests] of [
    ['oldest', 'Potassium', 'CBC', 'Sodium', 'ESR', 'Urea'],
    ['test', 'CBC', 'ESR', 'Potassium', 'Sodium', 'Urea'],
    ['discipline', 'Sodium', 'Potassium', 'Urea', 'ESR', 'CBC'],
    ['status', 'CBC', 'Potassium', 'Urea', 'ESR', 'Sodium'],
    ['practitioner', 'ESR', 'CBC', 'Sodium', 'Potassium', 'Urea'],
    ['lab', 'ESR', 'CBC', 'Sodium', 'Potassium', 'Urea'],
    ['patient', 'Sodium', 'Potassium', 'Urea', 'ESR', 'CBC']]) {
    test(`sorts by ${order}, then by the newest collection`, async () => {
        const page = await pageWith(CHEMISTRY, HEMATOLOGY);

        page.choose('olisSortBy', order);

        assert.deepEqual(page.tests(), tests.map((name) => `FAKE ${name}`));
    });
}

for (const [id, value, left] of [
    ['olisFilterDiscipline', 'Hematology', ['FAKE ESR', 'FAKE CBC']],
    ['olisFilterStatus', 'F', ['FAKE CBC', 'FAKE Potassium', 'FAKE Urea']],
    ['olisFilterPractitioner', 'Dr. FAKE-Carl Copy', ['FAKE ESR', 'FAKE CBC']],
    ['olisFilterPractitioner', 'Dr. FAKE-Ada Admit', ['FAKE Sodium', 'FAKE Potassium', 'FAKE Urea']],
    ['olisFilterLab', 'FAKE Lab North', ['FAKE ESR', 'FAKE CBC']],
    ['olisFilterPatient', 'unmatched', ['FAKE Sodium', 'FAKE Potassium', 'FAKE Urea']],
    // A test whose collection date is unknown may be of any day, so no date filter hides it.
    ['olisFilterFrom', '2026-12-18', ['FAKE ESR', 'FAKE Sodium', 'FAKE Urea']],
    ['olisFilterTo', '2026-12-17', ['FAKE CBC', 'FAKE Potassium', 'FAKE Urea']]]) {
    test(`filters with ${id} ${value}`, async () => {
        const page = await pageWith(CHEMISTRY, HEMATOLOGY);

        page.choose(id, value);

        assert.deepEqual(page.tests(), left);
        assert.equal(page.elements.olisShownCount.textContent, `FAKE ${left.length} of 5`);
    });
}

const result = (observationName, value, units, abnormalFlag = '', severity = 'NORMAL', resultStatus = 'F', more = {}) => (
    {observationName, value, units, abnormalFlag, severity, resultStatus, ...more});
/** Two panels and a culture; the panels are the newer, the culture has its finding below another result. */
const PANELS = {...HEMATOLOGY, testRequests: [
    {...request('FAKE Renal panel', 'Chemistry', '2026-12-18'), requestCode: 'TR-FAKE-1', observations: [
        result('FAKE Potassium', '10.2', 'mmol/L', 'HH', 'CRITICAL', 'P'), result('FAKE Glucose', '<9.5', 'mmol/L'),
        result('FAKE Albumin', '9.5', 'g/L', 'L', 'ABNORMAL', 'C'), result('FAKE Comment', 'see below', '')]},
    {...request('FAKE Culture', 'Microbiology', '2026-12-01'), observations: [
        result('FAKE Organism', 'FAKE coli', '', '', 'NORMAL', 'F', {childObservations: [
            result('FAKE Drug', '>8', 'ug/mL', 'R~A', 'ABNORMAL')]}),
        result('FAKE Withheld', '[BLOCKED]', '', '', 'NORMAL', 'F', {blocked: true}),
        result('FAKE Second swab', '', '', '', 'NORMAL', 'N')]}]};
const resultNames = (page) => page.shown().map((line) => line.replace(/^[\s\u2514]+/, ''))
    .filter((line) => /^FAKE (Potassium|Glucose|Albumin|Comment|Organism|Drug|Withheld|Second swab)$/.test(line));

for (const [order, ...names] of [
    // Until a result is asked for, the laboratory's order is kept.
    ['newest', 'Potassium', 'Glucose', 'Albumin', 'Comment', 'Organism', 'Drug', 'Withheld', 'Second swab'],
    ['result', 'Albumin', 'Comment', 'Glucose', 'Potassium', 'Organism', 'Drug', 'Second swab', 'Withheld'],
    // Numbers by size and not by their digits, then words; what is withheld or empty comes last.
    ['value', 'Organism', 'Drug', 'Withheld', 'Second swab', 'Glucose', 'Albumin', 'Potassium', 'Comment'],
    ['units', 'Albumin', 'Potassium', 'Glucose', 'Comment', 'Organism', 'Drug', 'Withheld', 'Second swab'],
    ['flag', 'Potassium', 'Albumin', 'Glucose', 'Comment', 'Organism', 'Drug', 'Withheld', 'Second swab'],
    ['resultStatus', 'Second swab', 'Organism', 'Drug', 'Withheld', 'Albumin', 'Glucose', 'Comment', 'Potassium']]) {
    test(`sorts the single results by ${order} and leaves each below its own`, async () => {
        const page = await pageWith(PANELS);

        page.choose('olisSortBy', order);

        assert.deepEqual(resultNames(page), names.map((name) => `FAKE ${name}`));
    });
}

test('a value below or above a limit stands beside that limit', async () => {
    const page = await pageWith({...HEMATOLOGY, testRequests: [{...request('FAKE Limits', 'Chemistry', '2026-12-18'),
        observations: ['>5', '5', '10', '<5', '4'].map((value) => result('FAKE Value', value, 'FAKE units'))}]});

    page.choose('olisSortBy', 'value');

    assert.deepEqual(page.shown().filter((line) => /^[<>]?\d+$/.test(line)), ['4', '<5', '5', '>5', '10']);
});

for (const [name, chosen, ...left] of [
    ['a part of a result name', {olisFilterText: ' potas '}, 'Renal panel'],
    ['a result below another', {olisFilterText: 'drug'}, 'Culture'],
    ['a test name', {olisFilterText: 'CULTURE'}, 'Culture'],
    ['a test code', {olisFilterText: 'tr-fake-1'}, 'Renal panel'],
    ['a value', {olisFilterText: 'coli'}, 'Culture'],
    ['units', {olisFilterText: 'mmol'}, 'Renal panel'],
    ['nothing that is there', {olisFilterText: 'zinc'}],
    ['a flag', {olisFilterFlag: 'HH'}, 'Renal panel'],
    ['one of two flags', {olisFilterFlag: 'A'}, 'Culture'],
    ['a result status', {olisFilterResultStatus: 'N'}, 'Culture'],
    ['a flag and a name of the same result', {olisFilterText: 'potassium', olisFilterFlag: 'HH'}, 'Renal panel'],
    ['a flag and a name of two results', {olisFilterText: 'glucose', olisFilterFlag: 'HH'}],
    ['a flag and a test name', {olisFilterText: 'renal', olisFilterFlag: 'HH'}, 'Renal panel']]) {
    test(`finds the tests by ${name}`, async () => {
        const page = await pageWith(PANELS);

        for (const [id, value] of Object.entries(chosen)) {
            page.choose(id, value);
        }

        assert.deepEqual(page.shown().map((line) => line.replace('TR-FAKE-1 ', ''))
            .filter((line) => /^FAKE (Renal panel|Culture)$/.test(line)), left.map((test) => `FAKE ${test}`));
        // A test is shown with all its results, so none can be missed inside it.
        assert.equal(resultNames(page).length, 4 * left.length);
    });
}

test('flags and result statuses are offered as the table shows them', async () => {
    const page = await pageWith(PANELS);
    const offered = (id) => page.elements[id].children.map((option) => [option.value, option.textContent]);

    assert.deepEqual(offered('olisFilterFlag').map(([value]) => value), ['', 'A', 'HH', 'L', 'R']);
    assert.deepEqual(offered('olisFilterResultStatus'), [['', '[all]'], ['N', '[result-n]'], ['C', '[status-c]'],
        ['F', '[status-f]'], ['P', '[status-p]']]);
    for (const shown of ['[result-n]', '[status-c]', '[status-f]', '[status-p]']) {
        assert.ok(page.shown().includes(shown), shown);
    }

    page.choose('olisFilterText', 'zinc');
    page.press('olisQueryForm');
    await page.settled();
    assert.equal(page.elements.olisFilterText.value, '');
    assert.equal(resultNames(page).length, 8);
});

test('tests of one report can belong to different disciplines', async () => {
    const page = await pageWith({...CHEMISTRY, testRequests: [request('FAKE Potassium', 'Chemistry', '2026-12-18'),
        request('FAKE CBC', 'Hematology', '2026-12-18'), request('FAKE Urea', '', '2026-12-18', 'A')]});
    assert.ok(page.shown().join('|').includes(
        'FAKE Urea|[collected]: |2026-12-18|[status]: |[status-a]|[discipline]: |[not-stated]'), page.shown().join('|'));

    page.choose('olisFilterDiscipline', 'Hematology');

    assert.deepEqual(page.tests(), ['FAKE CBC']);
    assert.ok(!page.shown().includes('Chemistry'));
});

test('the filters offer what the results hold', async () => {
    const page = await pageWith(CHEMISTRY, HEMATOLOGY);
    const offered = (id) => page.elements[id].children.map((option) => [option.value, option.textContent]);

    assert.deepEqual(offered('olisFilterDiscipline'),
        [['', '[all]'], ['Chemistry', 'Chemistry'], ['Hematology', 'Hematology']]);
    assert.deepEqual(offered('olisFilterStatus'),
        [['', '[all]'], ['F', '[status-f]'], ['P', '[status-p]'], ['X', '[status-x]']]);
    assert.deepEqual(offered('olisFilterLab').map(([value]) => value), ['', 'FAKE Lab North', 'FAKE Lab South']);
    assert.deepEqual(offered('olisFilterPatient'),
        [['', '[all]'], ['matched', '[matched]'], ['unmatched', '[unmatched]']]);
    assert.equal(offered('olisFilterPractitioner').length, 6);
});

test('a filter that leaves nothing says so, and a new search starts without filters', async () => {
    const page = await pageWith(CHEMISTRY, HEMATOLOGY);
    page.choose('olisFilterDiscipline', 'Hematology');
    page.choose('olisFilterStatus', 'X');
    assert.deepEqual(page.shown(), ['[none-match]']);

    page.press('olisQueryForm');
    await page.settled();

    assert.equal(page.tests().length, 5);
    assert.equal(page.elements.olisFilterDiscipline.value, '');
    assert.equal(page.elements.olisFilterDiscipline.children.length, 3);
});

test('a report without tests is still shown', async () => {
    const page = await pageWith({...CHEMISTRY, testRequests: []});

    assert.ok(page.shown().includes('FAKE-2 (FINAL)'));
    assert.equal(page.elements.olisShownCount.textContent, 'FAKE 0 of 0');
});

/** The search page with the consent window open; outcome is what the server makes of its answer. */
async function pageWithViewletOpen(outcome, queries = [{ok: true, reports: []}]) {
    const page = searchPage({consentContext: [{ok: true, viewletUrl: `${VIEWLET}/viewlet?launch=fake`,
        viewletOrigin: VIEWLET, frameOrigins: [VIEWLET]}], viewletOutcome: [outcome], query: queries});
    page.press('olisConsentContinueBtn');
    await page.settled();
    return page;
}

async function answer(page, data, event = {}) {
    page.window.fire('message', {origin: VIEWLET, source: page.elements.olisPcoiFrame.contentWindow, data, ...event});
    await page.settled();
}

test('the consent window may do all that the developer guide asks for, printing included', () => {
    const allowed = /<iframe id="olisPcoiFrame"[^>]*\ssandbox="([^"]*)"/.exec(PAGE)?.[1].split(' ').sort();

    // Without allow-modals the browser ignores print(), and the guide has the patient sign a printed form.
    assert.deepEqual(allowed, ['allow-forms', 'allow-modals', 'allow-same-origin', 'allow-scripts']);
});

const codes = (page, name) => page.sentTo('viewletOutcome')[0].params.getAll(name);
const banner = (page) => page.elements.olisStatusBanner;

const SUCCESSES = [
    {code: ['PCOI_CONSENT_SUCCESS_02', '201'], microService: 'DHDR', reason: 'success',
        lobTxId: {DHDR: 'FAKE-TX-1', PCOI: 'FAKE-TX-2'}},
    {code: ['PCOI_CONSENT_SUCCESS_01'], microService: 'PCOI', reason: 'success', lobTxId: {PCOI: 'FAKE-TX-2'}},
];
const CANCELLED = {appVersion: '1.0', utility: {code: ['PCOI_CONSENT_CANCELLED']}};

for (const [form, wrap] of [['object', (data) => data], ['text', JSON.stringify]]) {
    test(`a success sent as ${form} runs the search again with the override`, async () => {
        const page = await pageWithViewletOpen(
            {ok: true, finalOutcome: 'OVERRIDE_REPORTED', retrySearch: true, overrideGranted: true});

        await answer(page, wrap({appVersion: '1.0', successes: SUCCESSES}));

        assert.deepEqual(codes(page, 'success'), ['PCOI_CONSENT_SUCCESS_02', '201', 'PCOI_CONSENT_SUCCESS_01']);
        assert.deepEqual([...codes(page, 'error'), ...codes(page, 'utility'), ...codes(page, 'dropped')], []);
        assert.equal(codes(page, 'ending')[0], 'MESSAGE');
        assert.deepEqual(page.sentTo('query').map((query) => query.params.get('consentOverride')), ['true']);
        assert.equal(banner(page).textContent, '');
        assert.ok(page.elements.olisPcoiFrameContainer.classList.contains('d-none'));
    });
}

test('a cancelled consent step is said, and the message outlives the repeated search', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'VIEWLET_CANCELLED', retrySearch: true, overrideGranted: false});

    await answer(page, CANCELLED);

    assert.deepEqual(codes(page, 'utility'), ['PCOI_CONSENT_CANCELLED']);
    assert.deepEqual(page.sentTo('query').map((query) => query.params.get('consentOverride')), ['false']);
    assert.equal(banner(page).textContent, 'FAKE cancelled');
    assert.match(banner(page).className, /alert-warning/);
    assert.ok(banner(page).broughtIntoView, 'the consent window is lower on the page than the message');
});

test('a failed consent step is said with what Ontario Health answered', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'VIEWLET_ERROR', retrySearch: true, overrideGranted: false});

    await answer(page, {appVersion: '1.0', errors: [
        {code: ['PCOI_CONSENT_TIMEOUT'], microService: 'PCOI', reason: 'Downstream system did not return timely response'},
        {code: ['###', '###'], microService: 'PCOI', reason: '501 DHIR Not In Service'}]});

    assert.deepEqual(codes(page, 'error'), ['PCOI_CONSENT_TIMEOUT']);
    assert.deepEqual(codes(page, 'dropped'), ['2']);
    assert.equal(banner(page).textContent, 'FAKE failed (PCOI_CONSENT_TIMEOUT '
        + 'Downstream system did not return timely response; 501 DHIR Not In Service)');
    assert.match(banner(page).className, /alert-danger/);
    // What the window says is shown to the user only; the server gets codes.
    assert.ok(!page.sentTo('viewletOutcome')[0].params.toString().includes('timely'));
});

test('a failure whose codes cannot be read is still a failure', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'NO_RESULT_REPORTED', retrySearch: true, overrideGranted: false});

    await answer(page, {appVersion: '1.0',
        errors: [{code: ['###', '###'], microService: 'PCOI', reason: '501 DHIR Not In Service'}]});

    assert.equal(banner(page).textContent, 'FAKE failed (501 DHIR Not In Service)');
});

test('an error beside a success is said as well', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'OVERRIDE_REPORTED', retrySearch: true, overrideGranted: true});

    await answer(page, {appVersion: '1.0', successes: SUCCESSES, utility: CANCELLED.utility,
        errors: [{code: ['###', '###'], microService: 'PDF', reason: '500 Internal Server Error'}]});

    assert.deepEqual(page.sentTo('query').map((query) => query.params.get('consentOverride')), ['true']);
    assert.equal(banner(page).textContent, 'FAKE partly (500 Internal Server Error)');
});

test('an answer without a result is said', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'NO_RESULT_REPORTED', retrySearch: true, overrideGranted: false});

    await answer(page, {appVersion: '1.0', utility: {code: []}});

    assert.equal(banner(page).textContent, 'FAKE none');
});

test('messages that are not the consent window\'s answer leave it open', async () => {
    const page = await pageWithViewletOpen({ok: true});
    const success = {appVersion: '1.0', successes: SUCCESSES};

    await answer(page, success, {origin: 'https://other.example.test'});
    await answer(page, success, {source: {name: 'another window of the same site'}});
    await answer(page, success, {source: null});
    for (const other of [null, 'FAKE text', '[]', '{"type":"resize","height":600}', {type: 'ready'}, [SUCCESSES], 7,
        {success: ['201']}]) {
        await answer(page, other);
    }

    assert.equal(page.sentTo('viewletOutcome').length, 0);
    assert.equal(page.sentTo('query').length, 0);
    assert.equal(page.elements.olisPcoiFrame.src, `${VIEWLET}/viewlet?launch=fake`);

    await answer(page, CANCELLED);
    assert.equal(page.sentTo('viewletOutcome').length, 1);
});

test('an answer sent twice is recorded once, in a request that outlives the page', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'VIEWLET_CANCELLED', retrySearch: true, overrideGranted: false});

    answer(page, CANCELLED);
    await answer(page, CANCELLED);

    assert.equal(page.sentTo('viewletOutcome').length, 1);
    assert.equal(page.sentTo('viewletOutcome')[0].keepalive, true);
    assert.equal(banner(page).textContent, 'FAKE cancelled');
    assert.equal(page.elements.olisConsentContinueBtn.disabled, false);
});

test('an answer the server did not get is said', async () => {
    const page = await pageWithViewletOpen(new Error('FAKE connection lost'));

    await answer(page, {appVersion: '1.0', successes: SUCCESSES});

    assert.equal(page.sentTo('query').length, 0);
    assert.equal(banner(page).textContent, 'FAKE not-recorded');
    assert.match(banner(page).className, /alert-danger/);
});

const SHORTENED = {ok: true, truncated: true, message: 'FAKE more in OLIS', reports: [HEMATOLOGY]};

test('a shortened list is shown and said to be shortened', async () => {
    const page = searchPage({query: [SHORTENED, {ok: true, truncated: false, reports: [HEMATOLOGY]}]});

    page.press('olisQueryForm');
    await page.settled();

    assert.ok(page.shown().includes('FAKE CBC'));
    assert.equal(banner(page).textContent, 'FAKE more in OLIS');
    assert.match(banner(page).className, /alert-warning/);

    page.press('olisQueryForm');
    await page.settled();

    assert.match(banner(page).className, /d-none/);
});

test('a repeated search with a shortened list keeps the word about the consent step', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'VIEWLET_CANCELLED', retrySearch: true, overrideGranted: false}, [SHORTENED]);

    await answer(page, CANCELLED);

    assert.equal(banner(page).textContent, 'FAKE cancelled FAKE more in OLIS');
    assert.match(banner(page).className, /alert-warning/);
});

test('a repeated search that fails keeps the word about the consent step', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'VIEWLET_CANCELLED', retrySearch: true, overrideGranted: false},
        [{ok: false, message: 'FAKE search failed'}]);

    await answer(page, CANCELLED);

    assert.equal(banner(page).textContent, 'FAKE cancelled FAKE search failed');
    assert.match(banner(page).className, /alert-danger/);
});

test('has the texts in every language of the page', () => {
    for (const name of [...TEXTS.map((text) => `consent-${text}`), ...PAGE_TEXTS, ...WORDS]) {
        const key = new RegExp(`data-${name}="<fmt:message key="([\\w.]+)"/>"`).exec(PAGE)?.[1];
        assert.ok(key, `the page gives the script the text ${name}`);
        for (const language of LANGUAGES) {
            const texts = fs.readFileSync(
                path.join(__dirname, `../src/main/resources/oscarResources_${language}.properties`), 'latin1');
            const text = texts.split('\n').find((line) => line.startsWith(`${key}=`));
            assert.match(text ?? '', name === 'shown' ? /\{0\}.*\{1\}/ : /=[^"&<>]{3,}$/, `${language} ${key}`);
        }
    }
});

for (const [override, button, ended] of [[true, 'olisConsentRefuseBtn', true], [true, 'olisConsentCancelBtn', false],
    [false, 'olisConsentRefuseBtn', false]]) {
    test(`${button} ${ended ? 'ends' : 'leaves'} import and print of results ${override ? 'under an' : 'without'}`
            + ' override', async () => {
        const page = await pageWithViewletOpen(
            {ok: true, finalOutcome: 'OVERRIDE_REPORTED', retrySearch: true, overrideGranted: override},
            [{ok: true, reports: [HEMATOLOGY], resultHandle: 'FAKE-handle', blocked320: true}]);
        await answer(page, {successes: SUCCESSES});
        const disabled = () => [page.elements.olisImportBtn.disabled, page.elements.olisPrintPdfBtn.disabled];
        assert.deepEqual(disabled(), [false, false]);

        page.press(button);
        await page.settled();

        assert.deepEqual(disabled(), [ended, ended]);
    });
}

/** The page with the consent panel of a search over HL7 that OLIS answered with a consent block. */
async function pageWithHl7Block() {
    const page = searchPage({query: [{ok: true, transport: 'HL7_SOAP', blocked920: true, reports: []}]});
    page.elements.olisTransport.value = 'HL7_SOAP';
    page.press('olisQueryForm');
    await page.settled();
    page.details = () => ['olisConsentSdm', 'olisConsentRisk']
        .filter((id) => !page.elements[id].classList.contains('d-none'));
    return page;
}

test('an HL7 override asks for the decision maker or the person at risk, as the basis needs it', async () => {
    const page = await pageWithHl7Block();

    assert.deepEqual(page.details(), []);
    page.choose('olisConsentBasis', 'SDM_EXPRESS');
    assert.deepEqual(page.details(), ['olisConsentSdm']);
    page.choose('olisConsentBasis', 'EMERGENCY');
    assert.deepEqual(page.details(), ['olisConsentRisk']);
});

test('for FHIR the Ontario Health window asks, and the page sends nothing about it', async () => {
    const page = searchPage({query: [{ok: true, blocked320: true, reports: []}]});
    page.press('olisQueryForm');
    await page.settled();
    page.choose('olisConsentBasis', 'SDM_EXPRESS');

    assert.equal(page.elements.olisConsentSdm.classList.contains('d-none'), true);
    assert.equal(page.sentTo('query')[0].params.has('sdmFirstName'), false);
});

test('an HL7 override is not sent before its details are complete', async () => {
    const page = await pageWithHl7Block();
    page.choose('olisConsentBasis', 'SDM_EXPRESS');
    page.elements.olisConsentReason.value = 'FAKE reason';
    page.elements.olisConsentSdmLastName.valid = false;

    page.press('olisConsentContinueBtn');
    assert.equal(page.sentTo('query').length, 1);
    assert.equal(page.elements.olisConsentSdmLastName.reported, true);
    assert.equal(page.elements.olisConsentPanel.classList.contains('d-none'), false);

    page.elements.olisConsentSdmLastName.valid = true;
    // The other basis does not count.
    page.elements.olisConsentRiskOf.valid = false;
    page.elements.olisConsentSdmFirstName.value = 'FAKE-SUSIE';
    page.elements.olisConsentSdmLastName.value = 'FAKE-STORM';
    page.press('olisConsentContinueBtn');
    const sent = page.sentTo('query')[1].params;
    assert.deepEqual(['consentOverride', 'consentBasis', 'consentReason', 'sdmFirstName', 'sdmLastName']
        .map((name) => sent.get(name)), ['true', 'SDM_EXPRESS', 'FAKE reason', 'FAKE-SUSIE', 'FAKE-STORM']);
});

test('the person at risk is sent, and the next search starts without the details of the last override', async () => {
    const page = await pageWithHl7Block();
    page.choose('olisConsentBasis', 'EMERGENCY');
    page.elements.olisConsentRiskOf.value = 'OTHERS';
    page.elements.olisConsentSdmLastName.value = 'FAKE-STORM';

    page.press('olisConsentContinueBtn');
    assert.equal(page.sentTo('query')[1].params.get('emergencyRisk'), 'OTHERS');
    await page.settled();
    page.press('olisQueryForm');

    assert.equal(page.sentTo('query')[2].params.has('emergencyRisk'), false);
    assert.equal(page.elements.olisConsentRiskOf.value, '');
    assert.equal(page.elements.olisConsentSdmLastName.value, '');
});

for (const [withdrawn, level] of [[true, /alert-info/], [false, /alert-warning/]]) {
    test(`a refusal says that OLIS ${withdrawn ? 'ended' : 'did not end'} an HL7 override`, async () => {
        const page = searchPage({query: [{ok: true, transport: 'HL7_SOAP', blocked920: true, reports: []}],
            consentDecision: [{ok: true, withdrawn, message: 'FAKE how it ended'}]});
        page.elements.olisTransport.value = 'HL7_SOAP';
        page.press('olisQueryForm');
        await page.settled();

        page.press('olisConsentRefuseBtn');
        page.press('olisConsentRefuseBtn');
        await page.settled();

        assert.equal(page.sentTo('consentDecision').length, 1, 'OLIS takes a while; one click is enough');
        assert.deepEqual(banner(page).text(), ['FAKE how it ended']);
        assert.match(banner(page).className, level);
        // The clinician can refuse again until OLIS has confirmed it.
        assert.equal(page.elements.olisConsentPanel.classList.contains('d-none'), withdrawn);
        page.press('olisConsentRefuseBtn');
        assert.equal(page.sentTo('consentDecision').length, 2);
    });
}

test('a refusal that OLIS answers late leaves the results of the next search alone', async () => {
    let answerRefusal;
    const page = searchPage({
        query: ['FAKE-first', 'FAKE-second'].map((resultHandle) => (
            {ok: true, transport: 'HL7_SOAP', resultHandle, blocked320: true, reports: [HEMATOLOGY]})),
        consentDecision: [new Promise((resolve) => { answerRefusal = resolve; })]});
    page.elements.olisTransport.value = 'HL7_SOAP';
    page.press('olisQueryForm');
    await page.settled();

    page.press('olisConsentRefuseBtn');
    page.press('olisConsentContinueBtn');
    await page.settled();
    answerRefusal({ok: true, withdrawn: true, message: 'FAKE OLIS ended it'});
    await page.settled();

    assert.deepEqual(banner(page).text(), ['FAKE OLIS ended it']);
    assert.equal(page.elements.olisConsentPanel.classList.contains('d-none'), false);
    assert.equal(page.elements.olisImportBtn.disabled, false);
    assert.equal(page.elements.olisConsentRefuseBtn.disabled, false);
});

test('a refusal after a search that failed leaves import off', async () => {
    const page = await pageWithViewletOpen(
        {ok: true, finalOutcome: 'OVERRIDE_REPORTED', retrySearch: true, overrideGranted: true},
        [{ok: true, reports: [HEMATOLOGY], resultHandle: 'FAKE-handle', blocked320: true}, {ok: false}]);
    await answer(page, {successes: SUCCESSES});
    page.press('olisQueryForm');
    await page.settled();

    page.press('olisConsentRefuseBtn');
    await page.settled();

    assert.equal(page.elements.olisImportBtn.disabled, true);
});

test('a complete answer can say that OLIS did not apply the override', async () => {
    const page = searchPage({query: [{ok: true, transport: 'HL7_SOAP', blocked320: true, reports: []},
        {ok: true, transport: 'HL7_SOAP', reports: [HEMATOLOGY], message: 'FAKE not applied'},
        {ok: true, reports: []}]});
    page.elements.olisTransport.value = 'HL7_SOAP';
    page.press('olisQueryForm');
    await page.settled();
    page.press('olisConsentContinueBtn');
    await page.settled();

    assert.deepEqual(banner(page).text(), ['FAKE not applied']);
    assert.match(banner(page).className, /alert-warning/);
    assert.ok(page.shown().includes('FAKE CBC'));
    // The list itself is complete.
    assert.equal(mark(page).textContent, '');

    page.press('olisQueryForm');
    await page.settled();
    assert.equal(banner(page).textContent, '');
});

const mark = (page) => page.elements.olisIncompleteNotice;

for (const [name, answered, said, level] of [
    ['was shortened', {...SHORTENED, resultHandle: 'FAKE-part', blocked320: true}, 'FAKE more in OLIS', /alert-warning/],
    ['broke off', {ok: false, message: 'FAKE only a part', reports: [HEMATOLOGY], resultHandle: 'FAKE-part'},
        'FAKE only a part', /alert-danger/]]) {
    test(`a list that ${name} stays marked when another message takes the banner`, async () => {
        const page = searchPage({query: [answered, {ok: true, reports: [CHEMISTRY], resultHandle: 'FAKE-all'}],
            import: [{ok: true, imported: [{status: 'INGESTED', labNumber: 7}]}]});
        page.press('olisQueryForm');
        await page.settled();

        for (const button of ['olisImportBtn', 'olisConsentRefuseBtn']) {
            page.press(button);
            await page.settled();

            assert.notEqual(banner(page).textContent, said, 'the banner has the next message');
            assert.ok(page.shown().includes('FAKE CBC'));
            assert.equal(mark(page).textContent, said);
            assert.match(mark(page).className, level);
            assert.doesNotMatch(mark(page).className, /d-none/);
        }

        page.press('olisQueryForm');
        assert.match(mark(page).className, /d-none/, 'the list is gone, so its mark is too');
        await page.settled();
        assert.match(mark(page).className, /d-none/);
        assert.equal(mark(page).textContent, '');
    });
}

test('the mark of an incomplete list stands between the import and print buttons and the list', () => {
    const at = ['olisPrintPdfBtn', 'olisIncompleteNotice', 'olisResultTools', 'olisResultsContainer']
        .map((id) => PAGE.indexOf(`id="${id}"`));

    assert.ok(at.every((place, index) => place > (at[index - 1] ?? 0)), String(at));
});

test('a shortened list without any report does not say that OLIS has none', async () => {
    const page = searchPage({query: [{...SHORTENED, reports: []}]});

    page.press('olisQueryForm');
    await page.settled();

    assert.deepEqual(page.shown(), ['FAKE search first']);
    assert.equal(mark(page).textContent, 'FAKE more in OLIS');
});

/** The search page with the results of one search on it, and what the next searches will be answered. */
async function pageWithResults(...nextAnswers) {
    const page = searchPage({query: [{ok: true, reports: [HEMATOLOGY], resultHandle: 'FAKE-handle', blocked320: true},
        ...nextAnswers]});
    page.press('olisQueryForm');
    await page.settled();
    assert.ok(page.shown().includes('FAKE CBC'));
    assert.deepEqual(buttons(page), [false, false]);
    page.elements.olisDemographicNo.value = '1002';
    return page;
}

const buttons = (page) => [page.elements.olisImportBtn.disabled, page.elements.olisPrintPdfBtn.disabled];

/** Nothing of the earlier search can be read, imported, printed or overridden any more. */
function assertForgotten(page, shown) {
    assert.deepEqual(page.shown(), [shown]);
    assert.deepEqual(buttons(page), [true, true]);
    assert.ok(page.elements.olisResultTools.classList.contains('d-none'));
    assert.ok(page.elements.olisConsentPanel.classList.contains('d-none'));
    page.press('olisImportBtn');
    page.press('olisPrintPdfBtn');
    assert.deepEqual([page.sentTo('import').length, page.elements.olisPdfPostForm.printed.length], [0, 0]);
}

test('a new search takes the earlier results away before it is answered', async () => {
    const page = await pageWithResults(new Promise(() => {}));

    page.press('olisQueryForm');
    await page.settled();

    assertForgotten(page, '[searching]');
});

for (const [name, answered, said] of [
    ['is refused', {ok: false, message: 'FAKE search failed', reports: []}, 'FAKE search failed'],
    ['gets no answer', new Error('FAKE connection lost'), 'FAKE no-answer'],
    ['gets an error page', {errorPage: 502}, 'FAKE no-answer (HTTP 502)']]) {
    test(`a search that ${name} says so and leaves no earlier results`, async () => {
        const page = await pageWithResults(answered);

        page.press('olisQueryForm');
        await page.settled();

        assert.equal(banner(page).textContent, said);
        assert.match(banner(page).className, /alert-danger/);
        assertForgotten(page, 'FAKE search first');
    });
}

test('a search that needs a new ONE ID sign-in leaves no earlier results', async () => {
    const page = await pageWithResults({ok: false, reauthRequired: true, reports: []});

    page.press('olisQueryForm');
    await page.settled();

    assert.ok(!page.elements.olisReauthBanner.classList.contains('d-none'));
    assert.ok(page.elements.olisReauthBanner.broughtIntoView, 'the search button is lower on the page');
    assertForgotten(page, 'FAKE search first');
});

test('the reports that came before a new ONE ID sign-in was needed are shown and marked', async () => {
    const page = await pageWithResults({ok: false, reauthRequired: true, message: 'FAKE only a part',
        reports: [CHEMISTRY], resultHandle: 'FAKE-part'});

    page.press('olisQueryForm');
    await page.settled();

    assert.ok(!page.elements.olisReauthBanner.classList.contains('d-none'));
    assert.match(banner(page).className, /d-none/, 'the sign-in is what the user has to do');
    assert.ok(page.shown().includes('FAKE Potassium'));
    assert.ok(!page.shown().includes('FAKE CBC'));
    assert.equal(mark(page).textContent, 'FAKE only a part');
    assert.deepEqual(buttons(page), [false, false]);
});

test('the reports of a search that broke off are shown and said to be a part', async () => {
    const page = await pageWithResults(
        {ok: false, message: 'FAKE only a part', reports: [CHEMISTRY], resultHandle: 'FAKE-part'});

    page.press('olisQueryForm');
    await page.settled();

    assert.ok(page.shown().includes('FAKE Potassium'));
    assert.ok(!page.shown().includes('FAKE CBC'));
    assert.equal(banner(page).textContent, 'FAKE only a part');
    assert.match(banner(page).className, /alert-danger/);
    assert.deepEqual(buttons(page), [false, false]);
});

test('an answer that is overtaken by a later search is dropped', async () => {
    let answerFirst;
    const page = searchPage({query: [new Promise((resolve) => { answerFirst = resolve; }),
        {ok: true, reports: [CHEMISTRY], resultHandle: 'FAKE-second'}]});
    page.press('olisQueryForm');
    page.press('olisQueryForm');
    await page.settled();

    answerFirst({ok: true, reports: [HEMATOLOGY], resultHandle: 'FAKE-first'});
    await page.settled();

    assert.ok(page.shown().includes('FAKE Potassium'));
    assert.ok(!page.shown().includes('FAKE CBC'));
    page.press('olisPrintPdfBtn');
    assert.deepEqual(page.elements.olisPdfPostForm.printed, ['FAKE-second']);
});

for (const [button, action] of [['olisConsentContinueBtn', 'consentContext'],
    ['olisConsentRefuseBtn', 'consentDecision'], ['olisConsentCancelBtn', 'consentDecision']]) {
    test(`${button} says when it gets no answer`, async () => {
        const page = searchPage({[action]: [new Error('FAKE connection lost')]});

        page.press(button);
        await page.settled();

        assert.equal(banner(page).textContent, 'FAKE no-answer');
        assert.match(banner(page).className, /alert-danger/);
    });
}

for (const [name, answered] of [['no answer', new Error('FAKE connection lost')], ['an error page', {errorPage: 500}]]) {
    test(`an import that gets ${name} says that its outcome is unknown`, async () => {
        const page = searchPage({query: [{ok: true, reports: [HEMATOLOGY], resultHandle: 'FAKE-handle'}],
            import: [answered]});
        page.press('olisQueryForm');
        await page.settled();

        page.press('olisImportBtn');
        await page.settled();

        assert.equal(banner(page).textContent, 'FAKE import-unknown');
        assert.match(banner(page).className, /alert-danger/);
        assert.ok(page.shown().includes('FAKE CBC'));
    });
}
