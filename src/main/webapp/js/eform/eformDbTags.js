/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function updateMain(tagName) {
        if (!window.opener || window.opener.closed || !window.opener.document) {
            return;
        }
        const select = window.opener.document.getElementById('oscarDbTagSelect');
        if (!select) {
            return;
        }
        for (const option of select.options) {
            if (typeof option === 'object' && option.text === tagName) {
                option.selected = true;
                select.dispatchEvent(new Event('change'));
                break;
            }
        }
        const menuTexts = window.opener.document.getElementsByClassName('ui-selectmenu-text');
        if (tagName.indexOf('#') > -1) {
            window.alert('Reserved for later use');
            return;
        }
        if (menuTexts.length < 3 && menuTexts[1]) {
            menuTexts[1].textContent = tagName;
        } else if (menuTexts[3]) {
            menuTexts[3].textContent = tagName;
        }
        const checkbox = window.opener.document.getElementById('toggleGOscarDbCheckbox');
        if (checkbox) {
            checkbox.click();
            checkbox.click();
        }
    }

    function init() {
        const table = document.getElementsByClassName('listing')[0];
        if (!table) {
            return;
        }
        let savedColor = '';
        const rows = table.getElementsByTagName('tr');
        for (let i = 0; i < rows.length; i++) {
            const row = rows[i];
            if (i % 2 === 0) {
                row.style.backgroundColor = 'lightblue';
            }
            row.addEventListener('click', () => {
                const cell = row.getElementsByTagName('td')[0];
                if (!cell) {
                    return;
                }
                const cleaned = cell.textContent.replace(/#/g, '').replace(/\*/g, '').replace(/ \(u\)/g, '');
                updateMain(cleaned);
            });
            row.addEventListener('mouseover', () => {
                const cell = row.getElementsByTagName('td')[0];
                if (!cell) {
                    return;
                }
                savedColor = row.style.backgroundColor;
                cell.style.backgroundColor = 'yellow';
            });
            row.addEventListener('mouseleave', () => {
                const cell = row.getElementsByTagName('td')[0];
                if (!cell) {
                    return;
                }
                cell.style.backgroundColor = savedColor;
            });
        }
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init);
    } else {
        init();
    }
}());
