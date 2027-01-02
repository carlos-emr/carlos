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
 * Modifications by CARLOS Contributors, 2026: extracted from FlowsheetItemEditor.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = {};

    function createRemoveIcon() {
        const ns = 'http://www.w3.org/2000/svg';
        const svg = document.createElementNS(ns, 'svg');
        svg.setAttribute('width', '14');
        svg.setAttribute('height', '14');
        svg.setAttribute('viewBox', '0 0 16 16');
        svg.setAttribute('fill', 'currentColor');
        svg.setAttribute('aria-hidden', 'true');
        svg.style.color = '#dc3545';
        svg.style.verticalAlign = 'middle';
        const path = document.createElementNS(ns, 'path');
        path.setAttribute('d', 'M4.646 4.646a.5.5 0 0 1 .708 0L8 7.293l2.646-2.647a.5.5 0 0 1 .708.708L8.707 8l2.647 2.646a.5.5 0 0 1-.708.708L8 8.707l-2.646 2.647a.5.5 0 0 1-.708-.708L7.293 8 4.646 5.354a.5.5 0 0 1 0-.708z');
        svg.appendChild(path);
        return svg;
    }

    function loadItem() {
        carlosPage.get(settings.itemDetailsUrl)
            .then(function (response) {
                return response.json();
            })
            .then(function (xml) {
                document.getElementById('displayName').value = xml.displayName ?? '';
                document.getElementById('guideline').value = xml.guideline ?? '';
                document.getElementById('graphable').value = xml.graphable ?? '';
                document.getElementById('measuringInstruction').value = xml.measuringInstruction ?? '';
                document.getElementById('validations').value = xml.validationId ?? '';
            })
            .catch(function (err) {
                console.error('Failed to load flowsheet item details', err);
            });
    }

    function loadValidations() {
        carlosPage.get(settings.validationsUrl)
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

                var $select = jQuery('#validations');
                for (var i = 0; i < arr.length; i++) {
                    if (!arr[i]) {
                        continue;
                    }
                    $select.append(jQuery('<option>')
                        .val(arr[i].id != null ? arr[i].id : '')
                        .text(arr[i].displayName != null ? arr[i].displayName : ''));
                }

                loadItem();
            })
            .catch(function (err) {
                console.error('Failed to load validations', err);
            });
    }

    function loadWarnings() {
        carlosPage.get(settings.warningsUrl)
            .then(function (response) {
                return response.json();
            })
            .then(function (xml) {
                var tbody = jQuery('#warningTable tbody');
                tbody.empty();

                var rules = Array.isArray(xml && xml.rules) ? xml.rules : [];
                for (var x = 0; x < rules.length; x++) {
                    var rule = rules[x];
                    if (!rule) {
                        continue;
                    }
                    var $tr = jQuery('<tr>');
                    var $removeLink = jQuery('<a>')
                        .attr({
                            href: '#',
                            title: 'Remove',
                            'aria-label': 'Remove',
                            'data-on-click': 'encounter.flowsheetItemEditor.removeWarning',
                            'data-hash': rule.hash != null ? String(rule.hash) : ''
                        })
                        .append(createRemoveIcon());
                    $tr.append(jQuery('<td>').append($removeLink));
                    $tr.append(jQuery('<td>').text(rule.strength != null ? rule.strength : ''));
                    $tr.append(jQuery('<td>').text(rule.type != null ? rule.type : ''));
                    $tr.append(jQuery('<td>').text(rule.param != null ? rule.param : ''));
                    $tr.append(jQuery('<td>').text(rule.value != null ? rule.value : ''));
                    tbody.append($tr);
                }
            })
            .catch(function (err) {
                console.error('Failed to load warnings', err);
            });
    }

    function loadTargets() {
        carlosPage.get(settings.targetsUrl)
            .then(function (response) {
                return response.json();
            })
            .then(function (xml) {
                var tbody = jQuery('#targetTable tbody');
                tbody.empty();

                var rules = Array.isArray(xml && xml.rules) ? xml.rules : [];
                for (var x = 0; x < rules.length; x++) {
                    var rule = rules[x];
                    if (!rule) {
                        continue;
                    }
                    var $tr = jQuery('<tr>');
                    var $removeLink = jQuery('<a>')
                        .attr({
                            href: '#',
                            title: 'Remove',
                            'aria-label': 'Remove',
                            'data-on-click': 'encounter.flowsheetItemEditor.removeTarget',
                            'data-hash': rule.hash != null ? String(rule.hash) : ''
                        })
                        .append(createRemoveIcon());
                    $tr.append(jQuery('<td>').append($removeLink));
                    $tr.append(jQuery('<td>').text(rule.indicator != null ? rule.indicator : ''));
                    $tr.append(jQuery('<td>').text(rule.type != null ? rule.type : ''));
                    $tr.append(jQuery('<td>').text(rule.param != null ? rule.param : ''));
                    $tr.append(jQuery('<td>').text(rule.value != null ? rule.value : ''));
                    tbody.append($tr);
                }
            })
            .catch(function (err) {
                console.error('Failed to load targets', err);
            });
    }

    function saveItem() {
        carlosPage.send(settings.saveItemUrl, new FormData(document.getElementById('theForm')))
            .then(function () {
                location.href = settings.flowsheetEditorUrl;
            })
            .catch(function () {
                document.getElementById('save-error').hidden = false;
            });
    }

    function removeWarning(hash) {
        carlosPage.send(settings.removeWarningUrl, {
            flowsheetId: settings.flowsheetId,
            kind: settings.kind,
            type: settings.measurementType,
            hash: hash
        }).then(function () {
            loadWarnings();
        }).catch(function (err) {
            console.error('Failed to remove warning', err);
        });
    }

    function removeTarget(hash) {
        carlosPage.send(settings.removeTargetUrl, {
            flowsheetId: settings.flowsheetId,
            kind: settings.kind,
            type: settings.measurementType,
            hash: hash
        }).then(function () {
            loadTargets();
        }).catch(function (err) {
            console.error('Failed to remove target', err);
        });
    }

    carlosPage.start('encounter.flowsheetItemEditor', function (root) {
        settings = JSON.parse(root.dataset.settings);
        loadValidations();
        loadWarnings();
        loadTargets();
    });

    carlosPage.on('click', {
        'encounter.flowsheetItemEditor.save': function () {
            saveItem();
        },
        'encounter.flowsheetItemEditor.addWarning': function () {
            location.href = settings.addWarningUrl;
        },
        'encounter.flowsheetItemEditor.addTarget': function () {
            location.href = settings.addTargetUrl;
        },
        'encounter.flowsheetItemEditor.removeWarning': function (control, event) {
            event.preventDefault();
            removeWarning(control.dataset.hash || '');
        },
        'encounter.flowsheetItemEditor.removeTarget': function (control, event) {
            event.preventDefault();
            removeTarget(control.dataset.hash || '');
        }
    });
}());
