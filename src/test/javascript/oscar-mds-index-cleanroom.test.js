/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const SCRIPT_PATH = path.resolve(
    __dirname,
    '../../main/webapp/share/javascript/oscarMDSIndex.js'
);
const SCRIPT_SOURCE = fs.readFileSync(SCRIPT_PATH, 'utf8');

function createMockElement(tagName, id) {
    const el = {
        tagName: String(tagName || 'div').toUpperCase(),
        id: id || '',
        type: '',
        name: '',
        value: '',
        href: '',
        style: { fontWeight: '', display: '' },
        children: [],
        parentElement: null,
        onclick: null,
        textContent: '',
        attributes: Object.create(null),
        listeners: Object.create(null),
        setAttribute(k, v) {
            this[k] = v;
            this.attributes[k] = String(v);
        },
        getAttribute(k) {
            if (Object.prototype.hasOwnProperty.call(this.attributes, k)) {
                return this.attributes[k];
            }
            return typeof this[k] === 'string' ? this[k] : null;
        },
        addEventListener(type, fn) {
            if (!this.listeners[type]) {
                this.listeners[type] = [];
            }
            this.listeners[type].push(fn);
        },
        appendChild(child) {
            child.parentElement = this;
            this.children.push(child);
            return child;
        },
        remove() {
            if (this.parentElement) {
                const idx = this.parentElement.children.indexOf(this);
                if (idx >= 0) {
                    this.parentElement.children.splice(idx, 1);
                }
                this.parentElement = null;
            }
        }
    };
    Object.defineProperty(el, 'innerHTML', {
        get() {
            return '';
        },
        set() {
            throw new Error('innerHTML assignment is forbidden in clean-room DOM helpers');
        }
    });
    return el;
}

function loadScriptSandbox(overrides = {}) {
    const elementsById = new Map(overrides.elementsById || []);
    const location = {
        href: overrides.href || 'https://clinic.example/carlos/documentManager/InboxManageIndex?providerNo=999',
        search: overrides.search || '?providerNo=999',
        pathname: '/carlos/documentManager/InboxManageIndex',
        reloaded: false,
        reload() {
            this.reloaded = true;
        }
    };
    const sandbox = {
        console,
        URL,
        URLSearchParams,
        location,
        document: {
            baseURI: location.href,
            getElementById(id) {
                return elementsById.get(id) || null;
            },
            createElement(tag) {
                return createMockElement(tag);
            },
            createTextNode(text) {
                return { nodeType: 3, textContent: String(text), parentElement: null };
            }
        },
        window: null,
        jQuery: () => ({ length: 0 }),
        patientDocs: overrides.patientDocs,
        removeProv: overrides.removeProv || ((th) => {
            if (th && th.parentElement) {
                th.parentElement.remove();
            }
        }),
        ...overrides.globals
    };
    sandbox.window = sandbox;
    sandbox.window.getComputedStyle = overrides.getComputedStyle || ((el) => ({ display: el.style.display || 'table' }));
    vm.runInNewContext(SCRIPT_SOURCE, sandbox, { filename: 'oscarMDSIndex.js' });
    return sandbox;
}

test('oscarMDSIndex.js contains zero clean-room pending stubs', () => {
    assert.equal(SCRIPT_SOURCE.includes('Clean-Room v2 ' + 'pending'), false);
});

test('re_bold sets fontWeight bold when element exists and ignores missing IDs', () => {
    const label = createMockElement('a', 'carlos-cat-all');
    const sb = loadScriptSandbox({ elementsById: [['carlos-cat-all', label]] });

    sb.re_bold('carlos-cat-all');
    assert.equal(label.style.fontWeight, 'bold');

    assert.doesNotThrow(() => sb.re_bold('nonexistent'));
    assert.doesNotThrow(() => sb.re_bold(''));
    assert.doesNotThrow(() => sb.re_bold(null));
});

test('updateGlobalDataAndSideNav trims doclabid, removes from unmatched bucket, and adds to patient', () => {
    const sb = loadScriptSandbox({
        patientDocs: { '-1': ['101d', '202d'], '42': ['99d'] }
    });

    assert.equal(sb.updateGlobalDataAndSideNav('  101d  ', '42'), true);
    assert.deepEqual(sb.patientDocs['-1'], ['202d']);
    assert.deepEqual(sb.patientDocs['42'], ['99d', '101d']);
    assert.equal(sb.updateGlobalDataAndSideNav('   ', '42'), false);
});

test('the paged reader refreshes the sidebar after saving or unlinking without legacy tables', () => {
    let refreshed = 0;
    const sb = loadScriptSandbox({
        globals: { refreshCategoryList() { refreshed++; } }
    });
    delete sb.patientDocs;
    assert.equal(sb.updateGlobalDataAndSideNav('77', '42'), false);
    assert.equal(sb.checkType('77'), undefined);
    sb.confirmedDocumentMetadata({ patientId: '42' }, '77', false);
    assert.equal(refreshed, 1);
    sb.updateDocLabData('77');
    assert.equal(refreshed, 2);
});

test('addDocToList builds DOM nodes safely without innerHTML and wires removeProv(this)', () => {
    const providerList = createMockElement('div', 'providerList55');
    const sb = loadScriptSandbox({ elementsById: [['providerList55', providerList]] });

    sb.addDocToList('999998', 'FAKE-Dr <img src=x onerror=alert(1)>', '55');

    assert.equal(providerList.children.length, 1);
    const row = providerList.children[0];
    assert.equal(row.tagName, 'DIV');
    assert.equal(row.children[0].nodeType, 3);
    assert.equal(row.children[0].textContent, 'FAKE-Dr <img src=x onerror=alert(1)> ');
    assert.equal(row.children[1].tagName, 'INPUT');
    assert.equal(row.children[1].type, 'hidden');
    assert.equal(row.children[1].name, 'flagproviders');
    assert.equal(row.children[1].value, '999998');
    assert.equal(row.children[2].tagName, 'A');

    // Triggering the remove anchor invokes removeProv(this), removing the row div
    row.children[2].onclick({ preventDefault() {} });
    assert.equal(providerList.children.length, 0);
});

test('removeLink delegates to CarlosDocumentMetadata.unlink and invokes updateDocLabData callback', () => {
    const calls = [];
    const sb = loadScriptSandbox({
        globals: {
            CarlosDocumentMetadata: {
                unlink(docType, docId, providerNo, e, onSuccess) {
                    calls.push({ docType, docId, providerNo, e });
                    onSuccess();
                    return 'unlinked';
                }
            }
        }
    });
    const updatedIds = [];
    sb.updateDocLabData = (id) => updatedIds.push(id);

    const token = { tag: 'evt' };
    const ret = sb.removeLink('DOC', '77', '999998', token);

    assert.equal(ret, 'unlinked');
    assert.deepEqual(calls, [{ docType: 'DOC', docId: '77', providerNo: '999998', e: token }]);
    assert.deepEqual(updatedIds, ['77']);
});

test('replaceQueryString replaces existing params preserving ?/& and appends &param=value when absent', () => {
    const sb = loadScriptSandbox();

    assert.equal(
        sb.replaceQueryString('?view=all&page=1', 'view', 'labs'),
        '?view=labs&page=1'
    );
    assert.equal(
        sb.replaceQueryString('?page=1&view=all', 'view', 'docs$1'),
        '?page=1&view=docs$1'
    );
    assert.equal(
        sb.replaceQueryString('?page=1', 'selectedCategory', '4'),
        '?page=1&selectedCategory=4'
    );
    assert.equal(
        sb.replaceQueryString('/inbox?page=1#top', 'inPreview', '1'),
        '/inbox?page=1&inPreview=1#top'
    );
});

test('refreshView reloads when #summaryView is visible and navigates with selectedCategory & inPreview=1 otherwise', () => {
    const visibleSummary = createMockElement('table', 'summaryView');
    visibleSummary.style.display = 'table';
    const sbVisible = loadScriptSandbox({ elementsById: [['summaryView', visibleSummary]] });

    sbVisible.refreshView();
    assert.equal(sbVisible.location.reloaded, true);

    const hiddenSummary = createMockElement('table', 'summaryView');
    hiddenSummary.style.display = 'none';
    const sbHidden = loadScriptSandbox({
        elementsById: [['summaryView', hiddenSummary]],
        href: 'https://clinic.example/carlos/documentManager/InboxManageIndex?selectedCategory=1',
        search: '?selectedCategory=1',
        globals: {
            carlosInboxState: { category: 5 }
        }
    });

    sbHidden.refreshView();
    assert.equal(sbHidden.location.reloaded, false);
    assert.equal(
        sbHidden.location.href,
        'https://clinic.example/carlos/documentManager/InboxManageIndex?selectedCategory=5&inPreview=1'
    );

    const sbFallback = loadScriptSandbox({
        href: 'https://clinic.example/carlos/documentManager/InboxManageIndex?selectedCategory=4',
        search: '?selectedCategory=4'
    });
    sbFallback.refreshView();
    assert.equal(
        sbFallback.location.href,
        'https://clinic.example/carlos/documentManager/InboxManageIndex?selectedCategory=4&inPreview=1'
    );
});

test('createNewDocEle and createNewHL7Ele return safe dt elements with listeners and null on NaN', () => {
    const errors = [];
    const calls = [];
    const sb = loadScriptSandbox({
        globals: {
            console: {
                ...console,
                error: (...args) => errors.push(args)
            }
        }
    });
    sb.resetCurrentFirstDocLab = () => calls.push(['reset']);
    sb.showSubType = (patientId, subType) => calls.push(['showSubType', patientId, subType]);
    sb.un_bold = (el) => calls.push(['un_bold', el]);

    assert.equal(sb.createNewDocEle('not-a-number'), null);
    assert.equal(sb.createNewHL7Ele(''), null);
    assert.equal(errors.length, 2);

    const docDt = sb.createNewDocEle('42');
    assert.equal(docDt.tagName, 'DT');
    assert.equal(docDt.children.length, 1);
    const docLink = docDt.children[0];
    assert.equal(docLink.tagName, 'A');
    assert.equal(docLink.id, 'patient42docs');
    assert.equal(docLink.href, '#');
    assert.equal(docLink.getAttribute('title'), 'Documents');
    assert.equal(docLink.onclick, null);
    assert.equal(docLink.getAttribute('onclick'), null);
    assert.equal(docLink.children[0].textContent, 'Documents(');
    assert.equal(docLink.children[1].tagName, 'SPAN');
    assert.equal(docLink.children[1].id, 'pDocNum_42');
    assert.equal(docLink.children[1].textContent, '1');
    assert.equal(docLink.children[2].textContent, ')');

    let docPrevented = false;
    docLink.listeners.click[0].call(docLink, { preventDefault() { docPrevented = true; } });
    assert.equal(docPrevented, true);
    assert.deepEqual(calls, [
        ['reset'],
        ['showSubType', '42', 'DOC'],
        ['un_bold', docLink]
    ]);

    calls.length = 0;
    const hl7Dt = sb.createNewHL7Ele('42');
    assert.equal(hl7Dt.tagName, 'DT');
    assert.equal(hl7Dt.children.length, 1);
    const hl7Link = hl7Dt.children[0];
    assert.equal(hl7Link.tagName, 'A');
    assert.equal(hl7Link.id, 'patient42hl7s');
    assert.equal(hl7Link.href, '#');
    assert.equal(hl7Link.getAttribute('title'), 'HL7s');
    assert.equal(hl7Link.onclick, null);
    assert.equal(hl7Link.getAttribute('onclick'), null);
    assert.equal(hl7Link.children[0].textContent, 'HL7s(');
    assert.equal(hl7Link.children[1].tagName, 'SPAN');
    assert.equal(hl7Link.children[1].id, 'pLabNum_42');
    assert.equal(hl7Link.children[1].textContent, '1');
    assert.equal(hl7Link.children[2].textContent, ')');

    let hl7Prevented = false;
    hl7Link.listeners.click[0].call(hl7Link, { preventDefault() { hl7Prevented = true; } });
    assert.equal(hl7Prevented, true);
    assert.deepEqual(calls, [
        ['reset'],
        ['showSubType', '42', 'HL7'],
        ['un_bold', hl7Link]
    ]);
});

test('updatePatientDocLabNav appends DOM dt nodes from createNewDocEle and createNewHL7Ele', () => {
    const patientAll = createMockElement('a', 'patient42all');
    const sublist = createMockElement('dl', 'labdoc42showSublist');
    const patientCount = createMockElement('span', 'patientNumDocs42');
    let countText = '1';
    Object.defineProperty(patientCount, 'textContent', {
        get() { return countText; },
        set(v) { countText = String(v); }
    });
    const sb = loadScriptSandbox({
        elementsById: [
            ['patient42all', patientAll],
            ['labdoc42showSublist', sublist],
            ['patientNumDocs42', patientCount]
        ],
        globals: {
            docType: { '10d': 'DOC', '11': 'HL7' }
        }
    });

    assert.equal(sb.updatePatientDocLabNav('10d', '42'), true);
    assert.equal(sublist.children.length, 1);
    assert.equal(sublist.children[0].children[0].id, 'patient42docs');
    assert.equal(patientCount.textContent, '2');

    assert.equal(sb.updatePatientDocLabNav('11', '42'), true);
    assert.equal(sublist.children.length, 2);
    assert.equal(sublist.children[1].children[0].id, 'patient42hl7s');
    assert.equal(patientCount.textContent, '3');
});

test('createPatientDocLabEle builds DOM nodes with raw patient name and safe listeners', async () => {
    const patientsContainer = createMockElement('dl', 'patientsdoclabs');
    const rawName = 'FAKE-DOE, <img src=x onerror=alert(1)> & "JANE"';
    const calls = [];
    const addedIds = [];
    const addedNames = [];
    const sb = loadScriptSandbox({
        elementsById: [['patientsdoclabs', patientsContainer]],
        globals: {
            ctx: '/carlos',
            docType: { '10d': 'DOC', '11': 'HL7' }
        }
    });
    sb.postForm = () => Promise.resolve({
        json: () => Promise.resolve({ demoName: rawName })
    });
    sb.addPatientId = (id) => addedIds.push(id);
    sb.addPatientIdName = (id, name) => addedNames.push([id, name]);
    sb.showhideSubCat = (kind, id) => calls.push(['toggle', kind, id]);
    sb.resetCurrentFirstDocLab = () => calls.push(['reset']);
    sb.showThisPatientDocs = (id) => calls.push(['showPatient', id]);
    sb.un_bold = (el) => calls.push(['un_bold', el]);

    sb.createPatientDocLabEle('42', '10d');
    await new Promise((resolve) => setImmediate(resolve));

    assert.deepEqual(addedIds, [42]);
    assert.deepEqual(addedNames, [[42, rawName]]);
    assert.equal(patientsContainer.children.length, 1);

    const dt = patientsContainer.children[0];
    assert.equal(dt.tagName, 'DT');
    const [plusImg, minusImg, patientLink, sublist] = dt.children;

    assert.equal(plusImg.tagName, 'IMG');
    assert.equal(plusImg.id, 'plus42');
    assert.equal(plusImg.alt, 'plus');
    assert.equal(plusImg.src, '/carlos/images/plus.png');
    assert.equal(plusImg.onclick, null);
    assert.equal(plusImg.getAttribute('onclick'), null);
    plusImg.listeners.click[0].call(plusImg, {});

    assert.equal(minusImg.tagName, 'IMG');
    assert.equal(minusImg.id, 'minus42');
    assert.equal(minusImg.alt, 'minus');
    assert.equal(minusImg.style.display, 'none');
    assert.equal(minusImg.src, '/carlos/images/minus.png');
    assert.equal(minusImg.onclick, null);
    assert.equal(minusImg.getAttribute('onclick'), null);
    minusImg.listeners.click[0].call(minusImg, {});

    assert.equal(patientLink.tagName, 'A');
    assert.equal(patientLink.id, 'patient42all');
    assert.equal(patientLink.href, '#');
    assert.equal(patientLink.getAttribute('title'), rawName);
    assert.equal(patientLink.onclick, null);
    assert.equal(patientLink.getAttribute('onclick'), null);
    assert.equal(patientLink.children[0].textContent, rawName + ' (');
    assert.equal(patientLink.children[1].tagName, 'SPAN');
    assert.equal(patientLink.children[1].id, 'patientNumDocs42');
    assert.equal(patientLink.children[1].textContent, '1');
    assert.equal(patientLink.children[2].textContent, ')');

    let prevented = false;
    patientLink.listeners.click[0].call(patientLink, { preventDefault() { prevented = true; } });
    assert.equal(prevented, true);

    assert.equal(sublist.tagName, 'DL');
    assert.equal(sublist.id, 'labdoc42showSublist');
    assert.equal(sublist.style.display, 'none');
    assert.equal(sublist.children.length, 1);
    assert.equal(sublist.children[0].children[0].id, 'patient42docs');

    assert.deepEqual(calls, [
        ['toggle', 'plus', '42'],
        ['toggle', 'minus', '42'],
        ['reset'],
        ['showPatient', '42'],
        ['un_bold', patientLink]
    ]);
});

test('initializeNavigation uses # href with preventDefault and wrapUp schedules function callback', () => {
    const currentPageNum = createMockElement('span', 'currentPageNum');
    const pagesContainer = createMockElement('span', 'current_individual_pages');
    let scheduled = null;
    let closed = false;
    const navigated = [];
    const sb = loadScriptSandbox({
        elementsById: [
            ['currentPageNum', currentPageNum],
            ['current_individual_pages', pagesContainer]
        ],
        globals: {
            current_numberofpages: 2,
            opener: { callRefreshTabAlerts() {} },
            setTimeout(fn, delay) {
                scheduled = { fn, delay };
            },
            close() {
                closed = true;
            }
        }
    });
    sb.navigatePage = (page) => navigated.push(page);

    sb.initializeNavigation();
    assert.equal(pagesContainer.children.length, 2);
    const secondPage = pagesContainer.children[1];
    assert.equal(secondPage.href, '#');
    assert.equal(secondPage.getAttribute('data-page'), '2');
    let prevented = false;
    secondPage.listeners.click[0].call(secondPage, { preventDefault() { prevented = true; } });
    assert.equal(prevented, true);
    assert.deepEqual(navigated, [2]);

    sb.wrapUp();
    assert.equal(typeof scheduled.fn, 'function');
    assert.equal(scheduled.delay, 100);
    assert.equal(closed, false);
    scheduled.fn();
    assert.equal(closed, true);
});
