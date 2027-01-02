/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// Run the shipped page functions and list toolbar against a manually delivered AJAX queue.
// Aborted requests can still answer so ownership checks, not just transport behaviour, are exercised.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {launchBrowser} = require('./lib/playwright-harness');
const {listScript, loadInboxhubAssets} = require('./lib/inboxhub-browser');

const jsp = name => fs.readFileSync(path.resolve(__dirname, '../src/main/webapp/WEB-INF/jsp/web/inboxhub', name), 'utf8');
const form = fs.readFileSync(path.resolve(__dirname, '../src/main/webapp/js/inboxhub/inboxhubForm.js'), 'utf8');
const list = jsp('InboxhubListMode.jsp');
const display = fs.readFileSync(path.resolve(__dirname, '../src/main/webapp/js/lab/labDisplay.js'), 'utf8');
const macroStart = display.indexOf('    function dropFromInboxhubDirectly(');
const macroEnd = display.indexOf('    function closeLabAfterMacro(');
assert(macroStart >= 0 && macroEnd > macroStart, 'labDisplay.js macro notification helpers not found');
const macro = display.slice(macroStart, macroEnd);
const functions = form.slice(form.indexOf('    var page = 1;'));
const toolbar = list.slice(list.indexOf('<span class="ms-2 me-2" role="status">'), list.indexOf('<div class="inbox-table-responsive">'))
    .replace(/<fmt:message[^>]*\/>/g, 'label');

async function check() {
    const browser = await launchBrowser({chromePath: process.env.CHROME_PATH || process.env.CHROMIUM_PATH});
    try {
        const tab = await browser.newPage();
        const errors = [];
        tab.on('pageerror', error => errors.push(error.message));
        await tab.setContent(`<form id="inboxSearchForm"><input id="btnViewMode" name="viewMode" value="false"><input name="status" value="N">
            <input id="btnDoc" name="doc" type="checkbox" checked>
            <input id="btnLab" name="lab" type="checkbox" checked>
            <input id="btnHRM" name="hrm" type="checkbox" checked></form>
            <form id="lab"><input name="segmentID" value="202"><input name="labType" value="HL7"></form>
            <input id="totalDocsCount" value="45"><input id="totalLabsCount" value="205">
            <input id="totalHRMCount" value="45"><input id="totalResultsCount" value="295">
            <div id="inboxhubMode"></div><div id="ajaxErrorToast"></div>`);
        await loadInboxhubAssets(tab);
        await tab.evaluate(({toolbar, listScript}) => {
            window.inboxContextPath = '/carlos';
            window.listModeLabel = 'List Mode';
            window.previewModeLabel = 'Preview Mode';
            window.ShowSpin = window.HideSpin = () => {};
            window.bootstrap = {Toast: {getInstance() {}, getOrCreateInstance() { return {hide() {}, show() {}}; }}};
            window.BroadcastChannel = class {
                set onmessage(callback) { window.receive = callback; }
                postMessage(data) { window.notification = {data}; }
                close() {}
            };
            window.queue = [];
            window.opened = [];
            window.inits = 0;
            jQuery(document).on('init.dt', () => window.inits++);
            jQuery.ajax = options => {
                const xhr = {
                    params: new URLSearchParams(options.data),
                    number: Number(new URLSearchParams(options.data).get('page')),
                    totals: new URLSearchParams(options.data).get('refreshTotals'),
                    abort() { this.aborted = true; options.error(this, 'abort'); },
                    reply(html) { options.success(html, 'success', this); },
                    send(html, more = true) {
                        const counts = this.totals ? [totalDocsCount, totalLabsCount, totalHRMCount, totalResultsCount]
                            .map(field => field.value).join(',') : '';
                        this.reply(html + `<template data-inbox-page="${this.number}" data-has-more="${more}" data-totals="${counts}"></template>`);
                    },
                    fail() { options.error(this, 'error'); },
                };
                queue.push(xhr);
                return xhr;
            };
            window.row = (type, id) => {
                const key = type + '_' + id;
                return `<tr id="labdoc_${key}" data-lab-type="${type}" data-segment-id="${id}">
                    <td><input type="checkbox" name="flaggedLabs"></td><td><a onclick="opened.push('${key}')">${key}</a></td><td></td><td></td><td></td>
                    <td data-order="2026-01-01">2026</td><td></td><td></td><td></td><td></td></tr>`;
            };
            window.first = rows => `<div>${toolbar}<table id="inbox_table" data-start="inboxhub.list">
                <thead><tr><th><input type="checkbox" name="checkA"></th>${'<th>Test</th>'.repeat(9)}</tr></thead>
                <tbody id="inboxhubListModeTableBody">${rows}</tbody></table>`;
            window.ids = () => Array.from(document.querySelectorAll('#inbox_table tbody tr[id]'), tr => tr.id.slice(7));
            window.ack = (id, type) => dropAcknowledgedInboxhubItem(String(id), type, 1, []);
            window.last = () => queue.at(-1);
            window.more = () => document.getElementById('loadMoreInboxList').click();
            window.stopPage = () => document.getElementById('stopLoadingInboxList').click();
            window.tables = () => jQuery.fn.dataTable.settings.length;
        }, {toolbar});
        await tab.addScriptTag({path: path.resolve(__dirname, '../src/main/webapp/js/carlosPage.js')});
        await tab.addScriptTag({content: functions + macro + '\n' + listScript});
        assert.deepEqual(errors, []);
        const state = () => tab.evaluate(() => ({
            requests: queue.map(r => r.number), rows: ids(), opened,
            partial: !inboxListPartial.hidden, more: !loadMoreInboxList.hidden,
            busy: !stopLoadingInboxList.hidden, count: Number(inboxListProgressCount.textContent),
        }));

        await tab.evaluate(() => {
            fetchInboxhubData();
            last().send(first(row('HL7', 1) + row('DOC', 1) + row('HRM', 1)));
            jQuery('#inbox_table').DataTable().order([1, 'asc']).draw(false);
        });
        assert.deepEqual(await state(), {requests: [1], rows: ['DOC_1', 'HL7_1', 'HRM_1'], opened: [],
            partial: true, more: true, busy: false, count: 3});
        await tab.evaluate(() => {
            document.querySelectorAll('input[name="flaggedLabs"]').forEach(box => box.click());
            more();
        });
        const selection = () => tab.evaluate(() => {
            const header = document.querySelector('input[name="checkA"]');
            return [header.checked, header.indeterminate, document.querySelectorAll('input[name="flaggedLabs"]:checked').length];
        });
        assert.deepEqual(await selection(), [true, false, 3]);
        assert.equal((await state()).busy, true);
        await tab.evaluate(() => {
            stopPage();
            more();
            queue[1].send(row('DOC', 999));
            last().send(row('DOC', 2) + row('HRM', 2));
            toggleRapidReview(true);
            more();
            ack(1, 'HL7');
            ack(1, 'HL7'); // opener plus broadcast
            queue[3].send(row('HL7', 999));
        });
        assert.deepEqual(await selection(), [false, true, 2]);
        assert.deepEqual(await state(), {requests: [1, 2, 2, 3, 2], rows: ['DOC_1', 'DOC_2', 'HRM_1', 'HRM_2'],
            opened: ['HRM_1'], partial: true, more: false, busy: true, count: 4});
        await tab.evaluate(() => {
            last().send(row('DOC', 2) + row('HL7', 201) + row('HRM', 2));
            last().send(row('HL7', 202));
            ack(2, 'HRM'); // last loaded row
            last().fail();
            retryInboxhubPage();
            last().reply('<p>Session expired</p>');
            retryInboxhubPage();
            last().reply(row('DOC', 999) + '<template data-inbox-page="4" data-has-more="false"></template>');
            retryInboxhubPage();
            last().send(row('HRM', 41) + row('HL7', 202));
        });
        const merged = await state();
        assert.deepEqual(merged.requests.slice(5), [3, 3, 3, 3, 3]);
        assert.deepEqual(merged.rows, ['DOC_1', 'DOC_2', 'HL7_201', 'HL7_202', 'HRM_1', 'HRM_41']);
        assert.deepEqual(merged.opened, ['HRM_1', 'HRM_41']);
        assert.equal(await tab.evaluate(() => totalResultsCount.value), '293');

        // Stop a repair. A click must retry that window, not skip to the next one.
        await tab.evaluate(() => {
            ack(1, 'DOC');
            stopPage();
            more();
            last().send(row('DOC', 61));
            more();
            last().send(''); // an occupied page entirely hidden by permissions
        });
        assert.deepEqual((await state()).requests.slice(-3), [3, 3, 4]);
        assert.equal((await state()).more, true);
        await tab.evaluate(() => { more(); last().send('', false); });
        assert.equal((await state()).partial, false);
        assert.equal((await state()).more, false);

        // Replace an in-flight search, then alternate between list and preview, including
        // a first-page boundary repair and late callbacks after the old table was destroyed.
        await tab.evaluate(() => {
            fetchInboxhubData();
            const old = last();
            fetchInboxhubData();
            old.send(first(row('DOC', 999)));
            last().send(first(row('HRM', 3) + row('DOC', 4)));
            ack(3, 'HRM');
            last().send(first(row('DOC', 4) + row('HRM', 5)));
        });
        assert.deepEqual((await state()).rows, ['DOC_4', 'HRM_5']);
        assert.deepEqual((await state()).opened.slice(-1), ['HRM_5']);
        for (let i = 0; i < 3; i++) {
            const released = await tab.evaluate(i => {
                if (i === 1) ack(5, 'HRM');
                else more();
                const old = last();
                const table = document.getElementById('inbox_table');
                fetchInboxhubDataByMode({checked: true});
                old.send(first(row('HL7', 999)));
                old.fail();
                last().reply('<div id="inboxViewItems"></div><template data-inbox-has-more="false"></template>');
                return [old.aborted, tables(), jQuery.hasData(table), !!document.getElementById('inbox_table')];
            }, i);
            assert.deepEqual(released, [true, 0, false, false]);
            await tab.evaluate(() => {
                fetchInboxhubDataByMode({checked: false});
                last().send(first(row('HRM', 5) + row('DOC', 4)));
            });
            assert.deepEqual(await tab.evaluate(() => [tables(), inits, ids()]), [1, i + 3, ['DOC_4', 'HRM_5']]);
        }
        // The only visible row disappears. Even if both the boundary and the
        // next window are permission-filtered, no unbounded fetch chain starts.
        const waiting = await tab.evaluate(() => {
            fetchInboxhubData();
            last().send(first(row('DOC', 70)));
            const before = queue.length;
            ack(70, 'DOC');
            last().send(first(''));
            last().send('');
            return [queue.length - before, inboxReviewWaiting.hidden, loadMoreInboxList.hidden];
        });
        assert.deepEqual(waiting, [2, false, false]);
        await tab.evaluate(() => { more(); last().send(row('DOC', 110)); });
        assert.equal((await state()).opened.at(-1), 'DOC_110');

        // A macro acknowledges the top result and files its older neighbour. Exercise
        // both delivery orders, including a popup closing before its broadcast arrives.
        for (const top of [202, 402]) {
            const cleared = await tab.evaluate(top => {
                const labs = top => Array.from({length: 100}, (_, i) => row('HL7', top - i)).join('');
                fetchInboxhubData();
                last().send(first(labs(top)));
                document.querySelector('#lab input[name="segmentID"]').value = String(top);
                jQuery('#inbox_table').DataTable().order([1, 'desc']).draw(false);
                const before = opened.length;
                const total = Number(totalLabsCount.value);
                notifyInboxhubAfterMacro('lab', 2, {affectedVersionIds: [top - 1, top]});
                if (top === 402) removeInboxhubRow(String(top), 'HL7');
                receive(notification);
                receive(notification);
                last().send(first(labs(top - 2)));
                return {opened: opened.slice(before), rows: ids(), delta: total - Number(totalLabsCount.value)};
            }, top);
            assert.deepEqual(cleared.opened, ['HL7_' + (top - 2)]);
            assert.deepEqual(cleared.rows, Array.from({length: 100}, (_, i) => 'HL7_' + (top - 2 - i)));
            assert.equal(cleared.delta, 2);
        }

        // A cached popup supplies only the number of cleared routing rows. A
        // refresh must take precedence over advancing to an unknown successor.
        assert.deepEqual(await tab.evaluate(() => {
            const before = opened.length;
            let submits = 0;
            const submit = HTMLFormElement.prototype.submit;
            HTMLFormElement.prototype.submit = () => submits++;
            try {
                dropAcknowledgedInboxhubItem('400', 'HL7', 2, []);
                return [submits, opened.length - before];
            } finally {
                HTMLFormElement.prototype.submit = submit;
            }
        }), [1, 0]);

        // Exercise the independent OFFSET windows with real page sizes. Deliver two
        // more acknowledgements before the first repair returns and verify every ID.
        const result = await tab.evaluate(() => {
            toggleRapidReview(false);
            const sizes = {HL7: 100, DOC: 100, HRM: 100};
            const sources = Object.entries(sizes).map(([type, size]) => ({
                type, size, items: Array.from({length: size * 2 + 2}, (_, i) => i + 1),
            }));
            const render = number => sources.map(({type, size, items}) =>
                items.slice((number - 1) * size, number * size).map(id => row(type, id)).join('')).join('');
            fetchInboxhubData();
            last().send(first(render(1)));
            more();
            last().send(render(2));
            const repairs = [];
            for (const source of sources) {
                const id = source.items.shift();
                ack(id, source.type);
                repairs.push(last());
            }
            repairs[0].send(row('HRM', 999));
            repairs[1].fail();
            repairs[2].send(render(2));
            const boundary = ids();
            more();
            last().send(render(3));
            return {
                pages: repairs.map(r => r.number),
                sizes: repairs.map(r => Number(r.params.get('pageSize'))),
                shifted: ['HL7_201', 'DOC_201', 'HRM_201'].every(key => boundary.includes(key)),
                actual: ids().sort(),
                expected: sources.flatMap(({type, items}) => items.map(id => type + '_' + id)).sort(),
            };
        });
        assert.deepEqual(result.pages, [2, 2, 2]);
        assert.deepEqual(result.sizes, [100, 100, 100]);
        assert.equal(result.shifted, true);
        assert.deepEqual(result.actual, result.expected);

        // The toggle changes the scope of the stored totals. Only the current
        // first page replaces them. Neither Load More nor stale replies may do it.
        assert.deepEqual(await tab.evaluate(() => {
            const reply = (request, count) => request.reply(first(row('DOC', 1))
                + '<template data-inbox-page="1" data-has-more="true" data-totals="' + count + ',0,0,' + count + '"></template>');
            toggleAcknowledged(true);
            const stale = last();
            toggleAcknowledged(false);
            const fresh = last();
            reply(fresh, 100);
            reply(stale, 5);
            const restored = totalDocsCount.value;
            toggleAcknowledged(true);
            reply(last(), 5);
            more();
            return [fresh.totals, restored, totalDocsCount.value, totalResultsCount.value, last().totals];
        }), ['true', '100', '5', '5', null]);
        // Acknowledging a sixth document in another tab adds one result to
        // Acknowledged Today. It must never subtract from this query's badges.
        assert.deepEqual(await tab.evaluate(() => {
            const stale = last();
            receive({data: {segmentID: '6', labType: 'DOC', clearedCount: 1}});
            const refresh = last();
            const pending = totalDocsCount.value;
            stale.send(row('DOC', 99));
            const docs = Array.from({length: 6}, (_, i) => row('DOC', i + 1)).join('');
            refresh.reply(first(docs) + '<template data-inbox-page="1" data-has-more="true" data-totals="6,0,0,6"></template>');
            more();
            return [refresh.totals, pending, ids().length, totalDocsCount.value, totalResultsCount.value, last().totals];
        }), ['true', '5', 6, '6', '6', null]);
        await tab.evaluate(() => {
            toggleAcknowledged(false);
            last().reply(first(row('HL7', 1)) + '<template data-inbox-page="1" data-has-more="true" data-totals="20,100,20,140"></template>');
        });

        // The logged-in provider acknowledges a report that is still NEW for the
        // selected provider. Exercise both the broadcast and an eager opener.
        for (const [type, size] of [['HL7', 100], ['DOC', 100], ['HRM', 100]]) {
            for (const count of [0, 1]) {
                const restored = await tab.evaluate(({type, size, count}) => {
                    const results = Array.from({length: size}, (_, i) => row(type, i + 1)).join('');
                    searchProviderNo = 'A';
                    const field = document.createElement('input');
                    field.name = 'searchProviderNo';
                    field.value = 'B';
                    inboxSearchForm.appendChild(field);
                    fetchInboxhubData();
                    last().send(first(results));
                    legacyInboxhubRefreshPending = false;
                    const before = Number(totalResultsCount.value);
                    const submit = HTMLFormElement.prototype.submit;
                    let requested;
                    HTMLFormElement.prototype.submit = function() {
                        requested = new FormData(this).get('searchProviderNo');
                        fetchInboxhubData();
                        last().send(first(results));
                    };
                    try {
                        if (count) removeInboxhubRow('17', type);
                        receive({data: {segmentID: '17', labType: type, clearedCount: count,
                            retainedVersionIds: [], affectedVersionIds: [17]}});
                        return [requested, ids().length, ids().includes(type + '_17'), before - Number(totalResultsCount.value)];
                    } finally {
                        HTMLFormElement.prototype.submit = submit;
                        field.remove();
                    }
                }, {type, size, count});
                assert.deepEqual(restored, ['B', size, true, 0]);
            }
        }
        // The All view includes the just-reviewed row. Preserve the displayed
        // successor across a full refresh, with and without opener removal.
        for (const opener of [false, true]) {
            for (const split of [false, true]) {
                const result = await tab.evaluate(({opener, split}) => {
                    document.querySelector('[name="status"]').value = '';
                    fetchInboxhubData();
                    const labs = row('HL7', 1) + (split ? '' : row('HL7', 2)) + row('HL7', 3);
                    last().send(first(labs));
                    if (split) { more(); last().send(row('HL7', 2)); }
                    jQuery('#inbox_table').DataTable().order([1, 'asc']).draw(false);
                    toggleRapidReview(true);
                    const before = opened.length;
                    document.querySelector('#labdoc_HL7_1 a').click();
                    if (opener) removeInboxhubRow('1', 'HL7');
                    receive({data: {segmentID: '1', labType: 'HL7', clearedCount: 1,
                        retainedVersionIds: [], affectedVersionIds: [1]}});
                    last().reply(first(labs) + '<template data-inbox-page="1" data-has-more="true" data-totals="0,3,0,3"></template>');
                    const partial = opened.slice(before);
                    if (split) { more(); last().send(row('HL7', 2)); }
                    return {partial, sequence: opened.slice(before)};
                }, {opener, split});
                if (split) assert.deepEqual(result.partial, ['HL7_1']);
                assert.deepEqual(result.sequence, ['HL7_1', 'HL7_2']);
            }
        }

        // In All, a full reload of three previously loaded windows must not
        // mistake rows from an earlier page for a shifted successor.
        assert.deepEqual(await tab.evaluate(() => {
            const labs = start => Array.from({length: 100}, (_, i) => row('HL7', start + i)).join('');
            fetchInboxhubData();
            last().send(first(labs(1100)));
            more(); last().send(labs(1200));
            more(); last().send(labs(1300));
            jQuery('#inbox_table').DataTable().order([1, 'asc']).draw(false);
            const before = opened.length;
            document.querySelector('#labdoc_HL7_1399 a').click();
            removeInboxhubRow('1399', 'HL7');
            receive({data: {segmentID: '1399', labType: 'HL7', clearedCount: 1,
                retainedVersionIds: [], affectedVersionIds: [1399]}});
            last().send(first(labs(1100)));
            more(); last().send(labs(1200));
            const second = opened.slice(before);
            more(); last().send(labs(1300));
            const third = opened.slice(before);
            more(); last().send(labs(1400));
            return [second, third, opened.slice(before)];
        }), [['HL7_1399'], ['HL7_1399'], ['HL7_1399', 'HL7_1400']]);

        // Toggling status while narrowed to Documents produces document-only
        // totals. Widening back to All must restore counts for the other types.
        assert.deepEqual(await tab.evaluate(() => {
            toggleRapidReview(false);
            document.querySelector('[name="status"]').value = 'N';
            const docs = row('DOC', 1) + row('DOC', 2);
            const labs = row('HL7', 1) + row('HL7', 2) + row('HL7', 3);
            const reply = (rows, totals) => last().reply(first(rows)
                + '<template data-inbox-page="1" data-has-more="true" data-totals="' + totals + '"></template>');
            filterByType('DOC');
            reply(docs, '2,0,0,2');
            toggleAcknowledged(true);
            reply(row('DOC', 3), '1,0,0,1');
            toggleAcknowledged(false);
            reply(docs, '2,0,0,2');
            const before = totalLabsCount.value;
            btnLab.checked = true; // Unsaved edit does not change the snapshot.
            filterByType('HL7');
            const labRefresh = last().totals;
            reply(labs, '0,3,0,3');
            const labsOnly = totalLabsCount.value;
            filterByType('ALL');
            const refresh = last().totals;
            reply(docs + labs, '2,3,0,5');
            more();
            return [before, labRefresh, labsOnly, refresh, totalDocsCount.value, totalLabsCount.value, totalResultsCount.value, last().totals];
        }), ['0', 'true', '3', 'true', '2', '3', '5', null]);
        // The sidebar's patient filter is independent of the badge. Switching
        // from Labs to Documents overrides only the type, preserving patient 42.
        assert.deepEqual(await tab.evaluate(() => {
            filter = '&demographicFilter=42&typeFilter=lab';
            filterByType('DOC');
            const doc = last().params;
            last().reply(first(row('DOC', 7)) + '<template data-inbox-page="1" data-has-more="true" data-totals="2,0,0,2"></template>');
            filterByType('ALL');
            const all = last().params;
            return [doc.get('demographicFilter'), doc.get('typeFilter'), doc.has('doc'), doc.has('lab'),
                all.get('demographicFilter'), all.get('typeFilter')];
        }), ['42', 'all', true, false, '42', 'all']);

        // A form edit made before preview must refresh the counts on returning
        // to list. A second round-trip with no edits can reuse them.
        assert.deepEqual(await tab.evaluate(() => {
            filter = '';
            filterByType('DOC');
            last().reply(first(row('DOC', 1)) + '<template data-inbox-page="1" data-has-more="true" data-totals="2,0,0,2"></template>');
            btnLab.checked = true;
            const roundTrip = () => {
                fetchInboxhubDataByMode({checked: true});
                last().reply('<div id="inboxViewItems"></div><template data-inbox-has-more="false"></template>');
                fetchInboxhubDataByMode({checked: false});
            };
            roundTrip();
            const edited = last().totals;
            const labs = row('HL7', 1) + row('HL7', 2) + row('HL7', 3);
            last().reply(first(labs) + '<template data-inbox-page="1" data-has-more="true" data-totals="2,3,0,5"></template>');
            roundTrip();
            const unchanged = last().totals;
            last().send(first(labs));
            return [edited, unchanged, totalLabsCount.value, totalResultsCount.value, ids().length];
        }), ['true', null, '3', '5', 3]);
        // A badge must not turn a patient selected by name into a type-specific
        // category. A direct click on that patient's Documents link is different.
        for (const category of ['all', 'doc']) {
            const requests = await tab.evaluate(category => {
                filter = '&demographicFilter=42&typeFilter=' + category;
                filterByType('DOC');
                last().send(first(row('DOC', 7)));
                btnLab.checked = true;
                const scope = () => {
                    const params = last().params;
                    return [params.get('demographicFilter'), params.get('typeFilter'),
                        params.has('doc'), params.has('lab'), activeTypeFilter];
                };
                fetchInboxhubDataByMode({checked: true});
                const preview = scope();
                last().reply('<div id="inboxViewItems"></div><template data-inbox-has-more="false"></template>');
                fetchInboxhubDataByMode({checked: false});
                last().send(first(row('DOC', 7) + (category === 'all' ? row('HL7', 8) : '')));
                return [preview, scope()];
            }, category);
            const expected = ['42', category, true, true, null];
            assert.deepEqual(requests, [expected, expected]);
        }

        // An existing patient category cannot override a manually edited type
        // selection when a view switch applies the new form values.
        assert.deepEqual(await tab.evaluate(() => {
            filter = '&demographicFilter=42&typeFilter=lab';
            btnLab.checked = false;
            fetchInboxhubDataByMode({checked: true});
            const params = last().params;
            return [params.get('demographicFilter'), params.get('typeFilter'), params.has('lab')];
        }), ['42', 'all', false]);
        assert.deepEqual(errors, []);
    } finally {
        await browser.close();
    }
}
check().catch(error => { console.error(error); process.exitCode = 1; });
