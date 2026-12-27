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

    var LAYER_ID = 'carlos-hover-layer';
    var STYLE_ID = 'carlos-hover-layer-styles';
    var OFFSET_X = 15;
    var OFFSET_Y = 12;
    var VIEWPORT_MARGIN = 8;

    var layerEl = null;
    var pointerX = 24;
    var pointerY = 24;
    var hasPointer = false;

    /**
     * Decodes a minimal set of benign character references found in static Rourke
     * message bundles (&copy; and printable Unicode numeric character references)
     * without parsing HTML markup.
     *
     * @param {string} raw Input message string
     * @returns {string} Plain text suitable for textContent assignment
     */
    function decodePlainEntities(raw) {
        return String(raw == null ? '' : raw)
            .replace(/&copy;/gi, '\u00A9')
            .replace(/&#(?:x([0-9a-f]+)|([0-9]+));/gi, function (match, hex, dec) {
                var codePoint = hex ? parseInt(hex, 16) : parseInt(dec, 10);
                if (!Number.isFinite(codePoint) || codePoint < 0x20 || codePoint > 0x10FFFF
                    || (codePoint >= 0x7F && codePoint <= 0x9F)
                    || (codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
                    return match;
                }
                return String.fromCodePoint(codePoint);
            });
    }

    function ensureStyles(doc) {
        if (!doc || !doc.head || doc.getElementById(STYLE_ID)) {
            return;
        }
        var style = doc.createElement('style');
        style.id = STYLE_ID;
        style.textContent =
            '#' + LAYER_ID + '[hidden] { display: none !important; }' +
            '#' + LAYER_ID + ' {' +
            '  position: fixed;' +
            '  z-index: 1080;' +
            '  max-width: 340px;' +
            '  pointer-events: none;' +
            '  padding: 6px 10px;' +
            '  background-color: #ffffdd;' +
            '  color: #111111;' +
            '  border: 1px solid #333333;' +
            '  border-radius: 4px;' +
            '  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.2);' +
            '  font-family: system-ui, -apple-system, "Segoe UI", Roboto, Arial, sans-serif;' +
            '  font-size: 12px;' +
            '  line-height: 1.35;' +
            '  text-align: center;' +
            '  word-wrap: break-word;' +
            '}';
        doc.head.appendChild(style);
    }

    function hideLegacyPlaceholders(doc) {
        if (!doc || typeof doc.querySelectorAll !== 'function') {
            return;
        }
        var legacy = doc.querySelectorAll('[id="object1"]');
        for (var i = 0; i < legacy.length; i++) {
            legacy[i].hidden = true;
            legacy[i].style.display = 'none';
            legacy[i].setAttribute('aria-hidden', 'true');
        }
    }

    function ensureLayer(doc) {
        if (!doc || !doc.body) {
            return null;
        }
        if (layerEl && layerEl.ownerDocument === doc && layerEl.parentNode) {
            return layerEl;
        }
        ensureStyles(doc);
        hideLegacyPlaceholders(doc);
        layerEl = doc.getElementById(LAYER_ID);
        if (!layerEl) {
            layerEl = doc.createElement('div');
            layerEl.id = LAYER_ID;
            layerEl.className = 'carlos-hover-layer';
            layerEl.setAttribute('role', 'tooltip');
            layerEl.hidden = true;
            doc.body.appendChild(layerEl);
        }
        return layerEl;
    }

    function positionLayer(x, y, win) {
        if (!layerEl || layerEl.hidden) {
            return;
        }
        var view = win || (typeof window !== 'undefined' ? window : null);
        var viewportW = view && view.innerWidth ? view.innerWidth : 1024;
        var viewportH = view && view.innerHeight ? view.innerHeight : 768;
        var rect = typeof layerEl.getBoundingClientRect === 'function'
            ? layerEl.getBoundingClientRect()
            : { width: 220, height: 48 };

        var left = x + OFFSET_X;
        var top = y + OFFSET_Y;

        if (left + rect.width + VIEWPORT_MARGIN > viewportW) {
            left = Math.max(VIEWPORT_MARGIN, x - rect.width - OFFSET_X);
        }
        if (top + rect.height + VIEWPORT_MARGIN > viewportH) {
            top = Math.max(VIEWPORT_MARGIN, y - rect.height - OFFSET_Y);
        }
        if (left < VIEWPORT_MARGIN) {
            left = VIEWPORT_MARGIN;
        }
        if (top < VIEWPORT_MARGIN) {
            top = VIEWPORT_MARGIN;
        }

        layerEl.style.left = Math.round(left) + 'px';
        layerEl.style.top = Math.round(top) + 'px';
    }

    /**
     * Displays the hover help box with plain text content near the pointer.
     *
     * @param {string} content Help text to display
     * @param {Document} [doc] Optional document override for testing
     * @param {Window} [win] Optional window override for testing
     */
    function popLayer(content, doc, win) {
        var targetDoc = doc || (typeof document !== 'undefined' ? document : null);
        var text = decodePlainEntities(content).trim();
        if (!targetDoc || text === '') {
            hideLayer();
            return false;
        }
        if (!ensureLayer(targetDoc)) {
            return false;
        }
        var view = win || (targetDoc.defaultView) || (typeof window !== 'undefined' ? window : null);
        if (!hasPointer && view && view.event
            && typeof view.event.clientX === 'number' && typeof view.event.clientY === 'number') {
            pointerX = view.event.clientX;
            pointerY = view.event.clientY;
            hasPointer = true;
        }
        layerEl.textContent = text;
        layerEl.hidden = false;
        positionLayer(pointerX, pointerY, view);
        return true;
    }

    /**
     * Hides the hover help box.
     */
    function hideLayer() {
        if (layerEl) {
            layerEl.hidden = true;
        }
    }

    function install(doc, win) {
        if (!doc || typeof doc.addEventListener !== 'function') {
            return;
        }
        hasPointer = false;
        function recordPointer(event) {
            if (event && typeof event.clientX === 'number' && typeof event.clientY === 'number') {
                pointerX = event.clientX;
                pointerY = event.clientY;
                hasPointer = true;
                if (layerEl && !layerEl.hidden) {
                    positionLayer(pointerX, pointerY, win);
                }
            }
        }
        doc.addEventListener('mousemove', recordPointer);
        doc.addEventListener('mouseover', recordPointer);
        doc.addEventListener('keydown', function (event) {
            if (event.key === 'Escape') {
                hideLayer();
            }
        });
        if (win && typeof win.addEventListener === 'function') {
            win.addEventListener('scroll', hideLayer, true);
        }
        if (doc.readyState === 'loading') {
            doc.addEventListener('DOMContentLoaded', function () {
                hideLegacyPlaceholders(doc);
            });
        } else {
            hideLegacyPlaceholders(doc);
        }
    }

    if (typeof document !== 'undefined') {
        install(document, typeof window !== 'undefined' ? window : null);
    }

    var api = {
        LAYER_ID: LAYER_ID,
        decodePlainEntities: decodePlainEntities,
        popLayer: popLayer,
        hideLayer: hideLayer,
        install: install,
        setPointer: function (x, y) { pointerX = x; pointerY = y; hasPointer = true; },
        getLayerElement: function () { return layerEl; }
    };

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = api;
    }
    if (root) {
        root.CarlosHoverLayer = api;
        root.popLayer = popLayer;
        root.hideLayer = hideLayer;
        if (typeof root.overdiv === 'undefined') {
            root.overdiv = 0;
        }
    }
})(typeof globalThis !== 'undefined' ? globalThis : (typeof window !== 'undefined' ? window : this));
