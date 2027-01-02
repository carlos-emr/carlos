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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from admin/keygen/keyManager.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function keyManagerTable() {
        return document.getElementById('keyManagerTable');
    }

    function onSelectService() {
        const table = keyManagerTable();
        const selectKeyList = document.getElementById('selectKeyList');
        if (!table || !selectKeyList || selectKeyList.options.length <= 0) {
            return;
        }

        jQuery.getJSON(table.dataset.getUrl, {id: getSelectListValue(selectKeyList)}, (xml) => {
            if (xml.success === false) {
                alert(xml.error);
                return;
            }
            const privateKeyField = document.getElementById('privateKey');
            if (privateKeyField) {
                privateKeyField.textContent = xml.base64EncodedPrivateKey;
            }

            const selectProfessionalSpecialistList = document.getElementById('selectProfessionalSpecialistList');
            if (selectProfessionalSpecialistList) {
                selectProfessionalSpecialistList.selectedIndex = 0;
                // JSON anomaly where null is returned as 0.
                if (xml.matchingProfessionalSpecialistId != null && xml.matchingProfessionalSpecialistId != 0) {
                    selectSelectListOption(selectProfessionalSpecialistList, xml.matchingProfessionalSpecialistId);
                }
            }
        }).fail((xhr) => {
            if (xhr.responseJSON && xhr.responseJSON.error) {
                alert(xhr.responseJSON.error);
            }
        });
    }

    function updateMatchingProfessionalSpecialist() {
        const table = keyManagerTable();
        const selectKeyList = document.getElementById('selectKeyList');
        const selectProfessionalSpecialistList = document.getElementById('selectProfessionalSpecialistList');
        if (!table || !selectKeyList || !selectProfessionalSpecialistList) {
            return;
        }

        jQuery.post(table.dataset.updateUrl, {
            serviceName: getSelectListValue(selectKeyList),
            professionalSpecialistId: getSelectListValue(selectProfessionalSpecialistList)
        }, () => {
            alert('Changes saved.');
        }).fail(() => {
            alert('The change was not saved.');
        });
    }

    carlosPage.start('admin.labUploadUrl', (cell) => {
        cell.textContent = window.location.origin + cell.textContent.trim();
    });

    carlosPage.start('admin.keyManager', () => {
        onSelectService();
    });

    carlosPage.on('click', {
        'admin.openCreateKey': (button) => {
            document.location = button.dataset.url;
        },
        'admin.updateMatchingSpecialist': updateMatchingProfessionalSpecialist
    });

    carlosPage.on('change', {
        'admin.selectKeyService': onSelectService
    });
}());
