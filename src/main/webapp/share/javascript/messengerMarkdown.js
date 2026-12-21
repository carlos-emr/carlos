/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
/*
 * Messenger stores a message body as Markdown and shows it with Toast UI, which decodes HTML
 * entities as CommonMark says to. A provider who typed "&amp;" saw "&" (#7425, finding 359).
 * literalEntities() puts a Markdown backslash escape before every entity-shaped "&" outside
 * code, so the viewer shows the text exactly as typed. Code spans and fenced blocks are left
 * alone: CommonMark never decodes entities there. An "&" already escaped by an odd run of
 * backslashes is left alone too.
 *
 * The compose page applies it to the editor's Markdown when a message is sent, never the viewer:
 * a body the editor did not write (an eForm stores its message HTML-encoded, "O&#39;Brien") must
 * still be decoded when it is shown.
 */
(function (root) {
    'use strict';

    var ENTITY = /^&(?:[A-Za-z][A-Za-z0-9]*|#[0-9]+|#[xX][0-9A-Fa-f]+);/;
    var FENCE = /^ {0,3}(`{3,}|~{3,})/;

    function escapeText(text) {
        var out = '';
        var backslashes = 0;
        for (var i = 0; i < text.length; i++) {
            var ch = text.charAt(i);
            if (ch === '&' && backslashes % 2 === 0 && ENTITY.test(text.slice(i))) out += '\\';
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
        var out = '';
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
            out += escapeText(text.slice(plainStart, i)) + text.slice(i, close + length);
            i = plainStart = close + length;
        }
        return out + escapeText(text.slice(plainStart));
    }

    function literalEntities(markdown) {
        if (markdown === null || markdown === undefined) return '';
        var lines = String(markdown).split(/(?<=\n)/);
        var out = '';
        var pending = '';
        var fence = null;
        lines.forEach(function (line) {
            if (fence) {
                out += line;
                var closing = line.match(FENCE);
                if (closing && closing[1].charAt(0) === fence.charAt(0) && closing[1].length >= fence.length
                        && line.slice(closing[0].length).trim() === '') {
                    fence = null;
                }
                return;
            }
            var opening = line.match(FENCE);
            if (opening) {
                out += escapeInline(pending) + line;
                pending = '';
                fence = opening[1];
                return;
            }
            pending += line;
        });
        return out + escapeInline(pending);
    }

    var api = {literalEntities: literalEntities};
    if (typeof module !== 'undefined' && module.exports) module.exports = api;
    else root.carlosMessengerMarkdown = api;
}(typeof window === 'undefined' ? globalThis : window));
