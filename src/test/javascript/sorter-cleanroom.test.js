/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const REPO_ROOT = path.resolve(__dirname, '../../..');
const SORTER_JS = fs.readFileSync(path.join(REPO_ROOT, 'src/main/webapp/share/javascript/sorter.js'), 'utf8');
const MUTATION_JS = fs.readFileSync(path.join(REPO_ROOT, 'src/main/webapp/js/documentMutation.js'), 'utf8');

function createElementStub(tagName) {
  const attrs = new Map();
  const listeners = new Map();
  const classes = new Set();
  const el = {
    tagName: tagName.toUpperCase(),
    children: [],
    parentNode: null,
    id: '',
    value: '',
    textContent: '',
    hidden: false,
    complete: true,
    naturalWidth: 0,
    naturalHeight: 0,
    width: 0,
    height: 0,
    src: '',
    alt: '',
    _drawCalls: [],
    get className() {
      return [...classes].join(' ');
    },
    set className(val) {
      classes.clear();
      String(val || '').split(/\s+/).filter(Boolean).forEach((c) => classes.add(c));
    },
    classList: {
      add(c) { classes.add(c); },
      remove(c) { classes.delete(c); },
      contains(c) { return classes.has(c); },
    },
    setAttribute(k, v) {
      attrs.set(k, String(v));
      if (k === 'id') el.id = String(v);
    },
    getAttribute(k) {
      return attrs.has(k) ? attrs.get(k) : null;
    },
    removeAttribute(k) {
      attrs.delete(k);
    },
    addEventListener(type, fn) {
      if (!listeners.has(type)) listeners.set(type, []);
      listeners.get(type).push(fn);
    },
    dispatch(type, event = {}) {
      event.stopPropagation = event.stopPropagation || (() => {});
      event.preventDefault = event.preventDefault || (() => {});
      for (const fn of listeners.get(type) || []) fn(event);
    },
    appendChild(child) {
      if (child.parentNode) {
        const idx = child.parentNode.children.indexOf(child);
        if (idx >= 0) child.parentNode.children.splice(idx, 1);
      }
      child.parentNode = el;
      el.children.push(child);
      return child;
    },
    removeChild(child) {
      const idx = el.children.indexOf(child);
      if (idx >= 0) el.children.splice(idx, 1);
      child.parentNode = null;
      return child;
    },
    insertBefore(child, ref) {
      if (child.parentNode) {
        const oldIdx = child.parentNode.children.indexOf(child);
        if (oldIdx >= 0) child.parentNode.children.splice(oldIdx, 1);
      }
      child.parentNode = el;
      const idx = el.children.indexOf(ref);
      if (idx >= 0) el.children.splice(idx, 0, child);
      else el.children.push(child);
      return child;
    },
    replaceChild(newChild, oldChild) {
      const idx = el.children.indexOf(oldChild);
      assert(idx >= 0, 'oldChild must belong to parent');
      newChild.parentNode = el;
      oldChild.parentNode = null;
      el.children[idx] = newChild;
      return oldChild;
    },
    get firstChild() { return el.children[0] || null; },
    get previousElementSibling() {
      if (!el.parentNode) return null;
      const idx = el.parentNode.children.indexOf(el);
      return idx > 0 ? el.parentNode.children[idx - 1] : null;
    },
    get nextElementSibling() {
      if (!el.parentNode) return null;
      const idx = el.parentNode.children.indexOf(el);
      return idx >= 0 && idx + 1 < el.parentNode.children.length ? el.parentNode.children[idx + 1] : null;
    },
    closest(selector) {
      let cur = el;
      while (cur) {
        if (cur.tagName === selector.toUpperCase()) return cur;
        cur = cur.parentNode;
      }
      return null;
    },
    querySelector(sel) {
      return el.querySelectorAll(sel)[0] || null;
    },
    querySelectorAll(sel) {
      const out = [];
      const match = (node) => {
        if (sel === 'span.num') return node.tagName === 'SPAN' && node.classList.contains('num');
        if (sel === 'div[rotate]') return node.tagName === 'DIV' && node.getAttribute('rotate') !== null;
        if (sel === 'canvas.page, img.page, canvas, img') return node.tagName === 'CANVAS' || node.tagName === 'IMG';
        if (sel === ':scope > li') return node.parentNode === el && node.tagName === 'LI';
        if (sel === 'button.jog-btn') return node.tagName === 'BUTTON' && node.classList.contains('jog-btn');
        if (sel === 'svg') return node.tagName === 'SVG';
        return false;
      };
      const walk = (node) => {
        for (const child of node.children) {
          if (match(child)) out.push(child);
          walk(child);
        }
      };
      walk(el);
      return out;
    },
    getContext(kind) {
      assert.equal(kind, '2d');
      return {
        translate(x, y) { el._drawCalls.push(['translate', x, y]); },
        rotate(rad) { el._drawCalls.push(['rotate', rad]); },
        drawImage(src, ...args) { el._drawCalls.push(['drawImage', src.tagName, ...args]); },
      };
    },
  };
  return el;
}

function buildSandbox(fetchHandler) {
  const byId = new Map();
  const body = createElementStub('body');
  const reg = (el, id) => {
    if (id) { el.id = id; byId.set(id, el); }
    return el;
  };

  const csrf = createElementStub('input');
  csrf.setAttribute('name', 'CSRF-TOKEN');
  csrf.value = 'tok-fixed-123';
  body.appendChild(csrf);

  const docNo = reg(createElementStub('input'), 'document_no');
  docNo.value = '42';
  const rev = reg(createElementStub('input'), 'splitSourceRevision');
  rev.value = 'a'.repeat(64);
  const queueId = reg(createElementStub('input'), 'queueID');
  queueId.value = '1';
  const demoName = reg(createElementStub('input'), 'demoName');
  demoName.value = 'Patient Test';

  const toolsContainer = reg(createElementStub('div'), 'pickertoolscontainer');
  const tools = reg(createElementStub('ul'), 'pickertools');
  for (const id of ['tool_add', 'tool_remove', 'tool_rotate', 'tool_savecontinue', 'tool_done']) {
    tools.appendChild(reg(createElementStub('li'), id));
  }
  toolsContainer.appendChild(tools);
  body.appendChild(toolsContainer);

  const builder = reg(createElementStub('ul'), 'builder');
  const picker = reg(createElementStub('ul'), 'picker');
  for (let i = 1; i <= 2; i++) {
    const li = createElementStub('li');
    const img = createElementStub('img');
    img.className = 'page';
    img.naturalWidth = 600;
    img.naturalHeight = 800;
    img.src = `blob:page-${i}`;
    img.setAttribute('data-document-image-blob', `blob:page-${i}`);
    img.setAttribute('data-document-image-src', `/carlos/documentManager/ManageDocument?method=viewDocPage&doc_no=42&curPage=${i}`);
    li.appendChild(img);
    picker.appendChild(li);
  }
  body.appendChild(builder);
  body.appendChild(picker);

  const retainedCalls = [];
  const dialogOpens = [];
  const popupCalls = [];
  const windowListeners = new Map();

  const documentStub = {
    body,
    createElement: (tag) => createElementStub(tag),
    createElementNS: (_ns, tag) => createElementStub(tag),
    getElementById: (id) => {
      if (byId.has(id)) return byId.get(id);
      const find = (node) => {
        if (node.id === id) return node;
        for (const c of node.children) {
          const hit = find(c);
          if (hit) return hit;
        }
        return null;
      };
      return find(body);
    },
    querySelector: (sel) => {
      if (sel === 'input[name="CSRF-TOKEN"]') return csrf;
      return null;
    },
    querySelectorAll: (sel) => {
      if (sel === '#picker img.page') {
        return picker.children.map((li) => li.children.find((c) => c.tagName === 'IMG')).filter(Boolean);
      }
      if (sel === '#pickertools li:not(#tool_done)') {
        return tools.children.filter((li) => li.id !== 'tool_done');
      }
      return [];
    },
  };

  const jQueryStub = (arg) => {
    if (typeof arg === 'function') {
      arg();
      return;
    }
    if (typeof arg === 'string' && arg.startsWith('#')) {
      const target = documentStub.getElementById(arg.slice(1));
      return { val: () => (target ? target.value : '') };
    }
    return {
      dialog(opts) {
        if (typeof opts === 'object') {
          dialogOpens.push({ host: arg, opts });
        }
        return this;
      },
      remove() {
        if (arg.parentNode) arg.parentNode.removeChild(arg);
      },
    };
  };

  const sandbox = {
    URLSearchParams,
    Promise,
    Number,
    Math,
    Boolean,
    String,
    JSON,
    encodeURIComponent,
    setTimeout,
    clearTimeout,
    ctx: '/carlos',
    document: documentStub,
    jQuery: jQueryStub,
    $: jQueryStub,
    CarlosDocumentImages: {
      retain(from, to) {
        retainedCalls.push({ fromTag: from.tagName, toTag: to.tagName });
        to.removeAttribute('data-document-image-src');
        const blob = from.getAttribute('data-document-image-blob');
        if (blob) to.setAttribute('data-document-image-blob', blob);
      },
    },
    addEventListener(type, fn) {
      if (!windowListeners.has(type)) windowListeners.set(type, []);
      windowListeners.get(type).push(fn);
    },
    fetch: fetchHandler,
    open: () => null,
    confirm: () => true,
    close: () => {},
    innerWidth: 1200,
    innerHeight: 900,
  };
  sandbox.window = sandbox;

  vm.createContext(sandbox);
  vm.runInContext(MUTATION_JS, sandbox);
  vm.runInContext(SORTER_JS, sandbox);
  sandbox.window.popup = (...args) => popupCalls.push(args);

  return { sandbox, documentStub, byId, picker, builder, tools, retainedCalls, dialogOpens, popupCalls };
}

test('sorter.js wraps pages with inline SVG controls, performs native Canvas 2D rotation, and preserves pixels in zoom', () => {
  const env = buildSandbox(async () => ({ status: 200, headers: { get: () => null }, text: async () => '{}' }));
  const firstCard = env.picker.children[0].children[0];
  assert.equal(firstCard.getAttribute('rotate'), '0');
  assert.equal(firstCard.querySelector('span.num').textContent, '1');
  assert.equal(firstCard.querySelectorAll('svg').length, 3);

  // Select page 1 and rotate twice (90 then 180)
  firstCard.dispatch('click');
  assert.equal(env.sandbox.selected.length, 1);
  assert.equal(env.sandbox.selected[0].querySelector('span.num').textContent, '1');

  env.byId.get('tool_rotate').dispatch('click');
  const canvas90 = firstCard.querySelector('canvas.page, img.page, canvas, img');
  assert.equal(canvas90.tagName, 'CANVAS');
  assert.equal(canvas90.width, 800);
  assert.equal(canvas90.height, 600);
  assert.equal(canvas90.angle, 90);
  assert.equal(firstCard.getAttribute('rotate'), '90');
  assert.equal(canvas90.getAttribute('data-document-image-blob'), 'blob:page-1');
  assert.equal(canvas90.getAttribute('data-document-image-src'), null);

  env.byId.get('tool_rotate').dispatch('click');
  const canvas180 = firstCard.querySelector('canvas.page, img.page, canvas, img');
  assert.equal(canvas180.width, 600);
  assert.equal(canvas180.height, 800);
  assert.equal(canvas180.angle, 180);
  assert.equal(firstCard.getAttribute('rotate'), '180');

  // Double-click opens zoom dialog copying rotated canvas pixels and retaining blob
  firstCard.dispatch('dblclick');
  assert.equal(env.dialogOpens.length, 1);
  const zoomCanvas = env.dialogOpens[0].host.children[0];
  assert.equal(zoomCanvas.tagName, 'CANVAS');
  assert.equal(zoomCanvas.width, 600);
  assert.equal(zoomCanvas.height, 800);
  assert.equal(zoomCanvas.getAttribute('data-document-image-blob'), 'blob:page-1');
  assert.equal(zoomCanvas._drawCalls[0][0], 'drawImage');
});

test('sorter.js pins CSRF and sourceRevision on split POST, clears builder on success, and locks on uncertain 500', async () => {
  const requests = [];
  let mode = 'ok';
  const env = buildSandbox(async (url, opts) => {
    requests.push({ url, opts });
    if (mode === 'ok') {
      return {
        status: 200,
        headers: { get: () => null },
        text: async () => JSON.stringify({ success: true, accepted: true, newDocNum: 99, sourceRevision: 'a'.repeat(64) }),
      };
    }
    return {
      status: 500,
      headers: { get: () => null },
      text: async () => JSON.stringify({ success: false, accepted: true, retryable: false, error: 'Uncertain' }),
    };
  });

  // Add page 1 rotated 90 degrees to builder and submit
  const card1 = env.picker.children[0].children[0];
  card1.dispatch('click');
  env.byId.get('tool_rotate').dispatch('click');
  env.byId.get('tool_add').dispatch('click');
  assert.equal(env.builder.children.length, 1);

  env.byId.get('tool_savecontinue').dispatch('click');
  await new Promise((r) => setTimeout(r, 30));

  assert.equal(requests.length, 1);
  assert.equal(requests[0].url, '/carlos/documentManager/SplitDocument');
  assert.equal(requests[0].opts.headers['CSRF-TOKEN'], 'tok-fixed-123');
  const params = new URLSearchParams(requests[0].opts.body);
  assert.equal(params.get('method'), 'split');
  assert.equal(params.get('document'), '42');
  assert.equal(params.get('queueID'), '1');
  assert.deepEqual(params.getAll('page'), ['1,90']);
  assert.equal(params.get('sourceRevision'), 'a'.repeat(64));
  assert.equal(env.builder.children.length, 0);
  assert.equal(env.sandbox.splitSaveController.isLocked(), false);
  assert.equal(env.popupCalls.length, 1);
  assert.match(env.popupCalls[0][2], /ViewShowDocument\?segmentID=99&demoName=Patient%20Test&inWindow=true$/);

  // Uncertain 500 locks controller and preserves builder page
  mode = 'uncertain';
  const card2 = env.picker.children[0].children[0];
  card2.dispatch('click');
  env.byId.get('tool_add').dispatch('click');
  env.byId.get('tool_savecontinue').dispatch('click');
  await new Promise((r) => setTimeout(r, 30));

  assert.equal(env.sandbox.splitSaveController.isLocked(), true);
  assert.equal(env.builder.children.length, 1);
  assert.equal(env.byId.get('tool_remove').getAttribute('aria-disabled'), 'true');
  assert.equal(env.documentStub.getElementById('split-save-status').getAttribute('role'), 'alert');
});
