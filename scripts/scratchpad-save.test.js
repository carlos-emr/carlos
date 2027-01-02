/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/scratch/index.jsp'), 'utf8');
const script = fs.readFileSync(path.join(__dirname, '../src/main/webapp/js/scratch/index.js'), 'utf8');

const wire = (text, id = '7', dirty = 'true') => {
  const params = new URLSearchParams();
  params.append('id', id);
  params.append('dirty', dirty);
  params.append('scratchpad', text.replace(/\r?\n/g, '\r\n'));
  return params.toString();
};

function fixture(text = 'original', dataset = {}) {
  const nodes = Object.fromEntries(['dirty', 'savebutton', 'scratch', 'curr_id', 'thetext',
    'lastSavedTimestamp', 'saveError', 'saveErrorText', 'retryScratch', 'openCurrentScratch', 'loadMoreVersions']
    .map(id => [id, { value: '', textContent: '', disabled: false, hidden: true, dataset: {} }]));
  nodes.thetext.value = text;
  nodes.thetext.style = {};
  nodes.thetext.offsetTop = 0;
  nodes.curr_id.value = '7';
  nodes.scratch.dataset = { saveUrl: '/carlos/Scratch', showVersionUrl: '/carlos/ScratchShowVersion',
    listVersionsUrl: '/carlos/ScratchListVersions', ...dataset };
  nodes.scratchVersions = { options: [], add(option) { this.options.push(option); } };

  const requests = [];
  const listeners = {};
  const starters = {};
  const actions = {};
  const intervals = [];
  let reloads = 0;

  const carlosPage = {
    start(name, fn) { starters[name] = fn; },
    on(event, map) { actions[event] = { ...(actions[event] || {}), ...map }; },
    opener() { return null; },
    send(url, params) {
      return new Promise((resolve, reject) => {
        requests.push({
          url,
          data: params.toString(),
          success(payload) { resolve({ json: async () => payload }); },
          error(err) { reject(err); },
        });
      });
    },
    get(url) {
      return new Promise((resolve, reject) => {
        requests.push({
          url,
          success(payload) { resolve({ json: async () => payload }); },
          error(err) { reject(err); },
        });
      });
    },
  };

  const windowObj = {
    addEventListener: (event, callback) => { listeners[event] = callback; },
    setInterval: (fn) => { intervals.push(fn); },
    setTimeout: (fn) => fn(),
    location: { reload() { reloads++; } },
    open() { return null; },
    innerWidth: 1024,
    innerHeight: 768,
  };

  const context = vm.createContext({
    document: { getElementById: id => { assert.ok(nodes[id], `Unexpected DOM access: ${id}`); return nodes[id]; } },
    window: windowObj,
    carlosPage,
    URLSearchParams,
    Option: function(label, value) { this.text = label; this.value = String(value); },
    console,
  });
  vm.runInContext(script, context);
  starters['scratch.editor'](nodes.scratch);

  const flush = () => new Promise(resolve => setImmediate(resolve));
  return {
    nodes,
    requests,
    listeners,
    windowObj,
    reloads: () => reloads,
    edit(value) { nodes.thetext.value = value; actions.input['scratch.dirty'](nodes.thetext); },
    save() { actions.click['scratch.save'](nodes.savebutton); return requests.at(-1); },
    autoSave() { intervals[0](); },
    flush,
  };
}

function warnsBeforeUnload(f) {
  let prevented = false;
  const event = { preventDefault() { prevented = true; } };
  f.listeners.beforeunload(event);
  assert.equal(Object.hasOwn(event, 'returnValue'), prevented);
  return prevented;
}

for (const text of ['', 'existing note']) {
  test(`unchanged editor closes without warning: ${JSON.stringify(text)}`, () => {
    const f = fixture(text);
    assert.equal(warnsBeforeUnload(f), false);
    f.edit('changed draft');
    assert.equal(warnsBeforeUnload(f), true);
    f.edit(text);
    assert.equal(warnsBeforeUnload(f), false);
  });
}

for (const text of ['saved note', '']) {
  test(`navigation warns until the exact save is acknowledged: ${JSON.stringify(text)}`, async () => {
    const f = fixture();
    f.edit(text);
    assert.equal(warnsBeforeUnload(f), true);
    const request = f.save();
    assert.equal(warnsBeforeUnload(f), true);
    request.success({ success: true, id: '8', text });
    await f.flush();
    assert.equal(warnsBeforeUnload(f), false);
  });
}

test('failed and conflicting saves keep the navigation warning', async () => {
  for (const status of [0, 409, 503]) {
    const f = fixture();
    f.edit('draft');
    f.save().error({ status });
    await f.flush();
    assert.equal(warnsBeforeUnload(f), true);
  }
});

for (const [oldText, newText] of [
  ['alpha beta', 'alpha+beta'], ['dose A', 'dose%20A'], ['&', '&amp;'],
  ['note', ' note\n'], ['note', ''], ['100%', '100% + 1'],
]) {
  test(`autosave preserves literal edit ${JSON.stringify(newText)}`, async () => {
    const f = fixture(oldText);
    f.edit(newText); f.autoSave();
    assert.equal(f.requests.length, 1);
    assert.equal(f.requests[0].data, wire(newText));
    f.requests[0].success({ success: true, id: '8', text: newText });
    await f.flush();
    assert.equal(f.nodes.thetext.value, newText);
    assert.equal(f.nodes.dirty.value, 'false');
    assert.match(f.nodes.lastSavedTimestamp.textContent, /^Last saved:/);
    f.autoSave(); assert.equal(f.requests.length, 1);
  });
}

test('acknowledging an earlier save never erases edits typed while it was pending', async () => {
  const f = fixture(); f.edit('submitted'); const request = f.save();
  f.edit('newer edit'); request.success({ success: true, id: '8', text: 'submitted' });
  await f.flush();
  assert.equal(f.nodes.thetext.value, 'newer edit');
  assert.equal(f.nodes.curr_id.value, '8');
  assert.equal(f.nodes.dirty.value, 'true');
  assert.equal(f.nodes.lastSavedTimestamp.textContent, 'Unsaved changes');
  f.autoSave(); assert.equal(f.requests.length, 2);
  assert.equal(f.requests[1].data, wire('newer edit', '8'));
});

for (const status of [500, 'timeout']) {
  test(`${status} preserves unsaved text and revision and supports retry`, async () => {
    const f = fixture(); f.edit('unsaved'); f.save().error({ status });
    await f.flush();
    assert.equal(f.nodes.thetext.value, 'unsaved');
    assert.equal(f.nodes.curr_id.value, '7');
    assert.equal(f.nodes.saveError.hidden, false);
    assert.equal(f.nodes.retryScratch.hidden, false);
    assert.equal(f.nodes.lastSavedTimestamp.textContent, 'Not saved');
    f.save().success({ success: true, id: '8', text: 'unsaved' });
    await f.flush();
    assert.equal(f.nodes.dirty.value, 'false');
    assert.equal(f.nodes.saveError.hidden, true);
  });
}

test('conflict preserves unsaved text and blocks retries and autosave until reconciled in another editor', async () => {
  const f = fixture(); f.edit('local note'); f.save().error({ status: 409 });
  await f.flush();
  assert.equal(f.nodes.thetext.value, 'local note');
  assert.equal(f.nodes.curr_id.value, '7');
  assert.equal(f.nodes.savebutton.disabled, true);
  assert.equal(f.nodes.openCurrentScratch.hidden, false);
  assert.equal(f.nodes.retryScratch.hidden, true);
  f.edit('more local notes'); f.autoSave(); f.save();
  assert.equal(f.requests.length, 1);
  assert.equal(f.nodes.curr_id.value, '7');
});

for (const response of [null, {}, { success: false },
  { success: true, id: '8', text: 'different text' },
  { success: true, id: '6', text: 'submitted' },
  { success: true, id: 'NaN', text: 'submitted' }]) {
  test(`invalid save acknowledgment cannot mark notes saved: ${JSON.stringify(response)}`, async () => {
    const f = fixture(); f.edit('submitted'); f.save().success(response);
    await f.flush();
    assert.equal(f.nodes.curr_id.value, '7');
    assert.equal(f.nodes.dirty.value, 'true');
    assert.equal(f.nodes.thetext.value, 'submitted');
    assert.equal(f.nodes.saveError.hidden, false);
    assert.equal(f.nodes.lastSavedTimestamp.textContent, 'Not saved');
  });
}

test('duplicate clicks do not start parallel saves', () => {
  const f = fixture(); f.edit('new note'); f.save(); f.save(); f.autoSave();
  assert.equal(f.requests.length, 1);
});

test('history-window updates and navigation cannot silently discard an unsaved note', () => {
  const f = fixture(); f.windowObj.scratchpadVersionChanged(); assert.equal(f.reloads(), 1);
  f.edit('unsaved'); f.windowObj.scratchpadVersionChanged(); assert.equal(f.reloads(), 1);
  let prevented = false;
  const event = { preventDefault() { prevented = true; } };
  f.listeners.beforeunload(event);
  assert.equal(prevented, true); assert.equal(event.returnValue, '');
});

test('a failed in-flight save remains dirty even if typing was undone while awaiting it', async () => {
  const f = fixture('original');
  f.edit('submitted'); const request = f.save(); f.edit('original');
  request.error({ status: 0 });
  await f.flush();
  assert.equal(f.nodes.thetext.value, 'original');
  assert.equal(f.nodes.dirty.value, 'true');
  f.windowObj.scratchpadVersionChanged(); assert.equal(f.reloads(), 0);
  f.autoSave(); assert.equal(f.requests.length, 2);
  assert.equal(f.requests[1].data, wire('original'));
});

test('CRLF form serialization acknowledges the unchanged LF textarea value', async () => {
  const f = fixture();
  const text = ' A+B %20 &amp; <note>\n  indented line  ';
  f.edit(text);
  f.save().success({ success: true, id: '8', text: text.replace(/\n/g, '\r\n') });
  await f.flush();
  assert.equal(f.nodes.thetext.value, text);
  assert.equal(f.nodes.dirty.value, 'false');
  assert.equal(f.nodes.saveError.hidden, true);
  assert.match(f.nodes.lastSavedTimestamp.textContent, /^Last saved:/);
  f.autoSave(); assert.equal(f.requests.length, 1);
});

test('a save larger than the firewall accepts is refused before it is sent, and the text kept', () => {
  const f = fixture('original', { maxRequestBytes: String(wire('x'.repeat(20)).length) });
  f.edit('x'.repeat(21)); f.save();
  assert.equal(f.requests.length, 0);
  assert.equal(f.nodes.thetext.value, 'x'.repeat(21));
  assert.equal(f.nodes.saveError.hidden, false);
  assert.match(f.nodes.saveErrorText.textContent, /^This scratchpad is too large to save\. Your unsaved text has been kept;/);
  assert.equal(f.nodes.retryScratch.hidden, false);
  assert.equal(f.nodes.savebutton.disabled, false);
  assert.equal(f.nodes.lastSavedTimestamp.textContent, 'Not saved');
  assert.equal(f.nodes.dirty.value, 'true');
  assert.equal(warnsBeforeUnload(f), true);
  f.save();
  assert.equal(f.requests.length, 0, 'Save and Retry refuse it again without sending it');
});

test('autosave does not resend text that was too large, and tries again once it is edited', async () => {
  const f = fixture('original', { maxRequestBytes: String(wire('y'.repeat(20)).length) });
  f.edit('y'.repeat(30)); f.autoSave();
  assert.equal(f.requests.length, 0);
  f.autoSave(); f.autoSave();
  assert.equal(f.requests.length, 0);
  f.edit('y'.repeat(25)); f.autoSave();
  assert.equal(f.requests.length, 0, 'still too large: refused again, not sent');
  f.edit('y'.repeat(20)); f.autoSave();
  assert.equal(f.requests.length, 1, 'a body exactly at the limit is sent, as the firewall accepts it');
  assert.equal(f.requests[0].data, wire('y'.repeat(20)));
  f.requests[0].success({ success: true, id: '8', text: 'y'.repeat(20) });
  await f.flush();
  assert.equal(f.nodes.dirty.value, 'false');
  assert.equal(f.nodes.saveError.hidden, true);
});

test('a space counts as the one byte sent ("+"), not the three of %20', () => {
  const text = 'a b c';
  assert.equal(wire(text), 'id=7&dirty=true&scratchpad=a+b+c');
  const refused = fixture('original', { maxRequestBytes: String(wire(text).length - 1) });
  refused.edit(text); refused.save();
  assert.equal(refused.requests.length, 0);
  const sent = fixture('original', { maxRequestBytes: String(wire(text).length) });
  sent.edit(text); sent.save();
  assert.equal(sent.requests.length, 1);
  assert.equal(sent.requests[0].data, 'id=7&dirty=true&scratchpad=a+b+c');
});

test('a 413 from the front door is reported as too large and is not resent by autosave', async () => {
  const f = fixture(); f.edit('draft'); f.save().error({ status: 413 });
  await f.flush();
  assert.match(f.nodes.saveErrorText.textContent, /^This scratchpad is too large to save\./);
  assert.equal(f.nodes.thetext.value, 'draft');
  f.autoSave(); assert.equal(f.requests.length, 1);
  f.edit('draft, shortened'); f.autoSave(); assert.equal(f.requests.length, 2);
});

test('the page refuses exactly the bodies the packaged firewall refuses', () => {
  const conf = fs.readFileSync(path.join(__dirname, '../debian/assets/modsecurity/main.conf'), 'utf8');
  const firewall = /^SecRequestBodyNoFilesLimit\s+(\d+)\s*$/m.exec(conf);
  const page = /data-max-request-bytes="(\d+)"/.exec(jsp);
  assert.ok(firewall && page);
  assert.equal(Number(page[1]), Number(firewall[1]));
  assert.ok(script.includes(`scratchDatasetValue('maxRequestBytes', ${firewall[1]})`),
    'the script falls back to the same limit');
  const f = fixture(); f.edit('short note'); f.autoSave();
  assert.equal(f.requests.length, 1);
});
