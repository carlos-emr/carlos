/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function closeAndRefreshAlerts() {
        const opener = carlosPage.opener();
        if (opener && typeof opener.callRefreshTabAlerts === 'function') {
            opener.callRefreshTabAlerts('oscar_new_msg');
            setTimeout(() => window.close(), 100);
        } else {
            window.close();
        }
    }

    function popupSearchDemo(searchDemoUrl, keyword) {
        const windowProps = 'height=700,width=980,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const url = searchDemoUrl + '?keyword=' + encodeURIComponent(keyword || '') + '&firstSearch=true';
        const popUp = window.open(url, 'msgSearchDemo', windowProps);
        if (popUp) {
            if (!popUp.opener) {
                popUp.opener = window;
            }
            popUp.focus();
        }
    }

    function initDemographicAutocomplete(searchUrl, keywordInput, demoNoInput, selectedDemoInput) {
        if (!searchUrl || !keywordInput || !demoNoInput) {
            return;
        }
        const minLength = 2;
        let latestRequest = 0;

        const wrapper = document.createElement('div');
        wrapper.className = 'msg-autocomplete-wrapper';
        keywordInput.parentNode.insertBefore(wrapper, keywordInput);
        wrapper.appendChild(keywordInput);

        const dropdown = document.createElement('ul');
        dropdown.className = 'demographic-autocomplete-list';
        wrapper.appendChild(dropdown);

        function closeDropdown() {
            dropdown.style.display = 'none';
            dropdown.replaceChildren();
        }

        function selectItem(item) {
            const name = item.formattedName || item.label || '';
            keywordInput.value = name;
            demoNoInput.value = item.value || item.demographicNo || '';
            if (selectedDemoInput) {
                selectedDemoInput.value = name;
            }
            closeDropdown();
        }

        function renderItems(items) {
            dropdown.replaceChildren();
            if (!Array.isArray(items) || items.length === 0) {
                closeDropdown();
                return;
            }
            items.forEach((item) => {
                const li = document.createElement('li');
                const bold = document.createElement('b');
                bold.textContent = item.label || item.formattedName || '';
                li.appendChild(bold);
                if (item.provider) {
                    li.appendChild(document.createElement('br'));
                    li.appendChild(document.createTextNode(item.provider));
                }
                li.addEventListener('mousedown', (event) => {
                    event.preventDefault();
                    selectItem(item);
                });
                dropdown.appendChild(li);
            });
            dropdown.style.display = 'block';
        }

        keywordInput.addEventListener('input', async () => {
            const term = keywordInput.value;
            demoNoInput.value = '';
            if (selectedDemoInput) {
                selectedDemoInput.value = '';
            }
            if (term.length < minLength) {
                latestRequest += 1;
                closeDropdown();
                return;
            }
            const requestId = ++latestRequest;
            const url = searchUrl + '?jqueryJSON=true&activeOnly=true&term=' + encodeURIComponent(term);
            try {
                const response = await carlosPage.get(url);
                const items = await response.json();
                if (requestId === latestRequest) {
                    renderItems(items);
                }
            } catch {
                if (requestId === latestRequest) {
                    closeDropdown();
                }
            }
        });

        keywordInput.addEventListener('blur', () => {
            setTimeout(closeDropdown, 200);
        });

        document.addEventListener('click', (event) => {
            if (!wrapper.contains(event.target)) {
                closeDropdown();
            }
        });
    }

    carlosPage.on('click', {
        'messenger.exit': () => closeAndRefreshAlerts(),
        'messenger.dismissAlert': (button) => {
            const alert = button.closest('.alert');
            if (alert) {
                alert.style.display = 'none';
            }
        }
    });

    window.carlosMessenger = Object.freeze({
        closeAndRefreshAlerts,
        popupSearchDemo,
        initDemographicAutocomplete
    });
}());
