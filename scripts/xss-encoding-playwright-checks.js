#!/usr/bin/env node
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

const assert = require('node:assert/strict');
const h = require('./lib/playwright-harness');
const { csrfToken } = require('./lib/front-door-checks');
const { runWorkflow } = require('./lib/workflow-session');
const { noteAddress } = require('./lib/chart-note-addresses');

const punctuation = "Notes: O'Brien & \"Sons\" <North>";
const scriptText = "O'Brien \\ files\r\n2026";

function withQuery(route, query) {
    const search = new URLSearchParams(query).toString();
    return search ? route + '?' + search : route;
}

async function fetchFragment(session, route, query) {
    const url = h.appUrl(session.config.baseUrl, withQuery(route, query));
    const response = await session.context.request.get(url, { maxRedirects: 0 });
    assert.equal(response.status(), 200, route);
    return response.text();
}

/** A new note opens by POST only. */
async function newNoteFragment(session, fields) {
    const token = await csrfToken(session.schedule, session.config.baseUrl);
    const response = await session.context.request.post(h.appUrl(session.config.baseUrl, noteAddress('edit')), {
        form: { ...fields, ajax: 'true', note_edit: 'new', 'CSRF-TOKEN': token }, maxRedirects: 0,
    });
    assert.equal(response.status(), 200, 'a new note');
    return response.text();
}

async function readFragment(page, markup, { selector, property }) {
    return page.evaluate(({ markup, selector, property }) => {
        const fragment = new DOMParser().parseFromString(markup, 'text/html');
        return [...fragment.querySelectorAll(selector)].map(element => element[property]);
    }, { markup, selector, property });
}

async function workflow(session) {
    const { config, context, patient, provider, schedule, sql } = session;
    await session.step('the close window script preserves quotes, backslashes and newlines', async () => {
        const page = await context.newPage();
        try {
            // Since #7276 parentAjaxId is local to a DOMContentLoaded handler that hands it to
            // opener.reloadNav, so a stub opener records the value the page decoded.
            await page.addInitScript(() => {
                window.close = () => {};
                window.__reloadNavCalls = [];
                const opener = {
                    closed: false,
                    reloadNav: (id) => { window.__reloadNavCalls.push(id); },
                    location: { reload: () => { window.__reloadNavCalls.push(null); } },
                    focus: () => {},
                };
                Object.defineProperty(window, 'opener', { configurable: true, get: () => opener, set: () => {} });
            });
            await h.gotoApp(page, config.baseUrl, '/tickler/ViewTicklerSuggestedText');
            const action = h.appUrl(config.baseUrl, '/tickler/EditTicklerTextSuggest');
            const fields = {
                'CSRF-TOKEN': await csrfToken(schedule, config.baseUrl),
                activeText: '0', inactiveText: '0', parentAjaxId: scriptText,
            };
            const [response] = await Promise.all([
                page.waitForResponse(result => result.url() === action && result.request().method() === 'POST'),
                page.evaluate(({ action, fields }) => {
                    const form = document.createElement('form');
                    form.method = 'POST';
                    form.action = action;
                    for (const [name, value] of Object.entries(fields)) {
                        const input = document.createElement('input');
                        input.type = 'hidden';
                        input.name = name;
                        input.value = value;
                        form.append(input);
                    }
                    document.body.append(form);
                    form.submit();
                }, { action, fields }),
            ]);
            assert.equal(response.status(), 200);
            await page.waitForURL(action, { waitUntil: 'domcontentloaded' });
            await page.waitForFunction(() => window.__reloadNavCalls.length > 0, null, { timeout: 10000 });
            assert.deepEqual(await page.evaluate(() => window.__reloadNavCalls), [scriptText]);
        } finally {
            await page.close();
        }
    });

    await session.step('the form selector preserves both saved selection values', async () => {
        const markup = await fetchFragment(session, '/form/setupSelect', {
            savedAddSelection: punctuation, savedDeleteSelection: punctuation,
        });
        assert.deepEqual(await readFragment(schedule, markup, {
            selector: '#savedAddSelection, #savedDeleteSelection', property: 'value',
        }), [punctuation, punctuation]);
    });

    await session.step('the health care team preserves its view class and detached body id', async () => {
        const manage = await fetchFragment(session, '/demographic/ViewManageHealthCareTeam', {
            demographicNo: patient, view: punctuation,
        });
        assert.deepEqual(await readFragment(schedule, manage, {
            selector: '#listHealthCareTeam, #addEditHealthCareTeam', property: 'className',
        }), [punctuation + 'View', punctuation + 'View']);
        const display = await fetchFragment(session, '/demographic/ViewDisplayHealthCareTeam', {
            demographicNo: patient, view: 'detached',
        });
        assert.deepEqual(await readFragment(schedule, display, {
            selector: 'body', property: 'id',
        }), ['detachedView']);
    });

    await session.step('the note panel preserves the identifier through its attributes', async () => {
        const markup = await newNoteFragment(session, {
            demographicNo: patient, providerNo: provider, newNoteIdx: punctuation,
        });
        const ids = await readFragment(schedule, markup, { selector: '[id]', property: 'id' });
        assert.ok(ids.includes('summary' + punctuation));
        assert.ok(ids.includes('observation' + punctuation));
        assert.ok(ids.includes('encType' + punctuation));
    });

    await session.step('the notes view renders a missing translation as literal text', async () => {
        const markup = await fetchFragment(session, '/CaseManagementViewListNotes', {
            demographicNo: patient, providerNo: provider,
            issue_code: 'SocHistory', title: punctuation, cmd: 'divR1I1', hc: '996633',
        });
        const labels = await readFragment(schedule, markup, { selector: 'a', property: 'textContent' });
        assert.ok(labels.some(label => label.includes(punctuation)), 'The localized panel title was missing');
    });

    await session.step('the prescription header reads sex and age as literal text', async () => {
        const markup = await fetchFragment(session, '/rx/ViewTopLinks', {
            demographicNo: patient, sex: punctuation, age: '90 & <100',
        });
        const values = await readFragment(schedule, markup, { selector: '#topLinkCenterColumn span', property: 'textContent' });
        assert.ok(values.some(value => value.trim() === punctuation));
        assert.ok(values.some(value => value.trim() === '90 & <100'));
    });

    await session.step('the stored preference option preserves its label and submitted value', async () => {
        const group = `O'Brien & ${session.marker.slice(-8)}`;
        const groupId = Number(h.insertId(sql, 'INSERT INTO eform_groups (group_name) VALUES (?)', 'eForm group', [group]));
        session.cleanup(() => {
            sql.execute('DELETE FROM eform_groups WHERE id = ? AND group_name = ?', [groupId, group]);
            assert.equal(sql.value('SELECT COUNT(*) FROM eform_groups WHERE id = ?', [groupId]), '0');
        });
        const markup = await fetchFragment(session, '/provider/ViewProviderPreference');
        const selector = 'select[name="favourite_eform_group"] option';
        const labels = await readFragment(schedule, markup, { selector, property: 'textContent' });
        const values = await readFragment(schedule, markup, { selector, property: 'value' });
        assert.equal(labels.filter(label => label === group).length, 1);
        assert.equal(values[labels.indexOf(group)], group);
    });
}

if (require.main === module) {
    runWorkflow('xss-encoding', workflow, { openPatient: true, openMaster: false });
}
