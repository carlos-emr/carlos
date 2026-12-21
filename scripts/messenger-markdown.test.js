/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
// Messenger shows a typed HTML entity as typed (#7425, finding 359): Toast UI decodes
// "&amp;" to "&" when it renders stored Markdown, so the page escapes entity-shaped text first.
const test = require('node:test');
const assert = require('node:assert/strict');
const { literalEntities } = require('../src/main/webapp/share/javascript/messengerMarkdown.js');

test('escapes a named entity', () => {
  assert.equal(literalEntities('a &amp; b'), 'a \\&amp; b');
});

test('escapes decimal and hex numeric entities', () => {
  assert.equal(literalEntities('&#65; &#x41;'), '\\&#65; \\&#x41;');
});

test('leaves a plain ampersand alone', () => {
  assert.equal(literalEntities('Tom & Jerry'), 'Tom & Jerry');
  assert.equal(literalEntities('a &; b &#; c &#x; d&e'), 'a &; b &#; c &#x; d&e');
});

test('leaves an ampersand already escaped by an odd run of backslashes', () => {
  assert.equal(literalEntities('\\&amp;'), '\\&amp;');
  assert.equal(literalEntities('\\\\\\&amp;'), '\\\\\\&amp;');
});

test('escapes an ampersand after an even run of backslashes', () => {
  assert.equal(literalEntities('\\\\&amp;'), '\\\\\\&amp;');
});

test('leaves inline code alone', () => {
  assert.equal(literalEntities('`&amp;`'), '`&amp;`');
  assert.equal(literalEntities('x `&amp;` &lt;'), 'x `&amp;` \\&lt;');
  assert.equal(literalEntities('``a ` &amp; b`` &gt;'), '``a ` &amp; b`` \\&gt;');
});

test('leaves fenced code blocks alone', () => {
  const fenced = 'before &amp;\n```\nconst a = "&amp;";\n```\nafter &lt;';
  assert.equal(literalEntities(fenced), 'before \\&amp;\n```\nconst a = "&amp;";\n```\nafter \\&lt;');
  const tilde = '~~~\n&copy;\n~~~';
  assert.equal(literalEntities(tilde), tilde);
});

test('treats an unclosed fence as code to the end', () => {
  assert.equal(literalEntities('```\n&amp;'), '```\n&amp;');
});

test('gives an empty string for empty, null and undefined', () => {
  assert.equal(literalEntities(''), '');
  assert.equal(literalEntities(null), '');
  assert.equal(literalEntities(undefined), '');
});
