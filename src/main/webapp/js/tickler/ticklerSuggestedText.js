/*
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

(function () {
    'use strict';

    let settings = {emptyText: ''};

    function setEmpty(selectbox) {
        const option = document.createElement('option');
        option.text = settings.emptyText;
        option.value = '';
        selectbox.add(option);
    }

    function swap(srcName, dstName) {
        const src = document.getElementsByName(srcName)[0];
        const dst = document.getElementsByName(dstName)[0];
        if (!src || !dst) {
            return;
        }
        // If nothing or the empty placeholder is selected, do nothing.
        if (src.selectedIndex === -1 || src.options[0].value === '') {
            return;
        }
        // Replace empty placeholder in destination with moved options.
        if (dst.options.length > 0 && dst.options[0].value === '') {
            dst.remove(0);
        }
        for (let idx = src.options.length - 1; idx >= 0; --idx) {
            if (src.options[idx].selected) {
                const moved = document.createElement('option');
                moved.text = src.options[idx].text;
                moved.value = src.options[idx].value;
                moved.className = src.options[idx].className;
                moved.selected = false;
                dst.add(moved);
                src.remove(idx);
            }
        }
        if (src.options.length === 0) {
            setEmpty(src);
        }
    }

    function addToList(listName, srcId) {
        const dst = document.getElementsByName(listName)[0];
        const src = document.getElementById(srcId);
        if (!dst || !src) {
            return;
        }
        if (src.value.trim() === '') {
            src.focus();
            return;
        }
        const optionClass = dst.options.length ? dst.options[dst.options.length - 1].className : '';
        if (dst.options.length > 0 && dst.options[0].value === '') {
            dst.remove(0);
        }
        const option = document.createElement('option');
        option.text = src.value;
        option.value = 'text:' + src.value;
        option.className = optionClass;
        option.selected = false;
        dst.add(option);
        src.value = '';
    }

    function selectAll(listName) {
        const list = document.getElementsByName(listName)[0];
        if (!list) {
            return;
        }
        for (let idx = list.options.length - 1; idx >= 0; --idx) {
            list.options[idx].selected = true;
        }
    }

    carlosPage.start('tickler.suggestedText', function (root) {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
    });

    carlosPage.on('click', {
        'tickler.moveToInactive': function () {
            swap('activeText', 'inactiveText');
        },
        'tickler.moveToActive': function () {
            swap('inactiveText', 'activeText');
        },
        'tickler.addSuggestion': function () {
            addToList('activeText', 'newTextSuggest');
        }
    });

    carlosPage.on('keydown', {
        'tickler.addOnEnter': function (input, event) {
            if (event.key === 'Enter' && !event.isComposing) {
                event.preventDefault();
                if (input.form && input.form.elements.addNewTextSuggest) {
                    input.form.elements.addNewTextSuggest.click();
                }
            }
        }
    });

    carlosPage.on('submit', {
        'tickler.selectAllSuggestions': function () {
            selectAll('activeText');
            selectAll('inactiveText');
        }
    });
}());
