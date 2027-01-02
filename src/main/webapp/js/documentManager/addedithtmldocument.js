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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026: externalized from addedithtmldocument.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = { subClasses: [], defaultDesc: 'Enter Title', defaultType: '', descriptionMaxLength: 255 };
    let msgDescriptionTooLong = '';

    function setupSubClassAutocomplete(input, dropdown) {
        if (!input || !dropdown) {
            return;
        }
        input.addEventListener('input', function () {
            const val = input.value.toLowerCase();
            while (dropdown.firstChild) {
                dropdown.removeChild(dropdown.firstChild);
            }
            if (val.length === 0) {
                dropdown.style.display = 'none';
                return;
            }
            const matches = (settings.subClasses || []).filter(function (item) {
                return item.toLowerCase().indexOf(val) !== -1;
            });
            if (matches.length === 0) {
                dropdown.style.display = 'none';
                return;
            }
            const ul = document.createElement('ul');
            matches.forEach(function (match) {
                const li = document.createElement('li');
                li.textContent = match;
                li.style.cursor = 'pointer';
                li.addEventListener('mousedown', function (e) {
                    e.preventDefault();
                    input.value = match;
                    dropdown.style.display = 'none';
                });
                li.addEventListener('mouseover', function () {
                    li.classList.add('selected');
                });
                li.addEventListener('mouseout', function () {
                    li.classList.remove('selected');
                });
                ul.appendChild(li);
            });
            dropdown.appendChild(ul);
            dropdown.style.display = 'block';
        });
        input.addEventListener('blur', function () {
            setTimeout(function () {
                dropdown.style.display = 'none';
            }, 200);
        });
    }

    function submitUpload(form) {
        form.Submit.disabled = true;
        let ans = true;
        if (Array.from(form.docDesc.value.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '')).length > settings.descriptionMaxLength) {
            window.alert(msgDescriptionTooLong);
            form.docDesc.focus();
            ans = false;
        }
        if (ans && form.reviewerId.value !== '') {
            ans = window.confirm('Re-submitting this HTML will remove reviewer information. Confirm?');
        }
        if (ans && !window.validDate('observationDate')) {
            window.alert('Invalid Date: must be in format yyyy/mm/dd');
            ans = false;
        }
        form.Submit.disabled = false;
        return ans;
    }

    function checkDefaultValue(field) {
        if (field.value === settings.defaultDesc || field.value === settings.defaultType) {
            field.value = '';
        }
    }

    function reviewed(button) {
        const form = button.form;
        form.reviewDoc.value = true;
        if (submitUpload(form) && form.reportValidity()) {
            form.submit();
        } else {
            form.reviewDoc.value = false;
        }
    }

    function newDocType() {
        const newOpt = window.prompt('Please enter new document type:', '');
        if (newOpt === null) {
            return;
        }
        if (newOpt !== '') {
            const select = document.getElementById('docType');
            select.options[select.length] = new Option(newOpt, newOpt);
            select.options[select.length - 1].selected = true;
        } else {
            window.alert('Invalid entry');
        }
    }

    window.carlosPage.start('documentManager.addEditHtml', function (root) {
        settings = JSON.parse(root.dataset.settings || '{}');
        msgDescriptionTooLong = root.dataset.msgDescriptionTooLong || '';
        setupSubClassAutocomplete(
            document.getElementById('docSubClass'),
            document.getElementById('docSubClass_list'));
        if (typeof window.Calendar !== 'undefined') {
            window.Calendar.setup({
                inputField: 'observationDate',
                ifFormat: '%Y/%m/%d',
                showsTime: false,
                button: 'obsdate',
                singleClick: true,
                step: 1
            });
        }
    });

    window.carlosPage.on('submit', {
        'documentManager.addEditHtml.submit': (form, event) => {
            if (!submitUpload(form)) {
                event.preventDefault();
            }
        }
    });

    window.carlosPage.on('click', {
        'documentManager.addEditHtml.newDocType': () => newDocType(),
        'documentManager.addEditHtml.reviewed': (button) => reviewed(button)
    });

    window.carlosPage.on('focus', {
        'documentManager.addEditHtml.clearDefault': (field) => checkDefaultValue(field)
    });
}());
