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
 * Modifications by CARLOS Contributors, 2026: extracted from FlowsheetAdd.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};

    function updateScope() {
        var scopeVal = document.getElementById('scope').value;
        if (scopeVal === 'clinic' || scopeVal === '') {
            document.getElementById('providerTR').style.display = 'none';
            document.getElementById('patientTR').style.display = 'none';
        }
        if (scopeVal === 'provider') {
            document.getElementById('providerTR').style.display = '';
            document.getElementById('patientTR').style.display = 'none';
        }
        if (scopeVal === 'patient') {
            document.getElementById('providerTR').style.display = 'none';
            document.getElementById('patientTR').style.display = '';
        }
    }

    function getSystemFlowsheets() {
        carlosPage.get(settings.listSystemUrl)
            .then(function (response) {
                return response.json();
            })
            .then(function (xml) {
                var arr = [];
                if (Array.isArray(xml && xml.results)) {
                    arr = xml.results;
                } else if (xml && xml.results) {
                    arr = [xml.results];
                }

                var $template = jQuery('#template');
                $template.empty();
                $template.append(jQuery('<option>').val('').text('Select Below'));

                for (var i = 0; i < arr.length; i++) {
                    var fs = arr[i];
                    if (!fs) {
                        continue;
                    }
                    $template.append(jQuery('<option>')
                        .val(fs.name != null ? fs.name : '')
                        .text(fs.displayName != null ? fs.displayName : ''));
                }
            })
            .catch(function (err) {
                console.error('Failed to load system flowsheets', err);
            });
    }

    function saveFlowsheet() {
        var form = document.getElementById('theForm');
        if (!form.reportValidity()) {
            return;
        }
        carlosPage.send(settings.saveUrl, new FormData(form))
            .then(function (response) {
                return response.json();
            })
            .then(function (data) {
                const pending = data.refreshPending ? '?refreshPending=1' : '';
                location.href = settings.managerUrl + pending;
            })
            .catch(function () {
                document.getElementById('save-error').hidden = false;
            });
    }

    function updateDetails() {
        var template = document.getElementById('template').value;
        if (template !== '') {
            carlosPage.get(settings.templateDetailsUrl + '?template=' + encodeURIComponent(template))
                .then(function (response) {
                    return response.json();
                })
                .then(function (xml) {
                    document.getElementById('recommendationColour').value = xml.recommendationColour ?? '';
                    document.getElementById('warningColour').value = xml.warningColour ?? '';
                    document.getElementById('triggers').value = xml.dxTriggers ?? '';
                })
                .catch(function (err) {
                    console.error('Failed to load template details', err);
                });
        }
    }

    carlosPage.start('encounter.flowsheetAdd', function (root) {
        settings = JSON.parse(root.dataset.settings);
        updateScope();
        getSystemFlowsheets();

        initDemographicAutocomplete('#demographicAC', settings.contextPath,
            function (demographicNo, formattedName) {
                document.getElementById('demographicNo').value = demographicNo;
                document.getElementById('demographicAC').value = formattedName;
            });

        initProviderAutocomplete('#providerAC', settings.contextPath,
            function (providerNo, firstName, lastName) {
                document.getElementById('providerNo').value = providerNo;
                document.getElementById('providerAC').value = lastName + ',' + firstName;
            });
    });

    carlosPage.on('change', {
        'encounter.flowsheetAdd.templateChange': function () {
            updateDetails();
        },
        'encounter.flowsheetAdd.scopeChange': function () {
            updateScope();
        }
    });

    carlosPage.on('click', {
        'encounter.flowsheetAdd.save': function () {
            saveFlowsheet();
        }
    });
}());
