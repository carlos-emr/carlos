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
 * Modifications by CARLOS Contributors, 2026: extracted from FlowsheetAddTarget.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};

    function loadIndicators() {
        carlosPage.get(settings.indicatorsUrl)
            .then(function (response) {
                return response.json();
            })
            .then(function (xml) {
                var arr = [];
                if (Array.isArray(xml && xml.indicators)) {
                    arr = xml.indicators;
                } else if (xml && xml.indicators) {
                    arr = [xml.indicators];
                }

                var $indicator = jQuery('#indicator');
                for (var i = 0; i < arr.length; i++) {
                    if (!arr[i]) {
                        continue;
                    }
                    $indicator.append(jQuery('<option>', {
                        value: arr[i].key,
                        text: arr[i].key
                    }));
                }
            })
            .catch(function (err) {
                console.error('Failed to load flowsheet indicators', err);
            });
    }

    function saveItem() {
        carlosPage.send(settings.saveTargetUrl, new FormData(document.getElementById('theForm')))
            .then(function () {
                location.href = settings.itemEditorUrl;
            })
            .catch(function () {
                document.getElementById('rule-save-error').hidden = false;
            });
    }

    carlosPage.start('encounter.flowsheetAddTarget', function (root) {
        settings = JSON.parse(root.dataset.settings);
        loadIndicators();
    });

    carlosPage.on('click', {
        'encounter.flowsheetAddTarget.save': function () {
            saveItem();
        }
    });
}());
