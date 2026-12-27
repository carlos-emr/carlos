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
