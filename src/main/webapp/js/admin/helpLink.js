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
 * Modifications by CARLOS Contributors, 2026: derived from helpLink.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const CHARACTER_LIMIT = 2000;

    function updateCharacterCount(container, editor, messages) {
        if (!container) {
            return;
        }
        const length = editor.getHTML().length;
        const alert = document.createElement('div');
        const label = document.createElement('strong');
        if (length > CHARACTER_LIMIT) {
            alert.className = 'alert';
            label.textContent = messages.warning;
        } else {
            alert.className = 'alert alert-success';
            label.textContent = messages.good;
        }
        alert.appendChild(label);
        alert.appendChild(document.createTextNode(
            ' ' + messages.limit + '. ' + messages.count + ' = ' + length
        ));
        container.replaceChildren(alert);

        const detailsSave = document.getElementById('detailsSave');
        if (detailsSave) {
            detailsSave.disabled = length > CHARACTER_LIMIT;
        }
    }

    function showChoice() {
        const checked = document.querySelector('.helpOption:checked');
        const isWebsite = Boolean(checked && checked.value === 'website');
        const websiteForm = document.getElementById('websiteForm');
        if (websiteForm) {
            for (const input of websiteForm.querySelectorAll('input, select, textarea, button')) {
                input.disabled = !isWebsite;
            }
        }
        const detailsSave = document.getElementById('detailsSave');
        if (detailsSave) {
            detailsSave.disabled = isWebsite;
        }
        const websiteDiv = document.getElementById('websiteDiv');
        if (websiteDiv) {
            websiteDiv.classList.toggle('info', isWebsite);
        }
        const detailsDiv = document.getElementById('detailsDiv');
        if (detailsDiv) {
            detailsDiv.classList.toggle('info', !isWebsite);
        }
        const websiteSave = document.getElementById('websiteSave');
        if (websiteSave) {
            websiteSave.classList.toggle('btn-primary', isWebsite);
        }
        if (detailsSave) {
            detailsSave.classList.toggle('btn-primary', !isWebsite);
        }
    }

    carlosPage.start('admin.helpLink', function (root) {
        const Editor = toastui.Editor;
        const editor = new Editor({
            el: document.querySelector('#resource_helpHtml_editor'),
            height: '200px',
            initialEditType: 'wysiwyg',
            usageStatistics: false,
            initialValue: '',
            hideModeSwitch: true,
            toolbarItems: [['bold', 'italic', 'strike'], ['ul', 'ol'], ['link']],
            customHTMLSanitizer: function (html) {
                return carlosPage.clean(html);
            }
        });

        const initialDetails = root.dataset.details || '';
        if (initialDetails) {
            editor.setHTML(initialDetails);
        }

        const detailsForm = document.getElementById('detailsForm');
        if (detailsForm) {
            detailsForm.addEventListener('submit', function () {
                const hidden = document.getElementById('resource_helpHtml_hidden');
                if (hidden) {
                    hidden.value = editor.getHTML();
                }
            });
        }

        const chars = document.getElementById('chars');
        const messages = {
            warning: root.dataset.msgWarning || '',
            good: root.dataset.msgGood || '',
            limit: root.dataset.msgCharacterLimit || '',
            count: root.dataset.msgCharacterCount || ''
        };
        editor.on('change', function () {
            updateCharacterCount(chars, editor, messages);
        });

        showChoice();
    });

    carlosPage.on('change', {
        'admin.helpLink.choice': showChoice
    });
}());
