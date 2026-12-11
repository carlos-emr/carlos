/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */

/*
 * The encounter note editor's formatting bar (#4349), as OSCAR 19.5's "Markdown eChart" has: bold,
 * italic, heading, bullet list, numbered list and link. Each button puts Markdown marks into the
 * note's plain text around or before the selection; the note list shows them formatted
 * (NoteMarkdown) and exports take them out. Ctrl+B and Ctrl+I work too.
 *
 * The bar is added in front of any note text box (textarea name="caseNote_note") the first time
 * it gets the focus, so every way the legacy editor opens a note gets one. After a change the box
 * gets the same input, keyup and change events typing gives, so the editor's change tracking and
 * autosave see it. Labels come from window.noteFormatLabels (newEncounterLayout.jsp).
 */
(function (root) {
  'use strict';

  var BAR_CLASS = 'note-format-bar';

  /** Wraps the selection in a mark (or puts the marks at the caret): {value, start, end}. */
  function wrap(value, start, end, mark) {
    var selected = value.slice(start, end);
    var next = value.slice(0, start) + mark + selected + mark + value.slice(end);
    return { value: next, start: start + mark.length, end: end + mark.length };
  }

  /** The start of the line the position is on. */
  function lineStart(value, at) {
    return value.lastIndexOf('\n', at - 1) + 1;
  }

  /**
   * Puts a prefix before every line the selection touches: prefix(lineNumber) gives it. A line that
   * already starts with that prefix's kind is left alone.
   */
  function prefixLines(value, start, end, prefix, already) {
    var from = lineStart(value, start);
    var to = end > start && value.charAt(end - 1) === '\n' ? end - 1 : end;
    var stop = value.indexOf('\n', to);
    if (stop === -1) {
      stop = value.length;
    }
    var lines = value.slice(from, stop).split('\n');
    var added = 0;
    var firstAdded = 0;
    var out = lines.map(function (line, index) {
      if (already.test(line)) {
        return line;
      }
      var p = prefix(index + 1);
      added += p.length;
      if (index === 0) {
        firstAdded = p.length;
      }
      return p + line;
    });
    return {
      value: value.slice(0, from) + out.join('\n') + value.slice(stop),
      start: start + firstAdded,
      end: end + added
    };
  }

  /** A link: the selection becomes its words; the address is left selected to type over. */
  function link(value, start, end, words) {
    var text = value.slice(start, end) || words || 'link';
    var address = 'https://';
    var inserted = '[' + text + '](' + address + ')';
    var at = start + text.length + 3;
    return { value: value.slice(0, start) + inserted + value.slice(end), start: at, end: at + address.length };
  }

  var ACTIONS = {
    bold: function (v, s, e) { return wrap(v, s, e, '**'); },
    italic: function (v, s, e) { return wrap(v, s, e, '*'); },
    heading: function (v, s, e) { return prefixLines(v, s, s, function () { return '## '; }, /^#{1,6} /); },
    bullets: function (v, s, e) { return prefixLines(v, s, e, function () { return '- '; }, /^[-*+] /); },
    numbers: function (v, s, e) { return prefixLines(v, s, e, function (n) { return n + '. '; }, /^\d+[.)] /); },
    link: function (v, s, e, labels) { return link(v, s, e, labels.linkText); }
  };

  function apply(box, action) {
    var labels = root.noteFormatLabels || {};
    var result = ACTIONS[action](box.value, box.selectionStart, box.selectionEnd, labels);
    box.value = result.value;
    box.focus();
    box.setSelectionRange(result.start, result.end);
    // What typing would send: the legacy editor tracks changes and autosaves on these.
    var EventType = root.Event || (typeof Event === 'function' ? Event : null);
    ['input', 'keyup', 'change'].forEach(function (type) {
      if (EventType) {
        box.dispatchEvent(new EventType(type, { bubbles: true }));
      }
    });
  }

  function bar(doc, box) {
    var labels = root.noteFormatLabels || {};
    var div = doc.createElement('div');
    div.className = BAR_CLASS;
    div.setAttribute('role', 'toolbar');
    div.setAttribute('aria-label', labels.toolbar || '');
    [['bold', 'B'], ['italic', 'I'], ['heading', 'H'], ['bullets', '•'], ['numbers', '1.'], ['link', '🔗']]
      .forEach(function (b) {
        var button = doc.createElement('button');
        button.type = 'button';
        button.className = 'note-format-' + b[0];
        button.textContent = b[1];
        button.title = labels[b[0]] || '';
        button.setAttribute('aria-label', labels[b[0]] || '');
        // Keep the text box's selection: a button press would otherwise take the focus first.
        button.addEventListener('mousedown', function (event) {
          event.preventDefault();
        });
        button.addEventListener('click', function () {
          apply(box, b[0]);
        });
        div.appendChild(button);
      });
    return div;
  }

  function isNoteBox(node) {
    return node && node.tagName === 'TEXTAREA' && node.name === 'caseNote_note';
  }

  function attach(doc) {
    doc.addEventListener('focusin', function (event) {
      var box = event.target;
      if (!isNoteBox(box) || !box.parentNode) {
        return;
      }
      var before = box.previousElementSibling;
      if (!before || before.className !== BAR_CLASS) {
        box.parentNode.insertBefore(bar(doc, box), box);
      }
    });
    doc.addEventListener('keydown', function (event) {
      if (!isNoteBox(event.target) || !(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey) {
        return;
      }
      // Ctrl+I only. Ctrl+B is the encounter page's own "sign, save and bill" shortcut
      // (newCaseManagementView.js.jsp); taking it too would add bold marks to the note and then
      // sign and bill it, so bold is the toolbar button alone.
      if (String(event.key || '').toLowerCase() === 'i') {
        event.preventDefault();
        apply(event.target, 'italic');
      }
    });
  }

  var api = { wrap: wrap, prefixLines: prefixLines, link: link, attach: attach, ACTIONS: ACTIONS };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.noteFormat = api;
    if (root.document) {
      attach(root.document);
    }
  }
})(typeof window !== 'undefined' ? window : this);
