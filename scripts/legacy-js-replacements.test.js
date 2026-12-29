/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const colourPicker = require('../src/main/webapp/share/javascript/carlos-colour-picker.js');
const tooltip = require('../src/main/webapp/share/javascript/carlos-tooltip.js');
const hoverLayer = require('../src/main/webapp/share/javascript/carlos-hover-layer.js');
const { hasCssDeclaration } = require('./popup-opener-colour-picker-playwright-checks.js');

const WEBAPP = path.join(__dirname, '../src/main/webapp');

function createTestDocument() {
    const docListeners = new Map();
    const winListeners = new Map();

    function makeElement(tagName) {
        const attrs = new Map();
        const listeners = new Map();
        const el = {
            tagName: String(tagName).toUpperCase(),
            nodeType: 1,
            id: '',
            className: '',
            type: 'text',
            value: '',
            hidden: false,
            style: {},
            children: [],
            parentNode: null,
            ownerDocument: null,
            _textContent: '',
            get firstChild() { return this.children[0] || null; },
            get textContent() {
                if (this.children.length === 0) return this._textContent;
                return this.children.map((c) => c.textContent).join('');
            },
            set textContent(v) {
                this.children = [];
                this._textContent = String(v == null ? '' : v);
            },
            appendChild(child) {
                child.parentNode = this;
                this.children.push(child);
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
            setAttribute(name, value) {
                attrs.set(name, String(value));
                if (name === 'id') this.id = String(value);
            },
            getAttribute(name) { return attrs.has(name) ? attrs.get(name) : null; },
            removeAttribute(name) { attrs.delete(name); },
            addEventListener(type, fn) {
                if (!listeners.has(type)) listeners.set(type, []);
                listeners.get(type).push(fn);
            },
            dispatch(type, event = {}) {
                const fns = listeners.get(type) || [];
                for (const fn of fns) fn({ target: this, ...event });
            },
            contains(other) {
                let cur = other;
                while (cur) {
                    if (cur === this) return true;
                    cur = cur.parentNode;
                }
                return false;
            },
            closest(selector) {
                const attrNames = [...selector.matchAll(/\[([^\]=]+)\]/g)].map((m) => m[1]);
                let cur = this;
                while (cur && cur.nodeType === 1) {
                    if (attrNames.some((attr) => cur.getAttribute(attr) !== null)) return cur;
                    cur = cur.parentNode;
                }
                return null;
            },
            querySelector(selector) {
                const cls = selector.startsWith('.') ? selector.slice(1) : null;
                for (const child of this.children) {
                    if (cls && child.className === cls) return child;
                    if (child.querySelector) {
                        const hit = child.querySelector(selector);
                        if (hit) return hit;
                    }
                }
                return null;
            },
            getBoundingClientRect() {
                return { left: 40, top: 50, bottom: 70, width: 200, height: 60 };
            },
        };
        return el;
    }

    const head = makeElement('head');
    const body = makeElement('body');

    function walk(root, predicate, out = []) {
        for (const child of root.children) {
            if (predicate(child)) out.push(child);
            if (child.children) walk(child, predicate, out);
        }
        return out;
    }

    const doc = {
        readyState: 'complete',
        head,
        body,
        createElement(tag) {
            const el = makeElement(tag);
            el.ownerDocument = doc;
            return el;
        },
        createTextNode(text) {
            return { nodeType: 3, textContent: String(text), parentNode: null };
        },
        getElementById(id) {
            return walk(head, (n) => n.id === id)[0] || walk(body, (n) => n.id === id)[0] || null;
        },
        querySelectorAll(sel) {
            if (sel === '[id="object1"]') {
                return walk(body, (n) => n.id === 'object1');
            }
            return [];
        },
        addEventListener(type, fn) {
            if (!docListeners.has(type)) docListeners.set(type, []);
            docListeners.get(type).push(fn);
        },
        dispatch(type, event = {}) {
            for (const fn of docListeners.get(type) || []) fn(event);
        },
    };
    const win = {
        innerWidth: 800,
        innerHeight: 600,
        addEventListener(type, fn) {
            if (!winListeners.has(type)) winListeners.set(type, []);
            winListeners.get(type).push(fn);
        },
        dispatch(type, event = {}) {
            for (const fn of winListeners.get(type) || []) fn(event);
        },
    };
    doc.defaultView = win;
    head.ownerDocument = doc;
    body.ownerDocument = doc;
    return { doc, win, makeElement };
}

test('retired legacy JS and helper assets are deleted and no JSP references them', () => {
    const retired = [
        'share/javascript/picker.js',
        'admin/picker.html',
        'share/javascript/screen.js',
        'share/javascript/boxover.js',
        'share/javascript/mouseover.js',
        'share/javascript/nifty.js',
        'share/css/niftyCorners.css',
        'share/css/niftyPrint.css',
    ];
    for (const rel of retired) {
        assert.equal(fs.existsSync(path.join(WEBAPP, rel)), false, `${rel} must be removed`);
    }

    const pattern = /(?:\/picker\.js|admin\/picker\.html|\bTCP\.popup|\/screen\.js|\/boxover\.js|\bdata-boxover\b|\/mouseover\.js|\/nifty\.js|\/niftyCorners\.css|\/niftyPrint\.css|\bNiftyCheck\s*\(|\bRounded\s*\()/;
    const offenders = [];
    const scan = (dir) => {
        for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
            const full = path.join(dir, entry.name);
            if (entry.isDirectory()) {
                scan(full);
            } else if (/\.(?:jspf?|js)$/.test(entry.name)) {
                const text = fs.readFileSync(full, 'utf8');
                text.split('\n').forEach((line, index) => {
                    if (!line.includes('<%--') && pattern.test(line)) {
                        offenders.push(`${path.relative(WEBAPP, full)}:${index + 1}`);
                    }
                });
            }
        }
    };
    scan(path.join(WEBAPP, 'WEB-INF/jsp'));
    assert.deepEqual(offenders, []);
});

test('all new CARLOS replacement scripts carry AGPL-3.0-or-later headers', () => {
    const replacements = [
        'share/javascript/carlos-colour-picker.js',
        'share/javascript/carlos-tooltip.js',
        'share/javascript/carlos-hover-layer.js',
    ];
    for (const rel of replacements) {
        const text = fs.readFileSync(path.join(WEBAPP, rel), 'utf8');
        assert.match(text, /SPDX-License-Identifier:\s*AGPL-3\.0-or-later/, rel);
        assert.match(text, /Copyright \(c\) 2026 CARLOS Contributors/, rel);
    }
});

test('CarlosColourPicker binds text and hidden fields without overwriting empty or legacy named values', () => {
    const { makeElement } = createTestDocument();
    const swatch = makeElement('input');
    swatch.type = 'color';
    const field = makeElement('input');
    field.type = 'text';
    field.value = 'ivory';
    const preview = makeElement('div');
    const seen = [];

    colourPicker.bind({
        swatch,
        field,
        preview,
        fallbackSwatch: '#ffffff',
        fallbackPreview: 'white',
        onChange: (val) => seen.push(val),
    });

    assert.equal(field.value, 'ivory', 'named legacy colour stays untouched on open');
    assert.equal(swatch.value, '#ffffff');
    assert.equal(preview.style.backgroundColor, 'ivory');

    swatch.value = '#1a2b3c';
    swatch.dispatch('input');
    assert.equal(field.value, '#1A2B3C');
    assert.equal(preview.style.backgroundColor, '#1A2B3C');
    assert.deepEqual(seen, ['#1A2B3C']);

    field.value = '#0dC';
    field.dispatch('input');
    assert.equal(swatch.value, '#00ddcc');
    assert.equal(preview.style.backgroundColor, '#0DC');

    field.value = '';
    field.dispatch('change');
    assert.equal(swatch.value, '#ffffff');
    assert.equal(preview.style.backgroundColor, 'white');
});

test('CarlosTooltip delegates hover, focus, warnings, viewport clamping, and Escape dismissal without HTML parsing', () => {
    const { doc, win } = createTestDocument();
    tooltip.install(doc, win);

    const trigger = doc.createElement('p');
    trigger.setAttribute('data-carlos-tooltip-header', 'A1C');
    trigger.setAttribute('data-carlos-tooltip-warnings', 'Overdue\nReview <b>now</b>');
    trigger.setAttribute('data-carlos-tooltip-body', 'Target <= 7.0%\n<img src=x onerror=alert(1)>');
    doc.body.appendChild(trigger);

    doc.dispatch('mouseover', { target: trigger, clientX: 780, clientY: 590 });
    const tip = tooltip.getTooltipElement();
    assert.equal(tip.hidden, false);
    assert.equal(tip.querySelector('.carlos-tooltip-header').textContent, 'A1C');

    const body = tip.querySelector('.carlos-tooltip-body');
    const warnings = body.children.filter((c) => c.className === 'carlos-tooltip-warning');
    assert.equal(warnings.length, 2);
    assert.equal(warnings[0].textContent, 'Overdue');
    assert.equal(warnings[1].textContent, 'Review <b>now</b>');
    assert.equal(warnings[1].children.length, 0);

    // Clamped inside 800x600 viewport rather than overflowing right/bottom.
    assert.ok(parseInt(tip.style.left, 10) <= 800 - 200);
    assert.ok(parseInt(tip.style.top, 10) <= 600 - 60);

    doc.dispatch('keydown', { key: 'Escape' });
    assert.equal(tip.hidden, true);
    assert.equal(trigger.getAttribute('aria-describedby'), null);

    // Empty tooltip attributes must not display an empty box.
    const empty = doc.createElement('p');
    empty.setAttribute('data-carlos-tooltip-header', '   ');
    doc.body.appendChild(empty);
    assert.equal(tooltip.show(empty, { clientX: 20, clientY: 20 }, doc, win), false);
    assert.equal(tip.hidden, true);
});

test('CarlosHoverLayer replaces mouseover.js safely with entity decoding, px units, and legacy placeholder hiding', () => {
    const { doc, win } = createTestDocument();
    const legacy = doc.createElement('div');
    legacy.id = 'object1';
    doc.body.appendChild(legacy);

    hoverLayer.install(doc, win);
    assert.equal(legacy.hidden, true);
    assert.equal(legacy.style.display, 'none');
    assert.equal(legacy.getAttribute('aria-hidden'), 'true');

    doc.dispatch('mousemove', { clientX: 760, clientY: 570 });
    assert.equal(
        hoverLayer.popLayer('&copy; Leslie Rourke — Obs&#X142;uga <img src=x onerror=alert(1)>', doc, win),
        true
    );
    const layer = hoverLayer.getLayerElement();
    assert.equal(layer.hidden, false);
    assert.equal(layer.getAttribute('role'), 'tooltip');
    assert.equal(layer.children.length, 0, 'content must be plain textContent, never parsed HTML');
    assert.equal(layer.textContent, '© Leslie Rourke — Obsługa <img src=x onerror=alert(1)>');
    assert.match(layer.style.left, /^\d+px$/);
    assert.match(layer.style.top, /^\d+px$/);
    assert.ok(parseInt(layer.style.left, 10) <= 800 - 200);
    assert.ok(parseInt(layer.style.top, 10) <= 600 - 60);

    doc.dispatch('keydown', { key: 'Escape' });
    assert.equal(layer.hidden, true);
});

test('CarlosColourPicker commits fallback colour on picker close without input/change, while preserving cancel and plain blur', () => {
    // 1. Plain focus/blur (tabbing past swatch) must preserve legacy named colour.
    const env1 = createTestDocument();
    const swatch1 = env1.doc.createElement('input');
    swatch1.type = 'color';
    const field1 = env1.doc.createElement('input');
    field1.value = 'ivory';
    const preview1 = env1.doc.createElement('div');
    const seen1 = [];
    colourPicker.bind({
        swatch: swatch1,
        field: field1,
        preview: preview1,
        fallbackSwatch: '#ffffff',
        onChange: (val) => seen1.push(val),
    });
    swatch1.dispatch('focus');
    swatch1.dispatch('blur');
    assert.equal(field1.value, 'ivory', 'plain blur without activating picker must not overwrite ivory');
    assert.deepEqual(seen1, []);

    // 2. Activating picker and cancelling via cancel event or Escape preserves ivory.
    swatch1.dispatch('click');
    swatch1.dispatch('cancel');
    swatch1.dispatch('blur');
    assert.equal(field1.value, 'ivory', 'cancel event must preserve legacy named colour');
    swatch1.dispatch('click');
    swatch1.dispatch('keydown', { key: 'Escape' });
    swatch1.dispatch('blur');
    assert.equal(field1.value, 'ivory', 'Escape dismissal must preserve legacy named colour');
    assert.deepEqual(seen1, []);

    // 3. Activating picker and closing via blur with fallback colour selected commits #FFFFFF.
    swatch1.dispatch('click');
    swatch1.dispatch('blur');
    assert.equal(field1.value, '#FFFFFF');
    assert.equal(preview1.style.backgroundColor, '#FFFFFF');
    assert.deepEqual(seen1, ['#FFFFFF']);

    // 4. Activating picker and closing an OS modal dialog (window blur -> focus) commits #FFFFFF.
    const env2 = createTestDocument();
    const swatch2 = env2.doc.createElement('input');
    swatch2.type = 'color';
    const field2 = env2.doc.createElement('input');
    field2.value = 'ivory';
    const seen2 = [];
    colourPicker.bind({
        swatch: swatch2,
        field: field2,
        fallbackSwatch: '#ffffff',
        onChange: (val) => seen2.push(val),
    });
    swatch2.dispatch('click');
    env2.win.dispatch('blur');
    env2.win.dispatch('focus');
    assert.equal(field2.value, '#FFFFFF');
    assert.deepEqual(seen2, ['#FFFFFF']);

    // 5. Submitting the form after activating picker with fallback colour commits #FFFFFF before submit.
    const env3 = createTestDocument();
    const form3 = env3.doc.createElement('form');
    const swatch3 = env3.doc.createElement('input');
    swatch3.type = 'color';
    swatch3.form = form3;
    const field3 = env3.doc.createElement('input');
    field3.value = '';
    colourPicker.bind({ swatch: swatch3, field: field3, fallbackSwatch: '#ffffff' });
    swatch3.dispatch('click');
    form3.dispatch('submit');
    assert.equal(field3.value, '#FFFFFF');

    // 6. Picking a different colour clears pending fallback so subsequent blur does not double-fire onChange.
    const env4 = createTestDocument();
    const swatch4 = env4.doc.createElement('input');
    swatch4.type = 'color';
    const field4 = env4.doc.createElement('input');
    field4.value = 'ivory';
    const seen4 = [];
    colourPicker.bind({
        swatch: swatch4,
        field: field4,
        fallbackSwatch: '#ffffff',
        onChange: (val) => seen4.push(val),
    });
    swatch4.dispatch('click');
    swatch4.value = '#1248ab';
    swatch4.dispatch('input');
    swatch4.dispatch('blur');
    assert.equal(field4.value, '#1248AB');
    assert.deepEqual(seen4, ['#1248AB']);
});

test('CarlosTooltip keeps focus-triggered tooltips visible on pointer leave and renders multiline headers safely', () => {
    const { doc, win } = createTestDocument();
    tooltip.install(doc, win);

    const triggerA = doc.createElement('button');
    triggerA.setAttribute('data-carlos-tooltip-header', 'Final\n11Sep2026 <b>raw</b>');
    triggerA.setAttribute('data-carlos-tooltip-body', 'Result A');
    const triggerB = doc.createElement('button');
    triggerB.setAttribute('data-carlos-tooltip-header', 'Trigger B');
    const nonTrigger = doc.createElement('div');
    doc.body.appendChild(triggerA);
    doc.body.appendChild(triggerB);
    doc.body.appendChild(nonTrigger);

    // Focus triggerA -> multiline header rendered via text nodes + <br>, never HTML.
    doc.dispatch('focusin', { target: triggerA });
    const tip = tooltip.getTooltipElement();
    assert.equal(tip.hidden, false);
    const header = tip.querySelector('.carlos-tooltip-header');
    assert.equal(header.children.length, 3);
    assert.equal(header.children[0].textContent, 'Final');
    assert.equal(header.children[1].tagName, 'BR');
    assert.equal(header.children[2].textContent, '11Sep2026 <b>raw</b>');

    // Pointer leaves triggerA for a non-trigger element -> tooltip stays visible because triggerA is focused.
    doc.dispatch('mouseover', { target: triggerA, clientX: 50, clientY: 50 });
    doc.dispatch('mouseout', { target: triggerA, relatedTarget: nonTrigger, clientX: 60, clientY: 60 });
    assert.equal(tip.hidden, false);
    assert.equal(triggerA.getAttribute('aria-describedby'), tooltip.TOOLTIP_ID);

    // Moving mouse over a non-trigger element keeps focused tooltip visible.
    doc.dispatch('mouseover', { target: nonTrigger, clientX: 100, clientY: 100 });
    assert.equal(tip.hidden, false);

    // Hovering triggerB switches to triggerB; leaving triggerB restores focused triggerA.
    doc.dispatch('mouseover', { target: triggerB, clientX: 120, clientY: 120 });
    assert.equal(header.textContent, 'Trigger B');
    doc.dispatch('mouseout', { target: triggerB, relatedTarget: nonTrigger, clientX: 130, clientY: 130 });
    assert.equal(tip.hidden, false);
    assert.equal(triggerA.getAttribute('aria-describedby'), tooltip.TOOLTIP_ID);

    // Blurring triggerA while pointer is hovered on triggerA keeps tooltip visible until pointer leaves.
    doc.dispatch('mouseover', { target: triggerA, clientX: 55, clientY: 55 });
    doc.dispatch('focusout', { target: triggerA, relatedTarget: nonTrigger });
    assert.equal(tip.hidden, false);
    doc.dispatch('mouseout', { target: triggerA, relatedTarget: nonTrigger, clientX: 65, clientY: 65 });
    assert.equal(tip.hidden, true);

    // Escape explicitly dismisses a focus-owned tooltip and subsequent pointer moves over non-triggers do not re-show it.
    doc.dispatch('focusin', { target: triggerA });
    assert.equal(tip.hidden, false);
    doc.dispatch('keydown', { key: 'Escape' });
    assert.equal(tip.hidden, true);
    doc.dispatch('mouseover', { target: nonTrigger, clientX: 90, clientY: 90 });
    assert.equal(tip.hidden, true);
});

test('hasCssDeclaration matches complete CSS property boundaries without matching background-color for color', () => {
    assert.equal(hasCssDeclaration('background-color:#1248AB;', 'color', '#1248AB'), false);
    assert.equal(hasCssDeclaration('color:#1248AB;', 'color', '#1248AB'), true);
    assert.equal(hasCssDeclaration('font-weight:bold; color: #1248ab; background-color:#F0E8D0;', 'color', '#1248AB'), true);
    assert.equal(hasCssDeclaration('color:#1248AB;background-color:#F0E8D0;', 'background-color', '#F0E8D0'), true);
    assert.equal(hasCssDeclaration('color:#1248AB;', 'background-color', '#1248AB'), false);
});

test('CarlosColourPicker defers OS modal blur until window focus and resolves CSS named colours via canvas', () => {
    // 1. When OS colour dialog opens, doc.hasFocus() turns false on swatch blur: must NOT commit yet.
    const env = createTestDocument();
    let focused = true;
    env.doc.hasFocus = () => focused;
    const swatch = env.doc.createElement('input');
    swatch.type = 'color';
    const field = env.doc.createElement('input');
    field.value = 'ivory';
    const seen = [];
    colourPicker.bind({
        swatch,
        field,
        fallbackSwatch: '#ffffff',
        onChange: (val) => seen.push(val),
    });

    swatch.dispatch('click');
    focused = false;
    swatch.dispatch('blur');
    assert.equal(field.value, 'ivory', 'swatch blur while OS modal steals focus must not prematurely commit');
    assert.deepEqual(seen, []);

    // If the user cancels before window regains focus, ivory remains intact.
    swatch.dispatch('cancel');
    focused = true;
    env.win.dispatch('focus');
    assert.equal(field.value, 'ivory');
    assert.deepEqual(seen, []);

    // If the user confirms fallback colour and OS dialog closes (window focus), #FFFFFF commits.
    swatch.dispatch('click');
    focused = false;
    swatch.dispatch('blur');
    assert.equal(field.value, 'ivory');
    focused = true;
    env.win.dispatch('focus');
    assert.equal(field.value, '#FFFFFF');
    assert.deepEqual(seen, ['#FFFFFF']);

    // 2. Canvas-backed named colour resolution initializes swatch to #fffff0 for ivory while preserving field.value.
    const envNamed = createTestDocument();
    const origCreate = envNamed.doc.createElement.bind(envNamed.doc);
    envNamed.doc.createElement = (tag) => {
        const el = origCreate(tag);
        if (String(tag).toLowerCase() === 'canvas') {
            el.getContext = () => {
                let current = '#000000';
                return {
                    get fillStyle() { return current; },
                    set fillStyle(val) {
                        if (val === 'ivory') current = '#fffff0';
                        else if (/^#[0-9a-f]{6}$/i.test(val)) current = val.toLowerCase();
                    },
                };
            };
        }
        return el;
    };
    assert.equal(colourPicker.resolveNamedColourHex('ivory', envNamed.doc), '#fffff0');
    assert.equal(colourPicker.resolveNamedColourHex('notacolour', envNamed.doc), null);

    const swatchNamed = envNamed.doc.createElement('input');
    swatchNamed.type = 'color';
    const fieldNamed = envNamed.doc.createElement('input');
    fieldNamed.value = 'ivory';
    colourPicker.bind({ swatch: swatchNamed, field: fieldNamed, fallbackSwatch: '#ffffff' });
    assert.equal(swatchNamed.value, '#fffff0');
    assert.equal(fieldNamed.value, 'ivory');
});

test('CarlosHoverLayer uses pointer-events: none and positions first popLayer from mouseover or win.event', () => {
    const { doc, win } = createTestDocument();
    hoverLayer.install(doc, win);

    // First hover before any mousemove uses win.event fallback coordinates.
    win.event = { clientX: 210, clientY: 180 };
    assert.equal(hoverLayer.popLayer('First hover text', doc, win), true);
    const layer = hoverLayer.getLayerElement();
    assert.equal(layer.hidden, false);
    assert.equal(layer.style.left, '225px');
    assert.equal(layer.style.top, '192px');

    const styleEl = doc.getElementById('carlos-hover-layer-styles');
    assert.ok(styleEl && styleEl.textContent.includes('pointer-events: none;'));

    // Subsequent mouseover updates coordinates even without mousemove, and hideLayer hides immediately.
    doc.dispatch('mouseover', { clientX: 100, clientY: 90 });
    assert.equal(layer.style.left, '115px');
    assert.equal(layer.style.top, '102px');
    hoverLayer.hideLayer();
    assert.equal(layer.hidden, true);
});

test('CarlosTooltip preserves pre-existing aria-describedby tokens and hides when active trigger detaches', () => {
    const { doc, win } = createTestDocument();
    tooltip.install(doc, win);

    const trigger = doc.createElement('div');
    trigger.isConnected = true;
    trigger.setAttribute('aria-describedby', 'existing-hint');
    trigger.setAttribute('data-carlos-tooltip-header', 'Lab Result');
    doc.body.appendChild(trigger);

    doc.dispatch('mouseover', { target: trigger, clientX: 50, clientY: 50 });
    const tip = tooltip.getTooltipElement();
    assert.equal(tip.hidden, false);
    assert.equal(trigger.getAttribute('aria-describedby'), 'existing-hint ' + tooltip.TOOLTIP_ID);

    // Simulate Ajax container replacement detaching the active trigger without mouseout.
    trigger.isConnected = false;
    doc.dispatch('mousemove', { clientX: 80, clientY: 80 });
    assert.equal(tip.hidden, true);
    assert.equal(trigger.getAttribute('aria-describedby'), 'existing-hint');
});
