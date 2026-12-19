/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';
/** Offline conformance test for inert installed layouts, including alternate history layouts. */
const { chromium } = require('playwright');
const { createHash } = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const runtime = path.resolve(__dirname, '../src/main/webapp/js/native-forms');

function packages(roots) {
    const result = new Map();
    for (const root of roots) {
        for (const entry of fs.readdirSync(root, {withFileTypes: true})) {
            if (!entry.isDirectory() || entry.name === '.git') continue;
            const dir = path.join(root, entry.name);
            const manifest = JSON.parse(fs.readFileSync(path.join(dir, 'manifest.json')));
            assert.equal(manifest.id, entry.name);
            assert(!result.has(entry.name), 'Duplicate package');
            const layouts = [];
            const pictures = {};
            let scoring;
            for (const [name, hash] of Object.entries(manifest.sha256)) {
                assert(/^(LICENSE\.md|form\.json|assets\/[A-Za-z0-9][A-Za-z0-9_.-]*\.(json|png|pdf))$/.test(name));
                const file = path.join(dir, name);
                assert(fs.lstatSync(file).isFile());
                const bytes = fs.readFileSync(file);
                assert.equal(createHash('sha256').update(bytes).digest('hex'), hash, file);
                if (name.endsWith('.png')) pictures[name] = 'data:image/png;base64,' + bytes.toString('base64');
                if (!name.endsWith('.json')) continue;
                const doc = JSON.parse(bytes);
                if (name === 'assets/scoring.json') scoring = doc;
                if (doc.fields && doc.pages && doc.profile) layouts.push({name, doc});
            }
            assert(layouts.some(layout => layout.name === 'form.json' && layout.doc.id === manifest.id));
            result.set(entry.name, {layouts, pictures, scoring});
        }
    }
    assert(result.size, 'Supply one or more installed package directories');
    return result;
}

async function run() {
    const inputs = packages(process.argv.slice(2));
    const browser = await chromium.launch(process.env.CHROMIUM ? {executablePath: process.env.CHROMIUM} : {});
    try {
        const page = await browser.newPage({offline: true, viewport: {width: 1280, height: 900}});
        const errors = [];
        page.on('pageerror', error => errors.push(error.message));
        page.on('request', req => { if (!req.url().startsWith('data:')) errors.push('External request'); });
        await page.setContent('<!doctype html><html lang="en"><body><div id="brand"></div><nav id="pages"></nav>' +
            '<aside id="warnings"></aside><main id="sheet"></main></body></html>');
        await page.addStyleTag({path: path.join(runtime, '../../css/native-forms/screen.css')});
        for (const file of ['definition.js', 'view.js']) await page.addScriptTag({path: path.join(runtime, file)});
        for (const [id, {layouts, pictures, scoring}] of inputs) {
            for (const {name, doc} of layouts) {
                try {
                    const result = await page.evaluate(async ({definition, images, scoring}) => {
                        const model = {...Definition.load(definition), images, context: {name: 'Synthetic case', age: '2', scoring}};
                        const view = new FormView(model, {
                            reset(keys) {
                                if (!model.resets.has(keys)) throw new Error('Unknown reset');
                                for (const key of keys) view.inputs.get(key).checked = false;
                            }
                        });
                        const values = Object.create(null);
                        const chosen = new Set();
                        for (const [key, field] of model.fields) {
                            switch (field.type) {
                                case 'select': values[key] = field.options.at(-1)[0]; break;
                                case 'radio':
                                case 'checkbox':
                                    values[key] = !field.group || !chosen.has(field.group);
                                    chosen.add(field.group);
                                    break;
                                default: values[key] = field.valueType === 'decimal' ? '12.0' : 'A<&"é';
                            }
                        }
                        for (const readOnly of [true, false]) {
                            view.build(readOnly);
                            view.refresh(values);
                            view.warnings([], new Set());
                            if (view.inputs.size !== model.fields.size) throw new Error('Lost input');
                            for (const [key, node] of view.inputs) {
                                if (view.read(key) !== values[key]) throw new Error('Round trip ' + key);
                                if (!node.isConnected || (readOnly && !node.disabled)) throw new Error('State ' + key);
                            }
                            for (let index = 0; index < view.panels.length; index++) {
                                view.select(index);
                                if (view.panels[index].hidden) throw new Error('Panel navigation');
                            }
                            view.select(-1);
                            await Promise.all([...document.images].map(image => image.decode()));
                            if (!view.readOnly) {
                                for (const [button, keys] of view.resets) {
                                    button.click();
                                    if (keys.some(key => view.read(key))) throw new Error('Reset failed');
                                }
                                view.refresh(values);
                            }
                            view.beforePrint();
                            view.afterPrint();
                        }
                        return {pages: view.panels.length, fields: view.inputs.size, readOnly: view.readOnly};
                    }, {definition: doc, images: pictures, scoring});
                    console.log(JSON.stringify({id, name, ...result}));
                } catch (error) {
                    errors.push(id + '/' + name + ' ' + error.message.slice(0, 240));
                }
            }
        }
        assert.deepEqual(errors, []);
    } finally {
        await browser.close();
    }
}
run().catch(error => { console.error(error); process.exitCode = 1; });
