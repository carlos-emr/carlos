/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const reader = require('../src/main/webapp/share/javascript/carlosPhoneInput.js');
const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/library/eforms/faxControl.js'), 'utf8');
for (const handler of ['AddOtherFax', 'AddOtherFaxProvider']) {
    test(handler + ' reads its selected source and refuses a flagged recipient before copying it', () => {
        const input = {value: '', dispatchEvent() {}};
        const select = {options: [], value: '', dispatchEvent() {}, add(option) {this.options.push(option);}};
        const document = {forms: [{}], addEventListener() {},
            getElementById: id => ({otherFaxInput: input, otherFaxSelect: select})[id]};
        const reads = [];
        const phone = {read(value, kind) {reads.push([value, kind]); return reader.read(value, kind);},
            messageText() { return 'Invalid'; }};
        const context = {document, window: {carlosPhoneInput: phone, alert() {}}, carlosPhoneInput: phone, alert() {},
            Event, Option: class {constructor(text, value) {this.value = value;}}};
        vm.runInNewContext(source, context);
        const field = handler === 'AddOtherFax' ? input : select;
        field.value = '555-0101';
        context.window[handler]();
        assert.deepEqual(reads, [['555-0101', 'fax']]);
        assert.equal(select.options.length, 0);
        if (field === select) assert.equal(input.value, '');
        field.value = '(604) 555-0101 ext. 22';
        context.window[handler]();
        assert.equal(field === input ? select.value : input.value, '604-555-0101 ext. 22');
    });
}

for (const handler of ['AddOtherFax', 'AddOtherFaxProvider']) {
    test(handler + ' keeps the chosen text and its source when the phone script fails to load', () => {
        const raw = '  (604) 555-0101 x22  ';
        const listeners = {};
        function dispatchEvent(event) {listeners[event.type]?.({target: this, isTrusted: false});}
        class Option {
            constructor(text, value) {this.textContent = text; this.value = value;}
            getAttribute() {return null;}
        }
        const input = {id: 'otherFaxInput', value: '', dispatchEvent};
        const select = {id: 'otherFaxSelect', options: [], selectedIndex: 0, dispatchEvent,
            add(option) {this.options.push(option);}};
        const document = {forms: [{}], addEventListener(type, listener) {listeners[type] = listener;},
            getElementById: id => ({otherFaxInput: input, otherFaxSelect: select})[id]};
        const context = {window: {}, document, Option, Event};
        vm.runInNewContext(source, context);
        const typed = handler === 'AddOtherFax';
        if (typed) {
            input.value = raw;
            listeners.input({target: input, isTrusted: true});
        } else {
            select.add(new Option('Preset', raw));
            select.value = raw;
        }
        assert.equal(context.window[handler](), false);
        assert.equal(input.value, raw);
        assert.equal(select.options[0].value, raw);
        const chosen = context.window.carlosEformFax.recipient();
        assert.equal(chosen.fax, raw);
        assert.equal(chosen.name, typed ? '' : 'Preset');
        assert.equal(Boolean(chosen.manual), typed);
    });
}
