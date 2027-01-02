/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const web = path.join(__dirname, '../src/main/webapp');
const consultation = 'WEB-INF/jsp/encounter/oscarConsultationRequest/';
const raw = '  604-555-0101 ext. 22  ';
const name = 'Unit & "Clinic" <North>';
function block(file, begin, end) {
    const source = fs.readFileSync(path.join(web, file), 'utf8');
    const start = source.indexOf(begin);
    const stop = source.indexOf(end, start);
    assert.ok(start >= 0 && stop > start, file);
    return source.slice(start, stop);
}

function field(value) {
    const listeners = {};
    return {value, dataset: {}, val(newValue) {
        if (!arguments.length) return this.value;
        this.value = newValue;
        return this;
    }, addEventListener(type, callback) {(listeners[type] ||= []).push(callback);},
    dispatchEvent(event) {for (const callback of listeners[event.type] || []) callback(event);}};
}

test('toolbar copies a preset, keeps trusted typing and clears a stale recipient without the phone script', () => {
    const fax = field(''), recipient = field(''), menu = field('');
    menu.options = [{value: raw, dataset: {recipientName: name}}];
    menu.selectedIndex = 0;
    const document = {addEventListener() {}, getElementById: id =>
        ({remoteFaxNumber: fax, remoteFaxRecipient: recipient, remoteFaxFromForm: menu})[id]};
    const context = {document, window: {carlosEformFax: {recipient: () => ({fax: 'from eForm', name: ''})}}};
    vm.runInNewContext(block('eform/eformFloatingToolbar/eform_floating_toolbar.js',
        'function selectedEformFaxRecipient()', 'function showError('), context);
    context.initializeFaxRecipient();
    assert.equal(fax.value, 'from eForm');
    menu.dispatchEvent({type: 'change'});
    assert.equal(fax.value, raw);
    assert.equal(recipient.value, name);
    recipient.dispatchEvent({type: 'input', isTrusted: true});
    assert.equal(context.selectedEformFaxRecipient().fax, '');
    fax.value = raw;
    fax.dispatchEvent({type: 'input', isTrusted: true});
    recipient.dispatchEvent({type: 'input', isTrusted: true});
    assert.equal(context.selectedEformFaxRecipient().fax, raw);
});

test('consultation specialist selection and Add Recipient keep the raw fax and name without the phone script', () => {
    const fax = field(''), recipient = field('');
    const hidden = [], cells = [];
    const table = {appendChild() {}};
    let select;
    function element(tag) {
        return {
            tag,
            dataset: {},
            children: [],
            appendChild(child) {
                this.children.push(child);
                if (child.tag === 'input' && child.type === 'hidden') hidden.push(child);
                if (child.tag === 'td') cells.push(child.textContent);
                return child;
            }
        };
    }
    const elements = {
        copytoSpecialistFax: fax,
        searchHealthCareTeamInput: recipient,
        addFaxRecipient: table
    };
    const jQuery = selector => {
        if (selector === '#searchHealthCareTeamInput') return recipient;
        return {length: 0};
    };
    recipient.length = 1;
    recipient.autocomplete = options => {select = options.select;};
    const context = {
        window: {},
        document: {
            getElementById: id => elements[id] || null,
            createElement: element,
            createTextNode: text => ({text})
        },
        pageJQuery: jQuery,
        settings: {contactSearchUrl: '/contacts', messages: {removeButtonLabel: 'remove'}},
        updateFaxButton() {}
    };
    vm.runInNewContext(
        block('js/encounter/carlosConsultationFormRequest.js', 'function setCopyFax(', 'function switchProvider(')
        + block('js/encounter/carlosConsultationFormSpecialists.js', 'function initContactSearchAutocomplete(', 'function updateEFormLink('),
        context
    );
    context.initContactSearchAutocomplete();
    select({preventDefault() {}}, {item: {contact: {fax: raw, lastName: name, firstName: 'Test'}}});
    assert.equal(fax.value, raw);
    context.addOtherFaxProvider();
    assert.deepEqual(cells, [name + ', Test', raw, undefined]);
    assert.equal(hidden.length, 1);
    assert.equal(hidden[0].name, 'faxRecipients');
    assert.deepEqual(JSON.parse(hidden[0].value), {name: name + ', Test', fax: raw});
    assert.equal(fax.value, '');
    assert.equal(recipient.value, '');
    context.addOtherFaxProvider();
    assert.equal(hidden.length, 1);
});

test('cover Add Recipient assigns the exact copy to both native form fields without the phone script', () => {
    const coverJsp = fs.readFileSync(path.join(web, 'WEB-INF/jsp/fax/CoverPage.jsp'), 'utf8');
    assert.match(coverJsp, /<carlos:script\s+src="\/js\/fax\/coverPage\.js"/);
    const elements = new Map();
    const getOrCreate = id => {
        if (!elements.has(id)) {
            const node = field('');
            node.className = '';
            node.classList = {add() {}, remove() {}, toggle() {}};
            node.children = [];
            node.attributes = {};
            node.setAttribute = (k, v) => { node.attributes[k] = v; };
            node.append = (...items) => { node.children.push(...items); };
            node.focus = () => {};
            elements.set(id, node);
        }
        return elements.get(id);
    };
    const makeElement = tag => {
        const el = field('');
        el.tagName = tag.toUpperCase();
        el.className = '';
        el.children = [];
        el.attributes = {};
        el.setAttribute = (k, v) => { el.attributes[k] = v; };
        el.append = (...items) => { el.children.push(...items); };
        return el;
    };
    const fax = raw + '"\\<memo>\t&';
    getOrCreate('additionalRecipient_name').value = name;
    getOrCreate('additionalRecipient_fax').value = fax;
    const context = {
        document: {getElementById: getOrCreate, createElement: makeElement},
        window: {},
    };
    vm.runInNewContext(block('js/fax/coverPage.js',
        "const addBtn = document.getElementById('additionalRecipient_fax_btn');",
        '\n        if ($ && $.validator)'), context);
    getOrCreate('additionalRecipient_fax_btn').dispatchEvent({type: 'click'});
    const hidden = [];
    const collect = node => {
        if (node.tagName === 'INPUT' && node.type === 'hidden') hidden.push(node);
        for (const child of node.children || []) collect(child);
    };
    collect(getOrCreate('fax-additional-recipients'));
    for (const key of ['faxRecipients', 'copyToRecipients']) {
        const input = hidden.find(el => el.name === key);
        assert.ok(input, `Missing hidden field ${key}`);
        assert.deepEqual(JSON.parse('{' + input.value + '}'), {name, fax});
    }
    assert.equal(getOrCreate('additionalRecipient_fax').value, '');
    assert.equal(getOrCreate('additionalRecipient_name').value, '');
});

test('directory selection fills both fields and signals both changes without the phone script', () => {
    const nameEl = field(''), faxEl = field('');
    const events = [];
    nameEl.addEventListener('change', () => events.push('name'));
    faxEl.addEventListener('change', () => events.push('fax'));
    const context = {nameEl, faxEl, window: {}, Event, abortCtrl: null, hideDropdown() {events.push('hidden');}};
    vm.runInNewContext(block('js/faxRecipientAutocomplete.js', 'function selectItem(', 'function renderResults('), context);
    context.selectItem({name, fax: raw});
    assert.equal(nameEl.value, name);
    assert.equal(faxEl.value, raw);
    assert.deepEqual(events, ['hidden', 'name', 'fax']);
});

test('the CPSO picker fills the chosen physician and closes its list without the phone script', () => {
    const fields = {};
    for (const id of ['firstName', 'lastName', 'address', 'phone', 'fax']) fields[id] = field('');
    const physician = {firstName: 'Test', lastName: name, address: 'Clinic', phone: raw, fax: raw};
    const classes = new Set(['is-visible']);
    const resultsContainer = {classList: {remove(cls) { classes.delete(cls); }}};
    const context = {window: {}, document: {getElementById: id => fields[id]}};
    const addSpecialistJs = 'js/encounter/carlosAddSpecialist.js';
    vm.runInNewContext(block(addSpecialistJs, 'function applyPhysician(', 'function renderCpsoRow('), context);
    const renderRow = block(addSpecialistJs, 'function renderCpsoRow(', 'function initCpsoSearch(');
    assert.match(renderRow, /row\.addEventListener\('click',\s*\(\)\s*=>\s*applyPhysician\(physician,\s*resultsContainer\)\);/);
    assert.match(renderRow, /if \(event\.key === 'Enter'\)[\s\S]*applyPhysician\(physician,\s*resultsContainer\);/);
    context.applyPhysician(physician, resultsContainer);
    for (const id of Object.keys(fields)) assert.equal(fields[id].value, physician[id]);
    assert.equal(classes.has('is-visible'), false);
});
