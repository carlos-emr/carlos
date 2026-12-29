/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
(function (root) {
    'use strict';

    var TOOLTIP_ID = 'carlos-tooltip';
    var STYLE_ID = 'carlos-tooltip-styles';
    var TRIGGER_SELECTOR = '[data-carlos-tooltip-header], [data-carlos-tooltip-body], [data-carlos-tooltip-warnings]';
    var OFFSET_PX = 12;
    var VIEWPORT_MARGIN_PX = 8;

    var tooltipEl = null;
    var headerEl = null;
    var bodyEl = null;
    var activeTrigger = null;
    var previousDescribedBy = null;

    function ensureStyles(doc) {
        if (!doc || !doc.head || doc.getElementById(STYLE_ID)) {
            return;
        }
        var style = doc.createElement('style');
        style.id = STYLE_ID;
        style.textContent =
            '#' + TOOLTIP_ID + '[hidden] { display: none !important; }' +
            '#' + TOOLTIP_ID + ' {' +
            '  position: fixed;' +
            '  z-index: 1080;' +
            '  max-width: 280px;' +
            '  pointer-events: none;' +
            '  background-color: #ffffff;' +
            '  color: #212529;' +
            '  border: 1px solid rgba(0, 0, 0, 0.2);' +
            '  border-radius: 0.375rem;' +
            '  box-shadow: 0 0.25rem 0.75rem rgba(0, 0, 0, 0.15);' +
            '  font-family: system-ui, -apple-system, "Segoe UI", Roboto, Arial, sans-serif;' +
            '  font-size: 0.8125rem;' +
            '  line-height: 1.35;' +
            '  word-wrap: break-word;' +
            '  overflow-wrap: anywhere;' +
            '}' +
            '#' + TOOLTIP_ID + ' .carlos-tooltip-header {' +
            '  padding: 0.375rem 0.625rem;' +
            '  font-weight: 600;' +
            '  background-color: #1975d1;' +
            '  color: #ffffff;' +
            '  border-bottom: 1px solid rgba(0, 0, 0, 0.15);' +
            '  border-top-left-radius: calc(0.375rem - 1px);' +
            '  border-top-right-radius: calc(0.375rem - 1px);' +
            '}' +
            '#' + TOOLTIP_ID + ' .carlos-tooltip-body {' +
            '  padding: 0.375rem 0.625rem;' +
            '  color: #1b4966;' +
            '}' +
            '#' + TOOLTIP_ID + ' .carlos-tooltip-warning {' +
            '  color: #b00020;' +
            '  font-weight: 600;' +
            '  margin-bottom: 0.25rem;' +
            '}';
        doc.head.appendChild(style);
    }

    function ensureTooltip(doc) {
        if (!doc || !doc.body) {
            return null;
        }
        if (tooltipEl && tooltipEl.ownerDocument === doc && tooltipEl.parentNode) {
            return tooltipEl;
        }
        ensureStyles(doc);
        tooltipEl = doc.getElementById(TOOLTIP_ID);
        if (!tooltipEl) {
            tooltipEl = doc.createElement('div');
            tooltipEl.id = TOOLTIP_ID;
            tooltipEl.className = 'carlos-tooltip';
            tooltipEl.setAttribute('role', 'tooltip');
            tooltipEl.hidden = true;

            headerEl = doc.createElement('div');
            headerEl.className = 'carlos-tooltip-header';

            bodyEl = doc.createElement('div');
            bodyEl.className = 'carlos-tooltip-body';

            tooltipEl.appendChild(headerEl);
            tooltipEl.appendChild(bodyEl);
            doc.body.appendChild(tooltipEl);
        } else {
            headerEl = tooltipEl.querySelector('.carlos-tooltip-header');
            bodyEl = tooltipEl.querySelector('.carlos-tooltip-body');
        }
        return tooltipEl;
    }

    function clearChildren(node) {
        while (node.firstChild) {
            node.removeChild(node.firstChild);
        }
    }

    /**
     * Appends plain text lines (separated by '\n') into target using only text
     * nodes and <br> elements so untrusted text can never be parsed as HTML.
     *
     * @param {Document} doc Document used to create nodes
     * @param {HTMLElement} target Container element
     * @param {string} text Raw text possibly containing newline separators
     */
    function appendLines(doc, target, text) {
        var lines = String(text || '').replace(/\r\n?/g, '\n').split('\n');
        var nonEmptySeen = false;
        for (var i = 0; i < lines.length; i++) {
            var line = lines[i];
            if (line === '' && !nonEmptySeen && i === 0) {
                continue;
            }
            if (line === '' && i === lines.length - 1) {
                continue;
            }
            if (nonEmptySeen) {
                target.appendChild(doc.createElement('br'));
            }
            target.appendChild(doc.createTextNode(line));
            nonEmptySeen = true;
        }
        return nonEmptySeen;
    }

    function readSpec(trigger) {
        if (!trigger || typeof trigger.getAttribute !== 'function') {
            return null;
        }
        var header = trigger.getAttribute('data-carlos-tooltip-header') || '';
        var warnings = trigger.getAttribute('data-carlos-tooltip-warnings') || '';
        var body = trigger.getAttribute('data-carlos-tooltip-body') || '';
        if (header.trim() === '' && warnings.trim() === '' && body.trim() === '') {
            return null;
        }
        return { header: header, warnings: warnings, body: body };
    }

    function renderContent(doc, spec) {
        clearChildren(headerEl);
        clearChildren(bodyEl);

        if (spec.header.trim() !== '') {
            headerEl.hidden = !appendLines(doc, headerEl, spec.header);
        } else {
            headerEl.hidden = true;
        }

        var hasBody = false;
        if (spec.warnings.trim() !== '') {
            var warningLines = spec.warnings.replace(/\r\n?/g, '\n').split('\n');
            for (var i = 0; i < warningLines.length; i++) {
                if (warningLines[i].trim() === '') {
                    continue;
                }
                var warnNode = doc.createElement('div');
                warnNode.className = 'carlos-tooltip-warning';
                warnNode.textContent = warningLines[i];
                bodyEl.appendChild(warnNode);
                hasBody = true;
            }
        }

        if (spec.body.trim() !== '') {
            var bodyContent = doc.createElement('div');
            if (appendLines(doc, bodyContent, spec.body)) {
                bodyEl.appendChild(bodyContent);
                hasBody = true;
            }
        }

        bodyEl.hidden = !hasBody;
    }

    function positionAt(clientX, clientY, win) {
        if (!tooltipEl || tooltipEl.hidden) {
            return;
        }
        var view = win || (typeof window !== 'undefined' ? window : null);
        var viewportW = view && view.innerWidth ? view.innerWidth : 1024;
        var viewportH = view && view.innerHeight ? view.innerHeight : 768;
        var rect = typeof tooltipEl.getBoundingClientRect === 'function'
            ? tooltipEl.getBoundingClientRect()
            : { width: 200, height: 60 };

        var left = clientX + OFFSET_PX;
        var top = clientY + OFFSET_PX;

        if (left + rect.width + VIEWPORT_MARGIN_PX > viewportW) {
            left = Math.max(VIEWPORT_MARGIN_PX, clientX - rect.width - OFFSET_PX);
        }
        if (top + rect.height + VIEWPORT_MARGIN_PX > viewportH) {
            top = Math.max(VIEWPORT_MARGIN_PX, clientY - rect.height - OFFSET_PX);
        }
        if (left < VIEWPORT_MARGIN_PX) {
            left = VIEWPORT_MARGIN_PX;
        }
        if (top < VIEWPORT_MARGIN_PX) {
            top = VIEWPORT_MARGIN_PX;
        }

        tooltipEl.style.left = Math.round(left) + 'px';
        tooltipEl.style.top = Math.round(top) + 'px';
    }

    function restoreDescribedBy() {
        if (!activeTrigger || typeof activeTrigger.setAttribute !== 'function') {
            return;
        }
        if (previousDescribedBy === null) {
            activeTrigger.removeAttribute('aria-describedby');
        } else {
            activeTrigger.setAttribute('aria-describedby', previousDescribedBy);
        }
        previousDescribedBy = null;
    }

    function hide() {
        restoreDescribedBy();
        activeTrigger = null;
        if (tooltipEl) {
            tooltipEl.hidden = true;
        }
    }

    function show(trigger, coords, doc, win) {
        var targetDoc = doc || (trigger && trigger.ownerDocument) || (typeof document !== 'undefined' ? document : null);
        var spec = readSpec(trigger);
        if (!targetDoc || !spec) {
            hide();
            return false;
        }
        if (!ensureTooltip(targetDoc)) {
            return false;
        }

        if (activeTrigger !== trigger) {
            restoreDescribedBy();
            activeTrigger = trigger;
            previousDescribedBy = trigger.getAttribute('aria-describedby');
            if (!previousDescribedBy || previousDescribedBy.trim() === '') {
                trigger.setAttribute('aria-describedby', TOOLTIP_ID);
            } else {
                var describedTokens = previousDescribedBy.trim().split(/\s+/);
                if (describedTokens.indexOf(TOOLTIP_ID) === -1) {
                    describedTokens.push(TOOLTIP_ID);
                }
                trigger.setAttribute('aria-describedby', describedTokens.join(' '));
            }
            renderContent(targetDoc, spec);
        }

        tooltipEl.hidden = false;

        if (coords && typeof coords.clientX === 'number' && typeof coords.clientY === 'number') {
            positionAt(coords.clientX, coords.clientY, win);
        } else if (typeof trigger.getBoundingClientRect === 'function') {
            var anchor = trigger.getBoundingClientRect();
            positionAt(anchor.left, anchor.bottom, win);
        }
        return true;
    }

    function findTrigger(node) {
        var current = node;
        if (current && current.nodeType === 3) {
            current = current.parentNode;
        }
        if (current && typeof current.closest === 'function') {
            return current.closest(TRIGGER_SELECTOR);
        }
        while (current && current.nodeType === 1) {
            if (readSpec(current)) {
                return current;
            }
            current = current.parentNode;
        }
        return null;
    }

    function install(doc, win) {
        if (!doc || typeof doc.addEventListener !== 'function') {
            return;
        }

        var hoveredTrigger = null;
        var focusedTrigger = null;

        function clearIfDetached() {
            if (activeTrigger && activeTrigger.isConnected === false) {
                hoveredTrigger = null;
                if (focusedTrigger === activeTrigger) {
                    focusedTrigger = null;
                }
                hide();
            }
        }

        doc.addEventListener('mouseover', function (event) {
            clearIfDetached();
            var trigger = findTrigger(event.target);
            hoveredTrigger = trigger;
            if (!trigger) {
                if (focusedTrigger) {
                    if (activeTrigger !== focusedTrigger) {
                        show(focusedTrigger, null, doc, win);
                    }
                } else if (activeTrigger) {
                    hide();
                }
                return;
            }
            show(trigger, { clientX: event.clientX, clientY: event.clientY }, doc, win);
        });

        doc.addEventListener('mousemove', function (event) {
            clearIfDetached();
            if (hoveredTrigger && activeTrigger === hoveredTrigger && tooltipEl && !tooltipEl.hidden) {
                positionAt(event.clientX, event.clientY, win);
            }
        });

        doc.addEventListener('mouseout', function (event) {
            var related = event.relatedTarget;
            if (hoveredTrigger && related && typeof hoveredTrigger.contains === 'function' && hoveredTrigger.contains(related)) {
                return;
            }
            var nextTrigger = findTrigger(related);
            hoveredTrigger = nextTrigger;
            if (nextTrigger) {
                if (nextTrigger !== activeTrigger) {
                    show(nextTrigger, { clientX: event.clientX, clientY: event.clientY }, doc, win);
                }
                return;
            }
            if (focusedTrigger) {
                if (activeTrigger !== focusedTrigger) {
                    show(focusedTrigger, null, doc, win);
                } else if (typeof focusedTrigger.getBoundingClientRect === 'function') {
                    var anchor = focusedTrigger.getBoundingClientRect();
                    positionAt(anchor.left, anchor.bottom, win);
                }
                return;
            }
            if (activeTrigger) {
                hide();
            }
        });

        doc.addEventListener('focusin', function (event) {
            var trigger = findTrigger(event.target);
            focusedTrigger = trigger;
            if (trigger) {
                show(trigger, null, doc, win);
            } else if (!hoveredTrigger && activeTrigger) {
                hide();
            }
        });

        doc.addEventListener('focusout', function (event) {
            if (!focusedTrigger) {
                return;
            }
            var related = event.relatedTarget;
            if (related && typeof focusedTrigger.contains === 'function' && focusedTrigger.contains(related)) {
                return;
            }
            var nextFocused = findTrigger(related);
            focusedTrigger = nextFocused;
            if (nextFocused) {
                show(nextFocused, null, doc, win);
                return;
            }
            if (hoveredTrigger) {
                if (activeTrigger !== hoveredTrigger) {
                    show(hoveredTrigger, null, doc, win);
                }
                return;
            }
            if (activeTrigger) {
                hide();
            }
        });

        doc.addEventListener('keydown', function (event) {
            if (event.key === 'Escape' && activeTrigger) {
                hoveredTrigger = null;
                focusedTrigger = null;
                hide();
            }
        });

        if (win && typeof win.addEventListener === 'function') {
            win.addEventListener('scroll', function () {
                hoveredTrigger = null;
                focusedTrigger = null;
                hide();
            }, true);
        }
    }

    if (typeof document !== 'undefined') {
        install(document, typeof window !== 'undefined' ? window : null);
    }

    var api = {
        TOOLTIP_ID: TOOLTIP_ID,
        TRIGGER_SELECTOR: TRIGGER_SELECTOR,
        readSpec: readSpec,
        show: show,
        hide: hide,
        positionAt: positionAt,
        install: install,
        getTooltipElement: function () { return tooltipEl; }
    };

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = api;
    }
    if (root) {
        root.CarlosTooltip = api;
    }
})(typeof globalThis !== 'undefined' ? globalThis : (typeof window !== 'undefined' ? window : this));
