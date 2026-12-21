/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
/*
 * Messenger stores a message body as Markdown and shows it with Toast UI, which decodes HTML
 * entities as CommonMark says to. A provider who typed "&amp;" saw "&" (#7425, finding 359).
 * literalEntities() puts a Markdown backslash escape before every entity-shaped "&" outside
 * code, so the viewer shows the text exactly as typed. Code is left alone, because CommonMark
 * never decodes entities there: code spans, fenced blocks (also inside a quote or a list item)
 * and indented code blocks, which the editor's Markdown tab can hold. Link destinations, autolinks and reference
 * definitions are left alone too, so a link points where it did. An "&" already escaped by an odd
 * run of backslashes is not escaped again.
 *
 * The compose page applies it to the editor's Markdown when a message is sent, never the viewer:
 * a body the editor did not write (an eForm stores its message HTML-encoded, "O&#39;Brien") must
 * still be decoded when it is shown.
 */
(function (root) {
    'use strict';

    var ENTITY = /^&(?:[A-Za-z][A-Za-z0-9]*|#[0-9]+|#[xX][0-9A-Fa-f]+);/;
    // Block structure, read line by line after any blockquote markers: a fence may sit in a quote or
    // a list item, and four columns of indent open a code block after a blank line, outside a list.
    var QUOTE = /^(?: {0,3}>[ \t]?)*/;
    var FENCE = /^[ \t]*(?:(?:[-*+]|\d{1,9}[.)])[ \t]+)?(`{3,}|~{3,})(.*)$/;
    var LIST_MARKER = /^([ \t]*)([-*+]|\d{1,9}[.)])([ \t]+|$)/;

    // The column a line's text starts at, a tab advancing to the next multiple of four.
    function indentOf(content) {
        var column = 0;
        for (var i = 0; i < content.length; i++) {
            var ch = content.charAt(i);
            if (ch === ' ') column++;
            else if (ch === '\t') column += 4 - column % 4;
            else break;
        }
        return column;
    }

    // The column a list item's text starts at: past the marker and up to four spaces after it.
    function listContentColumn(marker) {
        var after = marker[3].length;
        return indentOf(marker[1]) + marker[2].length + (after >= 1 && after <= 4 ? after : 1);
    }

    // A link destination is not text the reader sees, and an "&" there must stay as the editor wrote
    // it: CommonMark decodes an entity in a destination into the URL, and keeps a backslash in an
    // autolink as part of the URL. These give the index after a destination that starts at i, or -1.
    var AUTOLINK = /^<[A-Za-z][A-Za-z0-9+.\-]{1,31}:[^<>\s]*>/;
    var REFERENCE = /^(?: {0,3}>[ \t]?)* {0,3}\[(?:[^\]\\\n]|\\.)+\]:[ \t]*(?:\n(?: {0,3}>[ \t]?)*)?[ \t]*(?:<[^<>\n]*>|\S+)/;

    function destinationEnd(text, i) {
        if (text.charAt(i) === '<') {
            var close = text.indexOf('>', i);
            var newline = text.indexOf('\n', i);
            return close > i && (newline < 0 || close < newline) ? close + 1 : -1;
        }
        var depth = 0;
        var end = i;
        for (; end < text.length; end++) {
            var ch = text.charAt(end);
            if (/\s/.test(ch)) break;
            if (ch === '\\') { end++; continue; }
            if (ch === '(') depth++;
            if (ch === ')' && depth-- === 0) break;
        }
        return end > i ? end : -1;
    }

    function isEscaped(text, at) {
        var count = 0;
        while (at - count - 1 >= 0 && text.charAt(at - count - 1) === '\\') count++;
        return count % 2 === 1;
    }

    // Whether the "]" at i closes link text: an unescaped "[" before it in the same paragraph,
    // counting nested brackets.
    function closesLinkText(text, i) {
        var depth = 0;
        for (var k = i - 1; k >= 0; k--) {
            var ch = text.charAt(k);
            if (ch === '\n' && text.charAt(k - 1) === '\n') return false;
            if ((ch !== '[' && ch !== ']') || isEscaped(text, k)) continue;
            if (ch === ']') depth++;
            else if (depth-- === 0) return true;
        }
        return false;
    }

    // Whether an inline link whose destination ends at i is closed: optional whitespace, an
    // optional title in quotes or parentheses, then ")".
    var LINK_TAIL = /^[ \t]*\n?[ \t]*(?:(?:"(?:[^"\\]|\\.)*"|'(?:[^'\\]|\\.)*'|\((?:[^()\\]|\\.)*\))[ \t]*\n?[ \t]*)?\)/;

    // Where a link destination, autolink or reference definition starting at i ends, or -1.
    function protectedEnd(text, i) {
        var ch = text.charAt(i);
        if (ch === '<') {
            var autolink = AUTOLINK.exec(text.slice(i));
            return autolink ? i + autolink[0].length : -1;
        }
        if (ch === ']' && text.charAt(i + 1) === '(') {
            if (!closesLinkText(text, i)) return -1;
            var start = i + 2;
            while (text.charAt(start) === ' ' || text.charAt(start) === '\t') start++;
            var end = destinationEnd(text, start);
            return end > 0 && LINK_TAIL.test(text.slice(end)) ? end : -1;
        }
        if (i === 0 || text.charAt(i - 1) === '\n') {
            var reference = REFERENCE.exec(text.slice(i));
            return reference ? i + reference[0].length : -1;
        }
        return -1;
    }

    // Escapes entity-shaped "&" in text outside code spans. `spans` maps each index inside a code
    // span to the span's end; `masked` is the text with every span's characters other than line
    // breaks replaced, so link brackets are read across the spans but never from inside one.
    function escapeText(text, masked, spans) {
        var out = '';
        var backslashes = 0;
        for (var i = 0; i < text.length; i++) {
            if (spans[i]) {
                out += text.slice(i, spans[i]);
                i = spans[i] - 1;
                backslashes = 0;
                continue;
            }
            var ch = text.charAt(i);
            if (backslashes % 2 === 0) {
                var end = protectedEnd(masked, i);
                if (end > i) {
                    if (spans[end - 1]) end = spans[end - 1];
                    out += text.slice(i, end);
                    i = end - 1;
                    backslashes = 0;
                    continue;
                }
                if (ch === '&' && ENTITY.test(text.slice(i))) out += '\\';
            }
            out += ch;
            backslashes = ch === '\\' ? backslashes + 1 : 0;
        }
        return out;
    }

    function runLength(text, at) {
        var end = at;
        while (text.charAt(end) === '`') end++;
        return end - at;
    }

    // Text outside fenced blocks: escape everything but code spans. A code span opens with a run
    // of n backticks and closes at the next run of exactly n; an unmatched run is plain text.
    function escapeInline(text) {
        var spans = [];
        var masked = '';
        var plainStart = 0;
        var i = 0;
        while (i < text.length) {
            if (text.charAt(i) !== '`') { i++; continue; }
            var length = runLength(text, i);
            var close = -1;
            for (var j = i + length; j < text.length;) {
                if (text.charAt(j) !== '`') { j++; continue; }
                var candidate = runLength(text, j);
                if (candidate === length) { close = j; break; }
                j += candidate;
            }
            if (close < 0) { i += length; continue; }
            var spanEnd = close + length;
            masked += text.slice(plainStart, i);
            for (var k = i; k < spanEnd; k++) {
                spans[k] = spanEnd;
                masked += text.charAt(k) === '\n' ? '\n' : 'x';
            }
            i = plainStart = spanEnd;
        }
        return escapeText(text, masked + text.slice(plainStart), spans);
    }

    function openingFence(content) {
        var match = FENCE.exec(content);
        // A backtick fence's info string has no backtick: "```a``` b" is a code span.
        if (!match || (match[1].charAt(0) === '`' && match[2].indexOf('`') >= 0)) return null;
        return match[1];
    }

    function closesFence(content, fence) {
        var match = /^[ \t]*(`{3,}|~{3,})[ \t]*$/.exec(content);
        return !!match && match[1].charAt(0) === fence.charAt(0) && match[1].length >= fence.length;
    }

    function literalEntities(markdown) {
        if (markdown === null || markdown === undefined) return '';
        var lines = String(markdown).split(/(?<=\n)/);
        var out = '';
        var pending = '';
        var fence = null;
        var indentedCode = false;
        var listColumn = -1;
        var previousBlank = true;
        lines.forEach(function (line) {
            var content = line.replace(/\r?\n$/, '').slice(QUOTE.exec(line)[0].length);
            var blank = content.trim() === '';
            if (fence) {
                out += line;
                if (closesFence(content, fence)) fence = null;
                return;
            }
            var opening = openingFence(content);
            if (opening) {
                out += escapeInline(pending) + line;
                pending = '';
                fence = opening;
                indentedCode = false;
                previousBlank = false;
                return;
            }
            // Four columns past the enclosing list item's text (or the margin) open a code block,
            // but only after a blank line: an indented line otherwise continues a paragraph.
            var indent = indentOf(content);
            if (!blank && indent >= Math.max(listColumn, 0) + 4 && (previousBlank || indentedCode)) {
                out += escapeInline(pending) + line;
                pending = '';
                indentedCode = true;
                previousBlank = false;
                return;
            }
            if (!blank) {
                indentedCode = false;
                var marker = LIST_MARKER.exec(content);
                if (marker) listColumn = listContentColumn(marker);
                else if (previousBlank && indent < Math.max(listColumn, 1)) listColumn = -1;
            }
            pending += line;
            previousBlank = blank;
        });
        return out + escapeInline(pending);
    }

    var api = {literalEntities: literalEntities};
    if (typeof module !== 'undefined' && module.exports) module.exports = api;
    else root.carlosMessengerMarkdown = api;
}(typeof window === 'undefined' ? globalThis : window));
