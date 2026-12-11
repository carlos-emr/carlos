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
 * Searching the chart's boxes (#4349). Every box renderer draws its records as the one list in
 * the box's body (ul > li), so the search works on what is already on the page: no request, and
 * a row matches on exactly the text the provider can read in it or in its detail card (data-tip).
 * A row that does not match is hidden; in one that does, the matching text is wrapped in
 * <mark class="cs-hit">. A row that matches only in its detail card (a vaccine's full name, a
 * reaction) has no text to mark, so it carries the class cs-hit-tip instead, and the provider
 * knows to hover it. Marks are built from text nodes only, never from markup, and are taken
 * out again (the text put back as it was) before every new search.
 *
 * The encounter notes are not searched here: they are the legacy eChart in a frame, which loads
 * them in pages and shows long notes shortened, so a search of its page would miss matches
 * without saying so.
 */
(function (root) {
  'use strict';

  // Shorter queries match nearly every row, so the search starts at two characters.
  var MIN_LENGTH = 2;
  var HIT = 'cs-hit';
  var TIP_HIT = 'cs-hit-tip';

  function hasClass(node, name) {
    return (' ' + (node.className || '') + ' ').indexOf(' ' + name + ' ') !== -1;
  }

  function setClass(node, name, on) {
    var rest = String(node.className || '').split(/\s+/).filter(function (c) {
      return c && c !== name;
    });
    if (on) {
      rest.push(name);
    }
    node.className = rest.join(' ');
  }

  /** @return the query to search for, lower case, or '' while there is nothing to search */
  function queryOf(raw) {
    var q = String(raw === null || raw === undefined ? '' : raw).trim().toLowerCase();
    return q.length >= MIN_LENGTH ? q : '';
  }

  /** @return the box body's list of rows, or null for a box that has none (a message, Ocean) */
  function listOf(body) {
    var kids = (body && body.children) || [];
    for (var i = 0; i < kids.length; i++) {
      if (kids[i].tagName === 'UL') {
        return kids[i];
      }
    }
    return null;
  }

  function isHit(node) {
    return node.nodeType === 1 && node.tagName === 'MARK' && hasClass(node, HIT);
  }

  /** Puts back the text of every mark under node, joining the pieces a mark split. */
  function unmark(node) {
    var kids = Array.prototype.slice.call(node.childNodes || []);
    var touched = false;
    kids.forEach(function (kid) {
      if (isHit(kid)) {
        node.insertBefore(node.ownerDocument.createTextNode(kid.textContent), kid);
        node.removeChild(kid);
        touched = true;
      } else if (kid.nodeType === 1) {
        unmark(kid);
      }
    });
    if (touched) {
      join(node);
    }
  }

  /** Joins neighbouring text nodes (what Node.normalize does, for this one parent). */
  function join(node) {
    var kids = Array.prototype.slice.call(node.childNodes);
    for (var i = 1; i < kids.length; i++) {
      if (kids[i].nodeType === 3 && kids[i - 1].nodeType === 3) {
        kids[i].data = kids[i - 1].data + kids[i].data;
        node.removeChild(kids[i - 1]);
      }
    }
  }

  // Work in folded text for matching, but always return offsets in the original
  // string. For example, U+0130 expands to two code points on lowercasing.
  function spans(text, words) {
    var lower = text.toLowerCase();
    var offsets = [];
    if (text.length !== lower.length) {
      var original = 0;
      Array.from(text).forEach(function (ch) {
        var size = ch.toLowerCase().length;
        for (var i = 0; i < size; i++) {
          offsets.push(original);
        }
        original += ch.length;
      });
      offsets.push(original);
    }
    var matches = [];
    var from = 0;
    while (from < lower.length) {
      var best = -1;
      var size = 0;
      words.forEach(function (word) {
        var at = word ? lower.indexOf(word, from) : -1;
        if (at !== -1 && (best === -1 || at < best || (at === best && word.length > size))) {
          best = at;
          size = word.length;
        }
      });
      if (best === -1) {
        break;
      }
      from = best + size;
      if (offsets.length) {
        while (from < lower.length && offsets[from] === offsets[from - 1]) {
          from++;
        }
        matches.push([offsets[best], offsets[from]]);
      } else {
        matches.push([best, from]);
      }
    }
    return matches;
  }

  /**
   * Wraps every occurrence of q (lower case) in the text under node in a mark.
   *
   * @return {number} how many of the marks it made can be seen
   */
  function mark(node, q) {
    var doc = node.ownerDocument;
    var made = 0;
    Array.prototype.slice.call(node.childNodes || []).forEach(function (kid) {
      if (kid.nodeType === 1) {
        // Marks in screen-reader-only words (a prevention's status) are made but not seen, so
        // they do not count: such a row also gets the "hover me" edge.
        var inner = mark(kid, q);
        made += hasClass(kid, 'visually-hidden') ? 0 : inner;
        return;
      }
      if (kid.nodeType !== 3) {
        return;
      }
      var text = kid.data;
      var matches = spans(text, [q]);
      if (!matches.length) {
        return;
      }
      var from = 0;
      matches.forEach(function (span) {
        if (span[0] > from) {
          node.insertBefore(doc.createTextNode(text.slice(from, span[0])), kid);
        }
        var hit = doc.createElement('mark');
        hit.className = HIT;
        hit.appendChild(doc.createTextNode(text.slice(span[0], span[1])));
        node.insertBefore(hit, kid);
        made++;
        from = span[1];
      });
      if (from < text.length) {
        node.insertBefore(doc.createTextNode(text.slice(from)), kid);
      }
      node.removeChild(kid);
    });
    return made;
  }

  /**
   * Shows the rows of one box that match q and hides the others; q '' shows every row again.
   *
   * @param {Element} body the box's body
   * @param {string} q a query from queryOf, or ''
   * @return {?{total: number, matched: number}} the box's rows and how many match (all of them
   *         when q is ''), or null when the box has no rows to search
   */
  function filter(body, q) {
    var list = listOf(body);
    if (!list) {
      return null;
    }
    var rows = list.children;
    var matched = 0;
    for (var i = 0; i < rows.length; i++) {
      var row = rows[i];
      unmark(row);
      var text = (row.textContent + '\n' + (row.getAttribute('data-tip') || '')).toLowerCase();
      var match = !q || text.indexOf(q) !== -1;
      row.hidden = !match;
      var marked = match && q ? mark(row, q) : 0;
      setClass(row, TIP_HIT, !!q && match && marked === 0);
      if (match) {
        matched++;
      }
    }
    return { total: rows.length, matched: matched };
  }

  var api = {
    MIN_LENGTH: MIN_LENGTH,
    queryOf: queryOf,
    spans: spans,
    filter: filter
  };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.search = api;
  }
})(typeof window !== 'undefined' ? window : this);
