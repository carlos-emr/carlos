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
 * The chart search over the encounter notes (#4349). The notes are the legacy eChart in a frame,
 * which loads them in pages and shortens long ones, so they are searched on the server
 * (encounter/chartspace/noteSearch: the same notes the legacy list may show, all of them); a note
 * matches when it has every word, in any order. The words go in a POST body, never in a URL. The matches are listed above the notes frame, newest
 * first; choosing one scrolls the frame to that note, loading the older notes first when it is not
 * on the page yet. Everything is built with text nodes; the matching words are marked.
 */
(function (root) {
  'use strict';

  // Waits for typing to pause before asking the server; the boxes are searched at once.
  var DELAY_MS = 300;
  var SEARCH_TIMEOUT_MS = 30000;
  // How long to wait for the frame to load every note when a chosen note is not on the page.
  var FIND_TRIES = 50;
  var FIND_EVERY_MS = 300;
  var FLASH_MS = 2000;
  // How long the legacy loader takes to restore its scroll position after inserting notes.
  var SETTLE_MS = 600;

  function el(doc, tag, className, text) {
    var node = doc.createElement(tag);
    if (className) {
      node.className = className;
    }
    if (text !== undefined) {
      node.textContent = text;
    }
    return node;
  }

  /**
   * The query's words, as the server splits them (ChartSpaceNoteSearchLoader.words): lower case,
   * split at anything that is not a letter or a digit.
   */
  function words(q) {
    var out = [];
    String(q || '').toLowerCase().split(/[^\p{L}\p{N}]+/u).forEach(function (w) {
      if (w && out.indexOf(w) === -1) {
        out.push(w);
      }
    });
    return out;
  }

  /** Appends text to parent with every occurrence of the query's words in a mark. */
  function marked(doc, parent, text, q) {
    var search = typeof module === 'object' && module.exports ? require('./chartspace-search.js') : root.ChartSpace.search;
    var from = 0;
    search.spans(text, words(q)).forEach(function (span) {
      if (span[0] > from) {
        parent.appendChild(doc.createTextNode(text.slice(from, span[0])));
      }
      parent.appendChild(el(doc, 'mark', 'cs-hit', text.slice(span[0], span[1])));
      from = span[1];
    });
    if (from < text.length) {
      parent.appendChild(doc.createTextNode(text.slice(from)));
    }
    return parent;
  }

  function fmt(pattern, args) {
    return String(pattern || '').replace(/\{(\d)\}/g, function (match, index) {
      return args[index] !== undefined ? String(args[index]) : match;
    });
  }

  /**
   * Wires the notes search; returns null when the page has no place for the matches.
   *
   * @param {object} options doc, contextPath, demographicNo, i18n, and onResult(total or null),
   *        called with the number of matching notes once known, null while unknown
   * @return {?{search: function(string)}} search('') clears the list
   */
  function attach(options) {
    var doc = options.doc || root.document;
    var host = doc.getElementById('cs-note-hits');
    if (!host || typeof root.fetch !== 'function') {
      return null;
    }
    var i18n = options.i18n || {};
    var onResult = typeof options.onResult === 'function' ? options.onResult : function () {};
    var timer = null;
    var seq = 0;
    // A new search (the box was empty) reloads the notes; refining it uses those kept on the server.
    var fresh = true;
    // The latest jump to a note: one still waiting for the notes to load, or about to scroll again,
    // gives way to a newer one (another hit, or another search) rather than scroll back.
    var navigation = 0;

    /**
     * The CSRF token for the search. The page's own token request (csrf-token.jspf) is waited for;
     * when it failed, the token is asked for again, within a time limit (carlosEnsureCsrfParam),
     * so a later search is not sent with the same empty token and refused.
     */
    function csrfToken() {
      var ready = root.csrfTokenReady ? Promise.resolve(root.csrfTokenReady).catch(function () {}) : Promise.resolve();
      return ready.then(function () {
        if (typeof root.carlosEnsureCsrfParam !== 'function') {
          var input = doc.querySelector('input[name="CSRF-TOKEN"]');
          return input ? input.value : '';
        }
        return root.carlosEnsureCsrfParam(new root.URLSearchParams(), options.contextPath).then(function (params) {
          return params.get('CSRF-TOKEN');
        });
      });
    }

    function clear() {
      while (host.firstChild) {
        host.removeChild(host.firstChild);
      }
    }

    function show(nodes) {
      clear();
      nodes.forEach(function (node) {
        host.appendChild(node);
      });
      host.hidden = nodes.length === 0;
    }

    /** What a search sends: the window's chart context too, so the notes found are its program's. */
    function searchFields(q, reload) {
      var fields = { demographicNo: String(options.demographicNo), q: q };
      if (typeof options.chartContext === 'string' && options.chartContext) {
        fields.chartContext = options.chartContext;
      }
      if (reload) {
        fields.fresh = '1';
      }
      return fields;
    }

    function request(q, reload) {
      return csrfToken().then(function (token) {
        return root.fetch(options.contextPath + '/encounter/chartspace/noteSearch', {
          method: 'POST',
          credentials: 'same-origin',
          // fetch() is not hijacked by CSRFGuard's script: the token goes in the header itself.
          headers: { 'CSRF-TOKEN': token, 'X-Requested-With': 'XMLHttpRequest' },
          body: new root.URLSearchParams(searchFields(q, reload))
        });
      }).then(function (response) {
        var type = response.headers.get('Content-Type') || '';
        if (!response.ok || type.indexOf('application/json') !== 0) {
          throw new Error('note search failed');
        }
        return response.json();
      });
    }

    function render(result, q) {
      if (!result || !Array.isArray(result.hits) || !Number.isSafeInteger(result.total)
          || result.total < result.hits.length || (result.total > 0 && !result.hits.length)) {
        throw new Error('incomplete note search');
      }
      var hits = result.hits;
      var total = result.total;
      onResult(total);
      if (!total) {
        show([el(doc, 'p', 'cs-note-hits-head', i18n.notesNone || '')]);
        return;
      }
      var head = el(doc, 'p', 'cs-note-hits-head',
        fmt(total > hits.length ? i18n.notesFoundSome : i18n.notesFound, [total, hits.length]));
      var list = el(doc, 'ul', 'cs-note-hits-list');
      hits.forEach(function (hit) {
        var item = el(doc, 'li');
        var button = el(doc, 'button', 'cs-note-hit');
        button.setAttribute('type', 'button');
        button.appendChild(el(doc, 'span', 'cs-note-hit-date', String(hit.date || '')));
        button.appendChild(el(doc, 'span', 'cs-note-hit-by', String(hit.provider || '')));
        button.appendChild(marked(doc, el(doc, 'span', 'cs-note-hit-text'), String(hit.snippet || ''), q));
        if (typeof hit.anchor === 'string' && hit.anchor) {
          button.addEventListener('click', function () {
            jump(hit.anchor);
          });
        } else {
          button.disabled = true;
        }
        item.appendChild(button);
        list.appendChild(item);
      });
      show([head, list]);
    }

    function note(message) {
      var old = host.querySelector('.cs-note-hits-msg');
      if (old) {
        old.parentNode.removeChild(old);
      }
      if (message) {
        host.insertBefore(el(doc, 'p', 'cs-note-hits-msg', message), host.firstChild);
      }
    }

    /** Scrolls the notes frame to a note, loading every note first when it is not on the page. */
    function jump(anchor) {
      var frame = doc.getElementById('cs-notes-frame');
      var win;
      var frameDoc;
      try {
        win = frame.contentWindow;
        frameDoc = frame.contentDocument;
      } catch (e) {
        return;
      }
      if (!frameDoc) {
        return;
      }
      note('');
      var tries = 0;
      var askedForAll = false;
      var mine = ++navigation;
      (function find() {
        if (mine !== navigation) {
          return;
        }
        // While the frame is still loading notes its loader moves the scroll position when each batch
        // lands (notesLoadsInFlight, newCaseManagementView.js.jsp), so wait for it to finish.
        if (typeof win.notesLoadsInFlight === 'number' && win.notesLoadsInFlight > 0 && ++tries <= FIND_TRIES) {
          root.setTimeout(find, FIND_EVERY_MS);
          return;
        }
        var target = frameDoc.getElementById('n' + anchor);
        if (target) {
          var card = target.parentNode && target.parentNode.className
            && String(target.parentNode.className).indexOf('note') !== -1 ? target.parentNode : target;
          if (typeof card.getClientRects === 'function' && !card.getClientRects().length) {
            // On the page but not drawn: the frame hides it (a filter, or hidden document notes).
            note(i18n.notesNotShown || '');
            return;
          }
          note('');
          // From its top: a long note is read from its beginning, and may be taller than the frame.
          card.scrollIntoView({ block: 'start' });
          if (askedForAll) {
            // The legacy loader puts its own scroll position back once a batch is in; scroll again
            // after it has.
            root.setTimeout(function () {
              if (mine === navigation) {
                card.scrollIntoView({ block: 'start' });
              }
            }, SETTLE_MS);
          }
          card.style.boxShadow = '0 0 0 3px #ffcc00';
          root.setTimeout(function () {
            card.style.boxShadow = '';
          }, FLASH_MS);
          return;
        }
        if (!askedForAll && typeof win.notesLoadAll === 'function') {
          askedForAll = true;
          note(i18n.notesLoading || '');
          win.notesLoadAll();
        }
        if (++tries > FIND_TRIES || !askedForAll) {
          // A filter in the notes frame can hide the note, or the frame cannot load more.
          note(i18n.notesNotShown || '');
          return;
        }
        root.setTimeout(find, FIND_EVERY_MS);
      })();
    }

    function search(q) {
      root.clearTimeout(timer);
      var mine = ++seq;
      navigation++;
      show([]);
      if (!q) {
        fresh = true;
        onResult(null);
        return;
      }
      onResult(null);
      timer = root.setTimeout(function () {
        var reload = fresh;
        fresh = false;
        // Include token acquisition and JSON parsing. A late result cannot win this race.
        var timeout;
        var expiry = new Promise(function (_, reject) {
          timeout = root.setTimeout(function () { reject(new Error('note search timeout')); }, SEARCH_TIMEOUT_MS);
        });
        Promise.race([request(q, reload), expiry]).then(function (result) {
          if (mine === seq) {
            render(result, q);
          }
        }).catch(function () {
          if (mine === seq) {
            fresh = true;
            onResult('failed');
            show([el(doc, 'p', 'cs-note-hits-msg', i18n.notesFailed || '')]);
          }
        }).finally(function () {
          root.clearTimeout(timeout);
        });
      }, DELAY_MS);
    }

    return { search: search };
  }

  var api = { attach: attach, marked: marked, words: words };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.noteHits = api;
  }
})(typeof window !== 'undefined' ? window : this);
