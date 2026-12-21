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

// A link's destination is not text the reader sees: CommonMark decodes an entity there into the
// URL, and in an autolink a backslash is kept as part of the URL (%5C). Leave destinations as the
// editor wrote them, so a link still points where it did (#7455 review).
test('leaves an inline link destination alone and escapes its text', () => {
  assert.equal(literalEntities('[a &amp; b](https://example.org/?a=1&amp;b=2) &lt;'),
    '[a \\&amp; b](https://example.org/?a=1&amp;b=2) \\&lt;');
});

test('leaves an angle-bracket, image and parenthesised destination alone', () => {
  assert.equal(literalEntities('[x](<https://example.org/?a&amp;b>)'), '[x](<https://example.org/?a&amp;b>)');
  assert.equal(literalEntities('![FAKE](/p?a=1&amp;b=2)'), '![FAKE](/p?a=1&amp;b=2)');
  assert.equal(literalEntities('[x](https://example.org/A_(B)&amp;c) &amp;'),
    '[x](https://example.org/A_(B)&amp;c) \\&amp;');
});

test('leaves an autolink alone', () => {
  assert.equal(literalEntities('<https://example.org/?a=1&amp;b=2> &amp;'), '<https://example.org/?a=1&amp;b=2> \\&amp;');
});

test('leaves a link reference definition destination alone', () => {
  assert.equal(literalEntities('[ref]: https://example.org/?a&amp;b\n\n&amp;'), '[ref]: https://example.org/?a&amp;b\n\n\\&amp;');
});

test('escapes after a bracket or angle bracket that does not start a link', () => {
  assert.equal(literalEntities('\\](x&amp;)'), '\\](x\\&amp;)');
  assert.equal(literalEntities('<b>&amp;</b>'), '<b>\\&amp;</b>');
});

test('gives an empty string for empty, null and undefined', () => {
  assert.equal(literalEntities(''), '');
  assert.equal(literalEntities(null), '');
  assert.equal(literalEntities(undefined), '');
});

// The escape belongs on the way in, where the provider's own typing is known. On the way out it
// would also reach bodies no editor wrote: an eForm stores its message HTML-encoded ("O&#39;Brien"),
// and escaping that at view time shows the entity instead of the apostrophe (#7425 review).
const fs = require('node:fs');
const path = require('node:path');
const messengerJsp = name => fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/WEB-INF/jsp/messenger', name), 'utf8');

test('the message view shows the stored body without escaping it again', () => {
  const view = messengerJsp('ViewMessage.jsp');
  assert.doesNotMatch(view, /literalEntities|messengerMarkdown\.js/);
});

test('the compose page escapes what the editor gives before it is sent', () => {
  const compose = messengerJsp('CreateMessage.jsp');
  assert.doesNotMatch(compose, /\.value\s*=\s*editor\.getMarkdown\(\)/, 'a raw editor body is copied into the form');
  assert.equal(compose.match(/\.value\s*=\s*editorMarkdown\(\)/g)?.length, 2, 'both send paths copy the escaped body');
  assert.match(compose, /function editorMarkdown\(\)\s*\{[^}]*carlosMessengerMarkdown\.literalEntities\(/);
});

test('the compose page restores a draft or quote without escaping it again', () => {
  const compose = messengerJsp('CreateMessage.jsp');
  const restore = compose.slice(compose.indexOf('editor.setMarkdown('), compose.indexOf('editor.moveCursorToStart()'));
  assert.ok(restore.length > 0, 'the restore call was not found');
  assert.doesNotMatch(restore, /literalEntities/);
});
