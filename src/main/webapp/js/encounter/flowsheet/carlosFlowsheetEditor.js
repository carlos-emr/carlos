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
 * Modifications by CARLOS Contributors, 2026: extracted from FlowsheetEditor.jsp.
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

    function editItem(flowsheetId, kind, type) {
        location.href = settings.itemEditorUrl
            + '?flowsheetId=' + encodeURIComponent(flowsheetId)
            + '&kind=' + encodeURIComponent(kind)
            + '&measurementType=' + encodeURIComponent(type);
    }

    function removeItem(kind, type) {
        carlosPage.send(settings.removeItemUrl, {
            flowsheetId: settings.flowsheetId,
            kind: kind,
            id: type
        }).then(function () {
            loadFlowsheet();
        }).catch(function (err) {
            console.error('Failed to remove flowsheet item', err);
        });
    }

    function sortItem(id, direction) {
        alert('sort ' + direction);
    }

    function loadFlowsheet() {
        carlosPage.get(settings.detailsUrl)
            .then(function (response) {
                return response.json();
            })
            .then(function (xml) {
                var tbody = jQuery('#itemTable tbody');
                tbody.empty();
                document.getElementById('name').textContent = xml.name ?? '';
                document.getElementById('template').textContent = xml.template ?? '';
                document.getElementById('createdBy').textContent = xml.createdBy ?? '';
                document.getElementById('createdDate').textContent = xml.createdDate ?? '';
                var triggers = Array.isArray(xml.triggers) ? xml.triggers : [];
                document.getElementById('dxCodeTriggers').innerText = triggers.join('\n');
                document.getElementById('recommendationColour').textContent = xml.recommendationColour ?? '';
                document.getElementById('warningColour').textContent = xml.warningColour ?? '';

                var items = Array.isArray(xml.items) ? xml.items : [];
                for (var x = 0; x < items.length; x++) {
                    var item = items[x];
                    if (!item) {
                        continue;
                    }
                    var $tr = jQuery('<tr>');
                    var $tdActions = jQuery('<td>');
                    var $removeLink = jQuery('<a>')
                        .attr({
                            href: '#',
                            title: 'Remove',
                            'aria-label': 'Remove',
                            'data-on-click': 'encounter.flowsheetEditor.remove',
                            'data-item-kind': item.kind ?? '',
                            'data-item-type': item.type ?? ''
                        })
                        .append(createRemoveIcon());
                    var $editLink = jQuery('<a>')
                        .attr({
                            href: '#',
                            'data-on-click': 'encounter.flowsheetEditor.edit',
                            'data-item-kind': item.kind ?? '',
                            'data-item-type': item.type ?? ''
                        })
                        .append(jQuery('<img>').attr({src: settings.editIconUrl, border: '0'}));
                    var $upLink = jQuery('<a>')
                        .attr({
                            href: '#',
                            'data-on-click': 'encounter.flowsheetEditor.sort',
                            'data-item-type': item.type ?? '',
                            'data-direction': 'up'
                        })
                        .append(jQuery('<img>').attr({src: settings.upArrowUrl, border: '0'}));
                    var $downLink = jQuery('<a>')
                        .attr({
                            href: '#',
                            'data-on-click': 'encounter.flowsheetEditor.sort',
                            'data-item-type': item.type ?? '',
                            'data-direction': 'down'
                        })
                        .append(jQuery('<img>').attr({src: settings.downArrowUrl, border: '0'}));
                    $tdActions.append($removeLink).append('\u00a0').append($editLink).append('\u00a0').append($upLink).append('\u00a0').append($downLink);
                    $tr.append($tdActions);
                    $tr.append(jQuery('<td>').text(item.type ?? ''));
                    $tr.append(jQuery('<td>').text(item.displayName ?? ''));
                    $tr.append(jQuery('<td>').text(item.guideline ?? ''));
                    $tr.append(jQuery('<td>').text(item.graphable ?? ''));
                    $tr.append(jQuery('<td>').text(item.measuringInstruction ?? ''));
                    $tr.append(jQuery('<td>').text(item.validation ?? ''));
                    tbody.append($tr);
                }
            })
            .catch(function (err) {
                console.error('Failed to load flowsheet details', err);
            });
    }

    function loadOptions(url, selectSelector) {
        carlosPage.get(url)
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
                var $select = jQuery(selectSelector);
                for (var i = 0; i < arr.length; i++) {
                    if (!arr[i]) {
                        continue;
                    }
                    $select.append(jQuery('<option>').attr('value', arr[i].id ?? '').text(arr[i].displayName ?? ''));
                }
            })
            .catch(function (err) {
                console.error('Failed to load options', err);
            });
    }

    function addMeasurement() {
        var typeId = document.getElementById('types').value;
        if (typeId === '') return;

        carlosPage.send(settings.addMeasurementUrl, {
            flowsheetId: settings.flowsheetId,
            measurementTypeId: typeId
        }).then(function () {
            loadFlowsheet();
        }).catch(function (err) {
            console.error('Failed to add measurement', err);
        });
    }

    function addPrevention() {
        var typeId = document.getElementById('preventionTypes').value;
        if (typeId === '') return;

        carlosPage.send(settings.addPreventionUrl, {
            flowsheetId: settings.flowsheetId,
            preventionType: typeId
        }).then(function () {
            loadFlowsheet();
        }).catch(function (err) {
            console.error('Failed to add prevention', err);
        });
    }

    carlosPage.start('encounter.flowsheetEditor', function (root) {
        settings = JSON.parse(root.dataset.settings);
        loadFlowsheet();
        loadOptions(settings.measurementTypesUrl, '#types');
        loadOptions(settings.preventionTypesUrl, '#preventionTypes');
    });

    carlosPage.on('change', {
        'encounter.flowsheetEditor.addMeasurement': function () {
            addMeasurement();
        },
        'encounter.flowsheetEditor.addPrevention': function () {
            addPrevention();
        }
    });

    carlosPage.on('click', {
        'encounter.flowsheetEditor.remove': function (control, event) {
            event.preventDefault();
            removeItem(control.dataset.itemKind || '', control.dataset.itemType || '');
        },
        'encounter.flowsheetEditor.edit': function (control, event) {
            event.preventDefault();
            editItem(settings.flowsheetId, control.dataset.itemKind || '', control.dataset.itemType || '');
        },
        'encounter.flowsheetEditor.sort': function (control, event) {
            event.preventDefault();
            sortItem(control.dataset.itemType || '', control.dataset.direction || '');
        }
    });
}());
