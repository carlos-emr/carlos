/**
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * faxRecipientAutocomplete.js
 *
 * Provides a vanilla-JS autocomplete for fax recipient name/fax fields backed by the
 * /fax/SearchFaxRecipient endpoint.  Results combine pharmacies and specialists; each
 * entry carries a Bootstrap 5 badge indicating its type:
 *
 *  - PHARMACY  → badge "pharmacy" (bg-info text-dark)
 *  - SPECIALIST → badge with the service description (bg-secondary)
 *
 * Usage:
 *   setupFaxRecipientAutocomplete({
 *     contextPath : '/carlos',
 *     nameInputId : 'recipient_name_input_id',
 *     faxInputId  : 'recipient_fax_input_id',
 *     dropdownId  : 'recipient_dropdown_id',   // container <div class="fax-ac-dropdown">
 *   });
 *
 * The caller is responsible for placing a positioned <div id="…" class="fax-ac-dropdown">
 * immediately after the name <input>.  A minimal CSS block is injected automatically the
 * first time this module runs.
 *
 * CSRF: the endpoint is GET-only and does not require a CSRF token.
 *
 * @since 2026-06
 */

(function () {
    'use strict';

    var _styleInjected = false;

    function injectStyles() {
        if (_styleInjected) return;
        _styleInjected = true;
        var style = document.createElement('style');
        style.textContent = [
            '.fax-ac-dropdown {',
            '  position: absolute;',
            '  z-index: 9999;',
            '  background: #fff;',
            '  border: 1px solid #ced4da;',
            '  border-radius: 0 0 .25rem .25rem;',
            '  max-height: 300px;',
            '  overflow-y: auto;',
            '  width: 100%;',
            '  box-shadow: 0 4px 8px rgba(0,0,0,.12);',
            '  display: none;',
            '}',
            '.fax-ac-item {',
            '  padding: .45rem .75rem;',
            '  cursor: pointer;',
            '  display: block;',
            '  font-size: .875rem;',
            '  border-bottom: 1px solid #f0f0f0;',
            '}',
            '.fax-ac-item:last-child { border-bottom: none; }',
            '.fax-ac-item:hover, .fax-ac-item.fax-ac-active {',
            '  background-color: #e9ecef;',
            '}',
            '.fax-ac-name { display: block; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; font-weight: 500; }',
            '.fax-ac-meta { display: flex; align-items: center; gap: .4rem; margin-top: .2rem; }',
            '.fax-ac-fax  { color: #6c757d; font-size: .8rem; white-space: nowrap; }'
        ].join('\n');
        document.head.appendChild(style);
    }

    /**
     * Returns a Bootstrap 5 badge element for the given item type and badge text.
     *
     * @param {string} type  - "PHARMACY" or "SPECIALIST"
     * @param {string} badge - badge label text
     * @returns {HTMLElement}
     */
    function makeBadge(type, badge) {
        var span = document.createElement('span');
        span.className = type === 'PHARMACY'
            ? 'badge bg-info text-dark'
            : 'badge bg-secondary';
        span.textContent = badge || (type === 'PHARMACY' ? 'pharmacy' : 'Specialist');
        return span;
    }

    /**
     * Attaches fax-recipient autocomplete behaviour to a name+fax input pair.
     *
     * @param {Object} opts
     * @param {string} opts.contextPath  - servlet context path (e.g. "/carlos")
     * @param {string} opts.nameInputId  - id of the recipient name <input>
     * @param {string} opts.faxInputId   - id of the recipient fax <input>
     * @param {string} opts.dropdownId   - id of the <div class="fax-ac-dropdown"> container
     */
    function setupFaxRecipientAutocomplete(opts) {
        injectStyles();

        var nameEl = document.getElementById(opts.nameInputId);
        var faxEl  = document.getElementById(opts.faxInputId);
        var dropEl = document.getElementById(opts.dropdownId);

        if (!nameEl || !faxEl || !dropEl) {
            console.warn('faxRecipientAutocomplete: one or more elements not found', opts);
            return;
        }

        nameEl.setAttribute('autocomplete', 'off');
        // ARIA combobox (list autocomplete) so assistive technology announces the suggestions
        // and the row reached with the arrow keys; focus stays in the name field throughout.
        if (!dropEl.id) dropEl.id = nameEl.id + '-suggestions';
        nameEl.setAttribute('role', 'combobox');
        nameEl.setAttribute('aria-autocomplete', 'list');
        nameEl.setAttribute('aria-controls', dropEl.id);
        nameEl.setAttribute('aria-expanded', 'false');
        dropEl.setAttribute('role', 'listbox');

        var abortCtrl = null;
        var SEARCH_DEBOUNCE_MS = 250;
        var pendingSearch = null;
        var activeIdx = -1;

        function hideDropdown() {
            // Also cancel any pending search. Without this, selecting a recipient left the
            // debounce timer running: it fired afterwards and re-opened a list for the
            // PREVIOUS term over the chosen recipient, and because the row handler calls
            // preventDefault the field never blurs, so the stale list stayed open and a
            // click on it silently rewrote the recipient and fax number.
            if (pendingSearch) { clearTimeout(pendingSearch); pendingSearch = null; }
            dropEl.style.display = 'none';
            dropEl.innerHTML = '';
            dropEl.setAttribute('role', 'listbox');
            nameEl.setAttribute('aria-expanded', 'false');
            nameEl.removeAttribute('aria-activedescendant');
            activeIdx = -1;
        }

        function setActive(idx) {
            var items = dropEl.querySelectorAll('.fax-ac-item');
            items.forEach(function (el, i) {
                el.classList.toggle('fax-ac-active', i === idx);
                el.setAttribute('aria-selected', i === idx ? 'true' : 'false');
            });
            activeIdx = idx;
            if (items[idx]) {
                nameEl.setAttribute('aria-activedescendant', items[idx].id);
                items[idx].scrollIntoView({block: 'nearest'});
            } else {
                nameEl.removeAttribute('aria-activedescendant');
            }
        }

        function selectItem(item) {
            if (abortCtrl) { abortCtrl.abort(); abortCtrl = null; }
            nameEl.value = item.name;
            if (!window.carlosPhoneInput?.setValue(faxEl, item.fax)) faxEl.value = item.fax ?? '';
            hideDropdown();
            // Dispatch change so any surrounding form listeners can react
            nameEl.dispatchEvent(new Event('change', { bubbles: true }));
            faxEl.dispatchEvent(new Event('change', { bubbles: true }));
        }

        function renderResults(items) {
            dropEl.innerHTML = '';
            activeIdx = -1;

            if (!items || items.length === 0) {
                hideDropdown();
                return;
            }

            items.forEach(function (item, index) {
                var row = document.createElement('div');
                row.className = 'fax-ac-item';
                row.id = dropEl.id + '-option-' + index;
                row.setAttribute('role', 'option');
                row.setAttribute('aria-selected', 'false');

                // First line: full-width name
                var nameSpan = document.createElement('span');
                nameSpan.className = 'fax-ac-name';
                nameSpan.textContent = item.name;

                // Second line: badge + fax number
                var metaRow = document.createElement('div');
                metaRow.className = 'fax-ac-meta';

                var faxSpan = document.createElement('span');
                faxSpan.className = 'fax-ac-fax';
                faxSpan.textContent = item.fax;

                metaRow.appendChild(makeBadge(item.type, item.badge));
                metaRow.appendChild(faxSpan);

                row.appendChild(nameSpan);
                row.appendChild(metaRow);

                row.addEventListener('mousedown', function (e) {
                    e.preventDefault();
                    selectItem(item);
                });

                dropEl.appendChild(row);
            });

            dropEl.style.display = 'block';
            nameEl.setAttribute('aria-expanded', 'true');
        }

        // Each keystroke used to dispatch its own request: typing "cardiolo" sent seven, and
        // abort() only stops the browser reading the reply — the server still runs every one of
        // them, each a three-table join over the specialist directory. Waiting for a pause in
        // typing collapses that to one.
        nameEl.addEventListener('input', function () {
            var term = nameEl.value.trim();
            if (abortCtrl) { abortCtrl.abort(); abortCtrl = null; }
            hideDropdown();
            if (pendingSearch) { clearTimeout(pendingSearch); pendingSearch = null; }
            if (term.length < 2) {
                if (abortCtrl) { abortCtrl.abort(); abortCtrl = null; }
                hideDropdown();
                return;
            }
            pendingSearch = setTimeout(function () { runSearch(term); }, SEARCH_DEBOUNCE_MS);
        });

        function runSearch(term) {
            if (abortCtrl) { abortCtrl.abort(); }
            abortCtrl = new AbortController();
            // The visible rows belong to the PREVIOUS term. Leaving them clickable while this
            // request is in flight lets a click land on a recipient that no longer matches what
            // the user typed — and the chosen fax number goes onto the cover page.
            hideDropdown();

            fetch(opts.contextPath + '/fax/SearchFaxRecipient?term=' + encodeURIComponent(term), {
                method: 'GET',
                credentials: 'same-origin',
                signal: abortCtrl.signal
            })
                .then(function (response) {
                    if (!response.ok) {
                        throw new Error(
                            'HTTP ' + response.status + ' ' + response.statusText
                        );
                    }
                    return response.json();
                })
                .then(function (items) {
                    if (nameEl.value.trim() === term && document.activeElement === nameEl) {
                        renderResults(items);
                    }
                })
                .catch(function (err) {
                    if (err.name === 'AbortError') {
                        return; // request was intentionally aborted
                    }
                    // Clear stale suggestions when fetch fails
                    hideDropdown();
                    dropEl.textContent = 'Recipient search is unavailable. Enter and verify the fax number manually, or try again.';
                    dropEl.setAttribute('role', 'status');
                    dropEl.style.display = 'block';
                });
        }

        nameEl.addEventListener('keydown', function (e) {
            var items = dropEl.querySelectorAll('.fax-ac-item');
            if (dropEl.style.display === 'none' || items.length === 0) return;

            if (e.key === 'ArrowDown') {
                e.preventDefault();
                setActive(Math.min(activeIdx + 1, items.length - 1));
            } else if (e.key === 'ArrowUp') {
                e.preventDefault();
                setActive(Math.max(activeIdx - 1, 0));
            } else if (e.key === 'Enter' && activeIdx >= 0) {
                e.preventDefault();
                items[activeIdx].dispatchEvent(new MouseEvent('mousedown'));
            } else if (e.key === 'Escape') {
                hideDropdown();
            }
        });

        nameEl.addEventListener('blur', function () {
            // Short delay so mousedown on an item fires first
            setTimeout(hideDropdown, 200);
        });
    }

    // Expose to global scope for use in inline JSP scripts
    window.setupFaxRecipientAutocomplete = setupFaxRecipientAutocomplete;
}());
