/* SPDX-License-Identifier: GPL-2.0-or-later */
const assert = require('node:assert/strict');
const test = require('node:test');

const notes = require('../src/main/webapp/js/chartspace/chartspace-notes.js');

test('a frame page holding the notes is the editor, wherever it was loaded from', () => {
  assert.equal(notes.classify('/carlos/CaseManagementEntry', '/carlos', true), 'notes');
  assert.equal(notes.classify('/carlos/encounter/IncomingEncounter', '/carlos', true), 'notes');
});

test('another legacy chart page (a save error) stays in the frame, to be reloaded', () => {
  assert.equal(notes.classify('/carlos/CaseManagementEntry', '/carlos', false), 'chart');
  assert.equal(notes.classify('/carlos/CaseManagementView', '/carlos', false), 'chart');
  assert.equal(notes.classify('/carlos/casemgmt/ViewForward', '/carlos', false), 'chart');
  assert.equal(notes.classify('/carlos/encounter/IncomingEncounter', '/carlos', false), 'chart');
  assert.equal(notes.classify('blank', '/carlos', false), 'chart', 'about:blank before the first load');
});

test('a page outside the chart (billing, sign-in) takes over the encounter window', () => {
  assert.equal(notes.classify('/carlos/billing', '/carlos', false), 'leave');
  assert.equal(notes.classify('/carlos/index.jsp', '/carlos', false), 'leave');
  assert.equal(notes.classify('/carlos/login', '/carlos', false), 'leave');
  assert.equal(notes.classify('/other/CaseManagementEntry', '/carlos', false), 'leave', 'another application');
  assert.equal(notes.classify('/carlosx/casemgmt/x', '/carlos', false), 'leave', 'a context path prefix is not the context');
  assert.equal(notes.classify('/billing', '', false), 'leave');
  assert.equal(notes.classify('/CaseManagementEntry', '', false), 'chart', 'the root context');
});

test('the frame reaches the bottom of the window but never gets shorter than its minimum', () => {
  assert.equal(notes.frameHeight(1000, 300, 16), 684);
  assert.equal(notes.frameHeight(600, 300, 16), notes.MIN_HEIGHT);
});
