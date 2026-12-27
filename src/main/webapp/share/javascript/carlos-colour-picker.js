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

    var HEX_PATTERN = /^#?([0-9a-f]{3}|[0-9a-f]{6})$/i;
    var NAMED_COLOUR_PATTERN = /^[a-z]{3,20}$/i;

    /**
     * Normalizes a 3- or 6-digit hex colour (with or without leading '#') into
     * the lowercase 7-character '#rrggbb' format required by HTML5 <input type="color">.
     * Returns null for empty, named, or invalid values.
     *
     * @param {string} value Candidate colour string
     * @returns {string|null} Normalized '#rrggbb' string or null
     */
    function normalizeHex(value) {
        if (typeof value !== 'string') {
            return null;
        }
        var match = value.trim().match(HEX_PATTERN);
        if (!match) {
            return null;
        }
        var digits = match[1].toLowerCase();
        if (digits.length === 3) {
            digits = digits.charAt(0) + digits.charAt(0)
                + digits.charAt(1) + digits.charAt(1)
                + digits.charAt(2) + digits.charAt(2);
        }
        return '#' + digits;
    }

    /**
     * Formats a valid 3- or 6-digit hex colour as uppercase '#RGB' or '#RRGGBB'.
     * Returns null when the input is not a valid hex colour.
     *
     * @param {string} value Candidate hex colour string
     * @returns {string|null} Uppercase '#'-prefixed hex string or null
     */
    function formatHex(value) {
        if (typeof value !== 'string') {
            return null;
        }
        var match = value.trim().match(HEX_PATTERN);
        if (!match) {
            return null;
        }
        return '#' + match[1].toUpperCase();
    }

    /**
     * Returns whether value is a safe CSS colour keyword (ASCII letters only).
     *
     * @param {string} value Candidate colour name
     * @returns {boolean} True when value consists only of 3-20 ASCII letters
     */
    function isNamedColour(value) {
        return typeof value === 'string' && NAMED_COLOUR_PATTERN.test(value.trim());
    }

    /**
     * Resolves a CSS colour keyword (such as 'ivory') to its lowercase '#rrggbb'
     * hex string when a browser 2D canvas context is available. Returns null if
     * the value is not a valid CSS named colour or canvas resolution is unavailable.
     *
     * @param {string} value Candidate CSS colour keyword
     * @param {Document|null} [doc] Document used to create a detached canvas
     * @returns {string|null} Resolved '#rrggbb' hex or null
     */
    function resolveNamedColourHex(value, doc) {
        if (!isNamedColour(value)) {
            return null;
        }
        var targetDoc = doc || (typeof document !== 'undefined' ? document : null);
        if (!targetDoc || typeof targetDoc.createElement !== 'function') {
            return null;
        }
        var canvas = targetDoc.createElement('canvas');
        if (!canvas || typeof canvas.getContext !== 'function') {
            return null;
        }
        var ctx = canvas.getContext('2d');
        if (!ctx) {
            return null;
        }
        var trimmed = value.trim().toLowerCase();
        ctx.fillStyle = '#010203';
        ctx.fillStyle = trimmed;
        var first = normalizeHex(ctx.fillStyle);
        if (!first || first === '#010203') {
            ctx.fillStyle = '#040506';
            ctx.fillStyle = trimmed;
            var second = normalizeHex(ctx.fillStyle);
            if (!second || second === '#040506') {
                return null;
            }
            return second;
        }
        return first;
    }

    /**
     * Applies a validated colour to a preview element's backgroundColor.
     * Ignores invalid or non-colour input without altering the existing preview.
     *
     * @param {HTMLElement|null} previewEl Element whose backgroundColor is updated
     * @param {string} value Candidate colour value
     * @param {string} [emptyBackground] Background value used when value is empty
     * @returns {boolean} True when the preview was updated
     */
    function applyPreview(previewEl, value, emptyBackground) {
        if (!previewEl || !previewEl.style) {
            return false;
        }
        var trimmed = typeof value === 'string' ? value.trim() : '';
        if (trimmed === '') {
            if (typeof emptyBackground === 'string') {
                previewEl.style.backgroundColor = emptyBackground;
                return true;
            }
            return false;
        }
        var hex = formatHex(trimmed);
        if (hex) {
            previewEl.style.backgroundColor = hex;
            return true;
        }
        if (isNamedColour(trimmed)) {
            previewEl.style.backgroundColor = trimmed;
            return true;
        }
        return false;
    }

    /**
     * Connects a native HTML5 <input type="color"> swatch with a backing text or
     * hidden input and an optional preview element.
     *
     * Opening a form with an empty or legacy named colour preserves the backing
     * input value verbatim while showing its resolved hex (or fallbackSwatch) on
     * the native swatch. If the user activates the picker and closes it with the
     * fallback colour still selected (where browsers such as Chromium may not
     * dispatch input or change events), the fallback colour is committed to the
     * backing field unless the picker was explicitly cancelled.
     *
     * @param {Object} options
     * @param {HTMLInputElement} options.swatch Native <input type="color"> element
     * @param {HTMLInputElement} options.field Backing text or hidden input element
     * @param {HTMLElement} [options.preview] Optional element whose background previews the colour
     * @param {string} [options.fallbackSwatch='#ffffff'] Default swatch hex when field is empty/non-hex
     * @param {string} [options.fallbackPreview] Background applied to preview when field is empty
     * @param {Function} [options.onChange] Optional callback invoked after user changes
     * @returns {{syncFromField: Function}|null} Binding controller, or null if required elements are missing
     */
    function bind(options) {
        if (!options || !options.swatch || !options.field) {
            return null;
        }
        var swatch = options.swatch;
        var field = options.field;
        var preview = options.preview || null;
        var fallbackSwatch = normalizeHex(options.fallbackSwatch) || '#ffffff';
        var fallbackPreview = options.fallbackPreview;
        var onChange = typeof options.onChange === 'function' ? options.onChange : null;
        var ownerDoc = swatch.ownerDocument || (typeof document !== 'undefined' ? document : null);
        var pickerPendingFallback = false;
        var windowBlurredDuringPick = false;

        function fieldMatchesSwatch() {
            var fieldHex = normalizeHex(field.value);
            var swatchHex = normalizeHex(swatch.value);
            return fieldHex !== null && fieldHex === swatchHex;
        }

        function cancelFallbackPick() {
            pickerPendingFallback = false;
            windowBlurredDuringPick = false;
        }

        function syncFromField() {
            cancelFallbackPick();
            var normalized = normalizeHex(field.value) || resolveNamedColourHex(field.value, ownerDoc);
            swatch.value = normalized || fallbackSwatch;
            if (preview) {
                applyPreview(preview, field.value, fallbackPreview);
            }
        }

        function handleSwatchPick() {
            cancelFallbackPick();
            var formatted = formatHex(swatch.value);
            if (!formatted) {
                return;
            }
            field.value = formatted;
            if (preview) {
                applyPreview(preview, formatted, fallbackPreview);
            }
            if (onChange) {
                onChange(formatted);
            }
        }

        function markFallbackPickPending() {
            if (!fieldMatchesSwatch()) {
                pickerPendingFallback = true;
                windowBlurredDuringPick = false;
            }
        }

        function commitFallbackPick() {
            if (!pickerPendingFallback) {
                return;
            }
            if (fieldMatchesSwatch()) {
                cancelFallbackPick();
                return;
            }
            handleSwatchPick();
        }

        function handleFieldEdit() {
            syncFromField();
            if (onChange) {
                onChange(field.value);
            }
        }

        swatch.addEventListener('input', handleSwatchPick);
        swatch.addEventListener('change', handleSwatchPick);
        swatch.addEventListener('click', markFallbackPickPending);
        swatch.addEventListener('keydown', function (event) {
            if (!event) {
                return;
            }
            if (event.key === 'Escape') {
                cancelFallbackPick();
            } else if (event.key === ' ' || event.key === 'Enter') {
                markFallbackPickPending();
            }
        });
        swatch.addEventListener('cancel', cancelFallbackPick);
        swatch.addEventListener('blur', function () {
            if (!pickerPendingFallback) {
                return;
            }
            if (ownerDoc && typeof ownerDoc.hasFocus === 'function' && !ownerDoc.hasFocus()) {
                windowBlurredDuringPick = true;
                return;
            }
            commitFallbackPick();
        });

        if (swatch.form && typeof swatch.form.addEventListener === 'function') {
            swatch.form.addEventListener('submit', commitFallbackPick);
        }

        var ownerWin = (ownerDoc && ownerDoc.defaultView)
            || (typeof window !== 'undefined' ? window : null);
        if (ownerWin && typeof ownerWin.addEventListener === 'function') {
            ownerWin.addEventListener('blur', function () {
                if (pickerPendingFallback) {
                    windowBlurredDuringPick = true;
                }
            });
            ownerWin.addEventListener('focus', function () {
                if (pickerPendingFallback && windowBlurredDuringPick) {
                    commitFallbackPick();
                }
            });
        }

        if (field.type !== 'hidden') {
            field.addEventListener('input', handleFieldEdit);
            field.addEventListener('change', handleFieldEdit);
        }

        syncFromField();
        return { syncFromField: syncFromField };
    }

    var api = {
        normalizeHex: normalizeHex,
        formatHex: formatHex,
        isNamedColour: isNamedColour,
        resolveNamedColourHex: resolveNamedColourHex,
        applyPreview: applyPreview,
        bind: bind
    };

    if (typeof module !== 'undefined' && module.exports) {
        module.exports = api;
    }
    if (root) {
        root.CarlosColourPicker = api;
    }
})(typeof globalThis !== 'undefined' ? globalThis : (typeof window !== 'undefined' ? window : this));
