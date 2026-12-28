/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const context = require('../src/main/webapp/carlosrx/js/rx-patient-context.js');

const webInf = path.join(__dirname, '../src/main/webapp/WEB-INF');
const read = file => fs.readFileSync(path.join(webInf, file), 'utf8');
const reaction = read('jsp/carlosrx/AddReaction2.jsp');
const routes = read('classes/struts-carlosrx.xml');

test('Modify offers the stored non-drug value for an imported allergy with no DrugRef ID', () => {
    assert.match(reaction, /nonDrug = a\.isNonDrug\(\)/);
    assert.match(reaction, /atc == null && \(drugrefId == null \|\| drugrefId\.isBlank\(\)[^%]*%>\s*<tr>\s*<td><label for="nonDrug"/);
    assert.match(reaction, /<option value="on"[^>]*nonDrug\.booleanValue\(\) == true \? " selected/);
    assert.match(reaction, /<option value="off"[^>]*nonDrug\.booleanValue\(\) == false \? " selected/);
});

test('both allergy save redirects keep the chart window and omit the parameter on standalone visits', () => {
    for (const route of ['addAllergy', 'addAllergy2']) {
        const result = routes.split('name="carlosrx/' + route + '"')[1].split('</action>')[0];
        assert.match(result, /<result name="success" type="redirect">/);
        const params = Object.fromEntries(Array.from(result.matchAll(/<param name="([^"]+)">([^<]+)<\/param>/g),
            match => [match[1], match[2]]));
        assert.equal(params.location, '/carlosrx/allergies');
        assert.equal(params.suppressEmptyParameters, 'true');
        for (const key of ['demographicNo', 'identifiersUnresolved', 'chartContext']) {
            assert.equal(params[key], '${' + key + '}');
        }
    }
});

test('the injected reaction form and its return links carry the window of the same patient', () => {
    const pages = [reaction, read('jsp/carlosrx/ChooseAllergy2.jsp')];
    assert.match(reaction, /<a [^>]*id="cancelAddReactionButton"\s+href=/);
    for (const page of pages) assert.match(page, /<a [^>]*href="[^"]+\/carlosrx\/allergies\?[^"]+">Back to View Allergies/);

    for (const token of ['window-A', 'window-B', null]) {
        const listeners = {};
        const document = {
            addEventListener(name, listener) { listeners[name] = listener; },
            createElement() { return {}; }
        };
        context.create('123', token).install({document});
        const fields = new URLSearchParams('demographicNo=123');
        const form = {
            getAttribute() { return '/clinic/carlosrx/addAllergy2'; },
            querySelectorAll() { return [{value: fields.get('demographicNo')}]; },
            querySelector() { return fields.has('chartContext'); },
            appendChild(input) { fields.append(input.name, input.value); }
        };
        listeners.submit({target: form});
        listeners.submit({target: form});
        assert.deepEqual(fields.getAll('chartContext'), token ? [token] : []);

        for (const route of ['allergies', 'prescribe']) {
            const link = {
                href: '/clinic/carlosrx/' + route + '?demographicNo=123',
                closest() { return this; },
                getAttribute(name) { return this[name]; },
                setAttribute(name, value) { this[name] = value; }
            };
            listeners.click({target: link});
            const query = new URL(link.href, 'https://clinic.example').searchParams;
            assert.equal(query.get('demographicNo'), '123');
            assert.equal(query.get('chartContext'), token);
        }
    }
});

function allergyRequests() {
    const page = read('jsp/carlosrx/ShowAllergies2.jsp');
    const requests = [], rendered = [];
    const contents = new Map();
    const state = {
        document: {body: {}, getElementById(id) { return this[id]; },
            addEventListener(name, listener) { this[name] = listener; }},
        $: Object.assign(target => ({removeClass() {}, empty() { contents.delete(target); }}),
            {ajax: options => requests.push(options)}),
        renderSearchResults(data, target) {
            if (!data) return false;
            contents.set(target, data);
            rendered.push(data);
            return true;
        },
        reportAllergyRequestFailure() { rendered.push('failure'); },
        location: {reload() { rendered.push('reload'); }}
    };
    require('node:vm').runInNewContext(page.slice(page.indexOf('const latestAllergyRead'), page.indexOf('function reportAllergyRequestFailure('))
        .replace(/<%--[\s\S]*?--%>/g, ''), state);
    return {state, requests, rendered, contents};
}

test('a new allergy search clears previous choices while pending and after a failed or incomplete response', () => {
    const {state, requests, contents} = allergyRequests();
    const results = '#searchResultsContainer';
    const form = '#addAllergyDialogue';
    contents.set(form, 'unsaved reaction');
    function search(term) {
        state.sendSearchRequest('/carlosrx/searchAllergy2', term, results);
        return requests.shift();
    }
    for (const fail of [request => request.error({status: 503}), request => request.success('')]) {
        search('amox').success('Amoxicillin');
        assert.equal(contents.get(results), 'Amoxicillin');
        const next = search('ibup');
        assert.equal(contents.has(results), false);
        fail(next);
        assert.equal(contents.has(results), false);
        assert.equal(contents.get(form), 'unsaved reaction');
        search('ibup').success('Ibuprofen');
        assert.equal(contents.get(results), 'Ibuprofen');
    }
});

test('later allergy choices supersede delayed forms and searches without suppressing writes', () => {
    const {state, requests, rendered, contents} = allergyRequests();
    for (const target of ['#searchResultsContainer', '#addAllergyDialogue']) {
        for (const value of ['old', 'older', 'latest']) state.sendSearchRequest('/lookup', value, target);
        requests[2].success('latest');
        requests[1].error({status: 500});
        requests[0].success('old');
        assert.equal(contents.get(target), 'latest');
        requests.length = 0;
    }
    state.sendSearchRequest('/lookup', 'stale', '#addAllergyDialogue');
    state.document['rx-allergy-saving']();
    requests.shift().success('stale');
    state.document.RxAddAllergyForm = {};
    state.sendSearchRequest('/deleteAllergy2', 'blocked', '.Step1Text');
    assert.equal(requests.length, 0);
    delete state.document.RxAddAllergyForm;
    state.sendSearchRequest('/lookup', 'stale', '#addAllergyDialogue');
    state.sendSearchRequest('/deleteAllergy2', 'one', '.Step1Text');
    requests.shift().success('stale');
    state.sendSearchRequest('/deleteAllergy2', 'two', '.Step1Text');
    state.sendSearchRequest('/lookup', 'blocked', '#addAllergyDialogue');
    assert.equal(requests.length, 1);
    assert.equal(state.document.body.inert, true);
    requests[0].error({status: 409});
    requests.shift().complete();
    assert.equal(state.document.body.inert, false);
    state.sendSearchRequest('/deleteAllergy2', 'retry', '.Step1Text');
    requests[0].success('updated');
    assert.deepEqual(rendered, ['latest', 'latest', 'failure', 'updated', 'reload']);
});

test('standalone generic and compound result groups expand and collapse from their inline state', () => {
    const chooser = read('jsp/carlosrx/ChooseAllergy2.jsp');
    const start = chooser.indexOf('function toggleSection(');
    const toggle = chooser.slice(start, chooser.indexOf('</script>', start));
    for (const type of ['11', '12']) {
        const image = {src: '/images/expander.png'};
        const group = {style: {display: 'none'}};
        const state = {document: {getElementById: id => id === type + '_img' ? image : group}};
        require('node:vm').runInNewContext(toggle, state);
        state.toggleSection(type);
        assert.equal(group.style.display, 'block');
        state.toggleSection(type);
        assert.equal(group.style.display, 'none');
    }
});

test('a later allergy lookup cannot erase or replace an unconfirmed status change', () => {
    const dialog = require('../src/main/webapp/carlosrx/js/rx-allergy-dialog.js');
    const markup = read('jsp/carlosrx/allergyRecords.jspf');
    const regions = {allergyChangeStatus: {style: {}}, allergyRequestStatus: {style: {}}};
    for (const id of Object.keys(regions)) assert.ok(markup.includes('id="' + id + '"'));
    const page = dialog.create({document: {getElementById: id => regions[id]}});
    page.reportRequestFailure('/clinic/carlosrx/deleteAllergy2?demographicNo=2', 0);
    const warning = regions.allergyChangeStatus.textContent;
    assert.ok(warning);
    page.reportRequestFailure('/clinic/carlosrx/searchAllergy2', 500);
    assert.ok(regions.allergyRequestStatus.textContent);
    page.reportRequestFailure('/clinic/carlosrx/searchAllergy2', 503);
    assert.match(regions.allergyRequestStatus.textContent, /Try a more specific search term or try again later/);
    page.clearRequestFailure();
    assert.equal(regions.allergyRequestStatus.style.display, 'none');
    assert.equal(regions.allergyChangeStatus.textContent, warning);
    assert.equal(regions.allergyChangeStatus.style.display, 'block');
});

test('an allergy save freezes edits and dialog changes until a failure restores the form', async () => {
    const dialog = require('../src/main/webapp/carlosrx/js/rx-allergy-dialog.js');
    const events = [];
    const document = {body: {}, dispatchEvent(event) { events.push(event.type); }};
    const attributes = new Map();
    const button = {};
    const form = {
        action: '/clinic/carlosrx/addAllergy2',
        setAttribute: attributes.set.bind(attributes), getAttribute: attributes.get.bind(attributes),
        removeAttribute: attributes.delete.bind(attributes), querySelector: () => ({}), querySelectorAll: () => [button]
    };
    let reject;
    const page = dialog.create({document, Event, URLSearchParams, FormData: class {},
        fetch: () => new Promise((resolve, fail) => { reject = fail; })});
    const result = page.save(form);
    assert.equal(document.body.inert, true);
    assert.equal(button.disabled, true);
    assert.deepEqual(events, ['rx-allergy-saving']);
    assert.equal(await page.save(form), 'ignored');
    reject(new Error('offline'));
    assert.equal(await result, 'failed');
    assert.equal(document.body.inert, false);
    assert.equal(button.disabled, false);
});

test('the calendar accepts partial allergy dates and draft cards restore the entered date precision', () => {
    assert.match(reaction, /Calendar\.setup\(\{\s*inputField: "startDate",\s*partialDates: true/);
    const card = read('jsp/carlosrx/prescribe.jsp');
    for (const field of ['RxDate', 'WrittenDate']) {
        assert.ok(card.includes('partialDates.getDatePartial(rx.get' + field + '(), rx.get' + field + 'Format())'));
    }
});

test('a timeout before headers or while reading a save releases the allergy form and CPP row', async t => {
    const dialog = require('../src/main/webapp/carlosrx/js/rx-allergy-dialog.js');
    const cpp = require('../src/main/webapp/carlosrx/js/rx-hide-cpp.js');
    let controller;
    t.mock.method(AbortSignal, 'timeout', ms => {
        assert.ok(ms > 0 && ms <= 60000);
        controller = new AbortController();
        return controller.signal;
    });
    for (const body of [false, true]) {
        function fetch(url, {signal}) {
            const stall = () => new Promise((resolve, reject) => {
                signal.addEventListener('abort', () => reject(signal.reason));
                controller.abort();
            });
            return body ? Promise.resolve({ok: true, text: stall, redirected: false}) : stall();
        }
        const document = {body: {}, dispatchEvent() {}};
        const button = {};
        const status = {};
        const attributes = new Map();
        const form = {action: '/carlosrx/addAllergy2', setAttribute: attributes.set.bind(attributes),
            getAttribute: attributes.get.bind(attributes), removeAttribute: attributes.delete.bind(attributes),
            querySelector: () => status, querySelectorAll: () => [button]};
        const page = dialog.create({document, Event, URLSearchParams, FormData: class {}, fetch});
        assert.equal(await page.save(form), 'failed');
        assert.equal(controller.signal.aborted, true);
        assert.equal(document.body.inert, false);
        assert.equal(button.disabled, false);
        assert.ok(status.textContent);
        const checkbox = {checked: true};
        let reloads = 0;
        assert.equal(await cpp.save({checkbox, fetch, alert() {}, prescriptId: '42', reload() { reloads++; }}), false);
        assert.equal(controller.signal.aborted, true);
        assert.equal(cpp.isPending('42'), false);
        assert.equal(checkbox.disabled, false);
        assert.equal(checkbox.checked, false);
        assert.equal(reloads, 1);
    }
});
