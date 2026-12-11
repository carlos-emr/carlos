/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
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
