/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');
const jsp = fs.readFileSync(path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/scratch/index.jsp'), 'utf8');
const start = jsp.indexOf('let dirty = false;');
assert.ok(start >= 0);
const script = jsp.slice(start, jsp.indexOf('</script>', start));

// What jQuery's serialize() gives for the textarea (CRLF line breaks, then
// encodeURIComponent, so a space is %20), and the body jQuery.ajax puts on the
// wire for a form post, with each %20 as "+".
const serialized = text => 'scratchpad=' + encodeURIComponent(text.replace(/\r?\n/g, '\r\n'));
const wire = text => serialized(text).replace(/%20/g, '+');

function fixture(text = 'original') {
  const nodes = Object.fromEntries(['dirty', 'savebutton', 'scratch', 'curr_id', 'thetext',
    'lastSavedTimestamp', 'saveError', 'saveErrorText', 'retryScratch', 'openCurrentScratch', 'loadMoreVersions']
    .map(id => [id, { value: '', textContent: '', disabled: false, hidden: true }]));
  nodes.thetext.value = text;
  nodes.curr_id.value = '7';
  nodes.scratchVersions = { options: [], add(option) { this.options.push(option); } };
  const requests = [];
  const listeners = {};
  let reloads = 0;
  const jquery = () => ({ serialize: () => serialized(nodes.thetext.value) });
  jquery.ajax = options => requests.push(options);
  const context = vm.createContext({
    document: { getElementById: id => { assert.ok(nodes[id], `Unexpected DOM access: ${id}`); return nodes[id]; } },
    window: { addEventListener: (event, callback) => { listeners[event] = callback; },
      setInterval() {}, location: { reload() { reloads++; } } },
    Option: function(text, value) { this.text = text; this.value = String(value); },
    $: jquery,
  });
  vm.runInContext(script, context);
  vm.runInContext("lastSavedText = document.getElementById('thetext').value; setDirty();", context);
  return { nodes, requests, context, listeners, reloads: () => reloads,
    edit(value) { nodes.thetext.value = value; context.setDirty(); },
    save() { context.checkScratch(); return requests.at(-1); },
  };
}

function warnsBeforeUnload(f) {
  let prevented = false;
  const event = {preventDefault() { prevented = true; }};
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
  test(`navigation warns until the exact save is acknowledged: ${JSON.stringify(text)}`, () => {
    const f = fixture();
    f.edit(text);
    assert.equal(warnsBeforeUnload(f), true);
    const request = f.save();
    assert.equal(warnsBeforeUnload(f), true);
    request.success({success: true, id: '8', text});
    assert.equal(warnsBeforeUnload(f), false);
  });
}

test('failed and conflicting saves keep the navigation warning', () => {
  for (const status of [0, 409, 503]) {
    const f = fixture();
    f.edit('draft');
    f.save().error({status}, 'error');
    assert.equal(warnsBeforeUnload(f), true);
  }
});

for (const [oldText, newText] of [
  ['alpha beta', 'alpha+beta'], ['dose A', 'dose%20A'], ['&', '&amp;'],
  ['note', ' note\n'], ['note', ''], ['100%', '100% + 1'],
]) {
  test(`autosave preserves literal edit ${JSON.stringify(newText)}`, () => {
    const f = fixture(oldText);
    f.edit(newText); f.context.autoSave();
    assert.equal(f.requests.length, 1);
    assert.equal(f.requests[0].data, wire(newText));
    f.requests[0].success({ success: true, id: '8', text: newText });
    assert.equal(f.nodes.thetext.value, newText);
    assert.equal(f.nodes.dirty.value, 'false');
    assert.match(f.nodes.lastSavedTimestamp.textContent, /^Last saved:/);
    f.context.autoSave(); assert.equal(f.requests.length, 1);
  });
}

test('acknowledging an earlier save never erases edits typed while it was pending', () => {
  const f = fixture(); f.edit('submitted'); const request = f.save();
  f.edit('newer edit'); request.success({ success: true, id: '8', text: 'submitted' });
  assert.equal(f.nodes.thetext.value, 'newer edit');
  assert.equal(f.nodes.curr_id.value, '8');
  assert.equal(f.nodes.dirty.value, 'true');
  assert.equal(f.nodes.lastSavedTimestamp.textContent, 'Unsaved changes');
  f.context.autoSave(); assert.equal(f.requests.length, 2);
  assert.equal(f.requests[1].data, wire('newer edit'));
});

for (const status of ['error', 'timeout', 'parsererror']) {
  test(`${status} preserves unsaved text and revision and supports retry`, () => {
    const f = fixture(); f.edit('unsaved'); f.save().error({ status: 500 }, status);
    assert.equal(f.nodes.thetext.value, 'unsaved');
    assert.equal(f.nodes.curr_id.value, '7');
    assert.equal(f.nodes.saveError.hidden, false);
    assert.equal(f.nodes.retryScratch.hidden, false);
    assert.equal(f.nodes.lastSavedTimestamp.textContent, 'Not saved');
    f.save().success({ success: true, id: '8', text: 'unsaved' });
    assert.equal(f.nodes.dirty.value, 'false');
    assert.equal(f.nodes.saveError.hidden, true);
  });
}

test('conflict preserves unsaved text and blocks retries and autosave until reconciled in another editor', () => {
  const f = fixture(); f.edit('local note'); f.save().error({ status: 409 }, 'error');
  assert.equal(f.nodes.thetext.value, 'local note');
  assert.equal(f.nodes.curr_id.value, '7');
  assert.equal(f.nodes.savebutton.disabled, true);
  assert.equal(f.nodes.openCurrentScratch.hidden, false);
  assert.equal(f.nodes.retryScratch.hidden, true);
  f.edit('more local notes'); f.context.autoSave(); f.context.checkScratch();
  assert.equal(f.requests.length, 1);
  assert.equal(f.nodes.curr_id.value, '7');
});

for (const response of [null, {}, { success: false },
  { success: true, id: '8', text: 'different text' },
  { success: true, id: '6', text: 'submitted' },
  { success: true, id: 'NaN', text: 'submitted' }]) {
  test(`invalid save acknowledgment cannot mark notes saved: ${JSON.stringify(response)}`, () => {
    const f = fixture(); f.edit('submitted'); f.save().success(response);
    assert.equal(f.nodes.curr_id.value, '7');
    assert.equal(f.nodes.dirty.value, 'true');
    assert.equal(f.nodes.thetext.value, 'submitted');
    assert.equal(f.nodes.saveError.hidden, false);
    assert.equal(f.nodes.lastSavedTimestamp.textContent, 'Not saved');
  });
}

test('duplicate clicks do not start parallel saves', () => {
  const f = fixture(); f.edit('new note'); f.save(); f.save(); f.context.autoSave();
  assert.equal(f.requests.length, 1);
});

test('history-window updates and navigation cannot silently discard an unsaved note', () => {
  const f = fixture(); f.context.scratchpadVersionChanged(); assert.equal(f.reloads(), 1);
  f.edit('unsaved'); f.context.scratchpadVersionChanged(); assert.equal(f.reloads(), 1);
  let prevented = false;
  const event = { preventDefault() { prevented = true; } };
  f.listeners.beforeunload(event);
  assert.equal(prevented, true); assert.equal(event.returnValue, '');
});

test('a failed in-flight save remains dirty even if typing was undone while awaiting it', () => {
  const f = fixture('original');
  f.edit('submitted'); const request = f.save(); f.edit('original');
  request.error({status: 0}, 'timeout');
  assert.equal(f.nodes.thetext.value, 'original');
  assert.equal(f.nodes.dirty.value, 'true');
  f.context.scratchpadVersionChanged(); assert.equal(f.reloads(), 0);
  f.context.autoSave(); assert.equal(f.requests.length, 2);
  assert.equal(f.requests[1].data, wire('original'));
});

test('CRLF form serialization acknowledges the unchanged LF textarea value', () => {
  const f = fixture();
  const text = ' A+B %20 &amp; <note>\n  indented line  ';
  f.edit(text);
  f.save().success({success: true, id: '8', text: text.replace(/\n/g, '\r\n')});
  assert.equal(f.nodes.thetext.value, text);
  assert.equal(f.nodes.dirty.value, 'false');
  assert.equal(f.nodes.saveError.hidden, true);
  assert.match(f.nodes.lastSavedTimestamp.textContent, /^Last saved:/);
  f.context.autoSave(); assert.equal(f.requests.length, 1);
});

// The packaged firewall refuses a form post whose encoded body exceeds
// SecRequestBodyNoFilesLimit, with an HTML 400. The page measures the body it
// sends; these tests give it a small limit.
function withRequestLimit(f, limit) {
  f.nodes.scratch.dataset = { maxRequestBytes: String(limit) };
  return f;
}

test('a save larger than the firewall accepts is refused before it is sent, and the text kept', () => {
  const f = withRequestLimit(fixture(), wire('x'.repeat(20)).length);
  f.edit('x'.repeat(21)); f.context.checkScratch();
  assert.equal(f.requests.length, 0);
  assert.equal(f.nodes.thetext.value, 'x'.repeat(21));
  assert.equal(f.nodes.saveError.hidden, false);
  assert.match(f.nodes.saveErrorText.textContent, /^This scratchpad is too large to save\. Your unsaved text has been kept;/);
  assert.equal(f.nodes.retryScratch.hidden, false);
  assert.equal(f.nodes.savebutton.disabled, false);
  assert.equal(f.nodes.lastSavedTimestamp.textContent, 'Not saved');
  assert.equal(f.nodes.dirty.value, 'true');
  assert.equal(warnsBeforeUnload(f), true);
  f.context.checkScratch();
  assert.equal(f.requests.length, 0, 'Save and Retry refuse it again without sending it');
});

test('autosave does not resend text that was too large, and tries again once it is edited', () => {
  const f = withRequestLimit(fixture(), wire('y'.repeat(20)).length);
  f.edit('y'.repeat(30)); f.context.autoSave();
  assert.equal(f.requests.length, 0);
  f.context.autoSave(); f.context.autoSave();
  assert.equal(f.requests.length, 0);
  f.edit('y'.repeat(25)); f.context.autoSave();
  assert.equal(f.requests.length, 0, 'still too large: refused again, not sent');
  f.edit('y'.repeat(20)); f.context.autoSave();
  assert.equal(f.requests.length, 1, 'a body exactly at the limit is sent, as the firewall accepts it');
  assert.equal(f.requests[0].data, wire('y'.repeat(20)));
  f.requests[0].success({ success: true, id: '8', text: 'y'.repeat(20) });
  assert.equal(f.nodes.dirty.value, 'false');
  assert.equal(f.nodes.saveError.hidden, true);
});

test('a space counts as the one byte sent ("+"), not the three of %20', () => {
  const text = 'a b c';
  assert.equal(serialized(text), 'scratchpad=a%20b%20c');
  assert.equal(wire(text), 'scratchpad=a+b+c');
  const refused = withRequestLimit(fixture(), wire(text).length - 1);
  refused.edit(text); refused.context.checkScratch();
  assert.equal(refused.requests.length, 0);
  const sent = withRequestLimit(fixture(), wire(text).length);
  sent.edit(text); sent.context.checkScratch();
  assert.equal(sent.requests.length, 1, 'sent, although serialize() is longer than the limit');
  assert.equal(sent.requests[0].data, 'scratchpad=a+b+c');
});

test('a 413 from the front door is reported as too large and is not resent by autosave', () => {
  const f = fixture(); f.edit('draft'); f.save().error({ status: 413 }, 'error');
  assert.match(f.nodes.saveErrorText.textContent, /^This scratchpad is too large to save\./);
  assert.equal(f.nodes.thetext.value, 'draft');
  f.context.autoSave(); assert.equal(f.requests.length, 1);
  f.edit('draft, shortened'); f.context.autoSave(); assert.equal(f.requests.length, 2);
});

test('the page refuses exactly the bodies the packaged firewall refuses', () => {
  const conf = fs.readFileSync(path.join(__dirname, '../debian/assets/modsecurity/main.conf'), 'utf8');
  const firewall = /^SecRequestBodyNoFilesLimit\s+(\d+)\s*$/m.exec(conf);
  const page = /data-max-request-bytes="(\d+)"/.exec(jsp);
  assert.ok(firewall && page);
  assert.equal(Number(page[1]), Number(firewall[1]));
  assert.ok(script.includes(`scratchDatasetValue('maxRequestBytes', ${firewall[1]})`),
    'the script falls back to the same limit');
  // Without a dataset (the fixture's form has none) that fallback applies: a
  // short note is sent.
  const f = fixture(); f.edit('short note'); f.context.autoSave();
  assert.equal(f.requests.length, 1);
});
