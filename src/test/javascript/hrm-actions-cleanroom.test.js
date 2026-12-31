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
    '../../main/webapp/hospitalReportManager/hrmActions.js'
);
const SCRIPT_SOURCE = fs.readFileSync(SCRIPT_PATH, 'utf8');

function createElement(tagName, id, attrs = {}) {
    const attributes = Object.assign({}, attrs);
    const el = {
        tagName: String(tagName || 'div').toUpperCase(),
        id: id || '',
        className: attrs.class || '',
        value: attrs.value || '',
        disabled: Boolean(attrs.disabled),
        checked: attrs.checked !== undefined ? Boolean(attrs.checked) : true,
        href: '',
        style: Object.assign({ display: '' }, attrs.style || {}),
        children: [],
        parentNode: null,
        onclick: null,
        selectedIndex: attrs.selectedIndex || 0,
        options: attrs.options || [],
        _textContent: attrs.textContent || '',
        get firstChild() {
            return this.children.length > 0 ? this.children[0] : null;
        },
        get textContent() {
            if (this.children.length === 0) {
                return this._textContent;
            }
            return this.children.map((c) => (c.nodeType === 3 ? c.textContent : c.textContent)).join('');
        },
        set textContent(val) {
            this.children = [];
            this._textContent = String(val == null ? '' : val);
        },
        getAttribute(name) {
            return Object.prototype.hasOwnProperty.call(attributes, name) ? attributes[name] : null;
        },
        setAttribute(name, val) {
            attributes[name] = String(val);
            if (name === 'class') this.className = String(val);
        },
        appendChild(child) {
            child.parentNode = this;
            this.children.push(child);
            return child;
        },
        insertBefore(child, ref) {
            child.parentNode = this;
            const idx = this.children.indexOf(ref);
            if (idx >= 0) {
                this.children.splice(idx, 0, child);
            } else {
                this.children.unshift(child);
            }
            return child;
        },
        removeChild(child) {
            const idx = this.children.indexOf(child);
            if (idx >= 0) {
                this.children.splice(idx, 1);
                child.parentNode = null;
            }
            return child;
        },
        querySelector(sel) {
            if (sel === '.hrm-demo-status') {
                for (const c of this.children) {
                    if (c.className === 'hrm-demo-status') return c;
                }
            }
            return null;
        }
    };
    Object.defineProperty(el, 'innerHTML', {
        get() {
            return '';
        },
        set() {
            throw new Error('innerHTML is forbidden in clean-room hrmActions.js');
        }
    });
    return el;
}

function createHarness(opts = {}) {
    const elements = new Map(opts.elements || []);
    const ajaxCalls = [];
    const broadcasts = [];
    const location = {
        href: 'https://clinic.example/carlos/hospitalReportManager/Display?id=88',
        reloaded: false,
        reload() {
            this.reloaded = true;
        }
    };
    let closed = false;

    const jQueryFn = function (target) {
        if (typeof target === 'string' && target.startsWith('#')) {
            const el = elements.get(target.slice(1));
            return {
                length: el ? 1 : 0,
                val(v) {
                    if (arguments.length && el) el.value = v;
                    return el ? el.value : '';
                },
                autocomplete(cfg) {
                    if (el) el._autocompleteConfig = cfg;
                }
            };
        }
        return {
            length: target && target._card ? 1 : 0,
            closest(sel) {
                if (target && target._card && sel === '.document-card.card') {
                    return {
                        length: 1,
                        slideUp() {
                            target._card.slidUp = true;
                        }
                    };
                }
                return { length: 0, slideUp() {} };
            }
        };
    };
    jQueryFn.ajax = function (config) {
        ajaxCalls.push(config);
        if (opts.onAjax) {
            return opts.onAjax(config);
        }
    };

    const BroadcastChannelMock = opts.disableBroadcastChannel
        ? undefined
        : function (name) {
            this.name = name;
            this.postMessage = (msg) => broadcasts.push({ channel: name, msg });
            this.close = () => {};
        };

    const sandbox = {
        console,
        Array,
        JSON,
        Number,
        Object,
        String,
        Boolean,
        encodeURIComponent,
        contextpath: '/carlos',
        location,
        close() {
            closed = true;
        },
        frameElement: opts.frameElement || null,
        BroadcastChannel: BroadcastChannelMock,
        jQuery: jQueryFn,
        document: {
            getElementById(id) {
                return elements.get(id) || null;
            },
            createElement(tag) {
                return createElement(tag);
            },
            createTextNode(text) {
                return { nodeType: 3, textContent: String(text), parentNode: null };
            }
        },
        self: { opener: opts.opener || null },
        parent: null,
        popup2: opts.popup2,
        open: opts.open
    };
    sandbox.window = sandbox;
    sandbox.parent = opts.parent || sandbox;
    if (opts.refreshCategoryList) {
        sandbox.refreshCategoryList = opts.refreshCategoryList;
    }

    vm.runInNewContext(SCRIPT_SOURCE, sandbox, { filename: 'hrmActions.js' });
    return {
        sb: sandbox,
        elements,
        ajaxCalls,
        broadcasts,
        location,
        wasClosed: () => closed
    };
}

test('hrmActions.js exports preserved & fresh carlosHrm globals, keeps button toggle private, and survives re-inclusion', () => {
    const h = createHarness();
    const expectedGlobals = [
        'doSignOff',
        'removeProvFromHrm',
        'addComment',
        'deleteComment',
        'setDescription',
        'updateCategory',
        'updateHrmProviderAssignments',
        'carlosHrmLinkPatient',
        'carlosHrmUnlinkPatient',
        'carlosHrmAssignProvider',
        'carlosHrmActivateSubClass',
        'carlosHrmDetachReport',
        'carlosHrmPrintReport',
        'carlosHrmOpenCategoryPicker',
        'carlosHrmInitPatientSearch'
    ];
    for (const name of expectedGlobals) {
        assert.equal(typeof h.sb[name], 'function', `Expected window.${name} to be a function`);
    }
    assert.equal(h.sb.setPatientActionButtonsEnabled, undefined);
    assert.equal(h.sb.togglePatientButtons, undefined);

    // Re-include hrmActions.js and verify existing state is preserved
    h.sb.__carlosHrmState.descriptionAttempts['88'] = 7;
    vm.runInNewContext(SCRIPT_SOURCE, h.sb, { filename: 'hrmActions.js' });
    assert.equal(h.sb.__carlosHrmState.descriptionAttempts['88'], 7);
});

test('doSignOff broadcasts clearedCount=0 vs undefined, closes inbox-window with null opener, and never closes on revoke or failure', () => {
    const root = createElement('div', 'hrmdoc_88', {
        'data-inbox-window': 'true',
        'data-inbox-inline': 'false'
    });
    const signBtn = createElement('input', 'signoff88', { value: 'Sign-Off' });
    const status = createElement('div', 'signoffstatus88');
    let inboxhubCalls = 0;

    const h = createHarness({
        elements: [
            ['hrmdoc_88', root],
            ['signoff88', signBtn],
            ['signoffstatus88', status]
        ],
        opener: {
            dropAcknowledgedInboxhubItem() {
                inboxhubCalls += 1;
                return true;
            },
            fetchInboxhubData() {
                inboxhubCalls += 1;
            },
            refreshInboxhubAfterHrmRevoke() {
                inboxhubCalls += 1;
            }
        },
        onAjax(cfg) {
            cfg.success({ success: true, message: 'Signed off', clearedCount: 0 });
        }
    });

    h.sb.doSignOff(88, true);
    assert.equal(h.ajaxCalls[0].url, '/carlos/hospitalReportManager/ModifySignOff');
    assert.deepEqual({ ...h.ajaxCalls[0].data }, { signedOff: '1', reportId: '88' });
    assert.equal(signBtn.value, 'Revoke Sign-Off');
    assert.equal(typeof signBtn.onclick, 'function');
    assert.equal(h.broadcasts.length, 1);
    assert.deepEqual({ ...h.broadcasts[0].msg }, {
        action: 'refresh',
        segmentID: '88',
        labType: 'HRM',
        clearedCount: 0
    });
    // Broadcast-reached Inboxhub must NOT be double-notified via opener
    assert.equal(inboxhubCalls, 0);
    // Closes inbox window even when opener is null / regardless of COOP
    assert.equal(h.wasClosed(), true);

    // Without BroadcastChannel: dropAcknowledgedInboxhubItem returning true skips fetchInboxhubData and breaks before parent
    const dropArgs = [];
    let fetchCalls = 0;
    let parentRefreshCalls = 0;
    const hDropOk = createHarness({
        disableBroadcastChannel: true,
        elements: [
            ['hrmdoc_88', createElement('div', 'hrmdoc_88', { 'data-inbox-window': 'false' })],
            ['signoff88', createElement('input', 'signoff88', { value: 'Sign-Off' })],
            ['signoffstatus88', createElement('div', 'signoffstatus88')]
        ],
        opener: {
            dropAcknowledgedInboxhubItem(id, labType, cleared) {
                dropArgs.push([id, labType, cleared]);
                return true;
            },
            fetchInboxhubData() {
                fetchCalls += 1;
            }
        },
        parent: {
            refreshCategoryList() {
                parentRefreshCalls += 1;
            }
        },
        onAjax(cfg) {
            cfg.success({ success: true, message: 'Signed off', clearedCount: 2 });
        }
    });
    hDropOk.sb.doSignOff(88, true);
    assert.deepEqual(dropArgs, [['88', 'HRM', 2]]);
    assert.equal(fetchCalls, 0);
    assert.equal(parentRefreshCalls, 0);

    // Without BroadcastChannel: dropAcknowledgedInboxhubItem returning false falls back to fetchInboxhubData
    let fallbackFetchCalls = 0;
    const hDropFalse = createHarness({
        disableBroadcastChannel: true,
        elements: [
            ['hrmdoc_88', createElement('div', 'hrmdoc_88', { 'data-inbox-window': 'false' })],
            ['signoff88', createElement('input', 'signoff88', { value: 'Sign-Off' })],
            ['signoffstatus88', createElement('div', 'signoffstatus88')]
        ],
        opener: {
            dropAcknowledgedInboxhubItem() {
                return false;
            },
            fetchInboxhubData() {
                fallbackFetchCalls += 1;
            }
        },
        parent: {
            fetchInboxhubData() {
                parentRefreshCalls += 1;
            }
        },
        onAjax(cfg) {
            cfg.success({ success: true, message: 'Signed off', clearedCount: 1 });
        }
    });
    hDropFalse.sb.doSignOff(88, true);
    assert.equal(fallbackFetchCalls, 1);
    assert.equal(parentRefreshCalls, 0);

    // Without BroadcastChannel and without dropAcknowledgedInboxhubItem: calls fetchInboxhubData directly
    let absentDropFetchCalls = 0;
    const hDropAbsent = createHarness({
        disableBroadcastChannel: true,
        elements: [
            ['hrmdoc_88', createElement('div', 'hrmdoc_88', { 'data-inbox-window': 'false' })],
            ['signoff88', createElement('input', 'signoff88', { value: 'Sign-Off' })],
            ['signoffstatus88', createElement('div', 'signoffstatus88')]
        ],
        opener: {
            fetchInboxhubData() {
                absentDropFetchCalls += 1;
            }
        },
        onAjax(cfg) {
            cfg.success({ success: true, message: 'Signed off' });
        }
    });
    hDropAbsent.sb.doSignOff(88, true);
    assert.equal(absentDropFetchCalls, 1);

    // Revoke on an older Inboxhub lacking refreshInboxhubAfterHrmRevoke triggers opener reload and never closes
    let olderReloaded = false;
    const hRevoke = createHarness({
        elements: [
            ['hrmdoc_88', createElement('div', 'hrmdoc_88', { 'data-inbox-window': 'true' })],
            ['signoff88', createElement('input', 'signoff88', { value: 'Revoke Sign-Off' })],
            ['signoffstatus88', createElement('div', 'signoffstatus88')]
        ],
        opener: {
            dropAcknowledgedInboxhubItem() { return true; },
            location: { reload() { olderReloaded = true; } }
        },
        onAjax(cfg) {
            cfg.success({ success: true, message: 'Revoked' });
        }
    });

    hRevoke.sb.doSignOff(88, false);
    assert.deepEqual({ ...hRevoke.broadcasts[0].msg }, {
        action: 'hrm-revoked',
        segmentID: '88',
        labType: 'HRM'
    });
    assert.equal(olderReloaded, true);
    assert.equal(hRevoke.wasClosed(), false);
});

test('doSignOff calls refreshCategoryList on legacy oscarMDS and hides inline card or framed card; parsererror 2xx warns without closing', () => {
    let categoryRefreshes = 0;
    let parentCategoryRefreshes = 0;
    let bareRemoveCalled = false;
    const inlineRoot = createElement('div', 'hrmdoc_88', {
        'data-inbox-inline': 'true',
        'data-inbox-window': 'false'
    });

    const hInline = createHarness({
        elements: [
            ['hrmdoc_88', inlineRoot],
            ['signoff88', createElement('input', 'signoff88', { value: 'Sign-Off' })],
            ['signoffstatus88', createElement('div', 'signoffstatus88')]
        ],
        opener: {
            refreshCategoryList() { categoryRefreshes += 1; },
            removeReport() { bareRemoveCalled = true; }
        },
        parent: {
            refreshCategoryList() { parentCategoryRefreshes += 1; }
        },
        onAjax(cfg) {
            cfg.success({ success: true, message: 'OK' });
        }
    });
    hInline.sb.doSignOff(88, true);
    assert.equal(categoryRefreshes, 1);
    assert.equal(parentCategoryRefreshes, 0);
    assert.equal(bareRemoveCalled, false);
    assert.equal(inlineRoot.style.display, 'none');
    assert.equal(hInline.wasClosed(), false);

    // 2xx parsererror surfaces reconciliation warning via textContent and does not close/broadcast
    const status = createElement('div', 'signoffstatus88');
    const hErr = createHarness({
        elements: [
            ['hrmdoc_88', createElement('div', 'hrmdoc_88', { 'data-inbox-window': 'true' })],
            ['signoffstatus88', status]
        ],
        onAjax(cfg) {
            cfg.error({ status: 200, responseText: '<html>unexpected</html>' }, 'parsererror');
        }
    });
    hErr.sb.doSignOff(88, true);
    assert.match(status.textContent, /reload/i);
    assert.equal(hErr.broadcasts.length, 0);
    assert.equal(hErr.wasClosed(), false);
});

test('setDescription counts Unicode code points and guards stale replies with monotonic attempt counter', () => {
    const descField = createElement('input', 'descriptionField_88_hrm', {
        'data-max-code-points': '4',
        'data-too-long-message': 'Too many code points'
    });
    const descStatus = createElement('div', 'descriptionstatus88');
    const pendingCallbacks = [];

    const h = createHarness({
        elements: [
            ['descriptionField_88_hrm', descField],
            ['descriptionstatus88', descStatus]
        ],
        onAjax(cfg) {
            pendingCallbacks.push(cfg);
        }
    });

    // 4 astral emoji = 4 code points (UTF-16 length 8) -> allowed
    descField.value = '\uD83D\uDE00'.repeat(4);
    h.sb.setDescription(88);
    assert.equal(h.ajaxCalls.length, 1);

    // 5 astral emoji -> rejected client-side without AJAX AND invalidates in-flight attempt 1
    descField.value = '\uD83D\uDE00'.repeat(5);
    assert.equal(h.sb.setDescription(88), false);
    assert.equal(h.ajaxCalls.length, 1);
    assert.equal(descStatus.textContent, 'Too many code points');

    // Stale response from attempt 1 must be ignored
    pendingCallbacks[0].success({ success: true, message: 'Stale saved' });
    assert.equal(descStatus.textContent, 'Too many code points');
});

test('carlosHrmLinkPatient and carlosHrmUnlinkPatient toggle private buttons safely and preserve DOM on failure', () => {
    const btns = [
        createElement('input', 'msgBtn_88', { disabled: true }),
        createElement('input', 'mainTickler_88', { disabled: true }),
        createElement('input', 'mainEchart_88', { disabled: true }),
        createElement('input', 'mainMaster_88', { disabled: true }),
        createElement('input', 'mainApptHistory_88', { disabled: true })
    ];
    const demoStatus = createElement('div', 'demostatus88');
    const demoFind = createElement('input', 'demofind88hrm', { value: '4242' });
    const demoInput = createElement('input', 'autocompletedemo88hrm', { value: 'FAKE-Pat <script> (1980-01-01)' });
    const assigned = createElement('div', 'assignedProviders88');

    let nextReply = {
        success: true,
        message: 'Linked',
        providers: [{ id: 301, name: 'FAKE-Dr <img src=x>', signedOff: true, signedOffTimestamp: '2026-10-15' }]
    };

    const h = createHarness({
        elements: [
            ...btns.map((b) => [b.id, b]),
            ['demostatus88', demoStatus],
            ['demofind88hrm', demoFind],
            ['autocompletedemo88hrm', demoInput],
            ['assignedProviders88', assigned]
        ],
        onAjax(cfg) {
            cfg.success(nextReply);
        }
    });

    h.sb.carlosHrmLinkPatient(88);
    assert.equal(demoInput.style.display, 'none');
    assert.equal(btns.every((b) => b.disabled === false), true);
    assert.match(demoStatus.textContent, /FAKE-Pat <script>/);
    assert.equal(demoStatus.textContent.includes('1980-01-01'), false);
    assert.match(assigned.textContent, /FAKE-Dr <img src=x>/);
    assert.match(assigned.textContent, /Signed-Off 2026-10-15/);

    // Failed unlink must preserve existing patient name and (remove) anchor
    nextReply = { success: false, message: 'Locked patient' };
    h.sb.carlosHrmUnlinkPatient(88);
    assert.match(demoStatus.textContent, /Locked patient/);
    assert.match(demoStatus.textContent, /FAKE-Pat <script>/);
    assert.equal(btns.every((b) => b.disabled === false), true);

    // Successful unlink clears input, restores search box, and disables all 5 buttons
    nextReply = { success: true, message: 'Removed', providers: [] };
    h.sb.carlosHrmUnlinkPatient(88);
    assert.match(demoStatus.textContent, /Not currently linked/);
    assert.equal(demoFind.value, '');
    assert.equal(demoInput.style.display, '');
    assert.equal(btns.every((b) => b.disabled === true), true);
    assert.equal(assigned.textContent, 'No providers currently assigned');
});

test('category picker, detach, subclass reload guard, print URL, and live demofind popup check work cleanly', () => {
    const picker = createElement('div', 'carlos-hrm-category-picker_88', { style: { display: 'none' } });
    const showCat = createElement('div', 'showCategory_88');
    const catLabel = createElement('span', 'hrmCategory_88', { textContent: 'Old' });
    const catStatus = createElement('div', 'categorystatus88');
    const select = createElement('select', 'selectedCategory_88', {
        value: '2',
        selectedIndex: 0,
        options: [{ text: 'Cardiology', value: '2' }]
    });
    const msgBtn = createElement('input', 'msgBtn_88', { disabled: false });
    const relatedNotice = createElement('div', 'carlos-hrm-similar-notice88');
    relatedNotice.appendChild(createElement('span'));
    const similarStatus = createElement('div', 'similarstatus88');
    const subStatus = createElement('div', 'carlos-hrm-subclass-status88');
    const demoFind = createElement('input', 'demofind88hrm', { value: '-1' });

    const popupCalls = [];
    let ajaxOutcome = { success: true, message: 'Category saved' };

    const h = createHarness({
        elements: [
            ['carlos-hrm-category-picker_88', picker],
            ['showCategory_88', showCat],
            ['hrmCategory_88', catLabel],
            ['categorystatus88', catStatus],
            ['selectedCategory_88', select],
            ['msgBtn_88', msgBtn],
            ['carlos-hrm-similar-notice88', relatedNotice],
            ['similarstatus88', similarStatus],
            ['carlos-hrm-subclass-status88', subStatus],
            ['demofind88hrm', demoFind]
        ],
        popup2(...args) {
            popupCalls.push(args);
        },
        onAjax(cfg) {
            cfg.success(ajaxOutcome);
        }
    });

    h.sb.carlosHrmOpenCategoryPicker(88);
    assert.equal(picker.style.display, '');
    assert.equal(showCat.style.display, 'none');

    h.sb.updateCategory(88);
    assert.equal(catLabel.textContent, 'Cardiology');
    assert.equal(picker.style.display, 'none');
    assert.equal(showCat.style.display, '');
    assert.equal(msgBtn.disabled, false);

    // Detach failure preserves notice; success clears both
    ajaxOutcome = { success: false, message: 'Cannot detach' };
    h.sb.carlosHrmDetachReport(88);
    assert.equal(similarStatus.textContent, 'Cannot detach');
    assert.equal(relatedNotice.children.length, 1);

    ajaxOutcome = { success: true, message: 'Detached' };
    h.sb.carlosHrmDetachReport(88);
    assert.equal(similarStatus.textContent, '');
    assert.equal(relatedNotice.children.length, 0);

    // Activate subclass reloads ONLY on success === true
    ajaxOutcome = { success: false, message: 'Failed' };
    h.sb.carlosHrmActivateSubClass(88, 401);
    assert.equal(h.location.reloaded, false);

    ajaxOutcome = { success: true, message: 'Activated' };
    h.sb.carlosHrmActivateSubClass(88, 401);
    assert.equal(h.location.reloaded, true);

    // Print report URL
    assert.equal(
        h.sb.carlosHrmPrintReport(88),
        '/carlos/hospitalReportManager/PrintHRMReport?segmentId=88&hrmReportId=88'
    );

    // Live #demofind<id>hrm == '-1' blocks popup even if fallback was provided
    assert.equal(h.sb.carlosHrmOpenPatientPopup(88, '4242', '/carlos/messenger/SendDemoMessage?demographic_no=', 'msg'), false);
    assert.equal(popupCalls.length, 0);

    demoFind.value = '4242';
    h.sb.carlosHrmOpenPatientPopup(88, '', '/carlos/messenger/SendDemoMessage?demographic_no=', 'msg', 600, 800);
    assert.equal(popupCalls.length, 1);
    assert.equal(popupCalls[0][4], '/carlos/messenger/SendDemoMessage?demographic_no=4242');
});
