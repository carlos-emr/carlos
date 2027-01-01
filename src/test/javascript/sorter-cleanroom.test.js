/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
'use strict';

const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const ROOT = path.join(__dirname, '../../..');
const MUTATION_SOURCE = fs.readFileSync(path.join(ROOT, 'src/main/webapp/js/documentMutation.js'), 'utf8');
const SORTER_SOURCE = fs.readFileSync(path.join(ROOT, 'src/main/webapp/share/javascript/sorter.js'), 'utf8');

const VALID_REV = 'a'.repeat(64);

class FakeClassList {
  constructor(el) {
    this.el = el;
    this.set = new Set();
  }
  add(...names) {
    for (const n of names) if (n) this.set.add(n);
  }
  remove(...names) {
    for (const n of names) this.set.delete(n);
  }
  toggle(name) {
    if (this.set.has(name)) {
      this.set.delete(name);
      return false;
    }
    this.set.add(name);
    return true;
  }
  contains(name) {
    return this.set.has(name);
  }
}

class FakeElement {
  constructor(tagName) {
    this.tagName = tagName.toUpperCase();
    this.id = '';
    this.name = '';
    this.type = '';
    this.value = '';
    this.title = '';
    this.alt = '';
    this.src = '';
    this.hidden = false;
    this.width = 0;
    this.height = 0;
    this.naturalWidth = 0;
    this.naturalHeight = 0;
    this.complete = true; // As a browser reports an image that has no src yet.
    this.dataset = {};
    this.attrs = {};
    this.children = [];
    this.parentNode = null;
    this.listeners = {};
    this.classList = new FakeClassList(this);
    this._textContent = '';
    this.canvasOps = [];
  }
  get className() {
    return Array.from(this.classList.set).join(' ');
  }
  set className(val) {
    this.classList.set = new Set(String(val).split(/\s+/).filter(Boolean));
  }
  get textContent() {
    return this._textContent;
  }
  set textContent(val) {
    this._textContent = String(val);
  }
  get innerHTML() {
    return '';
  }
  set innerHTML(_val) {
    throw new Error('innerHTML is forbidden in sorter.js');
  }
  get firstChild() {
    return this.children[0] || null;
  }
  get previousElementSibling() {
    if (!this.parentNode) return null;
    const idx = this.parentNode.children.indexOf(this);
    return idx > 0 ? this.parentNode.children[idx - 1] : null;
  }
  get nextElementSibling() {
    if (!this.parentNode) return null;
    const idx = this.parentNode.children.indexOf(this);
    return idx >= 0 && idx + 1 < this.parentNode.children.length ? this.parentNode.children[idx + 1] : null;
  }
  setAttribute(name, value) {
    this.attrs[name] = String(value);
    if (name === 'id') this.id = String(value);
    if (name === 'name') this.name = String(value);
    if (name === 'type') this.type = String(value);
    if (name === 'value') this.value = String(value);
  }
  getAttribute(name) {
    if (name in this.attrs) return this.attrs[name];
    if (name === 'id' && this.id) return this.id;
    if (name === 'name' && this.name) return this.name;
    if (name === 'type' && this.type) return this.type;
    return null;
  }
  removeAttribute(name) {
    delete this.attrs[name];
  }
  appendChild(child) {
    if (child.parentNode) child.parentNode.removeChild(child);
    child.parentNode = this;
    this.children.push(child);
    return child;
  }
  removeChild(child) {
    const idx = this.children.indexOf(child);
    if (idx !== -1) this.children.splice(idx, 1);
    child.parentNode = null;
    return child;
  }
  insertBefore(child, ref) {
    if (child.parentNode) child.parentNode.removeChild(child);
    child.parentNode = this;
    const idx = this.children.indexOf(ref);
    if (idx === -1) this.children.push(child);
    else this.children.splice(idx, 0, child);
    return child;
  }
  replaceChild(next, old) {
    const idx = this.children.indexOf(old);
    if (idx !== -1) {
      if (next.parentNode) next.parentNode.removeChild(next);
      next.parentNode = this;
      old.parentNode = null;
      this.children[idx] = next;
    }
    return old;
  }
  addEventListener(type, fn) {
    this.listeners[type] = this.listeners[type] || [];
    this.listeners[type].push(fn);
  }
  dispatch(type, event = {}) {
    const evt = {
      shiftKey: false,
      stopPropagation() {},
      preventDefault() {},
      ...event,
    };
    for (const fn of this.listeners[type] || []) fn(evt);
  }
  getContext(kind) {
    if (this.tagName !== 'CANVAS' || kind !== '2d') return null;
    const ops = this.canvasOps;
    return {
      save: () => ops.push('save'),
      restore: () => ops.push('restore'),
      translate: (x, y) => ops.push(['translate', x, y]),
      rotate: (rad) => ops.push(['rotate', rad]),
      drawImage: (...args) => ops.push(['drawImage', ...args]),
    };
  }
  walk(fn) {
    for (const child of this.children) {
      fn(child);
      child.walk(fn);
    }
  }
  matchesSelector(sel) {
    const s = sel.trim();
    if (s === 'img.page') return this.tagName === 'IMG' && this.classList.contains('page');
    if (s === 'canvas.page') return this.tagName === 'CANVAS' && this.classList.contains('page');
    if (s === 'span.num') return this.tagName === 'SPAN' && this.classList.contains('num');
    if (s === 'div[rotate]') return this.tagName === 'DIV' && this.getAttribute('rotate') !== null;
    if (s === 'div[rotate].selected') {
      return this.tagName === 'DIV' && this.getAttribute('rotate') !== null && this.classList.contains('selected');
    }
    if (s === 'input[type="hidden"]') return this.tagName === 'INPUT' && this.type === 'hidden';
    if (s === '.carlos-split-page-btn') return this.classList.contains('carlos-split-page-btn');
    if (s === '.carlos-split-page-select') return this.classList.contains('carlos-split-page-select');
    if (s === '.carlos-split-page-controls') return this.classList.contains('carlos-split-page-controls');
    if (s === 'button:not(#carlos-split-close)') return this.tagName === 'BUTTON' && this.id !== 'carlos-split-close';
    return false;
  }
  querySelectorAll(selector) {
    const parts = selector.split(',').map((p) => p.trim());
    const results = [];
    for (const part of parts) {
      let scope = this;
      let leaf = part;
      const spaceIdx = part.indexOf(' ');
      if (spaceIdx !== -1 && part.startsWith('#')) {
        const prefixId = part.slice(1, spaceIdx);
        scope = this.findById(prefixId);
        leaf = part.slice(spaceIdx + 1).trim();
      }
      if (!scope) continue;
      scope.walk((node) => {
        if (node.matchesSelector(leaf) && !results.includes(node)) {
          results.push(node);
        }
      });
    }
    return results;
  }
  querySelector(selector) {
    return this.querySelectorAll(selector)[0] || null;
  }
  findById(id) {
    if (this.id === id) return this;
    let hit = null;
    this.walk((node) => {
      if (!hit && node.id === id) hit = node;
    });
    return hit;
  }
}

/** Gives a page its picture, as the image loader does. */
function loadPicture(img, page) {
  img.naturalWidth = 200;
  img.naturalHeight = 300;
  img.src = `blob:page-${page}`;
  img.setAttribute('data-document-image-blob', `blob:page-${page}`);
  img.dispatch('load');
}

function setupWorkspace({ revision = VALID_REV, queueId = '3', patientName = 'FAKE Patient', loaded = true } = {}) {
  const root = new FakeElement('body');
  const workspace = new FakeElement('main');
  workspace.id = 'carlos-split-workspace';
  workspace.dataset = { documentId: '42', queueId, patientName, unsavedPagesLabel: 'FAKE unsaved pages?' };
  root.appendChild(workspace);

  const csrfInput = new FakeElement('input');
  csrfInput.type = 'hidden';
  csrfInput.name = 'CSRF-TOKEN';
  csrfInput.value = 'csrf-token-123';
  workspace.appendChild(csrfInput);

  const revInput = new FakeElement('input');
  revInput.type = 'hidden';
  revInput.id = 'splitSourceRevision';
  revInput.value = revision;
  workspace.appendChild(revInput);

  const targetPane = new FakeElement('section');
  targetPane.id = 'carlos-split-target-pane';
  workspace.appendChild(targetPane);

  const builder = new FakeElement('ul');
  builder.id = 'builder';
  targetPane.appendChild(builder);

  const toolbar = new FakeElement('div');
  toolbar.id = 'carlos-split-toolbar';
  targetPane.appendChild(toolbar);

  const toolbarList = new FakeElement('ul');
  toolbarList.id = 'carlos-split-toolbar-list';
  toolbar.appendChild(toolbarList);

  const buttons = {};
  for (const id of ['tool_add', 'tool_remove', 'tool_rotate', 'tool_savecontinue', 'carlos-split-close']) {
    const li = new FakeElement('li');
    const button = new FakeElement('button');
    button.id = id;
    li.appendChild(button);
    toolbarList.appendChild(li);
    buttons[id] = button;
  }

  const picker = new FakeElement('ul');
  picker.id = 'picker';
  workspace.appendChild(picker);

  for (let i = 1; i <= 2; i++) {
    const li = new FakeElement('li');
    const img = new FakeElement('img');
    img.className = 'page';
    if (loaded) loadPicture(img, i);
    li.appendChild(img);
    picker.appendChild(li);
  }

  const retainedCalls = [];
  const dialogEvents = [];
  const openedPopups = [];
  const fetchCalls = [];
  let nextFetchHandler = null;
  let closed = false;
  let confirmResult = true;
  const questions = [];
  const windowListeners = {};

  const documentObj = {
    getElementById: (id) => root.findById(id),
    querySelectorAll: (sel) => root.querySelectorAll(sel),
    querySelector: (sel) => root.querySelector(sel),
    createElement: (tag) => new FakeElement(tag),
    createElementNS: (_ns, tag) => new FakeElement(tag),
  };

  const jQueryFn = (arg) => {
    if (typeof arg === 'function') {
      arg();
      return;
    }
    if (Array.isArray(arg)) {
      return arg.slice();
    }
    return {
      0: arg,
      length: 1,
      dialog(opts) {
        if (opts === 'destroy') {
          dialogEvents.push({ type: 'destroy', node: arg });
        } else {
          dialogEvents.push({ type: 'open', node: arg, opts });
        }
      },
    };
  };

  const windowObj = {
    innerWidth: 1024,
    setTimeout,
    clearTimeout,
    CarlosDocumentImages: {
      retain(from, to) {
        retainedCalls.push({ from, to });
      },
    },
    CarlosDocumentMutationMessages: {
      pending: 'Saving document changes.',
      waiting: 'Waiting for document capacity.',
      cancel: 'Cancel waiting',
      cancelled: 'Waiting cancelled.',
      rejected: 'Change rejected.',
      uncertain: 'Change uncertain.',
      saved: 'Document changes saved.',
      sourceChanged: 'Document changed.',
      sourceUnavailable: 'Source unavailable.',
    },
    open(url, name, features) {
      openedPopups.push({ url, name, features });
      return { focus() {} };
    },
    confirm(question) {
      questions.push(question);
      return confirmResult;
    },
    close() {
      closed = true;
    },
    addEventListener(type, fn) {
      windowListeners[type] = windowListeners[type] || [];
      windowListeners[type].push(fn);
    },
  };

  const context = {
    window: windowObj,
    document: documentObj,
    jQuery: jQueryFn,
    ctx: '/carlos',
    Promise,
    Number,
    encodeURIComponent,
    setTimeout,
    clearTimeout,
    fetch(url, init) {
      fetchCalls.push({ url, init });
      if (nextFetchHandler) {
        return nextFetchHandler(url, init);
      }
      return Promise.resolve({
        status: 200,
        headers: { get: () => null },
        text: () => Promise.resolve(JSON.stringify({ success: true, accepted: true, newDocNum: 901 })),
      });
    },
  };
  windowObj.window = windowObj;

  vm.createContext(context);
  vm.runInContext(MUTATION_SOURCE, context);
  vm.runInContext(SORTER_SOURCE, context);

  return {
    context,
    workspace,
    picker,
    builder,
    toolbar,
    toolbarList,
    buttons,
    csrfInput,
    revInput,
    retainedCalls,
    dialogEvents,
    openedPopups,
    fetchCalls,
    windowListeners,
    questions,
    /** Whether the browser would ask before it leaves the page. */
    asksBeforeUnload() {
      let asked = false;
      for (const fn of windowListeners.beforeunload) fn({ preventDefault() { asked = true; } });
      return asked;
    },
    setFetchHandler(fn) {
      nextFetchHandler = fn;
    },
    setConfirmResult(val) {
      confirmResult = val;
    },
    wasClosed: () => closed,
  };
}

test('sorter wraps picker images with semantic controls, updates selected global, moves and reorders pages', () => {
  const env = setupWorkspace();

  const statusEl = env.toolbar.findById('split-save-status');
  const cancelBtn = env.toolbar.findById('split-save-cancel');
  assert.ok(statusEl, '#split-save-status must be appended inside #carlos-split-toolbar');
  assert.equal(statusEl.getAttribute('role'), 'status');
  assert.equal(statusEl.getAttribute('aria-live'), 'polite');
  assert.ok(cancelBtn, '#split-save-cancel must be appended inside #carlos-split-toolbar');
  assert.equal(cancelBtn.hidden, true);

  const pickerWrappers = env.picker.querySelectorAll('div[rotate]');
  assert.equal(pickerWrappers.length, 2);
  assert.equal(pickerWrappers[0].querySelector('span.num').textContent, '1');
  assert.equal(pickerWrappers[1].querySelector('span.num').textContent, '2');
  assert.equal(pickerWrappers[0].querySelectorAll('.carlos-split-page-btn').length, 4);
  const selectBtn = pickerWrappers[0].querySelector('.carlos-split-page-select');
  assert.equal(selectBtn.getAttribute('aria-label'), 'Select page 1');
  assert.equal(selectBtn.getAttribute('aria-pressed'), 'false');

  // Single-click and Shift-click selection updates global `selected`
  pickerWrappers[0].dispatch('click', { shiftKey: false });
  assert.equal(env.context.selected.length, 1);
  assert.equal(env.context.selected[0].querySelector('span.num').textContent, '1');
  assert.equal(selectBtn.getAttribute('aria-pressed'), 'true');

  pickerWrappers[1].dispatch('click', { shiftKey: true });
  assert.equal(env.context.selected.length, 2);

  // Move both to #builder, then reorder via per-page move-earlier button
  env.buttons.tool_add.dispatch('click');
  assert.equal(env.builder.children.length, 2);
  assert.equal(env.picker.children.length, 0);

  const secondBuilderWrap = env.builder.children[1].querySelector('div[rotate]');
  const moveEarlierBtn = secondBuilderWrap.querySelectorAll('.carlos-split-page-btn')
    .find((button) => button.getAttribute('aria-label') === 'Move page earlier');
  moveEarlierBtn.dispatch('click');
  assert.equal(env.builder.children[0].querySelector('span.num').textContent, '2');
  assert.equal(env.builder.children[1].querySelector('span.num').textContent, '1');

  // Remove first item back to #picker
  env.builder.children[0].querySelector('div[rotate]').dispatch('click');
  env.buttons.tool_remove.dispatch('click');
  assert.equal(env.builder.children.length, 1);
  assert.equal(env.picker.children.length, 1);
});

test('sorter rotates natively on Canvas 2D swapping dimensions on 90/270 and opens zoom dialog retaining blobs', () => {
  const env = setupWorkspace();
  const wrapper = env.picker.querySelectorAll('div[rotate]')[0];
  wrapper.dispatch('click');

  env.buttons.tool_rotate.dispatch('click');
  let canvas = wrapper.querySelector('canvas.page');
  assert.ok(canvas);
  assert.equal(canvas.angle, 90);
  assert.equal(canvas.width, 300);
  assert.equal(canvas.height, 200);
  assert.equal(wrapper.getAttribute('rotate'), '90');
  assert.equal(env.retainedCalls.length, 1);

  env.buttons.tool_rotate.dispatch('click');
  canvas = wrapper.querySelector('canvas.page');
  assert.equal(canvas.angle, 180);
  assert.equal(canvas.width, 200);
  assert.equal(canvas.height, 300);
  assert.equal(wrapper.getAttribute('rotate'), '180');

  // Double-click opens modal zoom preview preserving rotated canvas and calling retain
  wrapper.dispatch('dblclick');
  assert.equal(env.dialogEvents.length, 1);
  assert.equal(env.dialogEvents[0].type, 'open');
  assert.equal(env.dialogEvents[0].opts.modal, true);
  assert.equal(env.retainedCalls.length, 3);
  env.dialogEvents[0].opts.close();
  assert.equal(env.dialogEvents[1].type, 'destroy');

  env.buttons.tool_rotate.dispatch('click');
  assert.equal(wrapper.querySelector('canvas.page').angle, 270);
  assert.equal(wrapper.querySelector('canvas.page').width, 300);
  assert.equal(wrapper.querySelector('canvas.page').height, 200);

  env.buttons.tool_rotate.dispatch('click');
  assert.equal(wrapper.querySelector('canvas.page').angle, 0);
  assert.equal(wrapper.querySelector('canvas.page').width, 200);
  assert.equal(wrapper.querySelector('canvas.page').height, 300);
});

test('sorter save posts pinned CSRF and sourceRevision, locks toolbar, and opens ViewShowDocument on valid newDocNum', async () => {
  const env = setupWorkspace({ queueId: '7', patientName: 'FAKE, Jane' });
  const wrappers = env.picker.querySelectorAll('div[rotate]');
  wrappers[0].dispatch('click');
  env.buttons.tool_rotate.dispatch('click');
  env.buttons.tool_add.dispatch('click');

  let resolveFetch;
  env.setFetchHandler(() => new Promise((resolve) => { resolveFetch = resolve; }));

  env.buttons.tool_savecontinue.dispatch('click');
  assert.equal(env.context.splitSaveController.isLocked(), true);
  assert.equal(env.buttons.tool_add.getAttribute('aria-disabled'), 'true');
  assert.equal(env.buttons['carlos-split-close'].getAttribute('aria-disabled'), null);
  assert.equal(env.builder.getAttribute('aria-busy'), 'true');

  await new Promise(setImmediate);
  assert.equal(env.fetchCalls.length, 1);
  const { url, init } = env.fetchCalls[0];
  assert.equal(url, '/carlos/documentManager/SplitDocumentPages');
  assert.equal(init.method, 'POST');
  assert.equal(init.credentials, 'same-origin');
  assert.equal(init.redirect, 'error');
  assert.equal(init.headers['CSRF-TOKEN'], 'csrf-token-123');
  assert.doesNotMatch(init.body, /(?:^|&)method=/);
  assert.match(init.body, /document=42/);
  assert.match(init.body, /queueID=7/);
  assert.match(init.body, new RegExp(`sourceRevision=${VALID_REV}`));
  assert.match(init.body, /page=1%2C90/);

  resolveFetch({
    status: 200,
    headers: { get: () => null },
    text: () => Promise.resolve(JSON.stringify({ success: true, accepted: true, newDocNum: 777 })),
  });
  await new Promise(setImmediate);
  await new Promise(setImmediate);

  assert.equal(env.context.splitSaveController.isLocked(), false);
  assert.equal(env.builder.children.length, 0);
  assert.equal(env.openedPopups.length, 1);
  assert.equal(
    env.openedPopups[0].url,
    '/carlos/documentManager/ViewShowDocument?segmentID=777&demoName=FAKE%2C%20Jane&inWindow=true',
  );
});

test('sorter preserves builder and switches status to role=alert on rejection or tampered CSRF/revision', async () => {
  const env = setupWorkspace();
  env.picker.querySelectorAll('div[rotate]')[0].dispatch('click');
  env.buttons.tool_add.dispatch('click');

  env.setFetchHandler(() => Promise.resolve({
    status: 409,
    headers: { get: () => null },
    text: () => Promise.resolve(JSON.stringify({
      success: false,
      accepted: false,
      retryable: false,
      sourceChanged: true,
    })),
  }));

  env.buttons.tool_savecontinue.dispatch('click');
  await new Promise(setImmediate);
  await new Promise(setImmediate);

  const statusEl = env.toolbar.findById('split-save-status');
  assert.equal(statusEl.getAttribute('role'), 'alert');
  assert.equal(statusEl.textContent, 'Document changed.');
  assert.equal(env.builder.children.length, 1, 'builder must be preserved on non-success');

  // Tamper revision before microtask dispatch triggers local beforeSend guard
  env.buttons.tool_savecontinue.dispatch('click');
  env.revInput.value = 'b'.repeat(64);
  await new Promise(setImmediate);
  await new Promise(setImmediate);

  assert.equal(env.fetchCalls.length, 1, 'tampered revision must abort before transport');
  assert.equal(statusEl.getAttribute('role'), 'alert');
  assert.equal(env.builder.children.length, 1);
});

test('sorter keeps a page image that is still loading and shows it rotated once it has loaded', () => {
  const env = setupWorkspace({ loaded: false });
  const [first, second] = env.picker.querySelectorAll('div[rotate]');
  const image = first.querySelector('img.page');
  first.dispatch('click');
  second.dispatch('click', { shiftKey: true });

  env.buttons.tool_rotate.dispatch('click');
  env.buttons.tool_rotate.dispatch('click');
  assert.equal(first.querySelector('img.page'), image, 'the loader gives up on an image that leaves the page');
  assert.equal(first.querySelector('canvas.page'), null);
  assert.equal(first.getAttribute('rotate'), '180', 'the rotation asked for is saved');

  loadPicture(image, 1);
  const canvas = first.querySelector('canvas.page');
  assert.equal(canvas.angle, 180);
  assert.deepEqual([canvas.width, canvas.height], [200, 300]);
  assert.equal(canvas.canvasOps.find((op) => op[0] === 'drawImage')[1], image);
  assert.deepEqual(env.retainedCalls.map(({ from, to }) => [from, to]), [[image, canvas]]);
  assert.equal(second.querySelector('canvas.page'), null, 'the other page is still loading');

  env.buttons.tool_rotate.dispatch('click');
  assert.equal(first.querySelector('canvas.page').angle, 270);
  assert.equal(second.getAttribute('rotate'), '270');
});

test('sorter leaves the image alone when it loads after being turned all the way round', () => {
  const env = setupWorkspace({ loaded: false });
  const wrapper = env.picker.querySelectorAll('div[rotate]')[0];
  const image = wrapper.querySelector('img.page');
  wrapper.dispatch('click');
  for (let i = 0; i < 4; i++) env.buttons.tool_rotate.dispatch('click');

  loadPicture(image, 1);
  assert.equal(wrapper.getAttribute('rotate'), '0');
  assert.equal(wrapper.querySelector('img.page'), image);
});

test('sorter asks before arranged pages are lost, and only once', () => {
  const env = setupWorkspace();
  env.picker.querySelectorAll('div[rotate]')[0].dispatch('click');
  assert.equal(env.asksBeforeUnload(), false, 'nothing is lost while no page is arranged');
  env.buttons.tool_add.dispatch('click');
  assert.equal(env.asksBeforeUnload(), true);

  env.setConfirmResult(false);
  env.buttons['carlos-split-close'].dispatch('click');
  assert.deepEqual(env.questions, ['FAKE unsaved pages?']);
  assert.equal(env.wasClosed(), false);
  assert.equal(env.asksBeforeUnload(), true, 'the pages are still protected after the user chose to stay');

  env.setConfirmResult(true);
  env.buttons['carlos-split-close'].dispatch('click');
  assert.equal(env.wasClosed(), true);
  assert.equal(env.asksBeforeUnload(), false, 'the browser does not ask a second time');
});

test('sorter closes without a question when no page is arranged', () => {
  const env = setupWorkspace();
  const [wrapper] = env.picker.querySelectorAll('div[rotate]');
  wrapper.dispatch('click');
  env.buttons.tool_add.dispatch('click');
  wrapper.dispatch('click');
  env.buttons.tool_remove.dispatch('click');
  env.buttons['carlos-split-close'].dispatch('click');
  assert.deepEqual(env.questions, []);
  assert.equal(env.wasClosed(), true);
});

test('sorter closes without a question once the arranged pages are saved', async () => {
  const env = setupWorkspace();
  env.picker.querySelectorAll('div[rotate]')[0].dispatch('click');
  env.buttons.tool_add.dispatch('click');
  env.buttons.tool_savecontinue.dispatch('click');
  await new Promise(setImmediate);
  await new Promise(setImmediate);
  assert.equal(env.builder.children.length, 0);
  assert.equal(env.asksBeforeUnload(), false);
  env.buttons['carlos-split-close'].dispatch('click');
  assert.deepEqual(env.questions, []);
  assert.equal(env.wasClosed(), true);
});

test('sorter says that a save is still running when the window is closed during it', async () => {
  const env = setupWorkspace();
  env.picker.querySelectorAll('div[rotate]')[0].dispatch('click');
  env.buttons.tool_add.dispatch('click');
  env.setFetchHandler(() => new Promise(() => {}));
  env.buttons.tool_savecontinue.dispatch('click');
  env.setConfirmResult(false);
  env.buttons['carlos-split-close'].dispatch('click');
  assert.deepEqual(env.questions, ['A document split is still in progress. Close this window anyway?']);
  assert.equal(env.asksBeforeUnload(), true);
});
