/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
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

test('leaves a reference definition inside a quote alone', () => {
  assert.equal(literalEntities('> [ref]: /report?a=1&amp;b=2\n>\n> [report][ref] &amp;'),
    '> [ref]: /report?a=1&amp;b=2\n>\n> [report][ref] \\&amp;');
});

test('leaves a quoted reference destination on the next quoted line alone', () => {
  assert.equal(literalEntities('> [ref]:\n> /report?a=1&amp;b=2\n>\n> [report][ref] &amp;'),
    '> [ref]:\n> /report?a=1&amp;b=2\n>\n> [report][ref] \\&amp;');
});

test('escapes after a bracket or angle bracket that does not start a link', () => {
  assert.equal(literalEntities('\\](x&amp;)'), '\\](x\\&amp;)');
  assert.equal(literalEntities('<b>&amp;</b>'), '<b>\\&amp;</b>');
});

// WYSIWYG text keeps "[" and "](" as typed, so the helper sees them: only a complete inline link
// has a destination to leave alone (#7455 review).
test('escapes the text of an unopened or unfinished inline link', () => {
  assert.equal(literalEntities('](AT&amp;T)'), '](AT\\&amp;T)');
  assert.equal(literalEntities('[report](/report?a=1&amp;b=2'), '[report](/report?a=1\\&amp;b=2');
  assert.equal(literalEntities('[a] then ](x&amp;y)'), '[a] then ](x\\&amp;y)');
});

test('leaves the destination of a complete inline link with a title alone', () => {
  assert.equal(literalEntities('[x](/a?b=1&amp;c=2 "FAKE title")'), '[x](/a?b=1&amp;c=2 "FAKE title")');
  assert.equal(literalEntities('[x [y]](/a&amp;b)'), '[x [y]](/a&amp;b)');
});

// A code span binds tighter than link brackets: a span in the link text does not hide the "[",
// and a bracket inside a span is not a link bracket.
test('leaves the destination of a link whose text holds a code span alone', () => {
  assert.equal(literalEntities('[`FAKE` report](/r?q=O&amp;#39;x) AT&amp;T'),
    '[`FAKE` report](/r?q=O&amp;#39;x) AT\\&amp;T');
  assert.equal(literalEntities('[`]` FAKE](/r&amp;s)'), '[`]` FAKE](/r&amp;s)');
});

test('leaves a destination holding a backtick alone when a code span follows the link', () => {
  assert.equal(literalEntities('[report](/r?q=O&#39;x`a) and `code`'), '[report](/r?q=O&#39;x`a) and `code`');
  assert.equal(literalEntities('[r](/a`b&amp;c) AT&amp;T `x`'), '[r](/a`b&amp;c) AT\\&amp;T `x`');
});

// A code span that opens before the "](" wins: CommonMark reads inline content left to right.
test('treats a code span that opens in the link text and runs past "](" as code', () => {
  assert.equal(literalEntities('[a `b](c&amp;d` AT&amp;T)'), '[a `b](c&amp;d` AT\\&amp;T)');
});

test('escapes between backticks a backslash keeps from opening a code span', () => {
  assert.equal(literalEntities('\\`AT&amp;T\\`'), '\\`AT\\&amp;T\\`');
});

test('escapes after a bracket that sits inside a code span', () => {
  assert.equal(literalEntities('`[` FAKE](AT&amp;T)'), '`[` FAKE](AT\\&amp;T)');
});

// The editor's Markdown tab can hold code blocks a line-start fence does not open: an indented
// block, or a fence inside a quote or a list item. CommonMark shows a backslash there literally.
test('leaves an indented code block alone', () => {
  assert.equal(literalEntities('    &amp;'), '    &amp;');
  assert.equal(literalEntities('text &amp;\n\n    &amp; code\n\tx &lt;\n\nafter &lt;'),
    'text \\&amp;\n\n    &amp; code\n\tx &lt;\n\nafter \\&lt;');
});

test('escapes an indented line that continues a paragraph or a list item', () => {
  assert.equal(literalEntities('para\n    &amp;'), 'para\n    \\&amp;');
  assert.equal(literalEntities('- item\n\n    &amp; more'), '- item\n\n    \\&amp; more');
});

test('leaves an indented code block inside a list item alone', () => {
  assert.equal(literalEntities('- item\n\n      &amp;'), '- item\n\n      &amp;');
  assert.equal(literalEntities('1. item\n\n       &amp;\n\n   more &lt;'), '1. item\n\n       &amp;\n\n   more \\&lt;');
});

test('escapes a nested list item indented by four spaces', () => {
  assert.equal(literalEntities('* a &amp;\n    * b &amp;\n\n    * c &lt;'), '* a \\&amp;\n    * b \\&amp;\n\n    * c \\&lt;');
});

test('leaves a fence inside a quote or a list item alone', () => {
  assert.equal(literalEntities('> ```\n> &amp;\n> ```\n> &lt;'), '> ```\n> &amp;\n> ```\n> \\&lt;');
  assert.equal(literalEntities('- ```\n  &amp;\n  ```\n- &lt;'), '- ```\n  &amp;\n  ```\n- \\&lt;');
});

test('treats a backtick run with a backtick after it as a code span, not a fence', () => {
  assert.equal(literalEntities('```&amp;``` &lt;'), '```&amp;``` \\&lt;');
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
const messengerJs = name => fs.readFileSync(
  path.join(__dirname, '../src/main/webapp/js/messenger', name), 'utf8');

test('the message view shows the stored body without escaping it again', () => {
  const view = messengerJsp('ViewMessage.jsp');
  assert.doesNotMatch(view, /literalEntities|messengerMarkdown\.js/);
  assert.doesNotMatch(messengerJs('viewMessage.js'), /literalEntities|messengerMarkdown\.js/);
});

test('the compose page escapes what the editor gives before it is sent', () => {
  const composeJsp = messengerJsp('CreateMessage.jsp');
  assert.match(composeJsp, /<carlos:script\s+src="\/share\/javascript\/messengerMarkdown\.js"/);
  assert.match(composeJsp, /<carlos:script\s+src="\/js\/messenger\/createMessage\.js"/);
  assert.doesNotMatch(composeJsp, /editor\.getMarkdown\(/);
  const compose = messengerJs('createMessage.js');
  assert.doesNotMatch(compose, /\.value\s*=\s*editor\.getMarkdown\(\)/, 'a raw editor body is copied into the form');
  assert.match(compose, /function writeToMessage\(\)\s*\{[^}]*field\.value\s*=\s*editorMarkdown\(\);/);
  assert.match(compose, /'messenger\.prepareSend':\s*\([^)]*\)\s*=>\s*\{\s*writeToMessage\(\);/);
  assert.match(compose, /function validateFields\(form\)\s*\{\s*writeToMessage\(\);/);
  assert.match(compose, /'messenger\.sendAndArchive':[\s\S]*?validateFields\(form\)/);
  assert.match(compose, /function editorMarkdown\(\)\s*\{[^}]*carlosMessengerMarkdown\.literalEntities\(/);
});

// In the Markdown tab the author writes CommonMark and sees it previewed with entities decoded,
// exactly as the viewer will show it; only text typed in the WYSIWYG tab needs escaping.
test('the compose page escapes only what the WYSIWYG tab gives', () => {
  const compose = messengerJs('createMessage.js');
  assert.match(compose, /function editorMarkdown\(\)\s*\{[^}]*editor\.isWysiwygMode\(\)[^}]*literalEntities\(/);
});

test('the compose page restores a draft or quote without escaping it again', () => {
  const compose = messengerJs('createMessage.js');
  const restore = compose.slice(compose.indexOf('editor.setMarkdown('), compose.indexOf('editor.moveCursorToStart()'));
  assert.ok(restore.length > 0, 'the restore call was not found');
  assert.doesNotMatch(restore, /literalEntities/);
});
