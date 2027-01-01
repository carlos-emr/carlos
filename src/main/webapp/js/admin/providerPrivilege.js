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
 * Modifications by CARLOS Contributors, 2026: extracted from admin/providerPrivilege.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function uncheckSiblings(el) {
        const myName = el.attr('name');
        el.parents('td').find('input:checkbox[name^="privilege"]').each(function () {
            if (window.jQuery(this).attr('name') !== myName) {
                window.jQuery(this).prop('checked', false);
            }
        });
    }

    function uncheckExclusiveSiblings(el) {
        const myName = el.attr('name');
        el.parents('td').find('input:checkbox[name^="privilege"]').each(function () {
            const name = window.jQuery(this).attr('name');
            if (name !== myName && (name.endsWith('x') || name.endsWith('o'))) {
                window.jQuery(this).prop('checked', false);
            }
        });
    }

    function updateProviderSelectorStyle() {
        const form = document.forms.namedItem('myform2');
        if (!form) {
            return;
        }
        const fields = form.elements;
        const roleSelected = fields.namedItem('roleUserGroup').value !== '';
        const provider = fields.namedItem('roleUserGroup1');
        provider.style.backgroundColor = roleSelected ? 'silver' : 'white';
        provider.style.color = roleSelected ? 'silver' : 'black';
    }

    carlosPage.start('admin.providerPrivilege', (root) => {
        const $ = window.jQuery;
        const addTableEl = root.querySelector('#addtbl');
        if (addTableEl) {
            const allLabel = addTableEl.dataset.allLabel || 'All';
            const languageUrl = addTableEl.dataset.languageUrl || '';
            const options = {
                lengthMenu: [[8, 16, 32, -1], [8, 16, 32, allLabel]],
                order: []
            };
            if (languageUrl) {
                options.language = { url: languageUrl };
            }
            const addTable = $(addTableEl).DataTable(options);

            // DataTables keeps only the rows of the page in view in the document, and the browser posts
            // only those. Add the ticked objects of the other pages to what the form sends.
            const addForm = document.forms.namedItem('myform2');
            if (addForm) {
                $(addForm).on('formdata', function (event) {
                    const formData = event.originalEvent.formData;
                    addTable.rows().nodes().toArray().forEach(function (row) {
                        if (row.isConnected || !row.querySelector('input[name^="object$"]:checked')) {
                            return;
                        }
                        row.querySelectorAll('input[type="checkbox"]:checked, select').forEach(function (control) {
                            formData.append(control.name, control.value);
                        });
                    });
                });
            }
        }

        $(root).on('change', 'input:checkbox[name^="privilege"]', function () {
            const current = $(this);
            if (!current.is(':checked')) {
                return;
            }
            const name = current.attr('name') || '';
            const priv = name.charAt(name.length - 1);
            if (priv === 'x' || priv === 'o') {
                uncheckSiblings(current);
            } else if (priv === 'r' || priv === 'w' || priv === 'u' || priv === 'd') {
                uncheckExclusiveSiblings(current);
            }
        });
    });

    carlosPage.on('change', {
        'admin.providerPrivilege.roleChanged': updateProviderSelectorStyle
    });
}());
