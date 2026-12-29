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
        setAttribute(k, v) {
            this[k] = v;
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
        href: overrides.href || 'https://clinic.example/carlos/documentManager/inboxManage?method=prepareForIndexPage&providerNo=999',
        search: overrides.search || '?method=prepareForIndexPage&providerNo=999',
        pathname: '/carlos/documentManager/inboxManage',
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
        href: 'https://clinic.example/carlos/documentManager/inboxManage?method=prepareForIndexPage&selectedCategory=1',
        search: '?method=prepareForIndexPage&selectedCategory=1',
        globals: {
            carlosInboxState: { category: 5 }
        }
    });

    sbHidden.refreshView();
    assert.equal(sbHidden.location.reloaded, false);
    assert.equal(
        sbHidden.location.href,
        'https://clinic.example/carlos/documentManager/inboxManage?method=prepareForIndexPage&selectedCategory=5&inPreview=1'
    );

    const sbFallback = loadScriptSandbox({
        href: 'https://clinic.example/carlos/documentManager/inboxManage?method=prepareForIndexPage&selectedCategory=4',
        search: '?method=prepareForIndexPage&selectedCategory=4'
    });
    sbFallback.refreshView();
    assert.equal(
        sbFallback.location.href,
        'https://clinic.example/carlos/documentManager/inboxManage?method=prepareForIndexPage&selectedCategory=4&inPreview=1'
    );
});
