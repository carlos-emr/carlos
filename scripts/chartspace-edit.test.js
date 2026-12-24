/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const edit = require('../src/main/webapp/js/chartspace/chartspace-edit.js');

const BASE = Object.freeze({
  version: 2, preset: 'familyPractice',
  top: [], left: ['preventions', 'ticklers', 'labs'], right: ['allergies', 'medications'],
  boxes: { labs: { mode: 'tuck' } }, widgets: {}
});

test('moveTo puts a box before another one in a different column and leaves the input alone', () => {
  const out = edit.moveTo(BASE, 'allergies', 'left', 'ticklers', true);
  assert.deepEqual(out.left, ['preventions', 'allergies', 'ticklers', 'labs']);
  assert.deepEqual(out.right, ['medications']);
  assert.deepEqual(BASE.left, ['preventions', 'ticklers', 'labs'], 'input unchanged');
});

test('moveTo appends at the end when there is no box to go before', () => {
  assert.deepEqual(edit.moveTo(BASE, 'ticklers', 'right', null, true).right, ['allergies', 'medications', 'ticklers']);
  assert.deepEqual(edit.moveTo(BASE, 'ticklers', 'right', 'nope', true).right, ['allergies', 'medications', 'ticklers']);
});

test('moveTo takes a box out of More boxes: shown with data, always shown when empty', () => {
  assert.equal(edit.moveTo(BASE, 'labs', 'right', null, true).boxes.labs, undefined, 'auto is the default');
  assert.deepEqual(edit.moveTo(BASE, 'labs', 'right', null, false).boxes.labs, { mode: 'always' });
  assert.deepEqual(edit.moveTo(BASE, 'ticklers', 'right', null, false).boxes.ticklers, { mode: 'always' });
});

test('moveTo refuses a thirteenth box above the notes but reorders within a full top area', () => {
  const full = Object.assign({}, BASE, { top: ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'l'] });
  assert.equal(edit.moveTo(full, 'ticklers', 'top', null, true), null);
  assert.deepEqual(edit.moveTo(full, 'd', 'top', 'a', true).top.slice(0, 4), ['d', 'a', 'b', 'c']);
});

test('moveTo ignores an unknown box or region', () => {
  assert.deepEqual(edit.moveTo(BASE, 'bogus', 'left', null, true).left, BASE.left);
  assert.deepEqual(edit.moveTo(BASE, 'ticklers', 'hidden', null, true).left, BASE.left);
});

test('moveBy moves one place and stops at either end', () => {
  assert.deepEqual(edit.moveBy(BASE, 'ticklers', -1).left, ['ticklers', 'preventions', 'labs']);
  assert.deepEqual(edit.moveBy(BASE, 'ticklers', 1).left, ['preventions', 'labs', 'ticklers']);
  assert.deepEqual(edit.moveBy(BASE, 'preventions', -1).left, BASE.left);
  assert.deepEqual(edit.moveBy(BASE, 'labs', 1).left, BASE.left);
});

test('setSetting keeps allowed values and drops the entry once only defaults are left', () => {
  let out = edit.setSetting(BASE, 'ticklers', 'color', '#FF6600');
  out = edit.setSetting(out, 'ticklers', 'rows', '4');
  out = edit.setSetting(out, 'ticklers', 'bold', true);
  out = edit.setSetting(out, 'ticklers', 'text', 'lg');
  assert.deepEqual(out.boxes.ticklers, { color: '#ff6600', rows: 4, bold: true, text: 'lg', mode: 'auto' });
  ['color', 'rows', 'bold', 'text'].forEach((key) => { out = edit.setSetting(out, 'ticklers', key, null); });
  assert.equal(out.boxes.ticklers, undefined);
});

test('setSetting resets a value outside the lists to the default, as the server would', () => {
  const bad = [['color', 'red'], ['color', '#abc'], ['rows', -1], ['rows', 31], ['rows', 2.5], ['text', 'md'],
    ['text', 'huge'], ['bold', 'true'], ['mode', 'hidden']];
  bad.forEach(([key, value]) => {
    assert.equal(edit.setSetting(BASE, 'ticklers', key, value).boxes.ticklers, undefined, key + '=' + value);
  });
  assert.deepEqual(edit.setSetting(BASE, 'labs', 'mode', 'hidden').boxes.labs, undefined, 'an unknown mode resets to shown');
});

test('setSetting ignores a box the layout does not place and an unknown setting', () => {
  assert.deepEqual(edit.setSetting(BASE, 'bogus', 'rows', 5).boxes, BASE.boxes);
  assert.deepEqual(edit.setSetting(BASE, 'ticklers', 'css', 'x').boxes, BASE.boxes);
});

test('settingsOf fills in defaults and never reads inherited keys', () => {
  assert.deepEqual(edit.settingsOf(BASE, 'labs'), { mode: 'tuck', rows: undefined, color: undefined, text: undefined, bold: false });
  assert.equal(edit.settingsOf(BASE, 'constructor').mode, 'auto');
});

test('resetBox returns a box to its defaults without moving it', () => {
  const out = edit.resetBox(BASE, 'labs');
  assert.equal(out.boxes.labs, undefined);
  assert.deepEqual(out.left, BASE.left);
});

test('textOn picks black on light colours and white on dark ones', () => {
  assert.equal(edit.textOn('#ffff99'), '#000000');
  assert.equal(edit.textOn('#7d2252'), '#ffffff');
  assert.equal(edit.textOn('red'), '');
});

test('addWidget puts a new widget at the top of a column, always shown, with the next free id', () => {
  const withOne = Object.assign({}, BASE, { widgets: { w1: { type: 'links', title: 'Forms', settings: { eforms: [3] } } } });
  const added = edit.addWidget(withOne, { type: 'latestResult', title: 'ECG', settings: { mtype: 'ECG' } }, 'right');
  assert.equal(added.id, 'w2');
  assert.deepEqual(added.layout.right, ['w2', 'allergies', 'medications']);
  assert.deepEqual(added.layout.boxes.w2, { mode: 'always' });
  assert.deepEqual(added.layout.widgets.w2, { type: 'latestResult', title: 'ECG', settings: { mtype: 'ECG' } });
  assert.equal(withOne.widgets.w2, undefined, 'input unchanged');
});

test('addWidget refuses a thirteenth box above the notes and an unknown region', () => {
  const full = Object.assign({}, BASE, { top: ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'l'] });
  assert.equal(edit.addWidget(full, { type: 'links', title: 'x', settings: {} }, 'top'), null);
  assert.equal(edit.addWidget(BASE, { type: 'links', title: 'x', settings: {} }, 'hidden'), null);
});

test('removeWidget removes its place, settings and definition, and leaves blocks alone', () => {
  const layout = edit.addWidget(BASE, { type: 'links', title: 'Forms', settings: {} }, 'left').layout;
  const out = edit.removeWidget(layout, 'w1');
  assert.deepEqual(out.left, BASE.left);
  assert.equal(out.widgets.w1, undefined);
  assert.equal(out.boxes.w1, undefined);
  assert.deepEqual(edit.removeWidget(BASE, 'labs').left, BASE.left, 'a block is not a widget');
  assert.equal(edit.isWidget(layout, 'w1'), true);
  assert.equal(edit.isWidget(layout, 'labs'), false);
});

test('setSetting keeps rows 0 as "no limit"', () => {
  assert.equal(edit.setSetting(BASE, 'labs', 'rows', 0).boxes.labs.rows, 0);
  assert.equal(edit.ROWS_NO_LIMIT, 0);
});

test('setSize sets one page size, checks it as the server does, and null puts back the preset\'s', () => {
  const sized = edit.setSize(BASE, 'left', 25);
  assert.deepEqual(sized.sizes, { left: 25 });
  assert.equal(BASE.sizes, undefined, 'the input is never changed');
  assert.deepEqual(edit.setSize(sized, 'topRows', '18').sizes, { left: 25, topRows: 18 });
  assert.deepEqual(edit.setSize(sized, 'left', 99).sizes, {});
  assert.deepEqual(edit.setSize(sized, 'left', null).sizes, {});
  assert.deepEqual(edit.setSize(edit.setSize(BASE, 'left', 40), 'right', 40).sizes, { left: 40, right: 30 });
  assert.deepEqual(edit.resetSizes(edit.setSize(sized, 'topColumns', 3)).sizes, {});
});

test('setColumn switches a side column off and on; resetSizes keeps the columns as they are', () => {
  const off = edit.setColumn(Object.assign({}, BASE, { sizes: { left: 25 } }), 'right', false);
  assert.deepEqual(off.sizes, { left: 25, rightColumn: false });
  assert.deepEqual(edit.setColumn(off, 'right', true).sizes, { left: 25 });
  assert.deepEqual(edit.setColumn(off, 'middle', false).sizes, off.sizes, 'only the side columns');
  assert.deepEqual(edit.resetSizes(off).sizes, { rightColumn: false });
  assert.deepEqual(edit.setSize(off, 'topRows', 6).sizes, { left: 25, topRows: 6, rightColumn: false });
});

const HEAD = Object.assign({}, BASE, { header: [['name', 'dob', 'editLayout', 'spacer', 'search'], ['hin', 'city']] });

test('moveHeaderItem moves within a row, to another row, and to a new row, without changing its input', () => {
  assert.deepEqual(edit.moveHeaderItem(HEAD, { row: 0, index: 0 }, { row: 0, index: 3 }).header[0],
    ['dob', 'editLayout', 'name', 'spacer', 'search'], 'index counted before the item is taken out');
  assert.deepEqual(edit.moveHeaderItem(HEAD, { row: 1, index: 1 }, { row: 0, index: 0 }).header,
    [['city', 'name', 'dob', 'editLayout', 'spacer', 'search'], ['hin']]);
  assert.deepEqual(edit.moveHeaderItem(HEAD, { row: 0, index: 4 }, { row: 2, index: 0 }).header,
    [['name', 'dob', 'editLayout', 'spacer'], ['hin', 'city'], ['search']], 'a third row');
  assert.deepEqual(edit.moveHeaderItem(HEAD, { row: 0, index: 1 }, { row: 2, index: 0 }).header,
    [['name', 'editLayout', 'spacer', 'search'], ['hin', 'city'], ['dob']], 'a required item moves');
  assert.deepEqual(edit.moveHeaderItem(HEAD, { row: 1, index: 0 }, { row: 1, index: 99 }).header[1], ['city', 'hin']);
  const emptied = edit.moveHeaderItem(edit.moveHeaderItem(HEAD, { row: 1, index: 0 }, { row: 0, index: 0 }),
    { row: 1, index: 0 }, { row: 0, index: 0 });
  assert.equal(emptied.header.length, 1, 'an emptied row goes');
  assert.equal(edit.moveHeaderItem(HEAD, { row: 3, index: 0 }, { row: 0, index: 0 }), null);
  assert.equal(edit.moveHeaderItem(HEAD, { row: 0, index: 0 }, { row: 3, index: 0 }), null, 'no fourth row');
  assert.deepEqual(HEAD.header[0], ['name', 'dob', 'editLayout', 'spacer', 'search'], 'input unchanged');
});

test('moveHeaderItem keeps a spacer out of a row that has one, and still reorders one within its row', () => {
  const spaced = Object.assign({}, BASE, { header: [['name', 'dob', 'editLayout', 'spacer', 'search'], ['hin', 'spacer', 'city']] });
  assert.equal(edit.moveHeaderItem(spaced, { row: 0, index: 3 }, { row: 1, index: 0 }), null, 'the source row would lose it');
  assert.deepEqual(edit.moveHeaderItem(spaced, { row: 1, index: 1 }, { row: 1, index: 3 }).header[1], ['hin', 'city', 'spacer']);
  assert.deepEqual(edit.moveHeaderItem(spaced, { row: 1, index: 1 }, { row: 2, index: 0 }).header,
    [['name', 'dob', 'editLayout', 'spacer', 'search'], ['hin', 'city']], 'a row of nothing but a spacer goes');
  assert.deepEqual(edit.moveHeaderItem(HEAD, { row: 0, index: 3 }, { row: 1, index: 1 }).header,
    [['name', 'dob', 'editLayout', 'search'], ['hin', 'spacer', 'city']], 'into a row without one');
});

test('removeHeaderItem never takes out a required item; addHeaderItem adds once (the spacer once per row)', () => {
  assert.equal(edit.removeHeaderItem(HEAD, { row: 0, index: 0 }), null, 'the name');
  assert.equal(edit.removeHeaderItem(HEAD, { row: 0, index: 1 }), null, 'the date of birth');
  assert.equal(edit.removeHeaderItem(HEAD, { row: 0, index: 2 }), null, 'Edit layout');
  assert.deepEqual(edit.removeHeaderItem(HEAD, { row: 0, index: 4 }).header[0], ['name', 'dob', 'editLayout', 'spacer']);
  assert.deepEqual(edit.addHeaderItem(HEAD, 'email', 1).header[1], ['hin', 'city', 'email']);
  assert.deepEqual(edit.addHeaderItem(HEAD, 'spacer', 1).header[1], ['hin', 'city', 'spacer']);
  assert.equal(edit.addHeaderItem(HEAD, 'spacer', 0), null);
  assert.equal(edit.addHeaderItem(HEAD, 'hin', 0), null, 'already in the header');
  assert.equal(edit.addHeaderItem(HEAD, 'bogus', 0), null);
  assert.deepEqual(edit.addHeaderItem(HEAD, 'mrp', 2).header[2], ['mrp']);
  const choices = edit.headerChoices(HEAD);
  assert.ok(choices.includes('spacer') && choices.includes('email'));
  assert.ok(!choices.includes('hin') && !choices.includes('editLayout'));
  assert.deepEqual(edit.headerOf({}).length, 1, 'no header: the default');
});
