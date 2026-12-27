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
