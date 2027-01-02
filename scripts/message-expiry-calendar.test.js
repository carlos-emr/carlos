/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';

// The System Message and Facility Message editors' Expiry Day calendar (calendar/oscarCalendarPopup?type=caisi).
// Picking a day runs the popup's typeCaisiDate with the opener form and field names the editor's calendar link
// gives it. Without those names on the editors' forms the pick writes nothing.

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const read = file => fs.readFileSync(path.join(__dirname, '..', file), 'utf8');
const popupScript = read('src/main/webapp/js/calendar/carlosCalendarPopup.js');

/** The editor's form name, its field names and the names its calendar link passes to the popup. */
function editor(file) {
    const jsp = read(file);
    const formStart = jsp.indexOf('<form');
    const form = jsp.slice(formStart, jsp.indexOf('</form>', formStart));
    const tag = form.slice(0, form.indexOf('>'));
    const link = /openerForm=([A-Za-z]+)&amp;openerElement=([A-Za-z_.]+)/.exec(form);
    assert.ok(link, `${file} has no calendar link`);
    return {
        formName: (/\bname="([^"]+)"/.exec(tag) || [])[1],
        fields: [...form.matchAll(/<(?:input|select|textarea)\b[^>]*\bname="([^"]+)"/g)].map(m => m[1]),
        openerForm: link[1],
        openerElement: link[2],
    };
}

/** A page holding one form, the way a browser exposes it: by name on document and in document.forms. */
function openerPage({ formName, fields }) {
    const elements = fields.map(name => ({ name, value: '' }));
    const form = { name: formName, elements: { namedItem: name => elements.find(el => el.name === name) || null } };
    for (const el of elements) form.elements[el.name] = el;
    const document = {
        forms: { namedItem: name => (formName && name === formName ? form : null) },
        getElementsByName: name => elements.filter(el => el.name === name),
    };
    if (formName) document[formName] = form;
    return { document, field: name => elements.find(el => el.name === name) };
}

/** Picks 5 October 2026 in a popup opened by the given page. */
function pick(page, openerForm, openerElement, closedOpener = false) {
    let closed = 0;
    let starter = null;
    const actions = {};
    const opener = closedOpener ? null : { closed: false, document: page.document };
    const carlosPage = {
        opener: () => opener,
        start(name, fn) { if (name === 'calendar.popup') starter = fn; },
        on(type, map) { actions[type] = Object.assign(actions[type] || {}, map); },
    };
    const windowObj = { close() { closed++; }, focus() {} };
    vm.runInNewContext(popupScript, { carlosPage, window: windowObj });
    assert.ok(starter, 'calendar.popup starter not registered');
    starter({ dataset: { type: 'caisi', openerForm, openerElement, year: '2026', month: '10' } });
    actions.click['calendar.popup.pick']({ dataset: { day: '5' } }, { preventDefault() {} });
    return closed;
}

test('a form found only by its field name still gets the date', () => {
    const page = openerPage({ formName: undefined, fields: ['system_message.expiry_day'] });
    assert.equal(pick(page, 'systemMessageForm', 'system_message.expiry_day'), 1);
    assert.equal(page.field('system_message.expiry_day').value, '2026-10-5');
});

test('a pick whose form and field are not on the page writes nothing and still closes the popup', () => {
    const page = openerPage({ formName: 'otherForm', fields: ['other.field'] });
    assert.equal(pick(page, 'missingForm', 'missing.field'), 1);
    assert.equal(page.field('other.field').value, '');
});

test('a pick after the editor window closed just closes the popup', () => {
    assert.equal(pick(openerPage({ formName: 'systemMessageForm', fields: [] }), 'systemMessageForm',
        'system_message.expiry_day', true), 1);
});
