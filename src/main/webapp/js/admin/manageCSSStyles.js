/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from admin/manageCSSStyles.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let color = '';
    let bgcolor = '';
    let colorPickerBinding = null;
    let bgColorPickerBinding = null;

    function getEl(id) {
        return document.getElementById(id);
    }

    function decodeNewlines(text) {
        return String(text || '').replace(/\\r\\n|\\n/g, '\n');
    }

    function normalizeSwatchHex(value, fallback) {
        if (typeof window.CarlosColourPicker !== 'undefined' && window.CarlosColourPicker.normalizeHex) {
            return window.CarlosColourPicker.normalizeHex(value) || fallback;
        }
        const match = String(value || '').trim().match(/^#?([0-9a-f]{3}|[0-9a-f]{6})$/i);
        if (!match) {
            return fallback;
        }
        let hex = match[1].toLowerCase();
        if (hex.length === 3) {
            hex = hex.charAt(0) + hex.charAt(0) + hex.charAt(1) + hex.charAt(1) + hex.charAt(2) + hex.charAt(2);
        }
        return '#' + hex;
    }

    function syncColourSwatches() {
        if (colorPickerBinding) {
            colorPickerBinding.syncFromField();
        } else {
            const colorSwatch = getEl('colorSwatch');
            if (colorSwatch && getEl('color')) {
                colorSwatch.value = normalizeSwatchHex(getEl('color').value, '#000000');
            }
        }
        if (bgColorPickerBinding) {
            bgColorPickerBinding.syncFromField();
        } else {
            const bgSwatch = getEl('backgroundColorSwatch');
            if (bgSwatch && getEl('background-color')) {
                bgSwatch.value = normalizeSwatchHex(getEl('background-color').value, '#ffffff');
            }
        }
    }

    function addStyle(id, option) {
        const styleText = getEl('styleText');
        const example = getEl('example');
        if (!styleText || !option) {
            return;
        }
        const declarations = styleText.value.split(';').map((part) => part.trim()).filter((part) => (
            part && part.split(':', 1)[0].trim().toLowerCase() !== id
        ));
        if (option.value !== '') {
            declarations.push(id + ':' + option.value);
        }
        styleText.value = declarations.length ? declarations.join(';') + ';' : '';
        if (example) {
            example.style.cssText = styleText.value;
        }
    }

    function checkColours() {
        const colorEl = getEl('color');
        const bgEl = getEl('background-color');
        if (colorEl && color !== colorEl.value) {
            addStyle('color', colorEl);
            color = colorEl.value;
        }
        if (bgEl && bgcolor !== bgEl.value) {
            addStyle('background-color', bgEl);
            bgcolor = bgEl.value;
        }
        syncColourSwatches();
    }

    function bindColourSwatches() {
        if (typeof window.CarlosColourPicker === 'undefined' || typeof window.CarlosColourPicker.bind !== 'function') {
            syncColourSwatches();
            return;
        }
        if (!colorPickerBinding && getEl('colorSwatch') && getEl('color')) {
            colorPickerBinding = window.CarlosColourPicker.bind({
                swatch: getEl('colorSwatch'),
                field: getEl('color'),
                fallbackSwatch: '#000000',
                onChange: checkColours
            });
        }
        if (!bgColorPickerBinding && getEl('backgroundColorSwatch') && getEl('background-color')) {
            bgColorPickerBinding = window.CarlosColourPicker.bind({
                swatch: getEl('backgroundColorSwatch'),
                field: getEl('background-color'),
                fallbackSwatch: '#ffffff',
                onChange: checkColours
            });
        }
    }

    function reinit() {
        getEl('style').selectedIndex = 0;
        getEl('font-size').selectedIndex = 0;
        getEl('font-style').selectedIndex = 0;
        getEl('font-variant').selectedIndex = 0;
        getEl('font-weight').selectedIndex = 0;
        getEl('text-decoration').selectedIndex = 0;
        getEl('styleName').value = '';
        getEl('color').value = '';
        getEl('background-color').value = '';
        getEl('styleText').value = '';
        getEl('example').style.cssText = '';
        color = '';
        bgcolor = '';
        syncColourSwatches();
    }

    function edit() {
        const select = getEl('style');
        const index = select.selectedIndex;
        const option = select.options[index];
        reinit();
        select.selectedIndex = index;
        if (!option || option.value === '-1') {
            return;
        }
        const declarations = option.dataset && option.dataset.style ? option.dataset.style : '';
        declarations.split(';').forEach((declaration) => {
            const separator = declaration.indexOf(':');
            if (separator < 0) {
                return;
            }
            const name = declaration.substring(0, separator).trim().toLowerCase();
            const value = declaration.substring(separator + 1).trim();
            const picker = getEl(name);
            // Unsupported legacy declarations remain visible for correction.
            if (!picker) {
                return;
            }
            if (name === 'color' || name === 'background-color') {
                picker.value = value;
            } else if (picker.options) {
                for (let i = 0; i < picker.options.length; i++) {
                    if (picker.options[i].value === value) {
                        picker.selectedIndex = i;
                    }
                }
            }
        });
        color = getEl('color').value;
        bgcolor = getEl('background-color').value;
        syncColourSwatches();
        getEl('styleText').value = declarations;
        getEl('example').style.cssText = declarations;
        getEl('styleName').value = option.text;
    }

    function enableEdit(elem) {
        const styleText = getEl('styleText');
        const applyBtn = getEl('apply-btn');
        if (elem.checked) {
            styleText.readOnly = false;
            applyBtn.classList.remove('d-none');
        } else {
            styleText.readOnly = true;
            applyBtn.classList.add('d-none');
        }
    }

    function checkfields(control) {
        checkColours();
        const form = control.form || getEl('manageCssStylesForm');
        let msg = '';
        if (getEl('styleText').value.length === 0) {
            msg = form ? (form.dataset.noStyleError || '') : '';
        }
        if (getEl('styleName').value.trim().length === 0) {
            msg += '\r\n' + (form ? (form.dataset.noStyleNameError || '') : '');
        }
        if (msg.length > 0) {
            window.alert(msg);
            return false;
        }
        return true;
    }

    function deleteStyle(control) {
        if (getEl('style').selectedIndex === 0) {
            return false;
        }
        const form = control.form || getEl('manageCssStylesForm');
        const prompt = form ? decodeNewlines(form.dataset.confirmDelete) : '';
        return window.confirm(prompt);
    }

    carlosPage.start('admin.manageCodeStyles', () => {
        bindColourSwatches();
    });

    carlosPage.on('change', {
        'admin.manageCodeStyles.addStyle': (select) => {
            addStyle(select.id, select.options[select.selectedIndex]);
        },
        'admin.manageCodeStyles.checkColours': checkColours,
        'admin.manageCodeStyles.enableEdit': enableEdit
    });

    carlosPage.on('input', {
        'admin.manageCodeStyles.checkColours': checkColours
    });

    carlosPage.on('click', {
        'admin.manageCodeStyles.edit': (control, event) => {
            event.preventDefault();
            edit();
        },
        'admin.manageCodeStyles.delete': (control, event) => {
            if (!deleteStyle(control)) {
                event.preventDefault();
            }
        },
        'admin.manageCodeStyles.applyStyle': (control, event) => {
            event.preventDefault();
            getEl('example').style.cssText = getEl('styleText').value;
        },
        'admin.manageCodeStyles.clear': (control, event) => {
            event.preventDefault();
            reinit();
        },
        'admin.manageCodeStyles.save': (control, event) => {
            if (!checkfields(control)) {
                event.preventDefault();
            }
        }
    });
}());
